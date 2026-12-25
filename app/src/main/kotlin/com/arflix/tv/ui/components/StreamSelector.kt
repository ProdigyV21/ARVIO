package com.arflix.tv.ui.components

import com.arflix.tv.ui.focus.TvPivotScroll


import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import com.arflix.tv.ui.theme.appBackgroundDark
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.repository.YouTubeCollection
import com.arflix.tv.data.usenet.UsenetRepository
import com.arflix.tv.data.repository.isAddonNoticeRow
import com.arflix.tv.data.model.RecentPlayedSource
import com.arflix.tv.data.model.findRecentSourceMatch
import com.arflix.tv.data.model.isDirectStreamUrl
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.FormatCyan
import com.arflix.tv.ui.theme.FormatDolbyVision
import com.arflix.tv.ui.theme.AccentGreen as ThemeGreen
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import java.util.Locale
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.data.repository.effectiveSettingsDataStore
import com.arflix.tv.util.addonStreamDetailsKey
import com.arflix.tv.util.profilesDataStore

// OLED source picker colors. Keep these deliberately monochrome so the sheet
// feels like the rest of ARVIO instead of a separate dashboard.
private val OledPanel = Color.White.copy(alpha = 0.055f)
private val OledPanelStrong = Color.White.copy(alpha = 0.095f)
private val OledBorder = Color.White.copy(alpha = 0.16f)
private val OledMutedBorder = Color.White.copy(alpha = 0.08f)
private val OledMutedText = Color.White.copy(alpha = 0.58f)
private val GlassWhite = OledPanel
private val GlassBorder = OledBorder
private val GlassHighlight = OledPanelStrong
private val AccentGreen = Color.White
private val AccentBlue = Color.White
private val AccentPurple = Color.White.copy(alpha = 0.86f)
private val AccentGold = Color.White

internal data class SourceAddonTab(
    val id: String,
    val label: String,
)

internal fun buildSourceAddonTabs(
    streams: List<StreamSource>,
    addonOrderedIds: List<String>,
): List<SourceAddonTab> {
    val baseNameById = LinkedHashMap<String, String>()
    streams.forEach { stream ->
        val baseName = stream.addonName
            .split(" - ")
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { stream.addonName.ifBlank { "Addon" } }
        baseNameById.putIfAbsent(sourceTabId(stream), baseName)
    }

    val nameCounts = baseNameById.values
        .groupingBy { it.lowercase(Locale.ROOT) }
        .eachCount()
    val usedLabels = mutableSetOf<String>()
    val tabs = baseNameById.map { (id, baseName) ->
        val candidate = if ((nameCounts[baseName.lowercase(Locale.ROOT)] ?: 0) > 1) {
            val suffix = id.takeLast(4).uppercase(Locale.ROOT).ifBlank { "ADDON" }
            "$baseName #$suffix"
        } else {
            baseName
        }
        var label = candidate
        var occurrence = 2
        while (!usedLabels.add(label.lowercase(Locale.ROOT))) {
            label = "$candidate ($occurrence)"
            occurrence += 1
        }
        SourceAddonTab(id = id, label = label)
    }

    return if (addonOrderedIds.isEmpty()) {
        tabs
    } else {
        tabs.sortedBy { tab ->
            val position = addonOrderedIds.indexOfFirst {
                tab.id.contains(it) || it.contains(tab.id)
            }
            if (position >= 0) position else Int.MAX_VALUE
        }
    }
}

internal fun sourceAddonTabKeys(tabs: List<SourceAddonTab>): List<String> =
    listOf("source_addon:all") + tabs.map { tab -> "source_addon:id:${tab.id}" }

internal fun sourceStreamRowKey(stream: StreamSource, occurrence: Int): String {
    val identity = listOf(sourceTabId(stream), stream.url.orEmpty(), stream.infoHash.orEmpty(),
        stream.fileIdx?.toString().orEmpty(), stream.source)
        .joinToString("") { "${it.length}:$it" }
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
    val hex = buildString(digest.size * 2) {
        val digits = "0123456789abcdef"
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(digits[value ushr 4])
            append(digits[value and 0xf])
        }
    }
    return "source_stream:$hex:$occurrence"
}

internal fun sourceStreamRowKeys(streams: List<StreamSource>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return streams.map { stream ->
        val identity = sourceStreamRowKey(stream, 0)
        val occurrence = occurrences.getOrDefault(identity, 0)
        occurrences[identity] = occurrence + 1
        if (occurrence == 0) identity else "${identity.removeSuffix(":0")}:$occurrence"
    }
}

internal fun sourceFocusScrollDelta(
    offset: Int, size: Int, viewportStart: Int, viewportEnd: Int, edgePadding: Int
): Int {
    val top = viewportStart + edgePadding
    val bottom = viewportEnd - edgePadding
    if (bottom <= top) return 0
    return when {
        size > bottom - top -> offset - top
        offset < top -> offset - top
        offset + size > bottom -> offset + size - bottom
        else -> 0
    }
}

/**
 * Follow measured row bounds, not a guessed number of rows. Release names and
 * badges wrap, so whole-item jumps skip unequal distances and flash on repeats.
 */
private suspend fun LazyListState.scrollToKeepFocusVisible(focusedIndex: Int, itemCount: Int, edgePadding: Int) {
    if (itemCount == 0) return
    val target = focusedIndex.coerceIn(0, itemCount - 1)
    val layout = snapshotFlow { layoutInfo }.first {
        it.totalItemsCount == itemCount && it.visibleItemsInfo.isNotEmpty()
    }
    val item = layout.visibleItemsInfo.firstOrNull { it.index == target }
    if (item == null) {
        animateScrollToItem(target, -edgePadding)
    } else {
        val delta = sourceFocusScrollDelta(item.offset, item.size,
            layout.viewportStartOffset, layout.viewportEndOffset, edgePadding)
        if (delta != 0) {
            animateScrollBy(delta.toFloat(), tween(120, easing = FastOutSlowInEasing))
        }
    }
}

/**
 * Modern glassy stream source selector - compact and sleek
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun StreamSelector(
    isVisible: Boolean,
    streams: List<StreamSource>,
    selectedStream: StreamSource?,
    recentSource: RecentPlayedSource? = null,
    isLoading: Boolean = false,
    title: String = "",
    subtitle: String = "",
    hasStreamingAddons: Boolean = true,
    addonOrderedIds: List<String> = emptyList(),
    completedAddons: Int = 0,
    totalAddons: Int = 0,
    streamSearchStartTime: Long = 0L,
    pluginScrapersLoading: Boolean = false,
    loadingPluginNames: Set<String> = emptySet(),
    // The profile's audio language as a short code ("de"); null falls back to the app language.
    preferredAudioLanguage: String? = null,
    // The film or show title; its words never count as a source language ("The Italian Job").
    mediaTitle: String = title,
    onFocusedStream: (StreamSource) -> Unit = {},
    onSelect: (StreamSource) -> Unit = {},
    onClose: () -> Unit = {}
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val showAddonStreamDetails = if (isMobile) false else rememberAddonStreamDetails()
    val isRtlLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    val progressAnimatable = remember { Animatable(0f) }
    val exitOffsetAnimatable = remember { Animatable(0f) }
    val exitAlphaAnimatable = remember { Animatable(1f) }
    var isPredictiveBackActive by remember { mutableStateOf(false) }
    var isPredictiveBackCommitted by remember { mutableStateOf(false) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val targetY = screenHeightPx

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            isPredictiveBackActive = false
            progressAnimatable.snapTo(0f)
        } else {
            isPredictiveBackActive = false
            isPredictiveBackCommitted = false
            progressAnimatable.snapTo(0f)
            exitOffsetAnimatable.snapTo(0f)
            exitAlphaAnimatable.snapTo(1f)
        }
    }

    if (isMobile) {
        PredictiveBackHandler(enabled = isVisible) { progressFlow ->
            try {
                isPredictiveBackActive = true
                isPredictiveBackCommitted = false
                progressFlow.collect { backEvent ->
                    swipeEdge = backEvent.swipeEdge
                    progressAnimatable.snapTo(backEvent.progress)
                }
                // Gesture committed!
                // Smoothly glide off-screen downwards and fade out BEFORE calling onClose(),
                // so the modal never snaps back to full size / sticks to the top!
                coroutineScope {
                    launch {
                        exitOffsetAnimatable.animateTo(
                            targetValue = targetY,
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        )
                    }
                    launch {
                        exitAlphaAnimatable.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        )
                    }
                    launch {
                        progressAnimatable.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        )
                    }
                }
                isPredictiveBackCommitted = true
                onClose()
            } catch (e: CancellationException) {
                // Cancelled gesture: spring smoothly back
                withContext(NonCancellable) {
                    try {
                        progressAnimatable.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    } finally {
                        isPredictiveBackActive = false
                        isPredictiveBackCommitted = false
                        exitOffsetAnimatable.snapTo(0f)
                        exitAlphaAnimatable.snapTo(1f)
                    }
                }
            } finally {
                isPredictiveBackActive = false
                progressAnimatable.snapTo(0f)
                if (!isPredictiveBackCommitted) {
                    exitOffsetAnimatable.snapTo(0f)
                    exitAlphaAnimatable.snapTo(1f)
                }
            }
        }
    } else {
        BackHandler(enabled = isVisible) {
            onClose()
        }
    }

    // Focus is a row position, not a particular source: while results keep arriving it stays on
    // the same row (the top one when the picker opens). Following the focused source instead made
    // focus ride a row down the list as results were inserted above it.
    var focusedStreamIndex by remember { mutableIntStateOf(0) }
    fun resetStreamFocus() {
        focusedStreamIndex = 0
    }
    var focusedTabIndex by remember { mutableIntStateOf(0) }
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var focusedFilterIndex by remember { mutableIntStateOf(0) }
    var selectedFilterIndex by remember { mutableIntStateOf(0) }
    var focusZone by remember { mutableStateOf("streams") } // "streams" or "addons"
    val listState = rememberLazyListState()
    val addonListState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val pluginPrefix = stringResource(R.string.plugin_prefix)

    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(streamSearchStartTime) {
        if (streamSearchStartTime > 0L) {
            elapsedSeconds = 0
            while (true) {
                kotlinx.coroutines.delay(1000L)
                elapsedSeconds = ((System.currentTimeMillis() - streamSearchStartTime) / 1000).toInt()
            }
        }
    }

    // Request focus when visible
    LaunchedEffect(isVisible) {
        if (isVisible) {
            resetStreamFocus()
            focusedTabIndex = 0
            selectedTabIndex = 0
            focusedFilterIndex = 0
            selectedFilterIndex = 0
            focusZone = "streams"
            if (!isMobile) {
                kotlinx.coroutines.delay(50)
                runCatching { focusRequester.requestFocus() }
            } else {
                runCatching { focusRequester.requestFocus() }
            }
        }
    }

    data class SourceFilter(val label: String)
    val sourceFilters = remember { listOf(SourceFilter("All")) }

    // Build addon tabs using addonId so multiple instances of the same addon are shown separately.
    val addonTabs = remember(streams, addonOrderedIds) {
        buildSourceAddonTabs(streams.filterNot(::isAddSourceRow), addonOrderedIds)
    }

    // Tab labels: "All sources" + addon labels
    val allSourcesLabel = stringResource(R.string.stream_tab_all_sources)
    val tabLabels = remember(addonTabs, allSourcesLabel) {
        listOf(allSourcesLabel) + addonTabs.map { it.label }
    }
    val tabKeys = remember(addonTabs) {
        sourceAddonTabKeys(addonTabs)
    }

    // The source this title was last really watched from leads the list whatever the sort
    // says, so picking up where you left off is the first row.
    val recentStream = remember(streams, recentSource) {
        findRecentSourceMatch(streams, recentSource)
    }

    val sourceCount = remember(streams) { countSources(streams) }
    val unknownSourceLabel = stringResource(R.string.stream_unknown_source)
    val badgeLanguage = preferredAudioLanguage ?: configuration.locales[0]?.language
    val presentations = remember(streams, unknownSourceLabel, badgeLanguage, mediaTitle) {
        streams.map { presentSource(it, unknownSourceLabel, badgeLanguage, mediaTitle) }
    }

    // Source ordering follows user addon order first. Within each addon, show the
    // largest files first, then the highest resolution/release quality.
    val addonOrder = remember(addonTabs, addonOrderedIds) {
        if (addonOrderedIds.isNotEmpty()) {
            // Use the user's configured addon order: map each stream's addonId to its
            // position in the user's installed-addons list.
            addonTabs.associate { tab ->
                val pos = addonOrderedIds.indexOfFirst { tab.id.contains(it) || it.contains(tab.id) }
                tab.id to if (pos >= 0) pos else Int.MAX_VALUE
            }
        } else {
            addonTabs.mapIndexed { index, tab -> tab.id to index }.toMap()
        }
    }
    // Addon order first so "All Sources" groups by the user's installed-addon order.
    // Within each addon, best quality floats up (resolution → release → size) — EXCEPT
    // aggregator addons (AIOStreams): they sort server-side per the user's own web config, so
    // their streams keep arrival order (same exemption as in the player's source list;
    // re-sorting here silently overrode the user's configured order in the source menu).
    val orderedPresentations = remember(presentations, addonOrder, recentStream) {
        val qualityOrder = compareByDescending<IndexedValue<SourcePresentation>> { it.value.resolutionScore }
            .thenByDescending { it.value.releaseScore }
            .thenByDescending { it.value.sizeBytes }
            .thenBy { it.value.title.lowercase() }
        val sorted = presentations.withIndex()
            .sortedWith(
                // Addon messages ("⚠️ Comet …") go last, so focus never opens on a row that can't play.
                compareBy<IndexedValue<SourcePresentation>> { isAddonNoticeRow(it.value.stream) }
                    .thenBy { !isAddSourceRow(it.value.stream) }
                    .thenBy { addonOrder[sourceTabId(it.value.stream)] ?: Int.MAX_VALUE }
                    // "Search ..." rows (Telegram, YouTube, IPTV playlist) end their addon's group:
                    // a source they found must sit above them, where focus lands.
                    .thenBy { isSearchActionRow(it.value.stream) }
                    // Two addons can share a position; keep the comparison consistent between them.
                    .thenBy { keepsOwnStreamOrder(it.value.stream) }
                    .then { a, b ->
                    if (keepsOwnStreamOrder(a.value.stream) && keepsOwnStreamOrder(b.value.stream)) {
                        a.index.compareTo(b.index)
                    } else {
                        qualityOrder.compare(a, b)
                    }
                }
            )
            .map { it.value }
        val recentIndex = sorted.indexOfFirst { it.stream === recentStream }
        if (recentIndex > 0) {
            listOf(sorted[recentIndex]) + sorted.filterIndexed { index, _ -> index != recentIndex }
        } else {
            sorted
        }
    }

    // Filter streams by selected tab
    val filteredPresentations = remember(
        orderedPresentations,
        selectedTabIndex,
        selectedFilterIndex,
        addonTabs
    ) {
        val selectedFilter = sourceFilters.getOrNull(selectedFilterIndex)?.label ?: "All"
        val addonFiltered = if (selectedTabIndex == 0) {
            orderedPresentations
        } else {
            val selectedAddonId = addonTabs.getOrNull(selectedTabIndex - 1)?.id ?: ""
            orderedPresentations.filter {
                sourceTabId(it.stream) == selectedAddonId
            }
        }
        addonFiltered.filter { sourceFilterMatches(it, selectedFilter) }
    }

    // Group streams by addon for display
    val groupedStreams = remember(filteredPresentations) {
        val labelById = addonTabs.associateBy({ it.id }, { it.label })
        filteredPresentations.groupBy {
            val tabId = sourceTabId(it.stream)
            labelById[tabId] ?: it.addonLabel
        }
    }

    // Flatten for navigation
    val flatPresentations = filteredPresentations
    val flatStreams = remember(flatPresentations) { flatPresentations.map { it.stream } }
    val streamKeys = remember(flatStreams) { sourceStreamRowKeys(flatStreams) }
    fun currentStreamFocusIndex(): Int =
        focusedStreamIndex.coerceIn(0, (flatStreams.size - 1).coerceAtLeast(0))
    val focusedIndex = currentStreamFocusIndex()
    fun focusStream(index: Int) {
        focusedStreamIndex = index
    }
    val edgePadding = with(density) { 22.dp.roundToPx() }
    val focusedRowSize by remember(focusedIndex, showAddonStreamDetails) {
        derivedStateOf {
            if (showAddonStreamDetails) listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == focusedIndex }?.size else null
        }
    }

    // Keep D-pad movement calm: only scroll when focus moves past the visible buffer.
    // Expanded descriptions are measured a frame after focus moves; recheck their new bounds.
    LaunchedEffect(isVisible, focusedIndex, streamKeys, selectedTabIndex, showAddonStreamDetails, focusZone, focusedRowSize) {
        if (isVisible && !isMobile) {
            listState.scrollToKeepFocusVisible(focusedIndex, flatStreams.size, edgePadding)
        }
    }

    // Same buffered-scroll behavior for the addon rail's focus highlight.
    LaunchedEffect(isVisible, focusedTabIndex, tabKeys) {
        if (isVisible && !isMobile) {
            addonListState.scrollToKeepFocusVisible(focusedTabIndex, tabLabels.size, edgePadding)
        }
    }

    val focusedStream = flatStreams.getOrNull(focusedIndex)
    val renderedTabIndex = selectedTabIndex
    val focusedCallback by rememberUpdatedState(onFocusedStream)
    LaunchedEffect(isVisible, focusZone, focusedStream, renderedTabIndex) {
        if (isVisible && focusZone == "streams" && selectedTabIndex == renderedTabIndex &&
            currentStreamFocusIndex() == focusedIndex) {
            focusedStream?.let { focusedCallback(it) }
        }
    }

    // Count stats
    val count4K = remember(streams) {
        streams.count {
            it.quality.contains("4K", ignoreCase = true) ||
            it.quality.contains("2160p", ignoreCase = true)
        }
    }
    val count1080 = remember(streams) {
        streams.count { it.quality.contains("1080p", ignoreCase = true) }
    }
    val backProgress = progressAnimatable.value
    val modalScale = if (isPredictiveBackActive) (1f - (backProgress * 0.10f)) else 1f
    val cornerRadius = if (isPredictiveBackActive) (backProgress * 28).dp else 0.dp
    val shadowElevation = if (isPredictiveBackActive) (backProgress * 16).dp else 0.dp
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    val maxShiftDp = 8.dp
    val modalXOffset = if (isPredictiveBackActive) (maxShiftDp * (direction * backProgress)) else 0.dp
    val effectiveAlpha = exitAlphaAnimatable.value * (if (isPredictiveBackActive) (1f - backProgress * 0.15f) else 1f)

    AnimatedVisibility(
        visible = isVisible,
        enter = if (isMobile) {
            fadeIn(tween(200)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it }
        } else {
            fadeIn(tween(200)) + slideInVertically(tween(300)) { it / 4 }
        },
        exit = if (isPredictiveBackCommitted) {
            ExitTransition.None
        } else if (isMobile) {
            fadeOut(tween(250, easing = FastOutSlowInEasing)) + slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it }
        } else {
            fadeOut(tween(220, easing = FastOutSlowInEasing)) + slideOutVertically(tween(250, easing = FastOutSlowInEasing)) { it / 4 }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isMobile) {
                        if (!isVisible && isPredictiveBackCommitted) {
                            Color.Transparent
                        } else {
                            Color.Black.copy(
                                alpha = (0.75f * (1f - (if (isPredictiveBackActive) backProgress * 0.35f else 0f)) * exitAlphaAnimatable.value)
                                    .coerceIn(0f, 0.75f)
                            )
                        }
                    } else {
                        Color.Black
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .graphicsLayer {
                        if (isMobile) {
                            if (!isVisible && isPredictiveBackCommitted) {
                                alpha = 0f
                                translationY = targetY
                            } else if (isPredictiveBackActive) {
                                scaleX = modalScale
                                scaleY = modalScale
                                translationX = modalXOffset.toPx()
                                translationY = exitOffsetAnimatable.value
                                alpha = effectiveAlpha
                                shape = RoundedCornerShape(cornerRadius)
                                clip = cornerRadius > 0.dp
                                this.shadowElevation = shadowElevation.toPx()
                            }
                        }
                    }
                    .background(
                        if (isMobile) {
                            appBackgroundDark()
                        } else {
                            Color.Transparent
                        }
                    )
                    .onPreviewKeyEvent { event ->
                    val isSelect = event.key == Key.Enter || event.key == Key.DirectionCenter
                    if (isSelect && (event.type == KeyEventType.KeyUp || event.nativeKeyEvent.repeatCount > 0)) {
                        return@onPreviewKeyEvent true
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        val isRtl = isRtlLayoutDirection
                        val actualKey = event.key
                        val logicalKey = if (isRtl) {
                            when (actualKey) {
                                Key.DirectionLeft -> Key.DirectionRight
                                Key.DirectionRight -> Key.DirectionLeft
                                else -> actualKey
                            }
                        } else actualKey
                        // Repeated key events can arrive before recomposition. Read the
                        // current focus state, not the previous frame's derived index.
                        val navigationIndex = currentStreamFocusIndex()

                        when (logicalKey) {
                            Key.Back, Key.Escape -> {
                                onClose()
                                true
                            }
                            Key.DirectionUp -> {
                                if (focusZone == "addons") {
                                    if (focusedTabIndex > 0) {
                                        focusedTabIndex--
                                        selectedTabIndex = focusedTabIndex  // Immediately filter on focus
                                        resetStreamFocus()
                                    }
                                } else {
                                    if (navigationIndex > 0) {
                                        focusStream(navigationIndex - 1)
                                    }
                                }
                                true
                            }
                            Key.DirectionDown -> {
                                if (focusZone == "addons") {
                                    if (focusedTabIndex < tabLabels.size - 1) {
                                        focusedTabIndex++
                                        selectedTabIndex = focusedTabIndex  // Immediately filter on focus
                                        resetStreamFocus()
                                    }
                                } else {
                                    if (navigationIndex < flatStreams.size - 1) focusStream(navigationIndex + 1)
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                when {
                                    focusZone == "addons" -> {
                                        focusZone = "streams"
                                        focusStream(navigationIndex)
                                    }
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                when {
                                    focusZone == "streams" && tabLabels.size > 1 -> {
                                        focusZone = "addons"
                                        focusedTabIndex = selectedTabIndex
                                    }
                                }
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (focusZone == "addons") {
                                    // Tab already selected on focus, just move to streams
                                    focusZone = "streams"
                                    resetStreamFocus()
                                } else {
                                    flatStreams.getOrNull(navigationIndex)?.let { stream ->
                                        onSelect(stream)
                                    }
                                }
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                    .focusable()
        ) {
            if (!isMobile) {
                OledSourceSelectorTv(
                    showAddonStreamDetails = showAddonStreamDetails,
                    title = title,
                    subtitle = subtitle,
                    streams = streams,
                    sourceCount = sourceCount,
                    flatPresentations = flatPresentations,
                    streamKeys = streamKeys,
                    selectedStream = selectedStream,
                    recentStream = recentStream,
                    sourceFilters = sourceFilters.map { it.label },
                    selectedFilterIndex = selectedFilterIndex,
                    focusedFilterIndex = focusedFilterIndex,
                    filterFocused = false,
                    tabLabels = tabLabels,
                    tabKeys = tabKeys,
                    selectedTabIndex = selectedTabIndex,
                    focusedTabIndex = focusedTabIndex,
                    addonRailFocused = focusZone == "addons",
                    listState = listState,
                    addonListState = addonListState,
                    focusedIndex = focusedIndex,
                    streamsFocused = focusZone == "streams",
                    count4K = count4K,
                    count1080 = count1080,
                    isLoading = isLoading,
                    hasStreamingAddons = hasStreamingAddons,
                    completedAddons = completedAddons,
                    totalAddons = totalAddons,
                    elapsedSeconds = elapsedSeconds,
                    pluginScrapersLoading = pluginScrapersLoading,
                    loadingPluginNames = loadingPluginNames,
                    onFilterSelected = { index ->
                        selectedFilterIndex = index
                        focusedFilterIndex = index
                        resetStreamFocus()
                    },
                    onAddonSelected = { index ->
                        selectedTabIndex = index
                        focusedTabIndex = index
                        resetStreamFocus()
                    },
                    onSelect = onSelect
                )
            } else {
                // Mobile single-column layout
                val mobileListState = rememberLazyListState()

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 840.dp)
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    // Header row: title, count, close button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title.ifEmpty { stringResource(R.string.stream_title_select_source) },
                                style = ArflixTypography.body.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$sourceCount ${singularSourcesLabel(stringResource(R.string.sources_available), sourceCount)}",
                                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                color = TextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                                .clickable { onClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Horizontal scrollable tab row for addon filters
                    if (tabLabels.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tabLabels.forEachIndexed { index, label ->
                                val isSelected = index == selectedTabIndex
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isSelected) Pink.copy(alpha = 0.3f)
                                            else Color.White.copy(alpha = 0.08f)
                                        )
                                        .then(
                                            if (isSelected) Modifier.border(1.dp, Pink.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                            else Modifier.border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                                        )
                                        .clickable {
                                            selectedTabIndex = index
                                            resetStreamFocus()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isSelected) Pink else TextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Stream list or loading/empty states
                    if (streams.isEmpty()) {
                        val stillSearching = isLoading || (completedAddons < totalAddons && totalAddons > 0) || pluginScrapersLoading
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .background(GlassWhite, RoundedCornerShape(16.dp))
                                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                                    .padding(32.dp)
                            ) {
                                if (stillSearching) {
                                    LoadingIndicator(color = Pink, size = 40.dp)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = buildString {
                                            if (elapsedSeconds > 0) append("${elapsedSeconds}s \u2022 ")
                                            if (loadingPluginNames.isNotEmpty()) append(stringResource(R.string.plugins_loading, loadingPluginNames.joinToString(", ")))
                                            else if (pluginScrapersLoading) append(stringResource(R.string.plugins_loading, "..."))
                                            else if (totalAddons > 0) append(stringResource(R.string.stream_searching_addons, completedAddons, totalAddons))
                                            else append(stringResource(R.string.finding_sources))
                                        },
                                        style = ArflixTypography.body.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = TextSecondary
                                    )
                                } else {
                                    val iconColor = if (!hasStreamingAddons) Color(0xFF3B82F6) else TextSecondary.copy(alpha = 0.5f)
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(iconColor.copy(alpha = 0.1f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (!hasStreamingAddons) Icons.Default.Settings else Icons.Default.Cloud,
                                            contentDescription = null,
                                            tint = iconColor,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (!hasStreamingAddons) stringResource(R.string.stream_no_streaming_addons) else stringResource(R.string.stream_no_sources_found),
                                        style = ArflixTypography.body.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (!hasStreamingAddons)
                                            stringResource(R.string.stream_no_addons_hint)
                                        else
                                            stringResource(R.string.stream_try_adding_addons),
                                        style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                        color = TextSecondary.copy(alpha = 0.6f),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = mobileListState,
                            contentPadding = PaddingValues(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                                .arvioDpadFocusGroup()
                        ) {
                            items(flatPresentations.size, key = { streamKeys[it] }, contentType = { "StreamSelector.flatPresentations" }) { index ->
                                val presentation = flatPresentations[index]
                                MobileStreamCard(
                                    presentation = presentation,
                                    isSelected = isSelectedSource(presentation.stream, selectedStream),
                                    isRecent = presentation.stream === recentStream,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(presentation.stream)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OledSourceSelectorTv(
    showAddonStreamDetails: Boolean,
    title: String,
    subtitle: String,
    streams: List<StreamSource>,
    sourceCount: Int,
    flatPresentations: List<SourcePresentation>,
    streamKeys: List<String>,
    selectedStream: StreamSource?,
    recentStream: StreamSource?,
    sourceFilters: List<String>,
    selectedFilterIndex: Int,
    focusedFilterIndex: Int,
    filterFocused: Boolean,
    tabLabels: List<String>,
    tabKeys: List<String>,
    selectedTabIndex: Int,
    focusedTabIndex: Int,
    addonRailFocused: Boolean,
    listState: LazyListState,
    addonListState: LazyListState,
    focusedIndex: Int,
    streamsFocused: Boolean,
    count4K: Int,
    count1080: Int,
    isLoading: Boolean,
    hasStreamingAddons: Boolean,
    completedAddons: Int,
    totalAddons: Int,
    elapsedSeconds: Int = 0,
    pluginScrapersLoading: Boolean,
    loadingPluginNames: Set<String>,
    onFilterSelected: (Int) -> Unit,
    onAddonSelected: (Int) -> Unit,
    onSelect: (StreamSource) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 30.dp, top = 26.dp, end = 30.dp, bottom = 24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.032f), RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(start = 20.dp, top = 18.dp, end = 18.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sources),
                        style = ArflixTypography.body.copy(
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val stillSearchingMore = streams.isNotEmpty() &&
                            (isLoading || pluginScrapersLoading || (totalAddons > 0 && completedAddons < totalAddons))
                        if (stillSearchingMore) {
                            LoadingIndicator(color = OledMutedText, size = 13.dp, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = sourceStatusText(
                                sourceCount = sourceCount,
                                completedAddons = completedAddons,
                                totalAddons = totalAddons,
                                isLoading = isLoading,
                                elapsedSeconds = elapsedSeconds,
                                pluginScrapersLoading = pluginScrapersLoading
                            ),
                            style = ArflixTypography.caption.copy(fontSize = 13.sp),
                            color = OledMutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (title.isNotBlank()) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.width(360.dp)
                    ) {
                        Text(
                            text = title,
                            style = ArflixTypography.body.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = TextPrimary.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                color = OledMutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (sourceFilters.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sourceFilters.forEachIndexed { index, filter ->
                        SourceFilterChip(
                            text = filter,
                            isSelected = index == selectedFilterIndex,
                            isFocused = filterFocused && index == focusedFilterIndex,
                            onClick = { onFilterSelected(index) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }

            when {
                streams.isEmpty() -> SourceEmptyState(
                    isLoading = isLoading,
                    completedAddons = completedAddons,
                    totalAddons = totalAddons,
                    hasStreamingAddons = hasStreamingAddons,
                    elapsedSeconds = elapsedSeconds,
                    pluginScrapersLoading = pluginScrapersLoading,
                    loadingPluginNames = loadingPluginNames
                )
                flatPresentations.isEmpty() -> SourceEmptyState(
                    isLoading = false,
                    completedAddons = completedAddons,
                    totalAddons = totalAddons,
                    hasStreamingAddons = hasStreamingAddons,
                    message = stringResource(R.string.stream_no_sources_match)
                )
                else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val rowViewportHeight = (maxHeight - 44.dp).coerceAtLeast(0.dp)
                    TvPivotScroll { LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .arvioDpadFocusGroup()
                    ) {
                        flatPresentations.forEachIndexed { index, presentation ->
                            item(key = streamKeys[index], contentType = "StreamSelector.item") {
                                OledSourceRow(
                                    presentation = presentation,
                                    showAddonStreamDetails = showAddonStreamDetails,
                                    rowViewportHeight = rowViewportHeight,
                                    isFocused = streamsFocused && index == focusedIndex,
                                    isSelected = isSelectedSource(presentation.stream, selectedStream),
                                    isRecent = presentation.stream === recentStream,
                                    onClick = { onSelect(presentation.stream) }
                                )
                            }
                        }
                    } }

                    val canScrollUp by remember { derivedStateOf { listState.canScrollBackward } }
                    val canScrollDown by remember { derivedStateOf { listState.canScrollForward } }

                    if (canScrollUp) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(20.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                                    )
                                )
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = null,
                            tint = OledMutedText,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                    }
                    if (canScrollDown) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(20.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                                    )
                                )
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = OledMutedText,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 2.dp)
                                .size(20.dp)
                        )
                    }
                }
            }
        }

        SourceAddonRail(
            tabLabels = tabLabels,
            tabKeys = tabKeys,
            selectedTabIndex = selectedTabIndex,
            focusedTabIndex = focusedTabIndex,
            isFocused = addonRailFocused,
            listState = addonListState,
            totalSources = sourceCount,
            count4K = count4K,
            count1080 = count1080,
            completedAddons = completedAddons,
            totalAddons = totalAddons,
            onSelect = onAddonSelected
        )
        }
    }
}

@androidx.compose.runtime.Immutable
private data class SourcePresentation(
    val stream: StreamSource,
    val title: String,
    val rawTitle: String,
    val addonLabel: String,
    val attributionLabels: List<String>,
    val resolutionLabel: String,
    val resolutionScore: Int,
    val releaseLabel: String?,
    val releaseScore: Int,
    val codecLabel: String?,
    val audioLabel: String?,
    val transportLabel: String?,
    val multiSourceLabel: String?,
    val languageLabel: String?,
    // Full badge text when the release names its languages ("🇩🇪 DE +2"); else the label is mapped.
    val languageBadge: String? = null,
    val chips: List<String>,
    val qualityColor: Color,
    val sizeBytes: Long,
    val sortCached: Boolean,
    val sortDirect: Boolean,
    val description: String? = null,
    // Parsed from aggregator descriptions (AIOStreams "📦 55.5 GB · 67.9 ᴹᵇᵖˢ" / "🔌Torrentio |
    // ⚙️ ThePirateBay" lines) or the release name; null when the addon doesn't provide them.
    val bitrateLabel: String? = null,
    val editionLabel: String? = null,
    val upstreamLabel: String? = null,
)

@androidx.compose.runtime.Immutable
private data class SourceBadge(
    val text: String
)



private object StreamRegexes {
    val AV1 = Regex("""\bAV1\b""", RegexOption.IGNORE_CASE)
    val HEVC = Regex("""\b(HEVC|X265|H265)\b""", RegexOption.IGNORE_CASE)
    val H264 = Regex("""\b(H264|X264|AVC)\b""", RegexOption.IGNORE_CASE)
    val REMUX = Regex("""\bREMUX\b""", RegexOption.IGNORE_CASE)
    val BLURAY = Regex("""\b(BLURAY|BDRIP|BDREMUX)\b""", RegexOption.IGNORE_CASE)
    val WEBDL = Regex("""\b(WEB[- .]?DL|WEBDL)\b""", RegexOption.IGNORE_CASE)
    val WEBRIP = Regex("""\bWEB[- .]?RIP\b""", RegexOption.IGNORE_CASE)
    val HDTV = Regex("""\bHDTV\b""", RegexOption.IGNORE_CASE)
    val CAM = Regex("""\b(CAM|TS|TELESYNC|HDCAM)\b""", RegexOption.IGNORE_CASE)
    val ATMOS = Regex("""\bATMOS\b""", RegexOption.IGNORE_CASE)
    val TRUEHD = Regex("""\bTRUEHD\b""", RegexOption.IGNORE_CASE)
    val DTS = Regex("""\b(DTS[- .]?HD|DTS|DDP|EAC3|AC3|AAC)\b""", RegexOption.IGNORE_CASE)
    val DTS_X = Regex("""\bDTS[-_.: ]?X\b""", RegexOption.IGNORE_CASE)
    val DTS_HD_MA = Regex("""\bDTS[-_. ]?(?:HD[-_. ]?)?(?:MA|MASTER)\b""", RegexOption.IGNORE_CASE)
    val DTS_HD_ONLY = Regex("""\bDTS[-_. ]?HD\b""", RegexOption.IGNORE_CASE)
    val DD_PLUS = Regex("""\b(DDP|DD\+|EAC-?3|E-?AC-?3)\b""", RegexOption.IGNORE_CASE)
    val DD = Regex("""\b(AC-?3|DD(?:[ ._-]?5[ ._-]?1)?|DOLBY[ ._-]?DIGITAL)\b""", RegexOption.IGNORE_CASE)
    val CH71 = Regex("""\b7[ .]?1\b""", RegexOption.IGNORE_CASE)
    val CH51 = Regex("""\b5[ .]?1\b""", RegexOption.IGNORE_CASE)
    val MULTI_AUDIO = Regex("""\b(MULTI|DUAL[ .-]?AUDIO|MULTI[ .-]?AUDIO)\b""", RegexOption.IGNORE_CASE)
    val DV = Regex("""\b(DV|DoVi|Dolby[\s._-]*Vision)\b""", RegexOption.IGNORE_CASE)
    val HDR10_PLUS = Regex("""\b(HDR10\+|HDR10\s*PLUS|HDR\s*10\s*\+)\b""", RegexOption.IGNORE_CASE)
    val HDR10 = Regex("""\bHDR10\b""", RegexOption.IGNORE_CASE)
    val HDR = Regex("""\bHDR(10\+?|10)?\b""", RegexOption.IGNORE_CASE)
    // Aggregator descriptions write bitrate with superscript glyphs ("67.9 ᴹᵇᵖˢ") or plain "Mbps".
    val BITRATE = Regex("""(\d+(?:\.\d+)?)\s*(?:Mbps|ᴹᵇᵖˢ)""", RegexOption.IGNORE_CASE)
    val EDITION = Regex(
        """\b(Extended(?:\s+Cut)?|Director'?s\s+Cut|Theatrical(?:\s+Cut)?|Unrated|Uncut|Remastered|Special\s+Edition|Ultimate\s+Edition|Criterion)\b""",
        RegexOption.IGNORE_CASE
    )
    val IMAX = Regex("""\bIMAX\b""", RegexOption.IGNORE_CASE)
    val WHITESPACE = Regex("""\s+""")
    val SIZE_PATTERN_1 = Regex("""(\d+(?:\.\d+)?)\s*(TB|GB|MB|KB)""")
    val SIZE_PATTERN_2 = Regex("""(\d+(?:\.\d+)?)\s*(TIB|GIB|MIB|KIB)""")
    val SIZE_PATTERN_3 = Regex("""^(\d+(?:\.\d+)?)$""")
    val EXTENSION_REMOVAL = Regex("""\.(mkv|mp4|avi|mov|ts)$""", RegexOption.IGNORE_CASE)
    val YEAR_REMOVAL = Regex("""\b(19|20)\d{2}\b.*""")
    val SIZE_LINE_PATTERN = Regex("""^[╰└].*\d+(\.\d+)?\s*(GB|MB|KB|TB).*$""", RegexOption.IGNORE_CASE)
    val CHANNEL_TAG_PATTERN = Regex("""^\[.+]$""")
    val MD_NOISE = Regex("""[`*_]{1,4}""")
}

/** Sources that arrive in the order the user set up (AIOStreams on its website, Usenet in Settings)
 *  keep it instead of being re-sorted. */
internal fun keepsOwnStreamOrder(stream: StreamSource): Boolean =
    stream.addonName.contains("aiostream", ignoreCase = true) ||
        stream.addonId.contains("aiostream", ignoreCase = true) ||
        // YouTube videos come in YouTube's relevance order and have no resolution or size, so
        // re-sorting them would sort by title alone (A-Z) and bury the best match.
        stream.addonId == YouTubeCollection.ADDON_ID ||
        stream.addonId == UsenetRepository.ADDON_ID

/** The stand-in rows Details adds to start a search on press ("arvio-telegram-search://row" etc.). */
internal fun isSearchActionRow(stream: StreamSource): Boolean {
    val url = stream.url ?: return false
    return url.startsWith("arvio-") && url.endsWith("-search://row")
}

private const val ADD_SOURCE_ROW_URL = "arvio-add-source://row"

/** The stand-in row that leads to the source settings while nothing is set up. */
internal fun addSourceRow(label: String, settingsLabel: String): StreamSource = StreamSource(
    source = label,
    addonName = settingsLabel,
    addonId = "arvio_add_source",
    quality = "",
    size = "",
    url = ADD_SOURCE_ROW_URL
)

internal fun isAddSourceRow(stream: StreamSource): Boolean = stream.url == ADD_SOURCE_ROW_URL

/** Real sources only: addon messages and the "Search ..." and "Add a source" rows are not found sources. */
internal fun countSources(streams: List<StreamSource>): Int =
    streams.count { !isAddonNoticeRow(it) && !isSearchActionRow(it) && !isAddSourceRow(it) }

internal fun sourceTabId(stream: StreamSource): String {
    val baseName = stream.addonName.split(" - ").firstOrNull()?.trim() ?: stream.addonName
    return if (stream.addonId == "home_server" && baseName.isNotBlank()) {
        "${stream.addonId}:$baseName"
    } else {
        stream.addonId.ifBlank { baseName }
    }
}

private fun isSelectedSource(candidate: StreamSource, selected: StreamSource?): Boolean {
    selected ?: return false
    if (candidate == selected) return true
    // YouTube videos share one addon id and often one label ("Trailer"): only the video id
    // identifies the one playing.
    if (candidate.addonId == YouTubeCollection.ADDON_ID || selected.addonId == YouTubeCollection.ADDON_ID) {
        val candidateId = candidate.url?.let { YouTubeCollection.videoIdFromStreamMarker(it) ?: YouTubeCollection.videoIdFromUrl(it) }
        val selectedId = selected.url?.let { YouTubeCollection.videoIdFromStreamMarker(it) ?: YouTubeCollection.videoIdFromUrl(it) }
        if (candidateId != null && selectedId != null) return candidateId == selectedId
    }

    val sameAddon = candidate.addonId.isNotBlank() && candidate.addonId == selected.addonId
    val sameSource = candidate.source.isNotBlank() && candidate.source == selected.source
    val sameFile = candidate.behaviorHints?.filename?.takeIf { it.isNotBlank() }?.let { filename ->
        filename == selected.behaviorHints?.filename
    } ?: false
    val sameBingeGroup = candidate.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }?.let { group ->
        group == selected.behaviorHints?.bingeGroup
    } ?: false
    val sameUrl = candidate.url?.takeIf { it.isNotBlank() }?.let { url ->
        url == selected.url
    } ?: false

    return sameUrl || (sameAddon && (sameSource || sameFile || sameBingeGroup))
}

private fun isDebridLikeSource(stream: StreamSource, blob: String? = null): Boolean {
    val addonName = stream.addonName
    val text = buildString {
        append(blob.orEmpty())
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.quality)
        append(' ')
        append(stream.addonName)
        append(' ')
        append(stream.behaviorHints?.filename.orEmpty())
        append(' ')
        append(stream.rawLabel.orEmpty())
        append(' ')
        append(stream.description.orEmpty())
        append(' ')
        append(stream.addonTitle.orEmpty())
        append(' ')
        if (!IptvVodSourceIds.isIptvVodAddonId(stream.addonId)) {
            append(stream.behaviorHints?.provider.orEmpty())
        }
        append(' ')
        append(stream.behaviorHints?.sourceLabel.orEmpty())
        append(' ')
        append(stream.url.orEmpty())
    }
    return addonName.contains("torbox", ignoreCase = true) ||
        addonName.contains("torrentio tb", ignoreCase = true) ||
        addonName.contains("torrentio rd", ignoreCase = true) ||
        addonName.contains("torrentio pm", ignoreCase = true) ||
        addonName.contains("torrentio ad", ignoreCase = true) ||
        text.contains("debrid", ignoreCase = true) ||
        text.contains("real-debrid", ignoreCase = true) ||
        text.contains("realdebrid", ignoreCase = true) ||
        text.contains("premiumize", ignoreCase = true) ||
        text.contains("alldebrid", ignoreCase = true) ||
        text.contains(" RD+", ignoreCase = true) ||
        text.contains("[RD+]", ignoreCase = true) ||
        text.contains(" TB+", ignoreCase = true) ||
        text.contains("[TB+]", ignoreCase = true) ||
        text.contains("torbox", ignoreCase = true)
}

private fun sourceFilterMatches(presentation: SourcePresentation, selectedFilter: String): Boolean {
    val stream = presentation.stream
    val blob = buildString {
        append(stream.source)
        append(' ')
        append(stream.quality)
        append(' ')
        append(stream.addonName)
        append(' ')
        append(stream.behaviorHints?.filename.orEmpty())
        append(' ')
        append(stream.url.orEmpty())
    }
    return when (selectedFilter) {
        "4K" -> presentation.resolutionLabel == "4K"
        "1080p" -> presentation.resolutionLabel == "1080p"
        "Debrid" -> isDebridLikeSource(stream, blob)
        "Direct" -> presentation.sortDirect
        else -> true
    }
}

@Composable
private fun sourceStatusText(
    sourceCount: Int,
    completedAddons: Int,
    totalAddons: Int,
    isLoading: Boolean,
    elapsedSeconds: Int = 0,
    pluginScrapersLoading: Boolean = false
): String {
    val remaining = (totalAddons - completedAddons).coerceAtLeast(0)
    val elapsed = if (elapsedSeconds > 0 && (isLoading || pluginScrapersLoading)) "${elapsedSeconds}s \u2022 " else ""
    return when {
        // Not gated on isLoading: once the first sources are listed isLoading is false, and a
        // source still running (Telegram delivers in stages) read as "3/4 addons checked".
        totalAddons > 0 && remaining > 0 -> stringResource(
            if (remaining == 1) {
                R.string.stream_status_still_checking_one
            } else {
                R.string.stream_status_still_checking_many
            },
            elapsed, sourceCount, remaining
        )
        isLoading -> stringResource(R.string.stream_status_searching, elapsed, sourceCount)
        pluginScrapersLoading ->
            stringResource(R.string.stream_status_searching_more, elapsed, sourceCount)
        totalAddons > 0 -> stringResource(
            R.string.stream_status_addons_checked, sourceCount, completedAddons, totalAddons
        )
        else -> stringResource(R.string.stream_status_found, sourceCount)
    }
}

private fun cleanSourceDisplayTitle(raw: String, unknownLabel: String): String {
    val oneLine = raw
        .replace('\n', ' ')
        .replace('\r', ' ')
        .replace(StreamRegexes.WHITESPACE, " ")
        .trim()

    if (oneLine.length <= 92) return oneLine.ifBlank { unknownLabel }

    val withoutExtension = oneLine
        .replace(StreamRegexes.EXTENSION_REMOVAL, "")
    val compact = withoutExtension
        .replace(StreamRegexes.YEAR_REMOVAL, "")
        .replace('.', ' ')
        .replace('_', ' ')
        .replace(StreamRegexes.WHITESPACE, " ")
        .trim()
        .takeIf { it.length in 8..70 }

    return compact ?: oneLine.take(92).trimEnd('.', ' ', '-', '_')
}

private fun presentSource(
    stream: StreamSource,
    unknownSourceLabel: String,
    preferredLanguage: String? = null,
    mediaTitle: String = ""
): SourcePresentation {
    val rawTitle = stream.behaviorHints?.filename?.takeIf { it.isNotBlank() } ?: stream.source
    val title = cleanSourceDisplayTitle(rawTitle, unknownSourceLabel)
    val addonLabel = stream.addonName.split(" - ").firstOrNull()?.trim() ?: stream.addonName
    val attributionLabels = sourceAttributionLabels(stream, addonLabel)
    val searchBlob = buildString {
        append(stream.quality)
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.addonName)
        append(' ')
        append(stream.behaviorHints?.filename.orEmpty())
        append(' ')
        // Aggregators (AIOStreams) put clean, word-delimited metadata in the description
        // ("Dolby Vision • HDR10", "TrueHD • Atmos") and the name field ("Remux", "Extended") —
        // essential for garbage scene filenames like "4Kremux2160.www.atomohd.click.mkv" and
        // "...UHDRemux..." where \bREMUX\b can't match the run-together tokens.
        append(stream.description.orEmpty())
        append(' ')
        append(stream.rawLabel.orEmpty())
        append(' ')
        append(stream.addonTitle.orEmpty())
        append(' ')
        // IPTV provider names are user-entered labels, not file metadata.
        if (!IptvVodSourceIds.isIptvVodAddonId(stream.addonId)) {
            append(stream.behaviorHints?.provider.orEmpty())
        }
        append(' ')
        append(stream.behaviorHints?.sourceLabel.orEmpty())
        append(' ')
        append(stream.behaviorHints?.indexer.orEmpty())
        append(' ')
        append(stream.behaviorHints?.language.orEmpty())
    }

    val resolutionLabel = when {
        searchBlob.contains("2160p", true) || searchBlob.contains("4K", true) -> "4K"
        searchBlob.contains("1080p", true) -> "1080p"
        searchBlob.contains("720p", true) -> "720p"
        StreamRegexes.CAM.containsMatchIn(searchBlob) -> "CAM"
        else -> stream.quality.split(" ").firstOrNull()?.take(8) ?: "SD"
    }
    val resolutionScore = when (resolutionLabel) {
        "4K" -> 4
        "1080p" -> 3
        "720p" -> 2
        "CAM" -> 0
        else -> 1
    }
    val qualityColor = when (resolutionLabel) {
        "4K" -> AccentGold
        "1080p" -> AccentBlue
        "720p" -> FormatCyan
        "CAM" -> ErrorRed
        else -> TextSecondary
    }

    val releaseLabel = when {
        StreamRegexes.REMUX.containsMatchIn(searchBlob) -> "REMUX"
        StreamRegexes.BLURAY.containsMatchIn(searchBlob) -> "BluRay"
        StreamRegexes.WEBDL.containsMatchIn(searchBlob) -> "WEB-DL"
        StreamRegexes.WEBRIP.containsMatchIn(searchBlob) -> "WEBRip"
        StreamRegexes.HDTV.containsMatchIn(searchBlob) -> "HDTV"
        StreamRegexes.CAM.containsMatchIn(searchBlob) -> "CAM"
        else -> null
    }
    val releaseScore = when (releaseLabel) {
        "REMUX" -> 5
        "BluRay" -> 4
        "WEB-DL" -> 3
        "WEBRip" -> 2
        "HDTV" -> 1
        else -> 0
    }

    val codecLabel = when {
        StreamRegexes.AV1.containsMatchIn(searchBlob) -> "AV1"
        StreamRegexes.HEVC.containsMatchIn(searchBlob) -> "HEVC"
        StreamRegexes.H264.containsMatchIn(searchBlob) -> "H.264"
        else -> null
    }

    val audioLabel = when {
        StreamRegexes.ATMOS.containsMatchIn(searchBlob) -> "Atmos"
        StreamRegexes.TRUEHD.containsMatchIn(searchBlob) -> "TrueHD"
        StreamRegexes.CH71.containsMatchIn(searchBlob) -> "7.1"
        StreamRegexes.CH51.containsMatchIn(searchBlob) -> "5.1"
        StreamRegexes.DTS.containsMatchIn(searchBlob) -> StreamRegexes.DTS.find(searchBlob)?.value?.uppercase()
        else -> null
    }

    val addonLower = addonLabel.lowercase()
    val isTorrentProvider =
        addonLower.contains("torrentio") ||
        addonLower.contains("torrent") ||
        addonLower.contains("debrid") ||
        addonLower.contains("realdebrid") ||
        addonLower.contains("premiumize") ||
        addonLower.contains("alldebrid") ||
        searchBlob.contains("magnet:", ignoreCase = true)

    val hasDirectHttpUrl = isDirectStreamUrl(stream.url)
    val isIptvVod = IptvVodSourceIds.isIptvVodAddonId(stream.addonId) || addonLower.contains("iptv vod")
    val isDebridReady = isDebridLikeSource(stream, searchBlob)
    val isReady = stream.behaviorHints?.cached == true || isDebridReady

    val transportLabel = when {
        stream.behaviorHints?.cached == true -> "Cached"
        isDebridReady -> "Debrid"
        !stream.infoHash.isNullOrBlank() || stream.sources.isNotEmpty() || isTorrentProvider -> "Torrent"
        isIptvVod && hasDirectHttpUrl -> "VOD"
        else -> null
    }
    val multiSourceLabel = when {
        stream.sources.size > 1 -> "${stream.sources.size} sources"
        stream.sources.size == 1 -> "1 source"
        else -> null
    }

    val hintedLanguage = stream.behaviorHints?.language?.trim()
    val isMultiAudio = StreamRegexes.MULTI_AUDIO.containsMatchIn(searchBlob) ||
        hintedLanguage?.contains("dual", ignoreCase = true) == true ||
        hintedLanguage?.contains("multi", ignoreCase = true) == true
    // Every language the release names, not just the first ("Eng Deu Ita" carries German too).
    val namedLanguages = detectSourceAudioLanguages(
        hintedLanguage = hintedLanguage,
        sourceTexts = listOf(
            stream.rawLabel,
            stream.description,
            stream.behaviorHints?.filename,
            stream.source,
            stream.addonTitle
        ).filterNotNull(),
        mediaTitle = mediaTitle
    )
    val languageBadge = streamLanguageBadge(namedLanguages, isMultiAudio, preferredLanguage)
    val languageLabel = when {
        // Chip text: the badge without its flag or globe ("DE +2").
        languageBadge != null -> languageBadge.removeSuffix(" 🌐")
            .let { if (it.first().isLetter()) it else it.substringAfter(' ') }
        hintedLanguage?.contains("dual", ignoreCase = true) == true ||
            hintedLanguage?.contains("multi", ignoreCase = true) == true -> "Multi-audio"
        !hintedLanguage.isNullOrBlank() -> hintedLanguage
        StreamRegexes.MULTI_AUDIO.containsMatchIn(searchBlob) -> "Multi-audio"
        else -> null
    }

    // Seeders and leechers as the addon reported them when it indexed the torrent
    // ("👤 125", "Seeders: 125", TPB-style "S: 125 L: 9"). Magnet/btih/.torrent URLs count as
    // torrents even when the addon gives no infoHash field (TPB 4K).
    val isP2pSource = transportLabel == "Torrent" || isP2pUrl(stream.url)
    val seedersLabel = if (isP2pSource) torrentSwarmLabel(stream) else null

    val chips = buildList {
        add(addonLabel)
        transportLabel?.let(::add)
        seedersLabel?.let(::add)
        multiSourceLabel?.let(::add)
        languageLabel?.let(::add)
        releaseLabel?.let(::add)
        codecLabel?.let(::add)
        if (StreamRegexes.HDR.containsMatchIn(searchBlob)) add("HDR")
        if (StreamRegexes.DV.containsMatchIn(searchBlob)) add("DV")
        if (StreamRegexes.IMAX.containsMatchIn(searchBlob)) add("IMAX")
        audioLabel?.let(::add)
        if (stream.size.isNotBlank()) add(stream.size)
    }

    return SourcePresentation(
        stream = stream,
        title = title,
        rawTitle = rawTitle,
        addonLabel = addonLabel,
        attributionLabels = attributionLabels,
        resolutionLabel = resolutionLabel,
        resolutionScore = resolutionScore,
        releaseLabel = releaseLabel,
        releaseScore = releaseScore,
        codecLabel = codecLabel,
        audioLabel = audioLabel,
        transportLabel = transportLabel,
        multiSourceLabel = multiSourceLabel,
        languageLabel = languageLabel,
        languageBadge = languageBadge,
        chips = chips.distinct(),
        qualityColor = qualityColor,
        sizeBytes = getSizeBytes(stream),
        sortCached = isReady,
        sortDirect = isDirectStreamUrl(stream.url),
        description = cleanStreamDescription(stream.description, rawTitle)?.let(::withEmojiPresentation),
        bitrateLabel = StreamRegexes.BITRATE.find(stream.description.orEmpty())
            ?.let { "${it.groupValues[1]} Mbps" },
        editionLabel = StreamRegexes.EDITION
            .find("$rawTitle ${stream.description.orEmpty()} ${stream.rawLabel.orEmpty()}")
            ?.value?.replaceFirstChar { it.uppercase() },
        upstreamLabel = stream.description.orEmpty().lines()
            .firstOrNull { it.trimStart().startsWith("🔌") }
            // Keep "Torrentio | ThePirateBay", drop the emoji decorations.
            ?.replace(StreamSelectorRegexes.CLEAN_TITLE_REGEX, "")
            ?.trim()
            ?.takeIf { it.isNotBlank() },
    )
}

private fun cleanStreamDescription(raw: String?, title: String): String? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw.lines()
        .map { it.trim() }
        .filter { line ->
            line.isNotBlank() &&
            line != "None" &&
            !line.equals(title, ignoreCase = true) &&
            !StreamRegexes.SIZE_LINE_PATTERN.matches(line) &&
            !StreamRegexes.CHANNEL_TAG_PATTERN.matches(line)
        }
        .joinToString("\n") { line -> line.replace(StreamRegexes.MD_NOISE, "").trim() }
        .trim()
    return cleaned.takeIf { it.isNotBlank() }
}

private fun StreamSource.multiSourceCountLabel(): String? = when {
    sources.size > 1 -> "${sources.size} sources"
    sources.size == 1 -> "1 source"
    else -> null
}

private fun sourceBadges(presentation: SourcePresentation): List<SourceBadge> = buildList {
    val blob = buildString {
        append(presentation.rawTitle)
        append(' ')
        append(presentation.stream.source)
        append(' ')
        append(presentation.stream.quality)
        append(' ')
        append(presentation.chips.joinToString(" "))
        append(' ')
        // Description + name carry word-delimited HDR/DV/audio/remux metadata that garbage
        // filenames lack.
        append(presentation.stream.description.orEmpty())
        append(' ')
        append(presentation.stream.rawLabel.orEmpty())
        append(' ')
        append(presentation.stream.addonTitle.orEmpty())
    }

    when (presentation.resolutionLabel) {
        "4K" -> add(SourceBadge("4K"))
        "1080p" -> add(SourceBadge("1080p"))
        "720p" -> add(SourceBadge("720p"))
        "480p" -> add(SourceBadge("480p"))
        // A source whose text names no resolution has nothing to show here, and
        // an empty badge is a pill with no word in it. Leave the slot out.
        else -> if (presentation.resolutionLabel.isNotBlank()) {
            add(SourceBadge(presentation.resolutionLabel))
        }
    }

    when (presentation.releaseLabel) {
        "REMUX" -> add(SourceBadge("REMUX"))
        "BluRay" -> add(SourceBadge("BluRay"))
        "WEB-DL" -> add(SourceBadge("WEB-DL"))
        "WEBRip" -> add(SourceBadge("WEBRip"))
        "HDTV" -> add(SourceBadge("HDTV"))
        "CAM" -> add(SourceBadge("CAM"))
    }

    when (presentation.codecLabel) {
        "HEVC" -> add(SourceBadge("HEVC"))
        "H.264" -> add(SourceBadge("AVC"))
        "AV1" -> add(SourceBadge("AV1"))
    }

    // DV and HDR10/HDR10+ are not mutually exclusive — DV remuxes carry an HDR10 base layer and
    // releases advertise both ("DV HDR10"). Show them together like the aggregators do; the
    // generic HDR badge only stands in when nothing more specific matched.
    val hasDv = StreamRegexes.DV.containsMatchIn(blob)
    if (hasDv) add(SourceBadge("DV"))
    when {
        StreamRegexes.HDR10_PLUS.containsMatchIn(blob) -> add(SourceBadge("HDR10+"))
        StreamRegexes.HDR10.containsMatchIn(blob) -> add(SourceBadge("HDR10"))
        !hasDv && StreamRegexes.HDR.containsMatchIn(blob) -> add(SourceBadge("HDR"))
    }
    if (StreamRegexes.IMAX.containsMatchIn(blob)) {
        add(SourceBadge("IMAX"))
    }

    when {
        presentation.audioLabel.equals("Atmos", ignoreCase = true) -> add(SourceBadge("Atmos"))
        presentation.audioLabel.equals("TrueHD", ignoreCase = true) -> add(SourceBadge("TrueHD"))
        presentation.audioLabel.equals("7.1", ignoreCase = true) -> add(SourceBadge("7.1"))
        presentation.audioLabel.equals("5.1", ignoreCase = true) -> add(SourceBadge("5.1"))
        StreamRegexes.DTS_X.containsMatchIn(blob) -> add(SourceBadge("DTS:X"))
        StreamRegexes.DTS_HD_MA.containsMatchIn(blob) -> add(SourceBadge("DTS-HD MA"))
        StreamRegexes.DTS_HD_ONLY.containsMatchIn(blob) -> add(SourceBadge("DTS-HD"))
        presentation.audioLabel?.contains("DTS", ignoreCase = true) == true -> add(SourceBadge("DTS"))
        StreamRegexes.DD_PLUS.containsMatchIn(blob) -> add(SourceBadge("DD+"))
        StreamRegexes.DD.containsMatchIn(blob) -> add(SourceBadge("DD"))
    }

}.distinctBy { it.text }

private fun rowSubtitle(presentation: SourcePresentation): String {
    // Keep add-on ownership first, followed by add-on supplied provider/indexer details.
    val addonPart = presentation.upstreamLabel
        ?.let { "${presentation.addonLabel} — $it" }
        ?: presentation.addonLabel
    return buildList {
        add(addonPart)
        addAll(presentation.attributionLabels)
        presentation.editionLabel?.let(::add)
        presentation.bitrateLabel?.let(::add)
    }
        .distinctBy { it.lowercase().replace(StreamSelectorRegexes.DISTINCT_TITLE_REGEX, "") }
        .joinToString(" · ")
        .let(::withEmojiPresentation)
}

private fun languageBadgeText(language: String?): String? {
    if (language.isNullOrBlank()) return null
    val normalized = language.trim().uppercase()
    return when {
        normalized.contains("MULTI") || normalized.contains("LANG") -> "🌐 MULTI"
        normalized in setOf("EN", "ENG", "ENGLISH") -> "🇬🇧 EN"
        normalized in setOf("NL", "NLD", "DUT", "DUTCH", "NEDERLANDS") -> "🇳🇱 NL"
        normalized in setOf("JA", "JPN", "JAPANESE") -> "🇯🇵 JA"
        normalized in setOf("KO", "KOR", "KOREAN") -> "🇰🇷 KO"
        normalized in setOf("ES", "SPA", "SPANISH") -> "🇪🇸 ES"
        normalized in setOf("FR", "FRE", "FRA", "FRENCH") -> "🇫🇷 FR"
        normalized in setOf("DE", "GER", "DEU", "GERMAN") -> "🇩🇪 DE"
        normalized in setOf("IT", "ITA", "ITALIAN") -> "🇮🇹 IT"
        normalized in setOf("HI", "HIN", "HINDI") -> "🇮🇳 HI"
        normalized in setOf("TA", "TAM", "TAMIL") -> "🇮🇳 TA"
        normalized in setOf("TE", "TEL", "TELUGU") -> "🇮🇳 TE"
        else -> normalized.take(6)
    }
}

@Composable
private fun bestMatchReason(presentation: SourcePresentation): String {
    return listOfNotNull(
        presentation.transportLabel?.let {
            if (it == "Cached") "cached" else it.lowercase()
        },
        presentation.resolutionLabel.takeIf { it.isNotBlank() }?.lowercase(),
        presentation.codecLabel?.lowercase(),
        presentation.audioLabel?.lowercase()
    ).take(3).joinToString(" - ").ifBlank { stringResource(R.string.stream_recommended_source) }
}

@Composable
private fun PremiumQualityPill(presentation: SourcePresentation) {
    Box(
        modifier = Modifier
            .background(presentation.qualityColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .border(1.dp, presentation.qualityColor.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = presentation.resolutionLabel,
            style = ArflixTypography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Black),
            color = presentation.qualityColor
        )
    }
}

@Composable
private fun SourceMetadataChips(
    presentation: SourcePresentation,
    compact: Boolean
) {
    val fontSize = if (compact) 10.sp else 11.sp
    val chipPadH = if (compact) 7.dp else 8.dp
    val chipPadV = if (compact) 3.dp else 4.dp
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        presentation.chips.take(if (compact) 5 else 7).forEach { chip ->
            val chipColor = when (chip) {
                "Cached", "Best Match" -> AccentGreen
                "VOD" -> AccentBlue
                "REMUX", "BluRay" -> AccentGold
                "DV", "IMAX" -> Pink
                "HDR" -> AccentPurple
                else -> TextSecondary
            }
            Box(
                modifier = Modifier
                    .background(chipColor.copy(alpha = 0.12f), CircleShape)
                    .border(1.dp, chipColor.copy(alpha = 0.18f), CircleShape)
                    .padding(horizontal = chipPadH, vertical = chipPadV)
            ) {
                Text(
                    text = chip,
                    style = ArflixTypography.caption.copy(fontSize = fontSize, fontWeight = FontWeight.Medium),
                    color = chipColor.copy(alpha = if (chipColor == TextSecondary) 0.82f else 1f),
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BestMatchStrip(
    presentation: SourcePresentation,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(OledPanelStrong, RoundedCornerShape(16.dp))
            .border(1.dp, OledBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.play),
                tint = Color.Black,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.stream_best_match),
                    style = ArflixTypography.caption.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    ),
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = bestMatchReason(presentation),
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = OledMutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = withEmojiPresentation("${presentation.addonLabel} - ${presentation.rawTitle}"),
                style = ArflixTypography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        OledBadgeRow(presentation = presentation, maxBadges = 6)
    }
}

@Composable
private fun SourceFilterChip(
    text: String,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                when {
                    isFocused -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.12f)
                    else -> OledPanel
                }
            )
            .border(
                1.dp,
                when {
                    isFocused -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.28f)
                    else -> OledMutedBorder
                },
                CircleShape
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(
                fontSize = 11.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = if (isFocused) Color.Black else TextPrimary.copy(alpha = if (isSelected) 0.96f else 0.82f),
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceAddonRail(
    tabLabels: List<String>,
    tabKeys: List<String>,
    selectedTabIndex: Int,
    focusedTabIndex: Int,
    isFocused: Boolean,
    listState: LazyListState,
    totalSources: Int,
    count4K: Int,
    count1080: Int,
    completedAddons: Int,
    totalAddons: Int,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .width(218.dp)
            .fillMaxHeight()
            .padding(start = 4.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Text(
            text = stringResource(R.string.stream_section_addons),
            style = ArflixTypography.caption.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            color = OledMutedText
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            TvPivotScroll { LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                tabLabels.forEachIndexed { index, label ->
                    item(key = tabKeys.getOrElse(index) { "source_addon:fallback:$index" }, contentType = "StreamSelector.item2") {
                        AddonRailItem(
                            text = label,
                            isSelected = index == selectedTabIndex,
                            isFocused = isFocused && index == focusedTabIndex,
                            onClick = { onSelect(index) }
                        )
                    }
                }
            } }

            val canScrollUp by remember { derivedStateOf { listState.canScrollBackward } }
            val canScrollDown by remember { derivedStateOf { listState.canScrollForward } }

            if (canScrollUp) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowUp,
                    contentDescription = null,
                    tint = OledMutedText,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(16.dp)
                )
            }
            if (canScrollDown) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                            )
                        )
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = OledMutedText,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .size(16.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RailMetric(label = stringResource(R.string.stream_metric_total), value = totalSources.toString())
            RailMetric(label = "4K", value = count4K.toString())
            RailMetric(label = "1080p", value = count1080.toString())
            if (totalAddons > 0) {
                RailMetric(label = stringResource(R.string.stream_metric_checked), value = "$completedAddons/$totalAddons")
            }
        }
    }
}

@Composable
private fun AddonRailItem(
    text: String,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    isFocused -> Color.White
                    isSelected -> OledPanelStrong
                    else -> Color.Transparent
                },
                RoundedCornerShape(12.dp)
            )
            .border(
                1.dp,
                when {
                    isFocused -> Color.White
                    else -> Color.Transparent
                },
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(
                fontSize = 12.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (isFocused) Color.Black else TextPrimary.copy(alpha = if (isSelected) 1f else 0.66f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun RailMetric(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = OledMutedText
        )
        Text(
            text = value,
            style = ArflixTypography.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            color = TextPrimary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceEmptyState(
    isLoading: Boolean,
    completedAddons: Int,
    totalAddons: Int,
    hasStreamingAddons: Boolean,
    elapsedSeconds: Int = 0,
    pluginScrapersLoading: Boolean = false,
    loadingPluginNames: Set<String> = emptySet(),
    message: String? = null
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .background(OledPanel, RoundedCornerShape(16.dp))
                .border(1.dp, OledMutedBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 42.dp, vertical = 34.dp)
        ) {
            val stillSearching = isLoading || (completedAddons < totalAddons && totalAddons > 0) || pluginScrapersLoading
            if (stillSearching) {
                LoadingIndicator(color = Color.White, size = 42.dp)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = buildString {
                        if (elapsedSeconds > 0) append("${elapsedSeconds}s \u2022 ")
                        if (loadingPluginNames.isNotEmpty()) append(stringResource(R.string.plugins_loading, loadingPluginNames.joinToString(", ")))
                        else if (pluginScrapersLoading) append(stringResource(R.string.plugins_loading, "..."))
                        else if (totalAddons > 0) append(stringResource(R.string.stream_searching_addons, completedAddons, totalAddons))
                        else append(stringResource(R.string.finding_sources))
                    },
                    style = ArflixTypography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    color = TextSecondary
                )
            } else {
                Icon(
                    imageVector = if (!hasStreamingAddons) Icons.Default.Settings else Icons.Default.Cloud,
                    contentDescription = null,
                    tint = OledMutedText,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = message ?: if (!hasStreamingAddons) stringResource(R.string.stream_no_streaming_addons) else stringResource(R.string.stream_no_sources_found),
                    style = ArflixTypography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    color = TextSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OledSourceRow(
    presentation: SourcePresentation,
    showAddonStreamDetails: Boolean,
    rowViewportHeight: Dp,
    isFocused: Boolean,
    isSelected: Boolean,
    isRecent: Boolean,
    onClick: () -> Unit
) {
    var headerHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val expandedLines = with(density) {
        addonDescriptionMaxLines(rowViewportHeight.toPx() - headerHeight - 34.dp.toPx(), 16.sp.toPx())
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Min height keeps list rhythm; long release names grow the row instead of
            // getting ellipsized (the tail is what differentiates sources).
            .heightIn(min = 92.dp)
            .padding(horizontal = 3.dp, vertical = 1.dp)
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    isFocused -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.07f)
                    else -> Color.White.copy(alpha = 0.028f)
                },
                RoundedCornerShape(8.dp)
            )
            .then(
                if (isFocused) {
                    Modifier.border(1.5.dp, Color.White, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
            Column(Modifier.onSizeChanged { headerHeight = it.height }) {
                if (isRecent) {
                    RecentlyPlayedChip(inverted = isFocused)
                    Spacer(modifier = Modifier.height(5.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Full filename, wrapped — an ellipsized release name hides exactly the
                    // parts that differentiate sources (edition, audio, group).
                    Text(
                        text = withEmojiPresentation(presentation.rawTitle),
                        style = ArflixTypography.body.copy(
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isFocused) Color.Black else TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    // Selection must not take width away from a wrapped release name.
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(Modifier.size(22.dp)) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(if (isFocused) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.selected),
                                    tint = if (isFocused) Color.Black else Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = rowSubtitle(presentation),
                    style = ArflixTypography.caption.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = if (isFocused) Color.Black.copy(alpha = 0.65f) else OledMutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                OledBadgeFlow(presentation, Int.MAX_VALUE, inverted = isFocused)
            }
        val description = remember(presentation.stream.description, showAddonStreamDetails) {
            tvAddonStreamDescription(presentation.stream.description, showAddonStreamDetails)
        }
        if (description != null && expandedLines > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = ArflixTypography.body.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = if (isFocused) Color.Black.copy(alpha = 0.8f) else TextSecondary,
                maxLines = if (isFocused) expandedLines else minOf(3, expandedLines),
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun addonDescriptionMaxLines(availableHeight: Float, lineHeight: Float): Int =
    (availableHeight / lineHeight).toInt().coerceIn(0, 12)

internal fun tvAddonStreamDescription(raw: String?, enabled: Boolean): String? =
    if (enabled) raw?.trim()?.takeIf { it.isNotBlank() }?.let(::withEmojiPresentation) else null

@Composable
private fun rememberAddonStreamDetails(): Boolean {
    val context = LocalContext.current
    val enabledFlow = remember(context) {
        combine(context.profilesDataStore.data, context.effectiveSettingsDataStore.data) { profiles, settings ->
            val profileId = profiles[stringPreferencesKey("active_profile_id")].orEmpty().ifBlank { "default" }
            settings[addonStreamDetailsKey(profileId)] ?: false
        }.distinctUntilChanged()
    }
    val enabled by enabledFlow.collectAsStateWithLifecycle(initialValue = false)
    return enabled
}

/** Inverted (white) so it reads at a glance against the monochrome rows. */
@Composable
private fun RecentlyPlayedChip(inverted: Boolean = false) {
    Row(
        modifier = Modifier
            .background(if (inverted) Color.Black.copy(alpha = 0.08f) else Color.White, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.History,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.stream_recently_played),
            style = ArflixTypography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = Color.Black,
            maxLines = 1
        )
    }
}

@Composable
private fun SourceBadgeTray(
    presentation: SourcePresentation,
    maxBadges: Int,
    compact: Boolean = false,
    inverted: Boolean = false
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OledBadgeRow(presentation = presentation, maxBadges = maxBadges, inverted = inverted)
        SourceLanguageBadge(language = presentation.languageBadge ?: presentation.languageLabel, compact = compact, inverted = inverted)
        SourceSizeBadge(size = presentation.stream.size, compact = compact, inverted = inverted)
    }
}

@Composable
private fun SourceLanguageBadge(
    language: String?,
    compact: Boolean = false,
    inverted: Boolean = false
) {
    val display = (if (language != null && !language.first().isLetter()) language else languageBadgeText(language))
        ?: return
    Box(
        modifier = Modifier
            .background(
                if (inverted) Color.Transparent else Color.Black.copy(alpha = 0.9f),
                RoundedCornerShape(8.dp)
            )
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 3.dp else 4.dp
            )
    ) {
        Text(
            text = display,
            style = ArflixTypography.caption.copy(
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (inverted) Color.Black else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun SourceSizeBadge(
    size: String,
    compact: Boolean = false,
    inverted: Boolean = false
) {
    if (size.isBlank()) return
    Box(
        modifier = Modifier
            .background(
                if (inverted) Color.Transparent else Color.Black.copy(alpha = 0.9f),
                RoundedCornerShape(8.dp)
            )
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 3.dp else 4.dp
            )
    ) {
        Text(
            text = size,
            style = ArflixTypography.caption.copy(
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (inverted) Color.Black else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun OledBadgeRow(
    presentation: SourcePresentation,
    maxBadges: Int,
    inverted: Boolean = false
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sourceBadges(presentation).take(maxBadges).forEach { badge ->
            SourceBadgeView(badge, inverted = inverted)
        }
    }
}

/** Metadata wraps below the release name, never taking width away from it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OledBadgeFlow(
    presentation: SourcePresentation,
    maxBadges: Int,
    modifier: Modifier = Modifier,
    inverted: Boolean = false
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        SourceSizeBadge(size = presentation.stream.size, compact = true, inverted = inverted)
        SourceLanguageBadge(language = presentation.languageBadge ?: presentation.languageLabel, compact = true, inverted = inverted)
        sourceBadges(presentation).take(maxBadges).forEach { badge ->
            SourceBadgeView(badge, inverted = inverted)
        }
        if (presentation.stream.behaviorHints?.cached == true) {
            val statusColor = if (inverted) Color(0xFF146B38) else ThemeGreen
            Row(
                modifier = Modifier.height(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(Modifier.size(5.dp).background(statusColor, CircleShape))
                Text(stringResource(R.string.stream_source_cached), color = statusColor,
                    style = ArflixTypography.caption.copy(fontSize = 10.sp))
            }
        }
    }
}

@Composable
private fun SourceBadgeView(
    badge: SourceBadge,
    inverted: Boolean = false
) {
    // Technical labels must remain readable offline and on the first frame.
    OledTextBadge(text = badge.text, inverted = inverted)
}

@Composable
private fun OledTextBadge(
    text: String,
    inverted: Boolean = false
) {
    Box(
        modifier = Modifier
            .background(
                if (inverted) Color.Transparent else Color.Black.copy(alpha = 0.9f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (inverted) Color.Black else Color.White,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MobileStreamCard(
    presentation: SourcePresentation,
    isSelected: Boolean,
    isRecent: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isSelected) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.04f)
            )
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (isRecent) {
                RecentlyPlayedChip()
                Spacer(modifier = Modifier.height(6.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = withEmojiPresentation(presentation.rawTitle),
                    style = ArflixTypography.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = rowSubtitle(presentation),
                style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = OledMutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(7.dp))
            OledBadgeFlow(presentation, Int.MAX_VALUE, Modifier.fillMaxWidth())
            if (!presentation.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = presentation.description,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = TextSecondary.copy(alpha = 0.75f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(Color.White.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.selected),
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MiniStatCard(
    icon: ImageVector,
    value: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(color.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = value,
                style = ArflixTypography.body.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = color
            )
            Text(
                text = label,
                style = ArflixTypography.caption.copy(fontSize = 10.sp),
                color = TextSecondary.copy(alpha = 0.6f)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassyStreamCard(
    presentation: SourcePresentation,
    isFocused: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ROW, label = "scale")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable { onClick() }
            .background(
                when {
                    isFocused -> Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.06f)
                        )
                    )
                    isSelected -> Brush.horizontalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.04f))
                    )
                    else -> Brush.horizontalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.05f))
                    )
                },
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Accent rail on the right for focused/selected source
        if (isFocused || isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 1.dp)
                    .width(3.dp)
                    .fillMaxHeight(0.75f)
                    .background(
                        if (isFocused) Color.White else Color.White.copy(alpha = 0.45f),
                        RoundedCornerShape(8.dp)
                    )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        if (isFocused) Color.White else Color.Gray.copy(alpha = 0.25f),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.play),
                    tint = if (isFocused) Color.Black else Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = withEmojiPresentation(presentation.rawTitle),
                        style = ArflixTypography.body.copy(
                            fontSize = 13.sp,
                            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                            lineHeight = 17.sp
                        ),
                        color = if (isFocused) TextPrimary else TextSecondary.copy(alpha = 0.96f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    PremiumQualityPill(presentation)
                }

                Spacer(modifier = Modifier.height(8.dp))
                SourceMetadataChips(presentation = presentation, compact = false)
                if (!presentation.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = presentation.description,
                        style = ArflixTypography.caption.copy(fontSize = 11.sp),
                        color = TextSecondary.copy(alpha = 0.7f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isSelected) {
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FilterTab(
    text: String,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .background(
                when {
                    isFocused -> Color.White
                    isSelected -> Color.White.copy(alpha = 0.15f)
                    else -> Color.Transparent
                },
                RoundedCornerShape(8.dp)
            )
            .then(
                if (isSelected && !isFocused) Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            style = ArflixTypography.body.copy(
                fontSize = 13.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (isFocused) Color.Black else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// Pre-compiled badge detection regexes. All use word boundaries to avoid matching
// "DV" inside "DVD" or "HDVD" (the long-standing bug that made the DV badge appear
// on SD DVDrip sources). IMAX detection was missing entirely before issue #118.

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactQualityBadge(stream: StreamSource) {
    // IMAX and DV tokens are almost always in the filename / source title, not the
    // pre-extracted `quality` string. Combine all fields we have so detection works
    // regardless of where the token lives. This fixes issue #118.
    val searchBlob = buildString {
        append(stream.quality)
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.behaviorHints?.filename.orEmpty())
    }

    val quality = stream.quality
    val is4K = quality.contains("4K", ignoreCase = true) || quality.contains("2160p")
    val is1080 = quality.contains("1080p")
    val is720 = quality.contains("720p")
    val isHDR = StreamRegexes.HDR.containsMatchIn(searchBlob)
    val isDV = StreamRegexes.DV.containsMatchIn(searchBlob)
    val isIMAX = StreamRegexes.IMAX.containsMatchIn(searchBlob)

    val displayText = when {
        is4K -> "4K"
        is1080 -> "1080p"
        is720 -> "720p"
        else -> quality.split(" ").firstOrNull()?.take(6) ?: "SD"
    }

    val color = when {
        is4K -> AccentGold
        is1080 -> AccentBlue
        is720 -> FormatCyan
        else -> TextSecondary
    }

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .background(color.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = displayText,
                style = ArflixTypography.caption.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                ),
                color = color
            )
        }

        if (isHDR) {
            Box(
                modifier = Modifier
                    .background(AccentPurple.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "HDR",
                    style = ArflixTypography.caption.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    ),
                    color = AccentPurple
                )
            }
        }

        if (isDV) {
            Box(
                modifier = Modifier
                    .background(FormatDolbyVision.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "DV",
                    style = ArflixTypography.caption.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    ),
                    color = FormatDolbyVision
                )
            }
        }

        if (isIMAX) {
            // IMAX badge — distinctive cyan/blue to stand out from HDR (purple) and DV (pink).
            // Requested in issue #118 as a premium format that deserves its own badge
            // since users scan the source list for IMAX-tagged releases.
            Box(
                modifier = Modifier
                    .background(FormatCyan.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "IMAX",
                    style = ArflixTypography.caption.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    ),
                    color = FormatCyan
                )
            }
        }
    }
}

// Helper function to get size in bytes for sorting
// ALWAYS parses the display size string to ensure consistent sorting across all streams
private fun getSizeBytes(stream: StreamSource): Long {
    // ALWAYS parse from display string - don't use sizeBytes field
    // This ensures consistent comparison (some streams have sizeBytes from behaviorHints
    // in actual bytes, others have it parsed with 1024 multiplier - causes inconsistency)
    return parseSizeString(stream.size)
}

// Robust size string parser - handles all common formats
private fun parseSizeString(sizeStr: String): Long {
    if (sizeStr.isBlank()) return 0L

    // Normalize: uppercase, replace comma with dot, remove extra spaces
    val normalized = sizeStr.uppercase()
        .replace(",", ".")
        .replace(StreamRegexes.WHITESPACE, " ")
        .trim()

    // Try multiple regex patterns to catch all formats

    // Pattern 1: "15.2 GB", "6GB", "1.5 TB" etc.
    val pattern1 = StreamRegexes.SIZE_PATTERN_1
    pattern1.find(normalized)?.let { match ->
        val number = match.groupValues[1].toDoubleOrNull() ?: return@let
        val unit = match.groupValues[2]
        return calculateBytes(number, unit)
    }

    // Pattern 2: Numbers with GiB/MiB notation
    val pattern2 = StreamRegexes.SIZE_PATTERN_2
    pattern2.find(normalized)?.let { match ->
        val number = match.groupValues[1].toDoubleOrNull() ?: return@let
        val unit = match.groupValues[2].replace("IB", "B") // Convert TIB->TB, GIB->GB etc.
        return calculateBytes(number, unit)
    }

    // Pattern 3: Just a number (assume bytes) - very rare
    val pattern3 = StreamRegexes.SIZE_PATTERN_3
    pattern3.find(normalized)?.let { match ->
        return match.groupValues[1].toLongOrNull() ?: 0L
    }

    return 0L
}

// Calculate bytes from number and unit
private fun calculateBytes(number: Double, unit: String): Long {
    return when (unit) {
        "TB" -> (number * 1024.0 * 1024.0 * 1024.0 * 1024.0).toLong()
        "GB" -> (number * 1024.0 * 1024.0 * 1024.0).toLong()
        "MB" -> (number * 1024.0 * 1024.0).toLong()
        "KB" -> (number * 1024.0).toLong()
        else -> number.toLong()
    }
}

// Helper function to get quality score for sorting (basic, used for display)
private fun qualityScore(quality: String): Int {
    return when {
        quality.contains("4K", ignoreCase = true) || quality.contains("2160p") -> 4
        quality.contains("1080p", ignoreCase = true) -> 3
        quality.contains("720p", ignoreCase = true) -> 2
        quality.contains("480p", ignoreCase = true) -> 1
        else -> 0
    }
}


private object StreamSelectorRegexes {
    val CLEAN_TITLE_REGEX = Regex("""[^\p{L}\p{N} .+|\-]""")
    val DISTINCT_TITLE_REGEX = Regex("[^\\p{L}\\p{N}]+")
}

/** "1 sources available" reads wrong; use the singular for the languages we know it for. */
internal fun singularSourcesLabel(label: String, count: Int): String =
    if (count != 1) label else when (label) {
        "sources available" -> "source available"
        "bronnen beschikbaar" -> "bron beschikbaar"
        "fuentes disponibles" -> "fuente disponible"
        else -> label
    }


private val SEEDERS_PATTERNS = listOf(
    Regex("""👤\s*(\d[\d,]*)"""),            // 👤 125 (Torrentio)
    Regex("""🌱\s*(\d[\d,]*)"""),            // 🌱 125
    Regex("""⬆\uFE0F?\s*(\d[\d,]*)(?![\d.,]*\s*[KMGT]?i?B)"""), // ⬆️ 125
    Regex("""(?i)\bseed(?:er)?s?\s*[:=]?\s*(\d[\d,]*)"""), // Seeders: 125 / Seeds 125
    Regex("""(?<![A-Za-z])S\s*[:=]\s*(\d[\d,]*)(?![\d.,]*\s*[KMGT]?i?B)""") // S: 125
)

private val LEECHERS_PATTERNS = listOf(
    Regex("""(?i)\bleech(?:er)?s?\s*[:=]?\s*(\d[\d,]*)"""), // Leechers: 9 / Leeches 9
    Regex("""(?<![A-Za-z])L\s*[:=]\s*(\d[\d,]*)(?![\d.,]*\s*[KMGT]?i?B)"""), // L: 9
    Regex("""⬇\uFE0F?\s*(\d[\d,]*)(?![\d.,]*\s*[KMGT]?i?B)""") // ⬇️ 9
)

private fun firstCount(stream: StreamSource, patterns: List<Regex>): Int? {
    val texts = listOfNotNull(stream.addonTitle, stream.description, stream.rawLabel, stream.source)
    for (text in texts) {
        for (re in patterns) {
            re.find(text)?.groupValues?.getOrNull(1)?.replace(",", "")?.toIntOrNull()?.let { return it }
        }
    }
    return null
}

internal fun torrentSeeders(stream: StreamSource): Int? = firstCount(stream, SEEDERS_PATTERNS)

internal fun torrentLeechers(stream: StreamSource): Int? = firstCount(stream, LEECHERS_PATTERNS)

/** "125 seeders · 9 leechers", either half alone, or null when the addon gave neither. */
internal fun torrentSwarmLabel(stream: StreamSource): String? {
    val seeders = torrentSeeders(stream)?.let { n -> if (n == 1) "1 seeder" else "$n seeders" }
    val leechers = torrentLeechers(stream)?.let { n -> if (n == 1) "1 leecher" else "$n leechers" }
    return listOfNotNull(seeders, leechers).joinToString(" · ").ifBlank { null }
}

private fun isP2pUrl(raw: String?): Boolean {
    val url = raw?.trim().orEmpty()
    if (url.startsWith("magnet:", ignoreCase = true)) return true
    val bare = url.removePrefix("urn:btih:").removePrefix("btih:")
    if (bare.matches(Regex("^([0-9a-fA-F]{40}|[A-Za-z2-7]{32})$"))) return true
    return (url.startsWith("http://", true) || url.startsWith("https://", true)) &&
        url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
}
