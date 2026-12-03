package dev.caraalink.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Test

class IconUrlsTest {

    @Test
    fun prefersLargestAppleTouchIconThenIconThenFavicon() {
        val html = """<head>
            <link rel="icon" href="/fav-32.png">
            <link rel="apple-touch-icon" sizes="120x120" href="/a120.png">
            <link rel="apple-touch-icon" sizes="180x180" href="https://cdn.example.com/a180.png">
        </head>"""
        assertEquals(
            listOf(
                "https://cdn.example.com/a180.png",
                "https://m.example.com/a120.png",
                "https://m.example.com/fav-32.png",
                "https://m.example.com/favicon.ico",
            ),
            IconUrls.candidates("https://m.example.com/watch?v=1", html),
        )
    }

    @Test
    fun resolvesRelativeAgainstPagePath() = assertEquals(
        "https://x.com/app/i.png",
        IconUrls.candidates("https://x.com/app/", """<link rel="shortcut icon" href="i.png">""").first(),
    )

    @Test
    fun noLinksFallsBackToFaviconOnly() =
        assertEquals(listOf("https://x.com/favicon.ico"), IconUrls.candidates("https://x.com", "<html></html>"))

    @Test
    fun garbageHtmlDoesNotThrow() =
        assertEquals(listOf("https://x.com/favicon.ico"), IconUrls.candidates("https://x.com", "<link rel=icon href=>>><"))
}
