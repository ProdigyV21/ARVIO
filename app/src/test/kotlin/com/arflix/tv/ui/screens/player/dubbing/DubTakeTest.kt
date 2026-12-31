package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DubTakeTest {
    /** A tone for each positive number of seconds, silence for each negative one. */
    private fun sound(vararg seconds: Double): ShortArray = seconds.flatMap { part ->
        List((abs(part) * DubTimeline.RATE).toInt()) { if (part > 0) (8_000 * sin(2 * PI * 200 * it / DubTimeline.RATE)).toInt().toShort() else 0 }
    }.toShortArray()

    private fun ShortArray.seconds() = size.toDouble() / DubTimeline.RATE

    @Test
    fun `the silence around a line is cut and its pauses stay when there is room`() {
        val take = DubTake(sound(-0.5, 1.0, -0.6, 1.0, -0.8))
        assertEquals(2.6, take.fit(5_000_000).seconds(), 0.15)
    }

    @Test
    fun `without room first the pauses become shorter`() {
        val line = DubTake(sound(-0.5, 1.0, -0.6, 1.0, -0.8)).fit(2_400_000)
        assertEquals(2.16, line.seconds(), 0.15)
    }

    @Test
    fun `then it is spoken faster, but never too fast`() {
        val take = DubTake(sound(-0.2, 3.0, -0.2))
        assertEquals(2.6, take.fit(2_600_000).seconds(), 0.1)
        assertEquals(3.1 / DubTake.MAX_SPEED, take.fit(1_000_000).seconds(), 0.1)
    }

    @Test
    fun `a line begins and ends softly`() {
        val line = DubTake(sound(1.0)).fit(5_000_000)
        assertEquals(0, line.first().toInt())
        assertEquals(0, line.last().toInt())
        assertTrue((1 until line.size).maxOf { abs(line[it] - line[it - 1]) } < 1_000)
    }

    @Test
    fun `its loudness is that of the voice alone`() {
        assertEquals(DubTake(sound(2.0)).level, DubTake(sound(-3.0, 2.0, -3.0)).level, 0.002f)
    }

    @Test
    fun `a line cut short or with more in it is noticed`() {
        val text = "a".repeat(39)
        assertTrue(DubTake(sound(-0.3, 3.8, -0.3)).says(text))
        assertFalse(DubTake(sound(-0.3, 1.0, -0.3)).says(text))
        assertFalse(DubTake(sound(-0.3, 14.0)).says(text))
        assertTrue(DubTake(sound(0.3)).says("כן."))
        assertFalse(DubTake(sound(-2.0)).says("כן."))
        assertFalse(DubTake(ShortArray(0)).says("כן."))
        assertEquals(0, DubTake(ShortArray(0)).fit(1_000_000).size)
    }
}
