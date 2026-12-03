package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The car screen's own keyboard: QWERTY with shift, a numbers/symbols page, space, backspace,
 * Enter and a hide key. No autocorrect. Types into [target].
 */
@SuppressLint("ViewConstructor")
class CarKeyboardView(context: Context, private val target: CarWebView, private val onHide: () -> Unit) : LinearLayout(context) {

    private var symbols = false
    private var shift = false

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#14181E"))
        setPadding(dp(4), dp(4), dp(4), dp(4))
        build()
    }

    private fun build() {
        removeAllViews()
        val rows = if (symbols) SYMBOL_ROWS else LETTER_ROWS
        rows.forEachIndexed { i, row ->
            val line = row(i == 1 && !symbols)
            if (i == 2) line.addView(key(if (symbols) "#+=" else "⇧", 1.5f, active = shift && !symbols) {
                if (!symbols) { shift = !shift; build() }
            })
            row.forEach { c ->
                val label = if (shift && !symbols) c.uppercase() else c
                line.addView(key(label) {
                    target.typeText(label)
                    if (shift) { shift = false; build() }
                })
            }
            if (i == 2) line.addView(key("⌫", 1.5f) { target.backspace() })
            addView(line)
        }
        val bottom = row(false)
        bottom.addView(key(if (symbols) "ABC" else "?123", 1.5f) { symbols = !symbols; build() })
        bottom.addView(key(",") { target.typeText(",") })
        bottom.addView(key("space", 5f) { target.typeText(" ") })
        bottom.addView(key(".") { target.typeText(".") })
        bottom.addView(key("↵", 1.5f, accent = true) { target.enter() })
        bottom.addView(key("▼", 1f) { onHide() })
        addView(bottom)
    }

    private fun row(inset: Boolean) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        if (inset) setPadding(dp(18), 0, dp(18), 0)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(44))
    }

    private fun key(label: String, weight: Float = 1f, active: Boolean = false, accent: Boolean = false, onTap: () -> Unit) =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (accent) Color.parseColor("#0E1116") else Color.parseColor("#F2F5F7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(
                    when {
                        accent -> Color.parseColor("#2DD4BF")
                        active -> Color.parseColor("#3A4654")
                        else -> Color.parseColor("#252C35")
                    },
                )
            }
            isClickable = true
            setOnClickListener { onTap() }
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private companion object {
        val LETTER_ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { r -> r.map { it.toString() } }
        val SYMBOL_ROWS = listOf("1234567890", "@#$&-+()/", "*\"':;!?").map { r -> r.map { it.toString() } }
    }
}
