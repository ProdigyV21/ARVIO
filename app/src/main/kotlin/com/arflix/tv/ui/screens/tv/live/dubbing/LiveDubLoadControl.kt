@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.tv.live.dubbing

import androidx.media3.common.Timeline
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Keeps a live channel that is dubbed far enough behind what is broadcast.
 *
 * A line can only be translated once it has been said, and a channel comes no faster than it plays.
 * So it starts, and goes on after every stop, with [LEAD_US] in hand and with its dub ready
 * ([holdsChannel]). Whenever the dub is late all the same, the channel waits and falls behind a
 * little further, until that is enough. Without a dub everything is [delegate]'s decision.
 */
internal class LiveDubLoadControl(
    private val delegate: LoadControl,
    /** The player's own limit for what it reads ahead. */
    private val targetBufferBytes: Int,
    private val isDubbing: () -> Boolean,
    /** Whether the channel at a position still waits for its dub; told if it could start otherwise. */
    private val holdsChannel: (positionUs: Long, couldStart: Boolean) -> Boolean,
    /** There is no room for more of a channel that waits: what it waits for has to stop the loading. */
    private val onHeldChannelFull: () -> Unit,
) : LoadControl {
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!isDubbing()) return delegate.shouldStartPlayback(parameters)
        val couldStart = isFull(parameters) ||
            (parameters.bufferedDurationUs >= LEAD_US && delegate.shouldStartPlayback(parameters))
        // Asked in any case, because the answer also tells the dub where the channel waits for it.
        return !holdsChannel(parameters.playbackPositionUs, couldStart) && couldStart
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (!isDubbing()) return delegate.shouldContinueLoading(parameters)
        // A player that stops loading starts playing, ready or not. What waits also slows the loading down.
        if (holdsChannel(parameters.playbackPositionUs, false)) {
            if (isFull(parameters)) onHeldChannelFull()
            return true
        }
        return !isFull(parameters) && parameters.bufferedDurationUs < MOST_US
    }

    private fun isFull(parameters: LoadControl.Parameters): Boolean =
        getAllocator(parameters.playerId).totalBytesAllocated >= targetBufferBytes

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
    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    companion object {
        /** The longest sentence (10 s), the time Google needs until it is spoken (5 to 7 s), and some to spare. */
        const val LEAD_US = 20_000_000L
        /** More than a channel ever falls behind, and as much of a recording as is any use to the dub. */
        const val MOST_US = 60_000_000L
    }
}
