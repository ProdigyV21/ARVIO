package com.arflix.tv.ui.screens.tv.live

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.repository.ChannelLogoDirectory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The two vertical lines the whole page keeps to, and the sizes that follow from them. */
internal object LiveGuideDims {
    val Left = 28.dp
    val ColumnWidth = 212.dp
    val TextLeft = 252.dp
    /** Clear of the top bar. More than this costs a whole row. */
    val Top = 5.dp
    val PreviewHeight = 119.dp
    val HeaderHeight = 31.dp
    val RowHeight = 36.dp
    val MenuWidth = 280.dp
    /** From the top of the page (under the top bar) to the first row. */
    val AboveRows = Top + PreviewHeight + 9.dp + HeaderHeight
}

/** What the guide page needs from the player's side of the screen. */
internal class LiveGuidePlayer(
    val exoPlayer: ExoPlayer,
    val channel: EnrichedChannel?,
    val active: Boolean,
    val status: () -> LivePreviewStatus,
)

/**
 * The TV page: preview and channels on the left line, text and programmes on the right one.
 * Only [GuideSurface] takes the cursor.
 */
@Composable
internal fun LiveGuidePage(
    state: GuideSurfaceState,
    channels: List<EnrichedChannel>,
    listKey: String,
    title: String,
    now: Long,
    nowNext: Map<String, IptvNowNext>,
    indexedNowNext: Map<String, IptvNowNext>,
    favorites: Set<String>,
    remindedIds: Set<String>,
    loadingIds: Set<String>,
    attemptedIds: Set<String>,
    hasGuideSource: Boolean,
    awaitsChannels: Boolean,
    playingId: String?,
    selectedId: String?,
    player: LiveGuidePlayer,
    actions: GuideActions,
    rowCount: Int?,
    focusSignal: Int,
    focusChannelId: String?,
    active: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var selection by remember { mutableStateOf<GuideSelection?>(null) }
    val currentActions by rememberUpdatedState(actions)
    val surfaceActions = remember {
        GuideActions(
            onSelection = { next, byViewer ->
                selection = next
                currentActions.onSelection(next, byViewer)
            },
            onSelect = { currentActions.onSelect(it) },
            onMenu = { channel, held -> currentActions.onMenu(channel, held) },
            onOpenCategories = { currentActions.onOpenCategories() },
            onExitUp = { currentActions.onExitUp() },
            onVisibleRows = { first, last -> currentActions.onVisibleRows(first, last) },
        )
    }
    val guideOf = remember(nowNext, indexedNowNext, now) {
        // Asked for every row on every frame, and a merge makes a new object.
        val merged = HashMap<String, IptvNowNext?>()
        val lookup: (EnrichedChannel) -> IptvNowNext? = { channel ->
            if (channel.id in merged) merged[channel.id]
            else mergeGuideSlices(nowNext[channel.id], indexedNowNext[channel.id], now).also { merged[channel.id] = it }
        }
        lookup
    }
    // Channels are asked for in turn. After this long, one that was never asked has no guide either.
    val opening by produceState(true, listKey) { value = true; delay(30_000L); value = false }
    // A slow provider takes longer than that for the guide itself; one that never answers does not count.
    val patient by produceState(true) { delay(180_000L); value = false }
    // One channel can be asked for before the guide itself is in; "none" says nothing then.
    val guideIsIn = remember(nowNext, indexedNowNext) {
        sequenceOf(nowNext, indexedNowNext).any { guides -> guides.values.any { it.now != null || it.next != null || it.upcoming.isNotEmpty() } }
    }
    val isLoading = remember(loadingIds, attemptedIds, hasGuideSource, opening, patient, guideIsIn) {
        { channel: EnrichedChannel ->
            channel.id in loadingIds || hasGuideSource && (if (guideIsIn) opening && channel.id !in attemptedIds else patient) &&
                (!channel.source.epgId.isNullOrBlank() || !channel.source.tvgName.isNullOrBlank())
        }
    }
    val content = remember(channels, listKey, now, guideOf, favorites, remindedIds, isLoading, playingId) {
        GuideContent(channels, listKey, now, guideOf, favorites, remindedIds, isLoading, playingId)
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(top = LiveGuideDims.Top).fillMaxWidth().height(LiveGuideDims.PreviewHeight).padding(start = LiveGuideDims.Left)) {
            GuidePreview(player)
            Spacer(Modifier.width(LiveGuideDims.TextLeft - LiveGuideDims.Left - LiveGuideDims.ColumnWidth))
            GuideInfo({ selection }, now, Modifier.weight(1f).padding(end = 28.dp))
        }
        Spacer(Modifier.height(LiveGuideDims.AboveRows - LiveGuideDims.Top - LiveGuideDims.PreviewHeight - LiveGuideDims.HeaderHeight))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            GuideSurface(
                state = state,
                content = content,
                selectedChannelId = selectedId,
                title = title,
                strings = rememberGuideStrings(),
                logos = rememberGuideLogos(),
                actions = surfaceActions,
                metrics = guideMetrics(rowCount),
                focusSignal = focusSignal,
                focusChannelId = focusChannelId,
                active = active,
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxSize(),
            )
            if (channels.isEmpty()) EmptyGroup(awaitsChannels, Modifier.align(Alignment.Center))
        }
    }
}

/** A list that is still being read looks the same as an empty one for a moment; wait before saying so. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EmptyGroup(awaitsChannels: Boolean, modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    // A source that never answers does not stay "loading".
    var patient by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1_500L)
        shown = true
        delay(60_000L)
        patient = false
    }
    val text = if (awaitsChannels && patient) R.string.loading else R.string.live_empty_no_channels_category
    if (shown) Text(stringResource(text), color = GuideColors.Time,
        fontFamily = LiveFontFamily, fontSize = 14.sp, modifier = modifier)
}

@Composable
private fun guideMetrics(rowCount: Int?): GuideMetrics {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val rowHeight = remember(screenHeight, rowCount) {
        if (rowCount == null || rowCount <= 0) LiveGuideDims.RowHeight
        // The chosen number fits with the top bar on screen; without it there is room for more.
        else ((screenHeight - (LiveDims.ContentTopInset + LiveGuideDims.AboveRows).value - 12f) / rowCount).coerceIn(28f, 60f).dp
    }
    return remember(rowHeight) {
        GuideMetrics(rowHeight, LiveGuideDims.Left, LiveGuideDims.ColumnWidth, LiveGuideDims.TextLeft,
            LiveGuideDims.HeaderHeight, LiveDims.EpgPxPerMinute.dp, LiveGuideDims.Left)
    }
}

@Composable
private fun rememberGuideStrings(): GuideStrings {
    val noGuide = stringResource(R.string.live_guide_none)
    val loading = stringResource(R.string.live_placeholder_loading_guide)
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    return remember(noGuide, loading, locale) {
        val format = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
        var day = Long.MIN_VALUE
        var label = ""
        GuideStrings(noGuide, loading) { millis ->
            // Asked on every frame, and it changes once a day.
            val halfHour = guideHalfHour(millis)
            if (halfHour != day) {
                day = halfHour
                label = format.format(Date(millis))
            }
            label
        }
    }
}

@Composable
private fun rememberGuideLogos(): GuideLogos {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val logos = remember(context, density) {
        with(density) { GuideLogos(context, scope, 43.dp.roundToPx(), 24.dp.roundToPx()) }
    }
    val directory by remember(context) { ChannelLogoDirectory.fallbackEnabled(context) }.collectAsState()
    LaunchedEffect(logos, directory) { logos.retryMissing() }
    return logos
}

/** The channel that plays, with its name: the text beside it is about the cursor, not about this. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuidePreview(player: LiveGuidePlayer) {
    Box(
        Modifier.width(LiveGuideDims.ColumnWidth).height(LiveGuideDims.PreviewHeight)
            // The video is a window of its own under this one and cannot be clipped, so its corners are covered.
            .drawWithContent {
                drawContent()
                val corner = CornerRadius(6.dp.toPx())
                drawPath(Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(size.toRect().inflate(1f))
                    addRoundRect(RoundRect(size.toRect(), corner))
                }, LiveColors.Bg)
            },
    ) {
        GuidePreviewVideo(player.exoPlayer, player.channel, player.active, player.status)
        player.channel?.let { channel ->
            Text(
                stringResource(R.string.live_guide_watching, remember(channel.name) { guideName(channel.name).text }),
                color = GuideColors.Text, fontFamily = LiveFontFamily, fontSize = 9.5.sp, lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(4.dp))
                    .background(LiveColors.Bg.copy(alpha = 0.78f)).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

/** What the cursor is on. While the cursor is still moving fast the text waits for it to rest. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideInfo(selection: () -> GuideSelection?, now: Long, modifier: Modifier) {
    var shown by remember { mutableStateOf<GuideSelection?>(null) }
    LaunchedEffect(Unit) {
        var last = 0L
        snapshotFlow(selection).collectLatest { next ->
            val at = android.os.SystemClock.uptimeMillis()
            val fast = at - last < 180L
            last = at
            if (fast) delay(110L)
            shown = next
        }
    }
    val current = shown ?: return
    val program = current.program
    val name = remember(current.channel.name) { guideName(current.channel.name).text }
    val clock = remember { GuideClock() }
    Column(modifier) {
        Text(if (program == null) stringResource(R.string.live_badge_live) else name,
            color = GuideColors.Time, fontFamily = LiveFontFamily, fontSize = 12.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(program?.title ?: name, color = GuideColors.Text, fontFamily = LiveFontFamily, fontSize = 23.sp, lineHeight = 28.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp, bottom = 4.dp).testTag("live-programme-title"))
        if (program == null) {
            Text(stringResource(if (current.loading) R.string.live_placeholder_loading_guide else R.string.live_guide_none_long), color = GuideColors.Time, fontFamily = LiveFontFamily,
                fontSize = 12.5.sp, lineHeight = 17.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val moment = programmeStartsInLabel(program, now) ?: guideMinutesLeft(program.endUtcMillis - now)
            Text(listOfNotNull(clock.range(program.startUtcMillis, program.endUtcMillis), moment).joinToString("  ·  "),
                color = GuideColors.Text.copy(alpha = 0.86f), fontFamily = LiveFontFamily, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        }
        program.description?.takeIf { it.isNotBlank() }?.let {
            Text(it.trim(), color = GuideColors.Time, fontFamily = LiveFontFamily, fontSize = 12.5.sp, lineHeight = 17.5.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp).widthIn(max = 580.dp))
        }
    }
}

@Composable
private fun guideMinutesLeft(leftMs: Long): String? {
    if (leftMs <= 0L) return null
    val minutes = ((leftMs + GuideMinuteMs - 1) / GuideMinuteMs).toInt()
    return if (minutes < 60) stringResource(R.string.live_player_minutes_left, minutes)
    else stringResource(R.string.live_player_hours_left, minutes / 60, minutes % 60)
}
