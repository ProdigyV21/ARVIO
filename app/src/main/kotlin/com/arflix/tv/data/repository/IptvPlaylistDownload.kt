package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.appString
import com.arflix.tv.util.replaceLiteral
import com.google.gson.reflect.TypeToken
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private val HTML_STYLE_REGEX = Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE)
private val HTML_SCRIPT_REGEX = Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE)
private val HTML_TAG_REGEX = Regex("<[^>]+>")
private val CSS_BRACE_REGEX = Regex("\\{[^}]*\\}")

private fun IptvRepository.getEpgHttpCachePrefs() = context.getSharedPreferences("arvio_epg_http_cache", Context.MODE_PRIVATE)

internal fun IptvRepository.getEpgCachedEtag(url: String): String? {
    return getEpgHttpCachePrefs().getString("${url}_etag", null)
}

internal fun IptvRepository.getEpgCachedLastModified(url: String): String? {
    return getEpgHttpCachePrefs().getString("${url}_last_modified", null)
}

internal fun IptvRepository.saveEpgHttpCacheHeaders(url: String, etag: String?, lastModified: String?) {
    getEpgHttpCachePrefs().edit().apply {
        if (etag != null) putString("${url}_etag", etag) else remove("${url}_etag")
        if (lastModified != null) putString("${url}_last_modified", lastModified) else remove("${url}_last_modified")
        apply()
    }
}

/**
 * Loads [playlist] from its main URL and, when that fails or returns nothing, from
 * each backup URL in turn. Channels from a backup are stored with main-server URLs
 * (so ids, favorites and the cache stay the same) and playback is moved onto the
 * backup through [activeSourceUrls].
 */
internal suspend fun IptvRepository.fetchChannelsForPlaylistWithRetries(
    playlist: IptvPlaylistEntry,
    onProgress: (IptvLoadProgress) -> Unit
): List<IptvChannel> {
    if (playlist.importLiveTv == false) return emptyList()
    val candidates = IptvSourceFailover.candidates(playlist.m3uUrl, playlist.backupUrls)
    if (candidates.size < 2) return fetchChannelsFromSource(playlist, onProgress)
    var firstError: Throwable? = null
    candidates.forEachIndexed { index, url ->
        val source = if (index == 0) playlist else IptvSourceFailover.playlistOn(playlist, url)
        val result = runCatching { fetchChannelsFromSource(source, onProgress) }
        result.exceptionOrNull()?.let { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (firstError == null) firstError = error
        }
        val channels = result.getOrNull().orEmpty()
        if (channels.isNotEmpty()) {
            if (index == 0) {
                activeSourceUrls.remove(playlist.id)
                return channels
            }
            System.err.println("IptvRepository: playlist ${playlist.id} loaded from backup server ${index}")
            activeSourceUrls[playlist.id] = url
            return channels.map { channel -> channelOnMainServer(channel, candidates) }
        }
        if (index < candidates.lastIndex) {
            System.err.println("IptvRepository: playlist ${playlist.id} server ${index} failed; trying the next one")
        }
    }
    firstError?.let { throw it }
    return emptyList()
}

/** [channel] from a backup server, moved back onto the main server with the id that gives. */
private fun IptvRepository.channelOnMainServer(channel: IptvChannel, candidates: List<String>): IptvChannel {
    val mainUrl = IptvSourceFailover.rewrite(channel.streamUrl, candidates, candidates.first())
    if (mainUrl == null || mainUrl == channel.streamUrl) return channel
    val id = when {
        !channel.id.startsWith("m3u:") -> channel.id
        channel.id == buildChannelId(channel.streamUrl, channel.epgId) -> buildChannelId(mainUrl, channel.epgId)
        else -> repeatedChannelId(buildChannelId(mainUrl, channel.epgId), channel.group)
    }
    return channel.copy(id = id, streamUrl = mainUrl)
}

internal fun playlistForChannel(config: IptvConfig, channelId: String): IptvPlaylistEntry? {
    if (channelId.startsWith("stalker:")) return null
    val playlistId = channelId.substringBefore(':', missingDelimiterValue = "")
    if (playlistId.isBlank()) return null
    return config.playlists.firstOrNull { it.id == playlistId }
}

private suspend fun IptvRepository.fetchChannelsFromSource(
playlist: IptvPlaylistEntry,
onProgress: (IptvLoadProgress) -> Unit
): List<IptvChannel> {
if (playlist.importLiveTv == false) {
        return emptyList()
}
resolveXtreamCredentials(playlist)?.let { creds ->
    onProgress(IptvLoadProgress(context.appString(R.string.iptv_xtream_detected), 6))
    val apiResult = runCatching {
        withTimeoutOrNull(60_000L) {
            fetchXtreamLiveChannels(creds, onProgress)
        } ?: throw IllegalStateException(context.appString(R.string.iptv_xtream_timeout))
    }
    apiResult.exceptionOrNull()?.let { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
    }
    val providerOrdered = apiResult.getOrDefault(emptyList())
    if (providerOrdered.isNotEmpty()) {
        onProgress(
            IptvLoadProgress(
                context.appString(R.string.iptv_loaded_api, providerOrdered.size),
                95,
            )
        )
        return providerOrdered
    }
    apiResult.exceptionOrNull()?.let { error ->
        System.err.println("IptvRepository: Xtream catalog unavailable; falling back to M3U: ${error.message}")
    }
}
return fetchAndParseM3uWithRetries(playlist.m3uUrl, onProgress, playlist.epgEnabled != false)
}

private suspend fun IptvRepository.fetchAndParseM3uWithRetries(
    url: String,
    onProgress: (IptvLoadProgress) -> Unit,
    discoverGuide: Boolean = true
): List<IptvChannel> {
    val normalizedUrl = normalizeStoredIptvUrl(url)
    var lastError: Throwable? = null
    val maxAttempts = 2
    repeat(maxAttempts) { attempt ->
        onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_connecting, attempt + 1, maxAttempts), 5))
        runCatching {
            withTimeoutOrNull(90_000L) {
                fetchAndParseM3uOnce(normalizedUrl, onProgress, discoverGuide = discoverGuide)
            } ?: throw IllegalStateException(context.appString(R.string.iptv_playlist_timeout))
        }.onSuccess { channels ->
            if (channels.isNotEmpty()) return channels
            lastError = IllegalStateException(context.appString(R.string.iptv_no_channels))
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            lastError = error
        }

        if (attempt < maxAttempts - 1) {
            val backoffMs = (1_000L * (attempt + 1)).coerceAtMost(2_000L)
            onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_retrying, backoffMs / 1000), 5))
            delay(backoffMs)
        }
    }
    throw (lastError ?: IllegalStateException(context.appString(R.string.iptv_failed_load_m3u)))
}

private suspend fun IptvRepository.fetchXtreamLiveChannels(
    creds: XtreamCredentials,
    onProgress: (IptvLoadProgress) -> Unit
): List<IptvChannel> {
    val categoriesUrl = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_live_categories"
    val streamsUrl = "${creds.baseUrl}/player_api.php?username=${creds.username}&password=${creds.password}&action=get_live_streams"

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_categories), 10))
    val categories: List<XtreamLiveCategory> =
        requestJson(
            categoriesUrl,
            TypeToken.getParameterized(List::class.java, XtreamLiveCategory::class.java).type,
            client = iptvCatalogHttpClient
        ) ?: emptyList()
    val categoryMap = LinkedHashMap<String, String>(categories.size)
    val categoryOrder = ArrayList<String>(categories.size)
    categories.forEach { category ->
        val categoryId = category.categoryId.orEmpty().trim()
        if (categoryId.isBlank() || categoryId in categoryMap) return@forEach
        categoryMap[categoryId] = category.categoryName?.trim().orEmpty().ifBlank { "Uncategorized" }
        categoryOrder += categoryId
    }

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_live), 35))
    val streams: List<XtreamLiveStream> =
        requestJson(
            streamsUrl,
            TypeToken.getParameterized(List::class.java, XtreamLiveStream::class.java).type,
            client = iptvCatalogHttpClient
        ) ?: emptyList()
    if (streams.isEmpty()) return emptyList()

    val total = streams.size.coerceAtLeast(1)
    val categorizedChannels = streams.mapIndexedNotNull { index, stream ->
        if (index % 500 == 0) {
            val pct = (35 + ((index.toLong() * 55L) / total.toLong())).toInt().coerceIn(35, 90)
            onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_streams, index, total), pct))
        }

        val streamId = stream.streamId ?: return@mapIndexedNotNull null
        val name = stream.name?.trim().orEmpty().ifBlank { return@mapIndexedNotNull null }
        val categoryId = stream.categoryId.orEmpty().trim()
        val group = categoryMap[categoryId].orEmpty().ifBlank { "Uncategorized" }
        val streamUrl = buildXtreamLiveStreamUrl(
            creds.baseUrl, creds.username, creds.password, streamId, stream.containerExtension,
        )

        categoryId to IptvChannel(
            id = "xtream:$streamId",
            name = name,
            streamUrl = streamUrl,
            group = group,
            logo = stream.streamIcon?.takeIf { it.isNotBlank() },
            epgId = stream.epgChannelId?.trim()?.takeIf { it.isNotBlank() },
            rawTitle = name,
            xtreamStreamId = streamId,
            providerChannelNumber = stream.providerNumber?.trim()?.takeIf { it.isNotBlank() },
            catchupDays = (stream.tvArchiveDuration ?: stream.tvArchive ?: 0).coerceAtLeast(0),
            catchupType = if ((stream.tvArchive ?: 0) > 0 || (stream.tvArchiveDuration ?: 0) > 0) "xtream" else null
        )
    }
    return orderXtreamChannelsByProviderCategories(categoryOrder, categorizedChannels)
}

internal suspend fun <T> IptvRepository.requestJson(
    url: String,
    type: Type,
    client: OkHttpClient = iptvHttpClient,
    parser: ((java.io.Reader) -> T)? = null,
): T? = if (client === xtreamGuideHttpClient || client === xtreamCatchupGuideHttpClient) {
    guideRequestBudget.request(url) { requestJsonUnbudgeted<T>(url, type, client, guideRequest = true, parser = parser) }
} else {
    requestJsonUnbudgeted(url, type, client, parser = parser)
}

/**
 * An Xtream catalog list (VOD, series, categories). Panels send a JSON array,
 * but some send an object keyed by index (`{"0": {...}, "1": {...}}`), and one
 * malformed entry must only drop that entry, not the provider's whole library.
 */
internal suspend fun <T> IptvRepository.requestXtreamList(
    url: String,
    itemClass: Class<T>,
    client: OkHttpClient = iptvHttpClient,
): List<T>? = requestJson(
    url,
    TypeToken.getParameterized(List::class.java, itemClass).type,
    client,
    parser = { reader -> readLenientXtreamList(gson, reader, itemClass) },
)

private suspend fun <T> IptvRepository.requestJsonUnbudgeted(
    url: String,
    type: Type,
    client: OkHttpClient,
    guideRequest: Boolean = false,
    parser: ((java.io.Reader) -> T)? = null,
): T? = suspendCancellableCoroutine { continuation ->
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", OkHttpProvider.userAgentOr(IPTV_USER_AGENT))
        .header("Accept", "application/json,*/*")
        .get()
        .build()

    val call = client.newCall(request)

    continuation.invokeOnCancellation {
        call.cancel()
    }

    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resume(null)
        }

        override fun onResponse(call: Call, response: Response) {
            if (!continuation.isActive) {
                response.close()
                return
            }
            response.use {
                if (guideRequest) {
                    guideRequestBudget.onResponse(url, it.code, it.header("Retry-After")?.toLongOrNull())
                }
                if (!it.isSuccessful) {
                    continuation.resume(null)
                    return
                }
                val responseBody = it.body
                if (responseBody == null) {
                    continuation.resume(null)
                    return
                }
                try {
                    responseBody.charStream().use { reader ->
                        val result = if (parser != null) parser(reader) else gson.fromJson<T>(reader, type)
                        if (continuation.isActive) continuation.resume(result)
                    }
                } catch (error: Throwable) {
                    System.err.println("IptvRepository: JSON request failed for ${redactIptvUrl(url)}: ${error.message}")
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    })
}

/** The address answered, but with a web page or an error message instead of a playlist. */
internal class IptvNotAPlaylistException(message: String) : IllegalStateException(message)

/** The address answered with an HTTP error instead of a playlist. */
internal class IptvPlaylistStatusException(val status: Int, message: String) : IllegalStateException(message)

internal fun IptvRepository.fetchAndParseM3uOnce(
    url: String,
    onProgress: (IptvLoadProgress) -> Unit,
    client: OkHttpClient = iptvHttpClient,
    discoverGuide: Boolean = true,
): List<IptvChannel> {
    val startedAt = System.currentTimeMillis()
    // The in-memory channel list may be capped. Until a complete per-playlist
    // cache owns its validators, refreshes must request the full response.
    val request = Request.Builder()
        .url(validatedIptvHttpUrl(url, "IPTV playlist URL"))
        .header("User-Agent", OkHttpProvider.userAgentOr(IPTV_USER_AGENT))
        .header("Accept", "*/*")
        .get()
        .build()
    client.newCall(request).execute().use { response ->
        if (response.code == 304) {
            throw IOException("Playlist returned HTTP 304 without a complete cached response")
        }
        val raw = response.body?.byteStream() ?: throw IllegalStateException(context.appString(R.string.iptv_m3u_empty))
        val contentLength = response.body?.contentLength()?.takeIf { it > 0L }
        val progressStream = ProgressInputStream(raw) { bytesRead ->
            if (contentLength != null) {
                val pct = ((bytesRead * 70L) / contentLength).toInt().coerceIn(8, 74)
                onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_download_percent, pct), pct))
            } else {
                onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_download), 15))
            }
        }
        val stream = BufferedInputStream(prepareInputStream(progressStream, url), 256 * 1024)
        if (!response.isSuccessful && !looksLikeM3u(stream)) {
            val rawPreview = response.peekBody(512).string().replace('\n', ' ').trim()
            // Strip HTML tags and CSS to produce a clean error message
            val cleanPreview = rawPreview
                .replaceLiteral(HTML_STYLE_REGEX, "")
                .replaceLiteral(HTML_SCRIPT_REGEX, "")
                .replaceLiteral(HTML_TAG_REGEX, " ")
                .replaceLiteral(CSS_BRACE_REGEX, "")
                .replaceLiteral(MULTI_SPACE_REGEX, " ")
                .trim()
                .take(150)
            val detail = when {
                response.code == 403 -> context.appString(R.string.iptv_err_denied)
                response.code == 404 -> context.appString(R.string.iptv_err_missing)
                response.code in 500..599 -> context.appString(R.string.iptv_err_server, response.code)
                cleanPreview.isBlank() -> "HTTP ${response.code}"
                else -> cleanPreview
            }
            throw IptvPlaylistStatusException(response.code, context.appString(R.string.iptv_m3u_failed, response.code) + " " + detail)
        }
        if (looksLikeWebPage(stream)) {
            throw IptvNotAPlaylistException(context.appString(R.string.iptv_no_channels))
        }
        onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_channels), 78))
        val channels = parseM3u(stream, onProgress, discoverGuide)
        System.err.println(
            "[IPTV-Timing] playlist fetch+parse channels=${channels.size} " +
                "in ${System.currentTimeMillis() - startedAt}ms"
        )
        return channels
    }
}

/** Unpacks gzip (.gz) and XZ (.xz) playlists and guides; plain files pass through. */
internal fun prepareInputStream(source: InputStream, url: String): InputStream =
    com.arflix.tv.data.iptv.CompressedGuideStream.open(BufferedInputStream(source), url)

private fun looksLikeM3u(source: InputStream): Boolean {
    source.mark(1024)
    val bytes = ByteArray(1024)
    val read = source.read(bytes)
    source.reset()
    if (read <= 0) return false
    val text = String(bytes, 0, read, StandardCharsets.UTF_8).removePrefix("\uFEFF").trimStart()
    return text.startsWith("#EXTM3U", ignoreCase = true)
}

internal fun looksLikeXmlTv(source: InputStream): Boolean {
    source.mark(2048)
    val bytes = ByteArray(2048)
    val read = source.read(bytes)
    source.reset()
    if (read <= 0) return false
    val text = String(bytes, 0, read, StandardCharsets.UTF_8).trimStart()
    return text.startsWith("<?xml", ignoreCase = true) || text.startsWith("<tv", ignoreCase = true)
}

private class ProgressInputStream(
    source: InputStream,
    private val onBytesRead: (Long) -> Unit
) : FilterInputStream(source) {
    private var totalRead: Long = 0L
    private var lastEmit: Long = 0L
    private val emitStepBytes = 8L * 1024L * 1024L

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) trackRead(1)
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = super.read(b, off, len)
        if (read > 0) trackRead(read.toLong())
        return read
    }

    private fun trackRead(bytes: Long) {
        totalRead += bytes
        if (totalRead - lastEmit >= emitStepBytes) {
            lastEmit = totalRead
            onBytesRead(totalRead)
        }
    }
}

const internal val IPTV_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
