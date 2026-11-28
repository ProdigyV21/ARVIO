package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvGuideHistory

/** Fullscreen and quick-zap must see the same indexed schedules as the grid. */
internal fun resolveFullscreenGuide(
    channelId: String?,
    snapshot: Map<String, IptvNowNext>,
    indexed: Map<String, IptvNowNext>,
    nowMs: Long,
): IptvNowNext? {
    if (channelId == null) return null
    val fresh = snapshot[channelId]
    val local = indexed[channelId]
    return mergeGuideSlices(fresh, local, nowMs)
}

internal fun mergeGuideSlices(primary: IptvNowNext?, secondary: IptvNowNext?, nowMs: Long): IptvNowNext? {
    if (primary == null) return secondary?.atTime(nowMs)
    if (secondary == null) return primary.atTime(nowMs)
    GuideSliceMergeCache.get(primary, secondary, nowMs)?.let { return it }
    // Merge before rebasing: an old snapshot's "now" must not hide the index's
    // newer live programme just because both occupy the same field.
    val programs = IptvGuideHistory.mergePrograms(
        secondary.recent + listOfNotNull(secondary.now, secondary.next, secondary.later) + secondary.upcoming,
        primary.recent + listOfNotNull(primary.now, primary.next, primary.later) + primary.upcoming,
    )
    // mergePrograms already returns distinct programmes sorted by start.
    return sortedProgramsAt(programs, nowMs).also { GuideSliceMergeCache.put(primary, secondary, nowMs, it) }
}

/**
 * The guide merges the same two slices for a row again and again: when the row composes, on
 * every up/down step that lands on it, and in the fullscreen guide. On a 50k-channel TV that
 * repeated merge was ~11% of the main thread while scrolling. Slices are immutable snapshots,
 * so a hit is matched by identity (and clock), never by deep comparison.
 */
private object GuideSliceMergeCache {
    private const val SIZE = 128
    private val primaries = arrayOfNulls<IptvNowNext>(SIZE)
    private val secondaries = arrayOfNulls<IptvNowNext>(SIZE)
    private val clocks = LongArray(SIZE)
    private val results = arrayOfNulls<IptvNowNext>(SIZE)
    private var next = 0

    @Synchronized
    fun get(primary: IptvNowNext, secondary: IptvNowNext, nowMs: Long): IptvNowNext? {
        for (i in 0 until SIZE) {
            if (primaries[i] === primary && secondaries[i] === secondary && clocks[i] == nowMs) return results[i]
        }
        return null
    }

    @Synchronized
    fun put(primary: IptvNowNext, secondary: IptvNowNext, nowMs: Long, result: IptvNowNext) {
        primaries[next] = primary
        secondaries[next] = secondary
        clocks[next] = nowMs
        results[next] = result
        next = (next + 1) % SIZE
    }
}

private fun sortedProgramsAt(programs: List<com.arflix.tv.data.model.IptvProgram>, nowMs: Long): IptvNowNext {
    val future = programs.filter { it.startUtcMillis > nowMs }
    return IptvNowNext(
        now = programs.lastOrNull { it.isLive(nowMs) },
        next = future.getOrNull(0),
        later = future.getOrNull(1),
        upcoming = future,
        recent = programs.filter { it.endUtcMillis <= nowMs },
    )
}

/** Rebase cached schedules on the clock, without fetching or discarding archive data. */
internal fun IptvNowNext.atTime(nowMs: Long): IptvNowNext {
    val programs = (recent + listOfNotNull(now, next, later) + upcoming)
        .distinctBy { Triple(it.startUtcMillis, it.endUtcMillis, it.title) }
        .sortedBy { it.startUtcMillis }
    val future = programs.filter { it.startUtcMillis > nowMs }
    return copy(
        now = programs.lastOrNull { it.isLive(nowMs) },
        next = future.getOrNull(0),
        later = future.getOrNull(1),
        upcoming = future,
        recent = programs.filter { it.endUtcMillis <= nowMs },
    )
}

/** Retains neighbouring windows, but never the entire provider's guide in the UI heap. */
internal fun retainGuideWindows(
    previous: Map<String, IptvNowNext>,
    fresh: Map<String, IptvNowNext>,
    requested: Set<String>,
    limit: Int = 1000,
): Map<String, IptvNowNext> = LinkedHashMap(previous).apply {
    requested.forEach { id ->
        val old = remove(id)
        val next = fresh[id]?.takeIf {
            it.now != null || it.next != null || it.later != null || it.upcoming.isNotEmpty() || it.recent.isNotEmpty()
        } ?: old
        if (next != null) put(id, next)
    }
    while (size > limit) remove(keys.first())
}

internal class LiveWindowRecovery(private val clock: () -> Long) {
    private var lastRecoveryAt: Long? = null

    fun claim(isCatchup: Boolean): Boolean {
        if (isCatchup) return false
        val now = clock()
        if (lastRecoveryAt?.let { now - it < 60_000L } == true) return false
        lastRecoveryAt = now
        return true
    }
}
