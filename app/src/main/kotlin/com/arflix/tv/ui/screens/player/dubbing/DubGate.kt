package com.arflix.tv.ui.screens.player.dubbing

import kotlin.math.abs

/** Why the dub is not heard for the moment. */
internal enum class DubGap {
    /** The film stands still until it is there. */
    WAITING,
    /** It did not come in time, so the film goes on without it. */
    LATE,
    /** The model would not write this part. */
    REFUSED,
    /** It cannot be sped up along with the film. */
    SPEED,
}

/**
 * Keeps the film waiting until its dub is there: after a start or a seek ([arm]), so that it begins
 * in the dubbed language, and where it would overtake the dub ([interrupt]). Never for long:
 * without an answer the film goes on by itself.
 *
 * [arm] and [holds] come from the player's own thread or the one that dubs, the rest from any.
 */
internal class DubGate(
    private val nowMs: () -> Long,
    private val log: (String) -> Unit = {},
    /** How much of a film that waits is loaded at most. */
    private val mostLoadedUs: Long = MOST_LOADED_US,
    /** Whether the film can play on from a place with its dub. */
    private val isReady: (positionUs: Long) -> Boolean,
) {
    @Volatile private var armed = false
    @Volatile private var armedAtMs = 0L
    private var waitingSinceMs = NONE

    /** Where the film waits; [NONE] until the player has said so. */
    @Volatile var heldAtUs = NONE
        private set

    /** Where the film waited when the player had no room for more of it. */
    @Volatile private var fullAtUs = NONE

    /** The player has no room for more of the film that waits. */
    val isFull: Boolean
        get() = fullAtUs.let { it != NONE && abs(it - heldAtUs) < SAME_PLACE_US }

    /** How long the film may wait. */
    @Volatile var maxWaitMs = MAX_WAIT_MS

    val isHolding: Boolean get() = armed && nowMs() - armedAtMs < MAX_ARMED_MS

    @Volatile private var isInterruption = false

    /** The film has to stop in the middle. Some of the sound after that place is already on its way out. */
    val stopsFilm: Boolean get() = isInterruption && isHolding

    /** The film went on without its dub, which did not come in time. It is not stopped again before there is one. */
    @Volatile var gaveUp = false
        private set

    /** The film is about to start from another place. */
    @Synchronized
    fun arm() {
        heldAtUs = NONE
        fullAtUs = NONE
        waitingSinceMs = NONE
        armedAtMs = nowMs()
        isInterruption = false
        gaveUp = false
        armed = true
    }

    /** The film is about to overtake its dub. */
    @Synchronized
    fun interrupt(): Boolean {
        if (armed || gaveUp) return false
        arm()
        isInterruption = true
        log("the film waits for its dub")
        return true
    }

    /** The film plays and its dub is there. */
    fun onDubbed() {
        gaveUp = false
    }

    @Synchronized
    fun release() {
        armed = false
        heldAtUs = NONE
        fullAtUs = NONE
    }

    /** The player has loaded as much as it has room for while the film waits. */
    fun onMemoryFull() {
        fullAtUs = heldAtUs
    }

    /**
     * Whether a film that waits is to be loaded no further than [timeUs], as that would only fill the
     * memory. After a few quick jumps it is the last place that counts: it may still have to load all.
     */
    fun stopsLoading(timeUs: Long): Boolean {
        val heldAtUs = heldAtUs
        if (!isHolding || heldAtUs == NONE) return false
        // With less than that the player could not start, however long it waits.
        return timeUs > heldAtUs + if (isFull) LEAST_LOADED_US else mostLoadedUs
    }

    /** The film is seen playing, so there is nothing to hold any more. */
    fun onPlaying() {
        if (!armed || nowMs() - armedAtMs <= SETTLE_MS) return
        // It could not be stopped, so there is no use in trying that again and again.
        if (isInterruption) gaveUp = true
        release()
    }

    /** Whether the film, now at [positionUs], has to wait. [couldStart]: it only waits for the dub. */
    @Synchronized
    fun holds(positionUs: Long, couldStart: Boolean): Boolean {
        if (!isHolding) return false
        val now = nowMs()
        if (couldStart && waitingSinceMs == NONE) waitingSinceMs = now
        val waited = if (waitingSinceMs == NONE) 0L else now - waitingSinceMs
        val ready = couldStart && isReady(positionUs)
        if (ready || waited > maxWaitMs) {
            log("the film goes on at ${positionUs / 1_000}ms after waiting ${waited}ms" + if (ready) "" else ", without its dub")
            release()
            gaveUp = !ready
            return false
        }
        heldAtUs = positionUs
        return true
    }

    companion object {
        const val NONE = Long.MIN_VALUE
        const val MAX_WAIT_MS = 25_000L
        private const val MAX_ARMED_MS = 60_000L
        private const val SETTLE_MS = 1_000L
        /** The player and the dub do not name the place where the film waits to the millisecond. */
        private const val SAME_PLACE_US = 1_000_000L
        private const val LEAST_LOADED_US = 1_000_000L
        const val MOST_LOADED_US = 20_000_000L
    }
}

/**
 * Notices a film that overtakes its dub again and again. That happens where the player has room for
 * a few seconds of film only (a full 4K disc copy on a small TV box), less than a dub takes to make.
 * And one that has gone on without its dub for long, as the device that speaks it is too slow.
 */
internal class DubPace(private val nowMs: () -> Long) {
    private val stops = ArrayDeque<Long>()
    private var lateMs = 0L
    private var lastMs = 0L

    /** The film had to be stopped. True: so often lately that nobody would want to watch on like this. */
    fun isTooSlow(): Boolean {
        stops.addLast(nowMs())
        while (stops.size > MOST_STOPS) stops.removeFirst()
        return stops.size == MOST_STOPS && stops.last() - stops.first() < WITHIN_MS
    }

    /** Asked again and again while the film plays. [late]: without its dub. True: for longer than [longestMs]. */
    fun isLateFor(longestMs: Long, late: Boolean): Boolean {
        val now = nowMs()
        // A film that was paused in between was not heard.
        lateMs = if (late) lateMs + (now - lastMs).coerceAtMost(LONGEST_TICK_MS) else 0L
        lastMs = now
        return lateMs > longestMs
    }

    private companion object {
        const val MOST_STOPS = 4
        const val WITHIN_MS = 90_000L
        const val LONGEST_TICK_MS = 1_000L
    }
}
