package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StalkerVodLink
import com.arflix.tv.data.model.StreamSource
import java.util.Locale
import kotlinx.coroutines.flow.first

private const val stalkerVodSearchCacheTtlMs = 6 * 60 * 60_000L
/**
 * A "the portal knows no such title" answer is kept only briefly. It is a
 * real answer, so it earns an entry - it stops a browsed-past show from
 * asking again on every screen - but six hours is far too long to be wrong
 * about: catalogs change, and a title the portal gains today would stay
 * invisible for the rest of the day.
 */
private const val stalkerVodSearchEmptyCacheTtlMs = 10 * 60_000L
internal const val maxStalkerVodSearchCacheEntries = 64
/**
 * Shortest head-of-title that is still worth asking a portal for. Below
 * this a subtitle split stops naming a film - "It: Chapter Two" would ask
 * for "It" and get a slice of the catalog back.
 */
private const val minStalkerVodQueryHeadLength = 3

// ── Stalker VOD (movies) ────────────────────────────────────────────────

/**
 * Stalker counterpart to [findMovieVodSourcesForCredentials].
 *
 * Unlike Xtream, a Stalker portal serves its catalog only in small pages
 * (14 entries on a stock Ministra build), so downloading and indexing the
 * whole catalog locally would mean hundreds of requests per refresh on a
 * large portal - exactly the request pattern that gets users throttled or
 * IP-banned by their provider. The portal's own `search` narrows the same
 * endpoint server-side instead, and the handful of entries that come back
 * is scored with the same TMDB-id / title+year matching the Xtream path
 * uses.
 */
internal suspend fun IptvRepository.findStalkerMovieVodSources(
    portal: StalkerPortalEntry,
    title: String,
    year: Int?,
    tmdbId: Int?,
    imdbId: String?,
    allowNetwork: Boolean,
    originalTitle: String? = null
): List<StreamSource> {
    if (portal.portalUrl.isBlank() || portal.macAddress.isBlank()) return emptyList()
    val fingerprint = stalkerPortalFingerprint(portal)
    val hiddenCategories = observeHiddenStalkerCategories(StalkerCatalogKind.MOVIES).first()
    // Portal id and fingerprint are both part of the key: two portals never
    // read each other's matches, and re-pointing a portal at another server
    // invalidates only that portal's entries. The category selection joins
    // them for the same reason - see [stalkerCategorySelectionTag].
    val selectionTag = stalkerCategorySelectionTag(portal.id, hiddenCategories)
    val selectionScope = if (selectionTag.isEmpty()) "" else "c$selectionTag|"
    val cacheKey = iptvMovieSourceCacheKey(
        profileIdHash = profileIdHash(),
        imdbId = imdbId,
        tmdbId = tmdbId,
        title = title,
        year = year
    )?.let { base -> "stalker|${portal.id}|$selectionScope$base" }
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
    val inputYear = year ?: parseYear(title)

    var matches: List<com.arflix.tv.data.api.StalkerApi.StalkerVodItem> = emptyList()
    // Counted separately from the matches: portals that ignore `search` answer
    // every query with the head of their whole catalogue, so a high offered
    // count next to zero matches names the portal as the cause, whereas both
    // at zero points at the request or the portal's catalogue.
    var offered = 0
    // Counted separately again: a lookup that comes back empty because the
    // user deselected the only group carrying the film must be readable as
    // exactly that, not as "the portal has nothing".
    var skipped = 0
    for (query in stalkerVodSearchQueries(title, originalTitle)) {
        val fetched = stalkerVodSearch(portal, fingerprint, api, query)
        offered += fetched.size
        val items = filterStalkerCategorySelection(
            items = fetched,
            portalId = portal.id,
            hiddenKeys = hiddenCategories
        ) { it.categoryId }
        skipped += fetched.size - items.size
        if (items.isEmpty()) continue
        matches = matchStalkerVodItems(
            items = items,
            normalizedTitle = normalizedTitle,
            normalizedTmdb = normalizedTmdb,
            inputYear = inputYear,
            normalizedOriginalTitle = normalizedOriginalTitle
        )
        if (matches.isNotEmpty()) break
    }
    System.err.println(
        "[Stalker-VOD] portal=${portal.id} title='$title' " +
            "offered=$offered skipped=$skipped matches=${matches.size}"
    )
    if (matches.isEmpty()) return emptyList()

    val sources = sortVodSources(
        matches.mapNotNull { item ->
            item.toStalkerMovieVodSource(portal, title.ifBlank { normalizedTmdb.orEmpty() })
        }
    )
    if (cacheKey != null && sources.isNotEmpty()) {
        storeCachedMovieSources(cacheKey, sources, fingerprint)
    }
    return sources
}

/** Empty answers expire quickly, real hits keep the long TTL. */
internal fun cacheTtlFor(items: List<*>): Long =
    if (items.isEmpty()) stalkerVodSearchEmptyCacheTtlMs else stalkerVodSearchCacheTtlMs

/**
 * The terms one portal lookup may spend, most likely first. The caller
 * stops at the first term that produced a match, so the later ones only
 * cost a request when the earlier ones found nothing.
 *
 * A portal matches `search` literally against its own catalog name, and
 * that name is not the name TMDB shows the user. Measured against a real
 * portal: TMDB says "Der Astronaut - Project Hail Mary" with an en dash,
 * the catalog lists "DE - Der Astronaut: Project Hail Mary (2026)" with a
 * colon, and the literal search therefore answers with nothing at all -
 * while the same film sits in that catalog eleven times under its original
 * title. Hence three terms, none of which is enough on its own:
 *
 *  1. [originalTitle] - most catalog entries are listed under the original
 *     name, so this is the term that hits first most of the time.
 *  2. [title] as displayed - the only term that finds an entry a panel
 *     carries purely localized: "Die Verurteilten" does not contain
 *     "The Shawshank Redemption" anywhere.
 *  3. The part in front of a subtitle separator - the rescue anchor for
 *     the punctuation mismatch above, and for panels that list "Dune"
 *     where TMDB says "Dune: Part Two".
 *
 * Costs nothing in the common case: when a user browses in the original
 * language, terms 1 and 2 are the same string and only one request goes
 * out, exactly as before.
 */
internal fun IptvRepository.stalkerVodSearchQueries(
    title: String,
    originalTitle: String? = null
): List<String> {
    val queries = mutableListOf<String>()
    fun add(candidate: String) {
        val term = candidate.trim()
        if (term.isBlank()) return
        // Case-insensitive: a portal search is case-insensitive too, so a
        // second spelling of the same term would only buy a second
        // identical answer.
        if (queries.any { it.equals(term, ignoreCase = true) }) return
        queries += term
    }

    add(originalTitle.orEmpty())
    val primary = title.trim()
    add(primary)

    // Derived, not given: only used when it still names the film. Two
    // characters ("It: Chapter Two" -> "It") would ask the portal for a
    // slice of its whole catalog instead.
    val head = primary.subtitleHead()
    if (head.length >= minStalkerVodQueryHeadLength) add(head)

    return queries
}

/**
 * Everything in front of the first subtitle separator.
 *
 * The dashes are spaced on purpose: an unspaced hyphen belongs to names
 * like "Spider-Man", and an unspaced en dash to year ranges. The en and em
 * dash are in the list because TMDB writes German subtitles with them
 * while portals write a colon - the exact mismatch this whole helper is
 * about.
 */
private fun String.subtitleHead(): String =
    substringBefore(':')
        .substringBefore(" - ")
        .substringBefore(" – ")
        .substringBefore(" — ")
        .trim()

private suspend fun IptvRepository.stalkerVodSearch(
    portal: StalkerPortalEntry,
    fingerprint: String,
    api: com.arflix.tv.data.api.StalkerApi,
    query: String
): List<com.arflix.tv.data.api.StalkerApi.StalkerVodItem> {
    val term = query.trim()
    if (term.isBlank()) return emptyList()
    val key = StalkerVodSearchCacheKey(portal.id, fingerprint, term.lowercase(Locale.US))
    val now = System.currentTimeMillis()
    stalkerVodSearchCache[key]?.let { cached ->
        if (now - cached.fetchedAtMs < cacheTtlFor(cached.items)) return cached.items
        stalkerVodSearchCache.remove(key)
    }
    // null means the request itself failed. Caching that would turn one
    // bad moment into hours of "this portal has no such film".
    val items = api.searchVod(term) ?: return emptyList()
    if (stalkerVodSearchCache.size >= maxStalkerVodSearchCacheEntries) {
        // Bounded on purpose: one answer is small, but a long browsing
        // session must not accumulate an entry per looked-up movie.
        stalkerVodSearchCache.clear()
    }
    stalkerVodSearchCache[key] = StalkerVodSearchCacheEntry(now, items)
    return items
}

/** Movie entries of a portal search, scored by [matchStalkerCatalogEntries]. */
internal fun IptvRepository.matchStalkerVodItems(
    items: List<com.arflix.tv.data.api.StalkerApi.StalkerVodItem>,
    normalizedTitle: String,
    normalizedTmdb: String?,
    inputYear: Int?,
    normalizedOriginalTitle: String? = null
): List<com.arflix.tv.data.api.StalkerApi.StalkerVodItem> = matchStalkerCatalogEntries(
    items = items,
    normalizedTitle = normalizedTitle,
    normalizedTmdb = normalizedTmdb,
    inputYear = inputYear,
    normalizedOriginalTitle = normalizedOriginalTitle
) { StalkerCatalogFields(it.name, it.cmd, it.year, it.tmdbId) }.matches

/**
 * What scoring one catalog page produced: the entries that match, and
 * whether the portal's own `tmdb_id` is what identified them.
 *
 * The second half is not bookkeeping. A `tmdb_id` hit is proof - the portal
 * named the very same work - while a title score is an estimate, and the
 * series path is allowed to follow up more candidates once the identity is
 * proven (see [maxStalkerSeriesBindingsById]). The caller could not tell the
 * two apart from a plain list.
 */
internal data class StalkerCatalogMatches<T>(
    val matches: List<T>,
    val matchedById: Boolean
)

/** The fields a Stalker catalog entry is scored on. */
internal data class StalkerCatalogFields(
    val name: String?,
    val cmd: String?,
    val year: String?,
    val tmdbId: String?
)

/**
 * Scores portal entries against a wanted title. Written over the entry's
 * fields rather than over one item type: `get_ordered_list` answers with
 * the same four fields for every catalog it serves.
 *
 * Two stages, as on the Xtream path: a portal-supplied `tmdb_id` wins
 * outright, otherwise entries are scored on their title with the existing
 * [scoreNameMatch] plus the year bonus/penalty and score window
 * [findMovieCandidatesIndexed] applies. Entries without a `cmd` are dropped
 * either way - there would be nothing to play.
 *
 * [normalizedOriginalTitle] is scored as an equal alternative, not as a
 * fallback: [stalkerVodSearchQueries] asks the portal for the original
 * title as well, and a catalog listing the film only under that name -
 * "EN - Project Hail Mary (2026)" for a user browsing in German - would
 * otherwise be found and then thrown away. Both names denote the same
 * film, so the better of the two scores is the entry's score. Portals that
 * supply a `tmdb_id` never reach this stage.
 */
internal fun <T> matchStalkerCatalogEntries(
    items: List<T>,
    normalizedTitle: String,
    normalizedTmdb: String?,
    inputYear: Int?,
    normalizedOriginalTitle: String? = null,
    fields: (T) -> StalkerCatalogFields
): StalkerCatalogMatches<T> {
    val nothing = StalkerCatalogMatches<T>(emptyList(), matchedById = false)
    if (items.isEmpty()) return nothing
    if (!normalizedTmdb.isNullOrBlank()) {
        val idMatches = items.filter { normalizeTmdbId(fields(it).tmdbId) == normalizedTmdb }
        if (idMatches.isNotEmpty()) {
            return StalkerCatalogMatches(idMatches, matchedById = true)
        }
    }
    val wantedNames = listOfNotNull(
        normalizedTitle.takeIf { it.isNotBlank() },
        normalizedOriginalTitle?.takeIf { it.isNotBlank() }
    ).distinct()
    if (wantedNames.isEmpty()) return nothing

    val scored = items
        .mapNotNull { item ->
            val entry = fields(item)
            val itemName = entry.name?.trim().orEmpty()
            if (itemName.isBlank()) return@mapNotNull null
            if (entry.cmd.isNullOrBlank()) return@mapNotNull null
            val score = wantedNames.maxOf { scoreNameMatch(itemName, it) }
            if (score <= 0) return@mapNotNull null
            val providerYear = parseYear(entry.year?.trim().orEmpty().ifBlank { itemName })
            val yearDelta = if (inputYear != null && providerYear != null) {
                kotlin.math.abs(providerYear - inputYear)
            } else null
            val yearAdjust = when {
                yearDelta == null -> 0
                yearDelta == 0 -> 20
                yearDelta == 1 -> 8
                else -> -25
            }
            item to (score + yearAdjust)
        }
        .sortedByDescending { it.second }
    val bestScore = scored.firstOrNull()?.second ?: return nothing
    val minScore = maxOf(65, bestScore - 8)
    return StalkerCatalogMatches(
        matches = scored.takeWhile { it.second >= minScore }.map { it.first },
        matchedById = false
    )
}

private fun com.arflix.tv.data.api.StalkerApi.StalkerVodItem.toStalkerMovieVodSource(
    portal: StalkerPortalEntry,
    fallbackTitle: String
): StreamSource? {
    val marker = StalkerVodLink.buildMarker(portal.id, cmd.orEmpty()) ?: return null
    val sourceName = name?.trim().orEmpty().ifBlank { fallbackTitle }
    return StreamSource(
        source = sourceName,
        addonName = "IPTV VOD",
        addonId = IptvVodSourceIds.STALKER,
        quality = stalkerVodQuality(hd, sourceName),
        size = "",
        url = marker,
        description = stalkerVodDescription(time, ratingImdb)
    )
}

/**
 * Stalker knows no resolution field - the portal only flags `hd` - so the
 * titles are still the better source when one of them names a resolution.
 * Falling back to the flag at least separates HD entries from the rest.
 */
internal fun stalkerVodQuality(hdFlag: String?, vararg names: String?): String {
    val inferred = inferQualityFrom(*names)
    if (inferred.isNotBlank()) return inferred
    return if (hdFlag?.trim() == "1") "HD" else ""
}

/**
 * The little the portal knows beyond the title: how long it runs and its
 * IMDb rating.
 *
 * The portal NAME used to lead this line, and the `portal` parameter with
 * it. Both are gone: the name now travels in `behaviorHints.provider`, where
 * the source menu prints it next to the add-on name for every IPTV source,
 * Xtream and Stalker alike. Leaving it here as well showed it twice in one
 * row - measured on a device on 22.09.2026, "IPTV VOD - Portal 100" sat
 * directly above "Portal 100 - 192 min - IMDb 7.601".
 */
internal fun stalkerVodDescription(
    runtime: String?,
    ratingImdb: String?
): String? {
    val parts = mutableListOf<String>()
    runtime?.trim()?.takeIf { it.isNotBlank() }?.let { value ->
        val minutes = value.toIntOrNull()
        parts += if (minutes != null && minutes > 0) "$minutes min" else value
    }
    ratingImdb?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { parts += "IMDb $it" }
    return parts.joinToString(" \u00b7 ").ifBlank { null }
}
