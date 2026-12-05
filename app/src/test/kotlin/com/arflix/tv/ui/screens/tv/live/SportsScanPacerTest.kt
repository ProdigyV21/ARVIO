package com.arflix.tv.ui.screens.tv.live

import android.os.Process
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsScanPacerTest {
    private var now = 10_000L
    private val pacer = SportsScanPacer { now }

    @Test fun onScreenScanRunsAtNormalPriorityAndNeverWaits() {
        pacer.sportsOnScreen = true
        pacer.noteKey()
        assertEquals(Process.THREAD_PRIORITY_DEFAULT, pacer.wantedPriority())
        assertEquals(0L, pacer.settleRemainingMs())
    }

    @Test fun offScreenScanDropsToBackgroundPriority() {
        pacer.sportsOnScreen = false
        assertTrue(pacer.wantedPriority() >= Process.THREAD_PRIORITY_BACKGROUND)
    }

    @Test fun offScreenScanWaitsWhileKeysArrive() {
        pacer.sportsOnScreen = false
        assertEquals(0L, pacer.settleRemainingMs())
        pacer.noteKey()
        now += 200L
        assertEquals(SportsScanPacer.INPUT_QUIET_MS - 200L, pacer.settleRemainingMs())
        now += SportsScanPacer.INPUT_QUIET_MS
        assertEquals(0L, pacer.settleRemainingMs())
    }

    @Test fun openingSportsReleasesTheWaitAtOnce() {
        pacer.sportsOnScreen = false
        pacer.noteKey()
        assertTrue(pacer.settleRemainingMs() > 0L)
        pacer.sportsOnScreen = true
        assertEquals(0L, pacer.settleRemainingMs())
    }
}
