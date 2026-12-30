package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class HeavyFilmLoadControlTest {
    private val download = ParallelDownloadDataSource.Shared()

    /** Two hours: 157 GB of it is about 175 Mbps, 40 GB about 44. */
    private var fileBytes = 157_000_000_000L
        set(value) { field = value; download.largeFileBytes = value }
    private val film: Timeline = SinglePeriodTimeline(7_200_000_000L, true, false, false, null, MediaItem.EMPTY)
    private val usual = DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 70_000, 500, 4_000)
        .setTargetBufferBytes(80 * MB).setPrioritizeTimeOverSizeThresholds(false).build()
    private val control = HeavyFilmLoadControl(usual, download, 80 * MB).also { it.onPrepared(PlayerId.UNSET) }

    private fun starts(bufferedMs: Long, rebuffering: Boolean = false) =
        control.shouldStartPlayback(parameters(bufferedMs, rebuffering))

    private fun parameters(bufferedMs: Long, rebuffering: Boolean = false) =
        LoadControl.Parameters(
            PlayerId.UNSET, film, MediaSource.MediaPeriodId(film.getUidOfPeriod(0)), 0L, bufferedMs * 1_000, 1f,
            true, rebuffering, C.TIME_UNSET, C.TIME_UNSET
        )

    @Before fun heavy() { fileBytes = 157_000_000_000L }

    @Test
    fun `a very large film waits for a few seconds`() {
        assertEquals(listOf(false, false, true), listOf(starts(300), starts(3_900), starts(4_000)))
    }

    @Test
    fun `other films start after the usual half second`() {
        fileBytes = 0L
        assertEquals(listOf(false, true), listOf(starts(300), starts(600)))
    }

    @Test
    fun `a large file that is easy for its length starts after half a second too`() {
        fileBytes = 40_000_000_000L
        assertEquals(listOf(false, true), listOf(starts(300), starts(600)))
        fileBytes = 46_000_000_000L
        assertEquals(listOf(false, false, true), listOf(starts(300), starts(600), starts(4_000)))
    }

    @Test
    fun `what the download holds counts towards the player's memory`() {
        fileBytes = 0L
        val allocator = control.getAllocator(PlayerId.UNSET)
        repeat(50 * MB / allocator.individualAllocationLength) { allocator.allocate() }
        assertEquals(true, control.shouldContinueLoading(parameters(3_000)))
        fileBytes = 157_000_000_000L
        assertEquals(false, control.shouldContinueLoading(parameters(3_000)))
        // Full before the few seconds are there: start with what there is.
        assertEquals(true, starts(3_000))
        // Also after a stall in a heavy scene, or it would wait for ever.
        assertEquals(true, starts(3_000, rebuffering = true))
    }

    @Test
    fun `after a stall the usual rule applies`() {
        assertEquals(listOf(false, true), listOf(starts(2_600, rebuffering = true), starts(4_100, rebuffering = true)))
    }

    private companion object {
        const val MB = 1024 * 1024
    }

    @Test
    fun `a film that is held loads on and starts when it is let go`() {
        fileBytes = 0L
        var held = true
        val asked = ArrayList<Boolean>()
        var full = 0
        val holding = HeavyFilmLoadControl(usual, download, 80 * MB, { _, couldStart -> asked += couldStart; held }, { full++ })
        holding.onPrepared(PlayerId.UNSET)
        val allocator = holding.getAllocator(PlayerId.UNSET)
        assertEquals(true, holding.shouldContinueLoading(parameters(3_000)))
        assertEquals(0, full)
        // Without room for more it still says yes, or the film would start; whoever holds it stops the loading.
        repeat(90 * MB / allocator.individualAllocationLength) { allocator.allocate() }
        assertEquals(true, holding.shouldContinueLoading(parameters(3_000)))
        assertEquals(1, full)
        assertEquals(false, holding.shouldStartPlayback(parameters(3_000)))
        assertEquals(listOf(false, false, true), asked)
        held = false
        assertEquals(true, holding.shouldStartPlayback(parameters(3_000)))
        assertEquals(false, holding.shouldContinueLoading(parameters(25_000)))
    }
}
