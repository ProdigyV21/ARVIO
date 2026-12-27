package com.arflix.tv.data.repository

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * How the last download of one playlist or portal went.
 *
 * Every field has a default so Gson keeps them when a field is added later.
 */
data class IptvSourceStatus(
    /** Channels in the last list that arrived. */
    val channels: Int = 0,
    /** When that list arrived; 0 when none ever did. */
    val loadedAtMs: Long = 0L,
    val triedAtMs: Long = 0L,
    /** One of the PROBLEM_ values when the last try failed. Never an address or a server's own text. */
    val problem: String? = null,
) {
    companion object {
        const val PROBLEM_UNREACHABLE = "unreachable"
        const val PROBLEM_NO_CHANNELS = "no_channels"
    }
}

/** When a saved channel list is old enough to be downloaded again. */
internal object IptvSourceAge {
    const val REFRESH_AFTER_MS = 24 * 60 * 60_000L
    /** A source that failed is left alone this long, so a dead one does not reload the others all day. */
    const val RETRY_AFTER_MS = 6 * 60 * 60_000L

    fun isDue(status: IptvSourceStatus?, nowMs: Long): Boolean {
        if (status == null) return true
        // A clock that was set back must not keep a list for months.
        fun olderThan(atMs: Long, ageMs: Long) = nowMs - atMs > ageMs || atMs - nowMs > ageMs
        return olderThan(status.loadedAtMs, REFRESH_AFTER_MS) && olderThan(status.triedAtMs, RETRY_AFTER_MS)
    }
}

/** Keeps [IptvSourceStatus] per saved channel list, so two profiles with other lists do not mix. */
internal class IptvSourceStatusStore(private val context: Context, private val gson: Gson) {
    private val type = TypeToken.getParameterized(Map::class.java, String::class.java, IptvSourceStatus::class.java).type
    private val prefs get() = context.getSharedPreferences("iptv_source_status", Context.MODE_PRIVATE)

    /** Counts up with every change. */
    val changes = MutableStateFlow(0)

    fun read(listKey: String): Map<String, IptvSourceStatus> = try {
        prefs.getString(listKey, null)?.let { gson.fromJson<Map<String, IptvSourceStatus>>(it, type) }.orEmpty()
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        emptyMap()
    }

    @Synchronized
    fun record(listKey: String, results: Map<String, IptvSourceStatus>, nowMs: Long = System.currentTimeMillis()) {
        if (listKey.isBlank() || results.isEmpty()) return
        val before = read(listKey)
        val after = before + results.mapValues { (id, result) ->
            // A failed try keeps what is known of the list that is still shown.
            if (result.problem == null) result else {
                (before[id] ?: IptvSourceStatus()).copy(triedAtMs = result.triedAtMs, problem = result.problem)
            }
        }
        val editor = prefs.edit().putString(listKey, gson.toJson(after, type))
        // Lists of setups that are long gone.
        prefs.all.keys.filter { it != listKey }.forEach { key ->
            val lastTry = read(key).values.maxOfOrNull { it.triedAtMs } ?: 0L
            if (nowMs - lastTry > FORGET_AFTER_MS) editor.remove(key)
        }
        editor.apply()
        changes.value++
    }

    /** What is known of the sources [ids] stays known when the setup around them changes. */
    @Synchronized
    fun copy(fromKey: String, toKey: String, ids: Set<String>) {
        val known = read(fromKey).filterKeys { it in ids }
        if (known.isEmpty()) return
        prefs.edit().putString(toKey, gson.toJson(read(toKey) + known, type)).apply()
        changes.value++
    }

    private companion object {
        const val FORGET_AFTER_MS = 60L * 24 * 60 * 60_000L
    }
}

internal fun sourceLoaded(channels: Int): IptvSourceStatus = System.currentTimeMillis().let { now ->
    IptvSourceStatus(channels = channels, loadedAtMs = now, triedAtMs = now)
}

internal fun sourceFailed(error: Throwable?): IptvSourceStatus = IptvSourceStatus(
    triedAtMs = System.currentTimeMillis(),
    problem = if (error is IptvNotAPlaylistException) {
        IptvSourceStatus.PROBLEM_NO_CHANNELS
    } else {
        IptvSourceStatus.PROBLEM_UNREACHABLE
    },
)

/**
 * What the status of [config] is saved under. Made from the setup itself, not from the key of the
 * list in memory: right after a list was saved that one can still be the key of the setup before it.
 */
internal fun IptvRepository.sourceStatusKey(config: IptvConfig): String =
    epgIndexKey(profileManager.getProfileIdSync(), config)

/** Status per playlist and portal id of the profile's current setup. */
internal fun IptvRepository.observeSourceStatusesImpl(): Flow<Map<String, IptvSourceStatus>> =
    combine(observeConfig(), sourceStatusStore.changes) { config, _ ->
        sourceStatusStore.read(sourceStatusKey(config))
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

/** True when a playlist was not downloaded for a day, so its saved channels may be out of date. */
internal suspend fun IptvRepository.savedChannelListsAreOldImpl(): Boolean = withContext(Dispatchers.IO) {
    val config = observeConfig().first()
    val playlists = activePlaylists(config).filter { it.importLiveTv != false }
    if (playlists.isEmpty()) return@withContext false
    val statuses = sourceStatusStore.read(sourceStatusKey(config))
    val now = System.currentTimeMillis()
    playlists.any { IptvSourceAge.isDue(statuses[it.id], now) }
}

/**
 * The saved channels of a source that did not answer. They stay in the list, so one server that is
 * down does not take its channels out of Live TV. [idPrefix] is what the source's channel ids start with.
 */
internal fun IptvRepository.savedChannelsOf(config: IptvConfig, idPrefix: String): List<com.arflix.tv.data.model.IptvChannel> {
    val key = currentEpgIndexKey(config)
    val stored = runCatching { channelStore.channelsWithPrefix(key, idPrefix) }.getOrDefault(emptyList())
    return stored.ifEmpty { keptChannelsOf(key, idPrefix) }.ifEmpty { cachedChannels.filter { it.id.startsWith(idPrefix) } }
}
