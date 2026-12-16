package dev.caraalink.video

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import dev.caraalink.diagnostics.DiagnosticLogger
import android.view.MotionEvent
import android.view.Surface
import android.view.WindowManager
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.settings.AppSettings
import dev.caraalink.split.RefitTracker
import dev.caraalink.split.SplitLayout

/**
 * Owns what the car sees. One private virtual display (never seen by DeX)
 * renders into the encoder's surface and shows Android Auto, a status screen,
 * or both beside the web panel (split screen). All work happens on the main thread.
 */
class CarDisplay(
    private val context: Context,
    private val onOpenAa: () -> Unit,
) {
    enum class Mode { STATUS, AA, SPLIT }

    private val main = Handler(Looper.getMainLooper())
    private val logger = DiagnosticLogger(context, "car-display")
    private var carDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    @Volatile var mode = Mode.STATUS
        private set
    /** Last status screen shown; stays put while Android Auto is on screen. */
    @Volatile var screen = CarScreen.STARTING
        private set
    private var touchDownAt = 0L
    private var carWidth = 0

    /** Point the car display at a (new) encoder surface of [w]x[h]. */
    fun attach(surface: Surface, w: Int, h: Int) = main.post {
        carWidth = w
        if (mode == Mode.SPLIT) refit = RefitTracker(SplitLayout.aaWidth(w, AppSettings.splitAaFraction(context)))
        val dpi = (minOf(w, h) / 720f * 213).toInt().coerceIn(120, 320)
        val existing = carDisplay
        if (existing == null) {
            val dm = context.getSystemService(DisplayManager::class.java)
            carDisplay = dm.createVirtualDisplay("CarAALink", w, h, dpi, surface, 0)
            if (carDisplay == null) logger.log("createVirtualDisplay returned null -- the car gets no picture")
        } else {
            existing.resize(w, h, dpi)
            existing.surface = surface
        }
        showCurrent()
    }

    fun showStatus(screen: CarScreen) = main.post {
        this.screen = screen
        mode = Mode.STATUS
        aa = null
        showCurrent()
    }

    /**
     * Shows a live Android Auto session at [videoWidth]x[videoHeight] (the
     * resolution actually negotiated with the phone -- see
     * AaServiceDiscovery.configFromSettings()). [onSurface]/[onTouch] wire
     * the decoder and touch forwarding; the caller (CarSession) owns the
     * actual AaSessionProbe/AaVideoDecoder/AaAudioPlayer.
     */
    fun showAa(
        videoWidth: Int,
        videoHeight: Int,
        widthMargin: Int = 0,
        heightMargin: Int = 0,
        onSurface: (Surface?) -> Unit,
        onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
    ) = main.post {
        aa = AaParams(videoWidth, videoHeight, widthMargin, heightMargin, onSurface, onTouch)
        mode = Mode.AA
        showCurrent()
    }

    private var aa: AaParams? = null

    // --- split screen ---

    /** Android Auto's share of the width while the divider moves; saved to settings only when a re-fit fires. */
    @Volatile var splitFraction: Float = SplitLayout.DEFAULT_AA_FRACTION
        private set
    private var onRefit: ((Float) -> Boolean)? = null
    private var refit = RefitTracker(0)
    private val refitCheck = Runnable { checkRefit() }

    /**
     * Split screen: Android Auto ([aa], or the status [screen] while there's no session) beside the
     * web panel. The split presentation stays up across calls, so an open website survives
     * Android Auto restarts. [onRefit] is asked to reconnect Android Auto for a new width.
     */
    fun showSplit(aa: AaParams?, screen: CarScreen, onRefit: (Float) -> Boolean) = main.post {
        val entering = mode != Mode.SPLIT
        this.aa = aa
        this.screen = screen
        this.onRefit = onRefit
        mode = Mode.SPLIT
        if (entering) {
            splitFraction = AppSettings.splitAaFraction(context)
            refit = RefitTracker(SplitLayout.aaWidth(carWidth, splitFraction))
        }
        val split = presentation as? CarSplitPresentation
        if (split != null && split.display.displayId == carDisplay?.display?.displayId) {
            split.setAa(aa, screen)
        } else {
            showCurrent()
        }
    }

    /** Whether Android Auto's video is what's on (its side of) the car screen. */
    fun showingAa(): Boolean = mode == Mode.AA || (mode == Mode.SPLIT && aa != null)

    fun setAdjusting(show: Boolean) = main.post { (presentation as? CarSplitPresentation)?.setAdjusting(show) }

    private fun setStale(stale: Boolean) {
        if (ConnectionStateHolder.snapshot.splitStale != stale) ConnectionStateHolder.update { it.copy(splitStale = stale) }
    }

    /** The phone's "fit" button: reconnect Android Auto at the width the divider is at now. */
    fun fitNow() {
        main.removeCallbacks(fitRetry) // Repeated taps keep one retry going, not several re-fits.
        main.post(fitRetry)
    }

    private val fitRetry: Runnable = object : Runnable {
        override fun run() {
            // False: not streaming yet, so the button stays until a re-fit starts. Null: released, give up.
            if (mode == Mode.SPLIT && aa != null && onRefit?.invoke(splitFraction) == false) {
                main.postDelayed(this, SplitLayout.REFIT_DELAY_MS)
            }
        }
    }

    /** A re-fit is underway: the divider may keep moving, but no second reconnect starts until [refitApplied]. */
    fun refitStarted() = main.post { refit.inProgress = true; setStale(false) }

    /** The re-fit reconnected at the saved fraction; re-fit once more if the divider moved again meanwhile. */
    fun refitApplied() = main.post {
        refit.applied(SplitLayout.aaWidth(carWidth, AppSettings.splitAaFraction(context)))
        refit.inProgress = false
        (presentation as? CarSplitPresentation)?.setAdjusting(false)
        checkRefit()
    }

    /** The re-fit ended without a new session (Android Auto was closed or went away). */
    fun refitCancelled() = main.post {
        refit.inProgress = false
        (presentation as? CarSplitPresentation)?.setAdjusting(false)
    }

    private fun onSplitDrag(fraction: Float) {
        splitFraction = fraction
        main.removeCallbacks(refitCheck)
    }

    private fun onSplitDragEnd() {
        main.removeCallbacks(refitCheck)
        main.postDelayed(refitCheck, SplitLayout.REFIT_DELAY_MS)
    }

    private fun onSplitSwap() {
        val side = AppSettings.splitAaSide(context)
        AppSettings.setSplitAaSide(context, if (side == dev.caraalink.split.AaSide.LEFT) dev.caraalink.split.AaSide.RIGHT else dev.caraalink.split.AaSide.LEFT)
    }

    private fun checkRefit() {
        if (mode != Mode.SPLIT) return
        if (aa == null) {
            // No session to reconnect: the next one starts at this size.
            AppSettings.setSplitAaFraction(context, splitFraction)
            refit.applied(SplitLayout.aaWidth(carWidth, splitFraction))
            setStale(false)
            return
        }
        if (!AppSettings.splitRefit(context)) {
            // The picture stays scaled; the phone offers a button to reconnect at this size.
            AppSettings.setSplitAaFraction(context, splitFraction)
            setStale(refit.needsRefit(SplitLayout.aaWidth(carWidth, splitFraction)))
            return
        }
        if (refit.needsRefit(SplitLayout.aaWidth(carWidth, splitFraction))) {
            logger.log("split: re-fit Android Auto to fraction=$splitFraction")
            // Refused until Android Auto is streaming (never stop it mid-handshake): try again shortly.
            if (onRefit?.invoke(splitFraction) != true) main.postDelayed(refitCheck, SplitLayout.REFIT_DELAY_MS)
        }
    }

    private fun showCurrent() {
        val display = carDisplay?.display ?: return
        presentation?.dismiss()
        presentation = try {
            when {
                mode == Mode.SPLIT -> CarSplitPresentation(
                    context, display, aa, screen, onOpenAa,
                    fraction = { splitFraction },
                    side = { AppSettings.splitAaSide(context) },
                    onDrag = ::onSplitDrag,
                    onDragEnd = ::onSplitDragEnd,
                    onSwap = ::onSplitSwap,
                )
                mode == Mode.AA && aa != null -> aaPresentation(display, aa!!)
                else -> {
                    mode = Mode.STATUS
                    CarStatusPresentation(context, display, screen, onOpenAa)
                }
            }.also { it.show() }
        } catch (e: WindowManager.InvalidDisplayException) {
            logger.log("presentation failed: $e")
            null
        }
    }

    private fun aaPresentation(display: Display, p: AaParams): Presentation = AaCarPresentation(
        context, display, p.videoWidth, p.videoHeight, p.widthMargin, p.heightMargin,
        onSurface = { s -> p.onSurface(s) },
        onTouch = { pointers, actionIndex, action -> p.onTouch(pointers, actionIndex, action) },
    )

    /** Car touch in car-display pixels, delivered to whatever is on screen. */
    fun touch(action: Int, x: Float, y: Float) = main.post {
        val view = presentation?.window?.decorView ?: return@post
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) touchDownAt = now
        val ev = MotionEvent.obtain(touchDownAt, now, action, x, y, 0)
        view.dispatchTouchEvent(ev)
        ev.recycle()
    }

    /** Draws the current screen again, so a still picture still gives the encoder a fresh frame. */
    fun redraw() = main.post { presentation?.window?.decorView?.invalidate() }

    fun release() = main.post {
        main.removeCallbacks(refitCheck)
        main.removeCallbacks(fitRetry)
        onRefit = null
        setStale(false)
        presentation?.dismiss()
        presentation = null
        carDisplay?.release()
        carDisplay = null
    }
}
