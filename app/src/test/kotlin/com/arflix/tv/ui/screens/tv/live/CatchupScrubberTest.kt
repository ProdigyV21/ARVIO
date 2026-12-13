package com.arflix.tv.ui.screens.tv.live

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatchupScrubberTest {
    @Test fun stepsGrowWhileHeldAndReachAFortiethOfLongProgrammes() {
        val twoHours = 2 * 60 * 60_000L
        assertEquals(10_000L, catchupScrubStepMs(1, twoHours))
        assertEquals(30_000L, catchupScrubStepMs(4, twoHours))
        assertEquals(60_000L, catchupScrubStepMs(10, twoHours))
        assertEquals(180_000L, catchupScrubStepMs(20, twoHours))
        // Short programmes never jump less than two minutes once fast.
        assertEquals(120_000L, catchupScrubStepMs(20, 30 * 60_000L))
    }

    @Test fun targetStaysInsideTheAiredPart() {
        assertEquals(0L, catchupScrubTarget(5_000L, -1, 10_000L, 3_600_000L))
        assertEquals(3_599_000L, catchupScrubTarget(3_595_000L, 1, 30_000L, 3_600_000L))
        assertEquals(70_000L, catchupScrubTarget(40_000L, 1, 30_000L, 3_600_000L))
    }

    @Test fun remoteKeysScrubOnlyWhileControlsAreAway() {
        assertEquals(-1, catchupScrubKey(android.view.KeyEvent.KEYCODE_MEDIA_REWIND, controlsEngaged = true))
        assertEquals(1, catchupScrubKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, controlsEngaged = false))
        assertEquals(0, catchupScrubKey(android.view.KeyEvent.KEYCODE_DPAD_CENTER, controlsEngaged = false))
        assertNull(catchupScrubKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT, controlsEngaged = true))
        assertNull(catchupScrubKey(android.view.KeyEvent.KEYCODE_DPAD_UP, controlsEngaged = false))
    }

    @Test fun guideDaysStartAtTheFirstProgrammeOfEachDay() {
        val hour = 60 * 60_000L
        val day1 = LocalDate.of(2026, 11, 28).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val starts = listOf(day1 + 20 * hour, day1 + 23 * hour, day1 + 25 * hour, day1 + 49 * hour)
        val days = guideDaysOf(starts, ZoneOffset.UTC)
        assertEquals(listOf(0, 2, 3), days.map { it.firstIndex })
        assertEquals(LocalDate.of(2026, 11, 30), days.last().date)
    }
}
