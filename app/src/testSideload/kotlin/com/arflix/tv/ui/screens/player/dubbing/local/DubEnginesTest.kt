package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.DubLanguage
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import com.arflix.tv.ui.screens.player.dubbing.languagesWithoutLocalDub
import org.junit.Assert.assertEquals
import org.junit.Test

class DubEnginesTest {
    private val hebrew = DubLanguage("he", "Hebrew")
    private val english = DubLanguage("en", "English")
    private val dutch = DubLanguage("nl", "Dutch")
    private val french = DubLanguage("fr", "French")

    private fun refused(filmLanguage: String?, vararg languages: DubLanguage) = languagesWithoutLocalDub(languages.toList(), filmLanguage, LocalDub.languages)

    @Test
    fun `languages the device speaks have both dubs, the free one first`() {
        assertEquals(listOf("he", "en", "es", "de", "it", "ru"), LocalDub.languages)
        for (code in LocalDub.languages) {
            assertEquals(listOf(DubEngine.LOCAL, DubEngine.GOOGLE), dubEngines(code, hasGoogle = true))
            assertEquals(listOf(DubEngine.LOCAL), dubEngines(code, hasGoogle = false))
        }
    }

    @Test
    fun `other languages have google's only`() {
        assertEquals(listOf(DubEngine.GOOGLE), dubEngines("fr", hasGoogle = true))
        assertEquals(emptyList<DubEngine>(), dubEngines("fr", hasGoogle = false))
    }

    @Test
    fun `there is nothing to download for them`() {
        assertEquals(DubModelState.Absent, LocalDub.model("fr").value)
        assertEquals(0, LocalDub.missingMb("fr"))
        assertEquals(listOf(true) + List(5) { false }, LocalDub.languages.map { LocalDub.missingMb(it) > 400 })
    }

    @Test
    fun `it is said when the device speaks neither language`() {
        assertEquals(listOf(dutch, french), refused("en", dutch, french))
        assertEquals(listOf(dutch), refused(null, dutch))
    }

    @Test
    fun `one language of the two is enough`() {
        assertEquals(emptyList<DubLanguage>(), refused("en", dutch, hebrew))
        assertEquals(emptyList<DubLanguage>(), refused("en", hebrew, dutch))
    }

    @Test
    fun `the language of the film itself does not count`() {
        assertEquals(listOf(dutch), refused("en-us", english, dutch))
        assertEquals(emptyList<DubLanguage>(), refused("en", english))
        assertEquals(emptyList<DubLanguage>(), refused("nl", dutch))
    }
}
