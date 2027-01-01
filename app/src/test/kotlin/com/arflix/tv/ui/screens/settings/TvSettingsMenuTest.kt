package com.arflix.tv.ui.screens.settings

import android.app.Application
import com.arflix.tv.ui.components.KidsNavigation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class TvSettingsMenuTest {
    @After fun reset() {
        KidsNavigation.hideLiveTv = false
        LocalDubRow.isShown = false
    }

    private fun reachableRows(): List<Int> {
        val pages = TV_SETTINGS_MENU + TV_SETTINGS_MENU.flatMap(::tvGeneralRowsForSection).mapNotNull(::tvSettingsLinkTarget).distinct()
        return pages.flatMap(::tvGeneralRowsForSection)
    }

    @Test fun everySettingOfTheOldMenuIsStillReachable() {
        val rows = reachableRows()
        val before = listOf(
            0, 3, SECONDARY_AUDIO_ROW, 1, 2, // language
            4, 5, 6, 7, SUBTITLE_OUTLINE_COLOR_ROW, 42, 8, 38, 39, 9, 45, BILINGUAL_SUBTITLES_ROW, // subtitles
            28, 29, 30, 31, 32, 33, // AI subtitles
            10, 11, AUTO_SOURCE_FAILOVER_ROW, 12, 43, 44, 55, P2P_TORRENTS_ROW, 16, 15, 40, 27, EXTERNAL_PLAYER_ROW,
            VOD_BUFFER_ROW, 60, 13, 14, 34, 37, LIVE_BUFFER_ROW, LIVE_TIMESHIFT_ROW, ADDON_PUBLIC_GUIDE_ROW,
            53, 54, STORAGE_ROW, // playback
            49, HOME_BILLBOARD_ROW, 50, 59, 17, CUSTOM_POSTER_ROW, 24, TITLE_COLORS_ROW, 20, 21, 36, LIGHT_MODE_ROW,
            23, 22, 41, 46, 56, 57, 58, 18, 47, // interface
            NEWS_TAB_ROW, 62, 63, MUSIC_TAB_ROW, MUSIC_PHONE_TAB_ROW, MUSIC_SOURCES_ROW, MUSIC_CACHE_ROW,
            25, 26, 35 // network
        ) + LIVE_AI_SUBS_ROWS + LIVE_DUB_KEY_ROW + DEVICE_ROWS
        assertEquals(emptyList<Int>(), before - rows.toSet())
        assertTrue(LINK_TELEGRAM_ROW in rows)
        assertTrue(LINK_USENET_ROW in rows)

        // Accounts kept its rows, apart from Telegram and Usenet (11, 12); the profile picker joined it.
        val account = listOf("accounts", UPDATES_SECTION, PRIVACY_SECTION).flatMap(::tvAccountRows)
        assertEquals((0..22).toSet() - setOf(11, 12) + ACCOUNT_PROFILE_PICKER_ROW, account.toSet())
        assertEquals(account.size, account.distinct().size)
    }

    @Test fun everyPageOfTheOldMenuOpensFromALink() {
        assertEquals(TvSettingsLocation(0, null), tvSettingsLocation("accounts"))
        for (page in listOf("iptv", "stremio", "home_server", "stream_integrations", "music")) {
            assertEquals(TvSettingsLocation(TV_SETTINGS_MENU.indexOf(SOURCES_SECTION), page), tvSettingsLocation(page))
        }
        assertEquals(TvSettingsLocation(TV_SETTINGS_MENU.indexOf(HOME_SECTION), "catalogs"), tvSettingsLocation("catalogs"))
        for (page in listOf("ai_subtitles", AI_DUBBING_SECTION, "news", DEVICE_SECTION, UPDATES_SECTION, PRIVACY_SECTION)) {
            assertNotNull(page, tvSettingsLocation(page)?.page)
        }
        assertEquals(TvSettingsLocation(TV_SETTINGS_MENU.indexOf("playback"), PLAYBACK_MORE_SECTION), tvSettingsLocation(PLAYBACK_MORE_SECTION))
        assertEquals(TvSettingsLocation(TV_SETTINGS_MENU.indexOf("language"), SUBTITLES_MORE_SECTION), tvSettingsLocation(SUBTITLES_MORE_SECTION))
        assertEquals(TvSettingsLocation(TV_SETTINGS_MENU.indexOf("appearance"), INTERFACE_MORE_SECTION), tvSettingsLocation(INTERFACE_MORE_SECTION))
        // Names of entries that were merged into another one.
        assertEquals("accounts", TV_SETTINGS_MENU[tvSettingsLocation("profiles")!!.menuIndex])
        assertEquals("language", TV_SETTINGS_MENU[tvSettingsLocation("subtitles")!!.menuIndex])
        assertEquals(SYSTEM_SECTION, TV_SETTINGS_MENU[tvSettingsLocation("network")!!.menuIndex])
        assertNull(tvSettingsLocation(null))
        assertNull(tvSettingsLocation("nonsense"))
    }

    @Test fun dubbingHasAPageNextToTheSoundAndTheLocalOneOnlyWhereItRuns() {
        val language = TV_SETTINGS_MENU.indexOf("language")
        assertEquals(TvSettingsLocation(language, AI_DUBBING_SECTION), tvSettingsLocation(AI_DUBBING_SECTION))
        assertEquals(MobilePages.AI_DUBBING, MobilePages.of(AI_DUBBING_SECTION))
        assertEquals(MobilePages.SUBTITLES, MobilePages.parentOf(MobilePages.AI_DUBBING))
        assertEquals(listOf(LIVE_DUB_KEY_ROW), tvGeneralRowsForSection(AI_DUBBING_SECTION))
        LocalDubRow.isShown = true
        assertEquals(listOf(LIVE_DUB_KEY_ROW, LocalDubRow.ID), tvGeneralRowsForSection(AI_DUBBING_SECTION))
        assertEquals(MobilePages.AI_DUBBING, mobilePageOfRow(LocalDubRow.ID))
    }

    @Test fun goingBackLandsOnTheLinkThatOpenedThePage() {
        for (menu in TV_SETTINGS_MENU) tvGeneralRowsForSection(menu).forEachIndexed { index, rowId ->
            tvSettingsLinkTarget(rowId)?.let { assertEquals(index, tvSettingsLinkIndex(menu, it)) }
        }
        val sources = tvGeneralRowsForSection(SOURCES_SECTION)
        for (rowId in listOf(LINK_TELEGRAM_ROW, LINK_USENET_ROW)) {
            assertEquals(rowId, sources[tvRowIndex(SOURCES_SECTION, rowId)])
        }
    }

    @Test fun kidsProfilesGetNoNewsMusicOrAssistant() {
        KidsNavigation.hideLiveTv = true
        assertNull(tvSettingsLocation("news"))
        assertNull(tvSettingsLocation("music"))
        assertNull(tvSettingsLocation("assistant"))
        assertFalse(reachableRows().contains(58))
        assertNotNull(tvSettingsLocation("iptv"))
    }
}
