package com.arflix.tv.util

import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomPosterTemplateTest {
    @Test fun fillsEveryPlaceholder() {
        val url = CustomPosterTemplate.build(
            "https://example.com/{type}/{shape}/{imdb}.jpg?t={tmdb}&k={tmdbtype}&i={id}",
            MediaType.TV, 1399, "tt0944947", landscape = false
        )
        assertEquals("https://example.com/series/poster/tt0944947.jpg?t=1399&k=tv&i=1399", url)
    }

    @Test fun movieLandscapeNeedsShape() {
        assertEquals(
            "https://p.example/movie/landscape/603.jpg",
            CustomPosterTemplate.build("https://p.example/{type}/{shape}/{id}.jpg", MediaType.MOVIE, 603, null, landscape = true)
        )
        assertNull(CustomPosterTemplate.build("https://p.example/{type}/{id}.jpg", MediaType.MOVIE, 603, null, landscape = true))
    }

    @Test fun imdbTemplateWaitsForImdbId() {
        assertNull(CustomPosterTemplate.build("https://p.example/{imdb}.jpg", MediaType.MOVIE, 603, null, false))
        assertNull(CustomPosterTemplate.build("https://p.example/{imdb}.jpg", MediaType.MOVIE, 603, "603", false))
    }

    @Test fun noTmdbIdNoUrl() {
        assertNull(CustomPosterTemplate.build("https://p.example/{id}.jpg", MediaType.MOVIE, -5, null, false))
        assertNull(CustomPosterTemplate.build("", MediaType.MOVIE, 603, null, false))
    }

    @Test fun validation() {
        assertTrue(CustomPosterTemplate.isValid(" https://p.example/{ID}.jpg "))
        assertFalse(CustomPosterTemplate.isValid("https://p.example/poster.jpg"))
        assertFalse(CustomPosterTemplate.isValid("ftp://p.example/{id}.jpg"))
        assertEquals("", CustomPosterTemplate.normalize("not a url {id}"))
        assertEquals("https://p.example/{id}.jpg", CustomPosterTemplate.normalize("  https://p.example/{id}.jpg "))
    }
}
