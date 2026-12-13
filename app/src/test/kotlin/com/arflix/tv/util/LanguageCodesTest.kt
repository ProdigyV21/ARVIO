package com.arflix.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageCodesTest {

    @Test
    fun `brazilian codes and labels stay brazilian`() {
        listOf(
            "pt-BR", "pt_BR", "ptbr", "pob", "pb",
            "Portuguese (Brazil)", "Portuguese (Brazil) - OpenSubtitles", "Brazilian Portuguese"
        ).forEach { assertEquals(it, "pt-br", normalizeLanguageCode(it)) }
    }

    @Test
    fun `european portuguese stays plain`() {
        listOf("pt", "por", "Portuguese", "Portuguese - OpenSubtitles")
            .forEach { assertEquals(it, "pt", normalizeLanguageCode(it)) }
    }

    @Test
    fun `brazilian viewer gets brazilian subtitles only`() {
        assertTrue(subtitleLanguageServes("pt-br", "pt-br"))
        assertFalse(subtitleLanguageServes("pt", "pt-br"))
    }

    @Test
    fun `portuguese viewer still gets brazilian subtitles`() {
        assertTrue(subtitleLanguageServes("pt", "pt"))
        assertTrue(subtitleLanguageServes("pt-br", "pt"))
    }

    @Test
    fun `other languages never match`() {
        assertFalse(subtitleLanguageServes("pt-br", "en"))
        assertFalse(subtitleLanguageServes("es", "en"))
        assertFalse(subtitleLanguageServes("pt", ""))
    }
}
