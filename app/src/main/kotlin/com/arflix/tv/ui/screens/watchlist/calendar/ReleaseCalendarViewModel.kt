package com.arflix.tv.ui.screens.watchlist.calendar

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.CalendarAgenda
import com.arflix.tv.data.model.CalendarPeriod
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReminders
import com.arflix.tv.data.model.CalendarWatched
import com.arflix.tv.data.model.calendarAgenda
import com.arflix.tv.data.model.calendarUpcomingPeriod
import com.arflix.tv.data.model.ReleaseCalendarSource
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.calendarReleaseOrder
import com.arflix.tv.data.repository.CalendarWatchlists
import com.arflix.tv.data.repository.CalendarMonthPreview
import com.arflix.tv.data.repository.CalendarLoadProgress
import com.arflix.tv.data.repository.CalendarReminderRepository
import com.arflix.tv.data.repository.ReleaseCalendarCache
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.calendarCacheDigest
import com.arflix.tv.data.repository.mergeCalendarPreview
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.ReleaseCalendarRepository
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.data.repository.mergeCalendarWatchlists
import com.arflix.tv.util.traktDataStore
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.util.resolveAppLanguage
import com.arflix.tv.util.ContentRating
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.ui.screens.home.COMING_UP_ON_HOME
import com.arflix.tv.ui.screens.home.upcomingHomeItems
import com.arflix.tv.util.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The two ways to look at the calendar. */
enum class CalendarView { UPCOMING, MONTH }

data class ReleaseCalendarUiState(
    val view: CalendarView = CalendarView.UPCOMING,
    /** Moves along at midnight, also while the app stays open for days. */
    val today: LocalDate = LocalDate.now(),
    /** Null shows series and films. */
    val typeFilter: MediaType? = null,
    /** Releases of the "Coming up" view, for all sources and types. */
    val upcoming: List<CalendarRelease> = emptyList(),
    val watched: CalendarWatched = CalendarWatched(),
    val month: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val sources: List<ReleaseCalendarSource> = listOf(ReleaseCalendarSource.ALL, ReleaseCalendarSource.ARVIO),
    val selectedSourceId: String = ReleaseCalendarSource.ALL.id,
    /** Complete month result. Use visibleEntries for the selected source. */
    val entries: List<CalendarRelease> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val timezone: ZoneId = ZoneId.systemDefault(),
    val warnings: List<String> = emptyList(),
    val watchlistCount: Int = 0,
    val sourceCounts: Map<String, Int> = emptyMap(),
    val incompleteSourceIds: Set<String> = emptySet(),
    val failedTitleKeys: Set<Pair<MediaType, Int>> = emptySet(),
    val region: String = Locale.getDefault().country.ifBlank { "US" }
) {
    val visibleEntries: List<CalendarRelease> get() = entries.filter(::isShown).sortedWith(calendarReleaseOrder)
    val hasFilter: Boolean get() = typeFilter != null || selectedSourceId != ReleaseCalendarSource.ALL.id
    fun agenda(now: Instant): CalendarAgenda = calendarAgenda(upcoming.filter(::isShown), watched, today, now)
    private fun isShown(release: CalendarRelease) =
        (selectedSourceId == ReleaseCalendarSource.ALL.id || selectedSourceId in release.sourceIds) &&
            (typeFilter == null || release.media.mediaType == typeFilter)

    /** The first day with a release after the selected one, also when it is in a later month. */
    internal fun nextReleaseDate(): LocalDate? =
        (entries + upcoming).filter { it.date > selectedDate && isShown(it) }.minOfOrNull { it.date }

    /** The month view also fills the days of the neighbouring months in its grid. */
    internal val period: CalendarPeriod get() = when (view) {
        CalendarView.UPCOMING -> calendarUpcomingPeriod(today)
        CalendarView.MONTH -> calendarMonthDays(month).let { CalendarPeriod(it.first(), it.last()) }
    }
    internal val loadedEntries: List<CalendarRelease> get() = if (view == CalendarView.UPCOMING) upcoming else entries
    internal fun withLoaded(releases: List<CalendarRelease>) =
        if (view == CalendarView.UPCOMING) copy(upcoming = releases) else copy(entries = releases)
    val selectedIncomplete: Boolean get() = error != null || selectedSourceId in incompleteSourceIds ||
        (selectedSourceId == ReleaseCalendarSource.ALL.id && (warnings.isNotEmpty() || incompleteSourceIds.isNotEmpty()))
    val releasesByDate: Map<LocalDate, List<CalendarRelease>> get() = visibleEntries.groupBy { it.date }
    val selectedDayReleases: List<CalendarRelease> get() = visibleEntries.filter { it.date == selectedDate }
    val selectedSource: ReleaseCalendarSource get() = sources.firstOrNull { it.id == selectedSourceId }
        ?: ReleaseCalendarSource.ALL
}

@HiltViewModel
class ReleaseCalendarViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repository: ReleaseCalendarRepository,
    private val watchlistRepository: WatchlistRepository,
    private val profileManager: ProfileManager,
    private val cache: ReleaseCalendarCache,
    private val traktRepository: TraktRepository,
    private val reminderRepository: CalendarReminderRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReleaseCalendarUiState())
    val uiState: StateFlow<ReleaseCalendarUiState> = _uiState.asStateFlow()
    private val _homeUpcomingItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeUpcomingItems: StateFlow<List<MediaItem>> = _homeUpcomingItems.asStateFlow()
    val reminders: StateFlow<CalendarReminders> = reminderRepository.reminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarReminders())
    private var watchedJob: Job? = null
    private var homeUpcomingEnabled = false
    private var sourceSnapshot: CalendarWatchlists? = null
    private var sourceLoadedAt = 0L
    private var loadJob: Job? = null
    private var requestId = 0L
    private var activeProfileId: String? = null
    private var contentLanguage = "en-US"
    private var privateCacheIdentity = ""
    private var previewSourceCounts = emptyMap<String, Int>()
    private val readyIdentity = MutableStateFlow("")
    private var foreground = false
    private var backgroundLoad = false

    init {
        viewModelScope.launch {
            profileManager.activeProfileId.collectLatest { profileId ->
                homeUpcomingEnabled = false
                _homeUpcomingItems.value = emptyList()
                val key = booleanPreferencesKey("profile_${profileId}_$COMING_UP_ON_HOME")
                context.settingsDataStore.data.map { it[key] == true }.distinctUntilChanged().collectLatest { enabled ->
                    homeUpcomingEnabled = enabled
                    if (enabled) refreshHomeUpcoming() else _homeUpcomingItems.value = emptyList()
                }
            }
        }
        viewModelScope.launch {
            profileManager.activeProfileId.distinctUntilChanged().collectLatest { profileId ->
                activeProfileId = profileId
                privateCacheIdentity = ""
                readyIdentity.value = ""
                sourceSnapshot = null
                sourceLoadedAt = 0L
                loadJob?.cancel()
                requestId++
                previewSourceCounts = emptyMap()
                _uiState.update { old -> ReleaseCalendarUiState(view = old.view, month = old.month, selectedDate = old.selectedDate) }
                // Populate the local StateFlow before deriving a private preview key. Its initial
                // empty value must not briefly resurrect an older, now-removed watchlist.
                watchlistRepository.getLocalWatchlistItems()
                // Observe only this profile's connection identity. Tokens are never sent to UI or logs.
                val credentialKeys = setOf("trakt_access_token", "simkl_access_token", "mdblist_api_key", "mdblist_access_token")
                    .map { "profile_${profileId}_$it" }.toSet()
                val connections = context.traktDataStore.data.map { preferences ->
                    preferences.asMap().entries.filter { it.key.name in credentialKeys }
                        .map { it.key.name to it.value.toString() }.sortedBy { it.first }
                        .let { calendarCacheDigest(it.toString()) }
                }.distinctUntilChanged()
                val language = context.settingsDataStore.data.map { resolveAppLanguage(it, profileId) }.distinctUntilChanged()
                combine(watchlistRepository.watchlistItems, connections, language) { items, connectionsKey, languageTag ->
                    // Artwork/progress enrichment does not change calendar membership and must
                    // not cancel and restart every title request while the list fills in.
                    Triple(items.map { "${it.mediaType}:${it.id}" }.distinct().sorted(), connectionsKey, languageTag)
                }.distinctUntilChanged().collectLatest { (items, connectionsKey, languageTag) ->
                    contentLanguage = languageTag
                    privateCacheIdentity = calendarCacheDigest("$profileId|$connectionsKey|$items|$languageTag")
                    _homeUpcomingItems.value = emptyList()
                    readyIdentity.value = privateCacheIdentity
                    loadJob?.cancel()
                    requestId++
                    sourceSnapshot = null
                    previewSourceCounts = emptyMap()
                    _uiState.update { it.copy(entries = emptyList(), upcoming = emptyList(), warnings = emptyList(), failedTitleKeys = emptySet(), incompleteSourceIds = emptySet(), sourceCounts = emptyMap(), region = ContentRating.regionOf(languageTag)) }
                    _uiState.update { it.copy(isLoading = true) }
                    if (foreground) reload(forceSources = true)
                }
            }
        }
    }

    fun selectView(view: CalendarView) {
        if (view == _uiState.value.view) return
        _uiState.update { it.copy(view = view, warnings = emptyList(), error = null, failedTitleKeys = emptySet(), incompleteSourceIds = emptySet()) }
        reload()
    }

    fun selectType(type: MediaType?) = _uiState.update { it.copy(typeFilter = type) }

    /** Back to the current day, from any month. */
    fun goToToday() = selectDate(_uiState.value.today)

    fun toggleReminder(release: CalendarRelease) {
        val state = _uiState.value
        viewModelScope.launch { reminderRepository.toggle(release.media, (state.upcoming + state.entries).distinctBy { it.id }) }
    }

    /** Follows the clock: a calendar that stays open for days must not keep showing the old day. */
    fun updateToday() {
        val today = LocalDate.now()
        val state = _uiState.value
        if (today == state.today) return
        // Someone looking at another day or month keeps it.
        val follow = state.selectedDate == state.today
        _uiState.update { it.copy(today = today, selectedDate = if (follow) today else it.selectedDate,
            month = if (follow) YearMonth.from(today) else it.month,
            entries = if (follow && YearMonth.from(today) != it.month) emptyList() else it.entries) }
        if (foreground) reload()
    }

    private fun refreshWatched() {
        watchedJob?.cancel()
        watchedJob = viewModelScope.launch(Dispatchers.Default) {
            suspend fun publish() {
                val profileId = activeProfileId
                val watched = CalendarWatched(traktRepository.getWatchedMoviesFromCache(), traktRepository.getWatchedEpisodesFromCache())
                if (profileId == profileManager.getProfileIdSync()) _uiState.update { it.copy(watched = watched) }
            }
            // What this device knows shows at once; the trackers may take a while.
            publish()
            try {
                traktRepository.initializeWatchedCache()
                publish()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) { }
        }
    }

    fun selectDate(date: LocalDate) {
        val changedMonth = YearMonth.from(date) != _uiState.value.month
        _uiState.update { it.copy(selectedDate = date, month = YearMonth.from(date),
            entries = if (changedMonth) emptyList() else it.entries,
            warnings = if (changedMonth) emptyList() else it.warnings,
            error = if (changedMonth) null else it.error,
            failedTitleKeys = if (changedMonth) emptySet() else it.failedTitleKeys,
            incompleteSourceIds = if (changedMonth) emptySet() else it.incompleteSourceIds) }
        if (changedMonth) reload()
    }

    fun changeMonth(offset: Long) = selectMonth(_uiState.value.month.plusMonths(offset))

    fun selectMonth(month: YearMonth) {
        if (month == _uiState.value.month) return
        _uiState.update { state ->
            state.copy(month = month, selectedDate = month.atDay(state.selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())),
                entries = emptyList(), warnings = emptyList(), error = null, failedTitleKeys = emptySet(), incompleteSourceIds = emptySet())
        }
        reload()
    }

    fun selectSource(id: String) {
        if (_uiState.value.sources.none { it.id == id }) return
        _uiState.update { it.copy(selectedSourceId = id, watchlistCount = countForSource(id)) }
    }

    fun refresh() {
        _uiState.update { it.copy(timezone = ZoneId.systemDefault()) }
        reload(forceSources = true, retryFailures = true)
    }

    /** Safe to call on tab entry and ON_RESUME; fresh/in-flight results are reused. */
    fun onVisible() {
        foreground = true
        backgroundLoad = false
        updateToday()
        refreshWatched()
        val timezone = ZoneId.systemDefault()
        val timezoneChanged = timezone != _uiState.value.timezone
        if (timezoneChanged) _uiState.update { it.copy(timezone = timezone, entries = emptyList(), upcoming = emptyList()) }
        if (!timezoneChanged && loadJob?.isActive == true) return
        if (timezoneChanged || _uiState.value.isLoading || sourceSnapshot == null || System.currentTimeMillis() - sourceLoadedAt >= 2 * 60_000L) {
            reload()
        }
    }

    fun onHidden() {
        foreground = false
        loadJob?.takeIf { it.isActive }?.cancel()
    }

    /** Called only after Home is idle; cancellation never cancels a promoted foreground load. */
    suspend fun preloadIdle() {
        val identity = withTimeoutOrNull(5_000) { readyIdentity.first { it.isNotBlank() } } ?: return
        if (foreground) return
        updateToday()
        // The next visit starts with what is coming up, and Home shows the same releases.
        selectView(CalendarView.UPCOMING)
        refreshHomeUpcoming()
        if (loadJob?.isActive != true && (_uiState.value.isLoading || sourceSnapshot == null ||
            System.currentTimeMillis() - sourceLoadedAt >= 2 * 60_000L)) reload(background = true)
        val job = loadJob
        try {
            job?.join()
            if (identity != privateCacheIdentity || foreground || _uiState.value.isLoading) return
            val snapshot = sourceSnapshot ?: return
            val state = _uiState.value
            val language = contentLanguage
            for (offset in listOf(0L, 1L)) {
                val monthState = state.copy(view = CalendarView.MONTH, month = YearMonth.from(state.today).plusMonths(offset))
                val key = previewKey(identity, monthState)
                if (cache.readMonth(key) != null) continue
                // The months use only metadata already fetched for the coming releases.
                // Missing metadata is filled normally when the user actually opens that month.
                val result = withContext(Dispatchers.Default) {
                    repository.loadPeriod(snapshot, monthState.period, state.timezone, state.region, language, cacheOnly = true)
                }
                if (identity != privateCacheIdentity || foreground) return
                if (result.entries.isNotEmpty()) cache.writeMonth(key, CalendarMonthPreview(result.entries,
                    state.sources.associate { it.id to countForSource(it.id) }))
            }
            refreshHomeUpcoming()
        } finally {
            if (loadJob === job && backgroundLoad && job?.isActive == true) {
                requestId++
                job.cancel()
            }
        }
    }

    private suspend fun refreshHomeUpcoming() {
        val identity = privateCacheIdentity.takeIf { it.isNotBlank() && homeUpcomingEnabled } ?: return
        val profileId = activeProfileId ?: return
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val key = previewKey(identity, ReleaseCalendarUiState(timezone = zone, region = ContentRating.regionOf(contentLanguage)))
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag(contentLanguage))
        val items = withContext(Dispatchers.Default) {
            upcomingHomeItems(cache.readMonth(key)?.entries.orEmpty(), today, Instant.now(), formatter)
        }
        if (identity == privateCacheIdentity && profileManager.getProfileIdSync() == profileId && homeUpcomingEnabled) {
            _homeUpcomingItems.value = items
        }
    }

    /** The upcoming preview keeps one key: yesterday's still has nearly all of today's releases. */
    private fun previewKey(identity: String, state: ReleaseCalendarUiState): String {
        val period = if (state.view == CalendarView.UPCOMING) "upcoming" else state.month.toString()
        return "$identity|$period|${state.timezone.id}|${state.region}"
    }

    private fun countForSource(id: String): Int {
        val items = sourceSnapshot?.items ?: return previewSourceCounts[id] ?: 0
        return if (id == ReleaseCalendarSource.ALL.id) mergeCalendarWatchlists(items).size
        else items.entries.firstOrNull { it.key.id == id }?.value.orEmpty().distinctBy { it.mediaType to it.id }.size
    }

    private fun updateSources(snapshot: CalendarWatchlists, complete: Boolean) {
        if (sourceSnapshot === snapshot && (!complete || sourceLoadedAt != 0L)) return
        sourceSnapshot = snapshot
        // A partial source result must never be reused as a complete private snapshot.
        if (!complete) sourceLoadedAt = 0L
        else if (sourceLoadedAt == 0L) sourceLoadedAt = System.currentTimeMillis()
        _uiState.update { state ->
            val available = listOf(ReleaseCalendarSource.ALL, ReleaseCalendarSource.ARVIO) + snapshot.items.keys
            val sources = (available + if (complete) emptyList() else state.sources).distinct()
            val selectedId = state.selectedSourceId.takeIf { id -> sources.any { it.id == id } }
                ?: ReleaseCalendarSource.ALL.id
            state.copy(sources = sources, selectedSourceId = selectedId, watchlistCount = countForSource(selectedId),
                sourceCounts = sources.associate { it.id to countForSource(it.id) })
        }
    }

    private fun reload(forceSources: Boolean = false, forceRefresh: Boolean = false, background: Boolean = false, retryFailures: Boolean = false) {
        val profileId = activeProfileId ?: return
        if (privateCacheIdentity.isBlank()) return
        val sequence = ++requestId
        val retryTitles = if (retryFailures) _uiState.value.failedTitleKeys else emptySet()
        val reusableSources = if (retryFailures && sourceLoadedAt != 0L) sourceSnapshot else null
        loadJob?.cancel()
        backgroundLoad = background
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val current = _uiState.value
                val language = contentLanguage
                val cacheKey = previewKey(privateCacheIdentity, current)
                val preview = if (!forceRefresh) cache.readMonth(cacheKey) else null
                var lastPreviewWrite = 0L
                var latestProgress: CalendarLoadProgress? = null
                var lastUiPublish = 0L
                fun publishEntries(progress: CalendarLoadProgress) {
                    val now = System.currentTimeMillis()
                    if (lastUiPublish == 0L || now - lastUiPublish >= 100L ||
                        (_uiState.value.loadedEntries.isEmpty() && progress.month.entries.isNotEmpty())) {
                        lastUiPublish = now
                        val failedSources = progress.watchlists.failedSources.map { it.id }.toSet() +
                            progress.watchlists.items.filterValues { items -> items.any { (it.mediaType to it.id) in progress.month.failedTitles } }.keys.map { it.id } +
                            progress.watchlists.items.keys.filter { source -> progress.watchlists.warnings.any { it.startsWith(source.label) } }.map { it.id }
                        _uiState.update { it.withLoaded(mergeCalendarPreview(preview?.entries.orEmpty(), progress)).copy(warnings = progress.month.warnings,
                            incompleteSourceIds = failedSources, failedTitleKeys = progress.month.failedTitles) }
                    }
                }
                if (sequence != requestId || profileManager.getProfileIdSync() != profileId) return@launch
                if (preview != null) {
                    previewSourceCounts = preview.sourceCounts
                    _uiState.update { state -> state.withLoaded(preview.entries).copy(
                        sources = ReleaseCalendarSource.entries.filter { it.id in preview.sourceCounts || it == ReleaseCalendarSource.ALL || it == ReleaseCalendarSource.ARVIO },
                        watchlistCount = preview.sourceCounts[state.selectedSourceId] ?: 0,
                        sourceCounts = preview.sourceCounts
                    ) }
                }
                if (forceRefresh) repository.invalidateMetadata()
                val snapshot = sourceSnapshot?.takeIf {
                    !forceSources && it.profileId == profileId && System.currentTimeMillis() - sourceLoadedAt < 2 * 60_000L
                }
                val result = if (snapshot != null) {
                    updateSources(snapshot, complete = true)
                    withContext(Dispatchers.Default) { repository.loadPeriod(snapshot, current.period, current.timezone, current.region, language, retryTitles = retryTitles) { partial ->
                      withContext(Dispatchers.Main.immediate) {
                        if (sequence == requestId && profileManager.getProfileIdSync() == profileId) {
                            // Cached source snapshots need the same failure/removal reconciliation
                            // as fresh providers, including when changing back to an earlier month.
                            val progress = CalendarLoadProgress(snapshot, partial, true, partial.completedTitles)
                            latestProgress = progress
                            publishEntries(progress)
                        }
                      }
                    } }.also { completed -> latestProgress = CalendarLoadProgress(snapshot, completed, true, completed.completedTitles) }
                } else {
                    withContext(Dispatchers.Default) { repository.loadCalendar(profileId, current.period, current.timezone, current.region, language, forceRefresh,
                        retryTitles = retryTitles, reuseWatchlists = reusableSources) { progress ->
                      withContext(Dispatchers.Main.immediate) {
                        if (sequence == requestId && profileManager.getProfileIdSync() == profileId) {
                            latestProgress = progress
                            updateSources(progress.watchlists, progress.watchlistsComplete)
                            publishEntries(progress)
                            // The first usable dates also survive leaving the app while a slower
                            // provider is still busy. Never replace a full preview with a partial one.
                            val now = System.currentTimeMillis()
                            if (preview == null && progress.month.entries.isNotEmpty() && now - lastPreviewWrite >= 2_000L) {
                                lastPreviewWrite = now
                                cache.writeMonth(cacheKey, CalendarMonthPreview(progress.month.entries,
                                    _uiState.value.sources.associate { it.id to countForSource(it.id) }))
                            }
                        }
                      }
                    } }
                }
                if (sequence != requestId || profileManager.getProfileIdSync() != profileId) return@launch
                val finalEntries = latestProgress?.let { mergeCalendarPreview(preview?.entries.orEmpty(), it) } ?: result.entries
                latestProgress?.let { lastUiPublish = 0; publishEntries(it) }
                _uiState.update { it.withLoaded(finalEntries).copy(warnings = result.warnings, failedTitleKeys = result.failedTitles, isLoading = false) }
                // Successful removals are persisted even if another provider failed. Retained
                // fallback dates keep the original expiry, so outages cannot preserve them forever.
                val failedSources = latestProgress?.watchlists?.failedSources.orEmpty().map { it.id }.toSet()
                val counts = _uiState.value.sources.associate { source -> source.id to
                    (if (source.id in failedSources) preview?.sourceCounts?.get(source.id) ?: countForSource(source.id) else countForSource(source.id)) }
                val refreshedAt = if (result.warnings.isNotEmpty() && preview != null) preview.refreshedAt else System.currentTimeMillis()
                cache.writeMonth(cacheKey, CalendarMonthPreview(finalEntries, counts, refreshedAt))
                if (!background) refreshHomeUpcoming()
                if (current.view == CalendarView.UPCOMING) reminderRepository.refresh(finalEntries)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (sequence == requestId && profileManager.getProfileIdSync() == profileId) {
                    _uiState.update { it.copy(isLoading = false, error = uiText("Release calendar could not be loaded. Please try again.", R.string.calendar_load_failed)) }
                }
            }
        }
    }
}
