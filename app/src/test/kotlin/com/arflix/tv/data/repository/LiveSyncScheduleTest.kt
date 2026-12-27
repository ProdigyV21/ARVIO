package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSyncScheduleTest {
    private var now = 1_000_000L
    private val schedule = LiveSyncSchedule { now }

    private fun read(tookMs: Long = 0L) {
        schedule.readStarted()
        now += tookMs
        schedule.readEnded()
    }

    @Test fun `nothing is read without a change`() = assertNull(schedule.delayMs())

    @Test fun `the first change is read almost at once`() {
        schedule.request(isProgress = false)
        assertEquals(LiveSyncSchedule.SETTLE_MS, schedule.delayMs())
        now += LiveSyncSchedule.SETTLE_MS
        assertEquals(0L, schedule.delayMs())
    }

    @Test fun `a burst does not push the read away`() {
        schedule.request(isProgress = false)
        now += 200
        schedule.request(isProgress = false)
        assertEquals(LiveSyncSchedule.SETTLE_MS - 200, schedule.delayMs())
    }

    @Test fun `changes keep some distance, and one during a read gets its own`() {
        schedule.request(isProgress = false)
        schedule.readStarted()
        schedule.request(isProgress = false)
        schedule.readEnded()
        assertEquals(LiveSyncSchedule.GAP_MS, schedule.delayMs())
        now += LiveSyncSchedule.GAP_MS
        assertEquals(0L, schedule.delayMs())
        read()
        assertNull(schedule.delayMs())
    }

    @Test fun `progress waits longer unless something else changed too`() {
        schedule.request(isProgress = true)
        read()
        schedule.request(isProgress = true)
        assertEquals(LiveSyncSchedule.PROGRESS_GAP_MS, schedule.delayMs())
        schedule.request(isProgress = false)
        assertEquals(LiveSyncSchedule.GAP_MS, schedule.delayMs())
        schedule.request(isProgress = true)
        assertEquals(LiveSyncSchedule.GAP_MS, schedule.delayMs())
    }

    @Test fun `a device that never stops saving is slowed down, and only for a while`() {
        repeat(LiveSyncSchedule.BUSY_READS) {
            schedule.request(isProgress = false)
            now += LiveSyncSchedule.GAP_MS
            read()
        }
        schedule.request(isProgress = false)
        assertEquals(LiveSyncSchedule.BUSY_GAP_MS, schedule.delayMs())
        now += LiveSyncSchedule.BUSY_WINDOW_MS
        read()
        schedule.request(isProgress = false)
        assertTrue(schedule.delayMs()!! <= LiveSyncSchedule.GAP_MS)
    }

    @Test fun `clearing forgets what was waiting`() {
        schedule.request(isProgress = false)
        schedule.clear()
        assertNull(schedule.delayMs())
    }
}
