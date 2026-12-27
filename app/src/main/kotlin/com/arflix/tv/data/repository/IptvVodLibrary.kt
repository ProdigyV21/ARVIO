package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.repository.IptvRepository.VodCatalogSeed
import com.arflix.tv.data.repository.IptvRepository.VodLibrary
import com.arflix.tv.data.repository.IptvRepository.VodLibraryCategory
import com.arflix.tv.data.repository.IptvRepository.VodLibraryPage
import com.arflix.tv.util.appString
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal suspend fun IptvRepository.getDelegatedVodCatalogSeedsImpl(
    mediaType: MediaType?,
    categoryFilter: String?,
    allowNetwork: Boolean,
): List<VodCatalogSeed> = withContext(Dispatchers.IO) {
    val config = observeConfig().first()
    val filterNorm = categoryFilter?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
    val results = mutableListOf<VodCatalogSeed>()

    if (mediaType != MediaType.TV) {
        val movieCreds = xtreamCredentialsForVodImport(config)
        for (creds in movieCreds) {
            val streams = runCatching { getXtreamVodStreams(creds, allowNetwork = allowNetwork, fast = true) }
                .getOrDefault(emptyList())
            if (streams.isEmpty()) continue
            val matchingCategoryIds = if (filterNorm != null) {
                loadXtreamVodCategoriesInternal(creds, allowNetwork = allowNetwork)
                    .filter { cat ->
                        cat.categoryId?.trim()?.lowercase(Locale.US) == filterNorm ||
                            cat.categoryName?.trim()?.lowercase(Locale.US)?.contains(filterNorm) == true
                    }
                    .mapNotNull { it.categoryId?.trim() }
                    .toSet()
            } else emptySet()

            for (item in streams) {
                val catId = item.categoryId?.trim()
                if (filterNorm != null && catId != filterNorm && catId !in matchingCategoryIds) continue
                val rawTitle = item.name?.trim().orEmpty()
                if (rawTitle.isBlank()) continue
                val tmdb = normalizeTmdbId(item.tmdb)?.toIntOrNull()?.takeIf { it > 0 }
                val imdb = normalizeImdbId(item.imdb)?.takeIf { it != IptvIdSentinels.IMDB_NONE }
                val added = item.added?.trim()?.toLongOrNull() ?: (item.streamId?.toLong() ?: 0L)
                results += VodCatalogSeed(
                    mediaType = MediaType.MOVIE,
                    tmdbId = tmdb,
                    imdbId = imdb,
                    title = rawTitle,
                    year = parseYear(item.year ?: rawTitle),
                    categoryId = catId,
                    addedEpochSec = added
                )
            }
        }
    }

    if (mediaType != MediaType.MOVIE) {
        val seriesCreds = xtreamCredentialsForSeriesImport(config)
        for (creds in seriesCreds) {
            val series = runCatching { getXtreamSeriesList(creds, allowNetwork = allowNetwork, fast = true) }
                .getOrDefault(emptyList())
            if (series.isEmpty()) continue
            val matchingCategoryIds = if (filterNorm != null) {
                loadXtreamSeriesCategoriesInternal(creds, allowNetwork = allowNetwork)
                    .filter { cat ->
                        cat.categoryId?.trim()?.lowercase(Locale.US) == filterNorm ||
                            cat.categoryName?.trim()?.lowercase(Locale.US)?.contains(filterNorm) == true
                    }
                    .mapNotNull { it.categoryId?.trim() }
                    .toSet()
            } else emptySet()

            for (item in series) {
                val catId = item.categoryId?.trim()
                if (filterNorm != null && catId != filterNorm && catId !in matchingCategoryIds) continue
                val rawTitle = item.name?.trim().orEmpty()
                if (rawTitle.isBlank()) continue
                val tmdb = normalizeTmdbId(item.tmdb)?.toIntOrNull()?.takeIf { it > 0 }
                val imdb = normalizeImdbId(item.imdb)?.takeIf { it != IptvIdSentinels.IMDB_NONE }
                val added = item.lastModified?.trim()?.toLongOrNull() ?: (item.seriesId?.toLong() ?: 0L)
                results += VodCatalogSeed(
                    mediaType = MediaType.TV,
                    tmdbId = tmdb,
                    imdbId = imdb,
                    title = rawTitle,
                    year = parseYear(item.year ?: rawTitle),
                    categoryId = catId,
                    addedEpochSec = added
                )
            }
        }
    }

    results
        .sortedByDescending { it.addedEpochSec }
        .distinctBy { seed ->
            when {
                seed.tmdbId != null -> "${seed.mediaType.name}:tmdb:${seed.tmdbId}"
                !seed.imdbId.isNullOrBlank() -> "${seed.mediaType.name}:imdb:${seed.imdbId}"
                else -> "${seed.mediaType.name}:title:${normalizeLookupText(seed.title)}"
            }
        }
}

internal fun IptvRepository.vodLibrariesOf(config: IptvConfig): List<VodLibrary> {
    val movieIds = xtreamProvidersForVodImport(config).map { it.sourceId }.toSet()
    val seriesIds = xtreamProvidersForSeriesImport(config).map { it.sourceId }.toSet()
    val out = mutableListOf<VodLibrary>()
    activePlaylists(config).forEach { playlist ->
        val name = playlist.name.trim().ifBlank { "IPTV" }
        val sourceId = VOD_LIBRARY_PLAYLIST_PREFIX + playlist.id
        if (playlist.id in movieIds) out += VodLibrary(sourceId, name, MediaType.MOVIE)
        if (playlist.id in seriesIds) out += VodLibrary(sourceId, name, MediaType.TV)
    }
    activeStalkerPortals(config).forEach { portal ->
        val name = portal.name.trim().ifBlank { "Stalker" }
        val sourceId = VOD_LIBRARY_STALKER_PREFIX + portal.id
        if (portal.importVod ?: true) out += VodLibrary(sourceId, name, MediaType.MOVIE)
        if (portal.importSeries ?: true) out += VodLibrary(sourceId, name, MediaType.TV)
    }
    return out
}

private fun IptvRepository.vodLibraryXtreamCreds(config: IptvConfig, sourceId: String): XtreamCredentials? =
    activePlaylists(config)
        .firstOrNull { VOD_LIBRARY_PLAYLIST_PREFIX + it.id == sourceId }
        ?.let { resolveXtreamCredentials(it) }

private fun vodLibraryPortal(config: IptvConfig, sourceId: String): StalkerPortalEntry? =
    activeStalkerPortals(config).firstOrNull { VOD_LIBRARY_STALKER_PREFIX + it.id == sourceId }

internal suspend fun IptvRepository.vodLibraryCategoriesImpl(
    sourceId: String,
    mediaType: MediaType,
): List<VodLibraryCategory> =
    withContext(Dispatchers.IO) {
        val config = observeConfig().first()
        val kind = if (mediaType == MediaType.MOVIE) StalkerCatalogKind.MOVIES else StalkerCatalogKind.SERIES
        // Categories switched off in Settings (#1202) are left out here too.
        val hidden = hiddenCategoryIdsFor(vodLibraryRawId(sourceId), observeHiddenStalkerCategories(kind).first())
        vodLibraryXtreamCreds(config, sourceId)?.let { creds ->
            return@withContext if (mediaType == MediaType.MOVIE) {
                loadXtreamVodCategoriesInternal(creds, allowNetwork = true)
                    .mapNotNull { it.toInfoOrNull() }
                    .map { VodLibraryCategory(it.categoryId, it.categoryName.ifBlank { it.categoryId }) }
            } else {
                loadXtreamSeriesCategoriesInternal(creds, allowNetwork = true)
                    .mapNotNull { it.toInfoOrNull() }
                    .map { VodLibraryCategory(it.categoryId, it.categoryName.ifBlank { it.categoryId }) }
            }.filter { it.id.trim() !in hidden }
        }
        val portal = vodLibraryPortal(config, sourceId) ?: return@withContext emptyList()
        loadStalkerCategories(portal, kind).categories
            .filter { it.id.isNotBlank() && it.id != com.arflix.tv.data.api.StalkerApi.ALL_CATEGORIES_ID }
            .filter { it.id.trim() !in hidden }
            .map { VodLibraryCategory(it.id, it.title.ifBlank { it.id }) }
    }

/** The playlist or portal id behind a library source id. */
private fun vodLibraryRawId(sourceId: String): String =
    sourceId.removePrefix(VOD_LIBRARY_PLAYLIST_PREFIX).removePrefix(VOD_LIBRARY_STALKER_PREFIX)

internal suspend fun IptvRepository.vodLibraryPageImpl(
    sourceId: String,
    mediaType: MediaType,
    categoryId: String?,
    query: String,
    page: Int,
    pageSize: Int,
): VodLibraryPage = withContext(Dispatchers.IO) {
    val config = observeConfig().first()
    val pageIndex = page.coerceAtLeast(1)
    val term = normalizeLookupText(query)
    val creds = vodLibraryXtreamCreds(config, sourceId)
    if (creds != null) {
        val hidden = hiddenCategoryIdsFor(
            vodLibraryRawId(sourceId),
            observeHiddenStalkerCategories(
                if (mediaType == MediaType.MOVIE) StalkerCatalogKind.MOVIES else StalkerCatalogKind.SERIES
            ).first()
        )
        // Xtream answers with the whole catalog at once (cached on disk), so
        // category, search and paging all happen here.
        val seeds = if (mediaType == MediaType.MOVIE) {
            getXtreamVodStreams(creds, allowNetwork = true, fast = true).mapNotNull { item ->
                if (categoryId != null && item.categoryId?.trim() != categoryId) return@mapNotNull null
                if (!isXtreamCategoryVisible(item.categoryId, hidden)) return@mapNotNull null
                val title = item.name?.trim().orEmpty()
                if (title.isBlank() || (term.isNotEmpty() && !normalizeLookupText(title).contains(term))) return@mapNotNull null
                VodCatalogSeed(
                    mediaType = MediaType.MOVIE,
                    tmdbId = normalizeTmdbId(item.tmdb)?.toIntOrNull()?.takeIf { it > 0 },
                    imdbId = normalizeImdbId(item.imdb)?.takeIf { it != IptvIdSentinels.IMDB_NONE },
                    title = title,
                    year = parseYear(item.year ?: title),
                    categoryId = item.categoryId?.trim(),
                    addedEpochSec = item.added?.trim()?.toLongOrNull() ?: (item.streamId?.toLong() ?: 0L)
                )
            }
        } else {
            getXtreamSeriesList(creds, allowNetwork = true, fast = true).mapNotNull { item ->
                if (categoryId != null && item.categoryId?.trim() != categoryId) return@mapNotNull null
                if (!isXtreamCategoryVisible(item.categoryId, hidden)) return@mapNotNull null
                val title = item.name?.trim().orEmpty()
                if (title.isBlank() || (term.isNotEmpty() && !normalizeLookupText(title).contains(term))) return@mapNotNull null
                VodCatalogSeed(
                    mediaType = MediaType.TV,
                    tmdbId = normalizeTmdbId(item.tmdb)?.toIntOrNull()?.takeIf { it > 0 },
                    imdbId = normalizeImdbId(item.imdb)?.takeIf { it != IptvIdSentinels.IMDB_NONE },
                    title = title,
                    year = parseYear(item.year ?: title),
                    categoryId = item.categoryId?.trim(),
                    addedEpochSec = item.lastModified?.trim()?.toLongOrNull() ?: (item.seriesId?.toLong() ?: 0L)
                )
            }
        }.sortedByDescending { it.addedEpochSec }
        val from = (pageIndex - 1) * pageSize
        val slice = seeds.drop(from).take(pageSize)
        return@withContext VodLibraryPage(
            seeds = slice,
            nextPage = if (from + slice.size < seeds.size) pageIndex + 1 else null,
            total = seeds.size
        )
    }
    val portal = vodLibraryPortal(config, sourceId)
        ?: return@withContext VodLibraryPage(emptyList(), null, 0)
    val api = getOrCreateStalkerApi(portal, initializeProfile = true)
        ?: throw IOException(context.appString(R.string.iptv_err_portal_down))
    // Stalker pages on the portal side; its page size is the portal's own.
    val search = query.trim().takeIf { it.isNotEmpty() }
    val (seeds, total, size) = if (mediaType == MediaType.MOVIE) {
        val result = api.getVodPage(categoryId, pageIndex, search) ?: throw IOException(context.appString(R.string.iptv_err_portal_silent))
        Triple(result.items.mapNotNull { item ->
            val title = item.name?.trim().orEmpty()
            if (title.isBlank() || item.cmd.isNullOrBlank()) return@mapNotNull null
            VodCatalogSeed(MediaType.MOVIE, normalizeTmdbId(item.tmdbId)?.toIntOrNull()?.takeIf { it > 0 }, null,
                title, parseYear(item.year ?: title), item.categoryId?.trim(), 0L)
        }, result.totalItems, result.items.size)
    } else {
        val result = api.getSeriesPage(categoryId, pageIndex, search) ?: throw IOException(context.appString(R.string.iptv_err_portal_silent))
        Triple(result.items.mapNotNull { item ->
            val title = item.name?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            VodCatalogSeed(MediaType.TV, normalizeTmdbId(item.tmdbId)?.toIntOrNull()?.takeIf { it > 0 }, null,
                title, parseYear(item.year ?: title), item.categoryId?.trim(), 0L)
        }, result.totalItems, result.items.size)
    }
    val more = size > 0 && (total <= 0 || pageIndex.toLong() * size < total) && pageIndex < VOD_LIBRARY_STALKER_MAX_PAGES
    VodLibraryPage(seeds, if (more) pageIndex + 1 else null, total.takeIf { it > 0 })
}

const private val VOD_LIBRARY_PLAYLIST_PREFIX = "iptv_playlist:"

const private val VOD_LIBRARY_STALKER_PREFIX = "iptv_stalker:"

const internal val VOD_LIBRARY_PAGE_SIZE = 30

// A portal that ignores `p` would otherwise be paged forever.
const private val VOD_LIBRARY_STALKER_MAX_PAGES = 500
