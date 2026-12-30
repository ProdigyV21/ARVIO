package com.arflix.tv.ui.screens.player.dubbing.local

/**
 * How long this device takes to speak. One that is far too slow would never catch up with a film:
 * that goes on without its dub, and a line would be heard now and then. It is told about each of the
 * [linesAtOnce], from any thread: with three at a time a line may take three times as long.
 */
internal class SpeakingPace(private val linesAtOnce: Int) {
    /** Slow lines in a row: a device that is busy for a moment, as when a film is opened, gets over it. */
    private var slowLines = 0
    private var slowMs = 0L

    /** The voice is open. A device that takes this long for it is not given the time for a slow line as well. */
    @Synchronized
    fun onOpened(tookMs: Long) {
        if (tookMs >= SLOW_OPENING_MS) addSlow(tookMs)
    }

    @Synchronized
    fun onSpoken(spokenMs: Long, tookMs: Long) {
        if (isSlow(spokenMs, tookMs)) {
            addSlow(tookMs / linesAtOnce)
        } else {
            slowLines = 0
            slowMs = 0L
        }
    }

    /** A line that takes [lineMs] in the film was dropped, not ready after [tookMs]. */
    @Synchronized
    fun onDropped(lineMs: Long, tookMs: Long) {
        if (isSlow(lineMs, tookMs)) addSlow(tookMs / linesAtOnce)
    }

    /** Whether there is no use in going on with a line that takes [lineMs] in the film, not ready after [tookMs]. */
    @Synchronized
    fun isHopeless(lineMs: Long, tookMs: Long): Boolean =
        isSlow(lineMs, tookMs) && slowLines + 1 >= MIN_LINES && slowMs + tookMs / linesAtOnce >= MIN_WORK_MS

    private fun addSlow(tookMs: Long) {
        slowLines++
        slowMs += tookMs
    }

    private fun isSlow(speechMs: Long, tookMs: Long) = tookMs > speechMs * MOST_WORK * linesAtOnce

    private companion object {
        const val MIN_LINES = 2
        const val MIN_WORK_MS = 15_000L
        const val SLOW_OPENING_MS = 30_000L
        /** Seconds of work for a second of speech. In most films people speak less than half of the time. */
        const val MOST_WORK = 2.5
    }
}
