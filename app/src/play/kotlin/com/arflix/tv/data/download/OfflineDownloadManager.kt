package com.arflix.tv.data.download

import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.StreamSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline viewing is not part of the Play build. BuildConfig.OFFLINE_DOWNLOADS_AVAILABLE keeps
 * every entry point hidden here, and this stub keeps the shared call sites compiling without
 * shipping a downloader, its worker or its storage.
 */
@Singleton
class OfflineDownloadManager @Inject constructor() {
    suspend fun get(id: String): OfflineDownload? = null

    suspend fun snapshot(): List<OfflineDownload> = emptyList()

    @Suppress("UNUSED_PARAMETER", "LongParameterList")
    suspend fun enqueue(
        item: MediaItem,
        stream: StreamSource,
        imdbId: String?,
        season: Int? = null,
        episode: Int? = null,
        tmdbSeason: Int? = season,
        tmdbEpisode: Int? = episode,
        episodeTitle: String? = null,
        logoUrl: String? = null
    ): OfflineDownload? = null

    suspend fun saveResumePosition(id: String, positionMs: Long, durationMs: Long) = Unit

    suspend fun restoreInterrupted() = Unit
}
