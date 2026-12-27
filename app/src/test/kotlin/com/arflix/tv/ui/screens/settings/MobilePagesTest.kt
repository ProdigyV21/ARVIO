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
class MobilePagesTest {
    @After fun reset() {
        KidsNavigation.hideLiveTv = false
    }

    @Test fun everyPageLeadsBackToTheMainPage() {
        for (page in MobilePages.ALL) {
            val way = generateSequence(page) { MobilePages.parentOf(it).takeIf { parent -> parent != MobilePages.MAIN } }.take(6).toList()
            assertTrue(page, way.size <= 3)
        }
    }

    @Test fun theSevenEntriesAreThoseOfTheTv() {
        val entries = MobilePages.ALL.filter { MobilePages.parentOf(it) == MobilePages.MAIN }
        assertEquals(TV_SETTINGS_MENU, entries.map { MobilePages.sectionOf(it) })
    }

    @Test fun aLinkToATvPageOpensThePhonePage() {
        assertEquals(MobilePages.LIVE_TV, MobilePages.of("iptv"))
        assertEquals(MobilePages.ADDONS, MobilePages.of("stremio"))
        assertEquals(MobilePages.SUBTITLES, MobilePages.of("subtitles"))
        assertEquals(MobilePages.PLAYBACK_MORE, MobilePages.of(PLAYBACK_MORE_SECTION))
        // The app version has no page of its own on a phone.
        assertEquals(MobilePages.SYSTEM, MobilePages.of(UPDATES_SECTION))
        assertEquals(MobilePages.CHANNEL_GROUPS, MobilePages.of(MobilePages.CHANNEL_GROUPS))
        assertNull(MobilePages.of(null))
        assertNull(MobilePages.of("nonsense"))
    }

    @Test fun aSettingStandsOnOnePage() {
        val rows = MobilePages.ALL.flatMap { page -> mobileRowGroups(page).flatMap { it.rows } }
        assertEquals(emptyList<Int>(), rows.groupBy { it }.filter { it.key !in TV_SETTINGS_LINK_ROWS && it.value.size > 1 }.keys.toList())
        for (row in rows.filter { it !in TV_SETTINGS_LINK_ROWS }) assertNotNull("$row", mobilePageOfRow(row))
        // Only for the big screen.
        assertNull(mobilePageOfRow(HOME_BILLBOARD_ROW))
    }

    @Test fun everyLinkOpensAPage() {
        val elsewhere = setOf(LINK_TELEGRAM_ROW, LINK_USENET_ROW, LINK_ASSISTANT_ROW)
        for (row in MobilePages.ALL.flatMap { page -> mobileRowGroups(page).flatMap { it.rows } }.filter { it in TV_SETTINGS_LINK_ROWS && it !in elsewhere }) {
            assertTrue("$row", MobilePages.of(tvSettingsLinkTarget(row)) in MobilePages.ALL)
        }
    }

    @Test fun kidsGetNoNewsOrMusic() {
        KidsNavigation.hideLiveTv = true
        assertTrue(mobileRowGroups(MobilePages.NEWS).isEmpty())
        assertFalse(mobileRowGroups(MobilePages.APPEARANCE).any { LINK_NEWS_ROW in it.rows })
    }
}
