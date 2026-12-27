package com.arflix.tv.data.repository

/**
 * When to read the account after hearing that it changed: at once after a quiet moment, spaced out
 * while changes keep coming. The last change always gets its own read.
 */
internal class LiveSyncSchedule(private val clock: () -> Long) {
    private var requestedAt: Long? = null
    private var onlyProgress = true
    private var lastReadAt: Long? = null
    private val recentReads = ArrayDeque<Long>()

    /** [isProgress]: another device is only reporting how far it is into something. */
    @Synchronized
    fun request(isProgress: Boolean) {
        if (requestedAt == null) {
            requestedAt = clock()
            onlyProgress = isProgress
        } else if (!isProgress) {
            onlyProgress = false
        }
    }

    /** How long to wait before the next read; null when nothing is waiting. */
    @Synchronized
    fun delayMs(): Long? {
        val requested = requestedAt ?: return null
        val now = clock()
        while (recentReads.isNotEmpty() && now - recentReads.first() > BUSY_WINDOW_MS) recentReads.removeFirst()
        val gap = when {
            recentReads.size >= BUSY_READS -> BUSY_GAP_MS
            onlyProgress -> PROGRESS_GAP_MS
            else -> GAP_MS
        }
        val earliest = maxOf(requested + SETTLE_MS, (lastReadAt ?: Long.MIN_VALUE / 2) + gap)
        return (earliest - now).coerceAtLeast(0L)
    }

    /** Takes what is waiting; a change heard after this needs another read. */
    @Synchronized
    fun readStarted() {
        requestedAt = null
        recentReads.addLast(clock())
    }

    @Synchronized
    fun readEnded() {
        lastReadAt = clock()
    }

    @Synchronized
    fun clear() {
        requestedAt = null
    }

    companion object {
        const val SETTLE_MS = 300L
        const val GAP_MS = 2_500L
        const val PROGRESS_GAP_MS = 10_000L

        // A device that keeps saving by mistake must not keep all the others loading.
        const val BUSY_WINDOW_MS = 10 * 60 * 1000L
        const val BUSY_READS = 40
        const val BUSY_GAP_MS = 60_000L
    }
}
