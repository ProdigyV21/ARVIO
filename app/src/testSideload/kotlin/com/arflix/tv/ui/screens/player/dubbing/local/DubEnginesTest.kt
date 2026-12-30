package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import org.junit.Assert.assertEquals
import org.junit.Test

class DubEnginesTest {
    @Test
    fun `hebrew has both dubs, the free one first`() {
        assertEquals(listOf(DubEngine.LOCAL, DubEngine.GOOGLE), dubEngines("he", hasGoogle = true))
        assertEquals(listOf(DubEngine.LOCAL), dubEngines("he", hasGoogle = false))
    }

    @Test
    fun `other languages have google's only`() {
        assertEquals(listOf(DubEngine.GOOGLE), dubEngines("fr", hasGoogle = true))
        assertEquals(emptyList<DubEngine>(), dubEngines("fr", hasGoogle = false))
    }
}
