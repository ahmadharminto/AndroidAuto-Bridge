package dev.caraalink.aa

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import dev.caraalink.split.AaSide
import dev.caraalink.split.RefitTracker
import dev.caraalink.split.SplitLayout
import dev.caraalink.video.AaParams
import dev.caraalink.video.CarScreen
import dev.caraalink.video.CarSplitView
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout

/** On-phone stand-in for the car screen: a live, interactive Android Auto session for testing without the car. */
class AaPreviewActivity : Activity() {

    private var decoder: AaVideoDecoder? = null
    private var probe: AaSessionProbe? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (dev.caraalink.settings.AppSettings.splitEnabled(this)) {
            // Split screen is landscape-only, like the car: turn first, build once the screen is wide.
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) showSplitSession() else splitPending = true
        } else {
            showAaSession()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (splitPending && newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            splitPending = false
            showSplitSession()
        }
    }

    // --- split screen: live Android Auto beside the web panel, as in the car ---

    private var splitPending = false
    private var split: CarSplitView? = null
    private val main = Handler(Looper.getMainLooper())
    private var fraction = SplitLayout.DEFAULT_AA_FRACTION
    private var refitting = false
    private var tracker = RefitTracker(0)
    private val refitCheck = Runnable { checkRefit() }

    private fun showSplitSession() {
        fraction = dev.caraalink.settings.AppSettings.splitAaFraction(this)
        val view = CarSplitView(
            this,
            onOpenAa = { attachSplitSession() },
            fraction = { fraction },
            side = { dev.caraalink.settings.AppSettings.splitAaSide(this) },
            onDrag = { fraction = it; main.removeCallbacks(refitCheck) },
            onDragEnd = { main.removeCallbacks(refitCheck); main.postDelayed(refitCheck, SplitLayout.REFIT_DELAY_MS) },
            onSwap = {
                val side = dev.caraalink.settings.AppSettings.splitAaSide(this)
                dev.caraalink.settings.AppSettings.setSplitAaSide(this, if (side == AaSide.LEFT) AaSide.RIGHT else AaSide.LEFT)
            },
        )
        dev.caraalink.diagnostics.PerfStats.attachHud(this, view)
        setContentView(view)
        split = view
        view.post {
            tracker = RefitTracker(SplitLayout.aaWidth(view.width, fraction))
            attachSplitSession()
        }
    }

    /** A live Android Auto view sized for its side; its surface starts (or re-attaches to) the session. */
    private fun attachSplitSession() {
        val view = split ?: return
        val config = AaServiceDiscovery.configFromSettings(this, preview = true)
        val w = config.resolution.width
        val h = config.resolution.height
        view.setAa(
            AaParams(
                w, h, config.widthMargin, config.heightMargin,
                onSurface = { surface ->
                    if (surface != null) {
                        val dec = AaVideoDecoder(w, h)
                        dec.start(surface)
                        decoder = dec
                        val target = AaSessionProbe.active ?: AaSessionProbe(this, AaSessionProbe.Config(preview = true))
                        target.attachVideoSink { ts, nal ->
                            decoder?.feed(ts, nal)
                            if (refitting) main.post { endRefit() }
                        }
                        probe = target
                        if (AaSessionProbe.active == null) target.start()
                    } else {
                        decoder?.stop()
                        decoder = null
                        // A re-fit replaces this view on purpose; only leaving the preview ends the session.
                        if (!refitting) probe?.stop()
                    }
                },
                onTouch = { pointers, actionIndex, action -> probe?.sendTouch(pointers, actionIndex, action) },
            ),
            CarScreen.STARTING,
        )
    }

    private fun checkRefit() {
        val view = split ?: return
        val width = SplitLayout.aaWidth(view.width, fraction)
        if (refitting || !tracker.needsRefit(width)) return
        // Never stop Android Auto mid-handshake: wait until it's streaming.
        if (probe?.hasReceivedVideo != true) { main.postDelayed(refitCheck, SplitLayout.REFIT_DELAY_MS); return }
        refitting = true
        dev.caraalink.settings.AppSettings.setSplitAaFraction(this, fraction)
        view.setAdjusting(true)
        probe?.stop()
        // Same pause as the car: Android Auto tears the old session down before a new one can start.
        main.postDelayed({ if (split != null) attachSplitSession() }, 3500)
    }

    private fun endRefit() {
        if (!refitting) return
        refitting = false
        split?.let { tracker.applied(SplitLayout.aaWidth(it.width, dev.caraalink.settings.AppSettings.splitAaFraction(this))) }
        split?.setAdjusting(false)
        checkRefit()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        refitting = false
        split?.release()
        split = null
        probe?.stop()
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showAaSession() {
        // Must match what AaSessionProbe actually negotiates with the phone
        // (also configFromSettings) -- a decoder configured for a different
        // size than what's really arriving silently fails to produce frames.
        val config = AaServiceDiscovery.configFromSettings(this, preview = true)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val surfaceView = SurfaceView(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))

        // AA only offers 16:9-family resolutions, but a modern phone's own
        // screen is nowhere close to 16:9 in either orientation -- FIT
        // (honouring the owner's car setting, meant for the car's own
        // panel) made that mismatch visible as letterbox bars, worse-looking
        // in landscape even though the actual proportional mismatch is the
        // same in both orientations. Car Preview always crops to fill
        // instead, same tradeoff FILL mode already makes for a real car's
        // odd-aspect panel -- this is a dev preview tool, not meant to
        // reproduce the car's exact letterboxing.
        root.clipChildren = true
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val targetW = config.resolution.width.toFloat()
            val targetH = config.resolution.height.toFloat()
            val availW = v.width
            val availH = v.height
            if (availW <= 0 || availH <= 0) return@addOnLayoutChangeListener
            val scale = maxOf(availW / targetW, availH / targetH)
            val lp = surfaceView.layoutParams as FrameLayout.LayoutParams
            val newW = (targetW * scale).toInt()
            val newH = (targetH * scale).toInt()
            if (lp.width != newW || lp.height != newH) {
                lp.width = newW
                lp.height = newH
                surfaceView.layoutParams = lp
            }
        }

        // Map this view's own pixels onto the AA video's coordinate space
        // (the resolution we told the phone we're rendering at) and forward
        // as touch events on the input channel -- lets this screen stand in
        // for the car head unit's touchscreen. ACTION_MOVE is coalesced to
        // one send per frame tick rather than one per raw pointer-move
        // event: at full rate a swipe can fire dozens of MotionEvents before
        // the previous send even reaches the phone, which is what made touch
        // feel laggy (on top of the logging fix in AaTlsChannel).
        // Multi-touch (pinch/rotate in Maps etc.): AA's TouchEvent.touch_location
        // is a repeated field (confirmed from mrmees/open-android-auto's
        // docs/protocol-reference.md, GPL-3.0, field numbers only) -- every
        // currently-down finger goes in one message, with actionIndex saying
        // which one triggered this particular down/up/move.
        var lastMoveAt = 0L
        surfaceView.setOnTouchListener { view, event ->
            val action = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 1
                MotionEvent.ACTION_MOVE -> {
                    val now = System.currentTimeMillis()
                    if (now - lastMoveAt < 30) return@setOnTouchListener true
                    lastMoveAt = now
                    2
                }
                else -> return@setOnTouchListener false
            }
            val pointers = (0 until event.pointerCount).map { i ->
                val x = (event.getX(i) / view.width * config.resolution.width).toInt().coerceIn(0, config.resolution.width - 1)
                val y = (event.getY(i) / view.height * config.resolution.height).toInt().coerceIn(0, config.resolution.height - 1)
                Triple(x, y, event.getPointerId(i))
            }
            probe?.sendTouch(pointers, event.actionIndex, action)
            true
        }

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                val dec = AaVideoDecoder(config.resolution.width, config.resolution.height)
                dec.start(holder.surface)
                decoder = dec

                val target = AaSessionProbe.active
                    ?: AaSessionProbe(this@AaPreviewActivity, AaSessionProbe.Config(preview = true))
                target.attachVideoSink { ts, nal -> decoder?.feed(ts, nal) }
                probe = target
                if (AaSessionProbe.active == null) target.start()
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {}

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                // Same fix as CarSession's real-car path: actually end the
                // session instead of just detaching the sink, so backing
                // out of the preview disconnects from the phone's own
                // head-unit-server mode instead of leaving it connected.
                probe?.stop()
                probe?.videoSink = null
                decoder?.stop()
                decoder = null
            }
        })

        dev.caraalink.diagnostics.PerfStats.attachHud(this, root)

        setContentView(root)
    }

    override fun onBackPressed() {
        finish()
    }
}
