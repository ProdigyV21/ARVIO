package com.arflix.tv.ui.screens.tv.live.dubbing

import androidx.media3.exoplayer.LoadControl

/** Keeps a live channel that is dubbed far enough behind what is broadcast. */
internal class LiveDubLoadControl(
    private val delegate: LoadControl,
    private val targetBufferBytes: Int,
    private val isDubbing: () -> Boolean,
    private val holdsChannel: (positionUs: Long, couldStart: Boolean) -> Boolean,
    private val onHeldChannelFull: () -> Unit,
) : LoadControl by delegate {
    override fun holds(positionUs: Long, bufferedUs: Long): Boolean {
        if (!isDubbing()) return delegate.holds(positionUs, bufferedUs)
        val couldStart = bufferedUs >= LEAD_US
        return holdsChannel(positionUs, couldStart) || !couldStart
    }
    companion object {
        const val LEAD_US = 20_000_000L
        const val MOST_US = 60_000_000L
    }
}
