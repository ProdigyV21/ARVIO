package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test
import org.objenesis.ObjenesisStd

/** How add-on subtitle language codes come out of the repository, before the player groups them. */
class StreamSubtitleLanguageTest {

    private val repository = ObjenesisStd().newInstance(StreamRepository::class.java)

    private fun normalize(lang: String?): String =
        StreamRepository::class.java.getDeclaredMethod("normalizeLanguageCode", String::class.java)
            .apply { isAccessible = true }
            .invoke(repository, lang) as String

    private fun label(lang: String, provider: String, id: String): String =
        StreamRepository::class.java.getDeclaredMethod(
            "buildSubtitleLabel", String::class.java, String::class.java, String::class.java, String::class.java
        ).apply { isAccessible = true }
            .invoke(repository, lang, null, provider, id) as String

    @Test
    fun `brazilian portuguese keeps its region`() {
        listOf("pob", "pb", "pt-BR", "pt_BR", "Brazilian Portuguese", "Portuguese (Brazil)")
            .forEach { assertEquals(it, "pt-br", normalize(it)) }
    }

    @Test
    fun `european portuguese and other regions stay base languages`() {
        assertEquals("pt", normalize("por"))
        assertEquals("pt", normalize("pt"))
        assertEquals("pt", normalize("pt-PT"))
        assertEquals("en", normalize("en-US"))
        assertEquals("zh", normalize("zh-CN"))
    }

    @Test
    fun `brazilian label names brazil`() {
        assertEquals("Portuguese (Brazil) - Subs 1", label("pob", "Addon", "Subs 1"))
        assertEquals("Portuguese - Subs 2", label("por", "Addon", "Subs 2"))
    }
}
