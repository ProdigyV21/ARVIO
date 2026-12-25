package com.arflix.tv.data.repository

import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.StreamSource
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val iptvMovieSourcePrefsKey = "movie_source_map"
private const val iptvMovieSourceTtlMs = 24 * 60 * 60_000L

internal object IptvIdSentinels {
    const val IMDB_NONE: String = "tt0"
    const val TMDB_NONE: Int = 0

    fun normalizeImdb(id: String?): String {
        val trimmed = id?.trim()?.lowercase(Locale.US).orEmpty()
        if (trimmed.isBlank()) return IMDB_NONE
        if (!trimmed.startsWith("tt")) return IMDB_NONE
        if (trimmed.length < 3) return IMDB_NONE
        return trimmed
    }

    fun normalizeTmdb(id: Int?): Int = id?.takeIf { it > 0 } ?: TMDB_NONE

    fun normalizeTmdb(id: String?): Int {
        val raw = id?.trim().orEmpty()
        if (raw.isBlank()) return TMDB_NONE
        return raw.toIntOrNull()?.takeIf { it > 0 } ?: TMDB_NONE
    }

    fun isReal(imdb: String): Boolean = imdb.isNotBlank() && imdb != IMDB_NONE
    fun isReal(tmdb: Int): Boolean = tmdb > 0
}

// ── Movie source cache (persistent, profile-scoped, 24h TTL) ────────────

internal data class CachedIptvMovieSources(
    val sources: List<StreamSource>,
    val savedAtMs: Long,
    val credsFingerprint: String
)

private data class PersistedMovieSourceCache(
    val items: Map<String, CachedIptvMovieSources> = emptyMap()
)

private fun IptvRepository.hydrateIptvMovieSourceCache() {
    if (iptvMovieSourceCacheHydrated) return
    // Deserialize outside the lock so concurrent callers don't queue on the monitor
    // waiting for a potentially large JSON parse.
    val loaded: Map<String, CachedIptvMovieSources> = try {
        val raw = iptvMovieSourcePrefs.getString(iptvMovieSourcePrefsKey, null)
        if (!raw.isNullOrBlank()) gson.fromJson(raw, PersistedMovieSourceCache::class.java)?.items else null
    } catch (_: Exception) {
        null
    }.orEmpty()
    synchronized(iptvMovieSourceLock) {
        if (iptvMovieSourceCacheHydrated) return
        iptvMovieSourceMemory.putAll(loaded)
        iptvMovieSourceCacheHydrated = true
    }
}

internal fun iptvMovieSourceCacheKey(
    profileIdHash: String,
    imdbId: String?,
    tmdbId: Int?,
    title: String,
    year: Int?
): String? {
    val imdb = IptvIdSentinels.normalizeImdb(imdbId)
    val tmdb = IptvIdSentinels.normalizeTmdb(tmdbId)
    val titleKey = if (IptvIdSentinels.isReal(imdb) || IptvIdSentinels.isReal(tmdb)) {
        ""
    } else {
        val canonical = toCanonicalTitleKey(title)
        // For title-only matches, append year to disambiguate remakes
        // (e.g., Dune 1984 vs Dune 2021)
        val resolvedYear = year ?: parseYear(title)
        if (canonical.isNotBlank() && resolvedYear != null) {
            "$canonical|$resolvedYear"
        } else {
            canonical
        }
    }
    // No real id AND no title token → uncacheable (would collide).
    if (!IptvIdSentinels.isReal(imdb) && !IptvIdSentinels.isReal(tmdb) && titleKey.isBlank()) {
        return null
    }
    return "$profileIdHash|$imdb|$tmdb|$titleKey"
}

internal fun IptvRepository.profileIdHash(): String {
    val raw = try { profileManager.getProfileIdSync() } catch (_: Exception) { "default" }
    cachedProfileIdHashPair?.let { (cachedRaw, cachedHash) ->
        if (cachedRaw == raw) return cachedHash
    }
    val hash = MessageDigest.getInstance("MD5").digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(12)
    cachedProfileIdHashPair = raw to hash
    return hash
}

internal fun IptvRepository.lookupCachedMovieSources(
    key: String,
    credsFingerprint: String
): List<StreamSource>? {
    hydrateIptvMovieSourceCache()
    val entry = synchronized(iptvMovieSourceLock) { iptvMovieSourceMemory[key] } ?: return null
    if (entry.credsFingerprint != credsFingerprint) return null
    if (entry.sources.isEmpty()) return null
    if (System.currentTimeMillis() - entry.savedAtMs > iptvMovieSourceTtlMs) return null
    return entry.sources
}

internal fun IptvRepository.storeCachedMovieSources(
    key: String,
    sources: List<StreamSource>,
    credsFingerprint: String
) {
    if (sources.isEmpty()) return
    hydrateIptvMovieSourceCache()
    synchronized(iptvMovieSourceLock) {
        iptvMovieSourceMemory[key] = CachedIptvMovieSources(
            sources = sources,
            savedAtMs = System.currentTimeMillis(),
            credsFingerprint = credsFingerprint
        )
    }
    scheduleIptvMovieSourceCachePersist()
}

private fun IptvRepository.scheduleIptvMovieSourceCachePersist() {
    synchronized(iptvPersistLock) {
        iptvMovieSourcePersistJob?.cancel()
        iptvMovieSourcePersistJob = iptvCacheScope.launch {
            delay(2_000L)
            val snapshot = synchronized(iptvMovieSourceLock) {
                PersistedMovieSourceCache(iptvMovieSourceMemory.toMap())
            }
            runCatching {
                iptvMovieSourcePrefs.edit()
                    .putString(iptvMovieSourcePrefsKey, gson.toJson(snapshot))
                    .apply()
            }
        }
    }
}

internal fun IptvRepository.clearIptvMovieSourceCache() {
    synchronized(iptvMovieSourceLock) {
        iptvMovieSourceMemory.clear()
    }
    runCatching { iptvMovieSourcePrefs.edit().remove(iptvMovieSourcePrefsKey).apply() }
    synchronized(iptvPersistLock) { iptvMovieSourcePersistJob?.cancel() }
}
