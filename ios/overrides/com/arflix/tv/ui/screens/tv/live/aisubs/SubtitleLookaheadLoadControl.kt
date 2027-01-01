package com.arflix.tv.ui.screens.tv.live.aisubs

import androidx.media3.exoplayer.LoadControl

/** Starts a channel with [requiredLookaheadUs] in hand, so that its subtitles are ready in time. */
internal class SubtitleLookaheadLoadControl(private val delegate: LoadControl) : LoadControl by delegate {
    @Volatile var requiredLookaheadUs: Long = 0L
    @Volatile var holding: Boolean = false
    @Volatile var lastBufferedUs: Long = 0L
    @Volatile var cappedByMemory: Boolean = false
    override fun holds(positionUs: Long, bufferedUs: Long): Boolean {
        lastBufferedUs = bufferedUs
        holding = requiredLookaheadUs > 0L && bufferedUs < requiredLookaheadUs && !cappedByMemory
        return holding || delegate.holds(positionUs, bufferedUs)
    }
}
