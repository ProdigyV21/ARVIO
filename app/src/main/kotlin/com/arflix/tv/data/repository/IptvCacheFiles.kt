package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private const val CacheDescriptionChars = 200
internal const val LargeListMemoryChannelLimit = 240
private const val cacheUpcomingProgramLimit = 48
private const val cacheRecentProgramLimit = 1
private const val cacheCatchupRecentProgramLimit = 96
/** Upcoming/recent programmes per channel that keep their description in the warm cache. */
private const val cacheDescribedProgramLimit = 12
private val PARTIAL_PAGED_CACHE_REPAIR_COUNTS = setOf(144, 240)

internal data class IptvCachePayload(
    val channels: List<IptvChannel> = emptyList(),
    val nowNext: Map<String, IptvNowNext> = emptyMap(),
    val loadedAtEpochMs: Long = 0L,
    val configSignature: String = "",
    val sourceSignature: String = "",
    val discoveredEpgUrls: List<String> = emptyList()
)

internal data class IptvChannelCachePayload(
    val channels: List<IptvChannel> = emptyList(),
    val loadedAtEpochMs: Long = 0L,
    val configSignature: String = "",
    val sourceSignature: String = "",
    val discoveredEpgUrls: List<String> = emptyList()
)

internal fun IptvRepository.cacheFile(): File {
    val dir = File(context.filesDir, "iptv_cache")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "${profileManager.getProfileIdSync()}_iptv_cache.json")
}

internal fun IptvRepository.channelCacheFile(): File {
    val dir = File(context.filesDir, "iptv_cache")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "${profileManager.getProfileIdSync()}_iptv_channels_cache.json")
}

private fun stalkerPortalSignature(config: IptvConfig): String =
    config.stalkerPortals.joinToString(separator = "||") { portal ->
        listOf(
            portal.id.trim(),
            portal.name.trim(),
            portal.portalUrl.trim(),
            portal.macAddress.trim(),
            portal.enabled.toString(),
            // Same three entries the M3U playlist signature carries. The live
            // switch has to be here: it decides which portals fill the channel
            // list, so flipping it must invalidate the cached snapshot -
            // otherwise the toggle appears to do nothing until the next reload
            // happens for some unrelated reason.
            (portal.importLiveTv ?: true).toString(),
            (portal.importVod ?: true).toString(),
            (portal.importSeries ?: true).toString()
        ).joinToString("|")
    }

private fun buildConfigSignature(config: IptvConfig): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val playlistSignature = config.playlists.joinToString(separator = "||") { playlist ->
        listOf(
            playlist.id.trim(),
            playlist.name.trim(),
            playlist.m3uUrl.trim(),
            playlist.epgUrl.trim(),
            playlist.epgUrls.orEmpty().joinToString(",") { it.trim() },
            playlist.enabled.toString(),
            (playlist.importLiveTv ?: true).toString(),
            (playlist.importVod ?: true).toString(),
            (playlist.importSeries ?: true).toString(),
            (playlist.epgEnabled ?: true).toString(),
            (playlist.catchupEnabled ?: true).toString()
        ).joinToString("|")
    }
    val raw = listOf(
        "playlist-group-prefix-v6-stalker-portal-list-xtream-category-order-catchup-history-48h",
        config.m3uUrl.trim(),
        config.epgUrl.trim(),
        stalkerPortalSignature(config),
        playlistSignature
    ).joinToString("||")
    return digest.digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

internal fun buildSourceSignature(config: IptvConfig): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val playlistSignature = config.playlists.joinToString(separator = "||") { playlist ->
        listOf(
            playlist.id.trim(),
            playlist.name.trim(),
            playlist.m3uUrl.trim(),
            // EPG inputs decide which guide feeds fill the index: an EPG
            // URL edit must invalidate the cached snapshot, mirroring
            // buildConfigSignature. (One full refresh per user on update.)
            playlist.epgUrl.trim(),
            playlist.epgUrls.orEmpty().joinToString(",") { it.trim() },
            playlist.enabled.toString(),
            (playlist.importLiveTv ?: true).toString(),
            (playlist.importVod ?: true).toString(),
            (playlist.importSeries ?: true).toString(),
            (playlist.epgEnabled ?: true).toString(),
            (playlist.catchupEnabled ?: true).toString()
        ).joinToString("|")
    }
    val raw = listOf(
        "playlist-sources-v6-stalker-portal-list-xtream-category-order-catchup-history-48h",
        config.m3uUrl.trim(),
        stalkerPortalSignature(config),
        playlistSignature
    ).joinToString("||")
    return digest.digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/**
 * Profiles with an identical source share one stored channel list and guide. [profileId]
 * no longer changes the key; it stays a parameter so call sites read as before.
 */
@Suppress("UNUSED_PARAMETER")
internal fun IptvRepository.epgIndexKey(profileId: String, config: IptvConfig): String {
    val signature = buildSourceSignature(config)
    return sharedSourceKeys.getOrPut(signature) {
        IptvSourceStorage.chooseKey(
            signature,
            channelSources = runCatching { channelStore.sourceUpdatedTimes() }.getOrDefault(emptyMap()),
            guideSources = runCatching { epgIndex.sourceUpdatedTimes() }.getOrDefault(emptyMap()),
        )
    }
}

private fun buildLegacyConfigSignature(config: IptvConfig): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val raw = "${config.m3uUrl.trim()}|${config.epgUrl.trim()}"
    return digest.digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

internal fun IptvRepository.writeCache(
    config: IptvConfig,
    channels: List<IptvChannel>,
    nowNext: Map<String, IptvNowNext>,
    loadedAtMs: Long,
    persistChannels: Boolean = true,
    /** Every source is in [channels], so a shorter list is a real change and not a part of one. */
    listIsComplete: Boolean = false,
) {
    runCatching {
        // Channels are persisted to the SQLite channel store (streamed, bounded
        // memory) instead of being serialized to a giant gzipped-JSON blob. This
        // removes the ~50k-channel Gson serialization (plus the 50k channel.copy()
        // allocations) that spiked the 384MB-capped heap into a blocking-GC spiral.
        val key = currentEpgIndexKey(config)
        if (persistChannels) runCatching {
            val existingCount = channelStore.count(key)
            // A large store is only replaced by a complete list. While the app holds just a
            // startup window, add-on channels are the only part that can change, so their
            // rows are swapped in place; the paged guide reads the store, not this list.
            val storedAddonIds = if (existingCount > LargeIptvListChannelCount) {
                channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX)
            } else emptySet()
            val addonChannels = channels.filter { AddonLiveChannels.isAddonChannelId(it.id) }
            val playlistCount = channels.size - addonChannels.size
            // Only a load that asked the add-ons brings all their rows. A startup window
            // holds some of them at most: its rows never replace the stored ones.
            val addonsLoaded = addonStoreSyncPending
            addonStoreSyncPending = false
            val isWindow = !addonsLoaded && channels.size <= LargeListMemoryChannelLimit
            if (!listIsComplete && existingCount > LargeIptvListChannelCount &&
                (playlistCount < existingCount - storedAddonIds.size || isWindow)
            ) {
                val addonIds = addonChannels.mapTo(HashSet()) { it.id }
                if (addonsLoaded && addonIds != storedAddonIds) {
                    channelStore.replaceChannelsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX, addonChannels, loadedAtMs)
                    invalidatePagedChannelStoreCount()
                    System.err.println("[IPTV-Paged] Kept channel store ($existingCount); add-on rows ${storedAddonIds.size} -> ${addonChannels.size}")
                } else {
                    System.err.println("[IPTV-Paged] Keeping full channel store ($existingCount); skip partial write ${channels.size}")
                }
            } else {
                val storeStartedAt = System.currentTimeMillis()
                val rows = if (addonsLoaded || addonChannels.size >= storedAddonIds.size) channels else {
                    channels.filterNot { AddonLiveChannels.isAddonChannelId(it.id) } +
                        channelStore.channelsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX)
                }
                channelStore.replaceAll(key, rows, loadedAtMs)
                invalidatePagedChannelStoreCount()
                System.err.println(
                    "[IPTV-Timing] channel index replace rows=${rows.size} " +
                        "in ${System.currentTimeMillis() - storeStartedAt}ms"
                )
            }
        }

        if (persistChannels) releaseStoredAddonChannels(key)
        val indexedChannelCount = runCatching { channelStore.count(key) }.getOrDefault(0)
        if (maxOf(indexedChannelCount, channels.size) > LargeIptvListChannelCount) {
            // The SQLite guide is authoritative for large playlists. Building
            // and gzipping a second 50k-entry JSON guide duplicates tens of MB
            // and triggers multi-second blocking GCs on TV hardware.
            val metadataOnly = IptvCachePayload(
                channels = emptyList(),
                nowNext = emptyMap(),
                loadedAtEpochMs = loadedAtMs,
                configSignature = buildConfigSignature(config),
                sourceSignature = buildSourceSignature(config),
                discoveredEpgUrls = discoveredM3uEpgUrls
                    .asSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .toList()
            )
            cacheFile().writeBytes(gzipBytes(gson.toJson(metadataOnly)))
            return@runCatching
        }

        val channelsById = channels.associateBy { it.id }
        val compactNowNext = nowNext
            .asSequence()
            .filter { (_, value) -> hasProgramData(value) }
            .associate { (channelId, value) ->
                val isCatchupChannel = effectiveCatchupDays(channelsById[channelId]) > 0
                val recentLimit = if (isCatchupChannel) {
                    cacheCatchupRecentProgramLimit
                } else {
                    cacheRecentProgramLimit
                }
                val recentKept = value.recent.takeLast(recentLimit)
                channelId to IptvNowNext(
                    now = value.now?.compactForCache(keepDescription = true),
                    next = value.next?.compactForCache(keepDescription = true),
                    later = value.later?.compactForCache(keepDescription = true),
                    upcoming = value.upcoming
                        .asSequence()
                        .take(cacheUpcomingProgramLimit)
                        .mapIndexed { index, program ->
                            program.compactForCache(keepDescription = index < cacheDescribedProgramLimit)
                        }
                        .toList(),
                    recent = recentKept.mapIndexed { index, program ->
                        program.compactForCache(
                            keepDescription = index >= recentKept.size - cacheDescribedProgramLimit
                        )
                    }
                )
            }
        val payload = IptvCachePayload(
            // Channels live in the SQLite store now; the guide cache keeps only the
            // now/next slice. (readCache is only consumed for its nowNext.)
            channels = emptyList(),
            nowNext = compactNowNext,
            loadedAtEpochMs = loadedAtMs,
            configSignature = buildConfigSignature(config),
            sourceSignature = buildSourceSignature(config),
            discoveredEpgUrls = discoveredM3uEpgUrls
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
        )
        val compressed = gzipBytes(gson.toJson(payload))
        if (compressed.size <= MAX_IPTV_CACHE_BYTES) {
            cacheFile().writeBytes(compressed)
        } else {
            val reducedPayload = payload.copy(
                nowNext = compactNowNext.mapValues { (channelId, value) ->
                    val keepCatchupRecent = if (effectiveCatchupDays(channelsById[channelId]) > 0) {
                        value.recent.takeLast(cacheCatchupRecentProgramLimit / 2)
                    } else {
                        emptyList()
                    }
                    value.copy(
                        later = null,
                        upcoming = value.upcoming.take(8),
                        recent = keepCatchupRecent
                    )
                }
            )
            val reduced = gzipBytes(gson.toJson(reducedPayload))
            if (reduced.size <= MAX_IPTV_CACHE_BYTES) {
                cacheFile().writeBytes(reduced)
            } else {
                // Final fallback: keep a fast warm-start playlist even if the guide slice is too large.
                cacheFile().writeBytes(gzipBytes(gson.toJson(payload.copy(nowNext = emptyMap()))))
            }
        }
    }
}

internal fun IptvRepository.readCache(config: IptvConfig): IptvCachePayload? {
    return runCatching {
        val file = cacheFile()
        if (!file.exists()) return null
        if (file.length() > MAX_IPTV_CACHE_BYTES * 2) {
            runCatching { file.delete() }
            return null
        }
        val text = decodeCacheText(file.readBytes())
        if (text.isBlank()) return null
        val payload = gson.fromJson(text, IptvCachePayload::class.java) ?: return null
        if (!isValidCacheSignature(config, payload.configSignature, payload.sourceSignature)) return null
        // The playlist's own guide address must come back even when no guide has been
        // stored yet: without it the guide never loads, so nowNext would stay empty forever.
        rememberDiscoveredEpgUrls(payload.discoveredEpgUrls.orEmpty())
        // Channels now come from the SQLite store, so the guide cache is channel-less;
        // it's only useful for its nowNext slice.
        if (payload.channels.isEmpty() && payload.nowNext.isEmpty()) return null
        payload
    }.getOrNull()
}

internal fun IptvRepository.readChannelCache(config: IptvConfig): IptvChannelCachePayload? {
    readDedicatedChannelCache(config)?.let { return it }
    return readChannelsFromLegacyCache(config)
}

private fun IptvRepository.readDedicatedChannelCache(config: IptvConfig): IptvChannelCachePayload? {
    // Prefer the SQLite channel store: streamed cursor read, no multi-MB JSON parse.
    // The store is keyed by the config-derived index key, so its contents already
    // correspond to the current playlist/profile.
    runCatching {
        val key = currentEpgIndexKey(config)
        val count = if (key.isNotBlank()) channelStore.count(key) else 0
        if (count in PARTIAL_PAGED_CACHE_REPAIR_COUNTS && hasAnyConfiguredSource(config)) {
            System.err.println("[IPTV-Paged] Repairing partial channel store count=$count; forcing playlist cache reload")
            runCatching { channelStore.deleteSource(key) }
            invalidatePagedChannelStoreCount()
            return@runCatching
        }
        if (count > 0) {
            val channels = channelStore.loadStartupChannels(key, LargeIptvListChannelCount, LargeListMemoryChannelLimit)
            if (channels.isNotEmpty()) {
                if (count > LargeIptvListChannelCount) {
                    System.err.println("[IPTV-Paged] Large channel cache first paint window=${channels.size}/$count")
                }
                return IptvChannelCachePayload(
                    channels = channels,
                    loadedAtEpochMs = channelStore.updatedAtMs(key),
                    configSignature = buildConfigSignature(config),
                    sourceSignature = buildSourceSignature(config),
                    discoveredEpgUrls = discoveredM3uEpgUrls
                        .asSequence().map { it.trim() }.filter { it.isNotBlank() }.distinct().toList()
                )
            }
        }
    }
    // Legacy Gson channel cache fallback (pre-store builds).
    return runCatching {
        val file = channelCacheFile()
        if (!file.exists()) return null
        if (file.length() > MAX_IPTV_CACHE_BYTES) {
            runCatching { file.delete() }
            return null
        }
        val text = decodeCacheText(file.readBytes())
        if (text.isBlank()) return null
        val payload = gson.fromJson(text, IptvChannelCachePayload::class.java) ?: return null
        payload.copy(channels = sanitizeCachedChannels(payload.channels))
            .takeIf { isValidCacheSignature(config, it.configSignature, it.sourceSignature) && it.channels.isNotEmpty() }
            ?.also { rememberDiscoveredEpgUrls(it.discoveredEpgUrls) }
    }.getOrNull()
}

private fun IptvRepository.readChannelsFromLegacyCache(config: IptvConfig): IptvChannelCachePayload? {
    return runCatching {
        val file = cacheFile()
        if (!file.exists()) return null
        if (file.length() > MAX_IPTV_CACHE_BYTES * 2) {
            runCatching { file.delete() }
            return null
        }

        var channels: List<IptvChannel> = emptyList()
        var loadedAt = 0L
        var configSignature = ""
        var sourceSignature = ""
        var discoveredUrls: List<String> = emptyList()

        cacheJsonReader(file).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "channels" -> {
                        val type = TypeToken.getParameterized(List::class.java, IptvChannel::class.java).type
                        channels = gson.fromJson(reader, type) ?: emptyList()
                    }
                    "loadedAtEpochMs" -> loadedAt = runCatching { reader.nextLong() }.getOrDefault(0L)
                    "configSignature" -> configSignature = reader.nextString().orEmpty()
                    "sourceSignature" -> sourceSignature = reader.nextString().orEmpty()
                    "discoveredEpgUrls" -> {
                        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                        discoveredUrls = gson.fromJson(reader, type) ?: emptyList()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }

        IptvChannelCachePayload(
            channels = sanitizeCachedChannels(channels),
            loadedAtEpochMs = loadedAt,
            configSignature = configSignature,
            sourceSignature = sourceSignature,
            discoveredEpgUrls = discoveredUrls
        ).takeIf { isValidCacheSignature(config, it.configSignature, it.sourceSignature) && it.channels.isNotEmpty() }
            ?.also {
                rememberDiscoveredEpgUrls(it.discoveredEpgUrls)
                channelCacheFile().writeBytes(gzipBytes(gson.toJson(it)))
            }
    }.getOrNull()
}

private fun sanitizeCachedChannels(channels: List<IptvChannel>): List<IptvChannel> {
    if (channels.isEmpty()) return channels
    var changed = false
    val sanitized = channels.map { channel ->
        val streamUrl = normalizeIptvStreamUrl(channel.streamUrl)
        val logo = normalizeIptvLogoUrlOrNull(channel.logo)
        if (streamUrl == channel.streamUrl && logo == channel.logo) {
            channel
        } else {
            changed = true
            channel.copy(streamUrl = streamUrl, logo = logo)
        }
    }
    return if (changed) sanitized else channels
}

internal fun cacheJsonReader(file: File): JsonReader {
    val input = FileInputStream(file)
    val stream = BufferedInputStream(input, 64 * 1024)
    stream.mark(2)
    val b1 = stream.read()
    val b2 = stream.read()
    stream.reset()
    val source = if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(stream) else stream
    return JsonReader(InputStreamReader(source, StandardCharsets.UTF_8))
}

internal fun isValidCacheSignature(config: IptvConfig, cacheSignature: String, cacheSourceSignature: String): Boolean {
    val currentSignature = buildConfigSignature(config)
    val legacySignature = buildLegacyConfigSignature(config)
    val currentSourceSignature = buildSourceSignature(config)
    val signature = cacheSignature.trim()
    val sourceSignature = cacheSourceSignature.trim()
    if (sourceSignature.isNotBlank()) {
        return sourceSignature == currentSourceSignature &&
            (signature.isBlank() || signature == currentSignature || signature == legacySignature)
    }
    return signature.isBlank() ||
        signature == currentSignature ||
        signature == legacySignature
}

internal fun IptvRepository.rememberDiscoveredEpgUrls(urls: List<String>) {
    urls.asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .forEach { discoveredM3uEpgUrls.add(it) }
}

private fun IptvProgram.compactForCache(keepDescription: Boolean): IptvProgram =
    IptvProgram(
        title = title,
        // Descriptions are what the info bar and guide header show after a restart,
        // so keep them (trimmed) for the programmes around now; far-off ones stay
        // bare to keep the warm cache small.
        description = if (keepDescription) {
            description?.trim()?.take(CacheDescriptionChars)?.takeIf { it.isNotBlank() }
        } else {
            null
        },
        startUtcMillis = startUtcMillis,
        endUtcMillis = endUtcMillis
    )

private fun gzipBytes(text: String): ByteArray {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).bufferedWriter(StandardCharsets.UTF_8).use { writer ->
        writer.write(text)
    }
    return output.toByteArray()
}

private fun decodeCacheText(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    val isGzip = bytes.size >= 2 &&
        bytes[0] == 0x1f.toByte() &&
        bytes[1] == 0x8b.toByte()
    return if (isGzip) {
        GZIPInputStream(ByteArrayInputStream(bytes))
            .bufferedReader(StandardCharsets.UTF_8)
            .use { it.readText() }
    } else {
        bytes.toString(StandardCharsets.UTF_8)
    }
}

const internal val MAX_IPTV_CACHE_BYTES = 25L * 1024L * 1024L
