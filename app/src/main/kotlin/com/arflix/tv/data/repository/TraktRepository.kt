package com.arflix.tv.data.repository

import android.content.Context

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.R
import com.arflix.tv.data.api.*
import com.arflix.tv.data.model.calendarShowIds
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.NextEpisode
import com.arflix.tv.data.model.SportsAddonCapabilities
import com.arflix.tv.util.ContinueWatchingSelector
import com.arflix.tv.util.EpisodePointer
import com.arflix.tv.util.EpisodeProgressSnapshot
import com.arflix.tv.util.WatchedEpisodeSnapshot
import com.arflix.tv.util.Constants
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.appString
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.traktDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Repository for Trakt.tv API interactions
 *
 * This repository now uses TraktSyncService for watched state management,
 * which ensures Supabase is the source of truth for all watched data.
 *
 * Key changes:
 * - Watched state queries Supabase, not local cache
 * - Mark watched/unwatched writes to Supabase first, then syncs to Trakt
 * - Continue Watching uses Supabase data augmented with Trakt progress API
 */
/** How a list the user emptied is stored; a list that was never made has no value at all. */
private const val EMPTY_LIST = "[]"

@Singleton
class TraktRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val traktApi: TraktApi,
    private val tmdbApi: TmdbApi,
    private val okHttpClient: OkHttpClient,
    private val syncServiceProvider: Provider<TraktSyncService>,
    private val profileManager: ProfileManager,
    private val mdbListRepository: MdbListRepository,
    private val syncProviderStore: com.arflix.tv.data.repository.sync.SyncProviderStore,
    private val weTrakrProvider: com.arflix.tv.data.repository.wetrakr.WeTrakrRemoteProvider,
    private val simklSyncService: com.arflix.tv.data.repository.simkl.SimklSyncService,
    private val continueWatchingUpdates: ContinueWatchingUpdates,
    @javax.inject.Named("traktAuth") private val traktAuthApi: TraktApi = traktApi,
    private val traktSession: TraktSession = TraktSession(context, profileManager, traktAuthApi),
    private val homeServers: dagger.Lazy<HomeServerRepository>? = null
) {
    private val gson = Gson()
    private val watchlistHttpClient by lazy { okHttpClient }

    // Lazy sync service to avoid circular dependency
    private val syncService: TraktSyncService by lazy { syncServiceProvider.get() }

    // User ID key for Supabase sync (shared across profiles)
    private val USER_ID_KEY = stringPreferencesKey("user_id")
    private val clientId = Constants.TRAKT_CLIENT_ID
    private val clientSecret = Constants.TRAKT_CLIENT_SECRET
    private val PERSONAL_LIST_PAGE_SIZE = 100
    // Profile-scoped preference keys - each profile has its own Trakt connection
    private fun accessTokenKey() = profileManager.profileStringKey("trakt_access_token")
    private fun refreshTokenKey() = profileManager.profileStringKey("trakt_refresh_token")
    private fun expiresAtKey() = profileManager.profileLongKey("trakt_expires_at")
    private fun includeSpecialsKey() = profileManager.profileBooleanKey("include_specials")
    private fun dismissedContinueWatchingKey() = profileManager.profileStringKey("trakt_dismissed_continue_watching_v1")
    // v5 invalidates snapshots written by the old 50-show/18-month resolver.
    // Keeping that snapshot would make the corrected resolver appear broken
    // until the old five-minute cache expired.
    // Scoped by tracker as well as profile. The snapshot is what Home paints
    // before any network call returns, and each tracker answers with a different
    // list, so a shared key made switching tracker show the previous one's row
    // until the new fetch landed — up to half a minute of a stale, often much
    // shorter, Continue Watching. Keeping one snapshot per tracker also means
    // switching back paints the right row instantly.
    private suspend fun continueWatchingCacheKey() =
        profileManager.profileStringKey("trakt_continue_watching_cache_v5_${syncProviderCacheTag()}")

    private suspend fun syncProviderCacheTag(): String =
        runCatching { syncProviderStore.getProvider().name.lowercase(Locale.US) }.getOrDefault("none")
    // Local Continue Watching for profiles without Trakt - stores progress locally per profile
    private fun localContinueWatchingKey() = profileManager.profileStringKey("local_continue_watching_v1")
    private fun localWatchedMoviesKey() = profileManager.profileStringKey("local_watched_movies_v1")
    private fun localWatchedEpisodesKey() = profileManager.profileStringKey("local_watched_episodes_v1")

    @Volatile private var activeCacheProfileId: String? = null
    @Volatile private var cachedContinueWatching: List<ContinueWatchingItem> = emptyList()
    @Volatile private var cachedContinueWatchingProfileId: String? = null
    @Volatile private var continueWatchingFetching = false
    @Volatile private var continueWatchingFetchingProfileId: String? = null
    private var lastContinueWatchingFetch = 0L
    private val CONTINUE_WATCHING_CACHE_MS = 300_000L // 5 minute cache to reduce API calls and improve performance
    // Keep this in lockstep with the web client. Trakt's watched-shows endpoint
    // is paginated, so a small client-side cap silently made Android disagree
    // with Trakt and web for users with larger histories.
    private val TRAKT_UP_NEXT_SHOW_LIMIT = 300
    private val MAX_SHOW_PROGRESS_FILE_BYTES = 2_000_000L
    private val SHOW_PROGRESS_REVALIDATE_DELAY_MS = 3_000L
    private val TRAKT_ABSENT_RECHECK_MS = 24 * 60 * 60 * 1000L
    private val TRAKT_PRESENCE_LOOKUPS_PER_READ = 12
    /** A next episode worked out today is shown without asking TMDB again for this long. */
    private val MDBLIST_UP_NEXT_FRESH_MS = 6 * 60 * 60 * 1000L

    private fun currentProfileId(): String = profileManager.getProfileIdSync().ifBlank { "default" }

    @Synchronized
    private fun ensureProfileCacheScope() {
        val profileId = currentProfileId()
        if (activeCacheProfileId == profileId) return
        activeCacheProfileId = profileId
        clearProfileScopedMemoryCaches(clearPreloaded = false)
    }

    @Synchronized
    private fun clearProfileScopedMemoryCaches(clearPreloaded: Boolean) {
        watchedMoviesCache.clear()
        movieWatchedAtMs.clear()
        watchedEpisodesCache.clear()
        episodeWriteGenerations.clear()
        movieWriteGenerations.clear()
        cacheInitialized = false
        watchedCacheGeneration++
        watchedCacheReloads.reset()
        showWatchedEpisodesCache.clear()
        showWatchedCacheTime = 0L
        showCompletionCache.clear()
        tmdbToTraktIdCache.clear()
        tmdbToTraktCachePopulatedAtMs = 0L
        // Per-show answers are saved per profile and reload for the new one on first use.
        forgetShowProgress(deleteSaved = false)
        cachedContinueWatching = emptyList()
        cachedContinueWatchingProfileId = null
        lastContinueWatchingFetch = 0L
        continueWatchingFetching = false
        continueWatchingFetchingProfileId = null
        lastScrobbleKey = null
        lastScrobbleTime = 0L
        if (clearPreloaded) {
            preloadedProfileCache.clear()
        }
    }

    // ========== Authentication ==========

    /**
     * Check if current profile is authenticated with Trakt
     */
    val isAuthenticated: Flow<Boolean> = profileManager.activeProfileId
        .combine(context.traktDataStore.data) { profileId, prefs ->
            !prefs[profileManager.profileStringKeyFor(profileId, "trakt_access_token")].isNullOrBlank()
        }
        .distinctUntilChanged()

    val connection = traktSession.connection

    /** Set while the connected profile has had no usable token; see [TraktSession.syncPause]. */
    val syncPause = traktSession.syncPause

    /**
     * Get token expiration timestamp (seconds since epoch) for current profile
     */
    suspend fun getTokenExpiration(): Long? {
        val prefs = context.traktDataStore.data.first()
        return prefs[expiresAtKey()]
    }

    /**
     * Get formatted token expiration date
     */
    suspend fun getTokenExpirationDate(): String? {
        val expiresAt = getTokenExpiration() ?: return null
        val expirationDate = java.time.Instant.ofEpochSecond(expiresAt)
        val formatter = java.time.format.DateTimeFormatter
            .ofPattern("MMM dd, yyyy")
            .withZone(java.time.ZoneId.systemDefault())
        return formatter.format(expirationDate)
    }

    private val deviceActivation = TraktDeviceActivation()

    suspend fun getDeviceCode(): TraktDeviceCode = deviceActivation.request {
        check(clientId.isNotBlank() && clientSecret.isNotBlank()) { "Trakt credentials missing in this APK" }
        traktAuthApi.getDeviceCode(DeviceCodeRequest(clientId))
    }

    suspend fun pollForToken(deviceCode: String): TraktToken {
        val profileId = currentProfileId()
        val token = requestTraktToken(
            directFallback = {
                traktAuthApi.pollToken(
                    TokenPollRequest(
                        code = deviceCode,
                        clientId = clientId,
                        clientSecret = clientSecret
                    )
                )
            }
        )
        traktSession.save(token, profileId)
        return token
    }

    private suspend fun requestTraktToken(
        directFallback: suspend () -> TraktToken
    ): TraktToken {
        if (clientSecret.isBlank()) {
            throw IllegalStateException("Trakt credentials missing in this APK")
        }
        return directFallback()
    }

    suspend fun refreshTokenIfNeeded(force: Boolean = false, rejectedAccessToken: String? = null): String? =
        traktSession.accessToken(force = force, rejectedAccessToken = rejectedAccessToken)

    /**
     * Set the user ID for Supabase sync (called after login)
     */
    suspend fun setUserId(userId: String) {
        context.traktDataStore.edit { prefs ->
            prefs[USER_ID_KEY] = userId
        }
    }

    /**
     * Load tokens from Supabase profile
     */
    suspend fun loadTokensFromProfile(traktToken: JsonObject?) {
        // Trakt credentials never come from the cloud: each device signs in for itself
        // (see TraktSession).
    }

    suspend fun logout() {
        ensureProfileCacheScope()
        traktSession.disconnect()
        clearProfileScopedMemoryCaches(clearPreloaded = false)
    }

    suspend fun exportDismissedContinueWatchingForProfiles(profileIds: List<String>): Map<String, String> {
        val prefs = context.settingsDataStore.data.first()
        val out = LinkedHashMap<String, String>()
        profileIds.forEach { profileId ->
            val key = profileManager.profileStringKeyFor(profileId, "trakt_dismissed_continue_watching_v1")
            val raw = prefs[key]?.trim().orEmpty()
            if (raw.isNotEmpty()) {
                out[profileId] = raw
            }
        }
        return out
    }

    suspend fun importDismissedContinueWatchingForProfiles(values: Map<String, String>) {
        context.settingsDataStore.edit { prefs ->
            values.forEach { (profileId, raw) ->
                val key = profileManager.profileStringKeyFor(profileId, "trakt_dismissed_continue_watching_v1")
                // Both sides keep what they hid: the account may not have this device's last one yet. An
                // entry that was watched again since is ignored by its time, so none has to be removed.
                val hidden = parseDismissedMap(prefs[key])
                parseDismissedMap(raw.trim()).forEach { (item, at) -> hidden[item] = maxOf(at, hidden[item] ?: 0L) }
                if (hidden.isNotEmpty()) prefs[key] = encodeDismissedMap(hidden)
            }
        }
    }

    suspend fun exportLocalContinueWatchingForProfiles(profileIds: List<String>): Map<String, List<ContinueWatchingItem>> {
        val prefs = context.traktDataStore.data.first()
        val out = LinkedHashMap<String, List<ContinueWatchingItem>>()
        profileIds.forEach { profileId ->
            val key = profileManager.profileStringKeyFor(profileId, "local_continue_watching_v1")
            val json = prefs[key]?.trim().orEmpty()
            if (json.isBlank()) return@forEach
            val items = decodeContinueWatchingList(json)
            // An emptied list is told to the other devices too; only an unreadable one is left out.
            if (items.isNotEmpty() || json == EMPTY_LIST) {
                out[profileId] = items
            }
        }
        return out
    }

    suspend fun importLocalContinueWatchingForProfiles(values: Map<String, List<ContinueWatchingItem>?>) {
        context.traktDataStore.edit { prefs ->
            values.forEach { (profileId, items) ->
                if (items == null) return@forEach
                val validItems = sanitizeContinueWatchingItems(items)
                // A corrupt non-empty snapshot must not erase this device's valid history.
                if (items.isNotEmpty() && validItems.isEmpty()) return@forEach
                val key = profileManager.profileStringKeyFor(profileId, "local_continue_watching_v1")
                if (validItems.isEmpty()) {
                    // A device that never had a list says nothing; one that had stays an empty one.
                    if (prefs[key] != null) prefs[key] = EMPTY_LIST
                } else {
                    prefs[key] = gson.toJson(validItems.take(Constants.MAX_CONTINUE_WATCHING))
                }
            }
        }
    }

    /**
     * Folds another device's saved resume points into this device's, keeping the
     * more recent entry per episode.
     *
     * Unlike [importLocalContinueWatchingForProfiles] this never replaces the
     * local list, because both devices write to it: a straight replace would
     * throw away progress made here since the snapshot was taken. This store is
     * the only place an exact resume position exists — trackers record a
     * percentage and no position — so it has to survive the round trip.
     */
    suspend fun mergeLocalContinueWatchingForProfiles(values: Map<String, List<ContinueWatchingItem>?>) {
        // One entry per title, matching what the decoder keeps on the way back out.
        fun showKey(item: ContinueWatchingItem) = "${item.mediaType}:${item.id}"
        val freshness = compareBy<ContinueWatchingItem> { it.updatedAtMs }
            .thenBy { it.resumePositionSeconds }
            .thenBy { it.progress }

        context.traktDataStore.edit { prefs ->
            values.forEach { (profileId, incoming) ->
                if (incoming.isNullOrEmpty()) return@forEach
                val remoteItems = sanitizeContinueWatchingItems(incoming)
                if (remoteItems.isEmpty()) return@forEach
                val key = profileManager.profileStringKeyFor(profileId, "local_continue_watching_v1")
                val existing = decodeContinueWatchingList(prefs[key]?.trim().orEmpty())

                val merged = (existing + remoteItems)
                    .groupBy(::showKey)
                    .map { (_, matches) -> matches.maxWith(freshness) }
                    .sortedByDescending { it.updatedAtMs }
                    .take(Constants.MAX_CONTINUE_WATCHING)
                if (merged.isNotEmpty()) {
                    prefs[key] = gson.toJson(merged)
                }
            }
        }
    }

    suspend fun exportLocalWatchedMoviesForProfiles(profileIds: List<String>): Map<String, List<Int>> {
        val prefs = context.traktDataStore.data.first()
        val out = LinkedHashMap<String, List<Int>>()
        profileIds.forEach { profileId ->
            val key = profileManager.profileStringKeyFor(profileId, "local_watched_movies_v1")
            val json = prefs[key]?.trim().orEmpty()
            if (json.isBlank()) return@forEach
            val ids = decodeIntList(json)
            if (ids.isNotEmpty() || json == EMPTY_LIST) {
                out[profileId] = ids
            }
        }
        return out
    }

    /** [known] is what this device held when the download was merged; marks changed since then are kept. */
    suspend fun importLocalWatchedMoviesForProfiles(values: Map<String, List<Int>>, known: Map<String, List<Int>> = emptyMap()) {
        context.traktDataStore.edit { prefs ->
            values.forEach { (profileId, ids) ->
                val key = profileManager.profileStringKeyFor(profileId, "local_watched_movies_v1")
                val current = decodeIntList(prefs[key].orEmpty())
                val merged = ItemChangeMerge.withLocalEdits(known[profileId] ?: current, current, ids.distinct())
                if (merged.isNotEmpty() || prefs[key] != null) prefs[key] = gson.toJson(merged)
            }
        }
    }

    suspend fun exportLocalWatchedEpisodesForProfiles(profileIds: List<String>): Map<String, List<String>> {
        val prefs = context.traktDataStore.data.first()
        val out = LinkedHashMap<String, List<String>>()
        profileIds.forEach { profileId ->
            val key = profileManager.profileStringKeyFor(profileId, "local_watched_episodes_v1")
            val json = prefs[key]?.trim().orEmpty()
            if (json.isBlank()) return@forEach
            val keys = decodeStringList(json)
            if (keys.isNotEmpty() || json == EMPTY_LIST) {
                out[profileId] = keys
            }
        }
        return out
    }

    suspend fun importLocalWatchedEpisodesForProfiles(values: Map<String, List<String>>, known: Map<String, List<String>> = emptyMap()) {
        context.traktDataStore.edit { prefs ->
            values.forEach { (profileId, keys) ->
                val key = profileManager.profileStringKeyFor(profileId, "local_watched_episodes_v1")
                val current = decodeStringList(prefs[key].orEmpty())
                val merged = ItemChangeMerge.withLocalEdits(known[profileId] ?: current, current, keys.distinct())
                if (merged.isNotEmpty() || prefs[key] != null) prefs[key] = gson.toJson(merged)
            }
        }
    }

    private suspend fun getAuthHeader(): String? {
        ensureProfileCacheScope()
        val token = refreshTokenIfNeeded() ?: return null
        return "Bearer $token"
    }

    /**
     * Fetches the Trakt username for the currently authenticated profile.
     * Returns null gracefully if not authenticated or if the request fails — a
     * failed username fetch must never break the auth or sync flow.
     */
    suspend fun fetchUsername(): String? = checkSession().getOrNull()

    /** The username when the stored session really works; otherwise why it does not. */
    suspend fun checkSession(): Result<String?> = withContext(Dispatchers.IO) {
        try {
            Result.success(traktSession.authorized { auth -> traktApi.getMe(auth = auth, clientId = clientId).username })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun hasStoredTraktTokenForCurrentProfile(): Boolean {
        ensureProfileCacheScope()
        val prefs = context.traktDataStore.data.first()
        return !prefs[accessTokenKey()].isNullOrBlank()
    }

    // ========== Watched History ==========

    private suspend fun getAllWatchedMovies(auth: String): List<TraktWatchedMovie> {
        val all = mutableListOf<TraktWatchedMovie>()
        val seen = LinkedHashSet<String>()
        var page = 1
        val limit = 250

        while (true) {
            val pageItems = traktApi.getWatchedMovies(
                auth = auth,
                clientId = clientId,
                version = "2",
                page = page,
                limit = limit
            )
            if (appendUniqueTraktPage(all, seen, pageItems, ::watchedMovieIdentity) == 0) break
            page++
        }

        return all
    }

    private suspend fun getAllWatchedShows(auth: String): List<TraktWatchedShow> {
        val all = mutableListOf<TraktWatchedShow>()
        val seen = LinkedHashSet<String>()
        var page = 1
        // Trakt caps watched-show responses that include progress at 100 rows.
        // Asking for 250 can return a partial response or an unreliable page
        // boundary, which made the first sync contain only a fraction of the
        // user's Up Next shows.
        val limit = 100

        while (true) {
            val pageItems = traktApi.getWatchedShows(
                auth = auth,
                clientId = clientId,
                version = "2",
                page = page,
                limit = limit,
                extended = "progress"
            )
            if (appendUniqueTraktPage(all, seen, pageItems, ::watchedShowIdentity) == 0) break
            page++
        }

        return all
    }

    suspend fun getWatchedMovies(): Set<Int> {
        val auth = getAuthHeader() ?: return emptySet()
        return try {
            val profileId = currentProfileId()
            val watched = getAllWatchedMovies(auth)
            rememberMovieWatchDates(profileId, watched.mapNotNull { row ->
                row.movie.ids.tmdb?.let { it to parseIso8601(row.lastWatchedAt.orEmpty()) }
            })
            watched.mapNotNull { it.movie.ids.tmdb }.toSet()
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptySet()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptySet()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptySet()
        }
    }

    suspend fun getWatchedEpisodes(): Set<String> {
        val auth = getAuthHeader() ?: return emptySet()
        return try {
            val watched = getAllWatchedShows(auth)
            val episodes = mutableSetOf<String>()
            watched.forEach { show ->
                val tmdbId = show.show.ids.tmdb ?: return@forEach
                show.seasons?.forEach { season ->
                    season.episodes.forEach { ep ->
                        buildEpisodeKey(
                            traktEpisodeId = null,
                            showTraktId = null,
                            showTmdbId = tmdbId,
                            season = season.number,
                            episode = ep.number
                        )?.let { episodes.add(it) }
                    }
                }
            }
            episodes
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptySet()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptySet()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptySet()
        }
    }

    /**
     * Mark movie as watched - updates local cache immediately (optimistic), then syncs to backend
     */
    suspend fun markMovieWatched(tmdbId: Int) {
        loadWatchedCacheBeforeWrite()
        // OPTIMISTIC UPDATE: Update caches immediately so the UI responds instantly
        updateWatchedCache(tmdbId, null, null, true)
        persistLocalWatchedSnapshotForCurrentProfile()
        removeFromContinueWatchingCache(tmdbId, null, null, MediaType.MOVIE)
        markContinueWatchingEntryWatched(MediaType.MOVIE, tmdbId, null, null)
        homeServers?.get()?.sendWatchedMark(tmdbId, season = null, episodes = emptyList(), watched = true)

        // Then sync to backend in background
        try {
            syncService.markMovieWatched(tmdbId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in syncProviderStore.writeProviders()) {
            try {
                simklSyncService.markWatched(com.arflix.tv.data.model.MediaType.MOVIE, tmdbId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in syncProviderStore.writeProviders()) {
            try {
                weTrakrProvider.markWatched(com.arflix.tv.data.model.MediaType.MOVIE, tmdbId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    /**
     * Mark movie as unwatched - updates local cache immediately (optimistic), then syncs to backend
     */
    suspend fun markMovieUnwatched(tmdbId: Int) {
        loadWatchedCacheBeforeWrite()
        // OPTIMISTIC UPDATE: Update cache immediately so the UI responds instantly
        updateWatchedCache(tmdbId, null, null, false)
        persistLocalWatchedSnapshotForCurrentProfile()
        clearContinueWatchingEntryWatched(MediaType.MOVIE, tmdbId, null, null)
        homeServers?.get()?.sendWatchedMark(tmdbId, season = null, episodes = emptyList(), watched = false)

        // Then sync to backend in background
        try {
            syncService.markMovieUnwatched(tmdbId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in syncProviderStore.writeProviders()) {
            try {
                simklSyncService.markUnwatched(com.arflix.tv.data.model.MediaType.MOVIE, tmdbId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in syncProviderStore.writeProviders()) {
            try {
                weTrakrProvider.markWatched(com.arflix.tv.data.model.MediaType.MOVIE, tmdbId, watched = false)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    /**
     * Mark episode as watched - updates local cache immediately (optimistic), then syncs to backend
     */
    suspend fun markEpisodeWatched(showTmdbId: Int, season: Int, episode: Int, isAnime: Boolean = false) {
        loadWatchedCacheBeforeWrite()
        // OPTIMISTIC UPDATE: Update all caches immediately so the UI responds instantly
        updateWatchedCache(showTmdbId, season, episode, true)
        updateShowWatchedCache(showTmdbId, season, episode, true)
        persistLocalWatchedSnapshotForCurrentProfile()
        removeFromContinueWatchingCache(showTmdbId, season, episode)
        markContinueWatchingEntryWatched(MediaType.TV, showTmdbId, season, episode)
        homeServers?.get()?.sendWatchedMark(showTmdbId, season, listOf(episode), watched = true)

        // Then sync to backend in background (don't block UI on network)
        try {
            val traktShowId = tmdbToTraktIdCache[showTmdbId]
            syncService.markEpisodeWatched(showTmdbId, season, episode, traktShowId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.e("TraktRepository", "Failed to persist episode watched state", e)
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in syncProviderStore.writeProviders()) {
            try {
                simklSyncService.markWatched(com.arflix.tv.data.model.MediaType.TV, showTmdbId, season, episode, isAnime = isAnime)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.e("TraktRepository", "Failed to mirror episode watched state to Simkl", e)
            }
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in syncProviderStore.writeProviders()) {
            try {
                weTrakrProvider.markWatched(com.arflix.tv.data.model.MediaType.TV, showTmdbId, season, episode)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.e("TraktRepository", "Failed to mirror episode watched state to Simkl", e)
            }
        }
    }

    /**
     * Mark episode watched in local caches and Supabase without sending another Trakt request.
     */
    suspend fun markEpisodeWatchedWithoutTraktSync(showTmdbId: Int, season: Int, episode: Int) {
        loadWatchedCacheBeforeWrite()
        updateWatchedCache(showTmdbId, season, episode, true)
        updateShowWatchedCache(showTmdbId, season, episode, true)
        persistLocalWatchedSnapshotForCurrentProfile()
        removeFromContinueWatchingCache(showTmdbId, season, episode)

        try {
            val traktShowId = tmdbToTraktIdCache[showTmdbId]
            syncService.markEpisodeWatchedInSupabaseOnly(showTmdbId, season, episode, traktShowId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            AppLogger.e("TraktRepository", "Failed to mark episode watched in Supabase", e)
        }
    }

    /**
     * Mark episode as unwatched - updates local cache immediately (optimistic), then syncs to backend
     * @param syncTrakt If true (default), also syncs to Trakt. Set false when batch Trakt removal is already done.
     */
    suspend fun markEpisodeUnwatched(showTmdbId: Int, season: Int, episode: Int, syncTrakt: Boolean = true, isAnime: Boolean = false) {
        loadWatchedCacheBeforeWrite()
        // OPTIMISTIC UPDATE: Update all caches immediately so the UI responds instantly
        updateWatchedCache(showTmdbId, season, episode, false)
        updateShowWatchedCache(showTmdbId, season, episode, false)
        persistLocalWatchedSnapshotForCurrentProfile()
        clearContinueWatchingEntryWatched(MediaType.TV, showTmdbId, season, episode)

        // Then sync to backend in background (skip if batch Trakt removal already handled it)
        if (syncTrakt) {
            homeServers?.get()?.sendWatchedMark(showTmdbId, season, listOf(episode), watched = false)
            try {
                syncService.markEpisodeUnwatched(showTmdbId, season, episode)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
            if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in syncProviderStore.writeProviders()) {
                try {
                    simklSyncService.markUnwatched(com.arflix.tv.data.model.MediaType.TV, showTmdbId, season, episode, isAnime = isAnime)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in syncProviderStore.writeProviders()) {
                try {
                    weTrakrProvider.markWatched(com.arflix.tv.data.model.MediaType.TV, showTmdbId, season, episode, watched = false)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
        }
    }

    // ========== Scrobbling ==========

    // Queue-based scrobbling to prevent duplicate API calls
    private var lastScrobbleKey: String? = null
    private var lastScrobbleTime: Long = 0
    private val SCROBBLE_DEBOUNCE_MS = 5000L // 5 second debounce

    private suspend fun <T> executeWithRetry(
        operation: String,
        maxAttempts: Int = 3,
        initialDelayMs: Long = 1000,
        block: suspend () -> T
    ): T? {
        var attempt = 1
        var delayMs = initialDelayMs
        while (attempt <= maxAttempts) {
            try {
                return block()
            } catch (e: HttpException) {
                val code = e.code()
                val shouldRetry = code == 429 || code >= 500 || code == 401
                if (code == 401) {
                    val rejected = e.response()?.raw()?.request?.header("Authorization")?.removePrefix("Bearer ")
                    refreshTokenIfNeeded(force = true, rejectedAccessToken = rejected)
                }
                if (!shouldRetry || attempt == maxAttempts) {
                    return null
                }
                delay(delayMs)
                delayMs = (delayMs * 2).coerceAtMost(10000)
                attempt++
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                if (attempt == maxAttempts) {
                    return null
                }
                delay(delayMs)
                delayMs = (delayMs * 2).coerceAtMost(10000)
                attempt++
            }
        }
        return null
    }

    /**
     * Scrobble Start - Called when playback begins
     */
    suspend fun scrobbleStart(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ): TraktScrobbleResponse? {
        val body = buildScrobbleBody(mediaType, tmdbId, progress, season, episode)
        return executeWithRetry("Scrobble start") {
            val auth = getAuthHeader() ?: throw IllegalStateException("Missing auth")
            traktApi.scrobbleStart(auth, clientId, "2", body)
        }
    }

    /**
     * Scrobble Pause - Called when playback is paused (saves progress)
     * Uses queue-based deduplication
     */
    suspend fun scrobblePause(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ): TraktScrobbleResponse? {
        val key = "$tmdbId-$season-$episode"
        val now = System.currentTimeMillis()

        // Debounce duplicate calls
        if (key == lastScrobbleKey && now - lastScrobbleTime < SCROBBLE_DEBOUNCE_MS) {
            return null
        }

        lastScrobbleKey = key
        lastScrobbleTime = now

        val body = buildScrobbleBody(mediaType, tmdbId, progress, season, episode)
        return executeWithRetry("Scrobble pause") {
            val auth = getAuthHeader() ?: throw IllegalStateException("Missing auth")
            traktApi.scrobblePause(auth, clientId, "2", body)
        }
    }

    /**
     * Scrobble Pause Immediate - Bypass queue for instant pause
     */
    suspend fun scrobblePauseImmediate(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ): TraktScrobbleResponse? {
        val body = buildScrobbleBody(mediaType, tmdbId, progress, season, episode)
        return executeWithRetry("Scrobble pause immediate") {
            val auth = getAuthHeader() ?: throw IllegalStateException("Missing auth")
            traktApi.scrobblePause(auth, clientId, "2", body)
        }
    }

    /**
     * Periodic in-playback progress write. A pause, deliberately — not a start.
     *
     * Opening a scrobble session *removes* the title's sync/playback record, and
     * only a pause or a stop writes one back. Repeating scrobble/start therefore
     * keeps Trakt's "now watching" alive while leaving nothing behind: a TV
     * switched off mid-episode threw away the whole session's viewing, and for a
     * show with no completed episodes it also took away the only thing putting
     * that show in Continue Watching at all.
     *
     * Trakt cannot hold a live watching session and a resume point at the same
     * time, so this takes the resume point. A pause is accepted with no session
     * open, which makes each beat self-contained; the start sent once at play
     * time still registers "now watching", and [getWatchingNowCandidate] covers
     * the window before the first beat lands.
     */
    suspend fun scrobbleHeartbeat(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ) {
        scrobblePauseImmediate(mediaType, tmdbId, progress, season, episode)
    }

    /**
     * Scrobble Stop - Called when playback ends
     * Auto-marks as watched if progress >= threshold
     */
    suspend fun scrobbleStop(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ): TraktScrobbleResponse? {
        val body = buildScrobbleBody(mediaType, tmdbId, progress, season, episode)
        val response = executeWithRetry("Scrobble stop") {
            val auth = getAuthHeader() ?: throw IllegalStateException("Missing auth")
            traktApi.scrobbleStop(auth, clientId, "2", body)
        }

        // Auto-mark as watched if progress >= threshold
        if (progress >= Constants.WATCHED_THRESHOLD) {
            if (mediaType == MediaType.MOVIE) {
                markMovieWatched(tmdbId)
                updateWatchedCache(tmdbId, null, null, true)
            } else if (season != null && episode != null) {
                markEpisodeWatched(tmdbId, season, episode)
                updateWatchedCache(tmdbId, season, episode, true)
            }
        }

        return response
    }

    /**
     * Scrobble Stop Immediate - Bypass queue for instant stop
     */
    suspend fun scrobbleStopImmediate(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ): TraktScrobbleResponse? {
        val body = buildScrobbleBody(mediaType, tmdbId, progress, season, episode)
        return executeWithRetry("Scrobble stop immediate") {
            val auth = getAuthHeader() ?: throw IllegalStateException("Missing auth")
            traktApi.scrobbleStop(auth, clientId, "2", body)
        }
    }

    private fun buildScrobbleBody(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int?,
        episode: Int?
    ): TraktScrobbleBody {
        return if (mediaType == MediaType.MOVIE) {
            TraktScrobbleBody(
                movie = TraktMovieId(TraktIds(tmdb = tmdbId)),
                progress = progress
            )
        } else {
            TraktScrobbleBody(
                episode = TraktEpisodeId(season = season, number = episode),
                show = TraktShowId(TraktIds(tmdb = tmdbId)),
                progress = progress
            )
        }
    }

    /**
     * Legacy method - delegates to scrobblePause for backwards compatibility
     */
    suspend fun savePlaybackProgress(
        mediaType: MediaType,
        tmdbId: Int,
        progress: Float,
        season: Int? = null,
        episode: Int? = null
    ) {
        scrobblePause(mediaType, tmdbId, progress, season, episode)
    }

    /**
     * Delete playback progress item by ID
     */
    suspend fun deletePlaybackItem(playbackId: Long): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removePlaybackItem(auth, clientId, "2", playbackId)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Delete playback progress for specific content
     */
    suspend fun deletePlaybackForContent(tmdbId: Int, mediaType: MediaType): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            val playback = getAllPlaybackProgress(auth)
            val item = playback.find {
                when (mediaType) {
                    MediaType.MOVIE -> it.movie?.ids?.tmdb == tmdbId
                    MediaType.TV -> it.show?.ids?.tmdb == tmdbId
                }
            }
            if (item != null) {
                traktApi.removePlaybackItem(auth, clientId, "2", item.id)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    // ========== Watched Episodes ==========

    // Cache for TMDB to Trakt ID mapping (populated from watched shows)
    private val tmdbToTraktIdCache = mutableMapOf<Int, Int>()

    /**
     * When the id map was last filled from the watched-shows list.
     *
     * That list only contains shows with a watched episode, so a lookup for any
     * other show can never be satisfied from it. Without this guard every such
     * lookup re-downloaded the entire list before falling through to search —
     * on a cold start that was over a hundred redundant requests, and the main
     * reason Trakt started answering 429.
     */
    @Volatile
    private var tmdbToTraktCachePopulatedAtMs = 0L

    // Cache for watched episodes per show (to avoid repeated API calls)
    private val showWatchedEpisodesCache = mutableMapOf<Int, Set<String>>()
    private var showWatchedCacheTime = 0L
    private val SHOW_CACHE_DURATION_MS = 5 * 60 * 1000L // 5 minutes
    private val showCompletionCache = mutableMapOf<Int, Pair<Boolean, Long>>()
    private val SHOW_COMPLETION_CACHE_MS = 10 * 60 * 1000L
    private val TMDB_TRAKT_ID_CACHE_MS = 10 * 60 * 1000L

    /**
     * Get watched episodes for a specific show (by TMDB ID)
     * Returns a Set of episode keys in format "tmdbId-season-episode"
     * Uses caching to avoid repeated API calls
     */
    suspend fun getWatchedEpisodesForShow(tmdbId: Int): Set<String> {
        val auth = getAuthHeader()
        val prefix = "show_tmdb:$tmdbId:"
        // Issue 4: fence captured BEFORE any suspend/backend call. Local writes
        // with a generation past this point win over the returning response.
        val requestWriteGeneration = watchedWriteGeneration.get()
        val localOptimistic = watchedEpisodesCache.filter { it.startsWith(prefix) }.toSet()

        // For non-Trakt profiles, use the global watched cache (populated from Supabase)
        if (auth == null) {
            val result = localOptimistic

            // Direct Supabase query to catch any records not yet in cache
            try {
                val directKeys = syncService.getWatchedEpisodesForShow(tmdbId)
                if (directKeys.size > result.size) {
                    watchedEpisodesCache.addAll(directKeys)
                    return watchedEpisodesCache.filter { it.startsWith(prefix) }.toSet()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                AppLogger.e("TraktRepository", "Failed to resolve show TMDB ID to Trakt ID", e)
            }

            return result
        }

        // Check cache first (within cache duration)
        val now = System.currentTimeMillis()
        if (now - showWatchedCacheTime < SHOW_CACHE_DURATION_MS) {
            showWatchedEpisodesCache[tmdbId]?.let { cachedSet ->
                // Issue 4: re-read the live optimistic set rather than the snapshot
                // above so a concurrent local mark is never dropped on this path.
                return (cachedSet + watchedEpisodesCache.filter { it.startsWith(prefix) })
            }
        }

        val watchedSet = localOptimistic.toMutableSet()

        try {
            // First try to get Trakt ID from cache
            var traktId = tmdbToTraktIdCache[tmdbId]

            // If not in cache, populate cache from watched shows
            if (traktId == null) {
                populateTmdbToTraktCache()
                traktId = tmdbToTraktIdCache[tmdbId]
            }

            // If still not found, try search API as fallback
            if (traktId == null) {
                traktId = getTraktIdForTmdb(tmdbId, "show")
                if (traktId != null) {
                    tmdbToTraktIdCache[tmdbId] = traktId
                }
            }

            if (traktId == null) {
                // Cache empty result to avoid repeated lookups
                applyLocalWriteFence(prefix, requestWriteGeneration, watchedSet)
                showWatchedEpisodesCache[tmdbId] = watchedSet
                return watchedSet
            }

            // Get show progress which includes per-episode completion status
            val progress = traktApi.getShowProgress(auth, clientId, "2", traktId.toString())

            // Iterate through all seasons and episodes
            progress.seasons?.forEach { season ->
                season.episodes?.forEach { episode ->
                    if (episode.completed) {
                        buildEpisodeKey(
                            traktEpisodeId = null,
                            showTraktId = null,
                            showTmdbId = tmdbId,
                            season = season.number,
                            episode = episode.number
                        )?.let { watchedSet.add(it) }
                    }
                }
            }

            // Cache the result
            // Issue 4: local writes issued after this request started win over
            // stale remote state (Trakt scrobble → progress replication lag).
            applyLocalWriteFence(prefix, requestWriteGeneration, watchedSet)
            showWatchedEpisodesCache[tmdbId] = watchedSet
            showWatchedCacheTime = now

        } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e

        }

        return watchedSet
    }

    /**
     * Issue 4 (Option B): enforce local-write-wins over a stale backend response.
     * Any key whose local write generation advanced past [requestWriteGeneration]
     * (i.e. the user marked watched/unwatched while this request was in flight)
     * is resolved from the live [watchedEpisodesCache], ignoring what Trakt
     * returned. No wall-clock comparison — immune to device clock skew.
     */
    private fun applyLocalWriteFence(
        prefix: String,
        requestWriteGeneration: Long,
        watchedSet: MutableSet<String>
    ) {
        for ((key, writeGen) in episodeWriteGenerations) {
            if (writeGen > requestWriteGeneration && key.startsWith(prefix)) {
                if (watchedEpisodesCache.contains(key)) {
                    watchedSet.add(key)
                } else {
                    watchedSet.remove(key)
                }
            }
        }
    }

    /**
     * Clear the watched episodes cache (call when user marks episode as watched/unwatched)
     */
    fun clearShowWatchedCache() {
        showWatchedEpisodesCache.clear()
        showWatchedCacheTime = 0L
        showCompletionCache.clear()
    }

    /**
     * Update the per-show watched episodes cache directly
     * This ensures immediate UI updates without needing to re-fetch from API
     */
    private fun updateShowWatchedCache(showTmdbId: Int, season: Int, episode: Int, watched: Boolean) {
        val key = buildEpisodeKey(
            traktEpisodeId = null,
            showTraktId = null,
            showTmdbId = showTmdbId,
            season = season,
            episode = episode
        ) ?: return

        val currentSet = showWatchedEpisodesCache[showTmdbId]?.toMutableSet() ?: mutableSetOf()
        if (watched) {
            currentSet.add(key)
        } else {
            currentSet.remove(key)
        }
        showWatchedEpisodesCache[showTmdbId] = currentSet
        // Keep the cache valid
        showWatchedCacheTime = System.currentTimeMillis()
    }

    suspend fun isShowFullyWatched(tmdbId: Int): Boolean = withContext(Dispatchers.IO) {
        val auth = getAuthHeader() ?: return@withContext false
        val now = System.currentTimeMillis()
        showCompletionCache[tmdbId]?.let { (cached, timestamp) ->
            if (now - timestamp < SHOW_COMPLETION_CACHE_MS) {
                return@withContext cached
            }
        }

        try {
            var traktId = tmdbToTraktIdCache[tmdbId]
            if (traktId == null) {
                populateTmdbToTraktCache()
                traktId = tmdbToTraktIdCache[tmdbId]
            }

            if (traktId == null) {
                traktId = getTraktIdForTmdb(tmdbId, "show")
                if (traktId != null) {
                    tmdbToTraktIdCache[tmdbId] = traktId
                }
            }

            if (traktId == null) {
                showCompletionCache[tmdbId] = false to now
                return@withContext false
            }

            val includeSpecials = context.settingsDataStore.data.first()[includeSpecialsKey()] ?: false
            val progress = traktApi.getShowProgress(
                auth,
                clientId,
                "2",
                traktId.toString(),
                specials = includeSpecials.toString(),
                countSpecials = includeSpecials.toString()
            )
            val complete = progress.aired > 0 && progress.completed >= progress.aired
            showCompletionCache[tmdbId] = complete to now
            complete
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            showCompletionCache[tmdbId] = false to now
            false
        }
    }

    /**
     * Sync locally stored Trakt tokens to Supabase if profile is empty.
     */
    suspend fun syncLocalTokensToProfileIfNeeded() {
        // Account-level Supabase token sync is disabled. Cloud sync stores Trakt
        // tokens in the profile payload so one profile cannot overwrite another.
    }

    /**
     * Delete playback progress for a specific episode
     */
    suspend fun deletePlaybackForEpisode(showTmdbId: Int, season: Int, episode: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            val playback = getAllPlaybackProgress(auth)
            val item = playback.find { playbackItem ->
                playbackItem.type == "episode" &&
                    playbackItem.show?.ids?.tmdb == showTmdbId &&
                    playbackItem.episode?.season == season &&
                    playbackItem.episode?.number == episode
            }
            if (item != null) {
                traktApi.removePlaybackItem(auth, clientId, "2", item.id)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Populate the TMDB to Trakt ID cache from watched shows
     */
    private suspend fun populateTmdbToTraktCache() {
        val auth = getAuthHeader() ?: return
        // Refilling changes nothing for a show that was absent the first time,
        // so a miss must not trigger the whole download again.
        if (System.currentTimeMillis() - tmdbToTraktCachePopulatedAtMs < TMDB_TRAKT_ID_CACHE_MS) return
        try {
            val watchedShows = getAllWatchedShows(auth)
            tmdbToTraktCachePopulatedAtMs = System.currentTimeMillis()
            watchedShows.forEach { item ->
                val tmdbId = item.show.ids.tmdb
                val traktId = item.show.ids.trakt
                if (tmdbId != null && traktId != null) {
                    tmdbToTraktIdCache[tmdbId] = traktId
                }
            }
        } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e

        }
    }

    /**
     * Get Trakt ID from TMDB ID using search API (fallback)
     */
    // Whether Trakt has a record of a TMDB title, by "MOVIE:123" / "TV:123": known flag and
    // when it was asked. Kept on disk, since the answer rarely changes.
    private val traktPresence = ConcurrentHashMap<String, Pair<Boolean, Long>>()
    @Volatile private var traktPresenceLoaded = false
    private val traktPresenceMutex = Mutex()

    private fun traktPresenceFile() = java.io.File(context.filesDir, "trakt_tmdb_presence_v1.json")

    /**
     * The titles among [items] that Trakt has no record of. Trakt finds titles by their TMDB id
     * and imports catalogues on its own schedule, so a new or local-market series can be missing
     * from it altogether (often with no IMDb or TVDB id to fall back on). Trakt then accepts no
     * progress for it and never lists it in Continue Watching: this device's saved progress is
     * its only record, and Home keeps it (see ContinueWatchingMerge.merge).
     *
     * Answers are remembered; a missing title is asked again after a day, in case Trakt has
     * imported it since. A lookup that fails counts as known, so an outage never adds cards.
     */
    suspend fun titlesUnknownToTrakt(items: List<ContinueWatchingItem>): Set<Pair<MediaType, Int>> =
        withContext(Dispatchers.IO) {
            val titles = items
                .filter { it.id > 0 && it.addonNativeId.isNullOrBlank() }
                .map { it.mediaType to it.id }
                .distinct()
            if (titles.isEmpty()) return@withContext emptySet()
            loadTraktPresence()
            fun key(title: Pair<MediaType, Int>) = "${title.first}:${title.second}"
            // Checked against the clock now, not at entry: answers stored by this call are newer.
            fun answered(title: Pair<MediaType, Int>): Boolean? = traktPresence[key(title)]?.let { (known, checkedAt) ->
                known.takeIf { known || System.currentTimeMillis() - checkedAt < TRAKT_ABSENT_RECHECK_MS }
            }
            val toAsk = titles.filter { answered(it) == null }.take(TRAKT_PRESENCE_LOOKUPS_PER_READ)
            if (toAsk.isNotEmpty() && !isTraktCircuitOpen()) {
                val permits = Semaphore(4)
                val asked = coroutineScope {
                    toAsk.map { title ->
                        async {
                            permits.withPermit {
                                if (isTraktCircuitOpen()) return@withPermit false
                                val type = if (title.first == MediaType.MOVIE) "movie" else "show"
                                val known = try {
                                    traktApi.searchByTmdb(clientId, title.second, type).any { result ->
                                        (if (type == "movie") result.movie?.ids else result.show?.ids)?.trakt != null
                                    }
                                } catch (e: Exception) {
                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                    val httpEx = e as? HttpException
                                    if (httpEx?.code() == 429) {
                                        tripTraktCircuit(
                                            "tmdb presence",
                                            httpEx.response()?.headers()?.get("Retry-After")?.toLongOrNull()
                                        )
                                    }
                                    return@withPermit false
                                }
                                traktPresence[key(title)] = known to System.currentTimeMillis()
                                true
                            }
                        }
                    }.awaitAll()
                }
                if (asked.any { it }) persistTraktPresence()
            }
            titles.filterTo(mutableSetOf()) { answered(it) == false }
        }

    private suspend fun loadTraktPresence() {
        if (traktPresenceLoaded) return
        traktPresenceMutex.withLock {
            if (traktPresenceLoaded) return
            runCatching {
                val file = traktPresenceFile()
                if (file.exists() && file.length() <= MAX_SHOW_PROGRESS_FILE_BYTES) {
                    val saved = com.google.gson.JsonParser.parseString(file.readText()).asJsonObject
                    saved.entrySet().forEach { (key, value) ->
                        val pair = value.asJsonArray
                        traktPresence.putIfAbsent(key, pair[0].asBoolean to pair[1].asLong)
                    }
                }
            }
            traktPresenceLoaded = true
        }
    }

    private suspend fun persistTraktPresence() {
        traktPresenceMutex.withLock {
            runCatching {
                val json = com.google.gson.JsonObject()
                traktPresence.forEach { (key, value) ->
                    json.add(key, com.google.gson.JsonArray().apply { add(value.first); add(value.second) })
                }
                val target = traktPresenceFile()
                val temporary = java.io.File(target.parentFile, "${target.name}.tmp")
                temporary.writeText(json.toString())
                if (!temporary.renameTo(target)) {
                    temporary.copyTo(target, overwrite = true)
                    temporary.delete()
                }
            }
        }
    }

    private suspend fun getTraktIdForTmdb(tmdbId: Int, type: String): Int? {
        return try {
            val results = traktApi.searchByTmdb(clientId, tmdbId, type)
            val traktId = when (type) {
                "show" -> results.firstOrNull()?.show?.ids?.trakt
                "movie" -> results.firstOrNull()?.movie?.ids?.trakt
                else -> null
            }
            traktId
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            null
        }
    }

    /**
     * The title this account is scrobbling right now, as a Continue Watching
     * candidate.
     *
     * Trakt removes an item from sync/playback for the lifetime of a scrobble
     * session and only exposes it through users/me/watching, so without this the
     * show the user is watching — here or on another device — is missing from
     * Continue Watching until a pause scrobble lands.
     *
     * The endpoint reports no progress, only that the session started at
     * `started_at` and covers the remaining runtime up to `expires_at`; the
     * elapsed head of that window is the resume point a pause would have written.
     */
    private suspend fun getWatchingNowCandidate(auth: String): ContinueWatchingCandidate? {
        val response = traktApi.getWatchingNow(auth, clientId, "2", extended = "full")
        if (!response.isSuccessful) throw HttpException(response)
        // 204 No Content: nothing is playing.
        val watching = response.takeIf { it.isSuccessful }?.body() ?: return null
        if (watching.action == "checkin") return null

        val startedAt = watching.startedAt ?: return null
        val startedMs = parseIso8601(startedAt).takeIf { it > 0L } ?: return null
        val expiresMs = watching.expiresAt?.let(::parseIso8601) ?: 0L
        val runtimeMinutes = when (watching.type) {
            "movie" -> watching.movie?.runtime
            "episode" -> watching.episode?.runtime
            else -> null
        }
        val runtimeSeconds = runtimeMinutesToSeconds(runtimeMinutes)

        // Without a runtime there is nothing to measure the remaining window
        // against. Keep the title visible at whatever progress we already knew
        // rather than dropping it for the length of the session.
        val derivedProgress = if (runtimeSeconds > 0L && expiresMs > startedMs) {
            val remainingSeconds = (expiresMs - startedMs) / 1000L
            (((runtimeSeconds - remainingSeconds).toDouble() / runtimeSeconds) * 100.0)
                .toInt()
                .coerceIn(0, 99)
        } else {
            null
        }

        fun cachedProgressFor(tmdbId: Int, mediaType: MediaType, season: Int?, episode: Int?): Int =
            cachedContinueWatching.firstOrNull {
                it.id == tmdbId && it.mediaType == mediaType &&
                    (mediaType != MediaType.TV || (it.season == season && it.episode == episode))
            }?.progress ?: 0

        val item = when (watching.type) {
            "movie" -> {
                val movie = watching.movie ?: return null
                val tmdbId = movie.ids.tmdb ?: return null
                ContinueWatchingItem(
                    id = tmdbId,
                    title = movie.title,
                    mediaType = MediaType.MOVIE,
                    progress = derivedProgress
                        ?: cachedProgressFor(tmdbId, MediaType.MOVIE, null, null),
                    resumePositionSeconds = 0L,
                    durationSeconds = runtimeSeconds,
                    year = movie.year?.toString() ?: "",
                    updatedAtMs = startedMs
                )
            }
            "episode" -> {
                val episode = watching.episode ?: return null
                val show = watching.show ?: return null
                val tmdbId = show.ids.tmdb ?: return null
                ContinueWatchingItem(
                    id = tmdbId,
                    title = show.title,
                    mediaType = MediaType.TV,
                    progress = derivedProgress
                        ?: cachedProgressFor(tmdbId, MediaType.TV, episode.season, episode.number),
                    resumePositionSeconds = 0L,
                    durationSeconds = runtimeSeconds,
                    season = episode.season,
                    episode = episode.number,
                    episodeTitle = episode.title,
                    year = show.year?.toString() ?: "",
                    updatedAtMs = startedMs
                )
            }
            else -> return null
        }
        return ContinueWatchingCandidate(item = item, lastActivityAt = startedAt)
    }

    /**
     * The timestamps Trakt reports for the data this row is built from, as one
     * comparable string, or null when the call fails.
     *
     * Recorded only after a complete, successful resolve: marking it from a
     * partial result would make the next refresh believe it is already up to
     * date and leave the row wrong until something else invalidated it.
     */
    private suspend fun traktUpNextSignature(auth: String): String? {
        val activities = traktApi.getLastActivities(auth, clientId, "2")
        return listOfNotNull(
            activities.episodes?.watchedAt,
            activities.shows?.hiddenAt
        ).joinToString("|").takeIf { it.isNotBlank() }
    }

    // ── Rate-limit circuit breaker ──
    //
    // Retrying into a 429 is how a throttled account stays throttled: each
    // attempt costs a request and pushes the window out further. After a
    // refusal the row is served from its snapshot for a cooling-off period that
    // doubles with each consecutive failure, so a rate-limited account recovers
    // instead of grinding.
    private val traktBackoff = TraktRequestBackoff()

    private fun isTraktCircuitOpen(): Boolean =
        traktBackoff.isOpen(System.currentTimeMillis())

    private fun tripTraktCircuit(reason: String, retryAfterSeconds: Long? = null) {
        val cooldownMs = traktBackoff.rateLimited(System.currentTimeMillis(), retryAfterSeconds)
        AppLogger.breadcrumb(
            tag = "Trakt",
            message = "circuit_open reason=$reason cooldown=${cooldownMs / 1000}s",
            severity = "warning"
        )
    }

    private fun resetTraktCircuit() {
        traktBackoff.reset()
    }

    private val showProgressCache = TraktShowProgressCache()
    private val showProgressScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val showProgressWriteMutex = Mutex()
    private val pendingShowProgressWrite = java.util.concurrent.atomic.AtomicReference<Pair<java.io.File, String>?>(null)
    @Volatile private var showProgressRevalidation: kotlinx.coroutines.Job? = null
    private val upNextRevalidations = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits when a background re-read found a show's Up Next changed (a new episode aired, say).
     * The cached Continue Watching answer has been dropped; rebuilding the row reads it again.
     */
    val upNextRevalidated: SharedFlow<Unit> get() = upNextRevalidations

    private fun showProgressFile(profileId: String, includeSpecials: Boolean): java.io.File {
        val safeProfile = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return java.io.File(context.filesDir, "trakt_show_progress_v1_${safeProfile}_${if (includeSpecials) "s" else "n"}.json")
    }

    private suspend fun showProgressCacheFor(profileId: String, includeSpecials: Boolean): TraktShowProgressCache {
        if (!showProgressCache.isLoadedFor(profileId, includeSpecials)) {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val file = showProgressFile(profileId, includeSpecials)
                    if (file.exists() && file.length() <= MAX_SHOW_PROGRESS_FILE_BYTES) {
                        decodeTraktShowProgress(file.readText(), gson)
                    } else {
                        emptyList()
                    }
                }.getOrDefault(emptyList())
            }
            if (!showProgressCache.isLoadedFor(profileId, includeSpecials)) {
                showProgressCache.load(profileId, includeSpecials, saved)
            }
        }
        return showProgressCache
    }

    /** Writes the per-show answers; writes queued behind each other keep only the latest. */
    private fun persistShowProgressCache(profileId: String, includeSpecials: Boolean) {
        if (!showProgressCache.isLoadedFor(profileId, includeSpecials)) return
        pendingShowProgressWrite.set(
            showProgressFile(profileId, includeSpecials) to encodeTraktShowProgress(showProgressCache.snapshot(), gson)
        )
        showProgressScope.launch {
            showProgressWriteMutex.withLock {
                val (target, json) = pendingShowProgressWrite.getAndSet(null) ?: return@withLock
                runCatching {
                    val temporary = java.io.File(target.parentFile, "${target.name}.tmp")
                    temporary.writeText(json)
                    if (!temporary.renameTo(target)) {
                        temporary.copyTo(target, overwrite = true)
                        temporary.delete()
                    }
                }
            }
        }
    }

    private fun forgetShowProgress(deleteSaved: Boolean) {
        showProgressRevalidation?.cancel()
        showProgressCache.clear()
        mdbListUpNextRevalidation?.cancel()
        mdbListUpNextCache.clear()
        if (!deleteSaved) return
        val profileId = currentProfileId()
        showProgressScope.launch {
            showProgressWriteMutex.withLock {
                pendingShowProgressWrite.set(null)
                pendingMdbListUpNextWrite.set(null)
                listOf(false, true).forEach { specials -> runCatching { showProgressFile(profileId, specials).delete() } }
                runCatching { mdbListUpNextFile(profileId).delete() }
            }
        }
    }

    /**
     * Reads aged per-show answers again after the row was built from them. Only a changed
     * answer drops the cached row and asks for a rebuild, so the row moves when an episode
     * actually aired, not on every launch.
     */
    private fun revalidateShowProgress(
        profileId: String,
        includeSpecials: Boolean,
        signature: String?,
        shows: List<TraktWatchedShow>
    ) {
        if (signature == null || showProgressRevalidation?.isActive == true) return
        showProgressRevalidation = showProgressScope.launch {
            // Let the launch that served these answers settle first.
            delay(SHOW_PROGRESS_REVALIDATE_DELAY_MS)
            val permits = Semaphore(4)
            val changed = java.util.concurrent.atomic.AtomicBoolean(false)
            coroutineScope {
                shows.map { watched ->
                    async {
                        permits.withPermit {
                            if (isTraktCircuitOpen() || currentProfileId() != profileId) return@withPermit
                            val traktId = watched.show.ids.trakt ?: return@withPermit
                            val progress = try {
                                traktSession.authorized { auth ->
                                    traktApi.getShowProgress(
                                        auth,
                                        clientId,
                                        "2",
                                        traktId.toString(),
                                        hidden = "false",
                                        specials = includeSpecials.toString(),
                                        countSpecials = includeSpecials.toString()
                                    )
                                }
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                val httpEx = e as? HttpException
                                if (httpEx?.code() == 429) {
                                    tripTraktCircuit(
                                        "show progress revalidation",
                                        httpEx.response()?.headers()?.get("Retry-After")?.toLongOrNull()
                                    )
                                }
                                return@withPermit
                            }
                            val candidate = traktUpNextCandidate(watched, progress, includeSpecials)
                            if (showProgressCache.entry(traktId)?.candidate != candidate) changed.set(true)
                            showProgressCache.put(profileId, includeSpecials, TraktShowProgressCache.Entry(
                                traktId = traktId,
                                watchedKey = traktWatchedShowKey(watched),
                                signature = signature,
                                fetchedAtMs = System.currentTimeMillis(),
                                candidate = candidate
                            ))
                        }
                    }
                }.awaitAll()
            }
            if (currentProfileId() != profileId) return@launch
            persistShowProgressCache(profileId, includeSpecials)
            if (changed.get()) {
                AppLogger.breadcrumb(tag = "Trakt", message = "cw_upnext_revalidated_changed", severity = "info")
                lastContinueWatchingFetch = 0L
                upNextRevalidations.tryEmit(Unit)
            }
        }
    }

    /** The Up Next card a show-progress answer describes, or null when nothing is next to watch. */
    private fun traktUpNextCandidate(
        watched: TraktWatchedShow,
        progress: TraktShowProgress,
        includeSpecials: Boolean
    ): ContinueWatchingCandidate? {
        val show = watched.show
        val tmdbId = show.ids.tmdb ?: return null
        val nextEpisode = progress.nextEpisode ?: return null
        if (progress.aired <= 0 || progress.completed >= progress.aired) return null
        if (!includeSpecials && nextEpisode.season == 0) return null

        val activityAt = progress.lastWatchedAt
            ?: watched.lastWatchedAt
            ?: watched.lastUpdatedAt
            ?: ""
        val activityAtMs = parseIso8601(activityAt)
        val completionPercent = ((progress.completed.toFloat() / progress.aired.toFloat()) * 100f)
            .toInt()
            .coerceIn(0, 99)
        return ContinueWatchingCandidate(
            item = ContinueWatchingItem(
                id = tmdbId,
                title = show.title,
                mediaType = MediaType.TV,
                progress = completionPercent,
                resumePositionSeconds = 0L,
                durationSeconds = 0L,
                season = nextEpisode.season,
                episode = nextEpisode.number,
                episodeTitle = nextEpisode.title,
                year = show.year?.toString() ?: "",
                isUpNext = true,
                // RemoteSyncManager uses this timestamp when
                // Trakt and another tracker are both enabled.
                // Leaving it at the model default (0) let the
                // other provider replace a valid Trakt item.
                updatedAtMs = activityAtMs,
                totalEpisodes = progress.aired.coerceAtLeast(0),
                watchedEpisodes = progress.completed.coerceIn(0, progress.aired.coerceAtLeast(0))
            ),
            lastActivityAt = activityAt
        )
    }
    private class TraktCooldownException : Exception("Trakt Continue Watching is cooling down")

    private suspend fun getAllPlaybackProgress(auth: String): List<TraktPlaybackItem> {
        val all = mutableListOf<TraktPlaybackItem>()
        var page = 1
        val limit = 100

        while (true) {
            // extended=full carries each title's own runtime. A percentage is all
            // Trakt stores, so the runtime it is measured against decides how
            // close the resume point lands — and the per-episode value here beats
            // TMDB's single series-wide episode_run_time, which is often missing
            // and always wrong for double-length pilots and finales.
            val pageItems = traktApi.getPlaybackProgress(auth, clientId, "2", null, page, limit, "full")
            if (pageItems.isEmpty()) break
            all.addAll(pageItems)
            page++
        }

        // Callers keep the first entry they see per show, so the order decides
        // which episode is offered. Trakt happens to return newest-paused-first
        // today; sorting makes that a property of this function rather than an
        // assumption about the server.
        return all.sortedByDescending { it.pausedAt.orEmpty() }
    }

    private suspend fun getAllHiddenProgressShows(auth: String): List<TraktHiddenItem> {
        val all = mutableListOf<TraktHiddenItem>()
        var page = 1
        val limit = 100

        while (true) {
            val pageItems = traktApi.getHiddenProgressShows(auth, clientId, page = page, limit = limit)
            if (pageItems.isEmpty()) break
            all.addAll(pageItems)
            if (pageItems.size < limit) break
            page++
        }

        return all
    }

    private suspend fun getAllDroppedShows(auth: String): List<TraktHiddenItem> {
        val all = mutableListOf<TraktHiddenItem>()
        var page = 1
        val limit = 100

        while (true) {
            val pageItems = traktApi.getDroppedShows(auth, clientId, page = page, limit = limit)
            if (pageItems.isEmpty()) break
            all.addAll(pageItems)
            if (pageItems.size < limit) break
            page++
        }

        return all
    }

    /**
     * Get items to continue watching - Uses Trakt paused playback directly for accuracy and speed.
     * For profiles without Trakt, falls back to local Continue Watching storage.
     */
    /** True when the active profile syncs Continue Watching from MDBList (not Trakt). */
    suspend fun isMdbListActive(): Boolean =
        com.arflix.tv.data.repository.sync.SyncProvider.MDBLIST in syncProviderStore.readProviders(
            com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING
        )

    suspend fun isSimklActive(): Boolean =
        com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in syncProviderStore.readProviders(
            com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING
        )

    suspend fun isAlternativeRemoteActive(): Boolean =
        isMdbListActive() || isSimklActive() || (weTrakrProvider.isConnected() &&
            com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in syncProviderStore.readProviders(com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING))

    // Runs on Default: callers are view models on Main, and the history/progress joins,
    // watched-episode keys and cache JSON here took ~15% of the main thread on a TV while
    // the user scrolled Home and Settings.
    suspend fun getContinueWatching(
        forceRefresh: Boolean = false,
        requireFreshTrakt: Boolean = false
    ): List<ContinueWatchingItem> = withContext(Dispatchers.Default) {
        ensureProfileCacheScope()
        val requestProfileId = currentProfileId()

        // MDBList profiles source Continue Watching from MDBList paused sessions
        // (cross-device), reusing the same dismissal/hydration/cache pipeline.
        if (isMdbListActive()) {
            return@withContext getMdbListContinueWatching(requestProfileId, forceRefresh)
        }

        val auth = getAuthHeader()

        // If this profile has Trakt stored but refresh is temporarily unavailable
        // (rate limit/offline), keep the Trakt cache instead of falling back to
        // local non-Trakt progress and polluting the row.
        if (auth == null) {
            if (requireFreshTrakt) throw traktSession.unavailable(requestProfileId)
            if (hasStoredTraktTokenForCurrentProfile()) {
                val cached = loadContinueWatchingCache()
                AppLogger.breadcrumb(
                    tag = "Trakt",
                    message = "cw_auth_missing_using_cache count=${cached.size}",
                    severity = "warning"
                )
                cachedContinueWatching = cached
                cachedContinueWatchingProfileId = requestProfileId
                check(cached.isNotEmpty()) { "Trakt Continue Watching is temporarily unavailable" }
                return@withContext cached
            }
            val localItems = loadLocalContinueWatching()
            cachedContinueWatching = localItems
            cachedContinueWatchingProfileId = requestProfileId
            return@withContext localItems
        }

        // Return cached data if still fresh (unless forced)
        val now = System.currentTimeMillis()
        if (
            !forceRefresh && !requireFreshTrakt &&
            cachedContinueWatchingProfileId == requestProfileId &&
            cachedContinueWatching.isNotEmpty() &&
            now - lastContinueWatchingFetch < CONTINUE_WATCHING_CACHE_MS
        ) {
            return@withContext cachedContinueWatching
        }

        // Trakt is refusing us: serve what we have and do not spend a request
        // confirming it. The window doubles per consecutive refusal, so this
        // clears itself without ever hammering.
        if (isTraktCircuitOpen()) {
            check(!requireFreshTrakt) { "Trakt Continue Watching is cooling down; try again later" }
            val held = if (
                cachedContinueWatchingProfileId == requestProfileId && cachedContinueWatching.isNotEmpty()
            ) {
                cachedContinueWatching
            } else {
                loadContinueWatchingCache()
            }
            cachedContinueWatching = held
            cachedContinueWatchingProfileId = requestProfileId
            check(held.isNotEmpty()) { "Trakt Continue Watching is cooling down" }
            return@withContext filterDismissedContinueWatchingItems(held)
        }

        // Prevent duplicate fetches
        if (continueWatchingFetching && continueWatchingFetchingProfileId == requestProfileId) {
            while (continueWatchingFetching && continueWatchingFetchingProfileId == requestProfileId) { delay(50) }
            if (!requireFreshTrakt && cachedContinueWatchingProfileId == requestProfileId && cachedContinueWatching.isNotEmpty()) {
                return@withContext cachedContinueWatching
            }
        }
        continueWatchingFetching = true
        continueWatchingFetchingProfileId = requestProfileId
        val localUpdateRevision = continueWatchingUpdates.revision

        try {
        val candidates = mutableListOf<ContinueWatchingCandidate>()

        initializeWatchedCache()

            // Trakt Continue Watching is built from explicit paused playback
            // plus recent watched-show progress. We cannot call Trakt's website
            // progress activity feed from API clients, so keep this bounded and
            // respect both hidden-progress and dropped shows. Reset progress is
            // rewatch history, not a hidden section (the old endpoint returns 404).
            // Set when Trakt refuses rather than fails, so this resolve can open
            // the breaker instead of the next one retrying straight into it.
            val rateLimited = java.util.concurrent.atomic.AtomicBoolean(false)

            // A forbidden request (403) does not prove the token was revoked.
            fun isAuthError(e: Exception): Boolean {
                val httpEx = e as? retrofit2.HttpException ?: return false
                return httpEx.code() == 401
            }
            suspend fun <T> traktCallWithAuthRetry(
                label: String,
                block: suspend (String) -> T
            ): T {
                var lastErr: Exception? = null
                repeat(3) { attempt ->
                    if (isTraktCircuitOpen()) throw TraktCooldownException()
                    try {
                        return traktSession.authorized(block)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e

                        lastErr = e
                        val httpEx = e as? retrofit2.HttpException
                        if (httpEx?.code() == 429) {
                            if (rateLimited.compareAndSet(false, true)) {
                                tripTraktCircuit(label, httpEx.response()?.headers()?.get("Retry-After")?.toLongOrNull())
                            }
                            throw e
                        }
                        val retryable = isAuthError(e) || httpEx?.code() in 500..599
                        if (attempt < 2 && retryable) {
                            val retryAfterMs = httpEx?.response()?.headers()?.get("Retry-After")
                                ?.toLongOrNull()
                                ?.times(1000L)
                            delay(retryAfterMs?.coerceIn(200L, 5_000L) ?: (400L * (attempt + 1)))
                        }
                    }
                }
                throw lastErr ?: IllegalStateException("$label failed")
            }
            val snapshotIncomplete = java.util.concurrent.atomic.AtomicBoolean(false)
            // Always refresh playback: activity timestamps do not describe active
            // scrobbles. Only the expensive per-show reads use a bounded cache.
            val upNextSignature = try {
                traktCallWithAuthRetry("last activities") { traktUpNextSignature(it) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            val hiddenShowsDeferred = async {
                try {
                    traktCallWithAuthRetry("hidden progress shows") { currentAuth ->
                        getAllHiddenProgressShows(currentAuth)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e

                    System.err.println("TraktRepo:getCW: getHiddenShows failed: ${e.message}")
                    snapshotIncomplete.set(true)
                    AppLogger.breadcrumb(
                        tag = "Trakt",
                        message = "cw_hidden_shows_failed error=${e::class.java.simpleName}",
                        severity = "warning"
                    )
                    emptyList()
                }
            }
            val droppedShowsDeferred = async {
                try {
                    traktCallWithAuthRetry("dropped shows") { currentAuth ->
                        getAllDroppedShows(currentAuth)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e

                    System.err.println("TraktRepo:getCW: getDroppedShows failed: ${e.message}")
                    snapshotIncomplete.set(true)
                    AppLogger.breadcrumb(
                        tag = "Trakt",
                        message = "cw_dropped_shows_failed error=${e::class.java.simpleName}",
                        severity = "warning"
                    )
                    emptyList()
                }
            }
            val playbackDeferred = async {
                traktSnapshotRead {
                    traktCallWithAuthRetry("playback progress") { currentAuth ->
                        getAllPlaybackProgress(currentAuth)
                    }
                }
            }
            val watchingNowDeferred = async {
                try {
                    traktCallWithAuthRetry("watching now") { currentAuth ->
                        getWatchingNowCandidate(currentAuth)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e

                    // A live scrobble is a bonus signal, never a reason to fail
                    // the snapshot: the rest of the row is still authoritative.
                    AppLogger.breadcrumb(
                        tag = "Trakt",
                        message = "cw_watching_now_failed error=${e::class.java.simpleName}",
                        severity = "warning"
                    )
                    null
                }
            }
            val watchedShowsDeferred = async {
                traktSnapshotRead {
                    traktCallWithAuthRetry("watched shows") { currentAuth ->
                        getAllWatchedShows(currentAuth)
                    }
                }
            }

            val hiddenTraktIds = (hiddenShowsDeferred.await() + droppedShowsDeferred.await())
                .mapNotNull { it.show?.ids?.trakt }
                .toSet()
            // Use the same fresh history for playback filtering and Up Next selection.
            val watchedSnapshot = watchedShowsDeferred.await()
            val watchedEpisodeKeys = watchedSnapshot.getOrNull()?.let(::traktWatchedEpisodeKeys)
                ?: watchedEpisodesCache.toSet()
            // Fetch actively paused playback items (sync/playback).
            val processedKeys = mutableSetOf<String>()
            var playbackFetched = false
            var watchedProgressFetched = false
            val failedProgressShows = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

            // Claim the actively-scrobbling title first. It is the newest thing
            // the user touched, and for the length of the session it is the only
            // record Trakt has of it.
            watchingNowDeferred.await()?.let { candidate ->
                val item = candidate.item
                val exactKey = "${item.mediaType}:${item.id}:${item.season ?: -1}:${item.episode ?: -1}"
                val showKey = "${item.mediaType}:${item.id}"
                candidates.add(candidate)
                processedKeys.add(exactKey)
                processedKeys.add(showKey)
            }

            try {
                val playbackItems = playbackDeferred.await().getOrThrow()
                playbackFetched = true
                for (item in playbackItems) {
                    // Only a genuinely unstarted entry (the artifact a bare
                    // scrobble/start leaves behind) is dropped here. The old
                    // MIN_PROGRESS_THRESHOLD floor hid the newest episode of a
                    // show whenever the user had watched under three percent of
                    // it, so the row offered an older episode instead.
                    if (item.progress <= 0f || item.progress >= Constants.WATCHED_THRESHOLD) continue

                    if (item.type == "movie") {
                        val movie = item.movie ?: continue
                        val tmdbId = movie.ids.tmdb ?: continue
                        val key = "${MediaType.MOVIE}:$tmdbId:-1:-1"
                        if (key in processedKeys) continue
                        if (isMovieFinished(tmdbId, parseIso8601(item.pausedAt ?: ""), item.progress.toInt())) continue
                        candidates.add(
                            ContinueWatchingCandidate(
                                item = ContinueWatchingItem(
                                    id = tmdbId,
                                    title = movie.title,
                                    mediaType = MediaType.MOVIE,
                                    progress = item.progress.toInt().coerceIn(0, 100),
                                    resumePositionSeconds = 0L,
                                    durationSeconds = runtimeMinutesToSeconds(movie.runtime),
                                    year = movie.year?.toString() ?: "",
                                    updatedAtMs = parseIso8601(item.pausedAt ?: "")
                                ),
                                lastActivityAt = item.pausedAt ?: ""
                            )
                        )
                        processedKeys.add(key)
                        processedKeys.add("${MediaType.MOVIE}:$tmdbId")
                        continue
                    }

                    if (item.type != "episode") continue
                    val episode = item.episode ?: continue
                    val show = item.show ?: continue
                    val tmdbId = show.ids.tmdb ?: continue
                    // Skip shows hidden from progress (user "dropped" them on Trakt)
                    val showTraktId = show.ids.trakt
                    if (showTraktId != null && showTraktId in hiddenTraktIds) continue
                    val season = episode.season
                    val number = episode.number
                    val key = "${MediaType.TV}:$tmdbId:$season:$number"
                    val showKey = "${MediaType.TV}:$tmdbId"
                    // One card per show. Trakt keeps a paused entry for every
                    // episode ever abandoned, and admitting all of them let a
                    // single show occupy a fifth of MAX_CONTINUE_WATCHING and
                    // push other shows off the row entirely. sync/playback is
                    // ordered newest-paused-first, so the first hit is the one
                    // to resume.
                    if (key in processedKeys || showKey in processedKeys) continue
                    // Check if this episode is already watched
                    val epWatchedKey = "show_tmdb:$tmdbId:$season:$number"
                    if (watchedEpisodeKeys.contains(epWatchedKey)) continue
                    candidates.add(
                        ContinueWatchingCandidate(
                            item = ContinueWatchingItem(
                                id = tmdbId,
                                title = show.title,
                                mediaType = MediaType.TV,
                                progress = item.progress.toInt().coerceIn(0, 100),
                                resumePositionSeconds = 0L,
                                durationSeconds = runtimeMinutesToSeconds(episode.runtime),
                                season = season,
                                episode = number,
                                episodeTitle = episode.title,
                                year = show.year?.toString() ?: "",
                                updatedAtMs = parseIso8601(item.pausedAt ?: "")
                            ),
                            lastActivityAt = item.pausedAt ?: ""
                        )
                    )
                    processedKeys.add(key)
                    processedKeys.add("${MediaType.TV}:$tmdbId")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                System.err.println("TraktRepo:getCW: playback progress failed: ${e.message}")
                AppLogger.recordException(
                    throwable = e,
                    context = mapOf(
                        "error_area" to "Trakt",
                        "trakt_phase" to "cw_playback_progress"
                    )
                )
            }

            try {
                val includeSpecials = context.settingsDataStore.data.first()[includeSpecialsKey()] ?: false
                val allWatchedShows = watchedSnapshot.getOrThrow()
                    .asSequence()
                    .filter { watched ->
                        val show = watched.show
                        val traktId = show.ids.trakt
                        show.ids.tmdb != null && traktId != null && traktId !in hiddenTraktIds
                    }
                    .sortedByDescending { it.lastWatchedAt ?: it.lastUpdatedAt ?: "" }
                    .toList()

                // Trakt's "Continue Watching" is based on watched-show progress,
                // not only on a recent local playback timestamp. Do not switch to
                // an 18-month subset: that made a valid older show disappear on
                // Android while it remained visible in Trakt and the web client.
                val watchedShows = allWatchedShows.take(TRAKT_UP_NEXT_SHOW_LIMIT)

                // Trakt's progress endpoint is called once per watched show.
                // Keep the first sync below the provider's burst threshold so
                // rate limiting does not turn a complete list into one result.
                // One request per watched show is by far the most expensive part
                // of this resolve, and it only produces next-episode pointers. Each
                // answer is kept per show, on disk, and reused while the show's
                // watched record is unchanged; an aged one is served at once and read
                // again in the background, since new episodes air without touching
                // the record (see TraktShowProgressCache).
                val progressNowMs = System.currentTimeMillis()
                val progressCache = showProgressCacheFor(requestProfileId, includeSpecials)
                val reusedCandidates = mutableListOf<ContinueWatchingCandidate>()
                val showsToRead = mutableListOf<TraktWatchedShow>()
                val showsToRevalidate = mutableListOf<TraktWatchedShow>()
                watchedShows.forEach { watched ->
                    val traktId = watched.show.ids.trakt ?: return@forEach
                    val (use, entry) = progressCache.decide(
                        traktId = traktId,
                        watchedKey = traktWatchedShowKey(watched),
                        signature = upNextSignature,
                        nowMs = progressNowMs,
                        requireFresh = requireFreshTrakt
                    )
                    when (use) {
                        TraktShowProgressCache.Use.FETCH -> showsToRead += watched
                        TraktShowProgressCache.Use.REUSE -> entry?.candidate?.let(reusedCandidates::add)
                        TraktShowProgressCache.Use.REUSE_AND_REVALIDATE -> {
                            entry?.candidate?.let(reusedCandidates::add)
                            showsToRevalidate += watched
                        }
                    }
                }
                if (showsToRead.size < watchedShows.size) {
                    AppLogger.breadcrumb(
                        tag = "Trakt",
                        message = "cw_upnext_reused shows=${watchedShows.size} read=${showsToRead.size} " +
                            "revalidate=${showsToRevalidate.size}",
                        severity = "info"
                    )
                }

                val semaphore = Semaphore(4)
                val readCandidates = showsToRead.map { watched ->
                    async {
                        semaphore.withPermit {
                            val show = watched.show
                            val traktId = show.ids.trakt ?: return@withPermit null
                            val tmdbId = show.ids.tmdb ?: return@withPermit null
                            val progress = try {
                                traktCallWithAuthRetry("show progress") { currentAuth ->
                                    traktApi.getShowProgress(
                                        currentAuth,
                                        clientId,
                                        "2",
                                        traktId.toString(),
                                        hidden = "false",
                                        specials = includeSpecials.toString(),
                                        countSpecials = includeSpecials.toString()
                                    )
                                }
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e

                                System.err.println("TraktRepo:getCW: show progress failed for ${show.title}: ${e.message}")
                                snapshotIncomplete.set(true)
                                failedProgressShows.add(tmdbId)
                                AppLogger.breadcrumb(
                                    tag = "Trakt",
                                    message = "cw_show_progress_failed error=${e::class.java.simpleName}",
                                    severity = "warning"
                                )
                                return@withPermit null
                            }

                            val candidate = traktUpNextCandidate(watched, progress, includeSpecials)
                            // Only answers read under a known activity signature are kept:
                            // without one nothing later could confirm them unchanged.
                            if (upNextSignature != null) {
                                progressCache.put(requestProfileId, includeSpecials, TraktShowProgressCache.Entry(
                                    traktId = traktId,
                                    watchedKey = traktWatchedShowKey(watched),
                                    signature = upNextSignature,
                                    fetchedAtMs = System.currentTimeMillis(),
                                    candidate = candidate
                                ))
                            }
                            candidate
                        }
                    }
                }.awaitAll().filterNotNull()
                val watchedProgressCandidates = reusedCandidates + readCandidates

                if (currentProfileId() == requestProfileId) {
                    progressCache.retainOnly(watchedShows.mapNotNullTo(hashSetOf()) { it.show.ids.trakt })
                    if (showsToRead.isNotEmpty()) persistShowProgressCache(requestProfileId, includeSpecials)
                    if (showsToRevalidate.isNotEmpty()) {
                        revalidateShowProgress(requestProfileId, includeSpecials, upNextSignature, showsToRevalidate)
                    }
                }

                watchedProgressCandidates.forEach { candidate ->
                    val exactKey = "${candidate.item.mediaType}:${candidate.item.id}:${candidate.item.season}:${candidate.item.episode}"
                    val showKey = "${candidate.item.mediaType}:${candidate.item.id}"
                    if (exactKey !in processedKeys && showKey !in processedKeys) {
                        candidates.add(candidate)
                        processedKeys.add(exactKey)
                        processedKeys.add(showKey)
                    }
                }
                watchedProgressFetched = failedProgressShows.isEmpty()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                System.err.println("TraktRepo:getCW: watched progress failed: ${e.message}")
                AppLogger.recordException(
                    throwable = e,
                    context = mapOf(
                        "error_area" to "Trakt",
                        "trakt_phase" to "cw_watched_progress"
                    )
                )
            }

            val snapshotComplete = playbackFetched && watchedProgressFetched && !snapshotIncomplete.get()
            check(!requireFreshTrakt || snapshotComplete) {
                "Trakt Continue Watching could not be fully refreshed; saved items have been kept"
            }
            // Publish successful updates even if an unrelated show failed. Preserve
            // saved rows only for the failed reads, never a completed/hidden show or
            // an old pause that a successful playback read has already removed.
            if (!snapshotComplete) {
                if (currentProfileId() != requestProfileId) return@withContext emptyList()
                lastContinueWatchingFetch = 0L
                val saved = if (cachedContinueWatchingProfileId == requestProfileId && cachedContinueWatching.isNotEmpty()) {
                    cachedContinueWatching
                } else {
                    loadContinueWatchingCache()
                }
                val hiddenTmdbIds = watchedSnapshot.getOrNull().orEmpty()
                    .filter { it.show.ids.trakt in hiddenTraktIds }.mapNotNull { it.show.ids.tmdb }.toSet()
                saved.filter { item ->
                    val showKey = "${item.mediaType}:${item.id}"
                    showKey !in processedKeys && (item.mediaType != MediaType.TV || item.id !in hiddenTmdbIds) &&
                        if (item.isUpNext) {
                            watchedSnapshot.isFailure || item.id in failedProgressShows
                        } else {
                            !playbackFetched && (item.mediaType != MediaType.TV ||
                                "show_tmdb:${item.id}:${item.season}:${item.episode}" !in watchedEpisodeKeys)
                        }
                }.forEach { item ->
                    candidates.add(ContinueWatchingCandidate(item, if (item.updatedAtMs > 0L)
                        java.time.Instant.ofEpochMilli(item.updatedAtMs).toString() else ""))
                }
            }

            if (!rateLimited.get() && !isTraktCircuitOpen()) resetTraktCircuit()

            // Filter out dismissed items
            val dismissed = loadDismissedContinueWatching()
            val filteredCandidates = if (dismissed.isNotEmpty()) {
                val updatedDismissed = dismissed.toMutableMap()
                val kept = candidates.filter { candidate ->
                    val key = buildContinueWatchingKey(candidate.item)
                    val showKey = buildContinueWatchingShowKey(candidate.item.mediaType, candidate.item.id)
                    val dismissedAt = listOfNotNull(
                        key?.let { dismissed[it] },
                        dismissed[showKey]
                    ).maxOrNull()

                    if (dismissedAt == null) {
                        true
                    } else {
                        val activityAt = parseIso8601(candidate.lastActivityAt)
                        if (activityAt > dismissedAt) {
                            key?.let { updatedDismissed.remove(it) }
                            updatedDismissed.remove(showKey)
                            true
                        } else {
                            false
                        }
                    }
                }
                if (updatedDismissed.size != dismissed.size) {
                    persistDismissedContinueWatching(updatedDismissed)
                }
                kept
            } else {
                candidates
            }

            val topCandidates = filteredCandidates.sortedByDescending { it.lastActivityAt }.take(Constants.MAX_CONTINUE_WATCHING)
            AppLogger.breadcrumb(
                tag = "Trakt",
                message = "cw_candidates playback=$playbackFetched watched=$watchedProgressFetched candidates=${candidates.size} filtered=${filteredCandidates.size} top=${topCandidates.size}",
                severity = if (topCandidates.isEmpty() && (playbackFetched || watchedProgressFetched)) "warning" else "info"
            )
            if (topCandidates.isEmpty()) {
                if (currentProfileId() != requestProfileId) return@withContext emptyList()
                // No successful answer and no saved row is an outage, not proof
                // that Home should clear its independently restored cloud row.
                check(playbackFetched && watchedProgressFetched) {
                    "Trakt Continue Watching is temporarily unavailable"
                }
                if (continueWatchingUpdates.revision != localUpdateRevision) {
                    return@withContext cachedContinueWatching
                }
                cachedContinueWatching = emptyList()
                cachedContinueWatchingProfileId = requestProfileId
                if (snapshotComplete) lastContinueWatchingFetch = System.currentTimeMillis()
                persistContinueWatchingCache(emptyList())
                return@withContext emptyList()
            }

            // 3. Hydrate with TMDB Details (Parallel)
            val hydratedItems = hydrateTopCandidates(topCandidates)
            // Ensure we never lose items due to TMDB validation failures - prioritize local status
            // If hydration returned empty despite having candidates, fall back to local data
            if (hydratedItems.isEmpty() && topCandidates.isNotEmpty()) {
                AppLogger.recordException(
                    throwable = IllegalStateException("Trakt continue watching hydration returned zero items"),
                    context = mapOf(
                        "error_area" to "Trakt",
                        "trakt_phase" to "cw_hydration_empty",
                        "candidate_count" to topCandidates.size.toString()
                    )
                )
                // Map candidates back to items without TMDB enrichment
                // Filter out items with null season/episode (already validated at candidate creation)
                val fallbackItems = topCandidates.map { it.item }
                    .filter { it.mediaType != MediaType.TV || (it.season != null && it.episode != null) }
                if (currentProfileId() != requestProfileId) return@withContext emptyList()
                if (continueWatchingUpdates.revision != localUpdateRevision) {
                    return@withContext cachedContinueWatching
                }
                cachedContinueWatching = fallbackItems
                cachedContinueWatchingProfileId = requestProfileId
                if (snapshotComplete) lastContinueWatchingFetch = System.currentTimeMillis()
                persistContinueWatchingCache(fallbackItems)
                return@withContext fallbackItems
            }

        if (currentProfileId() != requestProfileId) return@withContext emptyList()
        if (continueWatchingUpdates.revision != localUpdateRevision) {
            return@withContext cachedContinueWatching
        }
        val resolvedItems = if (hydratedItems.isNotEmpty()) {
            cachedContinueWatching = hydratedItems
            cachedContinueWatchingProfileId = requestProfileId
            if (snapshotComplete) lastContinueWatchingFetch = System.currentTimeMillis()
            persistContinueWatchingCache(hydratedItems)
            hydratedItems
        } else {
            val cached = if (cachedContinueWatchingProfileId == requestProfileId && cachedContinueWatching.isNotEmpty()) {
                cachedContinueWatching
            } else {
                loadContinueWatchingCache().also {
                    cachedContinueWatching = it
                    cachedContinueWatchingProfileId = requestProfileId
                }
            }
            cached
        }
        return@withContext resolvedItems
        } finally {
            continueWatchingFetching = false
            continueWatchingFetchingProfileId = null
        }
    }

    /**
     * Continue Watching for MDBList profiles, built from MDBList's paused
     * sessions (/sync/playback) so progress roams across devices. Reuses the
     * same watched-filter, dismissal, hydration, and cache path as Trakt.
     */
    private suspend fun getMdbListContinueWatching(
        requestProfileId: String,
        forceRefresh: Boolean
    ): List<ContinueWatchingItem> {
        val localUpdateRevision = continueWatchingUpdates.revision
        val now = System.currentTimeMillis()
        if (
            !forceRefresh &&
            cachedContinueWatchingProfileId == requestProfileId &&
            cachedContinueWatching.isNotEmpty() &&
            now - lastContinueWatchingFetch < CONTINUE_WATCHING_CACHE_MS
        ) {
            return cachedContinueWatching
        }

        // The watched marks (to drop finished titles) and the paused sessions are independent
        // reads; one after the other they put two round trips before the row.
        val pausedRead = coroutineScope {
            val read = async {
                try {
                    Result.success(mdbListRepository.getContinueWatching(forceRefresh))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            initializeWatchedCache()
            read.await()
        }
        val paused = pausedRead.getOrElse { e ->
            // Keep any existing cache instead of clearing the row on a transient error. With
            // nothing saved, report the failure: Home reads an empty answer as "nothing to
            // continue" and would remove its own row.
            return if (cachedContinueWatchingProfileId == requestProfileId && cachedContinueWatching.isNotEmpty()) {
                cachedContinueWatching
            } else {
                loadContinueWatchingCache().ifEmpty { throw e }.also {
                    cachedContinueWatching = it
                    cachedContinueWatchingProfileId = requestProfileId
                }
            }
        }

        // Drop already-watched items (Supabase remains the watched source of truth).
        val pausedCandidates = paused.mapNotNull { item ->
            val alreadyWatched = if (item.mediaType == MediaType.MOVIE) {
                isMovieFinished(item.id, item.updatedAtMs, item.progress)
            } else {
                val s = item.season
                val e = item.episode
                s != null && e != null && isEpisodeWatched(item.id, s, e)
            }
            if (alreadyWatched) {
                null
            } else {
                ContinueWatchingCandidate(
                    item = item,
                    lastActivityAt = if (item.updatedAtMs > 0L) {
                        java.time.Instant.ofEpochMilli(item.updatedAtMs).toString()
                    } else {
                        ""
                    }
                )
            }
        }

        // "Now Playing" (up-next): shows part-way through the series with a next episode to
        // watch, derived from MDBList watched history. MDBList has no server-side next-episode
        // endpoint, so resolve it from /sync/watched + TMDB. Exclude shows already surfaced as a
        // paused session so a show never appears twice.
        val pausedShowIds = pausedCandidates
            .filter { it.item.mediaType == MediaType.TV }
            .map { it.item.id }
            .toSet()
        val upNextCandidates = mdbListUpNextCandidates(requestProfileId)
            .filter { it.item.id !in pausedShowIds }

        val candidates = pausedCandidates + upNextCandidates

        // Apply dismissals (identical rule to the Trakt path).
        val dismissed = loadDismissedContinueWatching()
        val filtered = if (dismissed.isNotEmpty()) {
            val updatedDismissed = dismissed.toMutableMap()
            val kept = candidates.filter { candidate ->
                val key = buildContinueWatchingKey(candidate.item)
                val showKey = buildContinueWatchingShowKey(candidate.item.mediaType, candidate.item.id)
                val dismissedAt = listOfNotNull(key?.let { dismissed[it] }, dismissed[showKey]).maxOrNull()
                if (dismissedAt == null) {
                    true
                } else {
                    val activityAt = parseIso8601(candidate.lastActivityAt)
                    if (activityAt > dismissedAt) {
                        key?.let { updatedDismissed.remove(it) }
                        updatedDismissed.remove(showKey)
                        true
                    } else {
                        false
                    }
                }
            }
            if (updatedDismissed.size != dismissed.size) persistDismissedContinueWatching(updatedDismissed)
            kept
        } else {
            candidates
        }

        val top = filtered.sortedByDescending { it.lastActivityAt }.take(Constants.MAX_CONTINUE_WATCHING)
        val hydrated = hydrateTopCandidates(top)
        val resolved = if (hydrated.isNotEmpty()) hydrated else top.map { it.item }

        if (continueWatchingUpdates.revision != localUpdateRevision) {
            return cachedContinueWatching
        }

        cachedContinueWatching = resolved
        cachedContinueWatchingProfileId = requestProfileId
        lastContinueWatchingFetch = System.currentTimeMillis()
        persistContinueWatchingCache(resolved)
        return resolved
    }

    /**
     * MDBList's Continue Watching row for Home: paused sessions plus the next episode of each
     * show in progress, with the same dismissal, artwork and cache handling as Trakt's.
     */
    suspend fun getMdbListContinueWatchingRow(forceRefresh: Boolean): List<ContinueWatchingItem> =
        withContext(Dispatchers.Default) {
            ensureProfileCacheScope()
            getMdbListContinueWatching(currentProfileId(), forceRefresh)
        }

    private val mdbListUpNextCache = TraktShowProgressCache(freshMs = MDBLIST_UP_NEXT_FRESH_MS)
    private val pendingMdbListUpNextWrite = java.util.concurrent.atomic.AtomicReference<Pair<java.io.File, String>?>(null)
    @Volatile private var mdbListUpNextRevalidation: kotlinx.coroutines.Job? = null

    private fun mdbListUpNextFile(profileId: String): java.io.File {
        val safeProfile = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return java.io.File(context.filesDir, "mdblist_up_next_v1_$safeProfile.json")
    }

    private suspend fun mdbListUpNextCacheFor(profileId: String): TraktShowProgressCache {
        if (!mdbListUpNextCache.isLoadedFor(profileId, false)) {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val file = mdbListUpNextFile(profileId)
                    if (file.exists() && file.length() <= MAX_SHOW_PROGRESS_FILE_BYTES) {
                        decodeTraktShowProgress(file.readText(), gson)
                    } else {
                        emptyList()
                    }
                }.getOrDefault(emptyList())
            }
            if (!mdbListUpNextCache.isLoadedFor(profileId, false)) mdbListUpNextCache.load(profileId, false, saved)
        }
        return mdbListUpNextCache
    }

    private fun persistMdbListUpNext(profileId: String) {
        if (!mdbListUpNextCache.isLoadedFor(profileId, false)) return
        pendingMdbListUpNextWrite.set(
            mdbListUpNextFile(profileId) to encodeTraktShowProgress(mdbListUpNextCache.snapshot(), gson)
        )
        showProgressScope.launch {
            showProgressWriteMutex.withLock {
                val (target, json) = pendingMdbListUpNextWrite.getAndSet(null) ?: return@withLock
                runCatching {
                    val temporary = java.io.File(target.parentFile, "${target.name}.tmp")
                    temporary.writeText(json)
                    if (!temporary.renameTo(target)) {
                        temporary.copyTo(target, overwrite = true)
                        temporary.delete()
                    }
                }
            }
        }
    }

    /**
     * The next episode of each MDBList show in progress. MDBList has no next-episode endpoint,
     * so this is worked out from its watch history and TMDB's episode lists: two TMDB reads per
     * show, for up to [Constants.MAX_PROGRESS_ENTRIES] shows. Each answer is kept per show, on
     * disk, tied to that show's watch history ([mdbListShowKey]), so a launch reads TMDB only
     * for shows watched since. An answer from an earlier day is still shown (the row settles at
     * once) and worked out again in the background, since an episode may have aired meanwhile.
     */
    private suspend fun mdbListUpNextCandidates(profileId: String): List<ContinueWatchingCandidate> {
        val cache = mdbListUpNextCacheFor(profileId)
        val watched = try {
            mdbListRepository.getWatchedShowsProgress()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w("TraktRepository", "MDBList watch history unavailable; keeping the last next episodes")
            return cache.snapshot().mapNotNull { it.candidate }
        }
        val today = java.time.LocalDate.now().toString()
        val shows = watched.sortedByDescending { it.lastWatchedAtMs }.take(Constants.MAX_PROGRESS_ENTRIES)
        val stale = java.util.Collections.synchronizedList(mutableListOf<MdbShowWatchedProgress>())
        val semaphore = Semaphore(8)
        val candidates = coroutineScope {
            shows.map { progress ->
                async {
                    val key = mdbListShowKey(progress)
                    val (use, entry) = cache.decide(
                        progress.showTmdbId, key, today, System.currentTimeMillis(), requireFresh = false
                    )
                    when (use) {
                        TraktShowProgressCache.Use.REUSE -> entry?.candidate
                        TraktShowProgressCache.Use.REUSE_AND_REVALIDATE -> {
                            stale += progress
                            entry?.candidate
                        }
                        TraktShowProgressCache.Use.FETCH -> semaphore.withPermit {
                            try {
                                resolveMdbListUpNext(progress).also { candidate ->
                                    cache.put(profileId, false, TraktShowProgressCache.Entry(
                                        traktId = progress.showTmdbId,
                                        watchedKey = key,
                                        signature = today,
                                        fetchedAtMs = System.currentTimeMillis(),
                                        candidate = candidate
                                    ))
                                }
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                // Nothing is stored, so the next read asks TMDB again.
                                null
                            }
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (currentProfileId() == profileId) {
            cache.retainOnly(shows.mapTo(hashSetOf()) { it.showTmdbId })
            persistMdbListUpNext(profileId)
            if (stale.isNotEmpty()) revalidateMdbListUpNext(profileId, today, stale.toList())
        }
        return candidates
    }

    /** Works out aged next episodes again; only a changed answer rebuilds the row. */
    private fun revalidateMdbListUpNext(profileId: String, today: String, shows: List<MdbShowWatchedProgress>) {
        if (mdbListUpNextRevalidation?.isActive == true) return
        mdbListUpNextRevalidation = showProgressScope.launch {
            delay(SHOW_PROGRESS_REVALIDATE_DELAY_MS)
            val permits = Semaphore(4)
            val changed = java.util.concurrent.atomic.AtomicBoolean(false)
            coroutineScope {
                shows.map { progress ->
                    async {
                        permits.withPermit {
                            if (currentProfileId() != profileId) return@withPermit
                            val candidate = try {
                                resolveMdbListUpNext(progress)
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                return@withPermit
                            }
                            val key = mdbListShowKey(progress)
                            val previous = mdbListUpNextCache.entry(progress.showTmdbId)
                            // A newer history was answered meanwhile; this answer is older.
                            if (previous != null && previous.watchedKey != key) return@withPermit
                            if (previous?.candidate != candidate) changed.set(true)
                            mdbListUpNextCache.put(profileId, false, TraktShowProgressCache.Entry(
                                traktId = progress.showTmdbId,
                                watchedKey = key,
                                signature = today,
                                fetchedAtMs = System.currentTimeMillis(),
                                candidate = candidate
                            ))
                        }
                    }
                }.awaitAll()
            }
            if (currentProfileId() != profileId) return@launch
            persistMdbListUpNext(profileId)
            if (changed.get()) {
                lastContinueWatchingFetch = 0L
                upNextRevalidations.tryEmit(Unit)
            }
        }
    }

    /**
     * Resolve the next episode to watch for an in-progress MDBList show. "Furthest reached" =
     * highest watched (season, episode); the next episode is the following one in the same season,
     * else episode 1 of the next real season. Returns null when the show is finished, the next
     * episode hasn't aired, or TMDB lookups fail. Specials (season 0) are ignored.
     */
    private suspend fun resolveMdbListUpNext(progress: MdbShowWatchedProgress): ContinueWatchingCandidate? {
        val watched = progress.watchedBySeason.filterKeys { it > 0 }
        if (watched.isEmpty()) return null
        val tmdbId = progress.showTmdbId

        val lastSeason = watched.keys.max()
        val lastEp = watched[lastSeason]?.maxOrNull() ?: return null

        // TMDB failures are thrown: mdbListUpNextCandidates then keeps this show's last answer.
        val details = tmdbApi.getTvDetails(tmdbId, Constants.TMDB_API_KEY)
        val realSeasons = details.seasons
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }
        if (realSeasons.isEmpty()) return null

        val lastSeasonCount = realSeasons.firstOrNull { it.seasonNumber == lastSeason }?.episodeCount ?: 0
        val (nextSeason, nextEp) = if (lastEp < lastSeasonCount) {
            lastSeason to (lastEp + 1)
        } else {
            val ns = realSeasons.firstOrNull { it.seasonNumber > lastSeason } ?: return null
            ns.seasonNumber to 1
        }

        // Non-contiguous viewing: user already saw the computed "next" one — not up-next.
        if (watched[nextSeason]?.contains(nextEp) == true) return null

        val seasonDetails = tmdbApi.getTvSeason(tmdbId, nextSeason, Constants.TMDB_API_KEY)
        val episode = seasonDetails.episodes.firstOrNull { it.episodeNumber == nextEp } ?: return null
        // ISO dates compare lexicographically; skip unaired / unknown-air-date episodes.
        val today = java.time.LocalDate.now().toString()
        if (episode.airDate.isNullOrBlank() || episode.airDate > today) return null

        val totalEpisodes = details.numberOfEpisodes
        val watchedCount = watched.values.sumOf { it.size }
        val pct = if (totalEpisodes > 0) {
            ((watchedCount.toFloat() / totalEpisodes.toFloat()) * 100f).toInt().coerceIn(0, 99)
        } else 0

        return ContinueWatchingCandidate(
            item = ContinueWatchingItem(
                id = tmdbId,
                title = progress.title.ifBlank { details.name },
                mediaType = MediaType.TV,
                progress = pct,
                resumePositionSeconds = 0L,
                durationSeconds = 0L,
                season = nextSeason,
                episode = nextEp,
                episodeTitle = episode.name.ifBlank { null },
                year = progress.year,
                isUpNext = true,
                totalEpisodes = totalEpisodes.coerceAtLeast(0),
                watchedEpisodes = watchedCount.coerceIn(0, totalEpisodes.coerceAtLeast(0))
            ),
            lastActivityAt = if (progress.lastWatchedAtMs > 0L) {
                java.time.Instant.ofEpochMilli(progress.lastWatchedAtMs).toString()
            } else ""
        )
    }

    private suspend fun hydrateTopCandidates(topCandidates: List<ContinueWatchingCandidate>): List<ContinueWatchingItem> = coroutineScope {
        val hydrationTasks = topCandidates.map { candidate ->
            async {
                try {
                    val item = candidate.item
                    if (item.mediaType == MediaType.MOVIE) {
                        val details = tmdbApi.getMovieDetails(item.id, Constants.TMDB_API_KEY)
                        item.copy(
                            backdropPath = details.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" },
                            posterPath = details.posterPath?.let { "${Constants.IMAGE_BASE}$it" },
                            overview = details.overview ?: "",
                            tmdbRating = String.format(Locale.US, "%.1f", details.voteAverage),
                            // The tracker's own runtime, when it gave one, is for
                            // this exact title; TMDB's is the catalogue average.
                            duration = item.duration.ifBlank {
                                details.runtime?.let { formatRuntime(it) } ?: ""
                            },
                            durationSeconds = item.durationSeconds.takeIf { it > 0L }
                                ?: runtimeMinutesToSeconds(details.runtime)
                        )
                    } else {
                        val details = tmdbApi.getTvDetails(item.id, Constants.TMDB_API_KEY)
                        // TMDB supplies artwork only; its season numbering must not veto Trakt progress.
                        item.copy(
                            backdropPath = details.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" },
                            posterPath = details.posterPath?.let { "${Constants.IMAGE_BASE}$it" },
                            overview = details.overview ?: "",
                            tmdbRating = String.format(Locale.US, "%.1f", details.voteAverage),
                            // Prefer the tracker's per-episode runtime: TMDB's
                            // episode_run_time is one number for the whole series
                            // and is increasingly absent altogether, which left
                            // the resume estimate with nothing to scale against.
                            duration = item.durationSeconds.takeIf { it > 0L }
                                ?.let { "${it / 60L}m" }
                                ?: details.episodeRunTime.firstOrNull()?.let { "${it}m" }
                                ?: item.duration,
                            durationSeconds = item.durationSeconds.takeIf { it > 0L }
                                ?: runtimeMinutesToSeconds(details.episodeRunTime.firstOrNull()),
                            totalEpisodes = item.totalEpisodes,
                            watchedEpisodes = item.watchedEpisodes
                        )
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e

                    // Keep local/cached item if TMDB hydration fails - don't lose user's continue watching entry
                    System.err.println("TraktRepo:getCW: TMDB hydration failed for ${candidate.item.title}: ${e.message}")
                    candidate.item
                }
            }
        }

        hydrationTasks.awaitAll().filterNotNull()
    }

    fun getCachedContinueWatching(): List<ContinueWatchingItem> {
        return if (cachedContinueWatchingProfileId == profileManager.getProfileIdSync()) {
            cachedContinueWatching
        } else {
            emptyList()
        }
    }

    /**
     * Reads only the persisted profile cache. Unlike [getContinueWatching] and
     * [preloadContinueWatchingCache], this method never contacts a tracking service.
     * Home startup uses it as a last local fallback before refreshing in background.
     */
    suspend fun loadPersistedContinueWatchingForStartup(): List<ContinueWatchingItem> {
        ensureProfileCacheScope()
        val profileId = currentProfileId()
        if (cachedContinueWatchingProfileId == profileId && cachedContinueWatching.isNotEmpty()) {
            return filterDismissedContinueWatchingItems(cachedContinueWatching)
        }
        val cached = filterDismissedContinueWatchingItems(loadContinueWatchingCache())
        if (cached.isNotEmpty()) {
            cachedContinueWatching = cached
            cachedContinueWatchingProfileId = profileId
        }
        return cached
    }

    // Cache for preloaded profile data (keyed by profileId)
    private val preloadedProfileCache = ConcurrentHashMap<String, List<ContinueWatchingItem>>()

    suspend fun preloadContinueWatchingCache(): List<ContinueWatchingItem> {
        ensureProfileCacheScope()
        val profileId = currentProfileId()
        // Return existing cache if available
        if (cachedContinueWatchingProfileId == profileId && cachedContinueWatching.isNotEmpty()) {
            cachedContinueWatching = filterDismissedContinueWatchingItems(cachedContinueWatching)
            return cachedContinueWatching
        }

        // MDBList profiles have no Trakt token; without this branch the Trakt-token check
        // below falls through to local CW and the row shows only device-local history
        // (e.g. a single locally-watched show) instead of the MDBList paused sessions.
        if (isMdbListActive()) {
            return getMdbListContinueWatching(profileId, forceRefresh = false)
        }

        // Check if this profile has Trakt credentials STORED (not whether a
        // network token refresh succeeds). The previous code used
        // refreshTokenIfNeeded() which does a network call — at early startup
        // this returns null because tokens haven't loaded from DataStore yet,
        // causing the code to incorrectly fall back to local CW for Trakt
        // profiles. That loaded cloud-synced non-Trakt items into the CW row.
        val hasTraktToken = try {
            val prefs = context.traktDataStore.data.first()
            val tokenKey = profileManager.profileStringKey("trakt_access_token")
            !prefs[tokenKey].isNullOrBlank()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }

        if (!hasTraktToken) {
            // Profile genuinely has no Trakt — use local CW
            val local = filterDismissedContinueWatchingItems(loadLocalContinueWatchingRaw())
            cachedContinueWatching = local
            cachedContinueWatchingProfileId = profileId
            return cachedContinueWatching
        }

        // Trakt profile: check preloaded cache first (from ProfileSelectionScreen)
        val preloaded = preloadedProfileCache[profileId]
        if (!preloaded.isNullOrEmpty()) {
            cachedContinueWatching = filterDismissedContinueWatchingItems(preloaded)
            cachedContinueWatchingProfileId = profileId
            return cachedContinueWatching
        }

        // Fall back to the persisted Trakt CW cache (written by getContinueWatching).
        // This will only contain Trakt-sourced items (after the fix to
        // resolveContinueWatchingItems). Do NOT fall back to local CW here.
        val cached = filterDismissedContinueWatchingItems(loadContinueWatchingCache())
        cachedContinueWatching = cached
        cachedContinueWatchingProfileId = profileId
        return cachedContinueWatching
    }

    /**
     * Preload Continue Watching cache for a specific profile (before it's selected).
     * This allows instant display when the user selects that profile.
     * Called when user focuses on a profile in ProfileSelectionScreen.
     */
    suspend fun preloadContinueWatchingForProfile(profileId: String) {
        // Skip if already preloaded
        if (preloadedProfileCache.containsKey(profileId)) return

        try {
            val tokenKey = stringPreferencesKey("profile_${profileId}_trakt_access_token")
            val prefs = context.traktDataStore.data.first()
            if (!prefs[tokenKey].isNullOrBlank()) {
                // Do not seed profile selection from the persisted Trakt CW cache.
                // That cache can lag behind real progress and causes the Home row
                // to flash stale episodes before the fresh resolver replaces it.
                return
            }

            // Directly access the cache with the specific profile's key
            val cacheKey = stringPreferencesKey("profile_${profileId}_trakt_continue_watching_cache_v1")
            val json = prefs[cacheKey] ?: return

            val parsed = decodeContinueWatchingCache(json, gson)
            val filtered = filterDismissedContinueWatchingItems(parsed, profileId)
            preloadedProfileCache[profileId] = filtered

            // If this profile becomes active, pre-populate the main cache
            if (profileManager.getProfileIdSync() == profileId) {
                cachedContinueWatching = filtered
                cachedContinueWatchingProfileId = profileId
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            // Silently ignore preload failures - not critical
        }
    }

    /**
     * Get preloaded cache for a profile, or empty if not preloaded
     */
    fun getPreloadedCacheForProfile(profileId: String): List<ContinueWatchingItem> {
        return preloadedProfileCache[profileId] ?: emptyList()
    }

    /**
     * Activate preloaded cache for a profile - call when profile is selected.
     * This transfers preloaded data to the active cache for immediate use by HomeViewModel.
     * IMPORTANT: Always clears existing cache first to prevent cross-profile data leakage.
     */
    fun activatePreloadedCache(profileId: String) {
        activeCacheProfileId = profileId.ifBlank { "default" }
        // CRITICAL: Clear existing cache first to prevent profile data leakage
        cachedContinueWatching = emptyList()
        cachedContinueWatchingProfileId = null
        lastContinueWatchingFetch = 0L

        // Then load this profile's preloaded data if available
        val preloaded = preloadedProfileCache[profileId]
        if (!preloaded.isNullOrEmpty()) {
            cachedContinueWatching = preloaded
            cachedContinueWatchingProfileId = profileId
        }
    }

    /**
     * Clear continue watching cache - call when switching profiles
     */
    fun clearContinueWatchingCache() {
        ensureProfileCacheScope()
        // An explicit clear asks every show again, not just the row.
        forgetShowProgress(deleteSaved = true)
        cachedContinueWatching = emptyList()
        cachedContinueWatchingProfileId = null
        lastContinueWatchingFetch = 0L
    }

    /**
     * One-time cleanup: wipe both the Trakt CW cache and the local CW DataStore
     * entries for the current profile. Called at startup for Trakt-authenticated
     * profiles to flush stale data from before the Trakt-only CW fix was deployed.
     * After this, the next getContinueWatching() call will repopulate the cache
     * with clean Trakt-only data.
     */
    suspend fun purgeLocalContinueWatchingForTraktProfile() {
        cachedContinueWatching = emptyList()
        cachedContinueWatchingProfileId = null
        lastContinueWatchingFetch = 0L
        preloadedProfileCache.clear()
        context.traktDataStore.edit { prefs ->
            prefs.remove(continueWatchingCacheKey())
            prefs.remove(localContinueWatchingKey())
        }
    }

    /**
     * Clear ALL profile-specific caches - MUST be called when switching profiles
     * This ensures complete isolation between profiles and prevents data leakage
     */
    fun clearAllProfileCaches() {
        activeCacheProfileId = currentProfileId()
        clearProfileScopedMemoryCaches(clearPreloaded = true)
    }

    /**
     * Remove an episode from Continue Watching cache when marked as watched
     */
    suspend fun removeFromContinueWatchingCache(
        showTmdbId: Int,
        seasonNum: Int?,
        episodeNum: Int?,
        mediaType: MediaType? = if (seasonNum != null || episodeNum != null) MediaType.TV else null
    ) {
        ensureProfileCacheScope()
        val profileId = currentProfileId()
        // Always remove from local CW (for non-Trakt profiles) regardless of Trakt cache state
        removeFromLocalContinueWatching(showTmdbId, seasonNum, episodeNum, mediaType)

        if (cachedContinueWatching.isEmpty()) {
            cachedContinueWatching = loadContinueWatchingCache()
            cachedContinueWatchingProfileId = profileManager.getProfileIdSync()
        }

        cachedContinueWatching = cachedContinueWatching.filter { item ->
            // Keep items that don't match the watched episode
            !(item.id == showTmdbId &&
              (mediaType == null || item.mediaType == mediaType) &&
              (seasonNum == null || item.season == seasonNum) &&
              (episodeNum == null || item.episode == episodeNum))
        }
        cachedContinueWatchingProfileId = profileId
        // Also update persisted cache
        persistContinueWatchingCache(cachedContinueWatching)
        preloadedProfileCache.computeIfPresent(profileId) { _, items ->
            items.filterNot { item ->
                item.id == showTmdbId &&
                    (mediaType == null || item.mediaType == mediaType) &&
                    (seasonNum == null || item.season == seasonNum) &&
                    (episodeNum == null || item.episode == episodeNum)
            }
        }
        lastContinueWatchingFetch = 0L
        continueWatchingUpdates.remove(profileId, mediaType, showTmdbId, seasonNum, episodeNum)
    }

    // ========== Local Continue Watching (for profiles without Trakt) ==========

    /**
     * Save playback progress to local Continue Watching (profile-scoped).
     * This enables Continue Watching for profiles that don't have Trakt connected.
     * Called from PlayerViewModel when saving progress.
     */
    suspend fun saveLocalContinueWatching(
        mediaType: MediaType,
        tmdbId: Int,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        season: Int?,
        episode: Int?,
        displaySeason: Int? = season,
        displayEpisode: Int? = episode,
        episodeTitle: String?,
        progress: Int, // 0-100
        positionSeconds: Long = 0L,
        durationSeconds: Long = 0L,
        streamKey: String? = null,
        streamAddonId: String? = null,
        streamTitle: String? = null,
        year: String = "",
        isUpNext: Boolean = false,
        episodeAirDate: String = "",
        emitUpdate: Boolean = true,
        addonNativeId: String? = null,
        addonNativeAddonId: String? = null,
        addonNativeType: String? = null,
    ) {
        ensureProfileCacheScope()
        if (SportsAddonCapabilities.isLiveStreamOrSportsItem(
                mediaType = mediaType,
                id = tmdbId,
                streamAddonId = streamAddonId,
                title = title,
                isAddonNative = !addonNativeId.isNullOrBlank()
            )) {
            return
        }
        val hasMeaningfulPosition = positionSeconds >= 60L

        // Keep accidental taps out, but still keep real partial sessions on long content
        // where percent can be low while position is already meaningful.
        if (!isUpNext && ((progress < Constants.MIN_PROGRESS_THRESHOLD && !hasMeaningfulPosition) || progress >= Constants.WATCHED_THRESHOLD)) {
            // If watched (>= threshold), remove from Continue Watching
            if (progress >= Constants.WATCHED_THRESHOLD) {
                removeFromContinueWatchingCache(tmdbId, season, episode, mediaType)
            }
            return
        }

        val item = ContinueWatchingItem(
            id = tmdbId,
            title = title,
            mediaType = mediaType,
            progress = progress,
            resumePositionSeconds = positionSeconds.coerceAtLeast(0L),
            durationSeconds = durationSeconds.coerceAtLeast(0L),
            season = season,
            episode = episode,
            displaySeason = displaySeason,
            displayEpisode = displayEpisode,
            episodeTitle = episodeTitle,
            backdropPath = backdropPath,
            posterPath = posterPath,
            streamKey = streamKey,
            streamAddonId = streamAddonId,
            streamTitle = streamTitle,
            year = year,
            releaseDate = episodeAirDate,
            isUpNext = isUpNext,
            addonNativeId = addonNativeId,
            addonNativeAddonId = addonNativeAddonId,
            addonNativeType = addonNativeType,
            updatedAtMs = AccountClock.now()
        )

        // Load existing items (raw - no enrichment needed when saving)
        val existingItems = loadLocalContinueWatchingRaw().toMutableList()

        // Remove ALL existing entries for this show/movie (will add updated one).
        // For TV: removes any episode of the same show, so CW only has the latest episode per show.
        existingItems.removeAll { existing ->
            existing.id == tmdbId && existing.mediaType == mediaType
        }

        // Add to front (most recent)
        existingItems.add(0, item)

        // Keep only top items
        val trimmed = existingItems.take(Constants.MAX_CONTINUE_WATCHING)

        // Persist
        val json = gson.toJson(trimmed)
        val saveKey = localContinueWatchingKey()
        context.traktDataStore.edit { prefs ->
            prefs[saveKey] = json
        }
        clearDismissedContinueWatching(mediaType, tmdbId, season, episode)

        // Only update the in-memory CW cache for non-Trakt profiles.
        // When Trakt is connected, the cache must only be populated by
        // getContinueWatching() which returns Trakt-authoritative data.
        // The previous code used refreshTokenIfNeeded() == null which could
        // incorrectly trigger for Trakt users on network errors, polluting
        // the Trakt CW cache with local-only items.
        val isTraktAuth = try {
            isAuthenticated.first()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!isTraktAuth) {
            cachedContinueWatching = trimmed
            preloadedProfileCache[currentProfileId()] = trimmed
        }
        if (emitUpdate) {
            continueWatchingUpdates.upsert(currentProfileId(), item)
        }
    }

    /**
     * Remove item from local Continue Watching
     */
    private suspend fun removeFromLocalContinueWatching(
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        mediaType: MediaType?
    ) {
        // Use raw method - no need to enrich items just to remove them
        val existingItems = loadLocalContinueWatchingRaw().toMutableList()
        val sizeBefore = existingItems.size

        existingItems.removeAll { item ->
            item.id == tmdbId &&
            (mediaType == null || item.mediaType == mediaType) &&
            (season == null || item.season == season) &&
            (episode == null || item.episode == episode)
        }

        if (existingItems.size != sizeBefore) {
            val json = gson.toJson(existingItems)
            context.traktDataStore.edit { prefs ->
                prefs[localContinueWatchingKey()] = json
            }
        }
    }

    /** Load saved history without making an optimistic local mark wait for remote providers. */
    private suspend fun loadWatchedCacheBeforeWrite() {
        val profileId = currentProfileId()
        while (true) {
            ensureProfileCacheScope()
            val generation = watchedCacheGeneration
            val (movies, episodes) = loadLocalWatchedSnapshotForCurrentProfile()
            synchronized(this) {
                if (currentProfileId() != profileId) throw kotlinx.coroutines.CancellationException("Profile changed during local watched load")
                if (generation == watchedCacheGeneration) {
                    // Do not undo an unwatch made while DataStore was being read.
                    watchedMoviesCache.addAll(movies.filter { !movieWriteGenerations.containsKey(it) })
                    watchedEpisodesCache.addAll(episodes.filter { !episodeWriteGenerations.containsKey(it) })
                    return
                }
            }
        }
    }

    private suspend fun persistLocalWatchedSnapshotForCurrentProfile() {
        val profileId = currentProfileId()
        val generation = watchedCacheGeneration
        val moviesKey = localWatchedMoviesKey()
        val episodesKey = localWatchedEpisodesKey()
        context.traktDataStore.edit { prefs ->
            synchronized(this) {
                if (currentProfileId() != profileId || generation != watchedCacheGeneration) {
                    throw kotlinx.coroutines.CancellationException("Watched scope changed before persistence")
                }
                // Merge within the DataStore transaction, not from a potentially stale snapshot.
                val movies = decodeIntList(prefs[moviesKey].orEmpty()).toMutableSet()
                val episodes = decodeStringList(prefs[episodesKey].orEmpty()).toMutableSet()
                movies.addAll(watchedMoviesCache)
                episodes.addAll(watchedEpisodesCache)
                movies.removeAll(movieWriteGenerations.keys.filter { it !in watchedMoviesCache }.toSet())
                episodes.removeAll(episodeWriteGenerations.keys.filter { it !in watchedEpisodesCache }.toSet())
                prefs[moviesKey] = gson.toJson(movies.sorted())
                prefs[episodesKey] = gson.toJson(episodes.sorted())
            }
        }
    }

    /**
     * Takes over what home servers remember of this profile's viewing: titles finished there count
     * as watched, and what was left halfway goes into Continue Watching. Only kept on this device
     * and in the profile's own cloud copy; trackers are not told of plays they did not see.
     * [isComplete] when every connected server answered. Returns whether anything changed.
     */
    suspend fun importHomeServerWatchState(state: HomeServerWatchState, isComplete: Boolean): Boolean {
        val profileId = currentProfileId()
        loadWatchedCacheBeforeWrite()
        val watchedChanged = synchronized(this) {
            // A mark set or removed here since the app started is newer than what the server said.
            val movies = state.watched
                .filter { it.mediaType == MediaType.MOVIE && !movieWriteGenerations.containsKey(it.tmdbId) }
            val episodes = state.watched.mapNotNull { entry ->
                if (entry.mediaType != MediaType.TV) return@mapNotNull null
                buildEpisodeKey(null, null, entry.tmdbId, entry.season, entry.episode)
                    ?.takeUnless { episodeWriteGenerations.containsKey(it) }
                    ?.let { it to entry.tmdbId }
            }
            episodes.forEach { (key, showId) ->
                showWatchedEpisodesCache[showId]?.let { showWatchedEpisodesCache[showId] = it + key }
            }
            rememberMovieWatchDates(profileId, movies.map { it.tmdbId to it.lastPlayedAtMs })
            val newMovies = watchedMoviesCache.addAll(movies.map { it.tmdbId })
            val newEpisodes = watchedEpisodesCache.addAll(episodes.map { it.first })
            newMovies || newEpisodes
        }
        if (watchedChanged) persistLocalWatchedSnapshotForCurrentProfile()

        val now = System.currentTimeMillis()
        val halfway = state.inProgress.mapTo(HashSet()) { it.watchedTitle() }
        val finished = state.watched
            .filter { it.watchedTitle() !in halfway && now - it.lastPlayedAtMs < WATCHED_STAMP_TTL_MS }
            .associate { it.watchedTitle() to it.lastPlayedAtMs }
        stampFinishedTitles(finished)

        // Not what was removed from the row, or finished here, after it was last played there.
        val items = filterDismissedContinueWatchingItems(
            (state.inProgress + state.nextUp).mapNotNull { it.toContinueWatchingItem() }
        )
        var rowChanged = false
        context.traktDataStore.edit { prefs ->
            if (currentProfileId() != profileId) {
                throw kotlinx.coroutines.CancellationException("Profile changed during home server import")
            }
            val key = localContinueWatchingKey()
            val saved = decodeContinueWatchingList(prefs[key].orEmpty())
            val merged = ContinueWatchingMerge.mergeHomeServerProgress(saved, items, finished, isComplete)
            rowChanged = merged != saved
            if (rowChanged) prefs[key] = gson.toJson(merged)
        }
        return watchedChanged || rowChanged
    }

    private fun HomeServerWatchEntry.watchedTitle() = ContinueWatchingMerge.WatchedTitle(mediaType, tmdbId, season, episode)

    /** Older saved progress of a title finished on a server is over, wherever that progress is kept. */
    private suspend fun stampFinishedTitles(finishedAtMs: Map<ContinueWatchingMerge.WatchedTitle, Long>) {
        if (finishedAtMs.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            val map = parseDismissedMap(prefs[dismissedContinueWatchingKey()])
            val stamps = finishedAtMs
                .mapKeys { (title, _) -> buildContinueWatchingKey(title.mediaType, title.id, title.season, title.episode) }
                .filter { (key, at) -> at > (map[key] ?: 0L) }
            if (stamps.isNotEmpty()) prefs[dismissedContinueWatchingKey()] = encodeDismissedMap(map + stamps)
        }
    }

    private suspend fun loadLocalWatchedSnapshotForCurrentProfile(): Pair<Set<Int>, Set<String>> {
        val prefs = context.traktDataStore.data.first()
        val movies = decodeIntList(prefs[localWatchedMoviesKey()].orEmpty()).toSet()
        val episodes = decodeStringList(prefs[localWatchedEpisodesKey()].orEmpty()).toSet()
        return movies to episodes
    }

    internal suspend fun getLocalWatchedSnapshot(): Pair<Set<Int>, Set<String>> {
        ensureProfileCacheScope()
        return loadLocalWatchedSnapshotForCurrentProfile()
    }

    private fun decodeContinueWatchingList(json: String): List<ContinueWatchingItem> {
        return decodeContinueWatchingCache(json, gson)
    }

    private fun decodeIntList(json: String): List<Int> {
        if (json.isBlank()) return emptyList()
        return try {
            val type = TypeToken.getParameterized(MutableList::class.java, Int::class.javaObjectType).type
            val items: List<Int> = gson.fromJson(json, type)
            items.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return try {
            val type = TypeToken.getParameterized(MutableList::class.java, String::class.java).type
            val items: List<String> = gson.fromJson(json, type)
            items.filter { it.isNotBlank() }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Load local Continue Watching items (profile-scoped) - raw data without enrichment
     */
    private suspend fun loadLocalContinueWatchingRaw(): List<ContinueWatchingItem> {
        val key = localContinueWatchingKey()
        val prefs = context.traktDataStore.data.first()
        val json = prefs[key]
        if (json == null) {
            return emptyList()
        }
        return decodeContinueWatchingList(json).filterNot { item ->
            SportsAddonCapabilities.isLiveStreamOrSportsItem(
                mediaType = item.mediaType,
                id = item.id,
                streamAddonId = item.streamAddonId,
                title = item.title,
                isAddonNative = !item.addonNativeId.isNullOrBlank()
            )
        }
    }


    /**
     * Get a single local Continue Watching entry (raw, without TMDB enrichment).
     * Used for resume playback when the user isn't signed into Cloud/Trakt.
     */
    suspend fun getLocalContinueWatchingEntry(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?
    ): ContinueWatchingItem? {
        val items = loadLocalContinueWatchingRaw()
        return items.firstOrNull { item ->
            if (item.id != tmdbId) return@firstOrNull false
            if (item.mediaType != mediaType) return@firstOrNull false
            if (mediaType == MediaType.MOVIE) return@firstOrNull true
            item.season == season && item.episode == episode
        }
    }

    /**
     * Get best local Continue Watching entry for a show/movie regardless of provided episode.
     * Useful when remote history is unavailable but local playback progress exists.
     */
    suspend fun getBestLocalContinueWatchingEntry(
        mediaType: MediaType,
        tmdbId: Int
    ): ContinueWatchingItem? {
        val items = loadLocalContinueWatchingRaw()
            .filter { it.id == tmdbId && it.mediaType == mediaType }
        if (items.isEmpty()) return null
        return items.maxWithOrNull(
            compareBy<ContinueWatchingItem> { it.updatedAtMs }
                .thenBy { it.resumePositionSeconds.coerceAtLeast(0L) }
                .thenBy { it.progress.coerceAtLeast(0) }
        )
    }

    /**
     * Load local Continue Watching items enriched with TMDB data (overview, duration, etc.)
     */
    private suspend fun loadLocalContinueWatching(): List<ContinueWatchingItem> = coroutineScope {
        val rawItems = loadLocalContinueWatchingRaw()
        if (rawItems.isEmpty()) return@coroutineScope emptyList()

        // Enrich items with TMDB data in parallel (limited concurrency)
        val semaphore = kotlinx.coroutines.sync.Semaphore(5)
        val seasonCache = java.util.concurrent.ConcurrentHashMap<Pair<Int, Int>, Deferred<com.arflix.tv.data.api.TmdbSeasonDetails?>>()
        rawItems.map { item ->
            async {
                semaphore.withPermit {
                    enrichLocalContinueWatchingItem(item, seasonCache)
                }
            }
        }.awaitAll()
    }

    /**
     * Enrich arbitrary Continue Watching items with TMDB metadata so non-Trakt
     * and Trakt paths render identical card details.
     */
    suspend fun enrichContinueWatchingItems(items: List<ContinueWatchingItem>): List<ContinueWatchingItem> = coroutineScope {
        val filtered = items.filterNot { item ->
            SportsAddonCapabilities.isLiveStreamOrSportsItem(
                mediaType = item.mediaType,
                id = item.id,
                streamAddonId = item.streamAddonId,
                title = item.title,
                isAddonNative = !item.addonNativeId.isNullOrBlank()
            )
        }
        if (filtered.isEmpty()) return@coroutineScope emptyList()
        val semaphore = kotlinx.coroutines.sync.Semaphore(5)
        val seasonCache = java.util.concurrent.ConcurrentHashMap<Pair<Int, Int>, Deferred<com.arflix.tv.data.api.TmdbSeasonDetails?>>()
        filtered.map { item ->

            async {
                semaphore.withPermit {
                    enrichLocalContinueWatchingItem(item, seasonCache)
                }
            }
        }.awaitAll()
    }

    /** Enrich Continue Watching with series metadata and episode-specific artwork. */
    private suspend fun enrichLocalContinueWatchingItem(
        item: ContinueWatchingItem,
        seasonCache: java.util.concurrent.ConcurrentHashMap<Pair<Int, Int>, Deferred<com.arflix.tv.data.api.TmdbSeasonDetails?>> = java.util.concurrent.ConcurrentHashMap()
    ): ContinueWatchingItem = coroutineScope {
        if (item.id < 0) return@coroutineScope item
        // Skip only when all Continue Watching metrics are already present.
        val needsRuntime = item.durationSeconds <= 0L
        val needsEpisodeCounts = item.mediaType == MediaType.TV && item.totalEpisodes <= 0
        val needsEpisodeArtwork = item.mediaType == MediaType.TV &&
            item.season != null &&
            item.episode != null &&
            item.episodeStillPath.isNullOrBlank()
        if (!needsRuntime && !needsEpisodeCounts && !needsEpisodeArtwork && item.overview.isNotEmpty() && item.backdropPath?.startsWith("http") == true) {
            return@coroutineScope item
        }

        val apiKey = Constants.TMDB_API_KEY
        try {
            return@coroutineScope if (item.mediaType == MediaType.TV) {
                val details = try {
                    tmdbApi.getTvDetails(item.id, apiKey)
                } catch (e: Exception) { AppLogger.e("TraktRepository", "Silently returning null", e); null }

                // Get current season info for episode title and aired-episode counts.
                val seasonDetails = if (item.season != null && item.episode != null &&
                    (item.episodeTitle.isNullOrEmpty() || needsEpisodeCounts || needsEpisodeArtwork)
                ) {
                    try {
                        val cacheKey = Pair(item.id, item.season)
                        val newDeferred = CompletableDeferred<com.arflix.tv.data.api.TmdbSeasonDetails?>()
                        val existingDeferred = seasonCache.putIfAbsent(cacheKey, newDeferred)

                        val deferredSeason = if (existingDeferred == null) {
                            // We won the insert, do the network call
                            launch {
                                val result = try {
                                    tmdbApi.getTvSeason(item.id, item.season, apiKey)
                                } catch (e: Exception) { AppLogger.e("TraktRepository", "Silently returning null", e); null }
                                newDeferred.complete(result)
                            }
                            newDeferred
                        } else {
                            // Another coroutine is already fetching
                            existingDeferred
                        }

                        deferredSeason.await()
                    } catch (e: Exception) { AppLogger.e("TraktRepository", "Silently returning null", e); null }
                } else null
                val episodeInfo = seasonDetails?.episodes?.find { it.episodeNumber == item.episode }

                val backdropUrl = details?.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" }
                val posterUrl = details?.posterPath?.let { "${Constants.IMAGE_BASE}$it" }
                val episodeStillUrl = episodeInfo?.stillPath?.let { "${Constants.IMAGE_BASE_LARGE}$it" }
                val totalEpisodeCount = if (item.totalEpisodes > 0) {
                    item.totalEpisodes
                } else {
                    estimateAiredEpisodeCount(
                        seasons = details?.seasons.orEmpty(),
                        currentSeason = item.season,
                        currentSeasonEpisodes = seasonDetails?.episodes
                    ) ?: 0
                }
                val watchedEpisodeCount = if (item.watchedEpisodes > 0) {
                    item.watchedEpisodes
                } else {
                    estimateWatchedEpisodesBeforeCurrent(
                        seasons = details?.seasons.orEmpty(),
                        currentSeason = item.season,
                        currentEpisode = item.episode
                    )?.coerceAtMost(totalEpisodeCount.takeIf { it > 0 } ?: Int.MAX_VALUE)
                }
                val runtimeMinutes = episodeInfo?.runtime ?: details?.episodeRunTime?.firstOrNull()

                item.copy(
                    overview = details?.overview ?: item.overview,  // Show overview, not episode
                    backdropPath = backdropUrl ?: item.backdropPath,
                    episodeStillPath = episodeStillUrl ?: item.episodeStillPath,
                    posterPath = posterUrl ?: item.posterPath,
                    year = details?.firstAirDate?.take(4) ?: item.year,
                    tmdbRating = details?.voteAverage?.let { String.format(Locale.US, "%.1f", it) } ?: item.tmdbRating.orEmpty(),
                    duration = runtimeMinutes?.let { "${it}m" } ?: item.duration,
                    durationSeconds = maxOf(item.durationSeconds, runtimeMinutesToSeconds(runtimeMinutes)),
                    episodeTitle = item.episodeTitle ?: episodeInfo?.name,
                    totalEpisodes = totalEpisodeCount,
                    watchedEpisodes = watchedEpisodeCount ?: item.watchedEpisodes
                )
            } else {
                val details = try {
                    tmdbApi.getMovieDetails(item.id, apiKey)
                } catch (e: Exception) { AppLogger.e("TraktRepository", "Silently returning null", e); null }

                // Build full URLs for images
                val backdropUrl = details?.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" }
                val posterUrl = details?.posterPath?.let { "${Constants.IMAGE_BASE}$it" }

                item.copy(
                    overview = details?.overview ?: item.overview,
                    backdropPath = backdropUrl ?: item.backdropPath,
                    posterPath = posterUrl ?: item.posterPath,
                    year = details?.releaseDate?.take(4) ?: item.year,
                    tmdbRating = details?.voteAverage?.let { String.format(Locale.US, "%.1f", it) } ?: item.tmdbRating.orEmpty(),
                    duration = details?.runtime?.let { formatRuntime(it) } ?: item.duration,
                    durationSeconds = maxOf(item.durationSeconds, runtimeMinutesToSeconds(details?.runtime))
                )
            }
        } catch (_: Exception) {
            item // Return original on error
        }
    }

    /**
     * Get local Continue Watching for profiles without Trakt.
     * Returns items that were saved locally via saveLocalContinueWatching().
     */
    suspend fun getLocalContinueWatching(): List<ContinueWatchingItem> {
        return loadLocalContinueWatching()
    }

    /** Profile-scoped saved playback, without waiting for metadata or tracker requests. */
    internal suspend fun getLocalContinueWatchingSnapshot(): List<ContinueWatchingItem> {
        return loadLocalContinueWatchingRaw()
    }

    /**
     * Check if current profile has Trakt authentication
     */
    suspend fun hasTrakt(): Boolean {
        return hasStoredTraktTokenForCurrentProfile()
    }

    private fun formatRuntime(runtime: Int): String {
        val hours = runtime / 60
        val mins = runtime % 60
        return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
    }

    private fun runtimeMinutesToSeconds(minutes: Int?): Long {
        return minutes
            ?.takeIf { it > 0 }
            ?.toLong()
            ?.times(60L)
            ?: 0L
    }

    private fun parseIso8601(dateString: String): Long {
        return try {
            java.time.Instant.parse(dateString).toEpochMilli()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            0L
        }
    }

    private suspend fun loadDismissedContinueWatching(): Map<String, Long> {
        val raw = context.settingsDataStore.data.first()[dismissedContinueWatchingKey()]
        return parseDismissedMap(raw)
    }

    private suspend fun persistDismissedContinueWatching(
        map: Map<String, Long>,
        profileId: String? = null
    ) {
        val storageKey = if (profileId.isNullOrBlank()) {
            dismissedContinueWatchingKey()
        } else {
            profileManager.profileStringKeyFor(profileId, "trakt_dismissed_continue_watching_v1")
        }
        context.settingsDataStore.edit { prefs ->
            if (map.isEmpty()) {
                prefs.remove(storageKey)
            } else {
                prefs[storageKey] = encodeDismissedMap(map)
            }
        }
    }

    private suspend fun clearDismissedContinueWatching(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?
    ) {
        val exactKey = buildContinueWatchingKey(mediaType, tmdbId, season, episode)
        val showKey = buildContinueWatchingShowKey(mediaType, tmdbId)
        context.settingsDataStore.edit { prefs ->
            val map = parseDismissedMap(prefs[dismissedContinueWatchingKey()])
            val exactRemoved = map.remove(exactKey) != null
            val showRemoved = map.remove(showKey) != null
            if (exactRemoved || showRemoved) {
                if (map.isEmpty()) {
                    prefs.remove(dismissedContinueWatchingKey())
                } else {
                    prefs[dismissedContinueWatchingKey()] = encodeDismissedMap(map)
                }
            }
        }
    }

    suspend fun dismissContinueWatching(item: MediaItem) {
        val key = buildContinueWatchingKey(item) ?: return
        val showKey = buildContinueWatchingShowKey(item.mediaType, item.id)
        val now = System.currentTimeMillis()
        context.settingsDataStore.edit { prefs ->
            val map = parseDismissedMap(prefs[dismissedContinueWatchingKey()])
            map[key] = now
            map[showKey] = now
            prefs[dismissedContinueWatchingKey()] = encodeDismissedMap(map)
        }

        cachedContinueWatching = cachedContinueWatching.filterNot {
            it.id == item.id && it.mediaType == item.mediaType
        }
        val activeProfileId = try {
            profileManager.getProfileIdSync()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (!activeProfileId.isNullOrBlank()) {
            preloadedProfileCache[activeProfileId] = preloadedProfileCache[activeProfileId]
                ?.filterNot { it.id == item.id && it.mediaType == item.mediaType }
                .orEmpty()
        }
    }

    /**
     * Marking a title watched hides that exact Continue Watching entry everywhere it can come from
     * (paused tracker playback, ARVIO Cloud progress, another device's snapshot, the disk cache).
     * Only the exact entry is stamped: the movie, or the one episode, so the Up Next pointer for
     * the following episode still shows. Progress saved after this moment (a rewatch) is newer
     * than the stamp and shows again; [filterDismissedContinueWatchingItems] then clears it.
     */
    private val WATCHED_STAMP_TTL_MS = 30L * 24 * 60 * 60 * 1000

    suspend fun markContinueWatchingEntryWatched(mediaType: MediaType, tmdbId: Int, season: Int?, episode: Int?) {
        if (mediaType == MediaType.TV && (season == null || episode == null)) return
        val key = buildContinueWatchingKey(mediaType, tmdbId, season, episode)
        val now = System.currentTimeMillis()
        context.settingsDataStore.edit { prefs ->
            val map = parseDismissedMap(prefs[dismissedContinueWatchingKey()])
            // Every completed episode lands here, so let old episode stamps go: a show-level
            // dismissal keeps its own "tv:<id>" key, and month-old progress is long replaced.
            map.entries.removeAll { (k, at) ->
                k.startsWith("tv:") && k.count { it == ':' } == 3 && now - at > WATCHED_STAMP_TTL_MS
            }
            map[key] = now
            prefs[dismissedContinueWatchingKey()] = encodeDismissedMap(map)
        }
    }

    /** Unmarking a title watched lifts the stamp [markContinueWatchingEntryWatched] left. */
    private suspend fun clearContinueWatchingEntryWatched(mediaType: MediaType, tmdbId: Int, season: Int?, episode: Int?) {
        if (mediaType == MediaType.TV && (season == null || episode == null)) return
        val key = buildContinueWatchingKey(mediaType, tmdbId, season, episode)
        context.settingsDataStore.edit { prefs ->
            val map = parseDismissedMap(prefs[dismissedContinueWatchingKey()])
            if (map.remove(key) != null) {
                if (map.isEmpty()) prefs.remove(dismissedContinueWatchingKey())
                else prefs[dismissedContinueWatchingKey()] = encodeDismissedMap(map)
            }
        }
    }

    suspend fun getDismissedContinueWatchingShowKeys(): Set<String> {
        val dismissed = loadDismissedContinueWatching()
        if (dismissed.isEmpty()) return emptySet()
        return dismissed.keys.mapNotNull { key ->
            when {
                key.startsWith("movie:") -> key.substringAfterLast(':').toIntOrNull()?.let { "MOVIE:$it" }
                // An episode-only stamp (a watched mark) must not hide the show's Up Next entry.
                key.startsWith("tv:") -> key.split(':').takeIf { it.size == 2 }
                    ?.get(1)?.toIntOrNull()?.let { "TV:$it" }
                else -> null
            }
        }.toSet()
    }

    private fun buildContinueWatchingKey(item: ContinueWatchingItem): String? {
        return buildContinueWatchingKey(item.mediaType, item.id, item.season, item.episode)
    }

    private fun buildContinueWatchingKey(item: MediaItem): String? {
        val season = item.nextEpisode?.seasonNumber
        val episode = item.nextEpisode?.episodeNumber
        return buildContinueWatchingKey(item.mediaType, item.id, season, episode)
    }

    private fun buildContinueWatchingKey(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?
    ): String {
        return if (mediaType == MediaType.MOVIE) {
            "movie:$tmdbId"
        } else {
            if (season != null && episode != null) {
                "tv:$tmdbId:$season:$episode"
            } else {
                "tv:$tmdbId"
            }
        }
    }

    private fun buildContinueWatchingShowKey(mediaType: MediaType, tmdbId: Int): String {
        return if (mediaType == MediaType.MOVIE) {
            "movie:$tmdbId"
        } else {
            "tv:$tmdbId"
        }
    }

    private fun parseDismissedMap(raw: String?): MutableMap<String, Long> {
        val map = mutableMapOf<String, Long>()
        if (raw.isNullOrBlank()) return map
        raw.split("|").forEach { entry ->
            val idx = entry.lastIndexOf(',')
            if (idx <= 0 || idx >= entry.length - 1) return@forEach
            val key = entry.substring(0, idx)
            val value = entry.substring(idx + 1).toLongOrNull() ?: return@forEach
            map[key] = value
        }
        return map
    }

    private fun encodeDismissedMap(map: Map<String, Long>): String {
        return map.entries.joinToString("|") { (key, value) -> "$key,$value" }
    }

    suspend fun filterDismissedContinueWatchingItems(
        items: List<ContinueWatchingItem>,
        profileId: String? = null
    ): List<ContinueWatchingItem> {
        if (items.isEmpty()) return emptyList()

        val dismissed = if (profileId.isNullOrBlank()) {
            loadDismissedContinueWatching()
        } else {
            val prefs = context.settingsDataStore.data.first()
            val key = profileManager.profileStringKeyFor(profileId, "trakt_dismissed_continue_watching_v1")
            parseDismissedMap(prefs[key])
        }
        if (dismissed.isEmpty()) return items

        val updatedDismissed = dismissed.toMutableMap()
        val visible = items.filter { item ->
            val exactKey = buildContinueWatchingKey(item)
            val showKey = buildContinueWatchingShowKey(item.mediaType, item.id)
            val dismissedAt = listOfNotNull(
                dismissed[showKey],
                exactKey?.let(dismissed::get)
            ).maxOrNull() ?: return@filter true

            if (item.updatedAtMs > dismissedAt) {
                updatedDismissed.remove(showKey)
                exactKey?.let(updatedDismissed::remove)
                true
            } else {
                false
            }
        }
        if (updatedDismissed.size != dismissed.size) {
            persistDismissedContinueWatching(updatedDismissed, profileId)
        }
        return visible
    }

    private suspend fun persistContinueWatchingCache(items: List<ContinueWatchingItem>) {
        val trimmed = items.take(Constants.MAX_CONTINUE_WATCHING)
        val json = gson.toJson(trimmed)
        context.traktDataStore.edit { prefs ->
            prefs[continueWatchingCacheKey()] = json
        }
    }

    private suspend fun loadContinueWatchingCache(): List<ContinueWatchingItem> {
        val prefs = context.traktDataStore.data.first()
        val json = prefs[continueWatchingCacheKey()] ?: return emptyList()
        return try {
            decodeContinueWatchingCache(json, gson)
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ========== Watchlist ==========

    data class PersonalList(
        val id: String,
        val title: String,
        val itemCount: Int
    )

    suspend fun getPersonalLists(): List<PersonalList> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getMyLists(auth = auth, clientId = clientId)
                .mapNotNull { list ->
                    val id = list.ids?.trakt?.takeIf { it > 0 }?.toString()
                        ?: list.ids?.slug?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    PersonalList(
                        id = id,
                        title = list.name?.takeIf { it.isNotBlank() } ?: "Trakt list",
                        itemCount = list.itemCount ?: 0
                    )
                }
                .distinctBy(PersonalList::id)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.e("TraktRepository", "Failed loading personal lists: ${error.message}")
            emptyList()
        }
    }

    /** Adds a title to, or removes it from, one of the user's own lists; true only when Trakt applied it. */
    suspend fun modifyPersonalList(
        listId: String,
        mediaType: MediaType,
        tmdbId: Int,
        add: Boolean
    ): Boolean {
        val auth = getAuthHeader() ?: return false
        val ids = TraktIds(tmdb = tmdbId)
        val body = if (mediaType == MediaType.MOVIE) {
            TraktWatchlistBody(movies = listOf(TraktMovieId(ids)))
        } else {
            TraktWatchlistBody(shows = listOf(TraktShowId(ids)))
        }
        return try {
            val response = if (add) {
                traktApi.addToMyList(auth = auth, clientId = clientId, listId = listId, body = body)
            } else {
                traktApi.removeFromMyList(auth = auth, clientId = clientId, listId = listId, body = body)
            }
            listChangeAccepted(response, mediaType, add).also { accepted ->
                if (!accepted) {
                    AppLogger.w("TraktRepository", "Personal list ${if (add) "add" else "remove"} not applied: $response")
                }
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.e("TraktRepository", "Personal list ${if (add) "add" else "remove"} failed: ${error.message}")
            false
        }
    }

    suspend fun getPersonalListItems(listId: String): List<MediaItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            mapPersonalListRows(loadPersonalListRows(auth, listId))
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.e("TraktRepository", "Failed loading personal list $listId: ${error.message}")
            emptyList()
        }
    }

    /**
     * Library reads. Unlike the Home helpers above, a lost session or a failed request throws
     * ([TraktAuthUnavailable] or the HTTP error) so the screen can say so instead of looking empty.
     */
    suspend fun libraryWatchlist(): List<MediaItem> {
        ensureProfileCacheScope()
        val watchlist = traktSession.authorized { auth -> fetchAllWatchlistItems(auth) }
        return mapWatchlistItemsFastWithFallback(watchlist)
            .sortedWith(compareBy<MediaItem> { it.sourceOrder }.thenByDescending { it.addedAt })
    }

    suspend fun libraryPersonalListItems(listId: String): List<MediaItem> {
        ensureProfileCacheScope()
        return mapPersonalListRows(traktSession.authorized { auth -> loadPersonalListRows(auth, listId) })
    }

    private suspend fun loadPersonalListRows(auth: String, listId: String): List<TraktPublicListItem> {
        val result = mutableListOf<TraktPublicListItem>()
        var page = 1
        var previousPage: List<TraktPublicListItem>? = null
        while (true) {
            val rows = traktApi.getMyListItems(
                auth = auth,
                clientId = clientId,
                listId = listId,
                type = TRAKT_PERSONAL_LIST_ITEM_TYPES,
                page = page,
                limit = PERSONAL_LIST_PAGE_SIZE
            )
            if (rows == previousPage) break
            result += rows
            if (rows.size < PERSONAL_LIST_PAGE_SIZE) break
            previousPage = rows
            page += 1
        }
        return result
    }

    private suspend fun mapPersonalListRows(rows: List<TraktPublicListItem>): List<MediaItem> {
        val items = mapTraktPersonalListItems(rows, rows.size)
        AppLogger.breadcrumb(
            tag = "Trakt",
            message = "personal_list_mapped raw=${rows.size} mapped=${items.size}",
            severity = if (rows.isNotEmpty() && items.isEmpty()) "warning" else "info"
        )
        return items
    }

    data class WatchlistSyncResult(
        val items: List<MediaItem>,
        val rawCount: Int
    )

    suspend fun getWatchlist(): List<MediaItem> {
        return getWatchlistWithAuthState().second
    }

    /**
     * Series watched on this device, for the calendar. With [includeHistory] also the ones with a
     * watched episode, so a series the user is up to date with keeps showing its next episode.
     * Series that were removed from Continue Watching stay out.
     */
    internal suspend fun getCalendarLocalShows(includeHistory: Boolean): List<MediaItem> {
        val dismissed = loadDismissedContinueWatching().keys
        val inProgress = getLocalContinueWatchingSnapshot().filter { it.mediaType == MediaType.TV && it.addonNativeId.isNullOrBlank() }
            .map { MediaItem(id = it.id, title = it.title, mediaType = MediaType.TV) }
        val history = if (includeHistory) calendarShowIds(getLocalWatchedSnapshot().second)
            .map { MediaItem(id = it, title = "", mediaType = MediaType.TV) } else emptyList()
        return (inProgress + history).filter { it.id > 0 && buildContinueWatchingShowKey(MediaType.TV, it.id) !in dismissed }
            .distinctBy { it.id }
    }

    /** Calendar membership needs identities, not per-show progress or artwork hydration. */
    internal suspend fun getCalendarWatchingShows(): List<MediaItem> = coroutineScope {
        val auth = getAuthHeader() ?: return@coroutineScope emptyList()
        val hidden = async { (getAllHiddenProgressShows(auth) + getAllDroppedShows(auth))
            .mapNotNull { it.show?.ids?.trakt }.toSet() }
        val shows = mutableListOf<TraktWatchedShow>()
        val seen = mutableSetOf<Int>()
        var page = 1
        while (true) {
            val rows = traktApi.getWatchedShows(auth, clientId, page = page, limit = 100)
            val fresh = rows.filter { it.show.ids.trakt?.let(seen::add) == true }
            shows += fresh
            if (rows.size < 100 || fresh.isEmpty()) break
            page++
        }
        val excluded = hidden.await()
        val identityPermits = kotlinx.coroutines.sync.Semaphore(4)
        shows.filter { it.show.ids.trakt !in excluded }.map { row -> async {
            val show = row.show
            val id = show.ids.tmdb?.takeIf { it > 0 } ?: identityPermits.withPermit {
                resolveWatchlistShowTmdbId(show)
            }
            id?.let { MediaItem(id = it, title = show.title, mediaType = MediaType.TV,
                traktId = show.ids.trakt) }
        } }.awaitAll().filterNotNull()
    }

    suspend fun getWatchlistWithAuthState(): Pair<Boolean, List<MediaItem>> {
        val result = getWatchlistSyncResultWithAuthState()
        return result.first to result.second?.items.orEmpty()
    }

    suspend fun getWatchlistSyncResultWithAuthState(): Pair<Boolean, WatchlistSyncResult?> {
        val auth = getAuthHeader() ?: run {
            AppLogger.breadcrumb(
                tag = "Trakt",
                message = "watchlist_no_auth",
                severity = "warning"
            )
            return false to null
        }
        val watchlist = fetchAllWatchlistItems(auth)
        val items = mapWatchlistItemsFastWithFallback(watchlist)
            .sortedWith(compareBy<MediaItem> { it.sourceOrder }.thenByDescending { it.addedAt })
        AppLogger.breadcrumb(
            tag = "Trakt",
            message = "watchlist_mapped raw=${watchlist.size} mapped=${items.size}",
            severity = if (watchlist.isNotEmpty() && items.isEmpty()) "warning" else "info"
        )
        return true to WatchlistSyncResult(items = items, rawCount = watchlist.size)
    }

    private suspend fun mapWatchlistItemsFastWithFallback(
        watchlist: List<TraktWatchlistItem>
    ): List<MediaItem> = coroutineScope {
        val mapped = MutableList<MediaItem?>(watchlist.size) { null }
        val unresolved = mutableListOf<Pair<Int, TraktWatchlistItem>>()

        watchlist.forEachIndexed { index, item ->
            val fast = mapWatchlistItemFast(item, sourceOrder = index)
            if (fast != null) {
                mapped[index] = fast
            } else {
                unresolved += index to item
            }
        }

        if (unresolved.isNotEmpty()) {
            val semaphore = Semaphore(4)
            unresolved.map { (index, item) ->
                async {
                    semaphore.withPermit {
                        index to hydrateWatchlistItem(item, sourceOrder = index)
                    }
                }
            }.awaitAll().forEach { (index, item) -> mapped[index] = item }
        }

        mapped.filterNotNull()
    }

    private suspend fun getWatchlistFromTrakt(auth: String): List<MediaItem> {
        val watchlist = fetchAllWatchlistItems(auth)
        return hydrateWatchlistItems(watchlist)
    }

    private suspend fun hydrateWatchlistItems(watchlist: List<TraktWatchlistItem>): List<MediaItem> {
        val semaphore = Semaphore(6)
        return coroutineScope {
            watchlist.mapIndexed { index, item ->
                async {
                    semaphore.withPermit {
                        hydrateWatchlistItem(item, sourceOrder = index)
                    }
                }
            }.awaitAll()
                .filterNotNull()
                .sortedWith(compareBy<MediaItem> { it.sourceOrder }.thenByDescending { it.addedAt })
        }
    }

    private suspend fun fetchAllWatchlistItems(auth: String): List<TraktWatchlistItem> {
        val movieItems = fetchWatchlistItemsByType(auth, "movies")
        val showItems = fetchWatchlistItemsByType(auth, "shows")
        val typedItems = (movieItems.items + showItems.items)
            .distinctBy { watchlistIdentity(it) }
            .sortedByDescending { it.listedAt }
        if (movieItems.complete && showItems.complete) {
            if (typedItems.isNotEmpty()) return typedItems
        }

        val fallback = fetchWatchlistItemsFallback(auth)
        if (fallback.complete) {
            return fallback.items
                .sortedByDescending { it.listedAt }
                .distinctBy { watchlistIdentity(it) }
        }

        if (typedItems.isNotEmpty()) return typedItems

        throw IllegalStateException("Incomplete Trakt watchlist fetch")
    }

    private data class WatchlistFetchResult(
        val items: List<TraktWatchlistItem>,
        val complete: Boolean
    )

    private suspend fun fetchWatchlistItemsByType(auth: String, type: String): WatchlistFetchResult {
        val all = mutableListOf<TraktWatchlistItem>()
        val seen = LinkedHashSet<String>()
        val limit = 100
        var page = 1

        while (true) {
            val pageResult = try {
                fetchWatchlistPageRaw(
                    auth = auth,
                    type = type,
                    page = page,
                    limit = limit,
                    sort = "added"
                )
            } catch (error: Exception) {
                AppLogger.breadcrumb(
                    tag = "Trakt",
                    message = "watchlist_page_type_failed type=$type page=$page error=${error::class.java.simpleName}",
                    severity = "warning"
                )
                return WatchlistFetchResult(all, complete = false)
            }

            if (!pageResult.complete) {
                return WatchlistFetchResult(all, complete = false)
            }

            val pageItems = pageResult.items
            pageItems.forEach { item ->
                val key = watchlistIdentity(item)
                if (seen.add(key)) all.add(item)
            }

            val totalPages = pageResult.totalPages
            val hasMorePages = if (totalPages != null) {
                page < totalPages
            } else {
                pageItems.size >= limit
            }
            if (!hasMorePages) break
            page += 1
        }

        return WatchlistFetchResult(all, complete = true)
    }

    private suspend fun fetchWatchlistItemsFallback(auth: String): WatchlistFetchResult {
        val all = mutableListOf<TraktWatchlistItem>()
        val seen = LinkedHashSet<String>()
        val limit = 100
        var page = 1

        while (true) {
            val pageResult = try {
                fetchWatchlistPageRaw(
                    auth = auth,
                    type = null,
                    page = page,
                    limit = limit,
                    sort = null
                )
            } catch (error: Exception) {
                AppLogger.breadcrumb(
                    tag = "Trakt",
                    message = "watchlist_page_fallback_failed page=$page error=${error::class.java.simpleName}",
                    severity = "warning"
                )
                return WatchlistFetchResult(all, complete = false)
            }

            if (!pageResult.complete) {
                return WatchlistFetchResult(all, complete = false)
            }

            val pageItems = pageResult.items
            pageItems.forEach { item ->
                val key = watchlistIdentity(item)
                if (seen.add(key)) all.add(item)
            }

            val totalPages = pageResult.totalPages
            val hasMorePages = if (totalPages != null) {
                page < totalPages
            } else {
                pageItems.size >= limit
            }
            if (!hasMorePages) break
            page += 1
        }

        return WatchlistFetchResult(all, complete = true)
    }

    private data class WatchlistPageResult(
        val items: List<TraktWatchlistItem>,
        val totalPages: Int?,
        val complete: Boolean
    )

    private suspend fun fetchWatchlistPageRaw(
        auth: String,
        type: String?,
        page: Int,
        limit: Int,
        sort: String?
    ): WatchlistPageResult = withContext(Dispatchers.IO) {
        val urlBuilder = Constants.TRAKT_API_URL.toHttpUrl().newBuilder()
            .addPathSegment("users")
            .addPathSegment("me")
            .addPathSegment("watchlist")
        if (!type.isNullOrBlank()) {
            urlBuilder.addPathSegment(type)
            if (!sort.isNullOrBlank()) {
                urlBuilder.addPathSegment(sort)
            }
        }
        val url = urlBuilder
            .addQueryParameter("extended", "full")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", limit.toString())
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Authorization", auth)
            .addHeader("trakt-api-key", clientId)
            .addHeader("trakt-api-version", "2")
            .build()

        watchlistHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return@withContext WatchlistPageResult(emptyList(), totalPages = null, complete = false)
            }
            val body = response.body?.string().orEmpty()
            val listType = TypeToken.getParameterized(List::class.java, TraktWatchlistItem::class.java).type
            val items: List<TraktWatchlistItem> = try {
                gson.fromJson<List<TraktWatchlistItem>>(body, listType).orEmpty()
            } catch (e: com.google.gson.JsonSyntaxException) {
                com.arflix.tv.util.AppLogger.e("Trakt", "Failed to parse watchlist items: ${e.message}")
                emptyList()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                com.arflix.tv.util.AppLogger.e("Trakt", "Unexpected error parsing watchlist items: ${e.message}")
                emptyList()
            }
            WatchlistPageResult(
                items = items,
                totalPages = response.header("X-Pagination-Page-Count")?.toIntOrNull(),
                complete = true
            )
        }
    }

    private fun mapWatchlistItemFast(item: TraktWatchlistItem, sourceOrder: Int): MediaItem? {
        val listedAtMs = parseTraktListedAtMs(item.listedAt)
        return when (item.type) {
            "movie" -> item.movie?.let { movie ->
                val tmdbId = movie.ids.tmdb?.takeIf { it > 0 } ?: return null
                MediaItem(
                    id = tmdbId,
                    title = movie.title,
                    subtitle = context.appString(R.string.movie),
                    overview = "",
                    year = movie.year?.toString().orEmpty(),
                    mediaType = MediaType.MOVIE,
                    image = "",
                    backdrop = null,
                    addedAt = listedAtMs,
                    sourceOrder = sourceOrder
                )
            }
            "show" -> item.show?.let { show ->
                val tmdbId = show.ids.tmdb?.takeIf { it > 0 } ?: return null
                MediaItem(
                    id = tmdbId,
                    title = show.title,
                    subtitle = context.appString(R.string.component_label_tv_series),
                    overview = "",
                    year = show.year?.toString().orEmpty(),
                    mediaType = MediaType.TV,
                    image = "",
                    backdrop = null,
                    addedAt = listedAtMs,
                    sourceOrder = sourceOrder
                )
            }
            else -> null
        }
    }

    private fun parseTraktListedAtMs(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        try {
            return java.time.Instant.parse(value).toEpochMilli()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return 0L
        }
    }

    private suspend fun resolveWatchlistMovieTmdbId(movie: TraktMovieInfo): Int? {
        resolveWatchlistMovieDetails(movie)?.let { return it.id }
        return null
    }

    private suspend fun resolveWatchlistShowTmdbId(show: TraktShowInfo): Int? {
        resolveWatchlistShowDetails(show)?.let { return it.id }
        return null
    }

    private fun watchlistIdentity(item: TraktWatchlistItem): String {
        val ids = when (item.type) {
            "movie" -> item.movie?.ids
            "show" -> item.show?.ids
            else -> null
        }
        return listOfNotNull(
            item.type,
            ids?.trakt?.let { "trakt:$it" },
            ids?.tmdb?.let { "tmdb:$it" },
            ids?.tvdb?.let { "tvdb:$it" },
            ids?.imdb?.takeIf { it.isNotBlank() }?.let { "imdb:$it" }
        ).joinToString(":").ifBlank { "${item.type}:${item.rank}:${item.listedAt}" }
    }

    private suspend fun hydrateWatchlistItem(item: TraktWatchlistItem, sourceOrder: Int): MediaItem? {
        val listedAtMs = parseTraktListedAtMs(item.listedAt)
        return when (item.type) {
            "movie" -> item.movie?.let { movie ->
                val details = resolveWatchlistMovieDetails(movie)
                if (details != null) {
                    MediaItem(
                        id = details.id,
                        title = details.title,
                        subtitle = context.appString(R.string.movie),
                        overview = details.overview ?: "",
                        year = details.releaseDate?.take(4) ?: "",
                        tmdbRating = String.format(Locale.US, "%.1f", details.voteAverage),
                        mediaType = MediaType.MOVIE,
                        image = details.posterPath?.let { "${Constants.IMAGE_BASE}$it" }
                            ?: details.backdropPath?.let { "${Constants.BACKDROP_BASE}$it" } ?: "",
                        backdrop = details.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" },
                        addedAt = listedAtMs,
                        sourceOrder = sourceOrder
                    )
                } else {
                    fallbackWatchlistItem(movie, listedAtMs, sourceOrder)
                }
            }
            "show" -> item.show?.let { show ->
                val details = resolveWatchlistShowDetails(show)
                if (details != null) {
                    MediaItem(
                        id = details.id,
                        title = details.name,
                        subtitle = context.appString(R.string.component_label_tv_series),
                        overview = details.overview ?: "",
                        year = details.firstAirDate?.take(4) ?: "",
                        tmdbRating = String.format(Locale.US, "%.1f", details.voteAverage),
                        mediaType = MediaType.TV,
                        image = details.posterPath?.let { "${Constants.IMAGE_BASE}$it" }
                            ?: details.backdropPath?.let { "${Constants.BACKDROP_BASE}$it" } ?: "",
                        backdrop = details.backdropPath?.let { "${Constants.BACKDROP_BASE_LARGE}$it" },
                        addedAt = listedAtMs,
                        sourceOrder = sourceOrder
                    )
                } else {
                    fallbackWatchlistItem(show, listedAtMs, sourceOrder)
                }
            }
            else -> null
        }
    }

    private fun fallbackWatchlistItem(
        movie: TraktMovieInfo,
        listedAtMs: Long,
        sourceOrder: Int
    ): MediaItem? {
        val tmdbId = movie.ids.tmdb?.takeIf { it > 0 } ?: return null
        return MediaItem(
            id = tmdbId,
            title = movie.title,
            subtitle = context.appString(R.string.movie),
            overview = "",
            year = movie.year?.toString().orEmpty(),
            mediaType = MediaType.MOVIE,
            image = "",
            backdrop = null,
            addedAt = listedAtMs,
            sourceOrder = sourceOrder
        )
    }

    private fun fallbackWatchlistItem(
        show: TraktShowInfo,
        listedAtMs: Long,
        sourceOrder: Int
    ): MediaItem? {
        val tmdbId = show.ids.tmdb?.takeIf { it > 0 } ?: return null
        return MediaItem(
            id = tmdbId,
            title = show.title,
            subtitle = context.appString(R.string.component_label_tv_series),
            overview = "",
            year = show.year?.toString().orEmpty(),
            mediaType = MediaType.TV,
            image = "",
            backdrop = null,
            addedAt = listedAtMs,
            sourceOrder = sourceOrder
        )
    }

    private suspend inline fun <T> tmdbOrNull(crossinline block: suspend () -> T): T? {
        return try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveWatchlistMovieDetails(movie: TraktMovieInfo): TmdbMovieDetails? {
        val imdbId = movie.ids.imdb?.trim()?.takeIf { it.isNotEmpty() }
        val ids = buildList {
            imdbId?.let { id ->
                try {
                    tmdbApi.findByExternalId(id, Constants.TMDB_API_KEY).movieResults
                        .mapNotNull { it.id.takeIf { tmdbId -> tmdbId > 0 } }
                        .let { addAll(it) }
                } catch (e: retrofit2.HttpException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "HTTP error finding movie by ID: ${e.message}")
                } catch (e: java.io.IOException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "Network error finding movie by ID: ${e.message}")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    com.arflix.tv.util.AppLogger.e("Trakt", "Unexpected error finding movie by ID: ${e.message}")
                }
            }
            movie.ids.tmdb?.takeIf { it > 0 }?.let { add(it) }
        }.distinct()

        val exactIdMatches = mutableListOf<TmdbMovieDetails>()
        for (id in ids) {
            val details = tmdbOrNull { tmdbApi.getMovieDetails(id, Constants.TMDB_API_KEY) } ?: continue
            val sameTitle = isSameWatchlistTitle(movie.title, details.title) ||
                details.originalTitle?.let { isSameWatchlistTitle(movie.title, it) } == true
            val sameYear = yearCompatible(movie.year, details.releaseDate?.take(4)?.toIntOrNull())
            if (id == movie.ids.tmdb && (sameTitle || sameYear)) {
                return details
            }
            if (sameTitle && sameYear) {
                return details
            }
            if (sameTitle) exactIdMatches.add(details)
        }

        if (movie.year == null) {
            exactIdMatches.firstOrNull()?.let { return it }
        }

        val searchMatch = searchTmdbWatchlistMatch(movie.title, movie.year, MediaType.MOVIE)
        if (searchMatch != null) {
            return tmdbOrNull { tmdbApi.getMovieDetails(searchMatch, Constants.TMDB_API_KEY) }
        }

        return if (movie.year == null) {
            exactIdMatches.firstOrNull()
        } else if (normalizeWatchlistTitle(movie.title).isBlank()) {
            ids.firstNotNullOfOrNull { id ->
                tmdbOrNull { tmdbApi.getMovieDetails(id, Constants.TMDB_API_KEY) }
            }
        } else {
            null
        }
    }

    private suspend fun resolveWatchlistShowDetails(show: TraktShowInfo): TmdbTvDetails? {
        val imdbId = show.ids.imdb?.trim()?.takeIf { it.isNotEmpty() }
        val ids = buildList {
            imdbId?.let { id ->
                try {
                    tmdbApi.findByExternalId(id, Constants.TMDB_API_KEY).tvResults
                        .mapNotNull { it.id.takeIf { tmdbId -> tmdbId > 0 } }
                        .let { addAll(it) }
                } catch (e: retrofit2.HttpException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "HTTP error finding show by ID: ${e.message}")
                } catch (e: java.io.IOException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "Network error finding show by ID: ${e.message}")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    com.arflix.tv.util.AppLogger.e("Trakt", "Unexpected error finding show by ID: ${e.message}")
                }
            }
            show.ids.tvdb?.takeIf { it > 0 }?.let { tvdbId ->
                try {
                    tmdbApi.findByExternalId(
                        tvdbId.toString(),
                        Constants.TMDB_API_KEY,
                        externalSource = "tvdb_id"
                    ).tvResults.mapNotNull { it.id.takeIf { tmdbId -> tmdbId > 0 } }
                        .let { addAll(it) }
                } catch (e: retrofit2.HttpException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "HTTP error finding show by TVDB ID: ${e.message}")
                } catch (e: java.io.IOException) {
                    com.arflix.tv.util.AppLogger.e("Trakt", "Network error finding show by TVDB ID: ${e.message}")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    com.arflix.tv.util.AppLogger.e("Trakt", "Unexpected error finding show by TVDB ID: ${e.message}")
                }
            }
            show.ids.tmdb?.takeIf { it > 0 }?.let { add(it) }
        }.distinct()

        val exactIdMatches = mutableListOf<TmdbTvDetails>()
        for (id in ids) {
            val details = tmdbOrNull { tmdbApi.getTvDetails(id, Constants.TMDB_API_KEY) } ?: continue
            val sameTitle = isSameWatchlistTitle(show.title, details.name) ||
                details.originalName?.let { isSameWatchlistTitle(show.title, it) } == true
            val sameYear = yearCompatible(show.year, details.firstAirDate?.take(4)?.toIntOrNull())
            if (id == show.ids.tmdb && (sameTitle || sameYear)) {
                return details
            }
            if (sameTitle && sameYear) {
                return details
            }
            if (sameTitle) exactIdMatches.add(details)
        }

        if (show.year == null) {
            exactIdMatches.firstOrNull()?.let { return it }
        }

        val searchMatch = searchTmdbWatchlistMatch(
            title = show.title,
            year = show.year,
            mediaType = MediaType.TV,
            allowTitleOnly = ids.isEmpty()
        )
        if (searchMatch != null) {
            return tmdbOrNull { tmdbApi.getTvDetails(searchMatch, Constants.TMDB_API_KEY) }
        }

        return if (show.year == null) {
            exactIdMatches.firstOrNull()
        } else if (normalizeWatchlistTitle(show.title).isBlank()) {
            ids.firstNotNullOfOrNull { id ->
                tmdbOrNull { tmdbApi.getTvDetails(id, Constants.TMDB_API_KEY) }
            }
        } else {
            null
        }
    }

    private suspend fun searchTmdbWatchlistMatch(
        title: String,
        year: Int?,
        mediaType: MediaType,
        allowTitleOnly: Boolean = false
    ): Int? {
        val normalizedTitle = normalizeWatchlistTitle(title)
        if (normalizedTitle.isBlank()) return null
        if (year == null && !allowTitleOnly) return null

        return try {
            val results = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.searchMovies(
                    apiKey = Constants.TMDB_API_KEY,
                    query = title,
                    page = 1,
                    primaryReleaseYear = year,
                    year = year
                ).results
                MediaType.TV -> tmdbApi.searchTv(
                    apiKey = Constants.TMDB_API_KEY,
                    query = title,
                    page = 1,
                    firstAirDateYear = year
                ).results
            }
            results
                .asSequence()
                .filter { result ->
                    when (mediaType) {
                        MediaType.MOVIE -> result.title != null
                        MediaType.TV -> result.name != null
                    }
                }
                .mapNotNull { result ->
                    val score = watchlistSearchScore(
                        traktTitle = title,
                        traktYear = year,
                        candidateTitle = result.title ?: result.name ?: "",
                        candidateOriginalTitle = result.originalTitle ?: result.originalName,
                        candidateYear = (result.releaseDate ?: result.firstAirDate)?.take(4)?.toIntOrNull(),
                        popularity = result.popularity,
                        voteCount = result.voteCount,
                        allowTitleOnly = allowTitleOnly
                    )
                    if (score > 0) result to score else null
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .firstOrNull()
                ?.id
                ?.takeIf { it > 0 }
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("Trakt", "HTTP error fuzzy matching TMDB ID: ${e.message}")
            null
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("Trakt", "Network error fuzzy matching TMDB ID: ${e.message}")
            null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            com.arflix.tv.util.AppLogger.e("Trakt", "Unexpected error fuzzy matching TMDB ID: ${e.message}")
            null
        }
    }

    private fun isWatchlistMatch(
        traktTitle: String,
        traktYear: Int?,
        tmdbTitle: String,
        tmdbDate: String?
    ): Boolean {
        return isSameWatchlistTitle(traktTitle, tmdbTitle) &&
            yearCompatible(traktYear, tmdbDate?.take(4)?.toIntOrNull())
    }

    private fun isSameWatchlistTitle(first: String, second: String): Boolean {
        return normalizeWatchlistTitle(first) == normalizeWatchlistTitle(second)
    }

    private fun normalizeWatchlistTitle(title: String): String {
        return Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(TraktRepoRegexes.DIACRITICS_REGEX, "")
            .lowercase(Locale.US)
            .replace("&", "and")
            .replace(TraktRepoRegexes.NON_ALPHA_NUM_REGEX, " ")
            .trim()
            .removePrefix("the ")
            .removePrefix("a ")
            .removePrefix("an ")
            .replace(" ", "")
    }

    private fun watchlistSearchScore(
        traktTitle: String,
        traktYear: Int?,
        candidateTitle: String,
        candidateOriginalTitle: String?,
        candidateYear: Int?,
        popularity: Float,
        voteCount: Int,
        allowTitleOnly: Boolean = false
    ): Float {
        val sameTitle = isSameWatchlistTitle(traktTitle, candidateTitle) ||
            candidateOriginalTitle?.let { isSameWatchlistTitle(traktTitle, it) } == true
        if (!sameTitle) return 0f

        var score = 1000f
        if (traktYear != null && candidateYear != null) {
            val diff = if (traktYear > candidateYear) traktYear - candidateYear else candidateYear - traktYear
            if (diff > 1) return 0f
            score += if (diff == 0) 500f else 250f
        } else if (traktYear == null && !allowTitleOnly) {
            return 0f
        } else if (traktYear != null || candidateYear != null) {
            score -= 100f
        }

        score += popularity.coerceAtMost(250f)
        score += (voteCount / 100).coerceAtMost(100)
        return score
    }

    private fun yearCompatible(first: Int?, second: Int?): Boolean {
        if (first == null || second == null) return true
        val diff = if (first > second) first - second else second - first
        return diff <= 1
    }

    private fun searchYearCompatible(traktYear: Int?, tmdbYear: Int?): Boolean {
        if (traktYear == null) return true
        if (tmdbYear == null) return false
        val diff = if (traktYear > tmdbYear) traktYear - tmdbYear else tmdbYear - traktYear
        return diff <= 1
    }

    private fun yearDistance(first: Int?, second: Int?): Int? {
        if (first == null || second == null) return null
        return if (first > second) first - second else second - first
    }

    suspend fun addToWatchlist(mediaType: MediaType, tmdbId: Int): Boolean {
        return try {
            val body = if (mediaType == MediaType.MOVIE) {
                TraktWatchlistBody(movies = listOf(TraktMovieId(TraktIds(tmdb = tmdbId))))
            } else {
                TraktWatchlistBody(shows = listOf(TraktShowId(TraktIds(tmdb = tmdbId))))
            }
            traktSession.authorized { auth -> traktApi.addToWatchlist(auth, clientId, "2", body) }
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w("TraktRepository", "Watchlist add failed: ${watchlistFailureKind(e)}")
            false
        }
    }

    suspend fun removeFromWatchlist(mediaType: MediaType, tmdbId: Int): Boolean {
        return try {
            val body = if (mediaType == MediaType.MOVIE) {
                TraktWatchlistBody(movies = listOf(TraktMovieId(TraktIds(tmdb = tmdbId))))
            } else {
                TraktWatchlistBody(shows = listOf(TraktShowId(TraktIds(tmdb = tmdbId))))
            }
            traktSession.authorized { auth -> traktApi.removeFromWatchlist(auth, clientId, "2", body) }
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.w("TraktRepository", "Watchlist remove failed: ${watchlistFailureKind(e)}")
            false
        }
    }

    // Diagnostic categories only: never log tokens, request URLs or response bodies.
    private fun watchlistFailureKind(error: Exception): String = when (error) {
        is HttpException -> "http_${error.code()}"
        is TraktAuthUnavailable -> if (error.reconnectRequired) "reconnect_required" else "auth_unavailable"
        else -> error.javaClass.simpleName
    }

    suspend fun checkInWatchlist(mediaType: MediaType, tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            val watchlist = fetchAllWatchlistItems(auth)
            watchlist.any { item ->
                when (item.type) {
                    "movie" -> item.movie?.ids?.tmdb == tmdbId
                    "show" -> item.show?.ids?.tmdb == tmdbId
                    else -> false
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    // ========== Collection Management ==========

    /**
     * Get user's movie collection
     */
    suspend fun getCollectionMovies(): List<TraktCollectionMovie> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getCollectionMovies(auth, clientId)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get user's show collection
     */
    suspend fun getCollectionShows(): List<TraktCollectionShow> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getCollectionShows(auth, clientId)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Add movie to collection
     */
    suspend fun addMovieToCollection(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addToCollection(
                auth, clientId, "2",
                TraktCollectionBody(movies = listOf(TraktMovieId(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Add show to collection
     */
    suspend fun addShowToCollection(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addToCollection(
                auth, clientId, "2",
                TraktCollectionBody(shows = listOf(TraktShowId(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Remove movie from collection
     */
    suspend fun removeMovieFromCollection(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeFromCollection(
                auth, clientId, "2",
                TraktCollectionBody(movies = listOf(TraktMovieId(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Remove show from collection
     */
    suspend fun removeShowFromCollection(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeFromCollection(
                auth, clientId, "2",
                TraktCollectionBody(shows = listOf(TraktShowId(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Check if movie is in collection
     */
    suspend fun isMovieInCollection(tmdbId: Int): Boolean {
        val collection = getCollectionMovies()
        return collection.any { it.movie.ids.tmdb == tmdbId }
    }

    /**
     * Check if show is in collection
     */
    suspend fun isShowInCollection(tmdbId: Int): Boolean {
        val collection = getCollectionShows()
        return collection.any { it.show.ids.tmdb == tmdbId }
    }

    // ========== Ratings ==========

    /**
     * Get user's movie ratings
     */
    suspend fun getRatingsMovies(): List<TraktRatingItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getRatingsMovies(auth, clientId)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get user's show ratings
     */
    suspend fun getRatingsShows(): List<TraktRatingItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getRatingsShows(auth, clientId)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get user's episode ratings
     */
    suspend fun getRatingsEpisodes(): List<TraktRatingItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getRatingsEpisodes(auth, clientId)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Rate a movie (1-10)
     */
    suspend fun rateMovie(tmdbId: Int, rating: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addRating(
                auth, clientId, "2",
                TraktRatingBody(
                    movies = listOf(TraktRatingMovieItem(rating = rating, ids = TraktIds(tmdb = tmdbId)))
                )
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Rate a show (1-10)
     */
    suspend fun rateShow(tmdbId: Int, rating: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addRating(
                auth, clientId, "2",
                TraktRatingBody(
                    shows = listOf(TraktRatingShowItem(rating = rating, ids = TraktIds(tmdb = tmdbId)))
                )
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Rate an episode (1-10)
     */
    suspend fun rateEpisode(showTmdbId: Int, season: Int, episode: Int, rating: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addRating(
                auth, clientId, "2",
                TraktRatingBody(
                    episodes = listOf(
                        TraktRatingEpisodeItem(
                            rating = rating,
                            ids = TraktIds(tmdb = showTmdbId),
                            season = season,
                            number = episode
                        )
                    )
                )
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Remove movie rating
     */
    suspend fun removeMovieRating(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeRating(
                auth, clientId, "2",
                TraktRatingBody(
                    movies = listOf(TraktRatingMovieItem(rating = 0, ids = TraktIds(tmdb = tmdbId)))
                )
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Get movie rating (null if not rated)
     */
    suspend fun getMovieRating(tmdbId: Int): Int? {
        val ratings = getRatingsMovies()
        return ratings.find { it.movie?.ids?.tmdb == tmdbId }?.rating
    }

    /**
     * Get show rating (null if not rated)
     */
    suspend fun getShowRating(tmdbId: Int): Int? {
        val ratings = getRatingsShows()
        return ratings.find { it.show?.ids?.tmdb == tmdbId }?.rating
    }

    // ========== Comments ==========

    /**
     * Get movie comments
     */
    suspend fun getMovieComments(tmdbId: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return getMovieComments(tmdbId.toString(), page, limit, sort)
    }

    suspend fun getMovieComments(mediaId: String, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return try {
            traktApi.getMovieComments(clientId, "2", mediaId, sort, page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get show comments
     */
    suspend fun getShowComments(tmdbId: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return getShowComments(tmdbId.toString(), page, limit, sort)
    }

    suspend fun getShowComments(mediaId: String, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return try {
            traktApi.getShowComments(clientId, "2", mediaId, sort, page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get season comments
     */
    suspend fun getSeasonComments(showTmdbId: Int, season: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return getSeasonComments(showTmdbId.toString(), season, page, limit, sort)
    }

    suspend fun getSeasonComments(showId: String, season: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return try {
            traktApi.getSeasonComments(clientId, "2", showId, season, sort, page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get episode comments
     */
    suspend fun getEpisodeComments(showTmdbId: Int, season: Int, episode: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return getEpisodeComments(showTmdbId.toString(), season, episode, page, limit, sort)
    }

    suspend fun getEpisodeComments(showId: String, season: Int, episode: Int, page: Int = 1, limit: Int = 10, sort: String = "newest"): List<TraktComment> {
        return try {
            traktApi.getEpisodeComments(clientId, "2", showId, season, episode, sort, page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    // ========== Bulk Watch Operations ==========

    /**
     * Mark entire season as watched
     */
    suspend fun markSeasonWatched(showTmdbId: Int, seasonNumber: Int, episodes: List<Int>, isAnime: Boolean = false): Boolean {
        if (episodes.isEmpty()) return true
        val providers = syncProviderStore.writeProviders()
        var synced = false

        if (com.arflix.tv.data.repository.sync.SyncProvider.TRAKT in providers) {
            val auth = getAuthHeader()
            val episodeIds = episodes.map {
                TraktEpisodeId(
                    ids = TraktIds(tmdb = showTmdbId),
                    season = seasonNumber,
                    number = it
                )
            }
            if (auth != null) {
                try {
                    traktApi.addToHistory(auth, clientId, "2", TraktHistoryBody(episodes = episodeIds))
                    synced = true
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
        }

        if (com.arflix.tv.data.repository.sync.SyncProvider.MDBLIST in providers) {
            synced = mdbListRepository.markSeasonWatched(showTmdbId, seasonNumber, episodes) || synced
        }

        if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in providers) {
            synced = simklSyncService.markSeasonWatched(showTmdbId, seasonNumber, episodes, watched = true, isAnime = isAnime) || synced
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in providers) {
            for (episode in episodes) synced = weTrakrProvider.markWatched(MediaType.TV, showTmdbId, seasonNumber, episode, watched = true) || synced
        }

        loadWatchedCacheBeforeWrite()
        episodes.forEach { ep ->
            updateWatchedCache(showTmdbId, seasonNumber, ep, true)
            updateShowWatchedCache(showTmdbId, seasonNumber, ep, true)
        }
        persistLocalWatchedSnapshotForCurrentProfile()
        homeServers?.get()?.sendWatchedMark(showTmdbId, seasonNumber, episodes, watched = true)
        return synced || providers.isEmpty()
    }

    /**
     * Mark entire show as watched
     */
    suspend fun markShowWatched(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.addToHistory(
                auth, clientId, "2",
                TraktHistoryBody(shows = listOf(TraktHistoryShowWithSeasons(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    suspend fun markShowUnwatched(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeFromHistory(
                auth, clientId, "2",
                TraktHistoryBody(shows = listOf(TraktHistoryShowWithSeasons(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Mark multiple episodes as watched (batch)
     */
    suspend fun markEpisodesWatched(showTmdbId: Int, episodes: List<Pair<Int, Int>>): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            val episodeIds = episodes.map { (season, episode) ->
                TraktEpisodeId(
                    ids = TraktIds(tmdb = showTmdbId),
                    season = season,
                    number = episode
                )
            }
            traktApi.addToHistory(
                auth, clientId, "2",
                TraktHistoryBody(episodes = episodeIds)
            )
            // Update cache
            episodes.forEach { (season, ep) ->
                updateWatchedCache(showTmdbId, season, ep, true)
            }
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Remove season from history
     */
    suspend fun removeSeasonFromHistory(showTmdbId: Int, seasonNumber: Int, episodes: List<Int>, isAnime: Boolean = false): Boolean {
        if (episodes.isEmpty()) return true
        val providers = syncProviderStore.writeProviders()
        var synced = false

        if (com.arflix.tv.data.repository.sync.SyncProvider.TRAKT in providers) {
            val auth = getAuthHeader()
            val episodeIds = episodes.map {
                TraktEpisodeId(
                    ids = TraktIds(tmdb = showTmdbId),
                    season = seasonNumber,
                    number = it
                )
            }
            if (auth != null) {
                try {
                    traktApi.removeFromHistory(auth, clientId, "2", TraktHistoryBody(episodes = episodeIds))
                    synced = true
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
        }

        if (com.arflix.tv.data.repository.sync.SyncProvider.MDBLIST in providers) {
            episodes.forEach { episode ->
                synced = mdbListRepository.markEpisodeUnwatched(showTmdbId, seasonNumber, episode) || synced
            }
        }

        if (com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in providers) {
            synced = simklSyncService.markSeasonWatched(showTmdbId, seasonNumber, episodes, watched = false, isAnime = isAnime) || synced
        }
        if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in providers) {
            for (episode in episodes) synced = weTrakrProvider.markWatched(MediaType.TV, showTmdbId, seasonNumber, episode, watched = false) || synced
        }

        loadWatchedCacheBeforeWrite()
        episodes.forEach { ep ->
            updateWatchedCache(showTmdbId, seasonNumber, ep, false)
            updateShowWatchedCache(showTmdbId, seasonNumber, ep, false)
        }
        persistLocalWatchedSnapshotForCurrentProfile()
        homeServers?.get()?.sendWatchedMark(showTmdbId, seasonNumber, episodes, watched = false)
        return synced || providers.isEmpty()
    }

    /**
     * Remove show from history
     */
    suspend fun removeShowFromHistory(tmdbId: Int): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeFromHistory(
                auth, clientId, "2",
                TraktHistoryBody(shows = listOf(TraktHistoryShowWithSeasons(TraktIds(tmdb = tmdbId))))
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    /**
     * Remove items from history by history IDs
     */
    suspend fun removeFromHistoryByIds(ids: List<Long>): Boolean {
        val auth = getAuthHeader() ?: return false
        return try {
            traktApi.removeFromHistoryByIds(
                auth, clientId, "2",
                TraktHistoryRemoveBody(ids = ids)
            )
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            false
        }
    }

    // ========== History (Paginated) ==========

    /**
     * Get paginated movie history
     */
    suspend fun getHistoryMovies(page: Int = 1, limit: Int = 20): List<TraktHistoryItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getHistoryMovies(auth, clientId, "2", page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    /**
     * Get paginated episode history
     */
    suspend fun getHistoryEpisodes(page: Int = 1, limit: Int = 20): List<TraktHistoryItem> {
        val auth = getAuthHeader() ?: return emptyList()
        return try {
            traktApi.getHistoryEpisodes(auth, clientId, "2", page, limit)
        } catch (e: java.io.IOException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "Network or IO error, returning default", e)
            emptyList()
        } catch (e: retrofit2.HttpException) {
            com.arflix.tv.util.AppLogger.e("TraktRepository", "HTTP error fetching data, returning default", e)
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            com.arflix.tv.util.AppLogger.e("TraktRepository", "Unknown error fetching data, returning default", e)
            emptyList()
        }
    }

    // ========== Local Watched Status Cache ==========

    // In-memory cache for watched status (mirrors Supabase data)
    private val watchedMoviesCache = mutableSetOf<Int>()
    /** When each movie was last finished, where the tracker says so; missing means unknown. */
    private val movieWatchedAtMs = ConcurrentHashMap<Int, Long>()
    private val watchedEpisodesCache = mutableSetOf<String>()
    // Issue 4 (Option B): monotonic local write-generation fence against Trakt
    // replication lag. Every local user-intent write bumps [watchedWriteGeneration]
    // and records the per-key generation. Reconciliation captures the counter before
    // issuing the backend request; keys written after that fence win over stale
    // remote responses. Pure local ordering — immune to device clock skew.
    private val watchedWriteGeneration = AtomicLong(0L)
    private val episodeWriteGenerations = ConcurrentHashMap<String, Long>()
    private val movieWriteGenerations = ConcurrentHashMap<Int, Long>()
    @Volatile private var cacheInitialized = false
    private val watchedCacheLoadMutex = Mutex()
    // Bumped by every invalidation and profile switch, so a load that started before one does not
    // mark the cache initialized with data from before it.
    @Volatile private var watchedCacheGeneration = 0L
    private val watchedCacheReloads = WatchedCacheReloads()

    /** Emits after the watched cache was reloaded following [invalidateWatchedCache]. */
    val watchedCacheReloaded: SharedFlow<Unit> get() = watchedCacheReloads.reloads

    /**
     * Invalidate watched cache - forces reload on next access
     * Call this after sync operations to pick up new data
     */
    @Synchronized
    fun invalidateWatchedCache() {
        ensureProfileCacheScope()
        cacheInitialized = false
        watchedCacheGeneration++
        watchedCacheReloads.invalidated()
        watchedMoviesCache.clear()
        movieWatchedAtMs.clear()
        watchedEpisodesCache.clear()
        episodeWriteGenerations.clear()
        movieWriteGenerations.clear()
    }

    /**
     * Initialize watched cache from Supabase (source of truth)
     * Falls back to Trakt if Supabase data is not available
     *
     * Not gated on Trakt: the cache always starts from the profile's local watched snapshot
     * and adds the Cloud (Supabase) history, or Trakt when the Cloud has none and the profile
     * is signed in, plus MDBList and SIMKL when they are read providers, so a profile without
     * Trakt still sees its ticks. Profile isolation comes from [ensureProfileCacheScope], the
     * per-profile snapshot keys and the Cloud's profile filter, not from Trakt auth.
     */
    suspend fun initializeWatchedCache() {
        val profileId = currentProfileId()
        watchedCacheLoadMutex.withLock {
            while (true) {
                if (currentProfileId() != profileId) throw kotlinx.coroutines.CancellationException("Profile changed during watched load")
                ensureProfileCacheScope()
                if (cacheInitialized) return
                val generation = watchedCacheGeneration
                // Assemble privately. Never publish partial or obsolete results to another profile.
                val (localSnapshotMovies, localSnapshotEpisodes) = loadLocalWatchedSnapshotForCurrentProfile()
                val movies = localSnapshotMovies.toMutableSet()
                val episodes = localSnapshotEpisodes.toMutableSet()
                suspend fun addHistory(loadMovies: suspend () -> Set<Int>, loadEpisodes: suspend () -> Set<String>) {
                    try {
                        movies.addAll(loadMovies())
                        episodes.addAll(loadEpisodes())
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        AppLogger.w("TraktRepository", "Watched source unavailable; retaining other history")
                    }
                }
                val readProviders = syncProviderStore.readProviders(
                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED
                )
                val hasTraktAuth = com.arflix.tv.data.repository.sync.SyncProvider.TRAKT in readProviders &&
                    refreshTokenIfNeeded() != null

                // Try to load from Supabase first (works for both Trakt and non-Trakt Cloud profiles)
                addHistory({ syncService.getWatchedMovies() }, { syncService.getWatchedEpisodes() })

                // MDBList profiles: also pull watched state marked outside Arvio (e.g. the
                // MDBList website) so those badges show up. Keys are already cache-compatible.
                val useMdbList = com.arflix.tv.data.repository.sync.SyncProvider.MDBLIST in readProviders
                if (useMdbList) {
                    addHistory({ mdbListRepository.getWatchedMovies() }, { mdbListRepository.getWatchedEpisodes() })
                    rememberMovieWatchDates(profileId, mdbListRepository.getMovieWatchDates().toList())
                }
                val useSimkl = com.arflix.tv.data.repository.sync.SyncProvider.SIMKL in readProviders
                if (useSimkl) addHistory({ simklSyncService.getWatchedMovies() }, { simklSyncService.getWatchedEpisodes() })
                if (com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR in readProviders) addHistory({ weTrakrProvider.getWatchedMovies() }, { weTrakrProvider.getWatchedEpisodes() })

                // Always read Trakt when it is connected. Without a Supabase account the sync service
                // only returns what the last full sync kept in memory, and that expands just the 15
                // most recently watched shows when a show was rewatched - it cannot stand in for the
                // Trakt history. (With USE_NETLIFY_CLOUD_SYNC the Supabase reads are empty anyway.)
                if (hasTraktAuth) addHistory({ getWatchedMovies() }, { getWatchedEpisodes() })
                synchronized(this) {
                    if (currentProfileId() != profileId) throw kotlinx.coroutines.CancellationException("Profile changed during watched load")
                    if (generation == watchedCacheGeneration) {
                        // Local marks, including those made before this first load, win until
                        // an explicit invalidation starts a fresh reconciliation.
                        movieWriteGenerations.keys.forEach {
                            if (it in watchedMoviesCache) movies.add(it) else movies.remove(it)
                        }
                        episodeWriteGenerations.keys.forEach {
                            if (it in watchedEpisodesCache) episodes.add(it) else episodes.remove(it)
                        }
                        watchedMoviesCache.clear()
                        watchedMoviesCache.addAll(movies)
                        watchedEpisodesCache.clear()
                        watchedEpisodesCache.addAll(episodes)
                        cacheInitialized = true
                        watchedCacheReloads.loaded()
                        return
                    }
                }
            }
        }
    }

    /**
     * Update watched cache entry
     */
    @Synchronized
    private fun updateWatchedCache(tmdbId: Int, season: Int?, episode: Int?, watched: Boolean) {
        ensureProfileCacheScope()
        if (season == null || episode == null) {
            // Movie
            if (watched) {
                watchedMoviesCache.add(tmdbId)
            } else {
                watchedMoviesCache.remove(tmdbId)
            }
            movieWatchedAtMs.remove(tmdbId)
            // Issue 4: fence local movie writes (kept for symmetry; the episode
            // path is where stale remote overwrites regress badges today).
            movieWriteGenerations[tmdbId] = watchedWriteGeneration.incrementAndGet()
        } else {
            // Episode
            val key = buildEpisodeKey(
                traktEpisodeId = null,
                showTraktId = null,
                showTmdbId = tmdbId,
                season = season,
                episode = episode
            ) ?: return
            if (watched) {
                watchedEpisodesCache.add(key)
            } else {
                watchedEpisodesCache.remove(key)
            }
            // Issue 4: record the write generation for BOTH directions. A local
            // unwatch after the reconcile request was issued must also win over a
            // stale remote "completed=true".
            episodeWriteGenerations[key] = watchedWriteGeneration.incrementAndGet()
        }
    }

    /** Keeps the latest date per movie, as several trackers can report the same one. */
    @Synchronized
    private fun rememberMovieWatchDates(profileId: String, dates: List<Pair<Int, Long>>) {
        ensureProfileCacheScope()
        if (profileId != activeCacheProfileId) return
        dates.forEach { (tmdbId, watchedAt) ->
            // A mark made on this device has no date to compare with; it wins until the next reload.
            if (watchedAt <= 0L || movieWriteGenerations.containsKey(tmdbId)) return@forEach
            movieWatchedAtMs[tmdbId] = maxOf(watchedAt, movieWatchedAtMs[tmdbId] ?: 0L)
        }
    }

    /** Whether a paused session belongs to a movie that was finished, and not started again since. */
    private fun isMovieFinished(tmdbId: Int, pausedAtMs: Long, progress: Int): Boolean =
        isMovieWatched(tmdbId) && !isRewatchInProgress(movieWatchedAtMs[tmdbId], pausedAtMs, progress)

    /**
     * Check if movie is watched (uses cache)
     */
    fun isMovieWatched(tmdbId: Int): Boolean {
        ensureProfileCacheScope()
        return watchedMoviesCache.contains(tmdbId)
    }

    /**
     * Check if episode is watched (uses cache)
     */
    fun isEpisodeWatched(tmdbId: Int, season: Int, episode: Int): Boolean {
        ensureProfileCacheScope()
        val key = buildEpisodeKey(
            traktEpisodeId = null,
            showTraktId = null,
            showTmdbId = tmdbId,
            season = season,
            episode = episode
        ) ?: return false
        return watchedEpisodesCache.contains(key)
    }

    /**
     * Get all watched movie IDs from cache
     */
    fun getWatchedMoviesFromCache(): Set<Int> {
        ensureProfileCacheScope()
        return watchedMoviesCache.toSet()
    }

    /**
     * Get all watched episode keys from cache
     */
    fun getWatchedEpisodesFromCache(): Set<String> {
        ensureProfileCacheScope()
        return watchedEpisodesCache.toSet()
    }

    /**
     * Check if show has any watched episodes - optimized to avoid full iteration
     */
    fun hasWatchedEpisodes(showTmdbId: Int): Boolean {
        ensureProfileCacheScope()
        val prefix = "show_tmdb:$showTmdbId:"
        return watchedEpisodesCache.any { it.startsWith(prefix) }
    }

    // ========== Background Sync ==========

    /**
     * Sync watched history from Trakt - used by background worker
     * Pre-fetches and caches watched movies and episodes using the local cache
     */
    suspend fun syncWatchedHistory() {
        if (getAuthHeader() == null) return
        try {
            // Invalidate cache and re-initialize to get fresh data
            invalidateWatchedCache()
            initializeWatchedCache()

        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            throw e
        }
    }
}

/**
 * Continue watching item model
 */
data class ContinueWatchingItem(
    val id: Int,
    val title: String,
    val mediaType: MediaType,
    val progress: Int, // 0-100
    val resumePositionSeconds: Long = 0L,
    val durationSeconds: Long = 0L,
    val season: Int? = null,
    val episode: Int? = null,
    val displaySeason: Int? = season,
    val displayEpisode: Int? = episode,
    val episodeTitle: String? = null,
    val backdropPath: String? = null,
    val episodeStillPath: String? = null,
    val posterPath: String? = null,
    val streamKey: String? = null,
    val streamAddonId: String? = null,
    val streamTitle: String? = null,
    val year: String = "",
    val releaseDate: String = "",  // Full formatted date
    val isUpNext: Boolean = false,
    val overview: String = "",
    val imdbRating: String = "",
    val tmdbRating: String = "",
    val duration: String = "",
    val budget: Long? = null,
    val updatedAtMs: Long = 0L,
    val totalEpisodes: Int = 0,
    val watchedEpisodes: Int = 0,
    val addonNativeId: String? = null,
    val addonNativeAddonId: String? = null,
    // Portable, so a device restoring this entry asks the addon with its own type.
    val addonNativeType: String? = null
) {
    fun toMediaItem(context: Context? = null): MediaItem {
        val effectiveDurationSeconds = durationSeconds.takeIf { it > 0L } ?: parseRuntimeLabelSeconds(duration)
        val showPlaybackProgress = !isUpNext && progress in 1 until Constants.WATCHED_THRESHOLD
        val resumeSeconds = when {
            resumePositionSeconds > 0L -> resumePositionSeconds
            // Only derive resume position from progress if we have a meaningful duration
            // and progress is above a trivial threshold (>5%) to avoid showing bogus
            // resume times for placeholder "next episode" entries.
            !isUpNext && effectiveDurationSeconds > 0L && progress > 5 ->
                ((effectiveDurationSeconds * progress) / 100L).coerceAtLeast(1L)
            else -> 0L
        }
        val resumeLabel = resumeSeconds.takeIf { it > 0L }?.let { formatResumeClock(it) }

        val subtitle = if (mediaType == MediaType.TV && season != null && episode != null) {
            val shownSeason = displaySeason ?: season
            val shownEpisode = displayEpisode ?: episode
            val base = context?.appString(R.string.continue_season_episode, shownSeason, shownEpisode)
                ?: "Continue S${shownSeason}E${shownEpisode}"
            if (!resumeLabel.isNullOrBlank()) {
                context?.appString(R.string.continue_from, resumeLabel) ?: "$base from $resumeLabel"
            } else {
                base
            }
        } else {
            if (mediaType == MediaType.MOVIE) {
                if (!resumeLabel.isNullOrBlank()) {
                    context?.appString(R.string.continue_from, resumeLabel)
                        ?: "Continue from $resumeLabel"
                } else {
                    context?.appString(R.string.continue_label) ?: "Continue"
                }
            } else {
                context?.appString(R.string.component_label_tv_series) ?: "TV Series"
            }
        }

        val nextEp = if (mediaType == MediaType.TV && season != null && episode != null) {
            NextEpisode(
                id = 0,
                seasonNumber = season,
                episodeNumber = episode,
                name = episodeTitle ?: "Episode $episode",
                displaySeason = displaySeason,
                displayEpisode = displayEpisode
            )
        } else null

        // Compute remaining time: duration - resume position
        val timeRemainingSeconds = when {
            effectiveDurationSeconds > 0L && resumePositionSeconds > 0L ->
                (effectiveDurationSeconds - resumePositionSeconds).coerceAtLeast(0L)
            !isUpNext && effectiveDurationSeconds > 0L && progress in 1 until Constants.WATCHED_THRESHOLD ->
                (effectiveDurationSeconds * (100L - progress) / 100L).coerceAtLeast(0L)
            else -> 0L
        }
        val timeRemainingMinutes = if (showPlaybackProgress) {
            wholeMinutesRemaining(timeRemainingSeconds)
        } else {
            null
        }

        val totalEpisodeCount = totalEpisodes.takeIf { mediaType == MediaType.TV && it > 0 }
        val watchedEpisodeCount = watchedEpisodes
            .takeIf { totalEpisodeCount != null && it > 0 }
            ?.coerceAtMost(totalEpisodeCount ?: 0)

        return MediaItem(
            id = id,
            title = title,
            subtitle = subtitle,
            overview = overview,
            year = year,
            releaseDate = releaseDate,
            imdbRating = "",
            tmdbRating = tmdbRating.orEmpty().ifBlank { imdbRating.orEmpty() },
            duration = duration,
            mediaType = mediaType,
            progress = progress,
            image = posterPath ?: backdropPath ?: "",
            backdrop = backdropPath,
            episodeStill = episodeStillPath,
            badge = null,
            budget = budget,
            nextEpisode = nextEp,
            totalEpisodes = totalEpisodeCount,
            watchedEpisodes = watchedEpisodeCount,
            timeRemainingMinutes = timeRemainingMinutes,
            showPlaybackProgress = showPlaybackProgress,
            addonNativeId = addonNativeId,
            addonNativeAddonId = addonNativeAddonId,
            addonNativeType = addonNativeType
        )
    }
}

private fun estimateWatchedEpisodesBeforeCurrent(
    seasons: List<com.arflix.tv.data.api.TmdbTvSeason>,
    currentSeason: Int?,
    currentEpisode: Int?
): Int? {
    if (currentSeason == null || currentEpisode == null) return null
    val previousSeasonCount = seasons
        .asSequence()
        .filter { it.seasonNumber > 0 && it.seasonNumber < currentSeason }
        .sumOf { it.episodeCount.coerceAtLeast(0) }
    return previousSeasonCount + (currentEpisode - 1).coerceAtLeast(0)
}

private fun estimateAiredEpisodeCount(
    seasons: List<com.arflix.tv.data.api.TmdbTvSeason>,
    currentSeason: Int?,
    currentSeasonEpisodes: List<com.arflix.tv.data.api.TmdbEpisode>?
): Int? {
    if (currentSeason == null) return null

    val previousSeasonCount = seasons
        .asSequence()
        .filter { season ->
            season.seasonNumber > 0 &&
                season.seasonNumber < currentSeason &&
                isAlreadyAiredDate(season.airDate)
        }
        .sumOf { it.episodeCount.coerceAtLeast(0) }

    val currentSeasonCount = currentSeasonEpisodes
        ?.count { episode -> isAlreadyAiredDate(episode.airDate) }
        ?: seasons
            .firstOrNull { it.seasonNumber == currentSeason }
            ?.takeIf { isAlreadyAiredDate(it.airDate) }
            ?.episodeCount
            ?.coerceAtLeast(0)
        ?: 0

    return (previousSeasonCount + currentSeasonCount).takeIf { it > 0 }
}

private fun isAlreadyAiredDate(rawDate: String?): Boolean {
    val value = rawDate?.trim().orEmpty()
    if (value.isEmpty()) return false
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        parser.isLenient = false
        val parsed = parser.parse(value) ?: return false
        parsed.time <= System.currentTimeMillis()
    } catch (_: Exception) {
        false
    }
}

private fun formatResumeClock(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
/** Whole minutes left for the Continue Watching badge; null under a minute. */
private fun wholeMinutesRemaining(totalSeconds: Long): Int? {
    val safe = totalSeconds.coerceAtLeast(0L)
    if (safe < 60) return null // Less than a minute
    return (safe / 60).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

private fun parseRuntimeLabelSeconds(label: String): Long {
    val normalized = label.lowercase(Locale.US)
    if (normalized.isBlank()) return 0L

    var minutes = 0L
    TraktRepoRegexes.HOURS_REGEX.find(normalized)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { hours ->
        minutes += hours * 60L
    }
    TraktRepoRegexes.MINS_REGEX.find(normalized)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { mins ->
        minutes += mins
    }

    return minutes.takeIf { it > 0L }?.times(60L) ?: 0L
}

internal data class ContinueWatchingCandidate(
    val item: ContinueWatchingItem,
    val lastActivityAt: String
)

/**
 * Format date from "yyyy-MM-dd" to "MMMM d, yyyy" (e.g., "December 16, 2025")
 */
private fun formatDateString(dateStr: String?): String {
    if (dateStr.isNullOrEmpty()) return ""
    return try {
        val inputFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outputFormat = SimpleDateFormat("MMMM d, yyyy", Locale.US)
        val date = inputFormat.parse(dateStr)
        date?.let { outputFormat.format(it) } ?: ""
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e

        ""
    }
}

private fun buildEpisodeKey(
    traktEpisodeId: Int?,
    showTraktId: Int?,
    showTmdbId: Int?,
    season: Int?,
    episode: Int?
): String? {
    return when {
        traktEpisodeId != null -> "trakt:$traktEpisodeId"
        showTraktId != null && season != null && episode != null -> "show_trakt:$showTraktId:$season:$episode"
        showTmdbId != null && season != null && episode != null -> "show_tmdb:$showTmdbId:$season:$episode"
        else -> null
    }

}

private object TraktRepoRegexes {
    val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    val NON_ALPHA_NUM_REGEX = Regex("[^a-z0-9]+")
    val HOURS_REGEX = Regex("""(\d+)\s*h""")
    val MINS_REGEX = Regex("""(\d+)\s*m""")
}
