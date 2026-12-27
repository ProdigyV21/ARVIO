package com.arflix.tv.data.model

import com.arflix.tv.data.api.TmdbMediaItem
import java.net.URLDecoder
import java.time.LocalDate

/**
 * What a catalog made by the Premium assistant shows. It is an ordinary TMDB catalog whose
 * `sourceRef` says it all, so it syncs like any other row and needs no Premium to load:
 *
 *  - `tmdb:titles:t1399,m603`: these titles in this order (t = series, m = film)
 *  - `tmdb:discover:tv?with_genres=18&sort_by=popularity.desc`: a live TMDB list. Film and series
 *    parts are joined by "|"; `limit` on the first part caps the whole list and the date "today"
 *    means the day it is loaded. `sort_by=trending.day` (or `.week`) is TMDB's trending list
 *    instead; TMDB cannot filter that one, so [Part.keeps] does.
 *
 * `hide_watched=1` on the first part, or `hide_watched` as the last title, leaves out what the
 * profile has already seen ([hideWatched]).
 *
 * Written by resolver-worker/src/assistantCatalogs.ts and read by ARVIO Web too (lib/assistantCatalogRef.ts).
 */
sealed interface AssistantCatalogRef {
    val hideWatched: Boolean

    data class Titles(val refs: List<Pair<MediaType, Int>>, override val hideWatched: Boolean = false) : AssistantCatalogRef
    data class Discover(val parts: List<Part>, val limit: Int?, override val hideWatched: Boolean = false) : AssistantCatalogRef
    data class Part(val mediaType: String, val sortBy: String, val params: Map<String, String>) {
        /** "day" or "week" for a trending list. */
        val trendingWindow: String? get() = sortBy.removePrefix("trending.").takeIf { it != sortBy }

        /** The filters of a trending list, applied by hand as the server did for the preview (keeps() there). */
        fun keeps(title: TmdbMediaItem): Boolean {
            fun ids(key: String) = params[key]?.split(',', '|')?.mapNotNull { it.toIntOrNull() }.orEmpty()
            val genres = ids("with_genres")
            val date = title.releaseDate?.ifBlank { null } ?: title.firstAirDate.orEmpty()
            val from = params["primary_release_date.gte"] ?: params["first_air_date.gte"]
            val to = params["primary_release_date.lte"] ?: params["first_air_date.lte"]
            return (genres.isEmpty() || if ('|' in params.getValue("with_genres")) genres.any { it in title.genreIds } else title.genreIds.containsAll(genres)) &&
                ids("without_genres").none { it in title.genreIds } &&
                params["with_original_language"].let { it == null || it == title.originalLanguage } &&
                (from == null || date >= from) &&
                (to == null || (date.isNotEmpty() && date <= to)) &&
                title.voteAverage >= (params["vote_average.gte"]?.toFloatOrNull() ?: 0f) &&
                title.voteCount >= (params["vote_count.gte"]?.toIntOrNull() ?: 0)
        }
    }

    companion object {
        private const val TITLES = "tmdb:titles:"
        private const val DISCOVER = "tmdb:discover:"
        private const val HIDE_WATCHED = "hide_watched"
        private const val MAX_TITLES = 200
        private val TITLE = Regex("([tm])([1-9]\\d{0,8})")
        private val SORT = Regex("[a-z_]+\\.(asc|desc)|trending\\.(day|week)")
        /** The only TMDB filters a synced reference may set. */
        private val PARAMS = setOf(
            "include_adult", "with_genres", "without_genres", "with_keywords", "with_companies", "with_networks",
            "with_people", "with_original_language", "with_origin_country", "vote_average.gte", "vote_count.gte",
            "primary_release_date.gte", "primary_release_date.lte", "first_air_date.gte", "first_air_date.lte",
            "with_runtime.gte", "with_runtime.lte",
        )

        fun isAssistantRef(sourceRef: String?): Boolean =
            sourceRef != null && (sourceRef.startsWith(TITLES) || sourceRef.startsWith(DISCOVER))

        fun parse(sourceRef: String?, today: LocalDate = LocalDate.now()): AssistantCatalogRef? {
            val raw = sourceRef?.trim().orEmpty()
            return when {
                raw.startsWith(TITLES) -> Titles(
                    raw.removePrefix(TITLES).split(',').mapNotNull { entry ->
                        val (kind, id) = TITLE.matchEntire(entry.trim())?.destructured ?: return@mapNotNull null
                        id.toIntOrNull()?.let { (if (kind == "t") MediaType.TV else MediaType.MOVIE) to it }
                    }.distinct().take(MAX_TITLES),
                    hideWatched = raw.endsWith(",$HIDE_WATCHED"),
                )
                raw.startsWith(DISCOVER) -> discover(raw.removePrefix(DISCOVER), today)
                else -> null
            }
        }

        private fun discover(raw: String, today: LocalDate): Discover? {
            var limit: Int? = null
            var hideWatched = false
            val parts = raw.split('|').take(2).map { part ->
                val mediaType = part.substringBefore('?')
                if (mediaType != "movie" && mediaType != "tv") return null
                val query = part.substringAfter('?', "").split('&').filter { '=' in it }.associate { pair ->
                    pair.substringBefore('=') to runCatching { URLDecoder.decode(pair.substringAfter('='), "UTF-8") }.getOrDefault("")
                }
                query["limit"]?.toIntOrNull()?.let { limit = it.coerceIn(1, MAX_TITLES) }
                if (query[HIDE_WATCHED] == "1") hideWatched = true
                Part(
                    mediaType = mediaType,
                    sortBy = query["sort_by"]?.takeIf { SORT.matches(it) } ?: "popularity.desc",
                    params = query.filterKeys { it in PARAMS }.filterValues { it.isNotBlank() }
                        .mapValues { (key, value) -> if (value == "today" && key.endsWith("_date.lte")) today.toString() else value },
                )
            }
            return Discover(parts, limit, hideWatched)
        }
    }
}
