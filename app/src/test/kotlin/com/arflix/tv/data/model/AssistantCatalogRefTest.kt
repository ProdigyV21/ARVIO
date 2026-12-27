package com.arflix.tv.data.model

import com.arflix.tv.data.api.TmdbMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AssistantCatalogRefTest {
    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun titlesKeepTheirOrderAndKind() {
        assertEquals(
            AssistantCatalogRef.Titles(listOf(MediaType.TV to 1399, MediaType.MOVIE to 603, MediaType.TV to 603)),
            AssistantCatalogRef.parse("tmdb:titles:t1399,m603,t603,m603,x5,t0,m99999999999"),
        )
    }

    @Test
    fun aLiveListKeepsOnlyKnownFilters() {
        val ref = "tmdb:discover:tv?limit=20&with_genres=18%2C35&first_air_date.lte=today&api_key=x&sort_by=vote_average.desc|movie?sort_by=evil&with_genres=18"
        assertEquals(
            AssistantCatalogRef.Discover(
                listOf(
                    AssistantCatalogRef.Part("tv", "vote_average.desc", mapOf("with_genres" to "18,35", "first_air_date.lte" to "2026-12-24")),
                    AssistantCatalogRef.Part("movie", "popularity.desc", mapOf("with_genres" to "18")),
                ),
                limit = 20,
            ),
            AssistantCatalogRef.parse(ref, today),
        )
    }

    @Test
    fun filmLengthAndHidingSeenTitlesSurvive() {
        val live = AssistantCatalogRef.parse("tmdb:discover:movie?with_runtime.lte=120&hide_watched=1", today) as AssistantCatalogRef.Discover
        assertEquals(mapOf("with_runtime.lte" to "120"), live.parts.single().params)
        assertTrue(live.hideWatched)
        val fixed = AssistantCatalogRef.parse("tmdb:titles:m603,t1399,hide_watched")
        assertEquals(AssistantCatalogRef.Titles(listOf(MediaType.MOVIE to 603, MediaType.TV to 1399), hideWatched = true), fixed)
        assertFalse(AssistantCatalogRef.parse("tmdb:titles:m603")!!.hideWatched)
    }

    @Test
    fun aTrendingListIsFilteredByHand() {
        val ref = "tmdb:discover:tv?sort_by=trending.day&with_genres=16%2C10765&with_original_language=ja&first_air_date.lte=today"
        val part = (AssistantCatalogRef.parse(ref, today) as AssistantCatalogRef.Discover).parts.single()
        assertEquals("day", part.trendingWindow)
        assertNull(part.copy(sortBy = "popularity.desc").trendingWindow)
        val anime = TmdbMediaItem(id = 1, genreIds = listOf(16, 10765), originalLanguage = "ja", firstAirDate = "2026-10-01", voteAverage = 8f, voteCount = 3)
        assertTrue(part.keeps(anime))
        assertFalse(part.keeps(anime.copy(genreIds = listOf(16))))
        assertFalse(part.keeps(anime.copy(originalLanguage = "en")))
        assertFalse(part.keeps(anime.copy(firstAirDate = "2027-01-01")))
        assertFalse(part.keeps(anime.copy(firstAirDate = "")))
        assertTrue(part.copy(params = mapOf("with_genres" to "18|16", "without_genres" to "99")).keeps(anime))
        assertFalse(part.copy(params = mapOf("without_genres" to "16")).keeps(anime))
        assertFalse(part.copy(params = mapOf("vote_average.gte" to "8.5")).keeps(anime))
    }

    @Test
    fun otherReferencesAreLeftAlone() {
        assertTrue(AssistantCatalogRef.isAssistantRef("tmdb:titles:m603"))
        assertFalse(AssistantCatalogRef.isAssistantRef("tmdb:list:12"))
        assertFalse(AssistantCatalogRef.isAssistantRef(null))
        assertNull(AssistantCatalogRef.parse("tmdb:list:12"))
        assertNull(AssistantCatalogRef.parse("tmdb:discover:person?with_genres=18"))
    }
}
