package com.arflix.tv.ui.screens.player

import androidx.media3.common.Player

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
