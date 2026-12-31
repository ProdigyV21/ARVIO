package com.arflix.tv.ui.screens.tv.live.dubbing

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class LiveDubLoadControlTest {
    private var isDubbing = true
    private var isReady = true
    private val asked = ArrayList<Boolean>()
    private var full = 0
    private val channel: Timeline = SinglePeriodTimeline(C.TIME_UNSET, false, true, true, null, MediaItem.EMPTY)
    private val usual = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_000, 2_500)
        .setTargetBufferBytes(MOST_BYTES).setPrioritizeTimeOverSizeThresholds(false).build()
    private val control = LiveDubLoadControl(
        usual, MOST_BYTES, { isDubbing },
        holdsChannel = { _, couldStart -> asked += couldStart; !(couldStart && isReady) },
        onHeldChannelFull = { full++ },
    ).also { it.onPrepared(PlayerId.UNSET) }

    private fun parameters(bufferedMs: Long) = LoadControl.Parameters(
        PlayerId.UNSET, channel, MediaSource.MediaPeriodId(channel.getUidOfPeriod(0)), 0L, bufferedMs * 1_000, 1f,
        true, false, C.TIME_UNSET, C.TIME_UNSET,
    )

    private fun starts(bufferedMs: Long) = control.shouldStartPlayback(parameters(bufferedMs))
    private fun loads(bufferedMs: Long) = control.shouldContinueLoading(parameters(bufferedMs))
    private fun fill() = repeat(MOST_BYTES / control.getAllocator(PlayerId.UNSET).individualAllocationLength) {
        control.getAllocator(PlayerId.UNSET).allocate()
    }

    @Test
    fun `without a dub a channel starts as ever`() {
        isDubbing = false
        assertEquals(listOf(false, true), listOf(starts(500), starts(1_100)))
        assertEquals(listOf(true, true, false), listOf(loads(14_000), loads(29_000), loads(31_000)))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a dubbed channel starts some way behind and with its dub`() {
        assertEquals(listOf(false, false, true), listOf(starts(1_100), starts(19_000), starts(20_000)))
        assertEquals("the dub is told where the channel waits from the start", listOf(false, false, true), asked)
        isReady = false
        assertFalse(starts(25_000))
    }

    @Test
    fun `it is loaded beyond the usual half minute, as it may have fallen behind further`() {
        isReady = false
        assertTrue("while it waits", loads(90_000))
        assertEquals(0, full)
        val playing = LiveDubLoadControl(usual, MOST_BYTES, { true }, { _, _ -> false }, {})
        assertEquals(listOf(true, false), listOf(35_000L, 61_000L).map { playing.shouldContinueLoading(parameters(it)) })
    }

    @Test
    fun `where there is no room for so much it starts with less`() {
        fill()
        assertTrue(starts(9_000))
        isReady = false
        assertFalse(starts(9_000))
        assertTrue(loads(9_000))
        assertEquals(1, full)
        val playing = LiveDubLoadControl(usual, MOST_BYTES, { true }, { _, _ -> false }, {})
        assertFalse(playing.shouldContinueLoading(parameters(9_000)))
    }

    private companion object {
        const val MOST_BYTES = 4 * 1024 * 1024
    }
}
