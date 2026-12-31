package com.arflix.tv.remote

import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.util.AnimeMapper
import com.arflix.tv.util.AnimeProviderSeason
import com.arflix.tv.util.buildAnimeSeasonStructure
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteEffectsTest {
    private val media = mockk<MediaRepository> { coEvery { getTvDetails(1) } returns MediaItem(id = 1, title = "Anime", mediaType = MediaType.TV) }
    private val anime = mockk<AnimeMapper> {
        every { isAnimeContent(any(), any(), any()) } returns true
        coEvery { resolveAnimeSeasonStructure(1) } returns
            buildAnimeSeasonStructure(mapOf(1 to 24), listOf(AnimeProviderSeason(101, null, 12), AnimeProviderSeason(202, null, 12)))
    }
    private val open = RemoteCommand.Open(MediaType.TV, 1, season = 1, episode = 20, play = true, positionMs = 60_000)

    @Test
    fun `an anime episode opens with the numbers this profile shows and those of TMDB`() = runBlocking {
        val route = routeOf(open, shownEpisode(open, AnimeStructuringStyle.BROADCAST, media, anime))
        for (part in listOf("?seasonNumber=2&episodeNumber=8&", "tmdbSeasonNumber=1&tmdbEpisodeNumber=20", "kitsuId=202&kitsuEpisodeNumber=8", "startPositionMs=60000")) {
            assertTrue("$part in $route", part in route)
        }
    }

    @Test
    fun `everything else keeps the TMDB numbers`() = runBlocking {
        assertNull(shownEpisode(open, AnimeStructuringStyle.STANDARD, media, anime))
        coEvery { media.getTvDetails(1) } throws java.io.IOException()
        assertNull(shownEpisode(open, AnimeStructuringStyle.BROADCAST, media, anime))
        assertTrue("seasonNumber=1&episodeNumber=20&tmdbSeasonNumber=1&tmdbEpisodeNumber=20" in routeOf(open))
    }

    @Test
    fun `without a position the details page opens it`() {
        assertEquals("details/tv/1?initialSeason=1&initialEpisode=20&autoPlay=true", routeOf(open.copy(positionMs = null)))
        assertEquals("details/tv/1?initialSeason=1&initialEpisode=20", routeOf(open.copy(play = false)))
        assertEquals("details/tv/1?autoPlay=true", routeOf(open.copy(season = null, episode = null)))
    }
}
