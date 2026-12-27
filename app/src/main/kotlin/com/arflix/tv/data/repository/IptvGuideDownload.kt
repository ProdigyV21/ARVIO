package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.repository.IptvRepository.EpgNotModifiedException
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.appString
import com.google.gson.reflect.TypeToken
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Request

internal data class ScopedEpgCandidate(
    val url: String,
    val playlistId: String? = null,
    val providerFallback: Boolean = false,
    /** A public guide ([AddonGuideRegions]) that only serves add-on channels of this guide file. */
    val addonGuide: String? = null,
) {
    val attemptKey: String? get() = addonGuide?.let { "addon-guide:$it" } ?: playlistId
}

internal fun IptvRepository.resolveScopedEpgCandidates(config: IptvConfig): List<ScopedEpgCandidate> {
    restoreDiscoveredEpgUrlsFromCache(config)
    val allLists = activePlaylists(config).filter { it.importLiveTv != false && it.epgEnabled != false }
    return buildList {
        allLists.forEach { list ->
            list.allEpgUrls().forEach { add(ScopedEpgCandidate(it, list.id)) }
            val creds = resolveXtreamCredentials(list)
            if (creds != null) {
                add(ScopedEpgCandidate("${creds.baseUrl}/xmltv.php?username=${creds.username}&password=${creds.password}", list.id, providerFallback = true))
                add(ScopedEpgCandidate("${creds.baseUrl}/get.php?username=${creds.username}&password=${creds.password}&type=xmltv", list.id, providerFallback = true))
                add(ScopedEpgCandidate("${creds.baseUrl}/get.php?username=${creds.username}&password=${creds.password}&type=xml", list.id, providerFallback = true))
                add(ScopedEpgCandidate("${creds.baseUrl}/xmltv.php", list.id, providerFallback = true))
                add(ScopedEpgCandidate("${creds.baseUrl}/get.php?username=${creds.username}&password=${creds.password}", list.id, providerFallback = true))
            }
        }
        if (allLists.isNotEmpty()) discoveredM3uEpgUrls.forEach { add(ScopedEpgCandidate(it)) }
        // Last, so the user's own guides keep the add-on channels they already match.
        if (AddonGuidePrefs.isEnabled(context)) {
            addonGuideFiles().forEach { add(ScopedEpgCandidate(AddonGuideRegions.url(it), addonGuide = it)) }
        }
    }
        .filter { it.url.isNotBlank() }
        .distinctBy { "${it.playlistId.orEmpty()}|${it.url}" }
}

internal fun IptvRepository.channelsForScopedEpgCandidate(
    candidate: ScopedEpgCandidate,
    channels: List<IptvChannel>,
    config: IptvConfig
): List<IptvChannel> {
    candidate.addonGuide?.let { guide ->
        val fallback = AddonGuideRegions.deviceGuide()
        return channels.filter { channel ->
            AddonLiveChannels.isAddonChannelId(channel.id) &&
                AddonGuideRegions.guideFor(channel.name, channel.group, fallback) == guide
        }
    }
    val playlistId = candidate.playlistId?.trim().orEmpty()
    val prefix = "$playlistId:"
    // Add-on channels bring no guide of their own: every guide may match them by name.
    return channels.filter { channel -> isGuideAllowed(config, channel) &&
        (playlistId.isBlank() || channel.id.startsWith(prefix) || AddonLiveChannels.isAddonChannelId(channel.id)) }
}

internal fun IptvRepository.isGuideAllowed(config: IptvConfig, channel: IptvChannel): Boolean {
    val playlist = config.playlists.firstOrNull { channel.id.startsWith("${it.id}:") }
    return playlist?.let { it.enabled && it.importLiveTv != false && it.epgEnabled != false }
        ?: !channel.id.startsWith("partner-")
}

internal fun IptvRepository.groupXtreamChannelsByCredentials(
    config: IptvConfig,
    channels: List<IptvChannel>
): LinkedHashMap<XtreamCredentials, MutableList<IptvChannel>> {
    val activePlaylistById = activePlaylists(config).associateBy { it.id }
    val legacyCreds by lazy { resolveXtreamCredentials(config) }
    val playlistCredentials = HashMap<String, XtreamCredentials?>()
    val result = LinkedHashMap<XtreamCredentials, MutableList<IptvChannel>>()
    channels.forEach { channel ->
        if (!isGuideAllowed(config, channel)) return@forEach
        if (resolveXtreamStreamId(channel) == null) return@forEach
        val playlistId = channel.id.substringBefore(':', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
        val playlistCreds = playlistId?.let { id ->
            if (id !in playlistCredentials) playlistCredentials[id] = activePlaylistById[id]?.let { resolveXtreamCredentials(it) }
            playlistCredentials[id]
        }
        // Do not borrow credentials from an unrelated enabled playlist for a plain M3U row.
        val creds = playlistCreds ?: resolveXtreamCredentials(channel.streamUrl)
            ?: channel.id.takeIf { it.startsWith("xtream:") }?.let { legacyCreds } ?: return@forEach
        result.getOrPut(creds) { mutableListOf() }.add(channel)
    }
    return result
}

internal fun IptvRepository.resolveXtreamCredentials(config: IptvConfig): XtreamCredentials? {
    activePlaylists(config).forEach { playlist ->
        resolveXtreamCredentials(playlist)?.let { return it }
    }
    resolveXtreamCredentials(config.epgUrl)?.let { return it }
    resolveXtreamCredentials(config.m3uUrl)?.let { return it }
    return null
}

internal suspend fun IptvRepository.discoverEmbeddedEpgSourcesIfNeeded(playlists: List<IptvPlaylistEntry>) {
    if (discoveredM3uEpgUrls.isNotEmpty()) return
    val candidates = playlists.filter { playlist ->
        playlist.importLiveTv != false && playlist.epgEnabled != false && playlist.m3uUrl.isNotBlank() &&
            playlist.allEpgUrls().isEmpty() &&
            resolveXtreamCredentials(playlist) == null &&
            playlist.m3uUrl !in embeddedEpgHeadersRead
    }
    if (candidates.isEmpty()) return

    coroutineScope {
        candidates.map { playlist ->
            async(Dispatchers.IO) {
                discoverM3uHeaderEpgUrls(playlist.m3uUrl)
                    // A header that was read (with or without a guide) is not read again
                    // this session; a failed request is retried on the next guide request.
                    ?.also { embeddedEpgHeadersRead.add(playlist.m3uUrl) }
                    .orEmpty()
            }
        }.awaitAll()
    }
        .flatten()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .forEach { discoveredM3uEpgUrls.add(it) }
}

/** The guide addresses named in a playlist's `#EXTM3U` line, or null when it could not be read. */
internal fun IptvRepository.discoverM3uHeaderEpgUrls(m3uUrl: String): List<String>? {
    return runCatching {
        val request = Request.Builder()
            .url(validatedIptvHttpUrl(m3uUrl, "IPTV playlist URL"))
            .build()
        iptvCatalogHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                repeat(32) {
                    val line = reader.readLine() ?: return@use emptyList()
                    val trimmed = line.trim()
                    if (trimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                        return@use extractM3uDeclaredEpgUrls(trimmed)
                    }
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        return@use emptyList()
                    }
                }
                emptyList()
            }
        }
    }.getOrNull()
}

/**
 * Brings back the guide addresses a playlist declared in its header, saved with the guide
 * cache. Startup paths that read channels from the SQLite store never parse the playlist,
 * so without this the address stayed unknown and the guide never loaded. Runs once per
 * playlist source; the file is streamed so a large stored guide is skipped, not parsed.
 */
internal fun IptvRepository.restoreDiscoveredEpgUrlsFromCache(config: IptvConfig) {
    if (discoveredM3uEpgUrls.isNotEmpty()) return
    val sourceKey = buildSourceSignature(config)
    if (discoveredEpgUrlsRestoredFor == sourceKey) return
    discoveredEpgUrlsRestoredFor = sourceKey
    runCatching {
        val file = cacheFile()
        if (!file.exists() || file.length() > MAX_IPTV_CACHE_BYTES * 2) return
        var urls: List<String> = emptyList()
        var configSignature = ""
        var sourceSignature = ""
        cacheJsonReader(file).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "configSignature" -> configSignature = reader.nextString().orEmpty()
                    "sourceSignature" -> sourceSignature = reader.nextString().orEmpty()
                    "discoveredEpgUrls" -> {
                        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                        urls = gson.fromJson<List<String>>(reader, type).orEmpty()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        if (isValidCacheSignature(config, configSignature, sourceSignature)) {
            rememberDiscoveredEpgUrls(urls)
        }
    }
}

internal fun IptvRepository.fetchAndParseEpg(
    url: String,
    channels: List<IptvChannel>,
    // The channels the caller actually needs; a wider [channels] set is parsed as a bonus.
    notModifiedCheckChannels: List<IptvChannel> = channels,
    checkActive: () -> Unit = {},
): Map<String, IptvNowNext> {
    checkActive()
    // A 304 is only useful when this exact request can be served from cache.
    val hasDbEntries = notModifiedCheckChannels.all { hasProgramData(cachedNowNext[it.id]) }

    fun epgRequest(targetUrl: String, userAgent: String, forceFull: Boolean = false): Request {
        val builder = Request.Builder()
            .url(validatedEpgHttpUrl(targetUrl, "EPG URL"))
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cache-Control", "no-cache")

        if (hasDbEntries && !forceFull) {
            getEpgCachedEtag(targetUrl)?.let { etag ->
                builder.header("If-None-Match", etag)
            }
            getEpgCachedLastModified(targetUrl)?.let { lm ->
                builder.header("If-Modified-Since", lm)
            }
        }

        return builder.get().build()
    }

    val primaryUserAgent = OkHttpProvider.userAgentOr(IPTV_USER_AGENT)
    val fallbackUserAgent = OkHttpProvider.userAgentOr(BROWSER_USER_AGENT)
    var response = iptvHttpClient.newCall(epgRequest(url, primaryUserAgent)).execute()
    guideRequestBudget.onResponse(url, response.code, response.header("Retry-After")?.toLongOrNull())
    try {
        checkActive()
    } catch (error: Exception) {
        response.close()
        throw error
    }
    if (response.code == 304) {
        response.close()
        throw EpgNotModifiedException()
    }
    if (!response.isSuccessful && response.code == 511) {
        response.close()
        response = iptvHttpClient.newCall(
            epgRequest(url, fallbackUserAgent)
        ).execute()
        guideRequestBudget.onResponse(url, response.code, response.header("Retry-After")?.toLongOrNull())
        if (response.code == 304) {
            response.close()
            throw EpgNotModifiedException()
        }
    }
    response.use { safeResponse ->
        checkActive()
        val stream = safeResponse.body?.byteStream() ?: throw IllegalStateException(context.appString(R.string.epg_empty))
        val prepared = BufferedInputStream(prepareInputStream(stream, url))
        if (!safeResponse.isSuccessful && !looksLikeXmlTv(prepared)) {
            val preview = safeResponse.peekBody(220).string().replace('\n', ' ').trim()
            val detail = if (preview.isBlank()) "No response body." else preview
            throw IllegalStateException(context.appString(R.string.epg_failed, safeResponse.code) + " " + detail)
        }

        // Try streaming parse first (avoids disk I/O for the common case).
        // Only spool to disk and retry if the stream parse fails.
        try {
            val sanitized = GuideTextRepairInputStream(BackslashEscapeSanitizingInputStream(prepared))
            val parsed = parseXmlTvToIndex(BufferedInputStream(sanitized), channels, checkActive, url)
            if (parsed.isNotEmpty()) {
                saveEpgHttpCacheHeaders(url, safeResponse.header("ETag"), safeResponse.header("Last-Modified"))
            }
            return parsed
        } catch (streamError: Exception) {
            if (streamError is kotlinx.coroutines.CancellationException) throw streamError
            checkActive()
            // Streaming parse failed – the network stream is consumed, so we
            // cannot retry from it.  Check if we got a useful partial result
            // or need to re-download.  Re-download and spool to disk for retries.
            val tmpFile = File.createTempFile("epg_", ".xml", context.cacheDir)
            try {
                // Re-download
                val retryResponse = iptvHttpClient.newCall(
                    epgRequest(url, primaryUserAgent, forceFull = true)
                ).execute()
                retryResponse.use { rr ->
                    checkActive()
                    guideRequestBudget.onResponse(url, rr.code, rr.header("Retry-After")?.toLongOrNull())
                    val retryStream = rr.body?.byteStream()
                        ?: throw IllegalStateException(context.appString(R.string.epg_retry_empty))
                    BufferedInputStream(prepareInputStream(retryStream, url)).use { input ->
                        BufferedOutputStream(tmpFile.outputStream()).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                checkActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                }

                try {
                    // The second try also takes a file that stays damaged or cut off, as far as it goes.
                    return FileInputStream(tmpFile).use { input ->
                        val sanitized = GuideTextRepairInputStream(BackslashEscapeSanitizingInputStream(BufferedInputStream(input)))
                        parseXmlTvToIndex(BufferedInputStream(sanitized), channels, checkActive, url, keepPartial = true)
                    }
                } catch (retryError: Exception) {
                    if (retryError is kotlinx.coroutines.CancellationException) throw retryError
                    checkActive()
                    // Final fallback: SAX parser (different engine).
                    return FileInputStream(tmpFile).use { input ->
                        val sanitized2 = GuideTextRepairInputStream(BackslashEscapeSanitizingInputStream(BufferedInputStream(input)))
                        if (channels.size > LargeIptvListChannelCount) throw retryError
                        parseXmlTvNowNextWithSax(BufferedInputStream(sanitized2), channels, checkActive)
                    }
                }
            } finally {
                tmpFile.delete()
                cleanupStaleEpgTempFiles(maxAgeMs = 60_000L)
            }
        }
    }
}

const private val BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
