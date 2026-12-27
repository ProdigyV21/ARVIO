package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.repository.IptvRepository.EpgNotModifiedException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How long a channel a complete XMLTV parse had no programmes for is skipped by the visible-row fallback. */
private const val VisibleXmlKnownMissingMs = 30 * 60_000L
private const val VisibleXmlKnownMissingMaxEntries = 60_000
private const val xtreamVisibleShortEpgLimit = 96
private const val fullCatchupHistoryChannelLimit = 4

internal suspend fun IptvRepository.refreshEpgForChannelsImpl(
    channelIds: Set<String>,
    maxChannels: Int,
    preferFullCatchupHistory: Boolean,
): Map<String, IptvNowNext>? {
    if (channelIds.isEmpty()) return null
    return withContext(Dispatchers.IO) {
        val config = observeConfig().first()
        val requested = if (maxChannels > 0) {
            channelIds.take(maxChannels).toHashSet()
        } else {
            channelIds
        }
        val channels = channelsForEpgRefresh(requested).filter { isGuideAllowed(config, it) }
        System.err.println("[EPG-Refresh] refreshEpgForChannels: requested=${requested.size} resolved=${channels.size}")
        if (channels.isEmpty()) return@withContext null

        val channelsByCredentials = groupXtreamChannelsByCredentials(config, channels)
        val allChannelsByCredentials = groupXtreamChannelsByCredentials(
            config,
            (cachedChannels + channels).distinctBy { it.id }
        )
        val mergedNowNext = ConcurrentHashMap<String, IptvNowNext>()
        var totalListings = 0
        var totalErrors = 0

        channelsByCredentials.forEach { (creds, providerChannels) ->
            val providerCooldownKey = "${creds.baseUrl}|${creds.username}"
            val nowMs = System.currentTimeMillis()
            val useProviderCooldown = providerChannels.size >= startupShortEpgChannelLimit
            val cooldownUntil = if (useProviderCooldown) emptyShortEpgCooldownUntil[providerCooldownKey] ?: 0L else 0L
            if (cooldownUntil > nowMs && !preferFullCatchupHistory) {
                System.err.println(
                    "[EPG-Refresh] Skipping empty short EPG provider ${creds.baseUrl} " +
                        "for ${(cooldownUntil - nowMs) / 1000}s"
                )
                return@forEach
            }

            // Build lookups for this provider's channels only. Multi-playlist
            // setups may use different Xtream credentials per playlist.
            //
            // Xtream EPG responses are often keyed by epg_channel_id rather
            // than the exact stream_id. When a small visible refresh asks
            // for one variant first (for example NPO 1 4K), fan that guide
            // data out to same-provider channels sharing the same EPG id
            // (for example NPO 1 HD/SD) without collapsing channel rows or
            // mixing playback sources.
            val providerLookupChannels = allChannelsByCredentials[creds]
                ?.takeIf { it.isNotEmpty() }
                ?.let { allProviderChannels ->
                    scopedProviderGuideLookupChannels(providerChannels, allProviderChannels)
                }
                ?: providerChannels
            val epgIdToChannelIds = mutableMapOf<String, MutableList<String>>()
            val streamIdToChannelIds = mutableMapOf<String, MutableList<String>>()
            for (ch in providerLookupChannels) {
                ch.epgId?.let { eid ->
                    addChannelIdToLookup(epgIdToChannelIds, eid, ch.id)
                }
                ch.tvgName?.let { tvg ->
                    addChannelIdToLookup(epgIdToChannelIds, tvg, ch.id)
                }
                ch.variantKey?.let { key ->
                    addChannelIdToLookup(epgIdToChannelIds, key, ch.id)
                }
                resolveXtreamStreamId(ch)?.let { sid ->
                    streamIdToChannelIds.getOrPut(sid.toString()) { mutableListOf() }.add(ch.id)
                }
            }

            System.err.println(
                "[EPG-Refresh] Fetching short EPG for ${providerChannels.size} " +
                    "requested channels from ${creds.baseUrl}; sample=${describeEpgChannels(providerChannels)}"
            )

            val streamIds = providerChannels.mapNotNull { resolveXtreamStreamId(it) }
            var errors = 0
            val shouldUseFullCatchupHistory = preferFullCatchupHistory &&
                providerChannels.size <= fullCatchupHistoryChannelLimit
            val fullListings = if (shouldUseFullCatchupHistory) {
                fetchXtreamFullEpgListingsAsync(
                    creds = creds,
                    streamIds = streamIds,
                    timeoutMillis = xtreamFullCatchupEpgTimeout(streamIds.size)
                ) { _, hadError ->
                    if (hadError) errors++
                }
            } else {
                emptyList()
            }
            val allListings = fullListings.ifEmpty {
                fetchXtreamEpgListingsAsync(
                    creds = creds,
                    streamIds = streamIds,
                    timeoutMillis = xtreamShortEpgTimeout(streamIds.size),
                    listingLimit = if (providerChannels.size <= 128) {
                        xtreamVisibleShortEpgLimit
                    } else {
                        xtreamShortEpgLimit
                    },
                    allowUnboundedFallback = preferFullCatchupHistory
                ) { _, hadError ->
                    if (hadError) errors++
                }
            }
            totalListings += allListings.size
            totalErrors += errors
            System.err.println(
                "[EPG-Refresh] Provider done: ${allListings.size} listings, $errors errors " +
                    "fullCatchup=$shouldUseFullCatchupHistory"
            )

            if (allListings.isEmpty()) {
                if (errors == 0 && !preferFullCatchupHistory && useProviderCooldown) {
                    emptyShortEpgCooldownUntil[providerCooldownKey] =
                        System.currentTimeMillis() + 10 * 60_000L
                }
                return@forEach
            }
            emptyShortEpgCooldownUntil.remove(providerCooldownKey)

            val freshNowNext = buildNowNextFromXtreamListings(
                creds = creds,
                listings = allListings,
                epgIdToChannelIds = epgIdToChannelIds,
                streamIdToChannelIds = streamIdToChannelIds,
                channelsById = providerLookupChannels.associateBy { it.id },
                forceCatchupHistory = preferFullCatchupHistory
            )
            if (freshNowNext.isNotEmpty()) {
                mergedNowNext.putAll(freshNowNext)
            }
        }

        // Stalker channels never have Xtream credentials, so the loop above never
        // touches them - without this they'd silently fall through to the XMLTV
        // fallback below (which also can't help them) and this on-demand refresh,
        // used all over the visible guide/grid, would return nothing for them.
        val stalkerRequestedChannels = channels.filter {
            StalkerPortalSupport.portalIdFromChannelId(it.id) != null
        }
        System.err.println(
            "[EPG-Refresh] refreshEpgForChannels: batch=${channels.size} " +
                "stalkerChannels=${stalkerRequestedChannels.size} cachedStalkerApis=${cachedStalkerApis.keys}"
        )
        if (stalkerRequestedChannels.isNotEmpty()) {
            val stalkerFresh = runCatching {
                fetchStalkerEpgForActivePortals(stalkerSessionsFor(config, stalkerRequestedChannels), stalkerRequestedChannels)
            }.getOrElse { error ->
                System.err.println("[EPG-Refresh] fetchStalkerEpgForActivePortals threw: ${error.message}")
                emptyMap()
            }
            if (stalkerFresh.isNotEmpty()) {
                mergedNowNext.putAll(stalkerFresh)
            }
        }

        var indexedXmlChannels = emptySet<String>()
        if (!preferFullCatchupHistory) {
            val xtreamIds = channelsByCredentials.values.flatten().mapTo(HashSet()) { it.id }
            val missingXmlChannels = channels.filter { !hasProgramData(mergedNowNext[it.id]) }
            if (missingXmlChannels.isNotEmpty()) {
                val result = fetchVisibleXmlEpgForChannels(config, missingXmlChannels, xtreamIds)
                indexedXmlChannels = result.alreadyIndexed.filterTo(HashSet()) { !hasProgramData(mergedNowNext[it]) }
                result.guide.forEach { (id, guide) ->
                    if (!hasProgramData(mergedNowNext[id])) mergedNowNext[id] = guide
                }
            }
        }
        if (mergedNowNext.isEmpty()) return@withContext null

        // Merge into cache (in-place, no copy). Visible short EPG refreshes
        // only carry now/next/later slices, so replacing the whole entry
        // would wipe the richer catch-up history loaded for archive rows.
        val mergedForCache = mergedNowNext.mapValues { (channelId, fresh) ->
            mergeCachedGuideSlice(cachedNowNext[channelId], fresh)
        }
        cachedNowNext.putAll(mergedForCache)
        cachedEpgAt = System.currentTimeMillis()

        val toPersist = if (indexedXmlChannels.isEmpty()) mergedForCache else mergedForCache.filterKeys { it !in indexedXmlChannels }
        if (toPersist.isNotEmpty()) {
            persistEpgIndexChannels(config, toPersist, cachedEpgAt)
        }

        System.err.println(
            "[EPG-Refresh] Updated ${mergedForCache.size} channels in cache " +
                "from $totalListings listings, $totalErrors errors"
        )
        mergedForCache
    }
}

private fun IptvRepository.describeEpgChannels(channels: List<IptvChannel>, limit: Int = 4): String {
    if (channels.isEmpty()) return "[]"
    return channels
        .asSequence()
        .take(limit)
        .joinToString(prefix = "[", postfix = if (channels.size > limit) ", ...]" else "]") { channel ->
            val streamId = resolveXtreamStreamId(channel)?.toString().orEmpty()
            val epg = channel.epgId.orEmpty().take(32)
            val name = channel.name.replace('\n', ' ').take(36)
            "{id=${channel.id.take(48)}, stream=$streamId, epg=$epg, name=$name}"
        }
}

private data class VisibleXmlGuide(val guide: Map<String, IptvNowNext>, val alreadyIndexed: Set<String>)

private suspend fun IptvRepository.fetchVisibleXmlEpgForChannels(
    config: IptvConfig,
    channels: List<IptvChannel>,
    xtreamIds: Set<String>,
): VisibleXmlGuide {
    if (channels.isEmpty()) return VisibleXmlGuide(emptyMap(), emptySet())
    var candidates = resolveScopedEpgCandidates(config)
    if (candidates.none { candidate ->
            channelsForScopedEpgCandidate(candidate, channels, config).any { !candidate.providerFallback || it.id !in xtreamIds }
        }) {
        // No guide known yet: the playlist may name one in its #EXTM3U line, which is
        // never read when the channels come from the store instead of a playlist parse.
        val missingPlaylists = channels.mapTo(HashSet()) { it.id.substringBefore(':', missingDelimiterValue = "") }
        discoverEmbeddedEpgSourcesIfNeeded(activePlaylists(config).filter { it.id in missingPlaylists })
        candidates = resolveScopedEpgCandidates(config)
    }
    if (candidates.isEmpty()) return VisibleXmlGuide(emptyMap(), emptySet())

    val playlistKey = channels
        .asSequence()
        .map { it.id.substringBefore(':', missingDelimiterValue = "") }
        .filter { it.isNotBlank() }
        .distinct()
        .take(4)
        .joinToString(",")
    val channelKey = channels
        .asSequence()
        .map { it.id }
        .filter { it.isNotBlank() }
        .take(24)
        .joinToString(",")
        .hashCode()
    val cooldownKey = "${currentEpgIndexKey(config)}|$playlistKey|$channelKey|visible_xml"
    val nowMs = System.currentTimeMillis()
    val cooldownUntil = visibleXmlEpgCooldownUntil[cooldownKey] ?: 0L
    if (cooldownUntil > nowMs) {
        System.err.println(
            "[EPG-Refresh] Skipping XMLTV visible fallback for ${(cooldownUntil - nowMs) / 1000}s"
        )
        return VisibleXmlGuide(emptyMap(), emptySet())
    }
    visibleXmlEpgCooldownUntil[cooldownKey] = nowMs + 90_000L

    // The guide file is downloaded and read in full either way, and the same file may not be
    // fetched again for two minutes, so for a list small enough to hold keep every channel's
    // programmes: one download then fills the whole guide instead of only the visible rows.
    val guideChannels = smallListChannelsForGuide()
        ?.let { all -> (channels + all).distinctBy { it.id } }
        ?: channels
    val pending = channels.associateByTo(LinkedHashMap()) { it.id }
    val guide = LinkedHashMap<String, IptvNowNext>()
    val indexed = HashSet<String>()
    val attempts = HashMap<String?, Int>()
    // A public add-on guide that another batch is already downloading (or that a timeout
    // cut off) is no sign the guide is empty; ask again soon instead of after 5 minutes.
    var addonGuideNotRead = false
    for (candidate in candidates) {
        if (pending.isEmpty()) break
        val count = attempts.getOrDefault(candidate.attemptKey, 0)
        if (count >= 2) continue
        val requested = channelsForScopedEpgCandidate(candidate, pending.values.toList(), config)
            .filter { !candidate.providerFallback || it.id !in xtreamIds }
            .filter { (visibleXmlEpgKnownMissingUntil["${candidate.url}|${it.id}"] ?: 0L) <= nowMs }
        if (requested.isEmpty()) continue
        // A public add-on guide is read for every add-on channel of its country, so one
        // download fills them all instead of only the rows on screen.
        val candidateChannels = channelsForScopedEpgCandidate(
            candidate,
            if (candidate.addonGuide != null) (guideChannels + allAddonChannels()).distinctBy { it.id } else guideChannels,
            config
        ).filter { !candidate.providerFallback || it.id !in xtreamIds }
        attempts[candidate.attemptKey] = count + 1
        System.err.println("[EPG-Refresh] XMLTV fallback for ${requested.size} missing channels")
        var isCached = false
        var parseCompleted = false
        val parsed = runCatching {
            guideRequestBudget.request(candidate.url) {
                // A cold public guide download (a few MB) needs longer than a provider's.
                // 30 s for a provider guide: an 18 MB TVHeadend XMLTV can take longer
                // than 12 s to read on a slow TV box, and a cut-off read waits 5 minutes (#1208).
                withTimeoutOrNull(if (candidate.addonGuide != null) 60_000L else 30_000L) {
                    val jobContext = currentCoroutineContext()
                    runInterruptible(Dispatchers.IO) {
                        fetchAndParseEpg(
                            candidate.url,
                            candidateChannels,
                            notModifiedCheckChannels = requested,
                        ) { jobContext.ensureActive() }.also { parseCompleted = true }
                    }
                }
            } ?: emptyMap()
        }.recover { error ->
            if (error is EpgNotModifiedException) {
                System.err.println("[EPG-Refresh] XMLTV visible fallback candidate is unchanged (HTTP 304). Loading existing index...")
                isCached = true
                runCatching {
                    epgIndex.loadNowNext(
                        sourceKey = currentEpgIndexKey(config),
                        channelIds = candidateChannels.map { it.id }.toSet()
                    )
                }.getOrDefault(emptyMap())
            } else {
                throw error
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            System.err.println("[EPG-Refresh] XMLTV visible fallback failed: ${error.message}")
        }.getOrDefault(emptyMap())

        parsed.forEach { (id, data) ->
            if (hasProgramData(data) && guide.putIfAbsent(id, data) == null) {
                if (isCached) indexed.add(id)
                pending.remove(id)
            }
        }
        if (parseCompleted) rememberXmlGuideMisses(candidate.url, requested, parsed)
        else if (candidate.addonGuide != null && !isCached) addonGuideNotRead = true
    }

    visibleXmlEpgCooldownUntil[cooldownKey] = System.currentTimeMillis() +
        if (guide.isEmpty() && !addonGuideNotRead) 5 * 60_000L else 30_000L
    return VisibleXmlGuide(guide, indexed)
}

/** Requested channels a completed parse of [url] gave no programmes are not asked for again for a while. */
private fun IptvRepository.rememberXmlGuideMisses(url: String, requested: List<IptvChannel>, parsed: Map<String, IptvNowNext>) {
    val now = System.currentTimeMillis()
    if (visibleXmlEpgKnownMissingUntil.size > VisibleXmlKnownMissingMaxEntries) {
        visibleXmlEpgKnownMissingUntil.entries.removeIf { it.value <= now }
        if (visibleXmlEpgKnownMissingUntil.size > VisibleXmlKnownMissingMaxEntries) visibleXmlEpgKnownMissingUntil.clear()
    }
    val until = now + VisibleXmlKnownMissingMs
    requested.forEach { channel ->
        if (!hasProgramData(parsed[channel.id])) visibleXmlEpgKnownMissingUntil["$url|${channel.id}"] = until
    }
}

/** The add-on channels of the active list: in memory, or in the channel store of a large playlist. */
private fun IptvRepository.allAddonChannels(): List<IptvChannel> {
    val inMemory = cachedChannels.filter { AddonLiveChannels.isAddonChannelId(it.id) }
    val key = currentEpgIndexKey
    if (key.isBlank()) return inMemory
    val stored = runCatching {
        val ids = channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX)
        if (ids.isEmpty() || ids.size == inMemory.size) emptyList() else channelStore.getByIds(key, ids)
    }.getOrDefault(emptyList())
    return if (stored.isEmpty()) inMemory else (inMemory + stored).distinctBy { it.id }
}

/** Every channel of the active list when it is at most [LargeIptvListChannelCount], else null. */
private fun IptvRepository.smallListChannelsForGuide(): List<IptvChannel>? {
    val key = currentEpgIndexKey
    if (key.isBlank()) return null
    val count = pagedChannelStoreCount()
    if (count <= 0 || count > LargeIptvListChannelCount) return null
    return runCatching { channelStore.loadAll(key) }.getOrNull()?.takeIf { it.isNotEmpty() }
}
