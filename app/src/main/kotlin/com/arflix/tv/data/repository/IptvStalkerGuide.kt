package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.util.appString
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val stalkerEpgCacheTtlMs = 5 * 60 * 1000L
private const val stalkerShortEpgCacheTtlMs = 2 * 60 * 1000L
private const val stalkerBulkProgramsPerChannelLimit = 16
private const val stalkerShortEpgFallbackConcurrency = 2

// Per-channel `get_short_epg` fallback (portals whose bulk EPG actions return
// nothing, e.g. get_simple_data_table/get_epg_info both empty - confirmed
// live). Only worth doing for small batches (the on-demand visible-guide
// refresh, typically tens of channels); a full-catalog backfill can be
// thousands of channels and would hammer the portal with that many
// individual requests, so it's skipped above this cap and that batch
// simply gets no EPG until it's requested via the on-demand path instead.
private const val stalkerShortEpgFallbackMaxChannels = 24

/**
 * Fetches now/next EPG data from every active Stalker portal and returns it keyed by
 * the same `stalker:<portalId>:<origId>` channel ids the portal's channel list already
 * uses (see [StalkerPortalSupport]) — no separate EPG-index source key needed, isolation
 * comes from the channel id prefix like everywhere else.
 */
internal suspend fun IptvRepository.fetchStalkerEpgForActivePortals(
    stalkerApis: Map<String, com.arflix.tv.data.api.StalkerApi>,
    stalkerChannels: List<IptvChannel>
): Map<String, IptvNowNext> {
    System.err.println("[Stalker-EPG] fetchStalkerEpgForActivePortals called: apis=${stalkerApis.keys} channels=${stalkerChannels.size}")
    if (stalkerApis.isEmpty() || stalkerChannels.isEmpty()) {
        System.err.println("[Stalker-EPG] Nothing to fetch (apis or channels empty), returning early")
        return emptyMap()
    }
    val nowMs = System.currentTimeMillis()
    val merged = ConcurrentHashMap<String, IptvNowNext>()
    coroutineScope {
        stalkerApis.entries.map { (portalId, api) ->
            async {
                val portalChannels = stalkerChannels.filter {
                    StalkerPortalSupport.portalIdFromChannelId(it.id) == portalId
                }
                if (portalChannels.isEmpty()) {
                    System.err.println("[Stalker-EPG] Portal $portalId: no channels in batch, skipping")
                    return@async
                }
                // Stalker's ch_id is the portal's own numeric id, i.e. the last
                // segment of our "stalker:<portalId>:<origId>" channel id.
                val origIdToChannelId = portalChannels.associateBy(
                    keySelector = { it.id.substringAfterLast(':') },
                    valueTransform = { it.id }
                )
                val portalCacheKey = StalkerEpgPortalCacheKey(portalId, api.epgCacheIdentity)
                val cachedBulk = stalkerEpgCache[portalCacheKey]
                var programsByOriginalChannel = if (
                    cachedBulk != null && nowMs - cachedBulk.fetchedAtMs < stalkerEpgCacheTtlMs
                ) {
                    System.err.println(
                        "[Stalker-EPG] Portal $portalId: using cached getEpg() result " +
                            "(${cachedBulk.programsByChannel.size} channels, age=${nowMs - cachedBulk.fetchedAtMs}ms)"
                    )
                    cachedBulk.programsByChannel
                } else {
                    System.err.println("[Stalker-EPG] Portal $portalId: requesting getEpg() for ${portalChannels.size} channels")
                    val fetched = runCatching {
                        api.getEpg(
                            notBeforeEpochSeconds = nowMs / 1000L,
                            maxProgramsPerChannel = stalkerBulkProgramsPerChannelLimit
                        )
                    }.getOrElse { error ->
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        System.err.println("[Stalker-EPG] Portal $portalId EPG fetch failed: ${error.message}")
                        emptyList()
                    }
                    val compact = compactStalkerProgramsByChannel(fetched, nowMs)
                    stalkerEpgCache[portalCacheKey] = StalkerEpgCacheEntry(nowMs, compact)
                    compact
                }
                System.err.println(
                    "[Stalker-EPG] Portal $portalId: getEpg() retained " +
                        "${programsByOriginalChannel.size} channels"
                )

                // Bulk EPG actions confirmed empty on some portal builds -
                // fall back to get_short_epg per channel. Only for small
                // batches (see stalkerShortEpgFallbackMaxChannels comment).
                if (
                    programsByOriginalChannel.isEmpty() &&
                    origIdToChannelId.size <= stalkerShortEpgFallbackMaxChannels
                ) {
                    System.err.println(
                        "[Stalker-EPG] Portal $portalId: bulk EPG empty, falling back to " +
                            "get_short_epg for ${origIdToChannelId.size} channels"
                    )
                    val gate = Semaphore(stalkerShortEpgFallbackConcurrency)
                    val shortEpgResult = ConcurrentHashMap<String, List<IptvProgram>>()
                    coroutineScope {
                        origIdToChannelId.keys.map { origId ->
                            async {
                                gate.withPermit {
                                    val shortCacheKey = StalkerShortEpgCacheKey(portalCacheKey, origId)
                                    val cachedShort = stalkerShortEpgCache[shortCacheKey]
                                    val channelPrograms = if (
                                        cachedShort != null &&
                                        nowMs - cachedShort.fetchedAtMs < stalkerShortEpgCacheTtlMs
                                    ) {
                                        cachedShort.programs
                                    } else {
                                        val fetched = runCatching { api.getShortEpg(origId) }.getOrElse { error ->
                                            if (error is kotlinx.coroutines.CancellationException) throw error
                                            emptyList()
                                        }
                                        val compact = compactStalkerProgramsByChannel(fetched, nowMs)[origId].orEmpty()
                                        stalkerShortEpgCache[shortCacheKey] =
                                            StalkerShortEpgCacheEntry(nowMs, compact)
                                        compact
                                    }
                                    shortEpgResult[origId] = channelPrograms
                                }
                            }
                        }.awaitAll()
                    }
                    programsByOriginalChannel = shortEpgResult
                    System.err.println(
                        "[Stalker-EPG] Portal $portalId: get_short_epg fallback retained " +
                            "${programsByOriginalChannel.count { it.value.isNotEmpty() }} channels"
                    )
                }
                if (programsByOriginalChannel.isEmpty()) return@async

                var skippedUnknownChannel = 0
                programsByOriginalChannel.forEach { (originalChannelId, channelPrograms) ->
                    val channelId = origIdToChannelId[originalChannelId]
                    if (channelId == null) {
                        skippedUnknownChannel += channelPrograms.size
                        return@forEach
                    }
                    stalkerNowNextFromPrograms(channelPrograms, nowMs)?.let { merged[channelId] = it }
                }
                System.err.println(
                    "[Stalker-EPG] Portal $portalId: matched ${merged.size} channels, " +
                        "skippedUnknownChannel=$skippedUnknownChannel"
                )
            }
        }.awaitAll()
    }
    System.err.println("[Stalker-EPG] fetchStalkerEpgForActivePortals result: ${merged.size} channels with data")
    return merged
}

private fun IptvRepository.compactStalkerProgramsByChannel(
    programs: List<com.arflix.tv.data.api.StalkerApi.StalkerEpgProgram>,
    nowMs: Long
): Map<String, List<IptvProgram>> {
    val byChannel = LinkedHashMap<String, MutableList<IptvProgram>>()
    programs.forEach { program ->
        val channelId = program.chId?.takeIf { it.isNotBlank() } ?: return@forEach
        val startMs = program.startTimestamp?.toLongOrNull()?.let { it * 1000L } ?: return@forEach
        val stopMs = program.stopTimestamp?.toLongOrNull()?.let { it * 1000L } ?: return@forEach
        if (stopMs <= startMs || stopMs <= nowMs) return@forEach
        byChannel.getOrPut(channelId) { mutableListOf() } += IptvProgram(
            title = program.name?.takeIf { it.isNotBlank() }
                ?: context.appString(R.string.program_no_title),
            description = program.descr?.takeIf { it.isNotBlank() },
            startUtcMillis = startMs,
            endUtcMillis = stopMs
        )
    }
    return byChannel.mapValues { (_, channelPrograms) ->
        channelPrograms.sortedBy { it.startUtcMillis }
    }
}

/**
 * Compacts one channel's programs into a now/next slice. Unlike the Xtream/XMLTV
 * paths this keeps no "recent" history — Stalker catchup isn't in scope here (K10).
 */
internal fun IptvRepository.stalkerNowNextFromPrograms(programs: List<IptvProgram>, nowMs: Long): IptvNowNext? {
    val sorted = programs.sortedBy { it.startUtcMillis }
    var now: IptvProgram? = null
    var next: IptvProgram? = null
    var later: IptvProgram? = null
    val upcoming = mutableListOf<IptvProgram>()
    for (p in sorted) {
        when {
            p.isLive(nowMs) -> now = p
            p.startUtcMillis > nowMs && next == null -> next = p
            p.startUtcMillis > nowMs && later == null -> later = p
            p.startUtcMillis > nowMs -> {
                upcoming.add(p)
                if (upcoming.size >= epgUpcomingProgramLimit) break
            }
        }
    }
    if (now == null && next == null && later == null && upcoming.isEmpty()) return null
    return IptvNowNext(now = now, next = next, later = later, upcoming = upcoming)
}

internal fun IptvRepository.addChannelIdToLookup(
    target: MutableMap<String, MutableList<String>>,
    rawKey: String?,
    channelId: String
) {
    guideKeyCandidates(rawKey).forEach { key ->
        target.getOrPut(key) { mutableListOf() }.let { ids ->
            if (channelId !in ids) ids += channelId
        }
    }
}

internal fun IptvRepository.resolveChannelIdsFromLookup(
    lookup: Map<String, List<String>>,
    rawKey: String?
): List<String> {
    if (rawKey.isNullOrBlank()) return emptyList()
    val resolved = LinkedHashSet<String>()
    guideKeyCandidates(rawKey).forEach { key ->
        lookup[key]?.let { resolved.addAll(it) }
    }
    return resolved.toList()
}
