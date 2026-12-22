package com.arflix.tv.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Manual VOD matching for Xtream playlists (issue #1218).
 *
 * The automatic lookup matches a TMDB title to a playlist entry by id, then by
 * normalized title and year. When a panel names the film differently enough
 * ("FR - Le Fabuleux Destin d'Amélie Poulain 4K" for "Amélie"), that lookup
 * finds nothing and the user had no way out. The details source list now
 * offers "Search in IPTV playlist": the user types a title, picks the right
 * entry, and that choice is stored per title so the next lookup offers it
 * straight away.
 */

/** One entry of a playlist's movie or series catalogue that a manual search found. */
data class IptvVodSearchHit(
    val sourceId: String,
    val providerName: String,
    val isSeries: Boolean,
    val itemId: Int,
    val name: String,
    val year: String? = null,
    val containerExtension: String? = null
)

/** A user's choice: this title plays from this movie (or series) of this playlist. */
data class IptvManualVodLink(
    val sourceId: String = "",
    val isSeries: Boolean = false,
    val itemId: Int = 0,
    val name: String = "",
    val containerExtension: String? = null,
    val savedAtMs: Long = 0L
)

internal object IptvManualVodMatch {
    const val MAX_RESULTS = 80
    private const val MAX_LINKS_PER_TITLE = 8

    /**
     * The key a manual link is stored under. TMDB id first, IMDb id second;
     * a title alone is too loose to bind a choice to, so it gets no key.
     */
    fun linkKey(profileId: String, isSeries: Boolean, tmdbId: Int?, imdbId: String?): String? {
        val kind = if (isSeries) "tv" else "movie"
        val profile = profileId.ifBlank { "default" }
        tmdbId?.takeIf { it > 0 }?.let { return "$profile|$kind|tmdb:$it" }
        val imdb = imdbId?.trim()?.lowercase()?.takeIf { it.startsWith("tt") && it.length > 2 }
        return imdb?.let { "$profile|$kind|imdb:$it" }
    }

    /**
     * Scores [name] against the user's query, both already normalized. Every
     * query word has to be in the name; an exact name beats a prefix, a prefix
     * beats a word somewhere in the middle, and shorter names win ties because
     * the extra words are usually tags ("4K", "MULTI", a language).
     * Returns null when the name does not match.
     */
    fun score(normalizedQuery: String, normalizedName: String): Int? {
        if (normalizedQuery.isBlank() || normalizedName.isBlank()) return null
        val queryTokens = normalizedQuery.split(' ').filter { it.isNotBlank() }
        if (queryTokens.isEmpty()) return null
        val nameTokens = normalizedName.split(' ').filter { it.isNotBlank() }
        val allPresent = queryTokens.all { q -> nameTokens.any { it == q || it.startsWith(q) } }
        if (!allPresent) return null
        val base = when {
            normalizedName == normalizedQuery -> 3000
            normalizedName.startsWith(normalizedQuery) -> 2000
            normalizedName.contains(normalizedQuery) -> 1500
            queryTokens.all { q -> nameTokens.any { it == q } } -> 1000
            else -> 500
        }
        return base - (nameTokens.size - queryTokens.size).coerceAtLeast(0) * 10
    }

    /**
     * Ranks [candidates] for a query: matching entries only, best first, at
     * most [limit]. [normalize] is the same normalizer the automatic matching
     * uses, so a search for "amelie" finds "Amélie".
     */
    fun <T> rank(
        query: String,
        candidates: Sequence<T>,
        nameOf: (T) -> String,
        normalize: (String) -> String,
        limit: Int = MAX_RESULTS
    ): List<T> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return emptyList()
        return candidates
            .mapNotNull { item ->
                val name = nameOf(item)
                score(normalizedQuery, normalize(name))?.let { item to it }
            }
            .sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenBy { nameOf(it.first).lowercase() })
            .take(limit)
            .map { it.first }
            .toList()
    }

    private val linkListType = object : TypeToken<List<IptvManualVodLink>>() {}.type

    fun decode(gson: Gson, raw: String?): List<IptvManualVodLink> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { gson.fromJson<List<IptvManualVodLink>>(raw, linkListType) }
            .getOrNull()
            .orEmpty()
            .filter { it.sourceId.isNotBlank() && it.itemId > 0 }
    }

    fun encode(gson: Gson, links: List<IptvManualVodLink>): String = gson.toJson(links)

    /** Adds [link]; it replaces an earlier choice for the same playlist. Newest first. */
    fun withLink(existing: List<IptvManualVodLink>, link: IptvManualVodLink): List<IptvManualVodLink> =
        (listOf(link) + existing.filterNot { it.sourceId == link.sourceId && it.isSeries == link.isSeries })
            .take(MAX_LINKS_PER_TITLE)
}
