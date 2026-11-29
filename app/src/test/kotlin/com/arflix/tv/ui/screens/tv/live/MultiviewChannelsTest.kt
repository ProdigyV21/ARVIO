package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiviewChannelsTest {
    private fun ch(id: String, name: String, group: String) = IptvChannel(id, name, "http://x/$id", group).enrich(0)

    private val channels = listOf(
        ch("1", "NPO 1 HD", "NL"),
        ch("2", "Ziggo Sport", "NL Sport"),
        ch("3", "ESPN 2", "US Sport"),
        ch("4", "Télé Sport", "FR"),
        ch("5", "BBC One", "UK"),
        ch("6", "Sky Sports Main Event", "UK"),
    )

    @Test fun favoritesKeepTheirOwnOrder() {
        assertEquals(listOf("5", "1"), multiviewFavoriteChannels(channels, listOf("5", "missing", "1")).map { it.id })
        assertTrue(multiviewFavoriteChannels(channels, emptyList()).isEmpty())
    }

    @Test fun groupsInPlaylistOrderWithCounts() {
        assertEquals(
            listOf(MultiviewGroup("NL", 1), MultiviewGroup("NL Sport", 1), MultiviewGroup("US Sport", 1), MultiviewGroup("FR", 1), MultiviewGroup("UK", 2)),
            multiviewGroups(channels),
        )
        assertEquals(listOf("5", "6"), multiviewChannelsInGroup(channels, "UK").map { it.id })
    }

    @Test fun searchFindsEveryWordIgnoringCaseAndAccents() {
        assertEquals(listOf("4"), multiviewSearch(channels, "tele") { it.name }.map { it.id })
        assertEquals(listOf("6"), multiviewSearch(channels, "sky event") { it.name }.map { it.id })
        assertTrue(multiviewSearch(channels, "   ") { it.name }.isEmpty())
    }

    @Test fun searchRanksPrefixFirst() {
        val list = listOf(ch("a", "Super Sport", "x"), ch("b", "Sport 1", "x"), ch("c", "Eurosport", "x"))
        assertEquals(listOf("b", "a", "c"), multiviewSearch(list, "sport") { it.name }.map { it.id })
    }
}
