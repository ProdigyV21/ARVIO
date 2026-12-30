package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.DubModelState
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import org.junit.Assert.assertEquals
import org.junit.Test

class DubEnginesTest {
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
}
