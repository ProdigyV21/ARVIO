package com.arflix.tv.ui.screens.player

import androidx.media3.common.Player
import com.arflix.tv.ui.screens.player.preview.SeekInteraction

/** An error leaves the player idle, where [Player.seekTo] and [Player.play] alone do nothing. */
internal fun Player.reloadAt(positionMs: Long, playWhenReady: Boolean) {
    seekTo(positionMs)
    prepare()
    this.playWhenReady = playWhenReady
}

/** Play, which after an error also loads the stream again. IPTV streams ([canReload] false) reopen themselves. */
internal fun Player.playOrReload(canReload: Boolean) {
    if (canReload && playbackState == Player.STATE_IDLE && playerError != null) prepare()
    play()
}

internal fun Player.togglePlayOrReload(canReload: Boolean) = if (isPlaying) pause() else playOrReload(canReload)

/** It stands still although nobody paused it: it loads, or the film goes on after the [seek] that holds it. */
internal fun Player.isHeldUp(seek: SeekInteraction, hasStarted: Boolean, asksUser: Boolean): Boolean = when (playbackState) {
    // It looks for a source or connects again; at the end the next episode follows or the player closes.
    Player.STATE_IDLE, Player.STATE_ENDED -> !asksUser && (!hasStarted || playWhenReady)
    // Suppressed: another app has the sound.
    else -> (if (seek.browsing) seek.resumeAfterBrowse else playWhenReady) &&
        playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
}
