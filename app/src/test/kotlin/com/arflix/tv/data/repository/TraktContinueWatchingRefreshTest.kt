package com.arflix.tv.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.arflix.tv.data.api.*
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.sync.SyncProvider
import com.arflix.tv.data.repository.sync.SyncProviderStore
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.traktDataStore
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import retrofit2.HttpException
import retrofit2.Response
import javax.inject.Provider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class TraktContinueWatchingRefreshTest {
    private class MemoryStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)
        private val mutex = Mutex()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
            transform(data.value).also { data.value = it }
        }
    }

    private val api = mockk<TraktApi>(relaxed = true)
    private val tmdb = mockk<TmdbApi>()
    private val mdb = mockk<MdbListRepository>(relaxed = true)
    private lateinit var repository: TraktRepository
    private lateinit var repositoryProfiles: ProfileManager
    private lateinit var repositoryProviders: SyncProviderStore
    private val stamp = "2026-09-23T10:00:00Z"
    private val show = TraktShowInfo("Show", 2026, TraktIds(trakt = 10, tmdb = 10))

    @Before fun setUp() {
        mockkStatic("com.arflix.tv.util.DataStoresKt")
        val store = MemoryStore(preferencesOf(stringPreferencesKey("trakt_access_token") to "test-token"))
        val settings = MemoryStore(emptyPreferences())
        every { any<Context>().traktDataStore } returns store
        every { any<Context>().settingsDataStore } returns settings
        val profiles = mockk<ProfileManager>(relaxed = true).also { repositoryProfiles = it }.apply {
            every { getProfileIdSync() } returns "p"
            every { activeProfileId } returns MutableStateFlow("p")
            every { profileStringKey(any()) } answers { stringPreferencesKey(firstArg()) }
            every { profileLongKey(any()) } answers { longPreferencesKey(firstArg()) }
            every { profileBooleanKey(any()) } answers { booleanPreferencesKey(firstArg()) }
            every { profileStringKeyFor(any(), any()) } answers { stringPreferencesKey(secondArg()) }
            every { profileLongKeyFor(any(), any()) } answers { longPreferencesKey(secondArg()) }
            every { profileBooleanKeyFor(any(), any()) } answers { booleanPreferencesKey(secondArg()) }
        }
        val providers = mockk<SyncProviderStore>(relaxed = true).also { repositoryProviders = it }.apply {
            coEvery { readProviders(any()) } returns emptySet()
            coEvery { getProvider() } returns SyncProvider.TRAKT
        }
        coEvery { tmdb.getTvDetails(any(), any(), any(), any()) } throws IllegalStateException("No artwork in fixture")
        repository = TraktRepository(RuntimeEnvironment.getApplication(), api, tmdb, OkHttpClient(),
            Provider { mockk(relaxed = true) }, profiles, mdb, providers,
            mockk(relaxed = true), mockk(relaxed = true), ContinueWatchingUpdates())
        coEvery { api.getLastActivities(any(), any(), any()) } returns mockk<TraktLastActivities>(relaxed = true) {
            every { episodes } returns TraktActivityTimestamps(watchedAt = stamp)
            every { shows } returns null
        }
        coEvery { api.getWatchingNow(any(), any(), any(), any()) } returns Response.success(null)
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) listOf(TraktWatchedShow(1, stamp, stamp, show,
                listOf(TraktWatchedSeason(1, listOf(TraktWatchedEpisode(1, 1, stamp)))))) else emptyList()
        }
        coEvery { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) } returns
            TraktShowProgress(3, 1, stamp, null, TraktNextEpisode(1, 2, "Next", TraktIds()), emptyList())
    }

    @After fun tearDown() {
        unmockkStatic("com.arflix.tv.util.DataStoresKt")
    }

    @Test fun calendarResolvesAnimeWithOnlyTvdbIdentityWithoutLoadingProgress() = runBlocking {
        val anime = TraktShowInfo("Anime fixture", 2026, TraktIds(trakt = 50, tvdb = 900))
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) listOf(TraktWatchedShow(1, stamp, stamp, anime, emptyList())) else emptyList()
        }
        coEvery { tmdb.findByExternalId("900", any(), "tvdb_id") } returns
            TmdbFindResponse(tvResults = listOf(TmdbFindItem(id = 700)))
        coEvery { tmdb.getTvDetails(700, any(), any(), any()) } returns
            TmdbTvDetails(id = 700, name = "Anime fixture", firstAirDate = "2026-01-01")
        val item = repository.getCalendarWatchingShows().single()
        assertEquals(700, item.id)
        assertEquals(50, item.traktId)
        coVerify(exactly = 0) { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun refreshReadsActivePlaybackEvenWhenActivityDidNotChange() = runBlocking {
        assertEquals(2, repository.getContinueWatching(true).single().episode)
        coEvery { api.getWatchingNow(any(), any(), any(), any()) } returns Response.success(
            TraktWatchingItem("2026-09-23T11:00:00Z", stamp, "scrobble", "episode", null,
                TraktEpisodeInfo(1, 3, "Playing", TraktIds(), 60), show))
        assertEquals(3, repository.getContinueWatching(true).single().episode)
        coVerify(exactly = 2) { api.getWatchingNow(any(), any(), any(), any()) }
        coVerify(exactly = 1) { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun aMovieStartedAgainAfterItWasFinishedComesBack() = runBlocking {
        coEvery { repositoryProviders.readProviders(any()) } returns setOf(SyncProvider.TRAKT)
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } returns emptyList()
        fun movie(id: Int) = TraktMovieInfo("Movie $id", 2026, TraktIds(trakt = id, tmdb = id))
        coEvery { api.getWatchedMovies(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) listOf(
                TraktWatchedMovie(1, "2026-09-01T10:00:00Z", null, movie(501)),
                TraktWatchedMovie(1, "2026-09-20T10:00:00Z", null, movie(502)),
                TraktWatchedMovie(1, null, null, movie(503))
            ) else emptyList()
        }
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(4) == 1) listOf(501, 502, 503, 504).map { id ->
                TraktPlaybackItem(id.toLong(), 40f, "2026-09-10T10:00:00Z", "movie", movie(id), null, null)
            } else emptyList()
        }
        repository.initializeWatchedCache()
        // 501 was paused after it was finished. 502 was finished later; 503 has no date to compare.
        assertEquals(setOf(501, 504), repository.getContinueWatching(true).map { it.id }.toSet())
    }

    @Test fun explicitFreshSyncDoesNotAcceptAPartiallyCachedSnapshot() = runBlocking {
        val saved = repository.getContinueWatching(true)
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } throws java.io.IOException("offline")
        try {
            repository.getContinueWatching(forceRefresh = true, requireFreshTrakt = true)
            fail("A partial cached response is not a successful manual refresh")
        } catch (_: IllegalStateException) { }
        assertEquals(saved, repository.getCachedContinueWatching())
        assertTrue(repository.getContinueWatching(forceRefresh = true).isNotEmpty())
    }

    @Test fun titlesTraktHasNoRecordOfAreReportedAndRemembered() = runBlocking {
        val missing = ContinueWatchingItem(id = 900001, title = "Missing series", mediaType = MediaType.TV,
            progress = 30, season = 1, episode = 3)
        val known = missing.copy(id = 900002, title = "Known series")
        coEvery { api.searchByTmdb(any(), 900001, "show") } returns emptyList()
        coEvery { api.searchByTmdb(any(), 900002, "show") } returns listOf(TraktSearchResult("show", 1f, null, show))
        repeat(2) {
            assertEquals(setOf(MediaType.TV to 900001), repository.titlesUnknownToTrakt(listOf(missing, known)))
        }
        coVerify(exactly = 1) { api.searchByTmdb(any(), 900001, "show") }
        coVerify(exactly = 1) { api.searchByTmdb(any(), 900002, "show") }
    }

    @Test fun aFailedTraktLookupNeverAddsLocalOnlyCards() = runBlocking {
        val missing = ContinueWatchingItem(id = 900003, title = "Missing series", mediaType = MediaType.TV,
            progress = 30, season = 1, episode = 3)
        coEvery { api.searchByTmdb(any(), 900003, any()) } throws java.io.IOException("offline")
        assertTrue(repository.titlesUnknownToTrakt(listOf(missing)).isEmpty())
        coEvery { api.searchByTmdb(any(), 900003, any()) } returns emptyList()
        assertEquals(setOf(MediaType.TV to 900003), repository.titlesUnknownToTrakt(listOf(missing)))
    }

    @Test fun mdbListRowAddsNextEpisodesAndWorksThemOutAgainOnlyWhenHistoryChanges() = runBlocking {
        val history = listOf(MdbShowWatchedProgress(77, "Fixture show", "2026", mapOf(1 to setOf(1, 2)), 1_000L))
        fun season() = TmdbSeasonDetails(episodes = (1..4).map {
            TmdbEpisode(episodeNumber = it, name = "Episode $it", airDate = "2020-01-0$it")
        })
        coEvery { mdb.getContinueWatching(any()) } returns emptyList()
        coEvery { mdb.getWatchedShowsProgress() } returns history
        coEvery { tmdb.getTvDetails(77, any(), any(), any()) } returns TmdbTvDetails(id = 77, name = "Fixture show",
            numberOfEpisodes = 4, seasons = listOf(TmdbTvSeason(seasonNumber = 1, episodeCount = 4)))
        coEvery { tmdb.getTvSeason(77, 1, any(), any()) } returns season()

        val next = repository.getMdbListContinueWatchingRow(forceRefresh = true).single()
        assertEquals(3, next.episode)
        assertTrue(next.isUpNext)
        repository.getMdbListContinueWatchingRow(forceRefresh = true)
        coVerify(exactly = 1) { tmdb.getTvSeason(77, 1, any(), any()) }

        // A TMDB failure keeps the show's last answer while its history is unchanged.
        coEvery { mdb.getWatchedShowsProgress() } returns history.toList()
        coEvery { tmdb.getTvSeason(77, 1, any(), any()) } throws java.io.IOException("offline")
        assertEquals(3, repository.getMdbListContinueWatchingRow(forceRefresh = true).single().episode)

        // Watching moves it on.
        coEvery { mdb.getWatchedShowsProgress() } returns
            listOf(history.single().copy(watchedBySeason = mapOf(1 to setOf(1, 2, 3)), lastWatchedAtMs = 2_000L))
        coEvery { tmdb.getTvSeason(77, 1, any(), any()) } returns season()
        assertEquals(4, repository.getMdbListContinueWatchingRow(forceRefresh = true).single().episode)
    }

    @Test fun mdbListRowFailureWithNothingSavedIsAnErrorNotAnEmptyRow() = runBlocking {
        coEvery { mdb.getContinueWatching(any()) } throws java.io.IOException("offline")
        try {
            repository.getMdbListContinueWatchingRow(forceRefresh = true)
            fail("Home removes the row on an empty answer")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun mdbListNextEpisodesAreKeptAcrossLaunches() = runBlocking {
        val history = listOf(MdbShowWatchedProgress(78, "Fixture show", "2026", mapOf(1 to setOf(1)), 1_000L))
        coEvery { mdb.getContinueWatching(any()) } returns emptyList()
        coEvery { mdb.getWatchedShowsProgress() } returns history
        coEvery { tmdb.getTvDetails(78, any(), any(), any()) } returns TmdbTvDetails(id = 78, name = "Fixture show",
            numberOfEpisodes = 3, seasons = listOf(TmdbTvSeason(seasonNumber = 1, episodeCount = 3)))
        coEvery { tmdb.getTvSeason(78, 1, any(), any()) } returns TmdbSeasonDetails(episodes = (1..3).map {
            TmdbEpisode(episodeNumber = it, name = "Episode $it", airDate = "2020-01-0$it")
        })
        assertEquals(2, repository.getMdbListContinueWatchingRow(forceRefresh = true).single().episode)
        val saved = java.io.File(RuntimeEnvironment.getApplication().filesDir, "mdblist_up_next_v1_p.json")
        val deadline = System.currentTimeMillis() + 5_000L
        while (!saved.exists() && System.currentTimeMillis() < deadline) Thread.sleep(20)

        val relaunched = TraktRepository(RuntimeEnvironment.getApplication(), api, tmdb, OkHttpClient(),
            Provider { mockk(relaxed = true) }, repositoryProfiles, mdb, repositoryProviders,
            mockk(relaxed = true), mockk(relaxed = true), ContinueWatchingUpdates())
        assertEquals(2, relaunched.getMdbListContinueWatchingRow(forceRefresh = true).single().episode)
        coVerify(exactly = 1) { tmdb.getTvSeason(78, 1, any(), any()) }
    }

    @Test fun explicitFreshSyncAcceptsACompleteResponse() = runBlocking {
        assertEquals(2, repository.getContinueWatching(forceRefresh = true, requireFreshTrakt = true).single().episode)
    }

    @Test fun pausedShowReturnsToUpNextWithoutAnotherShowProgressRead() = runBlocking {
        val paused = TraktPlaybackItem(1L, 20f, stamp, "episode", null,
            TraktEpisodeInfo(1, 2, "Paused", TraktIds(), 45), show)
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(4) == 1) listOf(paused) else emptyList()
        }
        assertFalse(repository.getContinueWatching(true).single().isUpNext)
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } returns emptyList()
        val next = repository.getContinueWatching(true).single()
        assertTrue(next.isUpNext)
        assertEquals(2, next.episode)
        coVerify(exactly = 1) { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun continueWatchingUsesDroppedShowsInsteadOfTheRemovedResetEndpoint() = runBlocking {
        val method = TraktApi::class.java.methods.single { it.name == "getDroppedShows" }
        assertEquals("users/hidden/dropped", method.getAnnotation(retrofit2.http.GET::class.java)!!.value)
        coEvery { api.getDroppedShows(any(), any(), any(), any(), any(), any()) } returns
            listOf(TraktHiddenItem(null, "show", show))
        assertTrue(repository.getContinueWatching(true).isEmpty())
    }

    @Test fun freshNextEpisodesSurviveAnUnrelatedProgressFailureAndRetryWithoutWaitingForCache() = runBlocking {
        val other = show.copy(title = "Other", ids = TraktIds(trakt = 20, tmdb = 20))
        val vision = show.copy(title = "VisionQuest", ids = TraktIds(trakt = 199379, tmdb = 213375))
        var watched = listOf(show, other)
        var watchedAt = stamp
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) watched.map {
                TraktWatchedShow(1, watchedAt, watchedAt, it,
                    listOf(TraktWatchedSeason(1, listOf(TraktWatchedEpisode(1, 1, stamp)))))
            } else emptyList()
        }
        assertEquals(2, repository.getContinueWatching(true).size)
        watched = watched + vision
        // Watching moves both the account's activity and the watched records of the shows
        // involved; per-show answers are only read again for records that changed.
        watchedAt = "2026-10-20T22:10:00Z"
        coEvery { api.getLastActivities(any(), any(), any()) } returns mockk<TraktLastActivities>(relaxed = true) {
            every { episodes } returns TraktActivityTimestamps(watchedAt = "2026-10-20T22:10:00Z")
            every { shows } returns null
        }
        coEvery { api.getShowProgress(any(), any(), any(), "10", any(), any(), any()) } returns
            TraktShowProgress(4, 2, stamp, null, TraktNextEpisode(1, 3, "Third", TraktIds()), emptyList())
        coEvery { api.getShowProgress(any(), any(), any(), "20", any(), any(), any()) } throws java.io.IOException("offline")
        val partial = repository.getContinueWatching(true).associateBy { it.id }
        assertEquals(3, partial.getValue(10).episode)
        assertEquals(2, partial.getValue(20).episode)
        assertEquals(2, partial.getValue(213375).episode)
        coEvery { api.getShowProgress(any(), any(), any(), "20", any(), any(), any()) } returns
            TraktShowProgress(4, 2, stamp, null, TraktNextEpisode(1, 3, "Recovered", TraktIds()), emptyList())
        assertEquals(3, repository.getContinueWatching().single { it.id == 20 }.episode)
    }

    @Test fun aCompletedShowIsNotResurrectedWhenAnotherShowFails() = runBlocking {
        repository.getContinueWatching(true)
        coEvery { api.getLastActivities(any(), any(), any()) } throws java.io.IOException("offline")
        coEvery { api.getShowProgress(any(), any(), any(), "10", any(), any(), any()) } returns
            TraktShowProgress(3, 3, stamp, null, null, emptyList())
        coEvery { api.getDroppedShows(any(), any(), any(), any(), any(), any()) } throws java.io.IOException("offline")
        assertTrue(repository.getContinueWatching(true).isEmpty())
        assertTrue(repository.getCachedContinueWatching().isEmpty())
    }

    @Test fun successfulNextEpisodeReplacesAWatchedPauseEvenWhenPlaybackFails() = runBlocking {
        val paused = TraktPlaybackItem(1L, 20f, stamp, "episode", null,
            TraktEpisodeInfo(1, 2, "Paused", TraktIds(), 45), show)
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(4) == 1) listOf(paused) else emptyList()
        }
        assertEquals(2, repository.getContinueWatching(true).single().episode)
        coEvery { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) } throws java.io.IOException("offline")
        coEvery { api.getLastActivities(any(), any(), any()) } throws java.io.IOException("offline")
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) listOf(TraktWatchedShow(2, stamp, stamp, show,
                listOf(TraktWatchedSeason(1, listOf(TraktWatchedEpisode(1, 1, stamp), TraktWatchedEpisode(2, 1, stamp))))))
            else emptyList()
        }
        coEvery { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) } returns
            TraktShowProgress(3, 2, stamp, null, TraktNextEpisode(1, 3, "Third", TraktIds()), emptyList())
        val next = repository.getContinueWatching(true).single()
        assertEquals(3, next.episode)
        assertTrue(next.isUpNext)
    }

    /** Opt-in, read-only smoke test for a reported account; credentials stay in the environment. */
    @Test fun liveNextEpisodeMatchesProviderWhenConfigured(): Unit = runBlocking {
        val token = System.getenv("ARVIO_CW_TRAKT_TOKEN")
        val clientId = System.getenv("ARVIO_CW_TRAKT_CLIENT_ID")
        val target = System.getenv("ARVIO_CW_TRAKT_SHOW_ID")?.toIntOrNull()
        org.junit.Assume.assumeTrue(!token.isNullOrBlank() && !clientId.isNullOrBlank() && target != null)
        val live = retrofit2.Retrofit.Builder().baseUrl("https://api.trakt.tv/")
            .client(OkHttpClient()).addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create())
            .build().create(TraktApi::class.java)
        val auth = "Bearer $token"
        val watched = live.getWatchedShows(auth, clientId!!, page = 1, limit = 100, extended = "progress")
            .single { it.show.ids.trakt == target }
        val expected = live.getShowProgress(auth, clientId, showId = target.toString()).nextEpisode!!
        coEvery { api.getWatchedShows(any(), any(), any(), any(), any(), any()) } answers {
            if (arg<Int?>(3) == 1) listOf(watched) else emptyList()
        }
        coEvery { api.getHiddenProgressShows(any(), any(), any(), any(), any(), any()) } coAnswers {
            live.getHiddenProgressShows(auth, clientId, page = arg(5), limit = arg(4))
        }
        coEvery { api.getDroppedShows(any(), any(), any(), any(), any(), any()) } coAnswers {
            live.getDroppedShows(auth, clientId, page = arg(5), limit = arg(4))
        }
        coEvery { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            live.getShowProgress(auth, clientId, showId = arg(3))
        }
        val actual = repository.getContinueWatching(true).single { it.id == watched.show.ids.tmdb }
        assertTrue(actual.isUpNext)
        assertEquals(expected.season, actual.season)
        assertEquals(expected.number, actual.episode)
        assertEquals(System.getenv("ARVIO_CW_EXPECT_EPISODE")?.toIntOrNull() ?: expected.number, actual.episode)
    }

    @Test fun firstLoginRateLimitStopsQueuedReadsAndSubsequentRefreshWithoutCache() = runBlocking {
        coEvery { api.getLastActivities(any(), any(), any()) } throws
            HttpException(Response.error<Any>(429, "rate limited".toResponseBody()))
        repeat(2) {
            try { repository.getContinueWatching(true); fail("An outage must not clear Home's saved row") }
            catch (_: IllegalStateException) { }
        }
        coVerify(exactly = 1) { api.getLastActivities(any(), any(), any()) }
        coVerify(exactly = 0) { api.getPlaybackProgress(any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { api.getWatchingNow(any(), any(), any(), any()) }
        coVerify(exactly = 0) { api.getShowProgress(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun watchingEndpointRateLimitAlsoStopsTheNextRefresh() = runBlocking {
        coEvery { api.getWatchingNow(any(), any(), any(), any()) } returns
            Response.error(429, "rate limited".toResponseBody())
        repeat(2) { runCatching { repository.getContinueWatching(true) } }
        coVerify(exactly = 1) { api.getLastActivities(any(), any(), any()) }
        coVerify(exactly = 1) { api.getWatchingNow(any(), any(), any(), any()) }
    }
}
