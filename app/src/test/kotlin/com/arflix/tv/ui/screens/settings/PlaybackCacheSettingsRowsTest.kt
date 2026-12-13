package com.arflix.tv.ui.screens.settings

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PlaybackCacheSettingsRowsTest {
    @Test
    fun `addon details has its own reachable playback slot`() {
        val playback = tvGeneralRowsForSection("playback")
        assertEquals(1, playback.count { it == 55 })
        assertTrue(playback.indexOf(55) > playback.indexOf(44))
        // Playback compatibility (60), then the storage overview, were appended after the cache actions.
        assertEquals(listOf(53, 54, 60, STORAGE_ROW), playback.takeLast(4))
    }

    @Test
    fun `seek thumbnails toggle has one playback slot while available`() {
        val playback = tvGeneralRowsForSection("playback")
        if (!com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE) {
            assertEquals(0, playback.count { it == SEEK_THUMBNAILS_ROW })
            return
        }
        assertEquals(1, playback.count { it == SEEK_THUMBNAILS_ROW })
        assertTrue(playback.indexOf(SEEK_THUMBNAILS_ROW) > playback.indexOf(55))
    }

    @Test
    fun `unified AI picker keeps live subtitle actions and playback retains the torrent toggle`() {
        assertEquals(listOf(28, 29, 30, 31) + LIVE_AI_SUBS_ROWS, tvGeneralRowsForSection("ai_subtitles"))
        assertEquals(1, tvGeneralRowsForSection("playback").count { it == P2P_TORRENTS_ROW })
    }

    @Test
    fun `cache actions do not reuse live AI subtitle actions`() {
        val playback = tvGeneralRowsForSection("playback")
        val ai = tvGeneralRowsForSection("ai_subtitles")
        // Playback compatibility (60), then the storage overview, were appended after the cache actions.
        assertEquals(listOf(53, 54, 60, STORAGE_ROW), playback.takeLast(4))
        assertTrue(ai.containsAll(LIVE_AI_SUBS_ROWS))
        val all = listOf("language", "subtitles", "ai_subtitles", "playback", "appearance", "profiles", "network")
            .flatMap(::tvGeneralRowsForSection)
        assertEquals(all.size, all.distinct().size)
    }
}
