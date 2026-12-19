package com.arflix.tv.util

import com.arflix.tv.data.model.MediaType

/**
 * A user's own poster service, written as a URL template (issue #1209), for example
 * `https://example.com/{type}/{shape}/{imdb}.jpg`.
 *
 * Placeholders:
 * - `{type}`: `movie` or `series`
 * - `{tmdbtype}`: `movie` or `tv` (TMDB's own word)
 * - `{shape}`: `poster` or `landscape`
 * - `{id}` and `{tmdb}`: the TMDB id
 * - `{imdb}`: the IMDb id (`tt…`)
 *
 * The template only changes which picture a card loads; the stored TMDB artwork stays the
 * fallback, so a 404 from the poster service shows the normal poster.
 */
object CustomPosterTemplate {
    /** Profile-scoped preference name (stored as `profile_<id>_custom_poster_template`). */
    const val PREF_NAME = "custom_poster_template"

    private val idTokens = listOf("{id}", "{tmdb}", "{imdb}")
    private val knownTokens = Regex("""\{(type|tmdbtype|shape|id|tmdb|imdb)\}""", RegexOption.IGNORE_CASE)

    /** Trimmed template, or "" when [raw] is not a usable template. */
    fun normalize(raw: String?): String {
        val value = raw?.trim().orEmpty()
        return if (isValid(value)) value else ""
    }

    /** True when [template] is an http(s) URL that names the title by at least one id placeholder. */
    fun isValid(template: String): Boolean {
        val value = template.trim()
        if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val lower = value.lowercase()
        return idTokens.any { lower.contains(it) }
    }

    fun needsImdb(template: String): Boolean = template.contains("{imdb}", ignoreCase = true)

    /** A landscape card only uses the template when it can ask for a landscape picture. */
    fun supportsLandscape(template: String): Boolean = template.contains("{shape}", ignoreCase = true)

    /**
     * The URL for one title, or null when the template can't be filled in (no template, no
     * TMDB id, an IMDb placeholder without a known IMDb id, or a landscape slot the template
     * has no shape for).
     */
    fun build(
        template: String,
        mediaType: MediaType,
        tmdbId: Int,
        imdbId: String?,
        landscape: Boolean,
    ): String? {
        if (template.isBlank() || tmdbId <= 0) return null
        if (landscape && !supportsLandscape(template)) return null
        val imdb = imdbId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
        if (needsImdb(template) && imdb == null) return null
        return knownTokens.replace(template) { match ->
            when (match.groupValues[1].lowercase()) {
                "type" -> if (mediaType == MediaType.TV) "series" else "movie"
                "tmdbtype" -> if (mediaType == MediaType.TV) "tv" else "movie"
                "shape" -> if (landscape) "landscape" else "poster"
                "id", "tmdb" -> tmdbId.toString()
                "imdb" -> imdb.orEmpty()
                else -> match.value
            }
        }
    }
}
