package com.arflix.tv.data.repository

import com.arflix.tv.data.model.HomeServerPlaybackSession
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** One call to a Jellyfin/Emby playback-reporting endpoint. */
internal data class HomeServerSessionEvent(
    val type: Type,
    val session: HomeServerPlaybackSession,
    val positionMs: Long,
    val isPaused: Boolean,
    val eventName: String? = null,
    val durationMs: Long = 0L
) {
    enum class Type(val path: String) {
        START("Sessions/Playing"),
        PROGRESS("Sessions/Playing/Progress"),
        STOP("Sessions/Playing/Stopped")
    }

    fun body(): JsonObject = JsonObject().apply {
        addProperty("ItemId", session.itemId)
        if (session.mediaSourceId.isNotBlank()) addProperty("MediaSourceId", session.mediaSourceId)
        addProperty("PlaySessionId", session.playSessionId)
        addProperty("PositionTicks", positionMs.coerceAtLeast(0L) * TICKS_PER_MS)
        if (type != Type.STOP) {
            addProperty("IsPaused", isPaused)
            addProperty("IsMuted", false)
            addProperty("CanSeek", true)
            addProperty("PlayMethod", session.playMethod)
            eventName?.let { addProperty("EventName", it) }
        }
    }

    /** Plex /:/timeline query: the state Plex shows for this client's play. */
    fun plexTimelineQuery(): Map<String, String> = buildMap {
        put("ratingKey", session.itemId)
        put("key", "/library/metadata/${session.itemId}")
        put("state", when {
            type == Type.STOP -> "stopped"
            isPaused -> "paused"
            else -> "playing"
        })
        put("time", positionMs.coerceAtLeast(0L).toString())
        if (durationMs > 0L) put("duration", durationMs.toString())
        put("hasMDE", "1")
    }

    companion object {
        const val TICKS_PER_MS = 10_000L
    }
}

/**
 * Decides which session calls a Jellyfin/Emby/Plex server needs from the player's progress ticks:
 * start once playback runs, pause/unpause when that changes, a heartbeat every
 * [progressIntervalMs], and stop when the player closes or switches to another source.
 * Without these calls the server never shows the play (dashboard, Tracearr, play history).
 */
internal class HomeServerSessionTracker(
    private val progressIntervalMs: Long = 10_000L,
    private val newPlaySessionId: () -> String = { UUID.randomUUID().toString().replace("-", "") }
) {
    private var sourceKey: String? = null
    private var active: HomeServerPlaybackSession? = null
    private var paused = false
    private var lastProgressAtMs = 0L
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L

    @Synchronized
    fun onTick(
        session: HomeServerPlaybackSession?,
        positionMs: Long,
        isPlaying: Boolean,
        nowMs: Long,
        durationMs: Long = 0L
    ): List<HomeServerSessionEvent> {
        val events = mutableListOf<HomeServerSessionEvent>()
        val key = session?.let { "${it.serverUrl}|${it.itemId}|${it.mediaSourceId}|${it.playSessionId}" }
        if (active != null && key != sourceKey) {
            events += stopEvent(lastPositionMs)
        }
        if (session == null) return events
        val current = active
        if (current == null) {
            // Nothing is reported for a source that never started playing.
            if (!isPlaying) return events
            val started = if (session.playSessionId.isBlank()) session.copy(playSessionId = newPlaySessionId()) else session
            active = started
            sourceKey = key
            paused = false
            lastProgressAtMs = nowMs
            lastPositionMs = positionMs
            if (durationMs > 0L) lastDurationMs = durationMs
            events += HomeServerSessionEvent(
                HomeServerSessionEvent.Type.START, started, positionMs, isPaused = false, durationMs = lastDurationMs
            )
            return events
        }
        if (durationMs > 0L) lastDurationMs = durationMs
        val nowPaused = !isPlaying
        if (nowPaused != paused) {
            paused = nowPaused
            lastProgressAtMs = nowMs
            events += HomeServerSessionEvent(
                HomeServerSessionEvent.Type.PROGRESS, current, positionMs, nowPaused,
                eventName = if (nowPaused) "pause" else "unpause", durationMs = lastDurationMs
            )
        } else if (nowMs - lastProgressAtMs >= progressIntervalMs) {
            lastProgressAtMs = nowMs
            events += HomeServerSessionEvent(
                HomeServerSessionEvent.Type.PROGRESS, current, positionMs, nowPaused, eventName = "timeupdate",
                durationMs = lastDurationMs
            )
        }
        lastPositionMs = positionMs
        return events
    }

    @Synchronized
    fun onStop(positionMs: Long?): List<HomeServerSessionEvent> {
        if (active == null) return emptyList()
        return listOf(stopEvent(positionMs ?: lastPositionMs))
    }

    private fun stopEvent(positionMs: Long): HomeServerSessionEvent {
        val event = HomeServerSessionEvent(
            HomeServerSessionEvent.Type.STOP, active!!, positionMs, isPaused = true, durationMs = lastDurationMs
        )
        active = null
        lastDurationMs = 0L
        sourceKey = null
        paused = false
        return event
    }
}

/** Sends the tracker's calls in order, off the main thread. Failures are ignored: reporting is best-effort. */
@Singleton
class HomeServerSessionReporter @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val tracker = HomeServerSessionTracker()
    private val queue = Channel<HomeServerSessionEvent>(Channel.UNLIMITED)
    private val jsonMediaType = "application/json".toMediaType()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (event in queue) runCatching { send(event) }
        }
    }

    fun onPlayback(session: HomeServerPlaybackSession?, positionMs: Long, isPlaying: Boolean, durationMs: Long = 0L) {
        tracker.onTick(session, positionMs, isPlaying, android.os.SystemClock.elapsedRealtime(), durationMs)
            .forEach(queue::trySend)
    }

    fun onStopped(positionMs: Long?) {
        tracker.onStop(positionMs).forEach(queue::trySend)
    }

    private fun send(event: HomeServerSessionEvent) {
        val base = event.session.serverUrl.toHttpUrlOrNull() ?: return
        if (event.session.isPlex) {
            val url = base.newBuilder().addPathSegments(":/timeline").apply {
                event.plexTimelineQuery().forEach { (name, value) -> addQueryParameter(name, value) }
            }.build()
            val builder = Request.Builder().url(url).get()
            event.session.headers.forEach { (name, value) -> builder.header(name, value) }
            builder.header("X-Plex-Session-Identifier", event.session.playSessionId)
            okHttpClient.newCall(builder.build()).execute().close()
            return
        }
        val url = base.newBuilder().addPathSegments(event.type.path).build()
        val builder = Request.Builder()
            .url(url)
            .post(event.body().toString().toRequestBody(jsonMediaType))
        event.session.headers.forEach { (name, value) -> builder.header(name, value) }
        builder.header("Content-Type", "application/json")
        okHttpClient.newCall(builder.build()).execute().close()
    }
}
