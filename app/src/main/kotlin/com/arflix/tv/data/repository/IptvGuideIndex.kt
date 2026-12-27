package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val LargeListMemoryGuideLimit = 512
private const val LargeListMemoryFavoriteGuideLimit = 256

internal fun IptvRepository.abortLargeEpgWorkIfInteractive(channelCount: Int) {
    if (channelCount > LargeIptvListChannelCount && liveTvInteractive.get()) {
        throw kotlinx.coroutines.CancellationException(
            "Large EPG work deferred while Live TV is interactive"
        )
    }
}

internal fun IptvRepository.isLargePersistedChannelSnapshot(config: IptvConfig, loadedChannelCount: Int): Boolean {
    if (loadedChannelCount > LargeIptvListChannelCount) return true
    val key = currentEpgIndexKey(config)
    val indexedCount = runCatching { channelStore.count(key) }.getOrDefault(loadedChannelCount)
    return indexedCount > LargeIptvListChannelCount
}

internal fun retainGuideForMemory(
    channels: List<IptvChannel>,
    nowNext: Map<String, IptvNowNext>,
    priorityChannelIds: Collection<String>
): Map<String, IptvNowNext> {
    if (nowNext.size <= LargeListMemoryGuideLimit) return nowNext
    val keepIds = LinkedHashSet<String>(LargeListMemoryGuideLimit)
    priorityChannelIds
        .asSequence()
        .filter { it.isNotBlank() && nowNext.containsKey(it) }
        .take(LargeListMemoryFavoriteGuideLimit)
        .forEach(keepIds::add)
    channels
        .asSequence()
        .map { it.id }
        .filter { it.isNotBlank() && nowNext.containsKey(it) }
        .take(LargeListMemoryGuideLimit - keepIds.size)
        .forEach(keepIds::add)
    return LinkedHashMap<String, IptvNowNext>(keepIds.size).apply {
        keepIds.forEach { channelId -> nowNext[channelId]?.let { put(channelId, it) } }
    }
}

private fun IptvRepository.cachedChannelLookup(): Map<String, IptvChannel> {
    val source = cachedChannels
    val current = cachedChannelsById
    if (cachedChannelsLookupSource === source && current.size == source.size) {
        return current
    }
    val rebuilt = source.associateBy { it.id }
    cachedChannelsLookupSource = source
    cachedChannelsById = rebuilt
    return rebuilt
}

internal fun IptvRepository.channelsForEpgRefresh(channelIds: Collection<String>): List<IptvChannel> {
    if (channelIds.isEmpty()) return emptyList()
    val lookup = cachedChannelLookup()
    val channels = ArrayList<IptvChannel>(channelIds.size)
    val missing = LinkedHashSet<String>()
    channelIds.forEach { id ->
        val trimmed = id.trim()
        if (trimmed.isBlank()) return@forEach
        val channel = lookup[trimmed]
        if (channel != null) {
            channels += channel
        } else {
            missing += trimmed
        }
    }
    if (missing.isNotEmpty()) {
        val indexed = runCatching { channelStore.getByIds(currentEpgIndexKey, missing) }
            .onFailure { error -> System.err.println("[EPG-Refresh] paged channel lookup failed: ${error.message}") }
            .getOrDefault(emptyList())
        if (indexed.isNotEmpty()) {
            channels += indexed
            System.err.println("[EPG-Refresh] hydrated ${indexed.size}/${missing.size} channels from paged store")
        }
    }
    return channels.distinctBy { it.id }
}

internal fun IptvRepository.reDeriveCachedNowNextImpl(channelIds: Set<String>): Map<String, IptvNowNext>? {
    val cached = cachedNowNext
    val nowMs = System.currentTimeMillis()
    val cachedChannelMetadata = cachedChannelLookup()
    val missingMetadataIds = channelIds.filter { it !in cachedChannelMetadata }
    val indexedMetadata = if (missingMetadataIds.isNotEmpty() && currentEpgIndexKey.isNotBlank()) {
        try {
            channelStore.getByIds(currentEpgIndexKey, missingMetadataIds).associateBy { it.id }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            System.err.println("[EPG-Index] Failed to read channel metadata: ${error.javaClass.simpleName}")
            emptyMap()
        }
    } else emptyMap()
    val channelsById = if (indexedMetadata.isEmpty()) cachedChannelMetadata else cachedChannelMetadata + indexedMetadata
    val missingIndexedIds = channelIds.filterTo(LinkedHashSet()) { channelId ->
        val guide = cached[channelId]
        !hasProgramData(guide) || shouldLoadIndexedGuide(guide, channelsById[channelId], nowMs)
    }
    val indexKey = currentEpgIndexKey
    if (missingIndexedIds.isNotEmpty() && indexKey.isNotBlank()) {
        val indexed = runCatching {
            epgIndex.loadNowNext(indexKey, missingIndexedIds)
        }.onFailure { error ->
            System.err.println("[EPG-Index] Failed to read guide index: ${error.message}")
        }.getOrDefault(emptyMap())
        if (indexed.isNotEmpty()) {
            indexed.forEach { (channelId, indexedGuide) ->
                cachedNowNext[channelId] = mergeCachedGuideSlice(cachedNowNext[channelId], indexedGuide)
            }
        }
    }
    if (cachedNowNext.isEmpty()) return null

    val result = mutableMapOf<String, IptvNowNext>()
    for (channelId in channelIds) {
        val existing = cachedNowNext[channelId] ?: continue
        val recentCutoff = recentCutoffForChannel(channelsById[channelId], nowMs)
        // Collect all known programs from the cached entry efficiently
        val allPrograms = java.util.ArrayList<IptvProgram>(
            (if (existing.now != null) 1 else 0) +
                (if (existing.next != null) 1 else 0) +
                (if (existing.later != null) 1 else 0) +
                existing.upcoming.size +
                existing.recent.size
        )
        existing.now?.let { allPrograms.add(it) }
        existing.next?.let { allPrograms.add(it) }
        existing.later?.let { allPrograms.add(it) }
        allPrograms.addAll(existing.upcoming)
        allPrograms.addAll(existing.recent)
        allPrograms.sortBy { it.startUtcMillis }

        var now: IptvProgram? = null
        var next: IptvProgram? = null
        var later: IptvProgram? = null
        val upcoming = java.util.ArrayList<IptvProgram>(epgUpcomingProgramLimit)
        val recent = java.util.ArrayList<IptvProgram>()

        if (allPrograms.isNotEmpty()) {
            var startIndex = allPrograms.binarySearch { it.startUtcMillis.compareTo(recentCutoff) }
            if (startIndex < 0) {
                startIndex = -(startIndex + 1)
            }

            // Walk backward to include programs starting before recentCutoff but ending after
            while (startIndex > 0 && allPrograms[startIndex - 1].endUtcMillis > recentCutoff) {
                startIndex--
            }

            for (i in startIndex until allPrograms.size) {
                val p = allPrograms[i]
                when {
                    p.endUtcMillis <= nowMs && p.endUtcMillis > recentCutoff -> {
                        addRecentCandidate(recent, p, recentProgramLimitForChannel(channelsById[channelId]))
                    }
                    p.isLive(nowMs) -> now = p
                    p.startUtcMillis > nowMs && next == null -> next = p
                    p.startUtcMillis > nowMs && later == null -> later = p
                    p.startUtcMillis > nowMs -> {
                        upcoming.add(p)
                        if (upcoming.size >= epgUpcomingProgramLimit) {
                            break // We have enough upcoming programs
                        }
                    }
                }
            }
        }

        result[channelId] = IptvNowNext(
            now = now,
            next = next,
            later = later,
            upcoming = upcoming,
            recent = recent
        )
    }
    if (result.isEmpty()) return null

    // Write back re-derived entries into cachedNowNext (in-place, no copy)
    cachedNowNext.putAll(result)

    return result
}

internal suspend fun IptvRepository.findCachedGuideProgramsByTitleImpl(
    patterns: List<String>,
    startMs: Long,
    endMs: Long,
): List<Pair<IptvChannel, IptvProgram>> = withContext(Dispatchers.IO) {
    if (patterns.isEmpty()) return@withContext emptyList()
    val config = runCatching { observeConfig().first() }.getOrNull() ?: return@withContext emptyList()
    val key = runCatching { currentEpgIndexKey(config) }.getOrDefault("")
    if (key.isBlank()) return@withContext emptyList()
    val rows = runCatching { epgIndex.findProgramsByTitle(key, patterns, startMs, endMs) }.getOrElse {
        if (it is kotlinx.coroutines.CancellationException) throw it
        emptyList()
    }
    if (rows.isEmpty()) return@withContext emptyList()
    val channels = runCatching { channelStore.getByIds(key, rows.mapTo(LinkedHashSet()) { it.first }) }
        .getOrDefault(emptyList())
    val byId = channels.associateBy { it.id }
    // Playlist order within one start time, so the same channel comes first on every lookup.
    val order = channels.withIndex().associate { (index, channel) -> channel.id to index }
    rows.filter { it.first in byId }
        .sortedWith(compareBy({ it.second.startUtcMillis }, { order.getValue(it.first) }))
        .map { (id, program) -> byId.getValue(id) to program }
}

/** Lets the stored channels and guide be read before Live TV was opened in this session. */
internal suspend fun IptvRepository.readyStoredGuide() {
    if (currentEpgIndexKey.isNotBlank()) return
    val config = observeConfig().first()
    if (hasAnyConfiguredSource(config)) ensureCacheOwnership(profileManager.getProfileIdSync(), config)
}

internal fun IptvRepository.indexedGuideWindowImpl(
    channelIds: Set<String>,
    startMs: Long,
    endMs: Long,
): Map<String, IptvNowNext> {
    if (channelIds.isEmpty() || startMs >= endMs) return emptyMap()
    val indexKey = currentEpgIndexKey
    if (indexKey.isBlank()) return emptyMap()
    val nowMs = System.currentTimeMillis()
    val totalStartedAt = android.os.SystemClock.elapsedRealtime()
    var databaseDurationMs = 0L
    return runCatching {
        buildMap {
            val databaseStartedAt = android.os.SystemClock.elapsedRealtime()
            val window = epgIndex.loadWindow(indexKey, channelIds, startMs, endMs)
            databaseDurationMs = android.os.SystemClock.elapsedRealtime() - databaseStartedAt
            window
                .forEach { (channelId, programs) ->
                if (programs.isEmpty()) return@forEach
                val sorted = programs
                    .asSequence()
                    .filter { it.endUtcMillis > it.startUtcMillis }
                    .distinctBy { "${it.startUtcMillis}|${it.endUtcMillis}|${it.title}" }
                    .sortedBy { it.startUtcMillis }
                    .toList()
                if (sorted.isEmpty()) return@forEach
                val now = sorted.lastOrNull { it.isLive(nowMs) }
                val future = sorted.filter { it.startUtcMillis > nowMs }
                val recent = sorted.filter { it.endUtcMillis <= nowMs }
                put(
                    channelId,
                    IptvNowNext(
                        now = now,
                        next = future.getOrNull(0),
                        later = future.getOrNull(1),
                        upcoming = future.take(96),
                        recent = recent.takeLast(IptvGuideHistory.MAX_PROGRAMS)
                    )
                )
            }
        }
    }.onFailure { error ->
        System.err.println("[EPG-Index] visible window read failed: ${error.message}")
    }.getOrDefault(emptyMap()).also { result ->
        System.err.println(
            "[EPG-IndexQuery] channels=${channelIds.size} matched=${result.size} " +
                "db=${databaseDurationMs}ms total=${android.os.SystemClock.elapsedRealtime() - totalStartedAt}ms"
        )
    }
}

internal fun IptvRepository.persistCurrentCacheSnapshot(config: IptvConfig, loadedAtMs: Long = System.currentTimeMillis()) {
    val channels = cachedChannels
    if (channels.isEmpty()) return
    val nowNext = cachedNowNext
    writeCache(
        config = config,
        channels = channels,
        nowNext = nowNext,
        loadedAtMs = loadedAtMs.coerceAtLeast(cachedPlaylistAt.coerceAtLeast(loadedAtMs))
    )
}

internal fun IptvRepository.persistEpgIndexAll(
    config: IptvConfig,
    nowNext: Map<String, IptvNowNext>,
    updatedAtMs: Long = System.currentTimeMillis()
) {
    if (!hasAnyProgramData(nowNext)) return
    abortLargeEpgWorkIfInteractive(nowNext.size)
    val startedAt = System.currentTimeMillis()
    runCatching {
        epgIndex.replaceAll(
            sourceKey = currentEpgIndexKey(config),
            nowNext = nowNext,
            updatedAtMs = updatedAtMs,
            // Only a large guide gives way to Live TV. A small one is written quickly,
            // and aborting it while the TV tab's mini player runs
            // threw away the whole freshly parsed guide (#1208).
            shouldAbort = { nowNext.size > LargeIptvListChannelCount && liveTvInteractive.get() }
        )
    }.onFailure { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
        System.err.println("[EPG-Index] Failed to replace guide index: ${error.message}")
    }.onSuccess {
        scheduleStorageMaintenance()
        System.err.println(
            "[IPTV-Timing] full guide index replace channels=${nowNext.size} " +
                "in ${System.currentTimeMillis() - startedAt}ms"
        )
    }
}

internal fun IptvRepository.persistEpgIndexChannels(
    config: IptvConfig,
    nowNext: Map<String, IptvNowNext>,
    updatedAtMs: Long = System.currentTimeMillis()
) {
    if (!hasAnyProgramData(nowNext)) return
    val startedAt = System.currentTimeMillis()
    runCatching {
        epgIndex.replaceChannels(currentEpgIndexKey(config), nowNext, updatedAtMs)
    }.onFailure { error ->
        System.err.println("[EPG-Index] Failed to update guide index: ${error.message}")
    }.onSuccess {
        if (nowNext.size >= 100) {
            System.err.println(
                "[IPTV-Timing] partial guide index replace channels=${nowNext.size} " +
                    "in ${System.currentTimeMillis() - startedAt}ms"
            )
        }
    }
}

internal fun IptvRepository.countIndexedGuideChannels(): Int {
    val indexKey = currentEpgIndexKey
    if (indexKey.isBlank()) return 0
    return runCatching { epgIndex.countChannelsWithPrograms(indexKey) }.getOrDefault(0)
}

internal fun IptvRepository.countIndexedGuidePrograms(): Int {
    val indexKey = currentEpgIndexKey
    if (indexKey.isBlank()) return 0
    return runCatching { epgIndex.countPrograms(indexKey) }.getOrDefault(0)
}
