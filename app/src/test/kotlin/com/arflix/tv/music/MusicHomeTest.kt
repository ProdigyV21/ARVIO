package com.arflix.tv.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicHomeTest {
    private fun album(id: String, artistId: String? = null, artist: String = "Artist") = MusicAlbum(id, id, artist, artistId, "https://cover/$id")
    private fun shelf(key: String, vararg ids: String) = MusicShelf(key, ids.map { album(it) }, title = key)
    private val song = MusicTrack("s", "Song", "Band", "", null, 200, null, "https://stream")

    private val shelves = listOf(
        shelf("1/charts:country", "charts~playlist:1", "charts~playlist:2"),
        shelf("1/charts:charts", "charts~playlist:3"),
        shelf("1/charts:you:artist:7", "charts~mix:7", "charts~mix:8"),
        shelf("0/trending", "addon~a", "addon~b"),
        shelf("1/charts:pop", "charts~playlist:4"),
        shelf("1/charts:rock", "charts~playlist:5"),
    )

    private fun keys(rows: List<MusicHomeRow>) = rows.map { it.key }

    @Test fun chartsLeadWhenTheSourcesHaveThem() {
        val rows = MusicHome.rows(shelves, MusicCollections(), MusicTaste(), listOf(song), chartsPlayable = true)
        assertEquals(listOf("speed-dial", "top-songs", "1/charts:you:artist:7", "1/charts:country", "0/trending", "tiles"), keys(rows))
        assertEquals(listOf("1/charts:charts", "1/charts:pop", "1/charts:rock"), (rows.last() as MusicHomeRow.Tiles).shelves.map { it.key })
    }

    @Test fun ownSourcesLeadWhenTheyHaveLittleOfTheCharts() {
        val rows = MusicHome.rows(shelves, MusicCollections(), MusicTaste(), listOf(song), chartsPlayable = false)
        assertEquals(listOf("speed-dial", "0/trending", "1/charts:you:artist:7", "tiles"), keys(rows))
        assertEquals("1/charts:country", (rows.last() as MusicHomeRow.Tiles).shelves.first().key)
    }

    @Test fun ownThingsShowWhenThereAreAny() {
        val rows = MusicHome.rows(emptyList(), MusicCollections(favoriteAlbums = listOf(album("f"))), MusicTaste(recent = listOf(song)), emptyList(), null)
        assertEquals(listOf("speed-dial", "jump-back-in", "favorites"), keys(rows))
    }

    @Test fun artistMixesAreRound() {
        val rows = MusicHome.rows(shelves, MusicCollections(), MusicTaste(), emptyList(), null).filterIsInstance<MusicHomeRow.Covers>()
        assertEquals(listOf("1/charts:you:artist:7"), rows.filter { it.round }.map { it.key })
    }

    @Test fun featuredFollowsTheSources() {
        assertEquals("charts~playlist:1", MusicHome.featured(shelves, true, 0)?.second?.id)
        assertEquals("addon~a", MusicHome.featured(shelves, false, 0)?.second?.id)
        assertEquals("addon~b", MusicHome.featured(shelves, false, 1)?.second?.id)
        assertNull(MusicHome.featured(emptyList(), null, 3))
    }

    @Test fun aFewSongsOfTheChartAreEnough() {
        assertTrue(MusicHome.chartsPlayable(checked = 10, missing = 6))
        assertFalse(MusicHome.chartsPlayable(checked = 10, missing = 7))
        assertTrue(MusicHome.chartsPlayable(checked = 2, missing = 0))
    }

    @Test fun artistsComeFromAlbumsThatNameThem() {
        val artists = MusicHome.artistsOf(listOf(album("1", "z", "Zed"), album("2", "a", "abba"), album("3", "z", "Zed"), album("4")))
        assertEquals(listOf("abba", "Zed"), artists.map { it.name })
    }
}
