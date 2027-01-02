package com.arflix.tv.remote

import android.os.SystemClock
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Only differences between two of these mean anything. Goes on while the TV is in standby. */
internal fun remoteNow(): Long = SystemClock.elapsedRealtime()

data class RemoteTrack(val label: String, val selected: Boolean)

/** The entry a remote means: these lists grow and change order while it shows them, so its [label] has to fit. */
internal fun List<RemoteTrack>.chosen(index: Int, label: String): Int? {
    val fits = { track: RemoteTrack -> track.label.take(MAX_LABEL_CHARS) == label }
    return index.takeIf { getOrNull(it)?.let(fits) == true } ?: indexOfFirst(fits).takeIf { it >= 0 }
}

/** Some films have hundreds of subtitles. The relay refuses a state above 65,536 characters (remoteRelayMessages.ts). */
private const val MAX_TRACKS = 500
private const val MAX_LABEL_CHARS = 80

/**
 * Null for a picture whose address carries a key: on a home server it ends in `?X-Plex-Token=`, others have
 * `user:password@`. Not [atHome], through the cloud, only TMDB's: any other address names a home server or a provider.
 */
internal fun pictureForRemote(address: String?, atHome: Boolean): String? =
    address?.takeIf { it.isNotBlank() && '?' !in it && '@' !in it && (atHome || it.startsWith("https://image.tmdb.org/")) }

/** What the remote shows of the player. Titles, artwork and names of tracks: never an address. */
data class RemotePlayback(
    val title: String,
    val subtitle: String = "",
    val artwork: String? = null,
    val mediaType: String? = null,
    val tmdbId: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isLive: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val audio: List<RemoteTrack> = emptyList(),
    val subtitles: List<RemoteTrack> = emptyList(),
    val subtitleDelayMs: Long = 0,
    val sources: List<RemoteTrack> = emptyList(),
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
)

data class RemoteState(
    val playback: RemotePlayback? = null,
    /** When [RemotePlayback.positionMs] was true. */
    val positionAtMs: Long = 0,
    val sleepAtMs: Long? = null,
    /** Whether somebody has chosen a profile. Until then nothing of any profile is shown or opened. */
    val isProfileOpen: Boolean = false,
) {
    fun positionMs(now: Long): Long = playback?.run {
        val played = if (isPlaying) ((now - positionAtMs) * speed).toLong() else 0L
        (positionMs + played).let { if (durationMs > 0) it.coerceIn(0, durationMs) else it }
    } ?: 0

    /**
     * Times are sent as they are [now], not as moments: the clock of a phone is not the TV's.
     * [atHome] is for the home network: names of addons are nobody else's business.
     */
    fun playbackJson(now: Long, atHome: Boolean): Any = playback?.let { p ->
        val artwork = pictureForRemote(p.artwork, atHome)
        JSONObject()
            .put("title", p.title).put("subtitle", p.subtitle).put("artwork", artwork)
            .put("type", p.mediaType).put("id", p.tmdbId).put("season", p.season).put("episode", p.episode)
            .put("live", p.isLive).put("playing", p.isPlaying)
            .put("position", positionMs(now)).put("duration", p.durationMs).put("speed", p.speed.toDouble())
            .put("audio", tracks(p.audio, atHome)).put("subtitles", tracks(p.subtitles, atHome)).put("subtitleDelay", p.subtitleDelayMs)
            .put("sources", tracks(if (atHome) p.sources else emptyList(), atHome))
            .put("next", p.hasNext).put("previous", p.hasPrevious)
            .put("sleepLeft", sleepAtMs?.let { (it - now).coerceAtLeast(0) })
    } ?: JSONObject.NULL

    private fun tracks(list: List<RemoteTrack>, atHome: Boolean) = JSONArray().apply {
        (if (atHome) list else list.take(MAX_TRACKS)).forEach { put(JSONObject().put("label", it.label.take(MAX_LABEL_CHARS)).put("selected", it.selected)) }
    }
}

/**
 * Where remotes and the app meet. Every connection hands its commands to [submit]; the open player
 * publishes what it is doing. Neither side knows how the other one is connected.
 */
@Singleton
class RemoteHub @Inject constructor() {
    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    // A remote that sends faster than the app can follow loses the oldest presses, not the newest.
    private val _commands = MutableSharedFlow<RemoteCommand>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val commands: SharedFlow<RemoteCommand> = _commands.asSharedFlow()

    var isProfileOpen: Boolean
        get() = _state.value.isProfileOpen
        set(open) = _state.update { it.copy(isProfileOpen = open) }

    private var publisher: Any? = null

    /** False when the message is not a command this app knows. */
    fun submit(message: String): Boolean {
        val command = RemoteCommand.parse(message) ?: return false
        return _commands.tryEmit(command)
    }

    /** A position that only moved on by itself is no news: remotes count along. Live TV has none. */
    @Synchronized
    fun publish(owner: Any, playback: RemotePlayback, now: Long = remoteNow()) {
        val known = _state.value
        if (publisher === owner && known.playback?.copy(positionMs = playback.positionMs) == playback &&
            (playback.isLive || abs(known.positionMs(now) - playback.positionMs) < DRIFT_MS)) return
        publisher = owner
        _state.update { it.copy(playback = playback, positionAtMs = now) }
    }

    /** Only the player that published last may clear: the next one can open before the old one closes. */
    @Synchronized
    fun clear(owner: Any) {
        if (publisher !== owner) return
        publisher = null
        _state.update { it.copy(playback = null) }
    }

    fun setSleepAt(atMs: Long?) = _state.update { it.copy(sleepAtMs = atMs) }

    private companion object {
        const val DRIFT_MS = 1_500L
    }
}
