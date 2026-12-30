package com.arflix.tv.ui.screens.player.dubbing.local

/**
 * How long this device takes to speak. One that is far too slow would never catch up with a film:
 * that goes on without its dub, and a line would be heard now and then.
 */
internal class SpeakingPace {
    /** Slow lines in a row: a device that is busy for a moment, as when a film is opened, gets over it. */
    private var slowLines = 0
    private var slowMs = 0L

    /** The voice is open. A device that takes this long for it is not given the time for a slow line as well. */
    fun onOpened(tookMs: Long) {
        if (tookMs >= SLOW_OPENING_MS) addSlow(tookMs)
    }

    fun onSpoken(spokenMs: Long, tookMs: Long) {
        if (isSlow(spokenMs, tookMs)) {
            addSlow(tookMs)
        } else {
            slowLines = 0
            slowMs = 0L
        }
    }

    /** A line that takes [lineMs] in the film was dropped, not ready after [tookMs]. */
    fun onDropped(lineMs: Long, tookMs: Long) {
        if (isSlow(lineMs, tookMs)) addSlow(tookMs)
    }

    /** Whether there is no use in going on with a line that takes [lineMs] in the film, not ready after [tookMs]. */
    fun isHopeless(lineMs: Long, tookMs: Long): Boolean =
        isSlow(lineMs, tookMs) && slowLines + 1 >= MIN_LINES && slowMs + tookMs >= MIN_WORK_MS

    private fun addSlow(tookMs: Long) {
        slowLines++
        slowMs += tookMs
    }

    private fun isSlow(speechMs: Long, tookMs: Long) = tookMs > speechMs * MOST_WORK

    private companion object {
        const val MIN_LINES = 2
        const val MIN_WORK_MS = 15_000L
        const val SLOW_OPENING_MS = 30_000L
        /** Seconds of work for a second of speech. In most films people speak less than half of the time. */
        const val MOST_WORK = 2.5
    }
}
