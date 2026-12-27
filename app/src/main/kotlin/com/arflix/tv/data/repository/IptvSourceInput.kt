package com.arflix.tv.data.repository

import android.util.Base64
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal val MULTI_SPACE_REGEX = IptvTitleNormalizer.MULTI_SPACE_REGEX
private val HTTP_URL_REGEX = Regex("""https?://[^\s,;|"]+""", RegexOption.IGNORE_CASE)

/** Whether a playlist address carries an Xtream login in its query (get.php / player_api.php style). */
internal fun xtreamQueryLoginPresent(queryNames: Set<String>): Boolean {
    val names = queryNames.map { it.lowercase(java.util.Locale.US) }.toSet()
    return names.any { it in setOf("username", "user", "uname") } && names.any { it in setOf("password", "pass", "pwd") }
}

/**
 * Removes characters a pasted address can carry that `trim()` keeps: control characters such as a
 * trailing NUL (an emulator/clipboard paste produced `playlist.m3u\u0000`, which the server
 * answered with HTTP 400) and invisible format characters (zero-width spaces, BOM, direction marks).
 * [keepSeparators] keeps line breaks and tabs, which separate several guide addresses (or an
 * Xtream "host user pass" triplet) in one field.
 */
internal fun stripInvisibleInputChars(value: String, keepSeparators: Boolean = false): String =
    value.filterNot { ch ->
        val separator = ch == '\n' || ch == '\r' || ch == '\t'
        (Character.isISOControl(ch) && !(keepSeparators && separator)) ||
            Character.getType(ch) == Character.FORMAT.toInt()
    }

/**
 * Accept common Xtream Codes inputs and convert to a canonical M3U URL.
 *
 * Supported inputs:
 * - Full m3u/get.php URL: https://host/get.php?username=U&password=P&type=m3u_plus&output=ts
 * - Space-separated: https://host:port U P
 * - Line-separated: host\nuser\npass
 * - Prefix forms: xtream://host user pass (also xstream://)
 */
private fun normalizeIptvInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""

    // Handle explicit Xtream triplets first (works for hosts with or without scheme).
    extractXtreamTriplet(trimmed)?.let { (host, user, pass) ->
        normalizeXtreamHost(host)?.let { base -> return buildXtreamM3uUrl(base, user, pass) }
    }

    // Already a URL.
    if (trimmed.contains("://")) {
        // If this is an Xtream get.php URL, normalize type/output to a sensible default.
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed != null && (
                parsed.encodedPath.endsWith("/get.php") ||
                    parsed.encodedPath.endsWith("/player_api.php")
                )
        ) {
            extractXtreamCredentialsFromUrl(parsed)?.let { (username, password) ->
                val base = parsed.toXtreamBaseUrl()
                return buildXtreamM3uUrl(base, username, password)
            }
        }
        return trimmed
    }

    // Multi-line: host\nuser\npass.
    val partsByLine = trimmed
        .split('\n', '\r')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (partsByLine.size >= 3) {
        val host = partsByLine[0]
        val user = partsByLine[1]
        val pass = partsByLine[2]
        normalizeXtreamHost(host)?.let { base -> return buildXtreamM3uUrl(base, user, pass) }
    }

    // Space-separated: host user pass.
    val partsBySpace = trimmed
        .split(MULTI_SPACE_REGEX)
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (partsBySpace.size >= 3) {
        val host = partsBySpace[0]
        val user = partsBySpace[1]
        val pass = partsBySpace[2]
        normalizeXtreamHost(host)?.let { base -> return buildXtreamM3uUrl(base, user, pass) }
    }

    return trimmed
}

internal fun normalizeStoredIptvUrl(raw: String): String {
    val trimmed = stripInvisibleInputChars(raw).trim()
    if (trimmed.isBlank()) return ""
    val decoded = decodeLegacyBase64Url(trimmed)
    return normalizeIptvInput(decoded ?: trimmed)
}

/**
 * Accept Xtream credentials in the EPG field too.
 *
 * Supported:
 * - Full xmltv.php URL
 * - Full get.php URL (auto-converts to xmltv.php)
 * - host user pass (space-separated)
 * - host\\nuser\\npass (line-separated)
 * - xtream://host user pass
 */
private fun normalizeEpgInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""

    // Handle explicit Xtream triplets first (works for hosts with or without scheme).
    extractXtreamTriplet(trimmed)?.let { (host, user, pass) ->
        normalizeXtreamHost(host)?.let { base -> return buildXtreamEpgUrl(base, user, pass) }
    }

    if (trimmed.contains("://")) {
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed != null) {
            val isXtreamPath = parsed.encodedPath.endsWith("/xmltv.php") ||
                parsed.encodedPath.endsWith("/get.php") ||
                parsed.encodedPath.endsWith("/player_api.php")
            if (isXtreamPath) {
                extractXtreamCredentialsFromUrl(parsed)?.let { (username, password) ->
                    val base = parsed.toXtreamBaseUrl()
                    return buildXtreamEpgUrl(base, username, password)
                }
            }
        }
        return trimmed
    }

    val partsByLine = trimmed
        .split('\n', '\r')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (partsByLine.size >= 3) {
        val host = partsByLine[0]
        val user = partsByLine[1]
        val pass = partsByLine[2]
        normalizeXtreamHost(host)?.let { base -> return buildXtreamEpgUrl(base, user, pass) }
    }

    val partsBySpace = trimmed
        .split(MULTI_SPACE_REGEX)
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (partsBySpace.size >= 3) {
        val host = partsBySpace[0]
        val user = partsBySpace[1]
        val pass = partsBySpace[2]
        normalizeXtreamHost(host)?.let { base -> return buildXtreamEpgUrl(base, user, pass) }
    }

    return trimmed
}

internal fun normalizeStoredEpgInputs(raw: String): List<String> {
    val trimmed = stripInvisibleInputChars(raw, keepSeparators = true).trim()
    if (trimmed.isBlank()) return emptyList()
    val decoded = decodeLegacyBase64Url(trimmed)
    return normalizeEpgInputs(decoded ?: trimmed)
}

internal fun normalizeEpgInputs(raw: String): List<String> {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return emptyList()

    extractXtreamTriplet(trimmed)?.let { (host, user, pass) ->
        normalizeXtreamHost(host)?.let { base ->
            return listOf(buildXtreamEpgUrl(base, user, pass))
        }
    }

    val urls = HTTP_URL_REGEX.findAll(trimmed)
        .map { it.value.trim() }
        .filter { it.isNotBlank() }
        .toList()
    if (urls.size > 1) {
        return urls.map { normalizeEpgInput(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    val parts = trimmed
        .split('\n', '\r', ',', ';', '|')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (parts.size > 1) {
        return parts.flatMap { normalizeEpgInputs(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    return listOf(normalizeEpgInput(trimmed))
        .filter { it.isNotBlank() }
        .distinct()
}

private fun normalizePlaylistEpgUrls(playlist: IptvPlaylistEntry): List<String> {
    val epgUrl = runCatching { playlist.epgUrl }.getOrNull().orEmpty()
    val epgUrls = runCatching { playlist.epgUrls }.getOrNull().orEmpty()
    return buildList {
        add(epgUrl)
        addAll(epgUrls)
    }
        .flatMap { normalizeStoredEpgInputs(it) }
        .filter { it.isNotBlank() }
        .distinct()
}

internal fun normalizePlaylistEntry(playlist: IptvPlaylistEntry, index: Int): IptvPlaylistEntry? {
    val m3uUrl = normalizeStoredIptvUrl(runCatching { playlist.m3uUrl }.getOrNull().orEmpty())
    if (m3uUrl.isBlank()) return null
    val epgUrls = normalizePlaylistEpgUrls(playlist)
    return IptvPlaylistEntry(
        id = runCatching { playlist.id }.getOrNull().orEmpty().trim().ifBlank { "list_${index + 1}" },
        name = runCatching { playlist.name }.getOrNull().orEmpty().trim().ifBlank { "List ${index + 1}" },
        m3uUrl = m3uUrl,
        epgUrl = epgUrls.firstOrNull().orEmpty(),
        enabled = runCatching { playlist.enabled }.getOrDefault(true),
        epgUrls = epgUrls,
        // Selective import settings default to true for existing playlists
        importLiveTv = playlist.importLiveTv ?: true,
        importVod = playlist.importVod ?: true,
        importSeries = playlist.importSeries ?: true,
        epgEnabled = playlist.epgEnabled ?: true,
        catchupEnabled = playlist.catchupEnabled ?: true,
        backupUrls = IptvSourceFailover.candidates(
            m3uUrl,
            runCatching { playlist.backupUrls }.getOrNull().orEmpty().map(::normalizeStoredIptvUrl),
        ).drop(1).ifEmpty { null }
    )
}

private fun decodeLegacyBase64Url(value: String): String? {
    val trimmed = value.trim()
    if (trimmed.length < 12 || trimmed.contains("://") || trimmed.any { it.isWhitespace() }) {
        return null
    }
    return listOf(Base64.DEFAULT, Base64.URL_SAFE or Base64.NO_WRAP)
        .mapNotNull { flags ->
            runCatching { String(Base64.decode(trimmed, flags), StandardCharsets.UTF_8).trim() }.getOrNull()
        }
        .firstOrNull { decoded ->
            decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true)
        }
}

private fun normalizedIptvHttpUrlOrNull(raw: String): okhttp3.HttpUrl? {
    val normalized = normalizeStoredIptvUrl(raw)
    val parsed = normalized.toHttpUrlOrNull() ?: return null
    return parsed.takeIf { it.scheme == "http" || it.scheme == "https" }
}

private fun normalizedEpgHttpUrlOrNull(raw: String): okhttp3.HttpUrl? {
    val normalized = normalizeStoredEpgInputs(raw).firstOrNull().orEmpty()
    val parsed = normalized.toHttpUrlOrNull() ?: return null
    return parsed.takeIf { it.scheme == "http" || it.scheme == "https" }
}

internal fun validatedIptvHttpUrl(raw: String, label: String): okhttp3.HttpUrl =
    normalizedIptvHttpUrlOrNull(raw)
        ?: throw IOException("$label is not a valid http(s) URL.")

internal fun validatedEpgHttpUrl(raw: String, label: String): okhttp3.HttpUrl =
    normalizedEpgHttpUrlOrNull(raw)
        ?: throw IOException("$label is not a valid http(s) URL.")

internal fun IptvPlaylistEntry.allEpgUrls(): List<String> {
    return buildList {
        add(epgUrl)
        addAll(epgUrls.orEmpty())
    }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
}

private fun extractXtreamCredentialsFromUrl(parsed: okhttp3.HttpUrl): Pair<String, String>? {
    val username = parsed.queryParameter("username")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("user")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("uname")?.trim()?.ifBlank { null }
        ?: ""
    val password = parsed.queryParameter("password")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("pass")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("pwd")?.trim()?.ifBlank { null }
        ?: ""
    if (username.isNotBlank() && password.isNotBlank()) {
        return Pair(username, password)
    }
    return null
}

private data class XtreamTriplet(
    val host: String,
    val username: String,
    val password: String
)

private fun extractXtreamTriplet(raw: String): XtreamTriplet? {
    // Multi-line: host\nuser\npass.
    val partsByLine = raw
        .split('\n', '\r')
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .take(3)
        .toList()
    if (partsByLine.size == 3) {
        return XtreamTriplet(
            host = partsByLine[0],
            username = partsByLine[1],
            password = partsByLine[2]
        )
    }

    // Space-separated: host user pass.
    val partsBySpace = raw
        .split(MULTI_SPACE_REGEX)
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .take(3)
        .toList()
    if (partsBySpace.size == 3) {
        return XtreamTriplet(
            host = partsBySpace[0],
            username = partsBySpace[1],
            password = partsBySpace[2]
        )
    }

    return null
}

private fun okhttp3.HttpUrl.toXtreamBaseUrl(): String {
    val raw = toString().substringBefore('?').trimEnd('/')
    return raw
        .removeSuffix("/get.php")
        .removeSuffix("/xmltv.php")
        .removeSuffix("/player_api.php")
        .trimEnd('/')
}

private fun normalizeXtreamHost(host: String): String? {
    val h = host.trim().removeSuffix("/")
    if (h.isBlank()) return null

    val cleaned = h
        .removePrefix("xtream://")
        .removePrefix("xstream://")
        .removePrefix("xtreamcodes://")
        .removePrefix("xc://")
        .let {
            when {
                it.startsWith("http:/", ignoreCase = true) && !it.startsWith("http://", ignoreCase = true) ->
                    "http://${it.removePrefix("http:/").removePrefix("/")}"
                it.startsWith("https:/", ignoreCase = true) && !it.startsWith("https://", ignoreCase = true) ->
                    "https://${it.removePrefix("https:/").removePrefix("/")}"
                else -> it
            }
        }

    // Add scheme if missing.
    return if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
        cleaned.removeSuffix("/")
    } else {
        // Default to http (most providers use http).
        "http://${cleaned.removeSuffix("/")}"
    }
}

private fun buildXtreamM3uUrl(baseUrl: String, username: String, password: String): String {
    val safeBase = baseUrl.trim().trimEnd('/')
    val u = username.trim()
    val p = password.trim()
    return "$safeBase/get.php?username=$u&password=$p&type=m3u_plus&output=ts"
}

private fun buildXtreamEpgUrl(baseUrl: String, username: String, password: String): String {
    val safeBase = baseUrl.trim().trimEnd('/')
    val u = username.trim()
    val p = password.trim()
    return "$safeBase/xmltv.php?username=$u&password=$p"
}

internal fun hasXtreamQueryLogin(url: String): Boolean {
    if (url.isBlank()) return false
    val parsed = normalizeStoredIptvUrl(url).toHttpUrlOrNull() ?: return false
    return xtreamQueryLoginPresent(parsed.queryParameterNames)
}

internal fun IptvRepository.resolveXtreamCredentials(url: String): XtreamCredentials? {
    if (url.isBlank()) return null
    val parsed = normalizeStoredIptvUrl(url).toHttpUrlOrNull() ?: return null
    var username = parsed.queryParameter("username")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("user")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("uname")?.trim()?.ifBlank { null }
        ?: ""
    var password = parsed.queryParameter("password")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("pass")?.trim()?.ifBlank { null }
        ?: parsed.queryParameter("pwd")?.trim()?.ifBlank { null }
        ?: ""

    // Try extracting from path if query params are missing.
    if (username.isBlank() || password.isBlank()) {
        val segments = parsed.pathSegments
        val knownPrefix = segments.firstOrNull()?.lowercase(Locale.US)
        if (segments.size >= 4 && knownPrefix in setOf("live", "movie", "series")) {
            username = segments[1]
            password = segments[2]
        } else if (segments.size >= 3 && segments.last().substringBefore('.').toIntOrNull() != null &&
            !isTvheadendStreamPath(segments)
        ) {
            username = segments[segments.size - 3]
            password = segments[segments.size - 2]
        }
    }

    if (username.isBlank() || password.isBlank()) return null
    // Accept any URL with username/password params; derive baseUrl from scheme+host+port
    val path = parsed.encodedPath.lowercase(Locale.US)
    val knownXtreamPath = path.endsWith("/get.php") || path.endsWith("/xmltv.php") || path.endsWith("/player_api.php")
    val baseUrl = if (knownXtreamPath) {
        parsed.toXtreamBaseUrl()
    } else {
        // Derive from scheme + host + port for non-standard paths
        buildString {
            append(parsed.scheme)
            append("://")
            append(parsed.host)
            if (parsed.port != if (parsed.scheme == "https") 443 else 80) {
                append(":${parsed.port}")
            }
        }
    }
    return XtreamCredentials(baseUrl, username, password)
}

/**
 * TVHeadend stream links (`/stream/channelid/<number>`, `/stream/channelnumber/<n>`) end in a
 * number like an Xtream `/<user>/<pass>/<id>` link. Read as Xtream they gave every channel the
 * login "stream"/"channelid", so Live TV sent player_api guide calls TVHeadend can't answer.
 */
private fun isTvheadendStreamPath(segments: List<String>): Boolean =
    segments.size >= 3 &&
        segments[segments.size - 3].equals("stream", ignoreCase = true) &&
        segments[segments.size - 2].lowercase(Locale.US) in setOf("channelid", "channelnumber", "channel", "service", "mux")

internal fun IptvRepository.resolveXtreamCredentials(playlist: IptvPlaylistEntry): XtreamCredentials? {
    // The playlist's own login names the panel its streams (and VOD) live on.
    // A guide URL can sit on another host - a separate EPG domain or a guide
    // service with its own login - whose player_api has no catalog for this
    // line; checking it first left movies and series empty while live TV
    // still loaded through the M3U fallback.
    if (hasXtreamQueryLogin(playlist.m3uUrl)) {
        resolveXtreamCredentials(playlist.m3uUrl)?.let { return it }
    }
    playlist.allEpgUrls().forEach { epgUrl ->
        resolveXtreamCredentials(epgUrl)?.let { return it }
    }
    return resolveXtreamCredentials(playlist.m3uUrl)
}
