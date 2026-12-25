package com.arflix.tv.ui.screens.player

import android.content.Context
import com.arflix.tv.ui.screens.tv.live.LiveTvBufferProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How much the player reads ahead. Auto sizes the buffer from the app's normal memory share;
 * Large and Maximum let it use more of the large heap the app is given, so big remuxes and
 * slow sources (Usenet, far-away servers) can build minutes of buffer, also while paused.
 */
enum class PlaybackBufferSize { Auto, Large, Maximum }

/** Per device, not per profile: the right size follows the box's memory, not the viewer. */
object PlaybackBufferPrefs {
    private const val FILE = "playback_buffer"
    private const val VOD = "vod"
    private const val LIVE = "live"
    private const val PARALLEL_HTTP = "parallel_http"

    private val vodState = MutableStateFlow(PlaybackBufferSize.Auto)
    private val liveState = MutableStateFlow(PlaybackBufferSize.Auto)
    private val parallelHttpState = MutableStateFlow(false)
    @Volatile private var loaded = false

    fun vod(context: Context): StateFlow<PlaybackBufferSize> { load(context); return vodState.asStateFlow() }
    fun live(context: Context): StateFlow<PlaybackBufferSize> { load(context); return liveState.asStateFlow() }
    fun parallelHttp(context: Context): StateFlow<Boolean> { load(context); return parallelHttpState.asStateFlow() }

    fun toggleParallelHttp(context: Context) {
        load(context)
        val enabled = !parallelHttpState.value
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(PARALLEL_HTTP, enabled).apply()
        parallelHttpState.value = enabled
    }

    /** Auto, Large, Maximum, then back to Auto. */
    fun cycleVod(context: Context) {
        load(context)
        val next = PlaybackBufferSize.entries[(vodState.value.ordinal + 1) % PlaybackBufferSize.entries.size]
        save(context, VOD, next)
        vodState.value = next
    }

    /** Live TV only needs a safety window, so it has Auto and Large. */
    fun cycleLive(context: Context) {
        load(context)
        val next = if (liveState.value == PlaybackBufferSize.Auto) PlaybackBufferSize.Large else PlaybackBufferSize.Auto
        save(context, LIVE, next)
        liveState.value = next
    }

    private fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            vodState.value = parse(prefs.getString(VOD, null))
            liveState.value = parse(prefs.getString(LIVE, null)).let { if (it == PlaybackBufferSize.Maximum) PlaybackBufferSize.Large else it }
            parallelHttpState.value = prefs.getBoolean(PARALLEL_HTTP, false)
            loaded = true
        }
    }

    private fun save(context: Context, key: String, size: PlaybackBufferSize) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(key, size.name).apply()
    }

    private fun parse(value: String?): PlaybackBufferSize =
        PlaybackBufferSize.entries.firstOrNull { it.name == value } ?: PlaybackBufferSize.Auto
}

private const val MB = 1024 * 1024

/**
 * Grows the automatic film/episode buffer to the chosen size. [largeHeapMb] is the heap the app
 * really gets (it asks for a large heap); the automatic profile only counts the normal share.
 * Byte limits stay in charge (time is not prioritised), so a 4K remux cannot run the heap out.
 */
internal fun PlaybackBufferProfile.withSize(size: PlaybackBufferSize, largeHeapMb: Int): PlaybackBufferProfile {
    if (size == PlaybackBufferSize.Auto) return this
    val heap = largeHeapMb.coerceAtLeast(128)
    // What the rest of the app (artwork, UI, subtitles, previews) keeps whatever is chosen.
    val reserveMb = maxOf(128, heap * 2 / 5)
    val roomMb = (heap - reserveMb).coerceAtLeast(32)
    val wantedMb = when (size) {
        PlaybackBufferSize.Large -> minOf(roomMb * 3 / 4, 384)
        else -> minOf(roomMb, 768)
    }
    val targetBytes = maxOf(targetBufferBytes, wantedMb * MB)
    return copy(
        minBufferMs = maxOf(minBufferMs, if (size == PlaybackBufferSize.Large) 60_000 else 120_000),
        maxBufferMs = maxOf(maxBufferMs, if (size == PlaybackBufferSize.Large) 300_000 else 900_000),
        bufferForPlaybackAfterRebufferMs = maxOf(bufferForPlaybackAfterRebufferMs, 8_000),
        targetBufferBytes = targetBytes,
        prioritizeTimeOverSizeThresholds = false,
    )
}

/** Large doubles the Live TV safety window; live streams never need minutes ahead. */
internal fun LiveTvBufferProfile.withSize(size: PlaybackBufferSize, largeHeapMb: Int): LiveTvBufferProfile {
    if (size == PlaybackBufferSize.Auto) return this
    val roomyHeap = largeHeapMb >= 384
    return copy(
        minBufferMs = maxOf(minBufferMs, 30_000),
        maxBufferMs = maxOf(maxBufferMs, 60_000),
        bufferForPlaybackAfterRebufferMs = maxOf(bufferForPlaybackAfterRebufferMs, 5_000),
        targetBufferBytes = maxOf(targetBufferBytes, (if (roomyHeap) 96 else 64) * MB),
    )
}

/** The heap this process may really use (the manifest asks for a large heap). */
internal fun runtimeHeapMb(): Int = (Runtime.getRuntime().maxMemory() / MB).toInt()
