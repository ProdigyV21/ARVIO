package com.arflix.tv.ui.screens.player

import com.arflix.tv.ui.screens.tv.live.buildLiveTvBufferProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackBufferSizeTest {
    private val mb = 1024 * 1024
    // A 2019 Shield: normal heap share 192 MB, large heap 512 MB; Auto ends at the 64 MB budget.
    private val shieldAuto = buildPlaybackBufferProfile(memoryClassMb = 192, isLowRamDevice = false, isTvDevice = true)
        .let { it.copy(targetBufferBytes = minOf(it.targetBufferBytes, 64 * mb)) }

    @Test fun autoKeepsTheAutomaticProfile() {
        assertEquals(shieldAuto, shieldAuto.withSize(PlaybackBufferSize.Auto, 512))
    }

    @Test fun largeAndMaximumGrowTheBufferWithinTheLargeHeap() {
        val large = shieldAuto.withSize(PlaybackBufferSize.Large, 512)
        val maximum = shieldAuto.withSize(PlaybackBufferSize.Maximum, 512)
        assertTrue(large.targetBufferBytes > shieldAuto.targetBufferBytes * 3)
        assertTrue(maximum.targetBufferBytes > large.targetBufferBytes)
        // The rest of the app keeps at least 40% of the heap.
        assertTrue(maximum.targetBufferBytes <= (512 - 204) * mb)
        assertTrue(maximum.maxBufferMs >= large.maxBufferMs)
        assertFalse(maximum.prioritizeTimeOverSizeThresholds)
    }

    @Test fun smallHeapsNeverShrinkTheAutomaticBuffer() {
        val tiny = shieldAuto.withSize(PlaybackBufferSize.Maximum, 128)
        assertTrue(tiny.targetBufferBytes >= shieldAuto.targetBufferBytes)
    }

    @Test fun largeLiveBufferDoublesTheWindow() {
        val auto = buildLiveTvBufferProfile(memoryClassMb = 192, isLowRamDevice = false)
        val large = auto.withSize(PlaybackBufferSize.Large, 512)
        assertEquals(60_000, large.maxBufferMs)
        assertTrue(large.targetBufferBytes > auto.targetBufferBytes)
    }
}
