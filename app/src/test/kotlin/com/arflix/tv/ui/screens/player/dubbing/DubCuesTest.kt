package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Test

class DubCuesTest {
    private fun cue(startMs: Long, text: String?) = DubCue(startMs, startMs + 1_000, text)

    @Test
    fun `what the player has forgotten is still known`() {
        val cues = DubCues()
        cues.update("a", listOf(cue(1_000, "1"), cue(3_000, "2")))
        cues.update("a", listOf(cue(3_000, "2"), cue(5_000, "3")))
        cues.update("a", emptyList())
        assertEquals(listOf("1", "2", "3"), cues.after(0).map { it.text })
        assertEquals(listOf("2", "3"), cues.after(2_500).map { it.text })
    }

    @Test
    fun `other subtitles take the place of the ones before`() {
        val cues = DubCues()
        cues.update("a", listOf(cue(1_000, "1"), cue(3_000, "2")))
        cues.update("b", listOf(cue(1_200, "one")))
        assertEquals(listOf("one"), cues.after(0).map { it.text })
    }

    @Test
    fun `a translation takes the place of the wait for it`() {
        val cues = DubCues()
        cues.update("a", listOf(cue(1_000, null), cue(3_000, null)))
        cues.update("a", listOf(cue(1_000, "1"), cue(3_000, null)))
        assertEquals(listOf("1", null), cues.after(0).map { it.text })
    }

    @Test
    fun `hebrew is known by its letters`() {
        assertEquals(true, DubCues.areHebrew(listOf(cue(0, "מה שלומך, John"))))
        assertEquals(false, DubCues.areHebrew(listOf(cue(0, "Hello"))))
        assertEquals(null, DubCues.areHebrew(listOf(cue(0, null), cue(1_000, "..."))))
    }
}
