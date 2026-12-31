package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import org.junit.Assert.assertEquals
import org.junit.Test

class DubEnginesTest {
    @Test
    fun `the google play version has no dub that downloads a model`() {
        assertEquals(listOf(DubEngine.GOOGLE), dubEngines("he", hasGoogle = true, isFastEnough = true))
        assertEquals(emptyList<DubEngine>(), dubEngines("he", hasGoogle = false, isFastEnough = true))
    }
}
