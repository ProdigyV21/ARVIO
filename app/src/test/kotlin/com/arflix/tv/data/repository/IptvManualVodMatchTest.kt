package com.arflix.tv.data.repository

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IptvManualVodMatchTest {
    private val normalize: (String) -> String = IptvTitleNormalizer::normalize

    @Test fun linkKeyPrefersTmdbThenImdbAndNeedsAnId() {
        assertEquals("p1|movie|tmdb:42", IptvManualVodMatch.linkKey("p1", false, 42, "tt123"))
        assertEquals("p1|tv|imdb:tt123", IptvManualVodMatch.linkKey("p1", true, null, "TT123"))
        assertEquals("default|movie|tmdb:7", IptvManualVodMatch.linkKey("", false, 7, null))
        assertNull(IptvManualVodMatch.linkKey("p1", false, 0, ""))
        assertNull(IptvManualVodMatch.linkKey("p1", false, null, "notanid"))
    }

    @Test fun rankFindsEntriesTheAutomaticMatchMisses() {
        val catalogue = listOf(
            "FR - Le Fabuleux Destin d'Amélie Poulain (2001) 4K",
            "Amelie from Montmartre",
            "Amélie",
            "Some Other Film"
        )
        val hits = IptvManualVodMatch.rank("amelie", catalogue.asSequence(), { it }, normalize)
        assertEquals("Amélie", hits.first())
        assertTrue("FR - Le Fabuleux Destin d'Amélie Poulain (2001) 4K" in hits)
        assertTrue("Some Other Film" !in hits)
    }

    @Test fun everyQueryWordMustBePresent() {
        val hits = IptvManualVodMatch.rank(
            "fabuleux destin",
            sequenceOf("Le Fabuleux Destin d'Amélie Poulain", "Destin final", "Fabuleux"),
            { it },
            normalize
        )
        assertEquals(listOf("Le Fabuleux Destin d'Amélie Poulain"), hits)
    }

    @Test fun blankQueryFindsNothingAndLimitHolds() {
        assertTrue(IptvManualVodMatch.rank(" ", sequenceOf("A"), { it }, normalize).isEmpty())
        val many = (1..200).map { "Film $it" }.asSequence()
        assertEquals(IptvManualVodMatch.MAX_RESULTS, IptvManualVodMatch.rank("film", many, { it }, normalize).size)
    }

    @Test fun newLinkReplacesEarlierChoiceForSamePlaylistAndRoundTrips() {
        val gson = Gson()
        val first = IptvManualVodLink(sourceId = "a", itemId = 1, name = "Old")
        val other = IptvManualVodLink(sourceId = "b", itemId = 2, name = "Other")
        val replacement = IptvManualVodLink(sourceId = "a", itemId = 3, name = "New", containerExtension = "mkv")
        val links = IptvManualVodMatch.withLink(listOf(first, other), replacement)
        assertEquals(listOf(3, 2), links.map { it.itemId })
        val decoded = IptvManualVodMatch.decode(gson, IptvManualVodMatch.encode(gson, links))
        assertEquals(links, decoded)
        assertTrue(IptvManualVodMatch.decode(gson, "not json").isEmpty())
        assertTrue(IptvManualVodMatch.decode(gson, null).isEmpty())
    }
}
