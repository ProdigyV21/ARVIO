package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.appString
import java.io.IOException
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

private const val catchupProbeCandidateLimit = 4
private val DURATION_SCALE_REGEX = Regex("""\$\{duration:(\d+)\}|\{duration:(\d+)\}""")
private val URL_QUERY_SECRETS_REGEX = Regex("""(?i)([?&](?:username|user|uname|password|pass|pwd)=)[^&]+""")
private val URL_PATH_SECRETS_REGEX = Regex("""(?i)(/(?:live|movie|series|timeshift)/)([^/]+)/([^/]+)(/)""")

internal object IptvRepoDateRegexes {
    val MINUTE_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm")
    val SECOND_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm-ss")
    val SPACE_SECOND_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    val SPACE_MINUTE_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    val YEAR_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy")
    val MONTH_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("MM")
    val DAY_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("dd")

    private val datePatternRegexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    fun getDatePatternRegex(key: String): Regex {
        return datePatternRegexCache.getOrPut(key) {
            Regex("""\$\{$key:([^}]+)\}|\{$key:([^}]+)\}""")
        }
    }
    val HOUR_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("HH")
    val MIN_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("mm")
    val SEC_PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("ss")

    private const val MAX_DYNAMIC_FORMATTERS = 256
    val formatterCache = java.util.concurrent.ConcurrentHashMap<String, DateTimeFormatter>()

    fun formatterFor(pattern: String): DateTimeFormatter {
        formatterCache[pattern]?.let { return it }
        if (formatterCache.size >= MAX_DYNAMIC_FORMATTERS) {
            return DateTimeFormatter.ofPattern(pattern)
        }
        return formatterCache.getOrPut(pattern) { DateTimeFormatter.ofPattern(pattern) }
    }
}

internal suspend fun IptvRepository.resolvePlayableCatchupUrlImpl(
    channel: IptvChannel,
    program: IptvProgram,
    startAttempt: Int,
): String {
    if (program.catchupAvailable == false) {
        throw IOException(context.appString(R.string.iptv_no_catchup))
    }
    // The timeshift start is the panel's wall-clock time; learn its zone
    // once so the first candidate is the one the panel expects.
    resolveXtreamCredentials(channel.streamUrl)?.let { ensureXtreamServerZone(it) }
    val candidates = getCatchupUrlCandidates(channel, program)
    if (candidates.isEmpty()) throw IOException(context.appString(R.string.iptv_no_catchup))
    val safeAttempt = startAttempt.coerceAtLeast(0)
    // Each playback retry gets a fresh, bounded batch, never a rotated full scan.
    val ordered = candidates.drop(safeAttempt.coerceAtMost(candidates.size) * catchupProbeCandidateLimit)
    return withContext(Dispatchers.IO) {
        for (candidate in ordered.take(catchupProbeCandidateLimit)) {
            val probe = probePlaybackUrl(candidate, channel.requestHeaders)
            if (probe == null) {
                // No answer in time is not a refusal: archives can take a
                // while to start. Let the player try it, as other players do,
                // instead of reporting "no catch-up" straight away.
                System.err.println("[IPTV-Catchup] unverified, handing to player url=${redactIptvUrl(candidate)}")
                return@withContext candidate
            }
            if (probe.isPlayable) {
                System.err.println(
                    "[IPTV-Catchup] selected " +
                        "${if (candidate == ordered.firstOrNull()) "primary" else "fallback"} " +
                        "status=${probe.statusCode} url=${redactIptvUrl(candidate)}"
                )
                return@withContext candidate
            }
            System.err.println(
                "[IPTV-Catchup] rejected status=${probe.statusCode} reason=${probe.reason} " +
                    "url=${redactIptvUrl(candidate)}"
            )
            // A wrong start time or URL shape is often answered with 401/403/404/5xx;
            // that only rules out this candidate. Only rate limiting stops the scan.
            if (probe.statusCode in CATCHUP_RATE_LIMIT_STATUSES) {
                throw IOException(context.appString(R.string.iptv_err_catchup, probe.statusCode))
            }
        }
        throw IOException(context.appString(R.string.iptv_no_catchup))
    }
}

internal fun IptvRepository.getCatchupUrlCandidatesImpl(
    channel: IptvChannel,
    program: IptvProgram,
): List<String> {
    if (program.catchupAvailable == false || channel.catchupType == "none") return emptyList()
    if (channel.id.startsWith("partner-") && partnerDeliveryProvider != null) {
        val playlist = partnerDeliveryProvider.get().activeDelivery()?.playlists
            ?.firstOrNull { channel.id.startsWith("${it.id}:") }
        if (playlist == null || playlist.catchupEnabled == false || playlist.epgEnabled == false) return emptyList()
    }
    val startUnix = program.startUtcMillis / 1000L
    val endUnix = program.endUtcMillis / 1000L
    val nowUnix = System.currentTimeMillis() / 1000L
    val durationMs = (program.endUtcMillis - program.startUtcMillis).coerceAtLeast(1L)
    val durationMin = ((durationMs + 59_999L) / 60_000L).coerceAtLeast(1L)
    val creds = resolveXtreamCredentials(channel.streamUrl)
    val streamId = channel.xtreamStreamId ?: resolveXtreamStreamId(channel)
    val xtreamCandidates = if (creds != null && streamId != null) {
        buildXtreamCatchupCandidates(creds, streamId, program, durationMin)
    } else {
        emptyList()
    }

    val resolvedType = channel.catchupType?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        ?: if (xtreamCandidates.isNotEmpty()) "xtream" else "default"

    val sourceTemplate = channel.catchupSource?.takeIf { it.isNotBlank() }
    val serverStartMs = creds?.let { program.startUtcMillis + getServerOffset(it) } ?: program.startUtcMillis
    val candidates = when (resolvedType) {
        "xtream", "xc", "xciptv", "timeshift" -> {
            buildList {
                sourceTemplate?.let {
                    add(applyCatchupSourceTemplate(channel, it, program, serverStartMs, startUnix, endUnix, nowUnix, durationMin, streamId))
                }
                addAll(xtreamCandidates)
            }
        }
        "flussonic", "ts" -> {
            val connector = if (channel.streamUrl.contains("?")) "&" else "?"
            buildList {
                sourceTemplate?.let {
                    add(applyCatchupSourceTemplate(channel, it, program, program.startUtcMillis, startUnix, endUnix, nowUnix, durationMin, streamId))
                }
                add("${channel.streamUrl}${connector}utc=$startUnix")
                addAll(xtreamCandidates)
            }
        }
        "append", "shift" -> {
            val connector = if (channel.streamUrl.contains("?")) "&" else "?"
            buildList {
                sourceTemplate?.let {
                    add(applyCatchupSourceTemplate(channel, it, program, program.startUtcMillis, startUnix, endUnix, nowUnix, durationMin, streamId))
                }
                add("${channel.streamUrl}${connector}utc=$startUnix&lutc=$nowUnix")
                addAll(xtreamCandidates)
            }
        }
        "default", "source" -> {
            buildList {
                sourceTemplate?.let {
                    add(applyCatchupSourceTemplate(channel, it, program, serverStartMs, startUnix, endUnix, nowUnix, durationMin, streamId))
                }
                addAll(xtreamCandidates)
            }
        }
        else -> {
            // If catchup-source is present but type is unknown, try placeholder replacement anyway
            buildList {
                sourceTemplate?.let {
                    add(applyCatchupSourceTemplate(channel, it, program, serverStartMs, startUnix, endUnix, nowUnix, durationMin, streamId))
                }
                addAll(xtreamCandidates)
            }
        }
    }
    return candidates
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .toList()
}

private fun IptvRepository.buildXtreamCatchupCandidates(
    creds: XtreamCredentials,
    streamId: Int,
    program: IptvProgram,
    durationMin: Long
): List<String> = xtreamCatchupUrlCandidates(
    starts = xtreamCatchupStartTimes(
        startUtcMillis = program.startUtcMillis,
        serverZone = cachedXtreamServerZone(creds),
        epgOffsetMs = getServerOffset(creds),
        deviceZone = ZoneId.systemDefault(),
    ),
    pathUrl = { start, ext -> buildXtreamTimeshiftPathUrl(creds, streamId, start, durationMin, ext) },
    queryUrl = { start, prefix, param ->
        buildXtreamTimeshiftQueryUrl(creds, streamId, start, durationMin, prefix, param)
    },
)

private fun formatUtcDateTime(epochMs: Long, formatter: DateTimeFormatter): String {
    return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.of("UTC")).format(formatter)
}

private fun applyCatchupSourceTemplate(
    channel: IptvChannel,
    source: String,
    program: IptvProgram,
    startForDateMs: Long,
    startUnix: Long,
    endUnix: Long,
    nowUnix: Long,
    durationMin: Long,
    streamId: Int?
): String {
    val startDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startForDateMs), ZoneId.of("UTC"))
    val endDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(program.endUtcMillis), ZoneId.of("UTC"))
    val durationSec = ((program.endUtcMillis - program.startUtcMillis) / 1000L).coerceAtLeast(1L)
    val templated = decodeM3uEntities(source)
        .replaceDurationScalePlaceholders(durationSec)
        .replaceDatePatternPlaceholders("start", startDt)
        .replaceDatePatternPlaceholders("end", endDt)
        .replace("{utc}", startUnix.toString())
        .replace("\${start}", startUnix.toString())
        .replace("{start}", startUnix.toString())
        .replace("\$start", startUnix.toString())
        .replace("{timestamp}", nowUnix.toString())
        .replace("\${timestamp}", nowUnix.toString())
        .replace("\$timestamp", nowUnix.toString())
        .replace("{lutc}", nowUnix.toString())
        .replace("\${lutc}", nowUnix.toString())
        .replace("\$lutc", nowUnix.toString())
        .replace("\${end}", endUnix.toString())
        .replace("{end}", endUnix.toString())
        .replace("\$end", endUnix.toString())
        .replace("{duration}", durationMin.toString())
        .replace("\${duration}", durationMin.toString())
        .replace("\$duration", durationMin.toString())
        .replace("{duration_sec}", durationSec.toString())
        .replace("\${duration_sec}", durationSec.toString())
        .replace("{channel}", streamId?.toString().orEmpty())
        .replace("\${channel}", streamId?.toString().orEmpty())
        .replace("\$channel", streamId?.toString().orEmpty())
        .replace("{channel_id}", streamId?.toString().orEmpty())
        .replace("\${channel_id}", streamId?.toString().orEmpty())
        .replace("\$channel_id", streamId?.toString().orEmpty())
        .replace("{stream}", streamId?.toString().orEmpty())
        .replace("\${stream}", streamId?.toString().orEmpty())
        .replace("\$stream", streamId?.toString().orEmpty())
        .replace("{stream_id}", streamId?.toString().orEmpty())
        .replace("\${stream_id}", streamId?.toString().orEmpty())
        .replace("\$stream_id", streamId?.toString().orEmpty())
        .replace("{Y}", startDt.format(IptvRepoDateRegexes.YEAR_PATTERN))
        .replace("{m}", startDt.format(IptvRepoDateRegexes.MONTH_PATTERN))
        .replace("{d}", startDt.format(IptvRepoDateRegexes.DAY_PATTERN))
        .replace("{H}", startDt.format(IptvRepoDateRegexes.HOUR_PATTERN))
        .replace("{M}", startDt.format(IptvRepoDateRegexes.MIN_PATTERN))
        .replace("{S}", startDt.format(IptvRepoDateRegexes.SEC_PATTERN))
        .replace("{start:Y}", startDt.format(IptvRepoDateRegexes.YEAR_PATTERN))
        .replace("{start:m}", startDt.format(IptvRepoDateRegexes.MONTH_PATTERN))
        .replace("{start:d}", startDt.format(IptvRepoDateRegexes.DAY_PATTERN))
        .replace("{start:H}", startDt.format(IptvRepoDateRegexes.HOUR_PATTERN))
        .replace("{start:M}", startDt.format(IptvRepoDateRegexes.MIN_PATTERN))
        .replace("{start:S}", startDt.format(IptvRepoDateRegexes.SEC_PATTERN))
        .replace("{end:Y}", endDt.format(IptvRepoDateRegexes.YEAR_PATTERN))
        .replace("{end:m}", endDt.format(IptvRepoDateRegexes.MONTH_PATTERN))
        .replace("{end:d}", endDt.format(IptvRepoDateRegexes.DAY_PATTERN))
        .replace("{end:H}", endDt.format(IptvRepoDateRegexes.HOUR_PATTERN))
        .replace("{end:M}", endDt.format(IptvRepoDateRegexes.MIN_PATTERN))
        .replace("{end:S}", endDt.format(IptvRepoDateRegexes.SEC_PATTERN))
    return when {
        templated.startsWith("http://", ignoreCase = true) || templated.startsWith("https://", ignoreCase = true) -> templated
        templated.startsWith("/") -> channel.streamUrl.toHttpUrlOrNull()?.let { parsed ->
            buildString {
                append(parsed.scheme)
                append("://")
                append(parsed.host)
                if (parsed.port != if (parsed.scheme == "https") 443 else 80) {
                    append(":${parsed.port}")
                }
                append(templated)
            }
        } ?: templated
        templated.startsWith("?") -> channel.streamUrl.substringBefore('?') + templated
        templated.startsWith("&") -> channel.streamUrl + templated
        else -> templated
    }
}

private fun decodeM3uEntities(value: String): String {
    return value
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#34;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
}

private fun String.replaceDurationScalePlaceholders(durationSec: Long): String {
    return DURATION_SCALE_REGEX.replace(this) { match ->
        val divisor = (match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: match.groupValues.getOrNull(2))
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
            ?: return@replace match.value
        (durationSec / divisor).coerceAtLeast(1L).toString()
    }
}

private fun String.replaceDatePatternPlaceholders(key: String, dateTime: LocalDateTime): String {
    val regex = IptvRepoDateRegexes.getDatePatternRegex(key)
    return regex.replace(this) { match ->
        val pattern = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: match.groupValues.getOrNull(2)
            ?: return@replace match.value
        if (pattern in setOf("Y", "m", "d", "H", "M", "S")) {
            return@replace match.value
        }
        try {
            dateTime.format(IptvRepoDateRegexes.formatterFor(pattern))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            match.value
        }
    }
}

private fun buildXtreamTimeshiftPathUrl(
    creds: XtreamCredentials,
    streamId: Int,
    startStr: String,
    durationMin: Long,
    extension: String? = "ts"
): String {
    val encodedUser = urlEncodePathSegment(creds.username)
    val encodedPass = urlEncodePathSegment(creds.password)
    val suffix = extension?.let { ".$it" }.orEmpty()
    return "${creds.baseUrl}/timeshift/$encodedUser/$encodedPass/$durationMin/${urlEncodeTimeshiftStart(startStr)}/$streamId$suffix"
}

private fun buildXtreamTimeshiftQueryUrl(
    creds: XtreamCredentials,
    streamId: Int,
    startStr: String,
    durationMin: Long,
    includeStreamingPrefix: Boolean,
    streamParameter: String = "stream"
): String {
    val path = if (includeStreamingPrefix) "streaming/timeshift.php" else "timeshift.php"
    return "${creds.baseUrl}/$path?username=${urlEncodeQuery(creds.username)}" +
        "&password=${urlEncodeQuery(creds.password)}" +
        "&$streamParameter=$streamId&start=${urlEncodeQuery(startStr)}&duration=$durationMin"
}

private data class PlaybackProbeResult(
    val statusCode: Int,
    val isPlayable: Boolean,
    val reason: String
)

private fun IptvRepository.probePlaybackUrl(url: String, headers: Map<String, String>): PlaybackProbeResult? {
    val ranged = executePlaybackProbe(url, headers, useRange = true)
    if (ranged == null || ranged.isPlayable) return ranged
    if (ranged.statusCode in setOf(405, 416)) {
        val normal = executePlaybackProbe(url, headers, useRange = false)
        if (normal?.isPlayable == true) return normal.copy(reason = "ok-no-range")
        return normal ?: ranged
    }
    return ranged
}

private fun IptvRepository.executePlaybackProbe(
    url: String,
    headers: Map<String, String>,
    useRange: Boolean
): PlaybackProbeResult? {
    return runCatching {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", headers["User-Agent"] ?: OkHttpProvider.userAgentOr(IPTV_USER_AGENT))
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .get()
        if (useRange) {
            builder.header("Range", "bytes=0-0")
        }
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank() && !name.equals("Range", ignoreCase = true)) {
                builder.header(name, value)
            }
        }
        catchupProbeHttpClient.newCall(builder.build()).execute().use { response ->
            val statusCode = response.code
            if (statusCode !in 200..399) {
                return@use PlaybackProbeResult(statusCode, isPlayable = false, reason = "http")
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                return@use PlaybackProbeResult(statusCode, isPlayable = false, reason = "content-type:$contentType")
            }

            PlaybackProbeResult(statusCode, isPlayable = true, reason = "ok")
        }
    }.getOrNull()
}

internal fun redactIptvUrl(url: String): String {
    val withoutQuerySecrets = URL_QUERY_SECRETS_REGEX.replace(url) { match -> "${match.groupValues[1]}***" }

    return URL_PATH_SECRETS_REGEX
        .replace(withoutQuerySecrets) { match ->
            "${match.groupValues[1]}***/***${match.groupValues[4]}"
        }
        .take(260)
}

internal fun urlEncodeQuery(value: String): String =
    java.net.URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

private fun urlEncodePathSegment(value: String): String =
    urlEncodeQuery(value).replace("%2F", "%252F")

private fun urlEncodeTimeshiftStart(value: String): String =
    urlEncodeQuery(value).replace("%3A", ":")
