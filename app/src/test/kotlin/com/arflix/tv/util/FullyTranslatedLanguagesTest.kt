package com.arflix.tv.util

import com.arflix.tv.ui.screens.settings.TMDB_LANGUAGES
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullyTranslatedLanguagesTest {
    private val resources = File("src/main/res").takeIf { it.isDirectory } ?: File("app/src/main/res")
    private val stringName = Regex("""<string\s+name="(\w+)"(?![^>]*translatable="false")""")

    @Test fun languagesShownAsTranslatedReallyAre() {
        val base = keys("values")
        // Hebrew resources use Android's legacy code; European Portuguese falls back to values-pt.
        val folders = mapOf(
            "ar" to "ar", "de" to "de", "es" to "es", "fr" to "fr", "he" to "iw", "it" to "it", "nl" to "nl",
            "pl" to "pl", "pt" to "pt", "pt-BR" to "pt-rBR", "ru" to "ru", "tr" to "tr",
            "zh-CN" to "zh-rCN", "zh-TW" to "zh-rTW"
        )
        assertEquals(FULLY_TRANSLATED_LANGUAGES - "en", folders.keys.map { it.substringBefore('-') }.toSet())
        folders.forEach { (tag, folder) ->
            // New strings may wait for their translation; a language that is mostly English may not.
            val share = keys("values-$folder").count { it in base }.toDouble() / base.size
            assertTrue("$tag is only ${(share * 100).toInt()}% translated", share >= 0.9)
        }
    }

    @Test fun pickerListsTranslatedLanguagesFirst() {
        val translated = TMDB_LANGUAGES.map { hasTranslatedMenus(it.first) }
        assertEquals(translated.sortedDescending(), translated)
        assertTrue(hasTranslatedMenus("zh-TW"))
        assertFalse(hasTranslatedMenus("sv-SE"))
    }

    private fun keys(folder: String): Set<String> =
        File(resources, folder).listFiles { file -> file.extension == "xml" }.orEmpty()
            .flatMap { file -> stringName.findAll(file.readText()).map { it.groupValues[1] } }
            .toSet()
}
