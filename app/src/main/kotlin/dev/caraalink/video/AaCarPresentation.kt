package dev.caraalink.video

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import android.view.Surface

/** Car-side presentation for a full-screen Android Auto session; the view itself is [AaVideoView]. */
class AaCarPresentation(
    context: Context,
    display: Display,
    private val videoWidth: Int,
    private val videoHeight: Int,
    private val widthMargin: Int = 0,
    private val heightMargin: Int = 0,
    private val onSurface: (Surface?) -> Unit,
    private val onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
) : Presentation(context, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = AaVideoView(context, videoWidth, videoHeight, widthMargin, heightMargin, onSurface, onTouch)
        dev.caraalink.diagnostics.PerfStats.attachHud(context, root)
        setContentView(root)
    }
}
