package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Starts a film that needs nearly all of the network with a few seconds in hand.
 *
 * The usual half second is gone before the connections have reached full speed, so a full 4K disc
 * copy showed its first picture and then stopped for several seconds. What counts is the size for
 * the length: a long film can be a large file and still be easy to keep up with. Those, and every
 * other film, start as before.
 */
@OptIn(UnstableApi::class)
internal class HeavyFilmLoadControl(
    private val delegate: LoadControl,
    private val download: ParallelDownloadDataSource.Shared,
    /** The player's own limit for what it reads ahead. */
    private val targetBufferBytes: Int,
    /** Whether the film at a position still waits for something else (its dub); told if it could start otherwise. */
    private val holdsFilm: (positionUs: Long, couldStart: Boolean) -> Boolean = { _, _ -> false },
    /** There is no room for more of a film that waits: what it waits for has to stop the loading. */
    private val onHeldFilmFull: () -> Unit = {},
) : LoadControl {
    private val period = Timeline.Period()

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        hasEnoughToStart(parameters) && !holdsFilm(parameters.playbackPositionUs, true)

    private fun hasEnoughToStart(parameters: LoadControl.Parameters): Boolean {
        noteDuration(parameters)
        // Full: no more is coming, so waiting any longer would never end.
        if (isMemoryFull(parameters)) return true
        if (!delegate.shouldStartPlayback(parameters)) return false
        if (parameters.rebuffering || parameters.bufferedDurationUs >= START_BUFFER_US || !download.isHeavy) return true
        // Nothing more is coming (end of the film, or the buffer is full): play what there is.
        return !delegate.shouldContinueLoading(parameters)
    }

    /** The download itself cannot know how long the film is. */
    private fun noteDuration(parameters: LoadControl.Parameters) {
        val index = parameters.timeline.getIndexOfPeriod(parameters.mediaPeriodId.periodUid)
        val durationUs =
            if (index == C.INDEX_UNSET) C.TIME_UNSET else parameters.timeline.getPeriod(index, period).durationUs
        download.durationUs = if (durationUs == C.TIME_UNSET) 0L else durationUs
    }

    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)
    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)
    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)
    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)
    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)
    override fun getBackBufferDurationUs(playerId: PlayerId): Long = delegate.getBackBufferDurationUs(playerId)
    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = delegate.retainBackBufferFromKeyframe(playerId)
    // What the download holds is read ahead too: together they stay within the player's limit.
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        noteDuration(parameters)
        // A player that stops loading starts playing, ready or not. What waits also slows the loading down.
        if (holdsFilm(parameters.playbackPositionUs, false)) {
            if (isAtLimit(parameters)) onHeldFilmFull()
            return true
        }
        return !isMemoryFull(parameters) && delegate.shouldContinueLoading(parameters)
    }

    private fun isMemoryFull(parameters: LoadControl.Parameters): Boolean =
        download.memoryBytes > 0 && isAtLimit(parameters)

    private fun isAtLimit(parameters: LoadControl.Parameters): Boolean {
        val limit = maxOf(targetBufferBytes - download.memoryBytes, targetBufferBytes / 2)
        return getAllocator(parameters.playerId).totalBytesAllocated >= limit
    }
    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    companion object {
        const val START_BUFFER_US = 4_000_000L
    }
}
