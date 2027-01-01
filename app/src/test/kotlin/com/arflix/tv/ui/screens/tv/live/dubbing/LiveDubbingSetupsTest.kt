package com.arflix.tv.ui.screens.tv.live.dubbing

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LiveDubbingSetupsTest {
    @Test
    fun `a channel is dubbed by Google into the subtitle languages, with the key of dubbing`() {
        val setups = liveDubbingSetups("dub", "Hebrew", "Spanish", Locale.ENGLISH)
        assertEquals(
            listOf(
                Triple("he", DubEngine.GOOGLE_FREE, "dub"),
                Triple("es", DubEngine.GOOGLE_FREE, "dub"),
            ),
            setups.map { Triple(it.languageCode, it.engine, it.apiKey) },
        )
        assertEquals(2, setups.map { it.key }.toSet().size)
        assertEquals("Hebrew", setups[0].languageName)
        assertEquals("French", liveDubbingSetups("dub", "Off", "", Locale.FRENCH)[0].languageName)
    }

    @Test
    fun `without a key the dub is offered too, and asks for one`() {
        assertTrue(liveDubbingSetups("", "Hebrew", "", Locale.ENGLISH).single().needsKey)
        assertFalse(liveDubbingSetups("dub", "Hebrew", "", Locale.ENGLISH).single().needsKey)
    }
}
