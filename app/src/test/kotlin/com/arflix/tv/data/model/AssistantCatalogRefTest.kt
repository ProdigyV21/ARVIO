package com.arflix.tv.data.model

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
    fun otherReferencesAreLeftAlone() {
        assertTrue(AssistantCatalogRef.isAssistantRef("tmdb:titles:m603"))
        assertFalse(AssistantCatalogRef.isAssistantRef("tmdb:list:12"))
        assertFalse(AssistantCatalogRef.isAssistantRef(null))
        assertNull(AssistantCatalogRef.parse("tmdb:list:12"))
        assertNull(AssistantCatalogRef.parse("tmdb:discover:person?with_genres=18"))
    }
}
