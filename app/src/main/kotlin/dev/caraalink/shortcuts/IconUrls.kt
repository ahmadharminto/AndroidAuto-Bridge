package dev.caraalink.shortcuts

import java.net.URI

/** Where a page's icon might be, best first: apple-touch-icons (largest first), other icons, then /favicon.ico. */
object IconUrls {

    private val linkTag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)

    fun candidates(pageUrl: String, html: String): List<String> {
        val page = runCatching { URI(pageUrl) }.getOrNull() ?: return emptyList()
        val touch = mutableListOf<Pair<Int, String>>()
        val icons = mutableListOf<String>()
        for (match in linkTag.findAll(html)) {
            val tag = match.value
            val rel = attr(tag, "rel")?.lowercase()?.split(Regex("\\s+")) ?: continue
            val href = attr(tag, "href")?.takeIf { it.isNotBlank() } ?: continue
            val absolute = resolve(page, href) ?: continue
            when {
                "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel -> touch += size(attr(tag, "sizes")) to absolute
                "icon" in rel -> icons += absolute
            }
        }
        val favicon = resolve(page, "/favicon.ico")
        return (touch.sortedByDescending { it.first }.map { it.second } + icons + listOfNotNull(favicon)).distinct()
    }

    private fun attr(tag: String, name: String): String? {
        val m = Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag) ?: return null
        return m.groupValues.drop(2).firstOrNull { it.isNotEmpty() }
    }

    /** "180x180" → 180; unknown sizes sort last. */
    private fun size(sizes: String?): Int =
        sizes?.split(Regex("\\s+"))?.mapNotNull { it.lowercase().substringBefore('x').toIntOrNull() }?.maxOrNull() ?: 0

    private fun resolve(page: URI, href: String): String? = runCatching {
        val r = page.resolve(href.trim())
        if (r.scheme?.lowercase() in setOf("http", "https") && r.host != null) r.toString() else null
    }.getOrNull()
}
