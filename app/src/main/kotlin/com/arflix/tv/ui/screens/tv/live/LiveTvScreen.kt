@file:OptIn(kotlinx.coroutines.FlowPreview::class)

@file:Suppress("UnsafeOptInUsageError")

package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.util.replaceLiteral

import com.arflix.tv.network.iptvProviderCooldownMs
import com.arflix.tv.network.IptvProviderRequestGuard
import com.arflix.tv.network.isIptvProviderRequestPaused

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import com.arflix.tv.util.findActivity
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.TextPrimary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import com.arflix.tv.ui.screens.tv.live.aisubs.AudioTapHlsExtractorFactory
import com.arflix.tv.ui.screens.player.subtitles.RTL_LANGUAGES
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveTapExtractorsFactory
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveTapSinks
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsSettings
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsStatus
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubtitleOverlay
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveSubtitleStyle
import com.arflix.tv.ui.screens.tv.live.aisubs.autoLiveAiSubsDelayMs
import com.arflix.tv.ui.screens.tv.live.aisubs.createLiveSubtitleSession
import com.arflix.tv.ui.screens.tv.live.aisubs.SubtitleLookaheadLoadControl
import com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubTarget
import com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubbing
import com.arflix.tv.ui.screens.player.withSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.arflix.tv.R
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.MediaItem as ArvioMediaItem
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.IptvPlaybackTarget
import com.arflix.tv.data.repository.StalkerPortalSupport
import com.arflix.tv.ui.screens.tv.TvUiState
import com.arflix.tv.ui.screens.tv.TvViewModel
import com.arflix.tv.ui.screens.profile.PinEntryDialog
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.KeepScreenOn
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.slideWithTopBar
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.components.topBarSelectedIndex
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.PinUtil
import com.arflix.tv.util.uiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit


private object LiveTvScreenRegexes {
    val IPTV_URL_REDACT_REGEX = Regex("""(?i)(/(?:live|movie|series|timeshift)/)([^/]+)/([^/]+)(/)""")
    val QUALITY_REMOVAL = Regex("""(?i)\b(?:4k|uhd|fhd|hd|sd|1080p|720p|60fps)\b""")
    val MULTI_SPACE = Regex("""\s+""")
    val QUERY_SECRETS = Regex("""(?i)([?&](?:username|user|uname|password|pass|pwd)=)[^&]+""")
}

private enum class LiveTvFocusZone {
    TOPBAR,
    PROVIDER_SWITCHER,
    CATEGORY_LIST,
    CHANNEL_LIST,
    EPG,
    SPORTS,
}

private sealed interface LockedGroupPinAction {
    data class OpenCategory(val categoryId: String, val groupKey: String) : LockedGroupPinAction
    data class ToggleLock(
        val playlistId: String,
        val groupName: String,
        val wasLocked: Boolean,
    ) : LockedGroupPinAction
}

private const val GuideInitialWindowRows = 128
private const val GuideMaxWindowRows = 160
private const val CategoryFullGuideThreshold = 350
private const val ChannelInitialLoadedRows = 144
private const val GuidePagedLoadStepRows = 192
private const val GuideVisibleFirstRows = 28
private const val GuideVisibleFirstRowsAllChannels = 18
// The EPG index query chunks its own channel-id arguments. Keeping the outer
// scan batch larger avoids reopening the same SQLite cursors dozens of times
// for a 50k+ provider while keeping event/channel maps bounded on TV.
private const val SportsGuideScanBatchSize = 8_192

// Fullscreen zapping talks to the network on every step (stream resolve +
// prepare), so a held or bouncing channel key must not turn into a burst of
// requests. One step per this interval is still far faster than anyone zaps.
private const val MinZapIntervalMs = 150L
private const val CatchupUrlAnchorGranularityMs = 60_000L
private const val CatchupSeekReopenAfterMs = 6_000L
private const val IptvPlaybackUserAgent = "VLC/3.0.20 LibVLC/3.0.20"
private const val VisibleGuidePastWindowMs = 48L * 60L * 60_000L
/** How far ahead one channel's schedule (the Guide panel) reads from the local guide index. */
private const val ChannelScheduleFutureWindowMs = 4L * 24L * 60L * 60_000L
private const val VisibleGuideFutureWindowMs = 12L * 60L * 60_000L
private const val EpgGuideLookupTimeoutMs = 2_500L

private fun digitForTvKeyCode(keyCode: Int): Int? = when (keyCode) {
    AndroidKeyEvent.KEYCODE_0, AndroidKeyEvent.KEYCODE_NUMPAD_0 -> 0
    AndroidKeyEvent.KEYCODE_1, AndroidKeyEvent.KEYCODE_NUMPAD_1 -> 1
    AndroidKeyEvent.KEYCODE_2, AndroidKeyEvent.KEYCODE_NUMPAD_2 -> 2
    AndroidKeyEvent.KEYCODE_3, AndroidKeyEvent.KEYCODE_NUMPAD_3 -> 3
    AndroidKeyEvent.KEYCODE_4, AndroidKeyEvent.KEYCODE_NUMPAD_4 -> 4
    AndroidKeyEvent.KEYCODE_5, AndroidKeyEvent.KEYCODE_NUMPAD_5 -> 5
    AndroidKeyEvent.KEYCODE_6, AndroidKeyEvent.KEYCODE_NUMPAD_6 -> 6
    AndroidKeyEvent.KEYCODE_7, AndroidKeyEvent.KEYCODE_NUMPAD_7 -> 7
    AndroidKeyEvent.KEYCODE_8, AndroidKeyEvent.KEYCODE_NUMPAD_8 -> 8
    AndroidKeyEvent.KEYCODE_9, AndroidKeyEvent.KEYCODE_NUMPAD_9 -> 9
    else -> null
}

internal fun selectPagedChannelsInProviderOrder(
    categoryId: String,
    providerWindow: List<IptvChannel>,
    favoriteChannels: List<IptvChannel>,
    recentChannels: List<IptvChannel>,
    limit: Int,
): List<IptvChannel> {
    val source = when (categoryId) {
        "fav" -> favoriteChannels
        "recent" -> recentChannels
        else -> providerWindow
    }
    // Compose may still request an index from the previous lazy-list snapshot
    // while paging replaces the backing list. Never expose a live SubList view:
    // its size can change underneath the item provider and crash older TV ART.
    return source.take(limit.coerceAtLeast(0))
}

private fun resolvePagedGroup(
    categoryId: String,
    groupCounts: List<Triple<String, String, Int>>,
    tree: LiveCategoryTree,
): Pair<String, String>? {
    val targetCategoryId = if (categoryId.startsWith("grp:source:")) {
        "grp:" + categoryId.removePrefix("grp:source:")
    } else {
        categoryId
    }
    return groupCounts
        .firstOrNull { (playlistId, groupTitle, _) ->
            val cleanPlaylistId = playlistId.removePrefix("source:")
            playlistGroupCategoryId(cleanPlaylistId, groupTitle) == targetCategoryId ||
                playlistGroupCategoryId(playlistId, groupTitle) == categoryId ||
                playlistGroupCategoryId(cleanPlaylistId, groupTitle) == categoryId
        }
        ?.let { (playlistId, groupTitle, _) -> playlistId.removePrefix("source:") to groupTitle }
        ?: tree.byId(categoryId)
            ?.takeIf { it.playlistId != null && it.playlistGroupName != null }
            ?.let { it.playlistId!!.removePrefix("source:") to it.playlistGroupName!! }
        ?: tree.byId(targetCategoryId)
            ?.takeIf { it.playlistId != null && it.playlistGroupName != null }
            ?.let { it.playlistId!!.removePrefix("source:") to it.playlistGroupName!! }
}

/**
 * Reads only the channel rows needed for the current viewport. Keeping this out
 * of [LiveTvScreen] also keeps the composable below ART's method-size limit on TV.
 */
internal fun loadPagedChannelWindow(
    repository: IptvRepository,
    categoryId: String,
    pageLimit: Int,
    pagedTotal: Int,
    groupCounts: List<Triple<String, String, Int>>,
    tree: LiveCategoryTree,
    /** Ordered — this is the favourites rail's display order, so a Set would lose it. */
    favorites: List<String>,
    recents: List<String>,
    excludedGroups: Set<String> = emptySet(),
    providerId: String? = null,
    /** "All channels" across every source: show a channel several sources carry once. */
    hideMergedCopies: Boolean = false,
): List<IptvChannel> {
    val favoriteChannels = if (categoryId == "fav") {
        val favoriteRank = favorites.withIndex().associate { (index, id) -> id to index }
        repository.pagedChannelsByIds(favorites)
            .filterNot { isAdultGroup(it.group, it.name) }
            // pagedChannelsByIds returns SQLite row order, which has nothing to do with the
            // user's favourites order — restore it so "move up/down" is actually visible.
            .sortedBy { favoriteRank[it.id] ?: Int.MAX_VALUE }
    } else {
        emptyList()
    }
    val recentChannels = if (categoryId == "recent") {
        repository.pagedChannelsByIds(recents).filterNot { isAdultGroup(it.group, it.name) }
    } else {
        emptyList()
    }

    fun scanCategoryWindow(targetGroupTitle: String?): List<IptvChannel> {
        if (!categoryId.startsWith("grp:")) return emptyList()
        val targetPlaylistId = playlistIdFromGroupCategoryId(categoryId)?.removePrefix("source:")
        val targetGroupKey = looseIptvGroupKey(targetGroupTitle)
        val targetCompactGroupKey = compactIptvGroupKey(targetGroupTitle)
        val out = ArrayList<IptvChannel>(pageLimit)
        var offset = 0
        val chunkSize = 1_000
        while (out.size < pageLimit && offset < pagedTotal) {
            val chunk = repository.pagedChannelWindow(null, null, offset, chunkSize)
            if (chunk.isEmpty()) break
            chunk.forEach { channel ->
                val rawPlaylistId = channelPlaylistId(channel.id).removePrefix("source:")
                val categoryMatches = playlistGroupCategoryId(rawPlaylistId, channel.group) == categoryId ||
                    playlistGroupCategoryId(rawPlaylistId, channel.group) == "grp:" + categoryId.removePrefix("grp:source:")
                val samePlaylist = targetPlaylistId == null || rawPlaylistId == targetPlaylistId
                val looseGroupMatches = samePlaylist && targetGroupKey.isNotBlank() &&
                    looseIptvGroupKey(channel.group) == targetGroupKey
                val compactGroupMatches = samePlaylist && targetCompactGroupKey.isNotBlank() &&
                    compactIptvGroupKey(channel.group) == targetCompactGroupKey
                if (categoryMatches || looseGroupMatches || compactGroupMatches) {
                    out += channel
                    if (out.size >= pageLimit) return out
                }
            }
            offset += chunk.size
        }
        return out
    }

    val providerWindow = when (categoryId) {
        "fav", "recent" -> emptyList()
        "all" -> {
            val playlistId = providerId?.removePrefix("source:")?.takeIf { it != "all" }
            repository.pagedChannelWindow(
                playlistId,
                null,
                // Pagination grows a prefix. An anchored SQL offset permanently hides earlier rows.
                0,
                pageLimit,
                excludedGroups,
                hideMergedCopies = hideMergedCopies && playlistId == null,
            )
        }
        else -> {
            val resolvedGroup = resolvePagedGroup(categoryId, groupCounts, tree)
                ?: return emptyList()
            val playlistId = resolvedGroup.first.removePrefix("source:")
            val groupTitle = resolvedGroup.second
            val exact = repository.pagedChannelWindow(
                playlistId,
                groupTitle,
                0,
                pageLimit,
                excludedGroups,
            )
            val byGroup = if (exact.isEmpty()) {
                repository.pagedChannelWindow(
                    playlistId,
                    groupTitle,
                    0,
                    pageLimit,
                )
            } else {
                exact
            }
            if (byGroup.isEmpty()) scanCategoryWindow(groupTitle) else byGroup
        }
    }
    return selectPagedChannelsInProviderOrder(
        categoryId = categoryId,
        providerWindow = providerWindow,
        favoriteChannels = favoriteChannels,
        recentChannels = recentChannels,
        limit = pageLimit,
    )
}

/** Channels hidden from "All channels" because an earlier source carries them (issue #1058). */
internal class MergedSourceCopies(val count: Int, val memoryIds: Set<String>)

/**
 * Large lists are paged from the channel store, which marks copies itself, so only their
 * number is needed. Lists held in memory are checked here, off the main thread.
 */
@Composable
internal fun rememberMergedSourceCopies(
    repository: IptvRepository,
    enabled: Boolean,
    pagedTotal: Int,
    snapshotLoadedAt: Any?,
    channels: List<EnrichedChannel>,
    excludedGroups: Set<String>,
): MergedSourceCopies {
    val pagedCount by produceState(0, enabled, pagedTotal, snapshotLoadedAt) {
        value = if (enabled && pagedTotal > 0) withContext(Dispatchers.IO) { repository.pagedMergedCopyCount() } else 0
    }
    val memoryIds by produceState(emptySet<String>(), enabled, pagedTotal, channels, excludedGroups) {
        value = if (enabled && pagedTotal == 0) {
            withContext(Dispatchers.Default) { mergedSourceCopyIds(channels, excludedGroups) }
        } else {
            emptySet()
        }
    }
    return remember(pagedCount, memoryIds, pagedTotal) {
        MergedSourceCopies(if (pagedTotal > 0) pagedCount else memoryIds.size, memoryIds)
    }
}

/**
 * Live TV screen — Arvio spec §1. Three focus regions: Sidebar ↔ MiniPlayer ↔ EPG.
 * Preserves every IPTV feature from the legacy [com.arflix.tv.ui.screens.tv.TvScreen]
 * (favorites, hidden groups, EPG refresh, cloud sync) — only the UI shell is new.
 */
private fun guideWindowAround(index: Int, total: Int): Pair<Int, Int> {
    if (total <= 0) return 0 to 0
    val safeIndex = index.coerceIn(0, total - 1)
    val before = 36
    val start = (safeIndex - before).coerceAtLeast(0)
    val end = (start + GuideInitialWindowRows).coerceAtMost(total)
    val balancedStart = (end - GuideInitialWindowRows).coerceAtLeast(0)
    return balancedStart to end
}

internal fun nextGuidePageLimit(loaded: Int, requested: Int, total: Int): Int =
    maxOf(requested, loaded + GuidePagedLoadStepRows).coerceAtMost(total)

private fun EnrichedChannel.hasGuideIdentity(): Boolean =
    !source.epgId.isNullOrBlank() || !source.tvgName.isNullOrBlank()

private fun IptvNowNext?.hasGuideData(): Boolean =
    this != null &&
        (now != null || next != null || later != null || upcoming.isNotEmpty() || recent.isNotEmpty())

private fun isSafePlaybackHeader(name: String, value: String): Boolean {
    return name.isNotBlank() &&
        value.isNotBlank() &&
        name.all { ch ->
            ch.code in 33..126 &&
                ch !in setOf('(', ')', '<', '>', '@', ',', ';', ':', '\\', '"', '/', '[', ']', '?', '=', '{', '}')
        } &&
        value.all { ch -> ch == '\t' || ch.code in 32..126 }
}

private fun Map<String, String>.safePlaybackHeaders(): Map<String, String> {
    if (isEmpty()) return emptyMap()
    return filter { (name, value) -> isSafePlaybackHeader(name.trim(), value.trim()) }
        .mapKeys { (name, _) -> name.trim() }
        .mapValues { (_, value) -> value.trim() }
}

private fun EnrichedChannel.guideFallbackKeys(): List<String> {
    val playlistId = StalkerPortalSupport.playlistIdFromChannelId(id)
    val prefix = playlistId.ifBlank { "default" }
    val keys = LinkedHashSet<String>()

    fun addKey(kind: String, value: String?) {
        val normalized = value
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
            ?: return
        keys += "$prefix|$kind:$normalized"
    }

    addKey("epg", source.epgId)
    addKey("tvg", source.tvgName)
    source.variantKey
        ?.takeIf { it != source.id }
        ?.let { addKey("variant", it) }
    addKey(
        "name",
        name
            .substringAfter('|', missingDelimiterValue = name)
            .replaceLiteral(LiveTvScreenRegexes.QUALITY_REMOVAL, " ")
            .replaceLiteral(LiveTvScreenRegexes.MULTI_SPACE, " ")
            .trim()
    )

    return keys.toList()
}

private fun looksLikeMpegTsUrl(url: String): Boolean {
    val lower = url.lowercase()
    val path = lower.substringBefore('?')
    if (path.endsWith(".m3u8") || "output=m3u8" in lower) return false
    if (
        path.endsWith(".ts") ||
        path.endsWith("timeshift.php") ||
        "output=ts" in lower ||
        path.contains("/timeshift/")
    ) return true

    val segments = path
        .substringAfter("://", missingDelimiterValue = "")
        .substringAfter('/', missingDelimiterValue = "")
        .trim('/')
        .split('/')
        .filter { it.isNotBlank() }
    return segments.size >= 4 &&
        segments.first().equals("live", ignoreCase = true) &&
        segments.last().substringBefore('.').toIntOrNull() != null
}

private fun IptvProgram.shiftedForCatchup(offsetMs: Long): IptvProgram {
    val latestStartOffset = (endUtcMillis - startUtcMillis - 1_000L).coerceAtLeast(0L)
    val safeOffset = offsetMs.coerceIn(0L, latestStartOffset)
    if (safeOffset <= 0L) return this
    return copy(startUtcMillis = (startUtcMillis + safeOffset).coerceAtMost(endUtcMillis - 1_000L))
}

private fun IptvChannel.catchupUrlAnchorOffset(offsetMs: Long): Long {
    val safeOffset = offsetMs.coerceAtLeast(0L)
    val type = catchupType?.trim()?.lowercase().orEmpty()
    val usesMinuteStart = type in setOf("xtream", "xc", "xciptv", "timeshift") ||
        xtreamStreamId != null ||
        streamUrl.contains("/live/", ignoreCase = true)
    return if (usesMinuteStart) {
        safeOffset - (safeOffset % CatchupUrlAnchorGranularityMs)
    } else {
        safeOffset
    }
}

private fun IptvChannel.catchupInSegmentSeekOffset(offsetMs: Long): Long {
    val safeOffset = offsetMs.coerceAtLeast(0L)
    return (safeOffset - catchupUrlAnchorOffset(safeOffset)).coerceAtLeast(0L)
}

private fun EnrichedChannel?.supportsCatchupHistory(): Boolean {
    val source = this?.source ?: return false
    if (source.catchupDays > 0) return true
    if (!source.catchupType.isNullOrBlank() || !source.catchupSource.isNullOrBlank()) return true
    return source.streamUrl.contains("/timeshift/", ignoreCase = true)
        || source.xtreamStreamId != null
        || source.streamUrl.contains("/live/", ignoreCase = true)
}

private fun EnrichedChannel.hasExplicitCatchupSource(): Boolean {
    val source = this.source
    if (source.catchupDays > 0) return true
    if (!source.catchupType.isNullOrBlank() || !source.catchupSource.isNullOrBlank()) return true
    return source.streamUrl.contains("/timeshift/", ignoreCase = true)
}

private fun catchupQualityRank(channel: EnrichedChannel): Int = when (channel.quality) {
    Quality.K4 -> 4
    Quality.FHD -> 3
    Quality.HD -> 2
    Quality.SD -> 1
    Quality.UNKNOWN -> 0
}

private fun catchupPlaybackVariant(
    channel: EnrichedChannel,
    channels: List<EnrichedChannel>
): EnrichedChannel {
    if (channel.hasExplicitCatchupSource()) return channel
    val key = variantGroupKey(channel)
    return channels
        .asSequence()
        .filter { it.id != channel.id && variantGroupKey(it) == key }
        .filter { it.hasExplicitCatchupSource() }
        .maxWithOrNull(
            compareBy<EnrichedChannel> { it.source.catchupDays }
                .thenBy { catchupQualityRank(it) }
        )
        ?: channel
}

@Composable
private fun LiveTvRenderBoundary(groupNames: Map<String, String> = emptyMap(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalLiveGroupNames provides groupNames, content = content)
}

@Composable
fun LiveTvScreen(
    viewModel: TvViewModel = hiltViewModel(),
    currentProfile: Profile? = null,
    initialChannelId: String? = null,
    initialStreamUrl: String? = null,
    onFullscreenChanged: (Boolean) -> Unit = {},
    onNavigateToHome: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToIptvSettings: (() -> Unit)? = null,
    onNavigateToDetails: (com.arflix.tv.data.model.MediaType, Int) -> Unit = { _, _ -> },
    onSwitchProfile: () -> Unit = {},
    onSubScreenChanged: (Boolean) -> Unit = {},
    onBack: () -> Unit = {},
) {
    // Lifecycle-aware collection so the screen stops draining state updates
    // the instant the user backs out — matters on a long-running IPTV flow
    // where the ViewModel pushes EPG refreshes every few seconds.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val installedSportsAddons by viewModel.sportsAddons.installedAddons.collectAsStateWithLifecycle(initialValue = emptyList())
    val sportsAddonInstallations = remember(installedSportsAddons) {
        installedSportsAddons.filter { com.arflix.tv.data.model.sportsEventCatalogs(it).isNotEmpty() }
    }
    val currentUiState by rememberUpdatedState(state)
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    // Hebrew/Arabic mirror the layout; the D-pad handlers below are written for
    // LTR, so physical Left/Right are swapped through mirrorHorizontalForRtl.
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val deviceType = LocalDeviceType.current
    val isTouchDevice = deviceType.isTouchDevice()
    val useTouchRail = isTouchDevice && configuration.smallestScreenWidthDp < 600
    val showTopBar = !isTouchDevice
    val contentTopPadding = if (showTopBar) LiveDims.ContentTopInset else 0.dp
    val coroutineScope = rememberCoroutineScope()
    // Ticks on each minute boundary. Every tick recomposes the whole Live TV screen,
    // and guide times are shown to the minute, so a 30-second tick only doubled the
    // work without changing anything on screen.
    val guideClockMillis by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(liveClockDelayToNextMinute(System.currentTimeMillis()))
            value = System.currentTimeMillis()
        }
    }
    var selectedCategoryId by rememberSaveable {
        mutableStateOf(
            LiveTvStartup.startupCategoryHint(
                lastGroupName = state.tvSession.lastGroupName,
                hasFavorites = state.snapshot.favoriteChannels.isNotEmpty(),
            )
        )
    }
    var currentMode by rememberSaveable {
        mutableStateOf(LiveTvStartup.initialMode(isTouchDevice, initialChannelId, initialStreamUrl))
    }
    var startupCategoryApplied by rememberSaveable { mutableStateOf(false) }
    var selectedProviderId by rememberSaveable { mutableStateOf("all") }
    val categoryScope = "${currentProfile?.id}|$selectedProviderId|$selectedCategoryId"
    val recents = remember { mutableStateOf<LinkedHashSet<String>>(LinkedHashSet()) }
    val favSet = remember(state.snapshot.favoriteChannels) { state.snapshot.favoriteChannels.toSet() }
    // The ordered list, kept separately from favSet: a Set compares equal after a reorder,
    // so anything keyed on favSet alone never notices "move up/down" and the favourites
    // rail keeps its old order.
    val favoriteOrderIds = state.snapshot.favoriteChannels
    val favoriteRank = remember(favoriteOrderIds) {
        favoriteOrderIds.withIndex().associate { (index, id) -> id to index }
    }
    val hiddenGroupSet = remember(state.snapshot.hiddenGroups) { state.snapshot.hiddenGroups.toSet() }
    val lockedGroupSet = remember(state.lockedGroups) { state.lockedGroups.toSet() }
    var unlockedGroupKeys by remember { mutableStateOf(emptySet<String>()) }
    val restrictedGroupSet = remember(lockedGroupSet, unlockedGroupKeys) {
        lockedGroupSet - unlockedGroupKeys
    }
    LaunchedEffect(state.tvSession.recentChannelIds, state.tvSession.lastChannelId) {
        val persistedRecents = state.tvSession.recentChannelIds
            .ifEmpty { listOfNotNull(state.tvSession.lastChannelId.takeIf { it.isNotBlank() }) }
        if (persistedRecents.isNotEmpty()) {
            recents.value = LinkedHashSet<String>().apply {
                persistedRecents.forEach { id ->
                    if (id.isNotBlank()) add(id)
                }
                while (size > 40) remove(first())
            }
        }
    }

    // Enrichment runs on a background dispatcher and is published through state
    // — avoids blocking recomposition for 10k+ playlists. Result is cached in
    // the ViewModel so re-visits to the TV page are instant (no 2-3s stall).
    val enrichedState = remember {
        mutableStateOf<EnrichedChannels>(
            (viewModel.cachedEnrichedChannels as? EnrichedChannels) ?: EnrichedChannels.Empty
        )
    }
    var pagedLoadedLimit by rememberSaveable { mutableIntStateOf(ChannelInitialLoadedRows) }
    val pagedLimitsByCategory = remember { LinkedHashMap<String, Int>() }
    var pagedLimitScope by rememberSaveable { mutableStateOf("") }
    var lastKnownPagedTotal by rememberSaveable { mutableIntStateOf(0) }
    var lastKnownPlaylistGroupCounts by remember {
        mutableStateOf<List<Triple<String, String, Int>>>(emptyList())
    }
    LaunchedEffect(categoryScope) {
        if (pagedLimitScope != categoryScope) {
            if (pagedLimitScope.isNotEmpty()) pagedLimitsByCategory[pagedLimitScope] = pagedLoadedLimit
            pagedLoadedLimit = pagedLimitsByCategory.remove(categoryScope) ?: ChannelInitialLoadedRows
            pagedLimitScope = categoryScope
            while (pagedLimitsByCategory.size > 16) pagedLimitsByCategory.remove(pagedLimitsByCategory.keys.first())
        }
    }
    LaunchedEffect(
        state.snapshot.channels,
        hiddenGroupSet,
        state.snapshot.groupOrder,
        // Ordered list, not favSet: the body sorts favourites by their stored rank, and a
        // Set key compares equal after a reorder so "move up/down" would never rebuild.
        favoriteOrderIds,
    ) {
        val snapshot = state.snapshot.channels
        var pagedTotal = withContext(Dispatchers.IO) {
            if (viewModel.iptvRepository.pagedChannelsReady()) {
                viewModel.iptvRepository.pagedChannelCount(null)
            } else {
                0
            }
        }
        // Paint the available startup snapshot before waiting for a large paged
        // store to finish indexing. The upgrade poll below used to hold even a
        // complete small playlist for 20 x 250 ms, leaving the guide empty for
        // five seconds despite all channels already being cached.
        if (snapshot.isNotEmpty() && pagedTotal <= 10_000) {
            val fastValue = withContext(Dispatchers.Default) {
                buildFastStartupChannelState(
                    channels = snapshot,
                    favorites = favSet,
                    recents = recents.value,
                    hiddenGroups = hiddenGroupSet,
                    groupOrder = state.snapshot.groupOrder,
                )
            }
            enrichedState.value = fastValue
        }
        if (snapshot.size in 1..500 && pagedTotal <= 10_000) {
            var attempt = 0
            while (attempt < 20 && pagedTotal <= 10_000) {
                delay(250L)
                pagedTotal = withContext(Dispatchers.IO) {
                    if (viewModel.iptvRepository.pagedChannelsReady()) {
                        viewModel.iptvRepository.pagedChannelCount(null)
                    } else {
                        0
                    }
                }
                if (pagedTotal > 10_000) {
                    System.err.println("[IPTV-PagedUI] paged store became ready after ${attempt + 1} checks total=$pagedTotal snapshot=${snapshot.size}")
                }
                attempt++
            }
        }
        if (pagedTotal > 0) {
            // 0 when the list got short, e.g. after removing an add-on with a long one.
            lastKnownPagedTotal = if (pagedTotal > 10_000) pagedTotal else 0
        } else if (lastKnownPagedTotal > 10_000) {
            // The paged channel store can briefly report "not ready" during a
            // category switch even though the full IPTV index was already shown.
            // Do not let that transient state collapse the guide back to the
            // tiny startup snapshot; keep serving category windows from the
            // paged path using the last verified total.
            pagedTotal = lastKnownPagedTotal
        }
        System.err.println("[IPTV-PagedUI] snapshot=${snapshot.size} pagedTotal=$pagedTotal loadedLimit=$pagedLoadedLimit")
        if (pagedTotal > 10_000) {
            val storeRevision = withContext(Dispatchers.IO) {
                viewModel.iptvRepository.pagedChannelStoreUpdatedAtMs()
            }
            val signature = buildString {
                append("paged:")
                append(pagedTotal)
                append(":all")
                append(':')
                append(storeRevision)
                append(':')
                append(hiddenGroupSet.hashCode())
                append(':')
                append(state.snapshot.groupOrder.hashCode())
            }
            if (viewModel.cachedChannelsSignature == signature &&
                viewModel.cachedEnrichedChannels is EnrichedChannels
            ) {
                enrichedState.value = viewModel.cachedEnrichedChannels as EnrichedChannels
                return@LaunchedEffect
            }
            // The base shell stays deliberately small and stable. The selected
            // category owns its own growing window below; tying this shell to
            // focus/session/recents caused every channel tune to rebuild it.
            val pageLimit = ChannelInitialLoadedRows
            val freshGroupCounts = withContext(Dispatchers.IO) { viewModel.iptvRepository.pagedPlaylistGroupCounts() }
            val groupCounts = if (freshGroupCounts.isNotEmpty()) {
                lastKnownPlaylistGroupCounts = freshGroupCounts
                freshGroupCounts
            } else {
                lastKnownPlaylistGroupCounts
            }
            if (freshGroupCounts.isEmpty() && groupCounts.isNotEmpty()) {
                System.err.println("[IPTV-PagedUI] using cached group counts while paged store refreshes")
            }
            val window = withContext(Dispatchers.IO) {
                loadPagedChannelWindow(
                    repository = viewModel.iptvRepository,
                    categoryId = "all",
                    pageLimit = pageLimit,
                    pagedTotal = pagedTotal,
                    groupCounts = groupCounts,
                    tree = enrichedState.value.tree,
                    favorites = favoriteOrderIds,
                    recents = recents.value.toList().asReversed(),
                )
            }
            val value = withContext(Dispatchers.Default) {
                buildPagedStartupChannelState(
                    channels = window,
                    totalChannelCount = pagedTotal,
                    playlistGroupCounts = groupCounts,
                    favorites = favSet,
                    recents = recents.value,
                    hiddenGroups = hiddenGroupSet,
                    groupOrder = state.snapshot.groupOrder,
                )
            }
            enrichedState.value = value
            viewModel.cachedEnrichedChannels = value
            viewModel.cachedChannelsSignature = signature
            System.err.println(
                "[IPTV-FirstPaint] rows=${window.size} total=$pagedTotal category=all revision=$storeRevision"
            )
            return@LaunchedEffect
        }
        if (snapshot.isEmpty()) {
            if (state.isConfigured && enrichedState.value !== EnrichedChannels.Empty) {
                System.err.println(
                    "[IPTV-UI] Skipping transient empty snapshot; reusing previous enriched channels"
                )
                return@LaunchedEffect
            }
            enrichedState.value = EnrichedChannels.Empty
            return@LaunchedEffect
        }
        // Skip re-enrichment if we already have a cache for the same playlist.
        val signature = "${snapshot.size}:${snapshot.firstOrNull()?.id}:${snapshot.lastOrNull()?.id}:${hiddenGroupSet.hashCode()}:${state.snapshot.groupOrder.hashCode()}"
        if (viewModel.cachedChannelsSignature == signature &&
            viewModel.cachedEnrichedChannels is EnrichedChannels
        ) {
            enrichedState.value = viewModel.cachedEnrichedChannels as EnrichedChannels
            return@LaunchedEffect
        }

        val initialValue = withContext(Dispatchers.Default) {
            buildFastStartupChannelState(
                channels = snapshot,
                favorites = favSet,
                recents = recents.value,
                hiddenGroups = hiddenGroupSet,
                groupOrder = state.snapshot.groupOrder,
            )
        }
        enrichedState.value = initialValue
        if (snapshot.size > 10_000) {
            viewModel.cachedEnrichedChannels = initialValue
            viewModel.cachedChannelsSignature = signature
            return@LaunchedEffect
        }
        val enriched = withContext(Dispatchers.Default) {
            snapshot.mapIndexed { idx, ch -> ch.enrich(idx + 1) }
        }
        val index = withContext(Dispatchers.Default) { buildCategoryIndex(enriched, hiddenGroupSet) }
        val tree = withContext(Dispatchers.Default) {
            buildCategoryTree(
                channels = enriched,
                favoritesCount = favSet.count { index.isVisibleNonAdultChannel(it) },
                recentCount = recents.value.count { index.isVisibleNonAdultChannel(it) },
                hiddenGroups = hiddenGroupSet,
                groupOrder = state.snapshot.groupOrder,
            )
        }
        val value = EnrichedChannels(all = enriched, tree = tree, index = index)
        enrichedState.value = value
        viewModel.cachedEnrichedChannels = value
        viewModel.cachedChannelsSignature = signature
    }
    // Re-evaluate only dynamic counts when favorites/recents change.
    LaunchedEffect(favSet, hiddenGroupSet, state.snapshot.groupOrder, recents.value, enrichedState.value.all) {
        val current = enrichedState.value
        if (current === EnrichedChannels.Empty) return@LaunchedEffect
        val fullAllCount = current.tree.countForCategory("all") ?: current.all.size
        if (fullAllCount > current.all.size) {
            val updatedTop = current.tree.top.map { category ->
                when (category.id) {
                    "fav" -> category.copy(count = favSet.size)
                    "recent" -> category.copy(count = recents.value.size)
                    else -> category
                }
            }
            val allExistingGroups = (current.tree.global.categories + current.tree.hidden.categories).distinctBy { it.id }
            val (nowHidden, nowVisible) = allExistingGroups.partition { category ->
                val groupName = category.playlistGroupName ?: category.label
                val playlistId = category.playlistId.orEmpty()
                val compositeKey = if (playlistId.isNotBlank()) {
                    com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, groupName)
                } else null
                (compositeKey != null && compositeKey in hiddenGroupSet) ||
                    groupName in hiddenGroupSet ||
                    category.label in hiddenGroupSet
            }
            val orderMap = if (state.snapshot.groupOrder.isNotEmpty()) {
                state.snapshot.groupOrder.asSequence()
                    .flatMap { rawOrder ->
                        val trimmed = rawOrder.trim()
                        val gName = com.arflix.tv.data.model.PlaylistGroupKey(trimmed).groupName
                        sequenceOf(trimmed, playlistGroupLabel(gName))
                    }
                    .distinct()
                    .withIndex()
                    .associate { (index, key) -> key to index }
            } else null

            fun sortGroupList(list: List<LiveCategory>): List<LiveCategory> {
                if (orderMap == null) return list
                return list.sortedWith(
                    compareBy { category ->
                        val groupName = category.playlistGroupName ?: category.label
                        val playlistId = category.playlistId.orEmpty()
                        val compositeKey = if (playlistId.isNotBlank()) {
                            com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, groupName)
                        } else null
                        val label = playlistGroupLabel(groupName)
                        (compositeKey?.let { orderMap[it] })
                            ?: orderMap[label]
                            ?: orderMap[category.label]
                            ?: Int.MAX_VALUE
                    }
                )
            }

            val updatedTree = current.tree.copy(
                top = updatedTop,
                global = LiveSection("playlist", "PLAYLIST", sortGroupList(nowVisible)),
                hidden = LiveSection("hidden", "HIDDEN", sortGroupList(nowHidden)),
            )
            if (updatedTree != current.tree) {
                val updated = current.copy(tree = updatedTree)
                enrichedState.value = updated
                viewModel.cachedEnrichedChannels = updated
            }
            return@LaunchedEffect
        }
        val tree = withContext(Dispatchers.Default) {
            buildCategoryTree(
                channels = current.all,
                favoritesCount = favSet.count { current.index.isVisibleNonAdultChannel(it) },
                recentCount = recents.value.count { current.index.isVisibleNonAdultChannel(it) },
                hiddenGroups = hiddenGroupSet,
                groupOrder = state.snapshot.groupOrder,
            )
        }
        enrichedState.value = current.copy(tree = tree)
    }

    val providerFilters = remember(state.config, enrichedState.value.all, lastKnownPlaylistGroupCounts) {
        buildTvProviderFilters(state.config, enrichedState.value.all, lastKnownPlaylistGroupCounts)
    }
    val playlistCategorySections = remember(state.config, enrichedState.value.tree.global.categories, hiddenGroupSet) {
        buildPlaylistCategorySections(state.config, enrichedState.value.tree.global.categories, hiddenGroupSet)
    }
    LaunchedEffect(playlistCategorySections, selectedProviderId, currentMode, isTouchDevice) {
        if (!isTouchDevice &&
            currentMode != LiveTvStartup.LiveTvMode.GroupHome &&
            playlistCategorySections.isNotEmpty() &&
            selectedProviderId != "all"
        ) {
            selectedProviderId = "all"
        }
    }
    LaunchedEffect(providerFilters, selectedProviderId) {
        if (providerFilters.isEmpty() || providerFilters.none { it.id == selectedProviderId || it.id == selectedProviderId.removePrefix("source:") }) {
            selectedProviderId = "all"
        }
    }

    val quickGuideRows = rememberQuickGuideRows(viewModel.iptvRepository, currentProfile?.id, selectedProviderId, state.config,
        enrichedState.value.all, lastKnownPagedTotal, state.snapshot.loadedAt, favoriteOrderIds, recents.value, hiddenGroupSet, restrictedGroupSet)
    val visibleEnrichedState = remember { mutableStateOf(EnrichedChannels.Empty) }
    LaunchedEffect(
        enrichedState.value,
        selectedProviderId,
        favSet,
        hiddenGroupSet,
        state.snapshot.groupOrder,
        recents.value,
        state.config,
        restrictedGroupSet,
    ) {
        val current = enrichedState.value
        if (current === EnrichedChannels.Empty) {
            visibleEnrichedState.value = EnrichedChannels.Empty
            return@LaunchedEffect
        }
        if (selectedProviderId == "all") {
            val index = withContext(Dispatchers.Default) {
                buildCategoryIndex(current.all, hiddenGroupSet, restrictedGroupSet)
            }
            visibleEnrichedState.value = current.copy(index = index)
            return@LaunchedEffect
        }
        val visibleChannels = withContext(Dispatchers.Default) {
            current.all.filter(providerMatcher(selectedProviderId, state.config))
        }
        val index = withContext(Dispatchers.Default) {
            buildCategoryIndex(visibleChannels, hiddenGroupSet, restrictedGroupSet)
        }
        val tree = withContext(Dispatchers.Default) {
            val targetId = selectedProviderId.removePrefix("source:")
            val matchedGlobal = current.tree.global.categories.filter {
                it.playlistId == selectedProviderId || it.playlistId == targetId ||
                    it.id.startsWith("grp:$selectedProviderId:") || it.id.startsWith("grp:$targetId:")
            }
            if (matchedGlobal.isNotEmpty() || current.tree.hidden.categories.any {
                it.playlistId == selectedProviderId || it.playlistId == targetId ||
                    it.id.startsWith("grp:$selectedProviderId:") || it.id.startsWith("grp:$targetId:")
            }) {
                val matchedHidden = current.tree.hidden.categories.filter {
                    it.playlistId == selectedProviderId || it.playlistId == targetId ||
                        it.id.startsWith("grp:$selectedProviderId:") || it.id.startsWith("grp:$targetId:")
                }
                val totalCount = matchedGlobal.sumOf { it.count }
                val updatedTop = current.tree.top.map { cat ->
                    when (cat.id) {
                        "all" -> cat.copy(count = totalCount)
                        "fav" -> cat.copy(count = favSet.count { index.isVisibleNonAdultChannel(it) })
                        "recent" -> cat.copy(count = recents.value.count { index.isVisibleNonAdultChannel(it) })
                        else -> cat
                    }
                }
                current.tree.copy(
                    top = updatedTop,
                    global = current.tree.global.copy(categories = matchedGlobal),
                    hidden = current.tree.hidden.copy(categories = matchedHidden),
                )
            } else {
                buildCategoryTree(
                    channels = visibleChannels,
                    favoritesCount = favSet.count { index.isVisibleNonAdultChannel(it) },
                    recentCount = recents.value.count { index.isVisibleNonAdultChannel(it) },
                    hiddenGroups = hiddenGroupSet,
                    groupOrder = state.snapshot.groupOrder,
                )
            }
        }
        visibleEnrichedState.value = EnrichedChannels(all = visibleChannels, tree = tree, index = index)
    }
    // quickGuideRows: a deleted folder has to give up the selection.
    LaunchedEffect(hiddenGroupSet, selectedCategoryId, visibleEnrichedState.value.tree, favSet, quickGuideRows) {
        val tree = visibleEnrichedState.value.tree
        if (selectedCategoryId == "fav" && favSet.isEmpty()) {
            selectedCategoryId = "all"
        } else if (tree.top.isNotEmpty() && selectedCategoryId != "all" &&
            (tree.byId(selectedCategoryId) == null || tree.hidden.categories.any { it.id == selectedCategoryId })
        ) {
            selectedCategoryId = "all"
        }
    }
    val mobileGroupList = remember(
        visibleEnrichedState.value.tree,
        playlistCategorySections,
        hiddenGroupSet,
        state.snapshot.groupOrder,
        selectedProviderId,
    ) {
        liveMobileGroupList(visibleEnrichedState.value.tree, playlistCategorySections, hiddenGroupSet, state.snapshot.groupOrder, selectedProviderId)
    }
    // Selected category (persist across nav). Defaults to "all".
    val hasProfile = currentProfile != null
    val maxTopBarIndex = topBarMaxIndex(hasProfile)
    // TV opens in the guide itself, on the last channel; the category menu is one press to the left.
    var focusZone by rememberSaveable { mutableStateOf(if (isTouchDevice) LiveTvFocusZone.CATEGORY_LIST else LiveTvFocusZone.EPG) }
    // Kept here: full screen takes the guide off the page, and it comes back as it was.
    val guideState = remember(currentProfile?.id) { GuideSurfaceState(System.currentTimeMillis()) }
    val sportsBoardState = remember(currentProfile?.id) { SportsBoardState() }
    val topBarReveal = com.arflix.tv.ui.components.rememberTopBarReveal(focusZone == LiveTvFocusZone.TOPBAR)
    // Not saved: coming back to this page puts the menu cursor on this page again.
    var topBarFocusIndex by remember {
        mutableIntStateOf(topBarSelectedIndex(SidebarItem.TV, hasProfile).coerceIn(0, maxTopBarIndex))
    }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(topBarFocusIndex, hasProfile) { topBarFocusIndex = it }
    val topBarFocusRequester = remember { FocusRequester() }
    var lastGuideUserNavigationAt by remember { mutableLongStateOf(0L) }
    fun noteGuideUserNavigation() {
        lastGuideUserNavigationAt = System.currentTimeMillis()
    }
    fun isGuideUserNavigating(): Boolean =
        System.currentTimeMillis() - lastGuideUserNavigationAt < 2_500L

    // Category switches are served from prebuilt buckets. Favorites and
    // recents remain ordered dynamic lists, but they are simple id lookups.
    val filteredChannelsState = remember { mutableStateOf<List<EnrichedChannel>>(emptyList()) }
    // Manual channel order per category, set in ARVIO Web Settings and synced through the cloud.
    val manualChannelOrder by remember(viewModel) { viewModel.iptvRepository.observeChannelOrder() }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    // Category names set in ARVIO Web Settings; keys keep the playlist's own names.
    val liveGroupNames by remember(viewModel) { viewModel.iptvRepository.observeGroupNames() }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    // The user's guide fixes: a channel showing another channel's guide (or none), and
    // per-playlist time offsets. Applied where the guide is read, never to stored data.
    val guideFixes by remember(viewModel) { viewModel.iptvRepository.observeGuideFixes() }
        .collectAsStateWithLifecycle(initialValue = com.arflix.tv.data.repository.IptvGuideFixes())
    // Issue #1058: a channel that several sources carry shows once in "All channels";
    // the source picker and the automatic failover reach the other copies.
    val mergeSourceChannelsSetting by remember(viewModel) { viewModel.iptvRepository.observeMergeSourceChannels() }
        .collectAsStateWithLifecycle(initialValue = true)
    val mergeSourceChannels = mergeSourceChannelsSetting && selectedProviderId == "all" && providerFilters.size > 2
    val mergedCopies = rememberMergedSourceCopies(
        repository = viewModel.iptvRepository,
        enabled = mergeSourceChannels,
        pagedTotal = lastKnownPagedTotal,
        snapshotLoadedAt = state.snapshot.loadedAt,
        channels = visibleEnrichedState.value.all,
        excludedGroups = remember(hiddenGroupSet, restrictedGroupSet) { hiddenGroupSet + restrictedGroupSet },
    )
    val mergedCopyCount = mergedCopies.count
    val memoryMergedCopyIds = mergedCopies.memoryIds
    var filteredChannelsCategoryKey by remember { mutableStateOf<String?>(null) }
    var filteredChannelsScopeKey by remember { mutableStateOf(categoryScope) }
    val recentsFilterKey = if (selectedCategoryId == "recent") recents.value else Unit
    LaunchedEffect(
        visibleEnrichedState.value.index,
        visibleEnrichedState.value.tree,
        selectedCategoryId,
        // Ordered list, not favSet: channelsFor() below emits favourites in the order it
        // is handed, but a Set key compares equal after a reorder, so this effect never
        // re-ran and "move up/down" left the rail visually unchanged.
        favoriteOrderIds,
        recentsFilterKey,
        quickGuideRows,
        pagedLoadedLimit,
        state.snapshot.sortOrder,
        hiddenGroupSet,
        restrictedGroupSet,
        lastKnownPagedTotal,
        lastKnownPlaylistGroupCounts,
        manualChannelOrder,
        mergeSourceChannels,
        mergedCopyCount,
        memoryMergedCopyIds,
    ) {
        val tree = visibleEnrichedState.value.tree
        val categoryCount = when (selectedCategoryId) {
            "all" -> {
                val provCount = if (selectedProviderId != "all") {
                    providerFilters.firstOrNull { it.id == selectedProviderId || it.id == selectedProviderId.removePrefix("source:") }?.count
                } else null
                provCount ?: ((lastKnownPagedTotal.takeIf { it > 0 }
                    ?: tree.countForCategory("all")
                    ?: 0) - mergedCopyCount).coerceAtLeast(0)
            }
            else -> tree.countForCategory(selectedCategoryId) ?: 0
        }
        if (isChannelListCategory(selectedCategoryId)) {
            filteredChannelsCategoryKey = selectedCategoryId
            filteredChannelsScopeKey = categoryScope
            filteredChannelsState.value = quickGuideRows[selectedCategoryId].orEmpty()
            return@LaunchedEffect
        }
        var result = withContext(Dispatchers.Default) {
            val channels = visibleEnrichedState.value.index.channelsFor(
                categoryId = selectedCategoryId,
                favorites = state.snapshot.favoriteChannels,
                recents = recents.value,
            )
            // Categories that span sources ("All", countries); a playlist's own group stays whole.
            if (!selectedCategoryId.startsWith("grp:") && memoryMergedCopyIds.isNotEmpty()) {
                channels.filterNot { it.id in memoryMergedCopyIds }
            } else {
                channels
            }
        }
        val targetPageLimit = if (categoryCount > ChannelInitialLoadedRows && isTouchDevice) {
            maxOf(pagedLoadedLimit, 300)
        } else {
            pagedLoadedLimit
        }
        val expectedWindowSize = if (selectedCategoryId == "all" && (categoryCount <= 10_000 && lastKnownPagedTotal <= 10_000)) {
            categoryCount
        } else {
            minOf(categoryCount, targetPageLimit).coerceAtLeast(0)
        }
        val effectivePageLimit = if (selectedCategoryId == "all" && (categoryCount <= 10_000 && lastKnownPagedTotal <= 10_000)) {
            categoryCount
        } else {
            targetPageLimit
        }
        val needsPagedWindow = (lastKnownPagedTotal > 0 || state.snapshot.channels.isNotEmpty()) &&
            categoryCount > 0 &&
            (result.size < expectedWindowSize || (result.size <= ChannelInitialLoadedRows && categoryCount > ChannelInitialLoadedRows)) &&
            (selectedCategoryId == "all" || selectedCategoryId.startsWith("grp:"))
        if (needsPagedWindow) {
            // Keep the full category tree stable and read only the selected
            // window. Previously the outer channel-state effect and this
            // effect both queried/rebuilt the same category, producing several
            // seconds of main-thread recomposition on a 50k playlist.
            val directChannels = withContext(Dispatchers.IO) {
                loadPagedChannelWindow(
                    repository = viewModel.iptvRepository,
                    categoryId = selectedCategoryId,
                    pageLimit = effectivePageLimit,
                    pagedTotal = lastKnownPagedTotal,
                    groupCounts = lastKnownPlaylistGroupCounts,
                    tree = tree,
                    favorites = favoriteOrderIds,
                    recents = recents.value.toList().asReversed(),
                    excludedGroups = hiddenGroupSet + restrictedGroupSet,
                    providerId = selectedProviderId,
                    hideMergedCopies = mergeSourceChannels,
                )
            }
            if (directChannels.isNotEmpty()) {
                System.err.println(
                    "[IPTV-PagedWindow] loaded category=$selectedCategoryId " +
                        "rows=${directChannels.size}/$categoryCount"
                )
                result = withContext(Dispatchers.Default) {
                    directChannels.mapIndexed { index, channel -> channel.enrichForFastStartup(index + 1) }
                }
            }
        }
        if (result.isEmpty() &&
            categoryCount > 0 &&
            filteredChannelsCategoryKey == selectedCategoryId &&
            filteredChannelsState.value.isNotEmpty()
        ) {
            System.err.println(
                "[IPTV-PagedWindow] keeping previous filtered rows while category window rebuilds " +
                    "category=$selectedCategoryId count=$categoryCount"
            )
            result = filteredChannelsState.value
        }
        filteredChannelsCategoryKey = selectedCategoryId
        // Publish the scope with its rows, not with the pending selection:
        // outgoing one-row favorites would clamp the restored All position.
        filteredChannelsScopeKey = categoryScope
        filteredChannelsState.value = prepareGuideChannels(
            result, selectedCategoryId, state.snapshot.sortOrder, hiddenGroupSet, restrictedGroupSet, manualChannelOrder
        )
    }
    val visibleChannels = visibleEnrichedState.value.all
    val accessibleVisibleChannels = remember(visibleChannels, restrictedGroupSet) {
        if (restrictedGroupSet.isEmpty()) visibleChannels
        else visibleChannels.filterNot { isRestrictedPlaylistGroup(it, restrictedGroupSet) }
    }
    // Variant grouping + collapsing + index building are O(channels). Doing them
    // synchronously in composition froze the main thread for ~10s on very large
    // playlists (50k+ channels) — the cause of janky navigation AND live-TV
    // buffering (a frozen main thread starves the player) AND the guide appearing
    // to "not load" (arriving EPG state couldn't be rendered while frozen).
    // Compute them on a background dispatcher and publish via state. Downstream
    // code tolerates an empty map/list for the one frame before this fills.
    // For very large playlists, building variant groups + collapsed copies creates
    // several more full-size (50k+) collections. With the device heap capped at
    // 384MB that tips it into a blocking-GC spiral (multi-second main-thread freezes
    // = janky nav + live-TV buffering + the guide unable to render). Above this
    // threshold we skip variant work entirely and show channels uncollapsed, reusing
    // the existing lists (no extra copies). Smaller lists keep variant collapsing.
    val variantCollapseLimit = 8_000
    val variantGroupsState = remember { mutableStateOf<Map<String, List<EnrichedChannel>>>(emptyMap()) }
    val allDisplayChannelsState = remember { mutableStateOf<List<EnrichedChannel>>(emptyList()) }
    LaunchedEffect(accessibleVisibleChannels) {
        if (accessibleVisibleChannels.isEmpty()) {
            variantGroupsState.value = emptyMap()
            allDisplayChannelsState.value = emptyList()
            return@LaunchedEffect
        }
        if (lastKnownPagedTotal > variantCollapseLimit || accessibleVisibleChannels.size > variantCollapseLimit) {
            variantGroupsState.value = emptyMap()
            allDisplayChannelsState.value = accessibleVisibleChannels
            return@LaunchedEffect
        }
        val groups = withContext(Dispatchers.Default) { buildVariantGroups(accessibleVisibleChannels) }
        val collapsed = withContext(Dispatchers.Default) { collapseChannelVariants(accessibleVisibleChannels, groups) }
        variantGroupsState.value = groups
        allDisplayChannelsState.value = collapsed
    }
    val variantGroups = variantGroupsState.value
    val allDisplayChannels = allDisplayChannelsState.value

    val filteredChannelsCollapsedState = remember { mutableStateOf<List<EnrichedChannel>>(emptyList()) }
    val filteredChannelIndexState = remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var displayedChannelsCategoryKey by remember { mutableStateOf<String?>(null) }
    var displayedChannelsScopeKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(filteredChannelsState.value, filteredChannelsCategoryKey, filteredChannelsScopeKey, variantGroups) {
        val categoryKey = filteredChannelsCategoryKey
        val scopeKey = filteredChannelsScopeKey
        val source = filteredChannelsState.value
        // No variant groups (large list) → reuse the source list as-is, no extra copy.
        val collapsed = if (variantGroups.isEmpty() || isChannelListCategory(categoryKey)) {
            source
        } else {
            withContext(Dispatchers.Default) { collapseChannelVariants(source, variantGroups) }
        }
        val index = withContext(Dispatchers.Default) {
            HashMap<String, Int>(collapsed.size).apply {
                collapsed.forEachIndexed { idx, channel -> put(channel.id, idx) }
            }
        }
        filteredChannelsCollapsedState.value = collapsed
        filteredChannelIndexState.value = index
        displayedChannelsCategoryKey = categoryKey
        displayedChannelsScopeKey = scopeKey
    }
    val filteredChannels = if (displayedChannelsScopeKey == categoryScope && displayedChannelsCategoryKey == selectedCategoryId) filteredChannelsCollapsedState.value else emptyList()
    val filteredChannelIndexById = if (displayedChannelsScopeKey == categoryScope && displayedChannelsCategoryKey == selectedCategoryId) filteredChannelIndexState.value else emptyMap()
    val selectedCategoryTotalCount = remember(
        visibleEnrichedState.value.tree,
        selectedCategoryId,
        filteredChannels.size,
        lastKnownPagedTotal,
        selectedProviderId,
        providerFilters,
        mergedCopyCount,
    ) {
        liveSelectedCategoryTotalCount(visibleEnrichedState.value.tree, selectedCategoryId, filteredChannels.size,
            lastKnownPagedTotal, selectedProviderId, providerFilters, mergedCopyCount)
    }
    val shouldWindowGuide = selectedCategoryTotalCount > CategoryFullGuideThreshold &&
        filteredChannels.size > CategoryFullGuideThreshold
    var guideWindowStart by rememberSaveable { mutableIntStateOf(0) }
    var guideWindowEnd by rememberSaveable { mutableIntStateOf(GuideInitialWindowRows) }
    fun setGuideWindow(window: Pair<Int, Int>) {
        val total = filteredChannels.size
        val start = window.first.coerceIn(0, total.coerceAtLeast(0))
        val end = window.second.coerceIn(start, total)
        guideWindowStart = start
        guideWindowEnd = end
    }
    fun requestGuideWindowAfter() {
        if (filteredChannels.size < selectedCategoryTotalCount) {
            pagedLoadedLimit = nextGuidePageLimit(
                filteredChannels.size, pagedLoadedLimit, selectedCategoryTotalCount
            )
        }
    }
    val baseVisibleChannelsById = visibleEnrichedState.value.index.byId
    val visibleChannelsById = remember(baseVisibleChannelsById, filteredChannels) {
        liveVisibleChannelsById(baseVisibleChannelsById, filteredChannels)
    }
    // Playing channel — default to the one we were navigated to, else the first
    // channel of the first non-empty category.
    var playingChannelId by rememberSaveable { mutableStateOf<String?>(initialChannelId) }
    // The channel we were on before the current one. Tracked in a single place
    // on purpose: five different paths change the channel (zapping, number
    // entry, the quick-zap list, the guide and the HUD buttons), and a
    // per-path copy would leave the toggle stale on whichever path was missed.
    var previousChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastTunedChannelId by rememberSaveable { mutableStateOf<String?>(initialChannelId) }
    KeepScreenOn(active = playingChannelId != null)
    // Treat the entire Live TV surface as latency-sensitive. Waiting until the
    // first channel starts leaves a gap where a large XMLTV backfill can claim
    // the database and make the guide appear frozen during initial navigation.
    DisposableEffect(viewModel) {
        viewModel.setLiveTvPlaybackActive(true)
        onDispose { viewModel.setLiveTvPlaybackActive(false) }
    }
    // Open on the channel the user last watched. The session already persists
    // lastChannelId, but nothing consumed it on entry, so Live TV always
    // started at the top of the list. Rules live in LiveTvStartup so they are
    // unit tested rather than only verifiable on a device.
    val startupChannelIds = remember(state.snapshot.channels) {
        LiveTvStartup.channelIds(state.snapshot.channels)
    }
    val resumeChannelId = LiveTvStartup.resumeChannelId(
        explicitChannelId = initialChannelId,
        lastChannelId = state.tvSession.lastChannelId,
        availableChannelIds = startupChannelIds,
    )
    var focusedChannelId by rememberSaveable { mutableStateOf<String?>(resumeChannelId) }
    var focusedProgramme by remember { mutableStateOf<Pair<EnrichedChannel, IptvProgram>?>(null) }
    // The focused row's channel object, reported by the row itself on focus. Not saveable —
    // it is rebuilt on the next focus event, and only the id needs to survive process death.
    // Only event handlers need the current row; keep it separate from settled UI selection.
    val focusedChannelObject = remember { arrayOfNulls<EnrichedChannel>(1) }
    var epgPrefetchAnchorId by rememberSaveable { mutableStateOf<String?>(resumeChannelId) }
    var startupChannelApplied by rememberSaveable(selectedProviderId) { mutableStateOf(false) }
    // A reminder or the calendar chose the channel; the startup channel must not replace it.
    var channelSwitchApplied by remember { mutableStateOf(false) }
    var playingCatchupProgram by remember { mutableStateOf<IptvProgram?>(null) }
    var catchupPlaybackOffsetMs by remember { mutableLongStateOf(0L) }
    var catchupReloadSignal by remember { mutableIntStateOf(0) }
    // Target of an in-stream catch-up seek into a later URL minute. Some timeshift servers
    // answer byte-range seeks past the part they have generated with 404s or HTML pages,
    // so when that seek fails or stalls we reopen the archive at the target minute instead.
    var pendingCatchupSeekReopenMs by remember { mutableStateOf<Long?>(null) }
    val rememberedChannelByCategory = remember { mutableMapOf<String, String>() }
    val focusCommitScope = rememberCoroutineScope()
    val mobileScrollCommitJob = remember { arrayOf<Job?>(null) }
    val pendingFocusCommit = remember { arrayOf<Pair<String, String>?>(null) }
    val focusCommitJob = remember { arrayOf<Job?>(null) }
    fun commitFocusedChannel(channel: EnrichedChannel) {
        // Recorded immediately, ahead of the debounce below: the long-press gesture needs
        // the focused row's actual channel object. Resolving it from
        // visibleEnrichedState.index.byId instead returns null for any favourite outside
        // the paged window, so the menu silently did nothing on those rows while the mouse
        // path — which gets the object straight from the row — still worked.
        focusedChannelObject[0] = channel
        pendingFocusCommit[0] = channel.id to categoryScope
        if (shouldWindowGuide) {
            val index = filteredChannelIndexById[channel.id]
            if (index != null && (index < guideWindowStart + 12 || index + 16 >= guideWindowEnd)) {
                setGuideWindow(guideWindowAround(index, filteredChannels.size))
            }
        }
        focusCommitJob[0]?.cancel()
        focusCommitJob[0] = focusCommitScope.launch {
            // Settle window before committing focus. Each commit fans out into the
            // EPG pipeline (per-channel HTTP fetch + JSON parse + guide merges) and a
            // wide recomposition. At 140ms the commit fired on EVERY step of a held
            // d-pad scroll, allocating millions of objects per sweep and dragging the
            // heap toward the cap (measured: 2s+ frames, 273 blocking GCs in 40
            // presses). 450ms skips the intermediate rows during continuous scrolling
            // and only commits where the user actually stops; visible focus highlight
            // still moves instantly (it's driven by Compose focus, not this commit).
            delay(450L)
            val (channelId, categoryId) = pendingFocusCommit[0] ?: return@launch
            if (focusedChannelId != channelId) {
                focusedChannelId = channelId
            }
            epgPrefetchAnchorId = channelId
            rememberedChannelByCategory[categoryId] = channelId
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            focusCommitJob[0]?.cancel()
            mobileScrollCommitJob[0]?.cancel()
        }
    }
    fun onGuideVisibleRange(first: Int, last: Int) {
        if (isTouchDevice && filteredChannels.isNotEmpty()) {
            val targetChannel = filteredChannels.getOrNull(first)
            if (targetChannel != null && targetChannel.id != epgPrefetchAnchorId) {
                mobileScrollCommitJob[0]?.cancel()
                mobileScrollCommitJob[0] = focusCommitScope.launch {
                    delay(300L)
                    if (epgPrefetchAnchorId != targetChannel.id) {
                        epgPrefetchAnchorId = targetChannel.id
                        rememberedChannelByCategory[categoryScope] = targetChannel.id
                    }
                }
            }
        }
        if (!shouldWindowGuide) {
            if (last >= filteredChannels.size - 16 && filteredChannels.size < selectedCategoryTotalCount) {
                requestGuideWindowAfter()
            }
            return
        }
        val start = (first - 36).coerceAtLeast(0)
        val end = (last + 72).coerceAtMost(filteredChannels.size)
        if (first < guideWindowStart + 12 || last + 16 >= guideWindowEnd) {
            setGuideWindow(start to end)
        }
        if (last >= filteredChannels.size - 16 && filteredChannels.size < selectedCategoryTotalCount) {
            requestGuideWindowAfter()
        }
    }
    val selectedDisplayChannelId = remember(focusedChannelId, playingChannelId, visibleChannelsById, variantGroups) {
        displayChannelIdFor(focusedChannelId ?: playingChannelId, visibleChannelsById, variantGroups)
    }
    val playingDisplayChannelId = remember(playingChannelId, visibleChannelsById, variantGroups) {
        displayChannelIdFor(playingChannelId, visibleChannelsById, variantGroups)
    }
    val indexedPlayingChannel = remember(playingChannelId, visibleEnrichedState.value, filteredChannels) {
        playingChannelId?.let { visibleEnrichedState.value.index.byId[it] }
            ?: filteredChannels.firstOrNull { it.id == playingChannelId }
    }
    var retainedPlayingChannel by remember { mutableStateOf<EnrichedChannel?>(null) }
    LaunchedEffect(playingChannelId, indexedPlayingChannel) {
        retainedPlayingChannel = when {
            playingChannelId == null -> null
            indexedPlayingChannel != null -> indexedPlayingChannel
            retainedPlayingChannel?.id == playingChannelId -> retainedPlayingChannel
            else -> retainedPlayingChannel
        }
    }
    // A channel handed to us by id (Home's Favorite TV row, launcher deep links) is
    // usually outside the currently paged category window, so neither the category
    // index nor filteredChannels can resolve it. Without the channel object we have no
    // source to hand IptvRepository, playback falls back to the unresolved raw URL and
    // tunes the wrong stream. Hydrate it straight from the SQLite channel store.
    LaunchedEffect(playingChannelId, indexedPlayingChannel) {
        val id = playingChannelId ?: return@LaunchedEffect
        if (indexedPlayingChannel != null || retainedPlayingChannel?.id == id) return@LaunchedEffect
        val hydrated = withContext(Dispatchers.IO) {
            runCatching {
                viewModel.iptvRepository.pagedChannelsByIds(listOf(id)).firstOrNull()
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (playingChannelId == id && retainedPlayingChannel?.id != id) {
            retainedPlayingChannel = hydrated.enrichForFastStartup(
                hydrated.providerChannelNumber?.trim()?.toIntOrNull() ?: 1
            )
        }
    }
    val playingChannel = indexedPlayingChannel ?: retainedPlayingChannel?.takeIf { it.id == playingChannelId }
    AddonStreamPrefetchEffect(viewModel, focusedChannelId, playingChannelId, filteredChannels, filteredChannelIndexById,
        channelsReady = state.tvSessionLoaded && state.snapshot.channels.isNotEmpty())
    val catchupUrlAnchorOffsetMs = remember(playingChannel?.source, catchupPlaybackOffsetMs) {
        playingChannel?.source?.catchupUrlAnchorOffset(catchupPlaybackOffsetMs) ?: 0L
    }
    val catchupInSegmentSeekMs = remember(playingChannel?.source, catchupPlaybackOffsetMs) {
        playingChannel?.source?.catchupInSegmentSeekOffset(catchupPlaybackOffsetMs) ?: 0L
    }
    val filteredChannelsWindowKey = remember(filteredChannels) {
        listOf(
            filteredChannels.size.toString(),
            filteredChannels.firstOrNull()?.id.orEmpty(),
            filteredChannels.lastOrNull()?.id.orEmpty(),
        ).joinToString("|")
    }
    var guideScopeKey by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(selectedProviderId, selectedCategoryId) {
        guideScopeKey = ""
        guideWindowStart = 0
        guideWindowEnd = GuideInitialWindowRows
    }
    LaunchedEffect(selectedProviderId, selectedCategoryId, filteredChannelsWindowKey) {
        if (filteredChannels.isEmpty()) return@LaunchedEffect
        val nextScopeKey = "$selectedProviderId|$selectedCategoryId"
        if (guideScopeKey != nextScopeKey) {
            guideScopeKey = nextScopeKey
            val anchorId = rememberedChannelByCategory[categoryScope]
                ?: selectedDisplayChannelId
                ?: focusedChannelId
                ?: playingChannelId
                ?: initialChannelId
            val anchorIndex = anchorId?.let(filteredChannelIndexById::get) ?: 0
            if (shouldWindowGuide) {
                setGuideWindow(guideWindowAround(anchorIndex, filteredChannels.size))
            } else {
                setGuideWindow(0 to filteredChannels.size)
            }
        } else {
            // Same category — filteredChannels updated due to paging or background update.
            // Never reset guide window backwards to anchorIndex or row 0!
            if (!shouldWindowGuide) {
                setGuideWindow(0 to filteredChannels.size)
            } else {
                if (guideWindowStart >= filteredChannels.size) {
                    setGuideWindow(guideWindowAround(filteredChannels.lastIndex, filteredChannels.size))
                } else if (guideWindowEnd <= guideWindowStart) {
                    val focusedIndex = (focusedChannelId ?: selectedDisplayChannelId)?.let(filteredChannelIndexById::get)
                        ?: guideWindowStart
                    setGuideWindow(guideWindowAround(focusedIndex, filteredChannels.size))
                }
            }
        }
    }
    LaunchedEffect(playingChannelId, selectedCategoryId, selectedProviderId) {
        if (focusZone == LiveTvFocusZone.CHANNEL_LIST || focusZone == LiveTvFocusZone.EPG) {
            return@LaunchedEffect
        }
        if (!shouldWindowGuide) return@LaunchedEffect
        val index = playingChannelId?.let(filteredChannelIndexById::get) ?: return@LaunchedEffect
        if (index !in guideWindowStart until guideWindowEnd) {
            setGuideWindow(guideWindowAround(index, filteredChannels.size))
        }
    }
    val normalizedGuideStart = if (!shouldWindowGuide) {
        0
    } else if (filteredChannels.isNotEmpty() && guideWindowStart >= filteredChannels.size) {
        0
    } else {
        guideWindowStart.coerceIn(0, filteredChannels.size)
    }
    val normalizedGuideEnd = if (!shouldWindowGuide) {
        filteredChannels.size
    } else {
        guideWindowEnd
            .coerceAtLeast((normalizedGuideStart + GuideInitialWindowRows).coerceAtMost(filteredChannels.size))
            .coerceIn(normalizedGuideStart, filteredChannels.size)
    }
    val guideChannels = remember(filteredChannels, shouldWindowGuide, normalizedGuideStart, normalizedGuideEnd) {
        liveGuideWindow(filteredChannels, shouldWindowGuide, normalizedGuideStart, normalizedGuideEnd)
    }
    val guideChannelIds = remember(guideChannels) {
        guideChannels.asSequence()
            .map { it.id }
            .filter { it.isNotBlank() }
            .toCollection(LinkedHashSet())
    }
    val guideQueryIds = remember(guideChannelIds, playingChannelId) {
        guideChannelIds + listOfNotNull(playingChannelId)
    }
    // What the local guide index is asked for: a fixed channel reads its source's rows.
    val guideSourceQueryIds = remember(guideQueryIds, guideFixes) {
        if (guideFixes.sources.isEmpty()) guideQueryIds else guideFixes.guideIdsFor(guideQueryIds).toSet()
    }
    LaunchedEffect(selectedCategoryId, filteredChannels.size, guideChannels.size, selectedCategoryTotalCount) {
        if (filteredChannels.isNotEmpty()) {
            System.err.println(
                "[TV-Metrics] category=$selectedCategoryId loaded=${filteredChannels.size}/$selectedCategoryTotalCount " +
                    "guideWindow=${guideChannels.size} start=$normalizedGuideStart"
            )
        }
    }
    val guideChannelIndexById = remember(guideChannels) {
        HashMap<String, Int>(guideChannels.size).apply {
            guideChannels.forEachIndexed { index, channel -> put(channel.id, index) }
        }
    }
    val indexedGuideState = remember(currentProfile?.id) {
        mutableStateOf<Pair<Set<String>, Map<String, IptvNowNext>>>(emptySet<String>() to emptyMap())
    }
    // Keep the visible guide fresh without querying SQLite every 30 seconds.
    // The loaded window is much wider than the grid, so a 15-minute anchor is
    // enough while the lightweight clock tick still updates live progress.
    val guideQueryBucket = guideClockMillis / (15L * 60_000L)
    LaunchedEffect(currentProfile?.id, guideSourceQueryIds, guideQueryBucket) {
        val ids = guideSourceQueryIds
        if (ids.isEmpty()) {
            return@LaunchedEffect
        }
        val queryAnchor = guideQueryBucket * 15L * 60_000L
        val start = queryAnchor - VisibleGuidePastWindowMs
        val end = queryAnchor + VisibleGuideFutureWindowMs
        val startedAt = System.currentTimeMillis()
        val indexed = withContext(Dispatchers.IO) {
            viewModel.iptvRepository.indexedGuideWindow(ids, start, end)
        }
        val nextLoadedIds = (indexedGuideState.value.first + ids).let {
            if (it.size > 2048) it.toList().takeLast(2048).toSet() else it
        }
        indexedGuideState.value = nextLoadedIds to retainGuideWindows(indexedGuideState.value.second, indexed, ids)
        System.err.println(
            "[TV-Metrics] indexed guide visible=${indexed.size}/${ids.size} " +
                "rows=${guideChannels.size} in ${System.currentTimeMillis() - startedAt}ms"
        )
    }
    val indexedGuideLoadedIds = indexedGuideState.value.first
    val rawIndexedGuideNowNext = indexedGuideState.value.second
    // Keyed by the channel that shows it, with the user's guide fixes applied.
    val indexedGuideNowNext = remember(rawIndexedGuideNowNext, guideFixes) {
        guideFixes.applyTo(rawIndexedGuideNowNext)
    }
    val effectiveGuideNowNext = remember(ByReference(state.snapshot.nowNext), indexedGuideNowNext, guideQueryIds, guideClockMillis, guideFixes) {
        HashMap(indexedGuideNowNext).apply {
            guideQueryIds.forEach { id ->
                val snapshotGuide = if (guideFixes.isEmpty) state.snapshot.nowNext[id]
                    else guideFixes.resolve(id) { state.snapshot.nowNext[it] }
                val merged = mergeGuideSlices(
                    snapshotGuide,
                    indexedGuideNowNext[id],
                    guideClockMillis,
                )
                if (merged != null) put(id, merged) else if (id in guideFixes.sources) remove(id)
            }
        }
    }
    LiveTvPerfMarks(filteredChannels.size, effectiveGuideNowNext.isNotEmpty(), playingChannelId)
    val currentNowNext = remember(playingChannelId, playingCatchupProgram, effectiveGuideNowNext, guideClockMillis) {
        playingCatchupProgram?.let { IptvNowNext(now = it) }
            ?: effectiveGuideNowNext[playingChannelId]?.atTime(guideClockMillis)
    }
    fun focusedChannelPreview(): Pair<EnrichedChannel, IptvNowNext?>? {
        if (focusZone != LiveTvFocusZone.CHANNEL_LIST && focusZone != LiveTvFocusZone.EPG) return null
        val channelId = focusedChannelId ?: return null
        val channel = focusedChannelObject[0]?.takeIf { it.id == channelId }
            ?: visibleEnrichedState.value.index.byId[channelId]
            ?: filteredChannelIndexById[channelId]?.let(filteredChannels::getOrNull)
            ?: return null
        val guide = if (channel.id == playingChannelId) currentNowNext
            else effectiveGuideNowNext[channel.id]?.atTime(guideClockMillis)
        return channel to guide
    }
    val actionGuideNowNext = remember(ByReference(state.snapshot.nowNext), effectiveGuideNowNext, guideFixes) {
        HashMap(state.snapshot.nowNext).apply {
            guideFixes.sources.keys.forEach(::remove)
            putAll(effectiveGuideNowNext)
        }
    }
    val guideIdentityKeysByChannelId = remember(enrichedState.value.all) { liveGuideIdentityKeys(enrichedState.value.all) }
    val currentActionGuideNowNext by rememberUpdatedState(actionGuideNowNext)
    val currentGuideIdentityKeysByChannelId by rememberUpdatedState(guideIdentityKeysByChannelId)
    fun currentProgramForAction(channel: EnrichedChannel): IptvProgram? = guideProgramForAction(
        channelId = channel.id,
        guideIdentityKeys = guideIdentityKeys(
            channel.source.epgId,
            channel.source.tvgName,
            channel.source.rawTitle,
            channel.source.name,
        ),
        guideByChannelId = currentActionGuideNowNext,
        guideIdentityKeysByChannelId = currentGuideIdentityKeysByChannelId,
    )

    val epgAnchorChannelId = epgPrefetchAnchorId
        ?: selectedDisplayChannelId
        ?: focusedChannelId
        ?: playingChannelId
    val epgPrefetchIds = remember(
        guideChannels,
        guideChannelIndexById,
        selectedCategoryId,
        epgAnchorChannelId,
        selectedDisplayChannelId,
        playingChannelId,
        focusedChannelId,
        favSet,
        filteredChannels,
    ) {
        liveEpgPrefetchIds(guideChannels, selectedCategoryId, epgAnchorChannelId, selectedDisplayChannelId, playingChannelId,
            focusedChannelId, favSet, filteredChannels, filteredChannelIndexById, visibleChannelsById, normalizedGuideStart, shouldWindowGuide)
    }
    val isLargePagedGuide = lastKnownPagedTotal > 10_000 || state.snapshot.channels.size > 10_000
    val indexedVisibleGuideReady = remember(isLargePagedGuide, indexedGuideLoadedIds, guideChannelIds) {
        !isLargePagedGuide || indexedGuideLoadedIds.containsAll(guideChannelIds)
    }
    LaunchedEffect(selectedCategoryId, epgPrefetchIds, epgAnchorChannelId, state.iptvPreferencesLoaded, state.tvSessionLoaded, state.tvSession.lastChannelId, guideChannelIndexById, startupChannelApplied, playingChannelId, selectedDisplayChannelId, focusedChannelId, indexedGuideLoadedIds, effectiveGuideNowNext) {
        val startupReady = state.iptvPreferencesLoaded && state.tvSessionLoaded
        if (startupReady && startupChannelApplied && epgPrefetchIds.isNotEmpty()) {
            delay(300L)
            // The indexed visible guide window is the authoritative fast path for a
            // paged playlist. Wait for that single query before scheduling any
            // fallback work; previously three startup effects queried and merged
            // the same rows concurrently, causing wide recompositions and GC.
            if (!indexedVisibleGuideReady) return@LaunchedEffect
            val missingIds = guideFixes.guideIdsFor(epgPrefetchIds.filterNot { effectiveGuideNowNext[it].hasGuideData() })
            if (missingIds.isEmpty()) return@LaunchedEffect
            val selectedId = epgAnchorChannelId
                ?: selectedDisplayChannelId
                ?: focusedChannelId
                ?: playingChannelId
                ?: missingIds.firstOrNull()
            viewModel.prefetchVisibleCategoryEpg(
                channelIds = missingIds,
                selectedChannelId = selectedId?.takeIf { it in missingIds } ?: missingIds.firstOrNull(),
                eagerLimit = if (selectedCategoryTotalCount > 10_000) 8 else if (selectedCategoryId == "all") 12 else 24,
                backgroundLimit = if (selectedCategoryTotalCount > 10_000) 24 else if (selectedCategoryId == "all") 48 else 96,
                allowFocusedNetworkRefresh = true,
            )
        }
    }
    LaunchedEffect(playingChannelId, selectedDisplayChannelId, focusedChannelId, state.iptvPreferencesLoaded, state.tvSessionLoaded, startupChannelApplied, indexedGuideLoadedIds, effectiveGuideNowNext) {
        val ids = listOfNotNull(playingChannelId, selectedDisplayChannelId, focusedChannelId)
            .filter { it.isNotBlank() }
            .distinct()
        val selectedId = playingChannelId ?: selectedDisplayChannelId ?: focusedChannelId
        if (ids.isEmpty() || selectedId.isNullOrBlank()) return@LaunchedEffect
        if (state.iptvPreferencesLoaded && state.tvSessionLoaded && startupChannelApplied) {
            if (!indexedVisibleGuideReady) return@LaunchedEffect
            if (effectiveGuideNowNext[selectedId].hasGuideData()) return@LaunchedEffect
            // A channel set to "no guide" has nothing to fetch; a fixed one fetches its source.
            val guideId = guideFixes.guideChannelOf(selectedId) ?: return@LaunchedEffect
            System.err.println("[EPG-Current] ids=${ids.take(4)} selected=$selectedId")
            delay(400L)
            viewModel.refreshCurrentChannelEpg(guideId, forceNetworkForLargeList = true)
            viewModel.prefetchVisibleCategoryEpg(
                channelIds = guideFixes.guideIdsFor(ids),
                selectedChannelId = guideId,
                eagerLimit = 1,
                backgroundLimit = 1,
            )
        }
    }
    val guideStatusIds = remember(epgPrefetchIds, guideChannels, visibleChannelsById, effectiveGuideNowNext) {
        epgPrefetchIds
            .ifEmpty { guideChannels.asSequence().map { it.id }.take(96).toList() }
            .filter { id ->
                visibleChannelsById[id]?.hasGuideIdentity() == true ||
                    effectiveGuideNowNext[id].hasGuideData()
            }
            .toCollection(HashSet())
    }
    val matchedGuideCount = remember(effectiveGuideNowNext, guideStatusIds) {
        guideStatusIds.count { id ->
            effectiveGuideNowNext[id]?.let { guide ->
                guide.now != null || guide.next != null || guide.later != null ||
                    guide.upcoming.isNotEmpty() || guide.recent.isNotEmpty()
            } == true
        }
    }
    val guideLoadingInScope = remember(state.epgLoadingChannelIds, guideStatusIds) {
        state.epgLoadingChannelIds.any { it in guideStatusIds }
    }

    // Pick the startup channel only after saved IPTV preferences/session have
    // loaded. The persisted last channel wins over favorites so reopening TV
    // resumes exactly where the user stopped.
    LaunchedEffect(filteredChannelsWindowKey, playingChannelId, initialChannelId, state.tvSession, state.snapshot.favoriteChannels, visibleEnrichedState.value.all.size, state.iptvPreferencesLoaded, state.tvSessionLoaded, selectedProviderId, startupChannelApplied) {
        val startupStateReady = state.iptvPreferencesLoaded && state.tvSessionLoaded
        val playingVisible = playingChannelId?.let { id -> id in visibleEnrichedState.value.index.byId } == true
        if (!startupChannelApplied && channelSwitchApplied) startupChannelApplied = true
        if (!startupChannelApplied && filteredChannels.isNotEmpty() && (initialChannelId != null || startupStateReady)) {
            val savedId = state.tvSession.lastChannelId.takeIf { state.tvSession.lastOpenedAt > 0L && it.isNotBlank() }
            val savedChannel = if (savedId != null && savedId !in filteredChannelIndexById) {
                withContext(Dispatchers.IO) {
                    viewModel.iptvRepository.pagedChannelsByIds(listOf(savedId)).firstOrNull()
                }?.enrichForFastStartup(1)?.takeUnless {
                    isRestrictedPlaylistGroup(it, hiddenGroupSet + restrictedGroupSet)
                }
            } else null
            if (channelSwitchApplied) return@LaunchedEffect
            val startupChannelId = LiveTvStartup.chooseStartupChannelId(
                availableChannelIds = filteredChannelIndexById.keys,
                firstAvailableChannelId = filteredChannels.firstOrNull()?.id,
                // Passed through as-is: selectedProviderId is rememberSaveable, so a
                // provider filter left over from an earlier visit used to discard the
                // channel the caller explicitly asked for and fall back to channel #1.
                explicitChannelId = initialChannelId,
                sessionLastChannelId = state.tvSession.lastChannelId,
                hasOpenedBefore = state.tvSession.lastOpenedAt > 0L,
                favoriteChannelIds = state.snapshot.favoriteChannels,
                isFullyLoaded = visibleEnrichedState.value.all.isNotEmpty(),
                resolvedSessionChannelId = savedChannel?.id,
            )
            if (startupChannelId != null) {
                val displayId = displayChannelIdFor(startupChannelId, visibleEnrichedState.value.index.byId, variantGroups)
                    ?: startupChannelId
                if (savedChannel != null && startupChannelId == savedChannel.id) {
                    retainedPlayingChannel = savedChannel
                }
                playingChannelId = startupChannelId
                focusedChannelId = displayId
                epgPrefetchAnchorId = displayId
                rememberedChannelByCategory[categoryScope] = displayId
                if (shouldWindowGuide) {
                    filteredChannelIndexById[displayId]
                        ?.let { setGuideWindow(guideWindowAround(it, filteredChannels.size)) }
                } else {
                    setGuideWindow(0 to filteredChannels.size)
                }
                startupChannelApplied = true
                System.err.println("[EPG-Startup] channel=$startupChannelId focus=$displayId")
            }
        } else if (playingChannelId == null && filteredChannels.isNotEmpty() && startupStateReady && !isGuideUserNavigating()) {
            val fallbackChannelId = LiveTvStartup.chooseStartupChannelId(
                availableChannelIds = filteredChannelIndexById.keys,
                firstAvailableChannelId = filteredChannels.firstOrNull()?.id,
                explicitChannelId = null,
                sessionLastChannelId = state.tvSession.lastChannelId,
                hasOpenedBefore = state.tvSession.lastOpenedAt > 0L,
                favoriteChannelIds = state.snapshot.favoriteChannels,
                isFullyLoaded = visibleEnrichedState.value.all.isNotEmpty(),
            )
            if (fallbackChannelId != null) {
                playingChannelId = fallbackChannelId
                focusedChannelId = displayChannelIdFor(fallbackChannelId, visibleEnrichedState.value.index.byId, variantGroups)
                    ?: fallbackChannelId
                epgPrefetchAnchorId = focusedChannelId
            }
        }
        if ((focusedChannelId == null || focusedChannelId !in filteredChannelIndexById) && !isGuideUserNavigating()) {
            focusedChannelId = displayChannelIdFor(playingChannelId, visibleEnrichedState.value.index.byId, variantGroups)
                ?.takeIf { id -> id in filteredChannelIndexById }
                ?: filteredChannels.firstOrNull()?.id
            epgPrefetchAnchorId = focusedChannelId
        }
    }

    var categoryDrawerOpen by rememberSaveable { mutableStateOf(isTouchDevice) }
    var sportsSelected by rememberSaveable(currentProfile?.id) {
        // Live TV always opens on the channel guide (Favorites first); Sports is one tap away.
        mutableStateOf(false)
    }
    var sportsFocusSignal by remember { mutableIntStateOf(0) }
    val latestSportsSelected by rememberUpdatedState(sportsSelected)
    // Background sports enrichment waits until the guide and player have settled, or
    // until Sports is opened, whichever comes first (see LiveSportsWorkPolicy).
    suspend fun awaitSportsWorkSlot() {
        if (latestSportsSelected) return
        kotlinx.coroutines.withTimeoutOrNull(LiveSportsWorkPolicy.BACKGROUND_SETTLE_MS) {
            snapshotFlow { latestSportsSelected }.first { it }
        }
    }
    val opensOnSports = LiveTvStartup.opensOnSports(state.iptvPreferencesLoaded, state.isConfigured, sportsAddonInstallations.isNotEmpty())
    LaunchedEffect(opensOnSports) {
        if (opensOnSports) {
            sportsSelected = true
            if (isTouchDevice) currentMode = LiveTvStartup.LiveTvMode.Guide
            else {
                focusZone = LiveTvFocusZone.SPORTS
                sportsFocusSignal++
            }
        }
    }
    val currentOnSubScreenChanged by rememberUpdatedState(onSubScreenChanged)
    val isTvSubScreen = isTouchDevice && (currentMode != LiveTvStartup.LiveTvMode.GroupHome || sportsSelected)
    LaunchedEffect(isTvSubScreen) {
        currentOnSubScreenChanged(isTvSubScreen)
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnSubScreenChanged(false)
        }
    }
    val sportsScheduleKey = SportsScheduleKey(currentProfile?.id, selectedProviderId, state.snapshot.loadedAt.toEpochMilli(),
        hiddenGroupSet + restrictedGroupSet, state.epgBackfillInProgress, guideClockMillis / 600_000L,
        sportsGuideSizeBucket(state.snapshot.nowNext.size))
    val sportsClockFormat by remember(currentProfile?.id) { viewModel.sportsClockFormat(currentProfile?.id) }.collectAsStateWithLifecycle(initialValue = "24h")
    val guideRowCount by remember(currentProfile?.id) { viewModel.guideRowCount(currentProfile?.id) }.collectAsStateWithLifecycle(initialValue = null)
    val sportsScope = remember(currentProfile?.id, selectedProviderId, state.snapshot.loadedAt, hiddenGroupSet, restrictedGroupSet) { Any() }
    // Programme titles classify the same way in every scan of a playlist.
    val sportsProgrammeResolver = remember(selectedProviderId, hiddenGroupSet, restrictedGroupSet) { SportsProgrammeResolver() }
    var sportsScan by remember(sportsScope) {
        mutableStateOf(viewModel.cachedSportsSchedule?.takeIf { it.request.key.sameCatalogueScope(sportsScheduleKey) })
    }
    val sportsEvents = sportsScan?.events.orEmpty()
    var sportsLoading by remember { mutableStateOf(false) }
    var sportsMetadataLoading by remember { mutableStateOf(false) }
    var sportsBroadcastLoading by remember { mutableStateOf(false) }
    var sportsCatalogueLoading by remember { mutableStateOf(false) }
    var sportsError by remember { mutableStateOf(false) }
    var sportsRefresh by remember { mutableIntStateOf(0) }
    var sportsRetryOnOpen by remember(sportsScope) { mutableIntStateOf(0) }
    // A new visit from the top bar restores this screen's saved state; open on the guide
    // (Favorites first) instead of wherever the last visit ended, e.g. Sports.
    LaunchedEffect(Unit) {
        val fresh = LiveTvStartup.consumeFreshVisit()
        if (fresh && initialChannelId.isNullOrBlank() && initialStreamUrl.isNullOrBlank()) {
            sportsSelected = false
            if (startupCategoryApplied && favSet.isNotEmpty()) selectedCategoryId = "fav"
            currentMode = LiveTvStartup.initialMode(isTouchDevice, null, null)
        }
        // It was left through the top bar or the menu; the cursor belongs in the page again.
        if (fresh && !isTouchDevice) {
            categoryDrawerOpen = false
            sportsBoardState.startOver()
            focusZone = if (sportsSelected) LiveTvFocusZone.SPORTS else LiveTvFocusZone.EPG
            if (sportsSelected) sportsFocusSignal++
        }
    }
    LaunchedEffect(sportsSelected) {
        if (sportsSelected && sportsError && !sportsLoading) sportsRetryOnOpen++
        if (sportsSelected && isTouchDevice) currentMode = LiveTvStartup.LiveTvMode.Guide
    }
    // Keyed by which add-ons (and versions) are installed, not by the list instance: the
    // add-on list is re-emitted when manifests refresh, and that must not restart loading.
    val sportsAddonKey = remember(sportsAddonInstallations) {
        sportsAddonInstallations.map { "${com.arflix.tv.data.model.sportsAddonInstallation(it)}|${it.version}" }.toSet()
    }
    val latestSportsAddonInstallations by rememberUpdatedState(sportsAddonInstallations)
    var addonEvents by remember(currentProfile?.id, sportsAddonKey) { mutableStateOf(emptyList<com.arflix.tv.data.model.SportsAddonEvent>()) }
    var addonLoading by remember { mutableStateOf(false) }
    var addonReady by remember(currentProfile?.id, sportsAddonKey, sportsRefresh) { mutableStateOf(false) }
    LaunchedEffect(currentProfile?.id, sportsAddonKey, sportsRefresh) {
        if (latestSportsAddonInstallations.isEmpty()) return@LaunchedEffect
        val installations = latestSportsAddonInstallations.map { com.arflix.tv.data.model.sportsAddonInstallation(it) }.toSet()
        // The schedule from the last run shows at once; the network refresh replaces it.
        var fromDisk = false
        if (addonEvents.isEmpty()) {
            val restored = viewModel.restoreSportsAddonEvents(installations)
            if (restored.isNotEmpty() && addonEvents.isEmpty()) { addonEvents = restored; fromDisk = true }
        }
        while (true) {
            addonLoading = true
            try {
                // A copy from disk may hold only games that already started (no longer
                // marked live), so it is replaced page by page like a first load.
                val previous = addonEvents
                val refreshing = previous.isNotEmpty() && !fromDisk
                // Partial pages are laid over the disk copy instead of replacing it, so the
                // games (and the live count) do not drop and come back while pages arrive.
                val diskBase = if (fromDisk) previous else emptyList()
                fromDisk = false
                // An empty partial result (offline, first pages failing) never replaces
                // what is on screen.
                val refreshed = viewModel.sportsAddons.load(latestSportsAddonInstallations) {
                    if (!refreshing && it.isNotEmpty()) addonEvents =
                        if (diskBase.isEmpty()) it else (diskBase.associateBy { event -> event.key } + it.associateBy { event -> event.key }).values.toList()
                }
                // A load that failed outright (slow network, timeouts) keeps what is on
                // screen, and a much smaller result is not written over the disk copy.
                val next = if (refreshed.isNotEmpty() || previous.isEmpty()) refreshed else previous
                // An unchanged refresh keeps the same list, so the sports keys stay cheap to compare.
                addonEvents = withContext(LiveSportsWorkPolicy.dispatcher) { next.reuseIfEqual(previous) }
                addonReady = true
                if (refreshed.isNotEmpty() && refreshed.size * 2 >= previous.size) viewModel.saveSportsAddonEvents(installations, refreshed)
            } finally { addonLoading = false }
            delay(120_000)
        }
    }
    var sportsArtwork by remember(currentProfile?.id) { mutableStateOf(emptyList<com.arflix.tv.data.model.SportsEventArtwork>()) }
    val metadataRequest = remember(currentProfile?.id, state.snapshot.loadedAt, sportsRefresh, sportsAddonInstallations.isNotEmpty()) { Any() }
    var completedMetadataRequest by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(metadataRequest) {
        awaitSportsWorkSlot()
        // Fixtures (banners, badges, scores) do not depend on a playlist; sports add-ons
        // without one need them too.
        if (state.snapshot.loadedAt.toEpochMilli() > 0L || sportsAddonInstallations.isNotEmpty()) {
            sportsMetadataLoading = true
            try {
                val cached = viewModel.cachedSportsMetadata()
                if (cached.isNotEmpty()) sportsArtwork = cached
                val previousArtwork = sportsArtwork
                val loadedArtwork = viewModel.loadSportsMetadata()
                sportsArtwork = withContext(LiveSportsWorkPolicy.dispatcher) { loadedArtwork.reuseIfEqual(previousArtwork) }
                completedMetadataRequest = metadataRequest
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { }
            finally { sportsMetadataLoading = false }
        }
    }
    var broadcastCandidates by remember(sportsScope) { mutableStateOf(emptyList<IptvChannel>()) }
    val broadcasterIndexKey = remember(sportsScope) {
        SportsBroadcasterIndexKey(currentProfile?.id, selectedProviderId.removePrefix("source:"), state.snapshot.loadedAt.toEpochMilli(), hiddenGroupSet + restrictedGroupSet)
    }
    val broadcastRequest = remember(sportsScope, sportsArtwork) { Any() }
    var completedBroadcastRequest by remember(sportsScope) { mutableStateOf<Any?>(null) }
    LaunchedEffect(broadcastRequest) {
        awaitSportsWorkSlot()
        sportsBroadcastLoading = true
        val matchingStarted = android.os.SystemClock.elapsedRealtime()
        try {
            val broadcasterKeys = withContext(LiveSportsWorkPolicy.dispatcher) {
                sportsArtwork.asSequence().flatMap { it.fixture?.broadcasters.orEmpty().asSequence() }
                    .distinctBy { it.name to it.country }.flatMap { sportsBroadcasterKeys(it.name, it.country).asSequence() }.toSet()
            }
            val previousCandidates = broadcastCandidates
            broadcastCandidates = if (broadcasterKeys.isEmpty()) emptyList() else {
                val index = viewModel.sportsBroadcasterIndex(broadcasterIndexKey)
                withContext(Dispatchers.IO) {
                    val ids = index.matchingIds(broadcasterKeys)
                    viewModel.iptvRepository.pagedChannelsByIds(ids).filter { !it.enrichForFastStartup(0).isAdult }
                        .reuseIfEqual(previousCandidates)
                }
            }
            completedBroadcastRequest = broadcastRequest
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { }
        finally {
            sportsBroadcastLoading = false
            System.err.println("[Sports-Broadcasters] channels=${broadcastCandidates.size} elapsed=${android.os.SystemClock.elapsedRealtime() - matchingStarted}ms")
        }
    }
    var lastCompleteSportsCatalogue by remember(sportsScope) {
        mutableStateOf(viewModel.cachedSportsCatalogue?.takeIf { it.key.sameCatalogueScope(sportsScheduleKey) })
    }
    LaunchedEffect(sportsScope) {
        if (state.snapshot.loadedAt.toEpochMilli() > 0L) {
            if (lastCompleteSportsCatalogue == null) {
                val restored = viewModel.restoreSportsCatalogue(sportsScheduleKey)
                if (lastCompleteSportsCatalogue == null && restored.isNotEmpty()) {
                    lastCompleteSportsCatalogue = SportsScheduleSnapshot(sportsScheduleKey, restored)
                }
            }
        }
    }
    // Add-on pagination does not invalidate the expensive IPTV/fixture join.
    val fixtureArtwork = sportsArtwork
    val fixtureChannels = broadcastCandidates
    val fixtureRequest = remember(sportsScope, sportsEvents, fixtureArtwork, fixtureChannels, sportsScheduleKey.window) { Any() }
    var fixtureResult by remember(sportsScope) { mutableStateOf<Pair<Any, List<SportsGuideEvent>>?>(null) }
    var fixtureLoading by remember(sportsScope) { mutableStateOf(false) }
    LaunchedEffect(fixtureRequest) {
        awaitSportsWorkSlot()
        fixtureLoading = true
        try {
            val previousCatalogue = fixtureResult?.second
            val catalogue = withContext(LiveSportsWorkPolicy.dispatcher) {
                buildSportsCatalogue(sportsEvents, fixtureArtwork, fixtureChannels, guideClockMillis)
                    .reuseIfEqual(previousCatalogue)
            }
            fixtureResult = fixtureRequest to catalogue
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { }
        finally { fixtureLoading = false }
    }
    val baseForDecoration = fixtureResult?.second ?: sportsEvents
    val addonSnapshot = addonEvents
    val decoratedRequest = remember(sportsScope, fixtureResult?.first, baseForDecoration, addonSnapshot, fixtureArtwork) { Any() }
    var decoratedResult by remember(sportsScope) { mutableStateOf<Pair<Any, List<SportsGuideEvent>>?>(null) }
    LaunchedEffect(decoratedRequest) {
        awaitSportsWorkSlot()
        sportsCatalogueLoading = true
        try {
            val previousDecorated = decoratedResult?.second
            val decorated = withContext(LiveSportsWorkPolicy.dispatcher) {
                attachSportsAddonSources(baseForDecoration, addonSnapshot, guideClockMillis, fixtureArtwork)
                    .reuseIfEqual(previousDecorated)
            }
            decoratedResult = decoratedRequest to decorated
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { }
        finally { sportsCatalogueLoading = false }
    }
    val sportsProviderNames = remember(state.config.playlists, state.config.stalkerPortals) {
        state.config.playlists.associate { it.id to it.name } + state.config.stalkerPortals.associate { it.id to it.name }
    }
    val sportsSidebarTree = rememberLiveMenuTree(visibleEnrichedState.value.tree, quickGuideRows, sportsHasOwnEntry = !isTouchDevice)
    val sportsScanRequest = remember(sportsScheduleKey, ByReference(state.snapshot.nowNext), sportsRefresh, sportsRetryOnOpen) {
        SportsScanRequest(sportsScheduleKey, state.snapshot.nowNext, sportsRefresh, sportsRetryOnOpen)
    }
    val latestSportsScanRequest by rememberUpdatedState(sportsScanRequest)
    val latestSportsScanClock by rememberUpdatedState(guideClockMillis)
    val latestSportsDisplayChannels by rememberUpdatedState(allDisplayChannels)
    val latestSportsProviderMatcher by rememberUpdatedState(providerMatcher(selectedProviderId, state.config))
    val latestSportsChannelCount by rememberUpdatedState(maxOf(state.snapshot.totalChannelCount, state.snapshot.channels.size))
    LaunchedEffect(sportsScope) {
        if (state.snapshot.loadedAt.toEpochMilli() <= 0L) return@LaunchedEffect
        var lastSportsScanAt = 0L
        // Opening Sports or receiving another guide page must not restart a full scan.
        // Drain the newest request once the current pass has published its results.
        // While Sports is off screen, wait until zapping/opening has settled (see
        // LiveSportsWorkPolicy); opening Sports releases the newest request at once.
        snapshotFlow { latestSportsScanRequest to latestSportsSelected }
            .debounce { (_, onScreen) -> LiveSportsWorkPolicy.rescanSettleMs(onScreen, sportsScan != null) }
            .map { it.first }
            .conflate().collect { incoming ->
            var request = incoming
            // A full scan of a big guide takes one to two minutes of CPU. Once a schedule
            // is showing, the next scan of the same catalogue waits a few minutes, and then
            // takes the newest request; a manual refresh or retry goes at once.
            val shown = sportsScan
            if (shown != null && shown.events.isNotEmpty() && shown.request.refresh == request.refresh &&
                shown.request.retryOnOpen == request.retryOnOpen && shown.request.key.sameCatalogueScope(request.key)) {
                val wait = lastSportsScanAt + SportsRescanGapMs - android.os.SystemClock.elapsedRealtime()
                if (wait > 0) {
                    kotlinx.coroutines.delay(wait)
                    request = latestSportsScanRequest
                }
            }
            if (sportsScan?.request == request) return@collect
            val scanNow = latestSportsScanClock
            val scanChannels = latestSportsDisplayChannels
            val providerMatches = latestSportsProviderMatcher
            val guide = request.guide
            val largePlaylist = latestSportsChannelCount > 10_000
            sportsLoading = true
            sportsError = false
            try {
                // Off screen this SQLite pass over the 48-hour guide runs on a low-priority
                // thread: on the IO pool it kept normal-priority threads busy for minutes on
                // 50k-channel playlists, starving the guide and the player on TV boxes.
                val result = withContext(LiveSportsWorkPolicy.guideScanDispatcher(latestSportsSelected)) {
                    val startedAt = android.os.SystemClock.elapsedRealtime()
                    val context = kotlinx.coroutines.currentCoroutineContext()
                    val candidateIds = linkedSetOf<String>()
                    val generalIds = linkedSetOf<String>()
                    var indexedIds = emptySet<String>()
                    var guideReady = false
                    val hasInMemoryGuide = guide.values.any { it.now != null || it.next != null || it.later != null || it.upcoming.isNotEmpty() }
                    // The large-list guide is imported asynchronously. Give the index a
                    // short window to become readable instead of treating its first empty
                    // read as a definitive "no sports" result.
                    for (attempt in 0 until 4) {
                        indexedIds = viewModel.iptvRepository.cachedGuideChannelIds(
                            scanNow,
                            scanNow + 48 * 60 * 60_000L,
                        )
                        if (!shouldWaitForSportsGuide(
                                indexedGuideChannelCount = indexedIds.size,
                                inMemoryGuideChannelCount = if (hasInMemoryGuide) 1 else 0,
                                largePlaylist = largePlaylist,
                            )) {
                            guideReady = true
                            break
                        }
                        if (attempt < 3) kotlinx.coroutines.delay(500L)
                    }
                    if (!guideReady) {
                        System.err.println("[Sports-Scan] waiting for guide index; no empty schedule cached")
                        return@withContext null
                    }
                    val groupSports = hashMapOf<String, GuideSport?>()
                    val fallbacks = hashMapOf<String, GuideSport?>()
                    val excluded = hiddenGroupSet + restrictedGroupSet
                    val targetProviderId = selectedProviderId.removePrefix("source:").takeUnless { it == "all" }
                    viewModel.iptvRepository.visitStoredChannelLabels(targetProviderId) { id, name, group ->
                        context.ensureActive()
                        val key = PlaylistGroupKey.build(channelPlaylistId(id), group.trim())
                        if (key !in excluded && group !in excluded && (id in indexedIds || id in guide)) {
                            if (!groupSports.containsKey(group)) groupSports[group] = sportsChannelSport(group)
                            val sport = groupSports[group] ?: sportsChannelSport(name)
                            fallbacks[id] = sport
                            if (sport != null) candidateIds.add(id)
                            else generalIds.add(id)
                        }
                    }
                    // Include national/general channels whose visible schedule identifies sport.
                    // A channel without an indexed or in-memory guide slice cannot produce
                    // a sports event in this scan, so adding it here only creates an empty
                    // database pass. This is especially expensive for 50k+ playlists.
                    scanChannels.filter {
                        !it.isAdult && providerMatches(it) &&
                            !isHiddenPlaylistGroup(it, hiddenGroupSet) &&
                            !isRestrictedPlaylistGroup(it, restrictedGroupSet) &&
                            (it.id in indexedIds || it.id in guide)
                    }
                        .forEach { candidateIds.add(it.id) }
                    candidateIds.addAll(generalIds)
                    val events = SportsEventIndex()
                    // Kept across scans: a rescan then classifies only titles it hasn't seen.
                    val programmeResolver = sportsProgrammeResolver
                    for (ids in candidateIds.toList().chunked(SportsGuideScanBatchSize)) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val indexedStarts = hashMapOf<String, MutableSet<Long>>()
                        val memoryStarts = ids.mapNotNull { id ->
                            guide[id]?.let { id to sportsUpcomingProgrammes(it).mapTo(HashSet()) { programme -> programme.startUtcMillis } }
                        }.toMap()
                        val matches = hashMapOf<String, MutableList<Pair<IptvProgram, SportsProgrammeResolver.Metadata>>>()
                        val channelOnlyMatches = hashMapOf<String, MutableList<Pair<IptvProgram, GuideSport>>>()
                        // Classify first; deserialize full channel records only for actual events.
                        viewModel.iptvRepository.visitCachedGuideWindow(ids.toSet(),
                            scanNow, scanNow + 48 * 60 * 60_000L) { id, listed ->
                            context.ensureActive()
                            val programme = sportsListingProgramme(listed)
                            if (programme.title.isNotBlank() && programme.endUtcMillis > programme.startUtcMillis &&
                                memoryStarts[id]?.contains(programme.startUtcMillis) == true) {
                                indexedStarts.getOrPut(id) { HashSet() }.add(programme.startUtcMillis)
                            }
                            val meta = programmeResolver.resolve(programme, fallbacks[id])
                            if (meta != null) matches.getOrPut(id) { arrayListOf() }.add(programme to meta)
                            else if (allowsChannelOnlyFallback(programme, fallbacks[id]) && programme.isLive(scanNow) &&
                                !nonEvent.containsMatchIn(programme.title) && !guidePlaceholder.containsMatchIn(programme.title)) {
                                // Cached EPG rows use the fast classification path above. Keep
                                // live sports channels visible there as well, even when the
                                // provider's group is a specific sport such as Football.
                                channelOnlyMatches.getOrPut(id) { arrayListOf() }
                                    .add(programme to (fallbacks[id] ?: GuideSport.OTHER))
                            }
                        }
                        val partialIds = memoryStarts.filter { (id, starts) -> starts.size > (indexedStarts[id]?.size ?: 0) }.keys
                        val batch = viewModel.iptvRepository.pagedChannelsByIds(matches.keys + channelOnlyMatches.keys + partialIds)
                            .filter { !it.enrichForFastStartup(0).isAdult }
                        batch.forEach { channel -> matches[channel.id].orEmpty().forEach { (programme, meta) ->
                            events.add(meta.sport, meta.identity, programme, channel, meta.competition)
                        } }
                        batch.forEach { channel -> channelOnlyMatches[channel.id].orEmpty().forEach { (programme, sport) ->
                            events.addChannelOnly(sport, programme, channel)
                        } }
                        accumulateSportsGuideEvents(batch.filter { it.id in partialIds }, guide, scanNow, events,
                            resolver = programmeResolver, indexedStarts = indexedStarts)
                    }
                    val scannedEvents = events.events()
                    System.err.println("[Sports-Scan] candidates=${candidateIds.size} events=${scannedEvents.size} elapsed=${android.os.SystemClock.elapsedRealtime() - startedAt}ms")
                    scannedEvents
                }
                if (result == null) {
                    sportsError = true
                    return@collect
                }
                val previousEvents = sportsScan?.events.orEmpty()
                val retained = withContext(LiveSportsWorkPolicy.dispatcher) {
                    retainSportsEventOrder(previousEvents, result).reuseIfEqual(previousEvents)
                }
                val completed = SportsScanResult(request, retained)
                sportsScan = completed
                lastSportsScanAt = android.os.SystemClock.elapsedRealtime()
                viewModel.cachedSportsSchedule = completed
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                sportsError = true
            } finally { sportsLoading = false }
        }
    }
    val sidebarExpanded = !useTouchRail && categoryDrawerOpen
    // Show the guide as soon as the schedule scan has data. Metadata, channel
    // matching and artwork are enrichment passes and must not keep a usable
    // schedule behind a full-page spinner.
    val sportsWorkLoading = sportsLoading || sportsMetadataLoading || sportsBroadcastLoading || fixtureLoading || sportsCatalogueLoading || addonLoading
    val sportsCatalogueComplete = sportsScan?.request == sportsScanRequest &&
        !sportsScheduleKey.epgBackfill && completedMetadataRequest === metadataRequest &&
        completedBroadcastRequest === broadcastRequest && (sportsAddonInstallations.isEmpty() || addonReady && !addonLoading) &&
        fixtureResult?.first === fixtureRequest && decoratedResult?.first === decoratedRequest
    val freshSportsCatalogue = decoratedResult?.second ?: sportsEvents
    val allowedSportsInstallations = remember(sportsAddonInstallations) {
        sportsAddonInstallations.map { com.arflix.tv.data.model.sportsAddonInstallation(it) }.toSet()
    }
    val eligiblePreviousCatalogue = remember(lastCompleteSportsCatalogue, allowedSportsInstallations) {
        lastCompleteSportsCatalogue?.events.orEmpty().filterSportsInstallations(allowedSportsInstallations)
    }
    val eligibleFreshCatalogue = remember(freshSportsCatalogue, allowedSportsInstallations) {
        freshSportsCatalogue.filterSportsInstallations(allowedSportsInstallations)
    }
    val sportsDisplayEvents = remember(eligiblePreviousCatalogue, eligibleFreshCatalogue, sportsCatalogueComplete, guideClockMillis) {
        displaySportsCatalogue(eligiblePreviousCatalogue, eligibleFreshCatalogue, sportsCatalogueComplete, guideClockMillis)
    }
    LaunchedEffect(decoratedResult, sportsCatalogueComplete, sportsScheduleKey) {
        if (sportsCatalogueComplete) {
            val complete = eligibleFreshCatalogue.filter { it.isVisibleSportsResult(guideClockMillis) }
            val previous = lastCompleteSportsCatalogue
            val snapshot = SportsScheduleSnapshot(sportsScheduleKey, complete)
            lastCompleteSportsCatalogue = snapshot
            viewModel.cachedSportsCatalogue = snapshot
            if (snapshot != previous && (complete.isNotEmpty() || previous?.events?.isNotEmpty() == true)) {
                viewModel.saveSportsCatalogue(snapshot)
            }
        }
    }
    val sportsFollows by viewModel.sportsPreferences.follows.collectAsStateWithLifecycle(initialValue = emptyList())
    val sportsReminders by viewModel.sportsPreferences.reminders.collectAsStateWithLifecycle(initialValue = emptyList())
    val remindedProgrammeIds = remember(sportsReminders) { sportsReminders.remindedProgrammeIds() }
    val sportsChannelMemory by viewModel.sportsPreferences.channelMemory.collectAsStateWithLifecycle(initialValue = emptyMap())
    val sportsScoreAlerts by viewModel.sportsPreferences.scoreAlerts.collectAsStateWithLifecycle(initialValue = true)
    // League networks (NBA TV, Sky Sports F1, ...) found by name in this playlist, once per playlist.
    // A name search per network brand, so it does not depend on the broadcaster index being ready.
    var sportsNetworkChannels by remember(broadcasterIndexKey) { mutableStateOf<Map<String, List<IptvChannel>>?>(null) }
    LaunchedEffect(broadcasterIndexKey, sportsSelected, sportsRefresh) {
        if (!sportsSelected || !sportsNetworkChannels.isNullOrEmpty()) return@LaunchedEffect
        // Match the provider the same way the guide does: playlist channel ids are
        // "<playlistId>:…", which the portal-only id helper does not recognise.
        val providerMatches = providerMatcher(selectedProviderId, state.config)
        val excluded = broadcasterIndexKey.excludedGroups
        // The playlist may still be loading when Sports opens; try again a few times.
        repeat(4) { attempt ->
            if (state.snapshot.loadedAt.toEpochMilli() > 0L) {
                var stages = ""
                val found = runCatching {
                    withContext(Dispatchers.IO + com.arflix.tv.util.BackgroundThreadPriority) {
                        val raw = SPORTS_NETWORKS.flatMap { it.prefixes }.distinct().flatMap { prefix ->
                            viewModel.iptvRepository.pagedSearchChannels(prefix, 60)
                        }.distinctBy { it.id }
                        val enriched = raw.map { it.enrichForFastStartup(0) }
                        val ofProvider = enriched.filter(providerMatches)
                        val visible = ofProvider.filter { enrichedChannel ->
                            val channel = enrichedChannel.source
                            val group = channel.group.trim()
                            group !in excluded && com.arflix.tv.data.model.PlaylistGroupKey.build(channelPlaylistId(channel.id), group) !in excluded
                        }.filter { !it.isAdult }
                        val matched = visible.mapNotNull { enrichedChannel ->
                            sportsNetworkForChannel(enrichedChannel.source.name)?.let { it.id to enrichedChannel.source }
                        }
                        stages = "raw=${raw.size} provider=${ofProvider.size} visible=${visible.size} matched=${matched.size}" +
                            raw.take(3).joinToString(prefix = " sample=") { it.name }
                        matched.groupBy({ it.first }, { it.second })
                    }
                }.getOrElse { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    System.err.println("[Sports-Networks] search failed: ${error.message}")
                    emptyMap()
                }
                System.err.println("[Sports-Networks] $stages")
                System.err.println("[Sports-Networks] attempt=$attempt networks=${found.size} channels=${found.values.sumOf { it.size }}")
                sportsNetworkChannels = found
                if (found.isNotEmpty()) return@LaunchedEffect
            }
            delay(15_000L * (attempt + 1))
        }
    }
    val sportsNetworkRow = remember(sportsNetworkChannels, sportsFollows, guideClockMillis / 3_600_000L) {
        sportsNetworkEvents(sportsNetworkChannels.orEmpty(), sportsFollows, guideClockMillis)
    }
    // Games of followed teams get a reminder by themselves; channels of existing
    // reminders follow the latest catalogue.
    LaunchedEffect(sportsDisplayEvents, sportsFollows, guideClockMillis / 600_000L) {
        if (sportsFollows.isEmpty() && sportsReminders.isEmpty()) return@LaunchedEffect
        val events = sportsDisplayEvents
        val follows = sportsFollows
        viewModel.sportsPreferences.updateReminders { it.withAutoReminders(events, follows, System.currentTimeMillis()) }
    }
    val sportsHasVisibleEvents = remember(sportsDisplayEvents, guideClockMillis) {
        sportsDisplayEvents.any { it.isVisibleSportsResult(guideClockMillis) }
    }
    val sportsDisplayLoading = shouldShowSportsLoading(
        hasVisibleEvents = sportsHasVisibleEvents,
        workLoading = sportsWorkLoading,
        hasCompletedScan = sportsScan != null,
        scanFailed = sportsError,
    )
    val sportsDisplayFailed = !sportsDisplayLoading && sportsError && !sportsHasVisibleEvents
    var sportsOpenedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sportsSelected, sportsDisplayLoading, sportsHasVisibleEvents) {
        if (!sportsSelected) sportsOpenedAt = 0L
        else {
            if (sportsOpenedAt == 0L) sportsOpenedAt = android.os.SystemClock.elapsedRealtime()
            if (!sportsDisplayLoading && sportsHasVisibleEvents && sportsOpenedAt > 0L) {
                System.err.println("[Sports-Ready] events=${sportsDisplayEvents.size} elapsed=${android.os.SystemClock.elapsedRealtime() - sportsOpenedAt}ms")
                sportsOpenedAt = -1L
            }
        }
    }
    var focusGuideAfterDrawerClose by remember { mutableStateOf(false) }
    var focusCategoryAfterDrawerOpen by remember { mutableStateOf(false) }
    var pendingLockedGroupAction by remember { mutableStateOf<LockedGroupPinAction?>(null) }
    var lockedGroupPinError by remember { mutableStateOf("") }
    var showMissingProfilePinDialog by remember { mutableStateOf(false) }
    LaunchedEffect(currentProfile?.id) {
        unlockedGroupKeys = emptySet()
        pendingLockedGroupAction = null
        lockedGroupPinError = ""
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var focusSelectedChannelSignal by remember { mutableIntStateOf(0) }
    var focusEpgSignal by remember { mutableIntStateOf(0) }
    // Starts at 0 so opening Live TV does NOT slam focus into the channel
    // search field. It seeded to 1, and the sidebar focuses search for any
    // value > 0, so every entry began with the selector trapped in the search
    // box. focusPlaylistSearch() still bumps it when the user actually asks
    // for search.
    var focusSearchCategorySignal by remember { mutableIntStateOf(0) }
    // Bumped to put the selector on the category list (never on search).
    var focusCategoryRailSignal by remember { mutableIntStateOf(0) }
    // Full-screen playback mode — pressing OK on an EPG row expands the
    // mini-player to cover the whole screen. Back collapses back to the grid.
    //
    // Being handed a specific channel (Home's Favorite TV row, launcher deep links)
    // means "play this now", so open straight into fullscreen. This used to key off
    // initialStreamUrl, which forced callers to pass a raw URL just to get autoplay.
    var isFullScreen by rememberSaveable {
        mutableStateOf(initialChannelId != null || initialStreamUrl != null)
    }
    val fsProgress by animateFloatAsState(
        targetValue = if (isFullScreen) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv-fullscreen-progress",
    )
    val miniPlayerActive = !isFullScreen && fsProgress == 0f
    var pendingFocusAfterFullscreenExit by remember { mutableStateOf<String?>(null) }
    // Set while we are still in that launched-to-play session. Backing out of it should
    // return to whoever launched us (Home), not strand the user in the Live TV guide
    // they never asked for. Cleared on the first exit so later fullscreen sessions
    // collapse to the guide as normal.
    var returnToCallerOnFullscreenExit by rememberSaveable {
        mutableStateOf(initialChannelId != null || initialStreamUrl != null)
    }
    var fullscreenGuideOpen by remember { mutableStateOf(false) }
    var quickZapOpen by remember { mutableStateOf(false) }
    var variantPickerChannel by remember { mutableStateOf<EnrichedChannel?>(null) }
    // The channel whose guide the user is fixing (channel menu > Fix guide).
    var guideFixChannel by remember { mutableStateOf<EnrichedChannel?>(null) }
    var sourcesChannel by remember { mutableStateOf<EnrichedChannel?>(null) }
    // Subtitle choices made on a channel this session, by channel id ("off" or a language).
    val liveSubtitleChoices = remember { mutableStateMapOf<String, String>() }
    var subtitlePickerOpen by remember { mutableStateOf(false) }
    // Audio choices made on a channel this session, by channel id (a language or track key).
    // Remembered on this device, so a channel keeps its second language or 5.1 track next time.
    val liveAudioChoices = remember { mutableStateMapOf<String, String>().apply { putAll(LivePlayerPrefs.audioChoices(context)) } }
    var livePictureMode by remember { mutableStateOf(LivePlayerPrefs.pictureMode(context)) }
    /** Sleep timer: minutes chosen on the play bar (0 = off) and when it ends. */
    var liveSleepMinutes by remember { mutableIntStateOf(0) }
    var liveSleepAtMs by remember { mutableStateOf<Long?>(null) }
    var audioPickerOpen by remember { mutableStateOf(false) }
    var liveNightAudio by remember { mutableStateOf(LivePlayerPrefs.nightAudio(context)) }
    var sourcesLoading by remember { mutableStateOf(false) }
    var sourcesFailed by remember { mutableStateOf(false) }
    var sourcesVariants by remember { mutableStateOf<List<EnrichedChannel>>(emptyList()) }
    LaunchedEffect(sourcesChannel, hiddenGroupSet, restrictedGroupSet) {
        val channel = sourcesChannel ?: return@LaunchedEffect
        sourcesLoading = true
        sourcesFailed = false
        sourcesVariants = emptyList()
        try {
            sourcesVariants = withContext(Dispatchers.IO) {
                // Same identity as the merged "All channels" list, so every hidden copy shows up.
                val targetId = com.arflix.tv.data.repository.IptvChannelMerge.key(channel.source.epgId, channel.source.tvgName)
                val candidates = viewModel.iptvRepository.pagedChannelVariants(targetId)
                    .mapIndexed { index, source -> source.enrichForFastStartup(index + 1) }
                    .filterNot { isRestrictedPlaylistGroup(it, hiddenGroupSet + restrictedGroupSet) }

                // If the database already returns the channel, we use its natural order.
                // We'll only force it if, for some strange reason, it doesn't appear in the results.
                val baseList = if (candidates.any { it.id == channel.id }) candidates else listOf(channel) + candidates
                baseList.distinctBy { it.id }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            sourcesFailed = true
        } finally {
            sourcesLoading = false
        }
    }
    LaunchedEffect(isFullScreen) {
        if (!isFullScreen) sourcesChannel = null
    }
    // Channel long-press menu (favourite, reorder favourites, quality variants).
    var channelMenu by remember { mutableStateOf<ChannelMenuState?>(null) }
    // True once the current OK hold has already opened the menu. Lives on the screen, not
    // on ChannelRow: the row is a LazyColumn item and opening the menu rebuilds the list,
    // so a latch stored per-row was recycled mid-hold — every later repeat re-fired the
    // long press (menu flickering open/closed) and the release still read as a click
    // (channel opened). Screen-level state survives the rebuild.
    // Holding OK does NOT stay one key press. After the first genuine auto-repeat burst
    // (repeat=0,1,2 sharing a downTime) the platform starts emitting a stream of brand new
    // press/release pairs — each with its own downTime and repeat=0, ~33ms apart — which
    // are byte-for-byte identical to deliberate short clicks. Captured from a real 3s hold:
    //   DOWN r=0 down=16034223 / DOWN r=1 / DOWN r=2 / UP        <- the actual press
    //   DOWN r=0 down=16034724 / UP  <- picked a menu item
    //   DOWN r=0 down=16034757 / UP  <- tuned the channel
    val selectKeyGuard = remember { GuideSelectKeyGuard() }
    // A second selection on the currently playing programme offers Watch Live
    // and, only after a confident movie/series match, Stream Now.
    var programActionDialog by remember { mutableStateOf<ProgramActionData?>(null) }
    /** A later show (or one aired without catch-up) whose details and Remind me are open. */
    var programmeInfo by remember { mutableStateOf<ProgramActionData?>(null) }
    var programActionVodMatch by remember { mutableStateOf<ArvioMediaItem?>(null) }
    var programActionLookupInProgress by remember { mutableStateOf(false) }
    val programActionLookupGuard = remember { EpgVodLookupGuard() }
    val programActionLookupJob = remember { arrayOf<Job?>(null) }
    fun invalidateProgramActionLookup() {
        programActionLookupJob[0]?.cancel()
        programActionLookupJob[0] = null
        programActionLookupGuard.invalidate()
        programActionDialog = null
        programActionVodMatch = null
        programActionLookupInProgress = false
    }
    LaunchedEffect(
        selectedCategoryId,
        selectedProviderId,
        focusedChannelId,
        searchOpen,
        variantPickerChannel,
        isFullScreen,
        fullscreenGuideOpen,
        quickZapOpen,
    ) {
        invalidateProgramActionLookup()
    }
    LaunchedEffect(isFullScreen) {
        onFullscreenChanged(isFullScreen)
    }
    DisposableEffect(Unit) {
        onDispose {
            programActionLookupJob[0]?.cancel()
            programActionLookupGuard.invalidate()
            onFullscreenChanged(false)
        }
    }
    // Focus requesters for the three regions.
    val sidebarFocus = remember { FocusRequester() }
    val providerFocus = remember { FocusRequester() }
    val epgFocus = remember { FocusRequester() }
    val fsFocus = remember { FocusRequester() }
    val emptyStateButtonFocus = remember { FocusRequester() }
    val sidebarListState = rememberLazyListState()

    var hudPokeSignal by remember { mutableStateOf(0) }
    var isHudVisible by remember { mutableStateOf(false) }
    // Bumped to dismiss the HUD from outside, so Back can close it without
    // leaving fullscreen.
    var hudHideSignal by remember { mutableStateOf(0) }
    // Bumped when the subtitle or audio list closes, so focus returns to the HUD button row.
    var hudRefocusSignal by remember { mutableStateOf(0) }
    // The HUD shows itself for a few seconds after a zap, but only OK hands it
    // the focus. While it is not engaged the arrow keys stay with playback.
    var hudEngaged by remember { mutableStateOf(false) }
    var lastZapAtMs by remember { mutableLongStateOf(0L) }

    // A subtitle or audio list is opened from the engaged controls; closing it goes back to
    // them, with focus on the button that opened it, even if the HUD timed out meanwhile.
    fun returnToHudControls() {
        hudEngaged = true
        hudPokeSignal++
        hudRefocusSignal++
    }

    // Dismissing the controls takes the focused button out of composition, so
    // hand the focus back to the playback surface — otherwise the next key
    // press lands nowhere and the remote looks dead. An open subtitle or audio list keeps the
    // focus: the HUD timing out behind it must not hand the arrows back to channel zapping.
    LaunchedEffect(isHudVisible) {
        if (!isHudVisible && isFullScreen && !fullscreenGuideOpen && !quickZapOpen &&
            !subtitlePickerOpen && !audioPickerOpen
        ) {
            runCatching { fsFocus.requestFocus() }
        }
    }
    var guideOpenedFromQuickZap by remember { mutableStateOf(false) }
    var guideChannel by remember { mutableStateOf<EnrichedChannel?>(null) }
    val fullscreenGuideChannelId = (guideChannel ?: playingChannel)?.id
    // A channel's own schedule reaches days ahead: one channel from the local
    // guide index is cheap, unlike widening the whole grid.
    var channelScheduleAhead by remember { mutableStateOf<Pair<String, IptvNowNext>?>(null) }
    LaunchedEffect(fullscreenGuideOpen, fullscreenGuideChannelId, guideQueryBucket) {
        val id = fullscreenGuideChannelId
        if (!fullscreenGuideOpen || id == null) return@LaunchedEffect
        val anchor = guideQueryBucket * 15L * 60_000L
        val fixes = guideFixes
        val guideId = fixes.guideChannelOf(id) ?: return@LaunchedEffect
        // Back as far as the archive goes, so the day rail reaches every replayable day.
        val pastMs = maxOf(VisibleGuidePastWindowMs, IptvGuideHistory.days((guideChannel ?: playingChannel)?.source) * IptvGuideHistory.DAY_MS)
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                viewModel.iptvRepository.indexedGuideWindow(setOf(guideId), anchor - pastMs, anchor + ChannelScheduleFutureWindowMs)[guideId]
                    ?.let { com.arflix.tv.data.repository.shiftGuide(it, fixes.offsetMsFor(guideId)) }
            }.getOrNull()
        }
        if (loaded != null) channelScheduleAhead = id to loaded
    }
    val fullscreenGuide = remember(
        fullscreenGuideChannelId,
        fullscreenGuideChannelId?.let { state.snapshot.nowNext[it] },
        fullscreenGuideChannelId?.let { effectiveGuideNowNext[it] },
        channelScheduleAhead,
        guideClockMillis,
        guideFixes,
    ) {
        val fixedSnapshot = if (guideFixes.isEmpty) state.snapshot.nowNext
            else fullscreenGuideChannelId?.let { id -> guideFixes.resolve(id) { state.snapshot.nowNext[it] }?.let { mapOf(id to it) } }.orEmpty()
        val base = resolveFullscreenGuide(fullscreenGuideChannelId, fixedSnapshot, effectiveGuideNowNext, guideClockMillis)
        val ahead = channelScheduleAhead?.takeIf { it.first == fullscreenGuideChannelId }?.second
        if (ahead == null) base else mergeGuideSlices(base, ahead, guideClockMillis)
    }

    fun getAvailableCategoryIds(tree: LiveCategoryTree): List<String> {
        val list = mutableListOf<String>()
        tree.top.forEach { cat ->
            if (cat.count > 0 || cat.id == "all") {
                list.add(cat.id)
                if (cat.id == "all") {
                    cat.children.forEach { child ->
                        if (child.count > 0) list.add(child.id)
                    }
                }
            }
        }
        IptvChannelEdits.folders.forEach { folder -> if (folder.channels.isNotEmpty()) list.add(folderCategoryId(folder.id)) }
        playlistCategorySections.forEach { section ->
            section.categories.forEach { cat ->
                if (cat.count > 0) list.add(cat.id)
            }
        }
        tree.global.categories.forEach { cat ->
            if (cat.count > 0) list.add(cat.id)
        }
        tree.countries.categories.forEach { country ->
            if (country.count > 0) {
                list.add(country.id)
                country.children.forEach { child ->
                    if (child.count > 0) list.add(child.id)
                }
            }
        }
        tree.adult.categories.forEach { cat ->
            if (cat.count > 0) list.add(cat.id)
        }
        return list.distinct()
    }

    LaunchedEffect(state.tvSessionLoaded, state.tvSession.lastGroupName, visibleEnrichedState.value.tree, playlistCategorySections, startupCategoryApplied, favSet.isNotEmpty()) {
        if (startupCategoryApplied || !state.tvSessionLoaded) return@LaunchedEffect
        val tree = visibleEnrichedState.value.tree
        if (tree.top.isEmpty() && tree.global.categories.isEmpty() && playlistCategorySections.isEmpty()) return@LaunchedEffect
        selectedCategoryId = LiveTvStartup.resumeCategoryId(
            lastGroupName = state.tvSession.lastGroupName,
            availableCategoryIds = getAvailableCategoryIds(tree).toSet(),
            hasFavorites = favSet.isNotEmpty(),
        )
        startupCategoryApplied = true
    }

    fun cycleCategory(forward: Boolean) {
        val tree = visibleEnrichedState.value.tree
        val ids = getAvailableCategoryIds(tree)
        if (ids.isEmpty()) return
        val currentIndex = ids.indexOf(selectedCategoryId)
        val nextIndex = if (forward) {
            (currentIndex + 1) % ids.size
        } else {
            (currentIndex - 1 + ids.size) % ids.size
        }
        selectedCategoryId = ids.getOrNull(nextIndex) ?: "all"
    }

    fun openFullscreenGuide(channel: EnrichedChannel? = playingChannel, fromQuickZap: Boolean = false) {
        guideChannel = channel
        guideOpenedFromQuickZap = fromQuickZap
        quickZapOpen = false
        // The view model reads the complete local archive first and owns coverage/backoff.
        // A row count cannot tell whether the guide covers hours or days.
        viewModel.refreshCatchupHistoryForChannel(channel?.id, channel?.source)
        fullscreenGuideOpen = true
        hudPokeSignal++
    }

    DisposableEffect(activity, isFullScreen, isTouchDevice) {
        if (!isTouchDevice || !isFullScreen) {
            return@DisposableEffect onDispose { }
        }

        val previousOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val window = activity?.window
        if (window != null) {
            val controller = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            if (previousOrientation != null) {
                if (deviceType == DeviceType.PHONE) {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                } else {
                    activity?.requestedOrientation = previousOrientation
                }
            }
            if (window != null) {
                @Suppress("DEPRECATION")
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                    window.isStatusBarContrastEnforced = false
                }
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
                controller.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    // Single source for the previous channel: every path that changes the
    // channel ends up writing playingChannelId, so observing it here keeps the
    // toggle correct no matter which one was used.
    LaunchedEffect(playingChannelId) {
        val current = playingChannelId ?: return@LaunchedEffect
        val last = lastTunedChannelId
        if (last != null && last != current) {
            previousChannelId = last
        }
        lastTunedChannelId = current
    }

    // Tune straight to a channel without leaving fullscreen. Shared by zapping
    // and by the previous-channel jump so both leave the same state behind.
    fun tuneToDisplayChannel(channel: EnrichedChannel) {
        noteGuideUserNavigation()
        playingChannelId = channel.id
        focusedChannelId = channel.id
        epgPrefetchAnchorId = channel.id
        rememberedChannelByCategory[categoryScope] = channel.id
        playingCatchupProgram = null
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
    }

    val channelZapOrder = remember(categoryScope, isFullScreen) { ChannelZapOrder() }
    val zapChannelIds = remember(filteredChannels) { filteredChannels.map { it.id } }
    SideEffect { channelZapOrder.update(zapChannelIds) }

    // Use the same category and order as the guide, never the global startup window.
    fun zap(delta: Int) {
        if (filteredChannels.isEmpty()) return
        channelZapOrder.update(zapChannelIds)
        val currentDisplayId = displayChannelIdFor(playingChannelId, visibleChannelsById, variantGroups)
        val complete = filteredChannelsState.value.size >= selectedCategoryTotalCount
        val targetId = channelZapOrder.next(playingChannelId, currentDisplayId, delta, complete)
        if (targetId == null) {
            if (!complete) requestGuideWindowAfter()
            return
        }
        val index = filteredChannelIndexById[targetId] ?: return
        val target = filteredChannels.getOrNull(index)?.takeIf { it.id == targetId } ?: return
        if (!complete && index >= filteredChannels.size - 16) requestGuideWindowAfter()
        tuneToDisplayChannel(target)
    }

    // Jump back to the channel that was playing before this one, so the right
    // arrow toggles between the last two. Returns false when there is no
    // previous channel yet or it has dropped out of the visible list.
    fun tunePreviousChannel(): Boolean {
        val target = previousChannelId
            ?.let { id -> visibleChannelsById[id] ?: allDisplayChannels.firstOrNull { channel -> channel.id == id } }
            ?: return false
        tuneToDisplayChannel(target)
        return true
    }

    var categoryDrawerOpenedByBack by remember { mutableStateOf(false) }
    fun focusPlaylistSearch() {
        noteGuideUserNavigation()
        categoryDrawerOpen = true
        focusZone = LiveTvFocusZone.CATEGORY_LIST
        focusSearchCategorySignal += 1
        runCatching { sidebarFocus.requestFocus() }
    }

    fun openCategoryDrawer(byBack: Boolean = false) {
        noteGuideUserNavigation()
        categoryDrawerOpenedByBack = byBack
        categoryDrawerOpen = true
        focusCategoryAfterDrawerOpen = true
        focusZone = LiveTvFocusZone.CATEGORY_LIST
        runCatching { sidebarFocus.requestFocus() }
    }

    // Keep focus in the sidebar while that zone is active — but NOT while the
    // channel list is still loading. During a load the list is recomposing
    // underneath the focused item, so Compose keeps dropping focus and this
    // effect kept re-grabbing it: pressing a direction key while loading sent
    // the selector jumping in unrelated directions, and it stayed pinned to the
    // search field until everything had finished. Once channels exist the
    // layout is stable and normal focus handling behaves predictably.
    val channelsReady = currentUiState.snapshot.channels.isNotEmpty()
    LaunchedEffect(focusZone, isTouchDevice, channelsReady) {
        if (LiveTvStartup.shouldClaimSidebarFocus(
                isTouchDevice = isTouchDevice,
                isCategoryZoneActive = focusZone == LiveTvFocusZone.CATEGORY_LIST,
                channelsLoaded = channelsReady,
            )
        ) {
            // An opening menu picks its own row; this would put the cursor on the search field.
            if (!focusCategoryAfterDrawerOpen) runCatching { sidebarFocus.requestFocus() }
        }
    }

    fun focusProviderSwitcher() {
        noteGuideUserNavigation()
        if (!isTouchDevice && !sportsSelected && filteredChannels.isNotEmpty()) {
            categoryDrawerOpen = false
            focusZone = LiveTvFocusZone.EPG
            return
        }
        // Playlist sections replace the standalone provider selector. Route focus
        // straight into the category rail when that selector is not composed.
        if (playlistCategorySections.isNotEmpty() || providerFilters.size <= 1) {
            openCategoryDrawer()
            return
        }
        focusZone = LiveTvFocusZone.PROVIDER_SWITCHER
        runCatching { providerFocus.requestFocus() }
    }

    fun focusChannelList(channelId: String? = focusedChannelId ?: playingChannelId) {
        noteGuideUserNavigation()
        // The guide lists a channel once; what plays can be one of its other copies.
        val listedId = if (isTouchDevice) channelId
            else displayChannelIdFor(channelId, visibleEnrichedState.value.index.byId, variantGroups) ?: channelId
        listedId?.let {
            focusedChannelId = it
            epgPrefetchAnchorId = it
            rememberedChannelByCategory[categoryScope] = it
            val index = filteredChannelIndexById[it]
            if (shouldWindowGuide && index != null && index !in guideWindowStart until guideWindowEnd) {
                setGuideWindow(guideWindowAround(index, filteredChannels.size))
            }
        }
        focusZone = if (isTouchDevice) LiveTvFocusZone.CHANNEL_LIST else LiveTvFocusZone.EPG
        focusSelectedChannelSignal += 1
        if (channelId == null) {
            runCatching { epgFocus.requestFocus() }
        }
    }

    fun focusEpg(channelId: String) {
        noteGuideUserNavigation()
        // Until a real guide cell reports focus, show this channel's own
        // current programme/fallback rather than a cell from the previous visit.
        focusedProgramme = null
        focusedChannelId = channelId
        epgPrefetchAnchorId = channelId
        rememberedChannelByCategory[categoryScope] = channelId
        val index = filteredChannelIndexById[channelId]
        if (shouldWindowGuide && index != null && index !in guideWindowStart until guideWindowEnd) {
            setGuideWindow(guideWindowAround(index, filteredChannels.size))
        }
        focusZone = LiveTvFocusZone.EPG
        focusEpgSignal += 1
    }

    fun enterSelectedCategory(categoryId: String, closeDrawer: Boolean = true) {
        noteGuideUserNavigation()
        focusCommitJob[0]?.cancel()
        mobileScrollCommitJob[0]?.cancel()
        focusedChannelObject[0] = null
        selectedCategoryId = categoryId
        if (isTouchDevice) currentMode = LiveTvStartup.LiveTvMode.Guide
        if (closeDrawer) {
            categoryDrawerOpen = false
            focusGuideAfterDrawerClose = true
            if (!isTouchDevice) focusZone = LiveTvFocusZone.EPG
        }
        viewModel.rememberTvSession(
            lastGroupName = categoryId,
            lastFocusedZone = "CATEGORY",
            markOpened = false,
        )
    }

    LaunchedEffect(selectedCategoryId, startupCategoryApplied) {
        if (startupCategoryApplied && selectedCategoryId.isNotBlank()) {
            viewModel.rememberTvSession(
                lastGroupName = selectedCategoryId,
                markOpened = false,
            )
        }
    }

    fun requestCategorySelection(categoryId: String, closeDrawer: Boolean = true) {
        if (categoryId == SPORTS_GUIDE_CATEGORY) {
            sportsSelected = true
            sportsBoardState.startOver()
            focusGuideAfterDrawerClose = false
            categoryDrawerOpen = false
            if (!isTouchDevice) {
                focusZone = LiveTvFocusZone.SPORTS
                sportsFocusSignal++
            }
            return
        }
        sportsSelected = false
        val category = visibleEnrichedState.value.tree.byId(categoryId)
        val groupKey = category?.pendingCategoryUnlock(state.lockedGroups, unlockedGroupKeys)
        if (groupKey != null) {
            if (currentProfile?.pin.isNullOrBlank()) {
                showMissingProfilePinDialog = true
            } else {
                lockedGroupPinError = ""
                pendingLockedGroupAction = LockedGroupPinAction.OpenCategory(categoryId, groupKey)
            }
            return
        }
        enterSelectedCategory(categoryId, closeDrawer)
    }

    fun requestCategoryLockToggle(playlistId: String?, groupName: String, wasLocked: Boolean) {
        val sourceId = playlistId?.trim().orEmpty()
        if (sourceId.isBlank() || groupName.isBlank()) return
        if (currentProfile?.pin.isNullOrBlank()) {
            showMissingProfilePinDialog = true
            return
        }
        lockedGroupPinError = ""
        pendingLockedGroupAction = LockedGroupPinAction.ToggleLock(sourceId, groupName, wasLocked)
    }

    LaunchedEffect(categoryDrawerOpen, focusCategoryAfterDrawerOpen, selectedCategoryId) {
        if (!categoryDrawerOpen || !focusCategoryAfterDrawerOpen || useTouchRail) return@LaunchedEffect
        repeat(4) {
            delay(32L)
            focusCategoryRailSignal += 1
        }
        focusCategoryAfterDrawerOpen = false
    }

    LaunchedEffect(categoryDrawerOpen, focusGuideAfterDrawerClose, categoryScope, filteredChannelsScopeKey, filteredChannelsWindowKey) {
        if (categoryDrawerOpen || !focusGuideAfterDrawerClose || useTouchRail || filteredChannels.isEmpty() ||
            filteredChannelsScopeKey != categoryScope
        ) {
            return@LaunchedEffect
        }
        val target = rememberedChannelByCategory[categoryScope]
            ?.takeIf { it in filteredChannelIndexById }
            ?: playingChannelId?.let { displayChannelIdFor(it, visibleEnrichedState.value.index.byId, variantGroups) }
                ?.takeIf { it in filteredChannelIndexById }
            ?: filteredChannels.firstOrNull()?.id
        delay(16L)
        focusGuideAfterDrawerClose = false
        focusChannelList(target)
    }

    /** From the category menu back to the page beside it, where the cursor was. */
    fun leaveCategoryDrawer() {
        categoryDrawerOpen = false
        focusGuideAfterDrawerClose = false
        if (sportsSelected) {
            focusZone = LiveTvFocusZone.SPORTS
            sportsFocusSignal++
            return
        }
        focusChannelList(
            rememberedChannelByCategory[categoryScope]?.takeIf { it in filteredChannelIndexById }
                ?: playingChannelId?.let { displayChannelIdFor(it, visibleEnrichedState.value.index.byId, variantGroups) }
                    ?.takeIf { it in filteredChannelIndexById }
                ?: filteredChannels.firstOrNull()?.id
        )
    }

    fun exitFullScreenPlayback() {
        // Launched straight into playback from elsewhere — hand control back to that
        // caller instead of dropping the user into the guide. Every fullscreen Back
        // path routes through here, so this covers the key handlers too.
        if (returnToCallerOnFullscreenExit) {
            returnToCallerOnFullscreenExit = false
            fullscreenGuideOpen = false
            isFullScreen = false
            onBack()
            return
        }
        val returnFocusChannelId = playingChannelId ?: focusedChannelId
        fullscreenGuideOpen = false
        isFullScreen = false
        hudPokeSignal++
        pendingFocusAfterFullscreenExit = returnFocusChannelId
    }

    LaunchedEffect(isFullScreen, fsProgress) {
        if (!isFullScreen && fsProgress == 0f) {
            val target = pendingFocusAfterFullscreenExit
            if (target != null) {
                pendingFocusAfterFullscreenExit = null
                if (sportsSelected) {
                    focusZone = LiveTvFocusZone.SPORTS
                    sportsFocusSignal++
                } else focusChannelList(target)
            }
        }
    }

    fun openVariantPicker(channel: EnrichedChannel) {
        noteGuideUserNavigation()
        if (variantCountFor(channel, variantGroups) > 1) {
            variantPickerChannel = channel
        }
    }

    fun openChannelMenu(channel: EnrichedChannel, fromKeyHold: Boolean = false) {
        noteGuideUserNavigation()
        // A held OK keeps auto-repeating after this fires. Suppress every select key
        // until the user actually lets go, otherwise those repeats land on the menu that
        // just opened and immediately pick whatever is focused. Checking "is the menu
        // open?" instead is a race: that guard reads channelMenuActions, a plain captured
        // val that is only correct after recomposition, and repeats arrive sooner.
        if (fromKeyHold) selectKeyGuard.blockCurrentPress(includeSyntheticBurst = true)
        val nowMs = System.currentTimeMillis()
        val guide = effectiveGuideNowNext[channel.id]?.atTime(nowMs)
        channelMenu = ChannelMenuState(
            channelId = channel.id,
            channelName = channel.name,
            isFavorite = channel.id in favSet,
            hasVariants = variantCountFor(channel, variantGroups) > 1,
            canRestart = guide?.now?.let { IptvGuideHistory.canReplay(channel.source, it, nowMs) } == true,
            hasNextShow = guide?.next != null,
            groupName = channel.source.group.trim().takeIf { it.isNotBlank() && folderIdOf(selectedCategoryId) == null },
            channel = channel,
        )
    }

    fun playVariant(channel: EnrichedChannel) {
        noteGuideUserNavigation()
        val displayId = displayChannelIdFor(channel.id, visibleEnrichedState.value.index.byId, variantGroups) ?: channel.id
        playingChannelId = channel.id
        focusedChannelId = displayId
        epgPrefetchAnchorId = displayId
        rememberedChannelByCategory[categoryScope] = displayId
        playingCatchupProgram = null
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
        focusChannelList(displayId)
    }

    fun playProgramInMini(channel: EnrichedChannel, program: IptvProgram?) {
        if (program?.catchupAvailable == false) return
        noteGuideUserNavigation()
        val playbackChannel = if (program != null) {
            catchupPlaybackVariant(channel, visibleChannels)
        } else {
            channel
        }
        if (program != null && playbackChannel.id != channel.id) {
            System.err.println(
                "[IPTV-Catchup] using archive variant source=${channel.id} playback=${playbackChannel.id} " +
                    "quality=${playbackChannel.quality.label} days=${playbackChannel.catchupDays}"
            )
        }
        focusedChannelId = playbackChannel.id
        epgPrefetchAnchorId = playbackChannel.id
        rememberedChannelByCategory[categoryScope] = playbackChannel.id
        playingChannelId = playbackChannel.id
        playingCatchupProgram = program
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
        focusChannelList(playbackChannel.id)
    }

    fun isSamePlayingChannel(channel: EnrichedChannel): Boolean {
        val currentDisplayId = displayChannelIdFor(
            playingChannelId,
            visibleEnrichedState.value.index.byId,
            variantGroups,
        )
        return channel.id == playingChannelId || channel.id == currentDisplayId
    }

    // A game started from Sports moves on to its next channel when one fails for good.
    var sportsFailover by remember { mutableStateOf<SportsFailover?>(null) }
    DisposableEffect(Unit) { onDispose { viewModel.sportsPreferences.setWatchingEvent(null) } }

    fun playLiveFullscreen(channel: EnrichedChannel) {
        if (sportsFailover?.covers(channel.id) != true) {
            sportsFailover = null
            viewModel.sportsPreferences.setWatchingEvent(null)
        }
        invalidateProgramActionLookup()
        noteGuideUserNavigation()
        playingChannelId = channel.id
        focusedChannelId = channel.id
        epgPrefetchAnchorId = channel.id
        rememberedChannelByCategory[categoryScope] = channel.id
        playingCatchupProgram = null
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
        isFullScreen = true
        hudPokeSignal++
    }

    // A kick-off reminder asked to switch: play its first channel that this playlist has.
    val pendingSportsSwitch by viewModel.sportsPreferences.pendingSwitch.collectAsStateWithLifecycle()
    LaunchedEffect(pendingSportsSwitch, state.snapshot.loadedAt) {
        if (pendingSportsSwitch == null || state.snapshot.loadedAt.toEpochMilli() <= 0L) return@LaunchedEffect
        val request = viewModel.sportsPreferences.consumeSwitch() ?: return@LaunchedEffect
        if (System.currentTimeMillis() - request.requestedAt > 120_000L) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            runCatching { viewModel.iptvRepository.pagedChannelsByIds(request.channelIds) }.getOrDefault(emptyList())
        }
        val ordered = request.channelIds.mapNotNull { id -> found.firstOrNull { it.id == id } }
        val channel = ordered.firstOrNull()
        if (channel != null) {
            channelSwitchApplied = true
            sportsFailover = SportsFailover(request.eventId, request.title, ordered)
            viewModel.sportsPreferences.setWatchingEvent(request.eventId.removePrefix("sportsdb:"))
            playLiveFullscreen(channel.enrich(0))
        } else sportsSelected = true
    }

    /** A channel picked on a game's sheet: remembered for its competition, with the game's other channels as failover. */
    fun playSportsChannel(event: SportsGuideEvent, channel: IptvChannel, candidates: List<IptvChannel>) {
        val keys = event.channelMemoryKeys()
        if (keys.isNotEmpty()) coroutineScope.launch { viewModel.sportsPreferences.rememberChannel(keys, channel.id) }
        sportsFailover = sportsFailoverFor(event, channel, candidates)
        viewModel.sportsPreferences.setWatchingEvent(event.fixture?.id)
        playLiveFullscreen(channel.enrich(0))
    }

    // -- Multiview and recordings ---------------------------------------------------------------
    // Multiview runs on the Sports page or over the guide (a channel's menu). Either way the Live
    // TV player is suspended while it is open, so its tiles get the connections the player gave
    // back. Recordings run in their own service.
    val multiviewCapacity = remember(context) { deviceMultiviewCapacity(context) }
    var multiviewTiles by remember { mutableStateOf<List<MultiviewTile>>(emptyList()) }
    var multiviewOpen by remember { mutableStateOf(false) }
    var recordingsOpen by remember { mutableStateOf(false) }
    val liveRecordings by remember(context) { com.arflix.tv.recording.LiveRecordingStore.recordings(context.applicationContext) }.collectAsState()
    val recordedEventIds = remember(liveRecordings) { liveRecordings.filter { !it.isFinal }.mapNotNullTo(hashSetOf()) { it.eventId } }
    LaunchedEffect(Unit) { com.arflix.tv.recording.LiveRecordingScheduler.kick(context.applicationContext) }
    // Android 13+: without this the recording runs but shows no notification and no Stop button.
    val notificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) android.widget.Toast.makeText(context, context.getString(R.string.recording_notification_permission), android.widget.Toast.LENGTH_LONG).show()
    }
    fun askNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) runCatching { notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    // A game opened full screen from multiview comes back to the board on Back.
    var multiviewReturnPending by remember { mutableStateOf(false) }

    // The board only draws outside fullscreen (issue #1173): opening it from the fullscreen
    // player's channel menu has to drop back to the guide first, or nothing appears.
    fun showMultiview() {
        if (isFullScreen) {
            fullscreenGuideOpen = false
            isFullScreen = false
        }
        multiviewOpen = true
    }

    fun addToMultiview(event: SportsGuideEvent, channels: List<IptvChannel>) {
        val tile = sportsMultiviewTile(event, channels, System.currentTimeMillis()) ?: return
        when (val result = multiviewTiles.adding(tile, multiviewCapacity)) {
            is MultiviewAddResult.Added -> multiviewTiles = result.tiles
            is MultiviewAddResult.AlreadyThere -> Unit
            MultiviewAddResult.Full -> android.widget.Toast.makeText(
                context, context.getString(R.string.multiview_full, multiviewCapacity), android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        showMultiview()
    }

    /** A channel's menu, "Watch in multiview": the playing channel joins too, so the first add already splits. */
    fun addChannelToMultiview(channelId: String, menuChannel: EnrichedChannel? = null) {
        val channel = menuChannel ?: visibleEnrichedState.value.index.byId[channelId]
            ?: allDisplayChannels.firstOrNull { it.id == channelId } ?: return
        val playing = playingChannel?.takeIf { playingCatchupProgram == null }?.let { channelMultiviewTile(it.source) }
        when (val result = multiviewTiles.addingChannel(channelMultiviewTile(channel.source), playing, multiviewCapacity)) {
            is MultiviewAddResult.Added -> multiviewTiles = result.tiles
            is MultiviewAddResult.AlreadyThere -> Unit
            MultiviewAddResult.Full -> android.widget.Toast.makeText(
                context, context.getString(R.string.multiview_full_channels, multiviewCapacity), android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        showMultiview()
    }

    fun toggleRecording(event: SportsGuideEvent, channels: List<IptvChannel>) {
        val app = context.applicationContext
        val existing = liveRecordings.firstOrNull { it.eventId == event.id && !it.isFinal }
        if (existing != null) {
            com.arflix.tv.recording.LiveRecordingScheduler.cancel(app, existing.id)
            android.widget.Toast.makeText(context, context.getString(R.string.recording_cancelled_toast), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val recordable = channels.distinctBy { it.id }.filter { it.drmInfo == null && !it.id.startsWith("sports-addon:") }
        if (recordable.isEmpty()) {
            android.widget.Toast.makeText(context, context.getString(R.string.recording_error_protected), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        com.arflix.tv.recording.LiveRecordingScheduler.add(app, com.arflix.tv.recording.LiveRecording(
            id = com.arflix.tv.recording.LiveRecordingScheduler.newId(),
            title = event.title,
            channels = recordable.take(5),
            programmeStart = event.programme.startUtcMillis,
            programmeEnd = event.programme.endUtcMillis,
            createdAt = System.currentTimeMillis(),
            eventId = event.id,
            sport = event.sport.name,
        ))
        askNotificationPermission()
        val live = event.programme.startUtcMillis <= System.currentTimeMillis()
        android.widget.Toast.makeText(
            context,
            context.getString(if (live) R.string.recording_started_toast else R.string.recording_scheduled_toast, event.title),
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    fun playAddonSource(event: com.arflix.tv.data.model.SportsAddonEvent, stream: com.arflix.tv.data.repository.SportsAddonStream) {
        if (sportsAddonInstallations.none { com.arflix.tv.data.model.sportsAddonInstallation(it) == event.installation }) return
        if (stream.external) {
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(stream.url))) }
            return
        }
        val channel = IptvChannel("sports-addon:${event.key}", event.title, stream.url, event.addonName,
            logo = event.artwork, requestHeaders = stream.headers).enrichForFastStartup(0)
        retainedPlayingChannel = channel
        playLiveFullscreen(channel)
    }

    /**
     * Get the current live programme for a channel, using the same guide data
     * the EPG grid is already displaying. This is the direct source — no identity-
     * key aliasing or cross-playlist matching. If the grid shows a programme,
     * this returns it; if the grid shows "guide pending", this returns null.
     */
    fun displayedCurrentProgram(channel: EnrichedChannel): IptvProgram? =
        effectiveGuideNowNext[channel.id]?.now?.takeIf { it.isLive(guideClockMillis) }

    fun resolveVodOrPlayFullscreen(channel: EnrichedChannel, program: IptvProgram) {
        invalidateProgramActionLookup()
        if (!epgChannelAllowsVodSearch(channel.source.name, channel.source.group)) {
            playLiveFullscreen(channel)
            return
        }
        val lookupGeneration = programActionLookupGuard.beginLookup()
        programActionLookupInProgress = true
        programActionLookupJob[0] = coroutineScope.launch {
            try {
                val match = viewModel.findEpgVodMatch(
                    title = program.title,
                    description = program.description,
                    channelName = channel.source.name,
                    channelGroup = channel.source.group,
                )
                if (!programActionLookupGuard.isCurrent(lookupGeneration)) return@launch
                if (
                    !epgVodLookupCanPublish(
                        selectedProgram = program,
                        currentProgram = viewModel.uiState.value.snapshot.nowNext[channel.id]?.now
                            ?: currentProgramForAction(channel),
                        nowMillis = System.currentTimeMillis(),
                    )
                ) return@launch
                when (vodLookupResolution(match != null)) {
                    EpgInteractionAction.ShowVodDialog -> {
                        programActionVodMatch = match
                        programActionDialog = ProgramActionData(channel, program)
                    }
                    EpgInteractionAction.PlayLiveFullscreen -> playLiveFullscreen(channel)
                    else -> Unit
                }
            } finally {
                if (programActionLookupGuard.isCurrent(lookupGeneration)) {
                    programActionLookupInProgress = false
                    programActionLookupJob[0] = null
                }
            }
        }
    }

    var liveRetuneSignal by remember { mutableIntStateOf(0) }
    var liveRetuneOnSelect by remember { mutableStateOf(false) }

    fun selectChannel(channel: EnrichedChannel) {
        val sameChannel = isSamePlayingChannel(channel)
        // The dismissed Busy left this channel with nothing playing, so expanding it alone would stay blank.
        if (sameChannel && liveRetuneOnSelect) liveRetuneSignal++
        when (
            channelRowInteractionAction(
                isSamePlayingChannel = sameChannel,
            )
        ) {
            EpgInteractionAction.PlayLiveMini -> playProgramInMini(channel, null)
            EpgInteractionAction.PlayLiveFullscreen -> {
                // Expand the existing session, including a selected quality variant
                // or buffering stream, without another guide lookup or retune.
                invalidateProgramActionLookup()
                noteGuideUserNavigation()
                fullscreenGuideOpen = false
                isFullScreen = true
                hudPokeSignal++
            }
            else -> Unit
        }
    }

    fun selectEpgProgram(channel: EnrichedChannel, program: IptvProgram) {
        val temporalState = when {
            program.isLive(guideClockMillis) -> EpgTemporalState.Live
            program.endUtcMillis <= guideClockMillis -> EpgTemporalState.Past
            else -> EpgTemporalState.Future
        }
        val catchupSupported = IptvGuideHistory.canReplay(channel.source, program, guideClockMillis)
        when (
            epgProgramInteractionAction(
                temporalState = temporalState,
                isSamePlayingChannel = isSamePlayingChannel(channel),
                isCatchupSupported = catchupSupported,
                vodActionsEnabled = state.epgVodActionsEnabled,
            )
        ) {
            EpgInteractionAction.PlayLiveMini -> playProgramInMini(channel, null)
            EpgInteractionAction.PlayCatchup -> {
                playProgramInMini(channel, program)
                if (isTouchDevice) isFullScreen = true
            }
            EpgInteractionAction.ResolveVodOrPlayFullscreen -> resolveVodOrPlayFullscreen(channel, program)
            EpgInteractionAction.PlayLiveFullscreen -> playLiveFullscreen(channel)
            EpgInteractionAction.ShowProgrammeInfo -> programmeInfo = ProgramActionData(channel, program)
            EpgInteractionAction.NoOp,
            EpgInteractionAction.ShowVodDialog -> Unit
        }
    }

    /** OK in the TV guide: what is on air fills the screen at once, a later show sets a reminder. */
    fun selectInGuide(selection: GuideSelection) {
        val channel = selection.channel
        val program = selection.program
        when {
            selection.live && !isSamePlayingChannel(channel) -> playLiveFullscreen(channel)
            selection.live && program != null && state.epgVodActionsEnabled -> resolveVodOrPlayFullscreen(channel, program)
            selection.live -> selectChannel(channel)
            program == null -> Unit
            program.startUtcMillis <= guideClockMillis -> playProgramInMini(channel, program).also {
                if (playingCatchupProgram === program) isFullScreen = true
            }
            else -> {
                val id = programmeReminderId(channel.id, program)
                val on = sportsReminders.none { it.eventId == id && !it.dismissed }
                programmeReminder(listOf(channel.id), program)?.let { reminder ->
                    coroutineScope.launch { viewModel.sportsPreferences.updateReminders { it.withProgrammeReminder(reminder, on) } }
                    android.widget.Toast.makeText(
                        context,
                        if (on) context.getString(R.string.live_guide_reminder_set, formatClock(program.startUtcMillis))
                        else context.getString(R.string.live_guide_reminder_removed),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun playProgramInFullscreen(program: IptvProgram?, targetChannel: EnrichedChannel? = null) {
        if (program?.catchupAvailable == false) return
        val channel = targetChannel ?: playingChannel
        if (program != playingCatchupProgram) {
            catchupPlaybackOffsetMs = 0L
        }
        if (channel != null) {
            val playbackChannel = catchupPlaybackVariant(channel, visibleChannels)
            if (playbackChannel.id != playingChannelId) {
                System.err.println(
                    "[IPTV-Catchup] using fullscreen archive variant source=${channel.id} " +
                        "playback=${playbackChannel.id} quality=${playbackChannel.quality.label} " +
                        "days=${playbackChannel.catchupDays}"
                )
                playingChannelId = playbackChannel.id
                focusedChannelId = playbackChannel.id
                epgPrefetchAnchorId = playbackChannel.id
            }
        }
        playingCatchupProgram = program
        fullscreenGuideOpen = false
        isFullScreen = true
        hudPokeSignal++
    }

    // ExoPlayer lifecycle — mirrors the legacy screen's setup verbatim so live
    // IPTV behaviour (buffer, retries, chunkless HLS) stays identical.
    var channelNumberBuffer by remember { mutableStateOf("") }
    var lastChannelDigitAt by remember { mutableStateOf(0L) }

    fun tuneChannelNumber(channel: EnrichedChannel) {
        noteGuideUserNavigation()
        playingChannelId = channel.id
        focusedChannelId = channel.id
        epgPrefetchAnchorId = channel.id
        playingCatchupProgram = null
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
        rememberedChannelByCategory[categoryScope] = channel.id
        focusChannelList(channel.id)
        hudPokeSignal++
    }

    fun handleChannelNumberDigit(digit: Int): Boolean {
        val now = System.currentTimeMillis()
        val prefix = if (now - lastChannelDigitAt > 1_500L) "" else channelNumberBuffer
        channelNumberBuffer = (prefix + digit.toString()).takeLast(4)
        lastChannelDigitAt = now
        val matches = channelsForTypedNumber(channelNumberBuffer, selectedCategoryId, filteredChannels, visibleEnrichedState.value.all)
        channelForTypedNumber(channelNumberBuffer, matches, done = false)
            ?.let {
                tuneChannelNumber(it)
                channelNumberBuffer = ""
            }
        return true
    }

    LaunchedEffect(channelNumberBuffer, visibleEnrichedState.value.all) {
        val query = channelNumberBuffer
        if (query.isBlank()) return@LaunchedEffect
        delay(1_200L)
        if (channelNumberBuffer != query) return@LaunchedEffect
        val matches = channelsForTypedNumber(query, selectedCategoryId, filteredChannels, visibleEnrichedState.value.all)
        val target = channelForTypedNumber(query, matches, done = true)
        if (target != null) {
            tuneChannelNumber(target)
        }
        channelNumberBuffer = ""
    }

    val playbackConnections = remember { com.arflix.tv.network.IptvPlaybackConnections() }
    // Builders live outside this composable to keep LiveTvScreen() under the JVM 64 KB method limit.
    val iptvHttpClient = remember { buildLiveIptvHttpClient(playbackConnections) }
    val baseRequestHeaders = remember { liveBaseRequestHeaders() }
    val iptvDataSourceFactory = remember(iptvHttpClient, baseRequestHeaders) {
        buildLiveDataSourceFactory(iptvHttpClient, baseRequestHeaders)
    }
    val mediaSourceFactory = remember(iptvDataSourceFactory) { buildLiveMediaSourceFactory(context, iptvDataSourceFactory) }
    val livePlaybackBufferProfile = remember(context) { liveBufferProfileFor(context) }
    val liveDubbing = remember(livePlaybackBufferProfile) { LiveDubbing(context) }
    val liveLoadControl = remember(livePlaybackBufferProfile) { buildLiveLoadControl(livePlaybackBufferProfile, liveDubbing) }
    val exoPlayer = remember(liveLoadControl) { buildLiveExoPlayer(context, mediaSourceFactory, liveLoadControl, liveDubbing) }
    if (!isTouchDevice) LiveScreenRate(exoPlayer, isFullScreen)
    val livePlayerView = remember { LivePlayerViewHolder() }
    val liveTimeshift = remember(exoPlayer) { LiveTimeshift(context, exoPlayer) }

    val liveNetwork = rememberIptvNetworkWatch()
    val liveStreamGate = remember(exoPlayer) {
        LiveTvStreamGate(
            player = exoPlayer,
            sessions = com.arflix.tv.network.IptvPlaybackConnections.sessions,
            policyFor = viewModel.iptvRepository::streamPolicyFor,
            checkAccount = viewModel.iptvRepository::fetchAccountUsage,
            onAllowanceUnknown = { channel ->
                viewModel.iptvRepository.bootstrapAccountAllowance(
                    com.arflix.tv.data.repository.StalkerPortalSupport.playlistIdFromChannelId(channel.id)
                )
            },
            hasActiveNetwork = liveNetwork.hasActiveNetwork,
        )
    }
    DisposableEffect(exoPlayer, iptvHttpClient) {
        onDispose {
            liveTimeshift.release()
            exoPlayer.release()
            liveStreamGate.close()
            playbackConnections.cancelAllAsync(iptvHttpClient)
        }
    }

    var playbackQuality by remember(exoPlayer) { mutableStateOf<LivePlaybackQuality?>(null) }

    // Subtitles: start every channel on the profile's default subtitle language; a choice made in
    // the subtitle list overrides that for its channel. Without this the player only turned
    // subtitles on when the device's system captions matched, so they showed on some TVs only.
    var liveTracks by remember(exoPlayer) { mutableStateOf(exoPlayer.currentTracks) }
    var subtitleDefault by remember { mutableStateOf<LiveSubtitleDefault>(LiveSubtitleDefault.Off) }
    var preferredAudioLanguage by remember { mutableStateOf<String?>(null) }
    val latestPlayingChannelId by rememberUpdatedState(playingChannelId)
    LaunchedEffect(exoPlayer) {
        subtitleDefault = viewModel.liveSubtitleDefault()
        resetLiveSubtitleChoice(exoPlayer, subtitleDefault)
        preferredAudioLanguage = viewModel.preferredAudioLanguage()
        resetLiveAudioChoice(exoPlayer, preferredAudioLanguage)
    }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (latestPlayingChannelId?.let { liveSubtitleChoices[it] } == null) {
                    resetLiveSubtitleChoice(exoPlayer, subtitleDefault)
                }
                if (latestPlayingChannelId?.let { liveAudioChoices[it] } == null) {
                    resetLiveAudioChoice(exoPlayer, preferredAudioLanguage)
                }
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                liveTracks = tracks
                val channelId = latestPlayingChannelId ?: return
                liveAudioChoices[channelId]?.let { wanted ->
                    val current = liveAudioOptions(tracks).firstOrNull { it.selected }?.key
                    if (current != wanted) applyLiveAudioChoice(exoPlayer, wanted)
                }
                liveSubtitleChoices[channelId]?.let { wanted ->
                    val current = liveSubtitleOptions(tracks, "").firstOrNull { it.selected }?.key
                    if (current != wanted) applyLiveSubtitleChoice(exoPlayer, wanted)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    var streamStats by remember(exoPlayer) { mutableStateOf(LiveStreamTechInfo()) }
    DisposableEffect(exoPlayer) {
        val listener = LivePlaybackQualityListener(exoPlayer) { playbackQuality = it }
        val resetListener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                streamStats = LiveStreamTechInfo()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE) streamStats = LiveStreamTechInfo()
            }
        }
        exoPlayer.addListener(listener)
        exoPlayer.addListener(resetListener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.removeListener(resetListener)
        }
    }
    // Read current input formats on the player's application thread, including adaptive switches.
    LaunchedEffect(exoPlayer) {
        while (true) {
            streamStats = if (exoPlayer.playbackState == Player.STATE_READY) {
                liveStreamTechInfo(exoPlayer.videoFormat, exoPlayer.audioFormat)
            } else LiveStreamTechInfo()
            delay(1_000L)
        }
    }

    val playingDisplayChannel = remember(playingChannel, playbackQuality, selectedCategoryId, filteredChannels) {
        playingChannel?.let { it.copy(quality = it.displayQuality(playbackQuality)).numberedAsIn(selectedCategoryId, filteredChannels) }
    }

    var playerPositionMs by remember { mutableLongStateOf(0L) }
    var playerDurationMs by remember { mutableLongStateOf(0L) }
    var playerIsPlaying by remember { mutableStateOf(false) }
    var playerPlayWhenReady by remember { mutableStateOf(true) }
    var playerIsBuffering by remember { mutableStateOf(false) }
    val remoteBrowser = com.arflix.tv.remote.rememberRemote().remoteBrowser()
    com.arflix.tv.remote.RemotePlayerEffect(
        playback = {
            playingChannel?.let { channel ->
                com.arflix.tv.remote.RemotePlayback(
                    title = channel.name,
                    subtitle = (playingCatchupProgram ?: currentProgramForAction(channel))?.title.orEmpty(),
                    artwork = channel.logo,
                    isLive = true,
                    isPlaying = playerPlayWhenReady,
                    hasPrevious = previousChannelId != null,
                )
            }
        },
        onCommand = { command ->
            when (command) {
                is com.arflix.tv.remote.RemoteCommand.Channel ->
                    remoteBrowser.visibleChannel(command.id)?.let { tuneToDisplayChannel(visibleChannelsById[it.id] ?: it.enrichForFastStartup(1)) }
                is com.arflix.tv.remote.RemoteCommand.ChannelStep -> zap(command.by)
                com.arflix.tv.remote.RemoteCommand.LastChannel -> tunePreviousChannel()
                else -> Unit
            }
        },
    )

    // -- Live TV AI subtitles ------------------------------------------------------------------
    // The channel's audio is copied as it downloads, cut into speech segments and sent to Gemini;
    // playback is held back (liveLoadControl) so each line is ready before it is heard, and lines
    // are shown by the player's position, never by when the answer came.
    val liveAiSubsSettings by remember(context) { LiveAiSubsPrefs.flow(context.applicationContext) }
        .collectAsState(initial = LiveAiSubsSettings())
    val liveAiSettingsState = rememberUpdatedState(liveAiSubsSettings)
    val liveAiSession = remember(context) { createLiveSubtitleSession(context) { liveAiSettingsState.value } }
    DisposableEffect(liveAiSession) { onDispose { liveAiSession.release() } }
    // The profile's subtitle language: what AI subtitles translate into.
    var liveAiTargetCode by remember { mutableStateOf<String?>(null) }
    // A channel that already carries subtitles in that language needs no AI to start with.
    val liveChannelHasTargetSubs = liveAiTargetCode?.let { code ->
        liveSubtitleOptions(liveTracks, "").any { it.key == code }
    } == true
    // Per channel, like the audio choice: picked in the subtitle menu, or on by default when
    // "auto-translate when a channel starts" is set (unless the channel has the language already).
    val liveAiSubsChoices = remember { mutableStateMapOf<String, Boolean>() }
    val liveAiSubsOn = liveAiSubsSettings.enabled && playingChannelId != null &&
        (liveAiSubsChoices[playingChannelId] ?: (liveAiSubsSettings.autoStart && !liveChannelHasTargetSubs))
    val liveAiCue by liveAiSession.cue.collectAsState()
    val liveAiStatus by liveAiSession.status.collectAsState()
    // On, but unable to run on this channel (no usable key or Premium, audio that cannot be decoded):
    // no hold, and the channel's own subtitles show instead.
    val liveAiBlocked = !liveAiSubsSettings.hasKey || liveAiStatus.blocked
    val liveAiHolds = liveAiSubsOn && !liveAiBlocked
    // A quota or connection pause is temporary: the hold stays (so playback does not stall when
    // AI comes back), but the channel's own subtitles fill in meanwhile.
    val liveAiShowsNative = liveAiSubsOn && (liveAiBlocked ||
        liveAiStatus is LiveAiSubsStatus.QuotaPaused || liveAiStatus is LiveAiSubsStatus.Offline)
    val liveAiShows = liveAiSubsOn && !liveAiShowsNative
    var liveAiPreparingSeconds by remember { mutableStateOf<Int?>(null) }
    // Bumped to restart the stream so audio already buffered gets subtitled too.
    var liveAiRestartRequest by remember { mutableIntStateOf(0) }
    var liveSubtitleStyle by remember { mutableStateOf(LiveSubtitleStyle()) }
    LaunchedEffect(Unit) { liveSubtitleStyle = viewModel.liveSubtitleStyle() }
    // Always the profile's subtitle language.
    LaunchedEffect(Unit) {
        val code = viewModel.liveAiSubsDefaultLanguage()
        liveAiTargetCode = code
        val name = java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH)
            .ifBlank { "English" }
        liveAiSession.setTargetLanguage(name, name.lowercase(java.util.Locale.ROOT) in RTL_LANGUAGES)
    }
    LaunchedEffect(liveAiSubsSettings.apiKey, liveAiSubsSettings.premium) { liveAiSession.onKeyChanged() }
    // Capture whenever AI subtitles are on for the channel, the mini player included: the audio
    // buffered during the start-up hold is what the first lines are made from.
    val liveAiCapture = liveAiSubsOn && playerPlayWhenReady
    LaunchedEffect(liveAiSubsOn, liveAiSubsSettings.hasKey, liveAiCapture) {
        liveAiSession.update(enabled = liveAiSubsOn, hasKey = liveAiSubsSettings.hasKey, capture = liveAiCapture)
    }
    // While AI subtitles show, the stream's own text subtitles stay selected but hidden: they are
    // read ahead of playback and translated (a stream that is not selected is not even
    // downloaded). Without a text track, AI subtitles come from the audio. While AI cannot run,
    // the channel's own subtitles are selected and shown instead.
    LaunchedEffect(liveAiSubsOn, liveAiShowsNative, liveTracks, liveAiTargetCode) {
        if (!liveAiSubsOn) return@LaunchedEffect
        val source = if (liveAiShowsNative) liveAiFallbackSubtitleKey(liveTracks, liveAiTargetCode)
        else liveCaptionSourceKey(liveTracks, liveAiTargetCode)
        val selected = liveSelectedSubtitleKey(liveTracks)
        when {
            source != null && selected != source -> applyLiveSubtitleChoice(exoPlayer, source)
            source == null && selected != null -> applyLiveSubtitleChoice(exoPlayer, LIVE_SUBTITLES_OFF)
        }
    }
    // Turned on while the channel plays: the seconds already buffered were downloaded before
    // capture started, so they would play without subtitles. Restart the stream instead; the
    // start-up hold then shows "Preparing subtitles" and the first line is covered. Not when AI
    // cannot run (nothing to prepare), and not in catch-up: a recording has no hold and reads
    // far enough ahead on its own, and a restart would lose the position in it.
    LaunchedEffect(liveAiHolds) {
        if (liveAiHolds && playingCatchupProgram == null && exoPlayer.isPlaying &&
            exoPlayer.currentMediaItem?.mediaId == playingChannelId.orEmpty()
        ) {
            liveAiRestartRequest++
        }
    }
    val liveAiTick by rememberUpdatedState(liveAiHolds to (playingCatchupProgram == null))
    LaunchedEffect(exoPlayer, liveAiSession) {
        val window = androidx.media3.common.Timeline.Window()
        while (true) {
            val (on, isLive) = liveAiTick
            val requiredMs = if (on && isLive) autoLiveAiSubsDelayMs(liveAiSession.latencyP95Ms) else 0L
            liveLoadControl.requiredLookaheadUs = requiredMs * 1_000L
            if (on) {
                // currentPosition is relative to the live window; captured audio is timed on the
                // period, so the window offset into the period is added.
                val timeline = exoPlayer.currentTimeline
                val windowOffsetUs = if (timeline.isEmpty) 0L else
                    timeline.getWindow(exoPlayer.currentMediaItemIndex, window).positionInFirstPeriodUs
                val lookaheadMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
                liveAiSession.tick(exoPlayer.currentPosition * 1_000L + windowOffsetUs, exoPlayer.isPlaying)
                val held = liveLoadControl.holding && exoPlayer.playbackState == Player.STATE_BUFFERING
                liveAiPreparingSeconds = if (held && requiredMs > 0L) {
                    ((requiredMs - lookaheadMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
                } else {
                    null
                }
                if (liveLoadControl.cappedByMemory) {
                    liveLoadControl.cappedByMemory = false
                    android.widget.Toast.makeText(
                        context, context.getString(R.string.live_ai_subs_memory_capped), android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            } else {
                liveAiPreparingSeconds = null
            }
            delay(LIVE_AI_TICK_MS)
        }
    }
    LaunchedEffect(liveAiSession) {
        liveAiSession.status.collect { status ->
            status.messageRes?.let {
                android.widget.Toast.makeText(context, context.getString(it), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(exoPlayer, playingCatchupProgram, catchupUrlAnchorOffsetMs) {
        while (true) {
            val programDuration = playingCatchupProgram
                ?.let { (it.endUtcMillis - it.startUtcMillis).coerceAtLeast(0L) }
                ?: 0L
            val exoDuration = exoPlayer.duration
                .takeIf { it > 0L && it != C.TIME_UNSET }
                ?: 0L
            val duration = maxOf(programDuration, exoDuration)
            playerDurationMs = duration
            val streamOffset = if (playingCatchupProgram != null) catchupUrlAnchorOffsetMs else 0L
            playerPositionMs = (streamOffset + exoPlayer.currentPosition)
                .coerceAtLeast(0L)
                .let { position -> if (duration > 0L) position.coerceAtMost(duration) else position }
            playerIsPlaying = exoPlayer.isPlaying
            playerPlayWhenReady = exoPlayer.playWhenReady
            // An idle player may be waiting for its stream address or the next attempt; whoever
            // stopped it says whether that still counts as loading.
            if (exoPlayer.playbackState != Player.STATE_IDLE) playerIsBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING
            delay(if (playingCatchupProgram != null) 500L else 1_500L)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var playbackForeground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var pendingPlaybackRetry by remember { mutableStateOf<Job?>(null) }
    var liveAccountBusy by remember { mutableStateOf<LiveAccountBusy?>(null) }
    var liveReadySinceMs by remember { mutableStateOf<Long?>(null) }
    var liveEofRestarts by remember { mutableIntStateOf(0) }
    var liveRetunePausedFor by remember { mutableStateOf<String?>(null) }
    val playbackSession = remember(exoPlayer, iptvHttpClient) {
        LiveTvPlaybackSession(exoPlayer) {
            pendingPlaybackRetry?.cancel()
            pendingPlaybackRetry = null
            // A catch-up resume has to tune again, so it keeps its place before the source goes.
            // No item means a tune is under way, and its pending target is the position to keep.
            if (liveStreamGate.isLimited && playingCatchupProgram != null && exoPlayer.mediaItemCount > 0) {
                catchupPlaybackOffsetMs = catchupUrlAnchorOffsetMs + exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            liveStreamGate.close()
            playbackConnections.cancelAllAsync(iptvHttpClient)
        }
    }
    // Sports and multiview both take the screen, and multiview also takes the connections.
    val sportsHiddenPlayback by rememberUpdatedState((sportsSelected || multiviewOpen) && !isFullScreen)
    var resumeAfterSports by remember(exoPlayer) { mutableStateOf(false) }
    LaunchedEffect(sportsSelected, multiviewOpen, isFullScreen, exoPlayer, playbackForeground) {
        if (!playbackForeground) return@LaunchedEffect
        if (playbackSession.resume(isLive = playingCatchupProgram == null, allowed = !sportsHiddenPlayback, retainedSourceUsable = liveStreamGate.retainedSourceUsable)) {
            if (!playbackSession.resumesPlaying) liveRetunePausedFor = playingChannelId
            liveRetuneSignal++
        }
        if ((sportsSelected || multiviewOpen) && !isFullScreen) {
            resumeAfterSports = resumeAfterSports || exoPlayer.playWhenReady
            playbackSession.suspend()
        } else if (resumeAfterSports) {
            resumeAfterSports = false
            exoPlayer.play()
        }
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            when (ev) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    playbackForeground = false
                    playbackSession.suspend()
                }
                Lifecycle.Event.ON_RESUME -> {
                    playbackForeground = true
                    if (playbackSession.resume(isLive = playingCatchupProgram == null, allowed = !sportsHiddenPlayback, retainedSourceUsable = liveStreamGate.retainedSourceUsable)) {
                        if (!playbackSession.resumesPlaying) liveRetunePausedFor = playingChannelId
                        liveRetuneSignal++
                    }
                    if (currentUiState.isConfigured &&
                        currentUiState.snapshot.channels.isNotEmpty() &&
                        viewModel.iptvRepository.cachedEpgAgeMs() > 6 * 60 * 60_000L
                    ) {
                        viewModel.refresh(force = false, showLoading = false, forceEpg = false)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var lastPreparedStreamUrl by remember { mutableStateOf<String?>(null) }
    var lastRequestedStreamUrl by remember { mutableStateOf<String?>(null) }
    var lastPreparedIsHls by remember { mutableStateOf(false) }
    var lastPreparedMimeType by remember { mutableStateOf<String?>(null) }
    var lastPreparedHeaders by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lastPreparedCatchupOffsetMs by remember { mutableLongStateOf(-1L) }
    var playerRetryCount by remember { mutableIntStateOf(0) }
    var playbackDiagnostic by remember { mutableStateOf<PlaybackDiagnostic?>(null) }
    LaunchedEffect(liveSleepAtMs) {
        val at = liveSleepAtMs ?: return@LaunchedEffect
        delay((at - System.currentTimeMillis()).coerceAtLeast(0L))
        liveSleepAtMs = null
        liveSleepMinutes = 0
        exoPlayer.pause()
        if (isFullScreen) exitFullScreenPlayback()
    }
    LaunchedEffect(playbackDiagnostic) {
        val failed = playbackDiagnostic?.takeIf { it.severity == PlaybackDiagnosticSeverity.Error } ?: return@LaunchedEffect
        val failedId = playingChannelId
        if (playingCatchupProgram != null || failedId == null) return@LaunchedEffect
        // Any channel, not only a game: when it fails for good, move on to another
        // copy of it (HD/FHD/SD or another playlist), each tried once.
        val failover = sportsFailover?.takeIf { it.covers(failedId) }
            ?: run {
                val channel = playingChannel?.takeIf { it.id == failedId } ?: return@LaunchedEffect
                val copies = withContext(Dispatchers.IO) {
                    runCatching {
                        val key = com.arflix.tv.data.repository.IptvChannelMerge.key(channel.source.epgId, channel.source.tvgName)
                        viewModel.iptvRepository.pagedChannelVariants(key)
                            .filterNot { isRestrictedPlaylistGroup(it, hiddenGroupSet + restrictedGroupSet) }
                    }.getOrDefault(emptyList())
                }
                channelCopyFailover(channel.source, copies)
            }
            ?: return@LaunchedEffect
        if (playingChannelId != failedId) return@LaunchedEffect
        val (next, updated) = failover.next(failedId) ?: return@LaunchedEffect
        System.err.println("[Sports] Channel failed (${failed.detail}); trying the next channel for ${failover.title}")
        playbackDiagnostic = PlaybackDiagnostic(
            title = context.getString(R.string.sports_failover_switching, next.name),
            detail = failover.title,
            severity = PlaybackDiagnosticSeverity.Warning,
        )
        sportsFailover = updated
        // Not in this effect: the notice above restarts it.
        coroutineScope.launch {
            delay(1_500)
            if (sportsFailover === updated && playingChannelId == failedId) {
                if (isFullScreen) playLiveFullscreen(next.enrich(0)) else playVariant(next.enrich(0))
            }
        }
    }

    fun prepareStream(
        stream: String,
        isHls: Boolean,
        headers: Map<String, String>,
        resetRetry: Boolean,
        initialPositionMs: Long = 0L,
        drmInfo: com.arflix.tv.data.model.DrmInfo? = null,
        forcePrepare: Boolean = false,
        resolvedMimeType: String? = null,
    ) {
        if (!playbackForeground || sportsHiddenPlayback) return
        val mergedHeaders = (baseRequestHeaders + headers).safePlaybackHeaders()

        if (!forcePrepare &&
            stream == lastPreparedStreamUrl &&
            exoPlayer.currentMediaItem?.mediaId == playingChannelId.orEmpty() &&
            isHls == lastPreparedIsHls &&
            headers == lastPreparedHeaders &&
            (playingCatchupProgram == null || catchupUrlAnchorOffsetMs == lastPreparedCatchupOffsetMs)
        ) {
            return
        }

        playerIsBuffering = true
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        liveTimeshift.close()
        liveAccountBusy = null
        liveReadySinceMs = null
        val streamSession = liveStreamGate.openSession()
        val mediaItem = MediaItem.Builder()
            .setUri(stream)
            .setMediaId(playingChannelId.orEmpty())
            .apply {
                if (isHls) {
                    setMimeType(MimeTypes.APPLICATION_M3U8)
                } else if (resolvedMimeType != null) {
                    // What the server actually answered beats anything read off the URL.
                    setMimeType(resolvedMimeType)
                } else if (looksLikeMpegTsUrl(stream)) {
                    setMimeType(MimeTypes.VIDEO_MP2T)
                }
                if (playingCatchupProgram == null) {
                    setLiveConfiguration(buildLiveTvConfiguration())
                }
                // DRM configuration from #KODIPROP directives
                drmInfo?.let { drm ->
                    val schemeUuid = com.arflix.tv.util.ClearKeyUtil.drmSchemeToUuid(drm.scheme)
                    val drmBuilder = MediaItem.DrmConfiguration.Builder(schemeUuid)
                    if (drm.scheme == "clearkey" && !drm.licenseUrl.isNullOrBlank()) {
                        // ClearKey: build inline JWKS data URI from kid:key hex pair
                        com.arflix.tv.util.ClearKeyUtil.buildClearKeyLicenseUri(drm.licenseUrl)
                            ?.let { dataUri -> drmBuilder.setLicenseUri(dataUri) }
                    } else if (!drm.licenseUrl.isNullOrBlank()) {
                        // Widevine / PlayReady: strip Kodi pipe syntax, use clean URL
                        drmBuilder.setLicenseUri(drm.licenseUrl.substringBefore("|"))
                    }
                    setDrmConfiguration(drmBuilder.build())
                }
            }
            .build()
        // Per-source factories keep an old load from inheriting the next channel's headers.
        val sourceHttpFactory = OkHttpDataSource.Factory(streamSession?.callFactory(iptvHttpClient) ?: iptvHttpClient)
            .setDefaultRequestProperties(mergedHeaders)
        val sourceDataFactory = androidx.media3.datasource.DataSource.Factory {
            val upstream = sourceHttpFactory.createDataSource()
            if (isHls) upstream else IptvHlsDetectingDataSource(upstream, stream)
        }
        // HLS gets its own factory: DefaultMediaSourceFactory cannot set the HLS extractors,
        // and channels without IDR frames need iptvHlsExtractorFactory() to show video.
        // Live TV AI subtitles: every channel source gets a fresh audio tap, so a load still
        // running for the previous channel can never feed this one.
        liveAiSession.onNewSource()
        val liveTapSinks = liveAiSession.pipeline.newSinks()
        liveDubbing.onSource(LiveDubTarget(playingChannelId, playingCatchupProgram?.startUtcMillis), isHls)
        val source = if (isHls) {
            HlsMediaSource.Factory(sourceDataFactory)
                .setAllowChunklessPreparation(IPTV_HLS_CHUNKLESS_PREPARATION)
                .setExtractorFactory(liveDubbing.listen(AudioTapHlsExtractorFactory(iptvHlsExtractorFactory()) { liveTapSinks }))
                .setLoadErrorHandlingPolicy(IptvLoadErrorHandlingPolicy())
                .createMediaSource(mediaItem)
        } else {
            val midStreamDrop = liveMidStreamDrop(
                mediaItem, streamSession != null, liveStreamGate.panelCheckAllowed, isCatchup = playingCatchupProgram != null,
                isStalker = playingChannel?.source?.id?.startsWith("stalker:") == true,
            )
            val buildProgressive = { dataFactory: androidx.media3.datasource.DataSource.Factory, sinks: LiveTapSinks ->
                DefaultMediaSourceFactory(context, liveDubbing.listen(LiveTapExtractorsFactory(iptvExtractorsFactory(), sinks)))
                    .setDataSourceFactory(dataFactory)
                    .setLoadErrorHandlingPolicy(IptvLoadErrorHandlingPolicy(midStreamDrop))
                    .createMediaSource(mediaItem)
            }
            // Timeshift (issue #1010): plain live channels play through a disk buffer that keeps recording while paused.
            val timeshiftSource = if (playingCatchupProgram == null && drmInfo == null) {
                var firstSinks: LiveTapSinks? = liveTapSinks
                liveTimeshift.begin(sourceDataFactory, stream, reconnect = streamSession == null) { dataFactory ->
                    val sinks = firstSinks ?: run {
                        liveAiSession.onNewSource()
                        liveDubbing.onRestart()
                        liveAiSession.pipeline.newSinks()
                    }
                    firstSinks = null
                    buildProgressive(dataFactory, sinks)
                }
            } else {
                liveTimeshift.close()
                null
            }
            timeshiftSource ?: buildProgressive(sourceDataFactory, liveTapSinks)
        }
        if (initialPositionMs > 0L) exoPlayer.setMediaSource(source, initialPositionMs)
        else exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
        LiveTvPerf.prepared()
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        lastPreparedStreamUrl = stream
        lastPreparedIsHls = isHls
        lastPreparedMimeType = resolvedMimeType
        lastPreparedHeaders = headers
        lastPreparedCatchupOffsetMs = if (playingCatchupProgram != null) catchupUrlAnchorOffsetMs else -1L
        if (resetRetry) {
            playerRetryCount = 0
            liveEofRestarts = 0
        }
        if (resetRetry) {
            playbackDiagnostic = PlaybackDiagnostic(
                title = if (playingCatchupProgram != null && initialPositionMs > 0L) context.getString(R.string.live_diag_seeking_catchup) else context.getString(R.string.live_diag_starting_stream),
                detail = playingChannel?.name ?: context.getString(R.string.live_diag_preparing_source),
                severity = PlaybackDiagnosticSeverity.Info,
            )
        }
        System.err.println(
            "[IPTV-Catchup] prepare catchup=${playingCatchupProgram != null} " +
                "anchor=$catchupUrlAnchorOffsetMs inSegment=$initialPositionMs " +
                "target=$catchupPlaybackOffsetMs url=${redactPlaybackUrl(stream)}"
        )
    }

    // AI subtitles or a dub switched on mid-channel: restart the stream (see liveAiRestartRequest),
    // a recording from where it is.
    LaunchedEffect(liveAiRestartRequest) {
        if (liveAiRestartRequest == 0) return@LaunchedEffect
        val prepared = lastPreparedStreamUrl ?: return@LaunchedEffect
        val restartAtMs = if (playingCatchupProgram != null) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L
        val restart = {
            prepareStream(prepared, isHls = lastPreparedIsHls, headers = lastPreparedHeaders, resetRetry = false,
                initialPositionMs = restartAtMs,
                drmInfo = playingChannel?.source?.drmInfo, forcePrepare = true,
                resolvedMimeType = lastPreparedMimeType)
        }
        val restartChannelId = playingChannelId
        liveStreamGate.reopen(coroutineScope, { playingChannelId == restartChannelId }, { restart() }, restart)
    }

    fun toggleCatchupPlayback() {
        if (playingCatchupProgram == null) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            playerPlayWhenReady = false
            System.err.println("[IPTV-Catchup] pause position=${exoPlayer.currentPosition}")
        } else {
            exoPlayer.playWhenReady = true
            exoPlayer.play()
            playerPlayWhenReady = true
            System.err.println("[IPTV-Catchup] play position=${exoPlayer.currentPosition}")
        }
        hudPokeSignal++
    }

    fun seekCatchupBy(deltaMs: Long) {
        val program = playingCatchupProgram ?: return
        val duration = catchupAvailableDuration(program, System.currentTimeMillis())
        val wasPlayRequested = exoPlayer.playWhenReady
        val maxPosition = if (duration > 1_000L) duration - 1_000L else duration
        val current = (catchupUrlAnchorOffsetMs + exoPlayer.currentPosition.coerceAtLeast(0L))
            .let { if (maxPosition > 0L) it.coerceAtMost(maxPosition) else it }
        val source = playingChannel?.source
        val seekable = exoPlayer.isCurrentMediaItemSeekable
        val granularity = if (source?.catchupUrlAnchorOffset(59_000L) == 0L) {
            CatchupUrlAnchorGranularityMs
        } else 1_000L
        val target = catchupSeekTarget(current, deltaMs, duration, seekable, granularity)
        if (target == current) {
            hudPokeSignal++
            return
        }
        val targetAnchor = source?.catchupUrlAnchorOffset(target) ?: 0L
        val targetInSegment = source?.catchupInSegmentSeekOffset(target) ?: target
        val seekInStream = canSeekWithinCatchupStream(seekable, target, catchupUrlAnchorOffsetMs)
        playerPositionMs = target
        exoPlayer.playWhenReady = true
        if (seekInStream) {
            pendingCatchupSeekReopenMs = target.takeIf { targetAnchor != catchupUrlAnchorOffsetMs }
            exoPlayer.seekTo(target - catchupUrlAnchorOffsetMs)
        } else {
            pendingCatchupSeekReopenMs = null
            catchupPlaybackOffsetMs = target
            lastPreparedStreamUrl = null
            catchupReloadSignal++
        }
        exoPlayer.play()
        playerPlayWhenReady = true
        System.err.println(
            "[IPTV-Catchup] seek delta=$deltaMs current=$current target=$target duration=$duration " +
                "wasPlayRequested=$wasPlayRequested state=${exoPlayer.playbackState} " +
                "anchor=$catchupUrlAnchorOffsetMs targetAnchor=$targetAnchor " +
                "inSegment=$targetInSegment seekInStream=$seekInStream exo=${exoPlayer.currentPosition}"
        )
        hudPokeSignal++
    }

    fun reopenCatchupAtPendingSeek(reason: String): Boolean {
        val target = pendingCatchupSeekReopenMs ?: return false
        pendingCatchupSeekReopenMs = null
        if (playingCatchupProgram == null) return false
        System.err.println("[IPTV-Catchup] in-stream seek failed ($reason); reopening at target=$target")
        catchupPlaybackOffsetMs = target
        playerPositionMs = target
        lastPreparedStreamUrl = null
        playerIsBuffering = true
        catchupReloadSignal++
        return true
    }

    // An in-stream seek that is still loading after a few seconds is treated like a failed one.
    LaunchedEffect(pendingCatchupSeekReopenMs) {
        if (pendingCatchupSeekReopenMs == null) return@LaunchedEffect
        delay(CatchupSeekReopenAfterMs)
        if (exoPlayer.playbackState != Player.STATE_READY) reopenCatchupAtPendingSeek("stalled")
    }

    fun seekToPosition(targetMs: Long) {
        if (playingCatchupProgram != null) {
            val delta = targetMs - (catchupUrlAnchorOffsetMs + exoPlayer.currentPosition.coerceAtLeast(0L))
            seekCatchupBy(delta)
        } else {
            val currentNow = currentNowNext?.now
            val ch = playingChannel
            val currentElapsed = if (currentNow != null && currentNow.startUtcMillis > 0L) {
                (System.currentTimeMillis() - currentNow.startUtcMillis).coerceAtLeast(0L)
            } else {
                playerPositionMs
            }
            val boundedTarget = targetMs.coerceIn(0L, currentElapsed)
            // Inside the timeshift buffer the bar moves around the recording on disk.
            val timeshiftStart = liveTimeshift.startTimeMs().takeIf { liveTimeshift.isActive }
            if (timeshiftStart != null && currentNow != null && currentNow.startUtcMillis > 0L &&
                currentNow.startUtcMillis + boundedTarget >= timeshiftStart) {
                liveTimeshift.seekToWallTime(currentNow.startUtcMillis + boundedTarget)
                hudPokeSignal++
                return
            }
            if (boundedTarget >= currentElapsed) {
                hudPokeSignal++
                return
            }
            if (ch != null && currentNow != null && IptvGuideHistory.canReplay(ch.source, currentNow, System.currentTimeMillis())) {
                System.err.println("[IPTV-Catchup] auto-switch catchup program=${currentNow.title} targetMs=$boundedTarget")
                playingCatchupProgram = currentNow
                catchupPlaybackOffsetMs = boundedTarget
                playerPositionMs = boundedTarget
                lastPreparedStreamUrl = null
                playerIsBuffering = true
                hudPokeSignal++
            } else {
                val currentExo = exoPlayer.currentPosition
                val maxExo = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 60_000L
                val delta = boundedTarget - currentElapsed
                val newExo = (currentExo + delta).coerceIn(0L, maxExo)
                exoPlayer.seekTo(newExo)
                hudPokeSignal++
            }
        }
    }

    // Catch-up seeking from the remote previews the position and opens the stream there once.
    val catchupScrubber = rememberCatchupScrubber(playingCatchupProgram) { target ->
        if (playingCatchupProgram != null) seekToPosition(target)
    }

    fun returnCatchupToLive() {
        if (playingCatchupProgram == null) return
        System.err.println("[IPTV-Catchup] return-live channel=${playingChannelId.orEmpty()}")
        playingCatchupProgram = null
        catchupPlaybackOffsetMs = 0L
        fullscreenGuideOpen = false
        lastPreparedStreamUrl = null
        playerIsBuffering = true
        exoPlayer.play()
        hudPokeSignal++
    }

    // When the selected channel changes, swap media item.
    val currentStreamUrl = remember(playingChannel, playingCatchupProgram, catchupUrlAnchorOffsetMs) {
        val ch = playingChannel ?: return@remember initialStreamUrl
        val pr = playingCatchupProgram
        if (pr != null) {
            viewModel.iptvRepository.getCatchupUrl(ch.source, pr.shiftedForCatchup(catchupUrlAnchorOffsetMs))
        } else {
            ch.streamUrl
        }
    }
    val openFullScreenPlayer = remember(playingChannelId, currentStreamUrl) {
        {
            if (playingChannelId != null || currentStreamUrl != null) {
                isFullScreen = true
                hudPokeSignal++
            }
        }
    }
    LaunchedEffect(currentStreamUrl, playingCatchupProgram, catchupUrlAnchorOffsetMs, catchupReloadSignal, playingChannel?.id, playbackForeground, sportsHiddenPlayback, liveRetuneSignal) {
        if (!playbackForeground || sportsHiddenPlayback) {
            // The Retry would have nothing to play; coming back runs the tune and so its check again.
            liveAccountBusy = null
            return@LaunchedEffect
        }
        val rawStream = currentStreamUrl ?: return@LaunchedEffect
        // A foreground resume re-prepares the retained source; do not probe/open it twice.
        if (rawStream == lastRequestedStreamUrl && lastPreparedStreamUrl != null && exoPlayer.currentMediaItem?.mediaId == playingChannelId.orEmpty() &&
            lastPreparedCatchupOffsetMs == (if (playingCatchupProgram != null) catchupUrlAnchorOffsetMs else -1L) &&
            exoPlayer.playbackState != Player.STATE_IDLE) return@LaunchedEffect
        // Probing a replacement stream must not run alongside the old stream on
        // subscriptions that allow only one video connection.
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        lastPreparedStreamUrl = null
        playerIsBuffering = true
        liveAccountBusy = null
        if (liveRetuneOnSelect || playbackDiagnostic?.severity == PlaybackDiagnosticSeverity.Error) playbackDiagnostic = null
        liveRetuneOnSelect = false
        val sourceChannel = playingChannel?.source
        val admission = liveStreamGate.tune(sourceChannel)
        if (admission is LiveTvGateResult.Busy) {
            playerIsBuffering = false
            liveAccountBusy = LiveAccountBusy(admission.active, admission.max)
            System.err.println("[IPTV] Account full at tune active=${admission.active} max=${admission.max}")
            return@LaunchedEffect
        }
        val streamProgram = playingCatchupProgram?.shiftedForCatchup(catchupUrlAnchorOffsetMs)
        val target = runCatching {
            if (sourceChannel != null) {
                viewModel.resolvePlayableStreamUrl(sourceChannel, streamProgram, catchupAttempt = 0)
            } else {
                IptvPlaybackTarget(rawStream)
            }
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            playerIsBuffering = false
            playbackDiagnostic = PlaybackDiagnostic(
                title = if (playingCatchupProgram != null) context.getString(R.string.live_diag_catchup_unavailable) else context.getString(R.string.live_diag_playback_failed),
                detail = error.message ?: context.getString(R.string.live_diag_no_playable_stream),
                severity = PlaybackDiagnosticSeverity.Error,
            )
            System.err.println(
                "[IPTV] Failed to resolve playable stream catchup=${playingCatchupProgram != null} " +
                    "channel=${sourceChannel?.id.orEmpty()} reason=${error.message}"
            )
            // A replay the provider cannot serve falls back to live with the notice up,
            // instead of leaving the last frame frozen on screen.
            if (playingCatchupProgram != null) {
                playingCatchupProgram = null
                catchupPlaybackOffsetMs = 0L
                hudPokeSignal++
            }
            return@LaunchedEffect
        }
        val headers = sourceChannel?.requestHeaders.orEmpty()
        val initialSeekMs = if (playingCatchupProgram != null) catchupInSegmentSeekMs else 0L

        lastRequestedStreamUrl = rawStream
        prepareStream(
            stream = target.url,
            isHls = target.isHls,
            headers = headers,
            resetRetry = true,
            initialPositionMs = initialSeekMs,
            drmInfo = playingChannel?.source?.drmInfo,
            resolvedMimeType = target.mimeType,
        )
        if (liveRetunePausedFor != null && liveRetunePausedFor == playingChannelId) exoPlayer.playWhenReady = false
        liveRetunePausedFor = null
        // Persist "recent" as soon as playback starts.
        playingChannelId?.takeUnless { it.startsWith("sports-addon:") }?.let { id ->
            val set = LinkedHashSet(recents.value)
            set.remove(id); set.add(id)
            while (set.size > 40) set.remove(set.first())
            recents.value = set
            viewModel.rememberTvSession(
                lastChannelId = id,
                lastGroupName = selectedCategoryId,
                lastFocusedZone = "GUIDE",
                markOpened = true,
            )
        }
    }

    val sourceFailover = remember { LiveSourceFailover() }
    DisposableEffect(
        exoPlayer,
        lastPreparedStreamUrl,
        lastPreparedIsHls,
        lastPreparedHeaders,
        playingChannel?.id,
        playingCatchupProgram,
        catchupPlaybackOffsetMs,
        playbackForeground
    ) {
        var retryJob: Job? = null
        val liveWindowRecovery = LiveWindowRecovery(android.os.SystemClock::elapsedRealtime)
        val stallRecovery = LiveWindowRecovery(android.os.SystemClock::elapsedRealtime)
        val usageListener = com.arflix.tv.util.UsageAnalytics.playbackListener(live = true)
        exoPlayer.addListener(usageListener)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                // The idle state follows the error: a pending retry keeps the loading sign up.
                playerIsBuffering = playbackState == Player.STATE_BUFFERING || retryJob?.isActive == true
                if (playbackState == Player.STATE_READY) {
                    LiveTvPerf.ready()
                    playbackDiagnostic = null
                    playerIsBuffering = false
                    pendingCatchupSeekReopenMs = null
                    sourceFailover.onPlaying()
                    if (liveReadySinceMs == null) liveReadySinceMs = android.os.SystemClock.elapsedRealtime()
                }
                if (isLiveDropEnd(playbackState, exoPlayer.duration, playingCatchupProgram != null, liveStreamGate.isLimited,
                        isLiveItem = exoPlayer.isCurrentMediaItemLive)) {
                    onPlayerError(
                        PlaybackException(
                            "Live stream ended",
                            LiveCleanEofException(),
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                        )
                    )
                }
            }

            override fun onRenderedFirstFrame() {
                LiveTvPerf.firstFrame()
            }

            override fun onIsLoadingChanged(isLoading: Boolean) {
                if (exoPlayer.playbackState == Player.STATE_BUFFERING || (isLoading && !exoPlayer.isPlaying)) {
                    playerIsBuffering = true
                } else if (exoPlayer.playbackState == Player.STATE_READY) {
                    playerIsBuffering = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playerIsBuffering = false
                // This device closed that session on purpose, so it says nothing about the source.
                if (com.arflix.tv.network.isIptvStreamSessionClosed(error)) return
                if (!playbackForeground || sportsHiddenPlayback) return
                if (reopenCatchupAtPendingSeek("error=${error.errorCodeName}")) return
                val prepared = lastPreparedStreamUrl ?: return
                val detectedHls = error.iptvHlsFormatDetected()
                if (detectedHls?.sourceUrl == prepared && !lastPreparedIsHls &&
                    exoPlayer.currentMediaItem?.mediaId == playingChannelId.orEmpty()) {
                    retryJob?.cancel()
                    viewModel.rememberPlaybackHls(currentStreamUrl ?: prepared, lastPreparedHeaders, prepared)
                    val redetectAt = if (playingCatchupProgram != null) (playerPositionMs - catchupUrlAnchorOffsetMs).coerceAtLeast(0L) else 0L
                    val redetect = {
                        prepareStream(prepared, isHls = true, headers = lastPreparedHeaders, resetRetry = false,
                            initialPositionMs = redetectAt,
                            drmInfo = playingChannel?.source?.drmInfo, forcePrepare = true)
                    }
                    val redetectChannelId = playingChannelId
                    liveStreamGate.reopen(coroutineScope, { playingChannelId == redetectChannelId }, { redetect() }, redetect)
                    return
                }
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
                    liveWindowRecovery.claim(isCatchup = playingCatchupProgram != null)
                ) {
                    retryJob?.cancel()
                    playbackDiagnostic = null
                    playerIsBuffering = true
                    // Re-resolving the same URL at position zero leaves us behind
                    // the HLS live window. Reuse the player and jump to its live edge.
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                    System.err.println("[IPTV] Recovered expired live window at default live position")
                    return
                }
                if (error.isStuckBuffering() && stallRecovery.claim(isCatchup = playingCatchupProgram != null)) {
                    // A stalled live stream (buffer full, playback never resuming) gets a fresh
                    // start at the live edge, at most once a minute and outside the retry budget,
                    // so a long session can recover from more than three stalls.
                    retryJob?.cancel()
                    System.err.println("[IPTV] Live playback stalled; restarting the stream")
                    val restart = {
                        prepareStream(prepared, isHls = lastPreparedIsHls, headers = lastPreparedHeaders, resetRetry = false,
                            drmInfo = playingChannel?.source?.drmInfo, forcePrepare = true,
                            resolvedMimeType = lastPreparedMimeType)
                    }
                    val stalledChannelId = playingChannelId
                    liveStreamGate.reopen(coroutineScope, { playingChannelId == stalledChannelId }, { restart() }, restart)
                    return
                }
                val preparedIsHls = lastPreparedIsHls
                val unsupportedContainer = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                val limitedStream = liveStreamGate.isLimited
                val cleanEof = limitedStream && error.cause is LiveCleanEofException
                val errorAtMs = android.os.SystemClock.elapsedRealtime()
                val nextAttempt = if (limitedStream) {
                    liveDropAttempt(playerRetryCount, liveReadySinceMs, errorAtMs, cleanEof)
                } else {
                    playerRetryCount + 1
                }
                playerRetryCount = nextAttempt
                val liveDrop = if (limitedStream) liveNetwork.classifyDrop(error, errorAtMs) else null
                val retryChannel = playingChannel?.source
                val retryProgram = playingCatchupProgram
                val retryStreamProgram = retryProgram?.shiftedForCatchup(catchupUrlAnchorOffsetMs)
                val catchupCandidateCount = if (retryChannel != null && retryProgram != null) {
                    viewModel.iptvRepository.getCatchupUrlCandidates(
                        retryChannel,
                        retryStreamProgram ?: retryProgram
                    ).size
                } else {
                    0
                }
                val maxRetryCount = if (retryProgram != null) {
                    (catchupCandidateCount - 1).coerceAtLeast(0).coerceAtMost(2)
                } else if (unsupportedContainer) {
                    // One bounded content-type recovery, not repeated identical prepares.
                    1
                } else {
                    3
                }
                val httpCode = httpResponseCode(error)
                if (!shouldRetryLiveTvPlayback(httpCode, nextAttempt, maxRetryCount, retryProgram != null) ||
                    isIptvProviderRequestPaused(error) ||
                    iptvProviderCooldownMs(httpCode ?: 0, null, 0L) > 0L ||
                    (cleanEof && !liveEofRestartAllowed(liveEofRestarts))) {
                    val showFailure = {
                        playerIsBuffering = false
                        // Selecting the channel again (or OK in fullscreen) tunes it again.
                        liveRetuneOnSelect = true
                        playbackDiagnostic = PlaybackDiagnostic(
                            title = context.getString(R.string.live_diag_playback_failed),
                            detail = "${error.errorCodeName}: ${classifyPlaybackError(error)}",
                            severity = PlaybackDiagnosticSeverity.Error,
                        )
                        System.err.println(
                            "[IPTV] Live playback failed after retries code=${error.errorCode} " +
                                "name=${error.errorCodeName} status=${httpResponseCode(error) ?: "-"} " +
                                "attempts=$maxRetryCount candidates=$catchupCandidateCount " +
                                "url=${redactPlaybackUrl(prepared)}"
                        )
                    }
                    if (retryChannel == null) {
                        showFailure()
                        return
                    }
                    // Every retry on this server failed: move the source to its next backup URL.
                    retryJob?.cancel()
                    retryJob = coroutineScope.launch {
                        val failedChannelId = playingChannelId
                        if (!sourceFailover.switchAfterFailure(viewModel.iptvRepository, retryChannel)) {
                            showFailure()
                            return@launch
                        }
                        if (!playbackForeground || sportsHiddenPlayback || playingChannelId != failedChannelId) return@launch
                        val backupTarget = runCatching {
                            viewModel.resolvePlayableStreamUrl(
                                channel = retryChannel,
                                program = retryStreamProgram ?: retryProgram,
                                forceRefresh = true,
                            )
                        }.getOrElse { resolveError ->
                            if (resolveError is kotlinx.coroutines.CancellationException) throw resolveError
                            showFailure()
                            return@launch
                        }
                        System.err.println("[IPTV] Switching to backup server url=${redactPlaybackUrl(backupTarget.url)}")
                        playbackDiagnostic = PlaybackDiagnostic(
                            title = context.getString(R.string.live_diag_switching_server),
                            detail = classifyPlaybackError(error),
                            severity = PlaybackDiagnosticSeverity.Warning,
                        )
                        prepareStream(
                            stream = backupTarget.url,
                            isHls = backupTarget.isHls,
                            headers = retryChannel.requestHeaders,
                            resetRetry = true,
                            initialPositionMs = if (retryProgram != null) (playerPositionMs - catchupUrlAnchorOffsetMs).coerceAtLeast(0L) else 0L,
                            drmInfo = retryChannel.drmInfo,
                            forcePrepare = true,
                            resolvedMimeType = backupTarget.mimeType,
                        )
                    }.also { liveStreamGate.track(it) }
                    return
                }
                val retryHeaders = retryChannel?.requestHeaders ?: lastPreparedHeaders
                if (cleanEof) liveEofRestarts++
                retryJob?.cancel()
                // Still trying: keep the loading sign up during the pause before the next attempt.
                playerIsBuffering = true
                retryJob = coroutineScope.launch {
                    delay(1_000L * nextAttempt)
                    if (!playbackForeground || sportsHiddenPlayback) return@launch
                    if (liveDrop != null) {
                        val admission = liveStreamGate.reconnect(liveDrop)
                        if (admission is LiveTvGateResult.Busy) {
                            playerIsBuffering = false
                            liveAccountBusy = LiveAccountBusy(admission.active, admission.max)
                            System.err.println("[IPTV] Account full at reconnect active=${admission.active} max=${admission.max}")
                            return@launch
                        }
                        if (!playbackForeground || sportsHiddenPlayback) return@launch
                    }
                    val retryTarget = runCatching {
                        if (shouldReusePreparedLiveHls(
                                preparedIsHls, retryProgram != null, unsupportedContainer, httpCode,
                                isStalker = limitedStream && retryChannel?.id?.startsWith("stalker:") == true,
                            )
                        ) {
                            // A playlist reset must not discard the HLS type we
                            // already detected from an extensionless or .ts URL.
                            IptvPlaybackTarget(prepared, isHls = true)
                        } else if (retryChannel != null) {
                            viewModel.resolvePlayableStreamUrl(
                                channel = retryChannel,
                                program = retryStreamProgram ?: retryProgram,
                                forceRefresh = true,
                                catchupAttempt = if (retryProgram != null) nextAttempt else 0,
                                probeKnownUrl = unsupportedContainer || isMissingPlaybackResource(httpCode),
                            )
                        } else {
                            IptvPlaybackTarget(prepared, preparedIsHls)
                        }
                    }.getOrElse { resolveError ->
                        if (resolveError is kotlinx.coroutines.CancellationException) throw resolveError
                        playerIsBuffering = false
                        playbackDiagnostic = PlaybackDiagnostic(
                            title = if (retryProgram != null) context.getString(R.string.live_diag_catchup_unavailable) else context.getString(R.string.live_diag_playback_failed),
                            detail = resolveError.message ?: classifyPlaybackError(error),
                            severity = PlaybackDiagnosticSeverity.Error,
                        )
                        System.err.println(
                            "[IPTV] Retry resolve failed catchup=${retryProgram != null} " +
                                "code=${error.errorCodeName} reason=${resolveError.message}"
                        )
                        return@launch
                    }
                    System.err.println(
                        "[IPTV] Retrying live playback attempt=$nextAttempt " +
                            "code=${error.errorCodeName} status=${httpResponseCode(error) ?: "-"} " +
                            "candidates=$catchupCandidateCount url=${redactPlaybackUrl(retryTarget.url)}"
                    )
                    playbackDiagnostic = PlaybackDiagnostic(
                        title = context.getString(R.string.live_diag_retrying_source),
                        detail = context.getString(R.string.live_fail_attempt, nextAttempt, maxRetryCount, classifyPlaybackError(error)),
                        severity = PlaybackDiagnosticSeverity.Warning,
                    )
                    prepareStream(
                        stream = retryTarget.url,
                        isHls = retryTarget.isHls,
                        headers = retryHeaders,
                        resetRetry = false,
                        initialPositionMs = if (retryProgram != null) (playerPositionMs - catchupUrlAnchorOffsetMs).coerceAtLeast(0L) else 0L,
                        drmInfo = retryChannel?.drmInfo,
                        forcePrepare = true,
                        resolvedMimeType = retryTarget.mimeType,
                    )
                }.also {
                    pendingPlaybackRetry = it
                    liveStreamGate.track(it)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            retryJob?.cancel()
            exoPlayer.removeListener(listener)
            exoPlayer.removeListener(usageListener)
        }
    }

    LaunchedEffect(state.isConfigured, visibleEnrichedState.value, sportsAddonInstallations) {
        if (!isTouchDevice && !state.isConfigured && sportsAddonInstallations.isEmpty() && visibleEnrichedState.value === EnrichedChannels.Empty) {
            delay(100L)
            runCatching { emptyStateButtonFocus.requestFocus() }
        }
    }

    BackHandler(enabled = searchOpen) { searchOpen = false }
    // A local function compiles to its own method; inline here it pushed LiveTvScreen past the JVM limit.
    fun channelMenuActionsFor(menu: ChannelMenuState): List<ChannelMenuAction> =
        buildChannelMenuActions(
            isFavorite = menu.isFavorite,
            hasVariants = menu.hasVariants,
            onToggleFavorite = {
                channelMenu = null
                viewModel.setFavoriteChannel(menu.channelId, !menu.isFavorite)
            },
            onMoveUp = {
                channelMenu = null
                viewModel.moveFavoriteChannelUp(menu.channelId)
            },
            onMoveDown = {
                channelMenu = null
                viewModel.moveFavoriteChannelDown(menu.channelId)
            },
            onOpenVariants = {
                channelMenu = null
                (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])?.let { openVariantPicker(it) }
            },
            canRestart = menu.canRestart,
            onRestart = {
                channelMenu = null
                val channel = (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])
                val nowMs = System.currentTimeMillis()
                val live = effectiveGuideNowNext[menu.channelId]?.atTime(nowMs)?.now
                if (channel != null && live != null) playProgramInFullscreen(live, channel)
            },
            hasNextShow = menu.hasNextShow,
            onNextShow = {
                channelMenu = null
                val channel = (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])
                val next = effectiveGuideNowNext[menu.channelId]?.atTime(System.currentTimeMillis())?.next
                if (channel != null && next != null) programmeInfo = ProgramActionData(channel, next)
            },
            onAddToMultiview = {
                channelMenu = null
                addChannelToMultiview(menu.channelId, menu.channel)
            },
            onFixGuide = {
                channelMenu = null
                guideFixChannel = (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])
                    ?: visibleEnrichedState.value.all.firstOrNull { it.id == menu.channelId }
            },
            canHideGroup = menu.groupName != null,
            onHideGroup = {
                channelMenu = null
                val channel = (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])
                val group = menu.groupName
                if (group != null) {
                    noteGuideUserNavigation()
                    viewModel.toggleHiddenGroup(channel?.let { playlistIdOf(it, state.config) }, group)
                }
            },
            edits = (menu.channel ?: visibleEnrichedState.value.index.byId[menu.channelId])?.let { channel ->
                channelEditActions(channel.source, folderIdOf(selectedCategoryId), quickGuideRows[selectedCategoryId].orEmpty(),
                    close = { channelMenu = null }, edit = viewModel::editChannels)
            }.orEmpty(),
        )
    val channelMenuActions = channelMenu?.let(::channelMenuActionsFor).orEmpty()
    BackHandler(enabled = channelMenu != null) { channelMenu = null }
    val dismissAccountBusy: () -> Unit = {
        liveAccountBusy = null
        liveRetuneOnSelect = true
        // Nothing plays behind a dismissed Busy, so say what OK does now.
        playbackDiagnostic = PlaybackDiagnostic(
            title = context.getString(R.string.iptv_account_busy_title),
            detail = context.getString(R.string.iptv_account_busy_dismissed_hint),
            severity = PlaybackDiagnosticSeverity.Warning,
        )
    }
    val retryAfterAccountBusy: () -> Unit = {
        liveAccountBusy = null
        liveRetuneSignal++
    }
    val playAnywayAfterAccountBusy: () -> Unit = {
        liveStreamGate.skipNextCheck()
        liveAccountBusy = null
        liveRetuneSignal++
    }
    BackHandler(enabled = !searchOpen && variantPickerChannel != null) { variantPickerChannel = null }
    BackHandler(enabled = !searchOpen && isFullScreen && fullscreenGuideOpen) {
        fullscreenGuideOpen = false
    }
    BackHandler(enabled = !searchOpen && isFullScreen && !fullscreenGuideOpen) {
        if (hudEngaged) {
            hudEngaged = false
            hudHideSignal++
        } else if (playingCatchupProgram != null) {
            returnCatchupToLive()
        } else {
            exitFullScreenPlayback()
        }
    }
    BackHandler(enabled = !searchOpen && channelMenu == null && variantPickerChannel == null && !isFullScreen) {
        // From a later or earlier programme the first Back returns to now.
        if (!isTouchDevice && !sportsSelected && focusZone == LiveTvFocusZone.EPG && guideState.backToNow()) return@BackHandler
        val action = LiveTvStartup.guideBackAction(isTouchDevice, categoryDrawerOpen, currentMode, categoryDrawerOpenedByBack)
        if (action != LiveTvStartup.GuideBackAction.CLOSE_CATEGORIES) topBarReveal.show()
        when (action) {
            LiveTvStartup.GuideBackAction.OPEN_GROUP_HOME -> {
                sportsSelected = false
                currentMode = LiveTvStartup.LiveTvMode.GroupHome
            }
            LiveTvStartup.GuideBackAction.OPEN_CATEGORIES -> openCategoryDrawer(byBack = true)
            LiveTvStartup.GuideBackAction.CLOSE_CATEGORIES -> leaveCategoryDrawer()
            LiveTvStartup.GuideBackAction.EXIT_TV -> onBack()
        }
    }

    val channelNumberMatches = remember(channelNumberBuffer, selectedCategoryId, filteredChannels, allDisplayChannels) {
        channelsForTypedNumber(channelNumberBuffer, selectedCategoryId, filteredChannels, allDisplayChannels)
    }
    val channelNumberExactName = channelNumberMatches.firstOrNull { it.number.toString() == channelNumberBuffer }?.name

    val longBack = rememberLiveLongBack()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveColors.Bg)
            .then(
                if (!isTouchDevice) {
                    Modifier.onPreviewKeyEvent { event ->
                        // Long press Back = fullscreen <-> mini-player (older Android only;
                        // Android 14+ times it through a window Back callback instead).
                        if (longBack.onKeyEvent(event)) return@onPreviewKeyEvent true
                        // The channel menu is a non-focusable Popup, so the focused channel
                        // row still receives keys. Handle it here at the outermost preview
                        // node and swallow everything — including KeyUp — while it is open,
                        // otherwise the row underneath navigates or opens the channel.
                        // Multiview owns every key while it is on screen.
                        if (multiviewOpen && !isFullScreen) return@onPreviewKeyEvent false
                        val isSelectKey = event.key == Key.DirectionCenter || event.key == Key.Enter
                        if (isSelectKey) {
                            if (selectKeyGuard.consume(
                                    downTime = event.nativeKeyEvent.downTime,
                                    eventTime = event.nativeKeyEvent.eventTime,
                                    isDown = event.type == KeyEventType.KeyDown,
                                    repeatCount = event.nativeKeyEvent.repeatCount,
                                )) return@onPreviewKeyEvent true
                        }
                        val menu = channelMenu
                        if (menu != null && channelMenuActions.isNotEmpty()) {
                            if (event.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent true
                            }
                            if (isSelectKey && event.nativeKeyEvent.repeatCount > 0) {
                                return@onPreviewKeyEvent true
                            }
                            // Keep a held menu action and its synthetic repeats out of
                            // the underlying row, while accepting a fresh deliberate click.
                            if (isSelectKey) selectKeyGuard.blockCurrentPress(includeSyntheticBurst = true)
                            return@onPreviewKeyEvent when (event.key) {
                                Key.DirectionUp -> {
                                    channelMenu = menu.copy(
                                        focusedIndex = (menu.focusedIndex - 1).coerceAtLeast(0)
                                    )
                                    true
                                }
                                Key.DirectionDown -> {
                                    channelMenu = menu.copy(
                                        focusedIndex = (menu.focusedIndex + 1)
                                            .coerceAtMost(channelMenuActions.lastIndex)
                                    )
                                    true
                                }
                                Key.DirectionCenter, Key.Enter -> {
                                    channelMenuActions
                                        .getOrNull(menu.focusedIndex.coerceIn(0, channelMenuActions.lastIndex))
                                        ?.onClick?.invoke()
                                    true
                                }
                                Key.Back, Key.Escape -> {
                                    channelMenu = null
                                    true
                                }
                                else -> true
                            }
                        }
                        val busy = liveAccountBusy
                        val busyKey = isSelectKey || event.key == Key.DirectionLeft || event.key == Key.DirectionRight ||
                            event.key == Key.Back || event.key == Key.Escape
                        // Up and Down stay with the guide or the zap keys underneath, and moving off the row
                        // closes the panel, so its actions cannot fire for a channel the user has left.
                        if (busy != null && event.type == KeyEventType.KeyDown && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                            dismissAccountBusy()
                        }
                        if (busy != null && busyKey) {
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                            if (isSelectKey && event.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                            if (isSelectKey) selectKeyGuard.blockCurrentPress(includeSyntheticBurst = true)
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.Back, Key.Escape -> dismissAccountBusy()
                                Key.DirectionLeft -> liveAccountBusy = busy.copy(focusedIndex = (busy.focusedIndex - 1).coerceAtLeast(0))
                                Key.DirectionRight -> liveAccountBusy = busy.copy(focusedIndex = (busy.focusedIndex + 1).coerceAtMost(LIVE_BUSY_ACTION_COUNT - 1))
                                else -> if (busy.focusedIndex == 0) retryAfterAccountBusy() else playAnywayAfterAccountBusy()
                            }
                            return@onPreviewKeyEvent true
                        }
                        // The whole OK gesture for a focused channel row is owned here.
                        // ChannelRow cannot own it: it is a recyclable LazyColumn item, and
                        // the list rebuilds the moment the menu opens, wiping any per-row
                        // latch mid-hold. Press = tune, hold = menu, and every select key of
                        // the gesture is consumed so nothing downstream sees a stray click.
                        if (
                            isSelectKey &&
                            !searchOpen &&
                            !isFullScreen &&
                            channelMenu == null &&
                            focusZone == LiveTvFocusZone.CHANNEL_LIST
                        ) {
                            // Prefer the object the focused row reported; fall back to the
                            // index only when there is none. The index covers just the paged
                            // window, so it cannot resolve an out-of-window favourite.
                            val focusedChannel =
                                focusedChannelObject[0]
                                    ?: focusedChannelId
                                        ?.let { id -> visibleEnrichedState.value.index.byId[id] }
                            when {
                                event.type == KeyEventType.KeyDown &&
                                    event.nativeKeyEvent.repeatCount == 0 -> {
                                    selectKeyGuard.holdHandled = false
                                }
                                event.type == KeyEventType.KeyDown && !selectKeyGuard.holdHandled -> {
                                    // First auto-repeat of a held OK — that is the long press.
                                    selectKeyGuard.holdHandled = true
                                    focusedChannel?.let { openChannelMenu(it, fromKeyHold = true) }
                                }
                                event.type == KeyEventType.KeyUp -> {
                                    val wasHold = selectKeyGuard.holdHandled
                                    selectKeyGuard.holdHandled = false
                                    if (!wasHold && focusedChannel != null) {
                                        selectChannel(focusedChannel)
                                    }
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (!searchOpen && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            digitForTvKeyCode(event.nativeKeyEvent.keyCode)?.let { digit ->
                                return@onPreviewKeyEvent handleChannelNumberDigit(digit)
                            }
                        }
                        if (searchOpen || isFullScreen || event.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        noteGuideUserNavigation()
                        topBarReveal.onKeyDown(
                            event.key,
                            barFocused = focusZone == LiveTvFocusZone.TOPBAR,
                            reachesTop = when (focusZone) {
                                LiveTvFocusZone.CHANNEL_LIST, LiveTvFocusZone.EPG ->
                                    // The row that holds the cursor now; focusedChannelId follows later.
                                    (focusedChannelObject[0]?.id ?: focusedChannelId).let { id ->
                                        id == filteredChannels.firstOrNull()?.id || id == filteredChannels.getOrNull(1)?.id
                                    }
                                // The category list and Sports report their top row themselves.
                                LiveTvFocusZone.CATEGORY_LIST, LiveTvFocusZone.SPORTS -> false
                                LiveTvFocusZone.TOPBAR, LiveTvFocusZone.PROVIDER_SWITCHER -> true
                            },
                        )
                        when (focusZone) {
                            LiveTvFocusZone.TOPBAR -> {
                                when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                    Key.DirectionLeft -> {
                                        if (topBarFocusIndex > 0) {
                                            topBarFocusIndex = (topBarFocusIndex - 1).coerceIn(0, maxTopBarIndex)
                                        }
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        if (topBarFocusIndex < maxTopBarIndex) {
                                            topBarFocusIndex = (topBarFocusIndex + 1).coerceIn(0, maxTopBarIndex)
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (sportsSelected) {
                                            focusZone = LiveTvFocusZone.SPORTS
                                            sportsFocusSignal++
                                        } else if (!state.isConfigured && state.snapshot.channels.isEmpty() && sportsAddonInstallations.isEmpty()) {
                                            focusZone = LiveTvFocusZone.CATEGORY_LIST
                                            runCatching { emptyStateButtonFocus.requestFocus() }
                                        } else {
                                            focusProviderSwitcher()
                                        }
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (hasProfile && topBarFocusIndex == 0) {
                                            onSwitchProfile()
                                        } else {
                                            when (topBarFocusedItem(topBarFocusIndex, hasProfile)) {
                                                SidebarItem.SEARCH -> onNavigateToSearch()
                                                SidebarItem.HOME -> onNavigateToHome()
                                                SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                                                SidebarItem.TV -> Unit
                                                SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open(); SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open()
                                                SidebarItem.SETTINGS -> onNavigateToSettings()
                                                null -> Unit
                                            }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                            LiveTvFocusZone.PROVIDER_SWITCHER -> false
                            LiveTvFocusZone.CATEGORY_LIST -> false
                            LiveTvFocusZone.CHANNEL_LIST -> false
                            LiveTvFocusZone.EPG -> false
                            LiveTvFocusZone.SPORTS -> false
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val miniPlayerLayout = liveTvMiniPlayerLayout(
            isTouchDevice = isTouchDevice,
            availableWidthDp = maxWidth.value.toInt(),
            availableHeightDp = maxHeight.value.toInt(),
        )
        val compactTouchLayout = isTouchDevice && maxWidth < 900.dp
        val landscapeCompactMiniPlayer =
            miniPlayerLayout == LiveTvMiniPlayerLayout.LANDSCAPE_COMPACT
        LiveTvRenderBoundary(liveGroupNames) {
            // Content area starts below the translucent top bar so it doesn't get
            // overwritten.
            if (isFullScreen) {
                // Full-screen playback only — no grid rendered so the single
                // PlayerView owns ExoPlayer.
            } else if (!state.isConfigured && state.snapshot.channels.isEmpty() && sportsAddonInstallations.isEmpty()) {
            EmptyStatePane(
                message = if (isTouchDevice) stringResource(R.string.mobile_live_empty_hint) else stringResource(R.string.live_empty_no_playlist),
                touchTitle = stringResource(R.string.mobile_live_empty_title),
                actionLabel = if (isTouchDevice) stringResource(R.string.mobile_live_empty_action) else stringResource(R.string.live_btn_open_settings),
                onAction = onNavigateToIptvSettings ?: onNavigateToSettings,
                isFocused = focusZone != LiveTvFocusZone.TOPBAR,
                focusRequester = emptyStateButtonFocus,
                onMoveUp = {
                    focusZone = LiveTvFocusZone.TOPBAR
                    topBarFocusIndex = topBarSelectedIndex(SidebarItem.TV, hasProfile).coerceIn(0, maxTopBarIndex)
                }
            )
        } else {
            if (isTouchDevice) {
                val groupHomeListState = androidx.compose.foundation.lazy.rememberLazyListState()
                // Animate page changes only, never the first paint of Live TV.
                val lastTouchMode = remember { arrayOf<LiveTvStartup.LiveTvMode?>(null) }
                val touchModeChanged = lastTouchMode[0] != null && lastTouchMode[0] != currentMode
                SideEffect { lastTouchMode[0] = currentMode }
                if (currentMode == LiveTvStartup.LiveTvMode.GroupHome) {
                val mobileAllChannelsCount = remember(
                    visibleEnrichedState.value.tree,
                    lastKnownPagedTotal,
                    visibleEnrichedState.value.all.size,
                    selectedProviderId,
                    providerFilters,
                ) {
                    if (selectedProviderId != "all") {
                        val targetId = selectedProviderId.removePrefix("source:")
                        providerFilters.firstOrNull { it.id == selectedProviderId || it.id == targetId }?.count
                            ?: visibleEnrichedState.value.tree.countForCategory("all")?.takeIf { it > 0 }
                            ?: visibleEnrichedState.value.all.count {
                                providerMatches(it, selectedProviderId, state.config)
                            }
                    } else {
                        visibleEnrichedState.value.tree.countForCategory("all")
                            ?.takeIf { it > 0 }
                            ?: if (lastKnownPagedTotal > 0) lastKnownPagedTotal else visibleEnrichedState.value.all.size
                    }
                }
                val mobileSportsCount = remember(
                    visibleEnrichedState.value.tree,
                    mobileGroupList,
                    sportsDisplayEvents
                ) {
                    val treeSports = visibleEnrichedState.value.tree.countForCategory("g-sports")?.takeIf { it > 0 }
                    if (treeSports != null) {
                        treeSports
                    } else {
                        val groupSportsTotal = mobileGroupList
                            .filter {
                                sportsChannelSport(it.label) != null ||
                                    sportsChannelSport(it.playlistGroupName.orEmpty()) != null ||
                                    it.label.contains("sport", ignoreCase = true)
                            }
                            .sumOf { it.count }
                        if (groupSportsTotal > 0) {
                            groupSportsTotal
                        } else {
                            val eventChannels = sportsDisplayEvents.flatMap { it.channels + it.possibleChannels }.map { it.id }.distinct().size
                            if (eventChannels > 0) eventChannels else 0
                        }
                    }
                }
                LiveTvGroupHome(
                    exoPlayer = exoPlayer,
                    currentChannel = playingDisplayChannel ?: playingChannel,
                    nowNext = currentNowNext,
                    clockTickMillis = guideClockMillis,
                    allChannelsCount = mobileAllChannelsCount,
                    sportsCount = mobileSportsCount,
                    favoritesCount = quickGuideRows["fav"]?.size ?: 0,
                    recentsCount = quickGuideRows["recent"]?.size ?: 0,
                    favoriteSet = favSet,
                    onToggleFavorite = { viewModel.toggleFavoriteChannel(it) },
                    onOpenFullscreen = openFullScreenPlayer,
                    groups = mobileGroupList,
                    onOpenAllChannels = {
                        noteGuideUserNavigation()
                        selectedCategoryId = "all"
                        sportsSelected = false
                        currentMode = LiveTvStartup.LiveTvMode.Guide
                    },
                    onOpenSports = {
                        noteGuideUserNavigation()
                        sportsSelected = true
                        currentMode = LiveTvStartup.LiveTvMode.Guide
                    },
                    onOpenFavorites = {
                        if ((quickGuideRows["fav"]?.size ?: 0) > 0) {
                            noteGuideUserNavigation()
                            selectedCategoryId = "fav"
                            sportsSelected = false
                            currentMode = LiveTvStartup.LiveTvMode.Guide
                        }
                    },
                    onOpenRecents = {
                        if ((quickGuideRows["recent"]?.size ?: 0) > 0) {
                            noteGuideUserNavigation()
                            selectedCategoryId = "recent"
                            sportsSelected = false
                            currentMode = LiveTvStartup.LiveTvMode.Guide
                        }
                    },
                    onSelectGroup = { group ->
                        requestCategorySelection(group.id)
                    },
                    onOpenSearch = { searchOpen = true },
                    providers = providerFilters,
                    selectedProviderId = selectedProviderId,
                    onSelectProvider = { id ->
                        noteGuideUserNavigation()
                        selectedProviderId = id
                        selectedCategoryId = "all"
                        focusedChannelId = null
                        epgPrefetchAnchorId = null
                    },
                    compactLayout = miniPlayerLayout != LiveTvMiniPlayerLayout.STANDARD,
                    landscapeCompact = landscapeCompactMiniPlayer,
                    playerActive = miniPlayerActive,
                    variantCount = playingChannel?.let { variantCountFor(it, variantGroups) } ?: 1,
                    onOpenVariants = playingChannel?.let { channel -> { openVariantPicker(channel) } },
                    listState = groupHomeListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .livePageEnter(animate = touchModeChanged, forward = false)
                        .padding(top = contentTopPadding),
                )
            } else {
                var mobileChannelGuide by rememberSaveable(selectedCategoryId) { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .livePageEnter(animate = touchModeChanged, forward = true)
                        .padding(top = contentTopPadding),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = TextPrimary,
                            modifier = Modifier
                                .clickable {
                                    sportsSelected = false
                                    currentMode = LiveTvStartup.LiveTvMode.GroupHome
                                }
                                .padding(end = 16.dp)
                                .size(28.dp),
                        )
                        Text(
                            text = if (sportsSelected) stringResource(R.string.live_quick_sports)
                            else liveCategoryLabel(sportsSidebarTree.byId(selectedCategoryId)?.let { customGroupName(it, liveGroupNames) ?: it.label } ?: "All Channels"),
                            style = ArflixTypography.heroTitle.copy(fontSize = 24.sp),
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.search),
                            tint = TextPrimary,
                            modifier = Modifier
                                .size(28.dp)
                                .clickable { searchOpen = true },
                        )
                    }
                    if (playlistCategorySections.isEmpty()) {
                        ProviderSelector(
                            providers = providerFilters,
                            selectedId = selectedProviderId,
                            onSelect = { id ->
                                noteGuideUserNavigation()
                                selectedProviderId = id
                                selectedCategoryId = "all"
                                focusedChannelId = null
                                epgPrefetchAnchorId = null
                            },
                            onMoveDown = { focusPlaylistSearch() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!sportsSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(LiveDims.CardRadius))
                                .background(LiveColors.Panel)
                                .border(BorderStroke(1.dp, LiveColors.Divider), RoundedCornerShape(LiveDims.CardRadius)),
                        ) {
                            MiniPlayerRow(
                                videoOnly = !mobileChannelGuide,
                                focusedProgrammeProvider = { focusedProgramme.takeIf { focusZone == LiveTvFocusZone.EPG } },
                                focusedChannelProvider = ::focusedChannelPreview,
                                exoPlayer = exoPlayer,
                                channel = playingDisplayChannel ?: playingChannel,
                                clockTickMillis = guideClockMillis,
                                nowNext = currentNowNext,
                                onFavoriteToggle = { viewModel.toggleFavoriteChannel(it) },
                                favoriteSet = favSet,
                                onFullscreenClick = openFullScreenPlayer,
                                variantCount = playingChannel?.let { variantCountFor(it, variantGroups) } ?: 1,
                                onOpenVariants = playingChannel?.let { channel -> { openVariantPicker(channel) } },
                                compact = miniPlayerLayout != LiveTvMiniPlayerLayout.STANDARD,
                                landscapeCompact = landscapeCompactMiniPlayer,
                                playerActive = miniPlayerActive, status = { livePreviewStatus(playerIsBuffering, playbackDiagnostic) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (!sportsSelected) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(liveChannelsLabel(selectedCategoryTotalCount), color = TextSecondary, fontSize = 13.sp)
                        androidx.compose.material3.TextButton(onClick = { mobileChannelGuide = !mobileChannelGuide }) {
                            androidx.compose.material3.Text(stringResource(if (mobileChannelGuide) R.string.live_quick_all_channels else R.string.channel_guide), color = Color.White)
                        }
                    }
                    if (!sportsSelected && !mobileChannelGuide) MobileChannelList(
                        channels = filteredChannels, guide = effectiveGuideNowNext, playingId = playingDisplayChannelId ?: playingChannelId,
                        favorites = favSet, onSelect = { selectChannel(it) },
                        onToggleFavorite = { viewModel.toggleFavoriteChannel(it) },
                        onLongPress = { openChannelMenu(it, false) }, onVisibleRange = ::onGuideVisibleRange,
                        guideLoadedIds = indexedGuideLoadedIds, hasGuideSource = state.hasPotentialGuideSource,
                        modifier = Modifier.weight(1f))
                    else if (sportsSelected) SportsGuidePane(
                        events = sportsDisplayEvents, now = guideClockMillis, loading = sportsDisplayLoading, clockFormat = sportsClockFormat,
                        failed = sportsDisplayFailed, onRetry = { sportsRefresh++ }, providerNames = sportsProviderNames,
                        focusSignal = sportsFocusSignal,
                        onContentFocused = { focusZone = LiveTvFocusZone.SPORTS },
                        onOpenCategories = {
                            sportsSelected = false
                            currentMode = LiveTvStartup.LiveTvMode.GroupHome
                        },
                        onPlay = { channel -> playLiveFullscreen(channel.enrich(0)) },
                        onPlayFromEvent = ::playSportsChannel,
                        onMultiview = ::addToMultiview,
                        onRecord = ::toggleRecording,
                        recordedEventIds = recordedEventIds,
                        onOpenMultiview = { multiviewOpen = true },
                        onOpenRecordings = { recordingsOpen = true },
                        networkEvents = sportsNetworkRow,
                        channelMemory = sportsChannelMemory,
                        loadGameDetails = viewModel::loadSportsGameDetails,
                        scoreAlerts = sportsScoreAlerts,
                        onToggleScoreAlerts = { on -> coroutineScope.launch { viewModel.sportsPreferences.setScoreAlerts(on) } },
                        resolveAddon = viewModel.sportsAddons::resolve,
                        onPlayAddon = ::playAddonSource,
                        follows = sportsFollows,
                        reminders = sportsReminders,
                        fixtures = sportsArtwork,
                        loadDayFixtures = viewModel::loadSportsMetadataDay,
                        onToggleFollow = { follow -> coroutineScope.launch { viewModel.sportsPreferences.toggleFollow(follow, sportsDisplayEvents) } },
                        onToggleReminder = { event, on ->
                            coroutineScope.launch { viewModel.sportsPreferences.updateReminders { it.withReminder(event, on) } }
                        },
                        sidebarOpen = false,
                        showHeader = false,
                        onOpenSearch = { searchOpen = true },
                        modifier = Modifier.weight(1f),
                    ) else EpgGrid(
                        channels = filteredChannels,
                        playbackQuality = playbackQuality,
                        totalChannelCount = selectedCategoryTotalCount,
                        categoryTitle = sportsSidebarTree.byId(selectedCategoryId)?.let { customGroupName(it, liveGroupNames) ?: it.label } ?: "All Channels",
                        clockTickMillis = guideClockMillis,
                        nowNext = effectiveGuideNowNext,
                        indexedGuideNowNext = indexedGuideNowNext,
                        indexedGuideLoadedIds = indexedGuideLoadedIds,
                        epgLoadingChannelIds = state.epgLoadingChannelIds,
                        epgAttemptedChannelIds = state.epgAttemptedChannelIds,
                        isGuideBackfillLoading = false,
                        hasGuideSource = state.hasPotentialGuideSource,
                        selectedChannelId = selectedDisplayChannelId,
                        playingChannelId = playingDisplayChannelId ?: playingChannelId,
                        focusSelectedChannelSignal = focusSelectedChannelSignal,
                        focusEpgSignal = focusEpgSignal,
                        focusMode = if (focusZone == LiveTvFocusZone.EPG) {
                            EpgGridFocusMode.Epg
                        } else {
                            EpgGridFocusMode.ChannelList
                        },
                        scrollResetKey = filteredChannelsScopeKey,
                        compact = true,
                        gridFocused = focusZone == LiveTvFocusZone.EPG,
                        backHandlingEnabled = channelMenu == null && !searchOpen && variantPickerChannel == null,
                        onChannelSelect = { channel ->
                            focusZone = LiveTvFocusZone.CHANNEL_LIST
                            selectChannel(channel)
                        },
                        onProgramSelect = { channel, program ->
                            program?.let { selectEpgProgram(channel, it) }
                        },
                        onChannelFocused = { channel -> commitFocusedChannel(channel) },
                        onProgramFocused = { channel, programme -> focusedProgramme = channel to programme },
                        onChannelLongPress = { channel, fromKeyHold -> openChannelMenu(channel, fromKeyHold) },
                        favorites = favSet,
                        remindedProgrammeIds = remindedProgrammeIds,
                        variantCountFor = { channel -> variantCountFor(channel, variantGroups) },
                        onMoveLeftFromChannels = { focusPlaylistSearch() },
                        onBackToGroups = null,
                        onEnterEpg = { channel -> focusEpg(channel.id) },
                        onExitEpg = { channel -> focusChannelList(channel?.id ?: focusedChannelId ?: playingChannelId) },
                        onRequestNextChannels = ::requestGuideWindowAfter,
                        onVisibleChannelRange = ::onGuideVisibleRange,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            } else LiveDrawerWorkspace(expanded = sidebarExpanded,
                sidebarWidth = LiveGuideDims.MenuWidth, overlay = true,
                // The guide replays in no time; the sports cards do not.
                cacheContentWhileSidebarFocused = sportsSelected,
                modifier = Modifier.slideWithTopBar(topBarReveal, LiveDims.TopBarLift),
                contentKey = "${currentProfile?.id}:${if (sportsSelected) "sports" else "guide"}", sidebar = {
                CategorySidebar(
                    tree = sportsSidebarTree,
                    selectedId = if (sportsSelected) SPORTS_GUIDE_CATEGORY else selectedCategoryId,
                    playlistSections = playlistCategorySections,
                    expanded = sidebarExpanded,
                    fixedViewport = true,
                    sidebarWidth = LiveGuideDims.MenuWidth - LiveGuideDims.Left + 10.dp,
                    background = Color.Transparent,
                    providers = providerFilters,
                    selectedProviderId = selectedProviderId,
                    onProviderSelect = { id ->
                        noteGuideUserNavigation()
                        selectedProviderId = id
                        selectedCategoryId = "all"
                        focusedChannelId = null
                        epgPrefetchAnchorId = null
                    },
                    listState = sidebarListState,
                    onTopBoundaryFocusChanged = { atTop -> if (atTop) topBarReveal.onTopRowFocused() },
                    focusRequester = sidebarFocus,
                    onSelect = { id ->
                        requestCategorySelection(id)
                    },
                    onSelectKeepOpen = { id -> requestCategorySelection(id, closeDrawer = false) },
                    onOpenSearch = { searchOpen = true },
                    onHideCategory = { playlistId, groupName ->
                        noteGuideUserNavigation()
                        selectedCategoryId = "all"
                        viewModel.toggleHiddenGroup(playlistId, groupName)
                    },
                    onUnhideCategory = { playlistId, groupName ->
                        noteGuideUserNavigation()
                        viewModel.toggleHiddenGroup(playlistId, groupName)
                    },
                    onMoveCategoryUp = { playlistId, groupName ->
                        viewModel.moveGroupUp(playlistId, groupName)
                    },
                    onMoveCategoryToTop = { playlistId, groupName ->
                        viewModel.moveGroupToTop(playlistId, groupName)
                    },
                    onMoveCategoryDown = { playlistId, groupName ->
                        viewModel.moveGroupDown(playlistId, groupName)
                    },
                    lockedGroupKeys = lockedGroupSet,
                    onToggleCategoryLock = ::requestCategoryLockToggle,
                    onFocusEnter = {
                        // A menu that is closing can still get the focus for a moment.
                        if (focusZone != LiveTvFocusZone.TOPBAR && categoryDrawerOpen) {
                            focusZone = LiveTvFocusZone.CATEGORY_LIST
                        }
                    },
                    onMoveRight = { leaveCategoryDrawer() },
                    onMoveUpFromSearch = {
                        topBarFocusIndex = topBarSelectedIndex(SidebarItem.TV, hasProfile).coerceIn(0, maxTopBarIndex)
                            .coerceIn(0, maxTopBarIndex)
                        focusZone = LiveTvFocusZone.TOPBAR
                    },
                    focusSearchSignal = focusSearchCategorySignal,
                    focusCategorySignal = focusCategoryRailSignal,
                    isTouchDevice = isTouchDevice,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(top = contentTopPadding, start = LiveGuideDims.Left - 10.dp)
                        .focusGroup(),
                )

            }, content = {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = contentTopPadding),
                ) {
                    if (sportsSelected) SportsGuidePane(
                        events = sportsDisplayEvents, now = guideClockMillis, loading = sportsDisplayLoading, clockFormat = sportsClockFormat,
                        failed = sportsDisplayFailed, onRetry = { sportsRefresh++ }, providerNames = sportsProviderNames,
                        focusSignal = sportsFocusSignal,
                        onContentFocused = { focusZone = LiveTvFocusZone.SPORTS; categoryDrawerOpen = false },
                        onOpenCategories = { openCategoryDrawer() },
                        onTopFocused = topBarReveal::onTopRowFocused,
                        board = sportsBoardState,
                        onExitUp = {
                            topBarFocusIndex = topBarSelectedIndex(SidebarItem.TV, hasProfile).coerceIn(0, maxTopBarIndex)
                            focusZone = LiveTvFocusZone.TOPBAR
                        },
                        onPlay = { channel -> playLiveFullscreen(channel.enrich(0)) },
                        onPlayFromEvent = ::playSportsChannel,
                        onMultiview = ::addToMultiview,
                        onRecord = ::toggleRecording,
                        recordedEventIds = recordedEventIds,
                        onOpenMultiview = { multiviewOpen = true },
                        onOpenRecordings = { recordingsOpen = true },
                        networkEvents = sportsNetworkRow,
                        channelMemory = sportsChannelMemory,
                        loadGameDetails = viewModel::loadSportsGameDetails,
                        scoreAlerts = sportsScoreAlerts,
                        onToggleScoreAlerts = { on -> coroutineScope.launch { viewModel.sportsPreferences.setScoreAlerts(on) } },
                        resolveAddon = viewModel.sportsAddons::resolve,
                        onPlayAddon = ::playAddonSource,
                        follows = sportsFollows,
                        reminders = sportsReminders,
                        fixtures = sportsArtwork,
                        loadDayFixtures = viewModel::loadSportsMetadataDay,
                        onToggleFollow = { follow -> coroutineScope.launch { viewModel.sportsPreferences.toggleFollow(follow, sportsDisplayEvents) } },
                        onToggleReminder = { event, on ->
                            coroutineScope.launch { viewModel.sportsPreferences.updateReminders { it.withReminder(event, on) } }
                        },
                        modifier = Modifier.weight(1f),
                        sidebarOpen = sidebarExpanded,
                    ) else LiveGuidePage(
                        state = guideState,
                        channels = filteredChannels,
                        listKey = filteredChannelsScopeKey,
                        title = sportsSidebarTree.byId(selectedCategoryId)?.let { customGroupName(it, liveGroupNames) ?: liveCategoryLabel(it.label) }
                            ?: stringResource(R.string.live_label_all_channels),
                        now = guideClockMillis,
                        nowNext = effectiveGuideNowNext,
                        indexedNowNext = indexedGuideNowNext,
                        favorites = favSet,
                        remindedIds = remindedProgrammeIds,
                        loadingIds = state.epgLoadingChannelIds,
                        attemptedIds = state.epgAttemptedChannelIds,
                        hasGuideSource = state.hasPotentialGuideSource,
                        awaitsChannels = state.awaitsChannels,
                        playingId = playingDisplayChannelId ?: playingChannelId,
                        selectedId = selectedDisplayChannelId,
                        player = LiveGuidePlayer(exoPlayer, playingDisplayChannel, miniPlayerActive) {
                            livePreviewStatus(playerIsBuffering, playbackDiagnostic)
                        },
                        actions = GuideActions(
                            onSelection = { selection, byViewer ->
                                focusedChannelObject[0] = selection.channel
                                if (byViewer) {
                                    commitFocusedChannel(selection.channel)
                                    if (focusZone != LiveTvFocusZone.EPG) focusZone = LiveTvFocusZone.EPG
                                    if (categoryDrawerOpen) categoryDrawerOpen = false
                                }
                            },
                            onSelect = ::selectInGuide,
                            onMenu = ::openChannelMenu,
                            onOpenCategories = { openCategoryDrawer() },
                            onExitUp = {
                                topBarFocusIndex = topBarSelectedIndex(SidebarItem.TV, hasProfile).coerceIn(0, maxTopBarIndex)
                                focusZone = LiveTvFocusZone.TOPBAR
                            },
                            onVisibleRows = ::onGuideVisibleRange,
                        ),
                        rowCount = guideRowCount,
                        focusSignal = focusSelectedChannelSignal,
                        focusChannelId = focusedChannelId,
                        active = focusZone == LiveTvFocusZone.EPG && !searchOpen && !multiviewOpen && !recordingsOpen &&
                            variantPickerChannel == null && guideFixChannel == null && sourcesChannel == null && !ReminderBannerFocus.active,
                        focusRequester = epgFocus,
                    )
                }
            })
            }
        }

        // Full-screen playback: same ExoPlayer, covers the entire screen.
        // Cinematic 3D Depth Push:
        // Video stays anchored at the exact screen center (0.5f, 0.5f).
        // Entering punches forward from depth (0.92 -> 1.0); exiting eases back into depth (1.0 -> 0.92).
        LiveTvRenderBoundary {
            if (fsProgress > 0f && playingChannel != null) {
                val depthScale = 0.92f + 0.08f * fsProgress

                BackHandler(enabled = isFullScreen) {
                    if (fullscreenGuideOpen) {
                        fullscreenGuideOpen = false
                        hudPokeSignal++
                    } else if (!quickZapOpen) {
                        if (hudEngaged) {
                            hudEngaged = false
                            hudHideSignal++
                        } else if (playingCatchupProgram != null) {
                            returnCatchupToLive()
                        } else {
                            exitFullScreenPlayback()
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            scaleX = depthScale
                            scaleY = depthScale
                            alpha = fsProgress
                        }
                        .background(Color.Black)
                    .focusRequester(fsFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (!isFullScreen || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if (fullscreenGuideOpen) {
                            when (ev.key) {
                                Key.Back, Key.Escape -> {
                                    fullscreenGuideOpen = false
                                    hudPokeSignal++
                                    true
                                }
                                else -> false
                            }
                        } else if (quickZapOpen) {
                            false
                        } else {
                            val firstPress = ev.nativeKeyEvent.repeatCount == 0
                            catchupScrubKey(ev.nativeKeyEvent.keyCode, hudEngaged)?.let { direction ->
                                if (playingCatchupProgram != null) {
                                    if (direction == 0) {
                                        if (!catchupScrubber.commitNow()) return@let
                                    } else {
                                        catchupScrubber.nudgeProgramme(playingCatchupProgram, direction, playerPositionMs, !firstPress)
                                    }
                                    hudPokeSignal++
                                    return@onPreviewKeyEvent true
                                }
                            }
                            if (firstPress && playingCatchupProgram != null) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                    AndroidKeyEvent.KEYCODE_SPACE -> {
                                        toggleCatchupPlayback()
                                        return@onPreviewKeyEvent true
                                    }
                                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
                                        exoPlayer.play()
                                        hudPokeSignal++
                                        return@onPreviewKeyEvent true
                                    }
                                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                        exoPlayer.pause()
                                        hudPokeSignal++
                                        return@onPreviewKeyEvent true
                                    }
                                }
                            }
                            if (firstPress && playingCatchupProgram == null && liveTimeshift.isActive &&
                                handleTimeshiftKey(ev.nativeKeyEvent.keyCode, exoPlayer, liveTimeshift)) {
                                playerPlayWhenReady = exoPlayer.playWhenReady
                                hudPokeSignal++
                                return@onPreviewKeyEvent true
                            }
                            if (firstPress) {
                                digitForTvKeyCode(ev.nativeKeyEvent.keyCode)?.let { digit ->
                                    hudPokeSignal++
                                    return@onPreviewKeyEvent handleChannelNumberDigit(digit)
                                }
                            }

                            // Everything below is the remote's fullscreen key plan.
                            // Touch devices drive playback by tapping and keep the
                            // behaviour they have always had.
                            if (isTouchDevice) return@onPreviewKeyEvent false

                            // Up/Down and the remote's channel keys zap straight
                            // away — no overlay, no extra press. Up and CH+ go to
                            // the next channel, the way a television has always
                            // answered CH+. In catchup the
                            // arrows stay with the HUD instead, because there the
                            // user wants to seek inside the recording rather than
                            // leave it; the channel keys still zap and drop back
                            // to live, which is what leaving a recording means.
                            val zapDelta = when (ev.key) {
                                Key.ChannelUp -> 1
                                Key.ChannelDown -> -1
                                Key.DirectionUp -> if (playingCatchupProgram == null) 1 else 0
                                Key.DirectionDown -> if (playingCatchupProgram == null) -1 else 0
                                else -> 0
                            }
                            if (zapDelta != 0) {
                                if (firstPress) {
                                    val nowMs = System.currentTimeMillis()
                                    if (nowMs - lastZapAtMs >= MinZapIntervalMs) {
                                        lastZapAtMs = nowMs
                                        zap(zapDelta)
                                        hudPokeSignal++
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }

                            // Left, Right and OK belong to playback until the user
                            // hands the HUD the focus with OK; from then on they
                            // drive its button row instead.
                            if (firstPress && !hudEngaged) {
                                when (ev.key) {
                                    Key.DirectionLeft -> {
                                        quickZapOpen = true
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.DirectionRight -> {
                                        if (tunePreviousChannel()) hudPokeSignal++
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        // After a dismissed Busy nothing plays, so OK tunes again rather than opening controls.
                                        if (liveRetuneOnSelect) liveRetuneSignal++ else hudEngaged = true
                                        hudPokeSignal++
                                        return@onPreviewKeyEvent true
                                    }
                                    else -> Unit
                                }
                            }

                            when (ev.key) {
                                Key.Back, Key.Escape -> {
                                    if (firstPress) {
                                        if (hudEngaged) {
                                            // Put the controls away and keep watching.
                                            hudEngaged = false
                                            hudHideSignal++
                                        } else if (playingCatchupProgram != null) {
                                            returnCatchupToLive()
                                        } else {
                                            exitFullScreenPlayback()
                                        }
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                    .then(
                        if (isTouchDevice) {
                            Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (isHudVisible) {
                                    hudHideSignal++
                                } else {
                                    hudPokeSignal++
                                }
                            }
                        } else if (isFullScreen && !fullscreenGuideOpen && !quickZapOpen) {
                            Modifier.onPreviewKeyEvent { ev ->
                                // Keep the HUD alive while it is on screen, but
                                // never summon it: OK opens it, Back closes it.
                                if (ev.type == KeyEventType.KeyDown && isHudVisible) {
                                    hudPokeSignal++
                                }
                                false
                            }
                        } else {
                            Modifier
                        }
                    ),
            ) {
                LiveChannelPictures(
                    exoPlayer, livePlayerView, playingChannel?.source, favSet, lockedGroupSet,
                    isLive = playingCatchupProgram == null
                )
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        androidx.media3.ui.PlayerView(ctx).apply {
                            livePlayerView.view = this
                            keepScreenOn = true
                            player = exoPlayer
                            useController = false
                            setKeepContentOnPlayerReset(true)
                        }
                    },
                    update = { view ->
                        view.keepScreenOn = true
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                        if (view.resizeMode != livePictureMode.resizeMode) view.resizeMode = livePictureMode.resizeMode
                        // With AI subtitles the stream's own subtitles are only read, not shown.
                        view.subtitleView?.visibility =
                            if (liveAiShows) android.view.View.INVISIBLE else android.view.View.VISIBLE
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (isFullScreen && !fullscreenGuideOpen && !quickZapOpen && liveAiShows) {
                    LiveAiSubtitleOverlay(
                        cue = liveAiCue,
                        style = liveSubtitleStyle,
                        preparingText = liveAiPreparingSeconds?.let { stringResource(R.string.live_ai_subs_preparing, it) },
                    )
                }
                if (isFullScreen && !fullscreenGuideOpen && !quickZapOpen) {
                    val categoryTitle = playingChannel?.source?.group?.takeIf { it.isNotBlank() }
                        ?: visibleEnrichedState.value.tree.byId(selectedCategoryId)?.label
                        ?: selectedCategoryId

                    FullscreenHud(
                        channel = playingDisplayChannel,
                        nowNext = currentNowNext,
                        pokeSignal = hudPokeSignal,
                        streamResolution = streamStats.resolution,
                        streamFps = streamStats.fps,
                        streamVideoCodec = streamStats.videoCodec,
                        streamAudioInfo = streamStats.audioInfo,
                        streamBitrate = streamStats.bitrate,
                        categoryName = categoryTitle,
                        isCatchupMode = playingCatchupProgram != null,
                        // A live channel that is loading or retrying is not paused: keep the Pause icon up.
                        isPlaying = playerPlayWhenReady || playerIsPlaying || (playingCatchupProgram == null && playerIsBuffering),
                        isBuffering = playerIsBuffering,
                        playbackPositionMs = playerPositionMs,
                        playbackDurationMs = playerDurationMs,
                        onBackClick = if (isTouchDevice) {
                            {
                                if (playingCatchupProgram != null) {
                                    returnCatchupToLive()
                                } else {
                                    exitFullScreenPlayback()
                                }
                            }
                        } else {
                            null
                        },
                        onGuideClick = { openFullscreenGuide() },
                        pictureLabel = stringResource(
                            when (livePictureMode) {
                                LivePictureMode.Fit -> R.string.live_picture_fit
                                LivePictureMode.Fill -> R.string.live_picture_fill
                                LivePictureMode.Stretch -> R.string.live_picture_stretch
                            }
                        ),
                        onPictureClick = {
                            livePictureMode = livePictureMode.next()
                            LivePlayerPrefs.savePictureMode(context, livePictureMode)
                        },
                        sleepLabel = if (liveSleepMinutes == 0) stringResource(R.string.live_sleep_off)
                            else stringResource(R.string.live_sleep_minutes, liveSleepMinutes),
                        sleepActive = liveSleepMinutes != 0,
                        // Forward only means something inside a recording; live is already at the edge.
                        forwardEnabled = playingCatchupProgram != null,
                        seekable = livePlayerSeekable(
                            catchup = playingCatchupProgram != null,
                            canReplayNow = currentNowNext?.now?.let {
                                IptvGuideHistory.canReplay(playingChannel?.source, it, System.currentTimeMillis())
                            } == true,
                            playerSeekable = exoPlayer.isCurrentMediaItemSeekable,
                            playerDurationMs = exoPlayer.duration,
                        ),
                        onSleepClick = {
                            liveSleepMinutes = nextSleepStep(liveSleepMinutes)
                            liveSleepAtMs = if (liveSleepMinutes == 0) null
                                else System.currentTimeMillis() + liveSleepMinutes * 60_000L
                        },
                        onSubtitlesClick = { subtitlePickerOpen = true }
                            .takeIf {
                                withAiSubtitlesOption(
                                    liveSubtitleOptions(liveTracks, ""), "", "",
                                    aiAvailable = liveAiSubsSettings.enabled, aiSelected = false,
                                ).size > 1
                            },
                        // Always there once the stream has audio: the list also holds night audio.
                        onAudioClick = { audioPickerOpen = true }
                            .takeIf { liveAudioOptions(liveTracks).isNotEmpty() },
                        onOpenVariants = playingChannel?.takeIf { playingCatchupProgram == null }?.let { channel ->
                            {
                                sourcesLoading = true
                                sourcesFailed = false
                                sourcesVariants = emptyList()
                                sourcesChannel = channel
                            }
                        },
                        onPlayPauseClick = {
                            if (playingCatchupProgram != null) {
                                toggleCatchupPlayback()
                            } else {
                                if (exoPlayer.playWhenReady) {
                                    exoPlayer.pause()
                                    playerPlayWhenReady = false
                                } else {
                                    exoPlayer.playWhenReady = true
                                    exoPlayer.play()
                                    playerPlayWhenReady = true
                                }
                                hudPokeSignal++
                            }
                        },
                        onRewindClick = rewind@{
                            if (catchupScrubber.nudgeProgramme(playingCatchupProgram, -1, playerPositionMs)) {
                                hudPokeSignal++
                                return@rewind
                            }
                            if (playingCatchupProgram == null && liveTimeshift.isActive) {
                                liveTimeshift.seekBy(-LiveTimeshift.SEEK_STEP_MS)
                                hudPokeSignal++
                                return@rewind
                            }
                            val currentElapsed = programmePlaybackPosition(playingCatchupProgram != null,
                                playerPositionMs, currentNowNext?.now, System.currentTimeMillis())
                            seekToPosition((currentElapsed - 10_000L).coerceAtLeast(0L))
                        },
                        onFastForwardClick = forward@{
                            if (catchupScrubber.nudgeProgramme(playingCatchupProgram, 1, playerPositionMs)) {
                                hudPokeSignal++
                                return@forward
                            }
                            if (playingCatchupProgram == null && liveTimeshift.isActive) {
                                liveTimeshift.seekBy(LiveTimeshift.SEEK_STEP_MS)
                                hudPokeSignal++
                                return@forward
                            }
                            val currentElapsed = programmePlaybackPosition(playingCatchupProgram != null,
                                playerPositionMs, currentNowNext?.now, System.currentTimeMillis())
                            seekToPosition(currentElapsed + 10_000L)
                        },
                        // Same zap as CH-/CH+: stays in fullscreen (selectChannel tuned a
                        // different channel in the mini player and dropped out of it).
                        onPreviousCatchupClick = {
                            zap(-1)
                            hudPokeSignal++
                        },
                        onNextCatchupClick = {
                            zap(1)
                            hudPokeSignal++
                        },
                        onReplayClick = {
                            val nowProgram = currentNowNext?.now
                            if (playingCatchupProgram != null || (nowProgram != null &&
                                    IptvGuideHistory.canReplay(playingChannel?.source, nowProgram, System.currentTimeMillis()))) {
                                seekToPosition(0L)
                            } else {
                                val preparedStream = lastPreparedStreamUrl
                                if (liveRetuneOnSelect) {
                                    // After a dismissed Busy, only the tune asks the panel before opening.
                                    liveRetuneSignal++
                                } else if (preparedStream != null) {
                                    val replayStream = { target: IptvPlaybackTarget ->
                                        prepareStream(
                                            stream = target.url,
                                            isHls = target.isHls,
                                            headers = lastPreparedHeaders,
                                            resetRetry = true,
                                            drmInfo = playingChannel?.source?.drmInfo,
                                            forcePrepare = true,
                                            resolvedMimeType = target.mimeType ?: lastPreparedMimeType,
                                        )
                                    }
                                    val replayTarget = IptvPlaybackTarget(preparedStream, lastPreparedIsHls)
                                    val replayChannel = playingChannel?.source
                                    val replayChannelId = playingChannelId
                                    liveStreamGate.reopen(
                                        coroutineScope,
                                        stillCurrent = { playingChannelId == replayChannelId },
                                        open = {
                                            // A Stalker link is temporary, so Replay asks the portal for a new one.
                                            val target = if (replayChannel?.id?.startsWith("stalker:") == true) {
                                                runCatching { viewModel.resolvePlayableStreamUrl(replayChannel, null, forceRefresh = true, catchupAttempt = 0) }
                                                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                                    .getOrDefault(replayTarget)
                                            } else {
                                                replayTarget
                                            }
                                            if (playingChannelId == replayChannelId) replayStream(target)
                                        },
                                        openNow = { replayStream(replayTarget) },
                                    )
                                }
                                hudPokeSignal++
                            }
                        },
                        onGoLiveClick = {
                            if (playingCatchupProgram != null) returnCatchupToLive() else liveTimeshift.goLive()
                            hudPokeSignal++
                        },
                        onSeekToPosition = { targetMs ->
                            seekToPosition(targetMs)
                        },
                        onScrub = if (playingCatchupProgram != null) { direction, repeat ->
                            if (catchupScrubber.nudgeProgramme(playingCatchupProgram, direction, playerPositionMs, repeat)) hudPokeSignal++
                        } else null,
                        onScrubCommit = catchupScrubber::commitNow,
                        scrubPreviewMs = catchupScrubber.targetMs,
                        onOpenQuickZap = {
                            quickZapOpen = true
                            isHudVisible = false
                        },
                        onVisibilityChanged = { visible ->
                            isHudVisible = visible
                            if (!visible) hudEngaged = false
                        },
                        hideSignal = hudHideSignal,
                        refocusSignal = hudRefocusSignal,
                        timeshift = liveTimeshift.takeIf { playingCatchupProgram == null },
                        // On a remote the controls wait for OK; on a touch device
                        // a tap is the only way to reach them, so they stay part
                        // of what a tap brings up, exactly as before.
                        showControls = isTouchDevice || hudEngaged,
                        modifier = Modifier,
                    )
                }
                FullscreenGuideOverlay(
                    visible = isFullScreen && fullscreenGuideOpen,
                    channel = (guideChannel ?: playingChannel)?.let {
                        it.copy(quality = it.displayQuality(playbackQuality)).numberedAsIn(selectedCategoryId, filteredChannels)
                    },
                    guide = fullscreenGuide,
                    selectedProgram = playingCatchupProgram,
                    clockTickMillis = guideClockMillis,
                    isTouchDevice = isTouchDevice,
                    onProgramInfo = { program ->
                        (guideChannel ?: playingChannel)?.let { programmeInfo = ProgramActionData(it, program) }
                    },
                    onDismiss = {
                        fullscreenGuideOpen = false
                        if (guideOpenedFromQuickZap) {
                            guideOpenedFromQuickZap = false
                            quickZapOpen = true
                        } else {
                            hudPokeSignal++
                        }
                    },
                    onProgramSelect = { program ->
                        val target = guideChannel ?: playingChannel
                        guideOpenedFromQuickZap = false
                        if (program != null && target != null) {
                            when {
                                program.endUtcMillis <= guideClockMillis ->
                                    playProgramInFullscreen(program, target)
                                program.isLive(guideClockMillis) && isSamePlayingChannel(target) && state.epgVodActionsEnabled ->
                                    resolveVodOrPlayFullscreen(target, program)
                                program.isLive(guideClockMillis) && isSamePlayingChannel(target) ->
                                    playProgramInFullscreen(null, target)
                                program.isLive(guideClockMillis) -> {
                                    // First selection of another live channel follows the same
                                    // guide contract: tune it in the mini-player.
                                    fullscreenGuideOpen = false
                                    isFullScreen = false
                                    playProgramInMini(target, null)
                                }
                            }
                        }
                    },
                    onLeftClick = {
                        fullscreenGuideOpen = false
                        quickZapOpen = true
                    },
                    modifier = Modifier,
                )
                QuickZapOverlay(
                    visible = isFullScreen && quickZapOpen,
                    currentChannel = playingChannel,
                    channels = filteredChannels,
                    nowNextMap = actionGuideNowNext,
                    categoriesTree = visibleEnrichedState.value.tree,
                    selectedCategoryId = selectedCategoryId,
                    onCategorySelected = { selectedCategoryId = it },
                    onDismiss = {
                        // Back from the list goes straight back to plain
                        // fullscreen — no HUD in the way.
                        quickZapOpen = false
                    },
                    onChannelSelect = { channel ->
                        playingChannelId = channel.id
                        focusedChannelId = channel.id
                        epgPrefetchAnchorId = channel.id
                        playingCatchupProgram = null
                        catchupPlaybackOffsetMs = 0L
                        quickZapOpen = false
                        rememberedChannelByCategory[categoryScope] = channel.id
                        hudPokeSignal++
                    },
                    onRightClick = { channel ->
                        openFullscreenGuide(channel, fromQuickZap = true)
                    },
                    onHighlightChanged = { channel -> epgPrefetchAnchorId = channel.id },
                )
            }
        }

            LaunchedEffect(isFullScreen, fullscreenGuideOpen, quickZapOpen, playingCatchupProgram, subtitlePickerOpen, audioPickerOpen) {
                if (isFullScreen && !fullscreenGuideOpen && !quickZapOpen && !subtitlePickerOpen && !audioPickerOpen) {
                    delay(50L)
                    // With the controls engaged the HUD places focus in its button row (it sits
                    // inside this box, so the keys above still reach it); taking focus back here
                    // left the row on screen but unreachable with left/right.
                    if (!hudEngaged || isTouchDevice) runCatching { fsFocus.requestFocus() }
                }
            }
        }

        // Top bar only shows when NOT in full-screen playback.
        // Fade with the fullscreen progress so it doesn't pop in/out — looks
        // natural next to the grow animation below.
        LiveTvRenderBoundary {
            if (showTopBar && fsProgress < 1f) {
            Box(modifier = Modifier.graphicsLayer { alpha = 1f - fsProgress }) {
                AppTopBar(
                    selectedItem = SidebarItem.TV,
                    isFocused = focusZone == LiveTvFocusZone.TOPBAR,
                    focusedIndex = if (focusZone == LiveTvFocusZone.TOPBAR) topBarFocusIndex else -1,
                    profile = currentProfile,
                    profileCount = 1,
                    reveal = topBarReveal,
                    modifier = Modifier.focusRequester(topBarFocusRequester)
                        .focusable(enabled = focusZone == LiveTvFocusZone.TOPBAR),
                )
                LaunchedEffect(focusZone) {
                    if (focusZone == LiveTvFocusZone.TOPBAR) topBarFocusRequester.requestFocus()
                }
            }
        }

        AnimatedVisibility(
            visible = searchOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            SearchOverlay(
                channels = allDisplayChannels,
                nowNext = effectiveGuideNowNext,
                searchProvider = { query ->
                    viewModel.iptvRepository
                        .pagedSearchChannels(query, limit = 200)
                        .asSequence()
                        .filterNot { channel -> isAdultGroup(channel.group, channel.name) }
                        .filterNot { channel ->
                            val playlistId = StalkerPortalSupport.playlistIdFromChannelId(channel.id)
                            val groupKey = com.arflix.tv.data.model.PlaylistGroupKey
                                .build(playlistId, channel.group.ifBlank { "Ungrouped" })
                            groupKey in hiddenGroupSet
                        }
                        .filterNot { channel -> isRestrictedPlaylistGroup(channel, restrictedGroupSet) }
                        .mapIndexed { index, channel -> channel.enrichForFastStartup(index + 1) }
                        .toList()
                },
                onDismiss = { searchOpen = false },
                onPick = { channel ->
                    retainedPlayingChannel = channel
                    selectedCategoryId = bestCategoryIdForChannel(channel, visibleEnrichedState.value.tree)
                    playingChannelId = channel.id
                    focusedChannelId = channel.id
                    epgPrefetchAnchorId = channel.id
                    playingCatchupProgram = null
                    catchupPlaybackOffsetMs = 0L
                    searchOpen = false
                    if (isTouchDevice) {
                        sportsSelected = false
                        currentMode = LiveTvStartup.LiveTvMode.Guide
                    }
                    if (!useTouchRail) categoryDrawerOpen = false
                    focusChannelList(channel.id)
                },
            )
        }

        // Own composable lambda: keeps LiveTvScreen() under the JVM 64 KB method limit.
        LiveTvRenderBoundary(liveGroupNames) {
            LiveNightAudioEffect(exoPlayer, liveNightAudio)
            val liveDubTarget = LiveDubTarget(playingChannelId, playingCatchupProgram?.startUtcMillis)
            liveDubbing.Follow(
                player = exoPlayer,
                playing = liveDubTarget,
                isWatched = playbackForeground && !sportsHiddenPlayback,
                channelName = playingChannel?.name,
                programme = playingCatchupProgram ?: currentNowNext?.now,
                menuOpen = audioPickerOpen,
                load = viewModel::liveDubbingSetups,
                restart = { liveAiRestartRequest++ },
            )
            if (!searchOpen && isFullScreen && subtitlePickerOpen) {
                LiveTrackPickerOverlay(
                    title = stringResource(R.string.live_subtitles),
                    icon = Icons.Filled.Subtitles,
                    channelName = playingChannel?.name.orEmpty(),
                    options = withAiSubtitlesOption(
                        liveSubtitleOptions(liveTracks, stringResource(R.string.live_subtitles_off)),
                        offLabel = stringResource(R.string.live_subtitles_off),
                        aiLabel = stringResource(R.string.live_ai_subtitles),
                        aiAvailable = liveAiSubsSettings.enabled,
                        aiSelected = liveAiSubsOn,
                    ),
                    onDismiss = {
                        subtitlePickerOpen = false
                        returnToHudControls()
                    },
                    onPick = { key ->
                        if (key == LIVE_SUBTITLES_AI) {
                            // AI subtitles replace the stream's own (which keep feeding them, hidden);
                            // remembered per channel.
                            playingChannelId?.let {
                                liveAiSubsChoices[it] = true
                                liveSubtitleChoices.remove(it)
                            }
                        } else {
                            playingChannelId?.let {
                                liveAiSubsChoices[it] = false
                                liveSubtitleChoices[it] = key
                            }
                            applyLiveSubtitleChoice(exoPlayer, key)
                        }
                    },
                )
            }

            if (!searchOpen && isFullScreen && audioPickerOpen) {
                LiveTrackPickerOverlay(
                    title = stringResource(R.string.live_audio),
                    icon = Icons.Filled.Audiotrack,
                    channelName = playingChannel?.name.orEmpty(),
                    options = withNightAudioOption(
                        liveDubbing.options(liveAudioOptions(liveTracks), liveTracks),
                        stringResource(R.string.live_night_audio),
                        liveNightAudio,
                    ),
                    onDismiss = {
                        audioPickerOpen = false
                        returnToHudControls()
                    },
                    onPick = pick@{ key ->
                        if (key == LIVE_AUDIO_NIGHT) {
                            liveNightAudio = !liveNightAudio
                            viewModel.saveNightAudio(liveNightAudio)
                            return@pick
                        }
                        if (liveDubbing.pick(key, exoPlayer, liveDubTarget) { liveAiRestartRequest++ }) return@pick
                        playingChannelId?.let { liveAudioChoices[it] = key }
                        LivePlayerPrefs.saveAudioChoices(context, liveAudioChoices.toMap())
                        applyLiveAudioChoice(exoPlayer, key)
                    },
                )
            }

            if (!searchOpen) {
                FullscreenSourcesOverlay(
                    visible = isFullScreen && sourcesChannel != null,
                    isLoading = sourcesLoading,
                    failed = sourcesFailed,
                    currentChannel = sourcesChannel,
                    variants = sourcesVariants,
                    sourceNames = if (providerFilters.size > 2) providerFilters.associate { it.id to it.label } else emptyMap(),
                    onPick = { variant ->
                        sourcesChannel = null
                        if (variant.id != playingChannelId) {
                            retainedPlayingChannel = variant
                            playingChannelId = variant.id
                            epgPrefetchAnchorId = variant.id
                            playingCatchupProgram = null
                            catchupPlaybackOffsetMs = 0L
                        }
                        hudPokeSignal++
                    },
                    onDismiss = {
                        sourcesChannel = null
                        hudPokeSignal++
                    }
                )
                val pickerChannel = variantPickerChannel
                VariantPickerOverlay(
                    channel = pickerChannel,
                    variants = pickerChannel?.let { variantGroups[variantGroupKey(it)] }.orEmpty(),
                    onDismiss = { variantPickerChannel = null },
                    onPick = { playVariant(it) },
                )
            }

            guideFixChannel?.let { channel ->
                val allChannels = visibleEnrichedState.value.all
                val sourceNames = remember(state.config) {
                    state.config.playlists.associate { it.id to it.name } +
                        state.config.stalkerPortals.associate { it.id to it.name.ifBlank { it.id } }
                }
                // Read once per opening: what is on now is a hint, and following every guide
                // update would re-rank a list the user is moving through.
                val candidates = remember(channel.id, allChannels) {
                    val nowMs = System.currentTimeMillis()
                    allChannels.asSequence()
                        .filter { it.id != channel.id }
                        .map { candidate ->
                            GuideSourceOption(
                                channelId = candidate.id,
                                name = candidate.name,
                                playlistName = sourceNames[com.arflix.tv.data.repository.guidePlaylistIdOf(candidate.id)],
                                nowTitle = actionGuideNowNext[candidate.id]?.atTime(nowMs)?.now?.title,
                            )
                        }
                        .toList()
                }
                val currentSource = guideFixes.sources[channel.id]
                val guideChannelId = guideFixes.guideChannelOf(channel.id)
                val offsetPlaylistId = com.arflix.tv.data.repository.guidePlaylistIdOf(guideChannelId ?: channel.id)
                GuideFixDialog(
                    channelName = channel.name,
                    currentSourceId = currentSource,
                    currentSourceName = currentSource?.let { id -> allChannels.firstOrNull { it.id == id }?.name },
                    offsetPlaylistName = sourceNames[offsetPlaylistId]?.takeIf { guideChannelId != null },
                    offsetMinutes = guideFixes.offsetMinutes[offsetPlaylistId] ?: 0,
                    candidates = candidates,
                    onPickSource = { sourceId ->
                        guideFixChannel = null
                        viewModel.setGuideSource(channel.id, sourceId)
                    },
                    onOffsetChange = { minutes ->
                        viewModel.setGuideOffset(offsetPlaylistId, minutes)
                    },
                    onDismiss = { guideFixChannel = null },
                )
            }
        }

        channelMenu?.let { menu ->
            if (channelMenuActions.isNotEmpty()) {
                ChannelContextMenu(
                    state = menu,
                    actions = channelMenuActions,
                    onDismiss = { channelMenu = null },
                    onFocusedIndexChange = { index ->
                        channelMenu = menu.copy(
                            focusedIndex = index.coerceIn(0, channelMenuActions.lastIndex)
                        )
                    },
                    onAction = { index -> channelMenuActions.getOrNull(index)?.onClick?.invoke() },
                )
            }
        }

        ChannelNumberOverlay(
            buffer = channelNumberBuffer,
            matchCount = channelNumberMatches.size,
            exactChannelName = channelNumberExactName,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = contentTopPadding + 24.dp, end = 32.dp),
        )

        liveAccountBusy?.let { busy ->
            // Composed with the panel so it is the newest callback, which is the one the dispatcher calls.
            BackHandler { dismissAccountBusy() }
            LiveAccountBusyPanel(
                busy = busy,
                onRetry = retryAfterAccountBusy,
                onPlayAnyway = playAnywayAfterAccountBusy,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        LaunchedEffect(isFullScreen) {
            if (!isFullScreen && multiviewReturnPending) {
                multiviewReturnPending = false
                if (multiviewTiles.isNotEmpty()) multiviewOpen = true
            }
        }
        if (multiviewOpen && !isFullScreen) {
            val multiviewGuide = rememberUpdatedState(effectiveGuideNowNext)
            val multiviewCatalog = if (sportsSelected) null else remember(state.snapshot.favoriteChannels, allDisplayChannels, filteredChannels) {
                MultiviewChannelCatalog(allDisplayChannels, state.snapshot.favoriteChannels, filteredChannels,
                    nowTitle = { id -> multiviewGuide.value[id]?.atTime(System.currentTimeMillis())?.now?.title })
            }
            val multiviewCandidates = remember(sportsSelected, sportsDisplayEvents, sportsChannelMemory, guideClockMillis) {
                if (!sportsSelected) emptyList()
                else sportsDisplayEvents.filter { it.isOnAir(guideClockMillis) }.mapNotNull { event ->
                    val channels = (event.availableChannels(guideClockMillis) + event.possibleChannels)
                        .distinctBy { it.id }.withRememberedFirst(sportsChannelMemory, event.channelMemoryKeys())
                    sportsMultiviewTile(event, channels, guideClockMillis)
                }
            }
            MultiviewOverlay(
                tiles = multiviewTiles,
                capacity = multiviewCapacity,
                candidates = multiviewCandidates,
                resolve = { channel -> viewModel.resolvePlayableStreamUrl(channel) },
                policyFor = viewModel.iptvRepository::streamPolicyFor,
                onAdd = { tile -> (multiviewTiles.adding(tile, multiviewCapacity) as? MultiviewAddResult.Added)?.let { multiviewTiles = it.tiles } },
                onReplace = { index, tile ->
                    multiviewTiles = multiviewTiles.mapIndexed { i, old -> if (i == index) tile else old }.distinctBy { it.key }
                },
                onRemove = { index ->
                    multiviewTiles = multiviewTiles.filterIndexed { i, _ -> i != index }
                    if (multiviewTiles.isEmpty()) multiviewOpen = false
                },
                onFullscreen = { tile ->
                    multiviewOpen = false
                    multiviewReturnPending = true
                    val fullscreen = tile.channel.enrich(0)
                    // An add-on stream is in no playlist, so the player keeps it as the playing channel.
                    if (tile.channel.id.startsWith("sports-addon:")) retainedPlayingChannel = fullscreen
                    playLiveFullscreen(fullscreen)
                },
                onClose = { multiviewOpen = false },
                channelCatalog = multiviewCatalog,
                resolveAddon = viewModel.sportsAddons::resolve,
            )
        }
        if (recordingsOpen) RecordingsDialog(onDismiss = { recordingsOpen = false })

        PlaybackDiagnosticBanner(
            diagnostic = playbackDiagnostic,
            keepFailure = isFullScreen && !isHudVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isFullScreen) 72.dp else 24.dp),
        )

        LiveSourceWarningBanner(
            epgWarning = currentUiState.epgWarning,
            unreachableSources = viewModel.iptvRepository.unreachableSources,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = contentTopPadding + 12.dp),
        )

        if (programActionLookupInProgress) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xE61A1A1A), RoundedCornerShape(8.dp))
                    .padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = Pink,
                    strokeWidth = 3.dp,
                )
            }
        }

        // Own composable lambda: keeps LiveTvScreen() under the JVM 64 KB method limit.
        LiveTvRenderBoundary(liveGroupNames) {
            ChannelEditDialogs(edit = viewModel::editChannels)
            val actionData = programActionDialog
            if (actionData != null) {
                val program = actionData.program
                val channel = actionData.channel
                val isNow = program.isLive(guideClockMillis)
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { programActionDialog = null },
                    modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
                    title = {
                        androidx.tv.material3.Text(
                            text = program.title,
                            style = ArflixTypography.cardTitle,
                            color = Color.White,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            androidx.tv.material3.Text(
                                text = channel.name,
                                style = ArflixTypography.caption,
                                color = TextSecondary,
                            )
                            androidx.tv.material3.Text(
                                text = "${formatClock(program.startUtcMillis)} - ${formatClock(program.endUtcMillis)}",
                                style = ArflixTypography.body,
                                color = TextSecondary,
                            )
                            if (isNow) {
                                Badge(stringResource(R.string.live_badge_live), Color.White, LiveColors.LiveRed)
                            }
                        }
                    },
                    confirmButton = {
                        val vodMatch = programActionVodMatch
                        if (vodMatch != null) {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    invalidateProgramActionLookup()
                                    onNavigateToDetails(vodMatch.mediaType, vodMatch.id)
                                },
                            ) {
                                androidx.tv.material3.Text(
                                    text = stringResource(R.string.epg_search_sources),
                                    style = ArflixTypography.button,
                                    color = Pink,
                                )
                            }
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                programActionDialog = null
                                when (epgDialogWatchLiveAction()) {
                                    EpgInteractionAction.PlayLiveFullscreen -> playLiveFullscreen(channel)
                                    else -> Unit
                                }
                            },
                        ) {
                            androidx.tv.material3.Text(
                                text = stringResource(R.string.epg_watch_live),
                                style = ArflixTypography.button,
                                color = Color.White,
                            )
                        }
                    },
                    containerColor = BackgroundElevated,
                    tonalElevation = 8.dp,
                )
            }

            val infoData = programmeInfo
            if (infoData != null) {
                val infoProgram = infoData.program
                val infoChannel = infoData.channel
                val reminderId = programmeReminderId(infoChannel.id, infoProgram)
                val reminded = sportsReminders.any { it.eventId == reminderId && !it.dismissed }
                ProgrammeInfoDialog(
                    channelName = infoChannel.name,
                    program = infoProgram,
                    nowMillis = guideClockMillis,
                    timeRange = "${formatClock(infoProgram.startUtcMillis)} - ${formatClock(infoProgram.endUtcMillis)}",
                    reminded = reminded,
                    canRemind = infoProgram.startUtcMillis > guideClockMillis,
                    onToggleReminder = {
                        val reminder = programmeReminder(listOf(infoChannel.id), infoProgram)
                        if (reminder != null) {
                            coroutineScope.launch {
                                viewModel.sportsPreferences.updateReminders { it.withProgrammeReminder(reminder, !reminded) }
                            }
                        }
                        programmeInfo = null
                    },
                    onWatchChannel = {
                        programmeInfo = null
                        playLiveFullscreen(infoChannel)
                    },
                    onDismiss = { programmeInfo = null },
                )
            }

            val lockedAction = pendingLockedGroupAction
            if (lockedAction != null) {
                PinEntryDialog(
                    title = stringResource(R.string.live_group_enter_pin),
                    onPinConfirmed = { enteredPin ->
                        if (PinUtil.verifyPin(enteredPin, currentProfile?.pin)) {
                            pendingLockedGroupAction = null
                            lockedGroupPinError = ""
                            when (lockedAction) {
                                is LockedGroupPinAction.OpenCategory -> {
                                    unlockedGroupKeys = unlockedGroupKeys + lockedAction.groupKey
                                    enterSelectedCategory(lockedAction.categoryId)
                                }
                                is LockedGroupPinAction.ToggleLock -> {
                                    val key = PlaylistGroupKey.build(lockedAction.playlistId, lockedAction.groupName)
                                    unlockedGroupKeys = unlockedGroupKeys - key
                                    viewModel.toggleLockedGroup(lockedAction.playlistId, lockedAction.groupName)
                                }
                            }
                        } else {
                            lockedGroupPinError = context.getString(R.string.live_group_pin_incorrect)
                        }
                    },
                    onDismiss = {
                        pendingLockedGroupAction = null
                        lockedGroupPinError = ""
                    },
                    pinError = lockedGroupPinError,
                    storedPin = currentProfile?.pin,
                )
            }

                if (showMissingProfilePinDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showMissingProfilePinDialog = false },
                    modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
                    title = {
                        androidx.tv.material3.Text(
                            text = stringResource(R.string.live_group_pin_required_title),
                            color = Color.White,
                        )
                    },
                    text = {
                        androidx.tv.material3.Text(
                            text = stringResource(R.string.live_group_pin_required_message),
                            color = TextSecondary,
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                showMissingProfilePinDialog = false
                                onNavigateToSettings()
                            },
                        ) {
                            androidx.tv.material3.Text(
                                text = stringResource(R.string.settings),
                                color = Pink,
                            )
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = { showMissingProfilePinDialog = false },
                        ) {
                            androidx.tv.material3.Text(
                                text = stringResource(R.string.cancel),
                                color = TextSecondary,
                            )
                        }
                    },
                    containerColor = BackgroundElevated,
                )
                }
        }
        }
        LiveLongBackRegistration(
            gesture = longBack,
            armed = !isTouchDevice && playingChannel != null && !searchOpen && channelMenu == null &&
                    variantPickerChannel == null && !fullscreenGuideOpen && !quickZapOpen &&
                    !multiviewOpen && liveAccountBusy == null && guideFixChannel == null &&
                    sourcesChannel == null && !subtitlePickerOpen &&
                    currentMode != LiveTvStartup.LiveTvMode.GroupHome &&
                    (isFullScreen || !sportsSelected),
            onLongPress = {
                if (isFullScreen) {
                    // Straight to the mini-player, also when Home launched the channel.
                    returnToCallerOnFullscreenExit = false
                    hudEngaged = false
                    exitFullScreenPlayback()
                } else {
                    openFullScreenPlayer()
                }
            },
        )
    }
}

/** State bundle of the enriched channel list + category tree. */
data class EnrichedChannels(
    val all: List<EnrichedChannel>,
    val tree: LiveCategoryTree,
    val index: LiveCategoryIndex = LiveCategoryIndex.Empty,
) {
    companion object {
        val Empty = EnrichedChannels(
            all = emptyList(),
            tree = LiveCategoryTree(
                top = emptyList(),
                global = LiveSection("global", "GLOBAL", emptyList()),
                countries = LiveSection("countries", "COUNTRIES", emptyList()),
                adult = LiveSection("adult", "ADULT", emptyList()),
            ),
        )
    }
}

private fun LiveCategoryTree.countForCategory(categoryId: String): Int? {
    fun Sequence<LiveCategory>.findCount(): Int? {
        for (category in this) {
            if (category.id == categoryId) return category.count
            val childCount = category.children.asSequence().findCount()
            if (childCount != null) return childCount
        }
        return null
    }
    return sequenceOf(
        top.asSequence(),
        global.categories.asSequence(),
        countries.categories.asSequence(),
        adult.categories.asSequence(),
        hidden.categories.asSequence(),
    ).flatten().findCount()
}

private val IptvGroupPipeSpacingRegex = Regex("""\s*\|\s*""")
private val IptvGroupWhitespaceRegex = Regex("""\s+""")

private fun looseIptvGroupKey(group: String?): String {
    return group.orEmpty()
        .trim()
        .replaceLiteral(IptvGroupPipeSpacingRegex, "|")
        .replaceLiteral(IptvGroupWhitespaceRegex, " ")
        .lowercase()
}

private fun compactIptvGroupKey(group: String?): String {
    return group.orEmpty()
        .lowercase()
        .filter { it.isLetterOrDigit() }
}

private fun classifyPlaybackError(error: PlaybackException): String {
    if (isIptvProviderRequestPaused(error)) return uiText("The provider asked for a pause. Wait a moment before trying again.", R.string.live_fail_paused)
    httpResponseCode(error)?.let { return uiText("The provider answered with HTTP %1\$d", R.string.live_fail_http, it) }
    val name = error.errorCodeName.lowercase()
    return when {
        "timeout" in name -> uiText("The connection timed out", R.string.live_fail_timeout)
        "network" in name || "io" in name -> uiText("Network or provider error", R.string.live_fail_network)
        "parser" in name || "manifest" in name -> uiText("Problem with the stream format", R.string.live_fail_format)
        "decoder" in name || "audio" in name || "video" in name -> uiText("This device cannot decode the stream", R.string.live_fail_decoder)
        else -> uiText("The source did not start", R.string.live_fail_not_started)
    }
}

/** How often Live TV AI subtitles follow the player position (cue display, hold, look-ahead). */
private const val LIVE_AI_TICK_MS = 100L

internal fun buildLiveTvConfiguration(): MediaItem.LiveConfiguration =
    MediaItem.LiveConfiguration.Builder()
        // Respect the manifest's segment/hold-back timing. An arbitrary eight-second
        // offset can start too close to unpublished segments on ordinary IPTV HLS.
        .setMinPlaybackSpeed(1.0f).setMaxPlaybackSpeed(1.0f)
        .build()

internal data class LiveTvBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferMs: Int,
)

internal fun buildLiveTvBufferProfile(
    memoryClassMb: Int,
    isLowRamDevice: Boolean,
): LiveTvBufferProfile {
    // Live-TV-appropriate buffering. The previous profile (96-160MB target,
    // 120-150s max buffer) treated a live stream like a VOD download: ExoPlayer's
    // buffer chunks are Java-heap byte arrays, so on a 384MB-capped TV box the
    // player alone could consume most of the heap — measured at 306-341MB with
    // 0% free, OOM-crashing the Live TV page during navigation. Live playback
    // only ever needs a ~30s safety window; smaller targets also start channels
    // faster and stop the initial bandwidth burn that caused early buffering.
    val heapMb = memoryClassMb.coerceAtLeast(256)
    val constrained = isLowRamDevice || heapMb <= 384
    val targetMb = if (constrained) 32 else 48

    return LiveTvBufferProfile(
        minBufferMs = 15_000,
        maxBufferMs = 30_000,
        bufferForPlaybackMs = 1_000,
        bufferForPlaybackAfterRebufferMs = if (constrained) 2_500 else 3_000,
        targetBufferBytes = targetMb * 1024 * 1024,
        backBufferMs = 5_000,
    )
}

private fun httpResponseCode(error: PlaybackException): Int? {
    var cause: Throwable? = error
    while (cause != null) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        cause = cause.cause
    }
    return null
}

private fun redactPlaybackUrl(url: String): String {
    val withoutQuerySecrets = LiveTvScreenRegexes.QUERY_SECRETS
        .replace(url) { match -> "${match.groupValues[1]}***" }

    return LiveTvScreenRegexes.IPTV_URL_REDACT_REGEX
        .replace(withoutQuerySecrets) { match ->
            "${match.groupValues[1]}***/***${match.groupValues[4]}"
        }
        .take(260)
}

private tailrec fun Context.findActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

internal data class ProgramActionData(
    val channel: EnrichedChannel,
    val program: IptvProgram,
)

@Composable
fun FullscreenSourcesOverlay(
    visible: Boolean,
    isLoading: Boolean,
    failed: Boolean,
    currentChannel: EnrichedChannel?,
    variants: List<EnrichedChannel>,
    onPick: (EnrichedChannel) -> Unit,
    onDismiss: () -> Unit,
    /** Source (playlist/portal) id to name, when there is more than one source. */
    sourceNames: Map<String, String> = emptyMap(),
) {
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = visible
    if (!transition.currentState && !transition.targetState) return
    val touchDevice = LocalDeviceType.current.isTouchDevice()
    val hasAlternatives = !isLoading && !failed && variants.size > 1
    val selectedIndex = variants.indexOfFirst { it.id == currentChannel?.id }.coerceAtLeast(0)
    val targetKey = if (hasAlternatives) variants[selectedIndex].id else "cancel"
    val firstFocus = remember(targetKey) { FocusRequester() }
    var targetPlaced by remember(targetKey) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(targetKey, selectedIndex, visible) {
        if (visible && hasAlternatives) {
            // Always attach the selected row, even when fewer than three rows fit.
            listState.scrollToItem(selectedIndex)
        }
    }

    var targetFocused by remember(targetKey) { mutableStateOf(false) }
    LaunchedEffect(firstFocus, targetPlaced, touchDevice, visible) {
        if (visible && !touchDevice && targetPlaced) {
            // The dialog window can take a few frames to gain focus; retry until it sticks.
            repeat(20) {
                if (targetFocused) return@LaunchedEffect
                withFrameNanos { }
                runCatching { firstFocus.requestFocus() }
                kotlinx.coroutines.delay(50)
            }
        }
    }

    val initialFocus = Modifier.focusRequester(firstFocus)
        .onFocusChanged { if (it.hasFocus) targetFocused = true }
        .onGloballyPositioned { if (it.isAttached) targetPlaced = true }

    // Keep the player's remote handlers in a different focus window (D-Pad Case)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        AnimatedVisibility(
            visibleState = transition,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 },
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.CenterEnd
            ) {
                // Intercept taps outside the panel to close the dialog box on touchscreens
                Box(Modifier.matchParentSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } })

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(360.dp)
                        .background(Color(0xFF141414).copy(alpha = 0.98f))
                        .padding(horizontal = 24.dp, vertical = 32.dp)
                        .pointerInput(Unit) { detectTapGestures { } } // Blocks touches that pass through the panel
                ) {
                    androidx.tv.material3.Text(
                        text = stringResource(R.string.live_label_choose_source),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    androidx.tv.material3.Text(
                        text = currentChannel?.name ?: "",
                        color = Color.Gray,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )

                    if (isLoading) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color(0xFF5CE1E6))
                        }
                    } else if (failed) {
                        androidx.tv.material3.Text(stringResource(R.string.live_sources_failed), color = Color.White)
                    } else if (variants.isEmpty() || variants.size == 1) {
                        androidx.tv.material3.Text(
                            text = stringResource(R.string.live_sources_empty),
                            color = Color.LightGray,
                            fontSize = 14.sp
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        ) {
                            items(variants, key = { it.id }, contentType = { "LiveTvScreen.variants" }) { variant ->
                                val isSelected = variant.id == currentChannel?.id
                                var isFocused by remember { mutableStateOf(false) }

                                val containerBg = when {
                                    isFocused -> Color.White
                                    isSelected -> Color(0xFF5CE1E6).copy(alpha = 0.15f)
                                    else -> Color.Transparent
                                }
                                val textColor = when {
                                    isFocused -> Color.Black
                                    isSelected -> Color(0xFF5CE1E6)
                                    else -> Color.White
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(containerBg)
                                        .onFocusChanged { isFocused = it.isFocused }
                                        .then(if (variant.id == targetKey) initialFocus else Modifier)
                                        .clickable { onPick(variant) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    if (isSelected && !isFocused) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(16.dp)
                                                .background(Color(0xFF5CE1E6), RoundedCornerShape(50))
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }

                                    Column(verticalArrangement = Arrangement.Center) {
                                        androidx.tv.material3.Text(
                                            text = variant.name,
                                            color = textColor,
                                            fontSize = 15.sp,
                                            fontWeight = if (isSelected || isFocused) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        val groupName = variant.source.group.takeIf { it.isNotBlank() }
                                            ?: stringResource(R.string.live_cat_ungrouped)
                                        // Which source this copy comes from, so the user can see
                                        // and pick the provider (issue #1058).
                                        val sourceName = sourceNames[channelPlaylistId(variant.id)]?.takeIf { it.isNotBlank() }
                                        androidx.tv.material3.Text(
                                            text = if (sourceName != null) "$sourceName · $groupName" else groupName,
                                            color = if (isFocused) Color(0xFF616161) else Color(0xFF9E9E9E),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Invisible or “Cancel” button to capture focus if the list is empty
                    PlayerChipButton(
                        icon = Icons.Filled.Close,
                        label = stringResource(android.R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.padding(top = 16.dp).then(if (!hasAlternatives) initialFocus else Modifier),
                    )
                }
            }
        }
    }
}

private fun buildLiveIptvHttpClient(playbackConnections: com.arflix.tv.network.IptvPlaybackConnections): OkHttpClient =
    OkHttpClient.Builder()
        .addInterceptor(playbackConnections)
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .addInterceptor(IptvProviderRequestGuard.shared.preflightInterceptor(playback = true))
        .addNetworkInterceptor(IptvProviderRequestGuard.shared.playbackInterceptor())
        .dns(OkHttpProvider.dns)
        .connectTimeout(8, TimeUnit.SECONDS)
        // An idle live socket should fail, not freeze startup for five minutes.
        // No total call timeout: healthy continuous streams may run indefinitely.
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

private fun liveBaseRequestHeaders(): Map<String, String> = mapOf(
    "Accept" to "*/*",
    "Accept-Encoding" to "identity",
    "User-Agent" to OkHttpProvider.userAgentOr(IptvPlaybackUserAgent),
    "Connection" to "keep-alive"
)

private fun buildLiveDataSourceFactory(client: OkHttpClient, headers: Map<String, String>): OkHttpDataSource.Factory =
    OkHttpDataSource.Factory(client)
        .setUserAgent(OkHttpProvider.userAgentOr(IptvPlaybackUserAgent))
        .setDefaultRequestProperties(headers)

private fun buildLiveMediaSourceFactory(context: Context, dataSourceFactory: OkHttpDataSource.Factory): DefaultMediaSourceFactory =
    DefaultMediaSourceFactory(context, iptvExtractorsFactory())
        .setDataSourceFactory(dataSourceFactory)
        .setLoadErrorHandlingPolicy(IptvLoadErrorHandlingPolicy())

private fun liveBufferProfileFor(context: Context) = run {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    buildLiveTvBufferProfile(
        memoryClassMb = activityManager?.memoryClass ?: 384,
        isLowRamDevice = activityManager?.isLowRamDevice == true
    ).withSize(
        com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.live(context).value,
        com.arflix.tv.ui.screens.player.runtimeHeapMb(),
    )
}

private fun buildLiveLoadControl(profile: LiveTvBufferProfile, dubbing: LiveDubbing): SubtitleLookaheadLoadControl {
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            profile.minBufferMs,
            profile.maxBufferMs,
            profile.bufferForPlaybackMs,
            profile.bufferForPlaybackAfterRebufferMs
        )
        .setTargetBufferBytes(profile.targetBufferBytes)
        // MUST be false: with time-prioritised thresholds ExoPlayer keeps buffering
        // toward maxBufferMs even past targetBufferBytes. Buffer chunks live on the
        // Java heap, so a 4K live stream could allocate hundreds of MB — pinning the
        // 384MB-capped heap at 0% free. That caused OOM crashes while navigating the
        // Live TV page AND the heavy initial buffering (bandwidth burned prefetching
        // minutes of stream while GC stalls starved the player).
        .setPrioritizeTimeOverSizeThresholds(false)
        .setBackBuffer(profile.backBufferMs, true)
        .build()
    // Both hold playback back so that AI subtitles or a dub get audio ahead of time; no-ops until asked to.
    return SubtitleLookaheadLoadControl(dubbing.loadControl(loadControl, profile.targetBufferBytes))
}

private fun buildLiveExoPlayer(
    context: Context,
    mediaSourceFactory: DefaultMediaSourceFactory,
    loadControl: androidx.media3.exoplayer.LoadControl,
    dubbing: LiveDubbing,
): ExoPlayer = ExoPlayer.Builder(context, dubbing.renderers)
    .setMediaSourceFactory(mediaSourceFactory)
    .setLoadControl(loadControl)
    // A live stream whose buffer stops moving while buffering raises an error after
    // this long, which the retry below recovers, instead of a spinner for ten minutes.
    .setStuckBufferingDetectionTimeoutMs(LIVE_STUCK_BUFFERING_TIMEOUT_MS)
    // Same recovery when the picture and sound freeze while the player still says it plays.
    .setStuckPlayingDetectionTimeoutMs(LIVE_STUCK_PLAYING_TIMEOUT_MS)
    .build().apply {
        playWhenReady = true
        videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        com.arflix.tv.util.PlaybackReviewCredit.attach(this, context)
    }

/**
 * A 30 fps channel asks Android to run the whole screen at 30 Hz. In full screen that suits the
 * picture; as a small preview it halves the smoothness of the guide around it.
 */
@Composable
private fun LiveScreenRate(player: ExoPlayer, fullScreen: Boolean) {
    LaunchedEffect(player, fullScreen) {
        player.videoChangeFrameRateStrategy =
            if (fullScreen) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
    }
}

/** Timing marks (logcat LiveTvPerf): opening Live TV until the guide is drawn, and each zap. */
@Composable
private fun LiveTvPerfMarks(channelCount: Int, hasEpg: Boolean, playingChannelId: String?) {
    LaunchedEffect(Unit) { LiveTvPerf.screenEntered() }
    val hasChannels = channelCount > 0
    LaunchedEffect(hasChannels) {
        if (!hasChannels) return@LaunchedEffect
        LiveTvPerf.channelsReady(channelCount)
        withFrameNanos { }
        LiveTvPerf.guidePainted()
    }
    val epgReady = hasChannels && hasEpg
    LaunchedEffect(epgReady) {
        if (!epgReady) return@LaunchedEffect
        withFrameNanos { }
        LiveTvPerf.epgPainted()
    }
    LaunchedEffect(playingChannelId) { if (playingChannelId != null) LiveTvPerf.zapStarted(playingChannelId) }
}

/** The phone's group list: the chosen provider's groups, hidden ones removed, in the user's order. */
internal fun liveMobileGroupList(
    tree: LiveCategoryTree,
    playlistCategorySections: List<PlaylistCategorySection>,
    hiddenGroupSet: Set<String>,
    groupOrder: List<String>,
    selectedProviderId: String,
): List<LiveCategory> {
    val rawGroups = if (playlistCategorySections.isNotEmpty()) {
        if (selectedProviderId != "all") {
            val targetId = selectedProviderId.removePrefix("source:")
            playlistCategorySections
                .filter { it.id == selectedProviderId || it.id == targetId || it.id == "source:$selectedProviderId" }
                .flatMap { it.categories }
        } else {
            playlistCategorySections.flatMap { it.categories }
        }
    } else {
        val base = if (selectedProviderId != "all") {
            val targetId = selectedProviderId.removePrefix("source:")
            tree.global.categories.filter {
                it.playlistId == selectedProviderId || it.playlistId == targetId
            }
        } else {
            tree.global.categories.ifEmpty {
                tree.countries.categories
            }
        }
        base
    }

    val hiddenCategoryIds = tree.hidden.categories.mapTo(HashSet()) { it.id }

    val filtered = visibleMobileGroups(rawGroups, hiddenCategoryIds, hiddenGroupSet)

    return if (groupOrder.isEmpty()) {
        filtered
    } else {
        val orderMap = groupOrder.asSequence()
            .flatMap { rawOrder ->
                val trimmed = rawOrder.trim()
                val gName = com.arflix.tv.data.model.PlaylistGroupKey(trimmed).groupName
                sequenceOf(trimmed, playlistGroupLabel(gName))
            }
            .distinct()
            .withIndex()
            .associate { (index, key) -> key to index }

        filtered.sortedWith(
            compareBy<LiveCategory> { category ->
                val groupName = category.playlistGroupName ?: category.label
                val playlistId = category.playlistId.orEmpty()
                val compositeKey = if (playlistId.isNotBlank()) {
                    com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, groupName)
                } else null

                val label = playlistGroupLabel(groupName)
                (compositeKey?.let { orderMap[it] })
                    ?: orderMap[label]
                    ?: orderMap[category.label]
                    ?: Int.MAX_VALUE
            }
        )
    }
}

internal fun liveSelectedCategoryTotalCount(
    tree: LiveCategoryTree,
    selectedCategoryId: String,
    filteredCount: Int,
    lastKnownPagedTotal: Int,
    selectedProviderId: String,
    providerFilters: List<TvProviderFilter>,
    mergedCopyCount: Int,
): Int = when {
    isChannelListCategory(selectedCategoryId) -> filteredCount
    selectedCategoryId == "all" -> {
        val provCount = if (selectedProviderId != "all") {
            providerFilters.firstOrNull { it.id == selectedProviderId || it.id == selectedProviderId.removePrefix("source:") }?.count
        } else null
        provCount ?: (lastKnownPagedTotal.takeIf { it > 0 }
            ?: tree.countForCategory("all"))
                ?.let { (it - mergedCopyCount).coerceAtLeast(filteredCount) }
            ?: filteredCount
    }
    else -> tree.countForCategory(selectedCategoryId)
        ?.takeIf { it > 0 }
        ?: filteredCount
}

/** Which channels' guide to fetch first: favourites, then the rows around the selected one. */
internal fun liveEpgPrefetchIds(
    guideChannels: List<EnrichedChannel>,
    selectedCategoryId: String,
    epgAnchorChannelId: String?,
    selectedDisplayChannelId: String?,
    playingChannelId: String?,
    focusedChannelId: String?,
    favSet: Set<String>,
    filteredChannels: List<EnrichedChannel>,
    filteredChannelIndexById: Map<String, Int>,
    visibleChannelsById: Map<String, EnrichedChannel>,
    normalizedGuideStart: Int,
    shouldWindowGuide: Boolean,
): List<String> {
    val maxPrefetch = if (selectedCategoryId == "all") 96 else 180
    val visibleFirstRows = if (selectedCategoryId == "all") GuideVisibleFirstRowsAllChannels else GuideVisibleFirstRows
    val selectedSeedChannelId = epgAnchorChannelId ?: selectedDisplayChannelId ?: focusedChannelId ?: playingChannelId
    val anchorAbsoluteIndex = selectedSeedChannelId?.let(filteredChannelIndexById::get)
        ?: normalizedGuideStart
    val anchorWindowIndex = if (!shouldWindowGuide) {
        anchorAbsoluteIndex.takeIf { it in guideChannels.indices } ?: 0
    } else {
        (anchorAbsoluteIndex - normalizedGuideStart)
            .takeIf { it in guideChannels.indices }
            ?: 0
    }
    return buildList<String> {
        fun addChannel(channel: EnrichedChannel?) {
            val id = channel?.id ?: return
            if (!contains(id)) add(id)
        }
        fun addGuideFirst(index: Int) {
            val channel = guideChannels.getOrNull(index) ?: return
            if (channel.hasGuideIdentity()) addChannel(channel)
        }

        // Favorites are the user's explicit fast-start set. They should get
        // guide priority even when the current category is "All" or a large
        // provider group where favorites were prepended into the first window.
        filteredChannels
            .asSequence()
            .filter { it.id in favSet }
            .filter { it.id in visibleChannelsById }
            .take(24)
            .forEach(::addChannel)

        // First paint must target the selected/focused row plus the rows visible
        // below it. These may lack tvg-id but still have an Xtream stream
        // id that can return direct short/full EPG data.
        addChannel(selectedSeedChannelId?.let(visibleChannelsById::get))
        addChannel(guideChannels.getOrNull(anchorWindowIndex))
        var nearIndex = anchorWindowIndex + 1
        var nearCount = 0
        while (nearIndex < guideChannels.size && nearCount < visibleFirstRows && size < maxPrefetch) {
            addChannel(guideChannels[nearIndex])
            nearIndex++
            nearCount++
        }
        var nearBackIndex = anchorWindowIndex - 1
        var nearBackCount = 0
        while (nearBackIndex >= 0 && nearBackCount < 8 && size < maxPrefetch) {
            addChannel(guideChannels[nearBackIndex])
            nearBackIndex--
            nearBackCount++
        }

        var index = anchorWindowIndex + 1
        while (index < guideChannels.size && size < maxPrefetch) {
            addGuideFirst(index)
            index++
        }
        var backIndex = anchorWindowIndex - 1
        var backCount = 0
        while (backIndex >= 0 && backCount < 24 && size < maxPrefetch) {
            addGuideFirst(backIndex)
            backIndex--
            backCount++
        }
        index = 0
        while (index < guideChannels.size && size < maxPrefetch) {
            addGuideFirst(index)
            index++
        }
        index = 0
        while (index < guideChannels.size && size < maxPrefetch) {
            val channel = guideChannels[index]
            if (!channel.hasGuideIdentity()) {
                addChannel(channel)
            }
            index++
        }
    }
}

/** The rows the guide composes: all of them, or the window around the selection in a big group. */
internal fun liveGuideWindow(filteredChannels: List<EnrichedChannel>, shouldWindowGuide: Boolean, windowStart: Int, windowEnd: Int): List<EnrichedChannel> {
    if (!shouldWindowGuide) return filteredChannels
    val total = filteredChannels.size
    val start = windowStart.coerceIn(0, total)
    val end = windowEnd.coerceIn(start, total)
    return if (start >= end) emptyList() else filteredChannels.subList(start, end).toList()
}

internal fun liveVisibleChannelsById(base: Map<String, EnrichedChannel>, filteredChannels: List<EnrichedChannel>): Map<String, EnrichedChannel> {
    if (filteredChannels.all { it.id in base }) return base
    return LinkedHashMap<String, EnrichedChannel>(base.size + filteredChannels.size).apply {
        putAll(base)
        filteredChannels.forEach { channel -> put(channel.id, channel) }
    }
}

internal fun liveGuideIdentityKeys(channels: List<EnrichedChannel>) = channels.associate { channel ->
    channel.id to guideIdentityKeys(
        channel.source.epgId,
        channel.source.tvgName,
        channel.source.rawTitle,
        channel.source.name,
    )
}
