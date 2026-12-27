package com.arflix.tv.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.arflix.tv.data.api.*
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.sync.SyncProviderStore
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.traktDataStore
import com.google.gson.Gson
import io.mockk.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import javax.inject.Provider

/**
 * A profile without Trakt or Cloud keeps its watched history only in the local snapshot. A mark
 * made before anything loaded the watched cache (right after launch or a profile switch) must add
 * to that history, not replace it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class TraktLocalWatchedSnapshotTest {
    private class MemoryStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)
        private val mutex = Mutex()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
            transform(data.value).also { data.value = it }
        }
    }

    private val gson = Gson()
    private val moviesKey = stringPreferencesKey("local_watched_movies_v1")
    private val episodesKey = stringPreferencesKey("local_watched_episodes_v1")
    private lateinit var store: MemoryStore
    private lateinit var syncService: TraktSyncService
    private lateinit var repository: TraktRepository

    @Before fun setUp() {
        mockkStatic("com.arflix.tv.util.DataStoresKt")
        store = MemoryStore(
            preferencesOf(
                moviesKey to gson.toJson(listOf(1, 2, 3)),
                episodesKey to gson.toJson(listOf("show_tmdb:10:1:1"))
            )
        )
        every { any<Context>().traktDataStore } returns store
        every { any<Context>().settingsDataStore } returns MemoryStore(emptyPreferences())
        val profiles = mockk<ProfileManager>(relaxed = true) {
            every { getProfileIdSync() } returns "p"
            every { activeProfileId } returns MutableStateFlow("p")
            every { profileStringKey(any()) } answers { stringPreferencesKey(firstArg()) }
            every { profileLongKey(any()) } answers { longPreferencesKey(firstArg()) }
            every { profileBooleanKey(any()) } answers { booleanPreferencesKey(firstArg()) }
            every { profileStringKeyFor(any(), any()) } answers { stringPreferencesKey(secondArg()) }
            every { profileLongKeyFor(any(), any()) } answers { longPreferencesKey(secondArg()) }
            every { profileBooleanKeyFor(any(), any()) } answers { booleanPreferencesKey(secondArg()) }
        }
        val providers = mockk<SyncProviderStore>(relaxed = true) {
            coEvery { readProviders(any()) } returns emptySet()
            coEvery { writeProviders() } returns emptySet()
        }
        syncService = mockk<TraktSyncService>(relaxed = true) {
            coEvery { getWatchedMovies() } returns emptySet()
            coEvery { getWatchedEpisodes() } returns emptySet()
        }
        repository = TraktRepository(RuntimeEnvironment.getApplication(), mockk(relaxed = true), mockk(),
            OkHttpClient(), Provider { syncService }, profiles, mockk(relaxed = true), providers,
            mockk(relaxed = true), mockk(relaxed = true), ContinueWatchingUpdates())
    }

    @After fun tearDown() {
        unmockkStatic("com.arflix.tv.util.DataStoresKt")
    }

    private fun storedMovies(): Set<Int> =
        store.data.value[moviesKey]?.let { gson.fromJson(it, Array<Int>::class.java).toSet() }.orEmpty()

    private fun storedEpisodes(): Set<String> =
        store.data.value[episodesKey]?.let { gson.fromJson(it, Array<String>::class.java).toSet() }.orEmpty()

    @Test fun filmMarkedBeforeTheCacheLoadedKeepsTheStoredHistory() = runBlocking {
        repository.markMovieWatched(4)
        assertEquals(setOf(1, 2, 3, 4), storedMovies())
        assertEquals(setOf("show_tmdb:10:1:1"), storedEpisodes())
    }

    @Test fun filmUnmarkedBeforeTheCacheLoadedRemovesOnlyThatFilm() = runBlocking {
        repository.markMovieUnwatched(2)
        assertEquals(setOf(1, 3), storedMovies())
        assertEquals(setOf("show_tmdb:10:1:1"), storedEpisodes())
    }

    @Test fun episodeMarkedBeforeTheCacheLoadedKeepsTheStoredHistory() = runBlocking {
        repository.markEpisodeWatched(10, 1, 2)
        assertEquals(setOf(1, 2, 3), storedMovies())
        assertEquals(setOf("show_tmdb:10:1:1", "show_tmdb:10:1:2"), storedEpisodes())
    }

    @Test fun seasonMarkedBeforeTheCacheLoadedKeepsTheStoredHistory() = runBlocking {
        repository.markSeasonWatched(10, 1, listOf(2, 3))
        assertEquals(setOf(1, 2, 3), storedMovies())
        assertEquals(setOf("show_tmdb:10:1:1", "show_tmdb:10:1:2", "show_tmdb:10:1:3"), storedEpisodes())
    }

    @Test fun writeWaitingOnALoadThatIsCancelledStillKeepsTheStoredHistory() = runBlocking {
        // Home cancels its tick pass - and the cache load inside it - whenever new rows land.
        val entered = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { syncService.getWatchedMovies() } coAnswers {
            if (calls++ == 0) {
                entered.complete(Unit)
                awaitCancellation()
            }
            emptySet()
        }
        val otherLoad = launch { repository.initializeWatchedCache() }
        entered.await()
        val mark = launch { repository.markMovieWatched(4) }
        // A local write must complete even while the provider read is still stuck.
        withTimeout(2_000) { mark.join() }
        otherLoad.cancelAndJoin()

        assertEquals(setOf(1, 2, 3, 4), storedMovies())
    }

    @Test fun historyRestoredWhileTheWriteLoadsIsNotOverwritten() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayedStore = object : DataStore<Preferences> by store {
            override val data = flow {
                val oldSnapshot = store.data.value
                entered.complete(Unit)
                release.await()
                emit(oldSnapshot)
                emitAll(store.data)
            }
        }
        every { any<Context>().traktDataStore } returns delayedStore
        val mark = launch { repository.markMovieWatched(4) }
        entered.await()
        // A cloud restore writes the snapshot and empties the caches while the write still loads.
        store.updateData { it.toMutablePreferences().apply { this[moviesKey] = gson.toJson(listOf(7, 8)) } }
        repository.clearAllProfileCaches()
        release.complete(Unit)
        mark.join()

        assertEquals(setOf(4, 7, 8), storedMovies())
    }

    @Test fun firstRemoteLoadDoesNotUndoALocalUnwatch() = runBlocking {
        repository.markMovieUnwatched(2)
        coEvery { syncService.getWatchedMovies() } returns setOf(1, 2, 3)
        repository.initializeWatchedCache()
        assertEquals(setOf(1, 3), repository.getWatchedMoviesFromCache())
        assertEquals(setOf(1, 3), storedMovies())
    }

    @Test fun concurrentMarksPreserveBothChangesAndTheExistingSnapshot() = runBlocking {
        val one = launch { repository.markMovieWatched(4) }
        val two = launch { repository.markMovieUnwatched(2) }
        one.join()
        two.join()
        assertEquals(setOf(1, 3, 4), storedMovies())
    }

    @Test fun watchedOnAHomeServerIsAddedToTheStoredHistory() = runBlocking {
        val now = System.currentTimeMillis()
        fun entry(type: MediaType, id: Int, season: Int?, episode: Int?, positionMs: Long = 0L) = HomeServerWatchEntry(
            mediaType = type, tmdbId = id, title = "Title $id", year = null, season = season, episode = episode,
            episodeTitle = null, positionMs = positionMs, durationMs = 3_600_000L, lastPlayedAtMs = now - 1_000L
        )
        // Unmarked here, so what the server still says of it is old.
        repository.markMovieUnwatched(5)
        val state = HomeServerWatchState(
            watched = listOf(entry(MediaType.MOVIE, 4, null, null), entry(MediaType.MOVIE, 5, null, null),
                entry(MediaType.TV, 10, 1, 2)),
            inProgress = listOf(entry(MediaType.MOVIE, 6, null, null, positionMs = 1_800_000L)),
            nextUp = listOf(entry(MediaType.TV, 10, 1, 3))
        )
        assertTrue(repository.importHomeServerWatchState(state, isComplete = true))
        assertEquals(setOf(1, 2, 3, 4), storedMovies())
        assertEquals(setOf("show_tmdb:10:1:1", "show_tmdb:10:1:2"), storedEpisodes())
        val row = gson.fromJson(store.data.value[stringPreferencesKey("local_continue_watching_v1")],
            Array<ContinueWatchingItem>::class.java)
        assertEquals(setOf(6, 10), row.map { it.id }.toSet())
        assertEquals(1_800L, row.single { it.id == 6 }.resumePositionSeconds)
        assertFalse("nothing new the second time", repository.importHomeServerWatchState(state, isComplete = true))
        // Nothing of this goes to a tracker.
        coVerify(exactly = 0) { syncService.markMovieWatched(any(), any()) }
    }
}
