package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun IptvRepository.findEpisodeVodSourcesImpl(
    title: String,
    season: Int,
    episode: Int,
    imdbId: String?,
    tmdbId: Int?,
    allowNetwork: Boolean,
    originalTitle: String?,
    onSources: (List<StreamSource>) -> Unit,
    allowedProviderIds: Set<String>?,
): List<StreamSource> {
    return withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext emptyList()
        val config = streamProviderConfig(observeConfig().first(), allowedProviderIds)
        val hiddenSeriesKeys = observeHiddenStalkerCategories(StalkerCatalogKind.SERIES).first()
        val hiddenMovieKeys = observeHiddenStalkerCategories(StalkerCatalogKind.MOVIES).first()
        val xtreamProviders = xtreamProvidersForSeriesImport(config)
        // A series the user linked by hand (#1218) answers for its playlist
        // directly; the automatic lookup still runs for every playlist.
        val seriesLinks = manualVodLinks(isSeries = true, tmdbId = tmdbId, imdbId = imdbId)
        val manualSources = if (seriesLinks.isEmpty()) emptyList() else xtreamProviders.flatMap { provider ->
            val providerLinks = seriesLinks.filter { it.sourceId == provider.sourceId }
            runCatching {
                linkedSeriesEpisodeSources(provider, providerLinks, season, episode, allowNetwork)
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                System.err.println("[VOD] manual series link failed for ${provider.name}: $error")
            }.getOrDefault(emptyList())
                .map { it.withIptvProvider(manualProviderLabel(provider.name)).copy(iptvSourceId = provider.sourceId) }
        }
        if (manualSources.isNotEmpty()) onSources(manualSources)
        val xtreamSources = xtreamProviders
            .flatMap { provider ->
                runCatching {
                    findEpisodeVodSourcesForCredentials(
                        creds = provider.creds,
                        title = title,
                        season = season,
                        episode = episode,
                        imdbId = imdbId,
                        tmdbId = tmdbId,
                        allowNetwork = allowNetwork,
                        hiddenSeriesCategoryIds = hiddenCategoryIdsFor(provider.sourceId, hiddenSeriesKeys),
                        hiddenMovieCategoryIds = hiddenCategoryIdsFor(provider.sourceId, hiddenMovieKeys)
                    )
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    System.err.println("[VOD] Xtream episode lookup failed for ${provider.name}: $error")
                }.getOrDefault(emptyList())
                    .map { it.withIptvProvider(provider.name).copy(iptvSourceId = provider.sourceId) }
            }
        // Additive second provider, exactly as on the movie path: each
        // Stalker portal is searched on its own, and a failing portal never
        // removes Xtream results.
        onSources(withManualSourcesFirst(manualSources, sortVodSources(xtreamSources)))
        val completedSources = xtreamSources.toMutableList()
        val stalkerSources = activeStalkerSeriesPortals(config)
            .flatMap { portal ->
                runCatching {
                    findStalkerEpisodeVodSources(
                        portal = portal,
                        title = title,
                        season = season,
                        episode = episode,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        allowNetwork = allowNetwork,
                        originalTitle = originalTitle
                    )
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                }.getOrDefault(emptyList())
                    // Stamped before the partial list is published, not after:
                    // this path reports each portal's result as it arrives, so
                    // a later stamp would show the first batch without a name.
                    .map { it.withIptvProvider(portal.name).copy(iptvSourceId = portal.id) }
                    .also { found ->
                        completedSources.addAll(found)
                        onSources(withManualSourcesFirst(manualSources, sortVodSources(completedSources)))
                    }
            }
        withManualSourcesFirst(manualSources, sortVodSources(xtreamSources + stalkerSources))
    }
}

private suspend fun IptvRepository.findEpisodeVodSourcesForCredentials(
    creds: XtreamCredentials,
    title: String,
    season: Int,
    episode: Int,
    imdbId: String?,
    tmdbId: Int?,
    allowNetwork: Boolean,
    hiddenSeriesCategoryIds: Set<String> = emptySet(),
    hiddenMovieCategoryIds: Set<String> = emptySet()
): List<StreamSource> {
    val normalizedTitle = normalizeLookupText(title)
    val normalizedImdb = normalizeImdbId(imdbId)
    val normalizedTmdb = normalizeTmdbId(tmdbId)
    if (normalizedTitle.isBlank() && normalizedImdb.isNullOrBlank() && normalizedTmdb.isNullOrBlank()) {
        return emptyList()
    }
    val activeProfileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
    val providerKey = "$activeProfileId|${xtreamCacheKey(creds)}"

    // Series switched off in the playlist's series category selection
    // (#1202). Resolved episodes only know their series id, so the stored
    // series list maps ids to categories; it is read without the network
    // and only once a category is actually hidden.
    var hiddenSeriesIds: Set<Int>? = null
    suspend fun List<ResolverCachedResolvedEpisode>.visibleEpisodes(): List<ResolverCachedResolvedEpisode> {
        if (hiddenSeriesCategoryIds.isEmpty() || isEmpty()) return this
        val hidden = hiddenSeriesIds ?: getXtreamSeriesList(creds, allowNetwork = false)
            .asSequence()
            .filterNot { isXtreamCategoryVisible(it.categoryId, hiddenSeriesCategoryIds) }
            .mapNotNull { it.seriesId }
            .toHashSet()
            .also { hiddenSeriesIds = it }
        if (hidden.isEmpty()) return this
        return filterNot { it.seriesId in hidden }
    }

    fun List<ResolverCachedResolvedEpisode>.toSeriesVodSources(): List<StreamSource> {
        return map { resolved ->
            val resolvedTitle = resolved.title?.trim().orEmpty()
            val ext = resolved.containerExtension?.trim()?.ifBlank { null } ?: "mp4"
            val streamUrl = "${creds.baseUrl}/series/${creds.username}/${creds.password}/${resolved.streamId}.$ext"
            val sourceName = resolvedTitle.ifBlank { "$title S${season}E${episode}" }
            // The provider marks its variants on the SERIES ("UHD - The
            // Gentlemen"), while `sourceName` is the episode title ("Episode
            // 2") and names no resolution at all. Asking the series name
            // first is what makes three variants of one episode tellable
            // apart; the episode title stays as the fallback for providers
            // who label it the other way round.
            val seriesName = resolved.seriesName?.takeIf { it.isNotBlank() }
                ?: seriesResolver.cachedSeriesName(providerKey, resolved.seriesId)
            StreamSource(
                source = sourceName,
                addonName = "IPTV Series VOD",
                addonId = IptvVodSourceIds.XTREAM,
                quality = inferQualityFrom(seriesName, sourceName),
                rawLabel = seriesName,
                size = "",
                url = streamUrl
            )
        }
    }

    // FAST PATH: stored series bindings + cached episodes, scoped to this provider.
    val fastResolved = seriesResolver.tryFastResolveEpisodeFromCache(
        providerKey = providerKey,
        showTitle = title,
        season = season,
        episode = episode,
        tmdbId = tmdbId,
        imdbId = imdbId
    ).visibleEpisodes()
    if (fastResolved.isNotEmpty()) {
        return sortVodSources(fastResolved.toSeriesVodSources())
    }

    val cachedVodCatalogSources = findEpisodeVodFromVodCatalogFallbackSources(
        creds = creds,
        title = title,
        season = season,
        episode = episode,
        normalizedImdb = normalizedImdb,
        normalizedTmdb = normalizedTmdb,
        allowNetwork = false,
        hiddenCategoryIds = hiddenMovieCategoryIds
    )
    if (cachedVodCatalogSources.isNotEmpty()) {
        return cachedVodCatalogSources
    }

    val cachedSeriesSources = seriesResolver.resolveEpisodeVariants(
        providerKey = providerKey,
        creds = creds,
        showTitle = title,
        season = season,
        episode = episode,
        tmdbId = tmdbId,
        imdbId = imdbId,
        year = parseYear(title),
        allowNetwork = false
    ).visibleEpisodes().toSeriesVodSources()

    if (!allowNetwork) {
        return sortVodSources(cachedSeriesSources)
    }

    val networkSeriesSources = seriesResolver.resolveEpisodeVariants(
        providerKey = providerKey,
        creds = creds,
        showTitle = title,
        season = season,
        episode = episode,
        tmdbId = tmdbId,
        imdbId = imdbId,
        year = parseYear(title),
        allowNetwork = true
    ).visibleEpisodes().toSeriesVodSources()
    if (networkSeriesSources.isNotEmpty()) {
        return sortVodSources(networkSeriesSources)
    }

    val vodCatalogSources = findEpisodeVodFromVodCatalogFallbackSources(
        creds = creds,
        title = title,
        season = season,
        episode = episode,
        normalizedImdb = normalizedImdb,
        normalizedTmdb = normalizedTmdb,
        allowNetwork = true,
        hiddenCategoryIds = hiddenMovieCategoryIds
    )
    return sortVodSources(vodCatalogSources + cachedSeriesSources)
}

private suspend fun <T> Deferred<T>.awaitWithin(timeoutMs: Long): T? {
    return withTimeoutOrNull(timeoutMs) {
        join()
        awaitSafely()
    }
}

private suspend fun <T> Deferred<T>.awaitSafely(): T? {
    return runCatching { await() }.getOrNull()
}

private suspend fun IptvRepository.findEpisodeVodFromVodCatalogFallback(
    creds: XtreamCredentials,
    title: String,
    season: Int,
    episode: Int,
    normalizedImdb: String?,
    normalizedTmdb: String?,
    allowNetwork: Boolean
): StreamSource? = findEpisodeVodFromVodCatalogFallbackSources(
    creds = creds,
    title = title,
    season = season,
    episode = episode,
    normalizedImdb = normalizedImdb,
    normalizedTmdb = normalizedTmdb,
    allowNetwork = allowNetwork
).firstOrNull()

private suspend fun IptvRepository.findEpisodeVodFromVodCatalogFallbackSources(
    creds: XtreamCredentials,
    title: String,
    season: Int,
    episode: Int,
    normalizedImdb: String?,
    normalizedTmdb: String?,
    allowNetwork: Boolean,
    hiddenCategoryIds: Set<String> = emptySet()
): List<StreamSource> {
    val normalizedTitle = normalizeLookupText(title)
    val vod = getXtreamVodStreams(creds, allowNetwork = allowNetwork, fast = true)
    if (vod.isEmpty()) return emptyList()

    val scored = vod.asSequence()
        .filter { hiddenCategoryIds.isEmpty() || isXtreamCategoryVisible(it.categoryId, hiddenCategoryIds) }
        .mapNotNull { item ->
            val streamId = item.streamId ?: return@mapNotNull null
            val name = item.name?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val parsedEpisode = extractSeasonEpisodeFromName(name)
            val episodeOnly = if (parsedEpisode == null) extractEpisodeOnlyFromName(name) else null
            val hasExactSeasonEpisode = parsedEpisode?.let { it.first == season && it.second == episode } == true
            val hasEpisodeOnlyMatch = episodeOnly == episode
            if (!hasExactSeasonEpisode && !hasEpisodeOnlyMatch) return@mapNotNull null

            val imdbScore = if (!normalizedImdb.isNullOrBlank() && normalizeImdbId(item.imdb) == normalizedImdb) 10_000 else 0
            val tmdbScore = if (!normalizedTmdb.isNullOrBlank() && normalizeTmdbId(item.tmdb) == normalizedTmdb) 9_500 else 0
            val titleScore = if (normalizedTitle.isNotBlank()) {
                maxOf(scoreNameMatch(name, normalizedTitle), looseSeriesTitleScore(name, normalizedTitle))
            } else {
                0
            }
            // For episode-only patterns (no season marker), require stronger identity if season > 1.
            if (!hasExactSeasonEpisode && season > 1 && imdbScore == 0 && tmdbScore == 0) return@mapNotNull null
            if (imdbScore == 0 && tmdbScore == 0 && titleScore <= 0) return@mapNotNull null
            Triple(item, streamId, imdbScore + tmdbScore + titleScore)
        }
        .sortedByDescending { it.third }
        .toList()
    val bestScore = scored.firstOrNull()?.third ?: return emptyList()
    val minScore = maxOf(45, bestScore - 120)
    return sortVodSources(
        scored
            .asSequence()
            .takeWhile { it.third >= minScore }
            .mapNotNull { it.first.toEpisodeVodSource(creds, "$title S${season}E${episode}") }
            .toList()
    )
}

internal suspend fun IptvRepository.warmVodCachesIfPossibleImpl() {
    // Background priority: on a fresh start this normalises every series title of the
    // provider (50k titles took ~60 s of a core on a TCL Android 14 TV) while the user
    // is already browsing the TV page. It is a head start only, so it gets the CPU the
    // UI leaves over.
    withContext(vodWarmDispatcher) {
        if (!isVodSearchEnabled()) return@withContext
        val config = observeConfig().first()
        (activeStalkerVodPortals(config) + activeStalkerSeriesPortals(config))
            .distinctBy { it.id }
            .forEach { portal ->
                runCatching { getOrCreateStalkerApi(portal) }
            }
        xtreamCredentialsForVodImport(config).forEach { creds ->
            runCatching {
                loadXtreamVodStreams(creds)
            }
        }
        xtreamCredentialsForSeriesImport(config).forEach { creds ->
            runCatching {
                loadXtreamSeriesList(creds)
                val activeProfileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
                val providerKey = "$activeProfileId|${xtreamCacheKey(creds)}"
                seriesResolver.refreshCatalog(providerKey, creds)
            }
        }
    }
}

internal suspend fun IptvRepository.prefetchEpisodeVodResolutionImpl(
    title: String,
    season: Int,
    episode: Int,
    imdbId: String?,
    tmdbId: Int?,
    originalTitle: String?,
) {
    withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext
        val config = observeConfig().first()
        val activeProfileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
        xtreamCredentialsForSeriesImport(config).forEach { creds ->
            val providerKey = "$activeProfileId|${xtreamCacheKey(creds)}"
            runCatching {
                seriesResolver.resolveEpisode(
                    providerKey = providerKey,
                    creds = creds,
                    showTitle = title,
                    season = season,
                    episode = episode,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    year = parseYear(title),
                    allowNetwork = true
                )
            }
        }
        // Same work the real lookup does, run early so the source list is
        // already cached when the user presses play. Discarding the result
        // is the point: what is kept is the cache it filled.
        activeStalkerSeriesPortals(config).forEach { portal ->
            runCatching {
                findStalkerEpisodeVodSources(
                    portal = portal,
                    title = title,
                    season = season,
                    episode = episode,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    allowNetwork = true,
                    originalTitle = originalTitle
                )
            }
        }
    }
}

internal suspend fun IptvRepository.prefetchSeriesInfoForShowImpl(
    title: String,
    imdbId: String?,
    tmdbId: Int?,
    originalTitle: String?,
) {
    withContext(Dispatchers.IO) {
        if (!isVodSearchEnabled()) return@withContext
        val config = observeConfig().first()
        val activeProfileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
        xtreamCredentialsForSeriesImport(config).forEach { creds ->
            val providerKey = "$activeProfileId|${xtreamCacheKey(creds)}"
            runCatching {
                seriesResolver.prefetchSeriesInfo(
                    providerKey = providerKey,
                    creds = creds,
                    showTitle = title,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    year = parseYear(title)
                )
            }
        }
        activeStalkerSeriesPortals(config).forEach { portal ->
            runCatching { warmStalkerSeriesBinding(portal, title, tmdbId, originalTitle) }
        }
    }
}

/**
 * Binds a show and loads its seasons ahead of time, so opening an episode
 * of it costs no portal request at all.
 *
 * This is the whole reason the two-level walk stays cheap: the search and
 * the season list are the expensive half, and they are per show, not per
 * episode.
 */
private suspend fun IptvRepository.warmStalkerSeriesBinding(
    portal: StalkerPortalEntry,
    title: String,
    tmdbId: Int?,
    originalTitle: String? = null
) {
    if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return
    val normalizedTitle = normalizeLookupText(title)
    if (normalizedTitle.isBlank()) return
    val fingerprint = stalkerPortalFingerprint(portal)
    val api = getOrCreateStalkerApi(portal) ?: return
    val normalizedTmdb = normalizeTmdbId(tmdbId)
    val normalizedOriginalTitle = normalizeLookupText(originalTitle.orEmpty())
        .takeIf { it.isNotBlank() && it != normalizedTitle }
    val inputYear = parseYear(title)

    // Warming must ask exactly what the real lookup will ask: a different
    // term list would bind a show here and search again on open.
    for (query in stalkerVodSearchQueries(title, originalTitle)) {
        val items = stalkerSeriesSearch(portal, fingerprint, api, query)
        if (items.isEmpty()) continue
        val matched = matchStalkerSeriesMatches(
            items = items,
            normalizedTitle = normalizedTitle,
            normalizedTmdb = normalizedTmdb,
            inputYear = inputYear,
            normalizedOriginalTitle = normalizedOriginalTitle
        )
        if (matched.matches.isEmpty()) continue
        // The same walk as the real lookup, for the same reason as the term
        // list above: warming a different set of shows would leave the open
        // asking the portal again for the ones it skipped.
        bindStalkerSeriesShows(
            shows = matched.matches,
            limit = stalkerSeriesBindingLimit(matched.matchedById)
        ) { showId -> stalkerSeasons(portal, fingerprint, api, showId) }
        return
    }
}
