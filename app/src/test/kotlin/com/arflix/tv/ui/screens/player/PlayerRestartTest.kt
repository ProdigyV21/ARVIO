package com.arflix.tv.ui.screens.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test

class PlayerRestartTest {
    private fun player(state: Int, failed: Boolean, playing: Boolean = false) = mockk<Player>(relaxed = true) {
        every { playbackState } returns state
        every { playerError } returns if (failed) mockk<PlaybackException>() else null
        every { isPlaying } returns playing
    }

    @Test fun `play after an error loads the stream again`() {
        val player = player(Player.STATE_IDLE, failed = true)
        player.togglePlayOrReload(canReload = true)
        verifyOrder { player.prepare(); player.play() }
    }

    @Test fun `play without an error only plays`() {
        for (state in listOf(Player.STATE_READY, Player.STATE_BUFFERING, Player.STATE_IDLE)) {
            val player = player(state, failed = false)
            player.togglePlayOrReload(canReload = true)
            verify(exactly = 0) { player.prepare() }
            verify { player.play() }
        }
    }

    @Test fun `an IPTV stream is not opened a second time`() {
        val player = player(Player.STATE_IDLE, failed = true)
        player.playOrReload(canReload = false)
        verify(exactly = 0) { player.prepare() }
    }

    @Test fun `a playing movie pauses`() {
        val player = player(Player.STATE_READY, failed = false, playing = true)
        player.togglePlayOrReload(canReload = true)
        verify { player.pause() }
        verify(exactly = 0) { player.play() }
    }

    @Test fun `recovery prepares the player, a seek alone leaves it dead`() {
        val player = player(Player.STATE_IDLE, failed = true)
        player.reloadAt(90_000L, playWhenReady = true)
        verifyOrder { player.seekTo(90_000L); player.prepare(); player.playWhenReady = true }
    }
}
