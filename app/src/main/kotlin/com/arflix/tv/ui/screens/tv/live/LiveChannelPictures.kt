package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.ui.components.KeepChannelPictures

private const val FIRST_LIVE_PICTURE_MS = 5_000L
private const val LIVE_PICTURE_EVERY_MS = 5 * 60_000L

/** The view the Live TV player draws in, for [LiveChannelPictures]. */
internal class LivePlayerViewHolder { var view: PlayerView? = null }

/** A picture on Home stays visible to everyone, so channels behind a PIN and adult ones keep none. */
internal fun keepsChannelPicture(channel: IptvChannel, lockedGroups: Set<String>): Boolean =
    !isAdultGroup(channel.group, channel.name) && !isRestrictedPlaylistGroup(channel, lockedGroups)

/** Keeps the last picture of a favorite channel for its card on Home. */
@Composable
internal fun LiveChannelPictures(
    player: ExoPlayer,
    holder: LivePlayerViewHolder,
    channel: IptvChannel?,
    favorites: Set<String>,
    lockedGroups: Set<String>,
    isLive: Boolean,
) {
    val channelId = channel?.takeIf { isLive && it.id in favorites && keepsChannelPicture(it, lockedGroups) }?.id
    KeepChannelPictures(player, channelId, FIRST_LIVE_PICTURE_MS, LIVE_PICTURE_EVERY_MS) { holder.view }
}
