package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import dev.caraalink.shortcuts.Shortcut
import dev.caraalink.shortcuts.ShortcutIcons
import dev.caraalink.shortcuts.ShortcutStore

/**
 * The split screen's web side: a grid of the owner's shortcuts; a tapped one opens full-panel
 * with Close and Back, and the car keyboard docks at the bottom while a text field has focus.
 * One site at a time.
 */
@SuppressLint("ViewConstructor")
class WebPanelView(context: Context) : FrameLayout(context) {

    private val main = Handler(Looper.getMainLooper())
    private var shortcuts: List<Shortcut> = emptyList()
    private val tiles = GridView(context)
    private val empty = text(context.getString(R.string.web_no_shortcuts), 18f, MUTED).apply { gravity = Gravity.CENTER }
    private val site = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    private val siteFrame = FrameLayout(context)
    private val title = text("", 16f, TEXT).apply { gravity = Gravity.CENTER; maxLines = 1 }
    private var web: CarWebView? = null
    private var keyboard: CarKeyboardView? = null
    /** Where a video's fullscreen goes; the web panel itself when nothing bigger is offered. */
    var fullscreenHost: FrameLayout? = null
    private var fullscreen: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private val fullscreenMode = barButton("") { toggleFullscreenMode() }
    private val storeListener: () -> Unit = { main.post { reload() } }
    private val backdrop = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
    private val scrim = View(context).apply { setBackgroundColor(Color.argb(110, 0, 0, 0)); visibility = View.GONE }
    private val backgroundListener: () -> Unit = { main.post { showBackdrop(); (tiles.adapter as TileAdapter).notifyDataSetChanged() } }

    init {
        setBackgroundColor(BACKGROUND)
        tiles.apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(150)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(12)
            verticalSpacing = dp(12)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            clipToPadding = false
            adapter = TileAdapter()
            setOnItemClickListener { _, _, position, _ -> shortcuts.getOrNull(position)?.let(::open) }
        }
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(tiles, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BAR)
            addView(barButton("✕  " + context.getString(R.string.web_close)) { closeSite() })
            addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(fullscreenMode)
            addView(barButton("‹  " + context.getString(R.string.web_back)) { back() })
        }
        site.addView(bar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
        site.addView(siteFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(site, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        ShortcutStore.listener = storeListener
        PanelBackground.listener = backgroundListener
        showBackdrop()
        reload()
        // The default shortcuts get their sites' own icons once there's internet; the tiles refresh when they land.
        ShortcutIcons.fetchAutoIcons(context)
    }

    /** Back in the site's history, or to the tiles when there is none. False on the tiles: nothing to go back from. */
    fun back(): Boolean {
        val w = web ?: return false
        when {
            // Tell the page fullscreen ended; Chromium then calls onHideCustomView to take the view down.
            fullscreen != null -> fullscreenCallback?.onCustomViewHidden() ?: removeFullscreen()
            w.canGoBack() -> w.goBack()
            else -> closeSite()
        }
        return true
    }

    fun closeSite() {
        fullscreenCallback?.onCustomViewHidden()
        removeFullscreen()
        web?.let { siteFrame.removeAllViews(); it.stopLoading(); it.destroy() }
        web = null
        keyboard = null
        site.visibility = View.GONE
        showTiles()
    }

    fun release() {
        closeSite()
        if (ShortcutStore.listener === storeListener) ShortcutStore.listener = null
        if (PanelBackground.listener === backgroundListener) PanelBackground.listener = null
    }

    /** Shown only where there is a choice: with no [fullscreenHost], fullscreen always means this panel. */
    private fun showFullscreenMode() {
        fullscreenMode.visibility = if (fullscreenHost == null) View.GONE else View.VISIBLE
        fullscreenMode.text = context.getString(
            if (AppSettings.videoFullscreenWhole(context)) R.string.web_fullscreen_whole else R.string.web_fullscreen_side,
        )
    }

    private fun toggleFullscreenMode() {
        AppSettings.setVideoFullscreenWhole(context, !AppSettings.videoFullscreenWhole(context))
        showFullscreenMode()
    }

    private fun showBackdrop() {
        val bitmap = PanelBackground.load(context)
        backdrop.setImageBitmap(bitmap)
        backdrop.visibility = if (bitmap != null) View.VISIBLE else View.GONE
        scrim.visibility = backdrop.visibility
    }

    private fun reload() {
        shortcuts = ShortcutStore.load(context)
        (tiles.adapter as TileAdapter).notifyDataSetChanged()
        if (web == null) showTiles()
    }

    private fun showTiles() {
        tiles.visibility = if (shortcuts.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (shortcuts.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun open(shortcut: Shortcut) {
        closeSite()
        val w = CarWebView(context)
        lateinit var kb: CarKeyboardView
        kb = CarKeyboardView(context, w) { kb.visibility = View.GONE }.apply { visibility = View.GONE }
        w.onEditableFocus = { editable -> kb.visibility = if (editable) View.VISIBLE else View.GONE }
        w.webChromeClient = object : WebChromeClient() {
            // A video's fullscreen button fills [fullscreenHost] (the whole car screen) or this panel, as chosen.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                removeFullscreen()
                fullscreen = view
                fullscreenCallback = callback
                view.setBackgroundColor(Color.BLACK)
                val whole = fullscreenHost?.takeIf { AppSettings.videoFullscreenWhole(context) }
                (whole ?: siteFrame).addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                whole?.visibility = View.VISIBLE
            }

            override fun onHideCustomView() = removeFullscreen()
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(w, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            addView(kb, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        siteFrame.addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        web = w
        keyboard = kb
        title.text = shortcut.name
        showFullscreenMode()
        tiles.visibility = View.GONE
        empty.visibility = View.GONE
        site.visibility = View.VISIBLE
        w.loadUrl(shortcut.url)
    }

    private fun removeFullscreen() {
        fullscreen?.let { (it.parent as? ViewGroup)?.removeView(it) }
        fullscreenHost?.visibility = View.GONE
        fullscreen = null
        fullscreenCallback = null
    }

    private inner class TileAdapter : BaseAdapter() {
        override fun getCount() = shortcuts.size
        override fun getItem(position: Int) = shortcuts[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = tile(shortcuts[position])
    }

    private fun tile(s: Shortcut): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(14), dp(8), dp(12))
        // A little see-through when a photo sits behind, so it still reads as a picture.
        background = rounded(if (backdrop.visibility == View.VISIBLE) (CARD and 0xFFFFFF) or 0xD9000000.toInt() else CARD, 14)
        val size = dp(64)
        val bitmap = s.iconFile?.let { BitmapFactory.decodeFile(ShortcutIcons.file(context, it).path) }
        val icon: View = if (bitmap != null) {
            ImageView(context).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = rounded(s.bgColor, 14)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
        } else {
            text(ShortcutStore.letterFor(s.name), 24f, Color.WHITE).apply {
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(s.bgColor, 14)
            }
        }
        addView(icon, LinearLayout.LayoutParams(size, size))
        addView(text(s.name, 15f, TEXT).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(8), 0, 0) })
    }

    private fun barButton(label: String, onClick: () -> Unit) = text(label, 15f, ACCENT).apply {
        setPadding(dp(16), 0, dp(16), 0)
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
    }

    private fun text(s: String, size: Float, color: Int) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private companion object {
        val BACKGROUND = Color.parseColor("#0E1116")
        val BAR = Color.parseColor("#14181E")
        val CARD = Color.parseColor("#1B2129")
        val TEXT = Color.parseColor("#F2F5F7")
        val MUTED = Color.parseColor("#9AA7B2")
        val ACCENT = Color.parseColor("#2DD4BF")
    }
}
