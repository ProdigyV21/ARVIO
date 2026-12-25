package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.model.*
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.appLocale
import com.arflix.tv.util.tr
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.BorderLight
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val CalendarSecondary = TextSecondary

@Composable
internal fun LibraryCalendarRoute(
    onOpenDetails: (MediaType, Int) -> Unit,
    modifier: Modifier = Modifier,
    onExitUp: () -> Unit = {},
    viewModel: ReleaseCalendarViewModel = hiltViewModel(),
    onOpenRelease: ((CalendarRelease) -> Unit)? = null,
    onOpenLiveTv: (() -> Unit)? = null,
    tvViewModel: CalendarTvViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tvAirings by tvViewModel.airings.collectAsStateWithLifecycle()
    val remindedIds by tvViewModel.remindedIds.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel) { viewModel.onVisible() }
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onVisible()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LibraryCalendarPane(state, viewModel::selectDate, viewModel::changeMonth,
        viewModel::selectSource, viewModel::refresh, onOpenDetails, modifier, onExitUp, onOpenRelease,
        tv = if (onOpenLiveTv == null) null else CalendarTvActions(
            airings = tvAirings,
            remindedIds = remindedIds,
            lookup = tvViewModel::lookup,
            toggleReminder = tvViewModel::toggleReminder,
            watch = { release, airing -> tvViewModel.watch(release, airing); onOpenLiveTv() },
        ))
}

/** Live TV guide showings for the calendar (issue #1207). Null hides the feature. */
class CalendarTvActions(
    val airings: Map<String, List<CalendarTvAiring>>,
    val remindedIds: Set<String>,
    val lookup: (List<CalendarRelease>) -> Unit,
    val toggleReminder: (CalendarRelease, CalendarTvAiring) -> Unit,
    val watch: (CalendarRelease, CalendarTvAiring) -> Unit,
)

/** A single, borderless month surface. Data and focus can be exercised without a network account. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryCalendarPane(
    state: ReleaseCalendarUiState,
    onSelectDate: (LocalDate) -> Unit,
    onChangeMonth: (Long) -> Unit,
    onSelectSource: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenDetails: (MediaType, Int) -> Unit,
    modifier: Modifier = Modifier,
    onExitUp: () -> Unit = {},
    onOpenRelease: ((CalendarRelease) -> Unit)? = null,
    tv: CalendarTvActions? = null,
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val language = LocalAppLanguage.current
    val locale = remember(language) { appLocale(language) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dates = remember(state.month) { calendarMonthDays(state.month) }
    val requesters = remember(dates) { dates.associateWith { FocusRequester() } }
    val firstRelease = remember { FocusRequester() }
    val releaseRail = rememberLazyListState()
    val focusScope = rememberCoroutineScope()
    val monthButton = remember { FocusRequester() }
    val emptyAction = remember { FocusRequester() }
    val retryAction = remember { FocusRequester() }
    var showSources by remember { mutableStateOf(false) }
    val releasesByDate = remember(state.entries, state.selectedSourceId) { state.releasesByDate }
    val selectedReleases = releasesByDate[state.selectedDate].orEmpty()
    val nextReleaseDate = releasesByDate.keys.filter { it > state.selectedDate && YearMonth.from(it) == state.month }.minOrNull()
    val today = LocalDate.now(state.timezone)
    val hasProblem = state.selectedIncomplete
    val selectedDate = rememberUpdatedState(state.selectedDate)
    val selectDate = rememberUpdatedState(onSelectDate)
    val currentMonth = rememberUpdatedState(state.month)
    // One state for the whole grid: a focus state in every day cell, written while the focus moves
    // from day to day, made the cursor leave the calendar.
    val gridFocused = remember { mutableStateOf(false) }

    LaunchedEffect(state.selectedDate, state.selectedSourceId) { releaseRail.scrollToItem(0) }
    val selectedIds = selectedReleases.map { it.id }
    LaunchedEffect(selectedIds, tv != null) { if (tv != null && selectedReleases.isNotEmpty()) tv.lookup(selectedReleases) }
    var tvRelease by remember { mutableStateOf<CalendarRelease?>(null) }
    // Results are kept for some minutes; leave out showings that ended since.
    fun airingsOf(release: CalendarRelease): List<CalendarTvAiring> {
        val now = System.currentTimeMillis()
        return tv?.airings?.get(release.id).orEmpty().filter { it.program.endUtcMillis > now }
    }
    val railHasTv = selectedReleases.any { airingsOf(it).isNotEmpty() }
    val openSelectedDay = rememberUpdatedState<() -> Unit> {
        if (selectedReleases.isEmpty()) {
            if (nextReleaseDate != null) emptyAction.requestFocus()
            else if (hasProblem) retryAction.requestFocus()
        } else focusScope.launch {
            // The first card may have been recycled after scrolling to later releases.
            releaseRail.scrollToItem(0)
            withFrameNanos { }
            runCatching { firstRelease.requestFocus() }
        }
    }

    LaunchedEffect(Unit) { if (!touch) requesters[state.selectedDate]?.requestFocus() }
    val selectAndFocus = remember(touch, requesters) { { date: LocalDate ->
        // Keep remote movement on this month's stable nodes. A spillover cell
        // must not replace the grid while a repeated key is still being handled.
        if (YearMonth.from(date) == currentMonth.value) {
            if (!touch) requesters[date]?.requestFocus() else selectDate.value(date)
        }
    } }
    val retryModifier = Modifier.testTag("calendar-retry").focusRequester(retryAction)
        .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                requesters[state.selectedDate]?.requestFocus(); true
            } else false
        }
    BoxWithConstraints(modifier.fillMaxSize().testTag("library-calendar")) {
        val isMobileLandscape = touch && maxHeight < 500.dp
        val compact = maxWidth < 600.dp || isMobileLandscape
        val compactToolbar = maxWidth < 800.dp && !isMobileLandscape
        val scrollable = touch || compact || maxHeight < 560.dp
        val scroll = rememberScrollState()
        // The page keeps its own rule for D-pad focus; the release rail keeps the platform's.
        val railBringIntoView = LocalBringIntoViewSpec.current
        val pageBringIntoView = if (touch) railBringIntoView else remember(scroll) { CalendarPageBringIntoViewSpec(scroll) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pageBringIntoView) {
        Column(Modifier.fillMaxSize().then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)) {
            CalendarToolbar(state, locale, compactToolbar, monthButton, onChangeMonth,
                onSources = { showSources = true }, onExitUp = onExitUp,
                onEnterGrid = { requesters[state.selectedDate]?.requestFocus() })
            if (compact && hasProblem) {
                CalendarButton(tr("Some release details unavailable") + " · " + tr("Retry"),
                    retryModifier.padding(vertical = 5.dp), onClick = onRefresh)
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 30.dp else 24.dp), verticalAlignment = Alignment.CenterVertically) {
                DayOfWeek.entries.forEach { day ->
                    Text(day.getDisplayName(if (compact || touch) TextStyle.SHORT else TextStyle.FULL, locale),
                        Modifier.weight(1f), color = CalendarSecondary, fontSize = 11.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                }
            }
            val gridHeight = if (touch) (dates.size / 7 * (if (LocalConfiguration.current.screenHeightDp < 500) 40 else 50)).dp else if (compact) (dates.size / 7 * 64).dp else (dates.size / 7 * 52).dp
            Column(Modifier.fillMaxWidth().then(if (scrollable) Modifier.height(gridHeight) else Modifier.weight(1f))
                .onFocusChanged { gridFocused.value = it.hasFocus }.testTag("calendar-month-grid"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                dates.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)) {
                        week.forEach { date ->
                            CalendarDay(date, state.month, releasesByDate[date].orEmpty(), selectedDate, gridFocused,
                                state.timezone, locale, compact && !touch, date == today,
                                modifier = remember(date, requesters, isRtl) { Modifier.weight(1f).fillMaxHeight().focusRequester(requesters.getValue(date))
                                    .focusProperties { canFocus = YearMonth.from(date) == currentMonth.value }
                                    .onPreviewKeyEvent { event ->
                                        val key = event.key.mirrorHorizontalForRtl(isRtl)
                                        if (key == Key.Enter || key == Key.DirectionCenter || key == Key.NumPadEnter) {
                                            // Keep both halves of OK on the day. Moving focus on key-down
                                            // lets the destination's clickable consume key-up as a click.
                                            if (event.type == KeyEventType.KeyUp) openSelectedDay.value()
                                            true
                                        } else if (event.type != KeyEventType.KeyDown) false else when (key) {
                                            Key.DirectionLeft -> { selectAndFocus(date.minusDays(1)); true }
                                            Key.DirectionRight -> { selectAndFocus(date.plusDays(1)); true }
                                            Key.DirectionUp -> {
                                                val target = date.minusWeeks(1)
                                                if (YearMonth.from(target) != currentMonth.value) monthButton.requestFocus() else selectAndFocus(target)
                                                true
                                            }
                                            Key.DirectionDown -> {
                                                if (YearMonth.from(date.plusWeeks(1)) != currentMonth.value) {
                                                    openSelectedDay.value()
                                                } else selectAndFocus(date.plusWeeks(1))
                                                true
                                            }
                                            else -> false
                                        }
                                    } },
                                onFocused = remember(date, touch) { { if (!touch && YearMonth.from(date) == currentMonth.value && date != selectedDate.value) selectDate.value(date) } },
                                onClick = remember(date) { { selectDate.value(date) } })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 46.dp else 29.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(state.selectedDate.format(DateTimeFormatter.ofPattern(if (compact) "EEE d MMMM" else "EEEE d MMMM", locale)),
                    color = Color.White, fontSize = if (compact) 17.sp else 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).testTag("calendar-selected-date"))
                if (!state.isLoading || selectedReleases.isNotEmpty()) Text("${selectedReleases.size} ${tr(if (selectedReleases.size == 1) "release" else "releases")}", color = CalendarSecondary, fontSize = 11.sp)
                if (!compact && hasProblem) {
                    Spacer(Modifier.weight(1f))
                    CalendarButton(tr("Some release details unavailable") + " · " + tr("Retry"), retryModifier, onClick = onRefresh)
                }
            }
            if (selectedReleases.isNotEmpty()) CompositionLocalProvider(LocalBringIntoViewSpec provides railBringIntoView) {
                LazyRow(Modifier.fillMaxWidth().height((if (compact) 169.dp else 130.dp) + (if (railHasTv) (if (compact) 40.dp else 32.dp) else 0.dp))
                    .testTag("calendar-release-rail"), state = releaseRail,
                    horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(top = 2.dp, bottom = 2.dp)) {
                    itemsIndexed(selectedReleases, key = { _, item -> item.id }, contentType = { _, _ -> "LibraryCalendarPane.selectedReleases" }) { index, release ->
                        CalendarReleaseCard(release, state.timezone, locale, if (compact) 280.dp else (this@BoxWithConstraints.maxWidth / 3.28f),
                            compact, Modifier.then(if (index == 0) Modifier.focusRequester(firstRelease) else Modifier)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                        requesters[state.selectedDate]?.requestFocus(); true
                                    } else false
                                }, onClick = { onOpenRelease?.invoke(release) ?: onOpenDetails(release.media.mediaType, release.media.id) },
                            airings = airingsOf(release), remindedIds = tv?.remindedIds.orEmpty(),
                            onTvClick = { tvRelease = release })
                    }
                }
            } else {
                // Phones: shorter so the day message clears the floating tab bar without scrolling.
                Column(Modifier.fillMaxWidth().height(if (touch) 104.dp else if (compact) 140.dp else 130.dp).testTag("calendar-empty-day"),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(when { state.isLoading -> "Finding your releases…"; hasProblem -> "Release schedule incomplete"
                        state.watchlistCount == 0 -> "Your watchlist, on the calendar"; else -> "No releases on this day" }), color = Color.White, fontSize = 15.sp,
                        modifier = if (state.isLoading) Modifier.testTag("calendar-loading") else Modifier)
                    if (!state.isLoading && !hasProblem && nextReleaseDate == null) {
                        Spacer(Modifier.height(7.dp))
                        Text(tr(if (state.watchlistCount == 0) "Add movies and shows to your ARVIO watchlist. No tracking account needed."
                            else "Choose another day or watchlist to explore upcoming releases."), color = CalendarSecondary,
                            fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    if (nextReleaseDate != null) {
                        Spacer(Modifier.height(10.dp))
                        CalendarButton(tr("Next release") + " · " + nextReleaseDate.format(DateTimeFormatter.ofPattern("d MMM", locale)),
                            Modifier.testTag("calendar-next-release").focusRequester(emptyAction)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                        requesters[state.selectedDate]?.requestFocus(); true
                                    } else false
                                }, onClick = { selectAndFocus(nextReleaseDate) })
                    }
                }
            }
            val navBarBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars
                .asPaddingValues().calculateBottomPadding()
            Spacer(Modifier.height(if (touch) 16.dp + maxOf(LocalBottomBarInset.current, navBarBottom) else 8.dp))
        }
        }
    }
    val openTv = tvRelease
    if (openTv != null && tv != null) {
        val showings = airingsOf(openTv)
        if (showings.isEmpty()) LaunchedEffect(openTv) { tvRelease = null }
        else CalendarTvDialog(openTv, showings, tv.remindedIds, locale,
            onToggleReminder = { tv.toggleReminder(openTv, it) },
            onWatch = { tvRelease = null; tv.watch(openTv, it) },
            onDismiss = { tvRelease = null })
    }
    if (showSources) Dialog(
        onDismissRequest = { showSources = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val selectedSourceFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (!touch) selectedSourceFocus.requestFocus() }
        Box(
            Modifier
                .fillMaxSize()
                .testTag("calendar-sources-dialog")
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .pointerInput(Unit) {
                        detectTapGestures { showSources = false }
                    }
            )
            Column(
                Modifier
                    .then(
                        if (touch) {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .heightIn(max = 520.dp)
                                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                .background(BackgroundDark)
                                .pointerInput(Unit) {
                                    detectTapGestures { }
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .navigationBarsPadding()
                        } else {
                            Modifier
                                .align(Alignment.Center)
                                .widthIn(max = 300.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(BackgroundCard)
                                .pointerInput(Unit) {
                                    detectTapGestures { }
                                }
                                .padding(12.dp)
                        }
                    )
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (touch) {
                    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(36.dp).height(4.dp).background(Color.White.copy(alpha = 0.35f), CircleShape))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Watchlists"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (touch) 20.sp else 16.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { showSources = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = tr("Close"), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                state.sources.forEach { source ->
                    CalendarSourceRow(source, source.id == state.selectedSourceId, state.sourceCounts[source.id],
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("calendar-source-${source.id}")
                        .then(if (source.id == state.selectedSourceId && !touch) Modifier.focusRequester(selectedSourceFocus) else Modifier)
                        .semantics { selected = source.id == state.selectedSourceId },
                        onClick = { onSelectSource(source.id); showSources = false })
                }
            }
        }
    }
}

@Composable
private fun CalendarToolbar(state: ReleaseCalendarUiState, locale: Locale, compactToolbar: Boolean, monthButton: FocusRequester,
    onMonth: (Long) -> Unit, onSources: () -> Unit, onExitUp: () -> Unit, onEnterGrid: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    Column(Modifier.onPreviewKeyEvent {
        if (!touch && it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) { onEnterGrid(); true } else false
    }) {
        Row(Modifier.fillMaxWidth().height(if (touch) 44.dp else 24.dp)
            .onPreviewKeyEvent { if (!touch && it.type == KeyEventType.KeyDown && it.key == Key.DirectionUp) { onExitUp(); true } else false }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactToolbar) 4.dp else 10.dp)) {
            CalendarArrow(false, Modifier.focusRequester(monthButton).testTag("calendar-previous-month")
                .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionUp) { onExitUp(); true } else false }) { onMonth(-1) }
            Text(state.month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), color = Color.White,
                fontSize = if (touch) 16.sp else 13.sp, maxLines = 1, fontWeight = FontWeight.SemiBold,
                textAlign = if (compactToolbar) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = Modifier.testTag("calendar-month-label").then(if (compactToolbar) Modifier.weight(1f) else Modifier))
            CalendarArrow(true, Modifier.testTag("calendar-next-month")) { onMonth(1) }
            if (!compactToolbar) {
                Spacer(Modifier.width(6.dp))
                CalendarButton(tr(state.sources.firstOrNull { it.id == state.selectedSourceId }?.label ?: "All watchlists"),
                    Modifier.testTag("calendar-source-filter"), dropdown = true, onClick = onSources)
                if (!touch) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.sources.filter { state.selectedSourceId == ReleaseCalendarSource.ALL.id && it != ReleaseCalendarSource.ALL && it != ReleaseCalendarSource.ARVIO }.forEach { source ->
                            CalendarSourceBadge(source)
                        }
                    }
                }
            }
        }
        if (compactToolbar) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CalendarButton(tr(state.sources.firstOrNull { it.id == state.selectedSourceId }?.label ?: "All watchlists"),
                Modifier.testTag("calendar-source-filter"), dropdown = true, onClick = onSources)
        }
    }
}

@Composable
private fun CalendarSourceBadge(source: ReleaseCalendarSource) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val drawable = when (source) { ReleaseCalendarSource.TRAKT -> R.drawable.calendar_trakt_official
            ReleaseCalendarSource.SIMKL -> R.drawable.calendar_simkl_official
            ReleaseCalendarSource.MDBLIST -> R.drawable.calendar_mdblist_official; else -> null }
        drawable?.let { Image(painterResource(it), contentDescription = source.label,
            modifier = (if (source == ReleaseCalendarSource.SIMKL) Modifier.width(54.dp).height(14.dp) else Modifier.size(18.dp))
                .testTag("calendar-brand-${source.id}"), contentScale = ContentScale.Fit) }
        if (source != ReleaseCalendarSource.SIMKL) Text(source.label, color = CalendarSecondary, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun CalendarArrow(next: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val touch = LocalDeviceType.current.isTouchDevice()
    Box(modifier.size(if (touch) 44.dp else 24.dp).onFocusChanged { focused = it.isFocused }.clip(RoundedCornerShape(24.dp))
        .background(if (focused) Color.White else Color.Transparent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(if (next) Icons.AutoMirrored.Outlined.KeyboardArrowRight else Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
            contentDescription = tr(if (next) "Next month" else "Previous month"), tint = if (focused) Color.Black else Color.White,
            modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun CalendarButton(label: String, modifier: Modifier = Modifier, selected: Boolean = false, dropdown: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val touch = LocalDeviceType.current.isTouchDevice()
    val active = selected || focused
    val shape = if (touch) CircleShape else RoundedCornerShape(if (dropdown) 6.dp else 30.dp)
    val background = if (active) Color.White else if (touch && dropdown) BackgroundElevated else Color.Transparent
    val foreground = if (active) Color.Black else Color.White
    val border = if (touch && dropdown) null else BorderStroke(0.6.dp, if (active) Color.White else BorderLight)
    Row(modifier.heightIn(min = if (touch) 44.dp else 0.dp).onFocusChanged { focused = it.isFocused }.clip(shape)
        .then(if (border != null) Modifier.border(border, shape) else Modifier)
        .background(background)
        .clickable(onClick = onClick).padding(horizontal = if (touch) 14.dp else 16.dp, vertical = if (touch) 8.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = foreground, fontSize = if (touch) 13.sp else if (dropdown) 12.sp else 10.sp,
            fontWeight = if (touch) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false))
        if (dropdown) Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun CalendarSourceRow(source: ReleaseCalendarSource, selected: Boolean, count: Int?, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val foreground = if (focused) Color.Black else Color.White
    Row(modifier.onFocusChanged { focused = it.isFocused }.clip(RoundedCornerShape(6.dp))
        .background(if (focused) Color.White else Color.Transparent).clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val icon = when (source) {
            ReleaseCalendarSource.ALL -> R.drawable.ic_all_watchlists
            ReleaseCalendarSource.ARVIO -> R.drawable.ic_arvio
            ReleaseCalendarSource.TRAKT -> R.drawable.ic_trakt
            ReleaseCalendarSource.SIMKL -> R.drawable.ic_simkl
            ReleaseCalendarSource.MDBLIST -> R.drawable.ic_mdblist
        }
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = foreground)
        }
        Text(tr(source.label), Modifier.weight(1f), color = foreground, fontSize = 13.sp, maxLines = 2)
        count?.let { Text(it.toString(), color = foreground.copy(.7f), fontSize = 11.sp) }
        Box(Modifier.size(18.dp)) {
            if (selected) Icon(Icons.Outlined.Check, tr("Selected"), tint = foreground, modifier = Modifier.testTag("calendar-source-check-${source.id}"))
        }
    }
}

@Composable
private fun CalendarDay(date: LocalDate, month: YearMonth, releases: List<CalendarRelease>, selectedDate: State<LocalDate>, gridFocused: State<Boolean>,
    timezone: ZoneId, locale: Locale, compact: Boolean, today: Boolean, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    // Only the previous/new day observe a changed value, not every artwork cell.
    val selected by remember(date, selectedDate) { derivedStateOf { selectedDate.value == date } }
    // The chosen day follows the focus. On TV it is solid white only while the focus is in the grid;
    // with the focus elsewhere it keeps a soft mark, so there are never two cursors on screen.
    val lit = selected && (LocalDeviceType.current.isTouchDevice() || gridFocused.value)
    val titleColor = if (lit) Color.Black else Color.White
    val secondary = if (lit) Color(0xFF24313A) else CalendarSecondary
    val background by animateColorAsState(if (lit) Color.White else if (selected) Color.White.copy(alpha = .22f) else Color.Transparent, tween(if (LocalDeviceType.current.isTouchDevice()) 180 else 100), label = "calendar-day")
    val first = releases.firstOrNull()
    val previewTitles = remember(releases) { calendarPreviewTitles(releases) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val accessibility = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale)) +
        (if (today) ", " + tr("Today") else "") +
        (if (releases.isEmpty()) "" else ", " + releases.joinToString { it.media.title })
    if (LocalDeviceType.current.isTouchDevice()) {
        Box(modifier.testTag("calendar-day-$date").semantics { contentDescription = accessibility; this.selected = selected }
            .clip(RoundedCornerShape(6.dp)).background(background).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(date.dayOfMonth.toString(), color = if (YearMonth.from(date) == month || selected) titleColor else CalendarSecondary,
                    fontSize = 16.sp, fontWeight = if (selected || today) FontWeight.SemiBold else FontWeight.Normal)
                if (today) Box(Modifier.width(14.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(titleColor).testTag("calendar-today-marker-$date"))
                if (releases.isNotEmpty()) Text(releases.size.toString(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Color.Black.copy(alpha = .10f) else Color.White.copy(alpha = .16f))
                        .padding(horizontal = 6.dp)
                        .testTag("calendar-day-count-$date"))
            }
        }
        return
    }
    BoxWithConstraints(modifier.testTag("calendar-day-$date").semantics { contentDescription = accessibility; this.selected = selected }
        .onFocusChanged { if (it.isFocused) onFocused() }.clip(RoundedCornerShape(5.dp)).background(background).clickable(onClick = onClick)) {
        if (!selected && first != null && (compact || releases.size == 1)) {
            AsyncImage(first.artwork(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(if (compact) Brush.verticalGradient(listOf(Color.Black.copy(.72f), Color.Transparent, Color.Black.copy(.12f)))
                else Brush.horizontalGradient(listOf(Color.Black.copy(.9f), Color.Black.copy(.65f), Color.Black.copy(.05f)).let { if (rtl) it.reversed() else it })))
        }
        Column(Modifier.padding(start = if (compact) 5.dp else 7.dp, top = 3.dp)) {
            Text(date.dayOfMonth.toString(), color = if (YearMonth.from(date) == month || selected) titleColor else CalendarSecondary.copy(.62f),
                fontSize = 12.sp, fontWeight = if (selected || today) FontWeight.SemiBold else FontWeight.Normal)
            if (today) Box(Modifier.width(12.dp).height(1.5.dp).background(titleColor).testTag("calendar-today-marker-$date"))
        }
        if (first != null) {
            if (compact) {
                if (selected) AsyncImage(first.artwork(), null, Modifier.fillMaxWidth().height((maxHeight - 22.dp).coerceAtLeast(22.dp)).align(Alignment.BottomCenter)
                    .padding(3.dp).clip(RoundedCornerShape(3.dp)), contentScale = ContentScale.Crop)
                Text(releases.size.toString(), Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (lit) Color.White else Color.Black.copy(.7f)).padding(horizontal = 4.dp, vertical = 1.dp)
                    .testTag("calendar-day-count-$date"), color = titleColor, fontSize = 8.sp)
            } else if (releases.size > 1) {
                // Busy dates show the actual posters, whether focused or not. Reserve room
                // for the date and overflow before sizing artwork so six-week months fit.
                val shown = previewTitles.take(3)
                val extra = previewTitles.size - shown.size
                val availableWidth = (maxWidth - 32.dp - 3.dp * (shown.size - 1) - if (extra > 0) 20.dp else 0.dp).coerceAtLeast(1.dp)
                val posterHeight = minOf((maxHeight - 8.dp).coerceAtLeast(1.dp), availableWidth / shown.size * 1.5f)
                Row(Modifier.fillMaxSize().padding(start = 27.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    shown.forEachIndexed { index, release ->
                        Box(Modifier.size(posterHeight / 1.5f, posterHeight).clip(RoundedCornerShape(3.dp))
                            .background(if (lit) Color(0xFFE3E6E8) else BackgroundElevated)
                            .testTag("calendar-poster-$date-$index"), contentAlignment = Alignment.Center) {
                            Text(release.media.title.take(1), color = secondary, fontSize = 10.sp)
                            AsyncImage(release.media.image.takeIf { it.isNotBlank() } ?: release.artwork(), null,
                                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    if (extra > 0) Text("+$extra", color = secondary, fontSize = 9.sp, maxLines = 1,
                        modifier = Modifier.testTag("calendar-more-$date"))
                }
            } else {
                val dense = maxHeight < 45.dp
                val dayTextStyle = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))
                Column(Modifier.fillMaxSize().padding(start = 27.dp, top = if (selected) 2.dp else if (dense) 6.dp else 13.dp, end = if (selected) 44.dp else 5.dp, bottom = if (selected) 0.dp else 2.dp),
                    verticalArrangement = if (selected) Arrangement.Top else Arrangement.Center) {
                    Text(first.media.title, color = titleColor, style = dayTextStyle, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(releaseSubtitle(first, timezone, locale, concise = selected && releases.size > 1), color = secondary,
                        style = dayTextStyle, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (selected) Column(Modifier.align(Alignment.CenterEnd).padding(end = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    releases.take(1).forEach { release ->
                        AsyncImage(release.artwork(), null, Modifier.size(width = 39.dp, height = if (dense) 25.dp else 18.dp).clip(RoundedCornerShape(3.dp)), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarReleaseCard(release: CalendarRelease, timezone: ZoneId, locale: Locale, width: Dp,
    compact: Boolean, modifier: Modifier, onClick: () -> Unit,
    airings: List<CalendarTvAiring> = emptyList(), remindedIds: Set<String> = emptySet(), onTvClick: () -> Unit = {}) {
    Column(Modifier.width(width)) {
        CalendarReleaseCardBody(release, timezone, locale, width, compact, modifier, onClick)
        if (airings.isNotEmpty()) {
            CalendarOnTvPill(airings, remindedIds, timezone, locale, compact, onTvClick,
                Modifier.padding(top = if (compact) 6.dp else 4.dp).testTag("calendar-on-tv-${release.id}"))
        }
    }
}

@Composable
private fun CalendarReleaseCardBody(release: CalendarRelease, timezone: ZoneId, locale: Locale, width: Dp,
    compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width).testTag("calendar-release-${release.id}").onFocusChanged { focused = it.isFocused }
        .clip(RoundedCornerShape(6.dp)).border(if (focused) 1.5.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
        .clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(if (compact) 112.dp else 84.dp).clip(RoundedCornerShape(5.dp))) {
            AsyncImage(release.artwork(), release.media.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (!release.logoUrl.isNullOrBlank()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.45f)))))
                AsyncImage(release.logoUrl, null, Modifier.align(Alignment.BottomEnd).padding(10.dp).width(width * .52f).height(43.dp), contentScale = ContentScale.Fit)
            }
        }
        // Inset from the rounded, bordered edge so the first letters are not clipped.
        Column(Modifier.padding(horizontal = if (compact) 2.dp else 6.dp).padding(bottom = 3.dp)) {
        Text(release.media.title, color = Color.White, fontSize = if (compact) 14.sp else 12.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        Text(releaseSubtitle(release, timezone, locale, includeEpisodeTitle = true), color = CalendarSecondary, fontSize = if (compact) 11.sp else 10.sp,
            lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(release.sourceIds.mapNotNull { id -> ReleaseCalendarSource.entries.firstOrNull { it.id == id }?.label }
            .joinToString(" + "), color = CalendarSecondary.copy(.85f), fontSize = 8.sp, lineHeight = 11.sp, maxLines = 1)
        }
    }
}

private fun CalendarRelease.artwork(): String? = media.episodeStill?.takeIf { it.isNotBlank() }
    ?: media.backdrop?.takeIf { it.isNotBlank() } ?: media.image.takeIf { it.isNotBlank() }

@Composable
private fun releaseSubtitle(release: CalendarRelease, timezone: ZoneId, locale: Locale, concise: Boolean = false, includeEpisodeTitle: Boolean = false): String {
    val context = LocalContext.current
    val is24Hour = remember(context) { android.text.format.DateFormat.is24HourFormat(context) }
    val timePattern = if (is24Hour) "HH:mm" else "h:mm a"
    val time = release.releaseInstant?.atZone(timezone)?.format(DateTimeFormatter.ofPattern(timePattern, locale))
        ?: if (release.kind == CalendarReleaseKind.EPISODE) tr("Time TBA") else null
    if (concise) return time.orEmpty()
    val label = if (release.kind == CalendarReleaseKind.EPISODE) {
        if (release.seasonNumber != null && release.episodeNumber != null) String.format(Locale.ROOT, "S%02d E%02d", release.seasonNumber, release.episodeNumber)
        else tr("Episode")
    } else listOfNotNull(tr(release.kind.label), release.region).joinToString(" · ")
    return listOfNotNull(label, time, release.episodeTitle?.takeIf { includeEpisodeTitle && it.isNotBlank() }).joinToString(" · ")
}

internal fun calendarMonthDays(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val cells = (((first.dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7) * 7).coerceAtLeast(35)
    return List(cells) { start.plusDays(it.toLong()) }
}
