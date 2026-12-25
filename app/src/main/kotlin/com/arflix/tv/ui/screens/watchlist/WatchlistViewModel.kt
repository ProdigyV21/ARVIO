package com.arflix.tv.ui.screens.watchlist

import android.content.Context
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType.MOVIE
import com.arflix.tv.data.model.MediaType.TV
import com.arflix.tv.data.repository.CatalogRepository
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.HomeServerCatalogCandidate
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.HomeServerLibrarySort
import com.arflix.tv.data.repository.HomeServerRepository
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.PersonalListsRepository
import com.arflix.tv.data.repository.KidsContentFilter
import com.arflix.tv.data.repository.MdbListAuthUnavailable
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.TraktAuthUnavailable
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.WatchHistoryEntry
import com.arflix.tv.data.repository.WatchHistoryRepository
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.data.repository.simkl.SimklAuthManager
import com.arflix.tv.data.repository.simkl.SimklSyncService
import com.arflix.tv.util.AppLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import java.util.Locale

enum class ToastType {
    SUCCESS, ERROR, INFO
}

enum class TrackerLibraryProvider(val displayName: String) {
    TRAKT("Trakt"),
    SIMKL("Simkl"),
    MDBLIST("MDBList"),
    WETRAKR("WeTrakr")
}

sealed interface WatchlistSourceItem {
    val id: String
    val title: String
    val subtitle: String?
    val displayLabel: String

    data object MyWatchlist : WatchlistSourceItem {
        override val id: String = "my_watchlist"
        override val title: String = "My watchlist"
        override val subtitle: String? = null
        override val displayLabel: String = "My watchlist"
    }

    data class Catalog(
        val config: CatalogConfig
    ) : WatchlistSourceItem {
        override val id: String = "catalog_${config.id}"
        override val title: String = config.title
        override val subtitle: String? = when {
            config.sourceType == CatalogSourceType.TRAKT -> "Trakt"
            config.sourceType == CatalogSourceType.SIMKL -> "SIMKL"
            config.sourceType == CatalogSourceType.MDBLIST -> "MDBList"
            config.sourceType == CatalogSourceType.TMDB -> "TMDB"
            config.sourceType == CatalogSourceType.ADDON -> config.addonName ?: "Addon"
            config.sourceUrl?.contains("simkl", ignoreCase = true) == true -> "Simkl"
            else -> null
        }
        override val displayLabel: String = if (subtitle != null && !title.startsWith(subtitle, ignoreCase = true)) {
            "$subtitle / $title"
        } else {
            title
        }
    }

    data class HomeServer(
        val candidate: HomeServerCatalogCandidate
    ) : WatchlistSourceItem {
        override val id: String = "server_${candidate.sourceRef}"
        override val title: String = candidate.collectionName.ifBlank { candidate.title }
        override val subtitle: String = candidate.serverName
        override val displayLabel: String = if (subtitle.isNotBlank() && !title.startsWith(subtitle, ignoreCase = true)) {
            "$subtitle / $title"
        } else {
            title
        }
    }

    data class IptvVod(
        val library: IptvRepository.VodLibrary
    ) : WatchlistSourceItem {
        override val id: String = "iptv_${iptvLibraryKey(library)}"
        override val title: String = library.name
        override val subtitle: String = "IPTV"
        override val displayLabel: String = library.name
    }

    data class TrackerList(
        val provider: TrackerLibraryProvider,
        val listKey: String,
        override val title: String,
        @param:StringRes val titleRes: Int? = null,
        // MDBList only: "user/slug" of the list's mdblist.com URL, so a Home catalog added
        // from that URL is not shown a second time next to it.
        val urlPath: String? = null
    ) : WatchlistSourceItem {
        override val id: String = "tracker_${provider.name.lowercase()}_$listKey"
        override val subtitle: String = provider.displayName
        override val displayLabel: String = title
    }
}

data class WatchlistUiState(
    val sources: List<WatchlistSourceItem> = listOf(WatchlistSourceItem.MyWatchlist),
    val selectedSourceId: String = WatchlistSourceItem.MyWatchlist.id,
    val isLoading: Boolean = true,
    val movies: List<MediaItem> = emptyList(),
    val series: List<MediaItem> = emptyList(),
    val error: String? = null,
    val toastMessage: String? = null,
    val toastType: ToastType = ToastType.INFO,
    val lastFocusedSectionIndex: Int = 0,
    val lastFocusedItemIndex: Int = 0,
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false
) {
    val isEmpty: Boolean get() = movies.isEmpty() && series.isEmpty()
    val allItems: List<MediaItem> get() = movies + series
    val selectedSource: WatchlistSourceItem get() = sources.firstOrNull { it.id == selectedSourceId } ?: WatchlistSourceItem.MyWatchlist
}

data class HomeLibraryUiState(
    val providers: List<HomeServerKind> = emptyList(),
    val libraries: List<HomeServerCatalogCandidate> = emptyList(),
    val selectedProvider: HomeServerKind? = null,
    val selectedSourceRef: String? = null,
    val items: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val totalCount: Int? = null,
    val sort: HomeServerLibrarySort = HomeServerLibrarySort.RECENTLY_ADDED,
    val searchQuery: String = "",
    val error: String? = null
)

/** One IPTV source's movies or series browsed in the Library's server tab (#1176). */
data class IptvLibraryUiState(
    val libraries: List<IptvRepository.VodLibrary> = emptyList(),
    /** True while an IPTV library, not a home-server library, is the open one. */
    val active: Boolean = false,
    val selectedKey: String? = null,
    val categories: List<IptvRepository.VodLibraryCategory> = emptyList(),
    val selectedCategoryId: String? = null,
    val items: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val totalCount: Int? = null,
    val error: String? = null
) {
    val selectedLibrary: IptvRepository.VodLibrary?
        get() = libraries.firstOrNull { iptvLibraryKey(it) == selectedKey }
}

internal fun iptvLibraryKey(library: IptvRepository.VodLibrary): String =
    "${library.sourceId}|${library.mediaType.name}"

internal fun watchlistLogoKey(item: MediaItem): String {
    return if (item.id > 0) {
        "tmdb:${item.mediaType.name}:${item.id}"
    } else {
        "home:${item.homeServerSourceRef.orEmpty()}:${item.homeServerItemId.orEmpty()}:${item.mediaType.name}"
    }
}

internal fun watchlistItemKey(item: MediaItem, index: Int): String {
    val nativeIdentity = if (item.isHomeServer || !item.homeServerItemId.isNullOrBlank()) {
        "home:${item.homeServerSourceRef.orEmpty()}:${item.homeServerItemId.orEmpty()}"
    } else {
        "media:${item.mediaType.name}:${item.id}"
    }
    return "$nativeIdentity:$index"
}

private data class SourcePageState(
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val nextOffset: Int = 0
)

internal fun buildWatchlistSources(
    catalogs: List<CatalogConfig>,
    homeServerCandidates: List<HomeServerCatalogCandidate>,
    trackerLists: List<WatchlistSourceItem.TrackerList> = emptyList()
): List<WatchlistSourceItem> {
    val customCatalogs = catalogs.filter { config ->
        !config.isPreinstalled &&
            config.kind != CatalogKind.COLLECTION &&
            config.kind != CatalogKind.COLLECTION_RAIL &&
            config.sourceType != CatalogSourceType.PREINSTALLED &&
            config.sourceType != CatalogSourceType.HOME_SERVER
    }.filterNot { config ->
        config.sourceType == CatalogSourceType.MDBLIST && trackerLists.any { list ->
            list.urlPath != null &&
                config.sourceUrl?.trimEnd('/')?.endsWith("/lists/${list.urlPath}", ignoreCase = true) == true
        }
    }.map { WatchlistSourceItem.Catalog(it) }
    val homeServers = homeServerCandidates.map { WatchlistSourceItem.HomeServer(it) }
    return (listOf<WatchlistSourceItem>(WatchlistSourceItem.MyWatchlist) + homeServers + trackerLists + customCatalogs)
        .distinctBy(WatchlistSourceItem::id)
}

@HiltViewModel
class WatchlistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val watchlistRepository: WatchlistRepository,
    private val cloudSyncRepository: CloudSyncRepository,
    private val traktRepository: TraktRepository,
    private val remoteSyncManager: com.arflix.tv.data.repository.sync.RemoteSyncManager,
    private val mediaRepository: MediaRepository,
    private val homeServerRepository: HomeServerRepository,
    private val catalogRepository: CatalogRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val weTrakr: com.arflix.tv.data.repository.wetrakr.WeTrakrRemoteProvider,
    private val simklAuthManager: SimklAuthManager,
    private val simklSyncService: SimklSyncService,
    private val profileManager: ProfileManager,
    private val personalListsRepository: PersonalListsRepository,
    private val kidsContentFilter: KidsContentFilter,
    private val iptvRepository: IptvRepository
) : ViewModel() {
    val kidsFilterState: StateFlow<KidsContentFilter.State> = kidsContentFilter.state

    /** The watchlist as a kids profile may see it; others get [state] unchanged. */
    fun applyKidsFilter(state: WatchlistUiState, kids: KidsContentFilter.State): WatchlistUiState {
        if (!kids.isActive) return state
        return state.copy(
            movies = kidsContentFilter.filter(state.movies, kids),
            series = kidsContentFilter.filter(state.series, kids)
        )
    }

    fun applyKidsFilter(state: HomeLibraryUiState, kids: KidsContentFilter.State): HomeLibraryUiState {
        if (!kids.isActive) return state
        return state.copy(items = kidsContentFilter.filter(state.items, kids))
    }
    /** A message in the app's language; [context] alone would give the system language. */
    private fun appText(resId: Int, vararg args: Any): String =
        com.arflix.tv.util.appText(context, mediaRepository.contentLanguage, resId, *args)

    private val _uiState = MutableStateFlow(WatchlistUiState())
    val uiState: StateFlow<WatchlistUiState> = _uiState.asStateFlow()

    private val _logoUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val logoUrls: StateFlow<Map<String, String>> = _logoUrls.asStateFlow()

    private val _libraryState = MutableStateFlow(HomeLibraryUiState())
    val libraryState: StateFlow<HomeLibraryUiState> = _libraryState.asStateFlow()
    private val _iptvLibraryState = MutableStateFlow(IptvLibraryUiState())
    val iptvLibraryState: StateFlow<IptvLibraryUiState> = _iptvLibraryState.asStateFlow()
    private var iptvRequestId = 0
    private var iptvLoadJob: Job? = null
    private var iptvNextPage: Int? = null
    private var iptvSearchQuery = ""
    private val libraryCache = linkedMapOf<String, MediaRepository.CategoryPageResult>()
    private val libraryOffsets = mutableMapOf<String, Int>()
    private var libraryLoadJob: Job? = null
    private var librarySearchJob: Job? = null
    private var libraryRequestId = 0

    private val sourceItemsCache = linkedMapOf<String, List<MediaItem>>()
    // Declared before the init blocks: the first load records its refresh time during init.
    /** Monotonic time (ms) of the last network refresh per source, to skip refreshes on every ON_RESUME. */
    private val lastSourceRefreshAt = mutableMapOf<String, Long>()
    private val sourcePageStates = mutableMapOf<String, SourcePageState>()
    /** Bumped to rebuild the tracker lists, e.g. once an unreachable MDBList answers again. */
    private val trackerListsReload = MutableStateFlow(0)

    init {
        // A list edited through "Add to list" must not be shown from this screen's cache.
        viewModelScope.launch {
            personalListsRepository.changes.collect { list ->
                val provider = when (list.provider) {
                    PersonalListsRepository.Provider.TRAKT -> TrackerLibraryProvider.TRAKT
                    PersonalListsRepository.Provider.MDBLIST -> TrackerLibraryProvider.MDBLIST
                    PersonalListsRepository.Provider.WETRAKR -> TrackerLibraryProvider.WETRAKR
                }
                val listKey = if (list.provider == PersonalListsRepository.Provider.WETRAKR) {
                    com.arflix.tv.data.repository.wetrakr.WeTrakrLists.LIST_KEY_PREFIX + list.id
                } else list.id
                val sourceId = WatchlistSourceItem.TrackerList(provider, listKey, list.title).id
                sourceItemsCache.remove(sourceId)
                sourcePageStates.remove(sourceId)
                if (_uiState.value.selectedSourceId == sourceId) loadActiveSourceItems(forceRefresh = true)
            }
        }
    }
    private var currentCatalogs: List<CatalogConfig> = emptyList()
    private var currentHomeServerCandidates: List<HomeServerCatalogCandidate> = emptyList()
    private val libraryRecoveryAttempts = mutableSetOf<Pair<String, HomeServerConnection>>()
    private var currentTrackerLists: List<WatchlistSourceItem.TrackerList> = emptyList()
    private var sourceLoadJob: Job? = null
    private var sourceLoadMoreJob: Job? = null
    private var traktSyncInFlight = false
    private var initialLoadComplete = false
    private var enrichmentInFlight = false
    private var enrichmentRequested = false
    private val logoRequestsInFlight = mutableSetOf<String>()
    private val logoPermits = Semaphore(5)

    private fun watchlistDiagnosticContext(
        phase: String,
        extra: Map<String, String> = emptyMap()
    ): Map<String, String> = mutableMapOf(
        "error_area" to "Watchlist",
        "watchlist_phase" to phase,
        "visible_count" to _uiState.value.allItems.size.toString()
    ).apply { putAll(extra) }

    private fun List<MediaItem>.watchlistDisplayOrder(): List<MediaItem> {
        return sortedWith(
            compareBy<MediaItem> { it.sourceOrder }
                .thenByDescending { it.addedAt }
        )
    }

    private fun List<MediaItem>.needsArtworkEnrichment(): Boolean {
        return any { item -> item.image.isBlank() && item.backdrop.isNullOrBlank() }
    }

    init {
        observeWatchlistChanges()
        observeCatalogsAndHomeServers()
        observeTrackerLibraries()
        observeIptvLibraries()
        loadWatchlistInstant()
    }

    private fun observeWatchlistChanges() {
        viewModelScope.launch {
            watchlistRepository.watchlistItems.collect { items ->
                if (traktSyncInFlight) return@collect
                if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                    val orderedItems = items.watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = orderedItems
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = orderedItems.filter { it.mediaType == MOVIE },
                        series = orderedItems.filter { it.mediaType == TV },
                        error = null
                    )
                    fetchLogos(orderedItems)
                }
            }
        }
    }

    private fun observeCatalogsAndHomeServers() {
        viewModelScope.launch {
            catalogRepository.observeCatalogs().collect { catalogs ->
                updateAvailableSources(catalogs = catalogs)
            }
        }
        viewModelScope.launch {
            homeServerRepository.connections.collect { connections ->
                val usable = connections.filter { it.isUsable }.map { it.serverKind }.distinct()
                // Box-set discovery is for catalog settings, not the Library sidebar.
                // It can take multiple server timeouts and its results are not used here.
                val candidates = homeServerRepository.getSavedCatalogCandidates(connections)
                    .filter { it.collectionType.trim().lowercase(Locale.ROOT) in BROWSABLE_LIBRARY_TYPES }
                updateHomeLibraryState(usable, candidates)
                updateAvailableSources(homeServerCandidates = candidates)
                val profileId = profileManager.getProfileId()
                val needsRecovery = connections.filter { it.isUsable && it.collections.isEmpty() }
                    .map { profileId to it }.filter { libraryRecoveryAttempts.add(it) }
                if (needsRecovery.isNotEmpty()) {
                    viewModelScope.launch { homeServerRepository.refreshMissingLibraries() }
                }
            }
        }
    }

    private fun observeTrackerLibraries() {
        viewModelScope.launch {
            combine(
                profileManager.activeProfileId,
                traktRepository.connection,
                personalListsRepository.mdbListConnection,
                trackerListsReload
            ) { profileId, trakt, mdbList, reload ->
                TrackerConnections(
                    profileId = profileId,
                    traktConnected = trakt.connected,
                    traktReconnectRequired = trakt.reconnectRequired,
                    mdbListConnected = mdbList.connected,
                    mdbListReconnectRequired = mdbList.reconnectRequired,
                    reload = reload
                )
            }
                .distinctUntilChanged()
                .collectLatest { connections ->
                    sourceLoadJob?.cancel()
                    sourceLoadMoreJob?.cancel()
                    sourceItemsCache.keys.removeAll { it.startsWith("tracker_") }
                    sourcePageStates.keys.removeAll { it.startsWith("tracker_") }
                    currentTrackerLists = emptyList()
                    updateAvailableSources()
                    refreshTrackerLibraries(
                        traktConnected = connections.traktConnected,
                        traktReconnectRequired = connections.traktReconnectRequired,
                        mdbListConnected = connections.mdbListConnected
                    )
                }
        }
    }

    private data class TrackerConnections(
        val profileId: String,
        val traktConnected: Boolean,
        val traktReconnectRequired: Boolean,
        val mdbListConnected: Boolean,
        val mdbListReconnectRequired: Boolean,
        val reload: Int
    )

    private suspend fun refreshTrackerLibraries(
        traktConnected: Boolean,
        traktReconnectRequired: Boolean = false,
        mdbListConnected: Boolean = false
    ) {
        val simklConnected = runCatching { simklAuthManager.isConnected() }.getOrDefault(false)
        val weTrakrConnected = weTrakr.isConnected()
        val trackerLists = buildList {
            if (weTrakrConnected) {
                listOf("planning" to "Watchlist", "watching" to "Watching", "watched" to "Watched", "hold" to "On hold", "dropped" to "Dropped").forEach { (key, title) ->
                    add(WatchlistSourceItem.TrackerList(provider = TrackerLibraryProvider.WETRAKR, listKey = key, title = title))
                }
                // The user's own WeTrakr lists, after the status lists.
                runCatching { personalListsRepository.weTrakrLibraryLists() }.getOrDefault(emptyList()).forEach { list ->
                    add(WatchlistSourceItem.TrackerList(
                        provider = TrackerLibraryProvider.WETRAKR,
                        listKey = com.arflix.tv.data.repository.wetrakr.WeTrakrLists.LIST_KEY_PREFIX + list.id,
                        title = list.name
                    ))
                }
            }
            // A lost session keeps its Watchlist entry, which then explains that Trakt needs
            // reconnecting, instead of Trakt silently vanishing from the library.
            if (traktConnected || traktReconnectRequired) {
                val personalLists = if (traktConnected) {
                    runCatching { traktRepository.getPersonalLists() }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                run {
                    add(
                        WatchlistSourceItem.TrackerList(
                            provider = TrackerLibraryProvider.TRAKT,
                            listKey = TRAKT_WATCHLIST_KEY,
                            title = "Watchlist",
                            titleRes = R.string.watchlist_tracker_default_list
                        )
                    )
                }
                run {
                    personalLists.forEach { list ->
                        add(
                            WatchlistSourceItem.TrackerList(
                                provider = TrackerLibraryProvider.TRAKT,
                                listKey = list.id,
                                title = list.title
                            )
                        )
                    }
                }
            }
            if (mdbListConnected) {
                // An unreadable MDBList keeps one entry that explains why (and retries), instead
                // of its lists silently vanishing from the library.
                try {
                    personalListsRepository.mdbListLibraryLists().forEach { list ->
                        add(
                            WatchlistSourceItem.TrackerList(
                                provider = TrackerLibraryProvider.MDBLIST,
                                listKey = list.id.toString(),
                                title = list.title,
                                urlPath = list.path
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w("WatchlistViewModel", "MDBList lists unavailable: ${e.message}")
                    add(
                        WatchlistSourceItem.TrackerList(
                            provider = TrackerLibraryProvider.MDBLIST,
                            listKey = MDBLIST_STATUS_KEY,
                            title = "MDBList"
                        )
                    )
                }
            }
            if (simklConnected) {
                SIMKL_LIBRARY_LISTS.forEach { (status, title, titleRes) ->
                    add(
                        WatchlistSourceItem.TrackerList(
                            provider = TrackerLibraryProvider.SIMKL,
                            listKey = status,
                            title = title,
                            titleRes = titleRes
                        )
                    )
                }
            }
        }

        currentTrackerLists = trackerLists
        updateAvailableSources()
    }

    private fun updateHomeLibraryState(
        usableProviders: List<HomeServerKind>,
        candidates: List<HomeServerCatalogCandidate>
    ) {
        val providers = usableProviders.distinct().sortedBy { kind ->
            when (kind) {
                HomeServerKind.PLEX -> 0
                HomeServerKind.JELLYFIN -> 1
                HomeServerKind.EMBY -> 2
                HomeServerKind.UNKNOWN -> 3
            }
        }
        val current = _libraryState.value
        val selectedProvider = current.selectedProvider?.takeIf { it in providers }
        val selectedSource = current.selectedSourceRef?.takeIf { source ->
            candidates.any { it.sourceRef == source && it.serverKind == selectedProvider }
        } ?: candidates.firstOrNull { it.serverKind == selectedProvider }?.sourceRef
        val selectionChanged = current.selectedSourceRef != selectedSource || current.selectedProvider != selectedProvider
        libraryCache.keys.removeAll { key -> candidates.none { key.startsWith("${it.sourceRef}|") } }
        if (selectionChanged) {
            libraryRequestId++
            libraryLoadJob?.cancel()
            librarySearchJob?.cancel()
        }
        _libraryState.value = current.copy(
            providers = providers,
            libraries = candidates,
            selectedProvider = selectedProvider,
            selectedSourceRef = selectedSource,
            items = if (selectionChanged || selectedProvider == null) emptyList() else current.items,
            totalCount = if (selectionChanged || selectedProvider == null) null else current.totalCount,
            isLoading = if (selectionChanged) selectedSource != null else current.isLoading,
            isLoadingMore = if (selectionChanged) false else current.isLoadingMore,
            hasMore = if (selectionChanged) false else current.hasMore,
            error = if (selectionChanged) null else current.error
        )
        if (selectionChanged && selectedSource != null) loadLibraryFirstPage()
    }

    fun selectLibraryProvider(provider: HomeServerKind?) {
        val current = _libraryState.value
        if (current.selectedProvider == provider) return
        libraryRequestId++
        libraryLoadJob?.cancel()
        librarySearchJob?.cancel()
        if (provider == null) {
            _libraryState.value = current.copy(
                selectedProvider = null,
                totalCount = null,
                selectedSourceRef = null,
                items = emptyList(),
                isLoading = false,
                isLoadingMore = false,
                error = null
            )
            return
        }
        val firstLibrary = current.libraries.firstOrNull { it.serverKind == provider }
        _libraryState.value = current.copy(
            selectedProvider = provider,
            totalCount = null,
            selectedSourceRef = firstLibrary?.sourceRef,
            items = emptyList(),
            isLoading = firstLibrary != null,
            isLoadingMore = false,
            error = null
        )
        if (firstLibrary != null) loadLibraryFirstPage()
    }

    fun selectLibrary(sourceRef: String) {
        deactivateIptvLibrary()
        if (_libraryState.value.selectedSourceRef == sourceRef) return
        librarySearchJob?.cancel()
        _libraryState.value = _libraryState.value.copy(
            selectedSourceRef = sourceRef,
            totalCount = null,
            items = emptyList(),
            isLoadingMore = false,
            error = null
        )
        loadLibraryFirstPage()
    }

    fun setLibrarySort(sort: HomeServerLibrarySort) {
        if (_libraryState.value.sort == sort) return
        _libraryState.value = _libraryState.value.copy(sort = sort, error = null)
        loadLibraryFirstPage()
    }

    fun setLibrarySearch(query: String) {
        setIptvLibrarySearch(query)
        if (_libraryState.value.searchQuery == query) return
        libraryRequestId++
        libraryLoadJob?.cancel()
        _libraryState.value = _libraryState.value.copy(searchQuery = query, totalCount = null)
        librarySearchJob?.cancel()
        librarySearchJob = viewModelScope.launch {
            delay(300L)
            loadLibraryFirstPage()
        }
    }

    fun refreshLibrary() {
        if (_iptvLibraryState.value.active) {
            reloadIptvLibrary(categories = _iptvLibraryState.value.categories.isEmpty())
            return
        }
        loadLibraryFirstPage(force = true)
        viewModelScope.launch { homeServerRepository.refreshMissingLibraries() }
    }

    private fun libraryCacheKey(state: HomeLibraryUiState): String = listOf(
        state.selectedSourceRef.orEmpty(),
        state.sort.name,
        state.searchQuery.trim().lowercase()
    ).joinToString("|")

    private fun loadLibraryFirstPage(force: Boolean = false) {
        val snapshot = _libraryState.value
        val sourceRef = snapshot.selectedSourceRef ?: return
        val requestId = ++libraryRequestId
        libraryLoadJob?.cancel()
        val cacheKey = libraryCacheKey(snapshot)
        val cached = libraryCache[cacheKey]
        if (cached != null && !force) {
            _libraryState.value = snapshot.copy(
                items = cached.items,
                hasMore = cached.hasMore,
                totalCount = cached.totalCount,
                isLoading = false,
                isLoadingMore = false,
                error = null
            )
            return
        } else {
            _libraryState.value = snapshot.copy(
                isLoading = true,
                isLoadingMore = false,
                error = null
            )
        }
        libraryLoadJob = viewModelScope.launch {
            runCatching {
                mediaRepository.loadHomeServerLibraryPage(
                    sourceRef = sourceRef,
                    offset = 0,
                    limit = LIBRARY_PAGE_SIZE,
                    sort = snapshot.sort,
                    searchQuery = snapshot.searchQuery
                )
            }.onSuccess { page ->
                if (requestId != libraryRequestId) return@onSuccess
                val items = page.items.enrichWithPlaybackProgress()
                if (requestId != libraryRequestId) return@onSuccess
                libraryCache[cacheKey] = page.copy(items = items)
                libraryOffsets[cacheKey] = page.nextOffset ?: page.items.size
                while (libraryCache.size > LIBRARY_CACHE_ENTRY_LIMIT) {
                    val oldest = libraryCache.keys.first()
                    libraryCache.remove(oldest)
                    libraryOffsets.remove(oldest)
                }
                _libraryState.value = _libraryState.value.copy(
                    items = items,
                    hasMore = page.hasMore,
                    totalCount = page.totalCount,
                    isLoading = false,
                    isLoadingMore = false,
                    error = null
                )
                fetchLogos(items.take(LIBRARY_LOGO_INITIAL_PREFETCH))
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (requestId != libraryRequestId) return@onFailure
                _libraryState.value = _libraryState.value.copy(
                    items = if (cached == null) emptyList() else _libraryState.value.items,
                    isLoading = false,
                    isLoadingMore = false,
                    error = if (cached == null) {
                        error.message ?: appText(R.string.homeserver_connection_failed)
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun loadMoreLibrary() {
        if (_iptvLibraryState.value.active) {
            loadMoreIptvLibrary()
            return
        }
        val snapshot = _libraryState.value
        val sourceRef = snapshot.selectedSourceRef ?: return
        if (!snapshot.hasMore || snapshot.isLoading || snapshot.isLoadingMore) return
        val requestId = libraryRequestId
        val cacheKey = libraryCacheKey(snapshot)
        val offset = libraryOffsets[cacheKey] ?: snapshot.items.size
        _libraryState.value = snapshot.copy(isLoadingMore = true)
        viewModelScope.launch {
            runCatching {
                mediaRepository.loadHomeServerLibraryPage(
                    sourceRef = sourceRef,
                    offset = offset,
                    limit = LIBRARY_PAGE_SIZE,
                    sort = snapshot.sort,
                    searchQuery = snapshot.searchQuery
                )
            }.onSuccess { page ->
                if (requestId != libraryRequestId) return@onSuccess
                val current = _libraryState.value
                val existing = current.items.mapTo(HashSet()) { item ->
                    "${item.homeServerSourceRef}:${item.homeServerItemId}:${item.mediaType}:${item.id}"
                }
                val fresh = page.items.filter { item ->
                    "${item.homeServerSourceRef}:${item.homeServerItemId}:${item.mediaType}:${item.id}" !in existing
                }.enrichWithPlaybackProgress()
                if (requestId != libraryRequestId) return@onSuccess
                val merged = current.items + fresh
                val nextOffset = page.nextOffset ?: (offset + page.items.size)
                val more = page.hasMore && nextOffset > offset
                libraryOffsets[cacheKey] = nextOffset
                _libraryState.value = current.copy(
                    items = merged,
                    hasMore = more,
                    totalCount = page.totalCount ?: current.totalCount,
                    isLoadingMore = false,
                    error = null
                )
                libraryCache[cacheKey] = page.copy(items = merged, hasMore = more, totalCount = page.totalCount ?: current.totalCount)
                fetchLogos(fresh.take(LIBRARY_LOGO_INITIAL_PREFETCH))
            }.onFailure {
                if (it is CancellationException) throw it
                if (requestId == libraryRequestId) {
                    _libraryState.value = _libraryState.value.copy(isLoadingMore = false, error = it.message ?: appText(R.string.homeserver_connection_failed))
                }
            }
        }
    }



    // ── IPTV VOD libraries (#1176) ──────────────────────────────────────────

    private fun observeIptvLibraries() {
        viewModelScope.launch {
            iptvRepository.observeVodLibraries().collect { libraries ->
                val current = _iptvLibraryState.value
                val stillThere = libraries.any { iptvLibraryKey(it) == current.selectedKey }
                _iptvLibraryState.value = if (stillThere) current.copy(libraries = libraries) else {
                    iptvRequestId++
                    iptvLoadJob?.cancel()
                    IptvLibraryUiState(libraries = libraries)
                }
            }
        }
    }

    private fun deactivateIptvLibrary() {
        if (!_iptvLibraryState.value.active) return
        _iptvLibraryState.value = _iptvLibraryState.value.copy(active = false)
    }

    fun selectIptvLibrary(key: String) {
        val current = _iptvLibraryState.value
        if (current.libraries.none { iptvLibraryKey(it) == key }) return
        if (current.selectedKey == key) {
            _iptvLibraryState.value = current.copy(active = true)
            if (current.items.isEmpty() && !current.isLoading) reloadIptvLibrary(categories = current.categories.isEmpty())
            return
        }
        _iptvLibraryState.value = current.copy(
            active = true, selectedKey = key, categories = emptyList(), selectedCategoryId = null,
            items = emptyList(), totalCount = null, hasMore = false, error = null
        )
        reloadIptvLibrary(categories = true)
    }

    fun selectIptvCategory(categoryId: String?) {
        val current = _iptvLibraryState.value
        if (current.selectedCategoryId == categoryId) return
        _iptvLibraryState.value = current.copy(selectedCategoryId = categoryId, items = emptyList(), totalCount = null, hasMore = false, error = null)
        reloadIptvLibrary(categories = false)
    }

    private fun setIptvLibrarySearch(query: String) {
        if (iptvSearchQuery == query) return
        iptvSearchQuery = query
        if (_iptvLibraryState.value.selectedKey == null) return
        iptvRequestId++
        iptvLoadJob?.cancel()
        iptvLoadJob = viewModelScope.launch {
            delay(300L)
            reloadIptvLibrary(categories = false)
        }
    }

    private fun reloadIptvLibrary(categories: Boolean) {
        val snapshot = _iptvLibraryState.value
        val library = snapshot.selectedLibrary ?: return
        val requestId = ++iptvRequestId
        iptvLoadJob?.cancel()
        iptvNextPage = null
        _iptvLibraryState.value = snapshot.copy(isLoading = true, isLoadingMore = false, error = null)
        iptvLoadJob = viewModelScope.launch {
            try {
                if (categories) {
                    val list = runCatching { iptvRepository.vodLibraryCategories(library.sourceId, library.mediaType) }
                        .getOrElse { if (it is CancellationException) throw it; emptyList() }
                    if (requestId != iptvRequestId) return@launch
                    _iptvLibraryState.value = _iptvLibraryState.value.copy(categories = list)
                }
                val category = _iptvLibraryState.value.selectedCategoryId
                val page = iptvRepository.vodLibraryPage(library.sourceId, library.mediaType, category, iptvSearchQuery, page = 1)
                val items = mediaRepository.resolveIptvVodSeeds(page.seeds)
                if (requestId != iptvRequestId) return@launch
                iptvNextPage = page.nextPage
                _iptvLibraryState.value = _iptvLibraryState.value.copy(
                    items = items, totalCount = page.total, hasMore = page.nextPage != null,
                    isLoading = false, isLoadingMore = false, error = null
                )
                fetchLogos(items.take(LIBRARY_LOGO_INITIAL_PREFETCH))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestId != iptvRequestId) return@launch
                _iptvLibraryState.value = _iptvLibraryState.value.copy(
                    items = emptyList(), isLoading = false, isLoadingMore = false, hasMore = false,
                    error = e.message ?: appText(R.string.homeserver_connection_failed)
                )
            }
        }
    }

    private fun loadMoreIptvLibrary() {
        val snapshot = _iptvLibraryState.value
        val library = snapshot.selectedLibrary ?: return
        val pageNumber = iptvNextPage ?: return
        if (!snapshot.hasMore || snapshot.isLoading || snapshot.isLoadingMore) return
        val requestId = iptvRequestId
        _iptvLibraryState.value = snapshot.copy(isLoadingMore = true)
        iptvLoadJob = viewModelScope.launch {
            try {
                val page = iptvRepository.vodLibraryPage(
                    library.sourceId, library.mediaType, snapshot.selectedCategoryId, iptvSearchQuery, page = pageNumber
                )
                val resolved = mediaRepository.resolveIptvVodSeeds(page.seeds)
                if (requestId != iptvRequestId) return@launch
                val current = _iptvLibraryState.value
                val existing = current.items.mapTo(HashSet()) { it.mediaType to it.id }
                val fresh = resolved.filter { (it.mediaType to it.id) !in existing }
                iptvNextPage = page.nextPage
                _iptvLibraryState.value = current.copy(
                    items = current.items + fresh, hasMore = page.nextPage != null,
                    totalCount = page.total ?: current.totalCount, isLoadingMore = false, error = null
                )
                fetchLogos(fresh.take(LIBRARY_LOGO_INITIAL_PREFETCH))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestId != iptvRequestId) return@launch
                _iptvLibraryState.value = _iptvLibraryState.value.copy(
                    isLoadingMore = false,
                    error = e.message ?: appText(R.string.homeserver_connection_failed)
                )
            }
        }
    }

    private fun updateAvailableSources(
        catalogs: List<CatalogConfig>? = null,
        homeServerCandidates: List<HomeServerCatalogCandidate>? = null
    ) {
        if (catalogs != null) currentCatalogs = catalogs
        if (homeServerCandidates != null) currentHomeServerCandidates = homeServerCandidates

        val allSources = buildWatchlistSources(
            catalogs = currentCatalogs,
            homeServerCandidates = currentHomeServerCandidates,
            trackerLists = currentTrackerLists
        )
        val previousSources = _uiState.value.sources.associateBy { it.id }
        val changedSourceIds = allSources.mapNotNull { source ->
            source.id.takeIf { previousSources[source.id] != source }
        }.toSet()
        changedSourceIds.forEach { sourceId ->
            sourceItemsCache.remove(sourceId)
            sourcePageStates.remove(sourceId)
        }
        val currentSelectedId = _uiState.value.selectedSourceId
        val wasValid = allSources.any { it.id == currentSelectedId }
        val validSelectedId = if (wasValid) currentSelectedId else WatchlistSourceItem.MyWatchlist.id

        _uiState.value = _uiState.value.copy(
            sources = allSources,
            selectedSourceId = validSelectedId
        )

        if ((!wasValid && currentSelectedId != WatchlistSourceItem.MyWatchlist.id) || validSelectedId in changedSourceIds) {
            loadActiveSourceItems()
        }
    }

    fun selectSource(sourceId: String) {
        if (_uiState.value.selectedSourceId == sourceId) return
        sourceLoadJob?.cancel()
        sourceLoadMoreJob?.cancel()
        val cached = sourceItemsCache[sourceId]
        val pageState = sourcePageStates[sourceId] ?: SourcePageState()
        _uiState.value = _uiState.value.copy(
            selectedSourceId = sourceId,
            isLoading = cached == null,
            movies = cached?.filter { it.mediaType == MOVIE } ?: emptyList(),
            series = cached?.filter { it.mediaType == TV } ?: emptyList(),
            error = null,
            lastFocusedSectionIndex = 0,
            lastFocusedItemIndex = 0,
            hasMore = pageState.hasMore,
            isLoadingMore = false
        )
        loadActiveSourceItems()
    }

    fun saveFocusState(sectionIndex: Int, itemIndex: Int) {
        _uiState.value = _uiState.value.copy(
            lastFocusedSectionIndex = sectionIndex,
            lastFocusedItemIndex = itemIndex
        )
    }

    private fun trackerLoadError(provider: TrackerLibraryProvider, error: Throwable): String = when {
        error is TraktAuthUnavailable && error.reconnectRequired -> appText(R.string.trakt_reconnect_required)
        error is TraktAuthUnavailable -> appText(R.string.trakt_library_unavailable)
        error is MdbListAuthUnavailable && error.reconnectRequired -> appText(R.string.mdblist_reconnect_required)
        error is MdbListAuthUnavailable -> appText(R.string.mdblist_library_unavailable)
        provider == TrackerLibraryProvider.TRAKT -> appText(R.string.trakt_library_load_failed)
        provider == TrackerLibraryProvider.MDBLIST -> appText(R.string.mdblist_library_load_failed)
        else -> error.message ?: appText(R.string.watchlist_error_refresh)
    }

    private fun loadActiveSourceItems(forceRefresh: Boolean = false) {
        val activeSource = _uiState.value.selectedSource
        val cacheKey = activeSource.id
        val cached = sourceItemsCache[cacheKey]
        if (forceRefresh || cached == null) markSourceRefreshed(cacheKey)
        if (forceRefresh) {
            sourceLoadMoreJob?.cancel()
            sourcePageStates[cacheKey] = sourcePageStates[cacheKey]?.copy(isLoadingMore = false)
                ?: SourcePageState()
        }

        if (cached != null && !forceRefresh) {
            val pageState = sourcePageStates[cacheKey] ?: SourcePageState()
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                movies = cached.filter { it.mediaType == MOVIE },
                series = cached.filter { it.mediaType == TV },
                error = null,
                hasMore = pageState.hasMore,
                isLoadingMore = false
            )
            fetchLogos(cached)
            return
        }

        when (activeSource) {
            is WatchlistSourceItem.MyWatchlist -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = cached == null,
                    error = null,
                    hasMore = false,
                    isLoadingMore = false
                )
                sourceLoadJob = viewModelScope.launch {
                    val local = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[cacheKey] = local
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = local.filter { it.mediaType == MOVIE },
                            series = local.filter { it.mediaType == TV },
                            error = null
                        )
                        fetchLogos(local)
                        if (local.needsArtworkEnrichment()) enrichLocalWatchlistInBackground()
                    }
                }
            }
            is WatchlistSourceItem.Catalog -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = cached == null,
                    error = null,
                    hasMore = false,
                    isLoadingMore = false
                )
                sourceLoadJob = viewModelScope.launch {
                    runCatching {
                        mediaRepository.loadCustomCatalogPage(activeSource.config, offset = 0, limit = LIBRARY_PAGE_SIZE)
                    }.onSuccess { page ->
                        val items = page.items.enrichWithPlaybackProgress()
                        sourcePageStates[cacheKey] = SourcePageState(hasMore = page.hasMore, nextOffset = page.nextOffset ?: page.items.size)
                        sourceItemsCache[cacheKey] = items
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                hasMore = page.hasMore,
                                movies = items.filter { it.mediaType == MOVIE },
                                series = items.filter { it.mediaType == TV },
                                error = null
                            )
                            fetchLogos(items)
                        }
                    }.onFailure { error ->
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                error = error.message ?: appText(R.string.watchlist_error_refresh)
                            )
                        }
                    }
                }
            }
            // IPTV libraries load through selectIptvLibrary, never as a watchlist source.
            is WatchlistSourceItem.IptvVod -> Unit
            is WatchlistSourceItem.TrackerList -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = cached == null,
                    error = null,
                    hasMore = false,
                    isLoadingMore = false
                )
                sourceLoadJob = viewModelScope.launch {
                    runCatching {
                        val baseItems = when (activeSource.provider) {
                            TrackerLibraryProvider.TRAKT -> {
                                if (activeSource.listKey == TRAKT_WATCHLIST_KEY) {
                                    traktRepository.libraryWatchlist()
                                } else {
                                    traktRepository.libraryPersonalListItems(activeSource.listKey)
                                }
                            }
                            TrackerLibraryProvider.MDBLIST -> if (activeSource.listKey == MDBLIST_STATUS_KEY) {
                                // Throws again while MDBList is unreachable; once it answers,
                                // the real lists replace this entry.
                                personalListsRepository.mdbListLibraryLists()
                                trackerListsReload.value++
                                emptyList()
                            } else {
                                activeSource.listKey.toLongOrNull()
                                    ?.let { personalListsRepository.mdbListItems(it) }
                                    .orEmpty()
                            }
                            TrackerLibraryProvider.WETRAKR -> {
                                val prefix = com.arflix.tv.data.repository.wetrakr.WeTrakrLists.LIST_KEY_PREFIX
                                if (activeSource.listKey.startsWith(prefix)) {
                                    activeSource.listKey.removePrefix(prefix).toLongOrNull()
                                        ?.let { personalListsRepository.weTrakrListItems(it) }.orEmpty()
                                } else {
                                    weTrakr.getLibraryItems(activeSource.listKey, forceRefresh)
                                }
                            }
                            TrackerLibraryProvider.SIMKL -> simklSyncService.getLibraryItems(
                                status = activeSource.listKey,
                                forceRefresh = forceRefresh
                            )
                        }
                        baseItems.mapIndexed { index, item -> item.copy(sourceOrder = index) }
                    }.onSuccess { items ->
                        val enriched = items.enrichWithPlaybackProgress()
                        sourceItemsCache[cacheKey] = enriched
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                movies = enriched.filter { it.mediaType == MOVIE },
                                series = enriched.filter { it.mediaType == TV },
                                error = null
                            )
                            fetchLogos(enriched.take(LIBRARY_LOGO_INITIAL_PREFETCH))
                        }
                        enriched.chunked(LIBRARY_PAGE_SIZE).forEach { batch ->
                            val hydrated = hydrateTrackerItems(batch).associateBy(::watchlistLogoKey)
                            val updated = sourceItemsCache[cacheKey].orEmpty().map { original ->
                                hydrated[watchlistLogoKey(original)]?.copy(sourceOrder = original.sourceOrder,
                                    progress = original.progress, isWatched = original.isWatched,
                                    showPlaybackProgress = original.showPlaybackProgress) ?: original
                            }
                            sourceItemsCache[cacheKey] = updated
                            if (_uiState.value.selectedSourceId == activeSource.id) _uiState.value = _uiState.value.copy(
                                movies = updated.filter { it.mediaType == MOVIE }, series = updated.filter { it.mediaType == TV })
                        }
                    }.onFailure { error ->
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                error = trackerLoadError(activeSource.provider, error)
                            )
                        }
                    }
                }
            }
            is WatchlistSourceItem.HomeServer -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = cached == null,
                    error = null,
                    isLoadingMore = false
                )
                sourceLoadJob = viewModelScope.launch {
                    runCatching {
                        mediaRepository.loadHomeServerLibraryPage(
                            sourceRef = activeSource.candidate.sourceRef,
                            offset = 0,
                            limit = LIBRARY_PAGE_SIZE,
                            sort = HomeServerLibrarySort.RECENTLY_ADDED
                        )
                    }.onSuccess { page ->
                        val items = page.items.enrichWithPlaybackProgress()
                        sourceItemsCache[cacheKey] = items
                        sourcePageStates[cacheKey] = SourcePageState(
                            hasMore = page.hasMore && page.items.isNotEmpty(),
                            nextOffset = page.items.size
                        )
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                movies = items.filter { it.mediaType == MOVIE },
                                series = items.filter { it.mediaType == TV },
                                error = null,
                                hasMore = page.hasMore && page.items.isNotEmpty(),
                                isLoadingMore = false
                            )
                            fetchLogos(items)
                        }
                    }.onFailure { error ->
                        if (_uiState.value.selectedSourceId == activeSource.id) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                error = error.message ?: appText(R.string.homeserver_connection_failed),
                                isLoadingMore = false
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun hydrateTrackerItems(items: List<MediaItem>): List<MediaItem> = coroutineScope {
        val limiter = Semaphore(6)
        items.mapIndexed { index, item ->
            async {
                limiter.withPermit {
                    runCatching {
                        when (item.mediaType) {
                            MOVIE -> mediaRepository.getMovieDetails(item.id)
                            TV -> mediaRepository.getTvDetails(item.id)
                        }.copy(sourceOrder = index)
                    }.getOrElse {
                        item.copy(sourceOrder = index)
                    }
                }
            }
        }.awaitAll()
    }

    fun loadMoreActiveSource() {
        val activeSource = _uiState.value.selectedSource
        if (activeSource !is WatchlistSourceItem.HomeServer && activeSource !is WatchlistSourceItem.Catalog) return
        val cacheKey = activeSource.id
        val pageState = sourcePageStates[cacheKey] ?: return
        val currentItems = sourceItemsCache[cacheKey].orEmpty()
        if (!pageState.hasMore || pageState.isLoadingMore) return

        sourcePageStates[cacheKey] = pageState.copy(isLoadingMore = true)
        if (_uiState.value.selectedSourceId == cacheKey) {
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
        }
        sourceLoadMoreJob?.cancel()
        sourceLoadMoreJob = viewModelScope.launch {
            runCatching {
                if (activeSource is WatchlistSourceItem.Catalog) mediaRepository.loadCustomCatalogPage(activeSource.config, pageState.nextOffset, LIBRARY_PAGE_SIZE)
                else mediaRepository.loadHomeServerLibraryPage(
                    sourceRef = (activeSource as WatchlistSourceItem.HomeServer).candidate.sourceRef,
                    offset = pageState.nextOffset,
                    limit = LIBRARY_PAGE_SIZE,
                    sort = HomeServerLibrarySort.RECENTLY_ADDED
                )
            }.onSuccess { page ->
                val existingKeys = currentItems.mapTo(HashSet()) { item ->
                    "${item.homeServerSourceRef}:${item.homeServerItemId}:${item.mediaType}:${item.id}"
                }
                val freshItems = page.items.filter { item ->
                    "${item.homeServerSourceRef}:${item.homeServerItemId}:${item.mediaType}:${item.id}" !in existingKeys
                }.enrichWithPlaybackProgress()
                val mergedItems = currentItems + freshItems
                sourceItemsCache[cacheKey] = mergedItems
                sourcePageStates[cacheKey] = SourcePageState(
                    hasMore = page.hasMore && (page.nextOffset ?: (pageState.nextOffset + page.items.size)) > pageState.nextOffset,
                    nextOffset = page.nextOffset ?: (pageState.nextOffset + page.items.size)
                )
                if (_uiState.value.selectedSourceId == cacheKey) {
                    _uiState.value = _uiState.value.copy(
                        movies = mergedItems.filter { it.mediaType == MOVIE },
                        series = mergedItems.filter { it.mediaType == TV },
                        hasMore = page.hasMore && (page.nextOffset ?: (pageState.nextOffset + page.items.size)) > pageState.nextOffset,
                        isLoadingMore = false,
                        error = null
                    )
                    fetchLogos(freshItems.take(LIBRARY_LOGO_INITIAL_PREFETCH))
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                sourcePageStates[cacheKey] = pageState.copy(isLoadingMore = false)
                if (_uiState.value.selectedSourceId == cacheKey) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        error = error.message ?: appText(R.string.homeserver_connection_failed),
                        toastMessage = error.message ?: appText(R.string.homeserver_connection_failed),
                        toastType = ToastType.ERROR
                    )
                }
            }
        }
    }

    private suspend fun List<MediaItem>.enrichWithPlaybackProgress(): List<MediaItem> {
        return runCatching {
            val watchHistory = watchHistoryRepository.getWatchHistory()
            if (watchHistory.isEmpty()) return@runCatching this

            val historyByKey = mutableMapOf<String, WatchHistoryEntry>()
            for (entry in watchHistory) {
                val key = "${entry.media_type}:${entry.show_tmdb_id}"
                if (!historyByKey.containsKey(key)) {
                    historyByKey[key] = entry
                }
            }

            map { item ->
                val typeStr = if (item.mediaType == TV) "tv" else "movie"
                val history = historyByKey["$typeStr:${item.id}"]
                if (history != null) {
                    val progressPercent = (history.progress * 100).toInt().coerceIn(0, 100)
                    val isWatched = progressPercent >= 90 || history.progress >= 0.9f
                    val showProgress = progressPercent in 1..89 && !isWatched
                    item.copy(
                        progress = progressPercent,
                        isWatched = isWatched,
                        showPlaybackProgress = showProgress
                    )
                } else {
                    item
                }
            }
        }.getOrDefault(this)
    }

    private fun fetchLogos(items: List<MediaItem>) = prefetchLogos(items.take(LIBRARY_LOGO_INITIAL_PREFETCH))

    fun prefetchLogos(items: List<MediaItem>) {
        items.distinctBy(::watchlistLogoKey).forEach { item ->
            val key = watchlistLogoKey(item)
            if (key in _logoUrls.value || !logoRequestsInFlight.add(key)) return@forEach
            viewModelScope.launch {
                try {
                    val url = logoPermits.withPermit { mediaRepository.getLogoUrl(item) }
                    if (url != null) {
                        _logoUrls.value = _logoUrls.value + (key to url)
                        val density = context.resources.displayMetrics.density
                        val width = (220 * density).toInt().coerceAtLeast(1)
                        val height = (64 * density).toInt().coerceAtLeast(1)
                        context.imageLoader.enqueue(ImageRequest.Builder(context).data(url)
                            .size(width, height).precision(Precision.INEXACT).allowHardware(true)
                            .memoryCacheKey("$url|${width}x$height").build())
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Transient failures remain retryable on the next viewport visit.
                } finally {
                    logoRequestsInFlight.remove(key)
                }
            }
        }
    }

    fun ensureLogo(item: MediaItem) = prefetchLogos(listOf(item))

    private val libraryPreviews = linkedMapOf<String, LibraryPreview>()

    internal suspend fun loadLibraryImdbRating(item: MediaItem): String? {
        val profile = profileManager.getProfileIdSync()
        val key = "$profile:${libraryPreviewKey(item)}"
        val preview = libraryPreviews[key] ?: LibraryPreview(item)
        val rating = try {
            mediaRepository.getImdbRating(preview.item)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        if (rating != null && profileManager.getProfileIdSync() == profile) {
            libraryPreviews[key]?.let { libraryPreviews[key] = it.copy(item = it.item.copy(imdbRating = rating)) }
        }
        return rating
    }

    internal suspend fun loadLibraryPreview(item: MediaItem): LibraryPreview {
        val profile = profileManager.getProfileIdSync()
        val key = "$profile:${libraryPreviewKey(item)}"
        libraryPreviews[key]?.let { return it.copy(item = mergeLibraryPreview(item, it.item)) }
        val details = if (item.id > 0 && !item.isHomeServer) try {
            when (item.mediaType) {
                MOVIE -> mediaRepository.getMovieDetails(item.id)
                TV -> mediaRepository.getTvDetails(item.id)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null } else null
        val preview = mergeLibraryPreview(item, details)
        val provider = if (item.id > 0 && !item.isHomeServer) try {
            mediaRepository.getStreamingServices(item.mediaType, item.id,
                preferredRegion = java.util.Locale.getDefault().country)?.services?.firstOrNull()?.logoUrl
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null } else item.primaryNetworkLogo
        val result = LibraryPreview(preview, provider)
        if (profileManager.getProfileIdSync() == profile && (details != null || item.isHomeServer || item.id <= 0)) {
            if (libraryPreviews.size >= 80) libraryPreviews.remove(libraryPreviews.keys.first())
            libraryPreviews[key] = result
        }
        return result
    }

    private val previewPermits = Semaphore(2)

    /** A visible collection requests one cover without changing the active list. */
    suspend fun collectionCover(source: WatchlistSourceItem): String? = previewPermits.withPermit {
        val explicit = (source as? WatchlistSourceItem.Catalog)?.config?.collectionCoverImageUrl
        explicit?.takeIf { it.isNotBlank() }
            ?: sourceItemsCache[source.id]?.firstOrNull()?.let { it.backdrop ?: it.image }
            ?: try {
                val first = when(source) {
                    is WatchlistSourceItem.Catalog -> mediaRepository.loadCustomCatalog(source.config, maxItems = 1)?.items?.firstOrNull()
                    is WatchlistSourceItem.TrackerList -> traktRepository.getPersonalListItems(source.listKey).firstOrNull()
                    else -> null
                }
                first?.let { it.backdrop ?: it.image }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
    }

    private fun loadWatchlistInstant() {
        sourceLoadJob = viewModelScope.launch {
            markSourceRefreshed(WatchlistSourceItem.MyWatchlist.id)
            val initialLocalItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
            if (initialLocalItems.isNotEmpty()) {
                sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = initialLocalItems
                if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = initialLocalItems.filter { it.mediaType == MOVIE },
                        series = initialLocalItems.filter { it.mediaType == TV }
                    )
                    fetchLogos(initialLocalItems)
                }
            }

            if (initialLocalItems.isEmpty()) {
                withTimeoutOrNull(3_500) {
                    try {
                        cloudSyncRepository.pullFromCloud()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        AppLogger.recordException(
                            throwable = e,
                            context = watchlistDiagnosticContext("startup_cloud_pull")
                        )
                    }
                }
                val cloudItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                if (cloudItems.isNotEmpty()) {
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = cloudItems
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = cloudItems.filter { it.mediaType == MOVIE },
                            series = cloudItems.filter { it.mediaType == TV }
                        )
                        fetchLogos(cloudItems)
                    }
                }
            }

            val remoteConnected = try { remoteSyncManager.isRemoteConnected() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
            if (!remoteConnected) {
                val items = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = items
                if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = items.filter { it.mediaType == MOVIE },
                        series = items.filter { it.mediaType == TV }
                    )
                    if (items.isNotEmpty()) fetchLogos(items)
                    if (items.isNotEmpty()) enrichLocalWatchlistInBackground()
                }
                initialLoadComplete = true
                return@launch
            }

            val visibleItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
            sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = visibleItems
            if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                _uiState.value = _uiState.value.copy(
                    isLoading = visibleItems.isEmpty(),
                    movies = visibleItems.filter { it.mediaType == MOVIE },
                    series = visibleItems.filter { it.mediaType == TV }
                )
                if (visibleItems.isNotEmpty()) fetchLogos(visibleItems)
                if (visibleItems.needsArtworkEnrichment()) enrichLocalWatchlistInBackground()
            }
            initialLoadComplete = true

            val syncedFromTrakt = withTimeoutOrNull(12_000) {
                syncTraktWatchlistSuspend()
            } ?: false

            if (!syncedFromTrakt) {
                val fallbackItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                if (fallbackItems.isNotEmpty()) {
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = fallbackItems
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = fallbackItems.filter { it.mediaType == MOVIE },
                            series = fallbackItems.filter { it.mediaType == TV }
                        )
                        fetchLogos(fallbackItems)
                        enrichLocalWatchlistInBackground()
                    }
                } else if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = appText(R.string.watchlist_error_load_trakt)
                    )
                }
            } else {
                enrichLocalWatchlistInBackground()
            }
        }
    }

    private fun enrichLocalWatchlistInBackground() {
        if (enrichmentInFlight) {
            enrichmentRequested = true
            return
        }
        enrichmentInFlight = true
        viewModelScope.launch {
            try {
                do {
                    enrichmentRequested = false
                    val enrichedItems = watchlistRepository.refreshWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = enrichedItems
                        if (enrichedItems.isNotEmpty()) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                movies = enrichedItems.filter { it.mediaType == MOVIE },
                                series = enrichedItems.filter { it.mediaType == TV }
                            )
                            fetchLogos(enrichedItems)
                        } else if (_uiState.value.isLoading) {
                            _uiState.value = _uiState.value.copy(isLoading = false)
                        }
                    }
                } while (enrichmentRequested)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                AppLogger.recordException(
                    throwable = error,
                    context = watchlistDiagnosticContext("background_enrich")
                )
                if (_uiState.value.isLoading && _uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                    val fallbackItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = fallbackItems.filter { it.mediaType == MOVIE },
                        series = fallbackItems.filter { it.mediaType == TV }
                    )
                }
            } finally {
                enrichmentInFlight = false
            }
        }
    }

    fun refresh() {
        if (_uiState.value.selectedSourceId != WatchlistSourceItem.MyWatchlist.id) {
            loadActiveSourceItems(forceRefresh = true)
            return
        }
        viewModelScope.launch {
            val hadItems = _uiState.value.allItems.isNotEmpty()
            _uiState.value = _uiState.value.copy(isLoading = !hadItems)
            try {
                val remoteConnected = try { remoteSyncManager.isRemoteConnected() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
                val syncedFromTrakt = if (remoteConnected) {
                    withTimeoutOrNull(15_000) { syncTraktWatchlistSuspend() } ?: false
                } else {
                    false
                }
                if (!syncedFromTrakt && !remoteConnected) {
                    val items = watchlistRepository.refreshWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = items
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = items.filter { it.mediaType == MOVIE },
                        series = items.filter { it.mediaType == TV }
                    )
                } else if (!syncedFromTrakt) {
                    showLocalWatchlistOrError(appText(R.string.watchlist_error_load_trakt))
                } else {
                    enrichLocalWatchlistInBackground()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.recordException(
                    throwable = e,
                    context = watchlistDiagnosticContext("refresh")
                )
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    toastMessage = appText(R.string.watchlist_error_refresh),
                    toastType = ToastType.ERROR
                )
            }
        }
    }


    private fun markSourceRefreshed(sourceId: String) {
        lastSourceRefreshAt[sourceId] = (System.nanoTime() / 1_000_000L)
    }

    fun refreshAfterResume() {
        if (!initialLoadComplete) return
        val sourceId = _uiState.value.selectedSourceId
        // ON_RESUME fires after every Details visit. Local watchlist edits already arrive
        // through the repository flow, so a network refresh is only worth it now and then.
        if (!libraryResumeRefreshDue(lastSourceRefreshAt[sourceId], (System.nanoTime() / 1_000_000L))) return
        markSourceRefreshed(sourceId)
        if (sourceId != WatchlistSourceItem.MyWatchlist.id) {
            // With more than one page loaded, a page-one reload would drop the rest and jump the grid.
            if ((sourceItemsCache[sourceId]?.size ?: 0) > LIBRARY_PAGE_SIZE) return
            loadActiveSourceItems(forceRefresh = true)
        } else {
            viewModelScope.launch {
                val remoteConnected = try { remoteSyncManager.isRemoteConnected() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
                if (!remoteConnected || traktSyncInFlight) return@launch
                val syncedFromTrakt = withTimeoutOrNull(10_000) { syncTraktWatchlistSuspend() } ?: false
                if (!syncedFromTrakt && _uiState.value.isLoading) {
                    val fallbackItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        movies = fallbackItems.filter { it.mediaType == MOVIE },
                        series = fallbackItems.filter { it.mediaType == TV }
                    )
                }
            }
        }
    }

    private suspend fun showLocalWatchlistOrError(message: String) {
        val cachedItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
        if (cachedItems.isNotEmpty()) {
            sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = cachedItems
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                movies = cachedItems.filter { it.mediaType == MOVIE },
                series = cachedItems.filter { it.mediaType == TV }
            )
            fetchLogos(cachedItems)
        } else {
            _uiState.value = _uiState.value.copy(isLoading = false, error = message)
        }
    }

    fun removeFromWatchlist(item: MediaItem) {
        if (_uiState.value.selectedSourceId != WatchlistSourceItem.MyWatchlist.id) return
        viewModelScope.launch {
            try {
                val remoteConnected = try { remoteSyncManager.isRemoteConnected() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; false }
                val isAnime = item.mediaType == TV &&
                    item.originalLanguage.equals("ja", ignoreCase = true) &&
                    item.genreIds.contains(16)
                if (remoteConnected && !remoteSyncManager.removeFromWatchlist(item.mediaType, item.id, isAnime)) {
                    throw IllegalStateException(appText(R.string.watchlist_failed_remove_trakt))
                }

                watchlistRepository.removeFromWatchlist(item.mediaType, item.id)

                val current = _uiState.value
                val updatedMovies = current.movies.filter { it.id != item.id || it.mediaType != item.mediaType }
                val updatedSeries = current.series.filter { it.id != item.id || it.mediaType != item.mediaType }
                sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = updatedMovies + updatedSeries

                _uiState.value = current.copy(
                    movies = updatedMovies,
                    series = updatedSeries,
                    toastMessage = appText(R.string.watchlist_toast_removed),
                    toastType = ToastType.SUCCESS
                )
                try {
                    cloudSyncRepository.pushToCloud()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    AppLogger.recordException(
                        throwable = e,
                        context = watchlistDiagnosticContext("remove_cloud_push")
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                AppLogger.recordException(
                    throwable = e,
                    context = watchlistDiagnosticContext(
                        phase = "remove",
                        extra = mapOf("media_type" to item.mediaType.name.lowercase())
                    )
                )
                _uiState.value = _uiState.value.copy(
                    toastMessage = appText(R.string.watchlist_failed_remove),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    private suspend fun syncTraktWatchlistSuspend(): Boolean {
        if (traktSyncInFlight) return true
        traktSyncInFlight = true
        val requestedProfileId = profileManager.getProfileIdSync()
        return try {
            val syncResult = remoteSyncManager.getWatchlist()
            if (profileManager.getProfileIdSync() != requestedProfileId) return false
            if (syncResult == null || !syncResult.connected) {
                false
            } else {
                val traktItems = syncResult.items.orEmpty()
                val rawCount = syncResult.rawCount
                if (traktItems.isNotEmpty()) {
                    watchlistRepository.clearWatchlistCache()
                    val orderedTraktItems = traktItems.watchlistDisplayOrder()
                    watchlistRepository.syncFromTraktOrder(orderedTraktItems, requestedProfileId)
                    val mergedItems = watchlistRepository.getLocalWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = mergedItems
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = mergedItems.filter { it.mediaType == MOVIE },
                            series = mergedItems.filter { it.mediaType == TV }
                        )
                        fetchLogos(mergedItems)
                    }
                    runCatching { cloudSyncRepository.pushToCloud() }
                } else if (rawCount == 0) {
                    val cachedItems = (watchlistRepository.getCachedItems().ifEmpty {
                        watchlistRepository.getWatchlistItems()
                    }).watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = cachedItems
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = cachedItems.filter { it.mediaType == MOVIE },
                            series = cachedItems.filter { it.mediaType == TV }
                        )
                        if (cachedItems.isNotEmpty()) {
                            fetchLogos(cachedItems)
                        }
                    }
                } else {
                    val cachedItems = watchlistRepository.getWatchlistItems().watchlistDisplayOrder().enrichWithPlaybackProgress()
                    sourceItemsCache[WatchlistSourceItem.MyWatchlist.id] = cachedItems
                    if (_uiState.value.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            movies = cachedItems.filter { it.mediaType == MOVIE },
                            series = cachedItems.filter { it.mediaType == TV }
                        )
                        fetchLogos(cachedItems)
                    }
                }
                true
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            AppLogger.recordException(
                throwable = error,
                context = watchlistDiagnosticContext("trakt_sync")
            )
            false
        } finally {
            traktSyncInFlight = false
        }
    }

    fun dismissToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }

    companion object {
        private const val LIBRARY_PAGE_SIZE = 60
        private const val LIBRARY_LOGO_INITIAL_PREFETCH = 12
        private const val LIBRARY_CACHE_ENTRY_LIMIT = 12
        private const val TRAKT_WATCHLIST_KEY = "__watchlist__"
        /** The one MDBList entry shown while its lists cannot be read. */
        private const val MDBLIST_STATUS_KEY = "__mdblist_status__"
        // The status keys stay English so the Simkl API calls keep working;
        // only the rendered list title is localized.
        private val SIMKL_LIBRARY_LISTS = listOf(
            Triple("watching", "Watching", R.string.watchlist_simkl_watching),
            Triple("plantowatch", "Plan to watch", R.string.watchlist_simkl_plan_to_watch),
            Triple("completed", "Completed", R.string.watchlist_simkl_completed),
            Triple("hold", "On hold", R.string.watchlist_simkl_on_hold),
            Triple("dropped", "Dropped", R.string.watchlist_simkl_dropped)
        )
        private val BROWSABLE_LIBRARY_TYPES = setOf(
            "",
            "movie",
            "movies",
            "show",
            "shows",
            "series",
            "tvshows",
            "mixed"
        )
    }
}

/** A source refreshes on resume only when its last network refresh is older than this. */
internal const val LIBRARY_RESUME_REFRESH_INTERVAL_MS = 5 * 60_000L

internal fun libraryResumeRefreshDue(lastRefreshAt: Long?, now: Long): Boolean =
    lastRefreshAt == null || now - lastRefreshAt >= LIBRARY_RESUME_REFRESH_INTERVAL_MS
