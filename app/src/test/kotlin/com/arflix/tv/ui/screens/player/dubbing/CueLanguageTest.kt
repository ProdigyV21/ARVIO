package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Test

class CueLanguageTest {
    private fun isIn(code: String, tag: String, vararg texts: String?) =
        CueLanguage.isIn(code, texts.mapIndexed { i, text -> DubCue(i * 1_000L, i * 1_000L + 900, text) }, tag)

    @Test
    fun `hebrew is known by its letters, whatever the track says`() {
        assertEquals(true, isIn("he", "", "מה שלומך, John"))
        assertEquals(true, isIn("he", "en", "מה שלומך?"))
        assertEquals(false, isIn("he", "he", "Hello"))
    }

    @Test
    fun `nothing is known before there are words`() {
        assertEquals(null, isIn("he", "he", null, "..."))
        assertEquals(null, isIn("de", "de"))
    }

    @Test
    fun `languages with the same letters are told apart by what the track says`() {
        assertEquals(true, isIn("de", "de", "Hello"))
        assertEquals(true, isIn("es", "es-419", "Hola"))
        assertEquals(false, isIn("de", "en", "Wo ist sie?"))
        assertEquals(false, isIn("de", "de", "מה שלומך?"))
        assertEquals(false, isIn("ru", "uk", "Привіт"))
    }

    @Test
    fun `a track that says nothing is known by its small words`() {
        val lines = mapOf(
            "en" to "I told you, it was not me.",
            "de" to "Ich hab es dir gesagt, das war ich nicht.",
            "es" to "Te lo dije, no fue mi culpa y ya está.",
            "it" to "Te l'ho detto, non sono stato io, che cosa vuoi?",
            "fr" to "Je te l'ai dit, ce n'est pas moi, tu sais.",
            "nl" to "Ik heb het je gezegd, dat was ik niet.",
            "pt" to "Eu te disse, não fui eu, você sabe.",
        )
        for ((written, line) in lines) for (asked in listOf("en", "de", "es", "it")) {
            assertEquals("$asked: $line", written == asked, isIn(asked, "", line))
        }
    }

    @Test
    fun `russian is not taken for its neighbours`() {
        assertEquals(true, isIn("ru", "", "Я же говорил тебе."))
        assertEquals(false, isIn("ru", "", "Я ж тобі казав, її тут немає."))
    }
}
