package dev.caraalink.video

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** The bar between Android Auto and the web panel: a teal line with a grip and the ⇄ swap button drawn on it. */
class SplitDividerView(context: Context) : View(context) {

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2DD4BF") }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#14181E") }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2DD4BF")
        textAlign = Paint.Align.CENTER
        textSize = SWAP_SIZE_PX * 0.5f
    }

    private val gap = Paint().apply { color = Color.parseColor("#0A0E12") }

    /** Laid out [SWAP_SIZE_PX] wide, centred on the split's gap; only the gap's own strip is painted. */
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val half = dev.caraalink.split.SplitLayout.DIVIDER_PX / 2f
        canvas.drawRect(cx - half, 0f, cx + half, height.toFloat(), gap)
        canvas.drawRect(cx - 2f, 0f, cx + 2f, height.toFloat(), line)
        // Grips above and below the swap button.
        for (dy in listOf(-SWAP_SIZE_PX * 1.4f, SWAP_SIZE_PX * 1.4f)) {
            canvas.drawRoundRect(RectF(cx - 5f, height / 2f + dy - 24f, cx + 5f, height / 2f + dy + 24f), 5f, 5f, line)
        }
        val r = SWAP_SIZE_PX / 2f
        canvas.drawCircle(cx, height / 2f, r, line)
        canvas.drawCircle(cx, height / 2f, r - 3f, knob)
        canvas.drawText("⇄", cx, height / 2f - (glyph.ascent() + glyph.descent()) / 2f, glyph)
    }

    companion object {
        /** Diameter of the swap button, in car pixels; it overhangs the divider on both sides. */
        const val SWAP_SIZE_PX = 56
    }
}
