package com.arflix.tv.ui.components

import android.app.Application
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.arflix.tv.ui.screens.settings.HOME_SECTION
import com.arflix.tv.ui.screens.settings.LINK_MUSIC_ROW
import com.arflix.tv.ui.screens.settings.LINK_NEWS_ROW
import com.arflix.tv.ui.screens.settings.SYSTEM_SECTION
import com.arflix.tv.ui.screens.settings.navigationSectionForRow
import com.arflix.tv.ui.screens.settings.tvGeneralRowGroups
import com.arflix.tv.ui.screens.settings.tvGeneralRowsForSection
import com.arflix.tv.util.*
import com.google.gson.Gson
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class NavigationVisibilityTest {
    @After fun reset() {
        NavigationVisibility.hiddenSections = emptySet()
        KidsNavigation.hideLiveTv = false
    }

    @Test fun defaultsKeepEveryTabAndMalformedValuesCannotHideEssentialTabs() {
        assertEquals(SidebarItem.entries, visibleNavigationItems())
        for (json in listOf(null, "broken", "{}", "null", "42")) assertTrue(readHiddenNavigationSections(json).isEmpty())
        assertEquals(setOf("search", "tv"), readHiddenNavigationSections("""["tv","home",null,42,"search","settings","tv"]"""))
        NavigationVisibility.hiddenSections = setOf("home", "settings", "search", "watchlist", "tv", "news", "music")
        assertEquals(listOf(SidebarItem.HOME, SidebarItem.SETTINGS), visibleNavigationItems())
    }

    @Test fun everyVisibilityCombinationHasAContiguousFocusMapAndReachableSettings() {
        for (mask in 0 until (1 shl OPTIONAL_NAVIGATION_SECTIONS.size)) for (kids in listOf(false, true)) for (hasProfile in listOf(false, true)) {
            NavigationVisibility.hiddenSections = OPTIONAL_NAVIGATION_SECTIONS.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            KidsNavigation.hideLiveTv = kids
            val visible = visibleNavigationItems()
            val mapped = (0..topBarMaxIndex(hasProfile)).mapNotNull { topBarFocusedItem(it, hasProfile) }
            assertEquals(visible, mapped)
            for (item in visible) assertEquals(item, topBarFocusedItem(topBarSelectedIndex(item, hasProfile), hasProfile))
            assertEquals(SidebarItem.SETTINGS, topBarFocusedItem(99, hasProfile))
            if (SidebarItem.TV !in visible) assertEquals(-1, topBarSelectedIndex(SidebarItem.TV, hasProfile))
            assertNull(topBarFocusedItem(-1, hasProfile))
        }
    }

    @Test fun kidsRestrictionStillWinsWhenAllPersonalTabsAreEnabled() {
        KidsNavigation.hideLiveTv = true
        assertFalse(visibleNavigationItems().contains(SidebarItem.TV))
        assertTrue(visibleNavigationItems().contains(SidebarItem.SEARCH))
        assertFalse(visibleNavigationItems().contains(SidebarItem.NEWS))
        assertFalse(visibleNavigationItems().contains(SidebarItem.MUSIC))
        assertFalse(tvGeneralRowsForSection("appearance").contains(58))
        assertTrue(tvGeneralRowsForSection("music").isEmpty())
        assertFalse(tvGeneralRowsForSection("appearance").contains(68))
        assertTrue(tvGeneralRowsForSection("news").isEmpty())
    }

    @Test fun musicIsHiddenOnTvAndOnPhonesSeparately() {
        val phoneMusic = mobileNavigationSection("music")
        assertEquals("music_phone", phoneMusic)
        assertEquals("tv", mobileNavigationSection("tv"))
        NavigationVisibility.hiddenSections = setOf("music_phone")
        assertTrue(visibleNavigationItems().contains(SidebarItem.MUSIC))
        assertFalse(isNavigationSectionVisible(phoneMusic, NavigationVisibility.hiddenSections))
        NavigationVisibility.hiddenSections = setOf("music")
        assertFalse(visibleNavigationItems().contains(SidebarItem.MUSIC))
        assertTrue(isNavigationSectionVisible(phoneMusic, NavigationVisibility.hiddenSections))
        assertEquals(setOf("music", "music_phone"), readHiddenNavigationSections("""["music_phone","music"]"""))
    }

    @Test fun changingVisibilityKeepsFocusOnTheSameItemInsteadOfTheOldPosition() {
        val all = SidebarItem.entries.toList()
        val noSearch = all.filter { it != SidebarItem.SEARCH }
        assertEquals(1, remapTopBarFocus(2, all, true, noSearch, true))
        assertEquals(4, remapTopBarFocus(5, all, true, noSearch, true))
        assertEquals(1, remapTopBarFocus(1, all, true, noSearch, true))
        assertEquals(0, remapTopBarFocus(0, all, true, noSearch, true))
        assertEquals(2, remapTopBarFocus(1, all, false, all, true))
    }

    @Test fun appearanceRowsHaveUniqueIdsWithoutChangingExistingSettingsSlots() {
        val appearance = tvGeneralRowsForSection("appearance")
        // The optional tabs share one card; News and Music are links to their own pages there.
        val navigation = tvGeneralRowGroups("appearance").single { 56 in it.rows }
        assertEquals(listOf(56, 57, 58, LINK_NEWS_ROW, LINK_MUSIC_ROW), navigation.rows)
        assertEquals(1, tvGeneralRowsForSection(HOME_SECTION).count { it == 59 })
        assertFalse(appearance.contains(68))
        // The News switch opens its own section, followed by the topics and sources pickers.
        assertEquals(listOf(61, 62, 63), tvGeneralRowsForSection("news"))
        assertEquals(listOf("search", "watchlist", "tv", "news", "music"), listOf(56, 57, 58, 61, 68).map(::navigationSectionForRow))
        // Music has its own section, like News: the TV tab switch first, so turning it off there
        // hides the TV menu, then the phone tab switch, the sources and the cache.
        assertEquals(listOf(68, 69, 70, 71), tvGeneralRowsForSection("music"))
        assertEquals("music", navigationSectionForRow(68))
        assertEquals("music_phone", navigationSectionForRow(69))
        val all = listOf("language", "ai_subtitles", "playback", HOME_SECTION, "appearance", "news", "music", SYSTEM_SECTION)
            .flatMap(::tvGeneralRowsForSection)
        assertEquals(all.size, all.distinct().size)
    }

    @Test fun cloudRoundTripIsProfileScopedAndExplicitEmptyUnhidesEverything() {
        val source = mutablePreferencesOf(hiddenNavigationSectionsKey("first") to """["tv","settings","search"]""")
        val gson = Gson()
        val wire = gson.toJson(CloudProfileSettings(hiddenNavigationSections = navigationSectionsForCloud(source, "first")))
        val restored = gson.fromJson(wire, CloudProfileSettings::class.java)
        val target = mutablePreferencesOf(hiddenNavigationSectionsKey("second") to """["watchlist"]""")
        restoreNavigationSections(target, "first", restored.hiddenNavigationSections)
        assertEquals(setOf("search", "tv"), readHiddenNavigationSections(target[hiddenNavigationSectionsKey("first")]))
        assertEquals(setOf("watchlist"), readHiddenNavigationSections(target[hiddenNavigationSectionsKey("second")]))
        restoreNavigationSections(target, "first", emptyList())
        assertEquals(emptyList<String>(), navigationSectionsForCloud(target, "first"))
        assertEquals(setOf("watchlist"), readHiddenNavigationSections(target[hiddenNavigationSectionsKey("second")]))
    }

    @Test fun olderClientsAndUninitializedDevicesCannotResetTheChoice() {
        val preferences = mutablePreferencesOf(hiddenNavigationSectionsKey("first") to """["tv"]""")
        val old = Gson().fromJson("{}", CloudProfileSettings::class.java)
        assertNull(old.hiddenNavigationSections)
        restoreNavigationSections(preferences, "first", old.hiddenNavigationSections)
        assertEquals(listOf("tv"), navigationSectionsForCloud(preferences, "first"))
        assertNull(navigationSectionsForCloud(preferences, "new-device"))
    }
}
