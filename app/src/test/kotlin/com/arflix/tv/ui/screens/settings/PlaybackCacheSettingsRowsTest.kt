package com.arflix.tv.ui.screens.settings

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val playback = tvGeneralRowsForSection(PLAYBACK_MORE_SECTION)
        assertEquals(1, playback.count { it == 55 })
        // The storage card closes the section: the cache actions, then the storage overview.
        assertEquals(listOf(53, 54, STORAGE_ROW), playback.takeLast(3))
        assertEquals(1, playback.count { it == 60 })
    }

    @Test
    fun `seek thumbnails toggle has one playback slot while available`() {
        val playback = tvGeneralRowsForSection("playback")
        if (!com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE) {
            assertEquals(0, playback.count { it == SEEK_THUMBNAILS_ROW })
            return
        }
        assertEquals(1, playback.count { it == SEEK_THUMBNAILS_ROW })
        assertTrue(playback.indexOf(SEEK_THUMBNAILS_ROW) > playback.indexOf(44))
    }

    @Test
    fun `cache actions do not reuse live AI subtitle actions`() {
        val playback = tvGeneralRowsForSection(PLAYBACK_MORE_SECTION)
        val ai = tvGeneralRowsForSection("ai_subtitles")
        // The storage card closes the section: the cache actions, then the storage overview.
        assertEquals(listOf(53, 54, STORAGE_ROW), playback.takeLast(3))
        assertEquals(1, playback.count { it == 60 })
        assertTrue(ai.containsAll(LIVE_AI_SUBS_ROWS))
        // The key of dubbing has nothing to do with the AI subtitles.
        assertFalse(LIVE_DUB_KEY_ROW in ai)
        assertEquals(listOf(LIVE_DUB_KEY_ROW), tvGeneralRowsForSection(AI_DUBBING_SECTION))
        val all = listOf("language", SUBTITLES_MORE_SECTION, "ai_subtitles", AI_DUBBING_SECTION, "playback", PLAYBACK_MORE_SECTION, HOME_SECTION, "appearance", INTERFACE_MORE_SECTION, SYSTEM_SECTION)
            .flatMap(::tvGeneralRowsForSection)
        assertEquals(all.size, all.distinct().size)
    }
}
