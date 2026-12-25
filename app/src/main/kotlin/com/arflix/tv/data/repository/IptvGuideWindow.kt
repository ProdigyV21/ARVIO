package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import java.util.concurrent.ConcurrentHashMap

private const val epgRecentProgramLimit = 2
// Upper bound only: each channel still keeps just its own archive days (30 min without catch-up).
internal val xmlTvPastWindowMs = IptvGuideHistory.MAX_WINDOW_MS
private const val indexedGuideFutureWarmMs = 6L * 60L * 60_000L
private val catchupRecentProgramLimit = IptvGuideHistory.MAX_PROGRAMS

internal fun IptvRepository.buildParsedNowNextResult(
    channels: List<IptvChannel>,
    nowCandidates: Map<String, IptvProgram?>,
    upcomingCandidates: Map<String, List<IptvProgram>>,
    recentCandidates: Map<String, List<IptvProgram>>
): ConcurrentHashMap<String, IptvNowNext> {
    val result = ConcurrentHashMap<String, IptvNowNext>(channels.size)
    channels.forEach { channel ->
        val future = upcomingCandidates[channel.id].orEmpty()
        val recent = recentCandidates[channel.id].orEmpty().sortedBy { it.startUtcMillis }
        val nowNext = IptvNowNext(
            now = nowCandidates[channel.id],
            next = future.getOrNull(0),
            later = future.getOrNull(1),
            upcoming = future,
            recent = recent
        )
        if (hasProgramData(nowNext)) {
            result[channel.id] = nowNext
        }
    }
    return result
}

internal fun pickNow(existing: IptvProgram?, candidate: IptvProgram, nowUtcMillis: Long): IptvProgram? {
    if (!candidate.isLive(nowUtcMillis)) return existing
    if (existing == null) return candidate
    return if (candidate.startUtcMillis >= existing.startUtcMillis) candidate else existing
}

internal fun addUpcomingCandidate(
    upcoming: MutableList<IptvProgram>,
    candidate: IptvProgram,
    limit: Int
) {
    val duplicate = upcoming.any {
        it.startUtcMillis == candidate.startUtcMillis &&
            it.endUtcMillis == candidate.endUtcMillis &&
            it.title.equals(candidate.title, ignoreCase = true)
    }
    if (duplicate) return

    val insertIndex = upcoming.indexOfFirst {
        candidate.startUtcMillis < it.startUtcMillis ||
            (candidate.startUtcMillis == it.startUtcMillis && candidate.endUtcMillis > it.endUtcMillis)
    }
    if (insertIndex >= 0) {
        upcoming.add(insertIndex, candidate)
    } else {
        upcoming.add(candidate)
    }
    while (upcoming.size > limit) {
        upcoming.removeAt(upcoming.lastIndex)
    }
}

internal fun addRecentCandidate(
    recent: MutableList<IptvProgram>,
    candidate: IptvProgram,
    limit: Int
) {
    val duplicate = recent.any {
        it.startUtcMillis == candidate.startUtcMillis &&
            it.endUtcMillis == candidate.endUtcMillis &&
            it.title.equals(candidate.title, ignoreCase = true)
    }
    if (duplicate) return

    val insertIndex = recent.indexOfFirst {
        candidate.startUtcMillis < it.startUtcMillis ||
            (candidate.startUtcMillis == it.startUtcMillis && candidate.endUtcMillis > it.endUtcMillis)
    }
    if (insertIndex >= 0) {
        recent.add(insertIndex, candidate)
    } else {
        recent.add(candidate)
    }
    while (recent.size > limit) {
        recent.removeAt(0)
    }
}

internal fun recentProgramLimitForChannel(channel: IptvChannel?, forceCatchupHistory: Boolean = false): Int {
    return if (forceCatchupHistory || effectiveCatchupDays(channel) > 0) {
        catchupRecentProgramLimit
    } else {
        epgRecentProgramLimit
    }
}

internal fun recentCutoffForChannel(
    channel: IptvChannel?,
    nowUtcMillis: Long,
    forceCatchupHistory: Boolean = false
): Long {
    val catchupDays = effectiveCatchupDays(channel, forceCatchupHistory)
    return if (catchupDays > 0) {
        nowUtcMillis - catchupDays * 24L * 60L * 60_000L
    } else {
        nowUtcMillis - 30L * 60_000L
    }
}

internal fun oldestRecentCutoff(
    channels: Collection<IptvChannel>,
    nowUtcMillis: Long,
    forceCatchupHistory: Boolean = false
): Long {
    val maxCatchupDays = channels.maxOfOrNull { effectiveCatchupDays(it, forceCatchupHistory) } ?: 0
    return if (maxCatchupDays > 0) {
        nowUtcMillis - maxCatchupDays * 24L * 60L * 60_000L
    } else {
        nowUtcMillis - 30L * 60_000L
    }
}

internal fun xmlTvRecentCutoff(channels: Collection<IptvChannel>, nowUtcMillis: Long): Long {
    return maxOf(oldestRecentCutoff(channels, nowUtcMillis), nowUtcMillis - xmlTvPastWindowMs)
}

internal fun buildRecentCutoffByChannelId(
    channels: Collection<IptvChannel>,
    nowUtcMillis: Long
): Map<String, Long> {
    return channels.associate { channel ->
        channel.id to maxOf(recentCutoffForChannel(channel, nowUtcMillis), nowUtcMillis - xmlTvPastWindowMs)
    }
}

internal fun buildRecentLimitByChannelId(channels: Collection<IptvChannel>): Map<String, Int> {
    return channels.associate { channel -> channel.id to recentProgramLimitForChannel(channel) }
}

internal fun effectiveCatchupDays(channel: IptvChannel?, forceCatchupHistory: Boolean = false): Int {
    return IptvGuideHistory.days(channel, forceCatchupHistory)
}

internal fun shouldLoadIndexedGuide(item: IptvNowNext?, channel: IptvChannel?, nowMs: Long): Boolean {
    if (item == null) return true
    return !hasEnoughFutureGuide(item, nowMs) || !hasEnoughCatchupHistory(item, channel, nowMs)
}

private fun hasEnoughFutureGuide(item: IptvNowNext, nowMs: Long): Boolean {
    val future = buildList {
        item.next?.let(::add)
        item.later?.let(::add)
        addAll(item.upcoming)
    }
        .asSequence()
        .filter { it.endUtcMillis > nowMs && it.startUtcMillis > nowMs }
        .distinctBy { programKey(it) }
        .sortedBy { it.startUtcMillis }
        .toList()
    if (future.size >= 6) return true
    val farthestEnd = future.maxOfOrNull { it.endUtcMillis } ?: item.now?.endUtcMillis ?: 0L
    return farthestEnd - nowMs >= indexedGuideFutureWarmMs
}

private fun hasEnoughCatchupHistory(item: IptvNowNext, channel: IptvChannel?, nowMs: Long): Boolean {
    val days = effectiveCatchupDays(channel)
    return IptvGuideHistory.hasCoverage(item, days * IptvGuideHistory.DAY_MS, nowMs)
}

internal fun mergeCachedGuideSlice(existing: IptvNowNext?, fresh: IptvNowNext): IptvNowNext {
    return IptvGuideHistory.mergeSchedules(existing, fresh, epgUpcomingProgramLimit)
}

private fun programKey(program: IptvProgram): String {
    return "${program.startUtcMillis}|${program.endUtcMillis}|${program.title}"
}

internal fun IptvRepository.hasAnyProgramData(nowNext: Map<String, IptvNowNext>): Boolean {
    if (nowNext.isEmpty()) return false
    return nowNext.values.any { item -> hasProgramData(item) }
}

internal fun IptvRepository.epgCoverageRatio(channels: List<IptvChannel>, nowNext: Map<String, IptvNowNext>): Float {
    if (channels.isEmpty() || nowNext.isEmpty()) return 0f
    val covered = channels.count { ch ->
        hasProgramData(nowNext[ch.id])
    }
    return covered.toFloat() / channels.size.toFloat()
}
