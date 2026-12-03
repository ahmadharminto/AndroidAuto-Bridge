package dev.caraalink.video

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.ImageView
import android.graphics.SurfaceTexture
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.caraalink.R
import dev.caraalink.settings.AppSettings

/**
 * A live Android Auto session drawn into whatever area it's given: the decoded
 * video, scaled to that area, with touches forwarded live (down/move/up)
 * rather than replayed as a synthesized stroke -- AA expects real-time touch,
 * not a single gesture like phone mirroring does. Used full screen by
 * [AaCarPresentation] and beside the web panel by the split presentation.
 */
@SuppressLint("ViewConstructor")
class AaVideoView(
    context: Context,
    private val videoWidth: Int,
    private val videoHeight: Int,
    /**
     * What we told AA to pad the frame with (see AaServiceDiscovery's
     * autoMargin()) -- confirmed from mrmees/open-android-auto's own docs
     * (docs/video-resolution.md, GPL-3.0, facts only): the phone renders
     * its UI into a CENTERED sub-region of the frame and fills the margin
     * itself with black, and the head unit is expected to crop that black
     * out, not just scale the whole (content+black) frame to fit. Zero when
     * autoCrop/margins aren't in use (e.g. FILL mode, which sends no margin).
     */
    private val widthMargin: Int,
    private val heightMargin: Int,
    private val onSurface: (Surface?) -> Unit,
    private val onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
    /** Split screen sizes Android Auto with margins for its side, so FILL would crop it; always fit there. */
    private val forceFit: Boolean = false,
    /** The previous session's last frame, shown until this one's first frame (a re-fit never goes black). */
    private val placeholder: Bitmap? = null,
) : FrameLayout(context) {

    private var surface: Surface? = null
    private lateinit var texture: TextureView

    /** The frame on screen now, to carry over into the next view during a re-fit. */
    fun snapshot(): Bitmap? = runCatching { texture.bitmap }.getOrNull()
    private val touchLogger = dev.caraalink.diagnostics.DiagnosticLogger(context, "aa-touch")
    private val adjusting = label(R.string.car_adjusting, 16f).apply {
        setBackgroundColor(0x99000000.toInt())
        setPadding(24, 12, 24, 12)
        visibility = View.GONE
    }

    init {
        setBackgroundColor(Color.BLACK)
        val area = FrameLayout(context)
        texture = TextureView(context)
        // The handshake can take a while; say so until the first frame lands instead of showing black,
        // or keep showing the previous session's last frame when there is one.
        val starting: View = if (placeholder != null) {
            ImageView(context).apply { setImageBitmap(placeholder); scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK) }
        } else {
            label(R.string.car_starting, 24f)
        }
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                st.setDefaultBufferSize(videoWidth, videoHeight)
                surface = Surface(st).also(onSurface)
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                onSurface(null)
                surface?.release()
                surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                if (starting.visibility != View.GONE) starting.visibility = View.GONE
            }
        }
        texture.setOnTouchListener(touchForwarder())
        area.clipChildren = true
        area.addView(texture, LayoutParams(0, 0, Gravity.CENTER))
        area.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val aw = r - l
            val ah = b - t
            if (aw <= 0 || ah <= 0) return@addOnLayoutChangeListener
            // AA has no resolution matching CarbitLink's 2.67:1 panel (confirmed:
            // the car reports 1920x720, AA only offers 16:9-family sizes), so one
            // of these two tradeoffs is unavoidable. FIT (min) letterboxes/
            // pillarboxes with nothing cropped; FILL (max) covers the whole
            // area and relies on `area.clipChildren` to cut off the overflow.
            // With a margin in use, scale against the real CONTENT region so the
            // content (not content plus AA's own black padding) fills the area;
            // the margin then extends past the edge and is clipped, cropping the
            // black out exactly as the protocol doc describes.
            val contentWidth = (videoWidth - widthMargin).coerceAtLeast(1)
            val contentHeight = (videoHeight - heightMargin).coerceAtLeast(1)
            val scale = if (!forceFit && AppSettings.aaFillMode(context) == AppSettings.AaFillMode.FILL) {
                maxOf(aw.toFloat() / contentWidth, ah.toFloat() / contentHeight)
            } else {
                minOf(aw.toFloat() / contentWidth, ah.toFloat() / contentHeight)
            }
            val w = (videoWidth * scale).toInt()
            val h = (videoHeight * scale).toInt()
            val lp = texture.layoutParams as LayoutParams
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                texture.post { texture.layoutParams = lp }
            }
        }
        addView(area, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(starting, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(adjusting, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    /** "Adjusting…" over the last frame while Android Auto reconnects for a new size. */
    fun showAdjusting(show: Boolean) {
        adjusting.visibility = if (show) View.VISIBLE else View.GONE
    }

    // Multi-touch (pinch/rotate): AA's TouchEvent.touch_location is a repeated
    // field (confirmed from mrmees/open-android-auto's docs/protocol-reference.md,
    // GPL-3.0, field numbers only) -- every currently-down finger goes in one
    // message, with actionIndex saying which one triggered this down/up/move.
    private fun touchForwarder(): OnTouchListener {
        var lastMoveAt = 0L
        return OnTouchListener { v, ev ->
            val action = when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 1
                MotionEvent.ACTION_MOVE -> {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastMoveAt < 30) return@OnTouchListener true
                    lastMoveAt = now
                    2
                }
                else -> return@OnTouchListener true
            }
            // AA expects touch remapped into the CONTENT region's own coordinate
            // space (0..contentWidth, 0..contentHeight), not the full frame --
            // confirmed from mrmees/open-android-auto's docs/video-resolution.md
            // (GPL-3.0, facts only), margins split evenly.
            val contentWidth = (videoWidth - widthMargin).coerceAtLeast(1)
            val contentHeight = (videoHeight - heightMargin).coerceAtLeast(1)
            val pointers = (0 until ev.pointerCount).map { i ->
                val fullX = (ev.getX(i) / v.width * videoWidth).toInt()
                val fullY = (ev.getY(i) / v.height * videoHeight).toInt()
                val x = (fullX - widthMargin / 2).coerceIn(0, contentWidth - 1)
                val y = (fullY - heightMargin / 2).coerceIn(0, contentHeight - 1)
                Triple(x, y, ev.getPointerId(i))
            }
            // Logged so a reported touch offset can be checked against real numbers.
            if (action == 0) {
                touchLogger.log("DOWN rawX=${ev.getX(0)} rawY=${ev.getY(0)} viewW=${v.width} viewH=${v.height} " +
                    "videoW=$videoWidth videoH=$videoHeight widthMargin=$widthMargin heightMargin=$heightMargin " +
                    "-> mappedX=${pointers[0].first} mappedY=${pointers[0].second}")
            }
            onTouch(pointers, ev.actionIndex, action)
            true
        }
    }

    private fun label(res: Int, size: Float) = TextView(context).apply {
        setText(res)
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
    }
}
