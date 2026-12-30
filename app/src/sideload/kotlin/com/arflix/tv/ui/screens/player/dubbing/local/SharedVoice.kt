package com.arflix.tv.ui.screens.player.dubbing.local

import android.os.SystemClock
import com.arflix.tv.ui.screens.player.dubbing.DubLog
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The one open [LocalVoice], kept for a while after the last film that used it, so that the next
 * episode has it at once. It belongs to [worker]: only that thread opens, uses and closes it.
 */
internal object SharedVoice {
    val worker: ExecutorService = LocalDubStudio.thread("DubVoice")
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "DubVoiceRelease").apply { isDaemon = true } }
    @Volatile private var voice: LocalVoice? = null
    private var users = 0
    private var closing: ScheduledFuture<*>? = null

    val isOpen: Boolean get() = voice != null

    /** How long it took to open the voice. */
    var openedInMs = 0L
        private set

    /** Called on [worker]. The first time takes seconds. */
    fun get(files: File, languageCode: String): LocalVoice {
        val startedAtMs = SystemClock.elapsedRealtime()
        val opened = voice
        val ready = opened ?: LocalVoice(files, THREADS)
        try {
            ready.setLanguage(languageCode)
        } catch (error: Throwable) {
            ready.close()
            voice = null
            throw error
        }
        if (opened == null) {
            openedInMs = SystemClock.elapsedRealtime() - startedAtMs
            DubLog.i("the local voice is ready after ${openedInMs}ms, $THREADS threads")
        }
        voice = ready
        return ready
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
        closing = timer.schedule({ worker.execute(::closeIfUnused) }, if (isUseless) 0L else KEEP_MS, TimeUnit.MILLISECONDS)
    }

    private fun closeIfUnused() {
        synchronized(this) { if (users > 0) return }
        voice?.close()
        voice = null
    }

    private const val KEEP_MS = 3 * 60_000L
    /** One core stays free for the film. */
    private val THREADS = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
}
