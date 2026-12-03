package dev.caraalink.shortcuts

/** One web shortcut on the car's split-screen panel. [iconFile] is null when the tile shows its letter on [bgColor]. */
data class Shortcut(
    val id: String,
    val name: String,
    val url: String,
    val iconFile: String?,
    val bgColor: Int,
)
