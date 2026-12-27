package com.arflix.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindSettingTest {
    private val settings = listOf(
        FindableSetting("size", "Subtitle Size", "Language & Subtitles", about = "How large the text is"),
        FindableSetting("default", "Default Subtitle", "Language & Subtitles"),
        FindableSetting("server", "Home Server", "Sources", alsoCalled = "plex jellyfin"),
        FindableSetting("delay", "Délai de la bande-annonce", "Lecture"),
        FindableSetting("font", "字幕字体", "语言和字幕"),
        FindableSetting("turkish", "Işık", "Arayüz"),
    )

    private fun ids(query: String) = findSettings(query, settings).map { it.id }

    @Test fun aNameThatStartsWithTheWordComesFirst() {
        assertEquals(listOf("size", "default"), ids("sub"))
        assertEquals(listOf("size", "default"), ids("  SUBTITLE  "))
    }

    @Test fun everyWordHasToFit() {
        assertEquals(listOf("size"), ids("subtitle siz"))
        assertTrue(ids("subtitle plex").isEmpty())
    }

    @Test fun otherNamesAndTheExplanationCountToo() {
        assertEquals(listOf("server"), ids("plex"))
        assertEquals(listOf("size"), ids("large"))
    }

    @Test fun accentsAndChineseAreFound() {
        assertEquals(listOf("delay"), ids("delai"))
        assertEquals(listOf("font"), ids("字体"))
        assertEquals(listOf("turkish"), ids("isik"))
    }

    @Test fun nothingTypedFindsNothing() {
        assertTrue(ids("  - ").isEmpty())
    }
}
