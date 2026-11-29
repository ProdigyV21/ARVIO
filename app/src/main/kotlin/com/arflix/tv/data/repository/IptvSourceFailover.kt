package com.arflix.tv.data.repository

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * Backup server addresses for one M3U/Xtream source.
 *
 * A source keeps its main URL plus up to [MAX_BACKUP_URLS] backups. The main URL is
 * always what is saved and what channels are stored with, so channel ids, favorites
 * and the disk cache never change when a backup is used. A backup is only ever an
 * in-memory choice: stream and catch-up URLs are moved from whichever configured
 * server they point at onto the chosen one just before playback.
 */
internal object IptvSourceFailover {
    const val MAX_BACKUP_URLS = 5

    private val usernameKeys = listOf("username", "user", "uname")
    private val passwordKeys = listOf("password", "pass", "pwd")
    private val xtreamStreamPrefixes = setOf("live", "movie", "series", "timeshift")

    /** Main URL first, then the backups, blank and repeated addresses left out. */
    fun candidates(primary: String, backups: List<String>?): List<String> {
        val main = primary.trim()
        if (main.isEmpty()) return emptyList()
        val list = ArrayList<String>(1 + (backups?.size ?: 0))
        list += main
        backups.orEmpty().forEach { raw ->
            @Suppress("SENSELESS_COMPARISON")
            val url = raw?.trim().orEmpty()
            if (url.isNotEmpty() && list.none { it.equals(url, ignoreCase = true) }) list += url
        }
        return list.take(1 + MAX_BACKUP_URLS)
    }

    /**
     * Moves [url] from the configured server it points at onto [target]'s server,
     * swapping an Xtream login in the path or query when the two servers use different
     * ones. Returns [url] unchanged when it already points at [target], and null when it
     * points at none of [candidates] (a CDN or another host the source does not own).
     */
    fun rewrite(url: String, candidates: List<String>, target: String): String? {
        val parsed = url.trim().toHttpUrlOrNull() ?: return null
        val targetUrl = target.toHttpUrlOrNull() ?: return null
        val source = candidates.firstOrNull { candidate ->
            candidate.toHttpUrlOrNull()?.let { sameServer(it, parsed) } == true
        } ?: return null
        val sourceUrl = source.toHttpUrlOrNull() ?: return null
        if (sameServer(sourceUrl, targetUrl) && loginOf(sourceUrl) == loginOf(targetUrl)) return url

        val builder = parsed.newBuilder()
            .scheme(targetUrl.scheme)
            .host(targetUrl.host)
            .port(targetUrl.port)
        val from = loginOf(sourceUrl)
        val to = loginOf(targetUrl)
        if (from != null && to != null && from != to) {
            if (parsed.querySize > 0) {
                // Rebuilt in order: some panels read their parameters by position.
                builder.query(null)
                for (i in 0 until parsed.querySize) {
                    val name = parsed.queryParameterName(i)
                    val value = parsed.queryParameterValue(i)
                    val key = name.lowercase(Locale.US)
                    val swapped = when {
                        key in usernameKeys && value == from.first -> to.first
                        key in passwordKeys && value == from.second -> to.second
                        else -> value
                    }
                    builder.addQueryParameter(name, swapped)
                }
            }
            val segments = parsed.pathSegments
            for (i in 0 until segments.size - 1) {
                if (segments[i] == from.first && segments[i + 1] == from.second) {
                    builder.setPathSegment(i, to.first)
                    builder.setPathSegment(i + 1, to.second)
                    break
                }
            }
        }
        return builder.build().toString()
    }

    /**
     * [playlist] pointed at [target]: the M3U/Xtream address and any guide address on
     * the main server move to the backup. The id stays, so channels keep their ids.
     */
    fun playlistOn(playlist: IptvPlaylistEntry, target: String): IptvPlaylistEntry {
        val candidates = candidates(playlist.m3uUrl, playlist.backupUrls)
        @Suppress("SENSELESS_COMPARISON", "UNNECESSARY_SAFE_CALL")
        val epgUrls = playlist.epgUrls?.map { rewrite(it, candidates, target) ?: it }.orEmpty()
        @Suppress("SENSELESS_COMPARISON", "UNNECESSARY_SAFE_CALL")
        val epgUrl = playlist.epgUrl?.let { rewrite(it, candidates, target) ?: it }.orEmpty()
        return playlist.copy(m3uUrl = target, epgUrl = epgUrl, epgUrls = epgUrls)
    }

    /** The next server to try after [current], wrapping to the main URL; null without backups. */
    fun next(candidates: List<String>, current: String?): String? {
        if (candidates.size < 2) return null
        val index = candidates.indexOfFirst { it == current }.coerceAtLeast(0)
        return candidates[(index + 1) % candidates.size]
    }

    /**
     * Backup URLs typed in the source form, one per line. For an Xtream source a bare
     * server address gets the form's username and password, the way the main server
     * field does; full playlist URLs are kept as typed.
     */
    fun fromFormInput(text: String, xtreamUser: String, xtreamPass: String): List<String> {
        val hasXtream = xtreamUser.isNotBlank() && xtreamPass.isNotBlank()
        return text.split('\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
                if (hasXtream && isBareServer(line)) "$line ${xtreamUser.trim()} ${xtreamPass.trim()}" else line
            }
            .distinct()
            .take(MAX_BACKUP_URLS)
    }

    /** Saved backups as the form shows them: Xtream backups with the form's login as bare servers. */
    fun toFormInput(backups: List<String>?, xtreamUser: String, xtreamPass: String): String =
        backups.orEmpty().joinToString("\n") { url ->
            val parsed = url.toHttpUrlOrNull()
            val login = parsed?.let(::loginOf)
            if (parsed != null && login == (xtreamUser.trim() to xtreamPass.trim()) &&
                parsed.encodedPath.endsWith("/get.php")
            ) {
                val defaultPort = HttpUrl.defaultPort(parsed.scheme)
                buildString {
                    append(parsed.scheme).append("://").append(parsed.host)
                    if (parsed.port != defaultPort) append(':').append(parsed.port)
                    append(parsed.encodedPath.removeSuffix("/get.php"))
                }
            } else {
                url
            }
        }

    private fun isBareServer(line: String): Boolean {
        if (line.any { it.isWhitespace() }) return false
        val withScheme = if (line.contains("://")) line else "http://$line"
        val parsed = withScheme.toHttpUrlOrNull() ?: return false
        return parsed.querySize == 0 && !parsed.encodedPath.endsWith(".php") &&
            !parsed.encodedPath.contains(".m3u", ignoreCase = true)
    }

    private fun sameServer(a: HttpUrl, b: HttpUrl): Boolean =
        a.host.equals(b.host, ignoreCase = true) && a.port == b.port

    /** Username/password of an Xtream address, from its query or a /live/user/pass/ path. */
    private fun loginOf(url: HttpUrl): Pair<String, String>? {
        val user = usernameKeys.firstNotNullOfOrNull { url.queryParameter(it)?.takeIf(String::isNotBlank) }
        val pass = passwordKeys.firstNotNullOfOrNull { url.queryParameter(it)?.takeIf(String::isNotBlank) }
        if (user != null && pass != null) return user to pass
        val segments = url.pathSegments
        if (segments.size >= 4 && segments[0].lowercase(Locale.US) in xtreamStreamPrefixes) {
            return segments[1] to segments[2]
        }
        return null
    }
}
