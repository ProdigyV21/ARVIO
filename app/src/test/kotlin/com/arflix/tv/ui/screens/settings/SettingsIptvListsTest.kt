package com.arflix.tv.ui.screens.settings

import com.arflix.tv.data.repository.IptvConfig
import com.arflix.tv.data.repository.IptvPlaylistEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIptvListsTest {

    private val one = IptvPlaylistEntry(id = "a", name = "A", m3uUrl = "http://example.com/a.m3u")
    private val two = IptvPlaylistEntry(id = "b", name = "B", m3uUrl = "http://example.com/b.m3u")
    private val stored = IptvConfig(playlists = listOf(one, two), sortOrder = "name")

    @Test
    fun emptyPageWithStoredListsIsPutBack() {
        val stale = SettingsUiState(iptvChannelCount = 104)

        assertTrue(stale.lostIptvLists(stored))
        val repaired = stale.withIptvLists(stored)
        assertEquals(listOf(one, two), repaired.iptvPlaylists)
        assertEquals("name", repaired.iptvSortOrder)
        assertEquals(104, repaired.iptvChannelCount)
        assertFalse(repaired.lostIptvLists(stored))
    }

    @Test
    fun anEditOnItsWayIsLeftAlone() {
        assertFalse(SettingsUiState(iptvPlaylists = listOf(one)).lostIptvLists(stored))
    }

    @Test
    fun noListsStoredIsAnEmptyPage() {
        assertFalse(SettingsUiState().lostIptvLists(IptvConfig()))
    }
}
