package com.arflix.tv.ui.screens.player.dubbing.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakingPaceTest {
    private val pace = SpeakingPace()

    /** Whether it was given up at any of these lines. [work]: seconds for a second of speech. */
    private fun isGivenUp(lines: Int, work: Double): Boolean = (1..lines).any {
        pace.add(spokenMs = 2_000, tookMs = (2_000 * work).toLong())
        pace.isHopeless
    }

    @Test
    fun `a box that needs five seconds for one is given up after two lines`() {
        assertFalse(isGivenUp(1, 5.0))
        assertTrue(isGivenUp(1, 5.0))
    }

    @Test
    fun `a slow start is forgiven`() {
        assertFalse(isGivenUp(1, 8.0))
        assertFalse(isGivenUp(5, 0.5))
        assertFalse(isGivenUp(1, 8.0))
    }

    @Test
    fun `a device that is just fast enough goes on`() {
        assertFalse(isGivenUp(200, 1.8))
    }
}
