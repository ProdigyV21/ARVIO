package com.arflix.tv.ui.screens.home

import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.MediaRepository
import java.util.concurrent.ConcurrentHashMap
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.PrimeGreen
import kotlin.random.Random

/** Also a built-in catalog (Settings > Catalogs), so the profile hides or moves it like the others. */
internal const val HOME_BASED_ON_WATCHED_ROW_ID = MediaRepository.BASED_ON_WATCHED_CATALOG_ID
internal const val BASED_ON_WATCHED_LIMIT = 10

/** A title the profile watched, whose TMDB recommendations feed the row. [title] is known for Continue Watching seeds. */
internal data class WatchedSeed(val mediaType: MediaType, val id: Int, val weight: Double, val title: String? = null)

/** A card of the row and the watched title that put it there (the one it scored most from). */
internal data class BasedOnWatchedPick(val item: MediaItem, val because: WatchedSeed)

/** The row's cards and, per card, the name of the watched title it is there because of. */
internal data class BasedOnWatchedRow(
    val items: List<MediaItem> = emptyList(),
    val because: Map<Pair<MediaType, Int>, String> = emptyMap()
)

/** The "because you watched" names of the row's cards, for the Home layouts that describe the focused card. */
internal val LocalBasedOnWatchedBecause = compositionLocalOf<Map<Pair<MediaType, Int>, String>> { emptyMap() }

/** The watched title the focused card of the row is there because of, for the classic TV hero. Null elsewhere. */
internal val LocalHeroBecauseWatched = compositionLocalOf<String?> { null }

/**
 * What the row is built from. Continue Watching comes first, most recent first, so the row follows
 * what the profile watches now. The rest of the history fills the remaining places in an order
 * that changes once a day, so older favourites take turns without the row reshuffling on every
 * visit to Home.
 */
internal fun basedOnWatchedSeeds(
    continueWatching: List<MediaItem>,
    watchedMovies: Set<Int>,
    startedShows: Set<Int>,
    daySalt: Long,
    maxSeeds: Int = 8,
    maxRecent: Int = 6
): List<WatchedSeed> {
    val seeds = LinkedHashMap<Pair<MediaType, Int>, WatchedSeed>()
    continueWatching.asSequence()
        .filter { it.id > 0 && !it.isPlaceholder }
        .distinctBy { it.mediaType to it.id }
        .take(maxRecent)
        .forEachIndexed { index, item ->
            seeds[item.mediaType to item.id] = WatchedSeed(
                item.mediaType, item.id, (1.0 - index * 0.1).coerceAtLeast(0.5), item.title.takeIf { it.isNotBlank() }
            )
        }
    if (seeds.size < maxSeeds) {
        val history = (watchedMovies.sorted().map { MediaType.MOVIE to it } + startedShows.sorted().map { MediaType.TV to it })
            .filter { (_, id) -> id > 0 }
            .filterNot { it in seeds }
            .shuffled(Random(daySalt))
        for ((type, id) in history) {
            if (seeds.size >= maxSeeds) break
            seeds[type to id] = WatchedSeed(type, id, 0.45)
        }
    }
    return seeds.values.toList()
}

/**
 * Ranks the recommendations of every seed into one row. A title recommended for several watched
 * titles adds up their scores, so it rises above one that only a single title suggests; earlier
 * places in a seed's list count more. At most [perSeedCap] titles are credited to one seed while
 * the row fills, so one show cannot take the whole row; places left over are filled without the
 * cap. Anything [excluded] (already watched, in Continue Watching, a seed itself) is dropped.
 * Each pick names the seed it scored most from, which the row shows as "Because you watched".
 */
internal fun rankBasedOnWatched(
    recommendations: List<Pair<WatchedSeed, List<MediaItem>>>,
    excluded: (MediaItem) -> Boolean,
    limit: Int = BASED_ON_WATCHED_LIMIT,
    perSeedCap: Int = 3
): List<BasedOnWatchedPick> {
    class Candidate(val item: MediaItem, var score: Double, var bestSeed: WatchedSeed, var bestContribution: Double)

    val seedKeys = recommendations.mapTo(HashSet()) { (seed, _) -> seed.mediaType to seed.id }
    val candidates = LinkedHashMap<Pair<MediaType, Int>, Candidate>()
    for ((seed, items) in recommendations) {
        items.asSequence()
            .filter { it.id > 0 && !it.isPlaceholder && it.title.isNotBlank() && it.image.isNotBlank() }
            .distinctBy { it.mediaType to it.id }
            .forEachIndexed { rank, item ->
                val key = item.mediaType to item.id
                if (key in seedKeys || excluded(item)) return@forEachIndexed
                val contribution = seed.weight / (1.0 + rank * 0.15)
                val existing = candidates[key]
                if (existing == null) {
                    candidates[key] = Candidate(item, contribution, seed, contribution)
                } else {
                    existing.score += contribution
                    if (contribution > existing.bestContribution) {
                        existing.bestSeed = seed
                        existing.bestContribution = contribution
                    }
                }
            }
    }
    val ranked = candidates.values.sortedByDescending { it.score }
    val picked = ArrayList<Candidate>(limit)
    val perSeed = HashMap<WatchedSeed, Int>()
    for (candidate in ranked) {
        if (picked.size >= limit) break
        val count = perSeed[candidate.bestSeed] ?: 0
        if (count >= perSeedCap) continue
        perSeed[candidate.bestSeed] = count + 1
        picked += candidate
    }
    if (picked.size < limit) {
        for (candidate in ranked) {
            if (picked.size >= limit) break
            if (candidate !in picked) picked += candidate
        }
        picked.sortByDescending { it.score }
    }
    return picked.map { candidate ->
        BasedOnWatchedPick(
            candidate.item.copy(progress = 0, showPlaybackProgress = false, timeRemainingMinutes = null, nextEpisode = null),
            candidate.bestSeed
        )
    }
}

/** "Because you watched <title>": why a card of the row is there. */
@Composable
internal fun BecauseWatchedLine(title: String, fontSize: Int, shadow: Shadow? = null, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.home_because_you_watched, title),
        style = ArflixTypography.caption.copy(fontSize = fontSize.sp, fontWeight = FontWeight.Bold, shadow = shadow),
        color = PrimeGreen,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Puts the row right after the rows about the profile's own titles (Continue Watching, Watchlist, Coming Up). */
// The title shown is localized by localizedCategoryTitle; this one is the fallback.
/**
 * Where the catalog sits among the profile's catalogs: null when it is hidden, else the rows of the
 * catalogs above it, which the row is placed after.
 */
internal fun basedOnWatchedRowsAbove(savedRowIds: List<String>): Set<String>? {
    val index = savedRowIds.indexOf(HOME_BASED_ON_WATCHED_ROW_ID)
    return if (index < 0) null else savedRowIds.take(index).toSet()
}

internal fun withHomeBasedOnWatchedRow(
    categories: List<Category>,
    items: List<MediaItem>,
    rowsAbove: Set<String> = emptySet()
): List<Category> {
    val base = categories.filterNot { it.id == HOME_BASED_ON_WATCHED_ROW_ID }
    if (items.isEmpty()) return base
    // After the profile's own rows (they are not catalogs and always lead Home) and after the
    // catalogs ordered above it that are showing.
    val insertion = base.indexOfLast {
        it.id == "continue_watching" || it.id == HOME_WATCHLIST_ROW_ID || it.id == HOME_COMING_UP_ROW_ID ||
            it.id in rowsAbove
    } + 1
    return base.toMutableList().apply { add(insertion, Category(HOME_BASED_ON_WATCHED_ROW_ID, "Based on what you've watched", items)) }
}

/**
 * The last row built for each profile, for this run of the app. Home's ViewModel is recreated on
 * the way back to Home, and the row would otherwise appear only after a new pass.
 */
internal object BasedOnWatchedMemory {
    private val rows = ConcurrentHashMap<String, Pair<String, BasedOnWatchedRow>>()
    fun get(profileId: String): Pair<String, BasedOnWatchedRow>? = rows[profileId]
    fun put(profileId: String, key: String, row: BasedOnWatchedRow) { rows[profileId] = key to row }
    fun clear(profileId: String) { rows.remove(profileId) }
}
