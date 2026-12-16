package dev.caraalink.shortcuts

/**
 * One web shortcut on the car's split-screen panel. [iconFile] is null when the tile shows its letter on [bgColor].
 * [autoIcon]: the app may still fetch the site's icon by itself (the defaults); off once the owner picks an icon or the letter.
 */
data class Shortcut(
    val id: String,
    val name: String,
    val url: String,
    val iconFile: String?,
    val bgColor: Int,
    val autoIcon: Boolean = false,
)
