package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.arflix.tv.util.NightAudio

/** Key of the night audio row in the Live TV audio list. */
internal const val LIVE_AUDIO_NIGHT = "night_audio"

/** The stream's audio tracks plus the night audio switch, which is always offered. */
internal fun withNightAudioOption(
    trackOptions: List<LiveTrackOption>,
    label: String,
    on: Boolean,
): List<LiveTrackOption> = trackOptions + LiveTrackOption(LIVE_AUDIO_NIGHT, label, selected = on)

/**
 * Keeps night audio on the Live TV player while [enabled]. The effect follows the player's audio
 * session, which changes when the audio output is rebuilt (channel or track change).
 */
@Composable
internal fun LiveNightAudioEffect(exoPlayer: ExoPlayer, enabled: Boolean) {
    var sessionId by remember(exoPlayer) { mutableIntStateOf(exoPlayer.audioSessionId) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                sessionId = audioSessionId
            }
        }
        exoPlayer.addListener(listener)
        sessionId = exoPlayer.audioSessionId
        onDispose { exoPlayer.removeListener(listener) }
    }
    DisposableEffect(enabled, sessionId) {
        val effect = if (enabled && sessionId != C.AUDIO_SESSION_ID_UNSET) NightAudio.attach(sessionId) else null
        onDispose {
            runCatching {
                effect?.enabled = false
                effect?.release()
            }
        }
    }
}
