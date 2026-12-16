package dev.caraalink.shortcuts

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.UUID

/** The owner's web shortcuts: one JSON file in app-private storage, seeded with [defaults] only the first time. */
object ShortcutStore {

    private const val FILE = "shortcuts.json"
    private const val RED = 0xFFCC0000.toInt()
    private const val BLUE = 0xFF1A73E8.toInt()

    /** Called after every [save], so the car panel can refresh its tiles. */
    @Volatile var listener: (() -> Unit)? = null

    @Synchronized
    fun load(context: Context): List<Shortcut> {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return defaults().also { save(context, it) }
        return runCatching { fromJson(file.readText()) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun save(context: Context, list: List<Shortcut>) {
        val file = File(context.filesDir, FILE)
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.writeText(toJson(list))
        tmp.renameTo(file)
        listener?.invoke()
    }

    private val DEFAULT_URLS = setOf("https://m.youtube.com", "https://music.youtube.com", "https://www.google.com")

    fun defaults(): List<Shortcut> = listOf(
        Shortcut(newId(), "YouTube", "https://m.youtube.com", null, RED, autoIcon = true),
        Shortcut(newId(), "YouTube Music", "https://music.youtube.com", null, RED, autoIcon = true),
        Shortcut(newId(), "Google", "https://www.google.com", null, BLUE, autoIcon = true),
    )

    /** Shortcuts whose icon the app should still fetch by itself. */
    fun needingAutoIcon(list: List<Shortcut>): List<Shortcut> = list.filter { it.autoIcon && it.iconFile == null }

    fun newId(): String = UUID.randomUUID().toString()

    /** `youtube.com` → `https://youtube.com`; null when it isn't an http(s) address with a host. */
    fun normalizeUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(trimmed) &&
            !Regex("^[^/:]+:\\d").containsMatchIn(trimmed)
        ) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        val host = uri.host ?: return null
        if (!host.contains('.') && host != "localhost") return null
        return withScheme
    }

    /** First letters of up to two words, for tiles without an icon. */
    fun letterFor(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        return words.take(2).joinToString("") { it.first().uppercase() }
    }

    internal fun toJson(list: List<Shortcut>): String = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("url", s.url)
                if (s.iconFile != null) put("icon", s.iconFile)
                put("bg", s.bgColor)
                put("auto", s.autoIcon)
            })
        }
    }.toString()

    internal fun fromJson(json: String): List<Shortcut> {
        val array = JSONArray(json)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Shortcut(
                id = o.getString("id"),
                name = o.getString("name"),
                url = o.getString("url"),
                iconFile = if (o.has("icon")) o.getString("icon") else null,
                bgColor = o.getInt("bg"),
                // Saved before the flag existed: the untouched defaults still get their icon.
                autoIcon = if (o.has("auto")) o.getBoolean("auto") else o.getString("url") in DEFAULT_URLS,
            )
        }
    }
}
