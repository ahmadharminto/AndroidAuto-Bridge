package dev.caraalink.web

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout

/**
 * Developer tool: the car's web panel on the phone, for testing without the car. The phone's own
 * keyboard is kept away (as on the car's virtual display), so only the car keyboard can type.
 */
class WebPanelPreviewActivity : Activity() {

    private var web: CarWebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        val webView = CarWebView(this).also { web = it }
        lateinit var keyboard: CarKeyboardView
        keyboard = CarKeyboardView(this, webView) { keyboard.visibility = View.GONE }.apply { visibility = View.GONE }
        webView.onEditableFocus = { editable -> keyboard.visibility = if (editable) View.VISIBLE else View.GONE }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(keyboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        webView.loadUrl("https://m.youtube.com")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }
}
