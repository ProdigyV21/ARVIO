package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.IptvSnapshot
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StalkerVodLink
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.network.IptvAccountAvailability
import com.arflix.tv.network.IptvAccountUsage
import com.arflix.tv.network.IptvProviderAccount
import com.arflix.tv.network.withIptvAccountCheckGuard
import com.arflix.tv.network.withIptvProviderRequestGuard
import com.arflix.tv.util.IPTV_VOD_SEARCH_ENABLED_KEY
import com.arflix.tv.util.settingsDataStore
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.lang.reflect.Type
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

@Singleton
class IptvRepository @Inject constructor(
    @ApplicationContext internal val context: Context,
    private val okHttpClient: OkHttpClient,
    internal val profileManager: ProfileManager,
    internal val invalidationBus: CloudSyncInvalidationBus,
    internal val partnerDeliveryProvider: dagger.Lazy<PartnerDeliveryRepository>? = null,
    private val authRepositoryProvider: dagger.Lazy<AuthRepository>? = null,
    internal val addonLiveChannelsProvider: dagger.Lazy<AddonLiveChannelRepository>? = null
) {
    internal val gson = Gson()
    internal val loadMutex = Mutex()
    internal val stalkerApiMutex = Mutex()
    private val xtreamDataMutex = Mutex()
    internal val xtreamSeriesEpisodeCacheMutex = Mutex()
    internal val xtreamSeriesEpisodeInFlightMutex = Mutex()
    internal val epgIndex by lazy { IptvEpgIndex(context) }
    internal val channelStore by lazy { IptvChannelStore(context) }
    internal val unreachableSourceNames = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())

    /**
     * Names of the playlists and portals whose channel list could not be downloaded in the last
     * full load, while other sources still loaded. Empty once every source answers again.
     */
    val unreachableSources: kotlinx.coroutines.flow.StateFlow<List<String>> = unreachableSourceNames

    internal val sourceStatusStore by lazy { IptvSourceStatusStore(context, gson) }

    /** Channel count, last download and last problem per playlist or portal id. */
    internal fun observeSourceStatuses(): Flow<Map<String, IptvSourceStatus>> = observeSourceStatusesImpl()

    /** A playlist was last downloaded more than a day ago; a reload brings new channels in. */
    suspend fun savedChannelListsAreOld(): Boolean = savedChannelListsAreOldImpl()

    @Volatile
    internal var cachedChannels: List<IptvChannel> = emptyList()
    @Volatile
    internal var cachedChannelsLookupSource: List<IptvChannel>? = null
    @Volatile
    internal var cachedChannelsById: Map<String, IptvChannel> = emptyMap()
    @Volatile
    internal var cachedGroupedChannels: Map<String, List<IptvChannel>> = emptyMap()
    @Volatile
    internal var cachedStalkerApis: Map<String, com.arflix.tv.data.api.StalkerApi> = emptyMap()

    /**
     * Scope for the shared Stalker channel-list download. Deliberately not tied
     * to a caller: when the entry point that started the download gives up (its
     * own timeout, a screen the user left), the download still finishes and the
     * next entry point reuses it instead of starting another one.
     */
    private val stalkerChannelListScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    /**
     * What one portal answered: the session it opened and the channels it
     * returned. A portal that did not answer carries a null [api] and no
     * channels — that is what makes a failure visible per portal instead of
     * disappearing into a merged list.
     *
     * The two catalog category lists ride along for the same reason the live TV
     * group names ride along on every channel: they are asked for inside this
     * one open session, while the socket is warm, instead of when the settings
     * screen happens to be opened. A portal that does not implement
     * `get_categories` answers with an empty list; a null means it was never
     * asked or never answered, and that is deliberately not the same thing.
     */
    internal data class StalkerPortalChannels(
        val portalId: String,
        val api: com.arflix.tv.data.api.StalkerApi?,
        val channels: List<IptvChannel>,
        val movieCategories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>? = null,
        val seriesCategories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>? = null
    )

    /**
     * One shared download **per portal**.
     *
     * Keyed per portal rather than per portal set: with several portals
     * configured, a portal that is temporarily down must not hide behind one
     * that answered. Its result is never remembered, so the next ordinary load
     * asks it again, while the portals that did answer keep their lists.
     *
     * `internal` so a test can check what [invalidateCache] and
     * [ensureCacheOwnership] do to it — the bug this loader exists to prevent
     * came back through its caller, not through the loader itself (same
     * convention as [activePlaylists]).
     */
    internal val stalkerChannelListLoader =
        StalkerChannelListLoader<StalkerPortalChannels>(
            scope = stalkerChannelListScope,
            isReusable = { it.api != null && it.channels.isNotEmpty() }
        )

    internal val stalkerEpgCache = ConcurrentHashMap<StalkerEpgPortalCacheKey, StalkerEpgCacheEntry>()
    internal val stalkerShortEpgCache = ConcurrentHashMap<StalkerShortEpgCacheKey, StalkerShortEpgCacheEntry>()

    /**
     * Raw portal answers per search term. The persisted movie-source cache
     * already covers "same movie looked up again", this one covers different
     * movies that normalize onto the same query and the repeated lookups a
     * single detail screen can trigger, so neither hits the portal twice.
     */
    internal val stalkerVodSearchCache =
        ConcurrentHashMap<StalkerVodSearchCacheKey, StalkerVodSearchCacheEntry>()

    /**
     * Show searches, the series counterpart of [stalkerVodSearchCache]. Keyed
     * the same way, and kept apart from it on purpose: the two endpoints answer
     * with different entries for the same term, and mixing them would let a
     * movie search satisfy a series lookup.
     */
    internal val stalkerSeriesSearchCache =
        ConcurrentHashMap<StalkerVodSearchCacheKey, StalkerSeriesSearchCacheEntry>()

    /**
     * One portal's two category lists, as they are held on disk.
     *
     * [fingerprint] is the portal's URL-and-MAC digest, so a portal that gets
     * re-pointed at another server drops its stored names instead of showing
     * the previous server's.
     */
    internal data class StalkerCategoryStoreEntry(
        val fingerprint: String = "",
        val fetchedAtMs: Long = 0L,
        val movies: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>? = null,
        val series: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>? = null
    )

    /**
     * Category names per portal, filled by the ordinary channel load and read
     * by the settings screen.
     *
     * The channel load warms this store. Settings fetches a missing list in a
     * fresh session, including for portals that do not import live channels.
     *
     * A portal that is absent from this map has not been loaded yet, which the
     * screen must not show as "this portal has no categories".
     */
    @Volatile
    internal var stalkerCategoryStore: Map<String, StalkerCategoryStoreEntry>? = null
    internal val stalkerCategoryStoreLock = Any()
    internal val stalkerCategoryFetchMutex = Mutex()

    /**
     * Season lists per bound show.
     *
     * This is the cache that makes episode lookups cheap: binding a show costs
     * a search, and its seasons cost a second request, but every further
     * episode of that show - the rest of the season, the next one - is then
     * answered without touching the portal at all.
     */
    internal val stalkerSeasonsCache =
        ConcurrentHashMap<StalkerSeasonsCacheKey, StalkerSeriesSearchCacheEntry>()

    /**
     * Public accessor kept for compatibility with code that previously read the
     * single cached Stalker API instance. Returns the first cached portal API.
     */
    val cachedStalkerApi: com.arflix.tv.data.api.StalkerApi?
        get() = cachedStalkerApis.values.firstOrNull()

    internal fun portalIdFromChannelId(channelId: String): String? =
        StalkerPortalSupport.portalIdFromChannelId(channelId)

    /** (store key, channel count) — see [pagedChannelStoreCount]. */
    @Volatile
    private var cachedPagedChannelStoreCount: Pair<String, Int>? = null

    @Volatile
    internal var groupOrderLocallyDirty = false

    fun isGroupOrderLocallyDirty(): Boolean = groupOrderLocallyDirty

    @Volatile
    internal var cachedNowNext: ConcurrentHashMap<String, IptvNowNext> = ConcurrentHashMap()
    internal val emptyShortEpgCooldownUntil = ConcurrentHashMap<String, Long>()
    internal val visibleXmlEpgCooldownUntil = ConcurrentHashMap<String, Long>()
    /** One background-priority thread for [warmVodCachesIfPossible]. */
    internal val vodWarmDispatcher: kotlinx.coroutines.CoroutineDispatcher by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread({
                runCatching {
                    android.os.Process.setThreadPriority(
                        android.os.Process.THREAD_PRIORITY_BACKGROUND + android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE
                    )
                }
                runnable.run()
            }, "VodWarmWork").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }
    /**
     * "<guide url>|<channel id>" -> until when a complete parse of that guide file is known
     * not to have programmes for the channel. Scrolling a big list asks for every new window
     * of guide-less channels; without this each window downloaded and parsed the whole XMLTV
     * file again (about one core on TV hardware for as long as the user kept scrolling).
     */
    internal val visibleXmlEpgKnownMissingUntil = ConcurrentHashMap<String, Long>()

    internal val guideKeyCandidatesCache = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Set<String>>(512, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Set<String>>?): Boolean = size > 4096
        }
    )

    internal class EpgNotModifiedException : Exception("EPG content has not modified (HTTP 304)")

    @Volatile
    internal var cachedPlaylistAt: Long = 0L

    @Volatile
    internal var cachedEpgAt: Long = 0L

    // When an XMLTV load for a list of up to 10,000 channels last parsed nothing (#701).
    @Volatile
    internal var smallListXmltvFailedAt: Long = 0L

    internal val discoveredM3uEpgUrls = java.util.concurrent.CopyOnWriteArraySet<String>()
    // Playlists whose #EXTM3U header was already read for a guide address this session.
    internal val embeddedEpgHeadersRead = java.util.concurrent.CopyOnWriteArraySet<String>()
    // The playlist source the saved guide addresses were last restored for.
    @Volatile internal var discoveredEpgUrlsRestoredFor: String? = null
    @Volatile
    internal var cacheOwnerProfileId: String? = null
    @Volatile
    internal var cacheOwnerConfigSig: String? = null
    @Volatile
    internal var currentEpgIndexKey: String = ""
    @Volatile
    internal var xtreamVodCacheKey: String? = null
    @Volatile
    internal var xtreamVodLoadedAtMs: Long = 0L
    internal val startupPrefetchInFlight = AtomicBoolean(false)
    internal val liveTvInteractive = AtomicBoolean(false)
    internal val sha1Digest: ThreadLocal<MessageDigest> =
        ThreadLocal.withInitial { MessageDigest.getInstance("SHA-1") }

    fun setLiveTvInteractive(active: Boolean) {
        liveTvInteractive.set(active)
    }

    internal val addonBackgroundRefresh = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Set when the list about to be saved holds all channels of the add-ons; see [writeCache]. */
    @Volatile internal var addonStoreSyncPending = false

    /** The add-on channels in memory were saved by an earlier start, and the add-ons were not asked since. */
    @Volatile internal var savedAddonListUnchecked = false

    /** Portal id -> when it last gave no session for the guide. */
    internal val stalkerGuideFailedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Live TV shows portal channels that an earlier start saved; a normal load asks the portals again. */
    suspend fun savedPortalListUnchecked(): Boolean = savedPortalListUncheckedImpl()

    /** Add-ons that put 24/7 channels into Live TV ([AddonLiveChannels]). */
    fun observeAddonLiveSources(): Flow<List<AddonLiveSource>> =
        addonLiveChannelsProvider?.get()?.observeSources() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /**
     * True when an add-on's list has loaded further than what Live TV shows: a long list is
     * published in part first. A normal [loadSnapshot] brings the rest in.
     */
    fun observeAddonListsChanged(): Flow<Boolean> =
        addonLiveChannelsProvider?.get()?.listsChanged ?: kotlinx.coroutines.flow.flowOf(false)

    /** Public guide files ([AddonGuideRegions]) for the add-on channels last seen; null until read. */
    @Volatile internal var addonGuideFilesCache: List<String>? = null

    /**
     * True when the saved channel list does not hold the channels of the add-on sources
     * that are installed now: an add-on added (or removed) while Live TV was closed. A warm
     * start shows the saved list without loading, so it must ask for a load then, or the
     * add-on's channels never reach Live TV.
     */
    suspend fun addonSourcesDifferFromCache(cached: List<IptvChannel>): Boolean = withContext(Dispatchers.IO) {
        val repository = addonLiveChannelsProvider?.get() ?: return@withContext false
        val sourceIds = runCatching { repository.sources() }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            return@withContext false
        }.mapTo(HashSet()) { it.id }
        val config = observeConfig().first()
        val key = currentEpgIndexKey(config)
        val storeIsLarge = runCatching { channelStore.count(key) }.getOrDefault(0) > LargeIptvListChannelCount
        val cachedIds = if (storeIsLarge) {
            runCatching { channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX) }.getOrDefault(emptySet())
                .mapTo(HashSet()) { it.substringBefore(':') }
        } else {
            cached.asSequence().filter { AddonLiveChannels.isAddonChannelId(it.id) }
                .mapTo(HashSet()) { it.id.substringBefore(':') }
        }
        val differ = cachedIds != sourceIds
        if (differ) System.err.println("[AddonLive] saved list has sources $cachedIds, installed $sourceIds: reload")
        differ
    }

    /**
     * A playable stream for an add-on channel, asked from the add-on at tune time.
     * [nextSource] moves to the add-on's next stream after the current one failed.
     */
    suspend fun resolveAddonChannelStream(channel: IptvChannel, nextSource: Boolean = false): AddonLiveStream? {
        if (!AddonLiveChannels.isAddonChannelId(channel.id)) return null
        return addonLiveChannelsProvider?.get()?.resolveStream(channel, nextSource)
    }

    /**
     * Fills [found] up with the add-on channels of [wanted] it lacks. With add-ons as the only TV
     * source their lists are first loaded when Live TV opens, so Home knows no channel until then.
     */
    suspend fun completeAddonChannels(found: MutableMap<String, IptvChannel>, wanted: Collection<String>) {
        if (wanted.none { AddonLiveChannels.isAddonChannelId(it) }) return
        val repository = addonLiveChannelsProvider?.get() ?: return
        repository.rememberFavorites(found.values)
        val missing = wanted.filter { it !in found && AddonLiveChannels.isAddonChannelId(it) }
        if (missing.isNotEmpty()) repository.rememberedFavorites(missing).forEach { found[it.id] = it }
    }

    /** Asks add-ons for these channels' streams in the background so tuning them starts at once. */
    fun prefetchAddonChannelStreams(
        channels: List<IptvChannel>,
        onResolved: (suspend (IptvChannel, AddonLiveStream) -> Unit)? = null,
    ) {
        if (channels.none { AddonLiveChannels.isAddonChannelId(it.id) }) return
        addonLiveChannelsProvider?.get()?.prefetchStreams(channels, onResolved)
    }

    internal fun hasAnyConfiguredSource(config: IptvConfig): Boolean =
        activePlaylists(config).any { it.m3uUrl.isNotBlank() } ||
            activeStalkerPortals(config).isNotEmpty()

    internal fun activePlaylists(config: IptvConfig): List<IptvPlaylistEntry> {
        // config.playlists.isEmpty() means the user has never created a playlist entry
        // (pre-multi-playlist legacy state) - fall back to the single legacy m3uUrl field.
        // Once config.playlists is non-empty, respect it as-is (including "all disabled"):
        // config.m3uUrl always mirrors playlists.firstOrNull()?.m3uUrl regardless of that
        // entry's enabled state (see observeConfig()), so checking m3uUrl.isNotBlank() here
        // instead would resurrect a playlist the user explicitly disabled.
        if (config.playlists.isNotEmpty()) {
            return config.playlists.filter { it.enabled }
        }
        if (config.m3uUrl.isBlank()) {
            return emptyList()
        }
        val epgUrls = normalizeEpgInputs(config.epgUrl)
        return listOf(
            IptvPlaylistEntry(
                "list_1",
                "List 1",
                config.m3uUrl,
                epgUrls.firstOrNull().orEmpty(),
                enabled = true,
                epgUrls = epgUrls
            )
        )
    }

    @Volatile
    internal var xtreamSeriesLoadedAtMs: Long = 0L
    @Volatile
    internal var cachedXtreamVodStreams: List<XtreamVodStream> = emptyList()
    @Volatile
    internal var cachedXtreamSeries: List<XtreamSeriesItem> = emptyList()
    @Volatile
    internal var cachedXtreamSeriesEpisodes: Map<Int, List<XtreamSeriesEpisode>> = emptyMap()
    @Volatile
    internal var xtreamSeriesEpisodeInFlight: Map<Int, Deferred<List<XtreamSeriesEpisode>>> = emptyMap()
    internal val seriesResolver by lazy { IptvSeriesResolverService(this) }

    private val epgCacheMs = staleAfterMs
    internal val guideRequestBudget = IptvGuideRequestBudget()

    internal val iptvHttpClient: OkHttpClient by lazy {
        // Used for full playlist/EPG loading – generous timeouts for large
        // Xtream EPG feeds. TX-4K serves a ~100 MB XMLTV dump so the read
        // and call timeouts need to be minutes, not seconds.
        okHttpClient.newBuilder()
            .withIptvProviderRequestGuard()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(300, TimeUnit.SECONDS)
            .build()
    }
    internal val xtreamLookupHttpClient: OkHttpClient by lazy {
        // Fast-fail client for VOD/source lookups - must be quick for instant playback
        okHttpClient.newBuilder()
            .withIptvProviderRequestGuard()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    /** A panel's bad answer about the account must not defer the stream that is about to play. */
    private val xtreamAccountCheckHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .withIptvAccountCheckGuard()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    /**
     * Catch-up probes are single user-started requests for a stream, not
     * metadata. Kept off the metadata guard: a 403 or 5xx answer to one wrong
     * timeshift guess used to pause the whole provider for up to 15 minutes,
     * and every catch-up tried in that time failed at once with "no stream".
     */
    internal val catchupProbeHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    internal val xtreamGuideHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .withIptvProviderRequestGuard()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }
    internal val xtreamCatchupGuideHttpClient: OkHttpClient by lazy {
        // Full catchup history (`get_simple_data_table`) is much larger than
        // short now/next EPG. Keep short EPG snappy, but give catchup history
        // enough time on slower TV boxes and large providers.
        okHttpClient.newBuilder()
            .withIptvProviderRequestGuard()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }
    internal val iptvCatalogHttpClient: OkHttpClient by lazy {
        // Live catalog payloads can be very large (50k+ streams), so keep them
        // below XMLTV timeouts but long enough to finish on TV WiFi.
        okHttpClient.newBuilder()
            .withIptvProviderRequestGuard()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    fun observeConfig(): Flow<IptvConfig> {
        if (!com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED) return observePersonalConfig()
        val partnerDelivery = partnerDeliveryProvider?.get() ?: return observePersonalConfig()
        return combine(
            observePersonalConfig(), partnerDelivery.deliveries
        ) { personal, delivery ->
            if (delivery == null || delivery.playlists.isEmpty()) personal else {
                val personalLists = personal.playlists.ifEmpty {
                    if (personal.m3uUrl.isBlank()) emptyList() else listOf(
                        IptvPlaylistEntry("list_1", "List 1", personal.m3uUrl, personal.epgUrl)
                    )
                }
                val lists = personalLists + delivery.playlists
                personal.copy(playlists = lists, m3uUrl = lists.first().m3uUrl, epgUrl = lists.first().epgUrl)
            }
        }.distinctUntilChanged()
    }

    /** Personal settings only: used by editing screens and cloud snapshot writers. */
    fun observePersonalConfig(): Flow<IptvConfig> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { profileId, prefs ->
            val playlists = decodePlaylists(prefs[playlistsKeyFor(profileId)].orEmpty())
            val primary = playlists.firstOrNull()
            val legacyM3uUrl = normalizeStoredIptvUrl(decryptConfigValue(prefs[m3uUrlKeyFor(profileId)].orEmpty()))
            val legacyEpgUrls = normalizeStoredEpgInputs(decryptConfigValue(prefs[epgUrlKeyFor(profileId)].orEmpty()))
            IptvConfig(
                m3uUrl = primary?.m3uUrl ?: legacyM3uUrl,
                epgUrl = primary?.epgUrl ?: legacyEpgUrls.firstOrNull().orEmpty(),
                playlists = playlists,
                stalkerPortals = readStalkerPortalsFor(prefs, profileId),
                sortOrder = normalizeIptvSortOrder(prefs[sortOrderKeyFor(profileId)])
            )
        // Decrypting the stored URLs runs on every settings write (zapping saves the last
        // channel); keep it off the main thread, where it showed up during channel changes.
        // Not on the CPU threads either: the key store is another process, and there are only a few of them.
        }.flowOn(Dispatchers.IO)

    fun observeFavoriteGroups(): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeFavoriteGroups(prefs)
        }

    fun observeFavoriteChannels(): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeFavoriteChannels(prefs)
        }

    fun observeHiddenGroups(): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeHiddenGroups(prefs)
        }

    /**
     * Subscription end date and stream limit per source id, as last asked.
     * Local to this device and profile on purpose: it is not part of the
     * cloud snapshot, so a stale date never travels to another device.
     */
    fun observeAccountInfo(): Flow<Map<String, IptvAccountInfo>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeAccountInfo(prefs[accountInfoKey()])
        }

    /**
     * Asks the provider behind [playlist] for its account details. Plain M3U
     * files have none and cost no request. Null means the provider did not
     * answer (offline, HTML page, or the request guard deferred it) - which is
     * not the same as "answered without details".
     */
    suspend fun fetchAccountInfo(playlist: IptvPlaylistEntry): IptvAccountInfo? =
        fetchXtreamAccountInfo(playlist, xtreamLookupHttpClient)

    /**
     * Asks a Stalker portal for its account details. The session the channel
     * download opened is reused: a second handshake for the same MAC can
     * invalidate its playback token. A missing session is created through the
     * shared cache; a failed account request never triggers a replacement login.
     * Null means the portal did not answer.
     */
    suspend fun fetchAccountInfo(portal: StalkerPortalEntry): IptvAccountInfo? = withContext(Dispatchers.IO) {
        val fingerprint = IptvAccountInfoParser.fingerprint(portal)
        fun parse(body: String?) =
            IptvAccountInfoParser.parseStalker(body, fingerprint, System.currentTimeMillis())
        val body = runCatching {
            val api = getOrCreateStalkerApi(portal, initializeProfile = true)
                ?: return@runCatching null
            api.getAccountInfoBody()
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
        parse(body)
    }

    suspend fun saveAccountInfo(sourceId: String, info: IptvAccountInfo) {
        context.settingsDataStore.edit { prefs ->
            val current = decodeAccountInfo(prefs[accountInfoKey()])
            prefs[accountInfoKey()] = gson.toJson(current + (sourceId to info))
        }
    }

    /** Drops entries whose source no longer exists. */
    suspend fun retainAccountInfo(sourceIds: Set<String>) {
        context.settingsDataStore.edit { prefs ->
            val limits = decodeConnectionLimits(prefs[connectionLimitsKey()])
            val retainedLimits = limits.filterKeys { it in sourceIds }
            if (retainedLimits.size != limits.size) writeConnectionLimits(prefs, retainedLimits)
            val current = decodeAccountInfo(prefs[accountInfoKey()])
            val retained = current.filterKeys { it in sourceIds }
            if (retained.size == current.size) return@edit
            if (retained.isEmpty()) prefs.remove(accountInfoKey())
            else prefs[accountInfoKey()] = gson.toJson(retained)
        }
    }

    /** What each saved source's settings row shows. */
    fun observeConnectionLimits(): Flow<Map<String, IptvConnectionLimitState>> =
        observeConfig().combine(context.settingsDataStore.data) { config, prefs ->
            val sources = iptvLimitSources(config)
            val limits = decodeConnectionLimits(prefs[connectionLimitsKey()])
            val info = decodeAccountInfo(prefs[accountInfoKey()])
            sources.associate { source ->
                source.id to IptvConnectionLimitState(
                    setting = storedIptvConnectionLimit(limits[source.id], source.limitFingerprint),
                    effectiveLimit = iptvPolicyFor(source.primaryAccount, sources, limits, info)?.effectiveLimit
                )
            }
        }.distinctUntilChanged()

    /**
     * Moves one saved source to its next limit. Device-local on purpose, like
     * [saveAccountInfo]: it touches neither the source entry nor the cloud snapshot, so
     * nothing reloads. Stepping inside the edit keeps two quick presses from landing on one value.
     */
    suspend fun stepConnectionLimit(sourceId: String) {
        val fingerprint = savedSourceLimitFingerprint(sourceId) ?: return
        context.settingsDataStore.edit { prefs ->
            val limits = decodeConnectionLimits(prefs[connectionLimitsKey()])
            val next = storedIptvConnectionLimit(limits[sourceId], fingerprint).next()
            writeConnectionLimits(
                prefs,
                if (next == IptvConnectionLimit.AUTO) limits - sourceId
                else limits + (sourceId to storedIptvConnectionLimitEntry(next, fingerprint))
            )
        }
    }

    /** The limit chosen while adding a source, stored once its save has given it an id; device-local like [stepConnectionLimit]. */
    suspend fun saveConnectionLimit(sourceId: String, limit: IptvConnectionLimit) {
        val fingerprint = savedSourceLimitFingerprint(sourceId) ?: return
        context.settingsDataStore.edit { prefs ->
            val limits = decodeConnectionLimits(prefs[connectionLimitsKey()])
            writeConnectionLimits(
                prefs,
                if (limit == IptvConnectionLimit.AUTO) limits - sourceId
                else limits + (sourceId to storedIptvConnectionLimitEntry(limit, fingerprint))
            )
        }
    }

    internal suspend fun streamPolicyFor(channel: IptvChannel): IptvStreamPolicy? =
        resolveChannelStreamPolicy(channel)?.limit

    internal suspend fun resolveChannelStreamPolicy(channel: IptvChannel): ResolvedIptvChannelPolicy? = withContext(Dispatchers.IO) {
        // The add-on hands out the stream; none of the configured lists owns it.
        if (AddonLiveChannels.isAddonChannelId(channel.id)) {
            return@withContext ResolvedIptvChannelPolicy(limit = null, stopsOnLeave = true)
        }
        val config = observeConfig().first()
        val account = iptvChannelAccount(channel, config) ?: return@withContext null
        val prefs = context.settingsDataStore.data.first()
        ResolvedIptvChannelPolicy(iptvPolicyFor(
            account,
            iptvLimitSources(config),
            decodeConnectionLimits(prefs[connectionLimitsKey()]),
            decodeAccountInfo(prefs[accountInfoKey()])
        ))
    }

    /** Null for every source that is not IPTV VOD, before anything is read. */
    internal suspend fun streamPolicyFor(vodStream: StreamSource): IptvStreamPolicy? {
        if (!IptvVodSourceIds.isIptvVodAddonId(vodStream.addonId)) return null
        return withContext(Dispatchers.IO) {
            val config = observeConfig().first()
            val prefs = context.settingsDataStore.data.first()
            iptvPolicyFor(
                iptvVodAccount(vodStream, config),
                iptvLimitSources(config),
                decodeConnectionLimits(prefs[connectionLimitsKey()]),
                decodeAccountInfo(prefs[accountInfoKey()])
            )
        }
    }

    /**
     * A null policy also covers an unresolvable owner, which stays out of warm-ups; only
     * a resolved account whose entries chose No limit re-enables them.
     */
    internal suspend fun isExplicitlyUnlimited(vodStream: StreamSource): Boolean {
        if (!IptvVodSourceIds.isIptvVodAddonId(vodStream.addonId)) return false
        return withContext(Dispatchers.IO) {
            val config = observeConfig().first()
            val account = iptvVodAccount(vodStream, config) ?: return@withContext false
            val limits = decodeConnectionLimits(context.settingsDataStore.data.first()[connectionLimitsKey()])
            iptvConnectionLimitFor(account, iptvLimitSources(config), limits) == IptvConnectionLimit.NO_LIMIT
        }
    }

    /**
     * Fetches the allowance once, in the background, when a user-started Xtream play finds
     * none stored for these credentials, so upgraded users need not visit settings. At most
     * once per process per source; the caller never waits for it.
     */
    internal fun bootstrapAccountAllowance(sourceId: String): kotlinx.coroutines.Job = iptvCacheScope.launch {
        val playlist = observeConfig().first().playlists.firstOrNull { it.id == sourceId } ?: return@launch
        if (iptvM3uAccount(playlist)?.kind != IptvProviderAccount.Kind.XTREAM) return@launch
        val stored = decodeAccountInfo(context.settingsDataStore.data.first()[accountInfoKey()])[sourceId]
        val fingerprint = IptvAccountInfoParser.fingerprint(playlist)
        if (stored?.sourceFingerprint == fingerprint) return@launch
        // Source ids are per profile and reused, so the login is part of what was already asked.
        if (!accountAllowanceBootstraps.add("$sourceId|$fingerprint")) return@launch
        fetchXtreamAccountInfo(playlist, xtreamAccountCheckHttpClient)?.let { saveAccountInfo(sourceId, it) }
    }

    private val accountAllowanceBootstraps = ConcurrentHashMap.newKeySet<String>()

    /**
     * The panel's live slot count for an account, never persisted; Auto remembers it in memory for
     * a minute. Null means unknown, including when the guard defers it.
     */
    internal suspend fun fetchAccountUsage(account: IptvProviderAccount): IptvAccountUsage? {
        val latest = IptvAccountAvailability.latestUsage
        // Forgotten first, so a check cut short by its timeout also leaves no answer behind.
        latest.record(account, null)
        if (account.kind != IptvProviderAccount.Kind.XTREAM) return null
        val config = observeConfig().first()
        val playlist = config.playlists.ifEmpty { activePlaylists(config) }.firstOrNull { iptvM3uAccount(it) == account } ?: return null
        val creds = resolveXtreamCredentials(playlist.m3uUrl) ?: return null
        val url = "${creds.baseUrl}/player_api.php".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("username", creds.username)
            ?.addQueryParameter("password", creds.password)
            ?.build()
            ?.toString()
            ?: return null
        val body: JsonObject? = requestJson(url, JsonObject::class.java, client = xtreamAccountCheckHttpClient)
        return IptvAccountInfoParser.parseXtreamAvailability(body?.toString()).also { latest.record(account, it) }
    }

    /**
     * The `portalId|categoryId` keys the user switched off for [kind].
     *
     * Empty means "search every category" - see [filterStalkerCategorySelection]
     * for why that, and not "search none", is the answer for an untouched
     * portal.
     */
    fun observeHiddenStalkerCategories(kind: StalkerCatalogKind): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeHiddenStalkerCategories(prefs, kind)
        }

    fun observeLockedGroups(): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeLockedGroups(prefs)
        }

    fun observeGroupOrder(): Flow<List<String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeGroupOrder(prefs)
        }

    /** Manual channel order per category (`playlistId|group` -> channel ids), set from ARVIO Web. */
    fun observeChannelOrder(): Flow<Map<String, List<String>>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeChannelOrder(prefs[channelOrderKey()].orEmpty())
        }.distinctUntilChanged()

    /** Category display names (`playlistId|group` -> name), set from ARVIO Web. */
    fun observeGroupNames(): Flow<Map<String, String>> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeGroupNames(prefs[groupNamesKey()].orEmpty())
        }.distinctUntilChanged()

    /** Keeps [IptvChannelEdits] on the active profile's channel names and folders while collected. */
    suspend fun showChannelEdits() {
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            prefs[channelNamesKey()].orEmpty() to prefs[channelFoldersKey()].orEmpty()
        }.distinctUntilChanged().collect { (names, folders) ->
            IptvChannelEdits.show(decodeChannelNames(names), decodeChannelFolders(folders))
        }
    }

    /** The user's guide corrections: guide picked per channel and time offset per playlist. */
    fun observeGuideFixes(): Flow<IptvGuideFixes> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeGuideFixes(prefs[guideSourcesKey()].orEmpty(), prefs[guideOffsetsKey()].orEmpty())
        }.distinctUntilChanged()

    /**
     * Shows [sourceChannelId]'s guide on [channelId]. Null goes back to the guide the
     * provider matched; [IptvGuideFixes.GUIDE_SOURCE_NONE] shows no guide.
     */
    suspend fun setGuideSource(channelId: String, sourceChannelId: String?) {
        val id = channelId.trim()
        if (id.isEmpty()) return
        editLocalIptvSettings { prefs ->
            val current = decodeGuideFixes(prefs[guideSourcesKey()].orEmpty(), "").sources.toMutableMap()
            val source = sourceChannelId?.trim().orEmpty()
            if (source.isEmpty() || source == id) current.remove(id) else current[id] = source
            if (current.isEmpty()) prefs.remove(guideSourcesKey()) else prefs[guideSourcesKey()] = gson.toJson(current)
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "guide source")
    }

    /** Moves every programme time of one playlist's guide by [minutes] (0 removes the correction). */
    suspend fun setGuideOffset(playlistId: String, minutes: Int) {
        val id = playlistId.trim()
        if (id.isEmpty()) return
        editLocalIptvSettings { prefs ->
            val current = decodeGuideFixes("", prefs[guideOffsetsKey()].orEmpty()).offsetMinutes.toMutableMap()
            val normalized = normalizeGuideOffsets(mapOf(id to minutes))[id]
            if (normalized == null) current.remove(id) else current[id] = normalized
            if (current.isEmpty()) prefs.remove(guideOffsetsKey()) else prefs[guideOffsetsKey()] = gson.toJson(current)
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "guide offset")
    }

    /** What the active profile changed about its Live TV categories, channels and guide. */
    suspend fun readTvArrangement(): IptvTvArrangement = decodeTvArrangement(context.settingsDataStore.data.first())

    /** Changes the arrangement in one go; returns what it was before, to put back with the same call. */
    suspend fun editTvArrangement(reason: String, transform: (IptvTvArrangement) -> IptvTvArrangement): IptvTvArrangement =
        editTvArrangementImpl(reason, transform)

    fun observeStartLastChannel(): Flow<Boolean> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            prefs[startLastChannelKey()] == "true"
        }.distinctUntilChanged()

    suspend fun setStartLastChannel(enabled: Boolean) {
        editLocalIptvSettings { prefs ->
            if (enabled) prefs[startLastChannelKey()] = "true" else prefs.remove(startLastChannelKey())
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "start last channel")
    }

    /** Show a channel that several sources carry once in "All channels" (on unless turned off). */
    fun observeMergeSourceChannels(): Flow<Boolean> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            prefs[mergeSourceChannelsKey()] != "false"
        }.distinctUntilChanged()

    suspend fun setMergeSourceChannels(enabled: Boolean) {
        editLocalIptvSettings { prefs ->
            if (enabled) prefs.remove(mergeSourceChannelsKey()) else prefs[mergeSourceChannelsKey()] = "false"
        }
    }

    /** The channel to open the app in, when the user turned that on and has watched one. */
    suspend fun startupChannelId(): String? {
        val prefs = context.settingsDataStore.data.first()
        if (prefs[startLastChannelKey()] != "true") return null
        return decodeTvSessionState(prefs[tvSessionKey()].orEmpty()).lastChannelId.trim().takeIf { it.isNotEmpty() }
    }

    fun observeVodSearchEnabled(): Flow<Boolean> =
        context.settingsDataStore.data.map { prefs ->
            prefs[IPTV_VOD_SEARCH_ENABLED_KEY] ?: true
        }

    suspend fun isVodSearchEnabled(): Boolean =
        runCatching {
            context.settingsDataStore.data.first()[IPTV_VOD_SEARCH_ENABLED_KEY] ?: true
        }.getOrDefault(true)

    fun observeTvSessionState(): Flow<IptvTvSessionState> =
        profileManager.activeProfileId.combine(context.settingsDataStore.data) { _, prefs ->
            decodeTvSessionState(prefs)
        }

    suspend fun saveTvSessionState(state: IptvTvSessionState) {
        saveTvSessionStateImpl(state)
    }

    suspend fun saveConfig(m3uUrl: String, epgUrl: String) {
        saveConfigImpl(m3uUrl, epgUrl)
    }

    suspend fun savePlaylists(playlists: List<IptvPlaylistEntry>) {
        savePlaylistsImpl(playlists)
    }

    suspend fun saveStalkerConfig(portalUrl: String, macAddress: String) {
        saveStalkerConfigImpl(portalUrl, macAddress)
    }

    suspend fun clearStalkerConfig() {
        clearStalkerConfigImpl()
    }

    /**
     * Persists the full Stalker portal list — the Stalker counterpart of
     * [savePlaylists]. The caller (SettingsViewModel) builds the mutated list
     * (add / edit / remove / reorder / toggle / rename) and hands it here.
     *
     * - Normalizes every entry (trims URL, uppercases MAC, assigns default
     *   id/name) and caps the list at [MAX_STALKER_PORTALS].
     * - Drops group preferences for portals that were removed so no stale
     *   `stalker<id>|...` keys linger.
     * - Invalidates the Stalker API cache and persisted source caches when the
     *   source signature changes.
     */
    suspend fun saveStalkerPortals(portals: List<StalkerPortalEntry>) {
        saveStalkerPortalsImpl(portals)
    }

    /**
     * Resolves a Stalker `cmd` stream argument into an authenticated URL. When
     * [channelId] carries the `stalker:<portalId>:` prefix the matching portal
     * API is used; otherwise the first configured portal is used as a fallback
     * (keeps the legacy single-portal behavior intact).
     */
    suspend fun resolveStalkerStreamUrl(channelId: String?, command: String): String? {
        val config = observeConfig().first()
        val portal = StalkerPortalSupport.portalForChannel(channelId, config.stalkerPortals) ?: return null
        if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return null
        // Playback can be the first portal call after a restart (channels come from
        // the saved list), so the session has to be activated like a channel load does.
        val stalker = getOrCreateStalkerApi(portal, initializeProfile = true)
        return stalker?.resolveStreamUrl(command)
    }

    suspend fun saveSortOrder(sortOrder: String) {
        val normalizedSortOrder = normalizeIptvSortOrder(sortOrder)
        editLocalIptvSettings { prefs ->
            prefs[sortOrderKey()] = normalizedSortOrder
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "save iptv sort order")
    }

    fun getCatchupUrl(channel: IptvChannel, program: IptvProgram): String {
        return getCatchupUrlCandidates(channel, program).firstOrNull() ?: channel.streamUrl
    }

    suspend fun resolvePlayableCatchupUrl(
        channel: IptvChannel,
        program: IptvProgram,
        startAttempt: Int = 0
    ): String =
        resolvePlayableCatchupUrlImpl(channel, program, startAttempt)

    fun getCatchupUrlCandidates(channel: IptvChannel, program: IptvProgram): List<String> =
        getCatchupUrlCandidatesImpl(channel, program)

    suspend fun clearConfig() {
        clearConfigImpl()
    }

    suspend fun importCloudConfig(
        m3uUrl: String,
        epgUrl: String,
        favoriteGroups: List<String>,
        favoriteChannels: List<String> = emptyList()
    ) {
        importCloudConfigImpl(m3uUrl, epgUrl, favoriteGroups, favoriteChannels)
    }

    suspend fun toggleFavoriteGroup(groupName: String) {
        val trimmed = groupName.trim()
        if (trimmed.isEmpty()) return
        editLocalIptvSettings { prefs ->
            val existing = decodeFavoriteGroups(prefs).toMutableList()
            if (existing.contains(trimmed)) {
                existing.remove(trimmed)
            } else {
                existing.remove(trimmed)
                existing.add(0, trimmed) // newest favorite first
            }
            prefs[favoriteGroupsKey()] = gson.toJson(existing)
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "toggle favorite group")
    }

    suspend fun toggleHiddenGroup(playlistId: String, groupName: String) {
        val trimmed = PlaylistGroupKey.build(playlistId, groupName.trim())
        if (groupName.trim().isEmpty()) return
        editLocalIptvSettings { prefs ->
            val existing = decodeHiddenGroups(prefs).toMutableList()
            if (existing.contains(trimmed)) {
                existing.remove(trimmed)
            } else {
                existing.add(trimmed)
            }
            prefs[hiddenGroupsKey()] = gson.toJson(existing)
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "toggle hidden group")
    }

    /**
     * Show or hide one Stalker catalog category of one portal.
     *
     * The key holds the category **id**, not its name: providers rename their
     * groups ("Filme DE" becomes "DE | Filme") and a selection stored by name
     * would quietly fall apart the next time they do. Live TV stores the name
     * because that is all its genre list offers; here the id is right there in
     * every catalog entry.
     */
    suspend fun toggleHiddenStalkerCategory(
        kind: StalkerCatalogKind,
        portalId: String,
        categoryId: String
    ) {
        toggleHiddenStalkerCategoryImpl(kind, portalId, categoryId)
    }

    /**
     * The bulk "hide all / show all" of the categories screen, for one portal
     * and one catalog kind. Mirrors [setGroupsHidden].
     */
    suspend fun setStalkerCategoriesHidden(
        kind: StalkerCatalogKind,
        portalId: String,
        categoryIds: List<String>,
        hidden: Boolean
    ) {
        setStalkerCategoriesHiddenImpl(kind, portalId, categoryIds, hidden)
    }

    suspend fun toggleLockedGroup(playlistId: String, groupName: String) {
        val trimmedGroup = groupName.trim()
        val trimmedPlaylist = playlistId.trim()
        if (trimmedPlaylist.isEmpty() || trimmedGroup.isEmpty()) return
        val key = PlaylistGroupKey.build(trimmedPlaylist, trimmedGroup)
        editLocalIptvSettings { prefs ->
            val existing = decodeLockedGroups(prefs).toMutableList()
            if (!existing.remove(key)) existing.add(key)
            if (existing.isEmpty()) prefs.remove(lockedGroupsKey())
            else prefs[lockedGroupsKey()] = gson.toJson(existing.distinct())
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "toggle locked group")
    }

    /**
     * Show or hide all groups of a playlist in one operation. Used by the
     * "show all / hide all" bulk toggle in the categories screen. A group is
     * hidden when its playlistId|groupName key is present in the hidden set;
     * `hidden=true` adds the missing keys, `hidden=false` removes them.
     */
    suspend fun setGroupsHidden(playlistId: String, groups: List<String>, hidden: Boolean) {
        val trimmedId = playlistId.trim()
        if (trimmedId.isEmpty()) return
        val targetKeys = groups
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { PlaylistGroupKey.build(trimmedId, it) }
            .toHashSet()
        if (targetKeys.isEmpty()) return
        editLocalIptvSettings { prefs ->
            val existing = decodeHiddenGroups(prefs).toMutableList()
            if (hidden) {
                existing.addAll(targetKeys)
            } else {
                existing.removeAll { it in targetKeys }
            }
            prefs[hiddenGroupsKey()] = gson.toJson(existing.distinct())
        }
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "set groups hidden")
    }

    /**
     * Remove every hidden-group and group-order entry that belongs to the
     * given playlist. Called when a Stalker portal is removed so no stale
     * `stalker|...` preferences linger after the source is gone.
     */
    suspend fun clearGroupPreferences(playlistId: String) {
        clearGroupPreferencesImpl(playlistId)
    }

    suspend fun moveGroupUp(playlistId: String, groupName: String, currentGroups: List<String> = emptyList()) {
        val target = PlaylistGroupKey.build(playlistId, groupName.trim())
        if (groupName.trim().isEmpty()) return
        val currentKeys = currentGroups.map { PlaylistGroupKey.build(playlistId, it.trim()) }
        editLocalIptvSettings { prefs ->
            val order = mergedGroupOrder(decodeGroupOrder(prefs), currentKeys)
            if (order.isEmpty()) return@editLocalIptvSettings
            val idx = order.indexOf(target)
            if (idx > 0) { order.removeAt(idx); order.add(idx - 1, target) }
            prefs[groupOrderKey()] = gson.toJson(replacePlaylistGroupOrder(decodeGroupOrder(prefs), order, playlistId))
            prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
        }
        groupOrderLocallyDirty = true
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "move group up")
    }

    suspend fun moveGroupToTop(playlistId: String, groupName: String, currentGroups: List<String> = emptyList()) {
        val target = PlaylistGroupKey.build(playlistId, groupName.trim())
        if (groupName.trim().isEmpty()) return
        val currentKeys = currentGroups.map { PlaylistGroupKey.build(playlistId, it.trim()) }
        editLocalIptvSettings { prefs ->
            val order = mergedGroupOrder(decodeGroupOrder(prefs), currentKeys)
            if (order.isEmpty()) return@editLocalIptvSettings
            if (target !in order && currentKeys.contains(target)) order.add(target)
            order.remove(target)
            order.add(0, target)
            prefs[groupOrderKey()] = gson.toJson(replacePlaylistGroupOrder(decodeGroupOrder(prefs), order, playlistId))
            prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
        }
        groupOrderLocallyDirty = true
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "move group to top")
    }

    suspend fun moveGroupDown(playlistId: String, groupName: String, currentGroups: List<String> = emptyList()) {
        val target = PlaylistGroupKey.build(playlistId, groupName.trim())
        if (groupName.trim().isEmpty()) return
        val currentKeys = currentGroups.map { PlaylistGroupKey.build(playlistId, it.trim()) }
        editLocalIptvSettings { prefs ->
            val order = mergedGroupOrder(decodeGroupOrder(prefs), currentKeys)
            if (order.isEmpty()) return@editLocalIptvSettings
            val idx = order.indexOf(target)
            if (idx >= 0 && idx < order.size - 1) { order.removeAt(idx); order.add(idx + 1, target) }
            prefs[groupOrderKey()] = gson.toJson(replacePlaylistGroupOrder(decodeGroupOrder(prefs), order, playlistId))
            prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
        }
        groupOrderLocallyDirty = true
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "move group down")
    }

    suspend fun resetGroupOrder(playlistId: String) {
        editLocalIptvSettings { prefs ->
            val existing = decodeGroupOrder(prefs).toMutableList()
            existing.removeAll { PlaylistGroupKey(it).playlistId == playlistId }
            prefs[groupOrderKey()] = gson.toJson(existing)
            prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
        }
        groupOrderLocallyDirty = true
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "reset group order")
    }

    suspend fun toggleFavoriteChannel(channelId: String) {
        val trimmed = channelId.trim()
        if (trimmed.isEmpty()) return
        editLocalIptvSettings { prefs ->
            val existing = decodeFavoriteChannels(prefs).toMutableList()
            if (existing.contains(trimmed)) {
                existing.remove(trimmed)
            } else {
                existing.remove(trimmed)
                existing.add(0, trimmed)
            }
            prefs[favoriteChannelsKey()] = gson.toJson(existing)
        }
        rememberStarredAddonChannel(trimmed)
        invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "toggle favorite channel")
    }

    suspend fun setFavoriteChannel(channelId: String, favorite: Boolean) {
        val trimmed = channelId.trim()
        if (trimmed.isEmpty()) return
        var changed = false
        editLocalIptvSettings { prefs ->
            val existing = decodeFavoriteChannels(prefs)
            val updated = favoriteChannelsWithMembership(existing, trimmed, favorite)
            if (updated != existing) {
                prefs[favoriteChannelsKey()] = gson.toJson(updated)
                changed = true
            }
        }
        if (changed) {
            rememberStarredAddonChannel(trimmed)
            invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "set favorite channel")
        }
    }

    /**
     * Reorders a channel within the favourites list.
     *
     * The stored order is the display order everywhere favourites are surfaced — the Live TV
     * favourites category and the home "Favorite TV" row both iterate this list — so moving an
     * entry here is what "move up" means to the user. [delta] is negative to move earlier.
     * No-ops when the channel is not a favourite or is already at the end it is moving toward.
     */
    suspend fun moveFavoriteChannel(channelId: String, delta: Int) {
        moveFavoriteChannelImpl(channelId, delta)
    }

    suspend fun loadSnapshot(
        forcePlaylistReload: Boolean = false,
        forceEpgReload: Boolean = false,
        allowNetworkEpgFetch: Boolean = false,
        allowBroadShortEpg: Boolean = true,
        onProgress: (IptvLoadProgress) -> Unit = {},
        onChannelsReady: suspend (List<IptvChannel>) -> Unit = {}
    ): IptvSnapshot =
        loadSnapshotImpl(forcePlaylistReload, forceEpgReload, allowNetworkEpgFetch, allowBroadShortEpg, onProgress, onChannelsReady)

    /**
     * Cache-only warmup used at app start.
     * Never performs network calls, so startup cannot get blocked by heavy playlists.
     */
    suspend fun warmupFromCacheOnly() {
        warmupFromCacheOnlyImpl()
    }

    /**
     * Returns the latest snapshot from memory/disk cache only.
     * Never performs network calls.
     */
    suspend fun getCachedSnapshotOrNull(): IptvSnapshot? =
        getCachedSnapshotOrNullImpl()

    fun isSnapshotStale(snapshot: IptvSnapshot): Boolean {
        val ageMs = System.currentTimeMillis() - snapshot.loadedAt.toEpochMilli()
        return ageMs > staleAfterMs
    }

    /** Age of cached EPG data in milliseconds, or Long.MAX_VALUE if no cache. */
    fun cachedEpgAgeMs(): Long {
        val at = cachedEpgAt
        return if (at <= 0L) Long.MAX_VALUE else System.currentTimeMillis() - at
    }

    /**
     * Non-blocking in-memory snapshot read. Returns null if in-memory cache is empty.
     * Unlike [getCachedSnapshotOrNull], this does NOT acquire [loadMutex] and does NOT
     * fall back to disk — it only reads volatile in-memory fields.
     * Use this when you need a fast, contention-free read (e.g., on navigation).
     */
    suspend fun getPagedStartupSnapshotOrNull(): IptvSnapshot? = withContext(Dispatchers.IO) {
        val config = observeConfig().first()
        val key = epgIndexKey(profileManager.getProfileIdSync(), config)
        // Never read another profile's active store while ownership is changing.
        if (key != currentEpgIndexKey) return@withContext null
        // Those are filtered by the add-ons of this profile; see useSavedAddonOnlyChannels.
        if (hasAddonChannelsOnly(config)) return@withContext null
        val channels = channelStore.loadStartupChannels(key, LargeIptvListChannelCount, LargeListMemoryChannelLimit)
        if (channels.isEmpty()) return@withContext null
        // This path skips the playlist parse, so bring back the guide address it declared.
        restoreDiscoveredEpgUrlsFromCache(config)
        IptvSnapshot(
            channels = channels, grouped = buildGroupedChannels(channels),
            favoriteChannels = observeFavoriteChannels().first(),
            favoriteGroups = observeFavoriteGroups().first(),
            hiddenGroups = observeHiddenGroups().first(),
            groupOrder = observeGroupOrder().first(), sortOrder = config.sortOrder,
            loadedAt = Instant.ofEpochMilli(channelStore.updatedAtMs(key)),
        )
    }

    suspend fun getMemoryCachedSnapshot(): IptvSnapshot? =
        getMemoryCachedSnapshotImpl()

    /**
     * Re-derive now/next from cached EPG program data without any network call.
     * Programs shift: if "now" has ended, "next" becomes "now", etc.
     * Updates cachedNowNext in place so subsequent reads via getCachedSnapshotOrNull()
     * return the re-derived data.
     * Returns updated nowNext map for the given channel IDs, or null if no cached data.
     */
    fun reDeriveCachedNowNext(channelIds: Set<String>): Map<String, IptvNowNext>? =
        reDeriveCachedNowNextImpl(channelIds)

    fun indexedGuideChannelCount(): Int = countIndexedGuideChannels()

    /** Read complete archive only for the opened channel, not every row on a large playlist. */
    fun indexedCatchupGuide(channelId: String): Map<String, IptvNowNext> {
        val key = currentEpgIndexKey
        if (key.isBlank() || channelId.isBlank()) return emptyMap()
        val indexed = try {
            epgIndex.loadNowNext(
                key, setOf(channelId), pastWindowMs = IptvGuideHistory.MAX_WINDOW_MS,
                recentProgramLimit = IptvGuideHistory.MAX_PROGRAMS,
            )
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            System.err.println("[EPG-Index] Failed to read archive: ${error.javaClass.simpleName}")
            emptyMap()
        }
        return indexed.also { guide ->
            guide.forEach { (id, value) -> cachedNowNext[id] = mergeCachedGuideSlice(cachedNowNext[id], value) }
        }
    }

    fun indexedGuideProgramCount(): Int = countIndexedGuidePrograms()

    // ── Paged channel access (Stage 2) ─────────────────────────────────────────
    // Backed by the SQLite channel store so the Live TV UI can page the channel
    // list per category/window instead of holding all (50k+) channels in memory.
    // Keyed by the active index key (set during loadSnapshot / cache ownership).

    fun pagedChannelsReady(): Boolean =
        currentEpgIndexKey.isNotBlank() && runCatching { channelStore.count(currentEpgIndexKey) }.getOrDefault(0) > 0

    fun pagedChannelCount(groupTitle: String?): Int =
        runCatching { channelStore.countForGroup(currentEpgIndexKey, groupTitle) }.getOrDefault(0)

    fun pagedChannelWindow(groupTitle: String?, offset: Int, limit: Int): List<IptvChannel> =
        runCatching { channelStore.windowForGroup(currentEpgIndexKey, groupTitle, offset, limit) }.getOrDefault(emptyList())

    fun pagedChannelCount(playlistId: String?, groupTitle: String?): Int =
        runCatching { channelStore.countForPlaylistGroup(currentEpgIndexKey, playlistId, groupTitle) }.getOrDefault(0)

    fun pagedChannelWindow(
        playlistId: String?,
        groupTitle: String?,
        offset: Int,
        limit: Int,
        excludedGroups: Set<String> = emptySet(),
        hideMergedCopies: Boolean = false,
    ): List<IptvChannel> =
        runCatching {
            channelStore.windowForPlaylistGroup(currentEpgIndexKey, playlistId, groupTitle, offset, limit, excludedGroups, hideMergedCopies)
        }.getOrDefault(emptyList())

    /** Rows hidden in the merged "All channels" list because an earlier source has the channel. */
    fun pagedMergedCopyCount(): Int =
        runCatching { channelStore.mergedCopyCount(currentEpgIndexKey) }.getOrDefault(0)

    /**
     * Number of channels in the paged store.
     *
     * Cached per store key. The uncached version ran a `COUNT(*)` over a 90MB
     * SQLite database, and callers ask this on the main thread on every focus
     * change (via TvViewModel.isActiveLargeIptvList). Under sustained d-pad
     * navigation those queries queued on the connection pool until the main
     * thread blocked past the ANR threshold and Android killed the app —
     * captured on device: "Waited 10010ms for KeyEvent", main thread parked in
     * SQLiteConnectionPool.waitForConnection under IptvChannelStore.count.
     *
     * The count only changes when the store is rewritten, so [invalidatePagedChannelStoreCount]
     * clears it there.
     */
    fun pagedChannelStoreCount(): Int {
        val key = currentEpgIndexKey
        cachedPagedChannelStoreCount?.let { (cachedKey, cachedCount) ->
            if (cachedKey == key) return cachedCount
        }
        val count = runCatching { channelStore.count(key) }.getOrDefault(0)
        cachedPagedChannelStoreCount = key to count
        return count
    }

    /** Stable revision for the active paged channel snapshot. */
    fun pagedChannelStoreUpdatedAtMs(): Long =
        runCatching { channelStore.updatedAtMs(currentEpgIndexKey) }.getOrDefault(0L)

    /** Drop the cached channel count after the paged store changes. */
    fun invalidatePagedChannelStoreCount() {
        cachedPagedChannelStoreCount = null
    }

    fun pagedChannelGroupCounts(): List<Pair<String, Int>> =
        runCatching { channelStore.groupCounts(currentEpgIndexKey) }.getOrDefault(emptyList())

    fun pagedPlaylistGroupCounts(): List<Triple<String, String, Int>> =
        runCatching { channelStore.playlistGroupCounts(currentEpgIndexKey) }.getOrDefault(emptyList())

    fun visitStoredChannelLabels(playlistId: String?, visitor: (String, String, String) -> Unit) =
        channelStore.visitLabels(currentEpgIndexKey, playlistId, visitor)

    fun cachedGuideChannelIds(startMs: Long, endMs: Long): Set<String> =
        epgIndex.channelIdsInWindow(currentEpgIndexKey, startMs, endMs)

    fun visitCachedGuideWindow(channelIds: Set<String>, startMs: Long, endMs: Long,
        visitor: (String, IptvProgram) -> Unit) =
        epgIndex.visitWindow(currentEpgIndexKey, channelIds, startMs, endMs, visitor)

    /**
     * Cached guide programmes whose title contains one of [patterns] (SQL LIKE), with their
     * channels. Reads only the on-disk guide and channel index; no network. Empty when no IPTV source or guide is set up. Channels from
     * hidden and PIN-locked groups are included: the caller has to filter them.
     */
    suspend fun findCachedGuideProgramsByTitle(
        patterns: List<String>,
        startMs: Long,
        endMs: Long,
    ): List<Pair<IptvChannel, IptvProgram>> =
        findCachedGuideProgramsByTitleImpl(patterns, startMs, endMs)

    fun pagedChannelsByIds(ids: Collection<String>): List<IptvChannel> =
        runCatching { channelStore.getByIds(currentEpgIndexKey, ids) }.getOrDefault(emptyList())

    fun pagedChannelIndexOf(groupTitle: String?, channelId: String): Int =
        runCatching { channelStore.indexOfId(currentEpgIndexKey, groupTitle, channelId) }.getOrDefault(-1)

    fun pagedChannelIndexOf(playlistId: String?, groupTitle: String?, channelId: String): Int =
        runCatching {
            channelStore.indexOfId(currentEpgIndexKey, playlistId, groupTitle, channelId)
        }.getOrDefault(-1)

    fun pagedSearchChannels(query: String, limit: Int): List<IptvChannel> {
        val found = runCatching { channelStore.search(currentEpgIndexKey, query, limit) }.getOrDefault(emptyList())
        // The store knows the playlist's names only.
        val wanted = query.trim().ifEmpty { return found }
        val renamed = IptvChannelEdits.names.filterValues { it.contains(wanted, ignoreCase = true) }.keys.take(limit)
        if (renamed.isEmpty()) return found
        return (pagedChannelsByIds(renamed) + found).distinctBy { it.id }
    }

    fun pagedChannelVariants(targetId: String?): List<IptvChannel> =
        channelStore.findChannelVariants(currentEpgIndexKey, targetId)

    fun indexedGuideWindow(
        channelIds: Set<String>,
        startMs: Long,
        endMs: Long
    ): Map<String, IptvNowNext> =
        indexedGuideWindowImpl(channelIds, startMs, endMs)

    /**
     * Refreshes short Xtream EPG data for the specified channel IDs.
     *
     * Updates the repository's in-memory `cachedNowNext` entries for channels that have Xtream stream identifiers.
     *
     * @return A map of channel ID to `IptvNowNext` containing the updated EPG entries for those channels, or `null` if Xtream credentials are not available or no EPG data was retrieved.
     */
    suspend fun refreshEpgForChannels(
        channelIds: Set<String>,
        maxChannels: Int = startupShortEpgChannelLimit,
        preferFullCatchupHistory: Boolean = false
    ): Map<String, IptvNowNext>? =
        refreshEpgForChannelsImpl(channelIds, maxChannels, preferFullCatchupHistory)

    suspend fun prefetchFreshStartupData() {
        prefetchFreshStartupDataImpl()
    }

    fun invalidateCache() {
        invalidateCacheImpl()
    }

    /**
     * Hard reset of every IPTV-side cache: in-memory state, resolver memory,
     * persisted resolver SharedPrefs, persisted movie-source cache, and the
     * on-disk Xtream VOD/series/category catalogs. Use this when the user
     * explicitly asks for a full refresh — the next resolve will go all the
     * way back to the provider.
     *
     * Unlike [invalidateCache], this also deletes the disk catalogs so that
     * [warmVodCachesIfPossible] is guaranteed to re-fetch from network.
     */
    suspend fun purgeAllIptvSourceCaches(preserveLiveSnapshot: Boolean = false) {
        purgeAllIptvSourceCachesImpl(preserveLiveSnapshot)
    }

    suspend fun exportCloudConfigForProfile(profileId: String): IptvCloudProfileState =
        exportCloudConfigForProfileImpl(profileId)

    suspend fun importCloudConfigForProfile(
        profileId: String,
        state: IptvCloudProfileState,
        incomingFieldTimestamps: org.json.JSONObject? = null,
    ): Boolean =
        importCloudConfigForProfileImpl(profileId, state, incomingFieldTimestamps)

    fun completedFullGuideAgeMs(): Long {
        val key = currentEpgIndexKey
        if (key.isBlank()) return Long.MAX_VALUE
        val completedAt = runCatching { epgIndex.fullRefreshAtMs(key) }.getOrDefault(0L)
        return if (completedAt > 0L) (System.currentTimeMillis() - completedAt).coerceAtLeast(0L) else Long.MAX_VALUE
    }

    /** Time since an XMLTV load for a list of up to 10,000 channels last parsed nothing. */
    fun smallListXmltvFailureAgeMs(): Long {
        val at = smallListXmltvFailedAt
        return if (at > 0L) (System.currentTimeMillis() - at).coerceAtLeast(0L) else Long.MAX_VALUE
    }

    /**
     * Playlist id -> the backup server this session plays from. Memory only: the main
     * URL is tried again on the next app start and on every successful main-server load.
     */
    internal val activeSourceUrls = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Portal id -> the backup address this session uses; absent while the main one works. */
    internal val stalkerServersInUse = java.util.concurrent.ConcurrentHashMap<String, StalkerServer>()

    /** Tries a source from the form before it is saved. */
    suspend fun testSource(draft: IptvSourceDraft): IptvSourceTestResult = testSourceImpl(draft)

    /** [url] moved onto the server [channel]'s source currently plays from (main unless it failed). */
    suspend fun applySourceFailover(channel: IptvChannel, url: String): String {
        if (channel.id.startsWith("stalker:")) return onStalkerServerInUse(channel, url)
        if (activeSourceUrls.isEmpty()) return url
        val playlist = playlistForChannel(observeConfig().first(), channel.id) ?: return url
        val target = activeSourceUrls[playlist.id] ?: return url
        val candidates = IptvSourceFailover.candidates(playlist.m3uUrl, playlist.backupUrls)
        if (target !in candidates) {
            activeSourceUrls.remove(playlist.id)
            return url
        }
        return IptvSourceFailover.rewrite(url, candidates, target) ?: url
    }

    /** Servers [channel]'s source can play from; 0 or 1 means there is nothing to switch to. */
    suspend fun sourceServerCount(channel: IptvChannel): Int {
        stalkerServerCount(channel)?.let { return it }
        val playlist = playlistForChannel(observeConfig().first(), channel.id) ?: return 0
        return IptvSourceFailover.candidates(playlist.m3uUrl, playlist.backupUrls).size
    }

    /**
     * After playback failed on every retry: moves [channel]'s source to its next server
     * (wrapping back to the main URL). False when the source has no backup URLs.
     */
    suspend fun switchToNextSourceServer(channel: IptvChannel): Boolean {
        if (channel.id.startsWith("stalker:")) return switchToNextStalkerServer(channel)
        val playlist = playlistForChannel(observeConfig().first(), channel.id) ?: return false
        val candidates = IptvSourceFailover.candidates(playlist.m3uUrl, playlist.backupUrls)
        // A stream on a host the source does not list (a CDN) cannot be moved.
        if (IptvSourceFailover.rewrite(channel.streamUrl, candidates, candidates.first()) == null) return false
        val next = IptvSourceFailover.next(candidates, activeSourceUrls[playlist.id] ?: candidates.firstOrNull())
            ?: return false
        if (next == candidates.first()) activeSourceUrls.remove(playlist.id) else activeSourceUrls[playlist.id] = next
        System.err.println("IptvRepository: playback for ${playlist.id} moved to server ${candidates.indexOf(next)}")
        return true
    }

    data class VodCatalogSeed(
        val mediaType: MediaType,
        val tmdbId: Int?,
        val imdbId: String?,
        val title: String,
        val year: Int?,
        val categoryId: String?,
        val addedEpochSec: Long
    )

    suspend fun findMovieVodSource(
        title: String,
        year: Int?,
        imdbId: String? = null,
        tmdbId: Int? = null,
        allowNetwork: Boolean = true
    ): StreamSource? = findMovieVodSources(
        title = title,
        year = year,
        imdbId = imdbId,
        tmdbId = tmdbId,
        allowNetwork = allowNetwork
    ).firstOrNull()

    /**
     * Whether a source search would ask any IPTV provider at all.
     *
     * Same three conditions [findMovieVodSources] and its series counterpart
     * start from - the VOD search switch, a playlist left on for movies or
     * shows, a Stalker portal left on for either - so a caller can tell "this
     * user has no provider" from "the providers found nothing" without paying
     * for a lookup. The details screen needs exactly that distinction: it used
     * to tell every IPTV-only user to go install a streaming addon whenever a
     * search came back empty.
     */
    suspend fun hasVodSearchProviders(allowedProviderIds: Set<String>? = null): Boolean = withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext false
        hasVodSearchProviders(observeConfig().first(), allowedProviderIds)
    }

    /** The part of [hasVodSearchProviders] that depends only on the config. */
    internal fun hasVodSearchProviders(config: IptvConfig, allowedProviderIds: Set<String>? = null): Boolean {
        val enabled = streamProviderConfig(config, allowedProviderIds)
        return xtreamCredentialsForVodImport(enabled).isNotEmpty() ||
            xtreamCredentialsForSeriesImport(enabled).isNotEmpty() ||
            activeStalkerVodPortals(enabled).isNotEmpty() ||
            activeStalkerSeriesPortals(enabled).isNotEmpty()
    }

    suspend fun findMovieVodSources(
        title: String,
        year: Int?,
        imdbId: String? = null,
        tmdbId: Int? = null,
        allowNetwork: Boolean = true,
        originalTitle: String? = null,
        allowedProviderIds: Set<String>? = null
    ): List<StreamSource> =
        findMovieVodSourcesImpl(title, year, imdbId, tmdbId, allowNetwork, originalTitle, allowedProviderIds)

    // ── Manual VOD links (#1218) ────────────────────────────────────────────

    private val manualVodLinkPrefs by lazy {
        context.getSharedPreferences("iptv_manual_vod_links_v1", Context.MODE_PRIVATE)
    }

    /** The playlist entries the user linked to this title by hand, newest first. */
    fun manualVodLinks(isSeries: Boolean, tmdbId: Int?, imdbId: String?): List<IptvManualVodLink> {
        val key = manualVodLinkKey(isSeries, tmdbId, imdbId) ?: return emptyList()
        return IptvManualVodMatch.decode(gson, manualVodLinkPrefs.getString(key, null))
            .filter { it.isSeries == isSeries }
    }

    /**
     * Remembers [hit] as the playlist entry for this title. Returns false when
     * the title has no TMDB or IMDb id to store the choice under.
     */
    suspend fun saveManualVodLink(
        isSeries: Boolean,
        tmdbId: Int?,
        imdbId: String?,
        hit: IptvVodSearchHit
    ): Boolean = withContext(Dispatchers.IO) {
        val key = manualVodLinkKey(isSeries, tmdbId, imdbId) ?: return@withContext false
        val link = IptvManualVodLink(
            sourceId = hit.sourceId,
            isSeries = isSeries,
            itemId = hit.itemId,
            name = hit.name,
            containerExtension = hit.containerExtension,
            savedAtMs = System.currentTimeMillis()
        )
        val updated = IptvManualVodMatch.withLink(manualVodLinks(isSeries, tmdbId, imdbId), link)
        manualVodLinkPrefs.edit().putString(key, IptvManualVodMatch.encode(gson, updated)).apply()
        true
    }

    /** Forgets every manual link for this title. */
    suspend fun clearManualVodLinks(isSeries: Boolean, tmdbId: Int?, imdbId: String?) {
        withContext(Dispatchers.IO) {
            val key = manualVodLinkKey(isSeries, tmdbId, imdbId) ?: return@withContext
            manualVodLinkPrefs.edit().remove(key).apply()
        }
    }

    /** True when at least one Xtream playlist can be searched by hand for this kind of title. */
    suspend fun hasXtreamVodSearchProviders(
        isSeries: Boolean,
        allowedProviderIds: Set<String>? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext false
        val config = streamProviderConfig(observeConfig().first(), allowedProviderIds)
        if (isSeries) xtreamProvidersForSeriesImport(config).isNotEmpty()
        else xtreamProvidersForVodImport(config).isNotEmpty()
    }

    /**
     * Searches the movie (or series) catalogue of every Xtream playlist for
     * [query]. Uses the catalogue the automatic lookup already downloads and
     * caches, so a search costs no extra request when that cache is warm.
     */
    suspend fun searchXtreamVod(
        query: String,
        isSeries: Boolean,
        allowedProviderIds: Set<String>? = null
    ): List<IptvVodSearchHit> =
        searchXtreamVodImpl(query, isSeries, allowedProviderIds)

    /**
     * The playable sources of a search hit for this title, so the picker can
     * offer them the moment the user links it. Movies give one source; a series
     * gives the variants of [season]/[episode] in that series.
     */
    suspend fun sourcesForManualHit(
        hit: IptvVodSearchHit,
        season: Int? = null,
        episode: Int? = null
    ): List<StreamSource> =
        sourcesForManualHitImpl(hit, season, episode)

    /**
     * Stable, secret-free identity of a portal. Used as the cache fingerprint,
     * so a portal that gets re-pointed at another server or MAC drops its own
     * cached matches without touching any other source.
     */
    /**
     * What the settings screen knows about one portal's categories.
     *
     * [loaded] separates the two states an empty list used to blur together:
     * false is "this portal has not been asked yet", true is "it was asked and
     * reported nothing". Only the second one may be shown as "this portal has
     * no categories" - the first is a screen opened before the first channel
     * load finished, and saying the wrong one sends the user hunting for a
     * setting that is merely not there yet.
     */
    data class StalkerCategorySnapshot(
        val categories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>,
        val loaded: Boolean
    )

    /**
     * The stored categories of one Stalker portal, for the settings screen.
     *
     * Cached lists open without a network request. Missing lists use a fresh
     * session rather than depending on live TV being enabled or already loaded.
     */
    suspend fun stalkerCategories(
        portalId: String,
        kind: StalkerCatalogKind
    ): StalkerCategorySnapshot {
        val trimmedId = portalId.trim()
        val missing = StalkerCategorySnapshot(emptyList(), loaded = false)
        if (trimmedId.isEmpty()) return missing
        return withContext(Dispatchers.IO) {
            val config = observeConfig().first()
            // Every configured portal, not only the enabled ones: the settings
            // screen is exactly where a portal that is currently switched off
            // gets prepared for being switched on again.
            val portal = config.stalkerPortals.firstOrNull { it.id == trimmedId }
                ?: return@withContext missing
            if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return@withContext missing
            loadStalkerCategories(portal, kind)
        }
    }

    /**
     * Whether the categories page offers the movies and series tabs for this
     * source: every Stalker portal, and a playlist that carries an Xtream login
     * (#1202). A plain M3U has no VOD catalog to choose from.
     */
    suspend fun hasCatalogCategoryTabs(sourceId: String): Boolean = withContext(Dispatchers.IO) {
        val trimmedId = sourceId.trim()
        if (trimmedId.isEmpty()) return@withContext false
        val config = observeConfig().first()
        if (config.stalkerPortals.any { it.id == trimmedId }) return@withContext true
        config.playlists.firstOrNull { it.id == trimmedId }?.let { resolveXtreamCredentials(it) } != null
    }

    /**
     * Movie or series categories of one source for the settings screen: the
     * Stalker portal's stored list, or the Xtream playlist's
     * get_vod_categories / get_series_categories (cached like the catalog).
     */
    suspend fun catalogCategories(sourceId: String, kind: StalkerCatalogKind): StalkerCategorySnapshot =
        catalogCategoriesImpl(sourceId, kind)

    /**
     * Turns the `stalker_vod://` placeholder of a matched movie into a playable
     * URL. Called from [StreamRepository.resolveStreamForPlayback] the moment
     * playback starts - never while a source list is being built.
     */
    suspend fun resolveStalkerVodStreamUrl(markerUrl: String): String? {
        val target = StalkerVodLink.parseMarker(markerUrl) ?: return null
        val config = observeConfig().first()
        // No "fall back to the first portal" here: the marker always carries the
        // portal it came from, and guessing would resolve against a stranger.
        val portal = config.stalkerPortals.firstOrNull { it.id == target.portalId } ?: return null
        if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return null
        val api = getOrCreateStalkerApi(portal) ?: return null
        // For an episode the season cmd goes out unchanged and the episode
        // number rides along as `series` - that parameter is the only thing
        // that distinguishes one episode of a season from another.
        val resolved = api.resolveVodStreamUrl(target.cmd, target.series)
        System.err.println(
            "[Stalker-VOD] create_link portal=${target.portalId} " +
                "series=${target.series ?: "-"} resolved=${!resolved.isNullOrBlank()}"
        )
        return resolved
    }

    suspend fun findEpisodeVodSource(
        title: String,
        season: Int,
        episode: Int,
        imdbId: String? = null,
        tmdbId: Int? = null,
        allowNetwork: Boolean = true
    ): StreamSource? = findEpisodeVodSources(
        title = title,
        season = season,
        episode = episode,
        imdbId = imdbId,
        tmdbId = tmdbId,
        allowNetwork = allowNetwork
    ).firstOrNull()

    suspend fun findEpisodeVodSources(
        title: String,
        season: Int,
        episode: Int,
        imdbId: String? = null,
        tmdbId: Int? = null,
        allowNetwork: Boolean = true,
        originalTitle: String? = null,
        onSources: (List<StreamSource>) -> Unit = {},
        allowedProviderIds: Set<String>? = null
    ): List<StreamSource> =
        findEpisodeVodSourcesImpl(title, season, episode, imdbId, tmdbId, allowNetwork, originalTitle, onSources, allowedProviderIds)

    /**
     * Background pre-warm for every configured VOD provider, called from the
     * home, TV and settings screens so the first movie lookup after start-up is
     * not the one that pays for the cold caches.
     *
     * Stalker has no catalog to pre-download - its searches run server-side -
     * but the portal handshake does probe up to five base paths before the
     * first request succeeds, so that is what gets warmed here. A new source
     * that skips this path still works, it just silently loses the head start
     * this function exists for.
     */
    suspend fun warmVodCachesIfPossible() {
        warmVodCachesIfPossibleImpl()
    }

    suspend fun prefetchEpisodeVodResolution(
        title: String,
        season: Int,
        episode: Int,
        imdbId: String? = null,
        tmdbId: Int? = null,
        originalTitle: String? = null
    ) {
        prefetchEpisodeVodResolutionImpl(title, season, episode, imdbId, tmdbId, originalTitle)
    }

    suspend fun prefetchSeriesInfoForShow(
        title: String,
        imdbId: String? = null,
        tmdbId: Int? = null,
        originalTitle: String? = null
    ) {
        prefetchSeriesInfoForShowImpl(title, imdbId, tmdbId, originalTitle)
    }

    internal val vodDiskCacheType: Type by lazy {
        TypeToken.getParameterized(XtreamDiskCache::class.java, XtreamVodStream::class.java).type
    }
    internal val seriesDiskCacheType: Type by lazy {
        TypeToken.getParameterized(XtreamDiskCache::class.java, XtreamSeriesItem::class.java).type
    }

    internal val xtreamCategoryFallbackEmptyAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Guide addresses the active playlists declared themselves (`url-tvg`), not entered in settings. */
    fun playlistDeclaredEpgUrls(): List<String> = discoveredM3uEpgUrls.toList()

    internal fun JsonElement.toXtreamEpgListingOrNull(): XtreamEpgListing? =
        try {
            gson.fromJson(this, XtreamEpgListing::class.java)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }

    internal val xtreamServerZones = ConcurrentHashMap<String, ZoneId>()
    internal val xtreamServerZoneChecked = ConcurrentHashMap<String, Long>()

    internal fun hasProgramData(item: IptvNowNext?): Boolean {
        return item != null && (
            item.now != null ||
                item.next != null ||
                item.later != null ||
                item.upcoming.isNotEmpty() ||
                item.recent.isNotEmpty()
            )
    }

    /**
     * The large-list lookup of the last channel list, while that list is still alive.
     * Every XMLTV parse of a 50k-channel playlist rebuilt it from scratch (about a
     * second of regex work per parse on TV hardware, several times per guide load).
     */
    @Volatile
    internal var largeChannelKeyLookupCache: Pair<java.lang.ref.WeakReference<List<IptvChannel>>, java.lang.ref.SoftReference<Map<String, List<IptvChannel>>>>? = null

    internal fun IptvChannel.guideLookupKeys(): Set<String> {
        val out = LinkedHashSet<String>()
        guideKeyCandidates(epgId).forEach(out::add)
        guideKeyCandidates(tvgName).forEach(out::add)
        guideKeyCandidates(variantKey).forEach(out::add)
        return out
    }

    /** Source signature -> stored key, resolved once per process (see [IptvSourceStorage]). */
    internal val sharedSourceKeys = java.util.concurrent.ConcurrentHashMap<String, String>()

    internal val storageMaintenanceMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Deletes copies of channel lists and guides that no profile uses any more (other profiles'
     * duplicates, sources not refreshed for two weeks, recordings without an entry) and gives
     * the freed space back to the file system. At most once a day unless [force].
     */
    suspend fun runStorageMaintenance(force: Boolean = false): Unit =
        runStorageMaintenanceImpl(force)

    /** On-disk size of the TV guide database. */
    fun guideStorageBytes(): Long = runCatching { epgIndex.fileBytes() }.getOrDefault(0L)

    /** On-disk size of stored channel lists and IPTV catalogue caches. */
    fun channelStorageBytes(): Long =
        runCatching { channelStore.fileBytes() }.getOrDefault(0L) +
            directoryBytes(File(context.filesDir, "iptv_cache")) +
            directoryBytes(File(context.filesDir, "xtream_vod_disk_cache"))

    /** Deletes all guide data; Live TV downloads the guide again on its next visit. */
    suspend fun clearGuideStorage(): Unit = withContext(Dispatchers.IO) {
        storageMaintenanceMutex.withLock {
            runCatching { epgIndex.clearAll() }
            invalidateCache()
        }
    }

    /** Deletes stored channel lists and catalogue caches; Live TV loads them again on its next visit. */
    suspend fun clearChannelStorage(): Unit = withContext(Dispatchers.IO) {
        storageMaintenanceMutex.withLock {
            runCatching { channelStore.clearAll() }
            invalidatePagedChannelStoreCount()
            File(context.filesDir, "iptv_cache").listFiles()?.forEach { runCatching { it.delete() } }
            File(context.filesDir, "xtream_vod_disk_cache").listFiles()?.forEach { runCatching { it.delete() } }
            invalidateCache()
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // IPTV source-cache + language-scoped catalog index
    // (kept as a single contiguous region for easy rebase.)
    // ════════════════════════════════════════════════════════════════════════

    // ── Public types: VOD/series categories ─────────────────────────────────

    data class XtreamVodCategoryInfo(
        val categoryId: String,
        val categoryName: String
    )

    data class XtreamSeriesCategoryInfo(
        val categoryId: String,
        val categoryName: String
    )

    @Volatile
    internal var cachedXtreamVodCategories: List<XtreamVodCategoryWire> = emptyList()
    @Volatile
    internal var cachedXtreamSeriesCategories: List<XtreamSeriesCategoryWire> = emptyList()
    @Volatile
    internal var xtreamVodCategoriesLoadedAtMs: Long = 0L
    @Volatile
    internal var xtreamVodCategoriesOwner: String? = null
    @Volatile
    internal var xtreamSeriesCategoriesLoadedAtMs: Long = 0L
    @Volatile
    internal var xtreamSeriesCategoriesOwner: String? = null

    internal val vodCategoriesDiskCacheType: Type by lazy {
        TypeToken.getParameterized(XtreamDiskCache::class.java, XtreamVodCategoryWire::class.java).type
    }
    internal val seriesCategoriesDiskCacheType: Type by lazy {
        TypeToken.getParameterized(XtreamDiskCache::class.java, XtreamSeriesCategoryWire::class.java).type
    }

    suspend fun getVodCategories(): List<XtreamVodCategoryInfo> {
        val config = observeConfig().first()
        val creds = xtreamCredentialsForVodImport(config).firstOrNull() ?: return emptyList()
        return loadXtreamVodCategoriesInternal(creds, allowNetwork = true)
            .mapNotNull { it.toInfoOrNull() }
    }

    suspend fun getCachedVodCategories(): List<XtreamVodCategoryInfo> {
        val config = observeConfig().first()
        val creds = xtreamCredentialsForVodImport(config).firstOrNull() ?: return emptyList()
        return loadXtreamVodCategoriesInternal(creds, allowNetwork = false)
            .mapNotNull { it.toInfoOrNull() }
    }

    suspend fun getSeriesCategories(): List<XtreamSeriesCategoryInfo> {
        val config = observeConfig().first()
        val creds = xtreamCredentialsForSeriesImport(config).firstOrNull() ?: return emptyList()
        return loadXtreamSeriesCategoriesInternal(creds, allowNetwork = true)
            .mapNotNull { it.toInfoOrNull() }
    }

    suspend fun getCachedSeriesCategories(): List<XtreamSeriesCategoryInfo> {
        val config = observeConfig().first()
        val creds = xtreamCredentialsForSeriesImport(config).firstOrNull() ?: return emptyList()
        return loadXtreamSeriesCategoriesInternal(creds, allowNetwork = false)
            .mapNotNull { it.toInfoOrNull() }
    }

    /**
     * Returns recently added Xtream VOD movies and/or series as lightweight catalog seeds
     * for on-device client delegation (`vod:recent`, `vod:categories`).
     */
    suspend fun getDelegatedVodCatalogSeeds(
        mediaType: MediaType? = null,
        categoryFilter: String? = null,
        allowNetwork: Boolean = true
    ): List<VodCatalogSeed> =
        getDelegatedVodCatalogSeedsImpl(mediaType, categoryFilter, allowNetwork)

    // ── Library: browse one IPTV source's VOD (#1176) ──────────────────────

    /** One IPTV source's movies or series, shown as its own library next to the home servers. */
    data class VodLibrary(val sourceId: String, val name: String, val mediaType: MediaType)

    data class VodLibraryCategory(val id: String, val name: String)

    /** [nextPage] is null when the source has nothing after this page. */
    data class VodLibraryPage(val seeds: List<VodCatalogSeed>, val nextPage: Int?, val total: Int?)

    /**
     * The sources whose VOD the Library can browse: Xtream playlists (also an
     * M3U link that carries an Xtream login) and Stalker portals, each split in
     * movies and series as the user left them switched on. Empty while IPTV VOD
     * is switched off, because playback from Details would find no IPTV source.
     */
    fun observeVodLibraries(): Flow<List<VodLibrary>> =
        combine(observeConfig(), observeVodSearchEnabled()) { config, enabled ->
            if (enabled) vodLibrariesOf(config) else emptyList()
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** The source's own categories, in the provider's order. */
    suspend fun vodLibraryCategories(sourceId: String, mediaType: MediaType): List<VodLibraryCategory> =
        vodLibraryCategoriesImpl(sourceId, mediaType)

    /**
     * One page of a source's titles as catalog seeds, newest first.
     * [categoryId] null means every category. [page] starts at 1.
     */
    suspend fun vodLibraryPage(
        sourceId: String,
        mediaType: MediaType,
        categoryId: String?,
        query: String,
        page: Int,
        pageSize: Int = VOD_LIBRARY_PAGE_SIZE
    ): VodLibraryPage =
        vodLibraryPageImpl(sourceId, mediaType, categoryId, query, page, pageSize)

    /**
     * Checks whether a title is present in the profile's connected Xtream VOD / Series catalogs.
     */
    suspend fun hasVodMatch(
        mediaType: MediaType,
        tmdbId: Int?,
        imdbId: String?,
        title: String,
        year: Int? = null
    ): Boolean =
        hasVodMatchImpl(mediaType, tmdbId, imdbId, title, year)

    @Volatile
    internal var cachedVodIdIndex: VodIdIndex? = null

    @Volatile
    internal var cachedVodIndex: VodCatalogIndex? = null

    internal val iptvMovieSourcePrefs by lazy {
        context.getSharedPreferences("iptv_movie_source_cache_v1", Context.MODE_PRIVATE)
    }

    internal val iptvMovieSourceMemory = object : LinkedHashMap<String, CachedIptvMovieSources>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedIptvMovieSources>?): Boolean {
            return size > 256
        }
    }
    internal val iptvMovieSourceLock = Any()

    @Volatile
    internal var iptvMovieSourceCacheHydrated = false

    @Volatile
    internal var cachedProfileIdHashPair: Pair<String, String>? = null
    internal val iptvCacheScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )
    @Volatile
    internal var iptvMovieSourcePersistJob: kotlinx.coroutines.Job? = null
    internal val iptvPersistLock = Any()

    // ════════════════════════════════════════════════════════════════════════

    private companion object {
        val NON_ALPHA_NUM_REGEX_INLINE = Regex("[^a-z0-9]")
    }
}
