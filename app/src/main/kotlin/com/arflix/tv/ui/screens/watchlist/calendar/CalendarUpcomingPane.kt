package com.arflix.tv.ui.screens.watchlist.calendar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.model.CalendarAgenda
import com.arflix.tv.data.model.CalendarCard
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReminders
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.components.CardClearLogo
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.WatchedBadge
import com.arflix.tv.ui.screens.collections.CollectionTitle
import com.arflix.tv.ui.screens.home.CONTINUE_CARD_WIDTH_FACTOR
import com.arflix.tv.ui.screens.home.CinematicRowTitle
import com.arflix.tv.ui.screens.home.NETFLIX_CARD_HEIGHT_FRACTION
import com.arflix.tv.ui.screens.home.dimRestingRow
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.appLocale
import com.arflix.tv.util.tr
import kotlinx.coroutines.delay

/** What a card of the "Coming up" view can do. */
internal class CalendarUpcomingActions(
    val open: (CalendarRelease) -> Unit,
    val play: (CalendarRelease) -> Unit,
    val toggleReminder: (CalendarRelease) -> Unit,
    val retry: () -> Unit,
    val exitUp: () -> Unit = {},
    /** The title whose artwork belongs behind the page (TV). */
    val preview: (MediaItem?) -> Unit = {},
)

/** A card with the heading of its day, when it is the first card of that day. */
private class UpcomingCell(val card: CalendarCard, val heading: String?, val note: String?)

/** The place of a card, also when its release came out since and it moved to "Out now". */
private fun List<UpcomingCell>.indexOfCard(key: String?): Int {
    if (key == null) return -1
    val exact = indexOfFirst { it.card.key == key }
    if (exact >= 0) return exact
    val id = key.removePrefix("now:")
    return indexOfFirst { cell -> cell.card.releases.any { it.id == id } }
}

private fun upcomingCells(agenda: CalendarAgenda, text: CalendarUpcomingText): List<UpcomingCell> =
    agenda.outNow.mapIndexed { index, card -> UpcomingCell(card, text.outNow.takeIf { index == 0 }, null) } +
        agenda.days.flatMap { day ->
            day.cards.mapIndexed { index, card ->
                UpcomingCell(card, text.day(day.date).takeIf { index == 0 }, text.date(day.date).takeIf { index == 0 })
            }
        }

@Composable
internal fun CalendarUpcomingPane(
    state: ReleaseCalendarUiState,
    agenda: CalendarAgenda,
    reminders: CalendarReminders,
    actions: CalendarUpcomingActions,
    modifier: Modifier = Modifier,
    tv: CalendarTvActions? = null,
) {
    val context = LocalContext.current
    val touch = LocalDeviceType.current.isTouchDevice()
    val language = LocalAppLanguage.current
    val locale = remember(language) { appLocale(language) }
    val text = remember(context, locale, state.timezone, state.today, state.region) {
        CalendarUpcomingText(context, locale, state.timezone, state.today, state.region)
    }
    var optionsFor by remember { mutableStateOf<CalendarCard?>(null) }
    var tvRelease by remember { mutableStateOf<CalendarRelease?>(null) }
    // Only on opening the page; another filter must not pull the focus out of the header.
    var takeFocus by remember { mutableStateOf(true) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun airingsOf(card: CalendarCard): List<CalendarTvAiring> {
        val now = System.currentTimeMillis()
        return card.releases.firstNotNullOfOrNull { release ->
            tv?.airings?.get(release.id).orEmpty().filter { it.program.endUtcMillis > now }.takeIf { it.isNotEmpty() }
        }.orEmpty()
    }
    fun toggleReminder(card: CalendarCard) {
        actions.toggleReminder(card.lead)
        // Only a touch device shows notifications, so only there is the question worth asking.
        if (touch && !reminders.isFollowed(card.media) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            runCatching { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    fun showOnTv(card: CalendarCard) {
        tvRelease = card.releases.firstOrNull { !tv?.airings?.get(it.id).isNullOrEmpty() }
    }
    when {
        agenda.isEmpty -> CalendarUpcomingEmpty(state, actions, modifier)
        // Another filter is another list: it starts at its top.
        touch -> androidx.compose.runtime.key(state.selectedSourceId, state.typeFilter) {
            CalendarUpcomingList(state, agenda, reminders, text, ::airingsOf, tv, actions, ::toggleReminder,
                onOptions = { optionsFor = it }, onTv = ::showOnTv, modifier)
        }
        else -> androidx.compose.runtime.key(state.selectedSourceId, state.typeFilter) {
            CalendarUpcomingRows(state, agenda, reminders, text, ::airingsOf, tv, actions,
                onOptions = { optionsFor = it }, takeFocus, onEntered = { takeFocus = false }, modifier)
        }
    }

    optionsFor?.let { card ->
        CalendarCardOptions(card, reminders.isFollowed(card.media), airingsOf(card).isNotEmpty(),
            onToggleReminder = { toggleReminder(card); optionsFor = null },
            onTv = { optionsFor = null; showOnTv(card) },
            onPlay = { optionsFor = null; actions.play(card.lead) },
            onOpen = { optionsFor = null; actions.open(card.lead) },
            onDismiss = { optionsFor = null })
    }
    tvRelease?.let { release ->
        val now = System.currentTimeMillis()
        val showings = tv?.airings?.get(release.id).orEmpty().filter { it.program.endUtcMillis > now }
        if (tv == null || showings.isEmpty()) LaunchedEffect(release) { tvRelease = null }
        else CalendarTvDialog(release, showings, tv.remindedIds, locale,
            onToggleReminder = { tv.toggleReminder(release, it) },
            onWatch = { tvRelease = null; tv.watch(release, it) },
            onDismiss = { tvRelease = null })
    }
}

// ── TV ─────────────────────────────────────────────────────────────────────

private val RowHeadingHeight = 28.dp
private val CardTextHeight = 44.dp
/** How much of the next row shows below the focused one. */
private val NextRowPeek = 40.dp
private val CardGap = 12.dp
private val DayGap = 28.dp
/** The Library page's own side margin; the rows run through it to the screen edge. */
private val PageMargin = 26.dp

/** Puts the start of whatever has the focus at a fixed place, as the rows on Home do. */
@OptIn(ExperimentalFoundationApi::class)
private class AnchorBringIntoViewSpec(private val anchor: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - anchor
}

private fun Modifier.bleed(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarUpcomingRows(
    state: ReleaseCalendarUiState,
    agenda: CalendarAgenda,
    reminders: CalendarReminders,
    text: CalendarUpcomingText,
    airingsOf: (CalendarCard) -> List<CalendarTvAiring>,
    tv: CalendarTvActions?,
    actions: CalendarUpcomingActions,
    onOptions: (CalendarCard) -> Unit,
    takeFocus: Boolean,
    onEntered: () -> Unit,
    modifier: Modifier,
) {
    val rows = remember(agenda, text) {
        listOf(false to upcomingCells(agenda, text), true to agenda.laterFilms.mapIndexed { index, card ->
            UpcomingCell(card, text.filmsLater.takeIf { index == 0 }, null)
        }).filter { it.second.isNotEmpty() }
    }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedRow by rememberSaveable { mutableIntStateOf(0) }
    // Titles come in one by one. Until the first key press the page stays on whatever is first by then.
    var browsed by rememberSaveable { mutableStateOf(false) }
    val shown = remember(rows, focusedKey) {
        val all = rows.flatMap { it.second }
        (all.getOrNull(all.indexOfCard(focusedKey)) ?: all.first()).card
    }

    LaunchedEffect(shown.key, shown.media.backdrop) {
        // A held key passes many cards; only the one it rests on needs artwork and a guide lookup.
        delay(120)
        actions.preview(shown.media)
        tv?.lookup?.invoke(shown.releases)
    }
    DisposableEffect(Unit) { onDispose { actions.preview(null) } }

    val firstEntry = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { firstEntry.requestFocus() }
        onEntered()
    }
    val pageState = rememberLazyListState()
    val firstRowIsLater = rows.first().first
    LaunchedEffect(firstRowIsLater) {
        // The films further away can be in before the first episode; its row then comes above them.
        if (firstRowIsLater || browsed || focusedKey == null) return@LaunchedEffect
        pageState.scrollToItem(0)
        withFrameNanos { }
        runCatching { firstEntry.requestFocus() }
    }
    BoxWithConstraints(modifier.fillMaxSize().testTag("calendar-upcoming")
        .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) browsed = true
            // Repeats of a held OK would move the focus inside the card, which takes its ring away.
            event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 0 &&
                (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
        }) {
        // The same size as a Continue Watching card on Home.
        val cardWidth = (LocalConfiguration.current.screenHeightDp.dp * NETFLIX_CARD_HEIGHT_FRACTION).coerceIn(150.dp, 330.dp) *
            CONTINUE_CARD_WIDTH_FACTOR
        val rowHeight = RowHeadingHeight + cardWidth * 9f / 16f + CardTextHeight
        val rowsHeight = rowHeight + NextRowPeek
        CalendarUpcomingHero(shown, text, airingsOf(shown).firstOrNull(), reminders.isFollowed(shown.media),
            state, Modifier.align(Alignment.TopStart).fillMaxWidth().height((maxHeight - rowsHeight).coerceAtLeast(0.dp)))
        val density = LocalDensity.current
        val rowBringIntoView = remember(density) { AnchorBringIntoViewSpec(with(density) { PageMargin.toPx() }) }
        val pageBringIntoView = remember(density) { AnchorBringIntoViewSpec(with(density) { RowHeadingHeight.toPx() }) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pageBringIntoView) {
            LazyColumn(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(rowsHeight).bleed(PageMargin),
                state = pageState,
                // Enough room to bring the last row up to the same place.
                contentPadding = PaddingValues(bottom = rowsHeight - rowHeight)) {
                itemsIndexed(rows, key = { _, (later, _) -> if (later) "later" else "coming" },
                    contentType = { _, _ -> "CalendarUpcomingRow" }) { rowIndex, (later, cells) ->
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoView) {
                        CalendarUpcomingRow(
                            cells, text, reminders, cardWidth, rowHeight,
                            entry = if (rowIndex == 0) firstEntry else remember { FocusRequester() },
                            rests = focusedRow != rowIndex,
                            withDate = later,
                            browsed = browsed,
                            retry = actions.retry.takeIf { rowIndex == 0 && state.selectedIncomplete && !state.isLoading },
                            onFocused = { key -> focusedKey = key; focusedRow = rowIndex },
                            onOpen = { actions.open(it.lead) },
                            onOptions = onOptions,
                            modifier = if (rowIndex > 0) Modifier else Modifier.onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) { actions.exitUp(); true } else false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarUpcomingRow(
    cells: List<UpcomingCell>,
    text: CalendarUpcomingText,
    reminders: CalendarReminders,
    cardWidth: Dp,
    rowHeight: Dp,
    entry: FocusRequester,
    rests: Boolean,
    withDate: Boolean,
    browsed: Boolean,
    retry: (() -> Unit)?,
    onFocused: (String) -> Unit,
    onOpen: (CalendarCard) -> Unit,
    onOptions: (CalendarCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Coming back to a row goes to the card it was left on.
    var lastKey by rememberSaveable { mutableStateOf<String?>(null) }
    val entryIndex = remember(cells, lastKey, browsed) { cells.indexOfCard(lastKey.takeIf { browsed }).coerceAtLeast(0) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    fun gapBefore(index: Int): Dp = if (index == 0) 0.dp else if (cells[index].heading != null) DayGap else CardGap
    // An episode that comes out while the page is open moves to another place. The row then goes
    // to the card it was on, and takes the focus back if that card was replaced.
    val keys = remember(cells) { cells.map { it.card.key } }
    val currentKeys by rememberUpdatedState(keys)
    var placedKeys by remember { mutableStateOf(keys) }
    var lostFocus by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(keys) {
        if (placedKeys == keys) return@LaunchedEffect
        placedKeys = keys
        listState.scrollToItem(entryIndex, with(density) { gapBefore(entryIndex).roundToPx() })
        withFrameNanos { }
        if (lostFocus || (hasFocus && !browsed)) runCatching { entry.requestFocus() }
        lostFocus = false
    }
    LazyRow(
        modifier.fillMaxWidth().height(rowHeight).dimRestingRow(rests)
            .onFocusChanged {
                hasFocus = it.hasFocus
                if (it.hasFocus) lostFocus = false else if (lastKey != null && lastKey !in currentKeys) lostFocus = true
            }
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                        runCatching { entry.requestFocus() }
                    }
                }
            }.focusGroup(),
        state = listState,
        contentPadding = PaddingValues(start = PageMargin, end = PageMargin),
    ) {
        itemsIndexed(cells, key = { _, cell -> cell.card.key }, contentType = { _, _ -> "CalendarUpcomingCard" }) { index, cell ->
            val card = cell.card
            Column(Modifier.padding(start = gapBefore(index)).width(cardWidth)) {
                Row(Modifier.height(RowHeadingHeight).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cell.heading?.let { CinematicRowTitle(it) }
                    cell.note?.let { Text(it, color = TextSecondary, fontSize = 14.sp, maxLines = 1) }
                }
                ArvioFocusableSurface(
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        .then(if (index == entryIndex) Modifier.focusRequester(entry) else Modifier)
                        // The row ends here; without this, Right goes on to the buttons above it.
                        .focusProperties { if (index == cells.lastIndex && retry == null) end = FocusRequester.Cancel }
                        .testTag("calendar-card-${card.key}"),
                    shape = rememberArvioCardShape(CardCornerRadius),
                    showRestBorder = true,
                    focusedScale = 1f,
                    onClick = { onOpen(card) },
                    onLongClick = { onOptions(card) },
                    onFocusChanged = { if (it) { lastKey = card.key; onFocused(card.key) } },
                ) { CalendarCardArtwork(card, text, reminders.isFollowed(card.media), 132.dp, 40.dp) }
                Text(card.media.title, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(text.subtitle(card, withDate), color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (retry != null) item(key = "retry", contentType = "CalendarUpcomingRetry") {
            Column(Modifier.padding(start = CardGap, top = RowHeadingHeight).width(cardWidth)) {
                ArvioFocusableSurface(Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("calendar-retry"),
                    shape = rememberArvioCardShape(CardCornerRadius), showRestBorder = true, focusedScale = 1f,
                    // This card goes away while loading; the focus waits on the card before it.
                    onClick = { runCatching { entry.requestFocus() }; retry() }) {
                    Text(tr("Some release details unavailable") + "\n" + tr("Retry"), color = Color.White, fontSize = 14.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                }
            }
        }
    }
}

@Composable
private fun CalendarUpcomingHero(card: CalendarCard, text: CalendarUpcomingText, airing: CalendarTvAiring?, followed: Boolean,
    state: ReleaseCalendarUiState, modifier: Modifier) {
    // At the bottom, so the text stays where it is when the top bar leaves and the page grows.
    Column(modifier.padding(bottom = 12.dp).fillMaxWidth(0.62f), verticalArrangement = Arrangement.Bottom) {
        CollectionTitle(card.media.title, card.lead.logoUrl, isMobile = false, compact = false)
        Text(text.moment(card), color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).testTag("calendar-hero-moment"))
        Text(text.details(card), color = Color.White.copy(alpha = 0.86f), fontSize = 15.sp, lineHeight = 19.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        Row(Modifier.height(24.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (card.upToDate) CalendarHeroNote(stringResource(R.string.calendar_up_to_date))
            if (airing != null) {
                val locale = appLocale(LocalAppLanguage.current)
                CalendarHeroNote(calendarAiringLabel(airing, state.timezone, locale), Icons.Outlined.LiveTv)
            }
            if (followed) CalendarHeroNote(stringResource(R.string.calendar_tv_reminder_on), Icons.Filled.Notifications)
            else if (airing == null && (card.isEpisode || !card.outNow)) CalendarHeroNote(stringResource(R.string.calendar_hold_ok))
        }
    }
}

@Composable
private fun CalendarHeroNote(label: String, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(14.dp))
        Text(label, color = TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ── Shared ─────────────────────────────────────────────────────────────────

private val CardShade = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))

internal fun CalendarRelease.calendarArtwork(): String? = media.episodeStill?.takeIf { it.isNotBlank() }
    ?: media.backdrop?.takeIf { it.isNotBlank() } ?: media.image.takeIf { it.isNotBlank() }

@Composable
private fun BoxScope.CalendarCardArtwork(card: CalendarCard, text: CalendarUpcomingText, followed: Boolean, logoWidth: Dp, logoHeight: Dp) {
    AsyncImage(card.lead.calendarArtwork(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(CardShade))
    card.lead.logoUrl?.takeIf { it.isNotBlank() }?.let {
        CardClearLogo(it, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 10.dp), logoWidth, logoHeight)
    }
    if (card.watched) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(9.dp), size = 18.dp)
    // Phones have the badge next to the picture, where it is readable.
    if (!LocalDeviceType.current.isTouchDevice()) {
        text.badge(card)?.let { CalendarBadge(it, Modifier.align(Alignment.TopEnd).padding(8.dp)) }
        if (followed) Icon(Icons.Filled.Notifications, stringResource(R.string.calendar_tv_reminder_on), tint = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                .padding(4.dp).size(14.dp))
    }
}

@Composable
private fun CalendarBadge(label: String, modifier: Modifier = Modifier, background: Color = Color.Black.copy(alpha = 0.72f)) {
    Text(label, color = Color.White, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 9.dp, vertical = 3.dp))
}

@Composable
private fun CalendarUpcomingEmpty(state: ReleaseCalendarUiState, actions: CalendarUpcomingActions, modifier: Modifier) {
    Column(modifier.fillMaxSize().testTag("calendar-upcoming-empty"), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        val problem = state.selectedIncomplete && !state.isLoading
        Text(if (state.isLoading) tr("Finding your releases…") else if (problem) tr("Release schedule incomplete")
            else stringResource(R.string.calendar_nothing_upcoming),
            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (!state.isLoading && !problem) Text(stringResource(R.string.calendar_nothing_upcoming_hint), color = TextSecondary,
            fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).widthIn(max = 420.dp))
        if (problem) CalendarPill(tr("Retry"), selected = false, onClick = actions.retry, modifier = Modifier.padding(top = 14.dp))
        Spacer(Modifier.height(LocalBottomBarInset.current))
    }
}

@Composable
private fun CalendarCardOptions(card: CalendarCard, followed: Boolean, onTvAvailable: Boolean, onToggleReminder: () -> Unit,
    onTv: () -> Unit, onPlay: () -> Unit, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!touch) runCatching { first.requestFocus() } }
    CalendarSheet(card.media.title, onDismiss, Modifier.testTag("calendar-card-options")) {
        val series = card.media.mediaType == MediaType.TV
        if (series || !card.outNow) {
            CalendarSheetRow(
                stringResource(if (followed) R.string.calendar_tv_reminder_on
                    else if (series) R.string.calendar_remind_series else R.string.calendar_remind_film),
                if (followed) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                Modifier.focusRequester(first).testTag("calendar-option-reminder"), checked = followed, onClick = onToggleReminder)
            if (!touch) Text(stringResource(R.string.calendar_reminder_tv_hint), color = TextSecondary, fontSize = 12.sp,
                modifier = Modifier.padding(start = 42.dp, end = 10.dp, bottom = 4.dp))
        }
        if (onTvAvailable) CalendarSheetRow(stringResource(R.string.calendar_tv_title, card.media.title), Icons.Outlined.LiveTv, onClick = onTv)
        if (card.outNow) CalendarSheetRow(stringResource(R.string.play), Icons.Filled.PlayArrow,
            if (series) Modifier else Modifier.focusRequester(first), onClick = onPlay)
        CalendarSheetRow(stringResource(R.string.calendar_open_title), Icons.Outlined.Info, onClick = onOpen)
    }
}

// ── Phone and tablet ───────────────────────────────────────────────────────

@Composable
private fun CalendarUpcomingList(
    state: ReleaseCalendarUiState,
    agenda: CalendarAgenda,
    reminders: CalendarReminders,
    text: CalendarUpcomingText,
    airingsOf: (CalendarCard) -> List<CalendarTvAiring>,
    tv: CalendarTvActions?,
    actions: CalendarUpcomingActions,
    onToggleReminder: (CalendarCard) -> Unit,
    onOptions: (CalendarCard) -> Unit,
    onTv: (CalendarCard) -> Unit,
    modifier: Modifier,
) {
    val soon = remember(agenda) { agenda.days.takeWhile { it.date <= state.today.plusDays(7) }.flatMap { day -> day.cards.flatMap { it.releases } } }
    LaunchedEffect(soon, tv != null) { if (soon.isNotEmpty()) tv?.lookup?.invoke(soon) }
    val bottom = maxOf(LocalBottomBarInset.current, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    BoxWithConstraints(modifier.fillMaxSize()) {
        val pictureWidth = (maxWidth * 0.42f).coerceIn(136.dp, 232.dp)
        LazyColumn(Modifier.fillMaxSize().testTag("calendar-upcoming"), contentPadding = PaddingValues(bottom = bottom + 20.dp)) {
            fun section(key: String, title: String, note: String?, cards: List<CalendarCard>, withDate: Boolean = false) {
                if (cards.isEmpty()) return
                item(key = "heading-$key", contentType = "CalendarUpcomingHeading") {
                    Row(Modifier.padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.alignByBaseline())
                        note?.let { Text(it, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.alignByBaseline()) }
                    }
                }
                items(cards.size, key = { cards[it].key }, contentType = { "CalendarUpcomingItem" }) { index ->
                    val card = cards[index]
                    CalendarUpcomingItem(card, text, withDate, reminders.isFollowed(card.media), airingsOf(card), tv?.remindedIds.orEmpty(),
                        state, pictureWidth, actions, onToggleReminder, onOptions, onTv)
                }
            }
            section("now", text.outNow, text.notWatchedYet, agenda.outNow)
            agenda.days.forEach { day -> section(day.date.toString(), text.day(day.date), text.date(day.date), day.cards) }
            section("later", text.filmsLater, null, agenda.laterFilms, withDate = true)
            if (state.selectedIncomplete && !state.isLoading) item(key = "retry", contentType = "CalendarUpcomingRetry") {
                CalendarPill(tr("Some release details unavailable") + " · " + tr("Retry"), selected = false, onClick = actions.retry,
                    modifier = Modifier.padding(top = 14.dp).testTag("calendar-retry"))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarUpcomingItem(card: CalendarCard, text: CalendarUpcomingText, withDate: Boolean, followed: Boolean,
    airings: List<CalendarTvAiring>, remindedIds: Set<String>, state: ReleaseCalendarUiState, pictureWidth: Dp,
    actions: CalendarUpcomingActions, onToggleReminder: (CalendarCard) -> Unit, onOptions: (CalendarCard) -> Unit,
    onTv: (CalendarCard) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(CardCornerRadius))
        .combinedClickable(onLongClick = { onOptions(card) }) { actions.open(card.lead) }
        .testTag("calendar-card-${card.key}"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(pictureWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(CardCornerRadius)).background(Color.White.copy(alpha = 0.06f))) {
            CalendarCardArtwork(card, text, followed, pictureWidth * 0.6f, 32.dp)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(card.media.title, color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(text.subtitle(card, withDate), color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            // "Out now, not watched yet" is already the heading.
            text.badge(card)?.takeUnless { it == text.notWatched }?.let { CalendarBadge(it, background = Color.White.copy(alpha = 0.14f)) }
            if (airings.isNotEmpty()) CalendarOnTvPill(airings, remindedIds, state.timezone, appLocale(LocalAppLanguage.current), true,
                onClick = { onTv(card) })
        }
        if (card.outNow) Box(Modifier.size(48.dp).clip(CircleShape).clickable { actions.play(card.lead) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, stringResource(R.string.play), tint = Color.Black,
                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White).padding(6.dp))
        } else Box(Modifier.size(48.dp).clip(CircleShape).clickable { onToggleReminder(card) }.testTag("calendar-bell-${card.key}"),
            contentAlignment = Alignment.Center) {
            Icon(if (followed) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                stringResource(if (followed) R.string.calendar_tv_reminder_on else R.string.calendar_tv_remind),
                tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}
