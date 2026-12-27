package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun IptvRepository.invalidateCacheImpl() {
    // The shared Stalker downloads are deliberately NOT dropped here. Each
    // is keyed by one portal (id + URL + MAC), and portals that disappear
    // are released in ensureCacheOwnership, which every entry point passes
    // through. Everything else this function is called for — a playlist
    // toggled, an EPG URL edited, a profile switched to one with the same
    // portals — leaves the portals alone, so their channel lists stay
    // valid. Dropping them anyway tore up a download that another entry
    // point was already running and cost a second full 27.67 MB list on
    // every playlist toggle (measured).
    cachedChannels = emptyList()
    savedAddonListUnchecked = false
    cachedChannelsLookupSource = null
    cachedChannelsById = emptyMap()
    cachedGroupedChannels = emptyMap()
    cachedNowNext = ConcurrentHashMap()
    cachedPlaylistAt = 0L
    cachedEpgAt = 0L
    smallListXmltvFailedAt = 0L
    visibleXmlEpgKnownMissingUntil.clear()
    stalkerEpgCache.clear()
    stalkerShortEpgCache.clear()
    stalkerVodSearchCache.clear()
    stalkerSeriesSearchCache.clear()
    stalkerSeasonsCache.clear()
    // Only the in-memory mirror. The stored names stay on disk so the
    // settings screen keeps working for the portals that did not change;
    // a portal that did gets caught by the fingerprint check on read.
    stalkerCategoryStore = null
    discoveredM3uEpgUrls.clear()
    embeddedEpgHeadersRead.clear()
    discoveredEpgUrlsRestoredFor = null
    xtreamVodCacheKey = null
    xtreamVodLoadedAtMs = 0L
    xtreamSeriesLoadedAtMs = 0L
    cachedXtreamVodStreams = emptyList()
    cachedXtreamSeries = emptyList()
    cachedXtreamSeriesEpisodes = emptyMap()
    xtreamSeriesEpisodeInFlight = emptyMap()
    cacheOwnerProfileId = null
    cacheOwnerConfigSig = null
    currentEpgIndexKey = ""
    // Drop derived per-creds caches that depend on the catalogs above.
    cachedXtreamVodCategories = emptyList()
    cachedXtreamSeriesCategories = emptyList()
    xtreamVodCategoriesLoadedAtMs = 0L
    xtreamSeriesCategoriesLoadedAtMs = 0L
    cachedVodIndex = null
    cachedVodIdIndex = null
    clearIptvMovieSourceCache()
    // Keep disk VOD/series catalogs. They are credential-keyed and TTL checked;
    // deleting them during a generic refresh can race with playback source resolution.
}

internal suspend fun IptvRepository.purgeAllIptvSourceCachesImpl(preserveLiveSnapshot: Boolean) {
    val sourceKey = currentEpgIndexKey
    invalidateCache()
    if (preserveLiveSnapshot && sourceKey.isNotBlank()) {
        currentEpgIndexKey = sourceKey
    }
    withContext(Dispatchers.IO) {
        if (preserveLiveSnapshot) {
            // A refresh must never blank Live TV. Keep the last complete
            // channel/EPG indexes readable until their replacements commit.
            runCatching { cacheFile().delete() }
            runCatching { channelCacheFile().delete() }
        } else {
            deletePersistedSourceCaches(sourceKey)
        }
        runCatching { seriesResolver.clearAll() }
        runCatching {
            xtreamDiskCacheDir().listFiles()?.forEach { it.delete() }
        }
    }
}

internal fun IptvRepository.deletePersistedSourceCaches(sourceKey: String, keepChannels: Boolean = false) {
    if (!keepChannels) runCatching { channelStore.deleteSource(sourceKey) }
    invalidatePagedChannelStoreCount()
    runCatching { epgIndex.deleteSource(sourceKey) }
    runCatching { cacheFile().delete() }
    runCatching { channelCacheFile().delete() }
}

/**
 * Releases what is held for Stalker portals that are no longer configured:
 * their channel list and, with it, the portal session that came with it.
 *
 * [loadStalkerChannels] cannot do this. When the last portal is removed
 * every caller returns before it is reached, so the removed portal's list
 * and session stayed in memory until the app was closed.
 *
 * Only portals that actually disappeared are dropped. A playlist toggled,
 * an EPG URL edited or a profile switched to one with the same portals
 * leaves every key in place, so unrelated changes keep sharing the download
 * they already have (measured: dropping it anyway cost a second full
 * 27.67 MB list on every playlist toggle).
 */
private fun IptvRepository.releaseStalkerStateForRemovedPortals(config: IptvConfig) {
    val liveKeys = activeStalkerPortalKeys(config)
    stalkerChannelListLoader.retainOnly(liveKeys)
    val livePortalIds = activeStalkerPortals(config).map { it.id }.toSet()
    if (cachedStalkerApis.keys.any { it !in livePortalIds }) {
        cachedStalkerApis = cachedStalkerApis.filterKeys { it in livePortalIds }
    }
}

/**
 * Runs before any entry point can decide it has nothing to do — the live TV
 * snapshot load, the cache-only warmup and the cached-snapshot read all pass
 * through here first, whether or not a source is configured. That makes it
 * the one place where "the last portal is gone" is actually observed, so it
 * is where the Stalker state of removed portals is released.
 *
 * `internal` so a test can drive it with a plain [IptvConfig], same
 * convention as [activePlaylists].
 */
internal fun IptvRepository.ensureCacheOwnership(profileId: String, config: IptvConfig) {
    releaseStalkerStateForRemovedPortals(config)
    val sig = buildSourceSignature(config)
    val ownerChanged = cacheOwnerProfileId != null && cacheOwnerProfileId != profileId
    val configChanged = cacheOwnerConfigSig != null && cacheOwnerConfigSig != sig
    if (ownerChanged || configChanged) {
        invalidateCache()
    }
    cacheOwnerProfileId = profileId
    cacheOwnerConfigSig = sig
    currentEpgIndexKey = epgIndexKey(profileId, config)
}

internal fun IptvRepository.cleanupStaleEpgTempFiles(maxAgeMs: Long = 3 * 60_000L) {
    runCatching {
        val now = System.currentTimeMillis()
        context.cacheDir.listFiles { _, name -> name.startsWith("epg_") && name.endsWith(".xml") }?.forEach { file ->
            val age = now - file.lastModified()
            if (age > maxAgeMs) {
                runCatching { file.delete() }
            }
        }
    }
}

internal fun IptvRepository.cleanupIptvCacheDirectory() {
    runCatching {
        val dir = File(context.filesDir, "iptv_cache")
        if (!dir.exists()) return
        dir.listFiles { _, name -> name.endsWith("_iptv_cache.json") }?.forEach { file ->
            if (file.length() > MAX_IPTV_CACHE_BYTES * 2) {
                runCatching { file.delete() }
            }
        }
    }
}

private fun IptvRepository.pruneOversizedIptvCacheFile() {
    runCatching {
        val file = cacheFile()
        if (!file.exists()) return
        if (file.length() > MAX_IPTV_CACHE_BYTES * 2) {
            file.delete()
        }
    }
}

/** Runs [runStorageMaintenance] in the background a little after a guide import. */
internal fun IptvRepository.scheduleStorageMaintenance() {
    iptvCacheScope.launch {
        delay(STORAGE_MAINTENANCE_DELAY_MS)
        runCatching { runStorageMaintenance() }
    }
}

internal suspend fun IptvRepository.runStorageMaintenanceImpl(force: Boolean): Unit = withContext(Dispatchers.IO) {
    if (!storageMaintenanceMutex.tryLock()) return@withContext
    try {
        val prefs = context.getSharedPreferences(STORAGE_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_STORAGE_MAINTENANCE_AT, 0L) < STORAGE_MAINTENANCE_INTERVAL_MS) {
            return@withContext
        }
        prefs.edit().putLong(KEY_STORAGE_MAINTENANCE_AT, now).apply()
        val inUse = buildSet {
            addAll(sharedSourceKeys.values)
            currentEpgIndexKey.takeIf { it.isNotBlank() }?.let(::add)
        }
        runCatching {
            IptvSourceStorage.keysToDelete(epgIndex.sourceUpdatedTimes(), inUse, now)
                .forEach { epgIndex.deleteSource(it) }
        }
        runCatching {
            IptvSourceStorage.keysToDelete(channelStore.sourceUpdatedTimes(), inUse, now)
                .forEach { channelStore.deleteSource(it) }
        }
        invalidatePagedChannelStoreCount()
        runCatching { epgIndex.compact() }
        runCatching { channelStore.compact() }
        runCatching { com.arflix.tv.recording.LiveRecordingStore.deleteOrphanFiles(context) }
    } finally {
        storageMaintenanceMutex.unlock()
    }
}

internal fun directoryBytes(dir: File): Long = runCatching {
    dir.walkTopDown().onFail { _, _ -> }.filter { it.isFile }.sumOf { it.length() }
}.getOrDefault(0L)

internal fun IptvRepository.currentEpgIndexKey(config: IptvConfig): String {
    val existing = currentEpgIndexKey
    if (existing.isNotBlank()) return existing
    return epgIndexKey(profileManager.getProfileIdSync(), config)
}

const private val STORAGE_PREFS = "iptv_storage"

const private val KEY_STORAGE_MAINTENANCE_AT = "maintenance_at_ms"

const private val STORAGE_MAINTENANCE_INTERVAL_MS = 20L * 60L * 60_000L

const private val STORAGE_MAINTENANCE_DELAY_MS = 90_000L
