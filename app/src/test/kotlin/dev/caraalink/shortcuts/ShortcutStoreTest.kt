package dev.caraalink.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutStoreTest {

    @Test
    fun jsonRoundTripKeepsOrderAndFields() {
        val list = listOf(
            Shortcut("a", "YouTube", "https://m.youtube.com", "a.png", 0xFFCC0000.toInt()),
            Shortcut("b", "Google", "https://www.google.com", null, 0xFF1A73E8.toInt()),
        )
        assertEquals(list, ShortcutStore.fromJson(ShortcutStore.toJson(list)))
    }

    @Test
    fun emptyListRoundTripsAsEmpty() =
        assertEquals(emptyList<Shortcut>(), ShortcutStore.fromJson(ShortcutStore.toJson(emptyList())))

    @Test
    fun defaultsAreTheThreeSpecSites() = assertEquals(
        listOf("https://m.youtube.com", "https://music.youtube.com", "https://www.google.com"),
        ShortcutStore.defaults().map { it.url },
    )

    @Test
    fun normalizeAddsHttpsAndTrims() {
        assertEquals("https://youtube.com", ShortcutStore.normalizeUrl("youtube.com"))
        assertEquals("https://m.youtube.com", ShortcutStore.normalizeUrl("  m.youtube.com  "))
        assertEquals("http://192.168.1.5:8080/x", ShortcutStore.normalizeUrl("http://192.168.1.5:8080/x"))
    }

    @Test
    fun normalizeRejectsGarbage() {
        assertNull(ShortcutStore.normalizeUrl("not a url"))
        assertNull(ShortcutStore.normalizeUrl(""))
        assertNull(ShortcutStore.normalizeUrl("javascript:alert(1)"))
    }

    @Test
    fun defaultsFetchTheirIconsAutomatically() =
        assertEquals(listOf(true, true, true), ShortcutStore.defaults().map { it.autoIcon })

    @Test
    fun olderSavedDefaultsWithoutTheFlagStillGetTheirIcon() {
        val legacy = """[{"id":"a","name":"YouTube","url":"https://m.youtube.com","bg":1},
            {"id":"b","name":"Mine","url":"https://example.com","bg":1}]"""
        assertEquals(listOf(true, false), ShortcutStore.fromJson(legacy).map { it.autoIcon })
    }

    @Test
    fun onlyIconlessAutoShortcutsAreFetched() {
        val list = listOf(
            Shortcut("a", "YouTube", "https://m.youtube.com", null, 1, autoIcon = true),
            Shortcut("b", "Google", "https://www.google.com", "g.png", 1, autoIcon = true),
            Shortcut("c", "Letter on purpose", "https://music.youtube.com", null, 1, autoIcon = false),
        )
        assertEquals(listOf("a"), ShortcutStore.needingAutoIcon(list).map { it.id })
    }

    @Test
    fun autoIconFlagRoundTrips() {
        val list = listOf(Shortcut("a", "X", "https://x.com", null, 1, autoIcon = false))
        assertEquals(list, ShortcutStore.fromJson(ShortcutStore.toJson(list)))
    }

    @Test
    fun letterForUsesUpToTwoWords() {
        assertEquals("YM", ShortcutStore.letterFor("YouTube Music"))
        assertEquals("G", ShortcutStore.letterFor("google"))
        assertEquals("?", ShortcutStore.letterFor("  "))
    }
}
