package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StalkerVodLink
import com.arflix.tv.data.model.StreamSource
import java.util.Locale
import kotlinx.coroutines.flow.first

private const val maxStalkerSeasonsCacheEntries = 32
/**
 * How many shows of one portal are followed up with a season request when a
 * title score is all that identifies them. Portals do list a show twice
 * (language versions), and the user should get both, but an unbounded list
 * would turn one lookup into a request per near-miss.
 */
private const val maxStalkerSeriesBindings = 2
/**
 * The same cap for shows the portal identified by its own `tmdb_id`.
 *
 * Higher on purpose. A `tmdb_id` hit is proof rather than an estimate -
 * every such entry is a version of the wanted show, normally one per
 * language - and two was measured to be far too strict there. A portal
 * carrying "Breaking Bad" ten times, all of them with `tmdb_id` 1396, lists
 * German on place four and English on place five; a cap of two bound
 * Albanian and Arabic and never asked for either of the two the user could
 * watch. Six covers that list with a margin and still bounds the cost.
 */
private const val maxStalkerSeriesBindingsById = 6
/**
 * Season requests one lookup may spend beyond its binding limit.
 *
 * [bindStalkerSeriesShows] does not let a show that answers with no seasons
 * consume one of the places, so the walk needs an end of its own: a portal
 * with a long tail of such entries must not cost one request per entry.
 */
private const val maxStalkerSeriesBindingAttemptSlack = 2
/**
 * "Season 2", "Staffel 2", "S02", "Sezon 2", "2. Staffel" - the season word
 * may stand on either side of the number.
 */
private val STALKER_SEASON_WORD_REGEX = Regex(
    """\b(?:season|staffel|saison|temporada|stagione|sezon|seizoen|sezona|series|s)\s*[.:#-]?\s*(\d{1,3})\b""" +
        """|\b(\d{1,3})\s*[.:]?\s*(?:season|staffel|saison|temporada|stagione|sezon|seizoen|sezona)""",
    RegexOption.IGNORE_CASE
)
/** A season entry whose whole name is the number, e.g. "2" or "02". */
private val STALKER_SEASON_BARE_NUMBER_REGEX = Regex("""^\s*(\d{1,3})\s*$""")

// ── Stalker VOD (series/episodes) ───────────────────────────

/**
 * Stalker counterpart to [findEpisodeVodSourcesForCredentials].
 *
 * Stalker has no flat episode model. Where Xtream hands out one playable
 * `stream_id` per episode, a Stalker portal answers in two levels: a search
 * finds the show, `get_ordered_list&movie_id=<show>` lists its seasons, and
 * the episode itself only exists as the `series` parameter of that season's
 * `create_link`. So the walk is: bind the show -> load its seasons -> find
 * the season -> check the episode is one the season reports.
 *
 * The show search runs against the portal for the same reason the movie
 * path does - a local catalog copy would cost hundreds of paged requests -
 * and both steps are cached, so only the first episode of a show pays for
 * them.
 */
internal suspend fun IptvRepository.findStalkerEpisodeVodSources(
    portal: StalkerPortalEntry,
    title: String,
    season: Int,
    episode: Int,
    tmdbId: Int?,
    imdbId: String?,
    allowNetwork: Boolean,
    originalTitle: String? = null
): List<StreamSource> {
    if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return emptyList()
    if (season <= 0 || episode <= 0) return emptyList()
    val fingerprint = stalkerPortalFingerprint(portal)
    val hiddenCategories = observeHiddenStalkerCategories(StalkerCatalogKind.SERIES).first()
    val selectionTag = stalkerCategorySelectionTag(portal.id, hiddenCategories)
    val selectionScope = if (selectionTag.isEmpty()) "" else "c$selectionTag|"
    // Season and episode belong in the key: without them every episode of a
    // show would read the first one's cached source back. The category
    // selection belongs in it for the reason the movie path spells out.
    val cacheKey = iptvMovieSourceCacheKey(
        profileIdHash = profileIdHash(),
        imdbId = imdbId,
        tmdbId = tmdbId,
        title = title,
        year = null
    )?.let { base -> "stalker_series|${portal.id}|$selectionScope$base|s${season}e$episode" }
    if (cacheKey != null) {
        lookupCachedMovieSources(cacheKey, fingerprint)?.let { return it }
    }
    // Nothing to fall back on offline: there is no local Stalker catalog,
    // the cached result above is the only network-free answer.
    if (!allowNetwork) return emptyList()

    val normalizedTitle = normalizeLookupText(title)
    if (normalizedTitle.isBlank()) return emptyList()
    val api = getOrCreateStalkerApi(portal) ?: return emptyList()

    val normalizedTmdb = normalizeTmdbId(tmdbId)
    val normalizedOriginalTitle = normalizeLookupText(originalTitle.orEmpty())
        .takeIf { it.isNotBlank() && it != normalizedTitle }
    val inputYear = parseYear(title)

    var matched = StalkerCatalogMatches<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>(
        matches = emptyList(),
        matchedById = false
    )
    // See the movie path: the offered count separates "the portal sent
    // nothing" from "the portal sent a catalogue page that matched nothing".
    var offered = 0
    var skipped = 0
    for (query in stalkerVodSearchQueries(title, originalTitle)) {
        val fetched = stalkerSeriesSearch(portal, fingerprint, api, query)
        offered += fetched.size
        // Sieved here, before the matcher and therefore before the binding
        // cap below, which is the whole point of the setting: the cap keeps
        // the first few shows the portal happens to list, so a filter
        // applied afterwards would have nothing left to choose from. A
        // portal listing one show per language cuts to the chosen ones
        // here, and the cap then spends its places on those.
        val items = filterStalkerCategorySelection(
            items = fetched,
            portalId = portal.id,
            hiddenKeys = hiddenCategories
        ) { it.categoryId }
        skipped += fetched.size - items.size
        if (items.isEmpty()) continue
        matched = matchStalkerSeriesMatches(
            items = items,
            normalizedTitle = normalizedTitle,
            normalizedTmdb = normalizedTmdb,
            inputYear = inputYear,
            normalizedOriginalTitle = normalizedOriginalTitle
        )
        if (matched.matches.isNotEmpty()) break
    }
    val shows = matched.matches
    if (shows.isEmpty()) {
        System.err.println(
            "[Stalker-VOD] portal=${portal.id} series='$title' " +
                "offered=$offered skipped=$skipped shows=0"
        )
        return emptyList()
    }

    // A portal can carry the same show more than once - one entry per
    // language is the normal case. Every bound show costs one season
    // request, so the walk is bounded; how far it may go depends on how the
    // shows were identified, and a dead entry does not consume a place.
    val limit = stalkerSeriesBindingLimit(matched.matchedById)
    val bindings = bindStalkerSeriesShows(shows, limit) { showId ->
        stalkerSeasons(portal, fingerprint, api, showId)
    }
    val sources = mutableListOf<StreamSource>()
    for (binding in bindings) {
        val entry = selectStalkerSeason(binding.seasons, season) ?: continue
        val episodes = com.arflix.tv.data.api.StalkerApi.episodeNumbers(entry.series)
        // An empty list means the portal does not report its episodes, not
        // that the season is empty - only a populated list can rule the
        // episode out.
        if (episodes.isNotEmpty() && episode !in episodes) continue
        entry.toStalkerEpisodeVodSource(
            portal = portal,
            show = binding.show,
            season = season,
            episode = episode,
            fallbackTitle = title
        )?.let(sources::add)
    }

    System.err.println(
        "[Stalker-VOD] portal=${portal.id} series='$title' s${season}e$episode " +
            "skipped=$skipped shows=${shows.size} byId=${matched.matchedById} limit=$limit " +
            "bound=${bindings.size} sources=${sources.size}"
    )
    if (sources.isEmpty()) return emptyList()

    val sorted = sortVodSources(sources)
    if (cacheKey != null) {
        storeCachedMovieSources(cacheKey, sorted, fingerprint)
    }
    return sorted
}

/** Show entries of a portal search, scored by [matchStalkerCatalogEntries]. */
internal fun IptvRepository.matchStalkerSeriesItems(
    items: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>,
    normalizedTitle: String,
    normalizedTmdb: String?,
    inputYear: Int?,
    normalizedOriginalTitle: String? = null
): List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem> = matchStalkerSeriesMatches(
    items = items,
    normalizedTitle = normalizedTitle,
    normalizedTmdb = normalizedTmdb,
    inputYear = inputYear,
    normalizedOriginalTitle = normalizedOriginalTitle
).matches

/**
 * [matchStalkerSeriesItems] plus the half the series path needs: whether the
 * portal identified the shows by `tmdb_id`, which decides how many of them
 * are worth a season request ([stalkerSeriesBindingLimit]).
 */
internal fun IptvRepository.matchStalkerSeriesMatches(
    items: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>,
    normalizedTitle: String,
    normalizedTmdb: String?,
    inputYear: Int?,
    normalizedOriginalTitle: String? = null
): StalkerCatalogMatches<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem> =
    matchStalkerCatalogEntries(
        items = items,
        normalizedTitle = normalizedTitle,
        normalizedTmdb = normalizedTmdb,
        inputYear = inputYear,
        normalizedOriginalTitle = normalizedOriginalTitle
    ) { StalkerCatalogFields(it.name, it.cmd, it.year, it.tmdbId) }

/** How many shows a lookup may bind, given how they were identified. */
internal fun IptvRepository.stalkerSeriesBindingLimit(matchedById: Boolean): Int =
    if (matchedById) maxStalkerSeriesBindingsById else maxStalkerSeriesBindings

/** A show that answered with seasons, together with those seasons. */
internal data class StalkerSeriesBinding(
    val show: com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem,
    val seasons: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>
)

/**
 * Walks [shows] until [limit] of them have answered with seasons.
 *
 * The plain `take(limit)` this replaces counted the attempt instead of the
 * result. Portals carry dead show entries - "A+ - Ted Lasso (US)" announces
 * `has_files: 1` like every other hit and has nothing behind it - and one of
 * those consumed a place, which is how a lookup with two places ended up
 * with a single usable version. They are not recognizable before the season
 * request either, so skipping them can only happen here, after asking.
 *
 * Hence the second bound: [maxStalkerSeriesBindingAttemptSlack] season
 * requests on top of [limit]. Without it a portal with a long tail of dead
 * entries would turn one lookup into a request per entry - the opposite of
 * what the cap is for.
 *
 * [fetchSeasons] is passed in rather than called directly so the walk can be
 * tested without a portal.
 */
internal suspend fun IptvRepository.bindStalkerSeriesShows(
    shows: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>,
    limit: Int,
    fetchSeasons: suspend (String) -> List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>
): List<StalkerSeriesBinding> {
    if (limit <= 0) return emptyList()
    val maxAttempts = limit + maxStalkerSeriesBindingAttemptSlack
    val bindings = mutableListOf<StalkerSeriesBinding>()
    var attempts = 0
    for (show in shows) {
        if (bindings.size >= limit || attempts >= maxAttempts) break
        val showId = show.id?.trim().orEmpty()
        // Costs no portal request, so it does not count as an attempt.
        if (showId.isBlank()) continue
        attempts++
        val seasons = fetchSeasons(showId)
        if (seasons.isEmpty()) continue
        bindings += StalkerSeriesBinding(show, seasons)
    }
    return bindings
}

internal suspend fun IptvRepository.stalkerSeriesSearch(
    portal: StalkerPortalEntry,
    fingerprint: String,
    api: com.arflix.tv.data.api.StalkerApi,
    query: String
): List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem> {
    val term = query.trim()
    if (term.isBlank()) return emptyList()
    val key = StalkerVodSearchCacheKey(portal.id, fingerprint, term.lowercase(Locale.US))
    val now = System.currentTimeMillis()
    stalkerSeriesSearchCache[key]?.let { cached ->
        if (now - cached.fetchedAtMs < cacheTtlFor(cached.items)) return cached.items
        stalkerSeriesSearchCache.remove(key)
    }
    // See stalkerVodSearch: a failed request is not an answer.
    val items = api.searchSeries(term) ?: return emptyList()
    if (stalkerSeriesSearchCache.size >= maxStalkerVodSearchCacheEntries) {
        stalkerSeriesSearchCache.clear()
    }
    stalkerSeriesSearchCache[key] = StalkerSeriesSearchCacheEntry(now, items)
    return items
}

/**
 * The fast path for every episode after the first: a bound show's seasons
 * are fetched once and then answer from memory, so browsing a series costs
 * no further portal requests until the entry expires.
 */
internal suspend fun IptvRepository.stalkerSeasons(
    portal: StalkerPortalEntry,
    fingerprint: String,
    api: com.arflix.tv.data.api.StalkerApi,
    seriesId: String
): List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem> {
    val key = StalkerSeasonsCacheKey(portal.id, fingerprint, seriesId)
    val now = System.currentTimeMillis()
    stalkerSeasonsCache[key]?.let { cached ->
        if (now - cached.fetchedAtMs < cacheTtlFor(cached.items)) return cached.items
        stalkerSeasonsCache.remove(key)
    }
    // A failed season fetch must not be remembered as "this show has no
    // seasons" - that is what left a bound show unplayable for hours.
    val items = api.getSeasons(seriesId) ?: return emptyList()
    if (stalkerSeasonsCache.size >= maxStalkerSeasonsCacheEntries) {
        stalkerSeasonsCache.clear()
    }
    stalkerSeasonsCache[key] = StalkerSeriesSearchCacheEntry(now, items)
    return items
}

/**
 * Picks the entry for [wantedSeason] out of a show's season list.
 *
 * The portal states the season only in the entry's name, and every build
 * words it differently ("Season 2", "Staffel 2", "S02", plain "2"), so the
 * number is read from the name first. Position is the fallback - the list
 * arrives in season order - but only when no entry names a number at all:
 * mixing the two would let a show whose first entry is "Season 0" (extras,
 * a common case) answer every lookup off by one.
 *
 * And the fallback is refused unless the entries look like seasons in the
 * first place, i.e. at least one reports the episodes it holds. Some portal
 * builds answer `movie_id=<show>` with episodes rather than seasons; on
 * those, counting positions would hand back episode 2 for season 2 and
 * play the wrong thing. Returning nothing is the honest answer there - the
 * user still sees every other configured source.
 */
internal fun IptvRepository.selectStalkerSeason(
    seasons: List<com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem>,
    wantedSeason: Int
): com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem? {
    if (seasons.isEmpty() || wantedSeason <= 0) return null
    val named = seasons.mapNotNull { entry ->
        parseStalkerSeasonNumber(entry.name)?.let { entry to it }
    }
    if (named.isNotEmpty()) {
        return named.firstOrNull { it.second == wantedSeason }?.first
    }
    val looksLikeSeasons = seasons.any {
        com.arflix.tv.data.api.StalkerApi.episodeNumbers(it.series).isNotEmpty()
    }
    if (!looksLikeSeasons) return null
    return seasons.getOrNull(wantedSeason - 1)
}

/**
 * Reads a season number out of a season entry's name, or null when the name
 * carries none.
 *
 * Anchored on a season word or a lone number on purpose: a bare "take the
 * last number in the name" would read "Stranger Things 1983" as season 1983
 * and, worse, silently mis-map shows whose title ends in a number.
 */
internal fun IptvRepository.parseStalkerSeasonNumber(name: String?): Int? {
    val value = name?.trim().orEmpty()
    if (value.isBlank()) return null
    STALKER_SEASON_WORD_REGEX.find(value)?.let { match ->
        // Group 1 is "word then number", group 2 the reverse ("2. Staffel");
        // exactly one of them participates in any given match.
        val number = match.groupValues.getOrNull(1)?.toIntOrNull()
            ?: match.groupValues.getOrNull(2)?.toIntOrNull()
        if (number != null) return number
    }
    return STALKER_SEASON_BARE_NUMBER_REGEX.find(value)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

private fun com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem.toStalkerEpisodeVodSource(
    portal: StalkerPortalEntry,
    show: com.arflix.tv.data.api.StalkerApi.StalkerSeriesItem,
    season: Int,
    episode: Int,
    fallbackTitle: String
): StreamSource? {
    val marker = StalkerVodLink.buildMarker(portal.id, cmd.orEmpty(), episode) ?: return null
    val showName = show.name?.trim().orEmpty().ifBlank { fallbackTitle }
    val sourceName = "$showName S" + season.toString().padStart(2, '0') +
        "E" + episode.toString().padStart(2, '0')
    return StreamSource(
        source = sourceName,
        addonName = "IPTV Series VOD",
        addonId = IptvVodSourceIds.STALKER,
        // The show's name carries the provider's marker ("UHD - ..."), so it
        // is asked first; the season entry's own name ("Staffel 2") usually
        // says nothing, but a portal that labels the season instead still
        // gets read rather than dropped to the bare "VOD" badge.
        quality = stalkerVodQuality(hd ?: show.hd, showName, name),
        size = "",
        url = marker,
        description = stalkerVodDescription(time ?: show.time, ratingImdb ?: show.ratingImdb)
    )
}
