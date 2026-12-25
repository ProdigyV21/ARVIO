package com.arflix.tv.data.repository

import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.repository.IptvRepository.StalkerCategorySnapshot
import com.arflix.tv.data.repository.IptvRepository.StalkerCategoryStoreEntry
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal suspend fun IptvRepository.loadStalkerCategories(
    portal: StalkerPortalEntry,
    kind: StalkerCatalogKind,
    fetchCategories: suspend (StalkerPortalEntry, StalkerCatalogKind) ->
        List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>? = { entry, requestedKind ->
            val api = com.arflix.tv.data.api.StalkerApi(entry.portalUrl, entry.macAddress)
            if (!api.handshake()) null else {
                api.getProfile()
                when (requestedKind) {
                    StalkerCatalogKind.MOVIES -> api.getVodCategories()
                    StalkerCatalogKind.SERIES -> api.getSeriesCategories()
                }
            }
        }
): StalkerCategorySnapshot {
    val profileId = profileManager.getProfileIdSync()
    val fingerprint = stalkerPortalFingerprint(portal)
    return stalkerCategoryFetchMutex.withLock {
        if (profileManager.getProfileIdSync() != profileId) {
            return@withLock StalkerCategorySnapshot(emptyList(), loaded = false)
        }
        val cached = stalkerCategorySnapshotOf(readStalkerCategoryStore()[portal.id], fingerprint, kind)
        if (cached.loaded) return@withLock cached
        val categories = try {
            fetchCategories(portal, kind)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            null
        }
        if (profileManager.getProfileIdSync() != profileId) {
            return@withLock StalkerCategorySnapshot(emptyList(), loaded = false)
        }
        if (categories != null) {
            writeStalkerCategoryStore(mapOf(portal.id to StalkerCategoryStoreEntry(
                fingerprint = fingerprint,
                fetchedAtMs = System.currentTimeMillis(),
                movies = categories.takeIf { kind == StalkerCatalogKind.MOVIES },
                series = categories.takeIf { kind == StalkerCatalogKind.SERIES }
            )))
        }
        stalkerCategorySnapshotOf(readStalkerCategoryStore()[portal.id], fingerprint, kind)
    }
}

/**
 * Turns one stored entry into what the screen shows.
 *
 * A portal re-pointed at another server or MAC keeps its id but earns a new
 * fingerprint. Its old names describe a catalog that is no longer there, so
 * they count as not loaded rather than being shown as this portal's.
 */
internal fun IptvRepository.stalkerCategorySnapshotOf(
    stored: StalkerCategoryStoreEntry?,
    fingerprint: String,
    kind: StalkerCatalogKind
): StalkerCategorySnapshot {
    if (stored == null || stored.fingerprint != fingerprint) {
        return StalkerCategorySnapshot(emptyList(), loaded = false)
    }
    val categories = when (kind) {
        StalkerCatalogKind.MOVIES -> stored.movies
        StalkerCatalogKind.SERIES -> stored.series
    }
    return StalkerCategorySnapshot(categories.orEmpty(), loaded = categories != null)
}

/**
 * Drops the entries whose category the user switched off for [portalId].
 *
 * Two deliberate non-filters:
 *  - **An empty [hiddenKeys] searches everything.** A portal nobody has
 *    configured must behave exactly as it did before this setting existed.
 *  - **An entry without a `category_id` is kept.** The portal did not say
 *    where it belongs, and "unknown" is not "unwanted" - dropping those
 *    would hide films the user never deselected.
 */
internal fun <T> IptvRepository.filterStalkerCategorySelection(
    items: List<T>,
    portalId: String,
    hiddenKeys: Collection<String>,
    categoryIdOf: (T) -> String?
): List<T> {
    if (items.isEmpty() || hiddenKeys.isEmpty()) return items
    val trimmedPortal = portalId.trim()
    if (trimmedPortal.isEmpty()) return items
    val hiddenForPortal = hiddenKeys
        .asSequence()
        .map { PlaylistGroupKey(it) }
        .filter { it.playlistId == trimmedPortal }
        .map { it.groupName }
        .filter { it.isNotBlank() }
        .toHashSet()
    if (hiddenForPortal.isEmpty()) return items
    return items.filter { item ->
        val categoryId = categoryIdOf(item)?.trim().orEmpty()
        categoryId.isBlank() || categoryId !in hiddenForPortal
    }
}

/**
 * A short, stable tag for the category selection of one portal, for the
 * source cache key.
 *
 * Without it a lookup made before the user changed the selection would be
 * served back afterwards, and the new setting would look like it did
 * nothing until the cache expired. Empty for an untouched portal, so every
 * entry cached by an earlier version stays valid.
 */

/**
 * The category ids switched off for one source (an Xtream playlist or a
 * Stalker portal), out of the shared `sourceId|categoryId` keys.
 */
internal fun IptvRepository.hiddenCategoryIdsFor(sourceId: String, hiddenKeys: Collection<String>): Set<String> {
    val trimmedSource = sourceId.trim()
    if (trimmedSource.isEmpty() || hiddenKeys.isEmpty()) return emptySet()
    return hiddenKeys
        .asSequence()
        .map { PlaylistGroupKey(it) }
        .filter { it.playlistId == trimmedSource }
        .map { it.groupName.trim() }
        .filter { it.isNotEmpty() }
        .toHashSet()
}

/** Same two rules as [filterStalkerCategorySelection]: no category id is kept. */
internal fun IptvRepository.isXtreamCategoryVisible(categoryId: String?, hiddenCategoryIds: Set<String>): Boolean {
    val id = categoryId?.trim().orEmpty()
    return id.isEmpty() || id !in hiddenCategoryIds
}

internal suspend fun IptvRepository.catalogCategoriesImpl(
    sourceId: String,
    kind: StalkerCatalogKind,
): StalkerCategorySnapshot {
    val trimmedId = sourceId.trim()
    val missing = StalkerCategorySnapshot(emptyList(), loaded = false)
    if (trimmedId.isEmpty()) return missing
    val config = observeConfig().first()
    if (config.stalkerPortals.any { it.id == trimmedId }) return stalkerCategories(trimmedId, kind)
    val creds = config.playlists.firstOrNull { it.id == trimmedId }
        ?.let { resolveXtreamCredentials(it) } ?: return missing
    return withContext(Dispatchers.IO) {
        val categories = when (kind) {
            StalkerCatalogKind.MOVIES -> loadXtreamVodCategoriesInternal(creds, allowNetwork = true)
                .mapNotNull { it.toInfoOrNull() }
                .map { com.arflix.tv.data.api.StalkerApi.StalkerCategory(it.categoryId, it.categoryName.ifBlank { it.categoryId }) }
            StalkerCatalogKind.SERIES -> loadXtreamSeriesCategoriesInternal(creds, allowNetwork = true)
                .mapNotNull { it.toInfoOrNull() }
                .map { com.arflix.tv.data.api.StalkerApi.StalkerCategory(it.categoryId, it.categoryName.ifBlank { it.categoryId }) }
        }
        // The panel answered (or failed) either way; an empty answer reads
        // as "no categories, everything is searched", never as pending.
        StalkerCategorySnapshot(categories, loaded = true)
    }
}

internal fun IptvRepository.stalkerCategorySelectionTag(portalId: String, hiddenKeys: Collection<String>): String {
    if (hiddenKeys.isEmpty()) return ""
    val trimmedPortal = portalId.trim()
    val forPortal = hiddenKeys
        .asSequence()
        .map { PlaylistGroupKey(it) }
        .filter { it.playlistId == trimmedPortal }
        .map { it.groupName }
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()
        .toList()
    if (forPortal.isEmpty()) return ""
    return MessageDigest.getInstance("MD5")
        .digest(forPortal.joinToString(",").toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(8)
}

internal fun stalkerPortalFingerprint(portal: StalkerPortalEntry): String {
    val raw = "${portal.portalUrl.trim().trimEnd('/').lowercase(Locale.ROOT)}|" +
        portal.macAddress.trim().uppercase(Locale.ROOT)
    return MessageDigest.getInstance("MD5").digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

private fun IptvRepository.stalkerCategoryStoreFile(): File {
    val dir = File(context.filesDir, "iptv_cache")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "${profileManager.getProfileIdSync()}_stalker_categories.json")
}

/**
 * The stored category names, read from disk once per process.
 *
 * A file that cannot be read is treated as an empty store rather than as an
 * error: the names are a convenience for the settings screen, and losing
 * them must never keep the channel list from loading.
 */
internal fun IptvRepository.readStalkerCategoryStore(): Map<String, StalkerCategoryStoreEntry> {
    stalkerCategoryStore?.let { return it }
    return synchronized(stalkerCategoryStoreLock) {
        stalkerCategoryStore?.let { return it }
        val loaded = runCatching {
            val file = stalkerCategoryStoreFile()
            if (!file.exists()) return@runCatching emptyMap()
            val payload = gson.fromJson(
                file.readText(StandardCharsets.UTF_8),
                StalkerCategoryStorePayload::class.java
            )
            payload?.portals.orEmpty()
        }.getOrDefault(emptyMap())
        stalkerCategoryStore = loaded
        loaded
    }
}

/**
 * Writes what [portals] answered, leaving every other portal's entry alone.
 *
 * A portal that answered null - never asked, or asked and not answered - is
 * skipped rather than stored as empty. Overwriting a good list with an
 * empty one because a single refresh went wrong is the failure this whole
 * change exists to remove.
 */
internal fun IptvRepository.writeStalkerCategoryStore(entries: Map<String, StalkerCategoryStoreEntry>) {
    if (entries.isEmpty()) return
    synchronized(stalkerCategoryStoreLock) {
        val merged = readStalkerCategoryStore().toMutableMap()
        for ((portalId, entry) in entries) {
            val previous = merged[portalId]?.takeIf { it.fingerprint == entry.fingerprint }
            merged[portalId] = entry.copy(
                movies = entry.movies ?: previous?.movies,
                series = entry.series ?: previous?.series
            )
        }
        stalkerCategoryStore = merged
        runCatching {
            stalkerCategoryStoreFile().writeText(
                gson.toJson(StalkerCategoryStorePayload(merged)),
                StandardCharsets.UTF_8
            )
        }
    }
}
