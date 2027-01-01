@file:Suppress("unused", "UNUSED_PARAMETER")
package com.pierfrancescosoffritti.androidyoutubeplayer.core.player

object PlayerConstants {
    enum class PlayerState { UNKNOWN, UNSTARTED, ENDED, PLAYING, PAUSED, BUFFERING, VIDEO_CUED }
    enum class PlaybackQuality { UNKNOWN, SMALL, MEDIUM, LARGE, HD720, HD1080, HIGH_RES, DEFAULT }
    enum class PlayerError { UNKNOWN, INVALID_PARAMETER_IN_REQUEST, HTML_5_PLAYER, VIDEO_NOT_FOUND, VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER }
}
interface YouTubePlayer { fun loadVideo(id: String, at: Float); fun cueVideo(id: String, at: Float); fun play(); fun pause(); fun mute(); fun unMute(); fun setVolume(volumePercent: Int); fun seekTo(time: Float) }
