package dev.caraalink.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.webkit.WebSettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Shortcut icons as 256x256 PNGs in app-private storage. Fetching only ever talks to the shortcut's own site. */
object ShortcutIcons {

    private const val SIZE = 256
    private const val MAX_HTML = 512 * 1024
    private const val MAX_ICON = 1024 * 1024
    private const val TIMEOUT_MS = 5000

    fun file(context: Context, name: String): File = File(dir(context), name)

    private val autoFetching = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * In the background, fetches the site icon of every shortcut still waiting for one (the defaults).
     * Safe to call often (app start, every web panel): one run at a time, and offline it just tries next time.
     */
    fun fetchAutoIcons(context: Context) {
        val app = context.applicationContext
        if (ShortcutStore.needingAutoIcon(ShortcutStore.load(app)).isEmpty()) return
        if (!autoFetching.compareAndSet(false, true)) return
        kotlin.concurrent.thread(name = "shortcut-auto-icons", isDaemon = true) {
            try {
                for (s in ShortcutStore.needingAutoIcon(ShortcutStore.load(app))) {
                    val icon = fetch(app, s.url) ?: continue
                    // Merge into the latest list: the owner may have edited or deleted it meanwhile.
                    val stored = synchronized(ShortcutStore) {
                        val latest = ShortcutStore.load(app)
                        val still = latest.any { it.id == s.id && it.autoIcon && it.iconFile == null }
                        if (still) ShortcutStore.save(app, latest.map { if (it.id == s.id) it.copy(iconFile = icon) else it })
                        still
                    }
                    if (!stored) delete(app, icon)
                }
            } finally {
                autoFetching.set(false)
            }
        }
    }

    fun delete(context: Context, name: String?) {
        if (name != null) file(context, name).delete()
    }

    /** Blocking: call off the main thread. Returns the saved icon's file name, or null to fall back to the letter. */
    fun fetch(context: Context, pageUrl: String): String? {
        val agent = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
        val html = download(pageUrl, agent, MAX_HTML)?.toString(Charsets.UTF_8) ?: ""
        for (url in IconUrls.candidates(pageUrl, html)) {
            val bytes = download(url, agent, MAX_ICON) ?: continue
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue // .ico/SVG may not decode
            return save(context, fit(bitmap))
        }
        return null
    }

    /** A picture the owner picked: centre square crop. */
    fun fromPicked(context: Context, uri: Uri): String? = runCatching {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { decodeBounded(it) } ?: return null
        save(context, cropSquare(bitmap))
    }.getOrNull()

    private fun dir(context: Context) = File(context.filesDir, "shortcut_icons").apply { mkdirs() }

    private fun save(context: Context, bitmap: Bitmap): String {
        val name = "${ShortcutStore.newId()}.png"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return name
    }

    private fun download(url: String, agent: String?, limit: Int): ByteArray? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            if (agent != null) setRequestProperty("User-Agent", agent)
        }
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { readCapped(it, limit) }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun readCapped(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
        return out.toByteArray()
    }

    private fun decodeBounded(input: InputStream): Bitmap? {
        val bytes = input.readBytes()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Whole icon scaled to fit, centred on transparent. */
    private fun fit(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val scale = minOf(SIZE.toFloat() / src.width, SIZE.toFloat() / src.height)
        val w = src.width * scale
        val h = src.height * scale
        val dst = RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2)
        Canvas(out).drawBitmap(src, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun cropSquare(src: Bitmap): Bitmap {
        val side = minOf(src.width, src.height)
        val left = (src.width - side) / 2
        val top = (src.height - side) / 2
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Rect(left, top, left + side, top + side), Rect(0, 0, SIZE, SIZE), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
