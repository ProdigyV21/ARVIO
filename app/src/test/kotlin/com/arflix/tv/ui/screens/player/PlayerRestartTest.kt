package com.arflix.tv.ui.screens.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.arflix.tv.ui.screens.player.preview.SeekInteraction
import com.arflix.tv.ui.screens.player.preview.SeekPhase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Assert.assertEquals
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

    @Test fun `a player that loads or skips is held up, a paused one is not`() {
        fun heldUp(state: Int, plays: Boolean, seek: SeekInteraction = SeekInteraction(), started: Boolean = true, asks: Boolean = false, suppressed: Int = 0): Boolean {
            val player = player(state, failed = false)
            every { player.playWhenReady } returns plays
            every { player.playbackSuppressionReason } returns suppressed
            return player.isHeldUp(seek, started, asks)
        }
        val skip = SeekInteraction(phase = SeekPhase.Browsing, resumeAfterBrowse = true)
        for (state in listOf(Player.STATE_BUFFERING, Player.STATE_READY)) {
            assertEquals(true, heldUp(state, plays = true))
            assertEquals(false, heldUp(state, plays = false))
            assertEquals(true, heldUp(state, plays = false, seek = skip))
            assertEquals(false, heldUp(state, plays = false, seek = skip.copy(resumeAfterBrowse = false)))
        }
        assertEquals(false, heldUp(Player.STATE_READY, plays = true, suppressed = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS))
        assertEquals(true, heldUp(Player.STATE_IDLE, plays = false, started = false))
        for (state in listOf(Player.STATE_IDLE, Player.STATE_ENDED)) {
            assertEquals(true, heldUp(state, plays = true))
            assertEquals(false, heldUp(state, plays = false))
            assertEquals(false, heldUp(state, plays = true, asks = true))
        }
    }
}
