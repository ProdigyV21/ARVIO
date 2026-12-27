package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.DrmInfo
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.util.appString
import com.arflix.tv.util.replaceLiteral
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.CancellationException

/**
 * HTTP token separators that are never valid in a header name (RFC 9110).
 * Hoisted to a shared instance: [isSafeHttpHeader] runs per `#KODIPROP`
 * line while parsing M3U playlists, and allocating a set per character
 * costs ~200k throwaway sets on a 10k-channel playlist.
 */
private val unsafeHttpTokenChars: Set<Char> =
    setOf('(', ')', '<', '>', '@', ',', ';', ':', '\\', '"', '/', '[', ']', '?', '=', '{', '}')
private val QUALITY_WORDS_REGEX = Regex("""\b(4K|UHD|FHD|HD|SD|2160P?|1080P?|720P?|576P?|480P?)\b""", RegexOption.IGNORE_CASE)
private val BRACKET_PAREN_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
private val STREAM_ADDRESS_REGEX = Regex("""^[a-z][a-z0-9+.\-]*://\S""", RegexOption.IGNORE_CASE)
private const val BYTE_ORDER_MARK = '\uFEFF'

internal fun IptvRepository.parseM3u(
    input: InputStream,
    onProgress: (IptvLoadProgress) -> Unit,
    discoverGuide: Boolean = true
): List<IptvChannel> {
    val channels = mutableListOf<IptvChannel>()
    val seenChannelIds = HashSet<String>()
    val firstGroupById = HashMap<String, String>()
    var pendingMetadata: String? = null
    val pendingHeaders = linkedMapOf<String, String>()
    val pendingDrmProps = linkedMapOf<String, String>()
    var parsedCount = 0
    // What the "#EXTM3U" line sets for every channel, and the group of the last "#EXTGRP" line.
    var playlistDefaults = emptyMap<String, String>()
    var openGroup: String? = null

    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), 256 * 1024).use { reader ->
        while (true) {
            val rawLine = reader.readLine() ?: break
            val line = rawLine.trim { it.isWhitespace() || it == BYTE_ORDER_MARK }
            if (line.isEmpty()) continue

            if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                if (discoverGuide) extractM3uDeclaredEpgUrls(line)
                    .forEach { discoveredM3uEpgUrls.add(it) }
                playlistDefaults = parseM3uAttributes("#EXTM3U:" + line.substring("#EXTM3U".length))
                continue
            }

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                // Options may also stand above this line, so they are only cleared after an address.
                pendingMetadata = line
                mergeM3uHeaderOptions(pendingHeaders, pendingDrmProps, line)
                continue
            }

            if (line.startsWith("#EXTVLCOPT", ignoreCase = true) || line.startsWith("#KODIPROP", ignoreCase = true)) {
                mergeM3uHeaderOptions(pendingHeaders, pendingDrmProps, line)
                continue
            }

            if (line.startsWith("#EXTGRP", ignoreCase = true)) {
                openGroup = line.substringAfter(':', missingDelimiterValue = "").trim().takeIf { it.isNotEmpty() }
                continue
            }

            if (line.startsWith("#")) continue

            val metadata = pendingMetadata
            pendingMetadata = null
            // A line that is no address and has no channel line above it is stray text.
            if (metadata == null && !STREAM_ADDRESS_REGEX.containsMatchIn(line)) continue
            val attributes = parseM3uAttributes(metadata)

            // "address|User-Agent=..&Referer=..": the part after the bar is for the request.
            val addressOptions = line.substringAfter('|', missingDelimiterValue = "").takeIf { '=' in it }
            val streamUrl = normalizeIptvStreamUrl(if (addressOptions == null) line else line.substringBefore('|').trim())
            addressOptions?.let { pendingHeaders.putAll(parseHeaderPairs(it)) }
            val epgId = attributes["tvg-id"]
            val groupTitle = attributes["group-title"]?.takeIf { it.isNotBlank() } ?: openGroup ?: "Uncategorized"
            val baseId = buildChannelId(streamUrl, epgId)
            // The same channel in another group is a row of its own there; favorites keep the first id.
            val id = if (seenChannelIds.add(baseId)) {
                firstGroupById[baseId] = groupTitle
                baseId
            } else if (firstGroupById[baseId] != groupTitle) {
                repeatedChannelId(baseId, groupTitle).takeIf(seenChannelIds::add)
            } else {
                null
            }
            if (id == null) {
                pendingHeaders.clear()
                pendingDrmProps.clear()
                continue
            }

            val tvgName = attributes["tvg-name"]
            val channelName = tvgName?.takeIf { it.isNotBlank() } ?: extractChannelName(metadata)
            val logo = normalizeIptvLogoUrlOrNull(attributes["tvg-logo"])
            val catchupType = firstM3uAttribute(attributes, "catchup", "catchup-type")
                ?: firstM3uAttribute(playlistDefaults, "catchup", "catchup-type")
            val catchupDays = (firstM3uAttribute(attributes, "catchup-days", "timeshift", "tvg-rec")
                ?: firstM3uAttribute(playlistDefaults, "catchup-days", "timeshift", "tvg-rec"))?.toIntOrNull() ?: 0
            val catchupSource = attributes["catchup-source"] ?: playlistDefaults["catchup-source"]
            val providerChannelNumber = firstM3uAttribute(
                attributes,
                "tvg-chno",
                "tvg-ch-number",
                "channel-number",
                "ch-number",
                "number"
            )
            val language = firstM3uAttribute(attributes, "tvg-language", "tvg-lang", "language", "lang")
            val country = firstM3uAttribute(attributes, "tvg-country", "country")
            val qualityLabel = firstM3uAttribute(attributes, "quality", "tvg-quality", "resolution")
                ?: inferQualityLabel(channelName, groupTitle)
            val inlineHeaders = extractInlineRequestHeaders(attributes)
            val requestHeaders = if (pendingHeaders.isEmpty() && inlineHeaders.isEmpty()) {
                emptyMap()
            } else {
                (pendingHeaders + inlineHeaders).filterValues { it.isNotBlank() }
            }

            channels += IptvChannel(
                id = id,
                name = channelName,
                streamUrl = streamUrl,
                group = groupTitle,
                logo = logo,
                epgId = epgId,
                rawTitle = metadata ?: channelName,
                catchupDays = catchupDays,
                catchupType = catchupType,
                catchupSource = catchupSource,
                tvgName = tvgName,
                providerChannelNumber = providerChannelNumber,
                requestHeaders = requestHeaders,
                language = language,
                country = country,
                qualityLabel = qualityLabel,
                variantKey = buildChannelVariantKey(tvgName ?: channelName, groupTitle, epgId),
                drmInfo = buildDrmInfo(pendingDrmProps)
            )
            pendingHeaders.clear()
            pendingDrmProps.clear()
            parsedCount++
            if (parsedCount % 5000 == 0) {
                onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_found, parsedCount), 85))
            }
        }
    }

    onProgress(IptvLoadProgress(context.appString(R.string.iptv_load_finishing, channels.size), 95))
    return channels
}

internal fun extractM3uDeclaredEpgUrls(line: String): List<String> {
    return listOf("url-tvg", "x-tvg-url", "tvg-url")
        .mapNotNull { attr -> extractAttr(line, attr) }
        .flatMap { normalizeEpgInputs(it) }
        .map { it.trim() }
        .filter { it.startsWith("http", ignoreCase = true) }
        .distinct()
}

internal fun IptvRepository.buildChannelId(streamUrl: String, epgId: String?): String {
    val normalizedEpg = normalizeChannelKey(epgId ?: "")
    val streamKey = stableStreamKey(streamUrl)
    return if (normalizedEpg.isNotBlank()) {
        "m3u:$normalizedEpg:$streamKey"
    } else {
        "m3u:$streamKey"
    }
}

/** The id of a channel that is listed again in [group]; ARVIO Web builds the same one. */
internal fun IptvRepository.repeatedChannelId(baseId: String, group: String): String =
    "$baseId~g${stableStreamKey(group).substringAfter('-').take(8)}"

/** A playlist address can answer with a sign-in or error page; none of its lines are channels. */
internal fun looksLikeWebPage(source: InputStream): Boolean {
    source.mark(1024)
    val bytes = ByteArray(1024)
    val read = source.read(bytes)
    source.reset()
    if (read <= 0) return false
    val text = String(bytes, 0, read, StandardCharsets.UTF_8).trimStart { it.isWhitespace() || it == BYTE_ORDER_MARK }
    return text.startsWith("<") || text.startsWith("{")
}

internal fun IptvRepository.stableStreamKey(streamUrl: String): String {
    val normalized = streamUrl.trim()
    if (normalized.isEmpty()) return "empty"
    val digest = checkNotNull(sha1Digest.get())
        .digest(normalized.toByteArray(StandardCharsets.UTF_8))
    val digits = "0123456789abcdef"
    val shortHex = CharArray(16)
    for (index in 0 until 8) {
        val value = digest[index].toInt() and 0xff
        shortHex[index * 2] = digits[value ushr 4]
        shortHex[index * 2 + 1] = digits[value and 0x0f]
    }
    return "${normalized.length}-${String(shortHex)}"
}

private fun extractChannelName(metadata: String?): String {
    if (metadata.isNullOrBlank()) return "Unknown Channel"
    val idx = m3uTitleComma(metadata)
    return if (idx >= 0 && idx < metadata.lastIndex) {
        metadata.substring(idx + 1).trim().ifBlank { "Unknown Channel" }
    } else {
        "Unknown Channel"
    }
}

/** The comma that starts the channel name: the first one that is not inside a quoted value. */
private fun m3uTitleComma(metadata: String): Int {
    var quote: Char? = null
    for (index in metadata.indices) {
        val ch = metadata[index]
        when {
            quote != null -> if (ch == quote && metadata[index - 1] != '\\') quote = null
            // An apostrophe elsewhere belongs to a word.
            (ch == '"' || ch == '\'') && metadata.substring(0, index).trimEnd().endsWith('=') -> quote = ch
            ch == ',' -> return index
        }
    }
    // A quote that never closes: the plain first comma is the best guess left.
    return metadata.indexOf(',')
}

internal fun extractAttr(metadata: String?, attr: String): String? {
    if (metadata.isNullOrBlank()) return null
    val source = metadata
    val key = "$attr="
    val startIndex = source.indexOf(key, ignoreCase = true)
    if (startIndex < 0) return null

    var valueStart = startIndex + key.length
    while (valueStart < source.length && source[valueStart].isWhitespace()) {
        valueStart++
    }
    if (valueStart >= source.length) return null

    val quote = source[valueStart]
    val raw = if (quote == '"' || quote == '\'') {
        var i = valueStart + 1
        while (i < source.length) {
            val ch = source[i]
            val escaped = i > valueStart + 1 && source[i - 1] == '\\'
            if (ch == quote && !escaped) break
            i++
        }
        source.substring(valueStart + 1, i.coerceAtMost(source.length))
    } else {
        var i = valueStart
        while (i < source.length) {
            val ch = source[i]
            if (ch.isWhitespace() || ch == ',') break
            i++
        }
        source.substring(valueStart, i.coerceAtMost(source.length))
    }

    // Handle malformed IPTV provider values such as tvg-name=\'VALUE\'.
    return normalizeM3uAttributeValue(raw)
}

internal fun parseM3uAttributes(metadata: String?): Map<String, String> {
    if (metadata.isNullOrBlank()) return emptyMap()
    val attributes = HashMap<String, String>(16)
    var index = metadata.indexOf(':').let { if (it >= 0) it + 1 else 0 }
    val length = metadata.length

    while (index < length) {
        while (index < length && metadata[index].isWhitespace()) index++
        if (index >= length || metadata[index] == ',') break

        val keyStart = index
        while (index < length &&
            metadata[index] != '=' &&
            !metadata[index].isWhitespace() &&
            metadata[index] != ','
        ) {
            index++
        }
        val keyEnd = index
        while (index < length && metadata[index].isWhitespace()) index++
        if (index >= length || metadata[index] != '=') {
            continue
        }

        val key = metadata.substring(keyStart, keyEnd).lowercase(Locale.ROOT)
        index++
        while (index < length && metadata[index].isWhitespace()) index++
        if (index >= length) break

        val valueStart: Int
        val valueEnd: Int
        val escapedQuote = metadata[index] == '\\' &&
            index + 1 < length &&
            (metadata[index + 1] == '"' || metadata[index + 1] == '\'')
        val quote = if (escapedQuote) metadata[index + 1] else metadata[index]
        if (escapedQuote) {
            index += 2
            valueStart = index
            while (index + 1 < length && !(metadata[index] == '\\' && metadata[index + 1] == quote)) index++
            valueEnd = index
            if (index + 1 < length) index += 2
        } else if (quote == '"' || quote == '\'') {
            index++
            valueStart = index
            while (index < length) {
                val escaped = index > valueStart && metadata[index - 1] == '\\'
                if (metadata[index] == quote && !escaped) break
                index++
            }
            valueEnd = index
            if (index < length) index++
        } else {
            valueStart = index
            while (index < length && !metadata[index].isWhitespace() && metadata[index] != ',') index++
            valueEnd = index
        }

        normalizeM3uAttributeValue(metadata.substring(valueStart, valueEnd))
            ?.let { value -> attributes[key] = value }
    }
    return attributes
}

private fun normalizeM3uAttributeValue(raw: String): String? {
    val normalized = raw
        .trim()
        .removePrefix("\\'")
        .removeSuffix("\\'")
        .removePrefix("\\\"")
        .removeSuffix("\\\"")
        .trim('"', '\'')
        .trim()
    return normalized.takeIf { it.isNotBlank() }
}

private fun firstM3uAttribute(attributes: Map<String, String>, vararg names: String): String? {
    names.forEach { name ->
        attributes[name]?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return null
}

private fun extractFirstAttr(metadata: String?, vararg attrs: String): String? {
    attrs.forEach { attr ->
        extractAttr(metadata, attr)?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return null
}

private fun mergeM3uHeaderOptions(
    target: MutableMap<String, String>,
    drmProps: MutableMap<String, String>,
    line: String
) {
    val value = line.substringAfter(':', missingDelimiterValue = "").trim()
    if (value.isBlank()) return

    when {
        // ── DRM properties (routed to drmProps, not HTTP headers) ────
        value.startsWith("inputstream.adaptive.license_type=", ignoreCase = true) ->
            drmProps["license_type"] = value.substringAfter('=').trim()
        value.startsWith("inputstream.adaptive.license_key=", ignoreCase = true) ->
            drmProps["license_key"] = value.substringAfter('=').trim()
        value.startsWith("inputstream.adaptive.license_data=", ignoreCase = true) ->
            drmProps["license_data"] = value.substringAfter('=').trim()
        // Newer inputstream.adaptive notation: drm_legacy=<scheme>|<license> and drm={json}.
        value.startsWith("inputstream.adaptive.drm", ignoreCase = true) ->
            com.arflix.tv.util.KodiDrmProps.parse(value)?.let(drmProps::putAll)

        // ── HTTP headers ────────────────────────────────────────────
        value.startsWith("http-user-agent=", ignoreCase = true) ->
            target.putSafeHeader("User-Agent", value.substringAfter('=').trim())
        value.startsWith("user-agent=", ignoreCase = true) ->
            target.putSafeHeader("User-Agent", value.substringAfter('=').trim())
        value.startsWith("http-referrer=", ignoreCase = true) ->
            target.putSafeHeader("Referer", value.substringAfter('=').trim())
        value.startsWith("http-referer=", ignoreCase = true) ->
            target.putSafeHeader("Referer", value.substringAfter('=').trim())
        value.startsWith("referer=", ignoreCase = true) ->
            target.putSafeHeader("Referer", value.substringAfter('=').trim())
        value.startsWith("referrer=", ignoreCase = true) ->
            target.putSafeHeader("Referer", value.substringAfter('=').trim())
        value.startsWith("inputstream.adaptive.stream_headers=", ignoreCase = true) ->
            target.putAll(parseHeaderPairs(value.substringAfter('=')))
        value.startsWith("inputstream.adaptive.manifest_headers=", ignoreCase = true) ->
            target.putAll(parseHeaderPairs(value.substringAfter('=')))
    }
}

/**
 * Builds a [DrmInfo] from accumulated `#KODIPROP` DRM properties, or returns
 * `null` if no `license_type` was declared.
 */
private fun buildDrmInfo(props: Map<String, String>): DrmInfo? {
    val rawScheme = props["license_type"] ?: return null
    return DrmInfo(
        scheme = com.arflix.tv.util.ClearKeyUtil.normalizeScheme(rawScheme),
        licenseUrl = props["license_key"],
        licenseData = props["license_data"]
    )
}

private fun extractInlineRequestHeaders(metadata: String?): Map<String, String> {
    if (metadata.isNullOrBlank()) return emptyMap()
    val userAgent = extractFirstAttr(metadata, "http-user-agent", "user-agent")
    val referrer = extractFirstAttr(metadata, "http-referrer", "http-referer", "referrer", "referer")
    return buildInlineRequestHeaders(userAgent, referrer)
}

private fun extractInlineRequestHeaders(attributes: Map<String, String>): Map<String, String> {
    val userAgent = firstM3uAttribute(attributes, "http-user-agent", "user-agent")
    val referrer = firstM3uAttribute(attributes, "http-referrer", "http-referer", "referrer", "referer")
    return buildInlineRequestHeaders(userAgent, referrer)
}

private fun buildInlineRequestHeaders(userAgent: String?, referrer: String?): Map<String, String> {
    if (userAgent == null && referrer == null) return emptyMap()
    val headers = LinkedHashMap<String, String>(2)
    userAgent?.let { headers.putSafeHeader("User-Agent", it) }
    referrer?.let { headers.putSafeHeader("Referer", it) }
    return headers
}

private fun parseHeaderPairs(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return raw
        .split('&', '|')
        .mapNotNull { part ->
            val trimmed = part.trim()
            val decoded = try {
                java.net.URLDecoder.decode(trimmed, "UTF-8")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                trimmed
            }
            val separator = when {
                decoded.contains("=") -> "="
                decoded.contains(":") -> ":"
                else -> return@mapNotNull null
            }
            val name = decoded.substringBefore(separator).trim()
            val value = decoded.substringAfter(separator).trim()
            val headerName = canonicalHeaderName(name)
            if (isSafeHttpHeader(headerName, value)) headerName to value else null
        }
        .toMap()
}

private fun MutableMap<String, String>.putSafeHeader(name: String, value: String) {
    if (isSafeHttpHeader(name, value)) {
        put(name, value)
    }
}

private fun isSafeHttpHeader(name: String, value: String): Boolean {
    return name.isNotBlank() &&
        value.isNotBlank() &&
        name.all { ch ->
            ch.code in 33..126 && ch !in unsafeHttpTokenChars
        } &&
        value.all { ch -> ch == '\t' || ch.code in 32..126 }
}

private fun canonicalHeaderName(name: String): String {
    return when (name.trim().lowercase(Locale.US)) {
        "user-agent", "http-user-agent", "useragent" -> "User-Agent"
        "referer", "referrer", "http-referer", "http-referrer" -> "Referer"
        else -> name.trim()
    }
}

private fun inferQualityLabel(name: String, group: String): String? {
    val source = "$name $group".uppercase(Locale.US)
    return when {
        "4K" in source || "UHD" in source || "2160" in source -> "4K"
        "FHD" in source || "1080" in source -> "FHD"
        "HD" in source || "720" in source -> "HD"
        "SD" in source || "576" in source || "480" in source -> "SD"
        else -> null
    }
}

private fun buildChannelVariantKey(name: String, group: String, epgId: String?): String {
    val base = epgId?.takeIf { it.isNotBlank() } ?: name
    val normalizedBase = normalizeLooseKey(
        base
            .replaceLiteral(QUALITY_WORDS_REGEX, " ")
            .replaceLiteral(BRACKET_PAREN_REGEX, " ")
    )
        // Without this, names in a script the loose key knows nothing of would all be the same channel.
        .ifEmpty { normalizeChannelKey(base) }
    val normalizedGroup = normalizeLooseKey(group)
    return listOf(normalizedGroup, normalizedBase).filter { it.isNotBlank() }.joinToString(":")
}
