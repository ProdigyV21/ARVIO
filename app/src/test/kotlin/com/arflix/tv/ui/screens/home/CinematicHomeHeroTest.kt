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
    fun moneyIsCompact() {
        assertThat(formatMoneyCompact(200_000_000L)).isEqualTo("$200M")
        assertThat(formatMoneyCompact(1_234_000_000L)).isEqualTo("$1.2B")
        assertThat(formatMoneyCompact(2_500_000L)).isEqualTo("$2.5M")
        assertThat(formatMoneyCompact(850_000L)).isEqualTo("$850K")
    }
}
