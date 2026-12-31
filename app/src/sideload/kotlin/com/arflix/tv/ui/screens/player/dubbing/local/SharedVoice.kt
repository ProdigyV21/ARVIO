package com.arflix.tv.ui.screens.player.dubbing.local

import android.os.SystemClock
import com.arflix.tv.ui.screens.player.dubbing.DubLog
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * The one open [LocalVoice], kept for a while after the last film that used it, so that the next
 * episode has it at once.
 *
 * It says two lines at a time. Its models are made of a thousand small steps each, and threads that
 * share the work of one line wait for each other after every one of them, all the longer when a film
 * plays. On a Shield with half of its cores busy, a second of speech took 1.4 s of work with one line
 * on three cores, 1.1 s with two lines on two each and 1.0 s with three lines on one each. With idle
 * cores that was 0.8, 0.65 and 0.8 s, and of three lines each is ready later.
 */
internal object SharedVoice {
    const val LINES_AT_ONCE = 2
    /** For each line. They have a low priority, so the film comes first. */
    private val THREADS = if (Runtime.getRuntime().availableProcessors() >= 4) 2 else 1

    val workers: ExecutorService = LocalDubStudio.threads("DubVoice", LINES_AT_ONCE)
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "DubVoiceRelease").apply { isDaemon = true } }

    /** Whoever speaks reads, whoever opens or closes the voice writes. */
    private val lock = ReentrantReadWriteLock()
    @Volatile private var voice: LocalVoice? = null
    private var users = 0
    private var closing: ScheduledFuture<*>? = null

    val isOpen: Boolean get() = voice != null

    /** How long it took to open the voice. */
    @Volatile var openedInMs = 0L
        private set

    /** [use]s the voice for a language. The first time it takes seconds to open. */
    fun <T> speak(files: File, languageCode: String, use: (LocalVoice) -> T): T {
        while (true) {
            lock.read {
                voice?.takeIf { it.languageCode == languageCode }?.let { return use(it) }
            }
            lock.write { open(files, languageCode) }
        }
    }

    private fun open(files: File, languageCode: String) {
        val opened = voice
        if (opened?.languageCode == languageCode) return
        val startedAtMs = SystemClock.elapsedRealtime()
        val ready = opened ?: LocalVoice(files, THREADS, LINES_AT_ONCE)
        try {
            ready.setLanguage(languageCode)
        } catch (error: Throwable) {
            ready.close()
            voice = null
            throw error
        }
        if (opened == null) {
            openedInMs = SystemClock.elapsedRealtime() - startedAtMs
            DubLog.i("the local voice is ready after ${openedInMs}ms, $LINES_AT_ONCE lines at once, $THREADS threads each")
        }
        voice = ready
    }

    @Synchronized
    fun use() {
        users++
        closing?.cancel(false)
        closing = null
    }

    /** [isUseless]: it is not kept for a next film, as this device is too slow for it. */
    @Synchronized
    fun leave(isUseless: Boolean) {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        closing = timer.schedule(::closeIfUnused, if (isUseless) 0L else KEEP_MS, TimeUnit.MILLISECONDS)
    }

    /** Waits for the lines that are still being spoken. */
    private fun closeIfUnused() {
        lock.write {
            if (synchronized(this) { users > 0 }) return
            voice?.close()
            voice = null
        }
    }

    private const val KEEP_MS = 3 * 60_000L
}
