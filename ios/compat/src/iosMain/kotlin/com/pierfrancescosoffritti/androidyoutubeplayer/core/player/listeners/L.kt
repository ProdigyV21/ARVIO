package com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
abstract class AbstractYouTubePlayerListener {
    open fun onReady(youTubePlayer: YouTubePlayer) {}
    open fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {}
    open fun onPlaybackQualityChange(youTubePlayer: YouTubePlayer, playbackQuality: PlayerConstants.PlaybackQuality) {}
    open fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {}
    open fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {}
    open fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {}
}
