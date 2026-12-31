package com.arflix.tv.ui.screens.tv

import com.arflix.tv.network.withIptvProviderRequestGuard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.IptvSnapshot
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.AddonLiveChannels
import com.arflix.tv.data.repository.IptvConfig
import com.arflix.tv.ui.screens.tv.live.LiveTvGuideSources
import com.arflix.tv.ui.screens.tv.live.runEpgLookupWithTimeout
import com.arflix.tv.data.repository.IptvPlaybackTarget
import com.arflix.tv.data.repository.IptvPlaybackUrlResolver
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.IptvTvArrangement
import com.arflix.tv.data.repository.IptvTvSessionState
import com.arflix.tv.data.repository.StalkerPortalSupport
import com.arflix.tv.ui.screens.tv.live.epgChannelAllowsVodSearch
import com.arflix.tv.ui.screens.tv.live.selectConfidentEpgVodMatch
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.IPTV_EPG_VOD_ACTIONS_ENABLED_KEY
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.util.appString
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import com.arflix.tv.ui.screens.tv.live.SportsBroadcasterIndex
import com.arflix.tv.ui.screens.tv.live.SportsBroadcasterIndexKey
import com.arflix.tv.util.uiText
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject


private object TvViewModelRegexes {
    val NON_ALPHANUMERIC_REGEX = Regex("""[^a-z0-9]+""")
}

internal const val FAVORITES_GROUP_NAME = "My Favorites"
/** How long a create_link address stays reusable before it is fetched again. */
private const val StalkerStreamCacheTtlMs = 60_000L
private const val StartupAddonPrefetchLimit = 6
private const val EpgLoadingStateLimit = 800
private const val EpgAttemptedStateLimit = 2_400
private const val LargeIptvListChannelCount = 10_000
private const val StandardPriorityEpgLimit = 3_200
private const val BackgroundShortEpgWarmupLimit = 24
private const val LargeListPriorityCacheLimit = 360
private const val LargeListFocusedNetworkEpgLimit = 24
private const val LargeListFavoriteEpgPasses = 12
private const val LargeListFavoritePrefetchLookahead = 28
private const val RichCatchupRecentTarget = 6
private const val CatchupHistoryWindowMs = 48L * 60L * 60_000L
private const val RichCatchupRefreshThrottleMs = 45_000L
private const val CurrentChannelEpgRefreshThrottleMs = 12_000L
private const val EpgVodLookupTimeoutMs = 2_500L
private const val LargeListCompleteGuideCoverageTarget = 0.75f
private const val PlaybackEpgBackfillResumeDelayMs = 90_000L
private const val LargeListCompleteEpgBackfillStartupDelayMs = 180_000L
private const val ListRefreshStartupDelayMs = 20_000L
private const val LargeListRefreshStartupDelayMs = 60_000L
private const val ListRefreshCheckMs = 60 * 60_000L

data class TvUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    /** Non-fatal guide notice from the last load (e.g. EPG unavailable). */
    val epgWarning: String? = null,
    val loadingMessage: String? = null,
    val loadingPercent: Int = 0,
    val config: IptvConfig = IptvConfig(),
    val snapshot: IptvSnapshot = IptvSnapshot(),
    val channelLookup: Map<String, IptvChannel> = emptyMap(),
    val groups: List<String> = emptyList(),
    val channelsByGroup: Map<String, List<IptvChannel>> = emptyMap(),
    val tvSession: IptvTvSessionState = IptvTvSessionState(),
    val iptvPreferencesLoaded: Boolean = false,
    val tvSessionLoaded: Boolean = false,
    val lockedGroups: List<String> = emptyList(),
    val favoritesOnly: Boolean = false,
    val query: String = "",
    val epgLoadingChannelIds: Set<String> = emptySet(),
    val epgAttemptedChannelIds: Set<String> = emptySet(),
    val epgBackfillInProgress: Boolean = false,
    val epgVodActionsEnabled: Boolean = true,
) {
    val isConfigured: Boolean get() =
        config.addonSources.isNotEmpty() ||
        config.m3uUrl.isNotBlank() ||
            config.stalkerPortals.any { it.enabled && it.portalUrl.isNotBlank() } ||
            config.playlists.any { it.enabled && it.m3uUrl.isNotBlank() }

    val hasPotentialGuideSource: Boolean get() = config.hasConfiguredEpgSource()

    /** There is a source, but none of its channels are in yet. */
    val awaitsChannels: Boolean get() = isConfigured && error == null && snapshot.channels.isEmpty()
}

private data class IptvGroupPreferences(
    val hiddenGroups: List<String>,
    val groupOrder: List<String>,
    val lockedGroups: List<String>,
)

/** Its text follows the app language, so logging recognises the time-out by type. */
private class IptvLoadTimeoutException(message: String) : IllegalStateException(message)

@HiltViewModel
class TvViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val iptvRepository: IptvRepository,
    private val cloudSyncRepository: CloudSyncRepository,
    private val mediaRepository: com.arflix.tv.data.repository.MediaRepository,
    private val sportsRepository: com.arflix.tv.data.repository.SportsRepository,
    val sportsAddons: com.arflix.tv.data.repository.SportsAddonRepository,
    val sportsPreferences: com.arflix.tv.data.repository.SportsPreferencesRepository,
    private val profileManager: com.arflix.tv.data.repository.ProfileManager,
) : ViewModel() {

    suspend fun loadSportsGuideArtwork() = sportsRepository.loadGuideArtwork()

    /** The profile's "Default audio language" setting for live channels, or null for "Auto". */
    suspend fun preferredAudioLanguage(): String? = runCatching {
        val prefs = context.settingsDataStore.data.first()
        com.arflix.tv.ui.screens.tv.live.audioPreferenceLanguage(
            prefs[profileManager.profileStringKey("default_audio_language")]
        )
    }.getOrNull()

    /** The profile's "Default subtitle" setting for live channels (off when it cannot be read). */
    internal suspend fun liveSubtitleDefault(): com.arflix.tv.ui.screens.tv.live.LiveSubtitleDefault = runCatching {
        val prefs = context.settingsDataStore.data.first()
        com.arflix.tv.ui.screens.tv.live.liveSubtitleDefault(
            prefs[profileManager.profileStringKey("default_subtitle")]
        )
    }.getOrDefault(com.arflix.tv.ui.screens.tv.live.LiveSubtitleDefault.Off)

    /**
     * The language Live TV AI subtitles translate into when settings leave it to the profile: the
     * profile's default subtitle language, else the device language.
     */
    internal suspend fun liveAiSubsDefaultLanguage(): String =
        (liveSubtitleDefault() as? com.arflix.tv.ui.screens.tv.live.LiveSubtitleDefault.Language)?.code
            // The device language, in the same form as track languages ("iw" -> "he").
            ?: (com.arflix.tv.ui.screens.tv.live.liveSubtitleDefault(java.util.Locale.getDefault().language)
                as? com.arflix.tv.ui.screens.tv.live.LiveSubtitleDefault.Language)?.code
            ?: java.util.Locale.getDefault().language

    /** The dubs to offer for a live channel, into the profile's subtitle languages. */
    internal suspend fun liveDubbingSetups(): List<com.arflix.tv.ui.screens.player.dubbing.DubbingSetup> = runCatching {
        val prefs = context.settingsDataStore.data.first()
        com.arflix.tv.ui.screens.tv.live.dubbing.liveDubbingSetups(
            apiKey = com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs.read(prefs).apiKey,
            preferred = prefs[profileManager.profileStringKey("default_subtitle")].orEmpty(),
            secondary = prefs[profileManager.profileStringKey("secondary_subtitle")].orEmpty(),
            device = java.util.Locale.getDefault(),
        )
    }.getOrDefault(emptyList())

    /** The profile's subtitle look, read the same way the VOD player reads it. */
    internal suspend fun liveSubtitleStyle(): com.arflix.tv.ui.screens.tv.live.aisubs.LiveSubtitleStyle = runCatching {
        val prefs = context.settingsDataStore.data.first()
        val size = prefs[profileManager.profileStringKey("subtitle_size")] ?: "Medium"
        val offset = prefs[profileManager.profileStringKey("subtitle_offset")] ?: "Bottom"
        com.arflix.tv.ui.screens.tv.live.aisubs.LiveSubtitleStyle(
            sizePreference = size,
            sizePercent = com.arflix.tv.ui.screens.player.SubtitlePlacementPrefs.resolveSizePct(
                size, prefs[profileManager.profileIntKey("subtitle_size_pct")]
            ),
            verticalPercent = com.arflix.tv.ui.screens.player.SubtitlePlacementPrefs.resolveVerticalPct(
                offset, prefs[profileManager.profileIntKey("subtitle_vertical_pct")]
            ),
            color = prefs[profileManager.profileStringKey("subtitle_color")] ?: "White",
            style = prefs[profileManager.profileStringKey("subtitle_style")] ?: "Bold",
            outlineColor = prefs[profileManager.profileStringKey("subtitle_outline_color")]
                ?: com.arflix.tv.ui.screens.player.SubtitleEdgeStyle.DEFAULT_OUTLINE_COLOR,
            font = com.arflix.tv.ui.screens.player.SubtitleFontOption.fromPreference(
                prefs[profileManager.profileStringKey("subtitle_font")],
            ).preferenceValue,
        )
    }.getOrDefault(com.arflix.tv.ui.screens.tv.live.aisubs.LiveSubtitleStyle())

    suspend fun cachedSportsMetadata() = sportsRepository.cachedMetadata()
    internal var cachedSportsSchedule: com.arflix.tv.ui.screens.tv.live.SportsScanResult? = null
    internal var cachedSportsCatalogue: com.arflix.tv.ui.screens.tv.live.SportsScheduleSnapshot? = null
    private var sportsBroadcasterIndexLoad: Pair<SportsBroadcasterIndexKey, Deferred<SportsBroadcasterIndex>>? = null

    @androidx.annotation.MainThread
    internal suspend fun sportsBroadcasterIndex(key: SportsBroadcasterIndexKey): SportsBroadcasterIndex {
        // Metadata arrives incrementally. Cancelling a UI consumer must not
        // restart the same large playlist scan on every metadata update.
        val existing = sportsBroadcasterIndexLoad
        val job = if (existing?.first == key && !existing.second.isCancelled) existing.second else {
            existing?.second?.cancel()
            viewModelScope.async(com.arflix.tv.ui.screens.tv.live.LiveSportsWorkPolicy.broadcasterIndexDispatcher) {
                val context = currentCoroutineContext()
                SportsBroadcasterIndex.build(key) { visitor ->
                    iptvRepository.visitStoredChannelLabels(key.providerId.takeUnless { it == "all" }) { id, name, group ->
                        context.ensureActive()
                        visitor(id, name, group)
                    }
                }
            }.also { sportsBroadcasterIndexLoad = key to it }
        }
        return job.await()
    }
    private val sportsCatalogueDisk by lazy {
        // Internal UI model field names may change between signed builds.
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        com.arflix.tv.ui.screens.tv.live.SportsCatalogueDiskCache(java.io.File(context.cacheDir, "sports-catalogue-v2-$installedAt.json.gz"))
    }
    internal suspend fun restoreSportsCatalogue(key: com.arflix.tv.ui.screens.tv.live.SportsScheduleKey) =
        withContext(Dispatchers.IO) { sportsCatalogueDisk.read(key) }
    internal suspend fun saveSportsCatalogue(snapshot: com.arflix.tv.ui.screens.tv.live.SportsScheduleSnapshot) =
        withContext(Dispatchers.IO) {
            runCatching { sportsCatalogueDisk.write(snapshot) }
                .onFailure { System.err.println("[Sports-Cache] save failed: ${it.javaClass.simpleName}") }
            Unit
        }
    private val sportsAddonEventDisk by lazy {
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        com.arflix.tv.data.repository.SportsAddonEventDiskCache(java.io.File(context.cacheDir, "sports-addon-events-v1-$installedAt.json.gz"))
    }
    internal suspend fun restoreSportsAddonEvents(installations: Set<String>) =
        withContext(Dispatchers.IO) { sportsAddonEventDisk.read(installations) }
    internal suspend fun saveSportsAddonEvents(installations: Set<String>, events: List<com.arflix.tv.data.model.SportsAddonEvent>) =
        withContext(Dispatchers.IO) {
            runCatching { sportsAddonEventDisk.write(installations, events) }
                .onFailure { System.err.println("[Sports-AddonCache] save failed: ${it.javaClass.simpleName}") }
            Unit
        }
    suspend fun loadSportsMetadata() = sportsRepository.loadMetadata()
    suspend fun loadSportsMetadataDay(day: String) = sportsRepository.loadMetadataDay(day)
    suspend fun loadSportsGameDetails(id: String) = sportsRepository.loadGameDetails(id)
    suspend fun loadSportsAddonArtwork() = sportsRepository.loadAddonGuideArtwork()
    fun sportsClockFormat(profileId: String?) = context.settingsDataStore.data.map { prefs ->
        val key = profileId?.let { profileManager.profileStringKeyFor(it, "clock_format") } ?: profileManager.profileStringKey("clock_format")
        prefs[key] ?: "24h"
    }
    /** Rows the TV guide is divided into, or null for the fixed row height. */
    fun guideRowCount(profileId: String?) = context.settingsDataStore.data.map { prefs ->
        val key = profileId?.let { profileManager.profileStringKeyFor(it, "guide_row_count") } ?: profileManager.profileStringKey("guide_row_count")
        prefs[key]?.toIntOrNull()?.takeIf { it in 6..10 }
    }

    /**
     * Resolve an EPG title to a confident TMDB movie/series match.
     * Sports/news/shopping channel names are rejected before any metadata call,
     * and fuzzy first-result matches are not treated as VOD.
     */
    suspend fun findEpgVodMatch(
        title: String,
        description: String?,
        channelName: String,
        channelGroup: String,
    ): com.arflix.tv.data.model.MediaItem? {
        if (!epgChannelAllowsVodSearch(channelName, channelGroup)) return null
        val results = try {
            runEpgLookupWithTimeout(EpgVodLookupTimeoutMs) {
                mediaRepository.search(title)
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        return selectConfidentEpgVodMatch(title, results, description)
    }

    private val _uiState = MutableStateFlow(TvUiState())
    val uiState: StateFlow<TvUiState> = _uiState.asStateFlow()
    private var refreshJob: Job? = null
    private var epgRefreshJob: Job? = null
    private var warmVodJob: Job? = null
    private var pendingForcedReload: Boolean = false
    private var periodicEpgJob: Job? = null
    private var channelListRefreshJob: Job? = null
    private var iptvCloudSyncJob: Job? = null
    private var lastObservedConfigSignature: String? = null
    private var lastObservedAddonSourceIds: List<String>? = null
    @Volatile private var initialCacheLoadComplete: Boolean = false
    private var lastAutomaticEpgReloadAt: Long = 0L
    private var visibleEpgRefreshJob: Job? = null
    private var lastVisibleEpgRefreshKey: String? = null
    private var lastVisibleEpgRefreshAt: Long = 0L
    private val visibleEpgQueueLock = Any()
    private val pendingVisibleEpgChannelIds = LinkedHashSet<String>()
    private var pendingVisibleEpgSelectedChannelId: String? = null
    private var tvSessionSaveJob: Job? = null
    private var startupGuideWarmupKey: String? = null
    private var fullEpgWarmupJob: Job? = null
    private var lastFullEpgWarmupKey: String? = null
    private var completeEpgBackfillJob: Job? = null
    private var lastCompleteEpgBackfillKey: String? = null
    private var lastVisibleForcedCompleteEpgAt: Long = 0L
    private var lastCompleteEpgBackfillCompletedAt: Long = 0L
    private var liveTvPlaybackActive: Boolean = false
    private var deferredCompleteEpgBackfill: Boolean = false
    private val deferredCompleteEpgPriorityIds = LinkedHashSet<String>()
    private var deferredCompleteEpgBackfillJob: Job? = null
    private var preparedContentJob: Job? = null
    private var preparedContentRevision: Long = 0L
    // create_link hands out a *temporary* address (the portals that need it announce
    // `use_http_tmp_link` and sign the link with `nginx_secure_link`). Caching one
    // without an expiry meant returning to a channel replayed an address the portal had
    // long since retired, which surfaced as a channel that had just worked refusing to
    // start. Keep the cache — it still spares a round trip when a channel is re-entered
    // right away — but only for as long as such a link can be expected to live.
    private val resolvedStalkerStreamCache = LinkedHashMap<String, CachedStalkerStream>()
    private val iptvPlaybackUrlResolver by lazy {
        IptvPlaybackUrlResolver(
            OkHttpProvider.playbackClient.newBuilder()
                .withIptvProviderRequestGuard()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .writeTimeout(3, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
        )
    }
    private val catchupHistoryRefreshAt = LinkedHashMap<String, Long>()
    private val currentChannelEpgRefreshAt = LinkedHashMap<String, Long>()
    private val epgRefreshRequests = EpgRefreshRequests()

    private data class CachedStalkerStream(
        val url: String,
        val resolvedAtMs: Long,
    )

    private data class VisibleEpgDrain(
        val ids: List<String>,
        val selectedId: String?
    )

    /**
     * In-memory cache of the live-TV enriched channel list + category tree.
     * Persists across screen visits for the lifetime of the ViewModel (which
     * Hilt scopes to the nav backstack entry). Keeps the sub-second first
     * paint when returning to the TV screen — the costly enrichment of 52k
     * channels only runs once per session.
     */
    @Volatile var cachedEnrichedChannels: Any? = null
    @Volatile var cachedChannelsSignature: String? = null

    private fun countBucket(count: Int): String = when {
        count < 100 -> "lt_100"
        count < 1_000 -> "lt_1k"
        count < 10_000 -> "lt_10k"
        count < 50_000 -> "lt_50k"
        else -> "gte_50k"
    }

    init {
        observeConfigAndFavorites()
        observeTvSession()
        observeEpgVodActionsPreference()
        observeAddonListsChanged()
        viewModelScope.launch {
            try {
                val cached = iptvRepository.getMemoryCachedSnapshot()
                    ?: iptvRepository.getPagedStartupSnapshotOrNull()
                    ?: run {
                        runCatching { iptvRepository.warmupFromCacheOnly() }
                        iptvRepository.getMemoryCachedSnapshot() ?: iptvRepository.getCachedSnapshotOrNull()
                    }
                if (cached != null) {
                val config = iptvRepository.observeConfig().first()
                // The observeConfigAndFavorites() coroutine may have already read fresh
                // favorites from DataStore before this cached snapshot was loaded from disk.
                // Prefer those in-memory favorites over whatever was baked into the cache,
                // which can be stale if the user added/removed favorites since the last save.
                val liveSnapshot = _uiState.value.snapshot
                val snapshotToUse = if (liveSnapshot.favoriteChannels.isNotEmpty() || liveSnapshot.favoriteGroups.isNotEmpty()) {
                    cached.copy(
                        favoriteChannels = liveSnapshot.favoriteChannels,
                        favoriteGroups = liveSnapshot.favoriteGroups,
                        hiddenGroups = liveSnapshot.hiddenGroups,
                        groupOrder = liveSnapshot.groupOrder
                    )
                } else {
                    cached
                }
                val cappedSnapshot = capLargeListGuideSnapshot(
                    snapshot = snapshotToUse,
                    channelsByGroup = snapshotToUse.grouped,
                    tvSession = _uiState.value.tvSession
                )
                setUiState(
                    _uiState.value.copy(
                        isLoading = false,
                        error = null,
                        snapshot = cappedSnapshot,
                        loadingMessage = null,
                        loadingPercent = 0
                    )
                )
                maybeWarmStartupGuide()
                startFullEpgWarmup()
                startCompleteEpgBackfill()
                warmXtreamVodCache()
                // Add-on channels need no playlist: an empty cache with an add-on source loads too.
                val needsChannelReload = cached.channels.isEmpty() && (config.m3uUrl.isNotBlank() ||
                    iptvRepository.observeAddonLiveSources().first().isNotEmpty())
                val epgAgeMs = iptvRepository.cachedEpgAgeMs()
                // An add-on added or removed while Live TV was closed: the saved list lacks
                // (or still has) its channels. A normal load swaps them in without blocking.
                val addonSourcesChanged = !needsChannelReload && cached.channels.isNotEmpty() &&
                    runCatching { iptvRepository.addonSourcesDifferFromCache(cached.channels) }.getOrElse {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        false
                    }
                if (needsChannelReload) {
                    // Only situation that still requires a blocking refresh:
                    // there are literally no channels to show.
                    refresh(force = true, showLoading = false, forceEpg = false)
                } else {
                    // In every other case render the warm cache instantly —
                    // never block the TV page on EPG. The active category
                    // will request guide data on demand once the user lands
                    // there, instead of broad startup sweeps.
                    if (iptvRepository.isSnapshotStale(cached)) {
                        System.err.println("[EPG] Startup: using stale warm cache without blocking TV page (age=${epgAgeMs / 1000}s)")
                    } else {
                        System.err.println("[EPG] Startup: using warm cached EPG (age=${epgAgeMs / 1000}s)")
                    }
                    // Add-ons or portals alone: the saved list shows while they are asked for a newer one.
                    if (addonSourcesChanged || iptvRepository.savedAddonListUnchecked || iptvRepository.savedPortalListUnchecked()) refresh(force = false, showLoading = false, forceEpg = false)
                }
                } else {
                    refresh(force = false, showLoading = false, forceEpg = false)
                }
                startPeriodicEpgRefresh()
                startChannelListRefresh()
            } finally {
                // The config observer starts concurrently with this cache read.
                // Until the initial read finishes, an empty in-memory snapshot is
                // expected and must not launch a second load of the same 50k store.
                initialCacheLoadComplete = true
            }
        }
    }

    private fun observeEpgVodActionsPreference() {
        viewModelScope.launch {
            context.settingsDataStore.data
                .map { preferences -> preferences[IPTV_EPG_VOD_ACTIONS_ENABLED_KEY] ?: true }
                .distinctUntilChanged()
                .collect { enabled ->
                    setUiState(_uiState.value.copy(epgVodActionsEnabled = enabled))
                }
        }
    }

    /** A long add-on list shows in part first; bring the rest in when it has loaded. */
    private fun observeAddonListsChanged() {
        viewModelScope.launch {
            iptvRepository.observeAddonListsChanged().collect { changed ->
                if (!changed) return@collect
                while (!initialCacheLoadComplete) delay(250L)
                // A load that is still running may have read the shorter list.
                refreshJob?.join()
                refresh(force = false, showLoading = false, forceEpg = false)
            }
        }
    }

    private fun observeTvSession() {
        viewModelScope.launch {
            iptvRepository.observeTvSessionState()
                .distinctUntilChanged()
                .collect { session ->
                    _uiState.value = _uiState.value.copy(
                        tvSession = session,
                        tvSessionLoaded = true,
                    )
                    maybeWarmStartupGuide()
                }
        }
    }

    private fun observeConfigAndFavorites() {
        viewModelScope.launch {
            combine(
                combine(
                    iptvRepository.observeConfig().combine(iptvRepository.observeAddonLiveSources()) { config, addons ->
                        config.copy(addonSources = addons)
                    },
                    iptvRepository.observeFavoriteGroups(),
                    iptvRepository.observeFavoriteChannels(),
                ) { a, b, c -> Triple(a, b, c) },
                combine(
                    iptvRepository.observeHiddenGroups(),
                    iptvRepository.observeGroupOrder(),
                    iptvRepository.observeLockedGroups(),
                ) { hiddenGroups, groupOrder, lockedGroups ->
                    IptvGroupPreferences(hiddenGroups, groupOrder, lockedGroups)
                },
            ) { triple, groupPreferences ->
                triple to groupPreferences
            }
                .distinctUntilChanged()
                .collect { (triple, groupPreferences) ->
                val (config, favoriteGroups, favoriteChannels) = triple
                val newConfigSignature = config.syncSignature()
                val configChanged = lastObservedConfigSignature != null &&
                    lastObservedConfigSignature != newConfigSignature
                lastObservedConfigSignature = newConfigSignature
                // An add-on added or removed: a normal load swaps its channels in or out.
                val addonSourceIds = config.addonSources.map { it.id }
                val addonSourcesChanged = lastObservedAddonSourceIds != null && lastObservedAddonSourceIds != addonSourceIds
                lastObservedAddonSourceIds = addonSourceIds
                val snapshot = _uiState.value.snapshot.copy(
                    favoriteGroups = favoriteGroups,
                    favoriteChannels = favoriteChannels,
                    hiddenGroups = groupPreferences.hiddenGroups,
                    groupOrder = groupPreferences.groupOrder,
                    sortOrder = config.sortOrder
                )
                setUiState(
                    _uiState.value.copy(
                        config = config,
                        snapshot = snapshot,
                        lockedGroups = groupPreferences.lockedGroups,
                        iptvPreferencesLoaded = true,
                    )
                )
                maybeWarmStartupGuide()
                startFullEpgWarmup()

                val hasAnyIptvConfig = config.addonSources.isNotEmpty() || config.m3uUrl.isNotBlank() ||
                    config.stalkerPortals.any { it.enabled && it.portalUrl.isNotBlank() } ||
                    config.playlists.any { it.enabled && it.m3uUrl.isNotBlank() }

                if (configChanged) {
                    // A published package or revoked source must not get lost while an old
                    // playlist request is running, or leave the old channels on screen.
                    pendingForcedReload = false
                    refreshJob?.cancel()
                    refreshJob?.join()
                    epgRefreshJob?.cancel()
                    setUiState(_uiState.value.copy(snapshot = IptvSnapshot(), isLoading = false))
                    cachedEnrichedChannels = null
                    cachedChannelsSignature = null
                    refresh(force = true, showLoading = false, forceEpg = false)
                } else if (hasAnyIptvConfig && (snapshot.channels.isEmpty() || addonSourcesChanged) &&
                    initialCacheLoadComplete && refreshJob?.isActive != true) {
                    refresh(force = false, showLoading = false)
                }
            }
        }
    }

    fun refresh(force: Boolean, showLoading: Boolean = true, forceEpg: Boolean = false) {
        if (refreshJob?.isActive == true) return
        if (force) {
            epgRefreshJob?.cancel()
        }

        refreshJob = viewModelScope.launch {
            val hasExistingChannels = _uiState.value.snapshot.channels.isNotEmpty()
            if (showLoading && !hasExistingChannels) {
                _uiState.value = _uiState.value.copy(
                    isLoading = true,
                    error = null,
                    epgWarning = null,
                    loadingMessage = context.appString(R.string.iptv_starting_load),
                    loadingPercent = 2
                )
            }
            runCatching {
                kotlinx.coroutines.withTimeoutOrNull(180_000L) {
                    iptvRepository.loadSnapshot(
                        forcePlaylistReload = force,
                        forceEpgReload = forceEpg,
                        allowNetworkEpgFetch = false,
                        onProgress = { progress ->
                            if (showLoading && !hasExistingChannels) {
                                _uiState.value = _uiState.value.copy(
                                    isLoading = true,
                                    loadingMessage = progress.message,
                                    loadingPercent = progress.percent ?: _uiState.value.loadingPercent
                                )
                            }
                        },
                        onChannelsReady = onChannelsReady@{ channels ->
                            // A reload behind a filled screen hands out its lists one by one;
                            // wait for all of them instead of showing a shorter list for a moment.
                            if (force && hasExistingChannels) return@onChannelsReady
                            // Publish channels to UI immediately — don't wait for EPG.
                            // This makes the TV page responsive even on cold start with no cache.
                            val currentSnapshot = _uiState.value.snapshot
                            // Rebuild grouped from the new channels so that all playlist
                            // groups (Norway, Sweden, Denmark …) appear immediately rather
                            // than inheriting the stale groups from the previous snapshot.
                            val freshGrouped = channels.groupBy { it.group.ifBlank { "Uncategorized" } }
                            val currentState = _uiState.value
                            val seedSnapshot = currentSnapshot.copy(
                                channels = channels,
                                grouped = freshGrouped
                            )
                            val cachedNowNext = withContext(Dispatchers.Default) {
                                val ids = if (isLargeIptvList(channels.size)) {
                                    buildPriorityEpgChannelIds(
                                        state = currentState.copy(
                                            snapshot = seedSnapshot,
                                            groups = freshGrouped.keys.toList(),
                                            channelsByGroup = freshGrouped
                                        ),
                                        maxChannels = LargeListPriorityCacheLimit
                                    )
                                } else {
                                    channels.asSequence().map { it.id }.toCollection(LinkedHashSet())
                                }
                                iptvRepository.reDeriveCachedNowNext(ids).orEmpty()
                            }
                            val nextSnapshot = seedSnapshot.copy(
                                nowNext = if (cachedNowNext.isNotEmpty()) {
                                    currentSnapshot.nowNext.toMutableMap().apply { putAll(cachedNowNext) }
                                } else {
                                    currentSnapshot.nowNext
                                }
                            )
                            val cappedSnapshot = capLargeListGuideSnapshot(
                                snapshot = nextSnapshot,
                                channelsByGroup = freshGrouped,
                                tvSession = currentState.tvSession,
                                keepChannelIds = cachedNowNext.keys
                            )
                            setUiState(
                                currentState.copy(
                                    isLoading = false,
                                    error = null,
                                    snapshot = cappedSnapshot,
                                    loadingMessage = null,
                                    loadingPercent = 0
                                )
                            )
                            startFullEpgWarmup()
                            startCompleteEpgBackfill()
                        }
                    )
                } ?: throw IptvLoadTimeoutException(uiText("The connection timed out", R.string.live_fail_timeout))
            }.onSuccess { snapshot ->
                val currentState = _uiState.value
                if (currentState.isConfigured && snapshot.channels.isEmpty() && currentState.snapshot.channels.isNotEmpty()) {
                    System.err.println(
                        "[TV] Ignoring transient empty IPTV snapshot (configured=${
                            currentState.isConfigured
                        }) pending forced reload"
                    )
                    pendingForcedReload = true
                    // Keep the last known channels visible; avoid blanking TV page if a
                    // network or parse hiccup returns an empty result.
                    return@onSuccess
                }
                cachedEnrichedChannels = null
                cachedChannelsSignature = null
                val mergedSnapshot = mergeIncomingSnapshotWithCurrentGuide(snapshot, currentState)
                val cappedSnapshot = capLargeListGuideSnapshot(
                    snapshot = mergedSnapshot,
                    channelsByGroup = mergedSnapshot.grouped,
                    tvSession = currentState.tvSession,
                    keepChannelIds = currentState.snapshot.nowNext.keys
                )
                setUiState(
                    currentState.copy(
                        isLoading = false,
                        error = null,
                        epgWarning = snapshot.epgWarning,
                        snapshot = cappedSnapshot,
                        loadingMessage = null,
                        loadingPercent = 0
                    )
                )
                maybeWarmStartupGuide()
                startFullEpgWarmup()
                startCompleteEpgBackfill()
                warmXtreamVodCache()
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                logIptvRefreshFailure(
                    error = error,
                    phase = "load_snapshot",
                    force = force,
                    forceEpg = forceEpg,
                    hasExistingChannels = hasExistingChannels
                )
                val fallback = try {
                    iptvRepository.getMemoryCachedSnapshot() ?: iptvRepository.getCachedSnapshotOrNull()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                }
                if (fallback != null && fallback.channels.isNotEmpty()) {
                    val currentState = _uiState.value
                    val mergedFallback = mergeIncomingSnapshotWithCurrentGuide(fallback, currentState)
                    val cappedFallback = capLargeListGuideSnapshot(
                        snapshot = mergedFallback,
                        channelsByGroup = mergedFallback.grouped,
                        tvSession = currentState.tvSession,
                        keepChannelIds = currentState.snapshot.nowNext.keys
                    )
                    setUiState(
                        currentState.copy(
                            isLoading = false,
                            error = null,
                            snapshot = cappedFallback,
                            loadingMessage = null,
                            loadingPercent = 0
                        )
                    )
                    maybeWarmStartupGuide()
                    startFullEpgWarmup()
                } else {
                    val currentState = _uiState.value
                    if (currentState.isConfigured && currentState.snapshot.channels.isNotEmpty()) {
                        // Preserve existing data on transient failures to avoid the TV page
                        // disappearing for long durations when a refresh request errors.
                        System.err.println(
                            "[TV] Keeping last known IPTV snapshot after refresh failure: ${error.message.orEmpty()}"
                        )
                        // Retain the usable cache; a failed refresh must not recursively
                        // start another forced download in invokeOnCompletion below.
                        _uiState.value = currentState.copy(
                            isLoading = false,
                            error = error.message ?: context.appString(R.string.tv_failed_load_iptv),
                            loadingMessage = null,
                            loadingPercent = 0
                        )
                        return@onFailure
                    }
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: context.appString(R.string.tv_failed_load_iptv),
                        loadingMessage = null,
                        loadingPercent = 0
                    )
                }
            }
        }.also { job ->
            job.invokeOnCompletion {
                refreshJob = null
                if (pendingForcedReload) {
                    pendingForcedReload = false
                    refresh(force = true, showLoading = false, forceEpg = false)
                }
            }
        }
    }

    private companion object VodWarmup {
        const val VOD_WARMUP_DELAY_MS = 8 * 60_000L
    }

    private fun warmXtreamVodCache() {
        if (warmVodJob?.isActive == true) return
        warmVodJob = viewModelScope.launch(Dispatchers.IO) {
            // Live TV never needs the VOD/series caches. Warming them at once read a 27 MB
            // VOD cache and normalised 50k series titles (about a minute of a core plus GC)
            // right while the guide opened on a fresh start, making it stutter at ~67% jank
            // on TV boxes. Home already warms them after the same quiet period.
            kotlinx.coroutines.delay(VOD_WARMUP_DELAY_MS)
            try { iptvRepository.warmVodCachesIfPossible() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
        }.also { job ->
            job.invokeOnCompletion { warmVodJob = null }
        }
    }

    private fun hasAnyEpgData(snapshot: IptvSnapshot): Boolean {
        if (snapshot.nowNext.isEmpty()) return false
        return snapshot.nowNext.values.any { item ->
            item.now != null ||
                item.next != null ||
                item.later != null ||
                item.upcoming.isNotEmpty() ||
                item.recent.isNotEmpty()
        }
    }

    /** Whether any cached programme is still on air or upcoming at [nowMs]. */
    private fun hasCurrentEpgData(snapshot: IptvSnapshot, nowMs: Long): Boolean =
        snapshot.nowNext.values.any { item ->
            (item.now?.endUtcMillis ?: 0L) > nowMs ||
                (item.next?.endUtcMillis ?: 0L) > nowMs ||
                (item.later?.endUtcMillis ?: 0L) > nowMs ||
                item.upcoming.any { it.endUtcMillis > nowMs }
        }

    private fun hasProgramData(item: com.arflix.tv.data.model.IptvNowNext?): Boolean {
        return item != null && (
            item.now != null ||
                item.next != null ||
                item.later != null ||
                item.upcoming.isNotEmpty() ||
                item.recent.isNotEmpty()
            )
    }

    private fun hasUsefulVisibleGuideData(item: com.arflix.tv.data.model.IptvNowNext?): Boolean {
        return hasUsefulVisibleGuideData(item, System.currentTimeMillis())
    }

    private fun hasRichSelectedGuideData(item: com.arflix.tv.data.model.IptvNowNext?): Boolean {
        if (!hasProgramData(item) || item == null) return false
        val now = System.currentTimeMillis()
        val futureCount = buildList {
            item.next?.let(::add)
            item.later?.let(::add)
            addAll(item.upcoming)
        }.distinctBy { "${it.startUtcMillis}|${it.endUtcMillis}|${it.title}" }
            .count { it.startUtcMillis > now }
        val hasLongEnoughCurrent = item.now?.let { it.endUtcMillis - now > 20L * 60_000L } == true
        return futureCount >= 6 || (hasLongEnoughCurrent && futureCount >= 3)
    }

    private fun supportsCatchup(channel: IptvChannel?): Boolean {
        if (channel == null) return false
        if (channel.catchupDays > 0) return true
        if (!channel.catchupType.isNullOrBlank() || !channel.catchupSource.isNullOrBlank()) return true
        return channel.streamUrl.contains("/timeshift/", ignoreCase = true) ||
            channel.xtreamStreamId != null ||
            channel.streamUrl.contains("/live/", ignoreCase = true)
    }

    private fun recentCatchupCount(
        item: com.arflix.tv.data.model.IptvNowNext?,
        now: Long = System.currentTimeMillis()
    ): Int {
        return item?.recent
            .orEmpty()
            .count { it.endUtcMillis <= now && it.endUtcMillis >= now - CatchupHistoryWindowMs }
    }

    private fun hasRecentCatchupHistory(
        channel: IptvChannel?,
        item: com.arflix.tv.data.model.IptvNowNext?,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!supportsCatchup(channel)) return true
        return IptvGuideHistory.hasCoverage(item, catchupHistoryTargetWindowMs(channel), now)
    }

    private fun catchupHistoryTargetWindowMs(channel: IptvChannel?): Long {
        return IptvGuideHistory.days(channel) * IptvGuideHistory.DAY_MS
    }

    private fun hasRecentAiredHistory(
        item: com.arflix.tv.data.model.IptvNowNext?,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val recent = item?.recent
            .orEmpty()
            .filter { it.endUtcMillis <= now && it.endUtcMillis >= now - CatchupHistoryWindowMs }
        if (recent.size < RichCatchupRecentTarget) return false
        val oldestStart = recent.minOfOrNull { it.startUtcMillis } ?: return false
        return now - oldestStart >= (CatchupHistoryWindowMs * 3) / 4 || recent.size >= 24
    }

    private suspend fun refreshGuideFromCache() {
        val state = _uiState.value
        val channelIds = buildPriorityEpgChannelIds(
            state = state,
            maxChannels = if (isLargeIptvList(state.snapshot.channels.size)) {
                LargeListPriorityCacheLimit
            } else {
                StandardPriorityEpgLimit
            }
        )
        if (channelIds.isEmpty()) return
        val updated = withContext(Dispatchers.IO) {
            iptvRepository.reDeriveCachedNowNext(channelIds)
        } ?: return
        mergeNowNext(updated)
    }

    private suspend fun refreshGuideFromCache(channelIds: Set<String>) {
        if (channelIds.isEmpty()) return
        val updated = withContext(Dispatchers.IO) {
            iptvRepository.reDeriveCachedNowNext(channelIds)
        } ?: return
        mergeNowNext(updated)
    }

    private fun mergeNowNext(updated: Map<String, com.arflix.tv.data.model.IptvNowNext>) {
        if (updated.isEmpty()) return
        val current = _uiState.value
        val updatedIds = updated.keys
        val mergedNowNext = current.snapshot.nowNext.toMutableMap().apply {
            updated.forEach { (channelId, fresh) ->
                put(channelId, mergeGuideSlice(this[channelId], fresh))
            }
        }
        val nextSnapshot = current.snapshot.copy(nowNext = mergedNowNext)
        val cappedSnapshot = capLargeListGuideSnapshot(
            snapshot = nextSnapshot,
            channelsByGroup = current.channelsByGroup.ifEmpty { nextSnapshot.grouped },
            tvSession = current.tvSession,
            keepChannelIds = updatedIds
        )
        setUiState(
            current.copy(
                snapshot = cappedSnapshot,
                epgLoadingChannelIds = current.epgLoadingChannelIds - updatedIds,
                epgAttemptedChannelIds = capChannelStateSet(current.epgAttemptedChannelIds + updatedIds, EpgAttemptedStateLimit),
            )
        )
    }

    private fun mergeIncomingSnapshotWithCurrentGuide(
        incoming: IptvSnapshot,
        current: TvUiState
    ): IptvSnapshot {
        val retainedGuide = current.snapshot.nowNext
        if (retainedGuide.isEmpty()) return incoming
        val merged = incoming.nowNext.toMutableMap()
        retainedGuide.forEach { (channelId, retained) ->
            if (!hasProgramData(retained)) return@forEach
            val fresh = merged[channelId]
            merged[channelId] = if (fresh != null) {
                mergeGuideSlice(retained, fresh)
            } else {
                retained
            }
        }
        return incoming.copy(nowNext = merged)
    }

    private fun capLargeListGuideSnapshot(
        snapshot: IptvSnapshot,
        channelsByGroup: Map<String, List<IptvChannel>>,
        tvSession: IptvTvSessionState,
        keepChannelIds: Collection<String> = emptyList()
    ): IptvSnapshot {
        if (!isLargeIptvList(snapshot.channels.size) || snapshot.nowNext.size <= LargeListPriorityCacheLimit) {
            return snapshot
        }
        val priorityIds = buildPriorityEpgChannelIds(
            state = TvUiState(
                snapshot = snapshot,
                groups = channelsByGroup.keys.toList(),
                channelsByGroup = channelsByGroup,
                tvSession = tvSession
            ),
            maxChannels = LargeListPriorityCacheLimit
        )
        val keepIds = LinkedHashSet<String>(LargeListPriorityCacheLimit + 180)
        priorityIds.forEach(keepIds::add)
        snapshot.favoriteChannels
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { keepIds.add(it) }
        keepChannelIds
            .asSequence()
            .filter { it.isNotBlank() }
            .take(180)
            .forEach(keepIds::add)
        if (keepIds.isEmpty()) {
            return snapshot.copy(nowNext = emptyMap())
        }
        val cappedNowNext = snapshot.nowNext.filterKeys { it in keepIds }
        if (cappedNowNext.size == snapshot.nowNext.size) return snapshot
        System.err.println("[EPG-Memory] capped UI guide ${snapshot.nowNext.size} -> ${cappedNowNext.size} for ${snapshot.channels.size} channels")
        return snapshot.copy(nowNext = cappedNowNext)
    }

    private fun mergeGuideSlice(
        existing: com.arflix.tv.data.model.IptvNowNext?,
        fresh: com.arflix.tv.data.model.IptvNowNext
    ): com.arflix.tv.data.model.IptvNowNext {
        return IptvGuideHistory.mergeSchedules(existing, fresh)
    }

    // Every TvUiState emission re-executes the (very large, interpreter-only)
    // LiveTvScreen composition — several hundred ms on a TV box. The per-channel
    // loading/attempted spinner bookkeeping used to emit a full state copy on each
    // transition, so one focus change produced 5-8 emissions = multi-second
    // main-thread stalls (and ANR kills under sustained d-pad navigation). For
    // large playlists we skip these purely-cosmetic emissions; guide cells simply
    // go from "pending" to populated when the data merge lands (1 emission).
    private fun shouldEmitEpgSpinnerState(): Boolean =
        !isActiveLargeIptvList()

    /**
     * Whether the active playlist counts as "large" (paged store, reduced
     * per-focus work).
     *
     * Called from several per-focus paths, so it must not touch the database:
     * [IptvRepository.pagedChannelStoreCount] caches the count precisely because
     * this used to run a `COUNT(*)` over a 90MB SQLite file on the main thread,
     * which ANR'd the app under sustained d-pad navigation.
     */
    private fun isActiveLargeIptvList(): Boolean {
        val snapshotCount = _uiState.value.snapshot.channels.size
        if (isLargeIptvList(snapshotCount)) return true
        return try { iptvRepository.pagedChannelStoreCount() > 10_000 } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
    }

    /** An XMLTV guide from settings, an Xtream login, or the playlist's own `url-tvg` line. */
    private fun hasXmltvGuide(config: IptvConfig): Boolean =
        LiveTvGuideSources.hasXmltvSource(config, iptvRepository.playlistDeclaredEpgUrls())

    /**
     * Resolve a channel by id without scanning the full snapshot list. For large
     * playlists a `firstOrNull` over 50k+ channels ran per focus change on the main
     * thread; the indexed query must also stay off main while SQLite waits for writers.
     */
    private suspend fun lookupChannelById(state: TvUiState, id: String): IptvChannel? {
        if (id.isBlank()) return null
        return withContext(Dispatchers.IO) {
            if (isLargeIptvList(state.snapshot.channels.size) ||
                try { iptvRepository.pagedChannelStoreCount() > 10_000 } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
            ) {
                iptvRepository.pagedChannelsByIds(listOf(id)).firstOrNull()
            } else {
                state.snapshot.channels.firstOrNull { it.id == id }
            }
        }
    }

    private fun markEpgLoading(channelIds: Collection<String>) {
        if (!shouldEmitEpgSpinnerState()) return
        val ids = channelIds.asSequence().filter { it.isNotBlank() }.take(EpgLoadingStateLimit).toSet()
        if (ids.isEmpty()) return
        val current = _uiState.value
        setUiState(
            current.copy(
                epgLoadingChannelIds = capChannelStateSet(current.epgLoadingChannelIds + ids, EpgLoadingStateLimit),
                epgAttemptedChannelIds = current.epgAttemptedChannelIds - ids,
            )
        )
    }

    private fun clearEpgLoading(channelIds: Collection<String>) {
        if (!shouldEmitEpgSpinnerState()) return
        val ids = channelIds.asSequence().filter { it.isNotBlank() }.toSet()
        if (ids.isEmpty()) return
        val current = _uiState.value
        setUiState(current.copy(epgLoadingChannelIds = current.epgLoadingChannelIds - ids))
    }

    private fun finishEpgAttempt(channelIds: Collection<String>) {
        // One terminal update per batch is required even on large lists. Skipping
        // it made a completed/empty lookup display "Guide pending" forever.
        val ids = channelIds.asSequence().filter { it.isNotBlank() }.toSet()
        if (ids.isEmpty()) return
        val current = _uiState.value
        if (ids.all { it in current.epgAttemptedChannelIds && it !in current.epgLoadingChannelIds }) return
        setUiState(
            current.copy(
                epgLoadingChannelIds = current.epgLoadingChannelIds - ids,
                epgAttemptedChannelIds = capChannelStateSet(current.epgAttemptedChannelIds + ids, EpgAttemptedStateLimit),
            )
        )
    }

    private fun capChannelStateSet(ids: Set<String>, limit: Int): Set<String> {
        if (ids.size <= limit) return ids
        return ids.toList().takeLast(limit).toSet()
    }

    private fun claimEpgNetworkRefresh(
        channelIds: Collection<String>,
        allowLargeListFocusedRefresh: Boolean = false
    ): Set<String> {
        if (channelIds.isEmpty()) return emptySet()
        if (isActiveLargeIptvList() && !allowLargeListFocusedRefresh) {
            System.err.println("[EPG-Refresh] Skipping network prefetch for large paged TV list")
            return emptySet()
        }
        return epgRefreshRequests.claim(channelIds)
    }

    private suspend fun releaseEpgNetworkRefresh(channelIds: Collection<String>) {
        epgRefreshRequests.release(channelIds, aborted = !currentCoroutineContext().isActive)
    }

    private fun setEpgBackfillInProgress(inProgress: Boolean) {
        val current = _uiState.value
        if (current.epgBackfillInProgress == inProgress) return
        setUiState(current.copy(epgBackfillInProgress = inProgress))
    }

    fun setLiveTvPlaybackActive(active: Boolean) {
        if (liveTvPlaybackActive == active) return
        liveTvPlaybackActive = active
        iptvRepository.setLiveTvInteractive(active)
        // An XMLTV guide is one bounded file download, so it keeps running in the
        // background. Only per-channel API sweeps wait while the video decoder is active:
        // the TV tab starts the mini player right away, so deferring XMLTV too left a
        // fresh install with "No guide data matched" on every channel (#1208).
        if (active && !hasXmltvGuide(_uiState.value.config)) {
            deferredCompleteEpgBackfillJob?.cancel()
            deferredCompleteEpgBackfillJob = null
            if (completeEpgBackfillJob?.isActive == true) {
                deferredCompleteEpgBackfill = true
                lastCompleteEpgBackfillKey = null
                System.err.println("[EPG-Complete] Pausing full guide backfill because live playback started")
                completeEpgBackfillJob?.cancel()
                setEpgBackfillInProgress(false)
            }
        } else {
            scheduleDeferredCompleteEpgBackfill()
        }
    }

    private fun deferCompleteEpgBackfill(priorityChannelIds: Collection<String>) {
        deferredCompleteEpgBackfill = true
        priorityChannelIds
            .asSequence()
            .filter { it.isNotBlank() }
            .take(StandardPriorityEpgLimit - deferredCompleteEpgPriorityIds.size)
            .forEach(deferredCompleteEpgPriorityIds::add)
        setEpgBackfillInProgress(false)
        System.err.println("[EPG-Complete] Deferred full guide backfill while live playback is active")
    }

    private fun scheduleDeferredCompleteEpgBackfill() {
        if (!deferredCompleteEpgBackfill) return
        if (completeEpgBackfillJob?.isActive == true) return
        deferredCompleteEpgBackfillJob?.cancel()
        deferredCompleteEpgBackfillJob = viewModelScope.launch {
            delay(PlaybackEpgBackfillResumeDelayMs)
            if (liveTvPlaybackActive) return@launch
            val priorityIds = deferredCompleteEpgPriorityIds.toList()
            deferredCompleteEpgPriorityIds.clear()
            deferredCompleteEpgBackfill = false
            System.err.println("[EPG-Complete] Resuming deferred full guide backfill after playback idle")
            // Re-evaluate age and indexed coverage after the idle delay. Forcing
            // this path rewrote an already complete 50k-channel guide every time
            // the user left Live TV, causing minutes of avoidable SQLite traffic.
            startCompleteEpgBackfill(force = false, priorityChannelIds = priorityIds)
        }.also { job ->
            job.invokeOnCompletion {
                if (deferredCompleteEpgBackfillJob === job) {
                    deferredCompleteEpgBackfillJob = null
                }
            }
        }
    }

    private fun epgCoverageRatio(snapshot: IptvSnapshot): Float {
        if (snapshot.channels.isEmpty()) return 0f
        val covered = snapshot.channels.count { ch ->
            val item = snapshot.nowNext[ch.id]
            item != null && (item.now != null || item.next != null || item.later != null || item.upcoming.isNotEmpty())
        }
        return covered.toFloat() / snapshot.channels.size.toFloat()
    }

    private fun startPeriodicEpgRefresh() {
        if (periodicEpgJob?.isActive == true) return
        periodicEpgJob = viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                val state = _uiState.value
                if (state.isConfigured && state.snapshot.channels.isNotEmpty()) {
                    refreshGuideFromCache()
                }
            }
        }
    }

    /**
     * Live TV opens on the saved channel lists. Once a day they are downloaded again in the
     * background, so channels a provider added or removed also change here.
     */
    private fun startChannelListRefresh() {
        if (channelListRefreshJob?.isActive == true) return
        channelListRefreshJob = viewModelScope.launch {
            delay(if (isActiveLargeIptvList()) LargeListRefreshStartupDelayMs else ListRefreshStartupDelayMs)
            while (true) {
                val isOld = refreshJob?.isActive != true && _uiState.value.snapshot.channels.isNotEmpty() &&
                    try {
                        iptvRepository.savedChannelListsAreOld()
                    } catch (error: Exception) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        false
                    }
                if (isOld) {
                    System.err.println("[TV] Saved channel lists are over a day old; loading them again")
                    refresh(force = true, showLoading = false, forceEpg = false)
                }
                delay(ListRefreshCheckMs)
            }
        }
    }

    private fun startFullEpgWarmup() {
        val state = _uiState.value
        val channels = state.snapshot.channels
        if (channels.isEmpty()) return
        if (isActiveLargeIptvList()) {
            val cacheWarmIds = buildPriorityEpgChannelIds(
                state = state,
                maxChannels = LargeListPriorityCacheLimit
            )
            if (cacheWarmIds.isEmpty()) return
            val warmupKey = buildString {
                append("large-cache-only|")
                append(state.config.syncSignature())
                append('|')
                append(channels.size)
                append('|')
                append(cacheWarmIds.firstOrNull().orEmpty())
                append('|')
                append(cacheWarmIds.lastOrNull().orEmpty())
            }
            if (warmupKey == lastFullEpgWarmupKey) return
            lastFullEpgWarmupKey = warmupKey

            fullEpgWarmupJob?.cancel()
            fullEpgWarmupJob = viewModelScope.launch(Dispatchers.IO) {
                delay(800L)
                refreshGuideFromCache(cacheWarmIds)
            }.also { job ->
                job.invokeOnCompletion {
                    if (fullEpgWarmupJob === job) {
                        fullEpgWarmupJob = null
                    }
                }
            }
            return
        }
        val warmChannelIds = buildPriorityEpgChannelIds(
            state = state,
            maxChannels = StandardPriorityEpgLimit
        )
        if (warmChannelIds.isEmpty()) return
        val missingCount = warmChannelIds.count { id -> !hasProgramData(state.snapshot.nowNext[id]) }
        if (missingCount == 0) return

        val warmupKey = buildString {
            append(state.config.syncSignature())
            append('|')
            append(channels.size)
            append('|')
            append(warmChannelIds.size)
            append('|')
            append(warmChannelIds.firstOrNull().orEmpty())
            append('|')
            append(warmChannelIds.lastOrNull().orEmpty())
        }
        if (warmupKey == lastFullEpgWarmupKey) return
        lastFullEpgWarmupKey = warmupKey

        fullEpgWarmupJob?.cancel()
        fullEpgWarmupJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1_500L)
            if (visibleEpgRefreshJob?.isActive == true) {
                visibleEpgRefreshJob?.join()
            }
            refreshGuideFromCache()

            val afterCache = _uiState.value
            val missingWarmIds = warmChannelIds
                .asSequence()
                .filter { id -> !hasProgramData(afterCache.snapshot.nowNext[id]) }
                .take(BackgroundShortEpgWarmupLimit)
                .toCollection(LinkedHashSet())
            if (missingWarmIds.isEmpty()) return@launch

            System.err.println("[EPG-Warm] warming priority guide for ${missingWarmIds.size} channels, missing=$missingCount")
            val refreshed = runCatching {
                iptvRepository.refreshEpgForChannels(missingWarmIds, maxChannels = missingWarmIds.size)
            }.getOrNull()

            if (!refreshed.isNullOrEmpty()) {
                mergeNowNext(refreshed)
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (fullEpgWarmupJob === job) {
                    fullEpgWarmupJob = null
                }
            }
        }
    }

    private fun startCompleteEpgBackfill(
        force: Boolean = false,
        priorityChannelIds: Collection<String> = emptyList()
    ) {
        val state = _uiState.value
        val channels = state.snapshot.channels
        val largeList = isActiveLargeIptvList()
        if (!state.isConfigured || channels.isEmpty()) return
        if (!hasNetworkEpgSource(state.config)) return
        if (!force && channels.size <= 1) {
            AppLogger.breadcrumb(
                tag = "IPTV",
                message = "complete_epg_skipped_sparse_snapshot channels=${channels.size} now_next=${state.snapshot.nowNext.size}",
                severity = "info"
            )
            return
        }
        // XMLTV can match display names even when the playlist has no tvg-id/tvg-name.
        // Stalker uses its own channel IDs instead of M3U/Xtream identity fields.
        if (!force && !largeList && channels.none { channel ->
                !channel.epgId.isNullOrBlank() || !channel.tvgName.isNullOrBlank() ||
                    (hasXmltvGuide(state.config) && channel.name.isNotBlank()) ||
                    StalkerPortalSupport.portalIdFromChannelId(channel.id) != null
            }
        ) {
            AppLogger.breadcrumb(
                tag = "IPTV",
                message = "complete_epg_skipped_no_channel_identity channels=${channels.size}",
                severity = "info"
            )
            return
        }
        val xmltvGuide = hasXmltvGuide(state.config)
        val streamingXmlBackfill = largeList && xmltvGuide
        // XMLTV is a single download, so it does not wait for playback to stop. Before
        // #1208 it did, and the TV tab's mini player kept it waiting forever.
        val runsDuringPlayback = xmltvGuide
        if (!force && streamingXmlBackfill && iptvRepository.completedFullGuideAgeMs() < 6 * 60 * 60_000L) {
            setEpgBackfillInProgress(false)
            return
        }
        if (liveTvPlaybackActive && !runsDuringPlayback) {
            deferCompleteEpgBackfill(priorityChannelIds)
            return
        }
        // Large-list XMLTV is streamed into bounded database batches. Do not turn
        // a missing XMLTV feed into tens of thousands of per-channel API calls.
        if (largeList && !hasXmltvGuide(state.config)) {
            setEpgBackfillInProgress(false)
            System.err.println("[EPG-Complete] Skipping on-device full guide backfill for large playlist; visible guide loads on demand")
            return
        }
        val indexedGuideChannels = if (largeList) {
            try { iptvRepository.indexedGuideChannelCount() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; 0 }
        } else {
            0
        }
        val indexedGuidePrograms = if (largeList) {
            try { iptvRepository.indexedGuideProgramCount() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; 0 }
        } else {
            0
        }
        val guideCapableChannels = if (largeList) {
            guideCapableChannelCount(channels)
        } else {
            channels.size
        }.coerceAtLeast(1)
        val indexedCoverage = if (largeList && channels.isNotEmpty()) {
            indexedGuideChannels.toFloat() / guideCapableChannels.toFloat()
        } else {
            0f
        }
        // A guide whose programmes have all ended is no guide: every channel then reads
        // "No guide data matched" until the user finds Refresh TV Data. Treat it as missing.
        val guideStillCurrent = state.snapshot.nowNext.isEmpty() ||
            hasCurrentEpgData(state.snapshot, System.currentTimeMillis())
        val hasGuideData = hasAnyEpgData(state.snapshot) && guideStillCurrent
        val ageMs = iptvRepository.cachedEpgAgeMs()
        // Short EPG refreshes reset the cached EPG age, so a small list with XMLTV goes by
        // the time of its last completed XMLTV load instead (#701).
        val guideAgeMs = if (largeList) {
            ageMs
        } else {
            SmallListGuideAge.ageMs(
                xmltvGuide = xmltvGuide,
                cachedEpgAgeMs = ageMs,
                fullGuideAgeMs = if (xmltvGuide) iptvRepository.completedFullGuideAgeMs() else Long.MAX_VALUE,
                xmltvFailureAgeMs = iptvRepository.smallListXmltvFailureAgeMs()
            )
        }
        if (
            !force &&
            !streamingXmlBackfill &&
            hasGuideData &&
            guideAgeMs < 24 * 60 * 60_000L &&
            (!largeList || indexedCoverage >= LargeListCompleteGuideCoverageTarget)
        ) {
            setEpgBackfillInProgress(false)
            System.err.println(
                "[EPG-Complete] Keeping cached guide; age=${guideAgeMs / 1000}s " +
                    "index=$indexedGuideChannels/$indexedGuidePrograms"
            )
            return
        }
        val coverage = epgCoverageRatio(state.snapshot)
        val cacheLooksComplete = guideStillCurrent && if (largeList) {
            !streamingXmlBackfill && indexedCoverage >= LargeListCompleteGuideCoverageTarget && ageMs < 24 * 60 * 60_000L
        } else {
            coverage >= 0.98f && guideAgeMs < 6 * 60 * 60_000L
        }
        if (!force && cacheLooksComplete) return
        if (completeEpgBackfillJob?.isActive == true) return

        val backfillKey = buildString {
            append(state.config.syncSignature())
            append('|')
            append(channels.size)
            append('|')
            append((coverage * 1_000).toInt())
            append('|')
            append((indexedCoverage * 1_000).toInt())
            append('|')
            append(ageMs / (30 * 60_000L))
        }
        if (!force && backfillKey == lastCompleteEpgBackfillKey) return
        lastCompleteEpgBackfillKey = backfillKey

        if (largeList) {
            System.err.println(
                "[EPG-Complete] Scheduling large-list full guide index: " +
                    "channels=${channels.size} guideCapable=$guideCapableChannels " +
                    "indexed=$indexedGuideChannels programs=$indexedGuidePrograms " +
                    "coverage=${(indexedCoverage * 100).toInt()}% age=${ageMs / 1000}s " +
                    "delay=${if (force) 0 else LargeListCompleteEpgBackfillStartupDelayMs / 1000}s"
            )
        }
        completeEpgBackfillJob = viewModelScope.launch(Dispatchers.IO) {
            val startupDelay = when {
                largeList && !force -> LargeListCompleteEpgBackfillStartupDelayMs
                largeList -> 0L
                hasGuideData -> 2_000L
                else -> 250L
            }
            delay(startupDelay)
            if (liveTvPlaybackActive && !runsDuringPlayback) {
                deferCompleteEpgBackfill(priorityChannelIds)
                return@launch
            }
            if (largeList) {
                System.err.println("[EPG-Complete] Starting large-list full guide index after idle delay")
            }
            setEpgBackfillInProgress(true)
            val snapshot = try {
                kotlinx.coroutines.withTimeoutOrNull(900_000L) {
                    iptvRepository.loadSnapshot(
                        forcePlaylistReload = false,
                        forceEpgReload = true,
                        allowNetworkEpgFetch = true,
                        // While playing, skip the per-channel short EPG sweep and let
                        // the XMLTV file fill the guide.
                        allowBroadShortEpg = !largeList && !liveTvPlaybackActive,
                        onProgress = { progress ->
                            System.err.println("[EPG-Complete] ${progress.message} ${progress.percent ?: ""}".trim())
                        }
                    )
                }
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) {
                    System.err.println("[EPG-Complete] Full guide backfill cancelled")
                    throw error
                }
                AppLogger.recordException(
                    throwable = error,
                    context = mapOf(
                        "error_area" to "IPTV",
                        "iptv_phase" to "complete_epg_backfill",
                        "channel_count" to countBucket(channels.size),
                        "start_coverage_pct" to ((coverage * 100).toInt()).toString()
                    )
                )
                null
            }
            if (snapshot == null) {
                lastCompleteEpgBackfillKey = null
                AppLogger.breadcrumb(
                    tag = "IPTV",
                    message = "complete_epg_backfill_timeout channel_count=${countBucket(channels.size)} start_coverage_pct=${(coverage * 100).toInt()}",
                    severity = "warning"
                )
                return@launch
            }

            if (snapshot.channels.isEmpty() || snapshot.nowNext.isEmpty()) {
                lastCompleteEpgBackfillKey = null
                AppLogger.breadcrumb(
                    tag = "IPTV",
                    message = "complete_epg_backfill_empty channel_count=${countBucket(channels.size)} snapshot_channels=${snapshot.channels.size} snapshot_now_next=${snapshot.nowNext.size}",
                    severity = "warning"
                )
                return@launch
            }
            withContext(Dispatchers.Main.immediate) {
                val current = _uiState.value
                if (current.config.syncSignature() != state.config.syncSignature()) return@withContext
                if (largeList) {
                    val priorityIds = LinkedHashSet<String>(StandardPriorityEpgLimit)
                    priorityChannelIds
                        .asSequence()
                        .filter { it.isNotBlank() }
                        .take(StandardPriorityEpgLimit)
                        .forEach(priorityIds::add)
                    current.epgLoadingChannelIds
                        .asSequence()
                        .filter { it.isNotBlank() }
                        .take(StandardPriorityEpgLimit - priorityIds.size)
                        .forEach(priorityIds::add)
                    buildPriorityEpgChannelIds(current, maxChannels = LargeListPriorityCacheLimit)
                        .asSequence()
                        .take(StandardPriorityEpgLimit - priorityIds.size)
                        .forEach(priorityIds::add)

                    val visibleGuide = withContext(Dispatchers.Default) {
                        val indexed = iptvRepository.reDeriveCachedNowNext(priorityIds).orEmpty()
                        val direct = snapshot.nowNext.filterKeys { it in priorityIds }
                        if (direct.isEmpty()) indexed else direct + indexed
                    }
                    mergeNowNext(visibleGuide)
                    lastCompleteEpgBackfillCompletedAt = System.currentTimeMillis()
                    val covered = visibleGuide.count { (_, item) -> hasProgramData(item) }
                    val indexedAfter = try { iptvRepository.indexedGuideChannelCount() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; 0 }
                    val programsAfter = try { iptvRepository.indexedGuideProgramCount() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; 0 }
                    System.err.println(
                        "[EPG-Complete] indexed full guide; index=$indexedAfter channels/" +
                            "$programsAfter programs; merged visible guide $covered/${priorityIds.size} channels"
                    )
                    return@withContext
                }
                val mergedSnapshot = snapshot.copy(
                    favoriteGroups = current.snapshot.favoriteGroups,
                    favoriteChannels = current.snapshot.favoriteChannels,
                    hiddenGroups = current.snapshot.hiddenGroups,
                    groupOrder = current.snapshot.groupOrder,
                )
                setUiState(
                    current.copy(
                        snapshot = mergedSnapshot,
                        epgLoadingChannelIds = emptySet(),
                    )
                )
                val finalCoveragePct = (epgCoverageRatio(mergedSnapshot) * 100).toInt()
                lastCompleteEpgBackfillCompletedAt = System.currentTimeMillis()
                System.err.println("[EPG-Complete] merged full guide coverage=$finalCoveragePct%")
                if (finalCoveragePct < 80) {
                    AppLogger.breadcrumb(
                        tag = "IPTV",
                        message = "complete_epg_low_coverage channel_count=${countBucket(channels.size)} coverage=$finalCoveragePct",
                        severity = "warning"
                    )
                }
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (completeEpgBackfillJob === job) {
                    completeEpgBackfillJob = null
                    viewModelScope.launch {
                        setEpgBackfillInProgress(false)
                    }
                }
            }
        }
    }

    private fun requestVisibleCompleteEpgBackfill(priorityChannelIds: Collection<String> = emptyList()) {
        val isLargeList = isActiveLargeIptvList()
        val now = System.currentTimeMillis()
        if (now - lastVisibleForcedCompleteEpgAt < 60_000L) return
        lastVisibleForcedCompleteEpgAt = now
        if (isLargeList) {
            System.err.println("[EPG-Complete] Visible guide unresolved on large paged list; skip on-device XMLTV during TV page")
            return
        }
        startCompleteEpgBackfill(force = true, priorityChannelIds = priorityChannelIds)
    }

    fun setQuery(query: String) {
        setUiState(_uiState.value.copy(query = query))
    }

    fun toggleFavoriteGroup(groupName: String) {
        viewModelScope.launch {
            iptvRepository.toggleFavoriteGroup(groupName)
            scheduleIptvCloudSync()
        }
    }

    fun toggleFavoriteChannel(channelId: String) {
        viewModelScope.launch {
            iptvRepository.toggleFavoriteChannel(channelId)
            scheduleIptvCloudSync()
        }
    }

    fun setFavoriteChannel(channelId: String, favorite: Boolean) {
        viewModelScope.launch {
            iptvRepository.setFavoriteChannel(channelId, favorite)
            scheduleIptvCloudSync()
        }
    }

    fun moveFavoriteChannelUp(channelId: String) = moveFavoriteChannel(channelId, -1)

    fun moveFavoriteChannelDown(channelId: String) = moveFavoriteChannel(channelId, +1)

    private fun moveFavoriteChannel(channelId: String, delta: Int) {
        viewModelScope.launch {
            iptvRepository.moveFavoriteChannel(channelId, delta)
            scheduleIptvCloudSync()
        }
    }

    fun toggleHiddenGroup(groupName: String) {
        toggleHiddenGroup(null, groupName)
    }

    fun toggleHiddenGroup(playlistId: String?, groupName: String) {
        viewModelScope.launch {
            val targetPlaylistId = playlistId?.trim().orEmpty()
            if (targetPlaylistId.isNotBlank()) {
                iptvRepository.toggleHiddenGroup(targetPlaylistId, groupName)
            } else {
                val config = iptvRepository.observeConfig().first()
                val activePlaylists = config.playlists.filter { it.enabled }.map { it.id }
                activePlaylists.forEach { activePlaylistId ->
                    iptvRepository.toggleHiddenGroup(activePlaylistId, groupName)
                }
            }
            scheduleIptvCloudSync()
        }
    }

    fun toggleLockedGroup(playlistId: String?, groupName: String) {
        val targetPlaylistId = playlistId?.trim().orEmpty()
        if (targetPlaylistId.isBlank() || groupName.isBlank()) return
        viewModelScope.launch {
            iptvRepository.toggleLockedGroup(targetPlaylistId, groupName)
            scheduleIptvCloudSync()
        }
    }

    fun prefetchVisibleCategoryEpg(
        channelIds: List<String>,
        selectedChannelId: String?,
        eagerLimit: Int = 96,
        backgroundLimit: Int = 640,
        allowFocusedNetworkRefresh: Boolean = false
    ) {
        if (channelIds.isEmpty()) return
        val largeList = isActiveLargeIptvList()
        val firstPaintLimit = if (largeList) 8 else 28
        val selectedId = selectedChannelId
            ?.takeIf { it in channelIds }
            ?: channelIds.firstOrNull()
        val orderedIds = buildList {
            selectedId?.let { add(it) }
            channelIds.forEach { id ->
                if (id != selectedId) add(id)
            }
        }
        if (orderedIds.isEmpty()) return

        val currentState = _uiState.value
        val favoriteIds = currentState.snapshot.favoriteChannels
            .toHashSet()
        val currentNowNext = currentState.snapshot.nowNext
        val missingCount = orderedIds.count { id ->
            !hasUsefulVisibleGuideData(currentNowNext[id])
        }
        if (missingCount == 0) return

        val refreshKey = buildString {
            append(_uiState.value.config.syncSignature())
            append('|')
            append(selectedId.orEmpty())
            append('|')
            append(orderedIds.size)
            append('|')
            append(eagerLimit)
            append('|')
            append(orderedIds.firstOrNull().orEmpty())
            append('|')
            append(orderedIds.lastOrNull().orEmpty())
        }
        val now = System.currentTimeMillis()
        if (refreshKey == lastVisibleEpgRefreshKey && now - lastVisibleEpgRefreshAt < 20_000L) return

        lastVisibleEpgRefreshKey = refreshKey
        lastVisibleEpgRefreshAt = now
        val requestLimit = maxOf(firstPaintLimit, eagerLimit, backgroundLimit)
            .coerceAtMost(orderedIds.size)
            .coerceAtMost(if (largeList) 36 else 240)
        val missingIds = orderedIds
            .filterNot { id ->
                hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id])
            }
            .take(requestLimit)
        if (missingIds.isEmpty()) return

        if (largeList) {
            viewModelScope.launch {
                val firstPaintIds = missingIds
                    .take(maxOf(firstPaintLimit, eagerLimit).coerceAtMost(orderedIds.size))
                    .toCollection(LinkedHashSet())
                val startedAt = System.currentTimeMillis()
                markEpgLoading(firstPaintIds)
                refreshGuideFromCache(firstPaintIds)
                val resolved = firstPaintIds.count { id ->
                    hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id])
                }
                System.err.println(
                    "[EPG-StartupCache] visible=$resolved/${firstPaintIds.size} " +
                        "selected=${selectedId.orEmpty()} in ${System.currentTimeMillis() - startedAt}ms"
                )
                val unresolved = firstPaintIds
                    .filterNot { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) }
                    .toCollection(LinkedHashSet())
                val favoriteUnresolved = unresolved
                    .asSequence()
                    .filter { favoriteIds.contains(it) }
                    .take(LargeListFavoriteEpgPasses)
                    .toCollection(LinkedHashSet())
                if (favoriteUnresolved.isNotEmpty()) {
                    System.err.println(
                        "[EPG-StartupCache] large favorite network refresh=${favoriteUnresolved.size}/${unresolved.size}"
                    )
                    val claimedIds = claimEpgNetworkRefresh(
                        favoriteUnresolved,
                        allowLargeListFocusedRefresh = true
                    )
                    val refreshed = if (claimedIds.isNotEmpty()) {
                        try {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    iptvRepository.refreshEpgForChannels(
                                        claimedIds,
                                        maxChannels = claimedIds.size,
                                        preferFullCatchupHistory = false
                                    )
                                }.getOrNull()
                            }
                        } finally {
                            releaseEpgNetworkRefresh(claimedIds)
                        }
                    } else {
                        null
                    }
                    if (!refreshed.isNullOrEmpty()) {
                        mergeNowNext(refreshed)
                    }
                }
                val remainingUnresolved = unresolved - favoriteUnresolved
                val focusedRefreshIds = if (allowFocusedNetworkRefresh) {
                    remainingUnresolved
                } else if (remainingUnresolved.isNotEmpty()) {
                    // A large IPTV list can have an empty local EPG index on the
                    // first run after migration. Fetch a tiny visible batch so the
                    // guide does not sit on "Guide pending" forever, but keep it
                    // capped to avoid hurting navigation/playback.
                    remainingUnresolved.take(LargeListFocusedNetworkEpgLimit)
                } else {
                    emptyList()
                }
                if (focusedRefreshIds.isNotEmpty()) {
                    System.err.println(
                        "[EPG-StartupCache] focused network refresh=${focusedRefreshIds.size}/${unresolved.size}"
                    )
                    val claimedIds = claimEpgNetworkRefresh(
                        focusedRefreshIds,
                        allowLargeListFocusedRefresh = true
                    )
                    val refreshed = if (claimedIds.isNotEmpty()) {
                        try {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    iptvRepository.refreshEpgForChannels(
                                        claimedIds,
                                        maxChannels = claimedIds.size,
                                        preferFullCatchupHistory = false
                                    )
                                }.getOrNull()
                            }
                        } finally {
                            releaseEpgNetworkRefresh(claimedIds)
                        }
                    } else {
                        null
                    }
                    if (!refreshed.isNullOrEmpty()) {
                        mergeNowNext(refreshed)
                    }
                }
                val delayedFavoritePass = orderedIds
                    .asSequence()
                    .filter { favoriteIds.contains(it) }
                    .filterNot { it in firstPaintIds }
                    .filterNot { hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[it]) }
                    .take(LargeListFavoritePrefetchLookahead)
                    .toList()
                if (delayedFavoritePass.isNotEmpty()) {
                    enqueueVisibleEpgRefresh(delayedFavoritePass, selectedId)
                }
                finishEpgAttempt(firstPaintIds.filterNot { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) })
                clearEpgLoading(firstPaintIds)
            }
            return
        }

        markEpgLoading(missingIds)
        enqueueVisibleEpgRefresh(missingIds, selectedId)
    }

    fun refreshCurrentChannelEpg(channelId: String?, forceNetworkForLargeList: Boolean = false) {
        val id = channelId?.trim().orEmpty()
        if (id.isBlank()) return
        val now = System.currentTimeMillis()
        val lastRefreshAt = currentChannelEpgRefreshAt[id] ?: 0L
        if (now - lastRefreshAt < CurrentChannelEpgRefreshThrottleMs) return
        currentChannelEpgRefreshAt[id] = now
        while (currentChannelEpgRefreshAt.size > 160) {
            val firstKey = currentChannelEpgRefreshAt.keys.firstOrNull() ?: break
            currentChannelEpgRefreshAt.remove(firstKey)
        }

        markEpgLoading(setOf(id))
        viewModelScope.launch {
            refreshGuideFromCache(setOf(id))
            val afterCacheState = _uiState.value
            val channel = afterCacheState.channelLookup[id]
                ?: lookupChannelById(afterCacheState, id)
            val cachedGuide = afterCacheState.snapshot.nowNext[id]
            val largeList = isActiveLargeIptvList()
            val currentFavoriteIds = afterCacheState.snapshot.favoriteChannels.toSet()
            val needsCatchupHistory = supportsCatchup(channel) && !hasRecentCatchupHistory(channel, cachedGuide)
            val needsAiredHistory = !largeList && !hasRecentAiredHistory(cachedGuide)
            val needsFullHistory = needsCatchupHistory || needsAiredHistory
            if (largeList) {
                val cacheGuide = afterCacheState.snapshot.nowNext[id]
                val shouldNetwork = forceNetworkForLargeList || currentFavoriteIds.contains(id)
                System.err.println(
                    "[EPG-Current] largeList channel=$id cached=${hasUsefulVisibleGuideData(cacheGuide)} " +
                    "force=$forceNetworkForLargeList fav=${currentFavoriteIds.contains(id)}"
                )
                // Current/next from the local index is enough while browsing.
                // Fetching a complete XMLTV file merely because a catch-up
                // channel has fewer than six past entries caused every category
                // switch on large playlists to start a 25MB+ parse and GC storm.
                // The fullscreen guide requests catch-up history explicitly.
                if (hasUsefulVisibleGuideData(cacheGuide) || !shouldNetwork) {
                    clearEpgLoading(setOf(id))
                    return@launch
                }
            }
            if (hasRichSelectedGuideData(cachedGuide) && !needsFullHistory) {
                clearEpgLoading(setOf(id))
                return@launch
            }
            System.err.println(
                "[EPG-Current] refreshing channel=$id fullHistory=$needsFullHistory " +
                    "catchup=$needsCatchupHistory aired=$needsAiredHistory recent=${recentCatchupCount(cachedGuide)}"
            )
            val claimedIds = if (needsFullHistory) epgRefreshRequests.claimArchive(id) else claimEpgNetworkRefresh(
                setOf(id),
                allowLargeListFocusedRefresh = forceNetworkForLargeList || currentFavoriteIds.contains(id)
            )
            if (claimedIds.isEmpty()) {
                clearEpgLoading(setOf(id))
                return@launch
            }
            val refreshed = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        iptvRepository.refreshEpgForChannels(
                            channelIds = claimedIds,
                            maxChannels = 1,
                            preferFullCatchupHistory = needsFullHistory
                        )
                    }.getOrNull()
                }
            } finally {
                releaseEpgNetworkRefresh(claimedIds)
            }
            if (!refreshed.isNullOrEmpty()) {
                mergeNowNext(refreshed)
            } else {
                finishEpgAttempt(setOf(id))
            }
        }
    }

    fun refreshCatchupHistoryForChannel(channelId: String?, knownChannel: IptvChannel? = null) {
        val id = channelId?.trim().orEmpty()
        if (id.isBlank()) return
        viewModelScope.launch {
            val current = _uiState.value
            val channel = knownChannel?.takeIf { it.id == id }
                ?: current.channelLookup[id] ?: lookupChannelById(current, id)
            val now = System.currentTimeMillis()
            if (supportsCatchup(channel) && hasRecentCatchupHistory(channel, current.snapshot.nowNext[id], now)) return@launch
            val lastRefreshAt = catchupHistoryRefreshAt[id] ?: 0L
            if (now - lastRefreshAt < RichCatchupRefreshThrottleMs) return@launch

            catchupHistoryRefreshAt[id] = now
            while (catchupHistoryRefreshAt.size > 120) {
                val firstKey = catchupHistoryRefreshAt.keys.firstOrNull() ?: break
                catchupHistoryRefreshAt.remove(firstKey)
            }

            markEpgLoading(setOf(id))
            System.err.println(
                "[EPG-Catchup] refreshing history channel=$id " +
                    "recent=${recentCatchupCount(current.snapshot.nowNext[id], now)}"
            )
            val indexedHistory = withContext(Dispatchers.IO) {
                iptvRepository.indexedCatchupGuide(id)
            }
            if (indexedHistory.isNotEmpty()) mergeNowNext(indexedHistory)
            val afterCache = _uiState.value
            if (!supportsCatchup(channel) || hasRecentCatchupHistory(channel, afterCache.snapshot.nowNext[id])) {
                System.err.println(
                    "[EPG-Catchup] cache satisfied channel=$id " +
                        "recent=${recentCatchupCount(afterCache.snapshot.nowNext[id])}"
                )
                clearEpgLoading(setOf(id))
                return@launch
            }
            val claimedIds = epgRefreshRequests.claimArchive(id)
            if (claimedIds.isEmpty()) {
                clearEpgLoading(setOf(id))
                return@launch
            }
            val refreshed = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        iptvRepository.refreshEpgForChannels(
                            channelIds = claimedIds,
                            maxChannels = 1,
                            preferFullCatchupHistory = true
                        )
                    }.getOrNull()
                }
            } finally {
                releaseEpgNetworkRefresh(claimedIds)
            }
            if (!refreshed.isNullOrEmpty()) {
                System.err.println(
                    "[EPG-Catchup] refreshed channel=$id keys=${refreshed.size} " +
                        "recent=${recentCatchupCount(refreshed[id])}"
                )
                mergeNowNext(refreshed)
            } else {
                System.err.println("[EPG-Catchup] no history returned channel=$id")
                finishEpgAttempt(setOf(id))
            }
        }
    }

    private fun enqueueVisibleEpgRefresh(channelIds: List<String>, selectedChannelId: String?) {
        val shouldRestart = synchronized(visibleEpgQueueLock) {
            val selectedId = selectedChannelId?.takeIf { it in channelIds }
            val selectedChanged = selectedId != null && selectedId != pendingVisibleEpgSelectedChannelId
            if (selectedChanged) {
                pendingVisibleEpgChannelIds.clear()
            }
            selectedId?.let { pendingVisibleEpgSelectedChannelId = it }
            channelIds.forEach { id ->
                if (id.isNotBlank()) {
                    pendingVisibleEpgChannelIds.add(id)
                }
            }
            selectedChanged
        }
        if (shouldRestart && visibleEpgRefreshJob?.isActive == true) {
            visibleEpgRefreshJob?.cancel()
            visibleEpgRefreshJob = null
        }
        startVisibleEpgDrain()
    }

    private fun startVisibleEpgDrain() {
        if (visibleEpgRefreshJob?.isActive == true) return
        visibleEpgRefreshJob = viewModelScope.launch {
            delay(120L)
            var pass = 0
            while (true) {
                val drain = drainVisibleEpgBatch(
                    maxChannels = when (pass) {
                        0 -> 18
                        1 -> 32
                        else -> 48
                    }
                )
                val batch = drain.ids
                if (batch.isEmpty()) break

                val batchSet = batch.toCollection(LinkedHashSet())
                markEpgLoading(batchSet)
                runCatching {
                    val activeLargeList = isActiveLargeIptvList()
                    val cacheLoaded = kotlinx.coroutines.withTimeoutOrNull(if (activeLargeList) 900L else 1_800L) {
                        refreshGuideFromCache(batchSet)
                        true
                    } == true
                    if (!cacheLoaded) {
                        System.err.println("[EPG-Category] cache lookup skipped after timeout for ${batchSet.size} visible channels")
                    }
                    if (activeLargeList) {
                        val resolved = batchSet.count { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) }
                        System.err.println("[EPG-Category] large cache-only resolved=$resolved/${batchSet.size}")
                        val unresolved = batchSet
                            .filterNot { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) }
                            .toCollection(LinkedHashSet())
                        if (unresolved.isNotEmpty() && batchSet.size <= LargeListFocusedNetworkEpgLimit) {
                            System.err.println("[EPG-Category] large focused network refresh=${unresolved.size}")
                            val claimedIds = claimEpgNetworkRefresh(
                                unresolved,
                                allowLargeListFocusedRefresh = true
                            )
                            val refreshed = if (claimedIds.isNotEmpty()) {
                                try {
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            iptvRepository.refreshEpgForChannels(
                                                claimedIds,
                                                maxChannels = claimedIds.size,
                                                preferFullCatchupHistory = false
                                            )
                                        }.getOrNull()
                                    }
                                } finally {
                                    releaseEpgNetworkRefresh(claimedIds)
                                }
                            } else {
                                null
                            }
                            if (!refreshed.isNullOrEmpty()) {
                                mergeNowNext(refreshed)
                            }
                        }
                        finishEpgAttempt(batchSet.filterNot { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) })
                        return@runCatching
                    }

                    val selectedMissingId = drain.selectedId
                        ?.takeIf { id -> id in batchSet && !hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) }
                    if (selectedMissingId != null) {
                        System.err.println("[EPG-Category] selected-first channel=$selectedMissingId pass=$pass")
                        val claimedIds = claimEpgNetworkRefresh(setOf(selectedMissingId))
                        val selectedRefresh = if (claimedIds.isNotEmpty()) {
                            try {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        iptvRepository.refreshEpgForChannels(
                                            claimedIds,
                                            maxChannels = 1,
                                            preferFullCatchupHistory = false
                                        )
                                    }.getOrNull()
                                }
                            } finally {
                                releaseEpgNetworkRefresh(claimedIds)
                            }
                        } else {
                            null
                        }
                        if (!selectedRefresh.isNullOrEmpty()) {
                            mergeNowNext(selectedRefresh)
                        }
                    }

                    val missingIds = batch
                        .filterNot { id -> hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id]) }
                    if (missingIds.isNotEmpty()) {
                        System.err.println("[EPG-Category] queued=${missingIds.size} pass=$pass selected=${drain.selectedId.orEmpty()}")
                        val claimedIds = claimEpgNetworkRefresh(missingIds.toSet())
                        val refreshed = if (claimedIds.isNotEmpty()) {
                            try {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        iptvRepository.refreshEpgForChannels(
                                            claimedIds,
                                            maxChannels = claimedIds.size,
                                            preferFullCatchupHistory = false
                                        )
                                    }.getOrNull()
                                }
                            } finally {
                                releaseEpgNetworkRefresh(claimedIds)
                            }
                        } else {
                            null
                        }
                        if (!refreshed.isNullOrEmpty()) {
                            mergeNowNext(refreshed)
                        }
                    }
                }.onFailure { error ->
                    AppLogger.recordException(
                        throwable = error,
                        context = mapOf(
                            "error_area" to "IPTV",
                            "iptv_phase" to "visible_epg_prefetch",
                            "channel_count" to batch.size.toString()
                        )
                    )
                }
                val unresolvedIds = batchSet.filterNot { id ->
                    hasUsefulVisibleGuideData(_uiState.value.snapshot.nowNext[id])
                }
                if (unresolvedIds.isNotEmpty()) {
                    val current = _uiState.value
                    val hasGuideSource = current.hasPotentialGuideSource && hasNetworkEpgSource(current.config)
                    val fullGuideRecentlyCompleted = lastCompleteEpgBackfillCompletedAt > 0L &&
                        System.currentTimeMillis() - lastCompleteEpgBackfillCompletedAt < 5 * 60_000L
                    val waitingForFullGuide = current.epgBackfillInProgress ||
                        (hasGuideSource && !fullGuideRecentlyCompleted)
                    if (waitingForFullGuide) {
                        if (isActiveLargeIptvList()) {
                            finishEpgAttempt(unresolvedIds)
                        } else {
                            clearEpgLoading(unresolvedIds)
                            if (!current.epgBackfillInProgress) {
                                requestVisibleCompleteEpgBackfill()
                            }
                        }
                    } else {
                        finishEpgAttempt(unresolvedIds)
                    }
                }
                pass += 1
                delay(60L)
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (visibleEpgRefreshJob === job) {
                    visibleEpgRefreshJob = null
                }
            }
        }
    }

    private fun drainVisibleEpgBatch(maxChannels: Int): VisibleEpgDrain {
        if (maxChannels <= 0) return VisibleEpgDrain(emptyList(), null)
        val currentNowNext = _uiState.value.snapshot.nowNext
        return synchronized(visibleEpgQueueLock) {
            if (pendingVisibleEpgChannelIds.isEmpty()) return@synchronized VisibleEpgDrain(emptyList(), null)
            val batch = ArrayList<String>(maxChannels)
            val selectedAtStart = pendingVisibleEpgSelectedChannelId

            fun takePending(id: String?) {
                if (id.isNullOrBlank() || batch.size >= maxChannels) return
                if (pendingVisibleEpgChannelIds.remove(id) && !hasUsefulVisibleGuideData(currentNowNext[id])) {
                    batch += id
                }
            }

            takePending(pendingVisibleEpgSelectedChannelId)
            val iterator = pendingVisibleEpgChannelIds.iterator()
            while (iterator.hasNext() && batch.size < maxChannels) {
                val id = iterator.next()
                iterator.remove()
                if (!hasUsefulVisibleGuideData(currentNowNext[id])) {
                    batch += id
                }
            }
            val selectedId = pendingVisibleEpgSelectedChannelId
            if (selectedId == null || selectedId !in pendingVisibleEpgChannelIds) {
                pendingVisibleEpgSelectedChannelId = null
            }
            VisibleEpgDrain(batch, selectedAtStart?.takeIf { it in batch })
        }
    }

    fun moveGroupUp(groupName: String) {
        moveGroupUp(null, groupName)
    }

    // Reordering reads the visible group list (which can hit the paged channel
    // store) and then writes the new order, so it runs off the main thread.
    fun moveGroupUp(playlistId: String?, groupName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val targetPlaylistId = playlistId?.trim().orEmpty()
            if (targetPlaylistId.isNotBlank()) {
                iptvRepository.moveGroupUp(targetPlaylistId, groupName, currentVisiblePlaylistGroups(targetPlaylistId))
            } else {
                val config = iptvRepository.observeConfig().first()
                val activePlaylists = config.playlists.filter { it.enabled }.map { it.id }
                activePlaylists.forEach { activePlaylistId ->
                    iptvRepository.moveGroupUp(activePlaylistId, groupName, currentVisiblePlaylistGroups(activePlaylistId))
                }
            }
            scheduleIptvCloudSync()
        }
    }

    fun moveGroupToTop(groupName: String) {
        moveGroupToTop(null, groupName)
    }

    fun moveGroupToTop(playlistId: String?, groupName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val targetPlaylistId = playlistId?.trim().orEmpty()
            if (targetPlaylistId.isNotBlank()) {
                iptvRepository.moveGroupToTop(targetPlaylistId, groupName, currentVisiblePlaylistGroups(targetPlaylistId))
            } else {
                val config = iptvRepository.observeConfig().first()
                val activePlaylists = config.playlists.filter { it.enabled }.map { it.id }
                activePlaylists.forEach { activePlaylistId ->
                    iptvRepository.moveGroupToTop(activePlaylistId, groupName, currentVisiblePlaylistGroups(activePlaylistId))
                }
            }
            scheduleIptvCloudSync()
        }
    }

    fun moveGroupDown(groupName: String) {
        moveGroupDown(null, groupName)
    }

    fun moveGroupDown(playlistId: String?, groupName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val targetPlaylistId = playlistId?.trim().orEmpty()
            if (targetPlaylistId.isNotBlank()) {
                iptvRepository.moveGroupDown(targetPlaylistId, groupName, currentVisiblePlaylistGroups(targetPlaylistId))
            } else {
                val config = iptvRepository.observeConfig().first()
                val activePlaylists = config.playlists.filter { it.enabled }.map { it.id }
                activePlaylists.forEach { activePlaylistId ->
                    iptvRepository.moveGroupDown(activePlaylistId, groupName, currentVisiblePlaylistGroups(activePlaylistId))
                }
            }
            scheduleIptvCloudSync()
        }
    }

    private fun currentVisiblePlaylistGroups(playlistId: String? = null): List<String> {
        val targetPlaylistId = playlistId?.trim().orEmpty()
        if (targetPlaylistId.isNotBlank() && iptvRepository.pagedChannelsReady()) {
            // hiddenGroups are `playlistId|groupName` keys; narrow to this
            // playlist's hidden names so cross-source groups are unaffected.
            val hidden = _uiState.value.snapshot.hiddenGroups
                .mapTo(HashSet()) { PlaylistGroupKey(it).groupName.trim() }
            return iptvRepository.pagedPlaylistGroupCounts()
                .asSequence()
                .filter { (id, _, _) -> id == targetPlaylistId }
                .map { (_, group, _) -> group.trim() }
                .filter { it.isNotBlank() && it !in hidden }
                .distinct()
                .toList()
        }
        val snapshot = _uiState.value.snapshot
        val hidden = snapshot.hiddenGroups
            .mapTo(HashSet()) { PlaylistGroupKey(it).groupName.trim() }
        return snapshot.grouped.keys
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it !in hidden }
            .distinct()
            .toList()
    }

    fun rememberTvSession(
        lastChannelId: String? = null,
        lastGroupName: String? = null,
        lastFocusedZone: String = "GUIDE",
        markOpened: Boolean = false
    ) {
        val current = _uiState.value.tvSession
        val normalizedChannelId = lastChannelId.orEmpty().trim().ifBlank { current.lastChannelId }
        val normalizedGroupName = lastGroupName.orEmpty().trim().ifBlank { current.lastGroupName }
        val normalizedFocusZone = lastFocusedZone.trim().ifBlank { current.lastFocusedZone.ifBlank { "GUIDE" } }
        val channelChanged = normalizedChannelId.isNotBlank() && normalizedChannelId != current.lastChannelId
        val recentChannelIds = if (normalizedChannelId.isNotBlank() && (markOpened || channelChanged)) {
            current.recentChannelIds
                .filterNot { it == normalizedChannelId }
                .plus(normalizedChannelId)
                .takeLast(40)
        } else {
            current.recentChannelIds
        }
        val next = current.copy(
            lastChannelId = normalizedChannelId,
            lastGroupName = normalizedGroupName,
            lastFocusedZone = normalizedFocusZone,
            lastOpenedAt = if (markOpened || channelChanged) System.currentTimeMillis() else current.lastOpenedAt,
            recentChannelIds = recentChannelIds
        )
        if (next == current) return

        _uiState.value = _uiState.value.copy(tvSession = next)
        maybeWarmStartupGuide()
        tvSessionSaveJob?.cancel()
        tvSessionSaveJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(if (markOpened || channelChanged) 0L else 220L)
            iptvRepository.saveTvSessionState(next)
            // The session is not urgent for other devices, and a push serialises the whole
            // account snapshot (seconds of CPU and GC on a TV). Mark the state dirty now, so
            // the next sync (this one, periodic or on resume) carries it, and push once the
            // user has stopped zapping. Group and focus changes alone wait for that next sync.
            cloudSyncRepository.markLocalStateDirty()
            if (markOpened || channelChanged) {
                scheduleIptvCloudSync(delayMs = TV_SESSION_CLOUD_SYNC_DELAY_MS)
            }
        }
    }

    internal fun saveNightAudio(on: Boolean) {
        com.arflix.tv.ui.screens.tv.live.LivePlayerPrefs.saveNightAudio(context, on)
        cloudSyncRepository.uploadSoon("live night audio")
    }

    internal fun rememberPlaybackHls(rawUrl: String, headers: Map<String, String>, playbackUrl: String) {
        iptvPlaybackUrlResolver.rememberHls(rawUrl, headers, playbackUrl)
    }

    /**
     * Add-on channels ask their add-on for a stream at tune time, which takes seconds. Ask
     * ahead for the channels the user is likely to tune next. [warmFirst] channels (the one
     * in focus) also get their format probe done, so the tune skips that round trip too.
     */
    internal fun prefetchAddonStreams(channels: List<IptvChannel>, warmFirst: Int = 1) {
        val addonChannels = channels.filter { AddonLiveChannels.isAddonChannelId(it.id) }
        if (addonChannels.isEmpty()) {
            iptvRepository.prefetchAddonChannelStreams(emptyList())
            return
        }
        val warmIds = addonChannels.take(warmFirst).mapTo(HashSet()) { it.id }
        iptvRepository.prefetchAddonChannelStreams(addonChannels) { channel, stream ->
            if (channel.id in warmIds) {
                iptvPlaybackUrlResolver.resolve(rawUrl = stream.url, headers = channel.requestHeaders)
            }
        }
    }

    /** Prefetches the last, recent and favourite add-on channels once channels are known. */
    internal fun prefetchStartupAddonStreams() {
        val state = _uiState.value
        val session = state.tvSession
        val ids = (listOfNotNull(session.lastChannelId) + session.recentChannelIds + state.snapshot.favoriteChannels)
            .filter { AddonLiveChannels.isAddonChannelId(it) }
            .distinct()
            .take(StartupAddonPrefetchLimit)
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val channels = ids.mapNotNull { id ->
                _uiState.value.channelLookup[id] ?: runCatching { lookupChannelById(_uiState.value, id) }.getOrNull()
            }
            prefetchAddonStreams(channels, warmFirst = 1)
        }
    }

    internal suspend fun resolvePlayableStreamUrl(
        channel: IptvChannel,
        program: IptvProgram? = null,
        forceRefresh: Boolean = false,
        catchupAttempt: Int = 0,
        probeKnownUrl: Boolean = false,
    ): IptvPlaybackTarget {
        val sourceUrl = if (program != null) {
            iptvRepository.resolvePlayableCatchupUrl(channel, program, catchupAttempt)
        } else {
            channel.streamUrl
        }
        // On the backup server when the source's main URL failed. An add-on channel is asked
        // for its stream now; a retry moves on to the add-on's next stream.
        val rawUrl = if (program == null && AddonLiveChannels.isAddonChannelId(channel.id)) {
            iptvRepository.resolveAddonChannelStream(channel, nextSource = forceRefresh)?.url
                ?: throw IllegalStateException(context.appString(R.string.live_diag_no_playable_stream))
        } else {
            iptvRepository.applySourceFailover(channel, sourceUrl)
        }
        val resolvedUrl = resolveStalkerStreamIfNeeded(
            rawUrl = rawUrl,
            channel = channel,
            isCatchup = program != null,
            forceRefresh = forceRefresh,
        )
        return iptvPlaybackUrlResolver.resolve(
            rawUrl = resolvedUrl,
            headers = channel.requestHeaders,
            forceRefresh = forceRefresh,
            probeKnownUrl = probeKnownUrl,
        )
    }

    private suspend fun resolveStalkerStreamIfNeeded(
        rawUrl: String,
        channel: IptvChannel,
        isCatchup: Boolean,
        forceRefresh: Boolean,
    ): String {
        val trimmed = rawUrl.trim()
        val channelId = channel.id
        if (!channelId.startsWith("stalker:")) return trimmed
        if (StalkerPortalSupport.canPlayDirectLiveStream(channel, trimmed, isCatchup)) return trimmed
        val cacheKey = StalkerPortalSupport.streamCacheKey(channelId, trimmed)

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(resolvedStalkerStreamCache) {
                resolvedStalkerStreamCache[cacheKey]
                    ?.takeIf { now - it.resolvedAtMs <= StalkerStreamCacheTtlMs }
                    ?.let { return it.url }
            }
        }

        val resolved = withContext(Dispatchers.IO) {
            iptvRepository.resolveStalkerStreamUrl(channelId, trimmed)
        }?.trim().orEmpty()
        // Falling back to the raw `cmd` used to hand the player an unroutable
        // placeholder ("http://localhost/ch/1234_") whenever create_link failed. The
        // player then spent three attempts on an address that can never work before
        // the error banner showed. Fail loudly instead; the caller turns the message
        // into the diagnostic banner right away.
        val rawAddress = StalkerPortalSupport.sanitizePlaybackCommand(trimmed)
        val playable = resolved.ifBlank {
            if (StalkerPortalSupport.isRoutableStreamAddress(rawAddress)) rawAddress else ""
        }
        if (playable.isBlank()) {
            throw IllegalStateException(context.appString(R.string.live_diag_no_playable_stream))
        }
        synchronized(resolvedStalkerStreamCache) {
            resolvedStalkerStreamCache[cacheKey] = CachedStalkerStream(playable, now)
            while (resolvedStalkerStreamCache.size > 200) {
                val firstKey = resolvedStalkerStreamCache.keys.firstOrNull() ?: break
                resolvedStalkerStreamCache.remove(firstKey)
            }
        }
        return playable
    }

    private fun setUiState(nextState: TvUiState) {
        val previous = _uiState.value
        if (canReusePreparedContent(previous, nextState)) {
            _uiState.value = nextState.copy(
                channelLookup = previous.channelLookup,
                groups = previous.groups,
                channelsByGroup = previous.channelsByGroup
            )
        } else {
            val revision = ++preparedContentRevision
            preparedContentJob?.cancel()
            _uiState.value = nextState.copy(
                channelLookup = previous.channelLookup,
                groups = previous.groups,
                channelsByGroup = previous.channelsByGroup
            )
            preparedContentJob = viewModelScope.launch(Dispatchers.Default) {
                val prepared = setPreparedContent(nextState)
                withContext(Dispatchers.Main.immediate) {
                    if (revision == preparedContentRevision) {
                        val latest = _uiState.value
                        _uiState.value = latest.copy(
                            channelLookup = prepared.channelLookup,
                            groups = prepared.groups,
                            channelsByGroup = prepared.channelsByGroup
                        )
                    }
                }
            }
        }
    }

    private fun logIptvRefreshFailure(
        error: Throwable,
        phase: String,
        force: Boolean,
        forceEpg: Boolean,
        hasExistingChannels: Boolean
    ) {
        val message = error.message.orEmpty()
        val expected = error is IptvLoadTimeoutException ||
            message.contains(context.appString(R.string.iptv_no_channels), ignoreCase = true) ||
            message.contains(context.appString(R.string.iptv_xtream_timeout), ignoreCase = true)

        if (expected) {
            AppLogger.breadcrumb(
                tag = "IPTV",
                message = "$phase soft_fail force=$force force_epg=$forceEpg had_existing=$hasExistingChannels reason=${error::class.java.simpleName}",
                severity = "warning"
            )
            return
        }

        AppLogger.recordException(
            throwable = error,
            context = mapOf(
                "error_area" to "IPTV",
                "iptv_phase" to phase,
                "force_playlist_reload" to force.toString(),
                "force_epg_reload" to forceEpg.toString(),
                "had_existing_channels" to hasExistingChannels.toString()
            )
        )
    }

    private fun canReusePreparedContent(previous: TvUiState, next: TvUiState): Boolean {
        val previousSnapshot = previous.snapshot
        val nextSnapshot = next.snapshot
        return previous.query == next.query &&
            previousSnapshot.channels === nextSnapshot.channels &&
            previousSnapshot.grouped === nextSnapshot.grouped &&
            previousSnapshot.favoriteChannels == nextSnapshot.favoriteChannels &&
            previousSnapshot.favoriteGroups == nextSnapshot.favoriteGroups &&
            previousSnapshot.hiddenGroups == nextSnapshot.hiddenGroups &&
            previousSnapshot.groupOrder == nextSnapshot.groupOrder
    }

    private fun maybeWarmStartupGuide() {
        val state = _uiState.value
        if (state.channelsByGroup.isEmpty()) return
        val largeList = isActiveLargeIptvList()

        val warmGroups = buildStartupWarmGroups(state)
        if (warmGroups.isEmpty()) return
        val warmChannels = buildList {
            warmGroups.forEachIndexed { index, groupName ->
                val limit = when {
                    largeList && (groupName == FAVORITES_GROUP_NAME || index == 0) -> 48
                    largeList -> 16
                    groupName == FAVORITES_GROUP_NAME || index == 0 -> 96
                    else -> 56
                }
                addAll(state.channelsByGroup[groupName].orEmpty().take(limit))
            }
        }
            .distinctBy { it.id }
        if (warmChannels.isEmpty()) return

        val coverage = warmChannels.count { hasProgramData(state.snapshot.nowNext[it.id]) }
        if (coverage >= minOf(warmChannels.size, if (largeList) 12 else 24)) return

        val preferredSelectedId = state.tvSession.lastChannelId
            .takeIf { id -> id.isNotBlank() && warmChannels.any { channel -> channel.id == id } }
            ?: warmChannels.firstOrNull()?.id
        val warmupKey = buildString {
            append(warmGroups.joinToString(","))
            append('|')
            append(warmChannels.firstOrNull()?.id.orEmpty())
            append('|')
            append(warmChannels.size)
            append('|')
            append(preferredSelectedId.orEmpty())
        }
        if (warmupKey == startupGuideWarmupKey) return
        startupGuideWarmupKey = warmupKey

        prefetchVisibleCategoryEpg(
            channelIds = warmChannels.map { it.id },
            selectedChannelId = preferredSelectedId,
            eagerLimit = minOf(warmChannels.size, if (largeList) 32 else 96),
            backgroundLimit = minOf(warmChannels.size, if (largeList) 96 else 520)
        )
    }

    /** Channel menu > Fix guide: take another channel's guide (or none, or back to automatic). */
    fun setGuideSource(channelId: String, sourceChannelId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            iptvRepository.setGuideSource(channelId, sourceChannelId)
            scheduleIptvCloudSync()
        }
    }

    /** Channel menu > Fix guide: move a playlist's guide times by [minutes]. */
    fun setGuideOffset(playlistId: String, minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            iptvRepository.setGuideOffset(playlistId, minutes)
            scheduleIptvCloudSync()
        }
    }

    /** Channel menu and folder menu: names and folders of the user's own. */
    fun editChannels(change: (IptvTvArrangement) -> IptvTvArrangement) {
        viewModelScope.launch(Dispatchers.IO) {
            iptvRepository.editTvArrangement("channel names and folders", change)
            scheduleIptvCloudSync()
        }
    }

    private fun scheduleIptvCloudSync(delayMs: Long = 350L) {
        iptvCloudSyncJob?.cancel()
        iptvCloudSyncJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(delayMs)
            val firstAttempt = runCatching { cloudSyncRepository.pushToCloud(force = true) }.getOrNull()
            if (firstAttempt?.isFailure != false) {
                kotlinx.coroutines.delay(1_200L)
                runCatching { cloudSyncRepository.pushToCloud(force = true) }
            }
        }
    }
}

private const val TV_SESSION_CLOUD_SYNC_DELAY_MS = 60_000L

private fun buildStartupWarmGroups(state: TvUiState): List<String> {
    if (state.channelsByGroup.isEmpty()) return emptyList()
    val favoritesFirst = state.channelsByGroup[FAVORITES_GROUP_NAME]
        .orEmpty()
        .takeIf { it.isNotEmpty() }
        ?.let { listOf(FAVORITES_GROUP_NAME) }
        .orEmpty()
    val sessionGroup = state.tvSession.lastGroupName
        .takeIf { it.isNotBlank() && state.channelsByGroup[it].orEmpty().isNotEmpty() }
        ?.let(::listOf)
        .orEmpty()
    val favoriteGroups = state.snapshot.favoriteGroups
        .filter { state.channelsByGroup[it].orEmpty().isNotEmpty() }
    val netherlandsGroups = state.groups.filter { groupName ->
        state.channelsByGroup[groupName].orEmpty().isNotEmpty() && groupName.isPriorityStartupGroup()
    }
    val fallbackGroups = state.groups.filter { state.channelsByGroup[it].orEmpty().isNotEmpty() }
    return (favoritesFirst + sessionGroup + favoriteGroups + netherlandsGroups + fallbackGroups)
        .distinct()
        .take(16)
}

private fun buildPriorityEpgChannelIds(
    state: TvUiState,
    maxChannels: Int
): LinkedHashSet<String> {
    if (maxChannels <= 0 || state.channelsByGroup.isEmpty()) return LinkedHashSet()
    val selectedGroups = buildStartupWarmGroups(state)
    val result = LinkedHashSet<String>(maxChannels)
    selectedGroups.forEachIndexed { index, groupName ->
        if (result.size >= maxChannels) return@forEachIndexed
        val perGroupLimit = when {
            groupName == FAVORITES_GROUP_NAME -> 520
            index == 0 -> 420
            groupName.isPriorityStartupGroup() -> 280
            else -> 120
        }
        state.channelsByGroup[groupName].orEmpty()
            .asSequence()
            .take(perGroupLimit)
            .forEach { channel ->
                if (result.size < maxChannels) {
                    result.add(channel.id)
                }
            }
    }
    if (result.isEmpty()) {
        state.snapshot.channels.asSequence()
            .take(maxChannels)
            .forEach { result.add(it.id) }
    }
    return result
}

private fun isLargeIptvList(channelCount: Int): Boolean {
    return channelCount > LargeIptvListChannelCount
}

private fun guideCapableChannelCount(channels: List<IptvChannel>): Int {
    return channels.count { channel ->
        !channel.epgId.isNullOrBlank() || !channel.tvgName.isNullOrBlank()
    }.takeIf { it > 0 } ?: channels.size
}

private fun setPreparedContent(state: TvUiState): TvUiState {
    val preparedGroups = buildPreparedGroups(state.snapshot)
    val preparedChannelsByGroup = buildPreparedChannelsByGroup(
        snapshot = state.snapshot,
        query = state.query,
        groups = preparedGroups
    )
    return state.copy(
        channelLookup = state.snapshot.channels.associateBy { it.id },
        groups = preparedGroups,
        channelsByGroup = preparedChannelsByGroup
    )
}

private fun buildPreparedGroups(snapshot: IptvSnapshot): List<String> {
    val dynamicGroups = snapshot.grouped.keys.toList()
    // hiddenGroups are stored as `playlistId|groupName` keys (PlaylistGroupKey),
    // but the TV grid merges channels from every source under plain group
    // names. A group is therefore hidden when any source marks it hidden.
    val hiddenGroupNames = snapshot.hiddenGroups
        .mapTo(HashSet()) { PlaylistGroupKey(it).groupName.trim() }
    val visibleGroups = dynamicGroups.filterNot { hiddenGroupNames.contains(it.trim()) }
    val favorites = snapshot.favoriteGroups.filter { visibleGroups.contains(it) }
    val others = visibleGroups.filterNot { snapshot.favoriteGroups.contains(it) }
    val baseOrdered = if (snapshot.groupOrder.isNotEmpty()) {
        val orderMap = snapshot.groupOrder
            .mapIndexed { i, key -> PlaylistGroupKey(key).groupName to i }
            .associate { (groupName, i) -> groupName to i }
        (favorites + others).sortedBy { orderMap[it] ?: Int.MAX_VALUE }
    } else {
        favorites + others
    }
    val hasFavoriteChannelsInSnapshot = snapshot.favoriteChannels
        .toHashSet()
        .let { ids -> snapshot.channels.any { ids.contains(it.id) } }
    return if (hasFavoriteChannelsInSnapshot) {
        listOf(FAVORITES_GROUP_NAME) + baseOrdered
    } else {
        baseOrdered
    }
}

private fun buildPreparedChannelsByGroup(
    snapshot: IptvSnapshot,
    query: String,
    groups: List<String>
): Map<String, List<IptvChannel>> {
    if (groups.isEmpty()) return emptyMap()
    val trimmedQuery = query.trim().lowercase()
    val favoriteChannelIds = snapshot.favoriteChannels.toHashSet()
    return buildMap(groups.size) {
        groups.forEach { group ->
            val source = if (group == FAVORITES_GROUP_NAME) {
                if (favoriteChannelIds.isEmpty()) {
                    emptyList()
                } else {
                    val favoriteOrder = snapshot.favoriteChannels
                        .withIndex()
                        .associate { (index, id) -> id to index }
                    snapshot.channels
                        .filter { favoriteChannelIds.contains(it.id) }
                        .sortedBy { favoriteOrder[it.id] ?: Int.MAX_VALUE }
                }
            } else {
                snapshot.grouped[group].orEmpty()
            }
            put(group, filterTvChannels(source, trimmedQuery))
        }
    }
}

private fun String.isNetherlandsGroup(): Boolean {
    val tokens = lowercase()
        .split(TvVMRegexes.NON_ALPHA_NUM)
        .filter { it.isNotBlank() }
        .toSet()
    return "netherlands" in tokens || "nederland" in tokens || "nl" in tokens
}

private fun String.isPriorityStartupGroup(): Boolean {
    return isNetherlandsGroup() || lowercase().contains("4k")
}

private fun filterTvChannels(
    source: List<IptvChannel>,
    trimmedQuery: String
): List<IptvChannel> {
    if (trimmedQuery.isBlank()) return source
    return source.mapNotNull { channel ->
        val name = channel.name.lowercase()
        val groupName = channel.group.lowercase()
        val score = when {
            name.startsWith(trimmedQuery) -> 100
            name.contains(trimmedQuery) -> 80
            groupName.startsWith(trimmedQuery) -> 60
            groupName.contains(trimmedQuery) -> 45
            else -> 0
        }
        if (score > 0) channel to score else null
    }
        .sortedByDescending { it.second }
        .map { it.first }
}

private fun hasNetworkEpgSource(config: IptvConfig): Boolean {
    return config.epgUrl.isNotBlank() ||
        config.stalkerPortals.any { it.portalUrl.isNotBlank() } ||
        config.m3uUrl.isNotBlank() ||
        looksLikeXtream(config.m3uUrl) ||
        config.playlists.any { playlist ->
            playlist.enabled && (
                playlist.epgUrl.isNotBlank() ||
                    playlist.epgUrls.any { it.isNotBlank() } ||
                    playlist.m3uUrl.isNotBlank() ||
                    looksLikeXtream(playlist.m3uUrl) ||
                    looksLikeXtream(playlist.epgUrl)
                )
        }
}

private fun IptvConfig.hasConfiguredEpgSource(): Boolean {
    return epgUrl.isNotBlank() ||
        stalkerPortals.any { it.portalUrl.isNotBlank() } ||
        m3uUrl.isNotBlank() ||
        looksLikeXtream(m3uUrl) ||
        playlists.any { playlist ->
            playlist.enabled && (
                playlist.epgUrl.isNotBlank() ||
                    playlist.epgUrls.any { it.isNotBlank() } ||
                    playlist.m3uUrl.isNotBlank() ||
                    looksLikeXtream(playlist.m3uUrl) ||
                    looksLikeXtream(playlist.epgUrl)
                )
        }
}

private fun looksLikeXtream(url: String): Boolean {
    return url.contains("player_api.php", ignoreCase = true) ||
        url.contains("get.php", ignoreCase = true) ||
        url.contains("xmltv.php", ignoreCase = true)
}

internal fun IptvConfig.syncSignature(): String {
    val playlistsSignature = playlists
        .joinToString("|") { playlist ->
            listOf(
                playlist.id,
                playlist.name,
                playlist.m3uUrl,
                playlist.epgUrl,
                playlist.epgUrls.joinToString(","),
                playlist.enabled.toString()
            ).joinToString("~")
        }
    val stalkerSignature = stalkerPortals
        .joinToString("|") { portal ->
            listOf(
                portal.id,
                portal.name,
                portal.portalUrl,
                portal.macAddress,
                portal.enabled.toString(),
                (portal.importLiveTv ?: true).toString(),
                (portal.importVod ?: true).toString(),
                (portal.importSeries ?: true).toString()
            ).joinToString("~")
        }
    return listOf(
        m3uUrl,
        epgUrl,
        stalkerSignature,
        playlistsSignature
    ).joinToString("||")
}

private object TvVMRegexes {
    val NON_ALPHA_NUM = Regex("[^a-z0-9]+")
}
