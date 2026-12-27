package com.arflix.tv.data.repository

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.edit
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.appString
import com.google.gson.JsonObject
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

internal const val xtreamShortEpgLimit = 24
private const val xtreamShortEpgBatchSize = 1024
private const val xtreamShortEpgConcurrency = 2

/**
 * Resolves a listing's [startMs, stopMs] window, reusing memoized values
 * from [trimXtreamListingsToGuideWindow] when present. Resolution order
 * (epoch timestamp, then datetime string) matches the previous inline code.
 */
private fun XtreamEpgListing.windowMs(): Pair<Long, Long>? {
    val startMs = resolvedStartMs
        ?: startTimestamp?.toLongOrNull()?.let { it * 1000L }
        ?: parseXtreamDateTime(start)
        ?: return null
    val stopMs = resolvedStopMs
        ?: stopTimestamp?.toLongOrNull()?.let { it * 1000L }
        ?: parseXtreamDateTime(end)
        ?: return null
    return startMs to stopMs
}

private fun IptvRepository.parseXtreamListingsFromJson(response: JsonObject?): List<XtreamEpgListing> {
    val listingsElement = response?.get("epg_listings") ?: return emptyList()
    return when {
        listingsElement.isJsonArray -> listingsElement.asJsonArray.mapNotNull { it.toXtreamEpgListingOrNull() }
        listingsElement.isJsonObject -> listingsElement.asJsonObject.entrySet()
            .asSequence()
            .mapNotNull { it.value.toXtreamEpgListingOrNull() }
            .toList()
        else -> emptyList()
    }
}

private fun trimXtreamListingsToGuideWindow(
    listings: List<XtreamEpgListing>,
    nowMs: Long = System.currentTimeMillis(),
    pastWindowMs: Long = xmlTvPastWindowMs,
    futureWindowMs: Long = xmlTvFutureWindowMs
): List<XtreamEpgListing> {
    if (listings.isEmpty()) return listings
    val startBound = nowMs - pastWindowMs
    val endBound = nowMs + futureWindowMs
    return listings.mapNotNull { listing ->
        val (startMs, stopMs) = listing.windowMs() ?: return@mapNotNull null
        if (stopMs > startBound && startMs < endBound) {
            if (listing.resolvedStartMs == startMs && listing.resolvedStopMs == stopMs) {
                listing
            } else {
                listing.copy(resolvedStartMs = startMs, resolvedStopMs = stopMs)
            }
        } else {
            null
        }
    }
}

private fun List<XtreamEpgListing>.withRequestedStreamId(streamId: Int): List<XtreamEpgListing> {
    if (isEmpty()) return this
    val streamIdValue = streamId.toString()
    return map { listing ->
        if (listing.streamId.isNullOrBlank()) {
            listing.copy(streamId = streamIdValue)
        } else {
            listing
        }
    }
}

/**
 * Decode a base64-encoded string from the Xtream short EPG API.
 * Returns the decoded text or the original string if decoding fails.
 */
private fun decodeBase64Field(encoded: String?): String {
    if (encoded.isNullOrBlank()) return ""
    val trimmed = encoded.trim()
    // Fast reject: any character outside the base64 alphabet guarantees
    // Base64.decode would throw after filling a stack trace. Plain-text
    // titles ("Team A vs Team B: Live!") take this path instead of the
    // exception path. Semantics unchanged: such strings never decoded.
    if (!isBase64Shaped(trimmed)) return trimmed
    return try {
        String(Base64.decode(trimmed, Base64.DEFAULT), StandardCharsets.UTF_8).trim()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        trimmed // Not base64; return raw
    }
}

private fun isBase64Shaped(value: String): Boolean {
    for (ch in value) {
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
            ch == '+' || ch == '/' || ch == '=' ||
            ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t'
        ) {
            continue
        }
        return false
    }
    return true
}

/**
 * Fetch EPG data using the Xtream Codes `get_simple_data_table` API.
 * This returns current/next program data for ALL channels in one lightweight
 * JSON response, instead of downloading a 20-150+ MB XMLTV XML file.
 *
 * Returns null if the API is not supported or fails (caller should fall back to XMLTV).
 */

/**
 * Determine the Xtream numeric stream identifier for a channel.
 *
 * @param ch The channel to inspect; may contain an explicit `xtreamStreamId` or an `id` with the `xtream:{id}` form.
 * @return The numeric Xtream stream id if present, `null` otherwise.
 */
internal fun IptvRepository.resolveXtreamStreamId(ch: IptvChannel): Int? {
    ch.xtreamStreamId?.let { return it }
    if (ch.id.startsWith("xtream:")) {
        return ch.id.removePrefix("xtream:").toIntOrNull()
    }
    val parsed = ch.streamUrl.toHttpUrlOrNull()
    if (parsed != null) {
        val segments = parsed.pathSegments
        val knownPrefix = segments.firstOrNull()?.lowercase(Locale.US)
        if (knownPrefix in setOf("live", "movie", "series") && segments.size >= 4) {
            return segments.lastOrNull()
                ?.substringBefore('.')
                ?.toIntOrNull()
        }
        if (resolveXtreamCredentials(ch.streamUrl) != null && segments.size >= 3) {
            return segments.lastOrNull()
                ?.substringBefore('.')
                ?.toIntOrNull()
        }
    }
    return null
}

internal suspend fun IptvRepository.fetchXtreamShortEpgForActiveProviders(
    config: IptvConfig,
    channels: List<IptvChannel>,
    onProgress: (IptvLoadProgress) -> Unit,
    listingLimit: Int = xtreamShortEpgLimit
): Map<String, IptvNowNext>? {
    val groups = groupXtreamChannelsByCredentials(config, channels)
    if (groups.isEmpty()) return null

    val merged = ConcurrentHashMap<String, IptvNowNext>()
    groups.entries.forEachIndexed { index, (creds, providerChannels) ->
        if (providerChannels.isEmpty()) return@forEachIndexed
        onProgress(
            IptvLoadProgress(
                context.appString(R.string.iptv_progress_loading_epg_provider, index + 1, groups.size),
                90 + ((index * 6) / groups.size.coerceAtLeast(1))
            )
        )
        val parsed = fetchXtreamShortEpg(creds, providerChannels, onProgress, listingLimit)
        if (!parsed.isNullOrEmpty()) {
            merged.putAll(parsed)
        }
    }
    return merged.takeIf { hasAnyProgramData(it) }
}

internal suspend fun IptvRepository.fetchXtreamFullEpgForActiveProviders(
    config: IptvConfig,
    channels: List<IptvChannel>,
    onProgress: (IptvLoadProgress) -> Unit
): Map<String, IptvNowNext>? {
    val groups = groupXtreamChannelsByCredentials(config, channels)
    if (groups.isEmpty()) return null

    val merged = ConcurrentHashMap<String, IptvNowNext>()
    groups.entries.forEachIndexed { index, (creds, providerChannels) ->
        if (providerChannels.isEmpty()) return@forEachIndexed
        onProgress(
            IptvLoadProgress(
                context.appString(R.string.iptv_progress_loading_xtream_guide, index + 1, groups.size),
                90 + ((index * 6) / groups.size.coerceAtLeast(1))
            )
        )
        val parsed = fetchXtreamFullEpg(creds, providerChannels, onProgress)
        if (!parsed.isNullOrEmpty()) {
            merged.putAll(parsed)
        }
    }
    return merged.takeIf { hasAnyProgramData(it) }
}

/**
 * Fetches short EPG listings from an Xtream provider and converts them into now/next program snapshots per channel.
 *
 * @param creds Xtream credentials used to query the provider's short EPG endpoints.
 * @param channels The channels to resolve short EPG for; only channels with resolvable Xtream stream IDs are queried.
 * @param onProgress Callback invoked with load progress updates.
 * @return A map from IPTV channel ID to its derived IptvNowNext when listings were successfully retrieved and considered reliable, or `null` if no listings were available or the fetch was deemed unreliable (e.g., excessive errors).
 */
private suspend fun IptvRepository.fetchXtreamShortEpg(
    creds: XtreamCredentials,
    channels: List<IptvChannel>,
    onProgress: (IptvLoadProgress) -> Unit,
    listingLimit: Int = xtreamShortEpgLimit
): Map<String, IptvNowNext>? {
    if (channels.isEmpty()) return null

    // Build lookups: epgId -> channelIds, streamId -> channelIds
    val epgIdToChannelIds = mutableMapOf<String, MutableList<String>>()
    val streamIdToChannelIds = mutableMapOf<String, MutableList<String>>()
    for (ch in channels) {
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

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_xtream_epg), 90))

    // Prioritize: favorite channels first, then favorite groups, then rest.
    // Deduplicate stream IDs so we don't fetch the same channel twice.
    val xtreamChannels = channels.filter { resolveXtreamStreamId(it) != null }
    // We're already inside a suspend fun — runBlocking here was pinning
    // the calling coroutine's dispatcher thread while it waited on the
    // DataStore flow. Direct suspension lets the scheduler pick up other
    // work during the (typically ~10 ms) DataStore read.
    val favoriteChannelIds = runCatching { observeFavoriteChannels().first() }
        .getOrDefault(emptyList()).toSet()
    val favoriteGroupNames = runCatching { observeFavoriteGroups().first() }
        .getOrDefault(emptyList()).toSet()

    val favChannels = xtreamChannels.filter { it.id in favoriteChannelIds }
    val favGroupChannels = xtreamChannels.filter { it.id !in favoriteChannelIds && it.group in favoriteGroupNames }
    val alreadyPrioritized = (favChannels.map { it.id } + favGroupChannels.map { it.id }).toSet()
    val rest = xtreamChannels.filter { it.id !in alreadyPrioritized }
    val prioritized = favChannels + favGroupChannels + rest

    // Full guides come from XMLTV, not thousands of per-stream API calls.
    val toFetch = prioritized.take(startupShortEpgChannelLimit)
    val includeStreamsWithoutGuideKey = toFetch.size <= xtreamShortEpgBatchSize
    System.err.println(
        "[EPG] Xtream short EPG: preparing stream sweep for ${toFetch.size} channels " +
            "includeNoGuide=$includeStreamsWithoutGuideKey"
    )
    val representatives = representativeXtreamEpgStreamIds(
        channels = toFetch,
        includeStreamsWithoutGuideKey = includeStreamsWithoutGuideKey
    )
    val streamIds = representatives.streamIds
    System.err.println(
        "[EPG] Xtream short EPG: fetching ${streamIds.size} streams " +
            "for ${toFetch.size}/${xtreamChannels.size} channels " +
            "skippedNoGuide=${representatives.skippedWithoutGuideKey}"
    )
    if (toFetch.isEmpty()) return null

    var errors = 0
    var fetched = 0
    val total = streamIds.size.coerceAtLeast(1)

    val allListings = fetchXtreamEpgListingsAsync(
        creds = creds,
        streamIds = streamIds,
        timeoutMillis = xtreamShortEpgTimeout(streamIds.size),
        listingLimit = listingLimit
    ) { _, hadError ->
        fetched++
        if (hadError) errors++
        if (fetched % 50 == 0) {
            val pct = (90 + ((fetched.toLong() * 8L) / total.toLong())).toInt().coerceIn(90, 98)
            onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_full_epg_streams, fetched, total), pct))
        }
    }
    System.err.println("[EPG] Xtream short EPG done: ${allListings.size} listings, $fetched fetched, $errors errors")

    if (errors > fetched / 2 && fetched > 20) {
        return null
    }
    if (allListings.isEmpty()) return null

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_guide, allListings.size), 98))
    return buildNowNextFromXtreamListings(
        creds = creds,
        listings = allListings,
        epgIdToChannelIds = epgIdToChannelIds,
        streamIdToChannelIds = streamIdToChannelIds,
        channelsById = channels.associateBy { it.id }
    )
}

private suspend fun IptvRepository.fetchXtreamFullEpg(
    creds: XtreamCredentials,
    channels: List<IptvChannel>,
    onProgress: (IptvLoadProgress) -> Unit
): Map<String, IptvNowNext>? {
    if (channels.isEmpty()) return null

    val epgIdToChannelIds = mutableMapOf<String, MutableList<String>>()
    val streamIdToChannelIds = mutableMapOf<String, MutableList<String>>()
    for (ch in channels) {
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

    val xtreamChannels = channels.filter { resolveXtreamStreamId(it) != null }
    val representatives = representativeXtreamEpgStreamIds(
        channels = xtreamChannels,
        includeStreamsWithoutGuideKey = false
    )
    val streamIds = representatives.streamIds
    if (streamIds.isEmpty()) return null

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_xtream_epg), 90))
    System.err.println(
        "[EPG] Xtream full EPG: fetching ${streamIds.size} representative streams " +
            "for ${xtreamChannels.size}/${channels.size} channels skippedNoGuide=${representatives.skippedWithoutGuideKey}"
    )

    var errors = 0
    var fetched = 0
    val total = streamIds.size.coerceAtLeast(1)
    val channelsById = channels.associateBy { it.id }
    val indexKey = currentEpgIndexKey

    // Process the stream set in batches: fetch a batch's listings, build its
    // now/next slice, PERSIST it to the SQLite EPG index, then drop it so the
    // next batch can be GC'd. Accumulating all 10k+ streams' listings at once
    // exhausted the 384MB heap and OOM-crashed the app. Memory now stays bounded
    // to one batch regardless of playlist size, and the guide still reaches full
    // coverage (the index, which the grid reads from, accumulates every batch).
    val batchSize = 600
    var totalIndexed = 0
    var firstBatch: Map<String, IptvNowNext> = emptyMap()
    for (batchStreamIds in streamIds.chunked(batchSize)) {
        val batchListings = fetchXtreamFullEpgListingsAsync(
            creds = creds,
            streamIds = batchStreamIds,
            timeoutMillis = xtreamFullEpgSweepTimeout(batchStreamIds.size),
            parallelism = xtreamFullEpgSweepConcurrency(batchStreamIds.size)
        ) { _, hadError ->
            fetched++
            if (hadError) errors++
            if (fetched % 50 == 0) {
                val pct = (90 + ((fetched.toLong() * 8L) / total.toLong())).toInt().coerceIn(90, 98)
                onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_full_epg_streams, fetched, total), pct))
            }
        }
        if (batchListings.isEmpty()) continue
        val batchNowNext = buildNowNextFromXtreamListings(
            creds = creds,
            listings = batchListings,
            epgIdToChannelIds = epgIdToChannelIds,
            streamIdToChannelIds = streamIdToChannelIds,
            channelsById = channelsById,
            forceCatchupHistory = true
        )
        if (batchNowNext.isNotEmpty()) {
            if (indexKey.isNotBlank()) {
                runCatching { epgIndex.replaceChannels(indexKey, batchNowNext, System.currentTimeMillis()) }
            }
            totalIndexed += batchNowNext.size
            if (firstBatch.isEmpty()) firstBatch = batchNowNext
        }
        // batchListings + batchNowNext now eligible for GC before the next batch.
    }
    System.err.println("[EPG] Xtream full EPG done (batched): $fetched fetched, $errors errors, indexed=$totalIndexed channels")

    if (totalIndexed == 0) return null
    // Return only the first batch for the in-memory cache: the full guide already
    // lives in the SQLite index (which the UI queries per visible window), so we
    // never hand the whole 10k-channel map back to the caller (that re-OOM'd).
    return firstBatch
}

private fun IptvRepository.representativeXtreamEpgStreamIds(
    channels: List<IptvChannel>,
    includeStreamsWithoutGuideKey: Boolean
): XtreamEpgRepresentativeStreams {
    val withGuideKey = LinkedHashMap<String, Int>()
    val withoutGuideKey = LinkedHashSet<Int>()
    var skippedWithoutGuideKey = 0

    channels.forEach { channel ->
        val streamId = resolveXtreamStreamId(channel) ?: return@forEach
        val guideKey = representativeGuideKey(channel)
        if (guideKey.isNullOrBlank()) {
            if (includeStreamsWithoutGuideKey) {
                withoutGuideKey += streamId
            } else {
                skippedWithoutGuideKey++
            }
        } else {
            withGuideKey.putIfAbsent(guideKey, streamId)
        }
    }

    val streamIds = buildList {
        addAll(withGuideKey.values)
        addAll(withoutGuideKey)
    }.distinct()
    return XtreamEpgRepresentativeStreams(streamIds, skippedWithoutGuideKey)
}

private data class XtreamEpgRepresentativeStreams(
    val streamIds: List<Int>,
    val skippedWithoutGuideKey: Int
)

private fun representativeGuideKey(channel: IptvChannel): String? {
    return sequenceOf(channel.epgId, channel.tvgName)
        .filterNotNull()
        .map { normalizeLooseKey(it) }
        .firstOrNull { it.isNotBlank() }
}

/**
 * Fetches short EPG listings for the given Xtream stream IDs in parallel.
 *
 * Requests the Xtream `get_short_epg` endpoint for each stream ID (first with a `limit=24`,
 * then a fallback without `limit` if the first response is empty). Records one sample log
 * for the first non-empty response observed and invokes `onStreamProcessed` for each stream
 * to report whether that stream encountered an error.
 *
 * @param creds Xtream credentials and base URL used to construct API requests.
 * @param streamIds The list of Xtream stream IDs to query.
 * @param onStreamProcessed Callback invoked once per stream ID with `(streamId, hadError)`,
 *   where `hadError` is `true` if the request sequence for that stream failed.
 * @return A flattened list of all `XtreamEpgListing` objects returned by the provider
 *   (empty if no listings were retrieved).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal suspend fun IptvRepository.fetchXtreamEpgListingsAsync(
    creds: XtreamCredentials,
    streamIds: List<Int>,
    timeoutMillis: Long = 180_000L,
    listingLimit: Int = xtreamShortEpgLimit,
    allowUnboundedFallback: Boolean = false,
    onStreamProcessed: (Int, Boolean) -> Unit = { _, _ -> }
): List<XtreamEpgListing> {
    // The repository-wide budget also covers overlapping viewport and catch-up requests.
    val distinctStreamIds = streamIds.distinct()
    if (distinctStreamIds.isEmpty()) return emptyList()
    val gate = Semaphore(xtreamShortEpgConcurrency)
    val listingsResult = ConcurrentLinkedQueue<XtreamEpgListing>()
    val simpleFallbacks = AtomicInteger(0)
    val processedStreams = ConcurrentHashMap.newKeySet<Int>()
    val completed = withTimeoutOrNull(timeoutMillis) {
        withContext(Dispatchers.IO.limitedParallelism(xtreamShortEpgConcurrency)) {
            val sampleLogged = AtomicBoolean(false)
            distinctStreamIds.chunked(xtreamShortEpgBatchSize).forEach { batch ->
                batch.map { sid ->
                    async {
                        gate.withPermit {
                            var hadError = false
                            val url = "${creds.baseUrl}/player_api.php?username=${creds.username}" +
                                "&password=${creds.password}&action=get_short_epg&stream_id=$sid&limit=$listingLimit"
                            var listings: List<XtreamEpgListing>? = null
                            try {
                                var resp: XtreamEpgResponse? = requestJson(
                                    url,
                                    XtreamEpgResponse::class.java,
                                    client = xtreamGuideHttpClient
                                )
                                listings = resp?.epgListings
                                if (resp != null && listings.isNullOrEmpty() && allowUnboundedFallback) {
                                    val fallbackUrl = "${creds.baseUrl}/player_api.php?username=${creds.username}" +
                                        "&password=${creds.password}&action=get_short_epg&stream_id=$sid"
                                    resp = requestJson(
                                        fallbackUrl,
                                        XtreamEpgResponse::class.java,
                                        client = xtreamGuideHttpClient
                                    )
                                    listings = resp?.epgListings
                                }
                                // A deferred/failed request is not proof that this provider
                                // has no guide. Do not give it the ten-minute empty-feed TTL.
                                if (resp == null) hadError = true
                                if (resp != null && listings.isNullOrEmpty() && allowUnboundedFallback) {
                                    val simpleUrl = "${creds.baseUrl}/player_api.php?username=${creds.username}" +
                                        "&password=${creds.password}&action=get_simple_data_table&stream_id=$sid"
                                    val simpleResp: JsonObject? = requestJson(
                                        url = simpleUrl,
                                        type = JsonObject::class.java,
                                        client = xtreamCatchupGuideHttpClient
                                    )
                                    if (simpleResp == null) {
                                        hadError = true
                                    }
                                    listings = trimXtreamListingsToGuideWindow(parseXtreamListingsFromJson(simpleResp))
                                    if (!listings.isNullOrEmpty()) {
                                        simpleFallbacks.incrementAndGet()
                                    }
                                }
                                if (!listings.isNullOrEmpty()) {
                                    val taggedListings = listings.withRequestedStreamId(sid)
                                    listingsResult.addAll(taggedListings)
                                    if (sampleLogged.compareAndSet(false, true)) {
                                        val sample = taggedListings.first()
                                        System.err.println("[EPG] Sample response for stream_id=$sid: channelId=${sample.channelId} epgId=${sample.epgId} streamId=${sample.streamId} start=${sample.start} startTs=${sample.startTimestamp} title=${sample.title?.take(40)}")
                                    }
                                }
                            } catch (error: Exception) {
                                if (error is kotlinx.coroutines.CancellationException) throw error
                                hadError = true
                            }
                            processedStreams.add(sid)
                            onStreamProcessed(sid, hadError)
                        }
                    }
                }.awaitAll()
            }
        }
    }
    if (completed == null) {
        // A cancelled batch is not a successful empty provider response.
        distinctStreamIds.filterNot { it in processedStreams }.forEach { onStreamProcessed(it, true) }
        System.err.println(
            "[EPG] Xtream short EPG timed out after ${timeoutMillis}ms; " +
                "keeping ${listingsResult.size} fetched listings"
        )
    }
    val fallbackCount = simpleFallbacks.get()
    if (fallbackCount > 0) {
        System.err.println("[EPG] Xtream simple-data fallback filled $fallbackCount short-empty streams")
    }
    return listingsResult.toList()
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal suspend fun IptvRepository.fetchXtreamFullEpgListingsAsync(
    creds: XtreamCredentials,
    streamIds: List<Int>,
    timeoutMillis: Long = 16_000L,
    parallelism: Int = 4,
    onStreamProcessed: (Int, Boolean) -> Unit = { _, _ -> }
): List<XtreamEpgListing> {
    val distinctStreamIds = streamIds.distinct()
    if (distinctStreamIds.isEmpty()) return emptyList()
    val safeParallelism = parallelism.coerceIn(1, 32)
    val gate = Semaphore(safeParallelism)
    val listingsResult = ConcurrentLinkedQueue<XtreamEpgListing>()
    val completed = withTimeoutOrNull(timeoutMillis) {
        withContext(Dispatchers.IO.limitedParallelism(safeParallelism)) {
            distinctStreamIds.map { sid ->
                async {
                    gate.withPermit {
                        var hadError = false
                        val url = "${creds.baseUrl}/player_api.php?username=${creds.username}" +
                            "&password=${creds.password}&action=get_simple_data_table&stream_id=$sid"
                        try {
                            val resp: JsonObject? = requestJson(
                                url = url,
                                type = JsonObject::class.java,
                                client = xtreamCatchupGuideHttpClient
                            )
                            if (resp == null) {
                                hadError = true
                            }
                            val listings = trimXtreamListingsToGuideWindow(
                                parseXtreamListingsFromJson(resp),
                                pastWindowMs = IptvGuideHistory.MAX_WINDOW_MS,
                            )
                                .withRequestedStreamId(sid)
                            if (listings.isNotEmpty()) {
                                listingsResult.addAll(listings)
                            }
                        } catch (error: Exception) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            hadError = true
                        }
                        onStreamProcessed(sid, hadError)
                    }
                }
            }.awaitAll()
        }
    }
    if (completed == null) {
        System.err.println(
            "[EPG] Xtream full catchup EPG timed out after ${timeoutMillis}ms; " +
                "keeping ${listingsResult.size} fetched listings"
        )
    }
    return listingsResult.toList()
}

internal fun xtreamShortEpgTimeout(streamCount: Int): Long =
    shortGuideBatchTimeoutMs(streamCount)

internal fun xtreamFullCatchupEpgTimeout(streamCount: Int): Long =
    when {
        streamCount > 2 -> 30_000L
        streamCount > 1 -> 24_000L
        else -> 18_000L
    }

private fun xtreamFullEpgSweepTimeout(streamCount: Int): Long =
    when {
        streamCount > 8_000 -> 420_000L
        streamCount > 4_000 -> 300_000L
        streamCount > 1_200 -> 180_000L
        streamCount > 256 -> 90_000L
        else -> 45_000L
    }

private fun xtreamFullEpgSweepConcurrency(streamCount: Int): Int =
    when {
        streamCount > 4_000 -> 24
        streamCount > 1_200 -> 18
        streamCount > 256 -> 12
        else -> 6
    }

/**
 * Constructs a mapping of IPTV channel IDs to their current and upcoming program windows from a list of Xtream short EPG listings.
 *
 * The function groups listings by resolved channel (using `epgIdToChannelIds` and `streamIdToChannelIds`), orders programs by start time, and populates `now`, `next`, `later`, `upcoming`, and `recent` slots for each channel.
 *
 * @param listings Xtream short EPG listings to convert into program windows.
 * @param epgIdToChannelIds Map from EPG identifier to the list of IPTV channel IDs that share that EPG id.
 * @param streamIdToChannelIds Map from Xtream stream identifier to the list of IPTV channel IDs that correspond to that stream.
 * @return A map keyed by IPTV channel ID with values of `IptvNowNext`. Each `IptvNowNext` may contain `now`, `next`, `later`, a truncated `upcoming` list (at most 12 items), and a `recent` list of programs that ended within the recent cutoff window.
 */
internal fun IptvRepository.buildNowNextFromXtreamListings(
    creds: XtreamCredentials,
    listings: List<XtreamEpgListing>,
    epgIdToChannelIds: Map<String, List<String>>,
    streamIdToChannelIds: Map<String, List<String>>,
    channelsById: Map<String, IptvChannel> = emptyMap(),
    forceCatchupHistory: Boolean = false
): Map<String, IptvNowNext> {
    // Detect and save server timezone offset
    val sampleListing = listings.firstOrNull { it.startTimestamp != null && !it.start.isNullOrBlank() }
    if (sampleListing != null) {
        val startMs = sampleListing.startTimestamp?.toLongOrNull()?.let { it * 1000L }
        val parsedMs = parseXtreamDateTime(sampleListing.start)
        if (startMs != null && parsedMs != null) {
            val offset = parsedMs - startMs
            if (Math.abs(offset) <= 18 * 60 * 60 * 1000L) {
                saveServerOffset(creds, offset)
                System.err.println("[EPG] Detected Xtream Server timezone offset: ${offset / 3600000.0} hours")
            }
        }
    }

    val nowMs = System.currentTimeMillis()
    val oldestRecentCutoff = oldestRecentCutoff(channelsById.values, nowMs, forceCatchupHistory)

    // Group listings by channel.
    // Try matching by: epg_id (channelId field), then stream_id.
    data class ChannelPrograms(val programs: MutableList<IptvProgram> = mutableListOf())
    val channelProgramsMap = mutableMapOf<String, ChannelPrograms>()

    for (listing in listings) {
        // Timestamps resolved once in trimXtreamListingsToGuideWindow are
        // reused here via windowMs(); untrimmed listings resolve on first use.
        val (startMs, stopMs) = listing.windowMs() ?: continue

        // Skip programs that ended before the oldest possible catchup window.
        if (stopMs < oldestRecentCutoff) continue

        val title = decodeBase64Field(listing.title).ifBlank { context.appString(R.string.program_no_title) }
        val description = decodeBase64Field(listing.description).takeIf { it.isNotBlank() }

        val program = IptvProgram(
            title = title,
            description = description,
            startUtcMillis = startMs,
            endUtcMillis = stopMs,
            catchupAvailable = listing.hasArchive?.let { it > 0 }
        )

        // Resolve which IptvChannel IDs this listing maps to
        val resolvedChannelIds = mutableSetOf<String>()

        val exactStreamIds = listing.streamId
            ?.let { sid -> streamIdToChannelIds[sid] }
            .orEmpty()
        if (forceCatchupHistory && exactStreamIds.isNotEmpty()) {
            resolvedChannelIds.addAll(exactStreamIds)
            // Some providers only expose catch-up on one quality variant
            // while all variants share the same EPG identity. Keep rows
            // separate, but fan the guide history out inside the same
            // provider/EPG family so 4K/FHD/HD/SD rows can all show the
            // same aired programme list.
            exactStreamIds.forEach { exactChannelId ->
                channelsById[exactChannelId]?.let { exactChannel ->
                    resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, exactChannel.epgId))
                    resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, exactChannel.tvgName))
                    exactChannel.variantKey?.let { variantKey ->
                        resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, variantKey))
                    }
                }
            }
        } else {
            // Match by epg_id / channel_id field
            listing.channelId?.let { cid ->
                resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, cid))
            }
            listing.lang?.let { lang ->
                resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, lang))
            }
            listing.epgId?.let { eid ->
                // epg_id can be the stream_id in some providers
                streamIdToChannelIds[eid]?.let { resolvedChannelIds.addAll(it) }
                resolvedChannelIds.addAll(resolveChannelIdsFromLookup(epgIdToChannelIds, eid))
            }
            resolvedChannelIds.addAll(exactStreamIds)
        }

        for (channelId in resolvedChannelIds) {
            channelProgramsMap.getOrPut(channelId) { ChannelPrograms() }.programs.add(program)
        }
    }

    System.err.println("[EPG] buildNowNext: ${listings.size} listings -> ${channelProgramsMap.size} channels mapped (epgIdMap=${epgIdToChannelIds.size}, streamIdMap=${streamIdToChannelIds.size})")
    if (channelProgramsMap.isEmpty() && listings.isNotEmpty()) {
        // Log first few listings to debug mapping issues
        listings.take(3).forEach { l ->
            System.err.println("[EPG]   sample listing: channelId=${l.channelId} epgId=${l.epgId} streamId=${l.streamId} start=${l.start} startTs=${l.startTimestamp} title=${l.title?.take(30)}")
        }
    }

    // Build NowNext from sorted programs
    val result = mutableMapOf<String, IptvNowNext>()
    for ((channelId, cp) in channelProgramsMap) {
        val sorted = cp.programs.sortedBy { it.startUtcMillis }
        var now: IptvProgram? = null
        var next: IptvProgram? = null
        var later: IptvProgram? = null
        val upcoming = mutableListOf<IptvProgram>()
        val recent = mutableListOf<IptvProgram>()

        if (sorted.isNotEmpty()) {
            val recentCutoff = recentCutoffForChannel(channelsById[channelId], nowMs, forceCatchupHistory)
            var startIndex = sorted.binarySearch { it.startUtcMillis.compareTo(recentCutoff) }
            if (startIndex < 0) {
                startIndex = -(startIndex + 1)
            }

            // Walk backward to include programs starting before recentCutoff but ending after
            while (startIndex > 0 && sorted[startIndex - 1].endUtcMillis > recentCutoff) {
                startIndex--
            }

            for (i in startIndex until sorted.size) {
                val p = sorted[i]
                when {
                    p.endUtcMillis <= nowMs && p.endUtcMillis > recentCutoff -> {
                        addRecentCandidate(
                            recent = recent,
                            candidate = p,
                            limit = recentProgramLimitForChannel(channelsById[channelId], forceCatchupHistory)
                        )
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

    val withNow = result.values.count { it.now != null }
    val withNext = result.values.count { it.next != null }
    val withRecent = result.values.count { it.recent.isNotEmpty() }
    System.err.println("[EPG] buildNowNext result: ${result.size} channels, $withNow with NOW, $withNext with NEXT, $withRecent with RECENT")
    return result
}

/**
 * Parse Xtream datetime strings like "2024-01-01 12:00:00" to epoch millis.
 */
private fun parseXtreamDateTime(dateStr: String?): Long? {
    if (dateStr.isNullOrBlank()) return null
    return try {
        val formatter = IptvRepoDateRegexes.SPACE_SECOND_PATTERN
        val local = java.time.LocalDateTime.parse(dateStr, formatter)
        // Xtream times are typically UTC
        local.atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    } catch (_: Exception) {
        null
    }
}

private fun IptvRepository.saveServerOffset(creds: XtreamCredentials, offset: Long) {
    runCatching {
        context.getSharedPreferences("arvio_iptv_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putLong(xtreamServerOffsetKey(creds), offset)
            .apply()
    }
}

internal fun IptvRepository.getServerOffset(creds: XtreamCredentials): Long {
    return runCatching {
        context.getSharedPreferences("arvio_iptv_prefs", android.content.Context.MODE_PRIVATE)
            .getLong(xtreamServerOffsetKey(creds), 0L)
    }.getOrDefault(0L)
}

private fun xtreamServerZoneKey(creds: XtreamCredentials): String =
    "xtream_server_zone_${xtreamDiskCacheHash(creds)}"

internal fun IptvRepository.cachedXtreamServerZone(creds: XtreamCredentials): ZoneId? {
    val key = xtreamServerZoneKey(creds)
    xtreamServerZones[key]?.let { return it }
    val stored = runCatching {
        context.getSharedPreferences("arvio_iptv_prefs", android.content.Context.MODE_PRIVATE)
            .getString(key, null)
    }.getOrNull() ?: return null
    return runCatching { ZoneId.of(stored) }.getOrNull()?.also { xtreamServerZones[key] = it }
}

/**
 * Reads the panel's time zone from its account answer, at most once per
 * provider every 12 hours. Failures are quiet: the candidates then fall
 * back to the guide offset, the device zone and UTC.
 */
internal suspend fun IptvRepository.ensureXtreamServerZone(creds: XtreamCredentials) {
    val key = xtreamServerZoneKey(creds)
    val now = System.currentTimeMillis()
    val checkedAt = xtreamServerZoneChecked[key] ?: 0L
    if (now - checkedAt < 12 * 60 * 60_000L) return
    xtreamServerZoneChecked[key] = now
    val zone = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${creds.baseUrl}/player_api.php?username=${urlEncodeQuery(creds.username)}" +
                "&password=${urlEncodeQuery(creds.password)}"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", OkHttpProvider.userAgentOr(IPTV_USER_AGENT))
                .header("Accept", "application/json,*/*")
                .get()
                .build()
            catchupProbeHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else parseXtreamServerZone(response.body?.string())
            }
        }.getOrNull()
    } ?: return
    xtreamServerZones[key] = zone
    System.err.println("[IPTV-Catchup] panel time zone ${zone.id}")
    runCatching {
        context.getSharedPreferences("arvio_iptv_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(key, zone.id)
            .apply()
    }
}

private fun xtreamServerOffsetKey(creds: XtreamCredentials): String =
    "xtream_server_offset_${xtreamDiskCacheHash(creds)}"
