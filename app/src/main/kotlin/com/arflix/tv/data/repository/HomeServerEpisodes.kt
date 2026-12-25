package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Episode
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * An episode as a home server files it. Season and episode number are missing when the file is
 * named by air date only, which is common for daily shows.
 */
internal data class ServerEpisode(
    val itemId: String,
    val season: Int?,
    val episode: Int?,
    val airDate: String,
    val title: String,
    val tmdbId: Int? = null,
    val overview: String = "",
    val stillUrl: String? = null,
    val runtimeMinutes: Int = 0
)

/** A server episode TMDB does not list, with the season and number ARVIO shows it under. */
internal data class PlacedServerEpisode(val season: Int, val episode: Int, val source: ServerEpisode)

/**
 * Pairs the episodes of a show on a home server with TMDB's (issue #1170).
 *
 * Season and episode numbers are the first thing to go by, except for daily shows: with hundreds
 * of episodes a year, TMDB and the server's own source count them differently, so the same number
 * is usually another episode. There the air date, which both sides agree on, comes first.
 */
internal object HomeServerEpisodeMatcher {
    private const val DAILY_MIN_AIR_DATES = 10
    private const val DAILY_MAX_GAP_DAYS = 3L
    private const val SAME_EPISODE_MAX_DAYS = 7L
    private val NUMBERED_TITLE = Regex("^(?:[a-z]+ )?(\\d+)$")
    private val DATED_TITLE = Regex("^(?:[a-z]+ )?\\d+(?: \\d+)+$")

    data class Assignment(
        /** Server episodes by TMDB season and episode number. */
        val matched: Map<Pair<Int, Int>, List<ServerEpisode>>,
        /** Server episodes that are not on TMDB. */
        val unmatched: List<ServerEpisode>
    )

    /** Whether a show airs (almost) every day, judged by the usual gap between its air dates. */
    fun airsDaily(airDates: Collection<String>): Boolean {
        val days = airDates.mapNotNull(::epochDay).distinct().sorted()
        if (days.size < DAILY_MIN_AIR_DATES) return false
        val gaps = days.zipWithNext { a, b -> b - a }.sorted()
        return gaps[gaps.size / 2] <= DAILY_MAX_GAP_DAYS
    }

    fun assign(
        tmdb: List<Episode>,
        server: List<ServerEpisode>,
        daily: Boolean = airsDaily(tmdb.map { it.airDate })
    ): Assignment {
        // Versions of one episode share its number; without a number every file stands alone.
        val groups = server.groupBy { item ->
            if (item.season != null && item.episode != null) "${item.season}:${item.episode}" else "id:${item.itemId}"
        }.values
        val openEpisodes = LinkedHashMap<Pair<Int, Int>, Episode>()
        tmdb.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            .forEach { openEpisodes[it.seasonNumber to it.episodeNumber] = it }
        val openGroups = LinkedHashSet(
            groups.sortedWith(compareBy({ it[0].airDate }, { it[0].season ?: 0 }, { it[0].episode ?: 0 }, { it[0].title }))
        )
        val matched = HashMap<Pair<Int, Int>, List<ServerEpisode>>()

        fun claim(episode: Episode, group: List<ServerEpisode>) {
            val key = episode.seasonNumber to episode.episodeNumber
            matched[key] = matched[key].orEmpty() + group
            openEpisodes.remove(key)
            openGroups.remove(group)
        }

        val byTmdbId = tmdb.filter { it.id > 0 }.associateBy { it.id }
        openGroups.toList().forEach { group ->
            group.firstNotNullOfOrNull { byTmdbId[it.tmdbId] }?.let { claim(it, group) }
        }

        fun claimByNumber(accept: (Episode, ServerEpisode) -> Boolean) = openGroups.toList().forEach { group ->
            val item = group[0]
            val episode = openEpisodes[(item.season ?: return@forEach) to (item.episode ?: return@forEach)]
            if (episode != null && accept(episode, item)) claim(episode, group)
        }
        claimByNumber { episode, item -> !daily || (sameAirDate(episode, item) ?: sameTitle(episode, item)) }

        val episodesByDate = openEpisodes.values.filter { epochDay(it.airDate) != null }.groupBy { it.airDate }
        openGroups.filter { epochDay(it[0].airDate) != null }.groupBy { it[0].airDate }.forEach { (date, dated) ->
            val episodes = episodesByDate[date].orEmpty().toMutableList()
            val rest = dated.toMutableList()
            dated.forEach { group ->
                episodes.firstOrNull { sameTitle(it, group[0]) }?.let {
                    claim(it, group)
                    episodes.remove(it)
                    rest.remove(group)
                }
            }
            episodes.zip(rest).forEach { (episode, group) -> claim(episode, group) }
        }

        val groupsByTitle = openGroups.groupBy { titleKey(it[0].title) }
        openEpisodes.values.toList().groupBy { titleKey(it.name) }.forEach { (key, episodes) ->
            val episode = episodes.singleOrNull() ?: return@forEach
            val group = groupsByTitle[key ?: return@forEach]?.singleOrNull() ?: return@forEach
            if (sameTitle(episode, group[0]) && !contradicts(episode, group[0])) claim(episode, group)
        }

        if (daily) claimByNumber { episode, item -> !contradicts(episode, item) }
        return Assignment(matched, openGroups.flatten())
    }

    /**
     * Gives every server episode TMDB lacks a place in the TMDB seasons. It keeps its own number
     * where that is free; otherwise it joins the season it aired in, numbered after everything
     * TMDB and the server already have there. Specials are left out, ARVIO has no list for them.
     */
    fun place(
        tmdb: List<Episode>,
        server: List<ServerEpisode>,
        daily: Boolean = airsDaily(tmdb.map { it.airDate })
    ): List<PlacedServerEpisode> {
        val lastSeason = tmdb.maxOfOrNull { it.seasonNumber }?.takeIf { it > 0 } ?: return emptyList()
        val extras = assign(tmdb, server, daily).unmatched.filter { it.season != 0 }
        if (extras.isEmpty()) return emptyList()

        // The season bar runs from 1 without gaps, so a season like "2024" cannot be shown there.
        val ownSeasons = extras.filter { it.episode != null }.mapNotNullTo(HashSet()) { it.season }
        var lastOwnSeason = lastSeason
        while (lastOwnSeason + 1 in ownSeasons) lastOwnSeason++

        val taken = tmdb.mapTo(HashSet()) { it.seasonNumber to it.episodeNumber }
        val placed = ArrayList<PlacedServerEpisode>()
        val seen = HashSet<Pair<Int, Int>>()
        val byDate = extras.filter { item ->
            val season = item.season
            val episode = item.episode
            if (season == null || episode == null || season !in 1..lastOwnSeason || episode < 1 ||
                season to episode in taken
            ) return@filter true
            if (seen.add(season to episode)) placed += PlacedServerEpisode(season, episode, item)
            false
        }

        val seasonStarts = tmdb.filter { it.seasonNumber > 0 && epochDay(it.airDate) != null }
            .groupBy { it.seasonNumber }
            .mapValues { (_, episodes) -> episodes.minOf { it.airDate } }
        val lastNumber = HashMap<Int, Int>()
        (taken + server.mapNotNull { item -> item.season?.let { s -> item.episode?.let { s to it } } })
            .forEach { (season, episode) -> lastNumber.merge(season, episode, ::maxOf) }
        val placedNumbers = HashMap<Pair<Int, Int>, Pair<Int, Int>>()
        byDate.sortedWith(compareBy({ it.airDate }, { it.season ?: 0 }, { it.episode ?: 0 }, { it.title })).forEach { item ->
            val own = item.season?.let { s -> item.episode?.let { s to it } }
            // A second version of an episode that already has its place.
            if (own != null && own in placedNumbers) return@forEach
            val season = seasonStarts.filterValues { epochDay(item.airDate) != null && it <= item.airDate }
                .maxByOrNull { it.value }?.key
                ?: if (epochDay(item.airDate) != null) seasonStarts.minByOrNull { it.value }?.key ?: lastSeason else lastSeason
            val number = (lastNumber[season] ?: 0) + 1
            lastNumber[season] = number
            placed += PlacedServerEpisode(season, number, item)
            if (own != null) placedNumbers[own] = season to number
        }
        return placed.sortedWith(compareBy({ it.season }, { it.episode }))
    }

    /** Null when either side has no air date. */
    private fun sameAirDate(episode: Episode, item: ServerEpisode): Boolean? {
        val wanted = epochDay(episode.airDate) ?: return null
        val offered = epochDay(item.airDate) ?: return null
        return wanted == offered || (sameTitle(episode, item) && abs(wanted - offered) <= SAME_EPISODE_MAX_DAYS)
    }

    /** Aired too far apart to be one episode. */
    private fun contradicts(episode: Episode, item: ServerEpisode): Boolean {
        val wanted = epochDay(episode.airDate) ?: return false
        val offered = epochDay(item.airDate) ?: return false
        return abs(wanted - offered) > SAME_EPISODE_MAX_DAYS
    }

    /** "Episode 12" for number 12 on both sides says nothing beyond the number itself. */
    private fun sameTitle(episode: Episode, item: ServerEpisode): Boolean {
        val key = titleKey(episode.name) ?: return false
        if (key != titleKey(item.title)) return false
        val number = key.removePrefix(NUMBER_KEY).toIntOrNull().takeIf { key.startsWith(NUMBER_KEY) } ?: return true
        return number != episode.episodeNumber || number != item.episode
    }

    /** "Folge 7890" and "Episode 7890" are the same title; a date as title is none. */
    fun titleKey(title: String): String? {
        val normalized = HomeServerMatcher.normalizeTitle(title)
            .ifBlank { title.trim().lowercase(Locale.ROOT) }
            .ifBlank { return null }
        NUMBERED_TITLE.find(normalized)?.let { return NUMBER_KEY + it.groupValues[1].trimStart('0') }
        return normalized.takeUnless { DATED_TITLE.matches(it) }
    }

    private const val NUMBER_KEY = "#"

    private fun epochDay(date: String): Long? =
        if (date.length < 10) null else runCatching { LocalDate.parse(date.take(10)).toEpochDay() }.getOrNull()
}
