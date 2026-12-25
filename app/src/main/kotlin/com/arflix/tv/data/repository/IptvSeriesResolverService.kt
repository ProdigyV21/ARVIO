package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class ResolverSeriesEntry(
    val seriesId: Int,
    val name: String = "",
    val normalizedName: String = "",
    val canonicalTitleKey: String = "",
    val titleTokens: Set<String> = emptySet(),
    val tmdb: String?,
    val imdb: String?,
    val year: Int?
)

internal data class ResolverCatalogIndex(
    val createdAtMs: Long,
    val entries: List<ResolverSeriesEntry>,
    val tmdbMap: Map<String, List<ResolverSeriesEntry>>,
    val imdbMap: Map<String, List<ResolverSeriesEntry>>,
    val canonicalTitleMap: Map<String, List<ResolverSeriesEntry>>,
    val tokenMap: Map<String, List<ResolverSeriesEntry>>,
    // Series id -> catalog name. The name is where a provider puts its
    // quality marker ("UHD - The Gentlemen"), and the episode paths that
    // resolve from a stored binding never see the catalog entry itself.
    val idNameMap: Map<Int, String> = emptyMap()
)

internal data class ResolverCandidate(
    val entry: ResolverSeriesEntry,
    val confidence: Float,
    val method: String,
    val baseScore: Int
)

internal data class ResolverEpisodeHit(
    val episode: XtreamSeriesEpisode,
    val score: Int
)

internal data class ResolverCachedResolvedEpisode(
    val streamId: Int,
    val containerExtension: String?,
    val seriesId: Int,
    val confidence: Float,
    val method: String,
    val title: String? = null,
    // Nullable on purpose: this class is stored as Gson JSON and has
    // parameters without defaults, so Gson allocates it without running the
    // Kotlin constructor and skips every default value. A non-null
    // `String = ""` would therefore arrive as null from older cache entries
    // and crash on first touch - the same trap documented on
    // [StalkerPortalEntry]. Always read it with `?.takeIf { ... }`.
    val seriesName: String? = null,
    val savedAtMs: Long
)

internal data class ResolverPersistedCatalog(
    val formatVersion: Int = 0,
    val createdAtMs: Long = 0L,
    val entries: List<ResolverSeriesEntry> = emptyList()
)

internal data class ResolverPersistedResolved(
    val items: Map<String, ResolverCachedResolvedEpisode> = emptyMap()
)

internal data class ResolverPersistedSeriesInfo(
    val savedAtMs: Long = 0L,
    val episodes: List<XtreamSeriesEpisode> = emptyList()
)

internal data class ResolverPersistedSeriesBindings(
    val items: Map<String, List<Int>> = emptyMap()
)

internal class IptvSeriesResolverService(private val repository: IptvRepository) {
    private val prefs by lazy { repository.context.getSharedPreferences("iptv_series_resolver_cache_v1", Context.MODE_PRIVATE) }
    private val catalogLoadMutex = Mutex()
    private val catalogTtlMs = 24 * 60 * 60_000L
    private val resolvedTtlMs = 24 * 60 * 60_000L
    private val seriesInfoTtlMs = 24 * 60 * 60_000L
    private val catalogMemory = ConcurrentHashMap<String, ResolverCatalogIndex>()
    private val persistedSeriesNames = mutableMapOf<String, Map<Int, String>>()
    private val seriesNamesLock = Any()
    private val resolvedMemory = object : LinkedHashMap<String, ResolverCachedResolvedEpisode>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolverCachedResolvedEpisode>?): Boolean {
            return size > 512
        }
    }
    private val resolvedLock = Any()
    // Multi-binding: a single show name/ID can match multiple series entries
    // in the provider catalog (different qualities, dub variants, etc).
    // Storing the full list lets the picker show every resolved variant.
    private val seriesBindingMemory = object : LinkedHashMap<String, List<Int>>(2048, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Int>>?): Boolean {
            return size > 2048
        }
    }
    private val maxSeriesBindingsPerKey = 8
    private val seriesBindingLock = Any()
    private val seriesInfoMemory = object : LinkedHashMap<String, List<XtreamSeriesEpisode>>(50, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<XtreamSeriesEpisode>>?): Boolean {
            return size > 50
        }
    }
    private val seriesInfoLock = Any()

    private fun catalogPrefKey(providerKey: String): String = "catalog_${providerKey.hashCode()}"

    private val resolvedPrefKey = "resolved_episode_map"
    // v2: stores List<Int> per binding key instead of single Int.
    // Bumping the key avoids parsing failures against the legacy single-id format.
    private val seriesBindingPrefKey = "series_binding_map_v2"
    private fun seriesInfoPrefKey(providerKey: String, seriesId: Int): String =
        "series_info_${(providerKey + "|" + seriesId).hashCode()}"

    /**
     * Entries are stored with their *pre-computed* normalized name, canonical
     * key and tokens. Whenever the normalization changes, those fields become
     * incompatible with freshly normalized queries and every title lookup
     * silently misses until the 24h TTL expires — longer still, because an
     * empty network response deliberately keeps the stale catalog alive.
     * Bumping this version discards such entries instead. Legacy JSON has no
     * field and therefore deserializes to 0.
     */
    private val catalogFormatVersion = 1

    /**
     * The series index lives in a gzip file, not in SharedPreferences: a large
     * provider (50k+ series) did not fit the old 50,000-entry prefs cap, so every
     * fresh start normalised all titles again (~60 s of a core on a TV).
     */
    private val catalogDir: java.io.File? by lazy {
        runCatching { repository.context.cacheDir?.path }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { java.io.File(it, "iptv_series_catalog") }
    }
    private fun catalogFile(providerKey: String): java.io.File? =
        catalogDir?.let { java.io.File(it, "catalog_${providerKey.hashCode()}.json.gz") }

    private fun readCatalogFile(providerKey: String): ResolverPersistedCatalog? {
        val file = catalogFile(providerKey) ?: return null
        if (!file.isFile) return null
        val persisted = try {
            java.io.InputStreamReader(
                java.util.zip.GZIPInputStream(java.io.BufferedInputStream(file.inputStream())),
                Charsets.UTF_8
            ).use { reader -> repository.gson.fromJson(reader, ResolverPersistedCatalog::class.java) }
        } catch (_: Throwable) { null }
        if (persisted == null || persisted.formatVersion != catalogFormatVersion || persisted.entries.isNullOrEmpty()) {
            runCatching { file.delete() }
            return null
        }
        return persisted
    }

    private fun writeCatalogFile(providerKey: String, payload: ResolverPersistedCatalog) {
        val dir = catalogDir ?: return
        val target = catalogFile(providerKey) ?: return
        val tmp = java.io.File(dir, target.name + ".tmp")
        try {
            dir.mkdirs()
            java.io.OutputStreamWriter(
                java.util.zip.GZIPOutputStream(java.io.BufferedOutputStream(tmp.outputStream())),
                Charsets.UTF_8
            ).use { writer -> repository.gson.toJson(payload, writer) }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
            // The file replaces the legacy prefs copy, which was loaded into memory
            // with every read of this preferences file.
            runCatching { prefs.edit().remove(catalogPrefKey(providerKey)).apply() }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
        }
    }

    private fun readPersistedCatalog(providerKey: String): ResolverPersistedCatalog? {
        readCatalogFile(providerKey)?.let { return it }
        val raw = try { prefs.getString(catalogPrefKey(providerKey), null) } catch (_: Exception) { null }
        if (raw.isNullOrBlank()) return null
        val persisted = try {
            repository.gson.fromJson(raw, ResolverPersistedCatalog::class.java)
        } catch (_: Exception) { null } ?: return null
        if (persisted.formatVersion != catalogFormatVersion) {
            System.err.println(
                "[VOD-Resolver] loadCatalog: discarding catalog written in format " +
                    "${persisted.formatVersion} (current $catalogFormatVersion)"
            )
            runCatching { prefs.edit().remove(catalogPrefKey(providerKey)).apply() }
            return null
        }
        return persisted.takeIf { it.entries.isNotEmpty() }
    }

    suspend fun refreshCatalog(
        providerKey: String,
        creds: XtreamCredentials
    ) {
        // The warm-up runs every time the TV page loads its playlist. Rebuilding the
        // index re-normalises every series title (regex heavy: about one core for tens
        // of seconds on TV hardware) even when the series list has not changed, so
        // only rebuild when the list on hand is newer than the index built from it.
        loadCatalog(
            providerKey, creds, allowNetwork = true, forceRefresh = false,
            minCreatedAtMs = repository.xtreamSeriesLoadedAtMs,
        )
    }

    suspend fun prefetchSeriesInfo(
        providerKey: String,
        creds: XtreamCredentials,
        showTitle: String,
        tmdbId: Int?,
        imdbId: String?,
        year: Int?
    ) {
        val normalizedShow = normalizeLookupText(showTitle)
        val normalizedTmdb = normalizeTmdbId(tmdbId)
        val normalizedImdb = normalizeImdbId(imdbId)
        if (normalizedShow.isBlank() && normalizedTmdb.isNullOrBlank() && normalizedImdb.isNullOrBlank()) return

        val catalog = loadCatalog(providerKey, creds, allowNetwork = true, forceRefresh = false)
        if (catalog.entries.isEmpty()) return
        val candidates = buildCandidates(catalog, normalizedShow, normalizedTmdb, normalizedImdb, year)
        if (candidates.isEmpty()) return

        val probeList = if (candidates.first().confidence >= 0.9f) {
            candidates.take(1)
        } else {
            candidates.take(2)
        }
        coroutineScope {
            probeList.map { candidate ->
                async {
                    withTimeoutOrNull(5_000L) {
                        loadSeriesInfo(
                            providerKey = providerKey,
                            creds = creds,
                            seriesId = candidate.entry.seriesId,
                            allowNetwork = true
                        )
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun resolveEpisode(
        providerKey: String,
        creds: XtreamCredentials,
        showTitle: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        imdbId: String?,
        year: Int?,
        allowNetwork: Boolean
    ): ResolverCachedResolvedEpisode? = resolveEpisodeVariants(
        providerKey = providerKey,
        creds = creds,
        showTitle = showTitle,
        season = season,
        episode = episode,
        tmdbId = tmdbId,
        imdbId = imdbId,
        year = year,
        allowNetwork = allowNetwork
    ).firstOrNull()

    /**
     * Cache-only fast path used at the top of `findEpisodeVodSources`.
     * Returns one variant per bound series ID whose episode list is
     * already cached (memory or fresh SharedPrefs entry). Empty list
     * means "no fast-path hit — fall through to normal resolution".
     */
    fun tryFastResolveEpisodeFromCache(
        providerKey: String,
        showTitle: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        imdbId: String?
    ): List<ResolverCachedResolvedEpisode> {
        val normalizedShow = normalizeLookupText(showTitle)
        val normalizedTmdb = normalizeTmdbId(tmdbId)
        val normalizedImdb = normalizeImdbId(imdbId)
        val bindingKeys = buildSeriesBindingKeys(
            providerKey = providerKey,
            normalizedTmdb = normalizedTmdb,
            normalizedImdb = normalizedImdb,
            normalizedShow = normalizedShow
        )
        val seriesIds = readSeriesBinding(bindingKeys)
        if (seriesIds.isEmpty()) return emptyList()

        val now = System.currentTimeMillis()
        val out = mutableListOf<ResolverCachedResolvedEpisode>()
        for (seriesId in seriesIds) {
            val infoKey = "$providerKey|$seriesId"
            var episodes: List<XtreamSeriesEpisode>? = synchronized(seriesInfoLock) {
                seriesInfoMemory[infoKey]
            }
            if (episodes.isNullOrEmpty()) {
                val raw = prefs.getString(seriesInfoPrefKey(providerKey, seriesId), null) ?: continue
                val persisted = try {
                    repository.gson.fromJson(raw, ResolverPersistedSeriesInfo::class.java)
                } catch (_: Exception) { null } ?: continue
                if (persisted.episodes.isEmpty()) continue
                if (now - persisted.savedAtMs > seriesInfoTtlMs) continue
                synchronized(seriesInfoLock) {
                    seriesInfoMemory[infoKey] = persisted.episodes
                }
                episodes = persisted.episodes
            }
            val list = episodes ?: continue
            val hits = matchEpisodes(list, season, episode)
            val best = hits.maxByOrNull { it.score } ?: continue
            out += ResolverCachedResolvedEpisode(
                streamId = best.episode.id,
                containerExtension = best.episode.containerExtension,
                seriesId = seriesId,
                confidence = 0.995f,
                method = "fast_path_cache",
                title = best.episode.title,
                seriesName = cachedSeriesName(providerKey, seriesId),
                savedAtMs = now
            )
        }
        return out.distinctBy { it.streamId }
    }

    suspend fun resolveEpisodeVariants(
        providerKey: String,
        creds: XtreamCredentials,
        showTitle: String,
        season: Int,
        episode: Int,
        tmdbId: Int?,
        imdbId: String?,
        year: Int?,
        allowNetwork: Boolean
    ): List<ResolverCachedResolvedEpisode> {
        val resolveStart = System.currentTimeMillis()
        System.err.println("[VOD-Resolver] resolveEpisode start: '$showTitle' S${season}E${episode} tmdb=$tmdbId imdb=$imdbId")
        val normalizedShow = normalizeLookupText(showTitle)
        val normalizedTmdb = normalizeTmdbId(tmdbId)
        val normalizedImdb = normalizeImdbId(imdbId)
        if (normalizedShow.isBlank() && normalizedTmdb.isNullOrBlank() && normalizedImdb.isNullOrBlank()) {
            System.err.println("[VOD-Resolver] No identifiers, returning null")
            return emptyList()
        }

        val cacheKey = buildResolvedCacheKey(providerKey, normalizedTmdb, normalizedImdb, normalizedShow, season, episode)
        val cachedResolved = readResolved(cacheKey)?.takeIf { cached ->
            System.currentTimeMillis() - cached.savedAtMs < resolvedTtlMs
        }
        if (!allowNetwork && cachedResolved != null) {
            System.err.println("[VOD-Resolver] Hit resolved cache candidate (method=${cachedResolved.method}, streamId=${cachedResolved.streamId}) in ${System.currentTimeMillis() - resolveStart}ms")
        }
        var bindingResolved = emptyList<ResolverCachedResolvedEpisode>()

        val bindingKeys = buildSeriesBindingKeys(
            providerKey = providerKey,
            normalizedTmdb = normalizedTmdb,
            normalizedImdb = normalizedImdb,
            normalizedShow = normalizedShow
        )
        val boundSeriesIds = readSeriesBinding(bindingKeys)
        if (boundSeriesIds.isNotEmpty()) {
            System.err.println("[VOD-Resolver] Found series bindings: ${boundSeriesIds.size} seriesIds=$boundSeriesIds, loading info in parallel...")
            val bindStart = System.currentTimeMillis()
            val perSeriesEpisodes = coroutineScope {
                boundSeriesIds.map { seriesId ->
                    async {
                        seriesId to loadSeriesInfo(
                            providerKey = providerKey,
                            creds = creds,
                            seriesId = seriesId,
                            allowNetwork = allowNetwork
                        )
                    }
                }.awaitAll()
            }
            System.err.println("[VOD-Resolver] loadSeriesInfo for ${boundSeriesIds.size} bindings took ${System.currentTimeMillis() - bindStart}ms")
            val boundHits = perSeriesEpisodes.flatMap { (seriesId, episodes) ->
                matchEpisodes(episodes, season, episode).map { hit -> seriesId to hit }
            }
            if (boundHits.isNotEmpty()) {
                val resolved = boundHits
                    .sortedWith(
                        compareByDescending<Pair<Int, ResolverEpisodeHit>> {
                            it.second.score + vodQualityRank(it.second.episode.title)
                        }.thenBy { it.second.episode.id }
                    )
                    .map { (seriesId, hit) ->
                        ResolverCachedResolvedEpisode(
                            streamId = hit.episode.id,
                            containerExtension = hit.episode.containerExtension,
                            seriesId = seriesId,
                            confidence = 0.995f,
                            method = "series_binding",
                            title = hit.episode.title,
                            seriesName = cachedSeriesName(providerKey, seriesId),
                            savedAtMs = System.currentTimeMillis()
                        )
                    }
                    .distinctBy { it.streamId }
                val best = resolved.first()
                writeResolved(cacheKey, best)
                // Intentionally do NOT shrink bindings to only the IDs
                // that matched this S/E. A series that lacks S01E01 may
                // still be the right match for S04E01 — keep all known
                // bindings around so future episode lookups can find
                // them. Cache already holds the full set from the
                // initial resolve.
                val matchedSeriesIds = boundHits.map { it.first }.distinct()
                System.err.println("[VOD-Resolver] Resolved ${resolved.size} variants from ${matchedSeriesIds.size}/${boundSeriesIds.size} bound series via binding in ${System.currentTimeMillis() - resolveStart}ms")
                if (!allowNetwork) {
                    return resolved
                }
                bindingResolved = resolved
            } else {
                System.err.println("[VOD-Resolver] Bindings didn't match S${season}E${episode}")
            }
        }

        if (!allowNetwork && cachedResolved != null) {
            return listOf(cachedResolved)
        }

        System.err.println("[VOD-Resolver] Loading catalog...")
        val catalogStart = System.currentTimeMillis()
        val catalog = loadCatalog(providerKey, creds, allowNetwork = allowNetwork, forceRefresh = false)
        System.err.println("[VOD-Resolver] loadCatalog took ${System.currentTimeMillis() - catalogStart}ms, entries=${catalog.entries.size}")
        if (catalog.entries.isEmpty()) {
            System.err.println("[VOD-Resolver] Empty catalog, returning null")
            return bindingResolved.ifEmpty { cachedResolved?.let { listOf(it) } ?: emptyList() }
        }

        val candidateStart = System.currentTimeMillis()
        val candidates = buildCandidates(catalog, normalizedShow, normalizedTmdb, normalizedImdb, year)
        System.err.println("[VOD-Resolver] buildCandidates took ${System.currentTimeMillis() - candidateStart}ms, found ${candidates.size} candidates")
        if (candidates.isEmpty()) {
            System.err.println("[VOD-Resolver] No candidates, returning null after ${System.currentTimeMillis() - resolveStart}ms")
            return bindingResolved.ifEmpty { cachedResolved?.let { listOf(it) } ?: emptyList() }
        }
        fun ResolverCandidate.isStrongIdentityMatch(): Boolean {
            return method == "tmdb_id" || method == "imdb_id" || method == "title_canonical"
        }
        val probeList = if (candidates.first().isStrongIdentityMatch()) {
            candidates
                .filter { it.isStrongIdentityMatch() && it.confidence >= 0.90f }
                .take(8)
                .ifEmpty { candidates.take(1) }
        } else {
            candidates.take(4)
        }
        System.err.println("[VOD-Resolver] Probing ${probeList.size} candidates: ${probeList.map { "${it.entry.name}(${it.method},${it.confidence})" }}")

        val probeStart = System.currentTimeMillis()
        val hits = coroutineScope {
            probeList.map { candidate ->
                async {
                    val infoStart = System.currentTimeMillis()
                    val episodes = loadSeriesInfo(providerKey, creds, candidate.entry.seriesId, allowNetwork)
                    System.err.println("[VOD-Resolver] loadSeriesInfo(${candidate.entry.seriesId}) took ${System.currentTimeMillis() - infoStart}ms, got ${episodes.size} episodes")
                    matchEpisodes(episodes, season, episode).map { hit ->
                        Triple(candidate, hit.episode, hit.score)
                    }
                }
            }.awaitAll().flatten()
        }
        System.err.println("[VOD-Resolver] Probing took ${System.currentTimeMillis() - probeStart}ms, hits=${hits.size}")
        if (hits.isEmpty()) {
            System.err.println("[VOD-Resolver] No hits, returning null after ${System.currentTimeMillis() - resolveStart}ms")
            return bindingResolved.ifEmpty { cachedResolved?.let { listOf(it) } ?: emptyList() }
        }

        val probedResolved = hits
            .sortedWith(
                compareByDescending<Triple<ResolverCandidate, XtreamSeriesEpisode, Int>> {
                    it.first.confidence * 1000f + it.third + vodQualityRank(it.second.title)
                }.thenBy { it.second.id }
            )
            .distinctBy { it.second.id }
            .map { hit ->
                ResolverCachedResolvedEpisode(
                    streamId = hit.second.id,
                    containerExtension = hit.second.containerExtension,
                    seriesId = hit.first.entry.seriesId,
                    confidence = hit.first.confidence,
                    method = hit.first.method,
                    title = hit.second.title,
                    seriesName = hit.first.entry.name.takeIf { it.isNotBlank() },
                    savedAtMs = System.currentTimeMillis()
                )
            }
        val resolved = (probedResolved + bindingResolved)
            .distinctBy { it.streamId }
            .sortedWith(
                compareByDescending<ResolverCachedResolvedEpisode> {
                    it.confidence * 1000f + vodQualityRank(it.title.orEmpty())
                }.thenBy { it.streamId }
            )
        val best = resolved.firstOrNull() ?: return cachedResolved?.let { listOf(it) } ?: emptyList()
        writeResolved(cacheKey, best)
        // Persist EVERY probed candidate as a binding, regardless of
        // whether it had this episode. A provider may split a show into
        // multiple catalog entries (e.g. one with only S04, another with
        // S01-S03) — caching every name-matched entry means future
        // episode lookups can still find the right series. Merge with
        // existing bindings so we never lose ones discovered earlier.
        val probedSeriesIds = probeList.map { it.entry.seriesId }
        val mergedBindings = (boundSeriesIds + probedSeriesIds).distinct()
        writeSeriesBinding(bindingKeys, mergedBindings)
        val winnerCount = resolved.map { it.seriesId }.distinct().size
        System.err.println("[VOD-Resolver] Resolved ${resolved.size} variants ($winnerCount/${mergedBindings.size} bound series had this episode) via ${best.method} (conf=${best.confidence}) in ${System.currentTimeMillis() - resolveStart}ms")
        return resolved
    }

    private suspend fun loadCatalog(
        providerKey: String,
        creds: XtreamCredentials,
        allowNetwork: Boolean,
        forceRefresh: Boolean,
        /** A cached index built before this time (the series list it reflects) is rebuilt. */
        minCreatedAtMs: Long = 0L,
    ): ResolverCatalogIndex {
        // Fast path: check in-memory cache (no lock needed)
        val now = System.currentTimeMillis()
        val inMem = catalogMemory[providerKey]
        if (!forceRefresh && inMem != null && inMem.createdAtMs >= minCreatedAtMs && now - inMem.createdAtMs < catalogTtlMs) return inMem

        if (!allowNetwork) {
            if (inMem != null) return inMem
            // Try SharedPreferences for stale data
            val persisted = readPersistedCatalog(providerKey)
            if (persisted != null) {
                val built = buildCatalogIndex(persisted.createdAtMs, persisted.entries)
                catalogMemory[providerKey] = built
                return built
            }
            return ResolverCatalogIndex(now, emptyList(), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        }

        // Serialize catalog builds — only one thread does the expensive work,
        // others wait and get the result from memory.
        // Use NonCancellable so a cancelled coroutine doesn't abandon the build
        // while holding the mutex, leaving catalogMemory empty for everyone.
        return withContext(kotlinx.coroutines.NonCancellable) { catalogLoadMutex.withLock {
            // Re-check memory inside lock — another thread may have built it while we waited
            val afterLockMem = catalogMemory[providerKey]
            val lockNow = System.currentTimeMillis()
            if (!forceRefresh && afterLockMem != null && afterLockMem.createdAtMs >= minCreatedAtMs && lockNow - afterLockMem.createdAtMs < catalogTtlMs) {
                System.err.println("[VOD-Resolver] loadCatalog: found in memory after lock wait (${afterLockMem.entries.size} entries)")
                return@withLock afterLockMem
            }

            // Try SharedPreferences persisted catalog
            var stalePersisted: ResolverPersistedCatalog? = null
            if (!forceRefresh) {
                val persisted = readPersistedCatalog(providerKey)
                if (persisted != null) {
                    stalePersisted = persisted
                    if (persisted.createdAtMs >= minCreatedAtMs && lockNow - persisted.createdAtMs < catalogTtlMs) {
                        System.err.println("[VOD-Resolver] loadCatalog: building from persisted prefs (${persisted.entries.size} entries)")
                        val built = buildCatalogIndex(persisted.createdAtMs, persisted.entries)
                        catalogMemory[providerKey] = built
                        return@withLock built
                    }
                }
            }

            System.err.println("[VOD-Resolver] loadCatalog: fetching series list from network...")
            val fetchStart = System.currentTimeMillis()
            val entries = withTimeoutOrNull(45_000L) {
                val rawList = repository.getXtreamSeriesList(creds, allowNetwork = true, fast = false)
                System.err.println("[VOD-Resolver] loadCatalog: got ${rawList.size} raw series in ${System.currentTimeMillis() - fetchStart}ms, building entries...")
                rawList.mapNotNull { item ->
                    val seriesId = item.seriesId ?: return@mapNotNull null
                    val name = item.name?.trim().orEmpty()
                    if (name.isBlank()) return@mapNotNull null
                    val normalizedName = normalizeLookupText(name)
                    val tokens = extractTitleTokensFromNormalized(normalizedName)
                    ResolverSeriesEntry(
                        seriesId = seriesId,
                        name = name,
                        normalizedName = normalizedName,
                        canonicalTitleKey = toCanonicalTitleKeyFromTokens(tokens),
                        titleTokens = tokens,
                        tmdb = normalizeTmdbId(item.tmdb),
                        imdb = normalizeImdbId(item.imdb),
                        year = parseYear(item.name ?: "")
                    )
                }
            }.orEmpty()
            System.err.println("[VOD-Resolver] loadCatalog: entries=${entries.size} in ${System.currentTimeMillis() - fetchStart}ms")

            if (entries.isEmpty()) {
                val stale = stalePersisted
                if (stale != null && stale.entries.isNotEmpty()) {
                    System.err.println("[VOD-Resolver] loadCatalog: network empty, using stale persisted (${stale.entries.size})")
                    val built = buildCatalogIndex(stale.createdAtMs, stale.entries)
                    catalogMemory[providerKey] = built
                    return@withLock built
                }
            }

            val buildStart = System.currentTimeMillis()
            val built = buildCatalogIndex(lockNow, entries)
            System.err.println("[VOD-Resolver] loadCatalog: buildCatalogIndex took ${System.currentTimeMillis() - buildStart}ms")
            catalogMemory[providerKey] = built
            // Persist so the next process start loads the index instead of rebuilding it.
            if (entries.isNotEmpty()) {
                writeCatalogFile(
                    providerKey,
                    ResolverPersistedCatalog(
                        formatVersion = catalogFormatVersion,
                        createdAtMs = lockNow,
                        entries = entries
                    )
                )
            }
            built
        } }
    }

    /**
     * The canonical key plus — when the entry carries a transcribed umlaut —
     * the transliterated alias, so "Fuer alle Faelle" is also reachable under
     * the key a query for "Für alle Fälle" produces.
     */
    private fun canonicalTitleKeysFor(entry: ResolverSeriesEntry): List<String> {
        val primary = entry.canonicalTitleKey
        if (primary.isBlank()) return emptyList()
        val alias = toCanonicalTitleKeyFromTokens(umlautAliasTokens(entry.titleTokens))
        return if (alias.isBlank() || alias == primary) listOf(primary) else listOf(primary, alias)
    }

    private fun buildCatalogIndex(createdAtMs: Long, entries: List<ResolverSeriesEntry>): ResolverCatalogIndex {
        val normalizedEntries = entries.map { entry ->
            val normalizedName = entry.normalizedName.ifBlank { normalizeLookupText(entry.name) }
            val titleTokens = if (entry.titleTokens.isEmpty()) extractTitleTokensFromNormalized(normalizedName) else entry.titleTokens
            val canonicalTitleKey = entry.canonicalTitleKey.ifBlank { toCanonicalTitleKeyFromTokens(titleTokens) }
            entry.copy(
                normalizedName = normalizedName,
                canonicalTitleKey = canonicalTitleKey,
                // Alias tokens are index-only: they widen what a query can find
                // without changing the persisted entry or any query key.
                titleTokens = withUmlautAliasTokens(titleTokens)
            )
        }
        // IMPORTANT: Normalize keys so lookup matches correctly
        val tmdbMap = normalizedEntries
            .filter { !it.tmdb.isNullOrBlank() }
            .groupBy { normalizeTmdbId(it.tmdb)!! }
        val imdbMap = normalizedEntries
            .filter { !it.imdb.isNullOrBlank() }
            .groupBy { normalizeImdbId(it.imdb)!! }
        val canonicalTitleMap = normalizedEntries
            .filter { it.canonicalTitleKey.isNotBlank() }
            .flatMap { entry -> canonicalTitleKeysFor(entry).map { key -> key to entry } }
            .groupBy({ it.first }, { it.second })
        val tokenMap = buildMap<String, List<ResolverSeriesEntry>> {
            val temp = LinkedHashMap<String, MutableList<ResolverSeriesEntry>>()
            normalizedEntries.forEach { entry ->
                entry.titleTokens.forEach { token ->
                    temp.getOrPut(token) { mutableListOf() }.add(entry)
                }
            }
            temp.forEach { (token, tokenEntries) ->
                put(token, tokenEntries.distinctBy { it.seriesId })
            }
        }
        return ResolverCatalogIndex(
            createdAtMs = createdAtMs,
            entries = normalizedEntries,
            tmdbMap = tmdbMap,
            imdbMap = imdbMap,
            canonicalTitleMap = canonicalTitleMap,
            tokenMap = tokenMap,
            idNameMap = normalizedEntries
                .filter { it.name.isNotBlank() }
                .associate { it.seriesId to it.name }
        )
    }

    /**
     * Catalog name of a series, from memory or the saved catalog. Used by
     * the episode paths that resolve from a stored binding and therefore
     * never hold the catalog entry itself.
     *
     * These resolver paths run on IO. Read the saved names at most once per
     * provider after a restart, without fetching or rebuilding the search index.
     */
    fun cachedSeriesName(providerKey: String, seriesId: Int): String? {
        catalogMemory[providerKey]?.let { return it.idNameMap[seriesId] }
        return synchronized(seriesNamesLock) {
            val names = persistedSeriesNames.getOrPut(providerKey) {
                readPersistedCatalog(providerKey)?.entries.orEmpty()
                    .filter { it.name.isNotBlank() }
                    .associate { it.seriesId to it.name }
            }
            names[seriesId]
        }
    }

    private fun buildCandidates(
        catalog: ResolverCatalogIndex,
        normalizedShow: String,
        normalizedTmdb: String?,
        normalizedImdb: String?,
        inputYear: Int?
    ): List<ResolverCandidate> {
        val out = LinkedHashMap<Int, ResolverCandidate>()

        if (!normalizedTmdb.isNullOrBlank()) {
            catalog.tmdbMap[normalizedTmdb].orEmpty().forEach { entry ->
                out[entry.seriesId] = ResolverCandidate(entry, confidence = 0.98f, method = "tmdb_id", baseScore = 20_000)
            }
        }
        if (!normalizedImdb.isNullOrBlank()) {
            catalog.imdbMap[normalizedImdb].orEmpty().forEach { entry ->
                val prev = out[entry.seriesId]
                if (prev == null || prev.confidence < 0.99f) {
                    out[entry.seriesId] = ResolverCandidate(entry, confidence = 0.99f, method = "imdb_id", baseScore = 21_000)
                }
            }
        }

        if (normalizedShow.isNotBlank()) {
            val canonicalShow = toCanonicalTitleKey(normalizedShow)
            if (canonicalShow.isNotBlank()) {
                catalog.canonicalTitleMap[canonicalShow].orEmpty().forEach { entry ->
                    val yearDelta = when {
                        inputYear == null || entry.year == null -> 0
                        else -> kotlin.math.abs(inputYear - entry.year)
                    }
                    if (yearDelta > 1) return@forEach
                    val total = when (yearDelta) {
                        0 -> 18_000
                        1 -> 17_500
                        else -> 17_200
                    }
                    val confidence = when (yearDelta) {
                        0 -> 0.93f
                        1 -> 0.90f
                        else -> 0.88f
                    }
                    val existing = out[entry.seriesId]
                    if (existing == null || total > existing.baseScore) {
                        out[entry.seriesId] = ResolverCandidate(entry, confidence = confidence, method = "title_canonical", baseScore = total)
                    }
                }
            }

            val queryTokens = extractTitleTokens(normalizedShow)
            if (queryTokens.isNotEmpty()) {
                val candidatePool = LinkedHashMap<Int, ResolverSeriesEntry>()
                queryTokens.forEach { token ->
                    catalog.tokenMap[token].orEmpty().forEach { entry ->
                        candidatePool[entry.seriesId] = entry
                    }
                }
                candidatePool.values.forEach { entry ->
                    val overlap = entry.titleTokens.intersect(queryTokens).size
                    if (overlap <= 0) return@forEach
                    val coverage = overlap.toFloat() / queryTokens.size.toFloat()
                    val accepted = if (queryTokens.size == 1) {
                        coverage >= 1f
                    } else {
                        overlap >= 2 || coverage >= 0.6f
                    }
                    if (!accepted) return@forEach
                    val yearDelta = when {
                        inputYear == null || entry.year == null -> 0
                        else -> kotlin.math.abs(inputYear - entry.year)
                    }
                    if (yearDelta > 1) return@forEach
                    val yearScore = when (yearDelta) {
                        0 -> 120
                        1 -> 70
                        else -> 35
                    }
                    val total = (coverage * 1_000f).toInt() + (overlap * 180) + yearScore
                    val confidence = when {
                        coverage >= 1f && overlap >= 2 -> 0.86f
                        coverage >= 0.8f -> 0.82f
                        else -> 0.76f
                    }
                    val existing = out[entry.seriesId]
                    if (existing == null || total > existing.baseScore) {
                        out[entry.seriesId] = ResolverCandidate(entry, confidence = confidence, method = "title_tokens", baseScore = total)
                    }
                }
            }
        }

        return out.values
            .sortedWith(compareByDescending<ResolverCandidate> { it.confidence }.thenByDescending { it.baseScore })
    }

    private suspend fun loadSeriesInfo(
        providerKey: String,
        creds: XtreamCredentials,
        seriesId: Int,
        allowNetwork: Boolean
    ): List<XtreamSeriesEpisode> {
        val key = "$providerKey|$seriesId"
        synchronized(seriesInfoLock) {
            val cached = seriesInfoMemory[key]
            if (!cached.isNullOrEmpty()) return cached
        }
        val persisted = runCatching {
            repository.gson.fromJson(
                prefs.getString(seriesInfoPrefKey(providerKey, seriesId), null),
                ResolverPersistedSeriesInfo::class.java
            )
        }.getOrNull()
        if (persisted != null &&
            persisted.episodes.isNotEmpty() &&
            System.currentTimeMillis() - persisted.savedAtMs < seriesInfoTtlMs
        ) {
            synchronized(seriesInfoLock) {
                seriesInfoMemory[key] = persisted.episodes
            }
            return persisted.episodes
        }
        val episodes = withTimeoutOrNull(10_000L) {
            repository.getXtreamSeriesEpisodes(creds, seriesId, allowNetwork = allowNetwork, fast = false)
        }.orEmpty()
        if (episodes.isNotEmpty()) {
            synchronized(seriesInfoLock) {
                seriesInfoMemory[key] = episodes
            }
            runCatching {
                prefs.edit().putString(
                    seriesInfoPrefKey(providerKey, seriesId),
                    repository.gson.toJson(
                        ResolverPersistedSeriesInfo(
                            savedAtMs = System.currentTimeMillis(),
                            episodes = episodes
                        )
                    )
                ).apply()
            }
        }
        return episodes
    }

    private fun matchEpisode(
        episodes: List<XtreamSeriesEpisode>,
        requestedSeason: Int,
        requestedEpisode: Int
    ): ResolverEpisodeHit? = matchEpisodes(episodes, requestedSeason, requestedEpisode).firstOrNull()

    private fun matchEpisodes(
        episodes: List<XtreamSeriesEpisode>,
        requestedSeason: Int,
        requestedEpisode: Int
    ): List<ResolverEpisodeHit> {
        if (episodes.isEmpty()) return emptyList()

        // Exact season/episode is the only high-confidence match.
        val exact = episodes.filter { it.season == requestedSeason && it.episode == requestedEpisode }
        if (exact.isNotEmpty()) {
            return exact.map { ResolverEpisodeHit(it, score = 1000) }
        }

        // If provider clearly has the requested season, do not cross-match to another season.
        if (episodes.any { it.season == requestedSeason }) {
            return emptyList()
        }

        // Flattened providers sometimes expose all episodes as season 1 (or 0).
        // Allow this only when there is a single unambiguous episode-number match.
        val sameEpisode = episodes.filter { it.episode == requestedEpisode }
        val flattened = episodes.all { it.season <= 1 }
        if (flattened && sameEpisode.size == 1) {
            return listOf(ResolverEpisodeHit(sameEpisode.first(), score = 640))
        }
        return emptyList()
    }

    private fun buildResolvedCacheKey(
        providerKey: String,
        tmdb: String?,
        imdb: String?,
        normalizedTitle: String,
        season: Int,
        episode: Int
    ): String {
        return listOf(
            providerKey,
            tmdb.orEmpty(),
            imdb.orEmpty(),
            normalizedTitle,
            season.toString(),
            episode.toString()
        ).joinToString("|")
    }

    private fun readResolved(key: String): ResolverCachedResolvedEpisode? {
        synchronized(resolvedLock) {
            resolvedMemory[key]?.let { return it }
        }
        val raw = prefs.getString(resolvedPrefKey, null) ?: return null
        val persisted = try { repository.gson.fromJson(raw, ResolverPersistedResolved::class.java) } catch (_: Exception) { null } ?: return null
        val hit = persisted.items[key] ?: return null
        if (System.currentTimeMillis() - hit.savedAtMs > resolvedTtlMs) return null
        synchronized(resolvedLock) { resolvedMemory[key] = hit }
        return hit
    }

    private fun writeResolved(key: String, value: ResolverCachedResolvedEpisode) {
        synchronized(resolvedLock) {
            resolvedMemory[key] = value
        }
        val existingRaw = prefs.getString(resolvedPrefKey, null)
        val existing = try { repository.gson.fromJson(existingRaw, ResolverPersistedResolved::class.java) } catch (_: Exception) { null }
            ?: ResolverPersistedResolved()
        val merged = LinkedHashMap(existing.items)
        merged[key] = value
        while (merged.size > 512) {
            val oldest = merged.entries.minByOrNull { it.value.savedAtMs }?.key ?: break
            merged.remove(oldest)
        }
        runCatching {
            prefs.edit().putString(resolvedPrefKey, repository.gson.toJson(ResolverPersistedResolved(merged))).apply()
        }
    }

    private fun buildSeriesBindingKeys(
        providerKey: String,
        normalizedTmdb: String?,
        normalizedImdb: String?,
        normalizedShow: String
    ): List<String> {
        val keys = mutableListOf<String>()
        if (!normalizedTmdb.isNullOrBlank()) keys += "$providerKey|tmdb:$normalizedTmdb"
        if (!normalizedImdb.isNullOrBlank()) keys += "$providerKey|imdb:$normalizedImdb"
        val canonicalShow = toCanonicalTitleKey(normalizedShow)
        if (canonicalShow.isNotBlank()) keys += "$providerKey|title:$canonicalShow"
        return keys.distinct()
    }

    /**
     * Returns the union of bound series IDs across all binding keys. The
     * order preserves match-confidence priority (TMDB-id keys come before
     * IMDb keys, then title keys — see [buildSeriesBindingKeys]).
     */
    private fun readSeriesBinding(keys: List<String>): List<Int> {
        if (keys.isEmpty()) return emptyList()
        val combined = LinkedHashSet<Int>()
        synchronized(seriesBindingLock) {
            keys.forEach { key ->
                seriesBindingMemory[key]?.forEach { combined.add(it) }
            }
            if (combined.isNotEmpty()) return combined.toList()
            // Read prefs inside the lock: prevents two concurrent IO threads from
            // racing to populate seriesBindingMemory from the same prefs blob.
            val raw = prefs.getString(seriesBindingPrefKey, null) ?: return emptyList()
            val persisted = try {
                repository.gson.fromJson(raw, ResolverPersistedSeriesBindings::class.java)
            } catch (_: Exception) { null } ?: return emptyList()
            keys.forEach { key ->
                val ids = persisted.items[key].orEmpty()
                if (ids.isNotEmpty()) {
                    seriesBindingMemory[key] = ids
                    ids.forEach { combined.add(it) }
                }
            }
            return combined.toList()
        }
    }

    private fun writeSeriesBinding(keys: List<String>, seriesIds: List<Int>) {
        if (keys.isEmpty() || seriesIds.isEmpty()) return
        // Merge new IDs with whatever is already stored per key before capping,
        // so a subsequent call never loses bindings discovered in a prior resolve.
        synchronized(seriesBindingLock) {
            keys.forEach { key ->
                val existing = seriesBindingMemory[key].orEmpty()
                seriesBindingMemory[key] = (existing + seriesIds).distinct().take(maxSeriesBindingsPerKey)
            }
        }
        val existingRaw = prefs.getString(seriesBindingPrefKey, null)
        val existing = try {
            repository.gson.fromJson(existingRaw, ResolverPersistedSeriesBindings::class.java)
        } catch (_: Exception) { null } ?: ResolverPersistedSeriesBindings()
        val persisted = LinkedHashMap(existing.items)
        keys.forEach { key ->
            val existingIds = persisted[key].orEmpty()
            persisted[key] = (existingIds + seriesIds).distinct().take(maxSeriesBindingsPerKey)
        }
        while (persisted.size > 2048) {
            val oldestKey = persisted.keys.firstOrNull() ?: break
            persisted.remove(oldestKey)
        }
        runCatching {
            prefs.edit().putString(seriesBindingPrefKey, repository.gson.toJson(ResolverPersistedSeriesBindings(persisted))).apply()
        }
    }

    /**
     * Wipe every resolver-owned cache: in-memory catalogs / resolved
     * episodes / series bindings / per-series episode lists, plus the
     * backing SharedPreferences file. Used when the user explicitly
     * refreshes IPTV from Settings — everything is rebuilt on the next
     * resolve.
     */
    /**
     * Episodes of series the user linked by hand (#1218). No title or id
     * scoring here: the user already said which series it is, so only the
     * season/episode has to match.
     */
    suspend fun resolveLinkedSeriesEpisodes(
        providerKey: String,
        creds: XtreamCredentials,
        links: List<IptvManualVodLink>,
        season: Int,
        episode: Int,
        allowNetwork: Boolean
    ): List<ResolverCachedResolvedEpisode> {
        val now = System.currentTimeMillis()
        return links.flatMap { link ->
            val episodes = loadSeriesInfo(providerKey, creds, link.itemId, allowNetwork)
            matchEpisodes(episodes, season, episode).map { hit ->
                ResolverCachedResolvedEpisode(
                    streamId = hit.episode.id,
                    containerExtension = hit.episode.containerExtension,
                    seriesId = link.itemId,
                    confidence = 1f,
                    method = "manual_link",
                    title = hit.episode.title,
                    seriesName = link.name.takeIf { it.isNotBlank() }
                        ?: cachedSeriesName(providerKey, link.itemId),
                    savedAtMs = now
                )
            }
        }.distinctBy { it.streamId }
    }

    fun clearAll() {
        catalogMemory.clear()
        runCatching { catalogDir?.deleteRecursively() }
        synchronized(seriesNamesLock) { persistedSeriesNames.clear() }
        synchronized(resolvedLock) { resolvedMemory.clear() }
        synchronized(seriesBindingLock) { seriesBindingMemory.clear() }
        synchronized(seriesInfoLock) { seriesInfoMemory.clear() }
        runCatching {
            val editor = prefs.edit()
                .remove(resolvedPrefKey)
                .remove(seriesBindingPrefKey)
            prefs.all.keys
                .filter { it.startsWith("catalog_") || it.startsWith("series_info_") }
                .forEach { editor.remove(it) }
            editor.apply()
        }
    }
}
