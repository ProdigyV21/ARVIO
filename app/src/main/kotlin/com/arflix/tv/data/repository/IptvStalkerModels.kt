package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.repository.IptvRepository.StalkerCategoryStoreEntry

internal data class StalkerEpgPortalCacheKey(
    val portalId: String,
    val apiIdentity: String
)

/** Compact, timestamp-safe guide slices produced from the streamed bulk response. */
internal data class StalkerEpgCacheEntry(
    val fetchedAtMs: Long,
    val programsByChannel: Map<String, List<IptvProgram>>
)

internal data class StalkerShortEpgCacheKey(
    val portal: StalkerEpgPortalCacheKey,
    val originalChannelId: String
)

internal data class StalkerShortEpgCacheEntry(
    val fetchedAtMs: Long,
    val programs: List<IptvProgram>
)

internal data class StalkerVodSearchCacheKey(
    val portalId: String,
    val apiIdentity: String,
    val query: String
)

internal data class StalkerVodSearchCacheEntry(
    val fetchedAtMs: Long,
    val items: List<com.arflix.tv.data.api.StalkerApi.StalkerVodItem>
)

internal data class StalkerSeriesSearchCacheEntry(
    val fetchedAtMs: Long,
    val items: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>
)

internal data class StalkerCategoryStorePayload(
    val portals: Map<String, StalkerCategoryStoreEntry> = emptyMap()
)

internal data class StalkerSeasonsCacheKey(
    val portalId: String,
    val apiIdentity: String,
    val seriesId: String
)
