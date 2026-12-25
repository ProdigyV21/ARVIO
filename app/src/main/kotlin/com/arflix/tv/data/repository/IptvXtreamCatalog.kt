package com.arflix.tv.data.repository

import com.arflix.tv.data.repository.IptvRepository.XtreamSeriesCategoryInfo
import com.arflix.tv.data.repository.IptvRepository.XtreamVodCategoryInfo
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.io.File
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val maxSeriesEpisodeCacheEntries = 8
private const val xtreamVodCacheMs = 6 * 60 * 60_000L
private const val XTREAM_CATEGORY_FALLBACK_CONCURRENCY = 3
private val SEASON_KEY_REGEX = Regex("""\d{1,2}""")
private val FLEXIBLE_INT_REGEX = Regex("""\d{1,4}""")

internal fun xtreamCacheKey(creds: XtreamCredentials): String {
    return "${creds.baseUrl}|${creds.username}|${creds.password}"
}

private fun IptvRepository.ensureXtreamVodCacheOwnership(creds: XtreamCredentials) {
    val key = xtreamCacheKey(creds)
    if (xtreamVodCacheKey == key) return
    xtreamVodCacheKey = key
    xtreamVodLoadedAtMs = 0L
    xtreamSeriesLoadedAtMs = 0L
    cachedXtreamVodStreams = emptyList()
    cachedXtreamSeries = emptyList()
    cachedXtreamSeriesEpisodes = emptyMap()
    xtreamSeriesEpisodeInFlight = emptyMap()
}

internal fun IptvRepository.xtreamDiskCacheDir(): File = File(context.filesDir, "xtream_vod_disk_cache").also { it.mkdirs() }

internal fun xtreamDiskCacheHash(creds: XtreamCredentials): String {
    val raw = "${creds.baseUrl}|${creds.username}|${creds.password}"
    return MessageDigest.getInstance("MD5").digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

private fun IptvRepository.vodDiskCacheFile(creds: XtreamCredentials): File =
    File(xtreamDiskCacheDir(), "vod_${xtreamDiskCacheHash(creds)}.json")

private fun IptvRepository.seriesDiskCacheFile(creds: XtreamCredentials): File =
    File(xtreamDiskCacheDir(), "series_${xtreamDiskCacheHash(creds)}.json")

private fun <T> IptvRepository.readDiskCache(file: File, type: Type): XtreamDiskCache<T>? {
    val parentExists = file.parentFile?.exists() == true
    val parentFiles = runCatching { file.parentFile?.listFiles()?.map { it.name } }.getOrNull()
    if (!file.exists()) {
        System.err.println("[VOD-Cache] Disk cache file not found: ${file.absolutePath} (parent exists=$parentExists, parent files=$parentFiles)")
        return null
    }
    val sizeKb = file.length() / 1024
    System.err.println("[VOD-Cache] Reading disk cache: ${file.name} (${sizeKb}KB)")
    return runCatching {
        file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            gson.fromJson<XtreamDiskCache<T>>(reader, type)
        }
    }.onFailure { e ->
        System.err.println("[VOD-Cache] Failed to read disk cache: ${file.name}: ${e.message}")
    }.getOrNull()
}

private fun <T> IptvRepository.writeDiskCache(file: File, savedAtMs: Long, items: List<T>) {
    runCatching {
        file.parentFile?.mkdirs()
        val tmpFile = File(file.parentFile, "${file.name}.tmp")
        java.io.FileOutputStream(tmpFile).use { fos ->
            java.io.BufferedWriter(java.io.OutputStreamWriter(fos, StandardCharsets.UTF_8)).use { writer ->
                gson.toJson(XtreamDiskCache(savedAtMs, items), writer)
                writer.flush()
            }
            runCatching { fos.fd.sync() }  // Best-effort flush to disk; may fail on emulator
        }
        if (!tmpFile.renameTo(file)) {
            tmpFile.copyTo(file, overwrite = true)
            tmpFile.delete()
        }
        System.err.println("[VOD-Cache] Wrote disk cache: ${file.name} (${file.length() / 1024}KB), exists=${file.exists()}")
    }.onFailure { e ->
        System.err.println("[VOD-Cache] Failed to write disk cache: ${file.name}: ${e.message}")
    }
}

// ── Restructured load methods: disk cache + non-blocking network ─────

internal suspend fun IptvRepository.loadXtreamVodStreams(
    creds: XtreamCredentials,
    fast: Boolean = false
): List<XtreamVodStream> {
    return withContext(Dispatchers.IO) {
        // 1. Fast check: in-memory cache (no lock needed, fields are @Volatile)
        ensureXtreamVodCacheOwnership(creds)
        val now = System.currentTimeMillis()
        if (cachedXtreamVodStreams.isNotEmpty() && now - xtreamVodLoadedAtMs < xtreamVodCacheMs) {
            if (cachedVodIdIndex?.items !== cachedXtreamVodStreams) {
                cachedVodIdIndex = buildVodIdIndex(cachedXtreamVodStreams)
            }
            return@withContext cachedXtreamVodStreams
        }

        // 2. Check disk cache (fast — reading a file, not a network call)
        val diskFile = vodDiskCacheFile(creds)
        val diskCache: XtreamDiskCache<XtreamVodStream>? = readDiskCache(diskFile, vodDiskCacheType)
        if (diskCache != null && diskCache.items.isNotEmpty() && now - diskCache.savedAtMs < xtreamVodCacheMs) {
            System.err.println("[VOD-Cache] Loaded ${diskCache.items.size} VOD streams from disk cache (age ${(now - diskCache.savedAtMs) / 1000}s)")
            cachedXtreamVodStreams = diskCache.items
            xtreamVodLoadedAtMs = diskCache.savedAtMs
            cachedVodIdIndex = buildVodIdIndex(diskCache.items)
            return@withContext diskCache.items
        }

        // 3. Download from network — NO mutex held during download
        System.err.println("[VOD-Cache] Downloading VOD streams from network...")
        val downloadStart = System.currentTimeMillis()
        val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_vod_streams"
        val vod: List<XtreamVodStream> =
            requestXtreamList(url, XtreamVodStream::class.java, client = iptvHttpClient)
                ?.takeIf { it.isNotEmpty() }
                ?: loadXtreamListByCategory(
                    creds = creds,
                    action = "get_vod_streams",
                    categoryIds = loadXtreamVodCategoriesInternal(creds, allowNetwork = true).mapNotNull { it.categoryId },
                    itemClass = XtreamVodStream::class.java
                ).distinctBy { it.streamId ?: it.hashCode() }
        val elapsed = System.currentTimeMillis() - downloadStart
        System.err.println("[VOD-Cache] Downloaded ${vod.size} VOD streams in ${elapsed}ms")

        // 4. Swap into memory cache
        if (vod.isNotEmpty()) {
            val writeTime = System.currentTimeMillis()
            // Another provider may have taken the single memory slot during
            // the download; never file this provider's list under its key.
            if (xtreamVodCacheKey == xtreamCacheKey(creds)) {
                cachedXtreamVodStreams = vod
                xtreamVodLoadedAtMs = writeTime
                cachedVodIdIndex = buildVodIdIndex(vod)
            }
            // 5. Persist to disk in background
            runCatching { writeDiskCache(diskFile, writeTime, vod) }
            System.err.println("[VOD-Cache] Saved VOD streams to disk cache")
        } else if (diskCache != null && diskCache.items.isNotEmpty()) {
            // Network returned empty — use stale disk cache
            System.err.println("[VOD-Cache] Network returned empty, using stale disk cache (${diskCache.items.size} items)")
            cachedXtreamVodStreams = diskCache.items
            xtreamVodLoadedAtMs = diskCache.savedAtMs
            cachedVodIdIndex = buildVodIdIndex(diskCache.items)
            return@withContext diskCache.items
        }

        vod
    }
}

/**
 * Per-category fallback for panels that answer the catalog-wide
 * get_vod_streams / get_series with an empty list (or time out on it) and
 * only serve a category at a time - what players that browse by category
 * ask for, so the same login "works everywhere else". Used only when the
 * full list came back empty; the result is cached like the full list.
 */
private suspend fun <T> IptvRepository.loadXtreamListByCategory(
    creds: XtreamCredentials,
    action: String,
    categoryIds: List<String>,
    itemClass: Class<T>
): List<T> {
    val ids = categoryIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (ids.isEmpty()) return emptyList()
    // A panel whose categories really are empty must not be asked once per
    // category on every title opened.
    val attemptKey = "$action|${xtreamCacheKey(creds)}"
    val lastEmpty = xtreamCategoryFallbackEmptyAt[attemptKey]
    if (lastEmpty != null && System.currentTimeMillis() - lastEmpty < xtreamVodCacheMs) return emptyList()
    System.err.println("[VOD-Cache] $action returned nothing; loading ${ids.size} categories one by one")
    val gate = Semaphore(XTREAM_CATEGORY_FALLBACK_CONCURRENCY)
    val items = coroutineScope {
        ids.map { categoryId ->
            async {
                gate.withPermit {
                    val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}" +
                        "&action=$action&category_id=${java.net.URLEncoder.encode(categoryId, "UTF-8")}"
                    requestXtreamList(url, itemClass, client = iptvHttpClient).orEmpty()
                }
            }
        }.awaitAll().flatten()
    }
    if (items.isEmpty()) xtreamCategoryFallbackEmptyAt[attemptKey] = System.currentTimeMillis()
    else xtreamCategoryFallbackEmptyAt.remove(attemptKey)
    System.err.println("[VOD-Cache] $action by category: ${items.size} items")
    return items
}

internal suspend fun IptvRepository.getXtreamVodStreams(
    creds: XtreamCredentials,
    allowNetwork: Boolean,
    fast: Boolean = false
): List<XtreamVodStream> {
    if (allowNetwork) return loadXtreamVodStreams(creds, fast = fast)
    // If no network allowed, try memory first, then disk
    ensureXtreamVodCacheOwnership(creds)
    if (cachedXtreamVodStreams.isNotEmpty()) return cachedXtreamVodStreams
    // Try disk cache even when network not allowed
    return withContext(Dispatchers.IO) {
        val diskCache: XtreamDiskCache<XtreamVodStream>? = readDiskCache(vodDiskCacheFile(creds), vodDiskCacheType)
        if (diskCache != null && diskCache.items.isNotEmpty()) {
            cachedXtreamVodStreams = diskCache.items
            xtreamVodLoadedAtMs = diskCache.savedAtMs
            cachedVodIdIndex = buildVodIdIndex(diskCache.items)
            diskCache.items
        } else {
            emptyList()
        }
    }
}

internal suspend fun IptvRepository.loadXtreamSeriesList(
    creds: XtreamCredentials,
    fast: Boolean = false
): List<XtreamSeriesItem> {
    return withContext(Dispatchers.IO) {
        // 1. Fast check: in-memory cache
        ensureXtreamVodCacheOwnership(creds)
        val now = System.currentTimeMillis()
        if (cachedXtreamSeries.isNotEmpty() && now - xtreamSeriesLoadedAtMs < xtreamVodCacheMs) {
            return@withContext cachedXtreamSeries
        }

        // 2. Check disk cache
        val diskFile = seriesDiskCacheFile(creds)
        val diskCache: XtreamDiskCache<XtreamSeriesItem>? = readDiskCache(diskFile, seriesDiskCacheType)
        if (diskCache != null && diskCache.items.isNotEmpty() && now - diskCache.savedAtMs < xtreamVodCacheMs) {
            System.err.println("[VOD-Cache] Loaded ${diskCache.items.size} series from disk cache (age ${(now - diskCache.savedAtMs) / 1000}s)")
            cachedXtreamSeries = diskCache.items
            xtreamSeriesLoadedAtMs = diskCache.savedAtMs
            return@withContext diskCache.items
        }

        // 3. Download from network — NO mutex held
        System.err.println("[VOD-Cache] Downloading series list from network...")
        val downloadStart = System.currentTimeMillis()
        val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_series"
        val series: List<XtreamSeriesItem> =
            requestXtreamList(url, XtreamSeriesItem::class.java, client = iptvHttpClient)
                ?.takeIf { it.isNotEmpty() }
                ?: loadXtreamListByCategory(
                    creds = creds,
                    action = "get_series",
                    categoryIds = loadXtreamSeriesCategoriesInternal(creds, allowNetwork = true).mapNotNull { it.categoryId },
                    itemClass = XtreamSeriesItem::class.java
                ).distinctBy { it.seriesId ?: it.hashCode() }
        val elapsed = System.currentTimeMillis() - downloadStart
        System.err.println("[VOD-Cache] Downloaded ${series.size} series in ${elapsed}ms")

        // 4. Swap into memory cache
        if (series.isNotEmpty()) {
            val writeTime = System.currentTimeMillis()
            if (xtreamVodCacheKey == xtreamCacheKey(creds)) {
                cachedXtreamSeries = series
                xtreamSeriesLoadedAtMs = writeTime
            }
            // 5. Persist to disk
            runCatching { writeDiskCache(diskFile, writeTime, series) }
            System.err.println("[VOD-Cache] Saved series list to disk cache")
        } else if (diskCache != null && diskCache.items.isNotEmpty()) {
            System.err.println("[VOD-Cache] Network returned empty, using stale disk cache (${diskCache.items.size} items)")
            cachedXtreamSeries = diskCache.items
            xtreamSeriesLoadedAtMs = diskCache.savedAtMs
            return@withContext diskCache.items
        }

        series
    }
}

internal suspend fun IptvRepository.getXtreamSeriesList(
    creds: XtreamCredentials,
    allowNetwork: Boolean,
    fast: Boolean = false
): List<XtreamSeriesItem> {
    if (allowNetwork) return loadXtreamSeriesList(creds, fast = fast)
    // If no network allowed, try memory first, then disk
    ensureXtreamVodCacheOwnership(creds)
    if (cachedXtreamSeries.isNotEmpty()) return cachedXtreamSeries
    return withContext(Dispatchers.IO) {
        val diskCache: XtreamDiskCache<XtreamSeriesItem>? = readDiskCache(seriesDiskCacheFile(creds), seriesDiskCacheType)
        if (diskCache != null && diskCache.items.isNotEmpty()) {
            cachedXtreamSeries = diskCache.items
            xtreamSeriesLoadedAtMs = diskCache.savedAtMs
            diskCache.items
        } else {
            emptyList()
        }
    }
}

private suspend fun IptvRepository.loadXtreamSeriesEpisodes(
    creds: XtreamCredentials,
    seriesId: Int,
    fast: Boolean = false
): List<XtreamSeriesEpisode> {
    ensureXtreamVodCacheOwnership(creds)
    val cached = cachedXtreamSeriesEpisodes[seriesId]
    if (!cached.isNullOrEmpty()) return cached

    val existingInFlight = xtreamSeriesEpisodeInFlightMutex.withLock {
        xtreamSeriesEpisodeInFlight[seriesId]
    }
    if (existingInFlight != null) return existingInFlight.await()

    return coroutineScope {
        val created = async(Dispatchers.IO) {
            val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_series_info&series_id=$seriesId"
            val info: JsonObject = requestJson(
                url,
                JsonObject::class.java,
                client = if (fast) xtreamLookupHttpClient else iptvHttpClient
            ) ?: return@async emptyList()
            val parsed = parseXtreamSeriesEpisodes(info)
            if (!fast && parsed.isNotEmpty()) {
                xtreamSeriesEpisodeCacheMutex.withLock {
                    val next = LinkedHashMap(cachedXtreamSeriesEpisodes)
                    next[seriesId] = parsed
                    while (next.size > maxSeriesEpisodeCacheEntries) {
                        val oldestKey = next.keys.firstOrNull() ?: break
                        next.remove(oldestKey)
                    }
                    cachedXtreamSeriesEpisodes = next
                }
            }
            parsed
        }

        val deferred = xtreamSeriesEpisodeInFlightMutex.withLock {
            val race = xtreamSeriesEpisodeInFlight[seriesId]
            if (race != null) {
                created.cancel()
                race
            } else {
                xtreamSeriesEpisodeInFlight = xtreamSeriesEpisodeInFlight + (seriesId to created)
                created
            }
        }

        try {
            deferred.await()
        } finally {
            xtreamSeriesEpisodeInFlightMutex.withLock {
                if (xtreamSeriesEpisodeInFlight[seriesId] === deferred) {
                    xtreamSeriesEpisodeInFlight = xtreamSeriesEpisodeInFlight - seriesId
                }
            }
        }
    }
}

internal suspend fun IptvRepository.getXtreamSeriesEpisodes(
    creds: XtreamCredentials,
    seriesId: Int,
    allowNetwork: Boolean,
    fast: Boolean = false
): List<XtreamSeriesEpisode> {
    if (allowNetwork) return loadXtreamSeriesEpisodes(creds, seriesId, fast = fast)
    ensureXtreamVodCacheOwnership(creds)
    return cachedXtreamSeriesEpisodes[seriesId].orEmpty()
}

private fun parseXtreamSeriesEpisodes(root: JsonObject): List<XtreamSeriesEpisode> {
    val episodesElement = root.get("episodes") ?: return emptyList()
    val episodeObjects = mutableListOf<Pair<JsonObject, Int?>>()
    collectXtreamEpisodeObjects(episodesElement, seasonHint = null, out = episodeObjects)
    if (episodeObjects.isEmpty()) return emptyList()

    return episodeObjects.mapNotNull { (item, seasonHint) ->
        parseEpisodeObject(item, seasonHint = seasonHint, fallbackIndex = null)
    }
}

private fun parseSeasonKey(raw: String): Int? {
    if (raw.isBlank()) return null
    val parsed = raw.toIntOrNull() ?: SEASON_KEY_REGEX.find(raw)?.value?.toIntOrNull()
    return parsed?.takeIf { it in 0..99 }
}

private fun parseSeasonEpisodes(seasonKey: Int?, array: JsonArray): List<XtreamSeriesEpisode> {
    val out = mutableListOf<XtreamSeriesEpisode>()
    array.forEachIndexed { index, element ->
        val item = element?.asJsonObject ?: return@forEachIndexed
        parseEpisodeObject(item, seasonHint = seasonKey, fallbackIndex = index)?.let { out += it }
    }
    return out
}

private fun collectXtreamEpisodeObjects(
    element: com.google.gson.JsonElement?,
    seasonHint: Int?,
    out: MutableList<Pair<JsonObject, Int?>>
) {
    when {
        element == null || element.isJsonNull -> return
        element.isJsonArray -> {
            element.asJsonArray.forEach { child ->
                collectXtreamEpisodeObjects(child, seasonHint, out)
            }
        }
        !element.isJsonObject -> return
        else -> {
            val obj = element.asJsonObject
            val objectSeasonHint = seasonHint
                ?: parseFlexibleInt(obj.get("season"))
                ?: parseFlexibleInt(obj.get("season_number"))
                ?: parseFlexibleInt(obj.get("season_num"))
            if (looksLikeXtreamEpisodeObject(obj)) {
                out += obj to objectSeasonHint
                return
            }

            val nestedEpisodes = obj.get("episodes")
            if (nestedEpisodes != null && !nestedEpisodes.isJsonNull) {
                collectXtreamEpisodeObjects(nestedEpisodes, objectSeasonHint, out)
            }

            obj.entrySet().forEach { (key, value) ->
                if (key.equals("episodes", ignoreCase = true)) return@forEach
                val keyedSeasonHint = parseSeasonKey(key) ?: objectSeasonHint
                collectXtreamEpisodeObjects(value, keyedSeasonHint, out)
            }
        }
    }
}

private fun looksLikeXtreamEpisodeObject(obj: JsonObject): Boolean {
    if (parseFlexibleInt(obj.get("id")) != null) return true
    if (parseFlexibleInt(obj.get("stream_id")) != null) return true
    if (parseFlexibleInt(obj.get("episode_id")) != null) return true
    if (parseFlexibleInt(obj.get("episode_num")) != null) return true
    if (parseFlexibleInt(obj.get("episode_number")) != null) return true
    val infoObj = obj.get("info")?.takeIf { it.isJsonObject }?.asJsonObject
    if (infoObj != null) {
        if (parseFlexibleInt(infoObj.get("id")) != null) return true
        if (parseFlexibleInt(infoObj.get("stream_id")) != null) return true
        if (parseFlexibleInt(infoObj.get("episode_id")) != null) return true
        if (parseFlexibleInt(infoObj.get("episode_num")) != null) return true
        if (parseFlexibleInt(infoObj.get("episode_number")) != null) return true
    }
    return false
}

private fun parseEpisodeObject(
    item: JsonObject,
    seasonHint: Int?,
    fallbackIndex: Int?
): XtreamSeriesEpisode? {
    val infoObj = item.get("info")?.takeIf { it.isJsonObject }?.asJsonObject
    val rawTitle = item.get("title")?.asString?.trim().orEmpty().ifBlank {
        infoObj?.get("title")?.asString?.trim().orEmpty()
    }
    val parsedSeasonEpisode = extractSeasonEpisodeFromName(rawTitle)
    val resolvedSeason = seasonHint
        ?: parseFlexibleInt(item.get("season"))
        ?: parseFlexibleInt(item.get("season_number"))
        ?: parseFlexibleInt(item.get("season_num"))
        ?: parseFlexibleInt(infoObj?.get("season"))
        ?: parseFlexibleInt(infoObj?.get("season_number"))
        ?: parseFlexibleInt(infoObj?.get("season_num"))
        ?: parsedSeasonEpisode?.first
        ?: 1
    val episodeNum = parseFlexibleInt(item.get("episode_num"))
        ?: parseFlexibleInt(item.get("episode"))
        ?: parseFlexibleInt(item.get("episode_number"))
        ?: parseFlexibleInt(item.get("number"))
        ?: parseFlexibleInt(item.get("sort"))
        ?: parseFlexibleInt(item.get("sort_order"))
        ?: parseFlexibleInt(infoObj?.get("episode_num"))
        ?: parseFlexibleInt(infoObj?.get("episode"))
        ?: parseFlexibleInt(infoObj?.get("episode_number"))
        ?: parseFlexibleInt(infoObj?.get("number"))
        ?: parseFlexibleInt(infoObj?.get("sort"))
        ?: parsedSeasonEpisode?.second
        ?: extractEpisodeOnlyFromName(rawTitle)
        ?: fallbackIndex?.let { it + 1 }
        ?: 1
    val id = parseFlexibleInt(item.get("id"))
        ?: parseFlexibleInt(item.get("stream_id"))
        ?: parseFlexibleInt(item.get("episode_id"))
        ?: parseFlexibleInt(infoObj?.get("id"))
        ?: parseFlexibleInt(infoObj?.get("stream_id"))
        ?: parseFlexibleInt(infoObj?.get("episode_id"))
        ?: return null
    val title = rawTitle.ifBlank { "S${resolvedSeason}E${episodeNum}" }
    val ext = item.get("container_extension")?.asString?.trim()?.ifBlank { null }
        ?: infoObj?.get("container_extension")?.asString?.trim()?.ifBlank { null }
    return XtreamSeriesEpisode(
        id = id,
        season = resolvedSeason,
        episode = episodeNum,
        title = title,
        containerExtension = ext
    )
}

private fun parseFlexibleInt(element: com.google.gson.JsonElement?): Int? {
    if (element == null || element.isJsonNull) return null
    return runCatching {
        when {
            element.isJsonPrimitive && element.asJsonPrimitive.isNumber -> {
                val number = element.asDouble
                if (number.isFinite()) number.toInt() else null
            }
            element.isJsonPrimitive -> {
                val raw = element.asString.trim()
                raw.toIntOrNull()
                    ?: raw.toDoubleOrNull()?.toInt()
                    ?: FLEXIBLE_INT_REGEX.find(raw)?.value?.toIntOrNull()
            }
            else -> null
        }
    }.getOrNull()
}

private fun IptvRepository.vodCategoriesDiskCacheFile(creds: XtreamCredentials): File =
    File(xtreamDiskCacheDir(), "categories_vod_${xtreamDiskCacheHash(creds)}.json")

private fun IptvRepository.seriesCategoriesDiskCacheFile(creds: XtreamCredentials): File =
    File(xtreamDiskCacheDir(), "categories_series_${xtreamDiskCacheHash(creds)}.json")

internal suspend fun IptvRepository.loadXtreamVodCategoriesInternal(
    creds: XtreamCredentials,
    allowNetwork: Boolean
): List<XtreamVodCategoryWire> = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    // The in-memory slot holds one provider. With several playlists, the
    // second one used to get the first one's categories back.
    val owner = xtreamDiskCacheHash(creds)
    if (xtreamVodCategoriesOwner != owner) {
        cachedXtreamVodCategories = emptyList()
        xtreamVodCategoriesLoadedAtMs = 0L
        xtreamVodCategoriesOwner = owner
    }
    if (cachedXtreamVodCategories.isNotEmpty() && now - xtreamVodCategoriesLoadedAtMs < xtreamVodCacheMs) {
        return@withContext cachedXtreamVodCategories
    }
    val diskFile = vodCategoriesDiskCacheFile(creds)
    val diskCache: XtreamDiskCache<XtreamVodCategoryWire>? =
        readDiskCache(diskFile, vodCategoriesDiskCacheType)
    if (diskCache != null && diskCache.items.isNotEmpty() &&
        now - diskCache.savedAtMs < xtreamVodCacheMs
    ) {
        cachedXtreamVodCategories = diskCache.items
        xtreamVodCategoriesLoadedAtMs = diskCache.savedAtMs
        return@withContext diskCache.items
    }
    if (!allowNetwork) {
        val items = diskCache?.items.orEmpty()
        if (items.isNotEmpty() && diskCache != null) {
            cachedXtreamVodCategories = items
            xtreamVodCategoriesLoadedAtMs = diskCache.savedAtMs
        }
        return@withContext items
    }
    val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_vod_categories"
    val list: List<XtreamVodCategoryWire> = requestXtreamList(url, XtreamVodCategoryWire::class.java, client = xtreamLookupHttpClient) ?: emptyList()
    if (list.isNotEmpty()) {
        val ts = System.currentTimeMillis()
        cachedXtreamVodCategories = list
        xtreamVodCategoriesLoadedAtMs = ts
        runCatching { writeDiskCache(diskFile, ts, list) }
    }
    list
}

internal suspend fun IptvRepository.loadXtreamSeriesCategoriesInternal(
    creds: XtreamCredentials,
    allowNetwork: Boolean
): List<XtreamSeriesCategoryWire> = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    // The in-memory slot holds one provider. With several playlists, the
    // second one used to get the first one's categories back.
    val owner = xtreamDiskCacheHash(creds)
    if (xtreamSeriesCategoriesOwner != owner) {
        cachedXtreamSeriesCategories = emptyList()
        xtreamSeriesCategoriesLoadedAtMs = 0L
        xtreamSeriesCategoriesOwner = owner
    }
    if (cachedXtreamSeriesCategories.isNotEmpty() && now - xtreamSeriesCategoriesLoadedAtMs < xtreamVodCacheMs) {
        return@withContext cachedXtreamSeriesCategories
    }
    val diskFile = seriesCategoriesDiskCacheFile(creds)
    val diskCache: XtreamDiskCache<XtreamSeriesCategoryWire>? =
        readDiskCache(diskFile, seriesCategoriesDiskCacheType)
    if (diskCache != null && diskCache.items.isNotEmpty() &&
        now - diskCache.savedAtMs < xtreamVodCacheMs
    ) {
        cachedXtreamSeriesCategories = diskCache.items
        xtreamSeriesCategoriesLoadedAtMs = diskCache.savedAtMs
        return@withContext diskCache.items
    }
    if (!allowNetwork) {
        val items = diskCache?.items.orEmpty()
        if (items.isNotEmpty() && diskCache != null) {
            cachedXtreamSeriesCategories = items
            xtreamSeriesCategoriesLoadedAtMs = diskCache.savedAtMs
        }
        return@withContext items
    }
    val url = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_series_categories"
    val list: List<XtreamSeriesCategoryWire> = requestXtreamList(url, XtreamSeriesCategoryWire::class.java, client = xtreamLookupHttpClient) ?: emptyList()
    if (list.isNotEmpty()) {
        val ts = System.currentTimeMillis()
        cachedXtreamSeriesCategories = list
        xtreamSeriesCategoriesLoadedAtMs = ts
        runCatching { writeDiskCache(diskFile, ts, list) }
    }
    list
}

internal fun XtreamVodCategoryWire.toInfoOrNull(): XtreamVodCategoryInfo? {
    val id = categoryId?.trim().orEmpty()
    val name = categoryName?.trim().orEmpty()
    if (id.isBlank()) return null
    return XtreamVodCategoryInfo(id, name)
}

internal fun XtreamSeriesCategoryWire.toInfoOrNull(): XtreamSeriesCategoryInfo? {
    val id = categoryId?.trim().orEmpty()
    val name = categoryName?.trim().orEmpty()
    if (id.isBlank()) return null
    return XtreamSeriesCategoryInfo(id, name)
}
