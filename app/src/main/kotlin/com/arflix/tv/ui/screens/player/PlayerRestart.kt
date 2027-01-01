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
internal fun Player.isHeldUp(seek: SeekInteraction, looksForSource: Boolean): Boolean = when (playbackState) {
    Player.STATE_IDLE -> looksForSource
    Player.STATE_ENDED -> false
    // Suppressed: another app has the sound.
    else -> (if (seek.browsing) seek.resumeAfterBrowse else playWhenReady) &&
        playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
}
