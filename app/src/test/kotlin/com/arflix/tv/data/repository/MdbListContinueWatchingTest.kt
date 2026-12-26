package com.arflix.tv.data.repository

import com.arflix.tv.data.api.MdbIds
import com.arflix.tv.data.api.MdbLastActivities
import com.arflix.tv.data.api.MdbListApi
import com.arflix.tv.data.api.MdbMovieInfo
import com.arflix.tv.data.api.MdbPlaybackItem
import com.arflix.tv.data.api.MdbEpisodeInfo
import com.arflix.tv.data.api.MdbShowInfo
import com.arflix.tv.data.api.MdbWatchedEpisodeRow
import com.arflix.tv.data.api.MdbWatchedResponse
import com.arflix.tv.data.repository.sync.SyncProviderStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class MdbListContinueWatchingTest {
    private val api = mockk<MdbListApi>()
    private val store = mockk<SyncProviderStore>(relaxed = true)
    private val profileManager = mockk<ProfileManager>(relaxed = true)
    private lateinit var repository: MdbListRepository
    private var now = 10_000_000L

    private fun paused(tmdbId: Int) = MdbPlaybackItem(
        id = tmdbId.toLong(), progress = "30.00", updatedAtTs = 1_000L + tmdbId, type = "movie",
        movie = MdbMovieInfo("Movie $tmdbId", 2026, MdbIds(tmdb = tmdbId))
    )

    private fun marks(pausedAt: String) = MdbLastActivities(pausedAt = pausedAt, watchedAt = "2026-12-01T09:00:00Z")

    @Before fun setUp() {
        every { profileManager.getProfileIdSync() } returns "p"
        coEvery { store.getMdbListCredential("p") } returns SyncProviderStore.MdbListCredential.ApiKey("key")
        repository = MdbListRepository(api = api, store = store, profileManager = profileManager)
        repository.clock = { now }
        coEvery { api.getLastActivities(any(), any(), any()) } returns marks("2026-12-01T10:00:00Z")
        coEvery { api.getPlayback(any(), any(), any()) } returns listOf(paused(1))
    }

    @Test fun `a failed read is an error, not an empty row`() = runTest {
        coEvery { api.getPlayback(any(), any(), any()) } throws java.io.IOException("offline")
        try {
            repository.getContinueWatching(forceRefresh = true)
            fail("Home removes the row on an empty answer")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun `the last date a movie was watched is kept with the history`() = runTest {
        fun row(date: String?) = com.arflix.tv.data.api.MdbWatchedMovieRow(date, MdbMovieInfo("Movie", 2026, MdbIds(tmdb = 9)))
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(movies = listOf(row("2026-09-02T00:00:00Z"), row("2026-09-01T00:00:00Z"), row(null)))
        assertEquals(setOf(9), repository.getWatchedMovies())
        assertEquals(mapOf(9 to java.time.Instant.parse("2026-09-02T00:00:00Z").toEpochMilli()), repository.getMovieWatchDates())
    }

    @Test fun `paused sessions never come from the HTTP cache`() = runTest {
        repository.getContinueWatching()
        coVerify { api.getPlayback(null, "key", "no-cache") }
        coVerify { api.getLastActivities(null, "key", "no-cache") }
    }

    @Test fun `unchanged activity serves the last answer without reading the list`() = runTest {
        assertEquals(listOf(1), repository.getContinueWatching(true).map { it.id })
        now += 120_000L
        coEvery { api.getPlayback(any(), any(), any()) } returns listOf(paused(2))
        assertEquals(listOf(1), repository.getContinueWatching(true).map { it.id })
        coVerify(exactly = 1) { api.getPlayback(any(), any(), any()) }
        coVerify(exactly = 2) { api.getLastActivities(any(), any(), any()) }
    }

    @Test fun `a new pause reads the list again`() = runTest {
        repository.getContinueWatching(true)
        coEvery { api.getLastActivities(any(), any(), any()) } returns marks("2026-12-01T11:00:00Z")
        coEvery { api.getPlayback(any(), any(), any()) } returns listOf(paused(2))
        assertEquals(listOf(2), repository.getContinueWatching(true).map { it.id })
    }

    @Test fun `an unchanged answer is read again once it is ten minutes old`() = runTest {
        repository.getContinueWatching(true)
        now += 10 * 60_000L
        coEvery { api.getPlayback(any(), any(), any()) } returns listOf(paused(2))
        assertEquals(listOf(2), repository.getContinueWatching(true).map { it.id })
    }

    @Test fun `a routine read right after a confirmed one makes no request`() = runTest {
        repository.getContinueWatching(true)
        repository.getContinueWatching()
        coVerify(exactly = 1) { api.getLastActivities(any(), any(), any()) }
        coVerify(exactly = 1) { api.getPlayback(any(), any(), any()) }
    }

    @Test fun `unreadable activity falls back to reading the list every time`() = runTest {
        coEvery { api.getLastActivities(any(), any(), any()) } throws java.io.IOException("offline")
        repository.getContinueWatching(true)
        now += 120_000L
        repository.getContinueWatching(true)
        coVerify(exactly = 2) { api.getPlayback(any(), any(), any()) }
    }

    private fun watchedRow(show: Int, season: Int, episode: Int) = MdbWatchedEpisodeRow(
        "2026-12-01T09:00:00Z",
        MdbEpisodeInfo(season, episode, null, null, MdbShowInfo("Show $show", 2026, MdbIds(tmdb = show)))
    )

    @Test fun `watch history is read again only when the watched marks move`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1)))
        val first = repository.getWatchedShowsProgress()
        now += 120_000L
        assertSame(first, repository.getWatchedShowsProgress())
        coVerify(exactly = 1) { api.getWatched(any(), any(), any(), any(), any()) }

        coEvery { api.getLastActivities(any(), any(), any()) } returns
            MdbLastActivities(pausedAt = "2026-12-01T10:00:00Z", watchedAt = "2026-12-02T09:00:00Z")
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1), watchedRow(5, 1, 2)))
        now += 120_000L
        assertEquals(setOf(1, 2), repository.getWatchedShowsProgress().single().watchedBySeason[1])
    }

    @Test fun `a failed watch history read is an error`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } throws java.io.IOException("offline")
        try {
            repository.getWatchedShowsProgress()
            fail("An empty history would drop every next-episode card")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun `one continue watching read asks for the activity marks once`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns MdbWatchedResponse(episodes = emptyList())
        repository.getContinueWatching(forceRefresh = true)
        repository.getWatchedShowsProgress()
        coVerify(exactly = 1) { api.getLastActivities(any(), any(), any()) }
    }

    @Test fun `watch history never comes from the HTTP cache`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns MdbWatchedResponse(episodes = emptyList())
        repository.getWatchedShowsProgress()
        coVerify { api.getWatched(null, "key", any(), any(), "no-cache") }
    }

    @Test fun `badges and next episodes share one read of the history`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1)))
        repository.getWatchedMovies()
        assertEquals(setOf("show_tmdb:5:1:1"), repository.getWatchedEpisodes())
        repository.getWatchedShowsProgress()
        coVerify(exactly = 1) { api.getWatched(any(), any(), any(), any(), any()) }
    }

    @Test fun `an episode unmarked elsewhere reads the history again`() = runTest {
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1), watchedRow(5, 1, 2)))
        repository.getWatchedShowsProgress()
        // A removal moves none of the watched marks, only journal_at.
        coEvery { api.getLastActivities(any(), any(), any()) } returns
            marks("2026-12-01T10:00:00Z").copy(journalAt = "2026-12-02T08:00:00Z")
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1)))
        now += 120_000L
        assertEquals(setOf(1), repository.getWatchedShowsProgress().single().watchedBySeason[1])
    }

    @Test fun `a launch confirms the kept history with one small request`() = runTest {
        val dir = java.nio.file.Files.createTempDirectory("mdb").toFile()
        val context = mockk<android.content.Context> { every { filesDir } returns dir }
        val first = MdbListRepository(api = api, store = store, profileManager = profileManager, appContext = context)
        first.clock = { now }
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1)))
        first.getWatchedShowsProgress()

        val relaunched = MdbListRepository(api = api, store = store, profileManager = profileManager, appContext = context)
        relaunched.clock = { now + 3_600_000L }
        assertEquals(setOf(1), relaunched.getWatchedShowsProgress().single().watchedBySeason[1])
        coVerify(exactly = 1) { api.getWatched(any(), any(), any(), any(), any()) }
        coVerify(exactly = 2) { api.getLastActivities(any(), any(), any()) }
        dir.deleteRecursively()
    }

    @Test fun `an episode finished on this device reads the history again`() = runTest {
        coEvery { api.scrobble(any(), any(), any(), any()) } returns mockk(relaxed = true)
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1)))
        repository.getWatchedShowsProgress()
        repository.scrobble("stop", com.arflix.tv.data.model.MediaType.TV, 5, 95f, 1, 2)
        coEvery { api.getWatched(any(), any(), any(), any(), any()) } returns
            MdbWatchedResponse(episodes = listOf(watchedRow(5, 1, 1), watchedRow(5, 1, 2)))
        // Marks unchanged (MDBList may not show the stop yet): the kept copy is still not trusted.
        assertEquals(setOf(1, 2), repository.getWatchedShowsProgress().single().watchedBySeason[1])
    }

    @Test fun `this device's own scrobble drops the saved answer`() = runTest {
        coEvery { api.scrobble(any(), any(), any(), any()) } returns mockk(relaxed = true)
        repository.getContinueWatching(true)
        repository.scrobble("pause", com.arflix.tv.data.model.MediaType.MOVIE, 1, 40f, null, null)
        coEvery { api.getPlayback(any(), any(), any()) } returns listOf(paused(2))
        assertEquals(listOf(2), repository.getContinueWatching().map { it.id })
    }
}
