package com.arflix.tv.data.repository

import com.arflix.tv.data.model.sportsBadgeUrl
import com.arflix.tv.data.model.sportsFollowKey
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Club badges for game cards whose schedule entry has none (most guide games).
 * Known badges come free from the schedule feed; the rest are asked from the
 * backend in small batches as cards appear, and remembered on disk for weeks,
 * so a card shows the logo instead of the club's name.
 */
object SportsTeamBadges {
    private const val HIT_MS = 30L * 86_400_000L
    private const val MISS_MS = 3L * 86_400_000L
    /** A name the backend did not answer yet (busy, offline) is asked again after this. */
    private const val RETRY_MS = 10L * 60_000L
    private const val BATCH = 24
    private const val MAX_ENTRIES = 4_000

    private data class Entry(val badge: String?, val at: Long)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val retryAfter = ConcurrentHashMap<String, Long>()
    private val lock = Any()
    private val pending = LinkedHashMap<String, Pair<String, String?>>()
    private val waiters = HashMap<String, CompletableDeferred<String?>>()
    private var flushJob: Job? = null
    private var saveJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var fetcher: (suspend (List<Pair<String, String?>>) -> Map<String, String?>?)? = null
    @Volatile private var file: File? = null

    fun install(cacheFile: File, fetch: suspend (List<Pair<String, String?>>) -> Map<String, String?>?) {
        if (fetcher != null) return
        fetcher = fetch
        file = cacheFile
        scope.launch { load(cacheFile) }
    }

    private fun key(name: String) = sportsFollowKey(name)

    /** The badge when it is already known, without asking anyone. */
    fun cached(name: String): String? = entries[key(name)]?.badge

    /** Badges seen in the schedule feed, at no cost. */
    fun learn(pairs: Sequence<Pair<String?, String?>>) {
        val now = System.currentTimeMillis()
        var changed = false
        pairs.forEach { (name, badge) ->
            val url = sportsBadgeUrl(badge) ?: return@forEach
            if (name.isNullOrBlank()) return@forEach
            val k = key(name)
            if (k.isEmpty() || entries[k]?.badge == url) return@forEach
            entries[k] = Entry(url, now)
            changed = true
        }
        if (changed) scheduleSave()
    }

    /** The team's badge, asking the backend once in a while if it is not known. Null when the club has none. */
    suspend fun resolve(name: String, sport: String?): String? {
        val clean = name.replace('|', ' ').replace('~', ' ').trim().take(60)
        val k = key(clean)
        if (k.length < 2) return null
        val now = System.currentTimeMillis()
        entries[k]?.let { if (now - it.at < if (it.badge != null) HIT_MS else MISS_MS) return it.badge }
        if (fetcher == null || (retryAfter[k] ?: 0L) > now) return entries[k]?.badge
        val waiter = synchronized(lock) {
            waiters.getOrPut(k) {
                pending[k] = clean to sport
                CompletableDeferred()
            }.also { if (flushJob == null) flushJob = scope.launch { flush() } }
        }
        return waiter.await()
    }

    private suspend fun flush() {
        // Cards appear a few at a time while a row scrolls in; ask for them together.
        delay(150)
        while (true) {
            val batch = synchronized(lock) {
                val taken = pending.entries.take(BATCH).map { it.key to it.value }
                taken.forEach { pending.remove(it.first) }
                if (taken.isEmpty()) flushJob = null
                taken
            }
            if (batch.isEmpty()) break
            val answer = runCatching { fetcher?.invoke(batch.map { it.second }) }.getOrNull()
            val now = System.currentTimeMillis()
            batch.forEach { (k, query) ->
                val known = answer != null && answer.containsKey(query.first)
                val badge = if (known) answer!![query.first] else entries[k]?.badge
                if (known) entries[k] = Entry(badge, now) else retryAfter[k] = now + RETRY_MS
                synchronized(lock) { waiters.remove(k) }?.complete(badge)
            }
            scheduleSave()
        }
    }

    private fun scheduleSave() {
        synchronized(lock) {
            if (saveJob?.isActive == true) return
            saveJob = scope.launch { delay(3_000); save() }
        }
    }

    private fun save() {
        val target = file ?: return
        runCatching {
            val root = JsonObject()
            entries.entries.sortedByDescending { it.value.at }.take(MAX_ENTRIES).forEach { (k, entry) ->
                root.add(k, JsonObject().apply { addProperty("b", entry.badge); addProperty("t", entry.at) })
            }
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(target)
        }
    }

    private fun load(source: File) {
        runCatching {
            if (!source.exists() || source.length() > 2_000_000) return
            val now = System.currentTimeMillis()
            JsonParser.parseString(source.readText()).asJsonObject.entrySet().forEach { (k, value) ->
                val obj = value.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                val at = obj.get("t")?.takeIf { it.isJsonPrimitive }?.asLong ?: return@forEach
                val badge = obj.get("b")?.takeIf { it.isJsonPrimitive }?.asString?.let(::sportsBadgeUrl)
                if (now - at < if (badge != null) HIT_MS else MISS_MS) entries.putIfAbsent(k, Entry(badge, at))
            }
        }
    }
}

/** Followed teams' pages for the Sports screen, served by [SportsMetadataRepository]. */
object SportsTeamPages {
    @Volatile internal var loader: (suspend (String, String?) -> com.arflix.tv.data.model.SportsTeamPage?)? = null

    suspend fun load(name: String, sport: String?): com.arflix.tv.data.model.SportsTeamPage? = loader?.invoke(name, sport)
}
