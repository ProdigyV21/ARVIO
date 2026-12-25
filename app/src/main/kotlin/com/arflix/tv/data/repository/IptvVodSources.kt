package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal fun IptvRepository.streamProviderConfig(config: IptvConfig, allowedProviderIds: Set<String>?): IptvConfig {
    if (allowedProviderIds == null) return config
    // Clear the legacy URL too, otherwise an empty filtered list resurrects it.
    return config.copy(
        m3uUrl = "",
        playlists = activePlaylists(config).filter { "iptv_playlist:${it.id}" in allowedProviderIds },
        stalkerPortals = config.stalkerPortals.filter { "iptv_stalker:${it.id}" in allowedProviderIds }
    )
}

internal fun IptvRepository.activeVodPlaylists(config: IptvConfig): List<IptvPlaylistEntry> =
    activePlaylists(config).filter { it.importVod ?: true }

internal fun IptvRepository.activeSeriesPlaylists(config: IptvConfig): List<IptvPlaylistEntry> =
    activePlaylists(config).filter { it.importSeries ?: true }

/**
 * The Stalker counterparts of [activeVodPlaylists] / [activeSeriesPlaylists]:
 * portals the user left switched on for movies resp. series. Missing flags
 * mean "on" - see [StalkerPortalEntry] for why they are nullable.
 */
internal fun IptvRepository.activeStalkerVodPortals(config: IptvConfig): List<StalkerPortalEntry> =
    activeStalkerPortals(config).filter { it.importVod ?: true }

internal fun IptvRepository.activeStalkerSeriesPortals(config: IptvConfig): List<StalkerPortalEntry> =
    activeStalkerPortals(config).filter { it.importSeries ?: true }

internal fun IptvRepository.xtreamProvidersForVodImport(config: IptvConfig): List<XtreamVodProvider> =
    activeVodPlaylists(config)
        .mapNotNull { playlist ->
            resolveXtreamCredentials(playlist)?.let { XtreamVodProvider(it, playlist.name.trim(), playlist.id) }
        }
        // Dedupe on the credentials alone, exactly as before: two playlist
        // entries pointing at the same account are one provider, and the
        // first one's name is the one that shows.
        .distinctBy { it.creds }

internal fun IptvRepository.xtreamProvidersForSeriesImport(config: IptvConfig): List<XtreamVodProvider> =
    activeSeriesPlaylists(config)
        .mapNotNull { playlist ->
            resolveXtreamCredentials(playlist)?.let { XtreamVodProvider(it, playlist.name.trim(), playlist.id) }
        }
        .distinctBy { it.creds }

internal fun IptvRepository.xtreamCredentialsForVodImport(config: IptvConfig): List<XtreamCredentials> =
    xtreamProvidersForVodImport(config).map { it.creds }

internal fun IptvRepository.xtreamCredentialsForSeriesImport(config: IptvConfig): List<XtreamCredentials> =
    xtreamProvidersForSeriesImport(config).map { it.creds }

/**
 * Stamps the provider a source came from onto it.
 *
 * The source menu already renders `behaviorHints.provider` as a second line
 * next to the add-on name (`sourceAttributionLabels` -> `rowSubtitle`), which
 * is how Stremio add-ons name their indexer. IPTV never filled it, so a user
 * with several providers saw several identical rows reading "IPTV Series VOD"
 * and no way to tell whose stream was whose. Nothing in the UI changes - the
 * slot was simply empty.
 */
internal fun StreamSource.withIptvProvider(providerName: String): StreamSource {
    val name = providerName.trim()
    if (name.isBlank()) return this
    return copy(
        behaviorHints = (behaviorHints ?: StreamBehaviorHints()).copy(provider = name)
    )
}

internal suspend fun IptvRepository.findMovieVodSourcesImpl(
    title: String,
    year: Int?,
    imdbId: String?,
    tmdbId: Int?,
    allowNetwork: Boolean,
    originalTitle: String?,
    allowedProviderIds: Set<String>?,
): List<StreamSource> {
    return withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext emptyList()
        val config = streamProviderConfig(observeConfig().first(), allowedProviderIds)
        val hiddenMovieKeys = observeHiddenStalkerCategories(StalkerCatalogKind.MOVIES).first()
        val xtreamProviders = xtreamProvidersForVodImport(config)
        // Entries the user picked by hand (#1218) come first and never
        // depend on the automatic match succeeding.
        val manualSources = manualMovieLinkSources(
            manualVodLinks(isSeries = false, tmdbId = tmdbId, imdbId = imdbId),
            xtreamProviders
        )
        val xtreamSources = xtreamProviders
            .flatMap { provider ->
                runCatching {
                    findMovieVodSourcesForCredentials(
                        creds = provider.creds,
                        title = title,
                        year = year,
                        imdbId = imdbId,
                        tmdbId = tmdbId,
                        allowNetwork = allowNetwork,
                        sourceId = provider.sourceId,
                        hiddenCategoryKeys = hiddenMovieKeys
                    )
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    System.err.println("[VOD] Xtream movie lookup failed for ${provider.name}: $error")
                }.getOrDefault(emptyList())
                    // Stamped here rather than deeper down on purpose: every
                    // source in this batch came from this one provider, and
                    // the disk cache below never has to know about names.
                    .map { it.withIptvProvider(provider.name).copy(iptvSourceId = provider.sourceId) }
            }
        // Additive second provider: each Stalker portal is searched on its
        // own, and a failing portal never removes Xtream results.
        val stalkerSources = activeStalkerVodPortals(config)
            .flatMap { portal ->
                runCatching {
                    findStalkerMovieVodSources(
                        portal = portal,
                        title = title,
                        year = year,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        allowNetwork = allowNetwork,
                        originalTitle = originalTitle
                    )
                }.getOrDefault(emptyList())
                    .map { it.withIptvProvider(portal.name).copy(iptvSourceId = portal.id) }
            }
        withManualSourcesFirst(manualSources, sortVodSources(xtreamSources + stalkerSources))
    }
}

private suspend fun IptvRepository.findMovieVodSourcesForCredentials(
    creds: XtreamCredentials,
    title: String,
    year: Int?,
    imdbId: String?,
    tmdbId: Int?,
    allowNetwork: Boolean,
    sourceId: String = "",
    hiddenCategoryKeys: Collection<String> = emptyList()
): List<StreamSource> {
    val credsFingerprint = xtreamDiskCacheHash(creds)
    // The playlist's movie category selection (#1202), the Xtream twin of
    // the Stalker one: same keys, same "empty means everything" rule, and
    // the selection joins the cache key so a change shows at once.
    val hiddenCategoryIds = hiddenCategoryIdsFor(sourceId, hiddenCategoryKeys)
    val selectionTag = stalkerCategorySelectionTag(sourceId, hiddenCategoryKeys)
    val cacheKey = iptvMovieSourceCacheKey(
        profileIdHash = profileIdHash(),
        imdbId = imdbId,
        tmdbId = tmdbId,
        title = title,
        year = year
    )?.let { base -> if (selectionTag.isEmpty()) base else "xc$selectionTag|$base" }
    fun List<XtreamVodStream>.visible(): List<XtreamVodStream> =
        if (hiddenCategoryIds.isEmpty()) this
        else filter { isXtreamCategoryVisible(it.categoryId, hiddenCategoryIds) }
    if (cacheKey != null) {
        lookupCachedMovieSources(cacheKey, credsFingerprint)?.let { cached ->
            return cached
        }
    }

    val vod = getXtreamVodStreams(creds, allowNetwork, fast = true)
    if (vod.isEmpty()) return emptyList()

    val normalizedTmdb = normalizeTmdbId(tmdbId)
    val normalizedImdb = normalizeImdbId(imdbId)
        ?.takeIf { it != IptvIdSentinels.IMDB_NONE }

    // Keep the existing matching algorithm isolated per provider so each
    // provider's credentials and catalog cache remain paired correctly.
    fun finalizeIdMatches(
        matches: List<XtreamVodStream>,
        fallbackTitle: String
    ): List<StreamSource> {
        val sources = sortVodSources(
            matches.mapNotNull { it.toMovieVodSource(creds, title.ifBlank { fallbackTitle }) }
        )
        if (cacheKey != null && sources.isNotEmpty()) {
            storeCachedMovieSources(cacheKey, sources, credsFingerprint)
        }
        return sources
    }

    // ID-only index built at catalog-load gives O(1) ID lookup.
    val idIndex = cachedVodIdIndex?.takeIf { it.items === vod }
        ?: buildVodIdIndex(vod).also { cachedVodIdIndex = it }
    if (!normalizedTmdb.isNullOrBlank()) {
        val hits = idIndex.tmdbMap[normalizedTmdb].orEmpty().map { idIndex.items[it] }.visible()
        if (hits.isNotEmpty()) {
            return finalizeIdMatches(hits, normalizedTmdb)
        }
    }
    if (!normalizedImdb.isNullOrBlank()) {
        val hits = idIndex.imdbMap[normalizedImdb].orEmpty().map { idIndex.items[it] }.visible()
        if (hits.isNotEmpty()) {
            return finalizeIdMatches(hits, normalizedImdb)
        }
    }

    val normalizedTitle = normalizeLookupText(title)
    if (normalizedTitle.isBlank()) return emptyList()
    val inputYear = year ?: parseYear(title)

    // Title fallback: build (or reuse) the indexed catalog. Expensive
    // first time but reused for subsequent title-only queries.
    val filteredIndex = ensureVodCatalogIndex(vod)
    val matches = findMovieCandidatesIndexed(
        filteredIndex,
        normalizedTitle,
        normalizedTmdb,
        normalizedImdb,
        inputYear
    ).visible()

    if (matches.isEmpty()) return emptyList()

    val sources = sortVodSources(
        matches.mapNotNull {
            it.toMovieVodSource(
                creds,
                title.ifBlank { normalizedTmdb ?: normalizedImdb.orEmpty() }
            )
        }
    )
    if (cacheKey != null && sources.isNotEmpty()) {
        storeCachedMovieSources(cacheKey, sources, credsFingerprint)
    }
    return sources
}

private fun XtreamVodStream.toMovieVodSource(
    creds: XtreamCredentials,
    fallbackTitle: String
): StreamSource? {
    val streamId = streamId ?: return null
    val ext = containerExtension?.trim()?.ifBlank { null } ?: "mp4"
    val streamUrl = "${creds.baseUrl}/movie/${creds.username}/${creds.password}/$streamId.$ext"
    val sourceName = name?.trim().orEmpty().ifBlank { fallbackTitle }
    return StreamSource(
        source = sourceName,
        addonName = "IPTV VOD",
        addonId = IptvVodSourceIds.XTREAM,
        quality = inferQuality(sourceName),
        size = "",
        url = streamUrl
    )
}

internal fun XtreamVodStream.toEpisodeVodSource(
    creds: XtreamCredentials,
    fallbackTitle: String
): StreamSource? {
    val streamId = streamId ?: return null
    val ext = containerExtension?.trim()?.ifBlank { null } ?: "mp4"
    val streamUrl = "${creds.baseUrl}/movie/${creds.username}/${creds.password}/$streamId.$ext"
    val sourceName = name?.trim().orEmpty().ifBlank { fallbackTitle }
    return StreamSource(
        source = sourceName,
        addonName = "IPTV Episode VOD",
        addonId = IptvVodSourceIds.XTREAM,
        quality = inferQuality(sourceName),
        size = "",
        url = streamUrl
    )
}

internal fun sortVodSources(sources: List<StreamSource>): List<StreamSource> {
    return sources
        .filter { !it.url.isNullOrBlank() }
        .distinctBy { "${it.url.orEmpty().trim()}|${it.source.trim()}" }
        .sortedWith(
            compareByDescending<StreamSource> { vodQualityRank(it.quality.ifBlank { it.source }) }
                .thenByDescending { vodQualityRank(it.source) }
                .thenBy { it.source.lowercase(Locale.US) }
        )
}

internal suspend fun IptvRepository.hasVodMatchImpl(
    mediaType: MediaType,
    tmdbId: Int?,
    imdbId: String?,
    title: String,
    year: Int?,
): Boolean = withContext(Dispatchers.IO) {
    val config = observeConfig().first()
    val normTmdb = normalizeTmdbId(tmdbId)
    val normImdb = normalizeImdbId(imdbId)?.takeIf { it != IptvIdSentinels.IMDB_NONE }
    val canonicalTitle = toCanonicalTitleKey(normalizeLookupText(title))

    if (mediaType == MediaType.MOVIE) {
        for (creds in xtreamCredentialsForVodImport(config)) {
            val vod = runCatching { getXtreamVodStreams(creds, allowNetwork = true, fast = true) }
                .getOrDefault(emptyList())
            if (vod.isEmpty()) continue
            val index = ensureVodCatalogIndex(vod)
            if (!normTmdb.isNullOrBlank() && index.tmdbMap.containsKey(normTmdb)) return@withContext true
            if (!normImdb.isNullOrBlank() && index.imdbMap.containsKey(normImdb)) return@withContext true
            if (canonicalTitle.isNotBlank() && index.canonicalTitleMap.containsKey(canonicalTitle)) {
                val candidates = index.canonicalTitleMap[canonicalTitle].orEmpty().map { index.items[it] }
                if (year == null || candidates.any { parseYear(it.year ?: it.name.orEmpty()) in listOf(null, year, year - 1, year + 1) }) {
                    return@withContext true
                }
            }
        }
        return@withContext false
    }

    for (creds in xtreamCredentialsForSeriesImport(config)) {
        val series = runCatching { getXtreamSeriesList(creds, allowNetwork = true, fast = true) }
            .getOrDefault(emptyList())
        for (item in series) {
            if (!normTmdb.isNullOrBlank() && normalizeTmdbId(item.tmdb) == normTmdb) return@withContext true
            if (!normImdb.isNullOrBlank() && normalizeImdbId(item.imdb) == normImdb) return@withContext true
            if (canonicalTitle.isNotBlank()) {
                val itemCanonical = toCanonicalTitleKey(normalizeLookupText(item.name.orEmpty()))
                if (itemCanonical == canonicalTitle) return@withContext true
            }
        }
    }
    false
}
