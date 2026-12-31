package com.arflix.tv.ui.screens.player.dubbing.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakingPaceTest {
    private val pace = SpeakingPace(linesAtOnce = 1)

    /** Speaks a line of two seconds, a step at a time. True: it was given up. [work]: seconds for a second of speech. */
    private fun isGivenUp(work: Double): Boolean {
        val tookMs = (LINE_MS * work).toLong()
        for (step in 1..STEPS) if (pace.isHopeless(LINE_MS, tookMs * step / STEPS)) return true
        pace.onSpoken(LINE_MS, tookMs)
        return false
    }

    @Test
    fun `a box that needs five seconds for one is given up in its second line`() {
        assertFalse(isGivenUp(5.0))
        assertTrue(isGivenUp(5.0))
    }

    @Test
    fun `a line that was dropped before it was ready counts too`() {
        pace.onDropped(LINE_MS, tookMs = 60_000)
        assertTrue(isGivenUp(5.0))
    }

    @Test
    fun `a line that was dropped soon says nothing`() {
        repeat(20) { pace.onDropped(LINE_MS, tookMs = 1_000) }
        assertFalse(isGivenUp(5.0))
    }

    @Test
    fun `a box that needs a minute to open the voice is given up in its first line`() {
        pace.onOpened(tookMs = 60_000)
        assertTrue(isGivenUp(5.0))
    }

    @Test
    fun `a slow start is forgiven`() {
        pace.onOpened(tookMs = 12_000)
        assertFalse(isGivenUp(8.0))
        repeat(5) { assertFalse(isGivenUp(0.5)) }
        assertFalse(isGivenUp(8.0))
    }

    @Test
    fun `a device that is just fast enough goes on`() {
        pace.onOpened(tookMs = 40_000)
        repeat(200) { assertFalse(isGivenUp(1.8)) }
    }

    @Test
    fun `three lines at once may each take three times as long`() {
        val pace = SpeakingPace(linesAtOnce = 3)
        fun speak(work: Double): Boolean {
            val tookMs = (LINE_MS * 3 * work).toLong()
            return pace.isHopeless(LINE_MS, tookMs).also { pace.onSpoken(LINE_MS, tookMs) }
        }
        repeat(200) { assertFalse(speak(1.8)) }
        // Six at five seconds of work for one of speech: two rounds, twenty seconds.
        assertEquals(1, (1..6).indexOfFirst { speak(5.0) })
    }

    private companion object {
        const val LINE_MS = 2_000L
        const val STEPS = 8
    }
}
