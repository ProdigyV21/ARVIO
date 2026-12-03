package com.arflix.tv.util

/**
 * Lets heavy background scans step aside while the user is moving through the UI.
 *
 * Background-priority threads still compete for the four slow cores of a TV box: during a
 * held D-pad scroll through the guide the sports scan alone took ~14% of the app's CPU.
 * Threads that opt in (see [runYieldingToInput]) pause between work items while a key or
 * touch arrived in the last [QUIET_MS], and continue once the user has settled.
 *
 * Only SQLite-local scans opt in: a pause must never hold a network socket open.
 */
object UserInputQuiet {
    /** How long after the last key or touch background scans stay paused. */
    const val QUIET_MS = 600L

    /** Longest single pause, so a stuck input source can never stall a scan for good. */
    private const val MAX_PAUSE_MS = 10_000L

    @Volatile
    private var lastInputNanos = 0L

    private val yieldsToInput = ThreadLocal<Boolean>()

    /** Called on every key and touch event; a single volatile write. */
    fun markInput() {
        lastInputNanos = System.nanoTime()
    }

    internal fun quietRemainingMs(nowNanos: Long = System.nanoTime()): Long {
        val last = lastInputNanos
        if (last == 0L) return 0L
        val elapsedMs = (nowNanos - last) / 1_000_000L
        return (QUIET_MS - elapsedMs).coerceAtLeast(0L)
    }

    /** Marks the calling thread as one that may pause for input. Call once from its factory. */
    fun runYieldingToInput(body: Runnable) {
        yieldsToInput.set(true)
        body.run()
    }

    /**
     * Blocks the calling thread until input has been quiet for [QUIET_MS]. A no-op on threads
     * that did not opt in, so shared code can call it from any dispatcher.
     */
    fun pauseWhileUserActive() {
        if (yieldsToInput.get() != true) return
        var remaining = quietRemainingMs()
        if (remaining <= 0L) return
        val deadline = System.nanoTime() + MAX_PAUSE_MS * 1_000_000L
        while (remaining > 0L && System.nanoTime() < deadline) {
            try {
                Thread.sleep(remaining.coerceAtMost(QUIET_MS))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
            remaining = quietRemainingMs()
        }
    }
}

/** Checks for user input every [every] work items; cheap enough for per-row scan callbacks. */
class InputYieldTicker(private val every: Int = 256) {
    private var count = 0

    fun tick() {
        if (++count >= every) {
            count = 0
            UserInputQuiet.pauseWhileUserActive()
        }
    }
}
