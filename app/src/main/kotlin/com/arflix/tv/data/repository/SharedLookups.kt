package com.arflix.tv.data.repository

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.launch

/**
 * One request per key, however many callers want it. A caller that arrives while the request
 * runs waits for that one, and later callers get its answer until [ttlMs] has passed.
 *
 * The request runs in [scope], so a caller that gives up only stops waiting.
 */
internal class SharedLookup<T>(
    private val scope: CoroutineScope,
    private val maxEntries: Int = 64,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: (T) -> Long,
) {
    private class Entry<T>(val result: Deferred<T>) {
        @Volatile var expiresAtMs: Long = Long.MAX_VALUE
    }

    private val entries = LinkedHashMap<String, Entry<T>>()

    fun lookup(key: String, request: suspend () -> T): Deferred<T> = synchronized(entries) {
        entries[key]
            ?.takeIf { !it.result.isCancelled && clock() < it.expiresAtMs }
            ?.let { return it.result }
        entries.remove(key)
        lateinit var entry: Entry<T>
        val result = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            request().also { entry.expiresAtMs = clock() + ttlMs(it) }
        }
        entry = Entry(result)
        entries[key] = entry
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
        result.start()
        result
    }
}

/**
 * Lets a second collector join a search that is already running, so the player takes over what
 * the details page was still looking for instead of asking every addon again.
 *
 * Only running searches are shared; a finished one is the source cache's job. When the last
 * collector leaves, the search keeps going for [lingerMs]: the page that started it closes just
 * before the next screen asks. Updates must be cumulative, a slow collector only sees the latest.
 */
internal class SharedSearches<T : Any>(
    private val scope: CoroutineScope,
    private val lingerMs: Long,
) {
    private class Update<T>(val value: T?, val done: Boolean, val error: Throwable?)

    private class Search<T> {
        val updates = MutableStateFlow<Update<T>?>(null)
        var collectors = 0
        var job: Job? = null
        var stopJob: Job? = null
    }

    private val running = HashMap<Any, Search<T>>()

    fun join(key: Any, start: () -> Flow<T>): Flow<T> = flow {
        val search = enter(key, start)
        try {
            var lastSent: T? = null
            emitAll(
                search.updates.filterNotNull().transformWhile { update ->
                    val value = update.value
                    if (value != null && value !== lastSent) {
                        lastSent = value
                        emit(value)
                    }
                    update.error?.let { throw it }
                    !update.done
                }
            )
        } finally {
            leave(key, search)
        }
    }

    private fun enter(key: Any, start: () -> Flow<T>): Search<T> = synchronized(running) {
        val search = running[key] ?: Search<T>().also { created ->
            running[key] = created
            created.job = scope.launch {
                var last: T? = null
                var error: Throwable? = null
                try {
                    start().collect {
                        last = it
                        created.updates.value = Update(it, done = false, error = null)
                    }
                } catch (e: Exception) {
                    error = e
                    if (e is kotlinx.coroutines.CancellationException) throw e
                } finally {
                    synchronized(running) { if (running[key] === created) running.remove(key) }
                    created.updates.value = Update(last, done = true, error = error)
                }
            }
        }
        search.collectors++
        search.stopJob?.cancel()
        search.stopJob = null
        search
    }

    private fun leave(key: Any, search: Search<T>) = synchronized(running) {
        search.collectors--
        if (search.collectors > 0 || running[key] !== search) return@synchronized
        search.stopJob = scope.launch {
            delay(lingerMs)
            synchronized(running) {
                if (search.collectors == 0 && running[key] === search) {
                    running.remove(key)
                    search.job?.cancel()
                }
            }
        }
    }
}
