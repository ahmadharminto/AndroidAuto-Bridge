package dev.caraalink.video

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import dev.caraalink.split.AaSide
import dev.caraalink.split.SplitLayout
import dev.caraalink.web.WebPanelView
import kotlin.math.abs

/**
 * Split screen on the car. The presentation stays up while Android Auto's side is replaced, so an
 * open website survives re-fits and Android Auto restarts. The layout itself is [CarSplitView].
 */
class CarSplitPresentation(
    context: Context,
    display: Display,
    private val aa: AaParams?,
    private val screen: CarScreen,
    private val onOpenAa: () -> Unit,
    private val fraction: () -> Float,
    private val side: () -> AaSide,
    private val onDrag: (Float) -> Unit,
    private val onDragEnd: () -> Unit,
    private val onSwap: () -> Unit,
) : Presentation(context, display) {

    private var view: CarSplitView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val v = CarSplitView(context, onOpenAa, fraction, side, onDrag, onDragEnd, onSwap)
        v.setAa(aa, screen)
        dev.caraalink.diagnostics.PerfStats.attachHud(context, v)
        setContentView(v)
        view = v
    }

    fun setAa(aa: AaParams?, screen: CarScreen) = view?.setAa(aa, screen)
    fun setAdjusting(show: Boolean) = view?.setAdjusting(show)

    override fun onStop() {
        view?.release()
        view = null
        super.onStop()
    }
}

/**
 * Android Auto (or its status message) on one side, the web panel on the other, and a divider to
 * drag (resize) or tap ⇄ (swap sides). Lays out [Android Auto | divider | web] by [fraction] and [side].
 */
@SuppressLint("ViewConstructor")
class CarSplitView(
    context: Context,
    private val onOpenAa: () -> Unit,
    private val fraction: () -> Float,
    private val side: () -> AaSide,
    private val onDrag: (Float) -> Unit,
    private val onDragEnd: () -> Unit,
    private val onSwap: () -> Unit,
) : FrameLayout(context) {

    private var aaView: View? = null
    private val web = WebPanelView(context)
    private val divider = SplitDividerView(context)
    /** A website's fullscreen video covers both sides; Android Auto keeps running underneath. */
    private val fullscreen = FrameLayout(context).apply {
        visibility = View.GONE
        isClickable = true // Touches beside the video must not reach Android Auto below.
    }
    private var dragging = false
    private var downX = 0f
    private var moved = false

    init {
        addView(web)
        addView(divider)
        addView(fullscreen)
        web.fullscreenHost = fullscreen
    }

    /** Swap what Android Auto's side shows. A live session replacing another keeps the old frame up until the new one draws. */
    fun setAa(aa: AaParams?, screen: CarScreen) {
        val old = aaView
        val placeholder = if (aa != null) (old as? AaVideoView)?.snapshot() else null
        // Remove the old view first: its surface teardown must run before the new decoder attaches.
        if (old != null) removeView(old)
        val view: View = if (aa != null) {
            AaVideoView(context, aa.videoWidth, aa.videoHeight, aa.widthMargin, aa.heightMargin, aa.onSurface, aa.onTouch,
                forceFit = true, placeholder = placeholder)
        } else {
            CarStatusView(context, screen, onOpenAa)
        }
        aaView = view
        addView(view, 0)
    }

    fun setAdjusting(show: Boolean) {
        (aaView as? AaVideoView)?.showAdjusting(show)
    }

    fun release() = web.release()

    private fun gapCenter(): Float {
        val aaW = SplitLayout.aaWidth(width, fraction())
        return if (side() == AaSide.LEFT) aaW + SplitLayout.DIVIDER_PX / 2f else width - aaW - SplitLayout.DIVIDER_PX / 2f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val aaW = SplitLayout.aaWidth(w, fraction())
        val webW = (w - aaW - SplitLayout.DIVIDER_PX).coerceAtLeast(0)
        val exact = { size: Int -> MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY) }
        aaView?.measure(exact(aaW), exact(h))
        web.measure(exact(webW), exact(h))
        divider.measure(exact(SplitDividerView.SWAP_SIZE_PX), exact(h))
        // Anything else (the PerfStats HUD) measures itself.
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c !== aaView && c !== web && c !== divider) measureChild(c, widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        val aaW = SplitLayout.aaWidth(w, fraction())
        val d = SplitLayout.DIVIDER_PX
        if (side() == AaSide.LEFT) {
            aaView?.layout(0, 0, aaW, h)
            web.layout(aaW + d, 0, w, h)
        } else {
            web.layout(0, 0, w - aaW - d, h)
            aaView?.layout(w - aaW, 0, w, h)
        }
        val cx = gapCenter().toInt()
        val half = SplitDividerView.SWAP_SIZE_PX / 2
        divider.layout(cx - half, 0, cx + half, h)
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c !== aaView && c !== web && c !== divider) c.layout(0, 0, c.measuredWidth, c.measuredHeight)
        }
    }

    /** Touches near the divider drag it; a tap on the ⇄ button swaps sides. Everything else goes to the panes. */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && fullscreen.visibility != View.VISIBLE &&
            abs(ev.x - gapCenter()) <= GRAB_PX
        ) {
            dragging = true
            moved = false
            downX = ev.x
            return true
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (abs(ev.x - downX) > SLOP_PX) moved = true
                if (moved) {
                    onDrag(SplitLayout.fractionAt(ev.x, width, side()))
                    requestLayout()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                val onKnob = abs(ev.y - height / 2f) <= SplitDividerView.SWAP_SIZE_PX / 2f + 8
                when {
                    moved -> onDragEnd()
                    ev.actionMasked == MotionEvent.ACTION_UP && onKnob -> { onSwap(); requestLayout() }
                }
            }
        }
        return true
    }

    private companion object {
        /** How far either side of the divider's centre a finger can land and still grab it, in car pixels. */
        const val GRAB_PX = 36
        const val SLOP_PX = 12
    }
}

/** What the car presentations need to show a live Android Auto session. */
data class AaParams(
    val videoWidth: Int,
    val videoHeight: Int,
    val widthMargin: Int,
    val heightMargin: Int,
    val onSurface: (android.view.Surface?) -> Unit,
    val onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
)
