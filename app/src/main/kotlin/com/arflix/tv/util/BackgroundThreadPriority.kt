package com.arflix.tv.util

import android.os.Looper
import android.os.Process
import kotlinx.coroutines.ThreadContextElement
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Runs a coroutine's worker threads at background priority while it executes, and
 * puts each thread's own priority back whenever the coroutine suspends or ends.
 *
 * For heavy work nobody is waiting on frame by frame (cloud snapshots, JSON merges,
 * big searches). On a TV with few cores this work used to compete with the main
 * thread and RenderThread at the same priority, so the guide dropped frames while
 * a sync ran. When the CPU is idle the work still runs at full speed.
 *
 * Nested withContext calls inherit the element. Code that hops to the main thread
 * is left alone: the main thread is never lowered.
 */
object BackgroundThreadPriority :
    AbstractCoroutineContextElement(BackgroundThreadPriority.Key),
    ThreadContextElement<Int> {

    // A separate key object: passing BackgroundThreadPriority itself as its own key read the
    // object while it was still being constructed (null), and the first use crashed the app
    // with ExceptionInInitializerError.
    object Key : CoroutineContext.Key<BackgroundThreadPriority>

    private const val UNCHANGED = Int.MIN_VALUE

    override fun updateThreadContext(context: CoroutineContext): Int {
        return runCatching {
            if (Looper.myLooper() == Looper.getMainLooper()) return UNCHANGED
            val tid = Process.myTid()
            val previous = Process.getThreadPriority(tid)
            if (previous < Process.THREAD_PRIORITY_BACKGROUND) {
                Process.setThreadPriority(tid, Process.THREAD_PRIORITY_BACKGROUND)
                previous
            } else {
                UNCHANGED
            }
        }.getOrDefault(UNCHANGED)
    }

    override fun restoreThreadContext(context: CoroutineContext, oldState: Int) {
        if (oldState == UNCHANGED) return
        runCatching { Process.setThreadPriority(Process.myTid(), oldState) }
    }
}
