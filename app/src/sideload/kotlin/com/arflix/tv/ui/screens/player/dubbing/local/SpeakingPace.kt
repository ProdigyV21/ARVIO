package com.arflix.tv.ui.screens.player.dubbing.local

/**
 * How long this device takes to speak. One that is far too slow would never catch up with a film:
 * that goes on without its dub, and a line would be heard now and then.
 */
internal class SpeakingPace {
    /** Slow lines in a row: a device that is busy for a moment, as when a film is opened, gets over it. */
    private var slowLines = 0
    private var slowMs = 0L

    fun add(spokenMs: Long, tookMs: Long) {
        if (tookMs > spokenMs * MOST_WORK) {
            slowLines++
            slowMs += tookMs
        } else {
            slowLines = 0
            slowMs = 0L
        }
    }

    val isHopeless: Boolean get() = slowLines >= MIN_LINES && slowMs >= MIN_WORK_MS

    private companion object {
        const val MIN_LINES = 2
        const val MIN_WORK_MS = 15_000L
        /** Seconds of work for a second of speech. In most films people speak less than half of the time. */
        const val MOST_WORK = 2.5
    }
}
