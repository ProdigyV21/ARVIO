package com.arflix.tv.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.Preferences
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.arflix.tv.R
import com.arflix.tv.data.download.DownloadStatus
import com.arflix.tv.data.download.OfflineDownload
import com.arflix.tv.data.download.OfflineDownloadManager
import com.arflix.tv.data.download.OfflineDownloadStore
import com.arflix.tv.data.download.OfflineSubtitle
import com.arflix.tv.data.download.formatDownloadBytes
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.StreamRepository
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.ui.screens.player.safePlaybackHeaders
import com.arflix.tv.ui.screens.player.subtitles.SubtitleSyncMatcher
import com.arflix.tv.util.appLocale
import com.arflix.tv.util.normalizeLanguageCode
import com.arflix.tv.util.resolveAppLanguage
import com.arflix.tv.util.settingsDataStore
import com.google.gson.Gson
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile

/**
 * Transfers one [OfflineDownload] to local storage (offline viewing, sideload builds only).
 *
 * Resumable by design: the body is written to a `.part` file and re-runs continue with a
 * `Range: bytes=<have>-` request, so a paused/interrupted download never restarts from zero.
 * Subtitles are fetched first (they are tiny) so an interrupted video still leaves usable
 * sidecars behind.
 */
@HiltWorker
class MediaDownloadWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val store: OfflineDownloadStore,
    private val downloadManager: OfflineDownloadManager,
    private val streamRepository: StreamRepository,
    private val profileManager: ProfileManager
) : CoroutineWorker(context, workerParams) {

    private val gson = Gson()

    /**
     * [context] is the application context, which keeps the system language; notifications and
     * error text use the app's own (profile) language instead, like the rest of the UI.
     */
    private var text: Context = context

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.failure()
        text = appLanguageContext()
        val record = store.get(id) ?: run {
            Log.i(TAG, "Download $id no longer exists; nothing to do")
            return@withContext Result.success()
        }
        if (record.status == DownloadStatus.COMPLETED && record.isPlayable) {
            return@withContext Result.success()
        }

        setForegroundSafely(record, 0f)
        store.update(id) { it.copy(status = DownloadStatus.DOWNLOADING, errorMessage = null) }

        try {
            val stream = record.streamJson?.let {
                runCatching { gson.fromJson(it, StreamSource::class.java) }.getOrNull()
            }
            // Resolved links can expire; re-resolve so a download queued yesterday still works today.
            val resolved = stream?.let {
                runCatching { streamRepository.resolveStreamForPlayback(it) }.getOrNull()
            }
            val url = resolved?.url?.takeIf { it.isNotBlank() } ?: record.remoteUrl

            val dir = downloadManager.directoryFor(id)
            val subtitles = downloadSubtitles(record, resolved ?: stream, dir)
            if (subtitles.isNotEmpty()) {
                store.update(id) { it.copy(subtitles = subtitles) }
            }
            val poster = downloadArtwork(record.posterUrl, dir, "poster")
            val backdrop = downloadArtwork(record.backdropUrl, dir, "backdrop")
            if (poster != null || backdrop != null) {
                store.update(id) { it.copy(localPosterPath = poster, localBackdropPath = backdrop) }
            }

            val target = File(dir, "video.${extensionFor(url, resolved ?: stream)}")
            val partial = File(dir, PARTIAL_NAME)
            val headers = (resolved ?: stream)?.behaviorHints?.proxyHeaders?.request.orEmpty().safePlaybackHeaders()
            val totalBytes = downloadVideo(record, url, headers, partial, target, stream?.sizeBytes ?: 0L)

            store.update(id) { current ->
                current.copy(
                    status = DownloadStatus.COMPLETED,
                    videoPath = target.absolutePath,
                    bytesDownloaded = totalBytes,
                    totalBytes = totalBytes,
                    completedAtMs = System.currentTimeMillis(),
                    errorMessage = null
                )
            }
            notifyComplete(record)
            Result.success()
        } catch (e: NotRetryableException) {
            // Not retryable: the same source serves the same playlist next time, and a file that
            // does not fit will not fit on a retry either.
            store.update(id) { current ->
                current.copy(status = DownloadStatus.FAILED, errorMessage = e.message)
            }
            runCatching { downloadManager.directoryFor(id).resolve(PARTIAL_NAME).delete() }
            Result.failure()
        } catch (e: Exception) {
            if (isStopped) {
                // Cancelled (user paused, or WorkManager pulled the job). Keep the partial file
                // and leave it resumable instead of reporting a failure.
                store.update(id) { current ->
                    if (current.status == DownloadStatus.COMPLETED) current
                    else current.copy(status = DownloadStatus.PAUSED)
                }
                return@withContext Result.retry()
            }
            Log.e(TAG, "Download $id failed: ${e.message}", e)
            store.update(id) { current ->
                current.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message ?: "Download failed"
                )
            }
            // Bounded retries: WorkManager backs off, then gives up and leaves the record FAILED
            // with a Retry action in the Downloads screen.
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    // ---------------------------------------------------------------- video

    /**
     * Streams the body to [partial], resuming from whatever is already there, then renames it to
     * [target]. Returns the final byte count. [announcedBytes] is the size the source listed (0
     * when it listed none), used to spot a placeholder sent in place of the video.
     */
    private suspend fun downloadVideo(
        record: OfflineDownload,
        url: String,
        headers: Map<String, String>,
        partial: File,
        target: File,
        announcedBytes: Long
    ): Long {
        var have = if (partial.exists()) partial.length() else 0L
        val requestBuilder = Request.Builder().url(url)
        // The same headers the player sends: some sources refuse a request without their own
        // Referer or User-Agent. Identity keeps the byte counts those of the file itself.
        headers.forEach { (name, value) -> requestBuilder.header(name, value) }
        requestBuilder.header("Accept-Encoding", "identity")
        if (have > 0L) requestBuilder.header("Range", "bytes=$have-")

        val response = OkHttpProvider.playbackClient.newCall(requestBuilder.build()).execute()
        response.use { resp ->
            if (!resp.isSuccessful) {
                // Nothing left after the partial file (or it is longer than the source): drop it,
                // so the retry starts over instead of getting the same answer every time.
                if (resp.code == 416 && have > 0L) partial.delete()
                throw IllegalStateException("HTTP ${resp.code} from source")
            }
            // Direct files only: a playlist (HLS/DASH) or a web page would be saved as a few KB
            // of text that never plays. Refuse it with a reason the Downloads screen can show.
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.startsWith("text/") ||
                contentType.contains("mpegurl") ||
                contentType.contains("dash+xml") ||
                OfflineDownloadManager.isStreamingPlaylistUrl(resp.request.url.toString())
            ) {
                throw NotRetryableException(text.getString(R.string.downloads_error_not_direct_file))
            }
            // Server ignored the Range header — start over rather than appending to a stale
            // prefix, which would silently corrupt the file.
            if (have > 0L && resp.code != 206) {
                partial.delete()
                have = 0L
            }
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val remaining = body.contentLength().takeIf { it > 0L } ?: 0L
            val total = if (remaining > 0L) have + remaining else record.totalBytes
            // A host that does not have the file ready yet may answer with a short clip ("still
            // downloading") as a normal video. Saving that would list a few KB as ready to watch.
            if (remaining > 0L && isPlaceholderSize(total, announcedBytes)) {
                throw NotRetryableException(text.getString(R.string.downloads_error_placeholder))
            }
            // Refuse up front rather than fill the phone to zero and fail with ENOSPC (which
            // would then retry, and leave the storage full). A reserve stays free for the system.
            val free = partial.parentFile?.usableSpace ?: Long.MAX_VALUE
            if (remaining > 0L && remaining > free - STORAGE_RESERVE_BYTES) {
                throw NotRetryableException(
                    text.getString(
                        R.string.downloads_error_no_space,
                        formatDownloadBytes(total),
                        formatDownloadBytes(free)
                    )
                )
            }

            store.update(record.id) { it.copy(totalBytes = total, bytesDownloaded = have) }

            RandomAccessFile(partial, "rw").use { out ->
                out.seek(have)
                val buffer = ByteArray(BUFFER_BYTES)
                var written = have
                var lastPublishMs = 0L
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (isStopped) throw kotlinx.coroutines.CancellationException("stopped")
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        written += read

                        val now = System.currentTimeMillis()
                        if (now - lastPublishMs >= PROGRESS_INTERVAL_MS) {
                            lastPublishMs = now
                            val snapshot = written
                            store.update(record.id) { it.copy(bytesDownloaded = snapshot) }
                            setForegroundSafely(
                                record,
                                if (total > 0L) snapshot.toFloat() / total else 0f
                            )
                        }
                    }
                }
                // Same check when the server sent no length up front.
                if (isPlaceholderSize(written, announcedBytes)) {
                    throw NotRetryableException(text.getString(R.string.downloads_error_placeholder))
                }
                if (target.exists()) target.delete()
                if (!partial.renameTo(target)) {
                    throw IllegalStateException("Could not finalize downloaded file")
                }
                return written
            }
        }
    }

    // ------------------------------------------------------------ subtitles

    /**
     * Downloads the user's preferred (and secondary) subtitle languages to sidecar files next to
     * the video. Sources are the addon's own attached subtitles plus a normal subtitle-addon
     * lookup, exactly as the player would do at playback time.
     */
    private suspend fun downloadSubtitles(
        record: OfflineDownload,
        stream: StreamSource?,
        dir: File
    ): List<OfflineSubtitle> {
        val prefs = runCatching { context.settingsDataStore.data.first() }.getOrNull()
        val wanted = listOfNotNull(
            prefs?.get(profileKey("default_subtitle")),
            prefs?.get(profileKey("secondary_subtitle"))
        )
            .filterNot { isDisabledSubtitlePreference(it) }
            .map { normalizeLanguageCode(it) }
            .filter { it.isNotBlank() }
            .distinct()
        if (wanted.isEmpty()) return emptyList()

        val fromAddons = if (!record.imdbId.isNullOrBlank()) {
            runCatching {
                streamRepository.fetchSubtitlesForSelectedStream(
                    mediaType = record.mediaType,
                    imdbId = record.imdbId,
                    season = record.tmdbSeason ?: record.season,
                    episode = record.tmdbEpisode ?: record.episode,
                    stream = stream,
                    softDeadlineMs = SUBTITLE_DEADLINE_MS
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val candidates = (stream?.subtitles.orEmpty() + fromAddons)
            .filter { !it.isEmbedded && !it.isBitmap && it.url.isNotBlank() }
            .filter { normalizeLanguageCode(it.lang) in wanted }
            .distinctBy { "${it.provider}|${it.id}|${it.lang}" }

        // Keep a handful per language: the "best" one is subjective, and having alternatives
        // offline is the whole point when there is no network to fetch another.
        val selected = wanted.flatMap { lang ->
            candidates.filter { normalizeLanguageCode(it.lang) == lang }.take(MAX_SUBS_PER_LANG)
        }

        return selected.mapIndexedNotNull { index, subtitle ->
            currentCoroutineContext().ensureActive()
            writeSubtitle(subtitle, dir, index)
        }
    }

    /** Fetches, normalises (UTF-8 / gunzipped) and stores one subtitle as a sidecar file. */
    private suspend fun writeSubtitle(subtitle: Subtitle, dir: File, index: Int): OfflineSubtitle? {
        val text = SubtitleSyncMatcher.loadRaw(subtitle.url)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val extension = if (text.trimStart().startsWith("WEBVTT")) "vtt" else "srt"
            val lang = normalizeLanguageCode(subtitle.lang).ifBlank { "und" }
            val file = File(dir, "sub_${index}_$lang.$extension")
            file.writeText(text)
            OfflineSubtitle(
                id = "${subtitle.provider}|${subtitle.id}",
                lang = subtitle.lang,
                label = subtitle.label,
                path = file.absolutePath,
                provider = subtitle.provider
            )
        }.getOrNull()
    }

    // ------------------------------------------------------------- artwork

    /**
     * Copies a poster/backdrop next to the video so the offline library still has cover art with
     * no network. Failure is silent — missing artwork must never fail a download.
     */
    private fun downloadArtwork(url: String?, dir: File, name: String): String? {
        if (url.isNullOrBlank() || !url.startsWith("http", ignoreCase = true)) return null
        return runCatching {
            val target = File(dir, "$name.jpg")
            if (target.exists() && target.length() > 0L) return target.absolutePath
            OkHttpProvider.client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                val body = resp.body
                if (!resp.isSuccessful || body == null) return null
                target.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            target.absolutePath
        }.getOrNull()
    }

    // --------------------------------------------------------- notification

    private suspend fun setForegroundSafely(record: OfflineDownload, progress: Float) {
        // POST_NOTIFICATIONS may be denied on Android 13+; the transfer should continue either
        // way, so a rejected foreground promotion is not fatal.
        runCatching { setForeground(buildForegroundInfo(record, progress)) }
            .onFailure { Log.w(TAG, "Foreground promotion failed: ${it.message}") }
    }

    private fun buildForegroundInfo(record: OfflineDownload, progress: Float): ForegroundInfo {
        ensureChannel()
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(record.title)
            .setContentText(
                text.getString(R.string.downloads_notification_progress, percent)
            )
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, progress <= 0f)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(record.id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(record.id.hashCode(), notification)
        }
    }

    private fun notifyComplete(record: OfflineDownload) {
        runCatching {
            ensureChannel()
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(record.title)
                .setContentText(text.getString(R.string.downloads_notification_complete))
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setAutoCancel(true)
                .build()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(record.id.hashCode(), notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                text.getString(R.string.downloads_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    // ---------------------------------------------------------------- utils

    private suspend fun appLanguageContext(): Context = runCatching {
        val prefs = context.settingsDataStore.data.first()
        val language = resolveAppLanguage(prefs, profileManager.getProfileIdSync())
        val config = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(appLocale(language))
        }
        context.createConfigurationContext(config)
    }.getOrNull() ?: context

    private fun profileKey(name: String): Preferences.Key<String> = profileManager.profileStringKey(name)

    /** Same "no subtitles" spellings the player treats as off. */
    private fun isDisabledSubtitlePreference(value: String?): Boolean {
        val normalized = value?.trim()?.lowercase().orEmpty()
        return normalized.isBlank() || normalized in setOf("off", "none", "no subtitles", "disabled", "disable")
    }

    /**
     * A failure that the same source will repeat (a playlist instead of one video file, or a
     * file larger than the free space). Its message is shown in the Downloads screen.
     */
    private class NotRetryableException(message: String) : IllegalStateException(message)

    /**
     * True when [bytes] cannot be the video: smaller than any real episode or film, and (when the
     * source announced a size) far below it. Both must hold, because some addons list a whole
     * season pack's size for one episode, and a real episode must not be refused for that.
     */
    private fun isPlaceholderSize(bytes: Long, announcedBytes: Long): Boolean =
        bytes < PLACEHOLDER_MAX_BYTES && (announcedBytes <= 0L || bytes < announcedBytes / 2)

    /**
     * Best-effort container extension. ExoPlayer sniffs the container anyway, but a sensible
     * name keeps the files recognisable when the user browses the folder.
     */
    private fun extensionFor(url: String, stream: StreamSource?): String {
        val filename = stream?.behaviorHints?.filename?.substringAfterLast('.', "").orEmpty()
        if (filename.length in 2..4 && filename.all { it.isLetterOrDigit() }) return filename.lowercase()
        val fromUrl = url.substringBefore('?').substringAfterLast('.', "")
        if (fromUrl.length in 2..4 && fromUrl.all { it.isLetterOrDigit() }) return fromUrl.lowercase()
        return "mkv"
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"

        private const val TAG = "OfflineDownloads"
        private const val CHANNEL_ID = "arvio_downloads"
        private const val PARTIAL_NAME = "video.part"
        private const val BUFFER_BYTES = 128 * 1024
        private const val PROGRESS_INTERVAL_MS = 1_000L
        private const val SUBTITLE_DEADLINE_MS = 15_000L
        private const val MAX_SUBS_PER_LANG = 3
        private const val MAX_ATTEMPTS = 3
        private const val STORAGE_RESERVE_BYTES = 500L * 1024 * 1024
        private const val PLACEHOLDER_MAX_BYTES = 20L * 1024 * 1024
    }
}
