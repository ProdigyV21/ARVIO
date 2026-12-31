package com.arflix.tv.ui.screens.tv.live.dubbing

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LiveDubbingSetupsTest {
    @Test
    fun `a channel is dubbed by Google only, into the subtitle languages`() {
        val setups = liveDubbingSetups("key", "Hebrew", "Spanish", Locale.ENGLISH)
        assertEquals(listOf("he" to "Hebrew", "es" to "Spanish"), setups.map { it.languageCode to it.languageName })
        assertTrue(setups.all { it.engine == DubEngine.GOOGLE && it.apiKey == "key" })
        assertEquals(listOf("French"), liveDubbingSetups("key", "Off", "", Locale.FRENCH).map { it.languageName })
    }

    @Test
    fun `without a key there is nothing to offer`() {
        assertTrue(liveDubbingSetups("", "Hebrew", "", Locale.ENGLISH).isEmpty())
    }
}
