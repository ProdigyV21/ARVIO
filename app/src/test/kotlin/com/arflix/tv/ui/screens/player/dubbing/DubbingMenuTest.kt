package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DubbingMenuTest {
    private val device = Locale.forLanguageTag("fr-CA")

    @Test
    fun `both subtitle languages are offered, the preferred one first`() {
        assertEquals(listOf("he", "es"), dubbingLanguages("Hebrew", "Spanish", device))
        assertEquals(listOf("pt-br", "gujarati"), dubbingLanguages("Portuguese (Brazil)", "Gujarati", device))
    }

    @Test
    fun `one language is offered once`() {
        assertEquals(listOf("de"), dubbingLanguages("German", "", device))
        assertEquals(listOf("de"), dubbingLanguages("", "German", device))
        assertEquals(listOf("he"), dubbingLanguages("Hebrew", "iw", device))
    }

    @Test
    fun `without a subtitle language it is the one of the device`() {
        assertEquals(listOf("fr"), dubbingLanguages("", "", device))
        assertEquals(listOf("fr"), dubbingLanguages("Forced", "", device))
        assertEquals(listOf("es"), dubbingLanguages("Forced", "Spanish", device))
        assertEquals(listOf("he"), dubbingLanguages("", "", Locale("iw", "IL")))
    }

    @Test
    fun `Google's dub is offered to everybody, into any language`() {
        assertEquals(listOf(DubEngine.GOOGLE_FREE), dubEngines("he", hasLocal = false))
        assertEquals(listOf(DubEngine.GOOGLE_FREE), dubEngines("fr", hasLocal = true))
    }

    @Test
    fun `the Google dub asks for its key`() {
        fun setup(engine: DubEngine, key: String) = DubbingSetup(engine, key, "he", "Hebrew", "", "")
        assertTrue(setup(DubEngine.GOOGLE_FREE, "").needsKey)
        assertFalse(setup(DubEngine.GOOGLE_FREE, "free").needsKey)
        assertFalse(setup(DubEngine.LOCAL, "").needsKey)
    }

    @Test
    fun `OK does what the row says, and nothing beside the rows`() {
        val chosen = ArrayList<String>()
        fun row(name: String, isOn: Boolean = false) = DubbingMenu.Row(name, "", isOn, isAction = false) { chosen += name }
        val menu = DubbingMenu(listOf(row("one"), row("two", isOn = true)))
        for (index in -1..2) menu.choose(index)
        assertEquals(listOf("one", "two"), chosen)
        assertEquals(true, menu.isOn)
    }

    @Test
    fun `there is nothing to dub into the language the film is in`() {
        assertTrue(isSpokenIn("en", "en"))
        assertTrue(isSpokenIn("en-us", "en"))
        assertFalse(isSpokenIn("en", "he"))
        assertFalse(isSpokenIn(null, "en"))
    }
}
