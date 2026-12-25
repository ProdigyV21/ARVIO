package com.arflix.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleLanguageOrderTest {
    private fun sorted(order: List<String>, vararg groups: String) =
        groups.sortedWith(compareBy({ subtitleLanguageRank(it, order) }, { it }))

    @Test fun ownLanguageComesFirstWithoutASubtitleSetting() {
        val order = subtitleLanguageOrder("", "", appLanguage = "nl-NL", deviceLanguage = "en-US")
        assertEquals(
            listOf("Dutch", "English", "Albanian", "Arabic", "Unknown"),
            sorted(order, "Unknown", "Albanian", "English", "Arabic", "Dutch"),
        )
    }

    @Test fun theSubtitleSettingsWinFromTheAppLanguage() {
        val order = subtitleLanguageOrder("French", "German", appLanguage = "nl-NL", deviceLanguage = "nl-NL")
        assertEquals(listOf("French", "German", "Dutch", "Albanian"), sorted(order, "Albanian", "Dutch", "German", "French"))
    }

    @Test fun aRegionAlsoMatchesTheLanguageWithoutOne() {
        val order = subtitleLanguageOrder("", "", appLanguage = "pt-BR", deviceLanguage = "")
        assertEquals(listOf("Portuguese (Brazil)", "Portuguese", "Albanian"), sorted(order, "Albanian", "Portuguese", "Portuguese (Brazil)"))
    }
}
