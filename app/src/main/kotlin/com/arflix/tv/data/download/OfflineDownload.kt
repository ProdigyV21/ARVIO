package com.arflix.tv.data.download

import com.arflix.tv.data.model.MediaType
import java.io.File

/*
 * Offline viewing (sideload builds only). This file is the record shape the shared player and
 * navigation code read; the downloader, its store and the Downloads screen live in
 * src/sideload, and the Play build compiles a no-op OfflineDownloadManager instead.
 */

/**
 * Lifecycle of a single offline download.
 *
 * QUEUED/DOWNLOADING/PAUSED/FAILED entries are only visible in the Downloads manager; only
 * [COMPLETED] entries are playable offline.
 */
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED;

    val isActive: Boolean get() = this == QUEUED || this == DOWNLOADING
    val isResumable: Boolean get() = this == PAUSED || this == FAILED
}

/** A subtitle file that was downloaded alongside the video and lives next to it on disk. */
data class OfflineSubtitle(
    val id: String,
    val lang: String,
    val label: String,
    val path: String,
    val provider: String = ""
) {
    /** ExoPlayer side-load URI for the local copy. */
    val fileUri: String get() = File(path).toURI().toString()

    val exists: Boolean get() = File(path).exists()
}

/**
 * One downloaded (or downloading) title. Persisted as JSON by [OfflineDownloadStore].
 *
 * [id] is derived from the media identity (see [downloadIdFor]) so re-downloading the same
 * episode replaces the existing entry instead of piling up duplicates.
 */
data class OfflineDownload(
    val id: String,
    val mediaType: MediaType,
    val mediaId: Int,
    val imdbId: String? = null,
    // Display numbering (what the user sees) and TMDB numbering (what the APIs want) can differ
    // for anime — both are kept so offline playback can hand the player the same identity the
    // online path would have used.
    val season: Int? = null,
    val episode: Int? = null,
    val tmdbSeason: Int? = null,
    val tmdbEpisode: Int? = null,
    val title: String,
    val episodeTitle: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    // Artwork copied to disk at download time. Remote TMDB URLs are useless with no network
    // unless Coil happens to still have them cached, so the offline grid prefers these.
    val localPosterPath: String? = null,
    val localBackdropPath: String? = null,
    val overview: String = "",
    val year: String = "",
    // Source provenance, shown in the manager so the user can tell two copies apart.
    val sourceLabel: String = "",
    val quality: String = "",
    val addonId: String = "",
    val remoteUrl: String,
    // Gson blob of the originating StreamSource. Resolved links can expire, so the worker re-resolves
    // the source at download time (and reads the addon's attached subtitles) instead of trusting
    // the URL captured when the user pressed Download.
    val streamJson: String? = null,
    val videoPath: String? = null,
    val subtitles: List<OfflineSubtitle> = emptyList(),
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long = 0L,
    // Offline resume position. WatchHistoryRepository is Supabase-backed and unreachable with no
    // network, so offline playback keeps its own position here and syncs it up when online.
    val resumePositionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    val isEpisode: Boolean get() = mediaType == MediaType.TV && season != null && episode != null

    /** 0f..1f, or null when the server never told us the total size. */
    val progress: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else null

    /** True when the file is on disk and actually still there. */
    val isPlayable: Boolean
        get() = status == DownloadStatus.COMPLETED && videoPath?.let { File(it).exists() } == true

    /** ExoPlayer-playable URI for the local video file. */
    val videoUri: String? get() = videoPath?.let { File(it).toURI().toString() }

    /**
     * Artwork for a card, preferring the on-disk copy so it renders with no network. Falls back
     * to the remote URL (which Coil may still have cached) and finally to nothing.
     */
    fun artworkUrl(landscape: Boolean): String? {
        val localFirst = if (landscape) listOf(localBackdropPath, localPosterPath)
        else listOf(localPosterPath, localBackdropPath)
        localFirst.filterNotNull().forEach { path ->
            val file = File(path)
            if (file.exists()) return file.toURI().toString()
        }
        return if (landscape) backdropUrl ?: posterUrl else posterUrl ?: backdropUrl
    }

    /** "Show — S01E04 · Episode title" style label for the manager and offline grid. */
    val displaySubtitle: String
        get() = when {
            isEpisode -> buildString {
                append("S%02dE%02d".format(season, episode))
                if (!episodeTitle.isNullOrBlank()) append(" · ").append(episodeTitle)
            }
            year.isNotBlank() -> year
            else -> ""
        }
}

/**
 * Stable per-title id. Keyed on the media identity rather than the source URL so picking a
 * different source for an episode you already downloaded replaces it.
 */
fun downloadIdFor(mediaType: MediaType, mediaId: Int, season: Int?, episode: Int?): String =
    if (mediaType == MediaType.TV && season != null && episode != null) {
        "tv_${mediaId}_s${season}e$episode"
    } else {
        "${mediaType.name.lowercase()}_$mediaId"
    }
