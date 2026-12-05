package com.arflix.tv.ui.screens.tv.live

import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * Paces the Sports guide scan by what is on screen *now*, not by what was on screen
 * when the scan started.
 *
 * A scan that starts while Sports is open runs at normal priority, because then the user
 * is waiting for it. It takes one to two minutes on a 50k-channel playlist, and the user
 * often leaves Sports for the channel guide long before it ends. Measured on a TCL
 * Android 14 TV, that leftover scan was 82% of the app's background CPU while the user
 * stepped through the guide, at the same priority as the main and render threads.
 *
 * The scan calls [adjust] often (per guide row; cheap unless the answer changes) and
 * [settle] between chunks:
 * - Sports on screen: normal priority, never paused, so live games and schedules load
 *   exactly as fast as before.
 * - Sports off screen: background priority, and between chunks it waits while D-pad keys
 *   are still arriving, up to [MAX_SETTLE_MS] per chunk so the schedule is always finished.
 *
 * Only the heavy scan is paced. Light sports work (live games, schedules, artwork) keeps
 * its own lanes in [LiveSportsWorkPolicy] and never waits for this.
 */
internal class SportsScanPacer(private val clock: () -> Long = SystemClock::uptimeMillis) {
    @Volatile var sportsOnScreen: Boolean = false
    @Volatile private var lastKeyAtMs: Long = Long.MIN_VALUE / 2

    /** Called for every key the Live TV screen sees. */
    fun noteKey() { lastKeyAtMs = clock() }

    fun wantedPriority(): Int = priorityFor(sportsOnScreen)

    /** How long the scan should still wait before its next chunk, 0 to go on. */
    fun settleRemainingMs(): Long {
        if (sportsOnScreen) return 0L
        val quietFor = clock() - lastKeyAtMs
        return (INPUT_QUIET_MS - quietFor).coerceAtLeast(0L)
    }

    /** Thread priority bookkeeping for one scan pass. Not thread-safe; owned by the scan. */
    inner class Lane {
        private var tid = NO_THREAD
        private var original = 0
        private var applied = 0
        private var ticks = 0

        /** [adjust], but only every [TICK_INTERVAL] calls: for per-row callbacks. */
        fun tick() {
            if (++ticks >= TICK_INTERVAL) { ticks = 0; adjust() }
        }

        /** Gives the calling thread the priority that fits right now. */
        fun adjust() {
            val current = Process.myTid()
            if (current != tid) {
                restore()
                tid = current
                original = runCatching { Process.getThreadPriority(current) }.getOrDefault(Process.THREAD_PRIORITY_DEFAULT)
                applied = original
            }
            val wanted = wantedPriority()
            if (wanted != applied) {
                runCatching { Process.setThreadPriority(wanted) }.onSuccess { applied = wanted }
            }
        }

        /** Puts the thread's own priority back; call before suspending and when done. */
        fun restore() {
            if (tid != NO_THREAD && applied != original) {
                runCatching { Process.setThreadPriority(tid, original) }
            }
            tid = NO_THREAD
        }

        /** Between chunks: waits while the user is navigating and Sports is off screen. */
        suspend fun settle() {
            restore()
            var waited = 0L
            while (waited < MAX_SETTLE_MS) {
                val remaining = settleRemainingMs()
                if (remaining <= 0L) break
                val step = remaining.coerceAtMost(MAX_SETTLE_MS - waited)
                delay(step)
                waited += step
            }
            adjust()
        }
    }

    companion object {
        /** Quiet time after the last key before an off-screen scan takes its next chunk. */
        const val INPUT_QUIET_MS = 800L
        /** Longest wait per chunk, so a user who keeps browsing still gets the schedule. */
        const val MAX_SETTLE_MS = 4_000L
        private const val NO_THREAD = -1
        private const val TICK_INTERVAL = 256

        fun priorityFor(sportsOnScreen: Boolean): Int =
            if (sportsOnScreen) Process.THREAD_PRIORITY_DEFAULT
            else Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_LESS_FAVORABLE
    }
}
