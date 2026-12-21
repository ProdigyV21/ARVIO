package com.arflix.tv.data.download

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.worker.MediaDownloadWorker
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Entry point for offline viewing (sideload builds; the Play build has a no-op stub).
 *
 * Owns the on-disk layout, the persisted records ([OfflineDownloadStore]) and the WorkManager
 * jobs that do the transfers ([MediaDownloadWorker]). One unique work chain per download id, so
 * enqueueing the same episode twice replaces the in-flight job rather than racing it.
 */
@Singleton
class OfflineDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: OfflineDownloadStore
) {
    private val gson = Gson()

    val downloads: Flow<List<OfflineDownload>> = store.downloads

    /** Only entries whose file is actually on disk — this is what the offline UI shows. */
    val playableDownloads: Flow<List<OfflineDownload>> =
        store.downloads.map { list -> list.filter { it.isPlayable }.sortedByDescending { it.completedAtMs } }

    /**
     * Download root. Uses app-scoped external storage: no runtime permission, survives app
     * updates, and Android reclaims it automatically when the app is uninstalled.
     */
    fun downloadRoot(): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, DOWNLOAD_DIR).apply { mkdirs() }

    fun directoryFor(id: String): File = File(downloadRoot(), id).apply { mkdirs() }

    suspend fun get(id: String): OfflineDownload? = store.get(id)

    suspend fun snapshot(): List<OfflineDownload> = store.snapshot()

    /**
     * Queues [stream] for offline playback of [item] (optionally a specific episode).
     *
     * Returns null when the source is not a single direct video file: magnet/infoHash sources
     * have no fetchable body, and HLS/DASH playlists are not supported yet. The caller surfaces
     * that to the user.
     */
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
    ): OfflineDownload? {
        val url = stream.url?.trim().orEmpty()
        if (!isDownloadableUrl(url)) {
            Log.w(TAG, "Refusing to enqueue a source that is not a direct video file")
            return null
        }

        val id = downloadIdFor(item.mediaType, item.id, season, episode)
        // Replacing an existing entry: clear the old directory so a half-finished file from a
        // different source can never be mistaken for this one's partial download.
        val existing = store.get(id)
        if (existing != null && existing.remoteUrl != url) {
            directoryFor(id).deleteRecursively()
        }

        val record = OfflineDownload(
            id = id,
            mediaType = item.mediaType,
            mediaId = item.id,
            imdbId = imdbId?.takeIf { it.isNotBlank() } ?: existing?.imdbId,
            season = season,
            episode = episode,
            tmdbSeason = tmdbSeason,
            tmdbEpisode = tmdbEpisode,
            title = item.title,
            episodeTitle = episodeTitle,
            posterUrl = item.image.takeIf { it.isNotBlank() },
            backdropUrl = item.backdrop?.takeIf { it.isNotBlank() } ?: item.image.takeIf { it.isNotBlank() },
            logoUrl = logoUrl,
            overview = item.overview,
            year = item.year,
            sourceLabel = stream.addonName.ifBlank { stream.source },
            quality = stream.quality,
            addonId = stream.addonId,
            remoteUrl = url,
            streamJson = runCatching { gson.toJson(stream) }.getOrNull(),
            videoPath = null,
            subtitles = emptyList(),
            status = DownloadStatus.QUEUED,
            bytesDownloaded = 0L,
            totalBytes = stream.sizeBytes ?: 0L,
            errorMessage = null,
            createdAtMs = System.currentTimeMillis(),
            // Carry existing progress over so a downloaded copy resumes where the streamed one
            // left off.
            resumePositionMs = existing?.resumePositionMs ?: 0L
        )
        store.upsert(record)
        startWork(id, replace = true)
        return record
    }

    /** Re-runs a paused or failed download; the worker continues from the partial file. */
    suspend fun resume(id: String) {
        val record = store.get(id) ?: return
        if (record.status == DownloadStatus.COMPLETED) return
        store.update(id) { it.copy(status = DownloadStatus.QUEUED, errorMessage = null) }
        startWork(id, replace = true)
    }

    /** Stops the transfer but keeps the partial file so [resume] can continue from it. */
    suspend fun pause(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(id))
        store.update(id) { current ->
            if (current.status == DownloadStatus.COMPLETED) current
            else current.copy(status = DownloadStatus.PAUSED)
        }
    }

    /** Cancels the job, deletes every downloaded byte, and forgets the record. */
    suspend fun delete(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(id))
        runCatching { directoryFor(id).deleteRecursively() }
            .onFailure { Log.w(TAG, "Failed to delete files for $id: ${it.message}") }
        store.remove(id)
    }

    /** Persists the offline resume position written by the player. */
    suspend fun saveResumePosition(id: String, positionMs: Long, durationMs: Long) {
        store.update(id) { current ->
            current.copy(
                resumePositionMs = positionMs.coerceAtLeast(0L),
                durationMs = if (durationMs > 0L) durationMs else current.durationMs
            )
        }
    }

    /** Free space left on the volume downloads are written to. */
    fun freeBytes(): Long = runCatching { downloadRoot().usableSpace }.getOrDefault(0L)

    /**
     * Re-queues anything that was mid-flight when the process died. WorkManager normally handles
     * this, but a download killed by a force-stop leaves a DOWNLOADING record with no job.
     */
    suspend fun restoreInterrupted() {
        store.snapshot()
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .forEach { startWork(it.id, replace = false) }
    }

    private fun startWork(id: String, replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
            .setInputData(Data.Builder().putString(MediaDownloadWorker.KEY_DOWNLOAD_ID, id).build())
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(WORK_TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(id),
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    companion object {
        private const val TAG = "OfflineDownloads"
        private const val DOWNLOAD_DIR = "offline"
        const val WORK_TAG = "arvio_media_download"

        fun workName(id: String): String = "media_download_$id"

        /**
         * Only direct http(s) video files (MP4, MKV, ...) are downloadable. Magnet/infoHash
         * sources have no fetchable body, and HLS/DASH playlists are a list of segments rather
         * than one file, so both are refused up front. The worker re-checks the response's
         * Content-Type, since a plain-looking URL can still serve a playlist.
         */
        fun isDownloadableUrl(url: String?): Boolean {
            val trimmed = url?.trim().orEmpty()
            val isHttp = trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            return isHttp && !isStreamingPlaylistUrl(trimmed)
        }

        internal fun isStreamingPlaylistUrl(url: String): Boolean {
            val path = url.substringBefore('#').substringBefore('?').lowercase()
            return path.endsWith(".m3u8") || path.endsWith(".m3u") || path.endsWith(".mpd") ||
                path.endsWith(".ism/manifest") || path.endsWith("/manifest.mpd")
        }
    }
}
