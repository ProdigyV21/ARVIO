package com.arflix.tv.data.repository

import com.arflix.tv.data.api.TmdbEpisode
import com.arflix.tv.data.api.TmdbTvDetails
import com.arflix.tv.data.api.TmdbTvSeason
import com.arflix.tv.data.model.Episode
import com.arflix.tv.ui.screens.details.typicalEpisodeDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesFactsTest {
    @Test fun unknownRuntimeStaysBlankInsteadOfAGuess() {
        assertEquals("", TmdbTvDetails(id = 1).toMediaItem().duration)
        assertEquals("", TmdbTvDetails(id = 1, episodeRunTime = listOf(0)).toMediaItem().duration)
    }

    @Test fun seriesRuntimeWinsOverTheLatestEpisode() {
        val details = TmdbTvDetails(id = 1, episodeRunTime = listOf(52), lastEpisodeToAir = TmdbEpisode(runtime = 61))
        assertEquals("52m", details.toMediaItem().duration)
        assertEquals("61m", details.copy(episodeRunTime = emptyList()).toMediaItem().duration)
    }

    @Test fun aLongFinaleIsNotTheSeriesRuntime() {
        val finale = TmdbEpisode(runtime = 128, episodeType = "finale")
        assertEquals("", TmdbTvDetails(id = 1, lastEpisodeToAir = finale).toMediaItem().duration)
    }

    @Test fun seasonsAreCountedWithoutSpecialsAndKeptApartFromEpisodes() {
        val seasons = (0..5).map { TmdbTvSeason(seasonNumber = it, episodeCount = 13) }
        val item = TmdbTvDetails(id = 1396, numberOfSeasons = 6, numberOfEpisodes = 62, seasons = seasons).toMediaItem()
        assertEquals(5, item.seasonCount)
        assertNull(item.totalEpisodes)
    }

    @Test fun typicalDurationIsTheMedianOfKnownEpisodeRuntimes() {
        fun episodes(vararg minutes: Int) = minutes.mapIndexed { i, m -> Episode(i, i + 1, 1, "E", runtime = m) }
        assertEquals("48m", typicalEpisodeDuration(episodes(58, 48, 47, 0, 48, 95)))
        assertEquals("", typicalEpisodeDuration(episodes(0, 0)))
        assertEquals("", typicalEpisodeDuration(emptyList()))
    }
}
