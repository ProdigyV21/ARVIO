package com.arflix.tv.data.repository

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.api.*
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonBehaviorHints
import com.arflix.tv.data.model.AddonInstallSource
import com.arflix.tv.data.model.AddonSetup
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonStreamResult
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.Episode
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.QualityFilterConfig
import com.arflix.tv.data.model.RuntimeKind
import com.arflix.tv.data.model.SportsAddonCapabilities
import com.arflix.tv.data.model.StreamIntegrationType
import com.arflix.tv.data.telegram.TelegramSourceResolver
import com.arflix.tv.data.usenet.UsenetRepository
import com.arflix.tv.data.model.ProxyHeaders as ModelProxyHeaders
import com.arflix.tv.data.model.StreamBehaviorHints as ModelStreamBehaviorHints
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StalkerVodLink
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.AnimeMapper
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.BRAZILIAN_PORTUGUESE
import com.arflix.tv.util.Constants
import com.arflix.tv.util.appString
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.videoResolution
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import retrofit2.HttpException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.streamDataStore: DataStore<Preferences> by preferencesDataStore(name = "stream_prefs")

/**
 * Addon id families that are never treated as native addon items: TMDB lookups resolve
 * IMDb/TMDB ids, and ARVIO maps the anime families through its own anime pipeline.
 */
internal val NON_NATIVE_META_ID_FAMILIES = listOf("tt", "tmdb:", "imdb:", "kitsu:", "mal:", "anilist:", "anidb:", "tvdb:")

/**
 * Callback for streaming results as they arrive -
 */
typealias StreamCallback = (streams: List<StreamSource>?, addonId: String, addonName: String, error: Exception?) -> Unit

internal data class EpisodeIdCandidate(
    val contentId: String,
    val label: String,
    val preferAnimePath: Boolean
)

internal fun buildEpisodeIdCandidates(
    seriesId: String,
    animeQuery: String?,
    tmdbEpisodeId: String?,
    preferNativeAnimeIds: Boolean,
    includeTmdbCandidate: Boolean = true
): List<EpisodeIdCandidate> {
    val animeCandidate = animeQuery
        ?.takeIf { it.isNotBlank() && it != seriesId }
        ?.let { EpisodeIdCandidate(it, "kitsu", preferAnimePath = true) }
    val tmdbCandidate = tmdbEpisodeId
        ?.takeIf { includeTmdbCandidate }
        ?.takeIf { it.isNotBlank() && it != seriesId && it != animeQuery }
        ?.let { EpisodeIdCandidate(it, "tmdb", preferAnimePath = true) }
    val imdbCandidate = EpisodeIdCandidate(seriesId, "imdb", preferAnimePath = false)

    val ordered = if (preferNativeAnimeIds) {
        listOfNotNull(animeCandidate, tmdbCandidate, imdbCandidate)
    } else {
        listOfNotNull(imdbCandidate, animeCandidate, tmdbCandidate)
    }

    return ordered.distinctBy { "${it.contentId}|${it.preferAnimePath}" }
}

internal fun buildTmdbEpisodeIdCandidate(
    tmdbId: Int?,
    season: Int,
    episode: Int,
    supportsTmdbIds: Boolean
): String? {
    if (tmdbId == null || !supportsTmdbIds) return null
    return "tmdb:$tmdbId:$season:$episode"
}

internal fun buildEpisodeAddonLookupIds(imdbId: String, tmdbId: Int?): List<String> {
    return buildList {
        add(imdbId)
        if (tmdbId != null) add("tmdb:$tmdbId")
    }.distinct()
}

internal fun buildNativeAnimeRetryCandidates(
    seriesId: String,
    animeQuery: String?,
    tmdbEpisodeId: String?
): List<EpisodeIdCandidate> {
    return buildEpisodeIdCandidates(
        seriesId = seriesId,
        animeQuery = animeQuery,
        tmdbEpisodeId = tmdbEpisodeId,
        preferNativeAnimeIds = true,
        includeTmdbCandidate = true
    ).filterNot { it.label == "imdb" }
}

internal fun shouldTryNativeAnimeFallback(
    genreIds: List<Int>,
    originalLanguage: String?,
    nativeAnimeAddonAvailable: Boolean
): Boolean {
    if (!nativeAnimeAddonAvailable) return false
    if (!genreIds.contains(16)) return false // TMDB Animation genre
    val language = originalLanguage?.trim()?.lowercase(Locale.US)
    return language.isNullOrBlank() || language == "ja"
}

/**
 * A source list with the Telegram results an earlier Telegram search found. With "only search
 * Telegram when clicking" those live in the Telegram lookup's cache, not in the saved source list,
 * so every path that returns a saved list adds them here.
 */
internal fun withCachedTelegramSources(
    streams: List<StreamSource>,
    telegramCached: List<StreamSource>
): List<StreamSource> =
    if (telegramCached.isEmpty()) streams
    else (streams + telegramCached).distinctBy(::providerScopedStreamIdentity)

internal fun providerScopedStreamIdentity(stream: StreamSource): String {
    return listOf(
        stream.addonId.trim(),
        stream.url?.trim().orEmpty(),
        stream.source.trim()
    ).joinToString("|")
}

internal fun streamAddonConfigurationFingerprint(addons: List<Addon>): String {
    return addons.joinToString("\n") { addon ->
        val manifest = addon.manifest
        val manifestResources: List<AddonResource>? = manifest?.resources
        val manifestTypes: List<String>? = manifest?.types
        val manifestPrefixes: List<String>? = manifest?.idPrefixes
        val resources = manifestResources.orEmpty().joinToString(";") { resource ->
            val resourceTypes: List<String>? = resource.types
            listOf(
                resource.name,
                resourceTypes.orEmpty().joinToString(","),
                resource.idPrefixes.orEmpty().joinToString(",")
            ).joinToString(":")
        }
        listOf(
            addon.id,
            addon.isInstalled.toString(),
            addon.isEnabled.toString(),
            addon.runtimeKind.name,
            addon.type.name,
            addon.installSource.name,
            addon.url.orEmpty(),
            addon.transportUrl.orEmpty(),
            manifest?.id.orEmpty(),
            manifest?.version.orEmpty(),
            manifestTypes.orEmpty().joinToString(","),
            manifestPrefixes.orEmpty().joinToString(","),
            resources
        ).joinToString("|")
    }
}

internal fun streamAddonConfigurationRevision(addons: List<Addon>): String {
    val fingerprint = streamAddonConfigurationFingerprint(addons)
    return MessageDigest.getInstance("SHA-256")
        .digest(fingerprint.toByteArray(Charsets.UTF_8))
        .take(12)
        .joinToString("") { byte -> "%02x".format(byte) }
}

internal fun usesSlowAggregatorTimeout(addon: Addon): Boolean {
    val haystack = listOf(
        addon.id,
        addon.name,
        addon.url.orEmpty(),
        addon.transportUrl.orEmpty(),
        addon.manifest?.id.orEmpty(),
        addon.manifest?.name.orEmpty()
    ).joinToString(" ").lowercase(Locale.US)
    return haystack.contains("aiostreams") ||
        haystack.contains("aio-streams") ||
        haystack.contains("comet") ||
        haystack.contains("mediafusion") ||
        haystack.contains("hdhub") ||
        haystack.contains("pengu")
}

// --- HubCloud/HubDrive URL classification (pure, unit-tested) --------------------
// Kept top-level + internal so the host-gating and link-selection logic can be
// exercised without spinning up the repository or the network.

// Registrable-name labels of the HubCloud/HubDrive family. Matched exactly against
// a host's second-level label (see [registrableLabel]) so a look-alike such as
// `hubcloud.evil.com` — which merely *contains* "hubcloud" — is not treated as one
// of ours. TLDs vary (.cx/.ist/.one/.dev), so we key on the label, not the domain.
internal val HUB_DOMAIN_LABELS = setOf("hubcloud", "hubdrive", "hubcdn", "gamerxyt")
internal val HUB_GATED_DOMAIN_LABELS = setOf("hubcloud", "hubdrive")

/** Second-level label of a host: hubcloud.cx -> "hubcloud", pixel.hubcloud.cx -> "hubcloud". */
internal fun registrableLabel(host: String): String {
    val labels = host.split('.').filter { it.isNotEmpty() }
    return when {
        labels.size >= 2 -> labels[labels.size - 2]
        else -> labels.lastOrNull().orEmpty()
    }
}

/** Exact HubCloud/HubDrive label for a host, or null for unrelated/look-alike hosts. */
internal fun gatedHubHostLabel(host: String): String? {
    val label = registrableLabel(host.lowercase(Locale.US).removePrefix("www."))
    return label.takeIf(HUB_GATED_DOMAIN_LABELS::contains)
}

/** True when the URL is a resolvable HubCloud/HubDrive *page* (not a direct file endpoint). */
internal fun isHubCloudPageUrl(url: String): Boolean {
    // Stream URLs may append request headers after `|`; classify the URL portion only.
    val parsed = try {
        java.net.URI(url.substringBefore('|').trim())
    } catch (_: Exception) {
        null
    } ?: return false
    val host = parsed.host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
    if (gatedHubHostLabel(host) == null) return false
    val path = parsed.path?.lowercase(Locale.US).orEmpty()
    // Direct file endpoints on the same domain (e.g. pixel.hubcloud.cx/?id=...) have
    // no such path and are left as-is.
    return path.contains("/drive/") || path.contains("/video/") ||
        path.contains("/file/") || path.contains("/s/")
}

/**
 * True for anti-leech landing pages that carry the real file in a ?link=/?url=
 * parameter. Gated so a legitimate proxy/auth URL with such a parameter is never
 * rewritten: the host must match an explicitly supported registrable label.
 */
internal fun isEmbeddedLinkLandingHost(url: String): Boolean {
    val parsed = try {
        java.net.URI(url)
    } catch (_: Exception) {
        null
    } ?: return false
    val host = parsed.host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
    return HUB_DOMAIN_LABELS.contains(registrableLabel(host))
}

/**
 * Best direct link from a HubCloud links page, best-first: a signed R2 object
 * (range + no gate), then FSL file servers, then the PixelServer 10Gbps redirect.
 */
internal fun pickHubCloudDirectLink(hrefs: List<String>): String? {
    fun firstMatching(predicate: (String) -> Boolean): String? = hrefs.firstOrNull(predicate)
    return firstMatching { it.contains("r2.cloudflarestorage.com", true) || it.contains("r2.dev", true) ||
            it.contains("response-content-disposition=attachment", true) }
        ?: firstMatching { it.contains("fsl.", true) && (it.contains("token=", true) ||
            it.contains(".mkv", true) || it.contains(".mp4", true)) }
        ?: firstMatching { it.contains("pixel.", true) }
        ?: firstMatching { it.contains("workers.dev", true) }
}

/** URL with the query string stripped — safe for logging (drops signed tokens). */
internal fun redactUrlForLog(url: String?): String {
    val raw = url?.trim().orEmpty()
    if (raw.isBlank()) return ""
    val cut = raw.indexOf('?')
    return if (cut >= 0) raw.substring(0, cut) + "?…" else raw
}

/**
 * Repository for stream resolution from Stremio addons
 * Enhanced with addon management
 */
private object StreamRepoRegexes {
    val hubHrefRegex = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    val hubVarUrlRegex = Regex("""var\s+url\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)

    private val filterRegexCache = object : java.util.LinkedHashMap<String, Regex>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>?): Boolean {
            return size > 128
        }
    }

    fun getOrPutFilterRegex(pattern: String): Regex {
        synchronized(filterRegexCache) {
            return filterRegexCache.getOrPut(pattern) { Regex(pattern, RegexOption.IGNORE_CASE) }
        }
    }
}

/** How long a source search outlives the page that started it, for the next screen to take over. */
private const val SOURCE_SEARCH_LINGER_MS = 3_000L
/** Subtitle lists change slowly, but some addons hand out links that expire. */
private const val SUBTITLE_LIST_TTL_MS = 5 * 60_000L
/** An empty answer is often an addon that was still waking up: ask again soon. */
private const val SUBTITLE_EMPTY_LIST_TTL_MS = 15_000L

@Singleton
class StreamRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamApi: StreamApi,
    private val okHttpClient: OkHttpClient,
    private val profileManager: ProfileManager,
    private val animeMapper: AnimeMapper,
    private val iptvRepository: IptvRepository,
    private val httpLocalScraperRuntime: HttpLocalScraperRuntime,
    private val homeServerRepository: HomeServerRepository,
    private val invalidationBus: CloudSyncInvalidationBus,
    private val telegramSourceResolver: TelegramSourceResolver,
    private val streamIntegrationRepository: StreamIntegrationRepository,
    private val youTubeExtractor: InAppYouTubeExtractor = InAppYouTubeExtractor(),
    private val partnerDelivery: dagger.Lazy<PartnerDeliveryRepository>? = null,
    private val usenetRepository: dagger.Lazy<UsenetRepository>? = null
) {
    private val gson = Gson()
    private val TAG = "StreamRepository"
    private val openSubtitlesUrl = "https://opensubtitles-v3.strem.io/subtitles"
    private data class CachedStreamResult(
        val result: StreamResult,
        val createdAtMs: Long,
        // Addon messages of the search that filled this entry, so a prefetched list still says
        // why an addon had nothing. On disk only links to other apps are kept: an old error is
        // no longer news.
        val notices: List<AddonNotice> = emptyList()
    )
    private data class PersistedStreamResultPayload(
        val streams: List<StreamSource>,
        val subtitles: List<Subtitle>,
        val createdAtMs: Long,
        // Null in lists saved by older versions.
        val externalLinks: List<AddonNotice>? = null
    )
    private data class CachedResolvedStream(
        val stream: StreamSource,
        val createdAtMs: Long
    )
    data class LastGoodPlaybackPreference(
        val addonId: String = "",
        val source: String = "",
        val bingeGroup: String? = null
    )
    private val streamResultCache = mutableMapOf<String, CachedStreamResult>()
    private val resolvedStreamCache = ConcurrentHashMap<String, CachedResolvedStream>()
    private data class CachedAddonMeta(val meta: StremioMetaPreview, val createdAtMs: Long)
    private val addonMetaCache = ConcurrentHashMap<String, CachedAddonMeta>()
    // Cache getStreamAddons() result per content type, invalidated when addon list changes.
    // Avoids re-iterating all addon manifests on every stream resolution call.
    private val streamAddonsCache = mutableMapOf<String, List<Addon>>()
    private var cachedStreamAddonsFingerprint: String? = null
    private val stremioAddonRuntime = StremioAddonRuntime(
        movieResolver = { addon, request ->
            fetchMovieStreamsFromAddon(
                addon = addon,
                imdbId = request.imdbId,
                title = request.title,
                year = request.year,
                nativeType = request.nativeType
            )
        },
        episodeResolver = { addon, request ->
            fetchEpisodeStreamsFromAddon(
                addon = addon,
                imdbId = request.imdbId,
                season = request.season,
                episode = request.episode,
                tmdbId = request.tmdbId,
                tvdbId = request.tvdbId,
                genreIds = request.genreIds,
                originalLanguage = request.originalLanguage,
                title = request.title,
                animeQueryOverride = request.animeQueryOverride,
                airDate = request.airDate,
                nativeType = request.nativeType
            )
        }
    )
    private val addonRuntimes: Map<RuntimeKind, AddonRuntime> = listOf(
        stremioAddonRuntime
    ).associateBy { it.kind }
    private val addonRuntimeAggregator = AddonRuntimeAggregator(addonRuntimes)
    internal data class AddonRuntimeHealth(
        var fetchSuccesses: Int = 0,
        var fetchFailures: Int = 0,
        var playbackStarts: Int = 0,
        var playbackFailures: Int = 0,
        var avgFetchLatencyMs: Long = 0L,
        var avgStartupMs: Long = 0L,
        var consecutiveFailures: Int = 0
    )
    private val addonRuntimeHealth = mutableMapOf<String, AddonRuntimeHealth>()
    private data class PlaybackHostHealth(
        var failures: Int = 0,
        var successes: Int = 0,
        var lastFailureAtMs: Long = 0L,
        val failedSources: MutableSet<String> = ConcurrentHashMap.newKeySet(),
        var perFileResolver: Boolean = false
    )
    private val playbackHostHealth = ConcurrentHashMap<String, PlaybackHostHealth>()
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sourceSearches = SharedSearches<ProgressiveStreamResult>(repositoryScope, SOURCE_SEARCH_LINGER_MS)
    private val subtitleLookups = SharedLookup<List<Subtitle>>(repositoryScope) { found ->
        if (found.isEmpty()) SUBTITLE_EMPTY_LIST_TTL_MS else SUBTITLE_LIST_TTL_MS
    }
    @Volatile private var addonHealthLoadedProfileId: String? = null

    // Precompiled quality filters cached in memory to avoid DataStore reads and regex compilation in hot path
    private data class PrecompiledQualityFilter(
        val regexes: List<Regex>,
        val isEmpty: Boolean = regexes.isEmpty()
    )
    @Volatile private var cachedQualityFilters = PrecompiledQualityFilter(emptyList(), isEmpty = true)

    // Addons are account-level/shared. Profile-specific keys are kept only for
    // migration from older builds and old cloud payloads.
    private val sharedAddonsKey = stringPreferencesKey("shared_installed_addons_v1")
    private val sharedPendingAddonsKey = stringPreferencesKey("shared_pending_addons_v1")
    private val addonManifestCacheKey = stringPreferencesKey("addon_manifest_cache_v1")
    private val addonManifestVersionCodeKey = intPreferencesKey("addon_manifest_refresh_version_code")
    private val addonManifestsRefreshedAtKey = longPreferencesKey("addon_manifests_refreshed_at")
    private val manifestRefreshMutex = Mutex()
    private val addonManifestAutoRefreshIntervalMs = 15 * 60_000L
    private val addonManifestCacheType = TypeToken.getParameterized(
        Map::class.java,
        String::class.java,
        AddonManifestCacheEntry::class.java
    ).type
    private fun addonsKey() = profileManager.profileStringKey("installed_addons")
    private fun addonsKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "installed_addons")
    private fun pendingAddonsKey() = profileManager.profileStringKey("pending_addons")
    private fun pendingAddonsKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "pending_addons")
    private fun hiddenBuiltInAddonsKey() = profileManager.profileStringKey("hidden_builtin_addons_v1")
    private fun lastGoodPlaybackKey(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?
    ) = profileManager.profileStringKey(
        "last_good_playback_${mediaType.name.lowercase(Locale.US)}_${tmdbId}_${season ?: 0}_${episode ?: 0}"
    )
    private fun torrServerBaseUrlKey() = profileManager.profileStringKey("torrserver_base_url_v1")
    private fun addonHealthKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "addon_health_v1")
    private val qualityFiltersKey = stringPreferencesKey("quality_filters")
    private val streamResultCacheBundleType = TypeToken.getParameterized(Map::class.java, String::class.java, PersistedStreamResultPayload::class.java).type
    private val streamResultCacheDiskTtlMs = 4 * 60 * 60_000L
    private val streamResultCacheDiskStaleGraceMs = 5 * 60_000L
    private val streamResultCacheDiskMaxEntries = 320
    private fun streamResultCacheBundleKey(profileId: String): Preferences.Key<String> =
        stringPreferencesKey("profile_${profileId}_stream_result_cache_v2")
    private fun streamResultCacheEntryKey(cacheKey: String): String {
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(cacheKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        return hash.take(16)
    }

    private fun decodeStreamResultCacheBundle(raw: String): Map<String, PersistedStreamResultPayload> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            gson.fromJson(raw, streamResultCacheBundleType) as? Map<String, PersistedStreamResultPayload> ?: emptyMap()
        }.getOrElse {
            Log.w(TAG, "[StreamCache][Decode] malformed stream result cache payload")
            emptyMap()
        }
    }

    private fun isStreamCacheFresh(cached: CachedStreamResult, graceMs: Long = 0L): Boolean {
        val ageMs = System.currentTimeMillis() - cached.createdAtMs
        val ttlMs = cacheTtlMsFor(cached.result)
        return ageMs <= (ttlMs + graceMs)
    }

    private suspend fun loadPersistedStreamResult(
        profileId: String,
        cacheKey: String,
        graceMs: Long = 0L
    ): CachedStreamResult? = withContext(Dispatchers.IO) {
        val entryKey = streamResultCacheEntryKey(cacheKey)
        val raw = context.streamDataStore.data.first()[streamResultCacheBundleKey(profileId)].orEmpty()
        val payload = decodeStreamResultCacheBundle(raw)[entryKey] ?: return@withContext null
        val cached = CachedStreamResult(
            result = StreamResult(payload.streams, payload.subtitles),
            createdAtMs = payload.createdAtMs,
            notices = payload.externalLinks.orEmpty()
        )
        if (isStreamCacheFresh(cached, graceMs)) cached else null
    }

    private fun persistStreamResult(profileId: String, cacheKey: String, cached: CachedStreamResult) {
        val entryKey = streamResultCacheEntryKey(cacheKey)
        val payload = PersistedStreamResultPayload(
            streams = cached.result.streams,
            subtitles = cached.result.subtitles,
            createdAtMs = cached.createdAtMs,
            externalLinks = cached.notices.filter { it.opensOtherApp }
        )
        repositoryScope.launch {
            runCatching {
                val bundleKey = streamResultCacheBundleKey(profileId)
                val now = System.currentTimeMillis()
                val raw = context.streamDataStore.data.first()[bundleKey].orEmpty()
                val decoded = decodeStreamResultCacheBundle(raw).toMutableMap()
                decoded[entryKey] = payload
                val trimmed = decoded.entries
                    .filter { now - it.value.createdAtMs <= streamResultCacheDiskTtlMs + streamResultCacheDiskStaleGraceMs }
                    .sortedByDescending { it.value.createdAtMs }
                    .take(streamResultCacheDiskMaxEntries)
                    .associate { it.key to it.value }
                context.streamDataStore.edit { prefs ->
                    if (trimmed.isEmpty()) {
                        prefs.remove(bundleKey)
                    } else {
                        prefs[bundleKey] = gson.toJson(trimmed)
                    }
                }
            }.onFailure {
                Log.w(TAG, "[StreamCache][Persist] failed key=$cacheKey reason=${it::class.java.simpleName}")
            }
        }
    }

    init {
        repositoryScope.launch {
            ensureAddonHealthLoaded()
            loadQualityFiltersCache()
        }
    }

    /**
     * Load and cache quality filters on init to avoid DataStore reads in hot path.
     * Filters are precompiled for efficient matching during stream resolution.
     */
    private suspend fun loadQualityFiltersCache() {
        runCatching {
            val json = context.settingsDataStore.data.first()[qualityFiltersKey].orEmpty()
            if (json.isBlank()) {
                cachedQualityFilters = PrecompiledQualityFilter(emptyList(), isEmpty = true)
            } else {
                val filters = gson.fromJson<List<QualityFilterConfig>>(
                    json,
                    TypeToken.getParameterized(List::class.java, QualityFilterConfig::class.java).type
                ).orEmpty()
                    .filter { it.enabled && it.regexPattern.isNotBlank() }
                val regexes = filters.mapNotNull { filter ->
                    try { StreamRepoRegexes.getOrPutFilterRegex(filter.regexPattern) } catch (e: Exception) { null }
                }
                cachedQualityFilters = PrecompiledQualityFilter(regexes, isEmpty = regexes.isEmpty())
            }
        }.onFailure {
            cachedQualityFilters = PrecompiledQualityFilter(emptyList(), isEmpty = true)
        }
    }

    /**
     * Update cached quality filters after settings change.
     * Called from SettingsViewModel when filters are added/toggled/deleted.
     * Precompiles regexes to avoid compilation cost during stream checks.
     */
    fun updateQualityFiltersCache(filters: List<QualityFilterConfig>) {
        val enabledFilters = filters.filter { it.enabled && it.regexPattern.isNotBlank() }
        val regexes = enabledFilters.mapNotNull { filter ->
            try { StreamRepoRegexes.getOrPutFilterRegex(filter.regexPattern) } catch (e: Exception) { null }
        }
        cachedQualityFilters = PrecompiledQualityFilter(regexes, isEmpty = regexes.isEmpty())
        synchronized(streamResultCache) { streamResultCache.clear() }
    }
    fun observeTorrServerBaseUrl(): Flow<String> =
        profileManager.activeProfileId.combine(context.streamDataStore.data) { _, prefs ->
            prefs[torrServerBaseUrlKey()].orEmpty()
        }

    suspend fun setTorrServerBaseUrl(raw: String) {
        // Allow blank to reset to default autodetect.
        context.streamDataStore.edit { prefs -> prefs[torrServerBaseUrlKey()] = raw.trim() }
        invalidationBus.markDirty(CloudSyncScope.PROFILE_SETTINGS, profileManager.getProfileIdSync(), "torrserver url")
    }

    suspend fun exportTorrServerBaseUrlForProfile(profileId: String): String {
        val key = profileManager.profileStringKeyFor(profileId, "torrserver_base_url_v1")
        return context.streamDataStore.data.first()[key].orEmpty()
    }

    suspend fun importTorrServerBaseUrlForProfile(profileId: String, raw: String?) {
        val key = profileManager.profileStringKeyFor(profileId, "torrserver_base_url_v1")
        val value = raw.orEmpty().trim()
        context.streamDataStore.edit { prefs ->
            if (value.isBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = value
            }
        }
    }

    // Default addons - only built-in sources that work without configuration
    // Users must add their own streaming addons via Settings > Addons
    private val defaultAddons = listOf(
        AddonConfig(
            id = "opensubtitles",
            name = "OpenSubtitles v3",
            baseUrl = "https://opensubtitles-v3.strem.io/subtitles",
            type = AddonType.SUBTITLE,
            isEnabled = true
        )
    )

    private fun decodeHiddenBuiltIns(prefs: Preferences): Set<String> {
        val raw = prefs[hiddenBuiltInAddonsKey()].orEmpty()
        if (raw.isBlank()) return emptySet()
        return runCatching {
            val type = TypeToken.getParameterized(List::class.java, String::class.java).type
            val items: List<String> = gson.fromJson(raw, type) ?: emptyList()
            items.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet())
    }

    private suspend fun hideBuiltInAddon(addonId: String) {
        val trimmed = addonId.trim()
        if (trimmed.isBlank()) return
        context.streamDataStore.edit { prefs ->
            val hidden = decodeHiddenBuiltIns(prefs).toMutableSet()
            hidden.add(trimmed)
            prefs[hiddenBuiltInAddonsKey()] = gson.toJson(hidden.toList())
        }
        invalidationBus.markDirty(CloudSyncScope.ADDONS, profileManager.getProfileIdSync(), "hide builtin addon")
    }

    // ========== Addon Management ==========

    val personalAddons: Flow<List<Addon>> =
        context.streamDataStore.data.map { prefs ->
            val addons = readSharedOrLegacyAddons(prefs) ?: getDefaultAddonList()
            enforceOpenSubtitles(addons).map { sanitizeAddonDisplayName(it) }
        }

    val installedAddons: Flow<List<Addon>> = if (!com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED || partnerDelivery == null) {
        personalAddons
    } else kotlinx.coroutines.flow.combine(personalAddons, partnerDelivery.get().deliveries) { personal, delivery ->
        personal.filterNot { PartnerCatalogs.isManaged(it.id) } + delivery?.addons.orEmpty()
    }

    private fun readSharedOrLegacyAddons(prefs: Preferences): List<Addon>? {
        parseAddons(prefs[sharedAddonsKey])?.takeIf { it.isNotEmpty() }?.let { return it }
        parseAddons(prefs[sharedPendingAddonsKey])?.takeIf { it.isNotEmpty() }?.let { return it }

        val merged = LinkedHashMap<String, Addon>()
        fun mergeFrom(json: String?) {
            parseAddons(json).orEmpty().forEach { addon -> merged.putIfAbsent(addon.id, addon) }
        }

        val activeProfileId = profileManager.getProfileIdSync()
        mergeFrom(prefs[addonsKeyFor(activeProfileId)])
        mergeFrom(prefs[pendingAddonsKeyFor(activeProfileId)])
        mergeFrom(prefs[addonsKeyFor("default")])
        mergeFrom(prefs[pendingAddonsKeyFor("default")])
        prefs.asMap().forEach { (key, value) ->
            val keyName = key.name
            if (keyName.endsWith("_installed_addons") || keyName.endsWith("_pending_addons")) {
                mergeFrom(value as? String)
            }
        }
        return merged.values.takeIf { it.isNotEmpty() }?.toList()
    }

    private fun getDefaultAddonList(): List<Addon> {
        return defaultAddons.map { config ->
            Addon(
                id = config.id,
                name = config.name,
                version = "1.0.0",
                description = when (config.id) {
                    "opensubtitles" -> context.appString(R.string.addon_opensubtitles_description)
                    else -> ""
                },
                isInstalled = true,
                isEnabled = true,
                type = config.type,
                url = config.baseUrl,
                transportUrl = getTransportUrl(config.baseUrl)
            )
        }
    }

    private fun canonicalOpenSubtitles(addon: Addon? = null): Addon {
        // Preserve the user's enabled/disabled choice. The addon is always kept installed
        // so the toggle remains visible, but users can disable it to turn OpenSubtitles off.
        val preservedEnabled = addon?.isEnabled ?: true
        return (addon ?: Addon(
            id = "opensubtitles",
            name = "OpenSubtitles v3",
            version = "1.0.0",
            description = context.appString(R.string.addon_opensubtitles_description),
            isInstalled = true,
            isEnabled = preservedEnabled,
            type = AddonType.SUBTITLE,
            url = openSubtitlesUrl,
            transportUrl = openSubtitlesUrl
        )).copy(
            id = "opensubtitles",
            name = "OpenSubtitles v3",
            version = addon?.version ?: "1.0.0",
            description = context.appString(R.string.addon_opensubtitles_description),
            isInstalled = true,
            isEnabled = preservedEnabled,
            type = AddonType.SUBTITLE,
            url = openSubtitlesUrl,
            transportUrl = openSubtitlesUrl
        )
    }

    private fun enforceOpenSubtitles(addons: List<Addon>): List<Addon> {
        val merged = LinkedHashMap<String, Addon>()
        addons.forEach { addon ->
            if (addon.id == "opensubtitles") {
                merged["opensubtitles"] = canonicalOpenSubtitles(addon)
            } else if (!merged.containsKey(addon.id)) {
                merged[addon.id] = addon
            }
        }
        if (!merged.containsKey("opensubtitles")) {
            merged["opensubtitles"] = canonicalOpenSubtitles()
        }
        return merged.values.toList()
    }

    suspend fun toggleAddon(addonId: String) {
        val now = System.currentTimeMillis()
        updateAddons { current ->
            current.map { addon ->
                if (addon.id == addonId) addon.copy(isEnabled = !addon.isEnabled, setupUpdatedAt = now) else addon
            }
        }
    }

    private suspend fun hydrateCustomAddon(
        url: String,
        customName: String? = null,
        probeParentConfigurePage: Boolean = true
    ): Addon {
        val normalizedUrl = resolveAddonInstallUrl(url)
        if (normalizedUrl.isBlank()) {
            throw IllegalArgumentException(context.appString(R.string.addon_error_url_empty))
        }
        val fetchedAt = System.currentTimeMillis()

        httpLocalScraperRuntime.fetchInstallCandidate(
            url = normalizedUrl,
            customName = customName
        )?.let { candidate ->
            val addonId = buildAddonInstanceId(candidate.manifest.id, normalizedUrl)
            return Addon(
                id = addonId,
                name = candidate.name,
                version = candidate.version,
                description = candidate.description,
                isInstalled = true,
                isEnabled = true,
                type = AddonType.CUSTOM,
                url = normalizedUrl,
                logo = candidate.logo,
                manifest = candidate.manifest,
                transportUrl = candidate.transportUrl,
                metadataUpdatedAt = fetchedAt
            )
        }

        val manifestUrl = getManifestUrl(normalizedUrl)

        val manifest = try {
            streamApi.getAddonManifest(manifestUrl)
        } catch (manifestError: Exception) {
            val candidate = httpLocalScraperRuntime.fetchInstallCandidate(
                url = normalizedUrl,
                customName = customName
            ) ?: throw manifestError
            val addonId = buildAddonInstanceId(candidate.manifest.id, normalizedUrl)
            return Addon(
                id = addonId,
                name = candidate.name,
                version = candidate.version,
                description = candidate.description,
                isInstalled = true,
                isEnabled = true,
                type = AddonType.CUSTOM,
                url = normalizedUrl,
                logo = candidate.logo,
                manifest = candidate.manifest,
                transportUrl = candidate.transportUrl,
                metadataUpdatedAt = fetchedAt
            )
        }

        val transportUrl = getTransportUrl(normalizedUrl)
        val addonManifest = convertToAddonManifest(manifest)
        val resolvedName = customName?.trim()?.takeIf { it.isNotBlank() } ?: manifest.name
        val addonId = buildAddonInstanceId(manifest.id, normalizedUrl)
        val configureUrl = AddonSetup.advertisedConfigureUrl(transportUrl, addonManifest.behaviorHints)
            ?: if (probeParentConfigurePage) findParentConfigureUrl(transportUrl, manifest.id) else null

        val resourceNames = addonManifest.resources.map { it.name }.toSet()
        val hasSubtitles = "subtitles" in resourceNames
        val hasStream = "stream" in resourceNames
        val addonType = when {
            hasSubtitles && !hasStream -> AddonType.SUBTITLE
            else -> AddonType.CUSTOM
        }

        return Addon(
            id = addonId,
            name = resolvedName,
            version = manifest.version,
            description = manifest.description ?: "",
            isInstalled = true,
            // An addon that cannot work before it is set up starts switched off.
            isEnabled = addonManifest.behaviorHints?.configurationRequired != true,
            type = addonType,
            url = normalizedUrl,
            logo = manifest.logo,
            manifest = addonManifest,
            transportUrl = transportUrl,
            configureUrl = configureUrl,
            metadataUpdatedAt = fetchedAt
        )
    }

    /**
     * A configured addon built with the Stremio SDK no longer advertises its settings page.
     * Its unconfigured manifest one path segment up still does, so look there once.
     */
    private suspend fun findParentConfigureUrl(transportUrl: String, manifestId: String): String? {
        val parent = AddonSetup.parentTransportUrl(transportUrl) ?: return null
        return try {
            val parentManifest = streamApi.getAddonManifest("$parent/manifest.json")
            if (parentManifest.id != manifestId) return null
            val hints = parentManifest.behaviorHints
            AddonSetup.advertisedConfigureUrl(
                parent,
                AddonBehaviorHints(
                    configurable = hints?.configurable ?: false,
                    configurationRequired = hints?.configurationRequired ?: false
                )
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    /**
     * Add a custom Stremio addon from URL -
     * Fetches manifest and stores addon info
     */
    suspend fun addCustomAddon(url: String, customName: String? = null): Result<Addon> = withContext(Dispatchers.IO) {
        try {
            val newAddon = hydrateCustomAddon(url, customName)
            installPreparedAddon(newAddon)

            Result.success(newAddon)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            Result.failure(e)
        }
    }

    /**
     * Fetch an addon's manifest without installing it, so the caller can ask the user first.
     */
    suspend fun prepareCustomAddon(url: String): Result<Addon> = withContext(Dispatchers.IO) {
        try {
            Result.success(hydrateCustomAddon(url))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Install an addon returned by [prepareCustomAddon]. [replaceAddonIds] are removed in the
     * same write, used when the user replaces an older setup of the same addon.
     */
    suspend fun installPreparedAddon(addon: Addon, replaceAddonIds: Set<String> = emptySet()) =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val stamped = addon.copy(
                setupUpdatedAt = addon.setupUpdatedAt.takeIf { it > 0L } ?: now,
                metadataUpdatedAt = addon.metadataUpdatedAt.takeIf { it > 0L } ?: (if (addon.manifest != null) now else 0L)
            )
            updateAddons(addedIds = setOf(stamped.id), removedIds = replaceAddonIds - stamped.id) { current ->
                val addons = current.toMutableList()
                val replacedIndex = addons.indexOfFirst { it.id in replaceAddonIds }
                addons.removeAll { it.id == stamped.id || it.id in replaceAddonIds }
                // A replacement keeps the old addon's place in the list.
                if (replacedIndex in 0..addons.size) addons.add(replacedIndex, stamped) else addons.add(stamped)
                addons
            }
        }

    private fun readManifestCacheMap(prefs: Preferences): MutableMap<String, AddonManifestCacheEntry> {
        val raw = prefs[addonManifestCacheKey]
        if (raw.isNullOrBlank()) return linkedMapOf()
        return runCatching {
            val parsed: Map<String, AddonManifestCacheEntry>? = gson.fromJson(raw, addonManifestCacheType)
            parsed?.toMutableMap() ?: linkedMapOf()
        }.getOrDefault(linkedMapOf())
    }

    suspend fun getAddonMetadataCache(): Map<String, AddonManifestCacheEntry> {
        val prefs = context.streamDataStore.data.first()
        return readManifestCacheMap(prefs)
    }

    suspend fun mergeAddonMetadataCache(incoming: Map<String, AddonManifestCacheEntry>) {
        if (incoming.isEmpty()) return
        context.streamDataStore.edit { prefs ->
            val merged = readManifestCacheMap(prefs)
            var changed = false
            for ((rawKey, entry) in incoming) {
                val key = normalizeAddonUrlKey(rawKey).ifBlank { rawKey }
                val existing = merged[key]
                if (existing == null || entry.updatedAt > existing.updatedAt) {
                    val combinedManifest = mergeAddonManifests(
                        stored = existing?.manifest,
                        incoming = entry.manifest,
                        storedMetadataUpdatedAt = existing?.updatedAt ?: 0L,
                        incomingMetadataUpdatedAt = entry.updatedAt,
                        preferIncomingOnTie = true
                    ) ?: continue
                    merged[key] = AddonManifestCacheEntry(
                        manifest = combinedManifest,
                        updatedAt = maxOf(existing?.updatedAt ?: 0L, entry.updatedAt)
                    )
                    changed = true
                }
            }
            if (changed) {
                prefs[addonManifestCacheKey] = gson.toJson(merged)
            }
        }
    }

    private fun isCustomRefreshableAddon(addon: Addon): Boolean {
        return addon.isInstalled &&
            addon.runtimeKind == RuntimeKind.STREMIO &&
            defaultAddons.none { it.id == addon.id } &&
            !addon.url.isNullOrBlank()
    }

    /**
     * True when the app version upgraded or any installed custom addon is missing
     * local manifest metadata (e.g. restored from a legacy cloud snapshot).
     */
    suspend fun needsImmediateAddonManifestRefresh(): Boolean {
        val prefs = context.streamDataStore.data.first()
        val addons = readSharedOrLegacyAddons(prefs).orEmpty().filter(::isCustomRefreshableAddon)
        if (addons.isEmpty()) return false
        if (prefs[addonManifestVersionCodeKey] != BuildConfig.VERSION_CODE) return true
        return addons.any { it.manifest == null || it.metadataUpdatedAt <= 0L }
    }

    /**
     * Refreshes installed custom addon manifests when the app version changes, metadata
     * is missing/incomplete, or the background TTL has elapsed.
     */
    suspend fun refreshInstalledAddonsIfNeeded(force: Boolean = false): AddonRefreshReport? = withContext(Dispatchers.IO) {
        manifestRefreshMutex.withLock {
            val prefs = context.streamDataStore.data.first()
            val addons = readSharedOrLegacyAddons(prefs).orEmpty().filter(::isCustomRefreshableAddon)
            if (addons.isEmpty()) return@withLock null

            val versionMismatch = prefs[addonManifestVersionCodeKey] != BuildConfig.VERSION_CODE
            val missingMetadata = addons.any { it.manifest == null || it.metadataUpdatedAt <= 0L }
            val lastRefreshed = prefs[addonManifestsRefreshedAtKey] ?: 0L
            val ttlExpired = System.currentTimeMillis() - lastRefreshed > addonManifestAutoRefreshIntervalMs
            if (!force && !versionMismatch && !missingMetadata && !ttlExpired) return@withLock null
            // A failed legacy manifest must not restart a refresh on every Home reload.
            if (!force && System.currentTimeMillis() - lastRefreshed in 0L until 60_000L) return@withLock null

            refreshInstalledAddonsLocked()
        }
    }

    /**
     * Refresh all installed custom addons by re-fetching manifests, invalidating stream caches,
     * and returning a refresh report.
     */
    suspend fun refreshInstalledAddons(): AddonRefreshReport = withContext(Dispatchers.IO) {
        manifestRefreshMutex.withLock { refreshInstalledAddonsLocked() }
    }

    private suspend fun refreshInstalledAddonsLocked(): AddonRefreshReport {
        val currentAddons = installedAddons.first()
        var refreshedCount = 0
        var failedCount = 0
        val now = System.currentTimeMillis()

        val updatedAddons = currentAddons.map { oldAddon ->
            val isRefreshable = oldAddon.isInstalled &&
                oldAddon.runtimeKind == RuntimeKind.STREMIO &&
                defaultAddons.none { it.id == oldAddon.id }
            val addonUrl = oldAddon.url?.takeIf { isRefreshable && it.isNotBlank() }
            if (addonUrl == null) {
                oldAddon
            } else {
                try {
                    val hydrated = withTimeoutOrNull(6_000L) {
                        hydrateCustomAddon(
                            url = addonUrl,
                            customName = oldAddon.name,
                            probeParentConfigurePage = oldAddon.configureUrl == null
                        )
                    } ?: throw java.io.IOException("Addon manifest refresh timed out")
                    refreshedCount++
                    hydrated.copy(
                        id = oldAddon.id,
                        url = oldAddon.url,
                        transportUrl = hydrated.transportUrl ?: oldAddon.transportUrl,
                        configureUrl = hydrated.configureUrl ?: oldAddon.configureUrl,
                        isEnabled = oldAddon.isEnabled,
                        isInstalled = oldAddon.isInstalled,
                        runtimeKind = oldAddon.runtimeKind,
                        installSource = oldAddon.installSource,
                        setupUpdatedAt = oldAddon.setupUpdatedAt,
                        metadataUpdatedAt = now
                    )
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w(TAG, "[AddonRefresh] Failed to refresh addon ${oldAddon.id} from $addonUrl", e)
                    failedCount++
                    oldAddon
                }
            }
        }

        val originalsById = currentAddons.associateBy { it.id }
        val refreshedById = updatedAddons.associateBy { it.id }
        updateAddons(stampChange = false) { latest ->
            // A slow refresh must not undo an install, removal or toggle made while fetching,
            // while still letting refreshed manifest metadata land on concurrently toggled entries.
            latest.map { addon ->
                val refreshed = refreshedById[addon.id] ?: return@map addon
                if (addon.url != originalsById[addon.id]?.url || refreshed.metadataUpdatedAt < addon.metadataUpdatedAt) return@map addon
                if (addon == originalsById[addon.id]) {
                    refreshed
                } else {
                    addon.copy(
                        version = refreshed.version.ifBlank { addon.version },
                        description = refreshed.description.ifBlank { addon.description },
                        logo = refreshed.logo ?: addon.logo,
                        manifest = mergeAddonManifests(addon.manifest, refreshed.manifest,
                            addon.metadataUpdatedAt, refreshed.metadataUpdatedAt, preferIncomingOnTie = false),
                        configureUrl = refreshed.configureUrl ?: addon.configureUrl,
                        metadataUpdatedAt = maxOf(addon.metadataUpdatedAt, refreshed.metadataUpdatedAt)
                    )
                }
            }
        }

        synchronized(streamResultCache) { streamResultCache.clear() }
        resolvedStreamCache.clear()
        synchronized(streamAddonsCache) {
            streamAddonsCache.clear()
            cachedStreamAddonsFingerprint = null
        }

        runCatching {
            val activeProfileId = profileManager.getProfileIdSync()
            val bundleKey = streamResultCacheBundleKey(activeProfileId)
            context.streamDataStore.edit { prefs ->
                prefs.remove(bundleKey)
                val cacheMap = readManifestCacheMap(prefs)
                for (addon in updatedAddons) {
                    val manifest = addon.manifest ?: continue
                    val key = normalizeAddonUrlKey(addon.url).ifBlank { addon.id }
                    val cached = cacheMap[key]
                    if (key.isNotBlank() && addon.metadataUpdatedAt > 0L && (cached == null || addon.metadataUpdatedAt > cached.updatedAt)) {
                        cacheMap[key] = AddonManifestCacheEntry(manifest, addon.metadataUpdatedAt)
                    }
                }
                prefs[addonManifestCacheKey] = gson.toJson(cacheMap)
                prefs[addonManifestVersionCodeKey] = BuildConfig.VERSION_CODE
                prefs[addonManifestsRefreshedAtKey] = now
            }
        }

        return AddonRefreshReport(refreshed = refreshedCount, failed = failedCount)
    }

    private suspend fun installHttpLocalScraperCandidate(
        normalizedUrl: String,
        candidate: HttpLocalScraperInstallCandidate
    ): Addon {
        val addonId = buildAddonInstanceId(candidate.manifest.id, normalizedUrl)
        val newAddon = Addon(
            id = addonId,
            name = candidate.name,
            version = candidate.version,
            description = candidate.description,
            isInstalled = true,
            isEnabled = true,
            type = AddonType.CUSTOM,
            url = normalizedUrl,
            logo = candidate.logo,
            manifest = candidate.manifest,
            transportUrl = candidate.transportUrl
        )
        installPreparedAddon(newAddon)
        return newAddon
    }

    suspend fun ensureCustomAddons(urls: List<String>): List<Result<Addon>> = withContext(Dispatchers.IO) {
        val requested = urls
            .map { resolveAddonInstallUrl(it) }
            .filter { it.isNotBlank() }
            .distinct()
        if (requested.isEmpty()) return@withContext emptyList()

        val installedByUrl = installedAddons.first()
            .mapNotNull { addon ->
                val url = addon.url?.let { normalizeAddonInputUrl(it) } ?: return@mapNotNull null
                url to addon
            }
            .toMap()

        requested.map { normalizedUrl ->
            val existing = installedByUrl[normalizedUrl]
            if (existing != null) {
                Result.success(existing)
            } else {
                addCustomAddon(normalizedUrl)
            }
        }
    }

    suspend fun removeCustomAddonsByUrl(urls: List<String>): Boolean = withContext(Dispatchers.IO) {
        val normalizedUrls = urls
            .mapNotNull { url ->
                runCatching { resolveAddonInstallUrl(url) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            .distinct()
            .toSet()
        if (normalizedUrls.isEmpty()) return@withContext false

        val current = installedAddons.first()
        val removableIds = current
            .filter { addon ->
                val addonUrl = addon.url ?: return@filter false
                runCatching { normalizeAddonInputUrl(addonUrl) }.getOrNull() in normalizedUrls
            }
            .map { it.id }
            .toSet()
        if (removableIds.isEmpty()) return@withContext false

        updateAddons(removedIds = removableIds) { latest -> latest.filterNot { it.id in removableIds } }
        true
    }

    suspend fun findInstalledAddonIdForCatalog(
        catalogType: String,
        catalogId: String,
        preferredAddonId: String? = null
    ): String? {
        val normalizedType = catalogType.trim()
        val normalizedId = catalogId.trim()
        if (normalizedType.isBlank() || normalizedId.isBlank()) return null

        val addons = installedAddons.first()
            .filter { it.isInstalled && it.isEnabled }
        val preferred = preferredAddonId?.trim().takeUnless { it.isNullOrBlank() }

        fun matches(addon: Addon): Boolean {
            return addon.manifest?.catalogs.orEmpty().any { catalog ->
                catalog.id.equals(normalizedId, ignoreCase = true) &&
                    catalog.type.equals(normalizedType, ignoreCase = true)
            }
        }

        // Collections name the addon by its manifest id ("aio-metadata"); installed ids carry a
        // per-URL suffix (see buildAddonInstanceId).
        fun isPreferred(addon: Addon): Boolean =
            preferred != null && (addon.id == preferred || addon.manifest?.id == preferred)

        return addons.firstOrNull { isPreferred(it) && matches(it) }?.id
            ?: addons.firstOrNull { matches(it) }?.id
            // Ask the named addon anyway: AIOMetadata serves catalogs (its
            // streaming services) that a user's manifest doesn't list.
            ?: addons.firstOrNull { isPreferred(it) }?.id
    }

    private fun buildAddonInstanceId(manifestId: String, url: String): String {
        val normalized = url.trim().lowercase()
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray())
        val shortHash = digest.take(6).joinToString("") { "%02x".format(it) }
        return "${manifestId}_$shortHash"
    }

    /**
     * Convert API manifest response to our model
     */
    private fun convertToAddonManifest(manifest: StremioManifestResponse): AddonManifest {
        val resources = manifest.resources?.mapNotNull { resource ->
            when (resource) {
                is String -> AddonResource(name = resource.trim().lowercase(Locale.US))
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    val map = resource as Map<String, Any?>
                    AddonResource(
                        name = (map["name"] as? String)?.trim()?.lowercase(Locale.US) ?: return@mapNotNull null,
                        types = (map["types"] as? List<*>)?.filterIsInstance<String>()
                            ?.map { it.trim().lowercase(Locale.US) }
                            ?: emptyList(),
                        idPrefixes = (map["idPrefixes"] as? List<*>)?.filterIsInstance<String>()
                    )
                }
                else -> null
            }
        } ?: emptyList()

        val catalogs = manifest.catalogs?.map { catalog ->
            com.arflix.tv.data.model.AddonCatalog(
                type = catalog.type,
                id = catalog.id,
                name = catalog.name ?: "",
                genres = catalog.genres,
                extra = catalog.extra?.map { extra ->
                    com.arflix.tv.data.model.AddonCatalogExtra(
                        name = extra.name,
                        isRequired = extra.isRequired ?: false,
                        options = extra.options
                    )
                },
                clientDelegate = catalog.clientDelegate,
                clientFilter = catalog.clientFilter
            )
        } ?: emptyList()

        return AddonManifest(
            id = manifest.id,
            name = manifest.name,
            version = manifest.version,
            description = manifest.description ?: "",
            logo = manifest.logo,
            background = manifest.background,
            types = manifest.types ?: emptyList(),
            resources = resources,
            catalogs = catalogs,
            idPrefixes = manifest.idPrefixes,
            behaviorHints = manifest.behaviorHints?.let {
                com.arflix.tv.data.model.AddonBehaviorHints(
                    adult = it.adult ?: false,
                    p2p = it.p2p ?: false,
                    configurable = it.configurable ?: false,
                    configurationRequired = it.configurationRequired ?: false
                )
            }
        )
    }

    suspend fun removeAddon(addonId: String) {
        if (addonId == "opensubtitles") return
        updateAddons(removedIds = setOf(addonId)) { current -> current.filter { it.id != addonId } }
    }

    @Deprecated(
        message = "Addon order is now managed via StreamIntegrationRepository provider priorities.",
        replaceWith = ReplaceWith("streamIntegrationRepository.moveProviderItemUp(\"stremio:\$addonId\")")
    )
    suspend fun moveAddonUp(addonId: String): Boolean = moveAddon(addonId, -1)

    @Deprecated(
        message = "Addon order is now managed via StreamIntegrationRepository provider priorities.",
        replaceWith = ReplaceWith("streamIntegrationRepository.moveProviderItemDown(\"stremio:\$addonId\")")
    )
    suspend fun moveAddonDown(addonId: String): Boolean = moveAddon(addonId, 1)

    private suspend fun moveAddon(addonId: String, direction: Int): Boolean {
        var moved = false
        updateAddons { current ->
            val addons = current.toMutableList()
            val currentIndex = addons.indexOfFirst { it.id == addonId }
            val newIndex = currentIndex + direction
            if (currentIndex >= 0 && newIndex in addons.indices) {
                val item = addons.removeAt(currentIndex)
                addons.add(newIndex, item)
                moved = true
            }
            addons
        }
        return moved
    }

    suspend fun replaceAddonsFromCloud(addons: List<Addon>) {
        saveAddons(enforceOpenSubtitles(addons).filterNot(::isIncompleteExternalAddon), stampChange = false)
    }

    suspend fun getAddonsForProfile(profileId: String): List<Addon> {
        val prefs = context.streamDataStore.data.first()
        val stored = readSharedOrLegacyAddons(prefs)
            ?: parseAddons(prefs[addonsKeyFor(profileId)])
        return enforceOpenSubtitles(stored ?: getDefaultAddonList()).map { sanitizeAddonDisplayName(it) }
    }

    suspend fun replaceAddonsForProfile(profileId: String, addons: List<Addon>) {
        val resolved = enforceOpenSubtitles(addons).filterNot(::isIncompleteExternalAddon)
        context.streamDataStore.edit { prefs ->
            prefs[sharedAddonsKey] = gson.toJson(resolved)
            prefs.remove(sharedPendingAddonsKey)
            prefs[addonsKeyFor(profileId)] = gson.toJson(resolved)
            prefs.remove(pendingAddonsKeyFor(profileId))
        }
        synchronized(streamResultCache) { streamResultCache.clear() }
        invalidationBus.markDirty(CloudSyncScope.ADDONS, profileId, "replace addons")
    }

    suspend fun replaceSharedAddonsFromCloud(addons: List<Addon>) {
        val resolved = enforceOpenSubtitles(addons).filterNot(::isIncompleteExternalAddon)
        context.streamDataStore.edit { prefs ->
            prefs[sharedAddonsKey] = gson.toJson(resolved)
            prefs.remove(sharedPendingAddonsKey)
        }
        synchronized(streamResultCache) { streamResultCache.clear() }
        invalidationBus.markDirty(CloudSyncScope.ADDONS, profileManager.getProfileIdSync(), "replace shared addons")
    }

    // Bumped whenever the local addon SET is changed by the USER (add/remove/reorder). Lets cloud
    // sync distinguish an intentional "removed everything" from a blank/partial pull, so an
    // intentional empty state can propagate (see reconcileAddonsWithCloud). Not bumped when applying
    // the cloud's addons, which would create false "local change" churn.
    private val addonsUpdatedAtKey = androidx.datastore.preferences.core.longPreferencesKey("addons_updated_at")
    private val addonChangesKey = stringPreferencesKey("addon_changes_v1")

    private fun readAddonChanges(prefs: Preferences): Map<String, AddonChange> = runCatching {
        val type = object : TypeToken<Map<String, AddonChange>>() {}.type
        val parsed: Map<String, AddonChange> = gson.fromJson(prefs[addonChangesKey], type) ?: emptyMap()
        mergeAddonChanges(emptyMap(), parsed)
    }.getOrDefault(emptyMap())

    private fun addonCloudState(prefs: Preferences) = AddonCloudState(
        enforceOpenSubtitles(readSharedOrLegacyAddons(prefs) ?: getDefaultAddonList()),
        prefs[addonsUpdatedAtKey] ?: 0L,
        readAddonChanges(prefs)
    )

    suspend fun exportAddonCloudState(): AddonCloudState = addonCloudState(context.streamDataStore.data.first())

    suspend fun applyAddonCloudState(addons: List<Addon>, updatedAt: Long, changes: Map<String, AddonChange>?) {
        var addonsChanged = false
        context.streamDataStore.edit { prefs ->
            val manifestCache = readManifestCacheMap(prefs)
            val enrichFromCache: (List<Addon>) -> List<Addon> = { list ->
                list.map { addon ->
                    val cacheKey = normalizeAddonUrlKey(addon.url).ifBlank { addon.id }
                    val cached = manifestCache[cacheKey] ?: manifestCache[addon.id]
                    if (cached != null) enrichAddonWithMetadata(addon, cached.manifest, cached.updatedAt) else addon
                }
            }
            val local = addonCloudState(prefs).let { it.copy(addons = enrichFromCache(it.addons)) }
            val enrichedIncoming = enrichFromCache(addons)
            val resolved = if (changes != null) {
                reconcileExplicitAddonState(local, AddonCloudState(enrichedIncoming, updatedAt, changes))
            } else {
                val localById = local.addons.associateBy { it.id }
                val legacy = reconcileAddonsWithCloud(enrichedIncoming, local.addons, updatedAt, local.updatedAt).first
                    .map { addon ->
                        val prev = localById[addon.id]
                        if (prev != null) mergeAddonPreservingSetupAndMetadata(prev, addon,
                            preferIncomingOnTie = updatedAt >= local.updatedAt,
                            storedUpdatedAt = local.updatedAt, incomingUpdatedAt = updatedAt)
                        else addon
                    }
                local.copy(addons = legacy.filterNot { local.changes[it.id]?.removed == true },
                    updatedAt = maxOf(local.updatedAt, updatedAt))
            }
            val persistedAddons = enforceOpenSubtitles(resolved.addons).filterNot(::isIncompleteExternalAddon)
            addonsChanged = persistedAddons != local.addons
            prefs[sharedAddonsKey] = gson.toJson(persistedAddons)
            prefs.remove(sharedPendingAddonsKey)
            prefs[addonChangesKey] = gson.toJson(resolved.changes)
            prefs[addonsUpdatedAtKey] = resolved.updatedAt
            var cacheChanged = false
            for (addon in persistedAddons) {
                val manifest = addon.manifest ?: continue
                val key = normalizeAddonUrlKey(addon.url).ifBlank { addon.id }
                val existing = manifestCache[key]
                if (key.isNotBlank() && (existing == null || addon.metadataUpdatedAt > existing.updatedAt)) {
                    manifestCache[key] = AddonManifestCacheEntry(manifest, addon.metadataUpdatedAt)
                    cacheChanged = true
                }
            }
            if (cacheChanged) prefs[addonManifestCacheKey] = gson.toJson(manifestCache)
        }
        if (!addonsChanged) return
        synchronized(streamResultCache) { streamResultCache.clear() }
        invalidationBus.markDirty(CloudSyncScope.ADDONS, profileManager.getProfileIdSync(), "apply addon cloud state")
    }

    suspend fun getAddonsUpdatedAt(): Long = context.streamDataStore.data.first()[addonsUpdatedAtKey] ?: 0L

    suspend fun setAddonsUpdatedAt(value: Long) {
        context.streamDataStore.edit { prefs -> prefs[addonsUpdatedAtKey] = value }
    }

    private suspend fun saveAddons(addons: List<Addon>, stampChange: Boolean = true,
        removedIds: Set<String> = emptySet(), addedIds: Set<String> = emptySet()) =
        updateAddons(stampChange, removedIds, addedIds) { addons }

    private suspend fun updateAddons(
        stampChange: Boolean = true,
        removedIds: Set<String> = emptySet(),
        addedIds: Set<String> = emptySet(),
        transform: (List<Addon>) -> List<Addon>
    ) {
        if (stampChange && com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED &&
            partnerDelivery?.get()?.activeDelivery()?.permissions?.addConnections == false) return
        // Save locally to the shared account-level addon list. Mirror to the
        // active profile key so older builds/cloud payloads can still recover it.
        context.streamDataStore.edit { prefs ->
            val previous = addonCloudState(prefs)
            val addons = transform(previous.addons).filterNot { PartnerCatalogs.isManaged(it.id) }
            if (stampChange && addons == previous.addons && addedIds.isEmpty() && removedIds.isEmpty()) return@edit
            if (stampChange) {
                val timestamp = maxOf(AccountClock.now(), previous.updatedAt + 1)
                val changes = recordAddonChanges(previous.changes, addedIds, removedIds, timestamp)
                prefs[addonChangesKey] = gson.toJson(changes)
                prefs[addonsUpdatedAtKey] = timestamp
            }
            val changes = readAddonChanges(prefs)
            val json = gson.toJson(addons.filterNot { changes[it.id]?.removed == true }.map { sanitizeAddonDisplayName(it) })
            prefs[sharedAddonsKey] = json
            prefs.remove(sharedPendingAddonsKey)
            prefs[addonsKey()] = json
            prefs.remove(pendingAddonsKey())
        }
        synchronized(streamResultCache) { streamResultCache.clear() }
        invalidationBus.markDirty(CloudSyncScope.ADDONS, profileManager.getProfileIdSync(), "save addons")
    }

    private fun sanitizeAddonDisplayName(addon: Addon): Addon {
        val sanitizedName = sanitizeProviderLabel(addon.name)
        val sanitizedDescription = sanitizeProviderLabel(addon.description)
        val sanitizedManifest = addon.manifest?.let { manifest ->
            val manifestName = sanitizeProviderLabel(manifest.name)
            val manifestDescription = sanitizeProviderLabel(manifest.description)
            if (manifestName == manifest.name && manifestDescription == manifest.description) {
                manifest
            } else {
                manifest.copy(name = manifestName, description = manifestDescription)
            }
        }
        return if (
            sanitizedName == addon.name &&
            sanitizedDescription == addon.description &&
            sanitizedManifest === addon.manifest
        ) {
            addon
        } else {
            addon.copy(
                name = sanitizedName,
                description = sanitizedDescription,
                manifest = sanitizedManifest
            )
        }
    }

    private fun sanitizeProviderLabel(value: String?): String {
        return value.orEmpty().replace(StreamRegexes.SCRAPER_BRAND_REGEX, "HTTP").trim()
    }

    private fun isIncompleteExternalAddon(addon: Addon): Boolean {
        return addon.id != "opensubtitles" &&
            addon.url.isNullOrBlank() &&
            addon.transportUrl.isNullOrBlank() &&
            addon.manifest == null
    }

    suspend fun installedAddonsForSourceResolution(): List<Addon> {
        return installedAddons.first().filterNot(::isIncompleteExternalAddon)
    }

    /**
     * Load addons from Supabase profile (called on login)
     * Merges cloud addons with local defaults
     */
    suspend fun syncAddonsFromCloud() {
        // Deprecated path: addons are synced via account_sync_state payload per profile.
    }

    private fun parseAddons(json: String?): List<Addon>? = parseAddonListJson(gson, json)

    private fun mergeAddonLists(primary: List<Addon>, secondary: List<Addon>): List<Addon> {
        val merged = LinkedHashMap<String, Addon>()
        primary.forEach { addon -> merged[addon.id] = addon }
        secondary.forEach { addon -> merged.putIfAbsent(addon.id, addon) }
        return merged.values.toList()
    }

    /**
     * Get manifest URL from addon URL -  getAddonBaseURL
     */
    private fun getManifestUrl(url: String): String {
        var cleanUrl = normalizeAddonInputUrl(url)
        val parts = cleanUrl.split("?", limit = 2)
        val baseUrl = parts[0].trimEnd('/')
        val query = parts.getOrNull(1)
        val manifestBase = if (baseUrl.endsWith("manifest.json")) {
            baseUrl
        } else {
            "$baseUrl/manifest.json"
        }
        return if (query.isNullOrBlank()) {
            manifestBase
        } else {
            "$manifestBase?$query"
        }
    }

    /**
     * Get transport URL (base URL without manifest.json) -
     */
    private fun getTransportUrl(url: String): String {
        var cleanUrl = normalizeAddonInputUrl(url)
        cleanUrl = cleanUrl.trimEnd('/')
        // Remove common suffixes that shouldn't be in the base URL
        cleanUrl = cleanUrl.removeSuffix("/manifest.json")
        cleanUrl = cleanUrl.removeSuffix("/stream")  // Some addons incorrectly include /stream
        cleanUrl = cleanUrl.removeSuffix("/catalog")
        return cleanUrl
    }

    /**
     * Normalize addon install links so we can accept both:
     * - https://host/.../manifest.json
     * - stremio://host/.../manifest.json
     */
    private fun normalizeAddonInputUrl(rawUrl: String): String {
        var cleanUrl = rawUrl.trim()
        if (cleanUrl.isBlank()) return cleanUrl

        // Stremio deep-link format used by addon websites.
        if (cleanUrl.startsWith("stremio://", ignoreCase = true)) {
            val payload = cleanUrl.substringAfter("://", missingDelimiterValue = "").trim()
            cleanUrl = if (payload.startsWith("http://", ignoreCase = true) ||
                payload.startsWith("https://", ignoreCase = true)
            ) {
                payload
            } else {
                "https://$payload"
            }
        }

        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            cleanUrl = "https://$cleanUrl"
        }

        // Drop fragments (not part of Stremio addon endpoints).
        cleanUrl = cleanUrl.substringBefore('#')
        // Handle common manifest typo variants like manifest.jsonv / manifest.json123.
        cleanUrl = cleanUrl.replace(
            StreamRegexes.MANIFEST_TYPO_REGEX,
            "/manifest.json"
        )
        return cleanUrl.trim()
    }

    /**
     * Get base URL with optional query params -  getAddonBaseURL
     */
    private fun getAddonBaseUrl(url: String): Pair<String, String?> {
        val parts = url.split("?", limit = 2)
        val baseUrl = getTransportUrl(parts[0])
        val queryParams = parts.getOrNull(1)
        return Pair(baseUrl, queryParams)
    }

    private suspend fun resolveAddonInstallUrl(rawUrl: String): String {
        val normalized = normalizeAddonInputUrl(rawUrl)
        if (!normalized.contains("pastebin.com/raw/", ignoreCase = true)) {
            return normalized
        }
        val request = Request.Builder().url(normalized).build()
        val body = try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return normalized
                response.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ""
        }
        val link = body.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.startsWith("stremio://", ignoreCase = true) ||
                    line.startsWith("https://", ignoreCase = true) ||
                    line.startsWith("http://", ignoreCase = true)
            }
        return if (link.isNullOrBlank()) normalized else normalizeAddonInputUrl(link)
    }

    suspend fun getAddonCatalogPage(
        addonId: String,
        catalogType: String,
        catalogId: String,
        skip: Int = 0,
        genre: String? = null
    ): StremioCatalogResponse = withContext(Dispatchers.IO) {
        val addon = installedAddons.first().firstOrNull { it.id == addonId }
            ?: throw IllegalArgumentException("Addon not found")
        val addonUrl = addon.url ?: throw IllegalArgumentException("Addon URL missing")
        val (baseUrl, queryParams) = getAddonBaseUrl(addonUrl)

        val queryBase = queryParams?.takeIf { it.isNotBlank() }
        // Only fall back to alias types the addon declares for this catalog: some addons answer
        // any /catalog/tv/ request with their live channel list, which would fill an empty
        // series page with unrelated channels.
        val declaredSpellings = addon.manifest?.catalogs.orEmpty()
            .filter { it.id == catalogId }
            .mapNotNull { (it.type as String?)?.trim() }
        val declaredTypes = declaredSpellings.map { it.lowercase(Locale.US) }.toSet()
        // Addons route by the exact spelling ("Live Docs"); collections may lower-case it.
        val requestType = declaredSpellings.firstOrNull { it.equals(catalogType.trim(), ignoreCase = true) }
            ?: catalogType
        val typeCandidates = catalogTypeAliases(requestType).filter { candidate ->
            declaredTypes.isEmpty() || candidate.equals(catalogType, ignoreCase = true) ||
                candidate.lowercase(Locale.US) in declaredTypes
        }
        var firstSuccessful: StremioCatalogResponse? = null
        // A rate-limited addon fails every request for a while; more requests only extend it.
        // Failing (not returning empty) keeps callers from caching the page as empty.
        if (AddonRateLimitTracker.isCoolingDown(addonId)) throw java.io.IOException("Addon is rate limited")

        for (typeCandidate in typeCandidates) {
            val urls = buildCatalogRequestUrls(
                baseUrl = baseUrl,
                catalogType = typeCandidate,
                catalogId = catalogId,
                skip = skip,
                queryBase = queryBase,
                genre = genre
            )
            for (url in urls) {
                val response = try {
                    streamApi.getAddonCatalog(url)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (AddonRateLimitTracker.isRateLimitError(e)) {
                        AddonRateLimitTracker.recordRateLimit(addonId)
                        throw java.io.IOException("Addon is rate limited", e)
                    }
                    continue
                }
                if (firstSuccessful == null) {
                    firstSuccessful = response
                }
                val hasItems = !response.metas.isNullOrEmpty() || !response.items.isNullOrEmpty()
                if (hasItems || skip > 0) {
                    return@withContext response
                }
            }
        }

        firstSuccessful ?: throw java.io.IOException("Catalogue request failed")
    }

    /** One page of results from an addon catalog that supports the `search` extra. */
    data class AddonSearchPage(
        val addonId: String,
        val catalogType: String,
        val catalogId: String,
        val metas: List<StremioMetaPreview>
    )

    /**
     * Searches the catalogs of addons that serve their own metadata (see [addonServesOwnMeta])
     * and declare a `search` extra. Global search otherwise only asks TMDB, so titles such an
     * addon carries and TMDB doesn't (a broadcaster's shows) could never be found. Other
     * addons are left out: their titles are TMDB titles already, and asking every catalog
     * on each keystroke would slow search down.
     */
    suspend fun searchNativeAddonCatalogs(query: String, timeoutMs: Long = 6_000L): List<AddonSearchPage> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val encoded = encodePathSegment(trimmed)
            val targets = installedAddons.first()
                .filter { it.isInstalled && it.isEnabled && it.runtimeKind == RuntimeKind.STREMIO && !it.url.isNullOrBlank() }
                .flatMap { addon ->
                    val manifest = addon.manifest ?: return@flatMap emptyList()
                    val ownsMeta = manifest.resources.any { resource ->
                        resource.name.equals("meta", ignoreCase = true) &&
                            (resource.idPrefixes ?: manifest.idPrefixes).orEmpty().any { prefix ->
                                prefix.isNotBlank() && NON_NATIVE_META_ID_FAMILIES.none { prefix.startsWith(it, ignoreCase = true) }
                            }
                    }
                    if (!ownsMeta) return@flatMap emptyList()
                    manifest.catalogs
                        .filter { catalog -> catalog.extra.orEmpty().any { it.name.equals("search", ignoreCase = true) } }
                        .map { catalog -> addon to catalog }
                }
            if (targets.isEmpty()) return@withContext emptyList()
            val slots = Semaphore(4)
            coroutineScope {
                targets.map { (addon, catalog) ->
                    async {
                        withTimeoutOrNull(timeoutMs) {
                            slots.withPermit {
                                try {
                                    val (baseUrl, queryParams) = getAddonBaseUrl(addon.url.orEmpty())
                                    val query = queryParams?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
                                    val url = "$baseUrl/catalog/${encodePathSegment(catalog.type)}/${encodePathSegment(catalog.id)}/search=$encoded.json$query"
                                    val response = streamApi.getAddonCatalog(url)
                                    val metas = response.metas ?: response.items ?: emptyList()
                                    if (metas.isEmpty()) null
                                    else AddonSearchPage(addon.id, catalog.type, catalog.id, metas)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

    suspend fun getAddonMeta(
        addonId: String,
        mediaType: String,
        mediaId: String
    ): StremioMetaPreview? = withContext(Dispatchers.IO) {
        val addon = installedAddons.first().firstOrNull { it.id == addonId }
            ?: return@withContext null
        val addonUrl = addon.url ?: return@withContext null
        val cacheKey = "$addonId|$addonUrl|$mediaType|$mediaId"
        addonMetaCache[cacheKey]?.takeIf { System.currentTimeMillis() - it.createdAtMs < 30 * 60_000L }
            ?.let { return@withContext it.meta }
        if (AddonRateLimitTracker.isCoolingDown(addonId)) return@withContext null
        val (baseUrl, queryParams) = getAddonBaseUrl(addonUrl)

        val typeCandidates = catalogTypeAliases(mediaType)
        val encodedId = encodePathSegment(mediaId)
        for (typeCandidate in typeCandidates) {
            val encodedType = encodePathSegment(typeCandidate)
            val query = queryParams?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
            val url = "$baseUrl/meta/$encodedType/$encodedId.json$query"
            val meta = try {
                streamApi.getAddonMeta(url).meta
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (AddonRateLimitTracker.isRateLimitError(e)) {
                    AddonRateLimitTracker.recordRateLimit(addonId)
                    return@withContext null
                }
                null
            }
            if (meta != null) {
                if (addonMetaCache.size >= 256) addonMetaCache.clear()
                addonMetaCache[cacheKey] = CachedAddonMeta(meta, System.currentTimeMillis())
                return@withContext meta
            }
        }
        null
    }

    /** [addonServesOwnMeta] for one installed addon; see AddonMetaOwnership.kt. */
    suspend fun addonServesOwnMeta(addonId: String, type: String, contentId: String): Boolean {
        val addon = installedAddons.first().firstOrNull { it.id == addonId } ?: return false
        return addonServesOwnMeta(addon, type, contentId)
    }

    /**
     * The types [addonId] declares under which it serves its own metadata for [contentId]. Used
     * for watch-history entries saved before the item's own type was recorded with them.
     */
    suspend fun ownMetaTypes(addonId: String, contentId: String): List<String> {
        val addon = installedAddons.first().firstOrNull { it.id == addonId } ?: return emptyList()
        val manifest = addon.manifest
        // Gson leaves absent manifest fields null despite the Kotlin types.
        val declared: List<String?> = manifest?.types.orEmpty() + manifest?.catalogs.orEmpty().map { it.type }
        return declared.mapNotNull { it?.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
            .filter { addonServesOwnMeta(addon, it, contentId) }
    }

    /**
     * Types a native episode's show may live under at [addon]: "series" first, then the
     * addon's own non-movie types ("Podcasts", "other"), which strict addons route /meta and
     * /stream by.
     */
    private fun nativeContainerTypes(addon: Addon): List<String> {
        val manifest = addon.manifest
        // Gson leaves absent manifest fields null despite the Kotlin types.
        val declared: List<String?> = manifest?.types.orEmpty() + manifest?.catalogs.orEmpty().map { it.type }
        return (listOf("series") + declared)
            .mapNotNull { it?.trim() }
            .filter { it.isNotBlank() && !it.equals("movie", ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.US) }
    }

    private fun catalogTypeAliases(rawType: String): List<String> {
        return when (rawType.trim().lowercase(Locale.US)) {
            "series" -> listOf("series", "tv", "show", "shows")
            "tv" -> listOf("tv", "series", "show", "shows")
            "show" -> listOf("show", "shows", "series", "tv")
            "shows" -> listOf("shows", "show", "series", "tv")
            else -> listOf(rawType.trim())
        }.distinct()
    }

    // ========== Stream Resolution ==========

    /**
     * Filter addons that support streaming for the given content type -
     * More lenient filtering to ensure custom addons work
     */
    /**
     * Filter addons that support streaming for the given content type -
     * More lenient filtering to ensure custom addons work.
     *
     * Results are cached per content type and invalidated when the installed
     * addon list changes (via fingerprint comparison). The id-dependent
     * idPrefixes check is applied per-call on the cached base result.
     */
    private fun getStreamAddons(addons: List<Addon>, type: String, id: String): List<Addon> {
        val normalizedType = type.trim().lowercase(Locale.US)
        val currentFingerprint = streamAddonConfigurationFingerprint(addons)

        val baseCandidates: List<Addon> = synchronized(streamAddonsCache) {
            if (currentFingerprint != cachedStreamAddonsFingerprint) {
                streamAddonsCache.clear()
                cachedStreamAddonsFingerprint = currentFingerprint
            }
            streamAddonsCache.getOrPut(normalizedType) {
                addons.filter { addon ->
                    // Must be installed and enabled
                    if (!addon.isInstalled || !addon.isEnabled) return@filter false

                    if (addon.runtimeKind != RuntimeKind.STREMIO) return@filter false

                    // Skip subtitle addons
                    if (addon.type == AddonType.SUBTITLE) return@filter false

                    // Sports-only addons are queried by the sports home rows. Hybrid addons
                    // can expose sports catalogs and regular movie/series streams together.
                    if (SportsAddonCapabilities.isSportsOnlyLiveTvAddon(addon)) return@filter false

                    // Must have a URL to fetch from
                    if (addon.url.isNullOrBlank()) return@filter false

                    // For custom addons, fully evaluate here (no idPrefixes concern).
                    if (addon.type == AddonType.CUSTOM) {
                        val manifest = addon.manifest
                        if (manifest != null && manifest.resources.isNotEmpty()) {
                            val supportsStream = manifest.resources.any { resource ->
                                (resource.name.equals("stream", ignoreCase = true) ||
                                    resource.name.equals("streams", ignoreCase = true)) &&
                                    supportsResourceType(resource.types, normalizedType)
                            }
                            return@filter supportsStream
                        }
                        return@filter true
                    }

                    // For non-custom addons, check stream resource existence WITHOUT
                    // idPrefixes (applied per-call below).
                    val manifest = addon.manifest
                    if (manifest != null && manifest.resources.isNotEmpty()) {
                        return@filter manifest.resources.any { resource ->
                            (resource.name.equals("stream", ignoreCase = true) ||
                                resource.name.equals("streams", ignoreCase = true)) &&
                                supportsResourceType(resource.types, normalizedType)
                        }
                    }

                    // Default: assume addon supports streaming
                    true
                }
            }
        }

        // Apply id-prefix filtering per-call (varies by id, cheap string ops).
        // Skip addons in 429 backoff (see AddonRateLimitTracker) so a rate-limited
        // addon is not re-scraped by every Details entry / Play press for ~30s.
        return baseCandidates.filter { addon ->
            if (AddonRateLimitTracker.isCoolingDown(addon.id)) return@filter false
            if (SportsAddonCapabilities.isSportsOnlyLiveTvAddon(addon)) return@filter false
            if (addon.type == AddonType.CUSTOM) return@filter true
            val manifest = addon.manifest
            if (manifest != null && manifest.resources.isNotEmpty()) {
                val hasMatchingResource = manifest.resources.any { resource ->
                    (resource.name.equals("stream", ignoreCase = true) ||
                        resource.name.equals("streams", ignoreCase = true)) &&
                        supportsResourceType(resource.types, normalizedType) &&
                        idMatchesAnyPrefix(id, resource.idPrefixes)
                }
                if (hasMatchingResource) return@filter true
            }
            // Check global idPrefixes if present
            val idPrefixes = manifest?.idPrefixes
            if (!idMatchesAnyPrefix(id, idPrefixes)) return@filter false
            true
        }
    }

    private fun idMatchesAnyPrefix(id: String, prefixes: List<String>?): Boolean {
        if (prefixes.isNullOrEmpty()) return true
        return prefixes.any { prefix ->
            val normalizedPrefix = prefix.trim()
            normalizedPrefix.isBlank() ||
                id.startsWith(normalizedPrefix, ignoreCase = true) ||
                (!normalizedPrefix.endsWith(":") && id.startsWith("$normalizedPrefix:", ignoreCase = true))
        }
    }

    private fun addonSupportsStreamRequest(addon: Addon, type: String, id: String): Boolean {
        if (addon.type == AddonType.CUSTOM) return true
        val manifest = addon.manifest ?: return true
        val hasMatchingResource = manifest.resources.isEmpty() || manifest.resources.any { resource ->
            (resource.name.equals("stream", ignoreCase = true) ||
                resource.name.equals("streams", ignoreCase = true)) &&
                supportsResourceType(resource.types, type.trim().lowercase(Locale.US)) &&
                idMatchesAnyPrefix(id, resource.idPrefixes)
        }
        return hasMatchingResource && idMatchesAnyPrefix(id, manifest.idPrefixes)
    }

    private fun addonSupportsIdFamily(addon: Addon, family: String): Boolean {
        val manifest = addon.manifest ?: return true
        val normalizedFamily = family.trim().trimEnd(':').lowercase(Locale.US)
        if (normalizedFamily.isBlank()) return true
        val prefixes = buildList {
            addAll(manifest.idPrefixes.orEmpty())
            manifest.resources.forEach { resource -> addAll(resource.idPrefixes.orEmpty()) }
        }
        if (prefixes.isEmpty()) return true
        return prefixes.any { prefix ->
            prefix.trim().trimEnd(':').equals(normalizedFamily, ignoreCase = true)
        }
    }

    private fun manifestDeclaresExactType(addon: Addon, type: String): Boolean {
        val manifest = addon.manifest ?: return false
        val normalizedType = type.trim().lowercase(Locale.US)
        if (normalizedType.isBlank()) return false
        // Gson can set non-nullable list fields to null when the manifest JSON contains null;
        // assign to nullable locals so safe-call checks work correctly at runtime.
        val types: List<String>? = manifest.types
        val catalogs: List<AddonCatalog>? = manifest.catalogs
        val resources: List<AddonResource>? = manifest.resources
        if (types?.any { it.trim().equals(normalizedType, ignoreCase = true) } == true) return true
        if (catalogs?.any { it.type.trim().equals(normalizedType, ignoreCase = true) } == true) return true
        return resources?.any { resource ->
            val resTypes: List<String>? = resource.types
            resTypes?.any { it.trim().equals(normalizedType, ignoreCase = true) } == true
        } == true
    }

    private fun shouldPreferNativeAnimeIds(addon: Addon): Boolean {
        val declaresAnime = manifestDeclaresExactType(addon, "anime")
        if (!declaresAnime) return false
        return addonSupportsIdFamily(addon, "kitsu") ||
            addonSupportsIdFamily(addon, "aniways") ||
            addonSupportsIdFamily(addon, "kisskh")
    }

    private fun getEpisodeStreamAddons(
        addons: List<Addon>,
        imdbId: String,
        tmdbId: Int?,
        isAnime: Boolean,
        genreIds: List<Int>,
        originalLanguage: String?,
        // A native item's own type ("Podcasts"): an addon declaring only that type still qualifies.
        nativeType: String? = null
    ): List<Addon> {
        val seriesAddons = buildEpisodeAddonLookupIds(imdbId, tmdbId)
            .flatMap { id -> getStreamAddons(addons, nativeType ?: "series", id) }
            .distinctBy { it.id }
        val hasNativeAnimeAddon = addons.any(::shouldPreferNativeAnimeIds)
        val shouldIncludeAnimeAddons = isAnime ||
            shouldTryNativeAnimeFallback(
                genreIds = genreIds,
                originalLanguage = originalLanguage,
                nativeAnimeAddonAvailable = hasNativeAnimeAddon
            )
        if (!shouldIncludeAnimeAddons) return seriesAddons

        val animeIds = buildList {
            add(imdbId)
            add("kitsu:")
            if (tmdbId != null) add("tmdb:$tmdbId")
        }
        val animeAddons = animeIds.flatMap { id -> getStreamAddons(addons, "anime", id) }
        return (seriesAddons + animeAddons).distinctBy { it.id }
    }

    // Stream source requests — generous timeouts to accommodate slow wifi and
    // debrid-backed addons (Torrentio, MediaFusion, etc.) that resolve remotely.
    private val ADDON_TIMEOUT_MS = 6_000L
    private val ADDON_EPISODE_TIMEOUT_MS = 10_000L
    private val ADDON_SINGLE_STREAM_REQUEST_TIMEOUT_MS = 4_000L
    private val ADDON_NATIVE_ANIME_EPISODE_TIMEOUT_MS = 24_000L
    private val ADDON_NATIVE_ANIME_SINGLE_STREAM_REQUEST_TIMEOUT_MS = 12_000L
    private val ANIME_ID_LOOKUP_TIMEOUT_MS = 3_000L
    private val NATIVE_ANIME_ID_LOOKUP_TIMEOUT_MS = 8_000L
    // Longer timeouts for providers/requests known to be slower on large IPTV/legacy catalogs.
    private val ADDON_EXTENDED_TIMEOUT_MS = 30_000L
    private val ADDON_EXTENDED_EPISODE_TIMEOUT_MS = 45_000L
    private val ADDON_EXTENDED_SINGLE_STREAM_REQUEST_TIMEOUT_MS = 35_000L
    // Aggregators (AIOStreams/Comet/MediaFusion/HdHub/PenguPlay) can take well over the default timeout
    // on a cold request. Progressive fetch keeps them from blocking faster addon results.
    private val ADDON_AGGREGATOR_TIMEOUT_MS = 20_000L
    private val ADDON_AGGREGATOR_EPISODE_TIMEOUT_MS = 25_000L
    private val ADDON_AGGREGATOR_SINGLE_STREAM_REQUEST_TIMEOUT_MS = 18_000L
    // Subtitles should not block playback but need enough time on slow connections.
    // Generous because aggregator addons (AIOStreams) fan out to upstreams server-side and can
    // take 10s+ cold (or 502 outright, then succeed warm — hence the retry). Fetches run in
    // parallel and in the background, so a slow addon delays nothing.
    private val SUBTITLE_TIMEOUT_MS = 20_000L
    // If addons return nothing, allow Xtream VOD lookup to recover playback.
    private val VOD_LOOKUP_TIMEOUT_MS = 6_000L
    // If addons already returned streams, keep VOD lookup shorter to avoid UI delay.
    private val VOD_APPEND_TIMEOUT_MS = 3_000L
    private val STREAM_RESULT_CACHE_TTL_MS = 10 * 60_000L
    private val STREAM_RESULT_EMPTY_CACHE_TTL_MS = 15_000L
    private val STREAM_RESULT_CACHE_HTTP_TTL_MS = 90_000L
    private val STREAM_RESULT_CACHE_HTTP_EPHEMERAL_TTL_MS = 30_000L
    private val EPISODE_STREAM_CACHE_TYPE = "series_v3"

    private fun streamCacheKey(
        profileId: String,
        type: String,
        imdbId: String,
        season: Int? = null,
        episode: Int? = null,
        providerEpisodeId: String? = null,
        addonRevision: String
    ): String {
        val providerPart = providerEpisodeId?.let { "|provider:$it" }.orEmpty()
        return "$profileId|$type|$imdbId|${season ?: 0}|${episode ?: 0}$providerPart|addons:$addonRevision"
    }

    /**
     * Where the addon-only lookups ([resolveMovieStreams], [resolveEpisodeStreams]) store their
     * result. They share [streamCacheKey] with the progressive lookups, which also carry Telegram
     * sources — and writing the addon-only list under that key replaced the complete one: The
     * Shards S01E01 (Sept 2026) showed a Telegram source, the player refreshed its source list
     * through the addon-only path, and reopening the episode within the cache's 10 minutes served
     * the list without Telegram. They still READ the complete list first; they only never write it.
     */
    private fun addonOnlyCacheKey(cacheKey: String): String = "$cacheKey|addon-only"

    private fun cacheTtlMsFor(result: StreamResult): Long {
        val streams = result.streams
        if (streams.isEmpty()) return STREAM_RESULT_EMPTY_CACHE_TTL_MS

        val hasHttp = streams.any { stream ->
            val url = stream.url?.trim().orEmpty()
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
        }
        if (!hasHttp) return STREAM_RESULT_CACHE_TTL_MS

        val hasEphemeralHttp = streams.any { stream ->
            val url = stream.url?.trim().orEmpty().lowercase(Locale.US)
            val tokenizedUrl = url.contains("token=") ||
                url.contains("expires=") ||
                url.contains("signature=") ||
                url.contains("sig=") ||
                url.contains("exp=")
            tokenizedUrl ||
                stream.behaviorHints?.notWebReady == true ||
                !stream.behaviorHints?.proxyHeaders?.request.isNullOrEmpty()
        }

        return if (hasEphemeralHttp) {
            STREAM_RESULT_CACHE_HTTP_EPHEMERAL_TTL_MS
        } else {
            STREAM_RESULT_CACHE_HTTP_TTL_MS
        }
    }

    private fun sanitizeLogUrl(rawUrl: String): String {
        return runCatching {
            val uri = java.net.URI(rawUrl)
            val host = uri.host ?: return@runCatching rawUrl
            val path = uri.path.orEmpty()
            val rawQuery = uri.rawQuery
            if (rawQuery.isNullOrBlank()) {
                "${uri.scheme}://$host$path"
            } else {
                val redacted = rawQuery.split('&').joinToString("&") { part ->
                    val key = part.substringBefore('=', "").lowercase(Locale.US)
                    val shouldRedact = key.contains("token") ||
                        key.contains("auth") ||
                        key.contains("key") ||
                        key.contains("pass") ||
                        key.contains("jwt") ||
                        key.contains("session")
                    if (!shouldRedact) {
                        part
                    } else {
                        val normalizedKey = part.substringBefore('=', key)
                        "$normalizedKey=***"
                    }
                }
                "${uri.scheme}://$host$path?$redacted"
            }
        }.getOrDefault(rawUrl)
    }

    private fun Throwable.toShortLogMessage(): String {
        val http = this as? HttpException
        return if (http != null) {
            "HttpException(code=${http.code()} message=${http.message()})"
        } else {
            "${this::class.java.simpleName}: ${message ?: "no-message"}"
        }
    }

    private fun addonNeedsExtendedStreamTimeout(addon: Addon): Boolean {
        val manifest = addon.manifest
        val haystack = listOf(
            addon.id,
            addon.name,
            addon.url.orEmpty(),
            addon.transportUrl.orEmpty(),
            manifest?.id.orEmpty(),
            manifest?.name.orEmpty(),
            manifest?.description.orEmpty()
        ).joinToString(" ").lowercase(Locale.US)

        return haystack.contains("flix-stream") ||
            haystack.contains("flix streams") ||
            haystack.contains("flickystream") ||
            haystack.contains("flixnest") ||
            haystack.contains("telegram")
    }

    /**
     * Aggregators fan out to many upstreams server-side and merge per request, so cold responses
     * reach 10-15s on popular releases (F1 returned 55 streams but at 15s cold) — the default 6s
     * timeout silently dropped them. They get a middle-ground timeout (not the 30s reserved for
     * telegram/flix). Safe because the movie/episode fetch is progressive: fast addons already
     * showed; the aggregator just appends when it lands.
     */
    private fun latencyBucket(ms: Long): String = when {
        ms < 500L -> "lt_500ms"
        ms < 2_000L -> "lt_2s"
        ms < 5_000L -> "lt_5s"
        ms < 15_000L -> "lt_15s"
        else -> "gte_15s"
    }

    private fun sourceKind(stream: StreamSource): String {
        val addonId = stream.addonId.lowercase(Locale.US)
        val url = stream.url?.trim().orEmpty()
        return when {
            addonId == HomeServerRepository.ADDON_ID -> "home_server"
            IptvVodSourceIds.isIptvVodAddonId(addonId) -> "iptv_vod"
            url.startsWith("magnet:", ignoreCase = true) || !stream.infoHash.isNullOrBlank() -> "p2p"
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> "http"
            else -> "unknown"
        }
    }

    private suspend fun fetchMovieStreamsFromAddon(
        addon: Addon,
        imdbId: String,
        title: String = "",
        year: Int? = null,
        // A native item's own type ("tv" for a live channel): its addon may declare no movie type.
        nativeType: String? = null
    ): List<StreamSource> {
        if (UsenetRepository.isUsenetAddon(addon)) {
            val repo = usenetRepository?.get() ?: return emptyList()
            return repo.resolveMovie(imdbId = imdbId, title = title, year = year)
        }
        val startedAt = System.currentTimeMillis()
        val addonTimeoutMs = when {
            addonNeedsExtendedStreamTimeout(addon) -> ADDON_EXTENDED_TIMEOUT_MS
            usesSlowAggregatorTimeout(addon) -> ADDON_AGGREGATOR_TIMEOUT_MS
            else -> ADDON_TIMEOUT_MS
        }
        return try {
            withTimeout(addonTimeoutMs) {
                if (httpLocalScraperRuntime.canHandle(addon)) {
                    val streams = httpLocalScraperRuntime.resolveMovieStreams(
                        addon = addon,
                        imdbId = imdbId,
                        title = title,
                        year = year
                    )
                    recordAddonFetchOutcome(
                        addonId = addon.id,
                        success = streams.isNotEmpty(),
                        latencyMs = System.currentTimeMillis() - startedAt
                    )
                    return@withTimeout streams
                }
                val (baseUrl, queryParams) = getAddonBaseUrl(addon.url ?: return@withTimeout emptyList())
                val path = if (nativeType != null) {
                    "${encodePathSegment(nativeType)}/${encodePathSegment(imdbId)}"
                } else if (imdbId.contains('/') || imdbId.contains('?') || imdbId.contains('#')) {
                    // Ids that are whole page URLs (e.g. https://example.com/video/123/)
                    // must be one encoded path segment, or the addon 504s on the raw path.
                    "movie/${encodePathSegment(imdbId)}"
                } else {
                    "movie/$imdbId"
                }
                val url = if (queryParams != null) {
                    "$baseUrl/stream/$path.json?$queryParams"
                } else {
                    "$baseUrl/stream/$path.json"
                }
                Log.d(
                    TAG,
                    "[StreamFetch][Movie] request addon=${addon.name} addonId=${addon.id} url=${sanitizeLogUrl(url)}"
                )
                val response = streamApi.getAddonStreams(url)
                val hasAppLinks = recordAddonNotices(response.streams, addon)
                val streams = processStreams(response.streams ?: emptyList(), addon)
                Log.d(
                    TAG,
                    "[StreamFetch][Movie] response addon=${addon.name} addonId=${addon.id} streams=${streams.size} elapsedMs=${System.currentTimeMillis() - startedAt}"
                )
                recordAddonFetchOutcome(
                    addonId = addon.id,
                    success = streams.isNotEmpty() || hasAppLinks,
                    latencyMs = System.currentTimeMillis() - startedAt
                )
                streams
            }
        } catch (timeout: TimeoutCancellationException) {
            Log.w(
                TAG,
                "[StreamFetch][Movie] timeout addon=${addon.name} addonId=${addon.id} timeoutMs=$addonTimeoutMs elapsedMs=${System.currentTimeMillis() - startedAt}"
            )
            AppLogger.breadcrumb(
                tag = "Sources",
                message = "addon_movie_timeout addon=${addon.id} latency=${latencyBucket(System.currentTimeMillis() - startedAt)}",
                severity = "warning"
            )
            recordAddonFetchOutcome(
                addonId = addon.id,
                success = false,
                latencyMs = System.currentTimeMillis() - startedAt
            )
            emptyList()
        } catch (error: Exception) {
            Log.w(
                TAG,
                "[StreamFetch][Movie] failure addon=${addon.name} addonId=${addon.id} elapsedMs=${System.currentTimeMillis() - startedAt} error=${error.toShortLogMessage()}"
            )
            AppLogger.breadcrumb(
                tag = "Sources",
                message = "addon_movie_failed addon=${addon.id} error=${error::class.java.simpleName} latency=${latencyBucket(System.currentTimeMillis() - startedAt)}",
                severity = "warning"
            )
            recordAddonFetchOutcome(
                addonId = addon.id,
                success = false,
                latencyMs = System.currentTimeMillis() - startedAt
            )
            if (AddonRateLimitTracker.isRateLimitError(error)) {
                AddonRateLimitTracker.recordRateLimit(addon.id)
            }
            emptyList()
        }
    }

    private suspend fun fetchEpisodeStreamsFromAddon(
        addon: Addon,
        imdbId: String,
        season: Int,
        episode: Int,
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        genreIds: List<Int> = emptyList(),
        originalLanguage: String? = null,
        title: String = "",
        animeQueryOverride: String? = null,
        airDate: String? = null,
        nativeType: String? = null
    ): List<StreamSource> {
        if (UsenetRepository.isUsenetAddon(addon)) {
            val repo = usenetRepository?.get() ?: return emptyList()
            return repo.resolveEpisode(imdbId = imdbId, tvdbId = tvdbId, title = title, season = season, episode = episode)
        }
        val startedAt = System.currentTimeMillis()
        val nativeAnimeAddonHint = shouldPreferNativeAnimeIds(addon)
        val extendedTimeout = addonNeedsExtendedStreamTimeout(addon)
        val addonTimeoutMs = when {
            extendedTimeout -> ADDON_EXTENDED_EPISODE_TIMEOUT_MS
            nativeAnimeAddonHint -> ADDON_NATIVE_ANIME_EPISODE_TIMEOUT_MS
            usesSlowAggregatorTimeout(addon) -> ADDON_AGGREGATOR_EPISODE_TIMEOUT_MS
            else -> ADDON_EPISODE_TIMEOUT_MS
        }
        return try {
            withTimeout(addonTimeoutMs) {
                if (httpLocalScraperRuntime.canHandle(addon)) {
                    val streams = httpLocalScraperRuntime.resolveEpisodeStreams(
                        addon = addon,
                        imdbId = imdbId,
                        season = season,
                        episode = episode,
                        tmdbId = tmdbId,
                        title = title
                    )
                    recordAddonFetchOutcome(
                        addonId = addon.id,
                        success = streams.isNotEmpty(),
                        latencyMs = System.currentTimeMillis() - startedAt
                    )
                    return@withTimeout streams
                }
                val (baseUrl, queryParams) = getAddonBaseUrl(addon.url ?: return@withTimeout emptyList())

                val strictAnime = animeMapper.isAnimeContent(tmdbId, genreIds, originalLanguage)
                val nativeAnimeAddon = nativeAnimeAddonHint
                val resolveAsAnime = strictAnime ||
                    shouldTryNativeAnimeFallback(
                        genreIds = genreIds,
                        originalLanguage = originalLanguage,
                        nativeAnimeAddonAvailable = nativeAnimeAddon
                    )
                suspend fun resolveAnimeQuery(timeoutMs: Long): String? {
                    return withTimeoutOrNull(timeoutMs) {
                        animeMapper.resolveAnimeEpisodeQuery(
                            tmdbId = tmdbId,
                            tvdbId = tvdbId,
                            title = title,
                            imdbId = imdbId,
                            season = season,
                            episode = episode
                        )
                    }
                }

                val animeLookupTimeoutMs = if (nativeAnimeAddon) {
                    NATIVE_ANIME_ID_LOOKUP_TIMEOUT_MS
                } else {
                    ANIME_ID_LOOKUP_TIMEOUT_MS
                }
                val animeQuery = if (resolveAsAnime) {
                    animeQueryOverride ?: resolveAnimeQuery(animeLookupTimeoutMs)
                } else null

                // An addon with no id prefixes (live TV / events addons) owns the items it
                // listed too: their streams answer to the bare native id under the addon's own type
                // ("tv", "events", "channel"), never to "<id>:1:1" as a series episode.
                val nativeTypes = (listOfNotNull(nativeType) + nativeContainerTypes(addon))
                    .distinctBy { it.lowercase(Locale.US) }
                    .filter { addonServesOwnMeta(addon, it, imdbId) || catalogAddonOwnsUnprefixedId(addon, it, imdbId) }
                val isNative = nativeTypes.isNotEmpty()
                // The type the addon answered /meta with; strict addons route /stream by it too.
                var nativeType: String? = null
                val seriesId = if (isNative) {
                    val meta = withTimeoutOrNull(5_000L) {
                        nativeTypes.firstNotNullOfOrNull { type ->
                            getAddonMeta(addon.id, type, imdbId)?.also { nativeType = type }
                        }
                    }
                    // A single-video item (an addon type with no episode list) is
                    // shown as S1E1; its stream answers to the bare id under the addon's own type.
                    if (meta == null || meta.videos.isNullOrEmpty()) {
                        if (nativeType == null) nativeType = nativeTypes.first()
                    }
                    nativeEpisodeStreamId(meta, season, episode, singleVideoId = imdbId)
                        ?: return@withTimeout emptyList()
                } else {
                    "$imdbId:$season:$episode"
                }
                val supportsKitsu = addonSupportsIdFamily(addon, "kitsu") ||
                    addon.url.contains("torrentio") ||
                    addon.url.contains("aiostreams") ||
                    addon.url.contains("mediafusion") ||
                    addon.url.contains("comet")

                val useKitsuFallback = resolveAsAnime && supportsKitsu && animeQuery != null && animeQuery != seriesId
                val preferNativeAnimeIds = useKitsuFallback && nativeAnimeAddon
                fun streamUrl(type: String, contentId: String): String {
                    val encodedId = if (isNative) encodePathSegment(contentId) else contentId
                    val encodedType = encodePathSegment(type)
                    return if (queryParams != null) {
                        "$baseUrl/stream/$encodedType/$encodedId.json?$queryParams"
                    } else {
                        "$baseUrl/stream/$encodedType/$encodedId.json"
                    }
                }

                // For anime debrid addons, prefer the exact app season/episode request first.
                // Kitsu mappings are still useful as fallback, but split cours can remap
                // episodes like TMDB S4E29 to Kitsu E7 and surface the wrong debrid files.
                fun streamRequestTypes(contentId: String, preferAnimePath: Boolean): List<String> {
                    val types = mutableListOf<String>()
                    nativeType?.let { types += it }
                    if (preferAnimePath && addonSupportsStreamRequest(addon, "anime", contentId)) {
                        types += "anime"
                    }
                    if (addonSupportsStreamRequest(addon, "series", contentId)) {
                        types += "series"
                    }
                    if (!preferAnimePath && addonSupportsStreamRequest(addon, "anime", contentId)) {
                        types += "anime"
                    }
                    return types.distinct().ifEmpty { listOf("series") }
                }

                // Links to other apps are an answer too: no need to ask on under other ids.
                var hasAppLinks = false
                suspend fun requestEpisodeId(
                    contentId: String,
                    label: String,
                    preferAnimePath: Boolean
                ): List<StreamSource> {
                    var lastError: Exception? = null
                    val singleRequestTimeoutMs = when {
                        extendedTimeout -> ADDON_EXTENDED_SINGLE_STREAM_REQUEST_TIMEOUT_MS
                        nativeAnimeAddon -> ADDON_NATIVE_ANIME_SINGLE_STREAM_REQUEST_TIMEOUT_MS
                        usesSlowAggregatorTimeout(addon) -> ADDON_AGGREGATOR_SINGLE_STREAM_REQUEST_TIMEOUT_MS
                        else -> ADDON_SINGLE_STREAM_REQUEST_TIMEOUT_MS
                    }
                    for (requestType in streamRequestTypes(contentId, preferAnimePath)) {
                        val requestUrl = streamUrl(requestType, contentId)
                        Log.d(
                            TAG,
                            "[StreamFetch][Episode] $label request addon=${addon.name} addonId=${addon.id} type=$requestType url=${sanitizeLogUrl(requestUrl)}"
                        )
                        try {
                            val response = withTimeoutOrNull(singleRequestTimeoutMs) {
                                streamApi.getAddonStreams(requestUrl)
                            }
                            if (response == null) {
                                Log.w(
                                    TAG,
                                    "[StreamFetch][Episode] $label request timeout addon=${addon.name} addonId=${addon.id} type=$requestType timeoutMs=$singleRequestTimeoutMs"
                                )
                                continue
                            }
                            if (recordAddonNotices(response.streams, addon)) hasAppLinks = true
                            val streams = processStreams(response.streams ?: emptyList(), addon)
                            Log.d(
                                TAG,
                                "[StreamFetch][Episode] $label response addon=${addon.name} addonId=${addon.id} type=$requestType streams=${streams.size} elapsedMs=${System.currentTimeMillis() - startedAt}"
                            )
                            if (streams.isNotEmpty() || hasAppLinks) return streams
                        } catch (timeout: TimeoutCancellationException) {
                            throw timeout
                        } catch (error: Exception) {
                            lastError = error
                            if (AddonRateLimitTracker.isRateLimitError(error)) {
                                AddonRateLimitTracker.recordRateLimit(addon.id)
                                // Stop hammering a rate-limited addon with the
                                // remaining request types for this candidate.
                                break
                            }
                            Log.w(
                                TAG,
                                "[StreamFetch][Episode] $label failure addon=${addon.name} addonId=${addon.id} type=$requestType error=${error.toShortLogMessage()}"
                            )
                        }
                    }
                    if (lastError != null) {
                        AppLogger.breadcrumb(
                            tag = "Sources",
                            message = "episode_${label}_failed addon=${addon.id} error=${lastError::class.java.simpleName}",
                            severity = "warning"
                        )
                    }
                    return emptyList()
                }

                val tmdbEpisodeId = buildTmdbEpisodeIdCandidate(
                    tmdbId = tmdbId,
                    season = season,
                    episode = episode,
                    supportsTmdbIds = addonSupportsIdFamily(addon, "tmdb")
                )

                var addonStreams = emptyList<StreamSource>()
                val attemptedEpisodeCandidateKeys = linkedSetOf<String>()
                for (candidate in buildEpisodeIdCandidates(
                    seriesId = seriesId,
                    animeQuery = if (useKitsuFallback) animeQuery else null,
                    tmdbEpisodeId = tmdbEpisodeId,
                    preferNativeAnimeIds = preferNativeAnimeIds,
                    includeTmdbCandidate = true
                )) {
                    attemptedEpisodeCandidateKeys.add("${candidate.contentId}|${candidate.preferAnimePath}")
                    addonStreams = requestEpisodeId(
                        contentId = candidate.contentId,
                        label = candidate.label,
                        preferAnimePath = candidate.preferAnimePath
                    )
                    if (addonStreams.isNotEmpty() || hasAppLinks) break
                    // A 429 on an earlier candidate cools the addon down: skip
                    // the remaining ID candidates instead of re-hitting it.
                    if (AddonRateLimitTracker.isCoolingDown(addon.id)) break
                }

                if (addonStreams.isEmpty() && !hasAppLinks && nativeAnimeAddon && !AddonRateLimitTracker.isCoolingDown(addon.id)) {
                    // Only resolve an anime id when this item actually looked like anime. The
                    // retry fires purely because a native-anime addon returned nothing, so without
                    // this guard a non-anime title (an Israeli drama, say) gets run through the
                    // Kitsu title search and is offered a completely different show's streams.
                    val retryAnimeQuery = animeQuery
                        ?: if (resolveAsAnime) resolveAnimeQuery(NATIVE_ANIME_ID_LOOKUP_TIMEOUT_MS) else null
                    val retryTmdbEpisodeId = if (tmdbId != null && addonSupportsIdFamily(addon, "tmdb")) {
                        "tmdb:$tmdbId:$season:$episode"
                    } else null
                    val retryCandidates = buildNativeAnimeRetryCandidates(
                        seriesId = seriesId,
                        animeQuery = retryAnimeQuery,
                        tmdbEpisodeId = retryTmdbEpisodeId
                    ).filterNot { candidate ->
                        attemptedEpisodeCandidateKeys.contains("${candidate.contentId}|${candidate.preferAnimePath}")
                    }
                    if (retryCandidates.isNotEmpty()) {
                        Log.d(
                            TAG,
                            "[StreamFetch][Episode] native anime retry addon=${addon.name} addonId=${addon.id} candidates=${retryCandidates.joinToString(",") { it.label }}"
                        )
                    }
                    for (candidate in retryCandidates) {
                        attemptedEpisodeCandidateKeys.add("${candidate.contentId}|${candidate.preferAnimePath}")
                        addonStreams = requestEpisodeId(
                            contentId = candidate.contentId,
                            label = "retry_${candidate.label}",
                            preferAnimePath = candidate.preferAnimePath
                        )
                        if (addonStreams.isNotEmpty()) {
                            AppLogger.breadcrumb(
                                tag = "Sources",
                                message = "episode_native_anime_retry_success addon=${addon.id} candidate=${candidate.label}",
                                severity = "info"
                            )
                            break
                        }
                    }
                }

                // Daily show fallback: try air-date-based numbering (S{year}E{dayOfYear})
                // for shows like Jeopardy, talk shows, news where debrid files use
                // date-based episode IDs instead of TMDB sequential numbering.
                // Skipped while the addon is in 429 cooldown (see above).
                if (addonStreams.isEmpty() && !hasAppLinks && airDate != null && airDate.length >= 10 &&
                    !AddonRateLimitTracker.isCoolingDown(addon.id)
                ) {
                    try {
                        val dateParts = airDate.split("-")
                        if (dateParts.size == 3) {
                            val year = dateParts[0].toIntOrNull()
                            val month = dateParts[1].toIntOrNull()
                            val day = dateParts[2].toIntOrNull()
                            if (year != null && month != null && day != null) {
                                val cal = java.util.Calendar.getInstance().apply {
                                    set(java.util.Calendar.YEAR, year)
                                    set(java.util.Calendar.MONTH, month - 1)
                                    set(java.util.Calendar.DAY_OF_MONTH, day)
                                }
                                val dayOfYear = cal.get(java.util.Calendar.DAY_OF_YEAR)
                                val airDateId = "$imdbId:$year:$dayOfYear"
                                val airDateUrl = streamUrl("series", airDateId)
                                Log.d(
                                    TAG,
                                    "[StreamFetch][Episode] airDate request addon=${addon.name} addonId=${addon.id} url=${sanitizeLogUrl(airDateUrl)}"
                                )
                                val airDateResponse = streamApi.getAddonStreams(airDateUrl)
                                if (recordAddonNotices(airDateResponse.streams, addon)) hasAppLinks = true
                                val airDateStreams = processStreams(airDateResponse.streams ?: emptyList(), addon)
                                Log.d(
                                    TAG,
                                    "[StreamFetch][Episode] airDate response addon=${addon.name} addonId=${addon.id} streams=${airDateStreams.size}"
                                )
                                if (airDateStreams.isNotEmpty()) {
                                    addonStreams = airDateStreams
                                }
                            }
                        }
                    } catch (airDateError: Exception) {
                        if (AddonRateLimitTracker.isRateLimitError(airDateError)) {
                            AddonRateLimitTracker.recordRateLimit(addon.id)
                        }
                        Log.w(
                            TAG,
                            "[StreamFetch][Episode] airDate failure addon=${addon.name} addonId=${addon.id} error=${airDateError.toShortLogMessage()}"
                        )
                        AppLogger.breadcrumb(
                            tag = "Sources",
                            message = "episode_airdate_fallback_failed addon=${addon.id} error=${airDateError::class.java.simpleName}",
                            severity = "warning"
                        )
                    }
                }

                recordAddonFetchOutcome(
                    addonId = addon.id,
                    success = addonStreams.isNotEmpty() || hasAppLinks,
                    latencyMs = System.currentTimeMillis() - startedAt
                )
                addonStreams
            }
        } catch (timeout: TimeoutCancellationException) {
            Log.w(
                TAG,
                "[StreamFetch][Episode] timeout addon=${addon.name} addonId=${addon.id} timeoutMs=$addonTimeoutMs elapsedMs=${System.currentTimeMillis() - startedAt}"
            )
            AppLogger.breadcrumb(
                tag = "Sources",
                message = "addon_episode_timeout addon=${addon.id} latency=${latencyBucket(System.currentTimeMillis() - startedAt)}",
                severity = "warning"
            )
            recordAddonFetchOutcome(
                addonId = addon.id,
                success = false,
                latencyMs = System.currentTimeMillis() - startedAt
            )
            emptyList()
        } catch (error: Exception) {
            Log.w(
                TAG,
                "[StreamFetch][Episode] failure addon=${addon.name} addonId=${addon.id} elapsedMs=${System.currentTimeMillis() - startedAt} error=${error.toShortLogMessage()}"
            )
            AppLogger.breadcrumb(
                tag = "Sources",
                message = "addon_episode_failed addon=${addon.id} error=${error::class.java.simpleName} latency=${latencyBucket(System.currentTimeMillis() - startedAt)}",
                severity = "warning"
            )
            recordAddonFetchOutcome(
                addonId = addon.id,
                success = false,
                latencyMs = System.currentTimeMillis() - startedAt
            )
            if (AddonRateLimitTracker.isRateLimitError(error)) {
                AddonRateLimitTracker.recordRateLimit(addon.id)
            }
            emptyList()
        }
    }

    private suspend fun integrationCacheRevision(addons: List<Addon>): String {
        val enabled = streamIntegrationRepository.getUnifiedSourceOrderedIdsSync()
        // Usenet is not among [addons]; without this, saved lists ignored its settings until they expired.
        val usenet = usenetRepository?.get()?.currentSettings()?.searchRevision.orEmpty()
        return streamAddonConfigurationRevision(addons) + ":integrations:" + enabled.joinToString("|") +
            if (usenet.isEmpty()) "" else ":usenet:$usenet"
    }

    private suspend fun prioritizeStreamingAddons(streamAddons: List<Addon>): List<Addon> {
        // Usenet (Settings > Usenet) rides along as one more source "addon" when it is set up. It
        // is not a Stremio addon, so the Stremio switch and order don't apply to it.
        val usenet = usenetSourceAddon()
        val stremioEnabled = streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.STREMIO_ADDONS)
        if (!stremioEnabled) return listOfNotNull(usenet)
        val userOrderedIds = streamIntegrationRepository.getUnifiedSourceOrderedIdsSync()
        val enabledIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.STREMIO_ADDONS)
        return streamAddons.filter { "stremio:${it.id}" in enabledIds }.sortedWith(
            compareBy<Addon> { addon ->
                val pos = userOrderedIds.indexOf(addon.id)
                if (pos >= 0) pos else Int.MAX_VALUE
            }.thenByDescending { getAddonHealthBias(it.id) }
        ) + listOfNotNull(usenet)
    }

    private suspend fun usenetSourceAddon(): Addon? {
        val repo = usenetRepository?.get() ?: return null
        return try {
            if (repo.isActive()) UsenetRepository.sourceAddon else null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    /**
     * Resolve streams for a movie using INSTALLED addons
     * Uses progressive loading - streams appear as each addon responds
     */
    suspend fun resolveMovieStreams(
        imdbId: String,
        title: String = "",
        year: Int? = null,
        forceRefresh: Boolean = false,
        nativeType: String? = null
    ): StreamResult = withContext(Dispatchers.IO) {
        YouTubeCollection.videoIdFromMetaId(imdbId)?.let { videoId ->
            return@withContext StreamResult(listOf(YouTubeCollection.stream(videoId)), emptyList())
        }
        // Only with P2P on: some addons use a bare 40-hex (SHA-1) id that is not a torrent.
        if (com.arflix.tv.p2p.P2pSettings.isEnabled && TorrentIds.isPureTorrentId(imdbId)) {
            return@withContext StreamResult(listOfNotNull(TorrentIds.stream(imdbId, title)), emptyList())
        }
        ensureAddonHealthLoaded()
        val subtitles = mutableListOf<Subtitle>()
        val allAddons = installedAddonsForSourceResolution()
        val streamAddons = getStreamAddons(allAddons, nativeType ?: "movie", imdbId)
        // An addon-prefixed torrent id ("xxx:<hash>") that no installed addon answers for
        // still plays: the id carries the torrent itself.
        if (streamAddons.isEmpty()) {
            TorrentIds.stream(imdbId, title)?.let { return@withContext StreamResult(listOf(it), emptyList()) }
        }
        val cacheKey = streamCacheKey(
            profileId = profileManager.getProfileIdSync(),
            type = "movie",
            imdbId = imdbId,
            addonRevision = integrationCacheRevision(streamAddons)
        )
        val profileId = profileManager.getProfileIdSync()
        // This lookup is addon-only; see addonOnlyCacheKey for why it never writes the full key.
        val ownCacheKey = addonOnlyCacheKey(cacheKey)
        if (!forceRefresh) {
            synchronized(streamResultCache) {
                for (key in listOf(cacheKey, ownCacheKey)) {
                    val cached = streamResultCache[key]
                    if (cached != null && isStreamCacheFresh(cached)) {
                        return@withContext cached.result
                    }
                }
            }
            for (key in listOf(cacheKey, ownCacheKey)) {
                loadPersistedStreamResult(profileId, key)?.let { persisted ->
                    synchronized(streamResultCache) { streamResultCache[key] = persisted }
                    return@withContext persisted.result
                }
            }
        }

        val prioritizedAddons = prioritizeStreamingAddons(streamAddons)
        val movieRequest = MovieRuntimeRequest(imdbId = imdbId, title = title, year = year, nativeType = nativeType)
        val streams = addonRuntimeAggregator.resolveMovieStreams(
            stremioAddons = prioritizedAddons,
            request = movieRequest
        )
        val filteredStreams = applyQualityRegexFilters(streams)

        // Keep core source lookup fully addon-driven and non-blocking.
        // IPTV VOD enrichment is appended separately in ViewModels.

        val result = StreamResult(streams = filteredStreams, subtitles = emptyList())
        val finalCacheKey = addonOnlyCacheKey(
            streamCacheKey(
                profileId = profileId,
                type = "movie",
                imdbId = imdbId,
                addonRevision = integrationCacheRevision(streamAddons)
            )
        )
        val cachedResult = CachedStreamResult(result, System.currentTimeMillis())
        synchronized(streamResultCache) {
            streamResultCache[finalCacheKey] = cachedResult
        }
        persistStreamResult(profileId, finalCacheKey, cachedResult)
        result
    }

    fun resolveMovieStreamsProgressive(
        imdbId: String,
        title: String = "",
        year: Int? = null,
        forceRefresh: Boolean = false,
        sequential: Boolean = false,
        nativeType: String? = null
    ): Flow<ProgressiveStreamResult> = shareSourceSearch(
        key = listOf("movie", imdbId, nativeType),
        shareable = !forceRefresh && !sequential
    ) {
        searchMovieStreams(imdbId, title, year, forceRefresh, sequential, nativeType)
    }

    /**
     * Joins the search the previous screen already started for the same title. Not with Telegram
     * on: starting playback stops the details page's Telegram search, so its list is incomplete.
     */
    private fun shareSourceSearch(
        key: List<Any?>,
        shareable: Boolean,
        search: () -> Flow<ProgressiveStreamResult>
    ): Flow<ProgressiveStreamResult> = flow {
        val telegram = telegramSourceResolver.isEnabled() &&
            streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.TELEGRAM)
        if (!shareable || telegram) {
            emitAll(search())
        } else {
            emitAll(sourceSearches.join(key + profileManager.getProfileIdSync(), search))
        }
    }

    private fun searchMovieStreams(
        imdbId: String,
        title: String,
        year: Int?,
        forceRefresh: Boolean,
        sequential: Boolean,
        nativeType: String?
    ): Flow<ProgressiveStreamResult> = callbackFlow {
        // A YouTube collection video has exactly one source and no addon to ask.
        YouTubeCollection.videoIdFromMetaId(imdbId)?.let { videoId ->
            trySend(ProgressiveStreamResult(listOf(YouTubeCollection.stream(videoId)), emptyList(), 1, 1, true))
            close()
            awaitClose { }
            return@callbackFlow
        }
        // Only with P2P on: some addons use a bare 40-hex (SHA-1) id that is not a torrent.
        if (com.arflix.tv.p2p.P2pSettings.isEnabled && TorrentIds.isPureTorrentId(imdbId)) {
            trySend(ProgressiveStreamResult(listOfNotNull(TorrentIds.stream(imdbId, title)), emptyList(), 1, 1, true))
            close()
            awaitClose { }
            return@callbackFlow
        }
        // Retained so cancelling the collector (back-nav, superseded prefetch)
        // also stops the scrape instead of leaking it in repositoryScope.
        val noticeSink = AddonNoticeSink()
        val workerJob = repositoryScope.launch(noticeSink) {
            ensureAddonHealthLoaded()
            val allAddons = installedAddonsForSourceResolution()
            val streamAddons = getStreamAddons(allAddons, nativeType ?: "movie", imdbId)
            if (streamAddons.isEmpty()) {
                TorrentIds.stream(imdbId, title)?.let { torrent ->
                    trySend(ProgressiveStreamResult(listOf(torrent), emptyList(), 1, 1, true))
                    close()
                    return@launch
                }
            }
            val profileId = profileManager.getProfileIdSync()
            val baseCacheKey = streamCacheKey(
                profileId = profileId,
                type = "movie",
                imdbId = imdbId,
                addonRevision = integrationCacheRevision(streamAddons)
            )
            val cacheKey = if (sequential) "$baseCacheKey:seq" else baseCacheKey
            val telegramConnected = telegramSourceResolver.isEnabled() && streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.TELEGRAM)
            // "Search Telegram only on click" (Telegram settings): list only what an earlier search
            // found; the details screen offers the search itself as a source row. Worked out before
            // the saved-list checks below: every list returned — saved, stale or addon-less — carries
            // what a click-search already found, or reopening Sources dropped it (PR #757 review).
            val telegramOnClick = telegramConnected && telegramSourceResolver.searchOnClickOnly()
            val telegramEnabled = telegramConnected && !telegramOnClick
            val telegramCached = if (telegramOnClick) {
                telegramSourceResolver.cachedResults(title = title, imdbId = imdbId)
            } else emptyList()
            if (!forceRefresh) {
                var warmCache: CachedStreamResult? = null
                synchronized(streamResultCache) {
                    val cached = streamResultCache[cacheKey]
                    if (cached != null) {
                        if (isStreamCacheFresh(cached)) {
                            trySend(ProgressiveStreamResult(withCachedTelegramSources(cached.result.streams, telegramCached), cached.result.subtitles, 1, 1, true, notices = cached.notices))
                            close()
                            return@launch
                        }
                        warmCache = cached
                    }
                }
                if (warmCache == null) {
                    warmCache = loadPersistedStreamResult(
                        profileId = profileId,
                        cacheKey = cacheKey,
                        graceMs = streamResultCacheDiskStaleGraceMs
                    )
                }
                warmCache?.let { cached ->
                    synchronized(streamResultCache) { streamResultCache[cacheKey] = cached }
                    trySend(
                        ProgressiveStreamResult(
                            streams = withCachedTelegramSources(cached.result.streams, telegramCached),
                            subtitles = cached.result.subtitles,
                            completedAddons = 1,
                            totalAddons = 1,
                            isFinal = isStreamCacheFresh(cached),
                            notices = cached.notices
                        )
                    )
                    if (isStreamCacheFresh(cached)) {
                        close()
                        return@launch
                    }
                }
            }

            val prioritizedAddons = prioritizeStreamingAddons(streamAddons)
            if (prioritizedAddons.isEmpty() && !telegramEnabled) {
                Log.w(
                    TAG,
                    "[StreamFetch][Movie] no enabled streaming addons imdbId=$imdbId"
                )
                AppLogger.breadcrumb(
                    tag = "Sources",
                    message = "movie_no_stream_addons",
                    severity = "warning"
                )
                if (!forceRefresh) {
                    val cached = synchronized(streamResultCache) { streamResultCache[cacheKey] }
                    if (cached != null) {
                        trySend(ProgressiveStreamResult(withCachedTelegramSources(cached.result.streams, telegramCached), cached.result.subtitles, 1, 1, true, notices = cached.notices))
                        close()
                        return@launch
                    }
                    val persisted = loadPersistedStreamResult(profileId = profileId, cacheKey = cacheKey)
                    if (persisted != null) {
                        synchronized(streamResultCache) { streamResultCache[cacheKey] = persisted }
                        trySend(ProgressiveStreamResult(withCachedTelegramSources(persisted.result.streams, telegramCached), persisted.result.subtitles, 1, 1, true, notices = persisted.notices))
                        close()
                        return@launch
                    }
                }
                trySend(ProgressiveStreamResult(telegramCached, emptyList(), 0, 0, true))
                close()
                return@launch
            }

            Log.d(
                TAG,
                "[StreamFetch][Movie] querying addons imdbId=$imdbId stremio=${prioritizedAddons.size} telegram=$telegramEnabled sequential=$sequential"
            )

            val mutex = Mutex()
            val aggregatedStreams = mutableListOf<StreamSource>().apply { addAll(telegramCached) }
            var completed = 0
            // Set when the Telegram lookup did not run to the end (timed out, refused, or stopped
            // because playback started). The list is then not the answer and is not cached — the
            // next source list searches again (see TelegramResolution).
            var telegramIncomplete = false
            val totalAddons = prioritizedAddons.size + (if (telegramEnabled) 1 else 0)

            suspend fun sendProgress() {
                val deduped = aggregatedStreams
                    .filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    .distinctBy(::providerScopedStreamIdentity)
                val filtered = applyQualityRegexFilters(deduped)
                if (completed == totalAddons) {
                    val createdAtMs = System.currentTimeMillis()
                    val finalResult = StreamResult(filtered, emptyList())
                    if (!telegramIncomplete) {
                        val cached = CachedStreamResult(finalResult, createdAtMs, noticeSink.snapshot())
                        synchronized(streamResultCache) {
                            streamResultCache[cacheKey] = cached
                        }
                        persistStreamResult(
                            profileId = profileId,
                            cacheKey = cacheKey,
                            cached = cached
                        )
                    }
                    if (filtered.isEmpty()) {
                        AppLogger.breadcrumb(
                            tag = "Sources",
                            message = "movie_sources_final_empty total_addons=$totalAddons",
                            severity = "warning"
                        )
                    }
                }
                val progressiveResult = ProgressiveStreamResult(
                    filtered,
                    emptyList(),
                    completed,
                    totalAddons,
                    completed == totalAddons,
                    notices = noticeSink.snapshot()
                )
                trySend(progressiveResult)
                if (progressiveResult.isFinal) close()
            }

            if (sequential) {
                for (addon in prioritizedAddons) {
                    val addonStreams = try {
                        withTimeoutOrNull(3_500L) {
                            fetchMovieStreamsFromAddon(addon, imdbId, title = title, year = year, nativeType = nativeType)
                        } ?: emptyList()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.e(TAG, "[StreamFetch][Movie] stremio addon ${addon.id} failed", e)
                        emptyList()
                    }
                    val valid = addonStreams.filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    if (valid.isNotEmpty()) {
                        val filtered = applyQualityRegexFilters(valid)
                        if (filtered.isNotEmpty()) {
                            mutex.withLock {
                                aggregatedStreams.addAll(filtered)
                                completed = totalAddons
                                sendProgress()
                            }
                            return@launch
                        }
                    }
                    mutex.withLock {
                        completed += 1
                        sendProgress()
                    }
                }

                if (telegramEnabled) {
                    val telegramStreams = try {
                        val resolution = withTimeoutOrNull(3_500L) {
                            telegramSourceResolver.resolveDetailed(title = title, year = year, imdbId = imdbId, isMovie = true)
                        }
                        if (resolution?.complete != true) mutex.withLock { telegramIncomplete = true }
                        resolution?.streams.orEmpty()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.e(TAG, "[StreamFetch][Movie] telegram resolve failed", e)
                        mutex.withLock { telegramIncomplete = true }
                        emptyList()
                    }
                    val valid = telegramStreams.filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    if (valid.isNotEmpty()) {
                        val filtered = applyQualityRegexFilters(valid)
                        mutex.withLock {
                            aggregatedStreams.addAll(filtered)
                            completed = totalAddons
                            sendProgress()
                        }
                        return@launch
                    }
                    mutex.withLock {
                        completed += 1
                        sendProgress()
                    }
                }
            } else {
                prioritizedAddons.forEach { addon ->
                    launch {
                        val addonStreams = try {
                            fetchMovieStreamsFromAddon(addon, imdbId, title = title, year = year, nativeType = nativeType)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e

                            Log.e(TAG, "[StreamFetch][Movie] stremio addon ${addon.id} failed", e)
                            AppLogger.recordException(
                                throwable = e,
                                context = mapOf(
                                    "error_area" to "StreamRepository",
                                    "source_phase" to "movie_addon_parallel",
                                    "addon_id" to addon.id
                                )
                            )
                            emptyList()
                        }
                        mutex.withLock {
                            aggregatedStreams.addAll(addonStreams)
                            completed += 1
                            sendProgress()
                        }
                    }
                }

                if (telegramEnabled) {
                    launch {
                        // Telegram results are shown as they are found (the lookup runs in stages);
                        // each update is the whole list so far and replaces the previous one.
                        var shownTelegram: List<StreamSource> = emptyList()
                        val telegramStreams = try {
                            val resolution = telegramSourceResolver.resolveDetailed(
                                title = title, year = year, imdbId = imdbId, isMovie = true,
                                onFound = { partial ->
                                    mutex.withLock {
                                        aggregatedStreams.removeAll(shownTelegram)
                                        aggregatedStreams.addAll(partial)
                                        shownTelegram = partial
                                        sendProgress()
                                    }
                                }
                            )
                            if (!resolution.complete) mutex.withLock { telegramIncomplete = true }
                            resolution.streams
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e

                            Log.e(TAG, "[StreamFetch][Movie] telegram resolve failed", e)
                            mutex.withLock { telegramIncomplete = true }
                            emptyList()
                        }
                        mutex.withLock {
                            aggregatedStreams.removeAll(shownTelegram)
                            aggregatedStreams.addAll(telegramStreams)
                            completed += 1
                            sendProgress()
                        }
                    }
                }
            }
        }
        awaitClose { workerJob.cancel() }
    }

    suspend fun resolveMovieVodOnly(
        imdbId: String?,
        title: String = "",
        year: Int? = null,
        tmdbId: Int? = null,
        timeoutMs: Long = 15_000L
    ): StreamSource? = resolveMovieVodSources(
        imdbId = imdbId,
        title = title,
        year = year,
        tmdbId = tmdbId,
        timeoutMs = timeoutMs
    ).firstOrNull()

    suspend fun resolveAddonStreams(
        addon: Addon,
        mediaType: MediaType,
        imdbId: String,
        title: String = "",
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        genreIds: List<Int> = emptyList(),
        originalLanguage: String? = null,
        animeQueryOverride: String? = null,
        airDate: String? = null,
        timeoutMs: Long = 3_500L,
        nativeType: String? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(timeoutMs) {
            try {
                if (mediaType == MediaType.MOVIE) {
                    fetchMovieStreamsFromAddon(addon = addon, imdbId = imdbId, title = title, year = year, nativeType = nativeType)
                } else {
                    fetchEpisodeStreamsFromAddon(
                        addon = addon,
                        imdbId = imdbId,
                        season = season ?: 1,
                        episode = episode ?: 1,
                        tmdbId = tmdbId,
                        tvdbId = tvdbId,
                        genreIds = genreIds,
                        originalLanguage = originalLanguage,
                        title = title,
                        animeQueryOverride = animeQueryOverride,
                        airDate = airDate,
                        nativeType = nativeType
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "[StreamFetch] resolveAddonStreams failed addon=${addon.id}", e)
                emptyList()
            }
        }.orEmpty()
    }

    /**
     * Whether source lists should offer Telegram as a "Search Telegram" row instead of searching
     * by themselves (the Telegram setting, when Telegram is connected and enabled).
     */
    suspend fun isTelegramSearchOnClick(): Boolean =
        telegramSourceResolver.isEnabled() &&
            streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.TELEGRAM) &&
            telegramSourceResolver.searchOnClickOnly()

    /**
     * The search the user asked for from a source list. Same lookup, cache key and staged results
     * as the automatic one: [onFound] gets the whole list so far each time it grows.
     */
    suspend fun searchTelegramNow(
        mediaType: MediaType,
        title: String,
        year: Int?,
        season: Int?,
        episode: Int?,
        imdbId: String,
        onFound: suspend (List<StreamSource>) -> Unit
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        if (mediaType == MediaType.MOVIE) {
            telegramSourceResolver.resolveDetailed(title = title, year = year, imdbId = imdbId, isMovie = true, onFound = onFound)
        } else {
            telegramSourceResolver.resolveDetailed(
                title = title, year = null, season = season, episode = episode,
                imdbId = imdbId, isMovie = false, onFound = onFound
            )
        }.streams
    }

    /** Playback is starting: stop running Telegram searches and keep new ones quiet. */
    fun onPlaybackStarted() = telegramSourceResolver.onPlaybackStarted()

    /** The player closed; Telegram searches may notify again. */
    fun onPlaybackEnded() = telegramSourceResolver.onPlaybackEnded()

    suspend fun resolveTelegramStreams(
        mediaType: MediaType,
        title: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
        imdbId: String? = null,
        timeoutMs: Long = 3_500L
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        if (!telegramSourceResolver.isEnabled() || !streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.TELEGRAM)) {
            return@withContext emptyList()
        }
        if (telegramSourceResolver.searchOnClickOnly()) {
            // No search from the player: only what the user's own search already found.
            return@withContext telegramSourceResolver.cachedResults(
                title = title,
                season = if (mediaType == MediaType.MOVIE) null else season ?: 1,
                episode = if (mediaType == MediaType.MOVIE) null else episode ?: 1,
                imdbId = imdbId.orEmpty()
            )
        }
        withTimeoutOrNull(timeoutMs) {
            try {
                if (mediaType == MediaType.MOVIE) {
                    telegramSourceResolver.resolve(title = title, year = year, imdbId = imdbId.orEmpty(), isMovie = true)
                } else {
                    telegramSourceResolver.resolve(
                        title = title,
                        year = null,
                        season = season ?: 1,
                        episode = episode ?: 1,
                        imdbId = imdbId.orEmpty(),
                        isMovie = false
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "[StreamFetch] resolveTelegramStreams failed", e)
                emptyList()
            }
        }.orEmpty()
    }

    suspend fun hasHomeServerConnections(): Boolean = withContext(Dispatchers.IO) {
        runCatching { homeServerRepository.hasUsableConnections() }.getOrDefault(false)
    }

    /** True when an Xtream playlist can be searched by hand for this kind of title (#1218). */
    suspend fun hasIptvManualVodSearch(isSeries: Boolean): Boolean = try {
        iptvRepository.hasXtreamVodSearchProviders(
            isSeries = isSeries,
            allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.IPTV_VOD)
        )
    } catch (error: Exception) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        false
    }

    /** Searches the Xtream playlists' movie or series catalogue for a title the user typed. */
    suspend fun searchIptvVod(query: String, isSeries: Boolean): List<IptvVodSearchHit> =
        iptvRepository.searchXtreamVod(
            query = query,
            isSeries = isSeries,
            allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.IPTV_VOD)
        )

    /**
     * Remembers [hit] for this title and returns its playable sources (for a
     * series: the given episode in that series).
     */
    suspend fun linkIptvVod(
        hit: IptvVodSearchHit,
        tmdbId: Int?,
        imdbId: String?,
        season: Int? = null,
        episode: Int? = null
    ): Pair<Boolean, List<StreamSource>> {
        val saved = iptvRepository.saveManualVodLink(hit.isSeries, tmdbId, imdbId, hit)
        val sources = iptvRepository.sourcesForManualHit(hit, season, episode)
        return saved to sources
    }

    /** Counterpart of [hasHomeServerConnections] for IPTV playlists and portals. */
    suspend fun hasIptvVodProviders(): Boolean = withContext(Dispatchers.IO) {
        try {
            iptvRepository.hasVodSearchProviders(
                streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.IPTV_VOD)
            )
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            false
        }
    }

    /**
     * True when this profile has nothing that could ever play a film or episode: no streaming
     * addon, plugin, home server, IPTV playlist with films, Telegram or Usenet. Searching is then
     * pointless and the viewer needs to hear how to add a source, not that nothing was found.
     * False when it can't be told, so a real search is never skipped by mistake.
     */
    suspend fun hasNoPlayableSource(): Boolean = withContext(Dispatchers.IO) {
        try {
            val sportsOnly = installedAddons.first()
                .filter(SportsAddonCapabilities::isSportsOnlyLiveTvAddon)
                .map { "stremio:${it.id}" }
                .toSet()
            val providers = streamIntegrationRepository.getProviderItems().filterNot { it.id in sportsOnly }
            !hasPlayableProvider(providers) &&
                !hasHomeServerConnections() &&
                !hasIptvVodProviders() &&
                !telegramSourceResolver.isEnabledOrConnecting() &&
                usenetSourceAddon() == null
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            Log.w(TAG, "Could not tell whether any source is set up: ${error.message}")
            false
        }
    }

    suspend fun resolveMovieHomeServerSources(
        imdbId: String?,
        title: String = "",
        year: Int? = null,
        tmdbId: Int? = null,
        timeoutMs: Long = 5_000L,
        providerId: String? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(timeoutMs.coerceIn(250L, 20_000L)) {
            homeServerRepository.resolveMovieSources(
                imdbId = imdbId,
                title = title,
                year = year,
                tmdbId = tmdbId,
                allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.HOME_SERVER, providerId)
            )
        }.orEmpty()
    }

    /** The connected home servers that cannot give sources now, to say so instead of only "no sources". */
    suspend fun homeServerConnectionProblems(): List<HomeServerConnectionProblem> = withContext(Dispatchers.IO) {
        try {
            if (!streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.HOME_SERVER)) {
                return@withContext emptyList()
            }
            homeServerRepository.findConnectionProblems(
                streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.HOME_SERVER)
            )
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            Log.w(TAG, "Could not check the home servers: ${error.message}")
            emptyList()
        }
    }

    suspend fun resolveMovieVodSources(
        imdbId: String?,
        title: String = "",
        year: Int? = null,
        tmdbId: Int? = null,
        timeoutMs: Long = 15_000L,
        originalTitle: String? = null,
        providerId: String? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        val sources = withTimeoutOrNull(timeoutMs.coerceIn(500L, 90_000L)) {
            runCatching {
                iptvRepository.findMovieVodSources(
                    title = title,
                    year = year,
                    imdbId = imdbId,
                    tmdbId = tmdbId,
                    allowNetwork = true,
                    originalTitle = originalTitle,
                    allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.IPTV_VOD, providerId)
                )
            }.onFailure { e ->
                System.err.println("[VOD] resolveMovieVodSources failed: ${e.message}")
                AppLogger.recordException(
                    throwable = e,
                    context = mapOf(
                        "error_area" to "StreamRepository",
                        "source_phase" to "movie_vod_resolution"
                    )
                )
            }.getOrDefault(emptyList())
        }.orEmpty()
        applyQualityRegexFilters(sources)
    }

    /**
     * Hands messages and links to other apps, which an addon sent instead of sources, to the
     * running search's [AddonNoticeSink]. True when there were links to other apps.
     */
    private suspend fun recordAddonNotices(streams: List<StremioStream>?, addon: Addon): Boolean {
        if (streams.isNullOrEmpty()) return false
        // A YouTube page plays in ARVIO's own YouTube player where the build has it.
        val appLinks = externalAppLinks(streams.filterNot(::isPlayedAsYouTube), addon.id, addon.name)
        currentCoroutineContext()[AddonNoticeSink]?.let { sink ->
            aioStreamsNotices(streams, addon.id, addon.name).forEach(sink::add)
            appLinks.forEach(sink::add)
        }
        return appLinks.isNotEmpty()
    }

    /**
     * Process raw streams into StreamSource objects -  processStreams
     */
    private fun processStreams(streams: List<StremioStream>, addon: Addon): List<StreamSource> {
        val filtered = streams.filter { stream ->
            isPlayedAsYouTube(stream) || (stream.hasPlayableLink() && isSupportedPlaybackCandidate(stream))
        }

        return filtered
            .map { stream ->
                addonYouTubeStream(stream, addon)?.let { return@map it }
                val rawStreamUrl = stream.getStreamUrl()
                val streamUrl = when {
                    !rawStreamUrl.isNullOrBlank() -> rawStreamUrl
                    // Some addons use ytId without providing a URL.
                    !stream.ytId.isNullOrBlank() -> "https://www.youtube.com/watch?v=${stream.ytId}"
                    else -> null
                }

                // Extract embedded subtitles from stream
                val embeddedSubs = stream.subtitles?.mapIndexed { index, sub ->
                        val normalizedLang = normalizeLanguageCode(sub.lang)
                        // Use the original lang as fallback instead of hardcoding "en",
                        // so non-English subs with unparseable codes aren't mislabeled.
                        val langFallback = sub.lang?.trim()?.lowercase()?.take(2) ?: "und"
                        Subtitle(
                            id = sub.id ?: "${addon.id}_stream_sub_$index",
                            url = sub.url ?: "",
                            lang = normalizedLang.ifBlank { langFallback },
                            label = buildSubtitleLabel(normalizedLang.ifBlank { langFallback }, sub.label, addon.name, sub.id),
                            provider = addon.name
                        )
                    } ?: emptyList()

                val torrentName = stream.getTorrentName()
                val qualityFromTorrent = parseQuality(torrentName)

                StreamSource(
                    source = torrentName,
                    addonName = addon.name + " - " + stream.getSourceName(),
                    addonId = addon.id,
                    quality = if (qualityFromTorrent != "Unknown") qualityFromTorrent else stream.getQuality(),
                    size = stream.getSize(),
                    sizeBytes = parseSizeToBytes(stream.getSize()),
                    url = streamUrl,
                    infoHash = stream.infoHash,
                    fileIdx = stream.fileIdx,
                    behaviorHints = stream.behaviorHints?.let {
                        val requestHeaders = mergeRequestHeaders(
                            base = mergeRequestHeaders(
                                base = sanitizeRequestHeaders(stream.headers),
                                extra = sanitizeRequestHeaders(it.headers)
                            ),
                            extra = sanitizeRequestHeaders(it.proxyHeaders?.request)
                        )
                        ModelStreamBehaviorHints(
                            notWebReady = it.notWebReady ?: false,
                            cached = it.cached,
                            bingeGroup = it.bingeGroup,
                            countryWhitelist = it.countryWhitelist,
                            proxyHeaders = if (requestHeaders.isNotEmpty() || it.proxyHeaders?.response != null) {
                                ModelProxyHeaders(
                                    request = requestHeaders.takeIf { headers -> headers.isNotEmpty() },
                                    response = it.proxyHeaders?.response
                                )
                            } else null,
                            videoHash = it.videoHash,
                            videoSize = it.videoSize,
                            filename = it.filename,
                            provider = it.provider.asAddonMetadataText(),
                            providerCode = it.providerCode.asAddonMetadataText(),
                            sourceLabel = it.source.asAddonMetadataText(),
                            indexer = it.indexer.asAddonMetadataText(),
                            indexerCode = it.indexerCode.asAddonMetadataText(),
                            language = it.language.asAddonMetadataText()
                        )
                    } ?: stream.headers?.let { rawHeaders ->
                        val requestHeaders = sanitizeRequestHeaders(rawHeaders)
                        ModelStreamBehaviorHints(
                            notWebReady = false,
                            proxyHeaders = requestHeaders
                                .takeIf { headers -> headers.isNotEmpty() }
                                ?.let { headers -> ModelProxyHeaders(request = headers) }
                        )
                    },
                    subtitles = embeddedSubs,
                    sources = stream.sources ?: emptyList(),
                    description = stream.description?.trim()?.takeIf { it.isNotBlank() },
                    rawLabel = stream.name?.trim()?.takeIf { it.isNotBlank() },
                    addonTitle = stream.title?.trim()?.takeIf { it.isNotBlank() }
                )
            }
    }

    /**
     * A stream an addon offers as a YouTube video — Stremio's `ytId`, or a youtube.com / youtu.be
     * link — played through ARVIO's own YouTube player, like a video of the YouTube row (an
     * addon with a broadcaster's episodes that are only on YouTube, say). Without this the
     * watch page itself was handed to the player, which can't play a web page. Sideload builds
     * only, like the rest of YouTube playback from search and sources.
     */
    private fun addonYouTubeStream(stream: StremioStream, addon: Addon): StreamSource? {
        if (!BuildConfig.YOUTUBE_SEARCH_AVAILABLE) return null
        val videoId = YouTubeCollection.videoIdOfAddonStream(stream.ytId, stream.url ?: stream.externalUrl) ?: return null
        val label = listOfNotNull(stream.name, stream.title)
            .map { it.trim() }.firstOrNull { it.isNotBlank() }
        return YouTubeCollection.stream(videoId).copy(
            source = label ?: YouTubeCollection.ADDON_NAME,
            addonName = "${addon.name} - ${YouTubeCollection.ADDON_NAME}",
            description = stream.description?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    /** A YouTube video is played through the YouTube player (see [addonYouTubeStream]). */
    private fun isPlayedAsYouTube(stream: StremioStream): Boolean =
        BuildConfig.YOUTUBE_SEARCH_AVAILABLE &&
            (stream.url ?: stream.externalUrl)?.let(YouTubeCollection::videoIdFromUrl) != null

    private fun isSupportedPlaybackCandidate(stream: StremioStream): Boolean {
        val url = stream.getStreamUrl()?.trim().orEmpty()
        if (url.isBlank()) return true

        val lower = url.lowercase(Locale.US)
        if (!(lower.startsWith("http://") || lower.startsWith("https://"))) return true

        // Providers occasionally return informational web pages as "streams".
        // Keep these out of the playable source list to avoid guaranteed playback errors.
        val blockedWebTargets = listOf(
            "github.com/",
            "raw.githubusercontent.com/",
            "youtube.com/watch",
            "youtu.be/"
        )
        if (blockedWebTargets.any { lower.contains(it) }) return false

        return true
    }

    /**
     * Resolve streams for a TV episode - with timeouts for faster loading
     */
    suspend fun resolveEpisodeStreams(
        imdbId: String,
        season: Int,
        episode: Int,
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        genreIds: List<Int> = emptyList(),
        originalLanguage: String? = null,
        title: String = "",
        forceRefresh: Boolean = false,
        animeQueryOverride: String? = null,
        airDate: String? = null,
        // A native addon item's own type ("Podcasts"), for addon selection and /meta, /stream.
        nativeType: String? = null
    ): StreamResult = withContext(Dispatchers.IO) {
        // Native addon items carry a negative stand-in id, which no addon knows as TMDB.
        val tmdbId = tmdbId?.takeIf { it > 0 }
        ensureAddonHealthLoaded()
        val subtitles = mutableListOf<Subtitle>()
        val allAddons = installedAddonsForSourceResolution()
        val isAnime = animeMapper.isAnimeContent(tmdbId, genreIds, originalLanguage)
        val streamAddons = getEpisodeStreamAddons(
            addons = allAddons,
            imdbId = imdbId,
            tmdbId = tmdbId,
            isAnime = isAnime,
            genreIds = genreIds,
            originalLanguage = originalLanguage,
            nativeType = nativeType
        )
        val cacheKey = streamCacheKey(
            profileId = profileManager.getProfileIdSync(),
            type = EPISODE_STREAM_CACHE_TYPE,
            imdbId = imdbId,
            season = season,
            episode = episode,
            providerEpisodeId = animeQueryOverride,
            addonRevision = integrationCacheRevision(streamAddons)
        )
        // This lookup is addon-only; see addonOnlyCacheKey for why it never writes the full key.
        val ownCacheKey = addonOnlyCacheKey(cacheKey)
        if (!forceRefresh) {
            synchronized(streamResultCache) {
                for (key in listOf(cacheKey, ownCacheKey)) {
                    val cached = streamResultCache[key]
                    if (cached != null && isStreamCacheFresh(cached)) {
                        return@withContext cached.result
                    }
                }
            }
        }

        val prioritizedAddons = prioritizeStreamingAddons(streamAddons)
        val episodeRequest = EpisodeRuntimeRequest(
            imdbId = imdbId,
            season = season,
            episode = episode,
            tmdbId = tmdbId,
            tvdbId = tvdbId,
            genreIds = genreIds,
            originalLanguage = originalLanguage,
            title = title,
            airDate = airDate,
            animeQueryOverride = animeQueryOverride,
            nativeType = nativeType
        )
        val streams = addonRuntimeAggregator.resolveEpisodeStreams(
            stremioAddons = prioritizedAddons,
            request = episodeRequest
        )
        val filteredStreams = applyQualityRegexFilters(streams)

        // Keep core source lookup fully addon-driven and non-blocking.
        // IPTV VOD enrichment is appended separately in ViewModels.

        val result = StreamResult(filteredStreams, subtitles)
        synchronized(streamResultCache) {
            streamResultCache[ownCacheKey] = CachedStreamResult(result = result, createdAtMs = System.currentTimeMillis())
        }
        result
    }

    fun resolveEpisodeStreamsProgressive(
        imdbId: String,
        season: Int,
        episode: Int,
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        genreIds: List<Int> = emptyList(),
        originalLanguage: String? = null,
        title: String = "",
        forceRefresh: Boolean = false,
        animeQueryOverride: String? = null,
        airDate: String? = null,
        sequential: Boolean = false,
        // A native addon item's own type ("Podcasts"), for addon selection and /meta, /stream.
        nativeType: String? = null
    ): Flow<ProgressiveStreamResult> = shareSourceSearch(
        key = listOf("episode", imdbId, season, episode, animeQueryOverride, nativeType),
        shareable = !forceRefresh && !sequential
    ) {
        searchEpisodeStreams(
            imdbId, season, episode, tmdbId, tvdbId, genreIds, originalLanguage, title,
            forceRefresh, animeQueryOverride, airDate, sequential, nativeType
        )
    }

    private fun searchEpisodeStreams(
        imdbId: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        tvdbId: Int?,
        genreIds: List<Int>,
        originalLanguage: String?,
        title: String,
        forceRefresh: Boolean,
        animeQueryOverride: String?,
        airDate: String?,
        sequential: Boolean,
        nativeType: String?
    ): Flow<ProgressiveStreamResult> = callbackFlow {
        // Native addon items carry a negative stand-in id, which no addon knows as TMDB.
        val tmdbId = tmdbId?.takeIf { it > 0 }
        // Retained so cancelling the collector (back-nav, superseded prefetch)
        // also stops the scrape instead of leaking it in repositoryScope.
        val noticeSink = AddonNoticeSink()
        val workerJob = repositoryScope.launch(noticeSink) {
            ensureAddonHealthLoaded()
            val allAddons = installedAddonsForSourceResolution()
            val isAnime = animeMapper.isAnimeContent(tmdbId, genreIds, originalLanguage)
            val streamAddons = getEpisodeStreamAddons(
                addons = allAddons,
                imdbId = imdbId,
                tmdbId = tmdbId,
                isAnime = isAnime,
                genreIds = genreIds,
                originalLanguage = originalLanguage,
                nativeType = nativeType
            )
            val baseCacheKey = streamCacheKey(
                profileId = profileManager.getProfileIdSync(),
                type = EPISODE_STREAM_CACHE_TYPE,
                imdbId = imdbId,
                season = season,
                episode = episode,
                providerEpisodeId = animeQueryOverride,
                addonRevision = integrationCacheRevision(streamAddons)
            )
            val cacheKey = if (sequential) "$baseCacheKey:seq" else baseCacheKey
            val telegramConnected = telegramSourceResolver.isEnabled() && streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.TELEGRAM)
            // "Search Telegram only on click" (Telegram settings): list only what an earlier search
            // found; the details screen offers the search itself as a source row. Worked out before
            // the saved-list checks below: every list returned — saved, stale or addon-less — carries
            // what a click-search already found, or reopening Sources dropped it (PR #757 review).
            val telegramOnClick = telegramConnected && telegramSourceResolver.searchOnClickOnly()
            val telegramEnabled = telegramConnected && !telegramOnClick
            val telegramCached = if (telegramOnClick) {
                telegramSourceResolver.cachedResults(title = title, season = season, episode = episode, imdbId = imdbId)
            } else emptyList()
            if (!forceRefresh) {
                var staleCache: CachedStreamResult? = null
                synchronized(streamResultCache) {
                    val cached = streamResultCache[cacheKey]
                    if (cached != null) {
                        if (isStreamCacheFresh(cached)) {
                            trySend(ProgressiveStreamResult(withCachedTelegramSources(cached.result.streams, telegramCached), cached.result.subtitles, 1, 1, true, notices = cached.notices))
                            close()
                            return@launch
                        }
                        staleCache = cached
                    }
                }
                staleCache?.let { cached ->
                    trySend(
                        ProgressiveStreamResult(
                            streams = withCachedTelegramSources(cached.result.streams, telegramCached),
                            subtitles = cached.result.subtitles,
                            completedAddons = 0,
                            totalAddons = 1,
                            isFinal = false,
                            notices = cached.notices
                        )
                    )
                }
            }

            val prioritizedAddons = prioritizeStreamingAddons(streamAddons)
            if (prioritizedAddons.isEmpty() && !telegramEnabled) {
                Log.w(
                    TAG,
                    "[StreamFetch][Episode] no enabled streaming addons imdbId=$imdbId season=$season episode=$episode"
                )
                AppLogger.breadcrumb(
                    tag = "Sources",
                    message = "episode_no_stream_addons season_set=${season > 0} episode_set=${episode > 0}",
                    severity = "warning"
                )
                if (!forceRefresh) {
                    val cached = synchronized(streamResultCache) { streamResultCache[cacheKey] }
                    if (cached != null) {
                        trySend(ProgressiveStreamResult(withCachedTelegramSources(cached.result.streams, telegramCached), cached.result.subtitles, 1, 1, true, notices = cached.notices))
                        close()
                        return@launch
                    }
                }
                trySend(ProgressiveStreamResult(telegramCached, emptyList(), 0, 0, true))
                close()
                return@launch
            }

            Log.d(
                TAG,
                "[StreamFetch][Episode] querying addons imdbId=$imdbId stremio=${prioritizedAddons.size} telegram=$telegramEnabled sequential=$sequential"
            )

            val mutex = Mutex()
            val aggregatedStreams = mutableListOf<StreamSource>().apply { addAll(telegramCached) }
            var completed = 0
            // Set when the Telegram lookup did not run to the end (timed out, refused, or stopped
            // because playback started). The list is then not the answer and is not cached — the
            // next source list searches again (see TelegramResolution).
            var telegramIncomplete = false
            val totalAddons = prioritizedAddons.size + (if (telegramEnabled) 1 else 0)

            suspend fun sendProgress() {
                val deduped = aggregatedStreams
                    .filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    .distinctBy(::providerScopedStreamIdentity)
                val filtered = applyQualityRegexFilters(deduped)
                if (completed == totalAddons) {
                    val createdAtMs = System.currentTimeMillis()
                    val finalResult = StreamResult(filtered, emptyList())
                    if (!telegramIncomplete) {
                        synchronized(streamResultCache) {
                            streamResultCache[cacheKey] = CachedStreamResult(finalResult, createdAtMs, noticeSink.snapshot())
                        }
                    }
                    if (filtered.isEmpty()) {
                        AppLogger.breadcrumb(
                            tag = "Sources",
                            message = "episode_sources_final_empty total_addons=$totalAddons",
                            severity = "warning"
                        )
                    }
                }
                val progressiveResult = ProgressiveStreamResult(
                    filtered,
                    emptyList(),
                    completed,
                    totalAddons,
                    completed == totalAddons,
                    notices = noticeSink.snapshot()
                )
                trySend(progressiveResult)
                if (progressiveResult.isFinal) close()
            }

            if (sequential) {
                for (addon in prioritizedAddons) {
                    val addonStreams = try {
                        withTimeoutOrNull(3_500L) {
                            fetchEpisodeStreamsFromAddon(
                                addon = addon,
                                imdbId = imdbId,
                                season = season,
                                episode = episode,
                                tmdbId = tmdbId,
                                tvdbId = tvdbId,
                                genreIds = genreIds,
                                originalLanguage = originalLanguage,
                                title = title,
                                animeQueryOverride = animeQueryOverride,
                                airDate = airDate,
                                nativeType = nativeType
                            )
                        } ?: emptyList()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.e(TAG, "[StreamFetch][Episode] stremio addon ${addon.id} failed", e)
                        emptyList()
                    }
                    val valid = addonStreams.filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    if (valid.isNotEmpty()) {
                        val filtered = applyQualityRegexFilters(valid)
                        if (filtered.isNotEmpty()) {
                            mutex.withLock {
                                aggregatedStreams.addAll(filtered)
                                completed = totalAddons
                                sendProgress()
                            }
                            return@launch
                        }
                    }
                    mutex.withLock {
                        completed += 1
                        sendProgress()
                    }
                }

                if (telegramEnabled) {
                    val telegramStreams = try {
                        val resolution = withTimeoutOrNull(3_500L) {
                            telegramSourceResolver.resolveDetailed(
                                title = title,
                                year = null,
                                season = season,
                                episode = episode,
                                imdbId = imdbId,
                                isMovie = false
                            )
                        }
                        if (resolution?.complete != true) mutex.withLock { telegramIncomplete = true }
                        resolution?.streams.orEmpty()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.e(TAG, "[StreamFetch][Episode] telegram resolve failed", e)
                        mutex.withLock { telegramIncomplete = true }
                        emptyList()
                    }
                    val valid = telegramStreams.filter { stream ->
                        val u = stream.url?.trim().orEmpty()
                        u.isNotBlank() || !stream.infoHash.isNullOrBlank()
                    }
                    if (valid.isNotEmpty()) {
                        val filtered = applyQualityRegexFilters(valid)
                        mutex.withLock {
                            aggregatedStreams.addAll(filtered)
                            completed = totalAddons
                            sendProgress()
                        }
                        return@launch
                    }
                    mutex.withLock {
                        completed += 1
                        sendProgress()
                    }
                }
            } else {
                prioritizedAddons.forEach { addon ->
                    launch {
                        val addonStreams = try {
                            fetchEpisodeStreamsFromAddon(
                                addon = addon,
                                imdbId = imdbId,
                                season = season,
                                episode = episode,
                                tmdbId = tmdbId,
                                tvdbId = tvdbId,
                                genreIds = genreIds,
                                originalLanguage = originalLanguage,
                                title = title,
                                animeQueryOverride = animeQueryOverride,
                                airDate = airDate,
                                nativeType = nativeType
                            )
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e

                            Log.e(TAG, "[StreamFetch][Episode] stremio addon ${addon.id} failed", e)
                            AppLogger.recordException(
                                throwable = e,
                                context = mapOf(
                                    "error_area" to "StreamRepository",
                                    "source_phase" to "episode_addon_parallel",
                                    "addon_id" to addon.id,
                                    "season_set" to (season > 0).toString(),
                                    "episode_set" to (episode > 0).toString()
                                )
                            )
                            emptyList()
                        }
                        mutex.withLock {
                            aggregatedStreams.addAll(addonStreams)
                            completed += 1
                            sendProgress()
                        }
                    }
                }

                if (telegramEnabled) {
                    launch {
                        // Telegram results are shown as they are found (the lookup runs in stages);
                        // each update is the whole list so far and replaces the previous one.
                        var shownTelegram: List<StreamSource> = emptyList()
                        val telegramStreams = try {
                            val resolution = telegramSourceResolver.resolveDetailed(
                                title = title,
                                year = null,
                                season = season,
                                episode = episode,
                                imdbId = imdbId,
                                isMovie = false,
                                onFound = { partial ->
                                    mutex.withLock {
                                        aggregatedStreams.removeAll(shownTelegram)
                                        aggregatedStreams.addAll(partial)
                                        shownTelegram = partial
                                        sendProgress()
                                    }
                                }
                            )
                            if (!resolution.complete) mutex.withLock { telegramIncomplete = true }
                            resolution.streams
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e

                            Log.e(TAG, "[StreamFetch][Episode] telegram resolve failed", e)
                            mutex.withLock { telegramIncomplete = true }
                            emptyList()
                        }
                        mutex.withLock {
                            aggregatedStreams.removeAll(shownTelegram)
                            aggregatedStreams.addAll(telegramStreams)
                            completed += 1
                            sendProgress()
                        }
                    }
                }
            }
        }
        awaitClose { workerJob.cancel() }
    }

    suspend fun resolveEpisodeVodOnly(
        imdbId: String?,
        season: Int,
        episode: Int,
        title: String = "",
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        timeoutMs: Long = 45_000L
    ): StreamSource? = resolveEpisodeVodSources(
        imdbId = imdbId,
        season = season,
        episode = episode,
        title = title,
        tmdbId = tmdbId,
        tvdbId = tvdbId,
        timeoutMs = timeoutMs
    ).firstOrNull()

    suspend fun resolveEpisodeHomeServerSources(
        imdbId: String?,
        season: Int,
        episode: Int,
        title: String = "",
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        timeoutMs: Long = 5_000L,
        providerId: String? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(timeoutMs.coerceIn(250L, 20_000L)) {
            homeServerRepository.resolveEpisodeSources(
                imdbId = imdbId,
                title = title,
                season = season,
                episode = episode,
                tmdbId = tmdbId,
                tvdbId = tvdbId,
                allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.HOME_SERVER, providerId)
            )
        }.orEmpty()
    }

    /** Episodes a connected home server has and TMDB does not, see [HomeServerRepository.loadExtraEpisodes]. */
    suspend fun homeServerExtraEpisodes(imdbId: String?, title: String, tmdbId: Int): List<Episode> =
        withContext(Dispatchers.IO) {
            if (!streamIntegrationRepository.isIntegrationEnabled(StreamIntegrationType.HOME_SERVER)) {
                return@withContext emptyList()
            }
            homeServerRepository.loadExtraEpisodes(
                imdbId = imdbId,
                title = title,
                tmdbId = tmdbId,
                allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.HOME_SERVER)
            )
        }

    suspend fun resolveEpisodeVodSources(
        imdbId: String?,
        season: Int,
        episode: Int,
        title: String = "",
        tmdbId: Int? = null,
        tvdbId: Int? = null,
        timeoutMs: Long = 45_000L,
        originalTitle: String? = null,
        providerId: String? = null
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        val sources = withPartialVodResults(timeoutMs.coerceIn(500L, 90_000L)) { onSources ->
            runCatching {
                iptvRepository.findEpisodeVodSources(
                    title = title,
                    season = season,
                    episode = episode,
                    imdbId = imdbId,
                    tmdbId = tmdbId,
                    allowNetwork = true,
                    originalTitle = originalTitle,
                    onSources = onSources,
                    allowedProviderIds = streamIntegrationRepository.enabledProviderIds(StreamIntegrationType.IPTV_VOD, providerId)
                )
            }.onFailure { e ->
                if (e is CancellationException) throw e
                System.err.println("[VOD] resolveEpisodeVodSources failed: ${e.message}")
                AppLogger.recordException(
                    throwable = e,
                    context = mapOf(
                        "error_area" to "StreamRepository",
                        "source_phase" to "episode_vod_resolution",
                        "season_set" to (season > 0).toString(),
                        "episode_set" to (episode > 0).toString()
                    )
                )
            }.getOrThrow()
        }
        // Filter after the timeout helper so retained partial results follow the same rules.
        applyQualityRegexFilters(sources)
    }

    suspend fun prefetchEpisodeVod(
        imdbId: String?,
        season: Int,
        episode: Int,
        title: String = "",
        tmdbId: Int? = null,
        originalTitle: String? = null
    ) = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext
        try {
            iptvRepository.prefetchEpisodeVodResolution(
                title = title,
                season = season,
                episode = episode,
                imdbId = imdbId,
                tmdbId = tmdbId,
                originalTitle = originalTitle
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            com.arflix.tv.util.AppLogger.recordException(e, mapOf("error_area" to "StreamRepository", "action" to "prefetchEpisodeVod"))
        }
    }

    suspend fun prefetchSeriesVodInfo(
        imdbId: String?,
        title: String = "",
        tmdbId: Int? = null,
        originalTitle: String? = null
    ) = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext
        try {
            iptvRepository.prefetchSeriesInfoForShow(
                title = title,
                imdbId = imdbId,
                tmdbId = tmdbId,
                originalTitle = originalTitle
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            com.arflix.tv.util.AppLogger.recordException(e, mapOf("error_area" to "StreamRepository", "action" to "prefetchSeriesVodInfo"))
        }
    }

    /**
     * Fetch subtitles for the currently selected stream (important for OpenSubtitles matching).
     * Many subtitle providers (esp. OpenSubtitles) work best when `videoHash` and `videoSize` are provided.
     */
    /**
     * @param softDeadlineMs When set, don't let slow addons hold the merged list hostage: after
     *   this long, harvest the addons that finished and stop waiting for the rest (a later call
     *   joins their requests). Used by the subtitle-preload prepare gate, where every extra second
     *   is startup delay. Null = classic behavior (wait for all, each capped by [SUBTITLE_TIMEOUT_MS]).
     * @param graceMs With [isUsable]: once an addon delivered a usable subtitle, wait at most this
     *   much longer for the others.
     * @param onPendingAddons Reports the names of addons still in flight whenever the set changes
     *   (and finally an empty list) — surfaces WHICH addon is slow on the loading screen.
     */
    suspend fun fetchSubtitlesForSelectedStream(
        mediaType: MediaType,
        imdbId: String,
        season: Int?,
        episode: Int?,
        stream: StreamSource?,
        softDeadlineMs: Long? = null,
        graceMs: Long? = null,
        isUsable: ((Subtitle) -> Boolean)? = null,
        onPendingAddons: ((List<String>) -> Unit)? = null
    ): List<Subtitle> = withContext(Dispatchers.IO) {
        // A YouTube video (trailer, review, clip) is not the title's release: the title's
        // subtitle results would be offered for the wrong video.
        if (stream?.addonId == YouTubeCollection.ADDON_ID) return@withContext emptyList()
        val allAddons = installedAddons.first()
        // Selection is by CAPABILITY, not by AddonType. The old gate accepted only SUBTITLE, or
        // CUSTOM-with-a-`subtitles`-manifest, and silently dropped everything else — which made
        // whole addons invisible depending on *how they were installed*:
        //   - the web installer stamps type=COMMUNITY on anything that isn't subtitle-only
        //     (web/lib/addons.ts), and COMMUNITY was never queried at all;
        //   - a cloud/legacy payload with no cached manifest parses back as CUSTOM + manifest=null
        //     (parseAddons defaults the type), which failed the manifest check.
        // Either way the symptom is identical and confusing: the addon is installed and enabled,
        // shows in the addon list, and yet contributes zero subtitles — while OpenSubtitles
        // (hardcoded SUBTITLE) keeps working, so it looks like "only OpenSubtitles loads".
        // Fixes issue #80.
        val speculativeAddonIds = mutableSetOf<String>()
        val subtitleAddons = allAddons.filter { addon ->
            if (!addon.isInstalled || !addon.isEnabled) return@filter false
            if (addon.type == AddonType.SUBTITLE) return@filter true
            val declared = addon.manifest?.resources.orEmpty()
            if (declared.isNotEmpty()) {
                return@filter declared.any { res -> res.name.equals("subtitles", ignoreCase = true) }
            }
            // No manifest cached — capability unknown. Ask anyway (a stream-only addon just 404s
            // or returns an empty list) rather than dropping a possibly-working subtitle provider.
            // These are marked speculative so they don't pay the cold-start retry below.
            speculativeAddonIds += addon.id
            addon.type == AddonType.CUSTOM || addon.type == AddonType.COMMUNITY
        }

        val videoHash = stream?.behaviorHints?.videoHash?.trim().takeUnless { it.isNullOrBlank() }
        val videoSize = stream?.behaviorHints?.videoSize?.takeIf { it > 0L }

        val contentId = when (mediaType) {
            MediaType.MOVIE -> imdbId
            MediaType.TV -> {
                val s = season ?: return@withContext emptyList()
                val e = episode ?: return@withContext emptyList()
                "$imdbId:$s:$e"
            }
            else -> return@withContext emptyList()
        }
        val type = when (mediaType) {
            MediaType.MOVIE -> "movie"
            MediaType.TV -> "series"
            else -> ""
        }

        // Query addons in parallel — with a generous timeout, sequential fetches would stack
        // each slow addon's latency onto the total.
        val jobs = subtitleAddons.map { addon ->
            val url = addon.url?.let { addonUrl ->
                val (baseUrl, queryParams) = getAddonBaseUrl(addonUrl)
                buildSubtitlesUrl(
                    baseUrl = baseUrl,
                    type = type,
                    id = contentId,
                    addonQueryParams = queryParams,
                    videoHash = videoHash,
                    videoSize = videoSize
                )
            }
            addon.name to subtitleLookups.lookup("${addon.id}|$url") {
                suspend fun attempt(): List<Subtitle> = runCatching {
                    withTimeout(SUBTITLE_TIMEOUT_MS) {
                        if (url == null) return@withTimeout emptyList<Subtitle>()
                        val response = streamApi.getSubtitles(url)
                        response.subtitles?.mapIndexed { index, sub ->
                            val normalizedLang = normalizeLanguageCode(sub.lang)
                            val langFallback = sub.lang?.trim()?.lowercase()?.take(2) ?: "und"
                            Subtitle(
                                id = sub.id ?: "${addon.id}_sub_hint_$index",
                                url = sub.url ?: "",
                                lang = normalizedLang.ifBlank { langFallback },
                                label = buildSubtitleLabel(normalizedLang.ifBlank { langFallback }, sub.label, addon.name, sub.id),
                                provider = addon.name
                            )
                        } ?: emptyList()
                    }
                }.onFailure {
                    Log.w("StreamRepository", "subtitles fetch failed addon=${addon.name} err=${it.message}")
                }.getOrDefault(emptyList())

                // Aggregator endpoints (AIOStreams) often hang or 502 on the first (cold) hit and
                // succeed once their upstream fan-out is warm — one retry recovers those.
                // Speculative addons (queried without a manifest, capability unknown) are expected
                // to come back empty, so they don't get to spend another 1.5s proving it.
                var subs = attempt()
                if (subs.isEmpty() && addon.id !in speculativeAddonIds) {
                    delay(1_500)
                    subs = attempt()
                }
                subs
            }
        }

        if (softDeadlineMs == null && onPendingAddons == null) {
            return@withContext jobs.map { it.second }.awaitAll().flatten()
        }

        val deadlineAt = softDeadlineMs?.let { System.currentTimeMillis() + it }
        var graceEndsAt: Long? = null
        var lastPending: List<String>? = null
        while (true) {
            val pending = jobs.filter { !it.second.isCompleted }.map { it.first }
            if (pending != lastPending) {
                lastPending = pending
                onPendingAddons?.invoke(pending)
            }
            if (pending.isEmpty()) break
            val now = System.currentTimeMillis()
            if (graceEndsAt == null && graceMs != null && isUsable != null &&
                jobs.any { (_, job) -> job.isCompleted && !job.isCancelled && job.await().any(isUsable) }
            ) {
                graceEndsAt = now + graceMs
            }
            if (now >= minOf(deadlineAt ?: Long.MAX_VALUE, graceEndsAt ?: Long.MAX_VALUE)) {
                Log.i("StreamRepository", "subtitle fetch: not waiting any longer for $pending")
                break
            }
            delay(50)
        }
        onPendingAddons?.invoke(emptyList())
        jobs.mapNotNull { (_, job) ->
            if (job.isCompleted && !job.isCancelled) job.await() else null
        }.flatten()
    }

    /**
     * Starts the subtitle requests playback is about to need, so they run while the source is
     * still being picked or opened. [fetchSubtitlesForSelectedStream] joins them.
     */
    fun warmSubtitles(mediaType: MediaType, imdbId: String?, season: Int?, episode: Int?, stream: StreamSource? = null) {
        if (imdbId.isNullOrBlank() || YouTubeCollection.videoIdFromMetaId(imdbId) != null) return
        repositoryScope.launch {
            runCatching { fetchSubtitlesForSelectedStream(mediaType, imdbId, season, episode, stream) }
        }
    }

    private fun buildSubtitlesUrl(
        baseUrl: String,
        type: String,
        id: String,
        addonQueryParams: String?,
        videoHash: String?,
        videoSize: Long?
    ): String {
        val base = baseUrl.trimEnd('/')
        val subtitleBase = if (base.endsWith("/subtitles", ignoreCase = true)) {
            base
        } else {
            "$base/subtitles"
        }
        val hints = buildList {
            if (!videoHash.isNullOrBlank()) add("videoHash=${URLEncoder.encode(videoHash, "UTF-8")}")
            if (videoSize != null && videoSize > 0L) add("videoSize=$videoSize")
        }.joinToString("&")

        val mergedQuery = listOfNotNull(
            addonQueryParams?.takeIf { it.isNotBlank() },
            hints.takeIf { it.isNotBlank() }
        ).joinToString("&")

        return if (mergedQuery.isNotBlank()) {
            "$subtitleBase/$type/$id.json?$mergedQuery"
        } else {
            "$subtitleBase/$type/$id.json"
        }
    }

    // Timeout for resolving a single stream URL (redirect chains, debrid resolvers).
    private val STREAM_RESOLUTION_TIMEOUT_MS = 8_000L
    // TorrServer answers only once it has the torrent's metadata from peers (5-20 s,
    // longer on a cold DHT), so P2P sources get a much longer budget than HTTP ones.
    private val TORRENT_RESOLUTION_TIMEOUT_MS = 75_000L

    private fun isTorrentStream(stream: StreamSource): Boolean {
        val url = stream.url?.trim().orEmpty()
        if (url.startsWith("magnet:", ignoreCase = true)) return true
        if (url.isBlank() && !stream.infoHash.isNullOrBlank()) return true
        val bare = url.removePrefix("urn:btih:").removePrefix("btih:")
        if (bare.matches(Regex("^([0-9a-fA-F]{40}|[A-Za-z2-7]{32})$"))) return true
        return (url.startsWith("http://", true) || url.startsWith("https://", true)) &&
            url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
    }
    private val STREAM_PREWARM_TTL_MS = 90_000L
    private val STREAM_PREWARM_EPHEMERAL_TTL_MS = 25_000L
    private val STREAM_PREWARM_NETWORK_TIMEOUT_MS = 700L
    // Gated hosts like HubCloud bounce through a Cloudflare Worker + anti-leech
    // landing page before exposing the real link; 1.8s was too tight to follow
    // that whole chain, so redirect resolution silently returned the raw
    // (unplayable) URL. 8s covers the multi-hop chain without stalling startup.
    private val STREAM_REDIRECT_RESOLUTION_TIMEOUT_MS = 8_000L
    // Per-request cap for the HubCloud/HubDrive resolver's blocking HTTP calls.
    // Kept small so the (up to three) sequential hops stay bounded even though the
    // enclosing withTimeout can't interrupt a blocking OkHttp execute().
    private val HUBCLOUD_HTTP_CALL_TIMEOUT_MS = 4_000L
    private val PLAYBACK_HOST_BAD_TTL_MS = 5 * 60_000L

    // Some scraper plugins (e.g. 4KHDHub, DVDPlay via HubCloud) return a final playback URL
    // without any request headers, even though the host requires a same-site Referer/Origin to
    // serve the actual video instead of an interstitial/anti-bot HTML page. ExoPlayer then fails
    // extractor sniffing ("NoDeclaredBrand") because it received HTML, not a media container.
    // These hosts are known to need a Referer pointing back at themselves; only applied when the
    // plugin didn't already supply its own headers, so this never overrides addon-provided values.
    private val GATED_HOST_DEFAULT_REFERERS = mapOf(
        "hubcloud" to "https://hubcloud.cx/",
        "hubdrive" to "https://hubdrive.dev/"
    )
    private val SIDE_EFFECT_PRONE_PREWARM_HOST_MARKERS = setOf(
        "torrentio",
        "torbox",
        "stremthru",
        "comet",
        "mediafusion",
        "jackettio",
        "annatar",
        "knightcrawler",
        "debrid",
        "real-debrid",
        "realdebrid",
        "rdb.so",
        "rdeb.io",
        "alldebrid",
        "premiumize",
        "easydebrid",
        "offcloud"
    )
    private val SIDE_EFFECT_PRONE_PREWARM_TEXT_MARKERS = setOf(
        "torrentio",
        "torbox",
        "stremthru",
        "comet",
        "mediafusion",
        "jackettio",
        "annatar",
        "knightcrawler",
        "debrid",
        "real-debrid",
        "realdebrid",
        "all-debrid",
        "alldebrid",
        "premiumize",
        "easydebrid",
        "offcloud",
        "rd+",
        "ad+",
        "pm+",
        "tb+"
    )

    private fun playbackHostKey(url: String?): String {
        val host = try {
            java.net.URI(url?.trim().orEmpty()).host?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        }.orEmpty().removePrefix("www.")
        return host
    }

    fun isPlaybackHostTemporarilyBad(stream: StreamSource): Boolean {
        val host = playbackHostKey(stream.url)
        if (host.isBlank()) return false
        val health = playbackHostHealth[host] ?: return false
        val ageMs = System.currentTimeMillis() - health.lastFailureAtMs
        if (ageMs > PLAYBACK_HOST_BAD_TTL_MS) {
            playbackHostHealth.remove(host)
            return false
        }
        return isPlaybackHostBad(
            failedSources = health.failedSources.size,
            failures = health.failures,
            successes = health.successes,
            perFileResolver = health.perFileResolver
        )
    }

    fun getPlaybackHostHealthPenalty(stream: StreamSource): Int {
        return if (isPlaybackHostTemporarilyBad(stream)) 1 else 0
    }

    fun notePlaybackHostFailure(stream: StreamSource?, reason: String = "") {
        val host = playbackHostKey(stream?.url)
        if (host.isBlank()) return
        val health = playbackHostHealth.getOrPut(host) { PlaybackHostHealth() }
        health.failures += 1
        health.lastFailureAtMs = System.currentTimeMillis()
        health.failedSources.add(playbackSourceKey(stream?.url))
        if (isPerFileResolverUrl(stream?.url)) health.perFileResolver = true
        Log.w(
            TAG,
            "Playback host failure host=$host failures=${health.failures} " +
                "sources=${health.failedSources.size} resolver=${health.perFileResolver} reason=$reason"
        )
    }

    fun notePlaybackHostSuccess(stream: StreamSource?) {
        val host = playbackHostKey(stream?.url)
        if (host.isBlank()) return
        val health = playbackHostHealth.getOrPut(host) { PlaybackHostHealth() }
        health.successes += 1
        if (health.successes >= health.failures) {
            playbackHostHealth.remove(host)
        }
    }

    private fun resolvedStreamCacheKey(stream: StreamSource): String = resolvedPlaybackRequestCacheKey(stream)

    private fun isLikelyEphemeralPlaybackUrl(url: String, stream: StreamSource): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("token=") ||
            lower.contains("expires=") ||
            lower.contains("signature=") ||
            lower.contains("sig=") ||
            lower.contains("exp=") ||
            lower.contains("auth=") ||
            stream.behaviorHints?.notWebReady == true ||
            !stream.behaviorHints?.proxyHeaders?.request.isNullOrEmpty()
    }

    private fun resolvedStreamCacheTtlMs(stream: StreamSource): Long {
        val url = stream.url?.trim().orEmpty()
        return if (isLikelyEphemeralPlaybackUrl(url, stream)) {
            STREAM_PREWARM_EPHEMERAL_TTL_MS
        } else {
            STREAM_PREWARM_TTL_MS
        }
    }

    private fun cachedResolvedStream(stream: StreamSource): StreamSource? {
        val cached = resolvedStreamCache[resolvedStreamCacheKey(stream)] ?: return null
        val ageMs = System.currentTimeMillis() - cached.createdAtMs
        return if (ageMs <= resolvedStreamCacheTtlMs(cached.stream)) {
            cached.stream
        } else {
            resolvedStreamCache.remove(resolvedStreamCacheKey(stream))
            null
        }
    }

    private fun shouldAvoidPlaybackProbe(url: String, stream: StreamSource): Boolean {
        if (stream.addonId == UsenetRepository.ADDON_ID) return true
        if (isLikelyEphemeralPlaybackUrl(url, stream)) return true
        val host = try {
            java.net.URI(url).host?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        }.orEmpty()
        if (host.isBlank()) return true
        return false
    }

    private fun shouldResolveRedirectBeforePlayback(url: String, stream: StreamSource): Boolean {
        val host = try {
            java.net.URI(url).host?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        }.orEmpty()
        if (host.isBlank()) return false
        if (!stream.behaviorHints?.proxyHeaders?.request.isNullOrEmpty()) return false
        if (url.contains(".m3u8", ignoreCase = true) || url.contains(".mpd", ignoreCase = true)) return false

        return host.contains("torrentio", ignoreCase = true) ||
            host.contains("strem", ignoreCase = true) ||
            host.contains("comet", ignoreCase = true) ||
            host.contains("mediafusion", ignoreCase = true) ||
            host.contains("stremthru", ignoreCase = true) ||
            host.contains("jackettio", ignoreCase = true) ||
            gatedHubHostLabel(host) != null
    }

    // HubCloud-style "10Gbps" links redirect through a Cloudflare Worker and land on
    // an anti-leech HTML page (e.g. gamerxyt.com/dl.php?link=<real-video-url>) whose
    // own URL already carries the real direct link as a query parameter. A browser
    // would follow this via client-side JS; ExoPlayer/OkHttp won't, so it just gets
    // the landing page's HTML and fails extractor sniffing. Unwrap it here instead.
    private fun unwrapEmbeddedLinkParam(url: String): String {
        val parsed = try {
            java.net.URI(url)
        } catch (_: Exception) {
            null
        } ?: return url
        val query = parsed.rawQuery ?: return url
        val embedded = query.split('&')
            .asSequence()
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx < 0) return@mapNotNull null
                val key = pair.substring(0, idx)
                if (!key.equals("link", ignoreCase = true) && !key.equals("url", ignoreCase = true)) return@mapNotNull null
                try {
                    URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                } catch (_: Exception) {
                    null
                }
            }
            .firstOrNull { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        return embedded ?: url
    }

    private suspend fun resolveRedirectedPlaybackUrl(
        url: String,
        headers: Map<String, String>
    ): String = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(STREAM_REDIRECT_RESOLUTION_TIMEOUT_MS) {
                val requestHeaders = headers.toMutableMap()
                if (requestHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    requestHeaders["User-Agent"] = OkHttpProvider.userAgent
                }
                if (requestHeaders.keys.none { it.equals("Accept", ignoreCase = true) }) {
                    requestHeaders["Accept"] = "*/*"
                }
                if (requestHeaders.keys.none { it.equals("Range", ignoreCase = true) }) {
                    requestHeaders["Range"] = "bytes=0-1"
                }

                val request = Request.Builder()
                    .url(url)
                    .get()
                    .apply { requestHeaders.forEach { (key, value) -> addHeader(key, value) } }
                    .build()

                val call = OkHttpProvider.playbackClient.newCall(request)
                // withTimeout can't interrupt a blocking execute(); a per-call
                // timeout is what actually caps a stalled redirect host.
                call.timeout().timeout(STREAM_REDIRECT_RESOLUTION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                call.execute().use { response ->
                    response.request.url.toString().takeIf { finalUrl ->
                        finalUrl.isNotBlank() && !finalUrl.equals(url, ignoreCase = true)
                    } ?: url
                }
            }
        }.getOrElse { error ->
            notePlaybackHostFailure(StreamSource("", "", "", "", "", url = url), error::class.java.simpleName)
            url
        }
    }

    // --- HubCloud / HubDrive playback resolver ---------------------------------
    //
    // Many scraper plugins hand back a HubCloud/HubDrive *page* URL (e.g.
    // https://hubcloud.cx/drive/<id>) rather than a direct media file — some even
    // return the page's "Login" nav link by mistake. That page is HTML: ExoPlayer
    // can't play it and fails extractor sniffing ("NoDeclaredBrand"). A browser
    // would run the page's JS to reach the real file; we replicate that chain here
    // so *any* plugin that emits a HubCloud/HubDrive link plays, regardless of how
    // completely the plugin itself resolved it.
    //
    // Chain: drive page  ->  `var url = '<gamerxyt links page>'`  ->  the links page
    // exposes direct download anchors (Cloudflare R2 signed URL, FSL, PixelServer).
    // Returns a direct media URL, or null when the page can't be resolved (e.g. a
    // login/nav page) so the caller skips the source and fails over to the next.
    private fun httpGetStringOrNull(url: String, referer: String?): String? {
        return runCatching {
            val builder = Request.Builder().url(url).get()
                .header("User-Agent", OkHttpProvider.userAgent)
                .header("Accept", "*/*")
            if (!referer.isNullOrBlank()) {
                builder.header("Referer", referer)
                deriveOriginFromReferer(referer)?.let { builder.header("Origin", it) }
            }
            val call = OkHttpProvider.client.newCall(builder.build())
            // A blocking execute() inside withTimeout can't be cancelled by the
            // coroutine, and the resolver chains up to three of them. A per-call
            // timeout is the only thing that actually caps a slow HubCloud host.
            call.timeout().timeout(HUBCLOUD_HTTP_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun htmlUnescape(value: String): String =
        value.replace("&amp;", "&").replace("&#38;", "&").replace("&quot;", "\"").replace("&#39;", "'")

    private suspend fun resolveHubCloudChain(pageUrl: String): String? = withContext(Dispatchers.IO) {
        try {
            withTimeout(STREAM_REDIRECT_RESOLUTION_TIMEOUT_MS) {
                var driveUrl = pageUrl
                val host = try { java.net.URI(pageUrl).host?.lowercase(Locale.US) } catch (_: Exception) { null }.orEmpty()

                // HubDrive pages wrap a HubCloud link — hop to it first.
                if (host.contains("hubdrive")) {
                    val driveHtml = httpGetStringOrNull(pageUrl, pageUrl) ?: return@withTimeout null
                    val innerHub = StreamRepoRegexes.hubHrefRegex.findAll(driveHtml)
                        .map { htmlUnescape(it.groupValues[1]) }
                        .firstOrNull { it.contains("hubcloud", true) && it.contains("/drive/", true) }
                        ?: return@withTimeout null
                    driveUrl = innerHub
                }

                val driveHtml = httpGetStringOrNull(driveUrl, driveUrl) ?: return@withTimeout null
                // The real links live on the gamerxyt page referenced by `var url`.
                val linksPageUrl = StreamRepoRegexes.hubVarUrlRegex.find(driveHtml)?.groupValues?.get(1)
                    ?: return@withTimeout null

                val linksHtml = httpGetStringOrNull(htmlUnescape(linksPageUrl), driveUrl) ?: return@withTimeout null
                val hrefs = StreamRepoRegexes.hubHrefRegex.findAll(linksHtml)
                    .map { htmlUnescape(it.groupValues[1]) }
                    .filter { it.startsWith("http", true) }
                    // Drop nav/util links (Login points back at /drive/, plus VPN/TG/etc).
                    .filterNot { it.contains("/drive/", true) || it.contains("favicon", true) }
                    .toList()
                pickHubCloudDirectLink(hrefs)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    private fun hostContainsAny(host: String, markers: Set<String>): Boolean {
        val normalized = host.lowercase(Locale.US).removePrefix("www.")
        return markers.any { marker -> normalized.contains(marker) }
    }

    private fun textContainsAny(text: String, markers: Set<String>): Boolean {
        val normalized = text.lowercase(Locale.US)
        return markers.any { marker -> normalized.contains(marker) }
    }

    private fun isSideEffectPronePrewarmSource(url: String, stream: StreamSource): Boolean {
        if (!stream.infoHash.isNullOrBlank()) return true
        if (stream.behaviorHints?.notWebReady == true) return true
        if (!stream.behaviorHints?.proxyHeaders?.request.isNullOrEmpty()) return true
        if (isLikelyEphemeralPlaybackUrl(url, stream)) return true
        if (shouldResolveRedirectBeforePlayback(url, stream)) return true

        val host = try { java.net.URI(url).host?.lowercase(Locale.US) } catch (_: Exception) { null }.orEmpty()
        if (host.isBlank()) return true
        if (hostContainsAny(host, SIDE_EFFECT_PRONE_PREWARM_HOST_MARKERS)) return true

        val descriptor = buildString {
            append(stream.addonId).append(' ')
            append(stream.addonName).append(' ')
            append(stream.source).append(' ')
            append(url)
        }
        return textContainsAny(descriptor, SIDE_EFFECT_PRONE_PREWARM_TEXT_MARKERS)
    }

    /** The one warm-up gate: an IPTV VOD row also needs the user's explicit No limit, because any request can spend the account's allowance. */
    suspend fun canPrewarmWithoutSideEffects(stream: StreamSource): Boolean {
        val rawUrl = stream.url?.trim().orEmpty()
        if (rawUrl.isBlank()) return false
        // Opening a Usenet stream downloads its NZB and checks articles at the provider: only
        // for the release the user actually plays, never for every row in a source list.
        if (stream.addonId == UsenetRepository.ADDON_ID) return false
        if (rawUrl.startsWith("magnet:", ignoreCase = true)) return false
        if (!rawUrl.startsWith("http://", ignoreCase = true) && !rawUrl.startsWith("https://", ignoreCase = true)) {
            return false
        }
        if (isSideEffectPronePrewarmSource(rawUrl, stream)) return false
        if (!IptvVodSourceIds.isIptvVodAddonId(stream.addonId)) return true
        return try {
            iptvRepository.isExplicitlyUnlimited(stream)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            false
        }
    }

    internal suspend fun iptvStreamPolicyFor(stream: StreamSource): IptvStreamPolicy? =
        iptvRepository.streamPolicyFor(stream)

    internal suspend fun iptvAccountUsage(account: com.arflix.tv.network.IptvProviderAccount): com.arflix.tv.network.IptvAccountUsage? =
        iptvRepository.fetchAccountUsage(account)

    /** Never waits: playback must not depend on the answer. */
    internal fun bootstrapIptvAllowance(stream: StreamSource) {
        stream.iptvSourceId?.let { iptvRepository.bootstrapAccountAllowance(it) }
    }

    private suspend fun warmHttpConnection(stream: StreamSource) {
        val rawUrl = stream.url?.trim().orEmpty()
        if (!rawUrl.startsWith("http://", true) && !rawUrl.startsWith("https://", true)) return
        if (shouldAvoidPlaybackProbe(rawUrl, stream)) return

        val headers = mergeRequestHeaders(
            base = stream.behaviorHints?.proxyHeaders?.request.orEmpty(),
            extra = emptyMap()
        ).toMutableMap()
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            headers["User-Agent"] = OkHttpProvider.userAgent
        }
        if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
            headers["Accept"] = "*/*"
        }
        if (headers.keys.none { it.equals("Range", ignoreCase = true) }) {
            headers["Range"] = "bytes=0-1"
        }
        val referer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
        if (!referer.isNullOrBlank() && headers.keys.none { it.equals("Origin", ignoreCase = true) }) {
            deriveOriginFromReferer(referer)?.let { origin -> headers["Origin"] = origin }
        }

        runCatching {
            withTimeout(STREAM_PREWARM_NETWORK_TIMEOUT_MS) {
                val request = Request.Builder()
                    .url(rawUrl)
                    .get()
                    .apply { headers.forEach { (key, value) -> addHeader(key, value) } }
                    .build()
                OkHttpProvider.playbackClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful || response.code == 206 || response.code == 416) {
                        notePlaybackHostSuccess(stream)
                    } else {
                        notePlaybackHostFailure(stream, "prewarm_http_${response.code}")
                    }
                }
            }
        }.onFailure { error ->
            notePlaybackHostFailure(stream, error::class.java.simpleName)
        }
    }

    suspend fun saveLastGoodPlaybackPreference(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        stream: StreamSource
    ) = withContext(Dispatchers.IO) {
        val addonId = stream.addonId.trim()
        val source = stream.source.trim()
        val bingeGroup = stream.behaviorHints?.bingeGroup?.trim()?.takeIf { it.isNotBlank() }
        if (addonId.isBlank() && source.isBlank() && bingeGroup.isNullOrBlank()) return@withContext
        val preference = LastGoodPlaybackPreference(
            addonId = addonId,
            source = source,
            bingeGroup = bingeGroup
        )
        context.streamDataStore.edit { prefs ->
            prefs[lastGoodPlaybackKey(mediaType, tmdbId, season, episode)] = gson.toJson(preference)
        }
    }

    suspend fun getLastGoodPlaybackPreference(
        mediaType: MediaType,
        tmdbId: Int,
        season: Int?,
        episode: Int?
    ): LastGoodPlaybackPreference? = withContext(Dispatchers.IO) {
        val prefs = context.streamDataStore.data.first()
        val raw = prefs[lastGoodPlaybackKey(mediaType, tmdbId, season, episode)].orEmpty()
        if (raw.isBlank()) return@withContext null
        runCatching {
            gson.fromJson(raw, LastGoodPlaybackPreference::class.java)
        }.getOrNull()?.takeIf { preference ->
            preference.addonId.isNotBlank() || preference.source.isNotBlank() || !preference.bingeGroup.isNullOrBlank()
        }
    }

    /**
     * Resolve a single stream for playback - with timeout to prevent hanging forever
     */
    /** Drops the cached playback resolution of [stream] (its link failed). */
    fun forgetResolvedStream(stream: StreamSource) {
        resolvedStreamCache.remove(resolvedStreamCacheKey(stream))
    }

    suspend fun resolveStreamForPlayback(stream: StreamSource): StreamSource? = withContext(Dispatchers.IO) {
        cachedResolvedStream(stream)?.let { return@withContext it }
        if (YouTubeCollection.isStreamMarker(stream.url)) {
            return@withContext resolveYouTubeStream(stream)?.also { resolved ->
                resolvedStreamCache[resolvedStreamCacheKey(stream)] = CachedResolvedStream(resolved, System.currentTimeMillis())
            }
        }
        try {
            withTimeout(if (isTorrentStream(stream)) TORRENT_RESOLUTION_TIMEOUT_MS else STREAM_RESOLUTION_TIMEOUT_MS) {
                resolveStreamInternal(stream)?.also { resolved ->
                    resolvedStreamCache[resolvedStreamCacheKey(stream)] = CachedResolvedStream(
                        stream = resolved,
                        createdAtMs = System.currentTimeMillis()
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            AppLogger.breadcrumb(
                tag = "Sources",
                message = "playback_resolve_timeout kind=${sourceKind(stream)} addon=${stream.addonId.ifBlank { "unknown" }} quality=${stream.quality.ifBlank { "unknown" }}",
                severity = "warning"
            )
            null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            AppLogger.breadcrumb(
                tag = "Sources",
                message = "playback_resolve_exception kind=${sourceKind(stream)} addon=${stream.addonId.ifBlank { "unknown" }} error=${e::class.java.simpleName}",
                severity = "warning"
            )
            null
        }
    }

    /**
     * Exchanges a YouTube collection source for playable tracks, retaining separate audio
     * when the extractor selects it. Has its own budget: YouTube extraction
     * routinely takes longer than [STREAM_RESOLUTION_TIMEOUT_MS].
     */
    private suspend fun resolveYouTubeStream(stream: StreamSource): StreamSource? {
        val videoId = YouTubeCollection.videoIdFromStreamMarker(stream.url.orEmpty()) ?: return null
        val source = youTubeExtractor.extractPlaybackSource(YouTubeCollection.watchUrl(videoId)) ?: return null
        return YouTubeCollection.resolve(stream, source)
    }

    suspend fun prewarmStreamForPlayback(
        stream: StreamSource,
        allowNetworkWarmup: Boolean = true
    ): StreamSource? = withContext(Dispatchers.IO) {
        if (!canPrewarmWithoutSideEffects(stream)) return@withContext null
        val resolved = resolveStreamForPlayback(stream) ?: return@withContext null
        if (allowNetworkWarmup && canPrewarmWithoutSideEffects(resolved)) {
            warmHttpConnection(resolved)
        }
        resolved
    }

    suspend fun prewarmStreamsForPlayback(
        streams: List<StreamSource>,
        limit: Int = 3,
        allowNetworkWarmup: Boolean = true
    ) = withContext(Dispatchers.IO) {
        // Stops at the limit: the gate can read stored settings, so rows past it must not pay for that.
        val wanted = limit.coerceAtLeast(0)
        val warmable = ArrayList<StreamSource>(wanted)
        for (stream in streams) {
            if (warmable.size >= wanted) break
            if (!stream.url.isNullOrBlank() && canPrewarmWithoutSideEffects(stream)) warmable.add(stream)
        }
        warmable
            .map { stream ->
                async {
                    runCatching {
                        prewarmStreamForPlayback(stream, allowNetworkWarmup)
                    }
                }
            }
            .awaitAll()
    }

    /**
     * Internal stream resolution without timeout wrapper
     */
    private suspend fun resolveStreamInternal(stream: StreamSource): StreamSource? {
        val url = stream.url?.trim().orEmpty()

        // P2P: Stremio torrent addons return an infoHash (and no url) or a magnet link.
        // Hand them to TorrServer (Settings > Addons, or 127.0.0.1:8090 on the device).
        val isMagnet = url.startsWith("magnet:", ignoreCase = true)
        // A bare btih hash (40 hex or 32 base32 chars) given as the "url".
        val bareHash = url.removePrefix("urn:btih:").removePrefix("btih:")
            .takeIf { it.matches(Regex("^([0-9a-fA-F]{40}|[A-Za-z2-7]{32})$")) }
        // A direct .torrent file link: TorrServer fetches and plays it.
        val isTorrentFile = (url.startsWith("http://", true) || url.startsWith("https://", true)) &&
            url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
        if (isMagnet || isTorrentFile || bareHash != null || (url.isBlank() && !stream.infoHash.isNullOrBlank())) {
            val link = when {
                isMagnet || isTorrentFile -> url
                bareHash != null -> "magnet:?xt=urn:btih:${bareHash.lowercase()}"
                else -> buildMagnetForStream(stream) ?: return null
            }
            return resolveTorrentViaTorrServer(stream, link)
        }
        if (url.isBlank()) return null

        // Stalker VOD sources carry a `stalker_vod://` placeholder instead of a
        // URL: the portal only issues a playable link on demand, so it is
        // exchanged here - once per source, at playback time - rather than while
        // the source list is built. A null result marks the source unresolvable
        // and the caller fails over to the next one.
        if (StalkerVodLink.isMarker(url)) {
            val direct = iptvRepository.resolveStalkerVodStreamUrl(url)?.trim().orEmpty()
            val playable = direct.startsWith("http://", ignoreCase = true) ||
                direct.startsWith("https://", ignoreCase = true)
            if (!playable) return null
            return stream.copy(
                url = direct,
                iptvSourceId = stream.iptvSourceId ?: StalkerVodLink.parseMarker(url)?.portalId
            )
        }

        val normalizedUrl = when {
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> url
            url.startsWith("//") -> "https:$url"
            // Some providers return bare host URLs without scheme.
            url.contains("://").not() && url.contains('.') -> "https://$url"
            else -> url
        }

        if (normalizedUrl.startsWith("http://", ignoreCase = true) ||
            normalizedUrl.startsWith("https://", ignoreCase = true)
        ) {
            val (resolvedUrl, urlHeaders) = splitUrlAndHeaders(normalizedUrl)
            val explicitHeaders = mergeRequestHeaders(
                base = stream.behaviorHints?.proxyHeaders?.request.orEmpty(),
                extra = urlHeaders
            )
            // HubCloud/HubDrive page URLs aren't playable as-is: resolve the JS chain
            // to a direct media file. A null result (login/nav page, expired link)
            // marks the source unresolvable so the caller fails over to the next one.
            if (isHubCloudPageUrl(resolvedUrl)) {
                val direct = resolveHubCloudChain(resolvedUrl)
                if (direct.isNullOrBlank()) {
                    Log.w("HubFix", "hubcloud unresolved url=${redactUrlForLog(resolvedUrl)} -> skip source")
                    return null
                }
                Log.w("HubFix", "hubcloud resolved url=${redactUrlForLog(resolvedUrl)} -> ${redactUrlForLog(direct)}")
                val directHeaders = mergeRequestHeaders(
                    base = explicitHeaders,
                    extra = if (explicitHeaders.keys.none { it.equals("Referer", ignoreCase = true) }) {
                        defaultHeadersForGatedHost(direct)
                    } else {
                        emptyMap()
                    }
                )
                val directBehaviorHints = if (directHeaders.isNotEmpty()) {
                    (stream.behaviorHints ?: ModelStreamBehaviorHints(notWebReady = false))
                        .copy(proxyHeaders = ModelProxyHeaders(request = directHeaders))
                } else {
                    stream.behaviorHints
                }
                return stream.copy(url = direct, behaviorHints = directBehaviorHints)
            }
            // Only fall back to a known-gated-host Referer/Origin when the addon/plugin didn't
            // already provide its own Referer — never override an explicit value.
            val mergedHeaders = if (explicitHeaders.keys.none { it.equals("Referer", ignoreCase = true) }) {
                mergeRequestHeaders(base = explicitHeaders, extra = defaultHeadersForGatedHost(resolvedUrl))
            } else {
                explicitHeaders
            }
            val mergedBehaviorHints = when {
                mergedHeaders.isNotEmpty() -> {
                    val current = stream.behaviorHints
                    if (current != null) {
                        current.copy(
                            proxyHeaders = ModelProxyHeaders(
                                request = mergedHeaders,
                                response = current.proxyHeaders?.response
                            )
                        )
                    } else {
                        ModelStreamBehaviorHints(
                            notWebReady = false,
                            proxyHeaders = ModelProxyHeaders(request = mergedHeaders)
                        )
                    }
                }
                else -> stream.behaviorHints
            }
            val willResolveRedirect = shouldResolveRedirectBeforePlayback(resolvedUrl, stream)
            Log.w("HubFix", "resolveStreamInternal url=${redactUrlForLog(resolvedUrl)} willRedirect=$willResolveRedirect gatedHeaders=${defaultHeadersForGatedHost(resolvedUrl)}")
            val redirectResolvedUrl = if (willResolveRedirect) {
                resolveRedirectedPlaybackUrl(resolvedUrl, mergedHeaders)
            } else {
                resolvedUrl
            }
            // Only unwrap ?link=/?url= for the known anti-leech landing hosts that embed
            // the real file there. Doing it for every stream can strip legitimate proxy
            // URLs and break addon auth, so gate it by host.
            val playbackUrl = if (isEmbeddedLinkLandingHost(redirectResolvedUrl)) {
                unwrapEmbeddedLinkParam(redirectResolvedUrl)
            } else {
                redirectResolvedUrl
            }
            Log.w("HubFix", "resolveStreamInternal redirectResolved=${redactUrlForLog(redirectResolvedUrl)} finalPlaybackUrl=${redactUrlForLog(playbackUrl)}")
            return stream.copy(
                url = playbackUrl,
                behaviorHints = mergedBehaviorHints
            )
        } else {
            return null
        }
    }

    suspend fun isHttpStreamReachable(stream: StreamSource, timeoutMs: Long = 2_500L): Boolean =
        withContext(Dispatchers.IO) {
            val resolved = resolveStreamInternal(stream) ?: return@withContext false
            val rawUrl = resolved.url?.trim().orEmpty()
            if (rawUrl.isBlank()) return@withContext false
            if (!(rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true))) {
                return@withContext true
            }

            val headers = mergeRequestHeaders(
                base = resolved.behaviorHints?.proxyHeaders?.request.orEmpty(),
                extra = emptyMap()
            ).toMutableMap()

            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                headers["User-Agent"] = OkHttpProvider.userAgent
            }
            if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
                headers["Accept"] = "*/*"
            }
            if (headers.keys.none { it.equals("Range", ignoreCase = true) }) {
                headers["Range"] = "bytes=0-1"
            }
            val referer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
            if (!referer.isNullOrBlank() && headers.keys.none { it.equals("Origin", ignoreCase = true) }) {
                deriveOriginFromReferer(referer)?.let { origin ->
                    headers["Origin"] = origin
                }
            }

            val request = Request.Builder()
                .url(rawUrl)
                .get()
                .apply {
                    headers.forEach { (key, value) ->
                        addHeader(key, value)
                    }
                }
                .build()

            return@withContext try {
                withTimeout(timeoutMs.coerceIn(500L, 15_000L)) {
                    OkHttpProvider.playbackClient.newCall(request).execute().use { response ->
                        val code = response.code
                        if (code == 416) {
                            notePlaybackHostSuccess(resolved)
                            return@use true
                        }
                        if (!response.isSuccessful) {
                            notePlaybackHostFailure(resolved, "reachable_http_$code")
                            return@use false
                        }

                        val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                        // HTTP addon sources should not resolve to plain HTML pages.
                        if (contentType.contains("text/html")) {
                            notePlaybackHostFailure(resolved, "reachable_html")
                            return@use false
                        }
                        notePlaybackHostSuccess(resolved)
                        true
                    }
                }
            } catch (error: Exception) {
                notePlaybackHostFailure(resolved, error::class.java.simpleName)
                false
            }
        }

    private fun splitUrlAndHeaders(rawUrl: String): Pair<String, Map<String, String>> {
        val idx = rawUrl.indexOf('|')
        if (idx <= 0) return rawUrl to emptyMap()

        val baseUrl = rawUrl.substring(0, idx).trim()
        val rawHeaders = rawUrl.substring(idx + 1).trim()
        if (baseUrl.isBlank() || rawHeaders.isBlank()) return baseUrl.ifBlank { rawUrl } to emptyMap()

        val parsed = mutableMapOf<String, String>()
        rawHeaders.split('&')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { entry ->
                val separator = entry.indexOf('=')
                if (separator <= 0) return@forEach
                val key = decodeHeaderPart(entry.substring(0, separator)).trim()
                val value = decodeHeaderPart(entry.substring(separator + 1)).trim()
                if (key.isBlank() || value.isBlank()) return@forEach
                if (key.any { it == '\r' || it == '\n' } || value.any { it == '\r' || it == '\n' }) return@forEach
                parsed[key] = value
            }
        return baseUrl to parsed
    }

    // See GATED_HOST_DEFAULT_REFERERS above for why this exists.
    private fun defaultHeadersForGatedHost(url: String): Map<String, String> {
        val host = try { java.net.URI(url).host?.lowercase(Locale.US) } catch (_: Exception) { null }.orEmpty()
        if (host.isBlank()) return emptyMap()
        val label = gatedHubHostLabel(host) ?: return emptyMap()
        val referer = GATED_HOST_DEFAULT_REFERERS[label] ?: return emptyMap()
        val origin = deriveOriginFromReferer(referer) ?: referer.trimEnd('/')
        return mapOf("Referer" to referer, "Origin" to origin)
    }

    private fun deriveOriginFromReferer(referer: String): String? {
        return try {
            val parsed = java.net.URI(referer.trim())
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
            val host = parsed.host ?: return null
            val port = parsed.port
            val defaultPort = when (scheme) {
                "http" -> 80
                "https" -> 443
                else -> -1
            }
            if (port > 0 && port != defaultPort) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun mergeRequestHeaders(base: Map<String, String>, extra: Map<String, String>): Map<String, String> {
        val normalizedBase = sanitizeRequestHeaders(base)
        val normalizedExtra = sanitizeRequestHeaders(extra)
        if (normalizedBase.isEmpty()) return normalizedExtra
        if (normalizedExtra.isEmpty()) return normalizedBase
        return LinkedHashMap<String, String>(normalizedBase.size + normalizedExtra.size).apply {
            putAll(normalizedBase)
            putAll(normalizedExtra)
        }
    }

    private fun sanitizeRequestHeaders(headers: Map<String, String>?): Map<String, String> {
        if (headers.isNullOrEmpty()) return emptyMap()
        val sanitized = LinkedHashMap<String, String>(headers.size)
        headers.forEach { (rawKey, rawValue) ->
            val key = rawKey.trim()
            val value = rawValue.trim()
            if (key.isBlank() || value.isBlank()) return@forEach
            if (!isSafeHttpHeaderName(key) || !isSafeHttpHeaderValue(value)) return@forEach
            sanitized[key] = value
        }
        return sanitized
    }

    private fun isSafeHttpHeaderName(value: String): Boolean {
        return value.all { ch ->
            ch.code in 33..126 &&
                ch !in setOf('(', ')', '<', '>', '@', ',', ';', ':', '\\', '"', '/', '[', ']', '?', '=', '{', '}')
        }
    }

    private fun isSafeHttpHeaderValue(value: String): Boolean {
        return value.all { ch -> ch == '\t' || ch.code in 32..126 }
    }

    private fun decodeHeaderPart(value: String): String {
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    private fun buildMagnetForStream(stream: StreamSource): String? {
        val infoHash = stream.infoHash?.trim().orEmpty()
        if (infoHash.isBlank()) return null

        // Stremio addons usually provide raw 40-char hex infoHash.
        val cleanHash = infoHash.lowercase().removePrefix("urn:btih:").removePrefix("btih:")
        if (cleanHash.isBlank()) return null

        val dn = (stream.behaviorHints?.filename?.trim().takeUnless { it.isNullOrBlank() }
            ?: stream.source.trim().takeUnless { it.isNullOrBlank() }
            ?: "video")

        val trackers = stream.sources
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.removePrefix("tracker:").trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("udp://", true) }
            .distinct()

        val sb = StringBuilder()
        sb.append("magnet:?xt=urn:btih:").append(cleanHash)
        sb.append("&dn=").append(URLEncoder.encode(dn, "UTF-8"))
        trackers.forEach { tr ->
            sb.append("&tr=").append(URLEncoder.encode(tr, "UTF-8"))
        }
        return sb.toString()
    }

    private fun normalizeTorrServerBaseUrl(raw: String): String {
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isBlank()) return ""
        return when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.startsWith("//") -> "http:$trimmed"
            else -> "http://$trimmed"
        }
    }

    /**
     * Live swarm stats for a torrent TorrServer is playing or still fetching: connected peers,
     * connected seeders and download speed. Reads the TorrServer named by [playUrl] (its "link="
     * stream URL); before that URL exists, [infoHash] is looked up on the configured TorrServer (or 127.0.0.1:8090).
     * Null when it isn't a torrent or no TorrServer answers.
     */
    suspend fun torrServerPeerStats(playUrl: String?, infoHash: String? = null): TorrentSwarmStats? = withContext(Dispatchers.IO) {
        if (!com.arflix.tv.p2p.P2pSettings.isEnabled) return@withContext null
        val uri = playUrl?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() }
        val link = uri?.let { runCatching { it.getQueryParameter("link") }.getOrNull() }?.trim().orEmpty()
        val (base, hash) = if (uri != null && link.isNotBlank()) {
            val h = Regex("(?i)btih:([a-z0-9]{32,40})").find(link)?.groupValues?.get(1)
                ?: link.takeIf { it.matches(Regex("(?i)[a-f0-9]{40}")) }
                ?: return@withContext null
            "${uri.scheme}://${uri.encodedAuthority}" to h
        } else {
            val h = infoHash?.trim()?.takeIf { it.matches(Regex("(?i)[a-f0-9]{40}")) } ?: return@withContext null
            val configured = normalizeTorrServerBaseUrl(context.streamDataStore.data.first()[torrServerBaseUrlKey()].orEmpty())
            configured.ifBlank { "http://127.0.0.1:8090" } to h
        }
        val client = okHttpClient.newBuilder()
            .callTimeout(4, TimeUnit.SECONDS)
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .build()
        val body = """{"action":"get","hash":"${hash.lowercase()}"}"""
            .toRequestBody("application/json".toMediaType())
        runCatching {
            client.newCall(Request.Builder().url("$base/torrents").post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = org.json.JSONObject(resp.body?.string().orEmpty())
                if (!json.has("active_peers") && !json.has("connected_seeders")) return@use null
                TorrentSwarmStats(
                    peers = json.optInt("active_peers", 0),
                    seeds = json.optInt("connected_seeders", 0),
                    downloadBytesPerSec = json.optDouble("download_speed", 0.0).takeUnless { it.isNaN() } ?: 0.0
                )
            }
        }.getOrNull()
    }

    /** True when a TorrServer answers on the configured URL or 127.0.0.1:8090. */
    suspend fun isTorrServerReachable(): Boolean = withContext(Dispatchers.IO) {
        if (!com.arflix.tv.p2p.P2pSettings.isEnabled) return@withContext false
        val configured = normalizeTorrServerBaseUrl(context.streamDataStore.data.first()[torrServerBaseUrlKey()].orEmpty())
        val bases = buildList {
            if (configured.isNotBlank()) add(configured)
            add("http://127.0.0.1:8090")
        }.distinct()
        val client = okHttpClient.newBuilder()
            .callTimeout(3, TimeUnit.SECONDS)
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .build()
        bases.any { base ->
            runCatching {
                client.newCall(Request.Builder().url("$base/echo").get().build()).execute().use { it.code in 200..499 }
            }.getOrDefault(false)
        }
    }

    private suspend fun resolveTorrentViaTorrServer(stream: StreamSource, magnet: String): StreamSource? {
        // P2P off means no TorrServer call at all.
        if (!com.arflix.tv.p2p.P2pSettings.isEnabled) return null
        // The configured TorrServer first, then a TorrServe app on the device.
        val configured = normalizeTorrServerBaseUrl(context.streamDataStore.data.first()[torrServerBaseUrlKey()].orEmpty())
        val candidates = buildList {
            if (configured.isNotBlank()) add(configured)
            // Common defaults on Android TV boxes / Fire TV.
            add("http://127.0.0.1:8090")
            add("http://localhost:8090")
        }.distinct()

        val encodedMagnet = URLEncoder.encode(magnet, "UTF-8")

        // Try multiple endpoints because TorrServer versions differ.
        val endpointPaths = listOf(
            "/stream?m3u&link=$encodedMagnet",
            "/torrent/play?m3u=true&link=$encodedMagnet"
        )

        val client = okHttpClient.newBuilder()
            // TorrServer answers /stream?m3u only after it has the torrent's metadata
            // from peers, which routinely takes 5-20 s for a fresh magnet.
            .callTimeout(60, TimeUnit.SECONDS)
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        for (base in candidates) {
            for (path in endpointPaths) {
                val url = base + path
                val isM3uEndpoint = path.contains("m3u", ignoreCase = true)

                if (isM3uEndpoint) {
                    val request = Request.Builder().url(url).get().build()
                    val response = runCatching { client.newCall(request).execute() }.getOrNull() ?: continue
                    response.use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        if (body.isBlank()) return@use
                        val resolvedUrl = pickBestM3uUrl(base, body, stream.fileIdx) ?: return@use
                        return stream.copy(url = resolvedUrl)
                    }
                } else {
                    // Direct stream endpoint: don't read the body (it can be the entire video).
                    val request = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=0-1")
                        .get()
                        .build()
                    val response = runCatching { client.newCall(request).execute() }.getOrNull() ?: continue
                    response.use { resp ->
                        if (resp.isSuccessful) {
                            return stream.copy(url = url)
                        }
                    }
                }
            }
        }

        return null
    }

    private fun pickBestM3uUrl(base: String, m3u: String, fileIdx: Int?): String? {
        // TorrServer's m3u is "#EXTINF:0,<file name>" then that file's URL, one pair per file,
        // in torrent order. Adult/TPB torrents often lead with a .jpg, .txt or sample, so the
        // first entry is not safe to play: pick a real video file.
        data class Entry(val url: String, val name: String, val index: Int?)
        val entries = mutableListOf<Entry>()
        var pendingName = ""
        for (raw in m3u.lineSequence()) {
            val line = raw.trim()
            if (line.isBlank()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF", true)) pendingName = line.substringAfter(',', "").trim()
                continue
            }
            val url = when {
                line.startsWith("http://", true) || line.startsWith("https://", true) -> line
                line.startsWith("/") -> base + line
                else -> "$base/$line"
            }
            val index = Regex("[?&](?:index|file)=(\\d+)").find(url)?.groupValues?.get(1)?.toIntOrNull()
            val name = pendingName.ifBlank {
                runCatching { java.net.URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8") }
                    .getOrDefault("")
            }
            entries += Entry(url, name, index)
            pendingName = ""
        }
        if (entries.isEmpty()) return null
        if (entries.size == 1) return entries.first().url

        if (fileIdx != null) {
            // Stremio fileIdx is 0-based; TorrServer's index is 1-based.
            (entries.firstOrNull { it.index == fileIdx + 1 } ?: entries.getOrNull(fileIdx))
                ?.let { if (isVideoFileName(it.name) || it.name.isBlank()) return it.url }
        }
        val videos = entries.filter { isVideoFileName(it.name) }
        val preferred = videos.filterNot { Regex("(?i)\\bsample\\b|trailer|preview").containsMatchIn(it.name) }
        return (preferred.firstOrNull() ?: videos.firstOrNull() ?: entries.first()).url
    }

    private fun isVideoFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in setOf("mkv", "mp4", "m4v", "avi", "mov", "wmv", "ts", "m2ts", "webm", "mpg", "mpeg", "flv")
    }

    // ========== Helpers ==========

    private fun getQualityScore(quality: String): Int {
        return when (videoResolution(quality)) {
            "4K" -> 100
            "1080p" -> 80
            "720p" -> 60
            "480p" -> 40
            else -> 20
        }
    }

    private fun parseQuality(text: String): String = videoResolution(text) ?: "Unknown"

    fun getAddonHealthBias(addonId: String): Int {
        if (addonId.isBlank()) return 0
        if (addonHealthLoadedProfileId == null) {
            repositoryScope.launch { ensureAddonHealthLoaded() }
        }
        val stats = synchronized(addonRuntimeHealth) { addonRuntimeHealth[addonId] } ?: return 0
        val fetchNet = (stats.fetchSuccesses - stats.fetchFailures) * 12
        val playbackNet = (stats.playbackStarts - stats.playbackFailures) * 28
        val reliabilityPenalty = stats.consecutiveFailures * 15
        val latencyBonus = when {
            stats.avgFetchLatencyMs in 1..1_500L -> 20
            stats.avgFetchLatencyMs in 1_501L..3_000L -> 8
            stats.avgFetchLatencyMs > 8_000L -> -20
            else -> 0
        }
        return (fetchNet + playbackNet + latencyBonus - reliabilityPenalty).coerceIn(-220, 220)
    }

    fun noteAddonPlaybackStarted(addonId: String, startupMs: Long) {
        if (addonId.isBlank()) return
        if (addonHealthLoadedProfileId == null) {
            repositoryScope.launch { ensureAddonHealthLoaded() }
        }
        synchronized(addonRuntimeHealth) {
            val stats = addonRuntimeHealth.getOrPut(addonId) { AddonRuntimeHealth() }
            stats.playbackStarts += 1
            stats.consecutiveFailures = 0
            stats.avgStartupMs = rollingAverage(stats.avgStartupMs, startupMs)
        }
        persistAddonHealthAsync()
    }

    fun noteAddonPlaybackFailure(addonId: String) {
        if (addonId.isBlank()) return
        if (addonHealthLoadedProfileId == null) {
            repositoryScope.launch { ensureAddonHealthLoaded() }
        }
        synchronized(addonRuntimeHealth) {
            val stats = addonRuntimeHealth.getOrPut(addonId) { AddonRuntimeHealth() }
            stats.playbackFailures += 1
            stats.consecutiveFailures += 1
        }
        persistAddonHealthAsync()
    }

    private fun recordAddonFetchOutcome(addonId: String, success: Boolean, latencyMs: Long) {
        if (addonId.isBlank()) return
        synchronized(addonRuntimeHealth) {
            val stats = addonRuntimeHealth.getOrPut(addonId) { AddonRuntimeHealth() }
            if (success) {
                stats.fetchSuccesses += 1
                stats.consecutiveFailures = 0
            } else {
                stats.fetchFailures += 1
                stats.consecutiveFailures += 1
            }
            if (latencyMs > 0L) {
                stats.avgFetchLatencyMs = rollingAverage(stats.avgFetchLatencyMs, latencyMs)
            }
        }
        persistAddonHealthAsync()
    }

    private suspend fun ensureAddonHealthLoaded() {
        val profileId = profileManager.getProfileIdSync().ifBlank { "default" }
        if (addonHealthLoadedProfileId == profileId) return

        val raw = context.streamDataStore.data.first()[addonHealthKeyFor(profileId)].orEmpty()
        val parsed: Map<String, AddonRuntimeHealth> = if (raw.isBlank()) {
            emptyMap()
        } else {
            try {
                gson.fromJson<Map<String, AddonRuntimeHealth>>(raw, StreamRepositoryTypeTokens.ADDON_HEALTH_TYPE) ?: emptyMap()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyMap()
            }
        }

        synchronized(addonRuntimeHealth) {
            addonRuntimeHealth.clear()
            addonRuntimeHealth.putAll(parsed)
        }
        addonHealthLoadedProfileId = profileId
    }

    private fun persistAddonHealthAsync() {
        val loadedProfile = addonHealthLoadedProfileId ?: return
        val snapshot = synchronized(addonRuntimeHealth) { LinkedHashMap(addonRuntimeHealth) }
        repositoryScope.launch {
            runCatching {
                context.streamDataStore.edit { prefs ->
                    prefs[addonHealthKeyFor(loadedProfile)] = gson.toJson(snapshot)
                }
            }
        }
    }

    private fun rollingAverage(current: Long, sample: Long): Long {
        if (sample <= 0L) return current
        return if (current <= 0L) sample else ((current * 3L) + sample) / 4L
    }

    /**
     * Parse size string (e.g., "2.5 GB", "800 MB") to bytes for sorting
     */
    private fun parseSizeToBytes(sizeStr: String): Long {
        if (sizeStr.isBlank()) return 0L

        // Normalize comma decimals (European format: "5,71 GB" -> "5.71 GB")
        val normalized = sizeStr.replace(",", ".")
        val match = StreamRegexes.SIZE_REGEX.find(normalized) ?: return 0L

        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = match.groupValues[2].uppercase()

        return when (unit) {
            "TB" -> (value * 1024 * 1024 * 1024 * 1024).toLong()
            "GB" -> (value * 1024 * 1024 * 1024).toLong()
            "MB" -> (value * 1024 * 1024).toLong()
            "KB" -> (value * 1024).toLong()
            else -> 0L
        }
    }

    private fun buildSubtitleLabel(
        lang: String?,
        rawLabel: String?,
        provider: String?,
        id: String? = null
    ): String {
        val normalized = normalizeLanguageCode(lang)
        val languageName = languageDisplayName(normalized)
        val label = rawLabel?.trim().orEmpty()
        val displayName = when {
            id.isNullOrBlank() -> {
                when {
                    label.isBlank() -> provider?.trim().orEmpty()
                    looksLikeLanguageLabel(label, languageName, normalized) -> provider?.trim().orEmpty()
                    label.startsWith("http", ignoreCase = true) -> provider?.trim().orEmpty()
                    else -> label
                }
            }
            else -> id.trim()
        }
        return if (displayName.isNotBlank() && !displayName.equals(languageName, ignoreCase = true)) {
            "$languageName - $displayName"
        } else {
            languageName
        }
    }

    private fun looksLikeLanguageLabel(label: String, languageName: String, normalized: String): Boolean {
        val lower = label.lowercase()
        return lower == normalized ||
            lower == languageName.lowercase() ||
            lower.startsWith(languageName.lowercase()) ||
            (normalized.isNotBlank() && lower.startsWith(normalized))
    }

    private fun languageDisplayName(lang: String?): String {
        val safe = lang?.takeIf { it.isNotBlank() } ?: "und"
        if (safe == BRAZILIAN_PORTUGUESE) return "Portuguese (Brazil)"
        val locale = Locale.forLanguageTag(safe)
        val display = locale.getDisplayLanguage(Locale.ENGLISH)
        return if (display.isNullOrBlank() || display.equals(safe, ignoreCase = true)) {
            "Unknown"
        } else {
            display
        }
    }

    private fun normalizeLanguageCode(lang: String?): String {
        val raw = lang?.trim().orEmpty()
        // Brazilian Portuguese keeps its region: the player groups, picks and matches it apart
        // from European Portuguese — "pt-BR", OpenSubtitles' "pob"/"pb", or a name like "Brazilian Portuguese".
        if (com.arflix.tv.util.normalizeLanguageCode(raw) == BRAZILIAN_PORTUGUESE) return BRAZILIAN_PORTUGUESE
        // Other hyphenated codes like "zh-CN", "en-US" → take the base language
        val lower = raw.lowercase().split("-", "_").first()
        return when (lower) {
            "eng", "english" -> "en"
            "spa", "spanish", "español" -> "es"
            "fra", "fre", "french", "français" -> "fr"
            "deu", "ger", "german", "deutsch" -> "de"
            "ita", "italian", "italiano" -> "it"
            "por", "portuguese", "português" -> "pt"
            "nld", "dut", "dutch", "nederlands" -> "nl"
            "rus", "russian", "русский" -> "ru"
            "zho", "chi", "chinese" -> "zh"
            "jpn", "japanese" -> "ja"
            "kor", "korean" -> "ko"
            "ara", "arabic" -> "ar"
            "hin", "hindi" -> "hi"
            "tur", "turkish" -> "tr"
            "pol", "polish" -> "pl"
            "swe", "swedish" -> "sv"
            "nor", "nob", "nno", "norwegian" -> "no"
            "dan", "danish" -> "da"
            "fin", "finnish" -> "fi"
            "ell", "gre", "greek" -> "el"
            "ces", "cze", "czech" -> "cs"
            "hun", "hungarian" -> "hu"
            "ron", "rum", "romanian" -> "ro"
            "tha", "thai" -> "th"
            "vie", "vietnamese" -> "vi"
            "ind", "indonesian" -> "id"
            "heb", "hebrew" -> "he"
            "bul", "bulgarian" -> "bg"
            "hrv", "croatian" -> "hr"
            "srp", "serbian" -> "sr"
            "slk", "slo", "slovak" -> "sk"
            "slv", "slovenian" -> "sl"
            "ukr", "ukrainian" -> "uk"
            "cat", "catalan" -> "ca"
            "glg", "galician" -> "gl"
            "eus", "baq", "basque" -> "eu"
            "msa", "may", "malay" -> "ms"
            "fil", "tgl", "tagalog", "filipino" -> "tl"
            "per", "fas", "persian", "farsi" -> "fa"
            "ben", "bengali" -> "bn"
            "tam", "tamil" -> "ta"
            "tel", "telugu" -> "te"
            "urd", "urdu" -> "ur"
            else -> if (lower.length >= 2) lower.take(2) else lower
        }
    }

    suspend fun applyQualityRegexFilters(input: List<StreamSource>): List<StreamSource> {
        // With "P2P torrents" off, torrent sources never reach a list or auto-play.
        val streams = if (com.arflix.tv.p2p.P2pSettings.isEnabled) input else input.filterNot { isTorrentStream(it) }
        if (streams.isEmpty()) return streams
        if (cachedQualityFilters.isEmpty) return streams

        // Use precompiled regexes from cache (no DataStore reads, no recompilation)
        return streams.filter { stream ->
            val qualityText = qualityFilterText(stream)
            cachedQualityFilters.regexes.none { regex -> regex.containsMatchIn(qualityText) }
        }
    }
}

    /**
     * Filter streams based on active quality regex filters.
     * Enabled filters exclude matching quality patterns from the stream list.
     */
    private val qualityRegexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    fun filterStreamsByQualityRegex(
        streams: List<StreamSource>,
        qualityFilters: List<com.arflix.tv.data.model.QualityFilterConfig>
    ): List<StreamSource> {
        val enabledFilters = qualityFilters.filter { it.enabled && it.regexPattern.isNotBlank() }
        if (enabledFilters.isEmpty()) return streams

        // Assuming qualityFilters are matching cached filters logic; to optimize, we rely on the caller maintaining cache or do a fast safe-compile.
        val compiledRegexes = enabledFilters.mapNotNull { filter ->
            try {
                StreamRepoRegexes.getOrPutFilterRegex(filter.regexPattern)
            } catch (e: java.util.regex.PatternSyntaxException) {
                null
            }
        }

        if (compiledRegexes.isEmpty()) return streams

        return streams.filter { stream ->
            val qualityText = qualityFilterText(stream)
            // Check if this stream matches any exclusion filter regex
            compiledRegexes.none { regex ->
                regex.containsMatchIn(qualityText)
            }
        }
    }

private fun qualityFilterText(stream: StreamSource): String = buildString {
    append(stream.quality)
    if (stream.source.isNotBlank()) append(' ').append(stream.source)
    // Xtream can label the series variant while its episode title names no quality at all.
    if (IptvVodSourceIds.isIptvVodAddonId(stream.addonId) && !stream.rawLabel.isNullOrBlank()) {
        append(' ').append(stream.rawLabel)
    }
}

private object StreamRegexes {
    val MANIFEST_TYPO_REGEX = Regex("""(?i)/manifest\.json[a-z0-9_-]+(?=($|[?]))""")
    // A third-party app name some scrapers put in their source labels.
    val SCRAPER_BRAND_REGEX = Regex("\\x6e\\x75\\x76\\x69\\x6f", RegexOption.IGNORE_CASE)
    val SIZE_REGEX = Regex("""([\d.]+)\s*(GB|MB|KB|TB)""", RegexOption.IGNORE_CASE)
}

/**
 * Addon configuration
 */
data class AddonConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val type: AddonType,
    val isEnabled: Boolean = true
)

/**
 * Stream resolution result
 */
data class StreamResult(
    val streams: List<StreamSource>,
    val subtitles: List<Subtitle>
)

data class ProgressiveStreamResult(
    val streams: List<StreamSource>,
    val subtitles: List<Subtitle> = emptyList(),
    val completedAddons: Int,
    val totalAddons: Int,
    val isFinal: Boolean,
    // Messages addons sent instead of sources (AIOStreams errors) during the search behind this list.
    val notices: List<AddonNotice> = emptyList()
)

data class AddonRefreshReport(
    val refreshed: Int = 0,
    val failed: Int = 0
)

private object StreamRepositoryTypeTokens {
    val ADDON_HEALTH_TYPE: java.lang.reflect.Type = com.google.gson.reflect.TypeToken.getParameterized(Map::class.java, String::class.java, StreamRepository.AddonRuntimeHealth::class.java).type
}

/** Live torrent swarm as TorrServer sees it right now. */
data class TorrentSwarmStats(val peers: Int, val seeds: Int, val downloadBytesPerSec: Double) {
    /** "👥 12 peers · 5 seeds · 1.4 MB/s" */
    fun label(): String {
        val speed = when {
            downloadBytesPerSec >= 1024.0 * 1024.0 -> String.format(java.util.Locale.US, "%.1f MB/s", downloadBytesPerSec / (1024.0 * 1024.0))
            downloadBytesPerSec >= 1024.0 -> String.format(java.util.Locale.US, "%.0f KB/s", downloadBytesPerSec / 1024.0)
            else -> "0 KB/s"
        }
        return "\uD83D\uDC65 $peers peers · $seeds seeds · $speed"
    }
}
