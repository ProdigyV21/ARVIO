package com.arflix.tv.data.repository

import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbEpisode
import com.arflix.tv.data.api.TmdbSeasonDetails
import com.arflix.tv.data.model.Episode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/** Episodes only a home server has, in the season lists the app shows (issue #1170). */
class HomeServerSeasonEpisodesTest {
    private val api = mockk<TmdbApi>(relaxed = true)
    private val trakt = mockk<TraktRepository>(relaxed = true)
    private val streams = mockk<StreamRepository>(relaxed = true)
    private val repository = MediaRepository(mockk(relaxed = true), api, trakt,
        mockk(relaxed = true), mockk(relaxed = true), streams, mockk(relaxed = true))

    private fun prepare(extra: List<Episode>) {
        every { trakt.getWatchedEpisodesFromCache() } returns setOf("show_tmdb:42:1:3")
        every { trakt.hasWatchedEpisodes(42) } returns true
        coEvery { api.getTvSeason(42, any(), any(), any()) } throws HttpException(Response.error<Any>(404, "".toResponseBody(null)))
        coEvery { api.getTvSeason(42, 1, any(), any()) } returns TmdbSeasonDetails(episodes = List(2) {
            TmdbEpisode(id = it + 1, seasonNumber = 1, episodeNumber = it + 1, name = "Listed ${it + 1}")
        })
        coEvery { streams.homeServerExtraEpisodes(any(), any(), 42) } returns extra
    }

    @Test fun `server episodes follow the listed ones and keep their watched mark`() = runBlocking {
        prepare(listOf(Episode(-1, 3, 1, "Server 3"), Episode(-2, 2, 1, "Never doubles a number"), Episode(-3, 1, 2, "New season")))
        assertEquals(2, repository.loadHomeServerEpisodes(42, "Soap"))
        val first = repository.getSeasonEpisodes(42, 1)
        assertEquals(listOf("Listed 1", "Listed 2", "Server 3"), first.map { it.name })
        assertTrue(first.last().isWatched)
        assertEquals(3, repository.peekCachedSeasonEpisodes(42, 1)!!.size)
        assertEquals(listOf("New season"), repository.getSeasonEpisodes(42, 2).map { it.name })
    }

    @Test fun `without server episodes the lists stay as TMDB has them`() = runBlocking {
        prepare(emptyList())
        assertNull(repository.loadHomeServerEpisodes(42, "Soap"))
        assertEquals(2, repository.getSeasonEpisodes(42, 1).size)
    }
}
