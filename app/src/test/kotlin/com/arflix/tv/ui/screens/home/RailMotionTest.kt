package com.arflix.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RailMotionTest {
    private val frame = 1f / 60f
    private val step = 400f

    @Test fun aSinglePressLandsOnTheCardWithoutPassingIt() {
        val motion = RailMotion().apply { retarget(step, held = false, keepSpeed = false) }
        val path = List(24) { motion.advance(frame); motion.position }
        assertTrue("moves on the first frame", path.first() < step)
        assertTrue("never passes the card: $path", path.all { it >= 0f })
        assertTrue("never turns back: $path", path.zipWithNext().all { (a, b) -> b <= a })
        assertTrue("no frame covers more than a fifth", path.zipWithNext().all { (a, b) -> a - b <= step * 0.2f })
        assertTrue("at rest after 400 ms", motion.atRest)
    }

    @Test fun aHeldKeyCruisesAtOneSpeed() {
        val motion = RailMotion()
        val moved = mutableListOf<Float>()
        repeat(8) { press ->
            motion.retarget(motion.position + step, held = true, keepSpeed = press > 0)
            repeat(9) {
                val before = motion.position
                motion.advance(frame)
                moved += before - motion.position
            }
        }
        val cruising = moved.drop(27)
        val pace = step / 9f
        assertTrue("one steady speed: $cruising", cruising.all { abs(it - pace) < pace * 0.12f })
    }

    @Test fun releasingAHeldKeyEasesOutFromTheRunningSpeed() {
        val motion = RailMotion()
        repeat(4) { press ->
            motion.retarget(motion.position + step, held = true, keepSpeed = press > 0)
            repeat(9) { motion.advance(frame) }
        }
        val speed = abs(motion.velocity)
        motion.retarget(motion.position + step, held = false, keepSpeed = true)
        assertEquals("keeps its speed", speed, abs(motion.velocity), speed * 0.05f)
        repeat(30) { motion.advance(frame); assertTrue(motion.position >= -0.01f) }
        assertTrue(motion.atRest)
    }

    @Test fun aHeldRailStopsAtTheLastCard() {
        val motion = RailMotion().apply { retarget(-step, held = true, keepSpeed = false) }
        repeat(60) { motion.advance(frame); assertTrue(motion.position <= 0f) }
        assertTrue(motion.atRest)
    }

    @Test fun aNewDirectionTurnsTheRailAround() {
        val motion = RailMotion().apply { retarget(step, held = false, keepSpeed = false) }
        repeat(5) { motion.advance(frame) }
        motion.retarget(motion.position - step, held = false, keepSpeed = true)
        repeat(40) { motion.advance(frame) }
        assertTrue(motion.atRest)
    }
}
