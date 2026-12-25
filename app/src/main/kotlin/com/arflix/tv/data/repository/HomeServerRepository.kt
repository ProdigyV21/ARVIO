package com.arflix.tv.data.repository

import android.content.Context
import android.provider.Settings
import androidx.datastore.preferences.core.edit
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.model.Episode
import com.arflix.tv.data.model.HomeServerPlaybackSession
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.ProxyHeaders
import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.data.model.StreamPreviewKind
import com.arflix.tv.data.model.StreamPreviewMetadata
import com.arflix.tv.util.Constants
import com.arflix.tv.util.SecureStorage
import com.arflix.tv.util.settingsDataStore
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

enum class HomeServerKind {
    UNKNOWN,
    JELLYFIN,
    EMBY,
    PLEX
}
data class HomeServerCollection(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val enabled: Boolean = true
)

data class HomeServerConnection(
    val enabled: Boolean = true,
    val connectionId: String = "",
    val serverUrl: String = "",
    val displayName: String = "",
    val serverName: String = "",
    val serverKind: HomeServerKind = HomeServerKind.UNKNOWN,
    val serverId: String = "",
    val userId: String = "",
    val userName: String = "",
    val accessToken: String = "",
    val accountToken: String = "",
    val collections: List<HomeServerCollection> = emptyList(),
    val lastConnectedAt: Long = 0L
) {
    val isUsable: Boolean
        get() = enabled && serverUrl.isNotBlank() && accessToken.isNotBlank() &&
            (serverKind == HomeServerKind.PLEX || userId.isNotBlank())
}

private data class HomeServerProfileConfig(
    val connections: List<HomeServerConnection> = emptyList()
)

data class PlexPinAuthSession(
    val id: String = "",
    val secret: String = "",
    val code: String = "",
    val verificationUrl: String = "",
    val expiresIn: Int = 600,
    val interval: Int = 5,
    val serverKind: HomeServerKind = HomeServerKind.PLEX,
    val serverUrl: String = ""
)

data class HomeServerCatalogCandidate(
    val title: String,
    val sourceRef: String,
    val serverName: String,
    val collectionName: String,
    val collectionType: String,
    val serverKind: HomeServerKind = HomeServerKind.UNKNOWN,
    val connectionId: String = ""
)

data class HomeServerCatalogItem(
    val id: String,
    val title: String,
    val mediaType: MediaType,
    val year: Int?,
    val providerIds: Map<String, String>,
    val overview: String = "",
    val rating: Double? = null,
    val imageUrl: String = "",
    val backdropUrl: String? = null,
    val addedAt: Long = 0L,
    val sourceRef: String = "",
    val providerName: String = ""
)

enum class HomeServerLibrarySort(
    val plexSort: String,
    val jellyfinSort: String,
    val ascending: Boolean = false
) {
    RECENTLY_ADDED("addedAt:desc", "DateCreated"),
    TITLE("titleSort:asc", "SortName", ascending = true),
    RATING("rating:desc", "CommunityRating"),
    RELEASE_DATE_NEWEST("originallyAvailableAt:desc", "PremiereDate"),
    RELEASE_DATE_OLDEST("originallyAvailableAt:asc", "PremiereDate", ascending = true)
}

/**
 * Order of a home-server row on Home. Whole libraries (Plex, Emby, Jellyfin, Silo) show their
 * newest additions first, the same default as the Library screen, so a big library's rail is not
 * an endless A-Z list. Server collections (box sets) keep title order.
 */
internal fun homeServerHomeRowSort(sourceRef: String?): HomeServerLibrarySort {
    val collectionId = HomeServerRepository.parseCatalogSourceRef(sourceRef)?.second
        ?: return HomeServerLibrarySort.RECENTLY_ADDED
    return if (collectionId.startsWith("collection:")) HomeServerLibrarySort.TITLE
    else HomeServerLibrarySort.RECENTLY_ADDED
}

/** Jellyfin/Emby PlayMethod for a negotiated stream URL, as shown in the server's dashboard. */
internal fun homeServerPlayMethod(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return "DirectPlay"
    val path = parsed.encodedPath.lowercase(Locale.US)
    if (path.endsWith(".m3u8") || "/hls" in path || "transcod" in path) return "Transcode"
    val static = parsed.queryParameterNames
        .firstOrNull { it.equals("Static", ignoreCase = true) }
        ?.let { parsed.queryParameter(it) }
    return if (static != null && !static.equals("true", ignoreCase = true)) "DirectStream" else "DirectPlay"
}

internal fun homeServerCatalogMediaType(
    collectionType: String,
    explicitMediaType: MediaType? = null
): MediaType? {
    explicitMediaType?.let { return it }
    return when (collectionType.trim().lowercase(Locale.US)) {
        "movie", "movies", "film", "films" -> MediaType.MOVIE
        "show", "shows", "series", "tv", "tvshow", "tvshows" -> MediaType.TV
        else -> null
    }
}

data class HomeServerCatalogPage(
    val items: List<HomeServerCatalogItem>,
    val hasMore: Boolean,
    val nextOffset: Int? = null,
    val totalCount: Int? = null
)

internal data class HomeServerCandidateInfo(
    val title: String,
    val productionYear: Int?,
    val providerIds: Map<String, String>
)

internal object HomeServerMatcher {
    fun normalizeTitle(title: String): String {
        val ascii = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(HomeServerRegexes.DIACRITICS_REGEX, "")
        return ascii
            .lowercase(Locale.US)
            .replace("&", " and ")
            .replace(HomeServerRegexes.NON_ALPHA_NUM_REGEX, " ")
            .replace(HomeServerRegexes.ARTICLES_REGEX, " ")
            .trim()
            .replace(HomeServerRegexes.MULTI_SPACE_REGEX, " ")
    }

    fun score(
        requestedTitle: String,
        requestedYear: Int?,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int?,
        candidate: HomeServerCandidateInfo
    ): Int {
        var score = 0
        val providers = candidate.providerIds.mapKeys { it.key.lowercase(Locale.US) }
        val cleanImdb = imdbId?.trim()?.lowercase(Locale.US)
        if (!cleanImdb.isNullOrBlank() && providers["imdb"]?.lowercase(Locale.US) == cleanImdb) {
            score += 1000
        }
        if (tmdbId != null && providers["tmdb"]?.toIntOrNull() == tmdbId) {
            score += 900
        }
        if (tvdbId != null && providers["tvdb"]?.toIntOrNull() == tvdbId) {
            score += 900
        }
        if (score == 0 && (
            (!cleanImdb.isNullOrBlank() && !providers["imdb"].isNullOrBlank() && providers["imdb"]?.lowercase(Locale.US) != cleanImdb) ||
            (tmdbId != null && providers["tmdb"]?.toIntOrNull()?.let { it != tmdbId } == true) ||
            (tvdbId != null && providers["tvdb"]?.toIntOrNull()?.let { it != tvdbId } == true)
        )) return 0

        val requestedNormalized = normalizeTitle(requestedTitle)
        val candidateNormalized = normalizeTitle(candidate.title)
        if (requestedNormalized.isNotBlank() && candidateNormalized.isNotBlank()) {
            when {
                requestedNormalized == candidateNormalized -> score += 160
                requestedNormalized in candidateNormalized || candidateNormalized in requestedNormalized -> score += 65
            }
        }

        val candidateYear = candidate.productionYear
        if (requestedYear != null && candidateYear != null) {
            val delta = abs(requestedYear - candidateYear)
            when {
                delta == 0 -> score += 90
                delta == 1 -> score += 45
                delta <= 2 -> score += 15
                else -> score -= 120
            }
        }
        return score
    }

    fun isAcceptable(score: Int): Boolean = score >= 150 || score >= 900

    fun isLikelySameVersion(
        requestedTitle: String,
        requestedYear: Int?,
        candidate: HomeServerCandidateInfo
    ): Boolean {
        val requestedNormalized = normalizeTitle(requestedTitle)
        val candidateNormalized = normalizeTitle(candidate.title)
        if (requestedNormalized.isBlank() || requestedNormalized != candidateNormalized) return false
        val candidateYear = candidate.productionYear ?: return true
        return requestedYear == null || abs(requestedYear - candidateYear) <= 1
    }
}

internal object HomeServerSourceCacheKey {
    fun contentIdentity(
        title: String,
        year: Int?,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int?
    ): String {
        imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }?.let { return "imdb:$it" }
        tmdbId?.takeIf { it > 0 }?.let { return "tmdb:$it" }
        tvdbId?.takeIf { it > 0 }?.let { return "tvdb:$it" }
        return "title:${HomeServerMatcher.normalizeTitle(title)}:${year?.toString().orEmpty()}"
    }
}

@Singleton
class HomeServerRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val profileManager: ProfileManager,
    private val partnerDelivery: dagger.Lazy<PartnerDeliveryRepository>? = null,
    private val tmdbApi: dagger.Lazy<TmdbApi>? = null
) {
    companion object {
        const val ADDON_ID = "home_server"
        const val ADDON_NAME = "Home Server"
        const val CONNECTION_KEY_NAME = "home_server_connection_v1"
        const val CATALOG_SOURCE_REF_PREFIX = "home_server_catalog|"
        private const val HOME_SERVER_SECRET_ALIAS = "arvio_home_server_credentials_v1"
        private const val SOURCE_CACHE_MAX_ENTRIES = 128
        private const val EXTRA_EPISODES_CACHE_MAX_ENTRIES = 12
        private const val EXTRA_EPISODES_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val PLEX_EPISODE_PAGE_SIZE = 500
        /** A season this long is a daily show, or close enough to compare it episode by episode. */
        private const val LONG_SEASON_EPISODES = 60
        private const val TMDB_EPISODE_WAIT_MS = 2_500L
        /** How long TMDB may take when the number alone finds nothing, so only it can help. */
        private const val TMDB_EPISODE_PATIENT_WAIT_MS = 15_000L
        private const val TMDB_SEASON_CACHE_MAX_ENTRIES = 40
        private const val SOURCE_CACHE_TTL_MS = 30L * 60L * 1000L
        private const val EMPTY_SOURCE_CACHE_TTL_MS = 30L * 1000L

        fun catalogServerKey(connection: HomeServerConnection): String {
            return connection.serverId.ifBlank { connection.connectionId }.ifBlank {
                "${connection.serverKind.name}:${connection.serverUrl}"
            }
        }

        fun buildCatalogSourceRef(connection: HomeServerConnection, collection: HomeServerCollection): String {
            return CATALOG_SOURCE_REF_PREFIX +
                listOf(
                    catalogServerKey(connection),
                    collection.id,
                    collection.type
                ).joinToString("|") { urlEncodeStatic(it) }
        }

        fun parseCatalogSourceRef(sourceRef: String?): Triple<String, String, String>? {
            val value = sourceRef?.trim().orEmpty()
            if (!value.startsWith(CATALOG_SOURCE_REF_PREFIX, ignoreCase = true)) return null
            val parts = value.substring(CATALOG_SOURCE_REF_PREFIX.length).split("|")
            if (parts.size < 2) return null
            val serverKey = urlDecodeStatic(parts[0]).trim()
            val collectionId = urlDecodeStatic(parts[1]).trim()
            val collectionType = parts.getOrNull(2)?.let { urlDecodeStatic(it).trim() }.orEmpty()
            if (serverKey.isBlank() || collectionId.isBlank()) return null
            return Triple(serverKey, collectionId, collectionType)
        }

        private fun urlEncodeStatic(value: String): String = URLEncoder.encode(value, "UTF-8")
        private fun urlDecodeStatic(value: String): String = URLDecoder.decode(value, "UTF-8")
    }

    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private class HomeServerRequestException(val statusCode: Int, message: String) : IllegalStateException(message)
    private data class CachedHomeServerSources(
        val sources: List<StreamSource>,
        val createdAtMs: Long
    )
    private data class PlexResourceConnection(
        val uri: String,
        val local: Boolean,
        val relay: Boolean
    )

    private data class PlexResourceDevice(
        val name: String,
        val product: String,
        val provides: String,
        val clientIdentifier: String,
        val accessToken: String,
        val owned: Boolean,
        val connections: List<PlexResourceConnection>
    ) {
        val isServer: Boolean
            get() = provides.split(',').any { it.trim().equals("server", ignoreCase = true) } ||
                product.contains("server", ignoreCase = true)
    }

    private val sourceCacheLock = Any()
    private val sourceRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sourceCache = object : LinkedHashMap<String, CachedHomeServerSources>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedHomeServerSources>?): Boolean {
            return size > SOURCE_CACHE_MAX_ENTRIES
        }
    }
    private val sourceRequests = mutableMapOf<String, Deferred<List<StreamSource>>>()

    /** The language TMDB titles are asked in, so they can be compared with the server's own. */
    @Volatile
    var metadataLanguage: String = "en-US"

    /** An episode that is on a server but not on TMDB, as shown in the series' episode list. */
    private data class ExtraEpisode(val connectionId: String, val itemId: String, val episode: Episode)
    private data class CachedExtraEpisodes(val episodes: List<ExtraEpisode>, val createdAtMs: Long)
    private val extraEpisodesCache = object : LinkedHashMap<String, CachedExtraEpisodes>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedExtraEpisodes>?): Boolean =
            size > EXTRA_EPISODES_CACHE_MAX_ENTRIES
    }
    private val extraEpisodesMutex = Mutex()

    private class CachedTmdbSeason(val episodes: Deferred<List<Episode>>, val createdAtMs: Long)
    /** Season lists from TMDB, also those still on their way: a slow answer serves the next try. */
    private val tmdbSeasonCache = object : LinkedHashMap<String, CachedTmdbSeason>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedTmdbSeason>?): Boolean =
            size > TMDB_SEASON_CACHE_MAX_ENTRIES
    }
    private val libraryRecoveryMutex = Mutex()

    val personalConnections: Flow<List<HomeServerConnection>> = combine(
        profileManager.activeProfileId,
        context.settingsDataStore.data
    ) { profileId, prefs ->
        prefs[connectionKeyFor(profileId)]
    }.distinctUntilChanged()
        .map { parseConnections(it) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val connections: Flow<List<HomeServerConnection>> = if (!com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED || partnerDelivery == null) {
        personalConnections
    } else combine(personalConnections, partnerDelivery.get().deliveries) { personal, delivery ->
        personal.filterNot { PartnerCatalogs.isManaged(it.connectionId) } + delivery?.homeServers.orEmpty()
    }

    internal suspend fun resolveManagedConnection(id: String, service: com.google.gson.JsonObject): HomeServerConnection = withContext(Dispatchers.IO) {
        val credentials = service.getAsJsonObject("credentials") ?: error("Missing server credentials")
        fun credential(key: String) = credentials.get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        val url = normalizeServerUrl(service.get("url").asString)
        val kind = HomeServerKind.valueOf(service.get("kind").asString.uppercase(java.util.Locale.ROOT))
        val name = service.get("name")?.asString.orEmpty()
        val token = credential("token")
        val connection = if (token.isNotBlank()) {
            HomeServerConnection(connectionId = id, serverUrl = url, displayName = name, serverName = name,
                serverKind = kind, userId = credential("userId"), accessToken = token, lastConnectedAt = System.currentTimeMillis())
        } else if (kind == HomeServerKind.PLEX) {
            buildPlexConnection(accountToken = credential("password"), preferredServerUrl = url,
                preferredUsername = credential("username"), preferredInfo = fetchPublicInfo(url), displayName = name).copy(connectionId = id)
        } else {
            val result = authenticate(url, credential("username"), credential("password"))
            HomeServerConnection(connectionId = id, serverUrl = url, displayName = name,
                serverName = result.serverName.ifBlank { name }, serverKind = kind, serverId = result.serverId,
                userId = result.userId, userName = result.userName, accessToken = result.accessToken,
                lastConnectedAt = System.currentTimeMillis())
        }
        require(connection.isUsable) { "Server credentials incomplete" }
        withInitialLibraries(connection)
    }

    val connection: Flow<HomeServerConnection?> = connections
        .map { it.firstOrNull() }
        .distinctUntilChanged()

    suspend fun connect(
        rawUrl: String,
        username: String,
        password: String,
        displayName: String = ""
    ): Result<HomeServerConnection> =
        withContext(Dispatchers.IO) {
            try {
                val serverUrl = normalizeServerUrl(rawUrl)
                val trimmedUsername = username.trim()
                val trimmedDisplayName = displayName.trim()
                require(serverUrl.isNotBlank()) { context.getString(R.string.homeserver_enter_url) }

                val publicInfo = fetchPublicInfo(serverUrl)
                val detectedKind = publicInfo.serverKind
                    .takeUnless { it == HomeServerKind.UNKNOWN }
                    ?: detectServerKind(publicInfo.productName, publicInfo.serverName)
                if (detectedKind == HomeServerKind.PLEX) {
                    require(password.isNotBlank()) { context.getString(R.string.homeserver_enter_password) }
                    val connection = buildPlexConnection(
                        accountToken = password,
                        preferredServerUrl = serverUrl,
                        preferredUsername = trimmedUsername,
                        preferredInfo = publicInfo,
                        displayName = trimmedDisplayName
                    )
                    saveConnection(connection)
                    return@withContext Result.success(connection)
                }

                require(trimmedUsername.isNotBlank()) { context.getString(R.string.homeserver_enter_username) }
                val auth = authenticate(serverUrl, trimmedUsername, password)
                val connectionShell = HomeServerConnection(
                    enabled = true,
                    connectionId = createConnectionId(serverUrl, detectedKind, auth.userId.ifBlank { trimmedUsername }),
                    serverUrl = serverUrl,
                    displayName = trimmedDisplayName,
                    serverName = publicInfo.serverName.ifBlank { auth.serverName }.ifBlank { "Home Server" },
                    serverKind = detectedKind,
                    serverId = auth.serverId.ifBlank { publicInfo.serverId },
                    userId = auth.userId,
                    userName = auth.userName.ifBlank { trimmedUsername },
                    accessToken = auth.accessToken,
                    accountToken = auth.accountToken,
                    lastConnectedAt = System.currentTimeMillis()
                )
                val connection = withInitialLibraries(connectionShell)
                currentCoroutineContext().ensureActive()
                saveConnection(connection)
                Result.success(connection)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
        }

    suspend fun connectPlexAccount(
        accountToken: String,
        preferredServerUrl: String = "",
        displayName: String = ""
    ): Result<HomeServerConnection> =
        withContext(Dispatchers.IO) {
            try {
                val connection = buildPlexConnection(
                    accountToken = accountToken,
                    preferredServerUrl = preferredServerUrl,
                    preferredUsername = "",
                    preferredInfo = null,
                    displayName = displayName.trim()
                )
                saveConnection(connection)
                Result.success(connection)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
        }

    suspend fun testConnection(): Result<HomeServerConnection> = withContext(Dispatchers.IO) {
        testConnections().map { it.first() }
    }

    suspend fun testConnections(): Result<List<HomeServerConnection>> = withContext(Dispatchers.IO) {
        try {
            val current = currentConnections()
            require(current.isNotEmpty()) { context.getString(R.string.homeserver_none_connected) }
            val refreshed = current.map { refreshConnection(it) }
            saveConnections(refreshed)
            Result.success(refreshed)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun disconnect() {
        clearSourceCache()
        val profileId = profileManager.getProfileId()
        context.settingsDataStore.edit { prefs ->
            prefs.remove(connectionKeyFor(profileId))
        }
    }

    suspend fun startHomeServerCodeAuth(serverUrl: String): Result<PlexPinAuthSession> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = normalizeServerUrl(serverUrl)
            if (normalizedUrl.isBlank()) return@withContext Result.success(startPlexPinAuthInternal())

            val publicInfo = fetchPublicInfo(normalizedUrl)
            val detectedKind = publicInfo.serverKind
                .takeUnless { it == HomeServerKind.UNKNOWN }
                ?: detectServerKind(publicInfo.productName, publicInfo.serverName)
            val session = when (detectedKind) {
                HomeServerKind.JELLYFIN -> startJellyfinQuickConnect(normalizedUrl)
                HomeServerKind.PLEX -> startPlexPinAuthInternal().copy(serverUrl = normalizedUrl)
                HomeServerKind.EMBY -> error("Code sign in is not supported by Emby. Use username and password.")
                HomeServerKind.UNKNOWN -> error("Could not detect this server. Use username and password, or leave URL empty for Plex.")
            }
            Result.success(session)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun startPlexPinAuth(): Result<PlexPinAuthSession> = withContext(Dispatchers.IO) {
        try {
            Result.success(startPlexPinAuthInternal())
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun startPlexPinAuthInternal(): PlexPinAuthSession {
        val url = "https://plex.tv/api/v2/pins".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("strong", "true")
            ?.addQueryParameter("X-Plex-Client-Identifier", deviceId())
            ?.addQueryParameter("X-Plex-Product", "ARVIO")
            ?.build()
            ?.toString()
            ?: error(context.getString(R.string.homeserver_invalid_code_url))
        val request = Request.Builder()
            .url(url)
            .post(ByteArray(0).toRequestBody(null))
            .headers(plexPublicHeaders())
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error(context.getString(R.string.homeserver_code_signin_failed_code, response.code))
            }
            val json = JsonParser().parse(body).asJsonObjectOrNull() ?: JsonObject()
            val id = json.string("id").ifBlank { json.string("pinId") }
            val code = json.string("code")
            require(id.isNotBlank() && code.isNotBlank()) { context.getString(R.string.homeserver_no_activation_code) }
            return PlexPinAuthSession(
                id = id,
                code = code,
                verificationUrl = plexActivationUrl(code),
                expiresIn = json.int("expiresIn") ?: json.int("expires_in") ?: 600,
                interval = (json.int("interval") ?: 5).coerceIn(2, 15),
                serverKind = HomeServerKind.PLEX
            )
        }
    }

    private fun startJellyfinQuickConnect(serverUrl: String): PlexPinAuthSession {
        val response = postJson(buildUrl(serverUrl, "/QuickConnect/Initiate"), JsonObject())
        val code = response.string("Code").ifBlank { response.string("code") }
        val secret = response.string("Secret").ifBlank { response.string("secret") }
        require(code.isNotBlank() && secret.isNotBlank()) {
            context.getString(R.string.homeserver_no_activation_code)
        }
        return PlexPinAuthSession(
            id = secret,
            secret = secret,
            code = code,
            verificationUrl = serverUrl.trimEnd('/'),
            expiresIn = 600,
            interval = 5,
            serverKind = HomeServerKind.JELLYFIN,
            serverUrl = serverUrl
        )
    }

    suspend fun pollPlexPinAuth(pinId: String): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val url = "https://plex.tv/api/v2/pins/$pinId".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("X-Plex-Client-Identifier", deviceId())
                ?.build()
                ?.toString()
                ?: error(context.getString(R.string.homeserver_invalid_code_url))
            val request = Request.Builder()
                .url(url)
                .get()
                .headers(plexPublicHeaders())
                .build()
            val token = okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(context.getString(R.string.homeserver_code_poll_failed, response.code))
                }
                val json = JsonParser().parse(body).asJsonObjectOrNull() ?: JsonObject()
                json.string("authToken")
                    .ifBlank { json.string("auth_token") }
                    .takeIf { it.isNotBlank() }
            }
            Result.success(token)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pollHomeServerCodeAuth(
        session: PlexPinAuthSession,
        preferredServerUrl: String = "",
        displayName: String = ""
    ): Result<HomeServerConnection?> = withContext(Dispatchers.IO) {
        try {
            val conn = when (session.serverKind) {
                HomeServerKind.PLEX -> {
                    val token = pollPlexPinAuth(session.id).getOrThrow()
                    if (token.isNullOrBlank()) {
                        null
                    } else {
                        connectPlexAccount(
                            accountToken = token,
                            preferredServerUrl = preferredServerUrl.ifBlank { session.serverUrl },
                            displayName = displayName
                        ).getOrThrow()
                    }
                }
                HomeServerKind.JELLYFIN -> pollJellyfinQuickConnect(session, displayName)
                else -> error(context.getString(R.string.homeserver_code_signin_failed))
            }
            Result.success(conn)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private suspend fun pollJellyfinQuickConnect(
        session: PlexPinAuthSession,
        displayName: String
    ): HomeServerConnection? {
        val serverUrl = session.serverUrl.ifBlank { return null }
        val secret = session.secret.ifBlank { session.id }
        val state = getJson(buildUrl(serverUrl, "/QuickConnect/Connect", mapOf("secret" to secret)))
        val authenticated = state.boolean("Authenticated") ?: state.boolean("authenticated") ?: false
        if (!authenticated) return null

        val auth = authenticateWithQuickConnect(serverUrl, secret)
        val publicInfo = fetchPublicInfo(serverUrl)
        val connectionShell = HomeServerConnection(
            enabled = true,
            connectionId = createConnectionId(serverUrl, HomeServerKind.JELLYFIN, auth.userId),
            serverUrl = serverUrl,
            displayName = displayName.trim(),
            serverName = publicInfo.serverName.ifBlank { auth.serverName }.ifBlank { "Jellyfin" },
            serverKind = HomeServerKind.JELLYFIN,
            serverId = auth.serverId.ifBlank { publicInfo.serverId },
            userId = auth.userId,
            userName = auth.userName,
            accessToken = auth.accessToken,
            accountToken = auth.accountToken,
            lastConnectedAt = System.currentTimeMillis()
        )
        val connection = withInitialLibraries(connectionShell)
        currentCoroutineContext().ensureActive()
        saveConnection(connection)
        return connection
    }

    private suspend fun withInitialLibraries(connection: HomeServerConnection): HomeServerConnection {
        val collections = try {
            fetchCollections(connection, setupRequest = true)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is HomeServerRequestException && error.statusCode == 401) throw error
            currentCoroutineContext().ensureActive()
            // Authentication succeeded. Keep its token so Library can retry discovery later.
            // Never carry another account's libraries into a new login on the same server.
            currentConnections().firstOrNull {
                it.userId == connection.userId && it.serverUrl == connection.serverUrl
            }?.collections.orEmpty()
        }
        return connection.copy(collections = collections)
    }

    suspend fun currentConnection(): HomeServerConnection? {
        return currentConnections().firstOrNull()
    }

    suspend fun currentConnections(): List<HomeServerConnection> {
        val personal = currentConnectionsForProfile(profileManager.getProfileId())
        val managed = if (com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED) {
            partnerDelivery?.get()?.activeDelivery()?.homeServers.orEmpty()
        } else emptyList()
        return personal.filterNot { PartnerCatalogs.isManaged(it.connectionId) } + managed
    }

    suspend fun hasUsableConnections(): Boolean = currentConnections().any { it.isUsable }

    /** Library navigation uses the saved connection snapshot, never server discovery. */
    fun getSavedCatalogCandidates(connections: List<HomeServerConnection>): List<HomeServerCatalogCandidate> =
        connections.asSequence()
            .filter { it.isUsable }
            .flatMap { connection ->
                connection.collections.asSequence()
                    .filter { it.enabled && it.id.isNotBlank() }
                    .map { connection.toCatalogCandidate(it) }
            }
            .distinctBy { it.sourceRef }
            .toList()

    /** Recover incomplete synced snapshots without delaying already saved libraries. */
    suspend fun refreshMissingLibraries() {
        withContext(Dispatchers.IO) {
            libraryRecoveryMutex.withLock {
                val profileId = profileManager.getProfileId()
                val missing = currentConnectionsForProfile(profileId)
                    .filter { it.isUsable && it.collections.isEmpty() }
                val permits = Semaphore(2)
                coroutineScope {
                    missing.map { connection -> async {
                        permits.withPermit {
                            val collections = try {
                                fetchCollections(connection)
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                emptyList()
                            }
                            if (collections.isEmpty()) return@withPermit
                            // Publish each healthy server without waiting for an offline one.
                            context.settingsDataStore.edit { prefs ->
                                val key = connectionKeyFor(profileId)
                                val current = parseConnections(prefs[key])
                                // Never restore a server deleted or edited during discovery.
                                val updated = current.map {
                                    if (it == connection) it.copy(collections = collections) else it
                                }
                                if (updated != current) {
                                    prefs[key] = gson.toJson(HomeServerProfileConfig(
                                        connections = updated.map { it.sanitized().encryptedForStorage() }
                                    ))
                                }
                            }
                        }
                    } }.awaitAll()
                }
            }
        }
    }

    suspend fun getCatalogCandidates(): List<HomeServerCatalogCandidate> = withContext(Dispatchers.IO) {
        currentConnections()
            .filter { it.isUsable }
            .flatMap { connection ->
                val libraryCandidates = getSavedCatalogCandidates(listOf(connection))
                val serverCollectionCandidates = try {
                    fetchServerCollectionCatalogs(connection)
                } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                libraryCandidates + serverCollectionCandidates
            }
            .distinctBy { it.sourceRef }
    }

    suspend fun loadCatalogItems(
        sourceRef: String?,
        offset: Int,
        limit: Int,
        sort: HomeServerLibrarySort = HomeServerLibrarySort.TITLE,
        mediaType: MediaType? = null,
        searchQuery: String = "",
        propagateErrors: Boolean = false
    ): HomeServerCatalogPage = withContext(Dispatchers.IO) {
        if (limit <= 0 || offset < 0) return@withContext HomeServerCatalogPage(emptyList(), hasMore = false)
        val parsed = parseCatalogSourceRef(sourceRef)
            ?: return@withContext HomeServerCatalogPage(emptyList(), hasMore = false)
        val (serverKey, collectionId, collectionType) = parsed
        val connection = currentConnections()
            .firstOrNull { it.isUsable && catalogServerKey(it) == serverKey }
            ?: return@withContext HomeServerCatalogPage(emptyList(), hasMore = false)
        val loader = {
            loadConnectionCatalogItems(connection, collectionId, collectionType, offset, limit, sort, mediaType, searchQuery)
        }
        if (propagateErrors) {
            loader()
        } else {
            try {
                loader()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                HomeServerCatalogPage(emptyList(), hasMore = false)
            }
        }
    }

    suspend fun resolveMovieSources(
        imdbId: String?,
        title: String,
        year: Int?,
        tmdbId: Int?,
        allowedProviderIds: Set<String>? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        val connections = currentConnections().filter {
            it.isUsable && (allowedProviderIds == null ||
                "homeserver:${it.connectionId.ifBlank { it.serverId }}" in allowedProviderIds)
        }
        if (connections.isEmpty()) return@withContext emptyList()
        val cacheKey = sourceCacheKey(
            type = "movie",
            connections = connections,
            title = title,
            year = year,
            imdbId = imdbId,
            tmdbId = tmdbId,
            tvdbId = null,
            season = null,
            episode = null
        )
        resolveSourcesCached(cacheKey) {
            coroutineScope {
                connections.map { connection ->
                    async {
                        try {
                            val items = findMovieMatches(connection, imdbId, title, year, tmdbId)
                            coroutineScope {
                                items.map { item -> async { buildStreamSources(connection, item) } }
                                    .awaitAll()
                                    .flatten()
                            }
                        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                    }
                }.awaitAll()
                    .flatten()
                    .distinctBy { "${it.addonId}|${it.source}|${it.url}" }
            }
        }
    }

    suspend fun resolveEpisodeSources(
        imdbId: String?,
        title: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        tvdbId: Int?,
        allowedProviderIds: Set<String>? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        val connections = currentConnections().filter {
            it.isUsable && (allowedProviderIds == null ||
                "homeserver:${it.connectionId.ifBlank { it.serverId }}" in allowedProviderIds)
        }
        if (connections.isEmpty()) return@withContext emptyList()
        val cacheKey = sourceCacheKey(
            type = "episode",
            connections = connections,
            title = title,
            year = null,
            imdbId = imdbId,
            tmdbId = tmdbId,
            tvdbId = tvdbId,
            season = season,
            episode = episode
        )
        resolveSourcesCached(cacheKey) {
            coroutineScope {
                val wanted = if (connections.any { it.serverKind == HomeServerKind.PLEX }) {
                    val patientUntil = System.currentTimeMillis() + TMDB_EPISODE_PATIENT_WAIT_MS
                    WantedLookup(
                        quick = async { wantedEpisode(tmdbId, season, episode, TMDB_EPISODE_WAIT_MS) },
                        patient = {
                            wantedEpisode(tmdbId, season, episode, (patientUntil - System.currentTimeMillis()).coerceAtLeast(1L))
                        }
                    )
                } else null
                connections.map { connection ->
                    async {
                        try {
                            val seriesMatches = findSeriesMatches(connection, imdbId, title, null, tmdbId, tvdbId)
                                .ifEmpty { findPlexSeriesByOtherTitle(connection, imdbId, title, tmdbId, tvdbId) }
                            val episodeItems = coroutineScope {
                                seriesMatches.map { series -> async {
                                    try {
                                        findEpisodes(connection, series.id, season, episode, wanted)
                                    } catch (e: Exception) {
                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                        emptyList()
                                    }
                                } }.awaitAll().flatten().distinctBy { it.id }
                            }
                                .ifEmpty {
                                    // Without the show on this server there is nothing worth a longer wait.
                                    val known = if (seriesMatches.isEmpty()) wanted?.quick?.await() else wanted?.best()
                                    if (known == WantedEpisode.NotOnTmdb) {
                                        findExtraEpisode(connection, connections, imdbId, title, season, episode, tmdbId, tvdbId)
                                    } else emptyList()
                                }
                                .ifEmpty {
                                    listOfNotNull(
                                        findEpisodeBySearch(
                                            connection,
                                            title,
                                            season,
                                            episode,
                                            imdbId,
                                            tmdbId,
                                            tvdbId
                                        )
                                    )
                                }
                            coroutineScope {
                                episodeItems.map { item -> async { buildStreamSources(connection, item) } }
                                    .awaitAll()
                                    .flatten()
                            }
                        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                    }
                }.awaitAll()
                    .flatten()
                    .distinctBy { "${it.addonId}|${it.source}|${it.url}" }
            }
        }
    }

    /**
     * Checks whether any connected home server currently has a movie or series matching the item.
     */
    suspend fun hasTitleMatch(
        mediaType: MediaType,
        imdbId: String?,
        title: String,
        year: Int?,
        tmdbId: Int?
    ): Boolean = withContext(Dispatchers.IO) {
        val connections = currentConnections().filter { it.isUsable }
        if (connections.isEmpty()) return@withContext false
        for (connection in connections) {
            val matched = try {
                when (mediaType) {
                    MediaType.MOVIE -> findMovieMatches(connection, imdbId, title, year, tmdbId).isNotEmpty()
                    MediaType.TV -> findSeriesMatches(connection, imdbId, title, year, tmdbId, tvdbId = null).isNotEmpty()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                false
            }
            if (matched) return@withContext true
        }
        false
    }

    private suspend fun saveConnection(connection: HomeServerConnection) {
        clearSourceCache()
        val existing = currentConnections()
        val key = connectionIdentity(connection)
        saveConnections(
            existing
                .filterNot {
                    connectionIdentity(it) == key ||
                        (connection.serverKind == it.serverKind &&
                            connection.serverId.isNotBlank() &&
                            connection.serverId == it.serverId)
                }
                .plus(connection)
        )
    }

    private suspend fun saveConnections(connections: List<HomeServerConnection>) {
        saveConnectionsForProfile(profileManager.getProfileId(), connections)
    }

    private suspend fun saveConnectionsForProfile(
        profileId: String,
        connections: List<HomeServerConnection>
    ) {
        clearSourceCache()
        context.settingsDataStore.edit { prefs ->
            prefs[connectionKeyFor(profileId)] = gson.toJson(
                HomeServerProfileConfig(connections = connections.filterNot { PartnerCatalogs.isManaged(it.connectionId) }
                    .map { it.sanitized().encryptedForStorage() })
            )
        }
    }

    suspend fun exportCloudConnectionsJsonForProfile(profileId: String): String {
        val connections = currentConnectionsForProfile(profileId)
        if (connections.isEmpty()) return ""
        return gson.toJson(HomeServerProfileConfig(connections = connections.map { it.sanitized() }))
    }

    suspend fun importCloudConnectionsJsonForProfile(profileId: String, json: String?) {
        clearSourceCache()
        if (json.isNullOrBlank()) {
            context.settingsDataStore.edit { prefs -> prefs.remove(connectionKeyFor(profileId)) }
            return
        }
        saveConnectionsForProfile(profileId, parseConnections(json))
    }

    private suspend fun currentConnectionsForProfile(profileId: String): List<HomeServerConnection> {
        val prefs = context.settingsDataStore.data.first()
        return parseConnections(prefs[connectionKeyFor(profileId)])
    }

    private fun connectionKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, CONNECTION_KEY_NAME)

    private fun parseConnection(json: String?): HomeServerConnection? {
        return parseConnections(json).firstOrNull()
    }

    private fun parseConnections(json: String?): List<HomeServerConnection> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val root = JsonParser().parse(json)
            val entries = when {
                root.isJsonObject && root.asJsonObject.has("connections") -> {
                    root.asJsonObject.array("connections")
                }
                root.isJsonArray -> root.asJsonArray.toList()
                root.isJsonObject -> listOf(root)
                else -> emptyList()
            }
            entries.mapNotNull { entry ->
                try {
                    val record = entry.asJsonObjectOrNull()?.deepCopy() ?: return@mapNotNull null
                    // Older web snapshots used type/url/token instead of the Android names.
                    mapOf("connectionId" to "id", "serverUrl" to "url", "accessToken" to "token",
                        "displayName" to "name", "userName" to "username").forEach { (key, legacyKey) ->
                        if (record.string(key).isBlank()) record.addProperty(key, record.string(legacyKey))
                    }
                    val kind = record.string("serverKind").ifBlank { record.string("type") }.uppercase(Locale.ROOT)
                    record.addProperty("serverKind", HomeServerKind.entries.firstOrNull { it.name == kind }?.name
                        ?: HomeServerKind.UNKNOWN.name)
                    val collections = com.google.gson.JsonArray()
                    record.array("collections").filter { it.isJsonObject }.forEach(collections::add)
                    record.add("collections", collections)
                    gson.fromJson(record, HomeServerConnection::class.java).sanitized().decryptedForUse()
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    null
                }
            }
                .filter { it.serverUrl.isNotBlank() || it.accessToken.isNotBlank() }
                .distinctBy { connectionIdentity(it) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            com.arflix.tv.util.AppLogger.recordException(e)
            emptyList()
        }
    }

    private fun HomeServerConnection.encryptedForStorage(): HomeServerConnection {
        return copy(
            accessToken = SecureStorage.encrypt(accessToken.orEmpty(), HOME_SERVER_SECRET_ALIAS),
            accountToken = SecureStorage.encrypt(accountToken.orEmpty(), HOME_SERVER_SECRET_ALIAS)
        )
    }

    private fun HomeServerConnection.decryptedForUse(): HomeServerConnection {
        return copy(
            accessToken = SecureStorage.decrypt(accessToken.orEmpty(), HOME_SERVER_SECRET_ALIAS).orEmpty(),
            accountToken = SecureStorage.decrypt(accountToken.orEmpty(), HOME_SERVER_SECRET_ALIAS).orEmpty()
        )
    }

    private fun HomeServerConnection.sanitized(): HomeServerConnection {
        return HomeServerConnection(
            enabled = enabled,
            connectionId = connectionId.orEmpty().ifBlank {
                createConnectionId(serverUrl.orEmpty(), serverKind, userId.orEmpty().ifBlank { userName.orEmpty() })
            },
            serverUrl = normalizeServerUrl(serverUrl.orEmpty()),
            displayName = displayName.orEmpty(),
            serverName = serverName.orEmpty(),
            serverKind = serverKind,
            serverId = serverId.orEmpty(),
            userId = userId.orEmpty(),
            userName = userName.orEmpty(),
            accessToken = accessToken.orEmpty(),
            accountToken = accountToken.orEmpty(),
            collections = collections.orEmpty().map {
                HomeServerCollection(
                    id = it.id.orEmpty(),
                    name = it.name.orEmpty(),
                    type = it.type.orEmpty(),
                    enabled = it.enabled
                )
            },
            lastConnectedAt = lastConnectedAt
        )
    }

    private fun createConnectionId(serverUrl: String, kind: HomeServerKind, userIdentity: String): String {
        return "${kind.name}:${serverUrl.trimEnd('/').lowercase(Locale.US)}:${userIdentity.lowercase(Locale.US)}"
            .replace(HomeServerRegexes.CONNECTION_ID_SANITIZER_REGEX, "_")
    }

    private fun connectionIdentity(connection: HomeServerConnection): String {
        return connection.connectionId.ifBlank {
            createConnectionId(
                connection.serverUrl,
                connection.serverKind,
                connection.userId.ifBlank { connection.userName }
            )
        }
    }

    private fun sourceCacheKey(
        type: String,
        connections: List<HomeServerConnection>,
        title: String,
        year: Int?,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int?,
        season: Int?,
        episode: Int?
    ): String {
        val connectionSignature = connections.joinToString("|") { connection ->
            val enabledCollections = connection.collections
                .filter { it.enabled }
                .joinToString(",") { it.id }
            "${connectionIdentity(connection)}:${connection.lastConnectedAt}:$enabledCollections"
        }
        return listOf(
            type,
            connectionSignature,
            HomeServerSourceCacheKey.contentIdentity(title, year, imdbId, tmdbId, tvdbId),
            season?.toString().orEmpty(),
            episode?.toString().orEmpty()
        ).joinToString("|")
    }

    private fun getCachedSourcesLocked(key: String): List<StreamSource>? {
        val cached = sourceCache[key] ?: return null
        val ttl = if (cached.sources.isEmpty()) EMPTY_SOURCE_CACHE_TTL_MS else SOURCE_CACHE_TTL_MS
        val isFresh = System.currentTimeMillis() - cached.createdAtMs < ttl
        if (isFresh) {
            return cached.sources
        } else {
            sourceCache.remove(key)
            return null
        }
    }

    private suspend fun resolveSourcesCached(
        key: String,
        loader: suspend () -> List<StreamSource>
    ): List<StreamSource> {
        val request = synchronized(sourceCacheLock) {
            getCachedSourcesLocked(key)?.let { return it }
            sourceRequests[key] ?: sourceRequestScope.async {
                loader().also { putCachedSources(key, it) }
            }.also { created ->
                sourceRequests[key] = created
                created.invokeOnCompletion {
                    synchronized(sourceCacheLock) {
                        if (sourceRequests[key] === created) sourceRequests.remove(key)
                    }
                }
            }
        }
        return request.await()
    }

    private fun putCachedSources(key: String, sources: List<StreamSource>) {
        synchronized(sourceCacheLock) {
            sourceCache[key] = CachedHomeServerSources(sources, System.currentTimeMillis())
        }
    }

    private fun clearSourceCache() {
        val requests = synchronized(sourceCacheLock) {
            sourceCache.clear()
            extraEpisodesCache.clear()
            sourceRequests.values.toList().also { sourceRequests.clear() }
        }
        requests.forEach { it.cancel() }
    }

    private fun normalizeServerUrl(rawUrl: String): String = normalizeHomeServerUrl(rawUrl)

    private fun detectServerKind(productName: String, serverName: String): HomeServerKind {
        val text = "$productName $serverName".lowercase(Locale.US)
        return when {
            "plex" in text -> HomeServerKind.PLEX
            "emby" in text -> HomeServerKind.EMBY
            "jellyfin" in text || productName.equals("Silo", ignoreCase = true) || productName.equals("Silo Server", ignoreCase = true) -> HomeServerKind.JELLYFIN
            else -> HomeServerKind.UNKNOWN
        }
    }

    private fun deviceId(): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: "arvio-android"
    }

    private fun authHeader(token: String? = null): String {
        val base = "MediaBrowser Client=\"ARVIO\", Device=\"Android\", DeviceId=\"${deviceId()}\", Version=\"${BuildConfig.VERSION_NAME}\""
        return if (token.isNullOrBlank()) base else "$base, Token=\"$token\""
    }

    private fun plexPublicHeaders(): Headers = Headers.Builder()
        .add("Accept", "application/json")
        .add("User-Agent", "ARVIO/${BuildConfig.VERSION_NAME}")
        .add("X-Plex-Client-Identifier", deviceId())
        .add("X-Plex-Product", "ARVIO")
        .add("X-Plex-Version", BuildConfig.VERSION_NAME)
        .add("X-Plex-Device", "Android")
        .add("X-Plex-Platform", "Android")
        .build()

    private fun plexHeaders(token: String? = null): Map<String, String> = buildMap {
        put("Accept", "application/json")
        put("User-Agent", "ARVIO/${BuildConfig.VERSION_NAME}")
        put("X-Plex-Client-Identifier", deviceId())
        put("X-Plex-Product", "ARVIO")
        put("X-Plex-Version", BuildConfig.VERSION_NAME)
        put("X-Plex-Device", "Android")
        put("X-Plex-Platform", "Android")
        token?.takeIf { it.isNotBlank() }?.let { put("X-Plex-Token", it) }
    }

    private fun plexActivationUrl(code: String): String {
        val contextProductKey = "context[device][product]"
        return "https://app.plex.tv/auth".toHttpUrlOrNull()
            ?.newBuilder()
            ?.fragment(
                "!?" + listOf(
                    "clientID=${deviceId()}",
                    "code=$code",
                    "$contextProductKey=ARVIO"
                ).joinToString("&")
            )
            ?.build()
            ?.toString()
            ?: "https://app.plex.tv/auth"
    }

    private fun requestBuilder(url: String, connection: HomeServerConnection? = null): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "ARVIO/${BuildConfig.VERSION_NAME}")
        if (connection?.serverKind == HomeServerKind.PLEX) {
            plexHeaders(connection.accessToken).forEach { (key, value) -> builder.header(key, value) }
        } else {
            builder.header("Authorization", authHeader(connection?.accessToken))
            builder.header("X-Emby-Authorization", authHeader(connection?.accessToken))
            if (connection != null) {
                builder.header("X-Emby-Token", connection.accessToken)
            }
        }
        return builder
    }

    private fun playbackHeaders(connection: HomeServerConnection): Map<String, String> {
        if (connection.serverKind == HomeServerKind.PLEX) return plexHeaders(connection.accessToken)
        return mapOf(
            "User-Agent" to "ARVIO/${BuildConfig.VERSION_NAME}",
            "Authorization" to authHeader(connection.accessToken),
            "X-Emby-Authorization" to authHeader(connection.accessToken),
            "X-Emby-Token" to connection.accessToken
        )
    }

    private fun buildUrl(
        baseUrl: String,
        path: String,
        query: Map<String, String?> = emptyMap()
    ): String {
        val base = baseUrl.toHttpUrlOrNull() ?: error(context.getString(R.string.homeserver_invalid_url))
        val builder = base.newBuilder()
        path.trim('/').split('/').filter { it.isNotBlank() }.forEach { builder.addPathSegment(it) }
        query.forEach { (key, value) ->
            if (!value.isNullOrBlank()) builder.addQueryParameter(key, value)
        }
        return builder.build().toString()
    }

    private fun absoluteUrl(baseUrl: String, pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://", true) || pathOrUrl.startsWith("https://", true)) return pathOrUrl
        val base = baseUrl.toHttpUrlOrNull() ?: return pathOrUrl
        val builder = base.newBuilder()
        pathOrUrl.substringBefore('?').trim('/').split('/').filter { it.isNotBlank() }.forEach {
            builder.addPathSegment(it)
        }
        val query = pathOrUrl.substringAfter('?', missingDelimiterValue = "")
        if (query.isNotBlank()) {
            query.split('&').forEach { part ->
                val key = part.substringBefore('=')
                val value = part.substringAfter('=', missingDelimiterValue = "")
                if (key.isNotBlank()) builder.addEncodedQueryParameter(key, value)
            }
        }
        return builder.build().toString()
    }

    private fun Request.Builder.headersWith(headers: Headers): Request.Builder = apply {
        for (index in 0 until headers.size) {
            header(headers.name(index), headers.value(index))
        }
    }

    private fun newHomeServerCall(request: Request, setupRequest: Boolean): Call =
        okHttpClient.newCall(request).also { call ->
            if (setupRequest) {
                val timeout = call.timeout()
                // Probe quickly, but allow server-side password hashing the normal 30s budget.
                val setupTimeout = TimeUnit.SECONDS.toNanos(if (request.method == "POST") 30 else 12)
                timeout.timeout(timeout.timeoutNanos().takeIf { it in 1..setupTimeout } ?: setupTimeout, TimeUnit.NANOSECONDS)
            }
        }

    private fun getJson(url: String, connection: HomeServerConnection? = null, setupRequest: Boolean = false): JsonObject {
        val request = requestBuilder(url, connection).get().build()
        newHomeServerCall(request, setupRequest).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw HomeServerRequestException(response.code, context.getString(R.string.homeserver_request_failed, response.code))
            }
            return JsonParser().parse(body).asJsonObjectOrNull() ?: JsonObject()
        }
    }

    private fun getText(url: String, connection: HomeServerConnection? = null, setupRequest: Boolean = false): String {
        val request = requestBuilder(url, connection).get().build()
        newHomeServerCall(request, setupRequest).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error(context.getString(R.string.homeserver_request_failed, response.code))
            }
            return body
        }
    }

    private fun postJson(url: String, bodyJson: JsonObject, connection: HomeServerConnection? = null, setupRequest: Boolean = false): JsonObject {
        val request = requestBuilder(url, connection)
            .post(gson.toJson(bodyJson).toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .build()
        newHomeServerCall(request, setupRequest).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (request.url.encodedPath.endsWith("/Users/AuthenticateByName")) {
                val message = when (HomeServerLoginFailure.detect(response.code, body)) {
                    HomeServerLoginFailure.PROFILE -> R.string.homeserver_silo_profile
                    HomeServerLoginFailure.PIN -> R.string.homeserver_silo_pin
                    HomeServerLoginFailure.ENDPOINT -> R.string.homeserver_compat_endpoint
                    null -> null
                }
                if (message != null) error(context.getString(message))
            }
            if (!response.isSuccessful) {
                throw HomeServerRequestException(response.code, context.getString(R.string.homeserver_signin_failed_code, response.code))
            }
            return JsonParser().parse(body).asJsonObjectOrNull() ?: JsonObject()
        }
    }

    private fun fetchPublicInfo(serverUrl: String): ServerInfo {
        val info = try {
            getJson(buildUrl(serverUrl, "/System/Info/Public"), setupRequest = true)
        } catch (e: Exception) {
            // A transport failure cannot be fixed by probing two more paths on the same host.
            if (e is CancellationException || e is IOException) throw e
            if (e is HomeServerRequestException && (e.statusCode == 429 || e.statusCode >= 500)) throw e
            null
        }
        if (info != null && info.entrySet().isNotEmpty()) {
            return ServerInfo(
                serverName = info.string("ServerName"),
                serverId = info.string("Id"),
                productName = info.string("ProductName"),
                serverKind = detectServerKind(info.string("ProductName"), info.string("ServerName"))
            )
        }

        val plexIdentity = try {
            getText(buildUrl(serverUrl, "/identity"), setupRequest = true)
        } catch (e: Exception) {
            if (e is CancellationException || e is IOException) throw e
            null
        }
        val (plexName, plexId) = parsePlexIdentity(plexIdentity.orEmpty())
        return ServerInfo(
            serverName = plexName,
            serverId = plexId,
            productName = if (plexId.isNotBlank() || plexIdentity?.contains("MediaContainer") == true) "Media Server" else "",
            serverKind = if (plexId.isNotBlank() || plexIdentity?.contains("MediaContainer") == true) HomeServerKind.PLEX else HomeServerKind.UNKNOWN
        )
    }

    private fun fetchSystemInfo(connection: HomeServerConnection): ServerInfo {
        if (connection.serverKind == HomeServerKind.PLEX) {
            val identity = getText(buildUrl(connection.serverUrl, "/identity"), connection)
            val (identityName, identityId) = parsePlexIdentity(identity)
            return ServerInfo(
                serverName = identityName.ifBlank { connection.serverName },
                serverId = identityId.ifBlank { connection.serverId },
                productName = "Media Server",
                serverKind = HomeServerKind.PLEX
            )
        }
        val info = getJson(buildUrl(connection.serverUrl, "/System/Info"), connection)
        return ServerInfo(
            serverName = info.string("ServerName"),
            serverId = info.string("Id"),
            productName = info.string("ProductName"),
            serverKind = detectServerKind(info.string("ProductName"), info.string("ServerName"))
        )
    }

    private fun authenticate(serverUrl: String, username: String, password: String): AuthResponse {
        val body = JsonObject().apply {
            addProperty("Username", username)
            addProperty("Pw", password)
            addProperty("Password", password)
        }
        val response = postJson(buildUrl(serverUrl, "/Users/AuthenticateByName"), body, setupRequest = true)
        val user = response.obj("User")
        return AuthResponse(
            accessToken = response.string("AccessToken"),
            serverId = response.string("ServerId"),
            serverName = user?.string("ServerName").orEmpty(),
            userId = user?.string("Id").orEmpty(),
            userName = user?.string("Name").orEmpty()
        ).also {
            require(it.accessToken.isNotBlank() && it.userId.isNotBlank()) {
                context.getString(R.string.homeserver_no_playable_account)
            }
        }
    }

    private fun authenticateWithQuickConnect(serverUrl: String, secret: String): AuthResponse {
        val body = JsonObject().apply {
            addProperty("Secret", secret)
        }
        val response = postJson(buildUrl(serverUrl, "/Users/AuthenticateWithQuickConnect"), body)
        val user = response.obj("User")
        return AuthResponse(
            accessToken = response.string("AccessToken"),
            serverId = response.string("ServerId"),
            serverName = user?.string("ServerName").orEmpty(),
            userId = user?.string("Id").orEmpty(),
            userName = user?.string("Name").orEmpty()
        ).also {
            require(it.accessToken.isNotBlank() && it.userId.isNotBlank()) {
                context.getString(R.string.homeserver_no_playable_account)
            }
        }
    }

    private fun validatePlexAccount(token: String): String {
        val request = Request.Builder()
            .url("https://plex.tv/api/v2/user")
            .header("Accept", "application/json")
            .header("X-Plex-Token", token)
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use ""
                val body = response.body?.string().orEmpty()
                val json = JsonParser().parse(body).asJsonObjectOrNull() ?: return@use ""
                json.string("friendlyName").ifBlank { json.string("username") }.ifBlank { json.string("title") }
            }
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; "" }
    }

    private fun buildPlexConnection(
        accountToken: String,
        preferredServerUrl: String,
        preferredUsername: String,
        preferredInfo: ServerInfo?,
        displayName: String = ""
    ): HomeServerConnection {
        val trimmedAccountToken = accountToken.trim()
        val trimmedDisplayName = displayName.trim()
        require(trimmedAccountToken.isNotBlank()) { context.getString(R.string.homeserver_missing_token) }

        val normalizedPreferredUrl = normalizeServerUrl(preferredServerUrl)
        val preferredIdentity = preferredInfo?.takeIf { it.serverId.isNotBlank() }
            ?: normalizedPreferredUrl.takeIf { it.isNotBlank() }?.let { url ->
                try {
                    fetchSystemInfo(
                        HomeServerConnection(
                            serverUrl = url,
                            serverKind = HomeServerKind.PLEX,
                            accessToken = trimmedAccountToken,
                            accountToken = trimmedAccountToken,
                            userId = "plex",
                            userName = preferredUsername.ifBlank { "Account" }
                        )
                    )
                } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }
            }
        val accountName = validatePlexAccount(trimmedAccountToken)
            .ifBlank { preferredUsername.ifBlank { "Account" } }
        val resources = fetchPlexResources(trimmedAccountToken)
        val targetDevice = selectPlexResourceDevice(
            resources = resources,
            preferredServerId = preferredIdentity?.serverId.orEmpty(),
            preferredServerUrl = normalizedPreferredUrl
        )
        val targetServerId = targetDevice?.clientIdentifier
            ?.ifBlank { preferredIdentity?.serverId.orEmpty() }
            ?: preferredIdentity?.serverId.orEmpty()
        val serverToken = targetDevice?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?: resolvePlexServerToken(trimmedAccountToken, targetServerId)
                .takeIf { it.isNotBlank() }
            ?: trimmedAccountToken
        val candidateUrls = plexCandidateServerUrls(normalizedPreferredUrl, targetDevice)
        require(candidateUrls.isNotEmpty()) { context.getString(R.string.homeserver_no_reachable_url) }

        var lastError: Throwable? = null
        candidateUrls.forEach { candidateUrl ->
            val candidate = HomeServerConnection(
                enabled = true,
                connectionId = "",
                serverUrl = candidateUrl,
                displayName = trimmedDisplayName,
                serverName = targetDevice?.name.orEmpty().ifBlank { preferredIdentity?.serverName.orEmpty() },
                serverKind = HomeServerKind.PLEX,
                serverId = targetServerId,
                userId = "plex",
                userName = accountName,
                accessToken = serverToken,
                accountToken = trimmedAccountToken,
                lastConnectedAt = System.currentTimeMillis()
            )
            val info = try { Result.success(fetchSystemInfo(candidate)) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; Result.failure(e) }
                .getOrElse { error ->
                    lastError = error
                    null
                }
                ?: return@forEach
            val expectedServerId = targetServerId.ifBlank { preferredIdentity?.serverId.orEmpty() }
            if (expectedServerId.isNotBlank() && info.serverId.isNotBlank() && expectedServerId != info.serverId) {
                lastError = IllegalStateException(context.getString(R.string.homeserver_identity_mismatch))
                return@forEach
            }
            val shell = candidate.copy(
                connectionId = createConnectionId(
                    candidateUrl,
                    HomeServerKind.PLEX,
                    info.serverId.ifBlank { accountName }
                ),
                serverName = info.serverName.ifBlank { candidate.serverName.ifBlank { "Home Server" } },
                displayName = candidate.displayName,
                serverId = info.serverId.ifBlank { candidate.serverId },
                lastConnectedAt = System.currentTimeMillis()
            )
            val collections = try { Result.success(fetchCollections(shell)) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; Result.failure(e) }
                .getOrElse { error ->
                    lastError = error
                    emptyList()
                }
            if (collections.isNotEmpty()) {
                return shell.copy(collections = collections)
            }
        }

        val message = lastError?.message?.takeIf { it.isNotBlank() }
        error(message ?: context.getString(R.string.homeserver_no_libraries))
    }

    private fun fetchPlexResources(accountToken: String): List<PlexResourceDevice> {
        val url = "https://plex.tv/api/resources".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("includeHttps", "1")
            ?.addQueryParameter("includeRelay", "1")
            ?.addQueryParameter("X-Plex-Token", accountToken)
            ?.build()
            ?.toString()
            ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .headersWith(plexPublicHeaders())
            .header("Accept", "application/xml")
            .header("X-Plex-Token", accountToken)
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                parsePlexResourcesXml(response.body?.string().orEmpty())
            }
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
    }

    private fun parsePlexResourcesXml(xml: String): List<PlexResourceDevice> {
        return HomeServerRegexes.PLEX_DEVICE_REGEX.findAll(xml)
            .map { match ->
                val attrs = match.groupValues.getOrNull(1).orEmpty()
                    .ifBlank { match.groupValues.getOrNull(3).orEmpty() }
                val body = match.groupValues.getOrNull(2).orEmpty()
                PlexResourceDevice(
                    name = attrs.xmlAttribute("name"),
                    product = attrs.xmlAttribute("product"),
                    provides = attrs.xmlAttribute("provides"),
                    clientIdentifier = attrs.xmlAttribute("clientIdentifier"),
                    accessToken = attrs.xmlAttribute("accessToken"),
                    owned = attrs.xmlBooleanAttribute("owned"),
                    connections = HomeServerRegexes.PLEX_CONNECTION_REGEX.findAll(body)
                        .map { connection ->
                            val connectionAttrs = connection.groupValues.getOrNull(1).orEmpty()
                            PlexResourceConnection(
                                uri = normalizeServerUrl(connectionAttrs.xmlAttribute("uri")),
                                local = connectionAttrs.xmlBooleanAttribute("local"),
                                relay = connectionAttrs.xmlBooleanAttribute("relay")
                            )
                        }
                        .filter { it.uri.isNotBlank() }
                        .distinctBy { it.uri.lowercase(Locale.US) }
                        .toList()
                )
            }
            .filter { it.isServer && it.clientIdentifier.isNotBlank() }
            .toList()
    }

    private fun selectPlexResourceDevice(
        resources: List<PlexResourceDevice>,
        preferredServerId: String,
        preferredServerUrl: String
    ): PlexResourceDevice? {
        if (resources.isEmpty()) return null
        preferredServerId.takeIf { it.isNotBlank() }?.let { id ->
            resources.firstOrNull { it.clientIdentifier == id }?.let { return it }
        }
        preferredServerUrl.takeIf { it.isNotBlank() }?.let { url ->
            resources.firstOrNull { device ->
                device.connections.any { sameServerEndpoint(it.uri, url) }
            }?.let { return it }
        }
        resources.singleOrNull { it.accessToken.isNotBlank() }?.let { return it }
        return resources
            .filter { it.accessToken.isNotBlank() }
            .sortedWith(
                compareByDescending<PlexResourceDevice> { it.owned }
                    .thenByDescending { it.connections.isNotEmpty() }
            )
            .firstOrNull()
    }

    private fun plexCandidateServerUrls(
        preferredServerUrl: String,
        device: PlexResourceDevice?
    ): List<String> {
        return buildList {
            preferredServerUrl.takeIf { it.isNotBlank() }?.let { add(it) }
            device?.connections
                ?.sortedWith(
                    compareByDescending<PlexResourceConnection> { it.local && !it.relay }
                        .thenBy { it.relay }
                        .thenByDescending { it.uri.startsWith("https://", ignoreCase = true) }
                )
                ?.forEach { connection -> add(connection.uri) }
        }
            .map { normalizeServerUrl(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
    }

    private fun sameServerEndpoint(left: String, right: String): Boolean {
        val leftUrl = left.toHttpUrlOrNull() ?: return false
        val rightUrl = right.toHttpUrlOrNull() ?: return false
        return leftUrl.host.equals(rightUrl.host, ignoreCase = true) && leftUrl.port == rightUrl.port
    }

    private fun resolvePlexServerToken(accountToken: String, serverId: String): String {
        if (serverId.isBlank()) return ""
        return fetchPlexResources(accountToken)
            .firstOrNull { it.clientIdentifier == serverId }
            ?.accessToken
            .orEmpty()
    }

    private fun refreshConnection(connection: HomeServerConnection): HomeServerConnection {
        require(connection.isUsable) { context.getString(R.string.homeserver_disabled_incomplete) }
        if (connection.serverKind == HomeServerKind.PLEX) {
            val accountToken = connection.accountToken.ifBlank { connection.accessToken }
            val refreshed = buildPlexConnection(
                accountToken = accountToken,
                preferredServerUrl = connection.serverUrl,
                preferredUsername = connection.userName,
                preferredInfo = ServerInfo(
                    serverName = connection.serverName,
                    serverId = connection.serverId,
                    productName = "Media Server",
                    serverKind = HomeServerKind.PLEX
                ),
                displayName = connection.displayName
            )
            return refreshed.copy(
                enabled = connection.enabled,
                connectionId = connection.connectionId.ifBlank { refreshed.connectionId },
                displayName = connection.displayName.ifBlank { refreshed.displayName },
                collections = mergeCollectionStates(refreshed.collections, connection.collections)
            )
        }
        val info = fetchSystemInfo(connection)
        val kind = info.serverKind.takeUnless { it == HomeServerKind.UNKNOWN }
            ?: detectServerKind(info.productName, info.serverName).takeUnless { it == HomeServerKind.UNKNOWN }
            ?: connection.serverKind
        val shell = connection.copy(
            serverName = info.serverName.ifBlank { connection.serverName },
            serverKind = kind,
            serverId = info.serverId.ifBlank { connection.serverId },
            lastConnectedAt = System.currentTimeMillis()
        )
        return shell.copy(collections = fetchCollections(shell).ifEmpty { connection.collections })
    }

    private fun mergeCollectionStates(
        refreshed: List<HomeServerCollection>,
        previous: List<HomeServerCollection>
    ): List<HomeServerCollection> {
        val previousById = previous.associateBy { it.id }
        return refreshed.map { collection ->
            collection.copy(enabled = previousById[collection.id]?.enabled ?: collection.enabled)
        }
    }

    private fun fetchCollections(connection: HomeServerConnection, setupRequest: Boolean = false): List<HomeServerCollection> {
        if (connection.serverKind == HomeServerKind.PLEX) {
            val response = getJson(buildUrl(connection.serverUrl, "/library/sections"), connection)
            return response.array("MediaContainer", "Directory")
                .mapNotNull { it.asJsonObjectOrNull() }
                .mapNotNull { directory ->
                    val id = directory.string("key")
                    if (id.isBlank()) return@mapNotNull null
                    HomeServerCollection(
                        id = id,
                        name = directory.string("title").ifBlank { directory.string("name") }.ifBlank { context.getString(R.string.library_named, id) },
                        type = directory.string("type"),
                        enabled = true
                    )
                }
        }

        val response = getJson(buildUrl(connection.serverUrl, "/Users/${connection.userId}/Views"), connection, setupRequest)
        return response.itemsArray()
            .mapNotNull { it.asJsonObjectOrNull() }
            .mapNotNull { item ->
                val id = item.string("Id")
                if (id.isBlank()) return@mapNotNull null
                HomeServerCollection(
                    id = id,
                    name = item.string("Name").ifBlank { context.getString(R.string.library_default) },
                    type = item.string("CollectionType"),
                    enabled = true
                )
            }
    }

    private fun HomeServerConnection.toCatalogCandidate(collection: HomeServerCollection): HomeServerCatalogCandidate {
        val connectionLabel = displayLabel()
        val collectionLabel = collection.name.ifBlank { context.getString(R.string.library_default) }
        val title = if (collectionLabel.contains(connectionLabel, ignoreCase = true)) {
            collectionLabel
        } else {
            "$connectionLabel - $collectionLabel"
        }
        return HomeServerCatalogCandidate(
            title = title,
            sourceRef = buildCatalogSourceRef(this, collection),
            serverName = connectionLabel,
            collectionName = collection.name,
            collectionType = collection.type,
            serverKind = serverKind,
            connectionId = connectionId
        )
    }

    private fun fetchServerCollectionCatalogs(connection: HomeServerConnection): List<HomeServerCatalogCandidate> {
        return when (connection.serverKind) {
            HomeServerKind.PLEX -> fetchPlexCollectionCatalogs(connection)
            HomeServerKind.JELLYFIN,
            HomeServerKind.EMBY -> fetchJellyfinCollectionCatalogs(connection)
            HomeServerKind.UNKNOWN -> emptyList()
        }
    }

    private fun fetchPlexCollectionCatalogs(connection: HomeServerConnection): List<HomeServerCatalogCandidate> {
        return connection.collections
            .filter { it.enabled && it.id.isNotBlank() }
            .flatMap { library ->
                try {
                    getJson(
                        buildUrl(
                            connection.serverUrl,
                            "/library/sections/${library.id}/collections",
                            mapOf(
                                "includeGuids" to "1",
                                "X-Plex-Container-Start" to "0",
                                "X-Plex-Container-Size" to "100"
                            )
                        ),
                        connection
                    ).metadataItems(connection.serverKind)
                        .mapNotNull { item ->
                            val collectionId = item.id.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            val collection = HomeServerCollection(
                                id = "collection:${library.id}:$collectionId",
                                name = item.name,
                                type = "collection",
                                enabled = true
                            )
                            connection.toCatalogCandidate(collection)
                        }
                } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
            }
    }

    private fun fetchJellyfinCollectionCatalogs(connection: HomeServerConnection): List<HomeServerCatalogCandidate> {
        val response = getJson(
            buildUrl(
                connection.serverUrl,
                "/Users/${connection.userId}/Items",
                mapOf(
                    "Recursive" to "true",
                    "IncludeItemTypes" to "BoxSet",
                    "Fields" to itemFields(),
                    "StartIndex" to "0",
                    "Limit" to "100"
                )
            ),
            connection
        )
        return response.items()
            .mapNotNull { item ->
                val id = item.id.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val collection = HomeServerCollection(
                    id = "collection:$id",
                    name = item.name,
                    type = "collection",
                    enabled = true
                )
                connection.toCatalogCandidate(collection)
            }
    }

    private fun loadConnectionCatalogItems(
        connection: HomeServerConnection,
        collectionId: String,
        collectionType: String,
        offset: Int,
        limit: Int,
        sort: HomeServerLibrarySort,
        mediaType: MediaType?,
        searchQuery: String
    ): HomeServerCatalogPage {
        return if (connection.serverKind == HomeServerKind.PLEX) {
            loadPlexCatalogItems(connection, collectionId, collectionType, offset, limit, sort, mediaType, searchQuery)
        } else {
            loadJellyfinCatalogItems(connection, collectionId, collectionType, offset, limit, sort, mediaType, searchQuery)
        }
    }

    private fun loadPlexCatalogItems(
        connection: HomeServerConnection,
        collectionId: String,
        collectionType: String,
        offset: Int,
        limit: Int,
        sort: HomeServerLibrarySort,
        mediaType: MediaType?,
        searchQuery: String
    ): HomeServerCatalogPage {
        val collectionParts = collectionId.split(":")
        val path = if (collectionParts.firstOrNull() == "collection" && collectionParts.size >= 3) {
            "/library/metadata/${collectionParts[2]}/children"
        } else {
            "/library/sections/$collectionId/all"
        }
        val plexType = when (homeServerCatalogMediaType(collectionType, mediaType)) {
            MediaType.MOVIE -> "1"
            MediaType.TV -> "2"
            null -> null
        }
        val response = getJson(
            buildUrl(
                connection.serverUrl,
                path,
                mapOf(
                    "type" to plexType,
                    "includeGuids" to "1",
                    "sort" to sort.plexSort,
                    "title" to searchQuery.trim().takeIf { it.isNotBlank() },
                    "X-Plex-Container-Start" to offset.toString(),
                    "X-Plex-Container-Size" to limit.toString()
                )
            ),
            connection
        )
        val container = response.obj("MediaContainer")
        val total = container?.int("totalSize")
        val rawItems = response.metadataItems(connection.serverKind)
        val items = rawItems
            .mapNotNull { it.toCatalogItem(connection, buildCatalogSourceRef(connection, HomeServerCollection(collectionId, type = collectionType))) }
        return HomeServerCatalogPage(
            items = items,
            hasMore = rawItems.isNotEmpty() && (total?.let { offset + rawItems.size < it } ?: (rawItems.size >= limit)),
            nextOffset = offset + rawItems.size,
            totalCount = total?.takeIf { it >= 0 }
        )
    }

    private fun loadJellyfinCatalogItems(
        connection: HomeServerConnection,
        collectionId: String,
        collectionType: String,
        offset: Int,
        limit: Int,
        sort: HomeServerLibrarySort,
        mediaType: MediaType?,
        searchQuery: String
    ): HomeServerCatalogPage {
        val parentId = collectionId.removePrefix("collection:").trim()
        val response = getJson(
            buildUrl(
                connection.serverUrl,
                "/Users/${connection.userId}/Items",
                mapOf(
                    "ParentId" to parentId,
                    "Recursive" to "true",
                    "IncludeItemTypes" to when (homeServerCatalogMediaType(collectionType, mediaType)) {
                        MediaType.MOVIE -> "Movie"
                        MediaType.TV -> "Series"
                        null -> "Movie,Series"
                    },
                    "Fields" to catalogItemFields(),
                    "SortBy" to sort.jellyfinSort,
                    "SortOrder" to if (sort.ascending) "Ascending" else "Descending",
                    "SearchTerm" to searchQuery.trim().takeIf { it.isNotBlank() },
                    "StartIndex" to offset.toString(),
                    "Limit" to limit.toString()
                )
            ),
            connection
        )
        val total = response.int("TotalRecordCount")
        val rawItems = response.items()
        val items = rawItems.mapNotNull {
            it.toCatalogItem(connection, buildCatalogSourceRef(connection, HomeServerCollection(collectionId, type = "mixed")))
        }
        return HomeServerCatalogPage(
            items = items,
            hasMore = rawItems.isNotEmpty() && (total?.let { offset + rawItems.size < it } ?: (rawItems.size >= limit)),
            nextOffset = offset + rawItems.size,
            totalCount = total?.takeIf { it >= 0 }
        )
    }

    private suspend fun findMovieMatches(
        connection: HomeServerConnection,
        imdbId: String?,
        title: String,
        year: Int?,
        tmdbId: Int?
    ): List<HomeServerItem> {
        val candidates = linkedMapOf<String, HomeServerItem>()
        coroutineScope {
            val plexTitleResults = async {
                if (connection.serverKind == HomeServerKind.PLEX && title.isNotBlank()) {
                    queryItems(connection, "Movie", mapOf("SearchTerm" to title, "Limit" to "25"))
                } else emptyList()
            }
            providerQueries(imdbId, tmdbId, null)
                .distinctBy { if (connection.serverKind == HomeServerKind.PLEX) it.lowercase(Locale.US) else it }
                .map { providerId ->
                async {
                    try {
                        queryItems(
                            connection,
                            itemTypes = "Movie",
                            query = mapOf("AnyProviderIdEquals" to providerId, "Limit" to "10")
                        )
                    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                }
            }.awaitAll().flatten().forEach { candidates[it.id] = it }
            plexTitleResults.await().forEach { candidates.putIfAbsent(it.id, it) }
        }
        val bestById = bestCandidate(candidates.values, title, year, imdbId, tmdbId, null)
        val bestByIdScore = bestById?.let {
            HomeServerMatcher.score(title, year, imdbId, tmdbId, null, it.info())
        } ?: 0

        if (title.isNotBlank() && connection.serverKind != HomeServerKind.PLEX && bestByIdScore < 900) {
            queryItems(
                connection,
                itemTypes = "Movie",
                query = mapOf("SearchTerm" to title, "Limit" to "25")
            ).forEach { candidates[it.id] = it }
        }
        return matchingCandidates(candidates.values, title, year, imdbId, tmdbId)
    }

    private fun matchingCandidates(
        candidates: Collection<HomeServerItem>,
        title: String,
        year: Int?,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int? = null
    ): List<HomeServerItem> {
        val scored = candidates
            .map { item -> item to HomeServerMatcher.score(title, year, imdbId, tmdbId, tvdbId, item.info()) }
            .filter { (_, score) -> HomeServerMatcher.isAcceptable(score) }
        val bestScore = scored.maxOfOrNull { (_, score) -> score } ?: return emptyList()
        return scored
            .filter { (item, score) ->
                score >= 900 || score == bestScore || HomeServerMatcher.isLikelySameVersion(title, year, item.info())
            }
            .sortedByDescending { (_, score) -> score }
            .map { (item, _) -> item }
            .distinctBy { it.id }
    }

    private suspend fun findSeriesMatches(
        connection: HomeServerConnection,
        imdbId: String?,
        title: String,
        year: Int?,
        tmdbId: Int?,
        tvdbId: Int?
    ): List<HomeServerItem> {
        val candidates = linkedMapOf<String, HomeServerItem>()
        coroutineScope {
            val titleResults = async {
                if (title.isBlank()) emptyList() else try {
                    queryItems(connection, "Series", mapOf("SearchTerm" to title, "Limit" to "25"))
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    emptyList()
                }
            }
            providerQueries(imdbId, tmdbId, tvdbId)
                .distinctBy { if (connection.serverKind == HomeServerKind.PLEX) it.lowercase(Locale.US) else it }
                .map { providerId ->
                async {
                    try {
                        queryItems(
                            connection,
                            itemTypes = "Series",
                            query = mapOf("AnyProviderIdEquals" to providerId, "Limit" to "10")
                        )
                    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                }
            }.awaitAll().flatten().forEach { candidates[it.id] = it }
            titleResults.await().forEach { candidates.putIfAbsent(it.id, it) }
        }
        // Separate HD/UHD libraries may have distinct series ids, even on one server.
        return matchingCandidates(candidates.values, title, year, imdbId, tmdbId, tvdbId)
    }

    private fun providerQueries(imdbId: String?, tmdbId: Int?, tvdbId: Int?): List<String> {
        return buildList {
            imdbId?.trim()?.takeIf { it.isNotBlank() }?.let {
                add("imdb.$it")
                add("Imdb.$it")
            }
            tmdbId?.takeIf { it > 0 }?.let {
                add("tmdb.$it")
                add("Tmdb.$it")
            }
            tvdbId?.takeIf { it > 0 }?.let {
                add("tvdb.$it")
                add("Tvdb.$it")
            }
        }.distinct()
    }

    private fun bestCandidate(
        candidates: Collection<HomeServerItem>,
        title: String,
        year: Int?,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int?
    ): HomeServerItem? {
        return candidates
            .map { item -> item to HomeServerMatcher.score(title, year, imdbId, tmdbId, tvdbId, item.info()) }
            .filter { (_, score) -> HomeServerMatcher.isAcceptable(score) }
            .maxByOrNull { (_, score) -> score }
            ?.first
    }

    private suspend fun findEpisodes(
        connection: HomeServerConnection,
        seriesId: String,
        season: Int,
        episode: Int,
        wanted: WantedLookup?
    ): List<HomeServerItem> {
        if (connection.serverKind == HomeServerKind.PLEX) {
            val quick = wanted?.quick?.await() ?: WantedEpisode.Unknown
            val found = findPlexEpisodes(connection, seriesId, season, episode, quick)
            if (found.isNotEmpty() || quick != WantedEpisode.Unknown || wanted == null) return found
            // A daily show's files are found by air date only, so a slow TMDB is worth waiting for.
            val late = wanted.best()
            return if (late == WantedEpisode.Unknown) found else findPlexEpisodes(connection, seriesId, season, episode, late)
        }

        val byShowEndpoint = getJson(
            buildUrl(
                connection.serverUrl,
                "/Shows/$seriesId/Episodes",
                mapOf(
                    "UserId" to connection.userId,
                    "Season" to season.toString(),
                    "Fields" to itemFields()
                )
            ),
            connection
        ).items()
        val directMatches = byShowEndpoint
            .filter { it.parentIndexNumber == season && it.indexNumber == episode }
            .distinctBy { it.id }
        if (directMatches.isNotEmpty()) return directMatches
        return queryItems(
                    connection,
                    itemTypes = "Episode",
                    query = mapOf(
                        "SeriesId" to seriesId,
                        "ParentIndexNumber" to season.toString(),
                        "IndexNumber" to episode.toString(),
                        "Limit" to "10"
                    )
                )
            .filter { it.parentIndexNumber == season && it.indexNumber == episode }
            .distinctBy { it.id }
    }

    /** What TMDB says about the episode that is asked for. */
    private sealed interface WantedEpisode {
        /** TMDB could not be asked; the number is all there is to go by. */
        data object Unknown : WantedEpisode
        /** The number is only in ARVIO's list because a server has it. */
        data object NotOnTmdb : WantedEpisode
        data class Listed(val episode: Episode, val season: List<Episode>) : WantedEpisode
    }

    /** [quick] is there within seconds; [patient] waits longer and is for when [quick] came up empty. */
    private class WantedLookup(val quick: Deferred<WantedEpisode>, private val patient: suspend () -> WantedEpisode) {
        suspend fun best(): WantedEpisode = quick.await().takeIf { it != WantedEpisode.Unknown } ?: patient()
    }

    private suspend fun wantedEpisode(tmdbId: Int?, season: Int, episode: Int, waitMs: Long): WantedEpisode {
        val api = tmdbApi?.get() ?: return WantedEpisode.Unknown
        val showId = tmdbId?.takeIf { it > 0 } ?: return WantedEpisode.Unknown
        val episodes = try {
            withTimeoutOrNull(waitMs) { tmdbSeason(api, showId, season) } ?: return WantedEpisode.Unknown
        } catch (e: retrofit2.HttpException) {
            return if (e.code() == 404) WantedEpisode.NotOnTmdb else WantedEpisode.Unknown
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return WantedEpisode.Unknown
        }
        return episodes.firstOrNull { it.episodeNumber == episode }?.let { WantedEpisode.Listed(it, episodes) }
            ?: WantedEpisode.NotOnTmdb
    }

    /** Giving up on the wait does not stop the request, so the answer is there the next time. */
    private suspend fun tmdbSeason(api: TmdbApi, tmdbId: Int, season: Int): List<Episode> {
        val language = metadataLanguage
        val key = "$tmdbId|$season|$language"
        val request = synchronized(tmdbSeasonCache) {
            tmdbSeasonCache[key]
                ?.takeIf { System.currentTimeMillis() - it.createdAtMs < EXTRA_EPISODES_CACHE_TTL_MS }
                ?.episodes
                ?.takeUnless { it.isCancelled }
                ?: sourceRequestScope.async {
                    api.getTvSeason(tmdbId, season, Constants.TMDB_API_KEY, language = language).episodes.map {
                        Episode(
                            id = it.id,
                            episodeNumber = it.episodeNumber,
                            seasonNumber = season,
                            name = it.name.orEmpty(),
                            airDate = it.airDate.orEmpty()
                        )
                    }
                }.also { tmdbSeasonCache[key] = CachedTmdbSeason(it, System.currentTimeMillis()) }
        }
        try {
            return request.await()
        } catch (e: Exception) {
            // A failed request must not be remembered; a wait that was given up leaves it running.
            if (request.isCompleted) synchronized(tmdbSeasonCache) {
                if (tmdbSeasonCache[key]?.episodes === request) tmdbSeasonCache.remove(key)
            }
            throw e
        }
    }

    private fun findPlexEpisodes(
        connection: HomeServerConnection,
        seriesId: String,
        season: Int,
        episode: Int,
        wanted: WantedEpisode
    ): List<HomeServerItem> {
        // Read only the wanted season. allLeaves returns every episode of the show in one
        // response, which for a daily soap with thousands of episodes timed out or ran out of
        // memory, so its episodes never showed as available on the server.
        val seasonEpisodes = try {
            findPlexSeasonEpisodes(connection, seriesId, season).orEmpty()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            getJson(
                buildUrl(connection.serverUrl, "/library/metadata/$seriesId/allLeaves", mapOf("includeGuids" to "1")),
                connection
            ).metadataItems(connection.serverKind)
        }
        val byNumber = seasonEpisodes.filter { it.parentIndexNumber == season && it.indexNumber == episode }.distinctBy { it.id }
        val listed = wanted as? WantedEpisode.Listed ?: return byNumber
        val daily = HomeServerEpisodeMatcher.airsDaily(listed.season.map { it.airDate })
        if (byNumber.isNotEmpty() && !daily) return byNumber

        fun match(items: List<HomeServerItem>): List<HomeServerItem> {
            val ids = HomeServerEpisodeMatcher.assign(listed.season, items.map { it.toServerEpisode(connection) }, daily)
                .matched[season to episode].orEmpty().mapTo(HashSet()) { it.itemId }
            return items.filter { it.id in ids }
        }
        // The server numbers this show differently, or has files named by air date only: ask for
        // the episode by the day it aired, then by its title.
        val airDate = listed.episode.airDate
        val sameDay = if (airDate.isBlank()) emptyList() else
            queryPlexShowEpisodes(connection, seriesId, mapOf("originallyAvailableAt" to airDate))
        val known = (seasonEpisodes + sameDay).distinctBy { it.id }
        match(known).takeIf { it.isNotEmpty() }?.let { return it }
        val titleKey = HomeServerEpisodeMatcher.titleKey(listed.episode.name) ?: return emptyList()
        val sameTitle = queryPlexShowEpisodes(
            connection,
            seriesId,
            mapOf("title" to if (titleKey.startsWith("#")) titleKey.drop(1) else listed.episode.name)
        )
        return if (sameTitle.isEmpty()) emptyList() else match((known + sameTitle).distinctBy { it.id })
    }

    private fun queryPlexShowEpisodes(
        connection: HomeServerConnection,
        seriesId: String,
        filter: Map<String, String>
    ): List<HomeServerItem> = eligibleCollections(connection, "Episode").flatMap { collection ->
        try {
            getJson(
                buildUrl(
                    connection.serverUrl,
                    "/library/sections/${collection.id}/all",
                    mapOf("type" to "4", "show.id" to seriesId, "includeGuids" to "1", "X-Plex-Container-Size" to "50") + filter
                ),
                connection
            ).metadataItems(connection.serverKind)
        } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() }
    }.distinctBy { it.id }

    /**
     * Plex only finds a show by the title it has there, which can be the original one ("Gute
     * Zeiten, schlechte Zeiten") while ARVIO shows a translated title, or one without the comma.
     */
    private suspend fun findPlexSeriesByOtherTitle(
        connection: HomeServerConnection,
        imdbId: String?,
        title: String,
        tmdbId: Int?,
        tvdbId: Int?
    ): List<HomeServerItem> {
        if (connection.serverKind != HomeServerKind.PLEX) return emptyList()
        val originalTitle = tmdbId?.takeIf { it > 0 }?.let { id ->
            try {
                withTimeoutOrNull(TMDB_EPISODE_WAIT_MS) {
                    tmdbApi?.get()?.getTvDetails(id, Constants.TMDB_API_KEY, language = metadataLanguage)?.originalName
                }
            } catch (e: Exception) { if (e is CancellationException) throw e; null }
        }
        return listOfNotNull(title, originalTitle).filter { it.isNotBlank() }.distinct().firstNotNullOfOrNull { name ->
            val word = name.split(HomeServerRegexes.NON_WORD_REGEX).maxByOrNull { it.length }.orEmpty().ifBlank { return@firstNotNullOfOrNull null }
            val candidates = eligibleCollections(connection, "Series").flatMap { collection ->
                try {
                    getJson(
                        buildUrl(
                            connection.serverUrl,
                            "/library/sections/${collection.id}/all",
                            mapOf("type" to "2", "title" to word, "includeGuids" to "1", "X-Plex-Container-Size" to "50")
                        ),
                        connection
                    ).metadataItems(connection.serverKind)
                } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() }
            }
            matchingCandidates(candidates, name, null, imdbId, tmdbId, tvdbId).takeIf { it.isNotEmpty() }
        }.orEmpty()
    }

    /**
     * The episodes of a show that are on a connected Plex server but not on TMDB, numbered so they
     * fit in with TMDB's seasons. [resolveEpisodeSources] finds them again by that number.
     */
    suspend fun loadExtraEpisodes(
        imdbId: String?,
        title: String,
        tmdbId: Int,
        tvdbId: Int? = null,
        allowedProviderIds: Set<String>? = null
    ): List<Episode> = withContext(Dispatchers.IO) {
        val connections = currentConnections().filter {
            it.isUsable && (allowedProviderIds == null ||
                "homeserver:${it.connectionId.ifBlank { it.serverId }}" in allowedProviderIds)
        }
        extraEpisodes(connections, imdbId, title, tmdbId, tvdbId).map { it.episode }
    }

    private suspend fun extraEpisodes(
        connections: List<HomeServerConnection>,
        imdbId: String?,
        title: String,
        tmdbId: Int,
        tvdbId: Int?
    ): List<ExtraEpisode> {
        val api = tmdbApi?.get() ?: return emptyList()
        val plex = connections.filter { it.serverKind == HomeServerKind.PLEX }
        if (tmdbId <= 0 || plex.isEmpty()) return emptyList()
        val cacheKey = sourceCacheKey("extra", plex, "", null, null, tmdbId, null, null, null) + "|$metadataLanguage"
        return extraEpisodesMutex.withLock {
            synchronized(sourceCacheLock) { extraEpisodesCache[cacheKey] }
                ?.takeIf { System.currentTimeMillis() - it.createdAtMs < EXTRA_EPISODES_CACHE_TTL_MS }
                ?.let { return@withLock it.episodes }
            val found = try {
                val serverEpisodes = plex.associateWith { connection ->
                    findSeriesMatches(connection, imdbId, title, null, tmdbId, tvdbId)
                        .ifEmpty { findPlexSeriesByOtherTitle(connection, imdbId, title, tmdbId, tvdbId) }
                        .flatMap { series -> plexEpisodeIndex(connection, series.id) }
                }.filterValues { it.isNotEmpty() }
                findExtraEpisodes(api, tmdbId, serverEpisodes)
            } catch (e: Exception) {
                // Half a list would show known episodes as unknown ones; try again next time.
                if (e is CancellationException) throw e
                return@withLock emptyList()
            }
            synchronized(sourceCacheLock) {
                extraEpisodesCache[cacheKey] = CachedExtraEpisodes(found, System.currentTimeMillis())
            }
            found
        }
    }

    private suspend fun findExtraEpisodes(
        api: TmdbApi,
        tmdbId: Int,
        serverEpisodes: Map<HomeServerConnection, List<ServerEpisode>>
    ): List<ExtraEpisode> {
        if (serverEpisodes.isEmpty()) return emptyList()
        val seasons = api.getTvDetails(tmdbId, Constants.TMDB_API_KEY, language = metadataLanguage)
            .seasons.filter { it.seasonNumber > 0 }
        val lengths = seasons.associate { it.seasonNumber to it.episodeCount }
        // Most shows: every number on the server exists on TMDB, so there is nothing to compare.
        val mayDiffer = lengths.values.any { it >= LONG_SEASON_EPISODES } || serverEpisodes.values.any { episodes ->
            episodes.any { it.season != 0 && (it.episode == null || it.episode > (lengths[it.season] ?: 0)) }
        }
        if (!mayDiffer) return emptyList()
        val requests = Semaphore(4)
        val listed = coroutineScope {
            seasons.map { async { requests.withPermit { tmdbSeason(api, tmdbId, it.seasonNumber) } } }.awaitAll().flatten()
        }
        return serverEpisodes.flatMap { (connection, episodes) ->
            HomeServerEpisodeMatcher.place(listed, episodes).map { placed ->
                ExtraEpisode(
                    connectionId = connectionIdentity(connection),
                    itemId = placed.source.itemId,
                    episode = Episode(
                        id = HomeServerLibraryIdentity.stableNativeId(connectionIdentity(connection), placed.source.itemId),
                        episodeNumber = placed.episode,
                        seasonNumber = placed.season,
                        name = placed.source.title,
                        overview = placed.source.overview,
                        stillPath = placed.source.stillUrl,
                        runtime = placed.source.runtimeMinutes,
                        airDate = placed.source.airDate
                    )
                )
            }
        }
    }

    /** Every episode of a Plex show, read in pages so a daily soap does not come as one huge answer. */
    private suspend fun plexEpisodeIndex(connection: HomeServerConnection, seriesId: String): List<ServerEpisode> {
        val episodes = LinkedHashMap<String, ServerEpisode>()
        var offset = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val response = getJson(
                buildUrl(
                    connection.serverUrl,
                    "/library/metadata/$seriesId/allLeaves",
                    mapOf(
                        "includeGuids" to "1",
                        "excludeElements" to "Media,Role,Director,Writer,Producer,Image,UltraBlurColors",
                        "X-Plex-Container-Start" to offset.toString(),
                        "X-Plex-Container-Size" to PLEX_EPISODE_PAGE_SIZE.toString()
                    )
                ),
                connection
            )
            val page = response.metadataItems(connection.serverKind)
            val known = episodes.size
            page.forEach { episodes[it.id] = it.toServerEpisode(connection) }
            offset += page.size
            val total = response.obj("MediaContainer")?.int("totalSize") ?: offset
            if (page.isEmpty() || offset >= total || episodes.size == known) return episodes.values.toList()
        }
    }

    /** The server's file for an episode that [extraEpisodes] gave a number of its own. */
    private suspend fun findExtraEpisode(
        connection: HomeServerConnection,
        connections: List<HomeServerConnection>,
        imdbId: String?,
        title: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        tvdbId: Int?
    ): List<HomeServerItem> {
        if (connection.serverKind != HomeServerKind.PLEX) return emptyList()
        val itemId = extraEpisodes(connections, imdbId, title, tmdbId ?: return emptyList(), tvdbId).firstOrNull {
            it.connectionId == connectionIdentity(connection) &&
                it.episode.seasonNumber == season && it.episode.episodeNumber == episode
        }?.itemId ?: return emptyList()
        return getJson(
            buildUrl(connection.serverUrl, "/library/metadata/$itemId", mapOf("includeGuids" to "1")),
            connection
        ).metadataItems(connection.serverKind)
    }

    private fun HomeServerItem.toServerEpisode(connection: HomeServerConnection) = ServerEpisode(
        itemId = id,
        season = parentIndexNumber,
        episode = indexNumber,
        airDate = airDate,
        title = name,
        tmdbId = providerIds["tmdb"]?.toIntOrNull(),
        overview = overview,
        stillUrl = primaryImageTag.takeIf { it.isNotBlank() }?.let {
            "${connection.serverUrl.trimEnd('/')}$it?X-Plex-Token=${URLEncoder.encode(connection.accessToken, Charsets.UTF_8.name())}"
        },
        runtimeMinutes = runtimeMinutes
    )

    /** The episodes of one season of a Plex show, or null when the show has no such season. */
    private fun findPlexSeasonEpisodes(
        connection: HomeServerConnection,
        seriesId: String,
        season: Int
    ): List<HomeServerItem>? {
        val seasons = getJson(
            buildUrl(connection.serverUrl, "/library/metadata/$seriesId/children", mapOf("includeGuids" to "1")),
            connection
        ).metadataItems(connection.serverKind)
        // A show set to hide seasons lists its episodes here directly.
        if (seasons.any { it.type.equals("episode", ignoreCase = true) }) return seasons
        val seasonId = seasons.firstOrNull { it.indexNumber == season }?.id ?: return null
        return getJson(
            buildUrl(connection.serverUrl, "/library/metadata/$seasonId/children", mapOf("includeGuids" to "1")),
            connection
        ).metadataItems(connection.serverKind)
    }

    private fun findEpisodeBySearch(
        connection: HomeServerConnection,
        title: String,
        season: Int,
        episode: Int,
        imdbId: String?,
        tmdbId: Int?,
        tvdbId: Int?
    ): HomeServerItem? {
        val candidates = queryItems(
            connection,
            itemTypes = "Episode",
            query = mapOf(
                "SearchTerm" to title,
                "ParentIndexNumber" to season.toString(),
                "IndexNumber" to episode.toString(),
                "Limit" to "25"
            )
        ).filter { it.parentIndexNumber == season && it.indexNumber == episode }
        return bestCandidate(candidates, title, null, imdbId, tmdbId, tvdbId)
    }

    private fun queryItems(
        connection: HomeServerConnection,
        itemTypes: String,
        query: Map<String, String?>
    ): List<HomeServerItem> {
        if (connection.serverKind == HomeServerKind.PLEX) {
            return queryPlexItems(connection, itemTypes, query)
        }
        val response = getJson(
            buildUrl(
                connection.serverUrl,
                "/Users/${connection.userId}/Items",
                mapOf(
                    "Recursive" to "true",
                    "IncludeItemTypes" to itemTypes,
                    "Fields" to itemFields()
                ) + query
            ),
            connection
        )
        return response.items()
    }

    private fun queryPlexItems(
        connection: HomeServerConnection,
        itemTypes: String,
        query: Map<String, String?>
    ): List<HomeServerItem> {
        val plexType = when (itemTypes.lowercase(Locale.US)) {
            "movie" -> "1"
            "series" -> "2"
            "episode" -> "4"
            else -> null
        }
        val limit = query["Limit"]?.takeIf { it.isNotBlank() } ?: "25"
        val collections = eligibleCollections(connection, itemTypes)
        query["AnyProviderIdEquals"]?.takeIf { it.isNotBlank() }?.let { providerId ->
            val guidQueries = plexGuidQueries(providerId)
            if (guidQueries.isNotEmpty()) {
                val providerResults = guidQueries.flatMap { guid ->
                    queryPlexByGuid(connection, collections, plexType, guid, limit)
                }.distinctBy { it.id }
                if (providerResults.isNotEmpty()) return providerResults
            }
            // Text search for a literal IMDb/TMDB id is not a provider-id lookup.
            // Shared servers may reject GUID filtering; the caller searches the title next.
        }

        val searchTerm = query["SearchTerm"]?.takeIf { it.isNotBlank() } ?: return emptyList()
        val globalResults = queryPlexSearch(connection, searchTerm, plexType, limit)
            .filter { item -> itemBelongsToEnabledPlexCollection(item, collections) }
        if (globalResults.any { HomeServerMatcher.normalizeTitle(it.name) == HomeServerMatcher.normalizeTitle(searchTerm) }) {
            return filterPlexEpisodeNumbers(globalResults, query)
        }

        val sectionResults = if (collections.isNotEmpty()) {
            collections.flatMap { collection ->
                try {
                    getJson(
                        buildUrl(
                            connection.serverUrl,
                            "/library/sections/${collection.id}/all",
                            mapOf(
                                "type" to plexType,
                                "title" to searchTerm,
                                "includeGuids" to "1",
                                "limit" to limit
                            )
                        ),
                        connection
                    ).metadataItems(connection.serverKind)
                } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
            }
        } else {
            emptyList()
        }
        val results = globalResults + sectionResults

        return filterPlexEpisodeNumbers(results, query).distinctBy { it.id }
    }

    private fun queryPlexByGuid(
        connection: HomeServerConnection,
        collections: List<HomeServerCollection>,
        plexType: String?,
        guid: String,
        limit: String
    ): List<HomeServerItem> {
        val targetCollections = collections.ifEmpty {
            connection.collections.filter { it.enabled }
        }
        return targetCollections.flatMap { collection ->
            try {
                getJson(
                    buildUrl(
                        connection.serverUrl,
                        "/library/sections/${collection.id}/all",
                        mapOf(
                            "type" to plexType,
                            "guid" to guid,
                            "includeGuids" to "1",
                            "limit" to limit
                        )
                    ),
                    connection
                ).metadataItems(connection.serverKind)
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
        }
    }

    private fun queryPlexSearch(
        connection: HomeServerConnection,
        searchTerm: String,
        plexType: String?,
        limit: String
    ): List<HomeServerItem> {
        return try {
            getJson(
                buildUrl(
                    connection.serverUrl,
                    "/search",
                    mapOf(
                        "query" to searchTerm,
                        "type" to plexType,
                        "includeGuids" to "1",
                        "limit" to limit
                    )
                ),
                connection
            ).metadataItems(connection.serverKind)
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
    }

    private fun filterPlexEpisodeNumbers(
        results: List<HomeServerItem>,
        query: Map<String, String?>
    ): List<HomeServerItem> {
        val requestedSeason = query["ParentIndexNumber"]?.toIntOrNull()
        val requestedEpisode = query["IndexNumber"]?.toIntOrNull()
        return results
            .filter { item ->
                (requestedSeason == null || item.parentIndexNumber == requestedSeason) &&
                    (requestedEpisode == null || item.indexNumber == requestedEpisode)
            }
            .distinctBy { it.id }
    }

    private fun itemBelongsToEnabledPlexCollection(
        item: HomeServerItem,
        collections: List<HomeServerCollection>
    ): Boolean {
        if (collections.isEmpty()) return true
        return item.librarySectionId.isBlank() || collections.any { it.id == item.librarySectionId }
    }

    private fun plexGuidQueries(providerId: String): List<String> {
        val provider = providerId.substringBefore('.', missingDelimiterValue = "")
            .lowercase(Locale.US)
        val id = providerId.substringAfter('.', missingDelimiterValue = "")
            .trim()
        if (provider.isBlank() || id.isBlank()) return emptyList()
        return when (provider) {
            "imdb" -> listOf("imdb://$id")
            "tmdb" -> listOf("tmdb://$id")
            "tvdb" -> listOf("tvdb://$id")
            else -> emptyList()
        }
    }

    private fun eligibleCollections(connection: HomeServerConnection, itemTypes: String): List<HomeServerCollection> {
        val type = itemTypes.lowercase(Locale.US)
        return connection.collections
            .filter { it.enabled }
            .filter { collection ->
                val collectionType = collection.type.lowercase(Locale.US)
                when (type) {
                    "movie" -> collectionType in setOf("movies", "movie")
                    "series", "episode" -> collectionType in setOf("tvshows", "series", "show")
                    else -> true
                }
            }
    }

    private fun itemFields(): String =
        "ProviderIds,MediaSources,MediaStreams,Path,PremiereDate,ProductionYear,RunTimeTicks," +
            "Overview,CommunityRating,ImageTags,BackdropImageTags,DateCreated"

    private fun catalogItemFields(): String =
        "ProviderIds,ProductionYear,Overview,CommunityRating,ImageTags,BackdropImageTags,DateCreated"

    private fun buildStreamSources(
        connection: HomeServerConnection,
        item: HomeServerItem
    ): List<StreamSource> {
        val sources = if (connection.serverKind == HomeServerKind.PLEX) {
            val refreshedSources = try {
                getJson(
                    buildUrl(
                        connection.serverUrl,
                        "/library/metadata/${item.id}",
                        mapOf(
                            "includeGuids" to "1",
                            "includeMedia" to "1"
                        )
                    ),
                    connection
                ).metadataItems(connection.serverKind).firstOrNull()?.mediaSources.orEmpty()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList()
            }
            (refreshedSources + item.mediaSources)
                .distinctBy { it.identityKey() }
        } else {
            val playbackInfoSources = try {
                postJson(
                    buildUrl(
                        connection.serverUrl,
                        "/Items/${item.id}/PlaybackInfo",
                        mapOf(
                            "UserId" to connection.userId,
                            "StartTimeTicks" to "0",
                            "IsPlayback" to "true",
                            "AutoOpenLiveStream" to "true"
                            // No MaxStreamingBitrate: ARVIO has no client bitrate ceiling. Sending a huge
                            // one still counts as a ceiling to Silo, which cannot show that a source of
                            // unknown bitrate fits under it and so transcodes that title instead of
                            // playing it directly. The server still applies the account's own limits.
                        )
                    ),
                    JsonObject(),
                    connection
                ).let { info ->
                    when {
                        info.string("ErrorCode").isNotBlank() -> emptyList()
                        info.get("MediaSources")?.isJsonArray == true ->
                            info.mediaSources().map { it.copy(playSessionId = info.string("PlaySessionId")) }
                        else -> null // Legacy servers without PlaybackInfo can use catalogue metadata.
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (e is HomeServerRequestException && e.statusCode in listOf(401, 403)) emptyList() else null
            }
            // PlaybackInfo is authoritative: catalogue entries can describe stale or
            // disallowed versions and must not override a negotiated playback decision.
            (playbackInfoSources ?: item.mediaSources).distinctBy { it.identityKey() }
        }
        return sources
            .flatMap { mediaSource ->
                val directUrl = mediaSource.playbackUrl(connection, item.id) ?: return@flatMap emptyList()
                val directSource = mediaSource.toStreamSource(
                    connection = connection,
                    item = item,
                    url = directUrl
                )
                if (connection.serverKind != HomeServerKind.PLEX || !mediaSource.needsPlexCompatiblePlayback()) {
                    return@flatMap listOf(directSource)
                }

                val compatibleUrl = mediaSource.plexCompatiblePlaybackUrl(connection, item.id)
                    ?: return@flatMap listOf(directSource)
                val compatibleSource = mediaSource.toStreamSource(
                    connection = connection,
                    item = item,
                    url = compatibleUrl,
                    sourceSuffix = "Compatible"
                )

                // Put the Plex-compatible HLS path first only for known-risk files. These
                // are usually direct-playable in Plex's own player, but ExoPlayer can hang
                // on the raw MKV while time still advances.
                listOf(compatibleSource, directSource)
            }
            .distinctBy { "${it.addonId}|${it.url?.trim().orEmpty()}|${it.source}" }
            .sortedWith(compareByDescending<StreamSource> { qualityRank(it.quality) }
                .thenByDescending { it.sizeBytes ?: 0L })
    }

    private fun HomeServerMediaSource.toStreamSource(
        connection: HomeServerConnection,
        item: HomeServerItem,
        url: String,
        sourceSuffix: String? = null
    ): StreamSource {
        val quality = qualityLabel(this)
        val serverLabel = connection.displayLabel()
        val labelParts = listOfNotNull(
            serverLabel,
            sourceSuffix?.takeIf { it.isNotBlank() },
            quality.takeIf { it.isNotBlank() },
            container.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
        )
        return StreamSource(
            source = labelParts.joinToString(" "),
            addonName = serverLabel,
            addonId = ADDON_ID,
            quality = quality.ifBlank { "Unknown" },
            size = formatBytes(sizeBytes),
            sizeBytes = sizeBytes.takeIf { it > 0L },
            url = url,
            preview = previewMetadata(connection, item),
            homeServerSession = playbackSession(connection, item, url),
            behaviorHints = StreamBehaviorHints(
                cached = true,
                filename = name.ifBlank { item.name },
                videoSize = sizeBytes.takeIf { it > 0L },
                proxyHeaders = ProxyHeaders(request = headersForPlayback(connection, url))
            )
        )
    }

    private fun HomeServerMediaSource.playbackSession(
        connection: HomeServerConnection,
        item: HomeServerItem,
        url: String
    ): HomeServerPlaybackSession? {
        if (item.id.isBlank()) return null
        if (connection.serverKind == HomeServerKind.PLEX) {
            return HomeServerPlaybackSession(
                serverUrl = connection.serverUrl,
                isPlex = true,
                itemId = item.id,
                mediaSourceId = id,
                // The tracker gives each play its own id (X-Plex-Session-Identifier).
                playSessionId = "",
                playMethod = if (url.contains("/transcode/", ignoreCase = true)) "Transcode" else "DirectPlay",
                headers = plexHeaders(connection.accessToken)
            )
        }
        if (connection.serverKind != HomeServerKind.JELLYFIN && connection.serverKind != HomeServerKind.EMBY) return null
        val parsed = url.toHttpUrlOrNull()
        // The id the stream URL carries is the one the server ties its transcode to; reuse it.
        val sessionId = parsed?.queryParameterNames
            ?.firstOrNull { it.equals("PlaySessionId", ignoreCase = true) }
            ?.let { parsed.queryParameter(it) }
            ?.takeIf { it.isNotBlank() }
            ?: playSessionId.takeIf { it.isNotBlank() }
            .orEmpty()
        return HomeServerPlaybackSession(
            serverUrl = connection.serverUrl,
            itemId = item.id,
            mediaSourceId = id,
            playSessionId = sessionId,
            playMethod = homeServerPlayMethod(url),
            headers = playbackHeaders(connection)
        )
    }

    private fun HomeServerMediaSource.identityKey(): String {
        return variantKey.takeIf { it.isNotBlank() }
            ?: id.takeIf { it.isNotBlank() }
            ?: key.takeIf { it.isNotBlank() }
            ?: path.takeIf { it.isNotBlank() }
            ?: name.takeIf { it.isNotBlank() }
            ?: "$container|$sizeBytes|$videoWidth|$videoHeight"
    }

    private fun HomeServerMediaSource.previewMetadata(
        connection: HomeServerConnection,
        item: HomeServerItem
    ): StreamPreviewMetadata? {
        val kind = when (connection.serverKind) {
            HomeServerKind.JELLYFIN -> StreamPreviewKind.JELLYFIN
            HomeServerKind.PLEX -> StreamPreviewKind.PLEX
            HomeServerKind.EMBY -> StreamPreviewKind.EMBY
            else -> return null
        }
        if (id.isBlank() || item.id.isBlank()) return null
        // Neither Emby's item-only BIF endpoint nor Plex multipart playback has a proven mapping
        // to an alternate version/concatenated timeline here. Leave those sources unsupported.
        if (kind == StreamPreviewKind.EMBY && item.mediaSources.size != 1) return null
        if (kind == StreamPreviewKind.PLEX && previewPartCount != 1) return null
        return StreamPreviewMetadata(
            kind = kind,
            serverId = catalogServerKey(connection),
            accountId = listOf(profileManager.getProfileIdSync(), connection.connectionId, connection.userId)
                .joinToString("|"),
            itemId = item.id,
            mediaSourceId = id,
            mediaVersion = listOf(identityKey(), eTag, sizeBytes, previewDurationMs, videoWidth, videoHeight)
                .joinToString("|"),
            mediaETag = eTag,
            serverUrl = connection.serverUrl,
            userId = connection.userId,
            headers = playbackHeaders(connection),
            durationMs = previewDurationMs
        )
    }

    private fun HomeServerMediaSource.playbackUrl(connection: HomeServerConnection, itemId: String): String? {
        if (connection.serverKind == HomeServerKind.PLEX) {
            key.takeIf { it.isNotBlank() }?.let { return plexUrlWithToken(connection, absoluteUrl(connection.serverUrl, it)) }
            path.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }?.let {
                return plexUrlWithToken(connection, it)
            }
            id.takeIf { it.isNotBlank() }?.let {
                return buildUrl(
                    connection.serverUrl,
                    "/library/parts/$it/file",
                    mapOf("X-Plex-Token" to connection.accessToken)
                )
            }
            return null
        }
        // Path is a storage location, not the negotiated playback route. Silo can
        // advertise both direct and HLS URLs even when transcoding is restricted.
        // Preserve its direct/remux choice (including Static=false and route keys).
        if (directStreamUrl.isNotBlank() && (supportsDirectPlay != false || supportsDirectStream != false)) {
            return negotiatedPlaybackUrl(connection, directStreamUrl)
        }
        if (supportsDirectPlay != true && transcodingUrl.isNotBlank() && supportsTranscoding != false) {
            return negotiatedPlaybackUrl(connection, transcodingUrl)
        }
        if (supportsDirectPlay == false && supportsDirectStream != true) return null
        if (supportsDirectPlay == null) {
            path.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }?.let { return it }
        }

        val extension = streamExtension()
        val streamPath = if (extension != null) "/Videos/$itemId/stream.$extension" else "/Videos/$itemId/stream"
        return buildUrl(
            connection.serverUrl,
            streamPath,
            mapOf(
                "Static" to (supportsDirectPlay != false).toString(),
                "MediaSourceId" to id,
                "PlaySessionId" to playSessionId,
                "DeviceId" to deviceId(),
                "ApiKey" to connection.accessToken,
                "api_key" to connection.accessToken,
                "Tag" to eTag.takeIf { it.isNotBlank() }
            )
        )
    }

    private fun HomeServerMediaSource.negotiatedPlaybackUrl(connection: HomeServerConnection, raw: String): String? {
        val base = connection.serverUrl.toHttpUrlOrNull() ?: return null
        val basePath = base.encodedPath.trimEnd('/') + "/"
        val parsed = when {
            raw.startsWith("http://", true) || raw.startsWith("https://", true) || raw.startsWith("//") -> base.resolve(raw)
            raw.startsWith(basePath) -> base.resolve(raw)
            else -> base.newBuilder().encodedPath(basePath).build().resolve(raw.trimStart('/'))
        } ?: return null
        // External signed delivery URLs keep their own credentials. Never append
        // the user's home-server token to a different origin.
        if (!sameOrigin(base, parsed)) return parsed.toString()
        return parsed.newBuilder().apply {
            fun setParam(name: String, value: String, onlyIfMissing: Boolean = false) {
                if (value.isBlank()) return
                val matching = parsed.queryParameterNames.filter { it.equals(name, ignoreCase = true) }
                if (onlyIfMissing && matching.any { !parsed.queryParameter(it).isNullOrBlank() }) return
                matching.forEach(::removeAllQueryParameters)
                addQueryParameter(name, value)
            }
            setParam("ApiKey", connection.accessToken)
            setParam("api_key", connection.accessToken)
            setParam("PlaySessionId", playSessionId, onlyIfMissing = true)
            setParam("MediaSourceId", id, onlyIfMissing = true)
            setParam("DeviceId", deviceId(), onlyIfMissing = true)
        }.build().toString()
    }

    private fun sameOrigin(first: okhttp3.HttpUrl, second: okhttp3.HttpUrl): Boolean =
        first.scheme == second.scheme && first.host == second.host && first.port == second.port

    private fun HomeServerMediaSource.headersForPlayback(connection: HomeServerConnection, url: String): Map<String, String> {
        val base = connection.serverUrl.toHttpUrlOrNull()
        val target = url.toHttpUrlOrNull()
        val headers = if (base != null && target != null && sameOrigin(base, target)) {
            playbackHeaders(connection).toMutableMap()
        } else {
            mutableMapOf("User-Agent" to "ARVIO/${BuildConfig.VERSION_NAME}")
        }
        requiredHttpHeaders.forEach { (name, value) ->
            headers.keys.filter { it.equals(name, true) }.forEach(headers::remove)
            headers[name] = value
        }
        return headers
    }

    private fun plexUrlWithToken(connection: HomeServerConnection, rawUrl: String): String {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return rawUrl
        if (!parsed.queryParameter("X-Plex-Token").isNullOrBlank()) return rawUrl
        return parsed.newBuilder()
            .addQueryParameter("X-Plex-Token", connection.accessToken)
            .build()
            .toString()
    }

    private fun HomeServerMediaSource.needsPlexCompatiblePlayback(): Boolean {
        val normalizedContainer = container.lowercase(Locale.US)
        val normalizedVideoCodec = videoCodec.lowercase(Locale.US)
        val normalizedVideoProfile = videoProfile.lowercase(Locale.US)
        val normalizedAudioCodec = audioCodec.lowercase(Locale.US)
        val normalizedAudioProfile = audioProfile.lowercase(Locale.US)
        val isMatroska = normalizedContainer in setOf("mkv", "matroska")
        val isHevc = normalizedVideoCodec in setOf("hevc", "h265", "h.265")
        val isMain10 = videoBitDepth >= 10 || "main 10" in normalizedVideoProfile || "main10" in normalizedVideoProfile
        val isHeAac = normalizedAudioCodec == "aac" &&
            ("he" in normalizedAudioProfile || "sbr" in normalizedAudioProfile)
        return isMatroska && ((isHevc && isMain10) || isHeAac)
    }

    private fun HomeServerMediaSource.plexCompatiblePlaybackUrl(
        connection: HomeServerConnection,
        itemId: String
    ): String? {
        if (itemId.isBlank()) return null
        val base = connection.serverUrl.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .encodedPath("/video/:/transcode/universal/start.m3u8")
            .addQueryParameter("path", "/library/metadata/$itemId")
            .addQueryParameter("mediaIndex", mediaIndex.toString())
            .addQueryParameter("partIndex", partIndex.toString())
            .addQueryParameter("protocol", "hls")
            .addQueryParameter("directPlay", "0")
            .addQueryParameter("directStream", "0")
            .addQueryParameter("videoQuality", "100")
            .addQueryParameter("maxVideoBitrate", "20000")
            .addQueryParameter("subtitleSize", "100")
            .addQueryParameter("audioBoost", "100")
            .addQueryParameter("session", "arvio-${deviceId()}-$itemId-${id.ifBlank { partIndex.toString() }}")
            .addQueryParameter("X-Plex-Token", connection.accessToken)
            .build()
            .toString()
    }

    private fun homeServerKindLabel(kind: HomeServerKind): String {
        return when (kind) {
            HomeServerKind.PLEX,
            HomeServerKind.JELLYFIN,
            HomeServerKind.EMBY -> "Media Server"
            HomeServerKind.UNKNOWN -> ""
        }
    }

    private fun HomeServerConnection.displayLabel(): String {
        val rawName = displayName.ifBlank { serverName }.ifBlank { serverHostLabel(serverUrl) }.ifBlank { "Home Server" }
        val kind = specificHomeServerKindLabel(serverKind)
        return when {
            kind.isBlank() -> rawName
            rawName.contains(kind, ignoreCase = true) -> rawName
            else -> "$kind $rawName"
        }
    }

    private fun specificHomeServerKindLabel(kind: HomeServerKind): String {
        return when (kind) {
            HomeServerKind.PLEX -> "Plex"
            HomeServerKind.JELLYFIN -> "Jellyfin"
            HomeServerKind.EMBY -> "Emby"
            HomeServerKind.UNKNOWN -> ""
        }
    }

    private fun serverHostLabel(serverUrl: String): String {
        return serverUrl.toHttpUrlOrNull()?.let { url ->
            val defaultPort = if (url.scheme == "https") 443 else 80
            if (url.port != defaultPort) "${url.host}:${url.port}" else url.host
        }.orEmpty()
    }

    private fun HomeServerMediaSource.streamExtension(): String? {
        val normalized = container
            .split(',')
            .firstOrNull()
            ?.trim()
            ?.lowercase(Locale.US)
            ?.replace("matroska", "mkv")
            ?.replace(HomeServerRegexes.NON_ALPHA_NUM_STRICT_REGEX, "")
            .orEmpty()
        return normalized.takeIf { it.isNotBlank() && it.length <= 5 }
    }

    private fun qualityLabel(source: HomeServerMediaSource): String {
        val height = source.videoHeight
        val width = source.videoWidth
        return when {
            height >= 2160 || width >= 3800 -> "4K"
            height >= 1440 -> "1440p"
            height >= 1080 -> "1080p"
            height >= 720 -> "720p"
            height >= 576 -> "576p"
            height >= 480 -> "480p"
            height > 0 -> "${height}p"
            else -> source.name.extractQualityLabel()
        }
    }

    private fun qualityRank(quality: String): Int {
        val text = quality.lowercase(Locale.US)
        return when {
            "4k" in text || "2160" in text || "uhd" in text -> 2160
            "1440" in text -> 1440
            "1080" in text -> 1080
            "720" in text -> 720
            "576" in text -> 576
            "480" in text -> 480
            else -> 0
        }
    }

    private fun String.extractQualityLabel(): String {
        val text = lowercase(Locale.US)
        return when {
            "2160" in text || "4k" in text || "uhd" in text -> "4K"
            "1440" in text -> "1440p"
            "1080" in text -> "1080p"
            "720" in text -> "720p"
            "576" in text -> "576p"
            "480" in text -> "480p"
            else -> ""
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.2f GB", gb)
        } else {
            val mb = bytes / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    private fun JsonObject.items(): List<HomeServerItem> {
        return itemsArray().mapNotNull { it.asJsonObjectOrNull()?.toHomeServerItem(HomeServerKind.UNKNOWN) }
    }

    private fun JsonObject.itemsArray(): List<JsonElement> = array("Items")

    private fun JsonObject.metadataItems(kind: HomeServerKind): List<HomeServerItem> {
        return array("MediaContainer", "Metadata").mapNotNull { it.asJsonObjectOrNull()?.toHomeServerItem(kind) }
            .ifEmpty { array("Metadata").mapNotNull { it.asJsonObjectOrNull()?.toHomeServerItem(kind) } }
    }

    private fun JsonObject.mediaSources(): List<HomeServerMediaSource> {
        return array("MediaSources").mapNotNull { it.asJsonObjectOrNull()?.toMediaSource(HomeServerKind.UNKNOWN) }
    }

    private fun JsonObject.toHomeServerItem(kind: HomeServerKind): HomeServerItem {
        if (kind == HomeServerKind.PLEX) {
            val providerIds = array("Guid")
                .mapNotNull { it.asJsonObjectOrNull()?.string("id") }
                .mapNotNull { guid ->
                    val provider = guid.substringBefore("://").lowercase(Locale.US)
                    val id = guid.substringAfter("://", missingDelimiterValue = "").substringBefore("?")
                    provider.takeIf { it.isNotBlank() && id.isNotBlank() }?.let { it to id }
                }
                .toMap()
            return HomeServerItem(
                id = string("ratingKey").ifBlank { string("key") },
                name = string("title"),
                type = string("type"),
                productionYear = int("year") ?: string("originallyAvailableAt").take(4).toIntOrNull(),
                providerIds = providerIds,
                overview = string("summary"),
                rating = string("rating").toDoubleOrNull(),
                primaryImageTag = string("thumb"),
                backdropImageTag = string("art"),
                addedAt = (long("addedAt") ?: 0L) * 1000L,
                librarySectionId = string("librarySectionID"),
                indexNumber = int("index"),
                parentIndexNumber = int("parentIndex"),
                airDate = string("originallyAvailableAt").take(10),
                runtimeMinutes = ((long("duration") ?: 0L) / 60_000L).toInt(),
                mediaSources = array("Media")
                    .mapNotNull { it.asJsonObjectOrNull() }
                    .flatMapIndexed { mediaIndex, media ->
                        media.array("Part").mapIndexedNotNull { partIndex, part ->
                            part.asJsonObjectOrNull()?.toMediaSource(kind, media, mediaIndex, partIndex)
                        }
                    }
            )
        }

        val providerIds = obj("ProviderIds")?.entrySet()
            ?.associate { it.key.lowercase(Locale.US) to it.value.asStringOrNull().orEmpty() }
            .orEmpty()
        val year = int("ProductionYear") ?: string("PremiereDate").take(4).toIntOrNull()
        return HomeServerItem(
            id = string("Id"),
            name = string("Name"),
            type = string("Type"),
            productionYear = year,
            providerIds = providerIds,
            overview = string("Overview"),
            rating = string("CommunityRating").toDoubleOrNull(),
            primaryImageTag = obj("ImageTags")?.string("Primary").orEmpty().ifBlank { string("PrimaryImageTag") },
            backdropImageTag = array("BackdropImageTags").firstOrNull()?.asStringOrNull().orEmpty(),
            addedAt = runCatching { Instant.parse(string("DateCreated")).toEpochMilli() }.getOrDefault(0L),
            librarySectionId = "",
            indexNumber = int("IndexNumber"),
            parentIndexNumber = int("ParentIndexNumber"),
            mediaSources = mediaSources()
        )
    }

    private fun JsonObject.toMediaSource(
        kind: HomeServerKind,
        parentMedia: JsonObject? = null,
        mediaIndex: Int = 0,
        partIndex: Int = 0
    ): HomeServerMediaSource {
        if (kind == HomeServerKind.PLEX) {
            val width = parentMedia?.int("width") ?: int("width") ?: 0
            val height = parentMedia?.int("height") ?: int("height") ?: 0
            val streams = array("Stream").mapNotNull { it.asJsonObjectOrNull() }
            val videoStream = streams.firstOrNull { stream ->
                stream.string("streamType") == "1" || stream.string("type").equals("video", ignoreCase = true)
            }
            val audioStream = streams.firstOrNull { stream ->
                stream.string("streamType") == "2" || stream.string("type").equals("audio", ignoreCase = true)
            }
            val variantKey = listOfNotNull(
                parentMedia?.string("id")?.takeIf { it.isNotBlank() },
                parentMedia?.string("bitrate")?.takeIf { it.isNotBlank() },
                string("id").takeIf { it.isNotBlank() },
                string("key").takeIf { it.isNotBlank() },
                string("file").takeIf { it.isNotBlank() },
                long("size")?.toString(),
                width.takeIf { it > 0 }?.toString(),
                height.takeIf { it > 0 }?.toString()
            ).joinToString("|")
            return HomeServerMediaSource(
                id = string("id"),
                key = string("key"),
                name = string("file").substringAfterLast('/').substringAfterLast('\\').ifBlank {
                    parentMedia?.string("title").orEmpty()
                },
                path = string("file"),
                container = parentMedia?.string("container").orEmpty().ifBlank { string("container") },
                eTag = "",
                sizeBytes = long("size") ?: 0L,
                transcodingUrl = "",
                videoWidth = width,
                videoHeight = height,
                variantKey = variantKey,
                videoCodec = videoStream?.string("codec").orEmpty().ifBlank { parentMedia?.string("videoCodec").orEmpty() },
                videoProfile = videoStream?.string("profile").orEmpty().ifBlank { parentMedia?.string("videoProfile").orEmpty() },
                audioCodec = audioStream?.string("codec").orEmpty().ifBlank { parentMedia?.string("audioCodec").orEmpty() },
                audioProfile = audioStream?.string("profile").orEmpty().ifBlank { parentMedia?.string("audioProfile").orEmpty() },
                videoBitDepth = videoStream?.int("bitDepth") ?: parentMedia?.int("bitDepth") ?: int("bitDepth") ?: 0,
                mediaIndex = mediaIndex,
                previewDurationMs = long("duration") ?: parentMedia?.long("duration") ?: 0L,
                previewPartCount = parentMedia?.array("Part")?.size ?: 1,
                partIndex = partIndex
            )
        }

        val streams = array("MediaStreams").mapNotNull { it.asJsonObjectOrNull() }
        val videoStream = streams.firstOrNull { it.string("Type").equals("Video", ignoreCase = true) }
        return HomeServerMediaSource(
            id = string("Id"),
            key = "",
            name = string("Name"),
            path = string("Path"),
            container = string("Container"),
            eTag = string("ETag").ifBlank { string("Etag") },
            sizeBytes = long("Size") ?: long("RunTimeTicks")?.let { 0L } ?: 0L,
            transcodingUrl = string("TranscodingUrl"),
            directStreamUrl = string("DirectStreamUrl"),
            supportsDirectPlay = boolean("SupportsDirectPlay"),
            supportsDirectStream = boolean("SupportsDirectStream"),
            supportsTranscoding = boolean("SupportsTranscoding"),
            requiredHttpHeaders = obj("RequiredHttpHeaders")?.entrySet()?.mapNotNull { (key, value) ->
                value.asStringOrNull()?.let { key to it }
            }?.toMap().orEmpty(),
            videoWidth = videoStream?.int("Width") ?: 0,
            previewDurationMs = (long("RunTimeTicks") ?: 0L) / 10_000L,
            videoHeight = videoStream?.int("Height") ?: 0
        )
    }

    private fun JsonObject.string(name: String): String = get(name)?.asStringOrNull().orEmpty()
    private fun JsonObject.boolean(name: String): Boolean? = get(name)?.asStringOrNull()?.toBooleanStrictOrNull()
    private fun JsonObject.int(name: String): Int? = get(name)?.asStringOrNull()?.toIntOrNull()
    private fun JsonObject.long(name: String): Long? = get(name)?.asStringOrNull()?.toLongOrNull()
    private fun JsonObject.obj(name: String): JsonObject? = get(name)?.asJsonObjectOrNull()
    private fun JsonObject.array(name: String): List<JsonElement> =
        get(name)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()

    private fun JsonObject.array(parent: String, name: String): List<JsonElement> =
        obj(parent)?.array(name).orEmpty()

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? =
        takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonElement.asStringOrNull(): String? =
        try { takeUnless { it.isJsonNull }?.asString } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }


    private fun String.xmlAttribute(name: String): String {
        val pattern = HomeServerXmlRegexCache.getRegex(name)
        return pattern.find(this)?.groupValues?.getOrNull(1).orEmpty().xmlDecoded()
    }

    private fun String.xmlBooleanAttribute(name: String): Boolean {
        val value = xmlAttribute(name)
        return value == "1" || value.equals("true", ignoreCase = true)
    }

    private fun String.xmlDecoded(): String = replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private fun parsePlexIdentity(body: String): Pair<String, String> {
        val container = try {
            val json = JsonParser().parse(body).asJsonObjectOrNull()
            json?.obj("MediaContainer") ?: json
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: com.google.gson.JsonSyntaxException) {
            null
        } catch (e: IllegalStateException) {
            null
        }
        val name = container?.string("friendlyName").orEmpty()
        val id = container?.string("machineIdentifier").orEmpty()
        if (name.isNotBlank() || id.isNotBlank()) {
            return name to id
        }
        return body.xmlAttribute("friendlyName") to body.xmlAttribute("machineIdentifier")
    }

    private data class ServerInfo(
        val serverName: String,
        val serverId: String,
        val productName: String,
        val serverKind: HomeServerKind = HomeServerKind.UNKNOWN
    )

    private data class AuthResponse(
        val accessToken: String,
        val serverId: String,
        val serverName: String,
        val userId: String,
        val userName: String,
        val accountToken: String = ""
    )

    private data class HomeServerItem(
        val id: String,
        val name: String,
        val type: String,
        val productionYear: Int?,
        val providerIds: Map<String, String>,
        val overview: String = "",
        val rating: Double? = null,
        val primaryImageTag: String = "",
        val backdropImageTag: String = "",
        val addedAt: Long = 0L,
        val librarySectionId: String,
        val indexNumber: Int?,
        val parentIndexNumber: Int?,
        val airDate: String = "",
        val runtimeMinutes: Int = 0,
        val mediaSources: List<HomeServerMediaSource>
    ) {
        fun info() = HomeServerCandidateInfo(
            title = name,
            productionYear = productionYear,
            providerIds = providerIds
        )

        fun toCatalogItem(connection: HomeServerConnection, sourceRef: String): HomeServerCatalogItem? {
            val mediaType = when (type.lowercase(Locale.US)) {
                "movie" -> MediaType.MOVIE
                "series", "show", "tv", "tvshow" -> MediaType.TV
                else -> return null
            }
            val base = connection.serverUrl.trimEnd('/')
            val token = URLEncoder.encode(connection.accessToken, Charsets.UTF_8.name())
            val imageUrl = when {
                primaryImageTag.isBlank() -> ""
                connection.serverKind == HomeServerKind.PLEX -> "$base$primaryImageTag?X-Plex-Token=$token"
                else -> "$base/Items/$id/Images/Primary?maxWidth=600&tag=${URLEncoder.encode(primaryImageTag, Charsets.UTF_8.name())}&ApiKey=$token&api_key=$token"
            }
            val backdropUrl = when {
                backdropImageTag.isBlank() -> null
                connection.serverKind == HomeServerKind.PLEX -> "$base$backdropImageTag?X-Plex-Token=$token"
                else -> "$base/Items/$id/Images/Backdrop/0?maxWidth=1280&tag=${URLEncoder.encode(backdropImageTag, Charsets.UTF_8.name())}&ApiKey=$token&api_key=$token"
            }
            return HomeServerCatalogItem(
                id = id,
                title = name,
                mediaType = mediaType,
                year = productionYear,
                providerIds = providerIds.mapKeys { it.key.lowercase(Locale.US) },
                overview = overview,
                rating = rating,
                imageUrl = imageUrl,
                backdropUrl = backdropUrl,
                addedAt = addedAt,
                sourceRef = sourceRef,
                providerName = connection.displayName.ifBlank {
                    connection.serverName.ifBlank { connection.serverKind.name.lowercase().replaceFirstChar { it.uppercase() } }
                }
            )
        }
    }

    private data class HomeServerMediaSource(
        val id: String,
        val key: String,
        val name: String,
        val path: String,
        val container: String,
        val eTag: String,
        val sizeBytes: Long,
        val transcodingUrl: String,
        val videoWidth: Int,
        val videoHeight: Int,
        val directStreamUrl: String = "",
        val playSessionId: String = "",
        val supportsDirectPlay: Boolean? = null,
        val supportsDirectStream: Boolean? = null,
        val supportsTranscoding: Boolean? = null,
        val requiredHttpHeaders: Map<String, String> = emptyMap(),
        val variantKey: String = "",
        val videoCodec: String = "",
        val videoProfile: String = "",
        val audioCodec: String = "",
        val audioProfile: String = "",
        val videoBitDepth: Int = 0,
        val mediaIndex: Int = 0,
        val previewDurationMs: Long = 0L,
        val previewPartCount: Int = 1,
        val partIndex: Int = 0
    )

}







private object HomeServerXmlRegexCache {
    private val regexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    fun getRegex(name: String): Regex {
        return regexCache.getOrPut(name) {
            Regex("\\b${Regex.escape(name)}=[\"']([^\"']*)[\"']")
        }
    }
}
internal object HomeServerRegexes {
    val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    val NON_ALPHA_NUM_REGEX = Regex("[^a-z0-9]+")
    val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}]+")
    val ARTICLES_REGEX = Regex("\\b(the|a|an)\\b")
    val MULTI_SPACE_REGEX = Regex("\\s+")
    val CONNECTION_ID_SANITIZER_REGEX = Regex("[^a-z0-9:._-]+")
    val NON_ALPHA_NUM_STRICT_REGEX = Regex("[^a-z0-9]")
    val PLEX_DEVICE_REGEX = Regex(
    """<Device\b([^>]*)>(.*?)</Device>|<Device\b([^>]*)/>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)
    val PLEX_CONNECTION_REGEX = Regex("""<Connection\b([^>]*)/?\s*>""", RegexOption.IGNORE_CASE)
}
