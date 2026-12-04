package dev.caraalink.web

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

/**
 * Developer tool: the car's web panel on the phone, for testing without the car. The phone's own
 * keyboard is kept away (as on the car's virtual display), so only the car keyboard can type.
 */
class WebPanelPreviewActivity : Activity() {

    private var panel: WebPanelView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        setContentView(WebPanelView(this).also { panel = it })
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (panel?.back() != true) super.onBackPressed()
    }

    override fun onDestroy() {
        panel?.release()
        panel = null
        super.onDestroy()
    }
}
