package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DubGateTest {
    private var now = 0L
    private var ready = false
    private val gate = DubGate({ now }) { ready }

    @Test
    fun `the film waits for its dub and then goes on for good`() {
        assertFalse(gate.holds(5_000_000, couldStart = true))
        gate.arm()
        assertTrue(gate.holds(5_000_000, couldStart = false))
        assertTrue(gate.holds(5_000_000, couldStart = true))
        assertEquals(5_000_000L, gate.heldAtUs)
        ready = true
        assertFalse(gate.holds(5_000_000, couldStart = true))
        ready = false
        assertFalse(gate.holds(6_000_000, couldStart = true))
    }

    @Test
    fun `without an answer the film goes on by itself`() {
        gate.arm()
        // Loading the film itself does not count.
        now += 15_000
        assertTrue(gate.holds(0, couldStart = false))
        assertTrue(gate.holds(0, couldStart = true))
        now += DubGate.MAX_WAIT_MS + 1
        assertFalse(gate.holds(0, couldStart = true))
    }

    @Test
    fun `a film that waits is not loaded without end`() {
        assertFalse(gate.stopsLoading(500_000_000))
        gate.arm()
        assertFalse(gate.stopsLoading(500_000_000))
        gate.holds(100_000_000, couldStart = false)
        assertFalse(gate.stopsLoading(119_000_000))
        assertTrue(gate.stopsLoading(121_000_000))
        gate.onMemoryFull()
        assertTrue(gate.stopsLoading(102_000_000))
        gate.holds(100_004_000, couldStart = true)
        assertTrue(gate.stopsLoading(102_000_000))
        ready = true
        gate.holds(100_004_000, couldStart = true)
        assertFalse(gate.stopsLoading(500_000_000))
    }

    @Test
    fun `after a second jump the film loads in the new place though the memory was full in the old one`() {
        gate.arm()
        gate.holds(100_000_000, couldStart = false)
        gate.onMemoryFull()
        assertTrue(gate.stopsLoading(110_500_000))
        // Nothing was heard since the first jump, so the sound output has nothing to say about this one.
        gate.holds(110_000_000, couldStart = false)
        assertFalse(gate.stopsLoading(112_000_000))
    }

    @Test
    fun `however full the memory is the film can start`() {
        gate.arm()
        gate.holds(0, couldStart = false)
        gate.onMemoryFull()
        assertFalse(gate.stopsLoading(900_000))
        assertTrue(gate.stopsLoading(1_100_000))
    }

    @Test
    fun `a film that plays is stopped until its dub is there`() {
        assertFalse(gate.stopsFilm)
        gate.interrupt()
        assertTrue(gate.stopsFilm)
        assertTrue(gate.holds(5_000_000, couldStart = true))
        now += 4_000
        ready = true
        assertFalse(gate.holds(5_000_000, couldStart = true))
        assertFalse(gate.stopsFilm)
        assertFalse(gate.gaveUp)
    }

    @Test
    fun `it is not stopped again before there is a dub`() {
        gate.interrupt()
        assertTrue(gate.holds(0, couldStart = true))
        now += DubGate.MAX_WAIT_MS + 1
        assertFalse(gate.holds(0, couldStart = true))
        assertTrue(gate.gaveUp)
        gate.interrupt()
        assertFalse(gate.stopsFilm)
        gate.onDubbed()
        gate.interrupt()
        assertTrue(gate.stopsFilm)
    }

    @Test
    fun `a player that does not stop is left alone`() {
        gate.interrupt()
        now += 2_000
        gate.onPlaying()
        assertFalse(gate.stopsFilm)
        gate.interrupt()
        assertFalse(gate.stopsFilm)
        // Another place in the film is another chance.
        gate.arm()
        assertTrue(gate.isHolding)
        assertFalse(gate.stopsFilm)
    }

    @Test
    fun `a film that is stopped all the time is noticed`() {
        val pace = DubPace { now }
        repeat(6) {
            assertFalse(pace.isTooSlow())
            now += 40_000
        }
        now += 100_000
        repeat(3) {
            assertFalse(pace.isTooSlow())
            now += 15_000
        }
        assertTrue(pace.isTooSlow())
    }

    @Test
    fun `a dub that stays late is given up, but not for the time the film was paused`() {
        val pace = DubPace { now }
        fun play(seconds: Int, late: Boolean) = (1..seconds * 10).any {
            now += 100
            pace.isLateFor(60_000, late)
        }
        assertFalse(play(200, late = false))
        assertFalse(play(50, late = true))
        now += 3_600_000
        assertFalse(play(5, late = true))
        // Heard again for a moment, so it counts from the start.
        assertFalse(play(1, late = false))
        assertFalse(play(59, late = true))
        assertTrue(play(2, late = true))
        repeat(1_000) {
            now += 100
            assertFalse(pace.isLateFor(Long.MAX_VALUE, late = true))
        }
    }

    @Test
    fun `a film that is playing is not held`() {
        gate.arm()
        now += 200
        gate.onPlaying()
        assertTrue(gate.isHolding)
        now += 2_000
        gate.onPlaying()
        assertFalse(gate.isHolding)
    }
}
