package dev.caraalink.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/** The photo behind the shortcut tiles in the split panel; one image, chosen from the phone's gallery. */
object PanelBackground {
    private const val MAX_SIDE = 1600

    /** Told when the image changes, so a panel already on the car screen redraws. */
    @Volatile var listener: (() -> Unit)? = null

    private fun file(context: Context) = File(context.filesDir, "panel_background.jpg")

    fun exists(context: Context) = file(context).exists()

    fun load(context: Context): Bitmap? = file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** Saves [uri] scaled down so a big photo doesn't cost memory on the car display. False if it can't be read. */
    fun setFrom(context: Context, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        file(context).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bitmap.recycle()
        listener?.invoke()
        true
    }.getOrDefault(false)

    fun clear(context: Context) {
        file(context).delete()
        listener?.invoke()
    }
}
