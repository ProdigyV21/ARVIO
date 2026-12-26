package com.arflix.tv.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.URLEncoder

/** No source of the user's has this song; the player skips to the next one. */
class MusicMatchMissingException(val title: String) : IOException("Not in your sources: $title")

/**
 * A song known only by name (from the charts), played from whichever of the user's own sources
 * has it. Its stream is a placeholder until it starts; then the sources are searched, the best fit
 * is taken (the same scoring as the Spotify import) and its stream played.
 *
 * Both answers are remembered, also "no source has it", so songs can be looked up ahead of time
 * and the player can step over a run of missing ones at once.
 */
object MusicMatch {
    const val SCHEME = "arvio-music-match"
    private const val MISS_TTL_MS = 10 * 60_000L
    private const val AHEAD_AT_ONCE = 4

    fun uri(title: String, artist: String, durationSec: Int): String =
        "$SCHEME://track?t=${encode(title)}&a=${encode(artist)}&d=$durationSec"

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun key(title: String, artist: String) = "$artist\u0000$title"

    /** A song to look up, by the name the charts know it by. */
    data class Song(val title: String, val artist: String, val durationSec: Int) {
        constructor(track: MusicTrack) : this(track.title, track.artist, track.durationSec)
    }

    private val lock = Any()
    private val hits = lru<MusicTrack>(200)
    private val misses = lru<Long>(500)
    private val running = HashMap<String, Deferred<Result<MusicTrack?>>>()
    /** Whose answers these are; other sources start with a clean slate. */
    private var owner = WeakReference<MusicSource>(null)

    // Lookups outlive whoever asked: the player often wants the same song a moment later.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(AHEAD_AT_ONCE)

    private val _missing = MutableStateFlow<Set<String>>(emptySet())
    /** The songs known to be in none of the sources; ask with [isMissing]. */
    val missing: StateFlow<Set<String>> = _missing.asStateFlow()

    private val _skipping = MutableStateFlow(false)
    /** The player is looking for the next song the sources do have. */
    val skipping: StateFlow<Boolean> = _skipping.asStateFlow()
    internal fun setSkipping(on: Boolean) { _skipping.value = on }

    private fun <T> lru(max: Int) = object : LinkedHashMap<String, T>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?) = size > max
    }

    fun isPlaceholder(streamUrl: String?) = streamUrl?.startsWith("$SCHEME:") == true

    fun isMissing(missing: Set<String>, track: MusicTrack) =
        missing.isNotEmpty() && isPlaceholder(track.streamUrl) && key(track.title, track.artist) in missing

    /** The user's own track for a placeholder; throws [MusicMatchMissingException] when no source has it. */
    suspend fun find(source: MusicSource, title: String, artist: String, durationSec: Int): MusicTrack {
        val key = key(title, artist)
        val lookup = synchronized(lock) {
            if (owner.get() !== source) {
                owner = WeakReference(source)
                hits.clear()
                misses.clear()
                running.clear()
                _missing.value = emptySet()
            }
            hits[key]?.let { return it }
            misses[key]?.let { at ->
                if (System.currentTimeMillis() - at < MISS_TTL_MS) throw MusicMatchMissingException(title)
                misses.remove(key)
                _missing.update { it - key }
            }
            running.getOrPut(key) { scope.async { runCatching { search(source, title, artist, durationSec) } } }
        }
        val result = lookup.await()
        synchronized(lock) {
            // The sources changed meanwhile: the answer is still right for whoever asked, but not kept.
            if (running[key] === lookup) {
                running.remove(key)
                result.onSuccess { found ->
                    if (found != null) hits[key] = found
                    else {
                        misses[key] = System.currentTimeMillis()
                        _missing.update { it + key }
                    }
                }
            }
        }
        return result.getOrThrow() ?: throw MusicMatchMissingException(title)
    }

    private suspend fun search(source: MusicSource, title: String, artist: String, durationSec: Int): MusicTrack? {
        val wanted = ImportedTrack(title, artist, durationMs = durationSec.takeIf { it > 0 }?.times(1000L))
        val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
        val found = try {
            source.searchTracks(query).filterNot { isPlaceholder(it.streamUrl) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A source that trips over one song should not end the queue, a lost connection should.
            if (MusicPlaybackProblem.classify(e).kind == MusicPlaybackProblem.Kind.NO_CONNECTION) throw e
            throw MusicMatchMissingException(title)
        }
        return found.maxByOrNull { SpotifyImport.score(wanted, it) }
            ?.takeIf { SpotifyImport.score(wanted, it) >= SpotifyImport.MATCH_THRESHOLD }
    }

    /** Looks [songs] up ahead of time, a few at once, so playing (or skipping) them takes no wait. */
    suspend fun lookAhead(source: MusicSource, songs: List<Song>) = coroutineScope {
        songs.forEach { song -> launch { isAvailable(source, song, ahead = true) } }
    }

    /** False when no source has [song]; true also when that could not be found out. */
    suspend fun isAvailable(source: MusicSource, song: Song, ahead: Boolean = false): Boolean = try {
        if (ahead) gate.withPermit { find(source, song.title, song.artist, song.durationSec) }
        else find(source, song.title, song.artist, song.durationSec)
        true
    } catch (e: MusicMatchMissingException) {
        false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        true
    }

    /**
     * The first of [songs] the sources have, as its position, checking [batch] at once and at
     * most [limit] in all. A null entry is a song with a stream of its own.
     */
    suspend fun firstAvailable(source: MusicSource, songs: List<Song?>, batch: Int = 6, limit: Int = 120): Int? {
        songs.take(limit).withIndex().chunked(batch).forEach { chunk ->
            val checks = chunk.map { (i, song) -> i to song?.let { scope.async { isAvailable(source, it) } } }
            checks.forEach { (i, check) -> if (check == null || check.await()) return i }
        }
        return null
    }
}
