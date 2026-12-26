package com.arflix.tv.ui.screens.search

import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.util.normalizeSearchTitle
import com.arflix.tv.util.splitTitleYear

private val leadingArticle = Regex("^(the|an|a) ")

private const val NO_MATCH = 7

private fun matchTier(normalizedQuery: String, normalizedTitle: String): Int = when {
    normalizedTitle.isEmpty() -> NO_MATCH
    normalizedTitle == normalizedQuery -> 0
    normalizedTitle.replace(leadingArticle, "") == normalizedQuery.replace(leadingArticle, "") -> 1
    normalizedTitle.startsWith("$normalizedQuery ") -> 2
    " $normalizedTitle ".contains(" $normalizedQuery ") -> 3
    normalizedQuery.isNotEmpty() && normalizedTitle.split(' ').let { words ->
        normalizedQuery.split(' ').all { it in words }
    } -> 4
    normalizedTitle.startsWith(normalizedQuery) -> 5
    normalizedTitle.contains(normalizedQuery) -> 6
    else -> NO_MATCH
}

/**
 * Promote title matches, keeping the provider's relevance order within each tier. The original
 * title counts as much as the shown one: with the app in another language, an English phrase only
 * matches the original. A trailing year ("the matrix 1999") picks the title from that year.
 */
internal fun rankSearchResults(query: String, items: List<MediaItem>): List<MediaItem> {
    val normalizedQuery = normalizeSearchTitle(query)
    val titleYear = splitTitleYear(query)
    val normalizedTitleOnly = titleYear?.let { normalizeSearchTitle(it.title) }
    return items.distinctBy { it.mediaType to it.id }.sortedBy { item ->
        val titles = listOfNotNull(item.title, item.originalTitle).map(::normalizeSearchTitle).distinct()
        val tier = titles.minOf { matchTier(normalizedQuery, it) }
        if (normalizedTitleOnly == null) return@sortedBy tier
        val titleOnlyTier = titles.minOf { matchTier(normalizedTitleOnly, it) }
        val fromThatYear = item.year == titleYear.year
        minOf(tier, if (fromThatYear) titleOnlyTier else NO_MATCH + titleOnlyTier)
    }
}

// Only explicit browse requests activate smart discovery, not titles such as
// "Best in Show", "New Police Story" or "The New Adventures of Old Christine".
internal fun isSmartDiscoveryQuery(query: String): Boolean = smartDiscovery.matches(query.trim()) ||
    similarDiscovery.matches(query.trim())

private val similarDiscovery = Regex("(?:movies?|shows?|series|films?)\\s+like\\s+.+", RegexOption.IGNORE_CASE)
private val smartDiscovery = Regex(
    "(?:top(?:\\s+\\d+)?(?:\\s+rated)?|best|popular|trending|new|latest)" +
        "(?:\\s+(?:horror|comedy|action|drama|thriller|sci-fi|science fiction|romance|animation|" +
        "documentary|crime|fantasy|adventure|mystery|war|western|family|history))?" +
        "\\s+(?:movies?|tv shows?|shows|series|films?|anime)",
    RegexOption.IGNORE_CASE
)
