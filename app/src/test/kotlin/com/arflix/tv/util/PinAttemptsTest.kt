package com.arflix.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinAttemptsTest {
    private var clock = 1_000L
    private var saved = PinAttempts.Saved()
    private val stored = PinUtil.hashPin("1234")
    private fun attempts() = PinAttempts(now = { clock }, load = { saved }, save = { saved = it })

    private fun PinAttempts.fail(times: Int) = repeat(times) { assertFalse(check("0000", stored)) }

    @Test fun `five wrong tries wait half a minute, also for the right PIN`() {
        val attempts = attempts()
        attempts.fail(4)
        assertEquals(0, attempts.secondsLeft())
        attempts.fail(1)
        assertEquals(30, attempts.secondsLeft())
        assertFalse(attempts.check("1234", stored))
        clock += 30_000L
        assertEquals(0, attempts.secondsLeft())
        assertTrue(attempts.check("1234", stored))
        assertTrue(saved.wrong.isEmpty())
    }

    @Test fun `the wait doubles and stops growing at eight minutes`() {
        val attempts = attempts()
        val waits = (1..7).map {
            attempts.fail(5)
            attempts.secondsLeft().also { clock += it * 1000L }
        }
        assertEquals(listOf(30, 60, 120, 240, 480, 480, 480), waits)
    }

    @Test fun `tries during the wait do not count`() {
        val attempts = attempts()
        attempts.fail(5)
        attempts.fail(20)
        assertEquals(5, saved.wrong[stored])
    }

    @Test fun `opening another profile or restarting does not start over`() {
        val own = PinUtil.hashPin("4321")
        attempts().fail(4)
        val restarted = attempts()
        assertTrue(restarted.check("4321", own))
        restarted.fail(1)
        assertEquals(30, restarted.secondsLeft())
    }

    @Test fun `restarting the app does not end the wait`() {
        attempts().fail(5)
        clock += 16_000L
        val restarted = attempts()
        assertEquals(14, restarted.secondsLeft())
        assertFalse(restarted.check("1234", stored))
        clock += 14_000L
        assertTrue(restarted.check("1234", stored))
    }

    @Test fun `a clock that was set back does not make the wait endless`() {
        clock = 1_000_000_000L
        attempts().fail(5)
        clock = 1_000L
        assertEquals(480, attempts().secondsLeft())
    }

    @Test fun `an older PIN of five digits is not counted as wrong`() {
        val long = PinUtil.hashPin("12345")
        val attempts = attempts()
        assertFalse(attempts.check("1234", long))
        assertFalse(attempts.checkLonger("12340", long))
        assertTrue(attempts.checkLonger("12345", long))
        assertTrue(saved.wrong.isEmpty())
    }

    @Test fun `a new PIN after signing in ends the wait`() {
        val attempts = attempts()
        attempts.fail(5)
        attempts.clear(stored)
        assertEquals(0, attempts.secondsLeft())
    }
}
