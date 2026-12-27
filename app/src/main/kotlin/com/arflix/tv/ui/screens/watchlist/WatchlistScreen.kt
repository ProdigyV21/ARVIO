package com.arflix.tv.ui.screens.watchlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Dns
import com.arflix.tv.ui.components.mobilePressScale
import com.arflix.tv.ui.components.SkeletonBox
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.LayoutDirection
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.arflix.tv.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.arflix.tv.data.model.*
import com.arflix.tv.data.repository.*
import com.arflix.tv.ui.components.*
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.tr
import com.arflix.tv.ui.screens.watchlist.calendar.*
import com.arflix.tv.ui.screens.collections.CollectionBackdrop
import com.arflix.tv.ui.screens.collections.CollectionSpotlight
import com.arflix.tv.ui.screens.collections.collectionSpotlightHeight
import kotlinx.coroutines.delay
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.BackgroundElevated
import java.time.LocalDate

internal enum class LibrarySection(val label: String) { WATCHLISTS("Watchlists"), LISTS("My lists"), SERVERS("Homeserver"), CALENDAR("Calendar") }
internal val LibraryTabsTopInset = AppTopBarHeight - 8.dp
@OptIn(ExperimentalFoundationApi::class)
private object LibraryTvBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
internal fun libraryColumns(width: Int, poster: Boolean, collections: Boolean = false): Int =
    if (collections) (width / 270).coerceIn(1, 3) else if (poster) (width / 115).coerceIn(2, 8) else (width / 180).coerceIn(2, 4)
internal fun WatchlistSourceItem.isPersonalCollection(): Boolean = this is WatchlistSourceItem.Catalog ||
    (this is WatchlistSourceItem.TrackerList && (provider == TrackerLibraryProvider.MDBLIST ||
        (provider == TrackerLibraryProvider.WETRAKR && listKey.startsWith(com.arflix.tv.data.repository.wetrakr.WeTrakrLists.LIST_KEY_PREFIX)) ||
        (provider == TrackerLibraryProvider.TRAKT && listKey !in setOf("__watchlist__", "watchlist", "collection", "watched"))))
internal fun librarySources(sources: List<WatchlistSourceItem>, section: LibrarySection): List<WatchlistSourceItem> =
    sources.filter { when (section) {
        LibrarySection.WATCHLISTS -> it is WatchlistSourceItem.MyWatchlist || (it is WatchlistSourceItem.TrackerList && !it.isPersonalCollection())
        LibrarySection.LISTS -> it.isPersonalCollection()
        LibrarySection.SERVERS -> it is WatchlistSourceItem.HomeServer
        LibrarySection.CALENDAR -> false
    } }

@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WatchlistScreen(
    viewModel: WatchlistViewModel = hiltViewModel(),
    currentProfile: Profile? = null,
    onNavigateToDetails: (MediaType, Int) -> Unit = { _, _ -> },
    onNavigateToHome: () -> Unit = {}, onNavigateToSearch: () -> Unit = {},
    onNavigateToTv: () -> Unit = {}, onNavigateToSettings: (String?) -> Unit = {},
    onSwitchProfile: () -> Unit = {}, onBack: () -> Unit = {},
    calendarStateOverride: ReleaseCalendarUiState? = null,
    onCalendarSelectDate: (LocalDate) -> Unit = {},
    onCalendarChangeMonth: (Long) -> Unit = {},
    onCalendarSelectSource: (String) -> Unit = {},
    onCalendarRefresh: () -> Unit = {},
    calendarViewModel: ReleaseCalendarViewModel? = null,
    onCalendarOpenRelease: ((com.arflix.tv.data.model.CalendarRelease) -> Unit)? = null,
    onCalendarPlayRelease: ((com.arflix.tv.data.model.CalendarRelease) -> Unit)? = null,
    openCalendar: Boolean = false
) {
    val rawState by viewModel.uiState.collectAsStateWithLifecycle()
    val rawHomeServers by viewModel.libraryState.collectAsStateWithLifecycle()
    val iptv by viewModel.iptvLibraryState.collectAsStateWithLifecycle()
    // An open IPTV library (#1176) takes the home-server library's place in the grid.
    val rawServers = remember(rawHomeServers, iptv) { rawHomeServers.withIptvLibrary(iptv) }
    val kidsFilterState by viewModel.kidsFilterState.collectAsStateWithLifecycle()
    // A kids profile sees its lists age-filtered; any other profile gets them unchanged.
    val state = remember(rawState, kidsFilterState) { viewModel.applyKidsFilter(rawState, kidsFilterState) }
    val servers = remember(rawServers, kidsFilterState) { viewModel.applyKidsFilter(rawServers, kidsFilterState) }
    val logos by viewModel.logoUrls.collectAsStateWithLifecycle()
    val touch = LocalDeviceType.current.isTouchDevice()
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val poster = rememberCardLayoutMode() == CardLayoutMode.POSTER
    val scrollScope = rememberCoroutineScope()
    var section by rememberSaveable(openCalendar) { mutableStateOf(if (openCalendar) LibrarySection.CALENDAR else LibrarySection.WATCHLISTS) }
    val calendarMode = section == LibrarySection.CALENDAR
    val calendarTab = remember { FocusRequester() }
    // The title in focus on the calendar's "Coming up" page; its artwork fills the page (TV).
    var calendarPreview by remember { mutableStateOf<MediaItem?>(null) }
    var openedList by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(HomeServerLibrarySort.RECENTLY_ADDED) }
    var mediaFilter by rememberSaveable { mutableStateOf<MediaType?>(null) }
    var filters by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var sourcesOpen by remember { mutableStateOf(false) }
    var topFocused by remember { mutableStateOf(false) }
    val topBarReveal = rememberTopBarReveal(topFocused)
    var topIndex by remember { mutableIntStateOf(com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.WATCHLIST, currentProfile != null).coerceAtLeast(0)) }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(topIndex, currentProfile != null) { topIndex = it }
    val selectedTab = remember { FocusRequester() }
    var initialFocusPlaced by remember { mutableStateOf(false) }
    val filterButton = remember { FocusRequester() }
    val topFocus = remember { FocusRequester() }
    val scopeSources = remember(state.sources, servers.libraries, iptv.libraries, section) {
        if(section == LibrarySection.SERVERS) servers.libraries.map { WatchlistSourceItem.HomeServer(it) } +
            iptv.libraries.map { WatchlistSourceItem.IptvVod(it) }
        else librarySources(state.sources, section)
    }
    val collections = section == LibrarySection.LISTS && openedList == null
    val serverMode = section == LibrarySection.SERVERS
    val selectedId = if (serverMode && iptv.active) "iptv_${iptv.selectedKey}"
        else if (serverMode) "server_${servers.selectedSourceRef}" else state.selectedSourceId
    val savedItems = remember(state.movies, state.series, state.selectedSourceId) {
        val combined = state.movies + state.series
        if(state.selectedSourceId == WatchlistSourceItem.MyWatchlist.id) combined.sortedByDescending { it.addedAt } else combined
    }
    val rawItems = if (serverMode) servers.items else savedItems
    val items = remember(rawItems, query, sort, mediaFilter, serverMode) {
        val filtered = rawItems.filter { (mediaFilter == null || it.mediaType == mediaFilter) && (serverMode || it.title.contains(query, true)) }
        if (serverMode) filtered else sortLibraryItems(filtered, sort)
    }
    val loading = if (serverMode) servers.isLoading else state.isLoading
    val error = if (serverMode) servers.error else state.error
    val sourceKey = if (collections) "collections" else
        "$section:$selectedId:${if (serverMode && iptv.active) iptv.selectedCategoryId.orEmpty() else ""}:$query:$sort:$mediaFilter"
    val viewports = rememberSaveable(saver = mapSaver(
        save = { states: MutableMap<String, LazyGridState> -> states.mapValues { (_, grid) -> arrayListOf(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset) } },
        restore = { saved -> saved.mapValues { (_, value) -> val position = value as List<*>; LazyGridState(position[0] as Int, position[1] as Int) }.toMutableMap() }
    )) { mutableMapOf<String, LazyGridState>() }
    val grid = remember(sourceKey) { viewports.getOrPut(sourceKey) { LazyGridState() } }
    var revealJob by remember(grid) { mutableStateOf<Job?>(null) }
    var focusedGridRow by remember(grid) { mutableStateOf<Pair<Int, Int>?>(null) }
    DisposableEffect(grid) {
        onDispose { revealJob?.cancel() }
    }
    fun revealCard(index: Int, columns: Int) {
        if (touch) return
        val row = columns to index / columns
        // Sideways focus must not cancel or restart the current row's reveal.
        if (focusedGridRow == row) return
        focusedGridRow = row
        revealJob?.cancel()
        revealJob = scrollScope.launch {
            withFrameNanos { }
            val layout = grid.layoutInfo
            val card = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (card == null) grid.animateScrollToItem(index / columns * columns) else {
                val delta = libraryRowAnchorScrollDelta(card.offset.y, card.size.height,
                    layout.viewportStartOffset + layout.beforeContentPadding,
                    layout.viewportEndOffset - layout.afterContentPadding)
                if (delta != 0) grid.animateScrollBy(delta.toFloat(), tween(160))
            }
        }
    }
    var focusedPreviewKey by rememberSaveable(currentProfile?.id, sourceKey) { mutableStateOf<String?>(null) }
    // Phones show the spotlight only above the first row, so it always previews the first title;
    // following the scroll position fetched details for every row while the spotlight was off screen.
    val previewCandidate = if (touch) items.firstOrNull()
        else items.firstOrNull { libraryPreviewKey(it) == focusedPreviewKey } ?: items.firstOrNull()
    var readyPreview by remember(currentProfile?.id, sourceKey) { mutableStateOf<LibraryPreview?>(null) }
    val activePreview = readyPreview ?: previewCandidate?.let { LibraryPreview(it) }
    val previewItem = activePreview?.item
    // One catalog identity for the spotlight and the backdrop behind the whole page.
    val myWatchlistTitle = tr(WatchlistSourceItem.MyWatchlist.title)
    val previewCatalog = remember(sourceKey, state.selectedSource.title, scopeSources, selectedId, myWatchlistTitle) {
        val source = scopeSources.firstOrNull { it.id == selectedId } ?: state.selectedSource
        CatalogConfig(sourceKey, if (source is WatchlistSourceItem.MyWatchlist) myWatchlistTitle else source.title,
            CatalogSourceType.PREINSTALLED)
    }
    // TV: remember the card that opened Details, so Back lands on it instead of nowhere.
    var lastFocusedIndex by rememberSaveable(sourceKey) { mutableStateOf<Int?>(null) }
    var returningFromDetails by rememberSaveable { mutableStateOf(false) }
    val lastCardFocus = remember(sourceKey) { FocusRequester() }
    LaunchedEffect(currentProfile?.id, sourceKey, previewCandidate?.let(::libraryPreviewKey), calendarMode, collections) {
        if (!calendarMode && !collections) {
            val item = previewCandidate
            if (item == null) {
                readyPreview = null
                return@LaunchedEffect
            }
            delay(100)
            viewModel.ensureLogo(item)
            // Swap complete previews together; never clear the description between cards.
            val preview = viewModel.loadLibraryPreview(item)
            readyPreview = preview
            if (item.isHomeServer) {
                viewModel.loadLibraryImdbRating(item)?.let { rating ->
                    readyPreview = preview.copy(item = preview.item.copy(imdbRating = rating))
                }
            }
        }
    }
    fun selectSource(source: WatchlistSourceItem) {
        if (source is WatchlistSourceItem.IptvVod) {
            viewModel.selectIptvLibrary(iptvLibraryKey(source.library))
        } else if (source is WatchlistSourceItem.HomeServer) {
            viewModel.selectLibraryProvider(source.candidate.serverKind)
            viewModel.selectLibrary(source.candidate.sourceRef)
        } else viewModel.selectSource(source.id)
        sourcesOpen = false
    }
    fun selectSection(next: LibrarySection) {
        section = next; openedList = null; query = ""; mediaFilter = null
        com.arflix.tv.ui.components.MobileTabBar.reveal()
        search = false; sourcesOpen = false; filters = false
        if (next == LibrarySection.WATCHLISTS) viewModel.selectSource(WatchlistSourceItem.MyWatchlist.id)
        if (next == LibrarySection.SERVERS && servers.selectedSourceRef == null && !iptv.active) {
            servers.libraries.firstOrNull()?.let { viewModel.selectLibraryProvider(it.serverKind); viewModel.selectLibrary(it.sourceRef) }
                ?: iptv.libraries.firstOrNull()?.let { viewModel.selectIptvLibrary(iptvLibraryKey(it)) }
        }
    }
    BackHandler(!search && !filters && !sourcesOpen) {
        when { openedList != null -> openedList = null; !touch && !topFocused -> { topBarReveal.show(); topFocus.requestFocus() }; else -> onBack() }
    }
    BackHandler(search && touch) {
        search = false
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, viewModel, grid) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            viewModel.refreshAfterResume()
            val index = lastFocusedIndex
            if (!touch && returningFromDetails && index != null) {
                returningFromDetails = false
                scrollScope.launch {
                    val columns = (grid.layoutInfo.maxSpan).coerceAtLeast(1)
                    if (index < grid.layoutInfo.totalItemsCount) grid.scrollToItem(index / columns * columns)
                    withFrameNanos { }
                    runCatching { lastCardFocus.requestFocus() }
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(serverMode, query) { if (serverMode) viewModel.setLibrarySearch(query) }
    LaunchedEffect(serverMode, servers.libraries, servers.selectedSourceRef, iptv.libraries, iptv.active) {
        if (serverMode && servers.selectedSourceRef == null && !iptv.active) {
            servers.libraries.firstOrNull()?.let { selectSource(WatchlistSourceItem.HomeServer(it)) }
                ?: iptv.libraries.firstOrNull()?.let { selectSource(WatchlistSourceItem.IptvVod(it)) }
        }
    }
    LaunchedEffect(serverMode, sort) { if (serverMode) viewModel.setLibrarySort(sort) }
    val loadingMore = if(serverMode) servers.isLoadingMore else state.isLoadingMore
    val hasMore = if(serverMode) servers.hasMore else state.hasMore
    LaunchedEffect(grid, sourceKey, items.size, rawItems.size, error, loading, loadingMore, hasMore) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (!calendarMode && !collections && error == null && !loading && !loadingMore && hasMore && (items.isEmpty() || last >= items.size - 16)) {
                if (serverMode) viewModel.loadMoreLibrary() else viewModel.loadMoreActiveSource()
            }
        }
    }
    LaunchedEffect(grid, sourceKey, items, poster) {
        if (!calendarMode && !poster && !collections) snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            val first = grid.firstVisibleItemIndex
            viewModel.prefetchLogos(items.subList(first.coerceAtMost(items.size), (last + 17).coerceAtMost(items.size)))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).testTag("oled-library")
        .onPreviewKeyEvent { event ->
            if (!touch && event.type == KeyEventType.KeyDown) topBarReveal.onKeyDown(event.key, topFocused)
            false
        }) {
        // TV: the focused title's artwork runs edge to edge behind the top bar, tabs and grid,
        // so the page reads as one surface instead of a header, a side column and a grid box.
        if (!touch && !calendarMode && !collections && items.isNotEmpty()) {
            CollectionBackdrop(previewCatalog, previewItem, false, maxHeight * 0.8f, background = Color.Black)
        }
        if (!touch && calendarMode && calendarPreview != null) {
            CollectionBackdrop(null, calendarPreview, false, maxHeight * 0.8f, background = Color.Black)
        }
        val compact = touch && (maxWidth < 700.dp || maxHeight < 500.dp)
        // Room under the tabs with the top bar on screen. The page grows when the bar leaves, and
        // the spotlight must not change size with it.
        val tvPageHeight = maxHeight - LibraryTabsTopInset - 54.dp
        // Phone in landscape: the side rail already carries the profile, so drop the big header.
        val landscapeTouch = touch && maxHeight < 500.dp && maxWidth > maxHeight
        // Soft fade + rise whenever the Library switches tab or opens a list.
        val sectionEnter = remember { Animatable(1f) }
        LaunchedEffect(section, openedList) {
            if (touch) {
                sectionEnter.snapTo(0f)
                sectionEnter.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
        }
        val sectionMotion = Modifier.graphicsLayer {
            alpha = sectionEnter.value
            translationY = (1f - sectionEnter.value) * 14.dp.toPx()
        }
        val queryChipMaxWidth = (maxWidth * 0.32f).coerceAtMost(160.dp)
        val sideWidth = if (touch) 160.dp else 126.dp
            if (!touch) {
                Box(Modifier.zIndex(1f).fillMaxWidth().height(TopBarFocusStripHeight).focusRequester(topFocus).onFocusChanged { topFocused = it.isFocused }
                    .onKeyEvent { event ->
                        // The top bar's index runs left-to-right, but Compose mirrors
                        // the row in an RTL locale, so the physical key has to be
                        // mirrored back before it reaches index arithmetic written
                        // against an LTR layout — otherwise the menu walks the wrong way.
                        if (event.type != KeyEventType.KeyDown) false else when(event.key.mirrorHorizontalForRtl(isRtl)) {
                            Key.DirectionLeft -> { topIndex = (topIndex - 1).coerceAtLeast(0); true }
                            Key.DirectionRight -> { topIndex = (topIndex + 1).coerceAtMost(topBarMaxIndex(currentProfile != null)); true }
                            Key.DirectionDown -> { selectedTab.requestFocus(); true }
                            Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                when(topBarFocusedItem(topIndex, currentProfile != null)) {
                                    SidebarItem.HOME -> onNavigateToHome(); SidebarItem.SEARCH -> onNavigateToSearch()
                                    SidebarItem.TV -> onNavigateToTv(); SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open(); SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open(); SidebarItem.SETTINGS -> onNavigateToSettings(null)
                                    SidebarItem.WATCHLIST -> selectedTab.requestFocus(); null -> onSwitchProfile()
                                }; true
                            }
                            else -> false
                        }
                    }.focusable()) {
                    AppTopBar(SidebarItem.WATCHLIST, topFocused, topIndex, profile = currentProfile, reveal = topBarReveal,
                    modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true))
                }
            }
        Column((if (touch) Modifier else Modifier.slideWithTopBar(topBarReveal, TopBarPageLift)).fillMaxSize()
            .then(if (compact && search) Modifier.imePadding() else Modifier)
            .padding(top = if (touch) 0.dp else LibraryTabsTopInset)
            .padding(horizontal = if (compact) 16.dp else 26.dp)) {
            if (touch && !landscapeTouch) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.nav_library), color = Color.White, fontSize = 28.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                com.arflix.tv.ui.components.MobileAccountButton(
                    profile = currentProfile,
                    onSwitchProfile = onSwitchProfile,
                    onOpenSettings = { onNavigateToSettings(null) },
                )
            }
            Row(Modifier.fillMaxWidth().testTag("library-section-tabs")
                .onFocusChanged { if (!touch) topBarReveal.onTopRowFocusChanged(it.hasFocus) }.then(if (compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                .heightIn(min = 48.dp)
                .padding(bottom = if(compact) 10.dp else 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                // Up from a title goes to the open section, not to the tab that happens to be above it.
                Row(Modifier.focusProperties {
                        onEnter = { if (!touch && requestedFocusDirection == FocusDirection.Up) selectedTab.requestFocus() }
                    }.focusGroup(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                    LibrarySection.entries.forEach { entry ->
                        val tabModifier = (if (section == entry) Modifier.focusRequester(selectedTab).onGloballyPositioned {
                                if(!touch && !initialFocusPlaced) { initialFocusPlaced = true; selectedTab.requestFocus() }
                            } else Modifier)
                            .then(if (entry == LibrarySection.CALENDAR) Modifier.focusRequester(calendarTab) else Modifier)
                        if (compact) OledControl(tr(entry.label), selected = section == entry,
                            modifier = tabModifier, compact = true, onClick = { selectSection(entry) })
                        else LibraryTab(tr(entry.label), selected = section == entry, modifier = tabModifier,
                            onClick = { selectSection(entry) })
                    }
                }
                if (!compact && calendarMode && calendarViewModel != null) {
                    Spacer(Modifier.weight(1f))
                    CalendarHeaderControls(calendarViewModel)
                }
                if (!compact && !calendarMode) {
                    Spacer(Modifier.weight(1f))
                    val serverTotal = servers.totalCount.takeIf { serverMode && mediaFilter == null }
                    val shownCount = if (collections) scopeSources.size else serverTotal ?: items.size
                    Text(if(collections) "$shownCount ${tr(if (shownCount == 1) "list" else "lists")}"
                        else "$shownCount${if(serverTotal == null && hasMore) "+" else ""} ${tr(if (shownCount == 1 && !hasMore) "title" else "titles")}",
                        color = Color.LightGray, fontSize = 13.sp)
                    // An active search is visible and clearable, not only implied by a lower count.
                    if (query.isNotEmpty()) OledControl("\"$query\"", selected = true, trailingIcon = Icons.Default.Close,
                        trailingIconDescription = tr("Clear search"), modifier = Modifier.widthIn(max = 220.dp), onClick = { query = "" })
                    OledControl("⌕", onClick = { sourcesOpen = false; filters = false; search = true })
                    if(collections) OledControl("+ " + tr("New list"), onClick = { onNavigateToSettings("catalogs") })
                    OledControl(tr("Filters"), modifier = Modifier.focusRequester(filterButton), onClick = { sourcesOpen = false; filters = true })
                }
            }
            if (calendarMode) {
                if (compact && calendarViewModel != null) {
                    CalendarHeaderControls(calendarViewModel, Modifier.fillMaxWidth().padding(bottom = 4.dp), spread = true)
                }
                if (calendarStateOverride != null) LibraryCalendarPane(
                    state = calendarStateOverride, onSelectDate = onCalendarSelectDate,
                    onChangeMonth = onCalendarChangeMonth, onSelectSource = onCalendarSelectSource,
                    onRefresh = onCalendarRefresh, onOpenDetails = onNavigateToDetails, onOpenRelease = onCalendarOpenRelease,
                    modifier = Modifier.weight(1f).then(sectionMotion), onExitUp = { calendarTab.requestFocus() })
                else LibraryCalendarRoute(onOpenDetails = onNavigateToDetails, onOpenRelease = onCalendarOpenRelease,
                    onOpenLiveTv = onNavigateToTv, onPlayRelease = onCalendarPlayRelease,
                    onPreview = { calendarPreview = it },
                    modifier = Modifier.weight(1f).then(sectionMotion), onExitUp = { calendarTab.requestFocus() },
                    viewModel = calendarViewModel ?: hiltViewModel())
            } else {
            if (compact) {
                if (search) {
                    val searchFocus = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    val focusManager = LocalFocusManager.current
                    fun finishSearch() {
                        keyboard?.hide()
                        focusManager.clearFocus()
                        search = false
                    }
                    LaunchedEffect(searchFocus) {
                        searchFocus.requestFocus()
                        // Let Android attach the new field's input connection before showing the IME.
                        withFrameNanos { }
                        keyboard?.show()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(BackgroundElevated)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = tr("Search library"),
                            tint = resolveAccentColor(Color.White),
                            modifier = Modifier.size(18.dp)
                        )
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f).focusRequester(searchFocus).testTag("library-search-field"),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = SolidColor(resolveAccentColor(Color.White)),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { finishSearch() }),
                            decorationBox = { innerTextField ->
                                if (query.isEmpty()) {
                                    Text(tr("Search library…"), color = Color.Gray, fontSize = 14.sp)
                                }
                                innerTextField()
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" },
                                modifier = Modifier.size(48.dp).testTag("library-search-clear")) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = tr("Clear search"),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        TextButton(
                            onClick = { finishSearch() },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("library-search-done")
                        ) {
                            Text(
                                tr("Done"),
                                color = resolveAccentColor(Color.White),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else if (!(collections && scopeSources.isEmpty() && query.isEmpty()) && !(serverMode && scopeSources.isEmpty())) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!collections && scopeSources.size > 1) LibrarySourceChips(
                            scopeSources, selectedId, ::selectSource,
                            modifier = Modifier.weight(1f).testTag("library-source-picker")
                        ) else if (!collections) Text(
                            "${items.size}${if (hasMore) "+" else ""} ${tr(if (items.size == 1 && !hasMore) "title" else "titles")}",
                            color = Color.LightGray, fontSize = 13.sp,
                            modifier = Modifier.weight(1f).padding(start = 4.dp).testTag("library-source-picker")
                        ) else OledControl(
                            "+ " + tr("New list"),
                            modifier = Modifier.weight(1f),
                            compact = true,
                            onClick = { onNavigateToSettings("catalogs") }
                        )
                        if (query.isNotEmpty()) {
                            OledControl(
                                label = "\"$query\"",
                                modifier = Modifier.widthIn(max = queryChipMaxWidth),
                                compact = true,
                                selected = true,
                                trailingIcon = Icons.Default.Close,
                                trailingIconDescription = tr("Clear search"),
                                onClick = { query = "" }
                            )
                        } else {
                            OledControl(
                                "⌕",
                                compact = true,
                                onClick = { sourcesOpen = false; filters = false; search = true }
                            )
                        }
                        val hasActiveFilters = mediaFilter != null || sort != HomeServerLibrarySort.RECENTLY_ADDED
                        OledControl(
                            label = tr("Filters"),
                            compact = true,
                            selected = hasActiveFilters,
                            hasActiveBadge = hasActiveFilters,
                            modifier = Modifier.focusRequester(filterButton),
                            onClick = { sourcesOpen = false; filters = true }
                        )
                    }
                }
            }
            if (openedList != null) Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OledControl("‹ ${tr("My lists")}", onClick = { openedList = null })
                Text(tr(state.selectedSource.title), color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp))
            }
            if (!compact && !collections && openedList == null && (scopeSources.size > 1 || (serverMode && scopeSources.isNotEmpty()))) {
                LibrarySourceChips(scopeSources, selectedId, ::selectSource,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    onConnect = if (serverMode) ({ onNavigateToSettings("home_server") }) else null)
            }
            if (serverMode && iptv.active && !(compact && search) && iptv.categories.isNotEmpty()) {
                IptvCategoryChips(iptv.categories, iptv.selectedCategoryId, viewModel::selectIptvCategory,
                    modifier = Modifier.fillMaxWidth().padding(bottom = if (compact) 10.dp else 4.dp))
            }
            Row(Modifier.weight(1f).then(sectionMotion), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val columns = libraryColumns(maxWidth.value.toInt(), poster, collections)
                    val width = (maxWidth - 12.dp * (columns - 1)) / columns
                    if (serverMode) LibraryArtworkPrefetch(grid, items, width - 12.dp, columns, poster)
                    val spotlightItem = previewItem
                    val compactSpotlight = compact || (if (touch) maxHeight else tvPageHeight) < 440.dp
                    // Landscape phones are too short for the spotlight; the grid gets the room.
                    val showSpotlight = !collections && items.isNotEmpty() && !landscapeTouch
                    val backdropHeight = collectionSpotlightHeight(touch, compactSpotlight) + 150.dp
                    val backdropHeightPx = with(LocalDensity.current) { backdropHeight.toPx() }
                    // On phones the spotlight scrolls with the grid, so its artwork fades out with it
                    // instead of staying pinned behind the cards.
                    val backdropAlpha by remember(grid, touch, backdropHeightPx) { derivedStateOf {
                        if (!touch) 1f
                        else if (grid.firstVisibleItemIndex > 0) 0f
                        else (1f - grid.firstVisibleItemScrollOffset / (backdropHeightPx * 0.75f)).coerceIn(0f, 1f)
                    } }
                    if (showSpotlight && touch) Box(Modifier.graphicsLayer {
                        alpha = backdropAlpha
                        translationY = if (touch) -grid.firstVisibleItemScrollOffset * 0.35f * (if (grid.firstVisibleItemIndex == 0) 1f else 0f) else 0f
                    }) {
                        CollectionBackdrop(previewCatalog, spotlightItem, touch, backdropHeight, background = Color.Black)
                    }
                    Column(Modifier.fillMaxSize()) {
                    if (showSpotlight && !touch) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .then(if (touch && spotlightItem != null) Modifier.clickable {
                                    onNavigateToDetails(spotlightItem.mediaType, spotlightItem.id)
                                } else Modifier)
                        ) {
                            CollectionSpotlight(previewCatalog, spotlightItem, touch, compactSpotlight, {},
                                providerLogoUrl = activePreview?.providerLogoUrl ?: spotlightItem?.primaryNetworkLogo,
                                clearLogoUrl = previewItem?.let { logos[watchlistLogoKey(it)] },
                                horizontalInset = 6.dp, showBackButton = false, topInset = 16.dp)
                        }
                    }
                    // Row anchoring keeps the previous row entirely outside this viewport.
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    val rowHeight by remember(grid) { derivedStateOf {
                        grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.size.height } ?: 0
                    } }
                    val minimumBottomPadding = 16.dp + LocalBottomBarInset.current
                    val bottomPadding = if (touch || collections) minimumBottomPadding else with(LocalDensity.current) {
                        libraryGridBottomPadding(maxHeight.roundToPx(), rowHeight,
                            8.dp.roundToPx(), minimumBottomPadding.roundToPx()).toDp()
                    }
                    // Touch keeps native scrolling; TV moves once per row, never per column.
                    CompositionLocalProvider(LocalBringIntoViewSpec provides
                        if (touch || collections) LocalBringIntoViewSpec.current else LibraryTvBringIntoViewSpec) {
                    if (collections) {
                        val lists = scopeSources.filter { it.title.contains(query, true) }
                        if (lists.isEmpty() && touch) {
                            Box(Modifier.fillMaxSize().padding(bottom = LocalBottomBarInset.current), contentAlignment = Alignment.Center) {
                                com.arflix.tv.ui.components.MobileEmptyState(
                                    icon = if (query.isNotEmpty()) Icons.Outlined.Search else Icons.Default.BookmarkBorder,
                                    title = if (query.isNotEmpty()) tr("No matching lists") else tr("No lists yet"),
                                    message = if (query.isNotEmpty()) tr("No lists found matching \"%s\"").format(query)
                                        else tr("Your custom catalogs and personal lists appear here."),
                                    actionLabel = if (query.isNotEmpty()) tr("Clear search") else tr("New list"),
                                    onAction = if (query.isNotEmpty()) ({ query = "" }) else ({ onNavigateToSettings("catalogs") }),
                                )
                            }
                        } else if (lists.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp, vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.08f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (query.isNotEmpty()) Icons.Outlined.Search else Icons.Default.BookmarkBorder,
                                            contentDescription = null,
                                            tint = resolveAccentColor(Color.White),
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (query.isNotEmpty()) tr("No matching lists") else tr("No lists yet"),
                                            color = Color.White,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (query.isNotEmpty()) tr("No lists found matching \"%s\"").format(query)
                                                else tr("Your custom catalogs and personal lists appear here."),
                                            color = Color.Gray,
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.widthIn(max = 280.dp)
                                        )
                                    }
                                    if (query.isNotEmpty()) {
                                        OledControl(
                                            label = tr("Clear search"),
                                            compact = touch,
                                            onClick = { query = "" }
                                        )
                                    } else {
                                        OledControl(
                                            label = "+ " + tr("New list"),
                                            compact = touch,
                                            selected = true,
                                            onClick = { onNavigateToSettings("catalogs") }
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyVerticalGrid(GridCells.Fixed(columns), state = grid, modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
                                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp + LocalBottomBarInset.current)) {
                                items(lists, key = { it.id }, contentType = { "WatchlistScreen.lists" }) { source ->
                                    var cover by remember(source) { mutableStateOf<String?>((source as? WatchlistSourceItem.Catalog)?.config?.collectionCoverImageUrl) }
                                    LaunchedEffect(source) { cover = viewModel.collectionCover(source) }
                                    OledCollection(source, cover, width) { openedList = source.id; viewModel.selectSource(source.id) }
                                }
                            }
                        }
                    } else if (loading && items.isEmpty()) {
                        if (touch) LibraryLoadingSkeleton(columns, width, poster)
                        else CircularProgressIndicator(Modifier.align(Alignment.Center), color = resolveAccentColor(Color.White))
                    } else if (items.isEmpty() && touch) {
                        val disconnected = serverMode && scopeSources.isEmpty() && error == null
                        Box(Modifier.fillMaxSize().padding(bottom = LocalBottomBarInset.current), contentAlignment = Alignment.Center) {
                            com.arflix.tv.ui.components.MobileEmptyState(
                                icon = when {
                                    disconnected -> Icons.Outlined.Dns
                                    error != null -> Icons.Outlined.CloudOff
                                    query.isNotEmpty() || mediaFilter != null -> Icons.Outlined.Search
                                    else -> Icons.Default.BookmarkBorder
                                },
                                title = when {
                                    disconnected -> stringResource(R.string.mobile_server_disconnected)
                                    error != null -> tr("Library unavailable")
                                    serverMode || query.isNotEmpty() || mediaFilter != null -> tr("No titles found")
                                    else -> stringResource(R.string.mobile_library_empty_title)
                                },
                                message = when {
                                    disconnected -> stringResource(R.string.mobile_server_disconnected_hint)
                                    error != null -> error
                                    serverMode || query.isNotEmpty() || mediaFilter != null -> null
                                    else -> stringResource(R.string.mobile_library_empty_hint)
                                },
                                actionLabel = when {
                                    disconnected -> stringResource(R.string.mobile_connect_server)
                                    error != null -> tr("Retry")
                                    query.isNotEmpty() || mediaFilter != null -> tr("Reset")
                                    !serverMode -> stringResource(R.string.mobile_library_empty_action)
                                    else -> null
                                },
                                onAction = when {
                                    disconnected -> ({ onNavigateToSettings("home_server") })
                                    error != null -> ({ if (serverMode) viewModel.refreshLibrary() else viewModel.refresh() })
                                    query.isNotEmpty() || mediaFilter != null -> ({ query = ""; mediaFilter = null })
                                    !serverMode -> onNavigateToSearch
                                    else -> null
                                },
                            )
                        }
                    } else if (items.isEmpty()) {
                        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            val disconnected = serverMode && scopeSources.isEmpty() && error == null
                            OledMessage(if (disconnected) stringResource(R.string.mobile_server_disconnected) else if(error != null) tr("Library unavailable") else tr("No titles found"),
                                if (disconnected) stringResource(R.string.mobile_server_disconnected_hint) else error ?: tr("Choose a source or add titles to your watchlist."))
                            if (disconnected) OledControl(stringResource(R.string.mobile_connect_server), onClick = { onNavigateToSettings("home_server") })
                            if(error != null) OledControl(tr("Retry"), onClick = { if(serverMode) viewModel.refreshLibrary() else viewModel.refresh() })
                        }
                    } else LazyVerticalGrid(GridCells.Fixed(columns), state = grid,
                        modifier = Modifier.fillMaxSize().arvioDpadFocusGroup(enableFocusRestorer = false)
                            .clipToBounds()
                            .then(if (touch) Modifier.mobileTopFadeEdge(grid) else Modifier)
                            .then(if (touch) Modifier else Modifier.onFocusChanged { focus ->
                                if (!focus.hasFocus) scrollScope.launch { snapLibraryGridToRow(grid, columns) }
                            })
                            .testTag("library-grid"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding)) {
                        if (touch && showSpotlight) item("mobile-spotlight", span = { GridItemSpan(maxLineSpan) }, contentType = "WatchlistScreen.mobile_spotlight") {
                            CollectionSpotlight(previewCatalog, spotlightItem, true, compactSpotlight, {},
                                providerLogoUrl = activePreview?.providerLogoUrl ?: spotlightItem?.primaryNetworkLogo,
                                clearLogoUrl = previewItem?.let { logos[watchlistLogoKey(it)] },
                                horizontalInset = 6.dp, showBackButton = false, topInset = 8.dp)
                        }
                        itemsIndexed(items, key = { index, item -> watchlistItemKey(item, index) }, contentType = { _, _ -> "WatchlistScreen.items" }) { index, item ->
                            LaunchedEffect(watchlistLogoKey(item), poster) { if(!poster) viewModel.ensureLogo(item) }
                            Box(Modifier.then(if (!touch && index == lastFocusedIndex) Modifier.focusRequester(lastCardFocus) else Modifier)
                                .padding(6.dp).testTag("library-card-frame-$index")) {
                            MediaCard(item, width = width - 12.dp, isLandscape = !poster, logoImageUrl = logos[watchlistLogoKey(item)],
                                focusedScale = 1.025f, titleMaxLines = 1, showTitle = true,
                                modifier = Modifier.testTag("library-card-$index"),
                                onFocused = { if (!search && !filters && !sourcesOpen) { focusedPreviewKey = libraryPreviewKey(item); lastFocusedIndex = index; viewModel.saveFocusState(0, index); revealCard(index, columns) } },
                                onClick = { returningFromDetails = !touch; onNavigateToDetails(item.mediaType, item.id) },
                                onLongClick = if(state.selectedSourceId == WatchlistSourceItem.MyWatchlist.id && !serverMode) ({
                                    if (touch) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.removeFromWatchlist(item)
                                }) else null)
                            }
                        }
                        if (if(serverMode) servers.isLoadingMore else state.isLoadingMore) item("loading-more", span = { GridItemSpan(maxLineSpan) }, contentType = "WatchlistScreen.loading_more") {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), color = resolveAccentColor(Color.White))
                            }
                        }
                        if(error != null) item("retry-page", span = { GridItemSpan(maxLineSpan) }, contentType = "WatchlistScreen.retry_page") {
                            OledControl(tr("Could not update this source. Retry"), onClick = { if(serverMode) viewModel.refreshLibrary() else viewModel.refresh() })
                        }
                    }
                    }
                    }
                    }
                }
            }
            }
        }
        state.toastMessage?.let { message ->
            Toast(message = message, isVisible = true, onDismiss = viewModel::dismissToast)
        }
        TextInputModal(search && !compact, tr("Search library"), initialValue = query,
            onConfirm = { query = it.trim(); search = false }, onCancel = { search = false })
    }
    if(sourcesOpen) OledDrawer(tr("Sources"), { sourcesOpen = false }) {
        OledSources(scopeSources, selectedId, Modifier.fillMaxWidth(), ::selectSource, onNavigateToSettings, inDrawer = true)
    }
    if(filters) OledDrawer(tr("Filters"), { filters = false; if(!touch) filterButton.requestFocus() }) {
        Text(tr("Sort"), color = Color.LightGray, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        listOf("Recently added" to HomeServerLibrarySort.RECENTLY_ADDED, "Title A-Z" to HomeServerLibrarySort.TITLE,
            "Highest rated" to HomeServerLibrarySort.RATING, "Newest release" to HomeServerLibrarySort.RELEASE_DATE_NEWEST,
            "Oldest release" to HomeServerLibrarySort.RELEASE_DATE_OLDEST).forEach { (label, value) ->
            OledControl(
                tr(label),
                selected = sort == value,
                trailingIcon = if (sort == value) Icons.Outlined.Check else null,
                compact = touch,
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                onClick = {
                    sort = value
                    if (touch) filters = false
                }
            )
        }
        if(!collections) {
            Text(tr("Type"), color = Color.LightGray, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All" to null, "Movies" to MediaType.MOVIE, "Series" to MediaType.TV).forEach { (label, value) ->
                    OledControl(
                        tr(label),
                        selected = mediaFilter == value,
                        compact = true,
                        icon = when(value) {
                            MediaType.MOVIE -> Icons.Outlined.Movie
                            MediaType.TV -> Icons.Outlined.Tv
                            else -> null
                        },
                        modifier = Modifier.weight(1f),
                        onClick = { mediaFilter = value }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            if (touch) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mediaFilter != null || sort != HomeServerLibrarySort.RECENTLY_ADDED) {
                    com.arflix.tv.ui.components.MobilePillButton(tr("Reset"), filled = false, modifier = Modifier.weight(1f), onClick = {
                        sort = HomeServerLibrarySort.RECENTLY_ADDED
                        mediaFilter = null
                    })
                }
                com.arflix.tv.ui.components.MobilePillButton(tr("Refresh"), filled = false, modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Default.Refresh,
                    onClick = { if(serverMode) viewModel.refreshLibrary() else viewModel.refresh() })
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mediaFilter != null || sort != HomeServerLibrarySort.RECENTLY_ADDED) {
                    OledControl(
                        tr("Reset"),
                        compact = touch,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            sort = HomeServerLibrarySort.RECENTLY_ADDED
                            mediaFilter = null
                        }
                    )
                }
                OledControl(
                    tr("Refresh"),
                    compact = touch,
                    modifier = if (mediaFilter != null || sort != HomeServerLibrarySort.RECENTLY_ADDED) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    onClick = { if(serverMode) viewModel.refreshLibrary() else viewModel.refresh() }
                )
            }
        }
    }
}

/** TV section tab: plain text on the page, an accent bar marks the open section, the accent fill marks focus. */
@Composable
private fun LibraryTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = resolveAccentColor(Color.White)
    val ink = when {
        focused -> if (accent.luminance() > .4f) Color.Black else Color.White
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.6f)
    }
    Column(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = ink, fontSize = 17.sp, maxLines = 1,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium)
        Box(Modifier.padding(top = 5.dp).width(20.dp).height(3.dp).clip(CircleShape)
            .background(if (selected && !focused) accent else Color.Transparent))
    }
}

/** Sources of the open section as one scrolling chip row, in place of a side column or a dropdown. */
@Composable
private fun LibrarySourceChips(
    sources: List<WatchlistSourceItem>,
    selectedId: String,
    select: (WatchlistSourceItem) -> Unit,
    modifier: Modifier = Modifier,
    onConnect: (() -> Unit)? = null
) {
    LazyRow(modifier.testTag("library-sources"), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        items(sources, key = { it.id }, contentType = { "LibrarySourceChip" }) { source ->
            val provider = (source as? WatchlistSourceItem.TrackerList)?.subtitle
            val iptvType = (source as? WatchlistSourceItem.IptvVod)?.library?.mediaType?.let {
                stringResource(if (it == MediaType.MOVIE) R.string.movies else R.string.series)
            }
            OledControl(
                label = when {
                    iptvType != null -> "${source.title} · $iptvType"
                    provider.isNullOrBlank() -> tr(source.title)
                    else -> "$provider · ${tr(source.title)}"
                },
                selected = source.id == selectedId,
                compact = true,
                icon = (source as? WatchlistSourceItem.HomeServer)?.let {
                    if (it.candidate.collectionType.contains("movie", true)) Icons.Outlined.Movie else Icons.Outlined.Tv
                } ?: (source as? WatchlistSourceItem.IptvVod)?.let {
                    if (it.library.mediaType == MediaType.MOVIE) Icons.Outlined.Movie else Icons.Outlined.Tv
                },
                modifier = Modifier.testTag("library-source-${source.id}"),
                onClick = { select(source) }
            )
        }
        if (onConnect != null) item("connect", contentType = "LibrarySourceConnect") {
            OledControl("+ ${tr("Connect server")}", compact = true, onClick = onConnect)
        }
    }
}

/** An open IPTV library's own categories, "All" first (#1176). */
@Composable
private fun IptvCategoryChips(
    categories: List<com.arflix.tv.data.repository.IptvRepository.VodLibraryCategory>,
    selectedId: String?,
    select: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(modifier.testTag("library-iptv-categories"), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        item("all", contentType = "LibraryIptvCategory") {
            OledControl(stringResource(R.string.search_filter_all), selected = selectedId == null, compact = true,
                onClick = { select(null) })
        }
        items(categories, key = { "cat_${it.id}" }, contentType = { "LibraryIptvCategory" }) { category ->
            OledControl(category.name, selected = category.id == selectedId, compact = true,
                modifier = Modifier.widthIn(max = 260.dp), onClick = { select(category.id) })
        }
    }
}

/** The grid reads one library state; an open IPTV library stands in for the home-server one. */
internal fun HomeLibraryUiState.withIptvLibrary(iptv: IptvLibraryUiState): HomeLibraryUiState =
    if (!iptv.active) this else copy(
        items = iptv.items,
        isLoading = iptv.isLoading,
        isLoadingMore = iptv.isLoadingMore,
        hasMore = iptv.hasMore,
        totalCount = iptv.totalCount,
        error = iptv.error
    )

/** Leaves the TV grid on a whole row, so no half-cut row hides under the spotlight. */
internal suspend fun snapLibraryGridToRow(grid: LazyGridState, columns: Int) {
    val offset = grid.firstVisibleItemScrollOffset
    if (offset == 0 || columns <= 0) return
    val first = grid.layoutInfo.visibleItemsInfo.firstOrNull() ?: return
    val rowStart = grid.firstVisibleItemIndex / columns * columns
    val target = libraryGridSnapTarget(rowStart, columns, offset, first.size.height, grid.layoutInfo.totalItemsCount)
    grid.scrollToItem(target)
}

internal fun libraryGridSnapTarget(rowStart: Int, columns: Int, offset: Int, rowHeight: Int, total: Int): Int {
    val next = if (offset * 2 > rowHeight) rowStart + columns else rowStart
    return next.coerceIn(0, (total - 1).coerceAtLeast(0))
}

@Composable
internal fun OledControl(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    compact: Boolean = false,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    trailingIconDescription: String? = null,
    hasActiveBadge: Boolean = false,
    maxLines: Int = 1,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val touch = LocalDeviceType.current.isTouchDevice()
    val accent = resolveAccentColor(Color.White)
    // Phone/tablet (compact): selected tab is a white pill with black text.
    // TV keeps the elevated dark treatment; focus uses the accent color.
    val isPhoneSelected = selected && compact
    val foreground = if(focused) { if(accent.luminance() > .4f) Color.Black else Color.White } else if(isPhoneSelected) Color.Black else Color.White
    val haptic = LocalHapticFeedback.current
    val background by animateColorAsState(if(focused) accent else if(isPhoneSelected) Color.White else if(selected) BackgroundElevated else Color.Transparent, tween(if (touch) 220 else 120), label = "library-control")
    val pressSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier
            .then(if (touch) Modifier.mobilePressScale(pressSource, 0.95f).sizeIn(minWidth = 48.dp, minHeight = 48.dp) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(if(compact) CircleShape else RoundedCornerShape(8.dp))
            .background(background)
            .clickable(interactionSource = pressSource, indication = androidx.compose.foundation.LocalIndication.current) {
                if (compact && !selected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .padding(horizontal = if(compact) 10.dp else 12.dp, vertical = if(compact) 8.dp else 11.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if(label == "⌕") {
            Icon(Icons.Outlined.Search, contentDescription = tr("Search library"), tint = foreground, modifier = Modifier.size(20.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if(icon != null) {
                    Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
                }
                Text(
                    label,
                    modifier = if (touch && (trailingIcon != null || hasActiveBadge)) Modifier.weight(1f, fill = false) else Modifier,
                    color = foreground,
                    fontSize = if(compact) 13.sp else 14.sp,
                    // Phones keep one weight so chips don't shift width when the selection moves.
                    fontWeight = if (touch && compact) FontWeight.Medium else if(selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasActiveBadge) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(if (isPhoneSelected) Color.Black else accent, CircleShape)
                    )
                }
                if (trailingIcon != null) {
                    Icon(trailingIcon, contentDescription = trailingIconDescription, tint = foreground, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun OledSources(
    sources: List<WatchlistSourceItem>,
    selectedId: String,
    modifier: Modifier,
    select: (WatchlistSourceItem) -> Unit,
    settings: (String) -> Unit,
    inDrawer: Boolean = false
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val groups = sources.groupBy { when(it) {
        is WatchlistSourceItem.MyWatchlist -> tr("Saved")
        is WatchlistSourceItem.HomeServer -> it.candidate.serverName
        else -> it.subtitle ?: tr("Lists")
    } }
    val header: @Composable (String, WatchlistSourceItem?) -> Unit = { group, first ->
        Column(Modifier.padding(top = if (touch) 10.dp else 24.dp, bottom = 6.dp, start = 8.dp)) {
            val provider = (first as? WatchlistSourceItem.TrackerList)?.provider
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when (provider) {
                    TrackerLibraryProvider.TRAKT -> Icon(painterResource(R.drawable.ic_trakt), contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    TrackerLibraryProvider.SIMKL -> Icon(painterResource(R.drawable.ic_simkl), contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    TrackerLibraryProvider.MDBLIST -> Icon(painterResource(R.drawable.ic_mdblist), contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    else -> Unit
                }
                Text(
                    group.uppercase(),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = if (provider != null) 9.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )
            }
            (first as? WatchlistSourceItem.HomeServer)?.let { Text(it.candidate.serverKind.name.lowercase().replaceFirstChar(Char::titlecase), color = Color.Gray, fontSize = 11.sp) }
        }
    }
    val row: @Composable (WatchlistSourceItem) -> Unit = { source ->
        OledControl(
            label = tr(source.title),
            selected = source.id == selectedId,
            compact = touch,
            trailingIcon = if (source.id == selectedId) Icons.Outlined.Check else null,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("library-source-${source.id}"),
            icon = (source as? WatchlistSourceItem.HomeServer)?.let { if(it.candidate.collectionType.contains("movie", true)) Icons.Outlined.Movie else Icons.Outlined.Tv },
            onClick = { select(source) }
        )
    }
    val showConnect = sources.isEmpty() || sources.any { it is WatchlistSourceItem.HomeServer }
    val connect: @Composable () -> Unit = {
        OledControl(
            label = "+ ${tr("Connect server")}",
            compact = touch,
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
            maxLines = 2,
            onClick = { settings("home_server") }
        )
    }
    if (inDrawer) {
        // The drawer scrolls the header and the sources together.
        Column(modifier.testTag("library-sources"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            groups.forEach { (group, entries) ->
                header(group, entries.firstOrNull())
                entries.forEach { source -> key(source.id) { row(source) } }
            }
            if (showConnect) connect()
        }
    } else {
        LazyColumn(modifier.testTag("library-sources"), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { (group, entries) ->
                item("group:$group", contentType = "WatchlistScreen.group_") { header(group, entries.firstOrNull()) }
                items(entries, key = { it.id }, contentType = { "WatchlistScreen.entries" }) { row(it) }
            }
            if (showConnect) item("connect", contentType = "WatchlistScreen.connect") { connect() }
        }
    }
}

@Composable
private fun OledCollection(source: WatchlistSourceItem, cover: String?, width: Dp, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = resolveAccentColor(Color.White)
    val touch = LocalDeviceType.current.isTouchDevice()
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(Modifier.width(width).onFocusChanged { focused = it.isFocused }
        .then(if (touch) Modifier.mobilePressScale(press) else Modifier)
        .clip(RoundedCornerShape(CardCornerRadius))
        .clickable(interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)) {
        // TV keeps the stacked-card hint; on phones it read as a stray grey bar above the artwork.
        Box(Modifier.fillMaxWidth().padding(top = if (touch) 0.dp else 5.dp)) {
            if (!touch) Box(Modifier.padding(horizontal = 10.dp).offset(y = (-5).dp).fillMaxWidth().height(8.dp).background(BackgroundElevated, RoundedCornerShape(8.dp)))
            AsyncImage(cover, source.title, modifier = Modifier.fillMaxWidth().aspectRatio(2.2f).clip(RoundedCornerShape(CardCornerRadius)).background(BackgroundCard), contentScale = ContentScale.Crop)
        }
        Column(Modifier.fillMaxWidth().background(if(focused) accent else Color.Black).padding(horizontal = if (touch) 2.dp else 10.dp, vertical = 10.dp)) {
            val ink = if(focused && accent.luminance() > .4f) Color.Black else Color.White
            Text(tr(source.title), color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = if (touch) 2 else 1,
                lineHeight = 21.sp, overflow = TextOverflow.Ellipsis)
            Text(source.subtitle ?: tr("Personal list"), color = ink.copy(alpha = .7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun OledMessage(title: String, detail: String) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, fontSize = 19.sp)
        Text(detail, color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun OledDrawer(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val initial = remember { FocusRequester() }
    val touch = LocalDeviceType.current.isTouchDevice()
    // Phones: the sheet springs up from the bottom while the scrim fades in.
    val enter = remember { Animatable(if (touch) 0f else 1f) }
    LaunchedEffect(touch) {
        if (touch) enter.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 380f))
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .testTag("library-drawer-root")
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.65f))
                    .pointerInput(close) {
                        detectTapGestures { close() }
                    }
            )
            Column(
                Modifier
                    .then(
                        if (touch) {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .heightIn(max = 560.dp)
                                .graphicsLayer { translationY = (1f - enter.value) * size.height }
                                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                .background(BackgroundDark)
                                .pointerInput(Unit) {
                                    detectTapGestures { }
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .navigationBarsPadding()
                        } else {
                            Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .widthIn(max = 340.dp)
                                .fillMaxWidth()
                                .background(BackgroundDark)
                                .pointerInput(Unit) {
                                    detectTapGestures { }
                                }
                                .padding(24.dp)
                        }
                    )
                    .verticalScroll(rememberScrollState())
            ) {
                if (touch) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.35f), CircleShape)
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title,
                        color = Color.White,
                        fontSize = if (touch) 20.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = if (touch) 4.dp else 12.dp)
                    )
                    if (touch) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .testTag("library-drawer-close")
                                .clickable(onClick = close),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = tr("Close"),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        OledControl(
                            tr("Close"),
                            icon = Icons.Default.Close,
                            modifier = Modifier.testTag("library-drawer-close").focusRequester(initial),
                            onClick = close
                        )
                    }
                }
                content()
            }
        }
        LaunchedEffect(Unit) { if (!touch) initial.requestFocus() }
    }
}

/** Fades the first few dp of a scrolled grid into the black page so cards don't cut off hard. */
private fun Modifier.mobileTopFadeEdge(grid: LazyGridState, fade: Dp = 18.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val scrolled = grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0
            if (scrolled) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black,
                        startY = 0f,
                        endY = fade.toPx(),
                    ),
                    size = androidx.compose.ui.geometry.Size(size.width, fade.toPx()),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/** Shimmering card placeholders while a phone Library source loads, instead of a lone spinner. */
@Composable
private fun LibraryLoadingSkeleton(columns: Int, width: Dp, poster: Boolean) {
    Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(if (poster) 3 else 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(columns) {
                    Column(Modifier.padding(6.dp).width(width - 12.dp)) {
                        SkeletonBox(Modifier.fillMaxWidth().aspectRatio(if (poster) 2f / 3f else 16f / 9f), RoundedCornerShape(CardCornerRadius))
                        Spacer(Modifier.height(8.dp))
                        SkeletonBox(Modifier.fillMaxWidth(0.7f).height(12.dp), RoundedCornerShape(6.dp))
                    }
                }
            }
        }
    }
}
