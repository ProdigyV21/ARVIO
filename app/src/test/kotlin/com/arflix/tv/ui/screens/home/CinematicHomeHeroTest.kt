package com.arflix.tv.ui.screens.home

import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CinematicHomeHeroTest {
    @Test
    fun homeStyleCyclesThroughAllThreeAndMapsFromTheToggles() {
        assertThat(TvHomeStyle.of(netflixHomeStyle = false, netflixHomeBackdrop = true)).isEqualTo(TvHomeStyle.CLASSIC)
        assertThat(TvHomeStyle.of(netflixHomeStyle = true, netflixHomeBackdrop = false)).isEqualTo(TvHomeStyle.CARDS)
        assertThat(TvHomeStyle.of(netflixHomeStyle = true, netflixHomeBackdrop = true)).isEqualTo(TvHomeStyle.CARDS_HERO)
        assertThat(TvHomeStyle.CLASSIC.next()).isEqualTo(TvHomeStyle.CARDS)
        assertThat(TvHomeStyle.CARDS.next()).isEqualTo(TvHomeStyle.CARDS_HERO)
        assertThat(TvHomeStyle.CARDS_HERO.next()).isEqualTo(TvHomeStyle.CLASSIC)
    }

    @Test
    fun yearsShowARunningOrFinishedSeries() {
        val series = MediaItem(id = 1, title = "S", year = "2021", mediaType = MediaType.TV)
        assertThat(cinematicYears(series.copy(isOngoing = true))).isEqualTo("2021–")
        assertThat(cinematicYears(series.copy(endYear = "2024"))).isEqualTo("2021–2024")
        assertThat(cinematicYears(series.copy(endYear = "2021"))).isEqualTo("2021")
        assertThat(cinematicYears(MediaItem(id = 2, title = "M", year = "1999"))).isEqualTo("1999")
        assertThat(cinematicYears(MediaItem(id = 3, title = "M"))).isNull()
    }

    @Test
    fun aContinueWatchingCardNeverShowsItsEpisodesAsSeasons() {
        val card = MediaItem(id = 1396, title = "S", mediaType = MediaType.TV, totalEpisodes = 7, watchedEpisodes = 1)
        assertThat(heroSeasonCount(card)).isNull()
        assertThat(heroSeasonCount(card.copy(seasonCount = 5))).isEqualTo(5)
    }

    @Test
    fun aLongOverviewStopsAfterAWholeSentence() {
        val text = "One house falls. Another house rises in the north. Nobody knows who will be left standing."
        assertThat(shortenOverview(text, atLeast = 10, atMost = 60)).isEqualTo("One house falls. Another house rises in the north.")
        // No sentence ends in the room there is: an ellipsis after a whole word.
        assertThat(shortenOverview(text, atLeast = 20, atMost = 42)).isEqualTo("One house falls. Another house rises in…")
    }

    @Test
    fun abbreviationsAndEllipsesAreNoSentenceEnds() {
        listOf(
            "He once met Mr. Smith and never told anyone about it",
            "The files of J. Doe were lost for more than a decade",
            "A former U.S. Marshal returns to the town he once left",
            "After Once Upon a Time in... Hollywood he works on alone"
        ).forEach { assertThat(shortenOverview(it, atLeast = 5, atMost = 45)).endsWith("…") }
    }
}
