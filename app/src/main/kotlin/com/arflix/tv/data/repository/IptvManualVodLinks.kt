package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.util.appString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal fun IptvRepository.manualVodLinkKey(isSeries: Boolean, tmdbId: Int?, imdbId: String?): String? {
    val profileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
    return IptvManualVodMatch.linkKey(profileId, isSeries, tmdbId, imdbId)
}

internal suspend fun IptvRepository.searchXtreamVodImpl(
    query: String,
    isSeries: Boolean,
    allowedProviderIds: Set<String>?,
): List<IptvVodSearchHit> = withContext(Dispatchers.IO) {
    if (!isVodSearchEnabled() || query.isBlank()) return@withContext emptyList()
    val config = streamProviderConfig(observeConfig().first(), allowedProviderIds)
    val providers = if (isSeries) xtreamProvidersForSeriesImport(config) else xtreamProvidersForVodImport(config)
    providers.flatMap { provider ->
        runCatching {
            if (isSeries) {
                val list = getXtreamSeriesList(provider.creds, allowNetwork = true)
                IptvManualVodMatch.rank(
                    query = query,
                    candidates = list.asSequence().filter { it.seriesId != null && !it.name.isNullOrBlank() },
                    nameOf = { it.name.orEmpty() },
                    normalize = ::normalizeLookupText
                ).map { item ->
                    IptvVodSearchHit(
                        sourceId = provider.sourceId,
                        providerName = provider.name,
                        isSeries = true,
                        itemId = item.seriesId ?: 0,
                        name = item.name.orEmpty().trim(),
                        year = item.year?.trim()?.takeIf { it.isNotBlank() }
                    )
                }
            } else {
                val list = getXtreamVodStreams(provider.creds, allowNetwork = true, fast = true)
                IptvManualVodMatch.rank(
                    query = query,
                    candidates = list.asSequence().filter { it.streamId != null && !it.name.isNullOrBlank() },
                    nameOf = { it.name.orEmpty() },
                    normalize = ::normalizeLookupText
                ).map { item ->
                    IptvVodSearchHit(
                        sourceId = provider.sourceId,
                        providerName = provider.name,
                        isSeries = false,
                        itemId = item.streamId ?: 0,
                        name = item.name.orEmpty().trim(),
                        year = item.year?.trim()?.takeIf { it.isNotBlank() },
                        containerExtension = item.containerExtension?.trim()?.takeIf { it.isNotBlank() }
                    )
                }
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            System.err.println("[VOD] manual search failed for ${provider.name}: $error")
        }.getOrDefault(emptyList())
    }.filter { it.itemId > 0 }
}

/** The second line of a manually linked source: its playlist, then "Linked by you". */
internal fun IptvRepository.manualProviderLabel(providerName: String): String {
    val label = manualVodLinkLabel()
    return if (providerName.isBlank()) label else "${providerName.trim()} \u00b7 $label"
}

private fun IptvRepository.manualVodLinkLabel(): String =
    runCatching { context.appString(R.string.iptv_vod_manual_link_label) }.getOrDefault("Linked by you")

/** The playable movie sources of manual links whose playlist is still configured. */
internal fun IptvRepository.manualMovieLinkSources(
    links: List<IptvManualVodLink>,
    providers: List<XtreamVodProvider>
): List<StreamSource> {
    if (links.isEmpty()) return emptyList()
    val label = manualVodLinkLabel()
    return links.mapNotNull { link ->
        val provider = providers.firstOrNull { it.sourceId == link.sourceId } ?: return@mapNotNull null
        val creds = provider.creds
        val ext = link.containerExtension?.trim()?.ifBlank { null } ?: "mp4"
        StreamSource(
            source = link.name.ifBlank { "IPTV VOD" },
            addonName = "IPTV VOD",
            addonId = IptvVodSourceIds.XTREAM,
            quality = inferQuality(link.name),
            size = "",
            url = "${creds.baseUrl}/movie/${creds.username}/${creds.password}/${link.itemId}.$ext",
            description = label
        ).withIptvProvider(manualProviderLabel(provider.name)).copy(iptvSourceId = provider.sourceId)
    }
}

internal suspend fun IptvRepository.sourcesForManualHitImpl(
    hit: IptvVodSearchHit,
    season: Int?,
    episode: Int?,
): List<StreamSource> = withContext(Dispatchers.IO) {
    val config = observeConfig().first()
    val link = IptvManualVodLink(
        sourceId = hit.sourceId,
        isSeries = hit.isSeries,
        itemId = hit.itemId,
        name = hit.name,
        containerExtension = hit.containerExtension
    )
    if (!hit.isSeries) {
        return@withContext manualMovieLinkSources(listOf(link), xtreamProvidersForVodImport(config))
    }
    if (season == null || episode == null) return@withContext emptyList()
    val provider = xtreamProvidersForSeriesImport(config).firstOrNull { it.sourceId == hit.sourceId }
        ?: return@withContext emptyList()
    linkedSeriesEpisodeSources(provider, listOf(link), season, episode, allowNetwork = true)
        .map { it.withIptvProvider(manualProviderLabel(provider.name)).copy(iptvSourceId = provider.sourceId) }
}

internal suspend fun IptvRepository.linkedSeriesEpisodeSources(
    provider: XtreamVodProvider,
    links: List<IptvManualVodLink>,
    season: Int,
    episode: Int,
    allowNetwork: Boolean
): List<StreamSource> {
    if (links.isEmpty()) return emptyList()
    val creds = provider.creds
    val activeProfileId = runCatching { profileManager.getProfileIdSync() }.getOrDefault("default")
    val providerKey = "$activeProfileId|${xtreamCacheKey(creds)}"
    val label = manualVodLinkLabel()
    return seriesResolver.resolveLinkedSeriesEpisodes(
        providerKey = providerKey,
        creds = creds,
        links = links,
        season = season,
        episode = episode,
        allowNetwork = allowNetwork
    ).map { resolved ->
        val ext = resolved.containerExtension?.trim()?.ifBlank { null } ?: "mp4"
        val seriesName = resolved.seriesName?.takeIf { it.isNotBlank() }
        val episodeTitle = resolved.title?.trim().orEmpty()
        val sourceName = episodeTitle.ifBlank { "${seriesName ?: ""} S${season}E${episode}".trim() }
        StreamSource(
            source = sourceName,
            addonName = "IPTV Series VOD",
            addonId = IptvVodSourceIds.XTREAM,
            quality = inferQualityFrom(seriesName, sourceName),
            rawLabel = seriesName,
            size = "",
            url = "${creds.baseUrl}/series/${creds.username}/${creds.password}/${resolved.streamId}.$ext",
            description = label
        )
    }
}

/** Puts manually linked sources first; an automatic match of the same stream is dropped. */
internal fun withManualSourcesFirst(manual: List<StreamSource>, automatic: List<StreamSource>): List<StreamSource> {
    if (manual.isEmpty()) return automatic
    val manualUrls = manual.mapNotNull { it.url?.trim() }.toSet()
    return manual + automatic.filterNot { it.url?.trim() in manualUrls }
}
