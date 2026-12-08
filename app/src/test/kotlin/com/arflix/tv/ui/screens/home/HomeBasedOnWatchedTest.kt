package com.arflix.tv.ui.screens.home

import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBasedOnWatchedTest {
    private fun movie(id: Int) = MediaItem(id, "Movie $id", mediaType = MediaType.MOVIE, image = "poster/$id")
    private fun show(id: Int) = MediaItem(id, "Show $id", mediaType = MediaType.TV, image = "poster/$id")
    private fun seed(type: MediaType, id: Int, weight: Double = 1.0) = WatchedSeed(type, id, weight)

    @Test fun `continue watching leads the seeds in its own order`() {
        val seeds = basedOnWatchedSeeds(
            continueWatching = listOf(show(5), movie(7), show(5), MediaItem(-3, "Addon item")),
            watchedMovies = setOf(7, 11), startedShows = setOf(5, 12), daySalt = 1L
        )
        assertEquals(listOf(MediaType.TV to 5, MediaType.MOVIE to 7), seeds.take(2).map { it.mediaType to it.id })
        assertTrue(seeds[0].weight > seeds[1].weight)
        // The rest of the history fills the remaining places once each, at a lower weight.
        assertEquals(setOf(MediaType.MOVIE to 11, MediaType.TV to 12), seeds.drop(2).map { it.mediaType to it.id }.toSet())
        assertTrue(seeds.drop(2).all { it.weight < seeds[1].weight })
    }

    @Test fun `the history fill changes by day but not within a day`() {
        val history = (1..40).toSet()
        val first = basedOnWatchedSeeds(emptyList(), history, emptySet(), daySalt = 100L, maxSeeds = 5)
        val again = basedOnWatchedSeeds(emptyList(), history, emptySet(), daySalt = 100L, maxSeeds = 5)
        val nextDay = basedOnWatchedSeeds(emptyList(), history, emptySet(), daySalt = 101L, maxSeeds = 5)
        assertEquals(5, first.size)
        assertEquals(first, again)
        assertFalse(first == nextDay)
    }

    @Test fun `nothing watched gives no seeds`() {
        assertTrue(basedOnWatchedSeeds(emptyList(), emptySet(), emptySet(), daySalt = 0L).isEmpty())
    }

    @Test fun `a title recommended for several watched titles ranks first`() {
        val a = seed(MediaType.MOVIE, 1)
        val b = seed(MediaType.MOVIE, 2)
        val ranked = rankBasedOnWatched(
            listOf(a to listOf(movie(10), movie(30)), b to listOf(movie(20), movie(30))),
            excluded = { false }
        )
        assertEquals(30, ranked.first().item.id)
        assertEquals(setOf(10, 20, 30), ranked.map { it.item.id }.toSet())
    }

    @Test fun `watched titles, seeds and incomplete cards are dropped`() {
        val a = seed(MediaType.MOVIE, 1)
        val ranked = rankBasedOnWatched(
            listOf(a to listOf(movie(1), movie(10), movie(11), movie(12).copy(image = ""), MediaItem(-4, "Addon", image = "x"))),
            excluded = { it.id == 10 }
        )
        assertEquals(listOf(11), ranked.map { it.item.id })
    }

    @Test fun `one watched title cannot fill the row while others have suggestions`() {
        val strong = seed(MediaType.TV, 1, weight = 1.0)
        val weak = seed(MediaType.TV, 2, weight = 0.45)
        val ranked = rankBasedOnWatched(
            listOf(strong to (100..111).map(::show), weak to (200..211).map(::show)),
            excluded = { false }, limit = 6, perSeedCap = 3
        )
        assertEquals(6, ranked.size)
        assertEquals(3, ranked.count { it.item.id in 100..111 })
        assertEquals(3, ranked.count { it.item.id in 200..211 })
    }

    @Test fun `places the cap leaves empty are filled and the row stops at the limit`() {
        val only = seed(MediaType.MOVIE, 1)
        val ranked = rankBasedOnWatched(listOf(only to (10..30).map(::movie)), excluded = { false }, perSeedCap = 3)
        assertEquals(BASED_ON_WATCHED_LIMIT, ranked.size)
        assertEquals((10..19).toList(), ranked.map { it.item.id })
    }

    @Test fun `movies and series with the same id stay separate titles`() {
        val ranked = rankBasedOnWatched(
            listOf(seed(MediaType.MOVIE, 1) to listOf(movie(50)), seed(MediaType.TV, 2) to listOf(show(50))),
            excluded = { false }
        )
        assertEquals(2, ranked.size)
    }

    @Test fun `the row sits after the profile's own rows and is replaced, not duplicated`() {
        val rows = listOf(
            Category("continue_watching", "Continue", listOf(movie(1))),
            Category(HOME_WATCHLIST_ROW_ID, "Watchlist", listOf(movie(2))),
            Category("trending_movies", "Trending", listOf(movie(3)))
        )
        val once = withHomeBasedOnWatchedRow(rows, listOf(movie(9)))
        assertEquals(listOf("continue_watching", HOME_WATCHLIST_ROW_ID, HOME_BASED_ON_WATCHED_ROW_ID, "trending_movies"), once.map { it.id })
        val twice = withHomeBasedOnWatchedRow(once, listOf(movie(8)))
        assertEquals(once.map { it.id }, twice.map { it.id })
        assertEquals(listOf(8), twice.first { it.id == HOME_BASED_ON_WATCHED_ROW_ID }.items.map { it.id })
        assertEquals(rows, withHomeBasedOnWatchedRow(once, emptyList()))
    }

    @Test fun `without continue watching the row opens Home`() {
        val rows = listOf(Category("trending_movies", "Trending", listOf(movie(3))))
        assertEquals(HOME_BASED_ON_WATCHED_ROW_ID, withHomeBasedOnWatchedRow(rows, listOf(movie(9))).first().id)
    }

    @Test fun `the row follows the catalogs ordered above it and hides with its catalog`() {
        assertEquals(null, basedOnWatchedRowsAbove(listOf("trending_movies", "trending_tv")))
        assertEquals(emptySet<String>(), basedOnWatchedRowsAbove(listOf(HOME_BASED_ON_WATCHED_ROW_ID, "trending_movies")))
        val above = basedOnWatchedRowsAbove(listOf("trending_movies", "trending_tv", HOME_BASED_ON_WATCHED_ROW_ID, "top10"))!!
        assertEquals(setOf("trending_movies", "trending_tv"), above)
        val rows = listOf(
            Category("continue_watching", "Continue", listOf(movie(1))),
            Category("trending_movies", "Trending", listOf(movie(3))),
            // trending_tv came back empty and is not on Home.
            Category("top10", "Top 10", listOf(movie(4)))
        )
        assertEquals(
            listOf("continue_watching", "trending_movies", HOME_BASED_ON_WATCHED_ROW_ID, "top10"),
            withHomeBasedOnWatchedRow(rows, listOf(movie(9)), above).map { it.id }
        )
    }

    @Test fun `each card names the watched title it scored most from`() {
        val exampleShow = seed(MediaType.TV, 1, weight = 1.0).copy(title = "Example Show")
        val history = seed(MediaType.MOVIE, 2, weight = 0.45)
        val ranked = rankBasedOnWatched(
            listOf(exampleShow to listOf(show(10), movie(30)), history to listOf(movie(30), movie(20))),
            excluded = { false }
        )
        val because = ranked.associate { it.item.id to it.because }
        assertEquals(exampleShow, because[10])
        // Recommended by both: credited to the watched title that gave it the most points.
        assertEquals(exampleShow, because[30])
        assertEquals(history, because[20])
    }

    @Test fun `continue watching seeds keep their names`() {
        val seeds = basedOnWatchedSeeds(listOf(show(5).copy(title = "Example Show")), setOf(9), emptySet(), daySalt = 0L)
        assertEquals("Example Show", seeds.first().title)
        assertEquals(null, seeds.last().title)
    }
}
