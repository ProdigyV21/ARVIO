package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.arflix.tv.data.repository.AddonLiveChannels
import com.arflix.tv.ui.screens.tv.TvViewModel
import kotlinx.coroutines.delay

/**
 * Add-on channels (Pengu and the like) ask their add-on for a stream when tuned, which takes
 * seconds. Once focus rests on a channel, ask ahead for it and its neighbours, so OK or a
 * zap starts at once. Also asks for the last, recent and favourite channels when Live TV opens.
 */
internal object AddonStreamPrefetch {
    /** Focus has to rest this long; scrolling past rows asks nothing. */
    const val FOCUS_DWELL_MS = 400L
    const val MAX_CHANNELS = 4

    /**
     * Rows to ask for, nearest first: the focused row, the rows below and above it, then the
     * playing channel's zap neighbours.
     */
    fun order(focusedIndex: Int?, playingIndex: Int?, size: Int): List<Int> {
        if (size <= 0) return emptyList()
        val out = LinkedHashSet<Int>()
        fun add(index: Int) {
            if (index in 0 until size && out.size < MAX_CHANNELS) out += index
        }
        focusedIndex?.let { add(it); add(it + 1); add(it - 1) }
        playingIndex?.let { add(it); add(it + 1); add(it - 1) }
        return out.toList()
    }
}

@Composable
internal fun AddonStreamPrefetchEffect(
    viewModel: TvViewModel,
    focusedChannelId: String?,
    playingChannelId: String?,
    channels: List<EnrichedChannel>,
    indexById: Map<String, Int>,
    channelsReady: Boolean,
) {
    LaunchedEffect(channelsReady) {
        if (channelsReady) viewModel.prefetchStartupAddonStreams()
    }
    val latestChannels by rememberUpdatedState(channels)
    val latestIndex by rememberUpdatedState(indexById)
    val hasAddonChannels = remember(channels) { channels.any { AddonLiveChannels.isAddonChannelId(it.source.id) } }
    LaunchedEffect(focusedChannelId, playingChannelId, hasAddonChannels) {
        if (!hasAddonChannels) return@LaunchedEffect
        delay(AddonStreamPrefetch.FOCUS_DWELL_MS)
        val list = latestChannels
        val index = latestIndex
        val picks = AddonStreamPrefetch.order(
            focusedIndex = focusedChannelId?.let(index::get),
            playingIndex = playingChannelId?.let(index::get),
            size = list.size,
        ).mapNotNull { list.getOrNull(it)?.source }
        if (picks.isNotEmpty()) viewModel.prefetchAddonStreams(picks)
    }
}
