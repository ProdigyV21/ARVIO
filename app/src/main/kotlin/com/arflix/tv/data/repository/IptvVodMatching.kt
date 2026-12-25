package com.arflix.tv.data.repository

import java.util.Locale

private val titleTokenNoise = setOf(
    "the", "a", "an", "and", "of", "to", "in", "on",
    "complete", "series", "tv", "show", "season", "seasons",
    "episode", "episodes", "part", "collection", "pack"
)
private val VOD_QUALITY_1080_REGEX = Regex("""(?<![A-Z0-9])FHD(?![0-9])|(?<!\d)1080(?!\d|X\d)""")
private val VOD_QUALITY_720_REGEX = Regex("""(?<!\d)720(?!\d|X\d)""")
private val VOD_QUALITY_HD_REGEX = Regex("""(?<![A-Z0-9])HD(?![A-Z0-9])""")
private val VOD_QUALITY_576_REGEX = Regex("""(?<!\d)576(?!\d|X\d)""")
private val VOD_QUALITY_480_REGEX = Regex("""(?<!\d)480(?!\d|X\d)""")
private val VOD_QUALITY_360_REGEX = Regex("""(?<!\d)360(?!\d|X\d)""")
private val IMDB_ID_REGEX = Regex("tt\\d{5,10}")
private val TMDB_ID_REGEX = Regex("\\d{1,10}")
private val YEAR_REGEX = Regex("(19|20)\\d{2}")
private val SEASON_EPISODE_PATTERNS = listOf(
Regex("""\bs(\d{1,2})\s*[\.\-_ ]*\s*e(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\b(\d{1,2})x(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\bseason\s*(\d{1,2}).*episode\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\bseason\s*(\d{1,2}).*ep(?:isode)?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\b(\d{1,2})\.(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\b(\d)(\d{2})\b""", RegexOption.IGNORE_CASE)
)
private val EPISODE_ONLY_PATTERNS = listOf(
Regex("""\bepisode\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\bep\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\be(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""\bpart\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE),
Regex("""[\[\(\- ](\d{1,3})[\]\) ]?$""", RegexOption.IGNORE_CASE)
)

internal fun normalizeLookupText(value: String): String = IptvTitleNormalizer.normalize(value)

/**
 * Alias tokens for catalog entries — see [IptvTitleNormalizer.foldUmlautTranscription].
 * Returns the input unchanged when no token carries a transcribed umlaut.
 */
internal fun umlautAliasTokens(tokens: Set<String>): Set<String> =
    tokens.mapTo(LinkedHashSet<String>()) { IptvTitleNormalizer.foldUmlautTranscription(it) }

internal fun withUmlautAliasTokens(tokens: Set<String>): Set<String> {
    val alias = umlautAliasTokens(tokens)
    return if (alias == tokens) tokens else tokens + alias
}

internal fun extractTitleTokens(value: String): Set<String> {
    val normalized = normalizeLookupText(value)
    return extractTitleTokensFromNormalized(normalized)
}

/** Fast version: skips redundant normalizeLookupText when input is already normalized. */
internal fun extractTitleTokensFromNormalized(normalized: String): Set<String> {
    if (normalized.isBlank()) return emptySet()
    return normalized
        .split(' ')
        .asSequence()
        .map { it.trim() }
        .filter { it.length >= 3 && it !in titleTokenNoise }
        .toSet()
}

internal fun toCanonicalTitleKey(value: String): String {
    val tokens = extractTitleTokens(value)
    if (tokens.isEmpty()) return ""
    return tokens.sorted().joinToString(" ")
}

/** Fast version: uses pre-computed tokens. */
internal fun toCanonicalTitleKeyFromTokens(tokens: Set<String>): String {
    if (tokens.isEmpty()) return ""
    return tokens.sorted().joinToString(" ")
}

internal fun normalizeImdbId(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val cleaned = value.trim().lowercase(Locale.US)
    val match = IMDB_ID_REGEX.find(cleaned)?.value
    return match ?: cleaned.takeIf { it.startsWith("tt") && it.length >= 7 }
}

internal fun normalizeTmdbId(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val digits = TMDB_ID_REGEX.find(value.trim())?.value
    return digits?.trimStart('0')?.ifBlank { "0" }
}

internal fun normalizeTmdbId(value: Int?): String? {
    if (value == null || value <= 0) return null
    return value.toString()
}

internal fun parseYear(value: String): Int? {
    return YEAR_REGEX
        .find(value)
        ?.value
        ?.toIntOrNull()
}

internal fun extractSeasonEpisodeFromName(value: String): Pair<Int, Int>? {
    val normalized = value.lowercase(Locale.US)
    SEASON_EPISODE_PATTERNS.forEach { regex ->
        val match = regex.find(normalized) ?: return@forEach
        val season = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return@forEach
        val episode = match.groupValues.getOrNull(2)?.toIntOrNull() ?: return@forEach
        return Pair(season, episode)
    }
    return null
}

internal fun extractEpisodeOnlyFromName(value: String): Int? {
    val normalized = value.lowercase(Locale.US)
    EPISODE_ONLY_PATTERNS.forEach { regex ->
        val match = regex.find(normalized) ?: return@forEach
        val episode = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return@forEach
        if (episode > 0) return episode
    }
    return null
}

private fun pickEpisodeMatch(
    episodes: List<XtreamSeriesEpisode>,
    season: Int,
    episode: Int
): XtreamSeriesEpisode? {
    if (episodes.isEmpty()) return null
    episodes.firstOrNull { it.season == season && it.episode == episode }?.let { return it }

    // Some providers flatten seasoning; if exactly one candidate has the episode number, use it.
    val byEpisode = episodes.filter { it.episode == episode }
    if (byEpisode.size == 1) return byEpisode.first()
    if (byEpisode.isNotEmpty()) {
        return byEpisode.minByOrNull { kotlin.math.abs(it.season - season) }
    }
    return null
}

internal fun scoreNameMatch(providerName: String, normalizedInput: String): Int {
    val normalizedProvider = normalizeLookupText(providerName)
    val direct = scoreNormalizedNameMatch(normalizedProvider, normalizedInput)
    val alias = IptvTitleNormalizer.foldUmlautTranscription(normalizedProvider)
    if (alias == normalizedProvider) return direct
    return maxOf(direct, scoreNormalizedNameMatch(alias, normalizedInput))
}

private fun scoreNormalizedNameMatch(normalizedProvider: String, normalizedInput: String): Int {
    if (normalizedProvider.isBlank() || normalizedInput.isBlank()) return 0
    if (normalizedProvider == normalizedInput) return 120
    if (normalizedProvider.contains(normalizedInput)) return 90
    if (normalizedInput.contains(normalizedProvider)) return 70
    if (normalizedProvider.startsWith(normalizedInput) || normalizedInput.startsWith(normalizedProvider)) return 68
    val stopWords = setOf("the", "a", "an", "and", "of", "part", "episode", "season", "movie")
    val providerWords = normalizedProvider
        .split(' ')
        .filter { it.isNotBlank() && it !in stopWords }
        .toSet()
    val inputWords = normalizedInput
        .split(' ')
        .filter { it.isNotBlank() && it !in stopWords }
        .toSet()
    if (providerWords.isEmpty() || inputWords.isEmpty()) return 0
    val overlap = providerWords.intersect(inputWords).size
    val coverage = overlap.toDouble() / inputWords.size.toDouble()
    return when {
        overlap >= 2 && coverage >= 0.75 -> 75 + overlap
        overlap >= 2 -> 55 + overlap
        overlap == 1 && inputWords.size >= 3 && providerWords.size >= 3 -> 42
        overlap == 1 && inputWords.size <= 2 -> 35
        else -> 0
    }
}

internal fun looseSeriesTitleScore(providerName: String, normalizedInput: String): Int {
    val normalizedProvider = normalizeLookupText(providerName)
    val direct = looseSeriesTitleScoreNormalized(normalizedProvider, normalizedInput)
    val alias = IptvTitleNormalizer.foldUmlautTranscription(normalizedProvider)
    if (alias == normalizedProvider) return direct
    return maxOf(direct, looseSeriesTitleScoreNormalized(alias, normalizedInput))
}

private fun looseSeriesTitleScoreNormalized(normalizedProvider: String, normalizedInput: String): Int {
    if (normalizedProvider.isBlank() || normalizedInput.isBlank()) return 0
    val providerWords = normalizedProvider.split(' ').filter { it.length >= 3 }.toSet()
    val inputWords = normalizedInput.split(' ').filter { it.length >= 3 }.toSet()
    if (providerWords.isEmpty() || inputWords.isEmpty()) return 0
    val overlap = providerWords.intersect(inputWords).size
    return when {
        overlap >= 2 -> 50 + overlap
        overlap == 1 -> 24
        else -> 0
    }
}

private fun rankSeriesCandidate(
    providerName: String,
    normalizedInput: String,
    baseScore: Int
): Int {
    val normalizedProvider = normalizeLookupText(providerName)
    if (normalizedProvider.isBlank() || normalizedInput.isBlank()) return baseScore
    var score = baseScore
    if (normalizedProvider == normalizedInput) score += 500
    if (normalizedProvider.contains(normalizedInput)) score += 320
    if (normalizedInput.contains(normalizedProvider)) score += 180
    val providerHead = normalizedProvider.split(' ').take(2).joinToString(" ")
    if (providerHead.isNotBlank() && normalizedInput.startsWith(providerHead)) score += 110
    return score
}

/**
 * Reads a resolution out of whatever text a provider gives us.
 *
 * IPTV providers mark their variants with words, not numbers - "UHD - The
 * Gentlemen", "FHD - The Gentlemen". Only the live-TV path ([inferQualityLabel])
 * ever knew those words, so every VOD entry fell through to the bare "VOD"
 * badge and three variants of one episode looked identical in the source list.
 * The word list is now the same on both paths.
 *
 * "HD" without a number stays "HD" on purpose: providers use it for both 720p
 * and 1080i, so claiming either would be a guess printed as a fact.
 *
 * Returns a BLANK string when the text names no resolution. It used to return
 * "VOD", which the source menu printed as a badge - a badge that told the user
 * nothing they could not already see from the add-on name, and that looked
 * exactly like a real quality. Saying nothing is the honest answer.
 */
internal fun inferQuality(value: String): String {
    val upper = value.uppercase(Locale.US)
    return when {
        VOD_QUALITY_4K_REGEX.containsMatchIn(upper) -> "4K"
        VOD_QUALITY_1080_REGEX.containsMatchIn(upper) -> "1080p"
        VOD_QUALITY_720_REGEX.containsMatchIn(upper) -> "720p"
        VOD_QUALITY_HD_REGEX.containsMatchIn(upper) -> "HD"
        VOD_QUALITY_576_REGEX.containsMatchIn(upper) -> "576p"
        VOD_QUALITY_480_REGEX.containsMatchIn(upper) -> "480p"
        else -> ""
    }
}

/**
 * First candidate that actually names a resolution wins. Providers disagree
 * about where they put the marker - some on the series ("UHD - The Gentlemen"),
 * some on the episode ("The Gentlemen S02E02 1080p") - so both get looked at,
 * in the order the caller considers most trustworthy.
 */
internal fun inferQualityFrom(vararg candidates: String?): String {
    candidates.forEach { candidate ->
        val value = candidate?.trim().orEmpty()
        if (value.isNotBlank()) {
            val inferred = inferQuality(value)
            if (inferred.isNotBlank()) return inferred
        }
    }
    return ""
}

internal fun vodQualityRank(value: String): Int {
    val upper = value.uppercase(Locale.US)
    return when {
        VOD_QUALITY_4K_REGEX.containsMatchIn(upper) -> 500
        VOD_QUALITY_1080_REGEX.containsMatchIn(upper) -> 400
        VOD_QUALITY_720_REGEX.containsMatchIn(upper) -> 300
        // Between 720p and 480p: better than SD, and never claimed to be more.
        VOD_QUALITY_HD_REGEX.containsMatchIn(upper) -> 250
        VOD_QUALITY_576_REGEX.containsMatchIn(upper) -> 225
        VOD_QUALITY_480_REGEX.containsMatchIn(upper) -> 200
        VOD_QUALITY_360_REGEX.containsMatchIn(upper) -> 100
        else -> 0
    }
}

// ── VOD ID-only index (cheap, built at catalog load) ────────────────────

/**
 * Lightweight TMDB/IMDb → catalog-index map, built inline during
 * `loadXtreamVodStreams` (~100 ms for a 60 k catalog). Lets the common
 * ID-based movie lookup short-circuit to O(1) without paying the
 * full token-index build cost.
 */
internal data class VodIdIndex(
    val items: List<XtreamVodStream>,
    val tmdbMap: Map<String, List<Int>>,
    val imdbMap: Map<String, List<Int>>
)

internal fun buildVodIdIndex(catalog: List<XtreamVodStream>): VodIdIndex {
    if (catalog.isEmpty()) return VodIdIndex(catalog, emptyMap(), emptyMap())
    val tmdbMap = HashMap<String, MutableList<Int>>()
    val imdbMap = HashMap<String, MutableList<Int>>()
    catalog.forEachIndexed { idx, item ->
        val tmdbKey = normalizeTmdbId(item.tmdb)
        if (!tmdbKey.isNullOrBlank()) {
            tmdbMap.getOrPut(tmdbKey) { mutableListOf() }.add(idx)
        }
        val imdbKey = normalizeImdbId(item.imdb)
        if (!imdbKey.isNullOrBlank() && imdbKey != IptvIdSentinels.IMDB_NONE) {
            imdbMap.getOrPut(imdbKey) { mutableListOf() }.add(idx)
        }
    }
    return VodIdIndex(items = catalog, tmdbMap = tmdbMap, imdbMap = imdbMap)
}

// ── VOD catalog index (O(1) ID lookup + O(k) token intersection) ────────

internal data class VodCatalogIndex(
    val createdAtMs: Long,
    val items: List<XtreamVodStream>,
    val tmdbMap: Map<String, List<Int>>,
    val imdbMap: Map<String, List<Int>>,
    val canonicalTitleMap: Map<String, List<Int>>,
    val tokenMap: Map<String, List<Int>>
)

private fun buildVodCatalogIndex(catalog: List<XtreamVodStream>): VodCatalogIndex {
    val tmdbMap = HashMap<String, MutableList<Int>>()
    val imdbMap = HashMap<String, MutableList<Int>>()
    val canonicalTitleMap = HashMap<String, MutableList<Int>>()
    val tokenMap = HashMap<String, MutableList<Int>>()
    catalog.forEachIndexed { idx, item ->
        val tmdbKey = normalizeTmdbId(item.tmdb)
        if (!tmdbKey.isNullOrBlank()) {
            tmdbMap.getOrPut(tmdbKey) { mutableListOf() }.add(idx)
        }
        val imdbKey = normalizeImdbId(item.imdb)
        if (!imdbKey.isNullOrBlank() && imdbKey != IptvIdSentinels.IMDB_NONE) {
            imdbMap.getOrPut(imdbKey) { mutableListOf() }.add(idx)
        }
        val name = item.name?.trim().orEmpty()
        if (name.isNotBlank()) {
            val normalized = normalizeLookupText(name)
            val tokens = extractTitleTokensFromNormalized(normalized)
            if (tokens.isNotEmpty()) {
                val canonical = toCanonicalTitleKeyFromTokens(tokens)
                if (canonical.isNotBlank()) {
                    canonicalTitleMap.getOrPut(canonical) { mutableListOf() }.add(idx)
                }
                // Index-only alias for transcribed umlauts ("Fuer" -> "fur"), so a
                // query for the properly spelled title reaches this entry too.
                val aliasCanonical = toCanonicalTitleKeyFromTokens(umlautAliasTokens(tokens))
                if (aliasCanonical.isNotBlank() && aliasCanonical != canonical) {
                    canonicalTitleMap.getOrPut(aliasCanonical) { mutableListOf() }.add(idx)
                }
                withUmlautAliasTokens(tokens).forEach { token ->
                    tokenMap.getOrPut(token) { mutableListOf() }.add(idx)
                }
            }
        }
    }
    return VodCatalogIndex(
        createdAtMs = System.currentTimeMillis(),
        items = catalog,
        tmdbMap = tmdbMap,
        imdbMap = imdbMap,
        canonicalTitleMap = canonicalTitleMap,
        tokenMap = tokenMap
    )
}

internal fun IptvRepository.ensureVodCatalogIndex(vod: List<XtreamVodStream>): VodCatalogIndex {
    val existing = cachedVodIndex
    if (existing != null && existing.items === vod) {
        return existing
    }
    return buildVodCatalogIndex(vod).also { cachedVodIndex = it }
}

/**
 * Look up movie matches using the indexed catalog. Falls back to a token
 * scan only across a narrow candidate set rather than the whole catalog.
 */
internal fun findMovieCandidatesIndexed(
    index: VodCatalogIndex,
    normalizedTitle: String,
    normalizedTmdb: String?,
    normalizedImdb: String?,
    inputYear: Int?
): List<XtreamVodStream> {
    if (index.items.isEmpty()) return emptyList()

    if (!normalizedTmdb.isNullOrBlank()) {
        val hits = index.tmdbMap[normalizedTmdb].orEmpty()
        if (hits.isNotEmpty()) return hits.map { index.items[it] }
    }
    if (!normalizedImdb.isNullOrBlank() && normalizedImdb != IptvIdSentinels.IMDB_NONE) {
        val hits = index.imdbMap[normalizedImdb].orEmpty()
        if (hits.isNotEmpty()) return hits.map { index.items[it] }
    }
    if (normalizedTitle.isBlank()) return emptyList()

    val canonical = toCanonicalTitleKey(normalizedTitle)
    val canonicalHits = if (canonical.isNotBlank()) {
        index.canonicalTitleMap[canonical].orEmpty().map { index.items[it] }
    } else emptyList()

    // Build candidate pool via token intersection: union of items mentioning any token.
    val queryTokens = extractTitleTokensFromNormalized(normalizedTitle)
    val candidatePoolIdx = LinkedHashSet<Int>()
    queryTokens.forEach { token ->
        index.tokenMap[token]?.forEach { idx -> candidatePoolIdx.add(idx) }
    }
    if (candidatePoolIdx.isEmpty() && canonicalHits.isEmpty()) return emptyList()

    // Score on the candidate set (typically < 100 items even on big catalogs).
    val scored = (canonicalHits.indices.map { canonicalHits[it] } + candidatePoolIdx.map { index.items[it] })
        .asSequence()
        .distinctBy { it.streamId ?: System.identityHashCode(it) }
        .mapNotNull { item ->
            val name = item.name?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val score = scoreNameMatch(name, normalizedTitle)
            if (score <= 0) return@mapNotNull null
            val providerYear = parseYear(item.year ?: name)
            val yearDelta = if (inputYear != null && providerYear != null) {
                kotlin.math.abs(providerYear - inputYear)
            } else null
            val yearAdjust = when {
                inputYear == null || providerYear == null -> 0
                yearDelta == 0 -> 20
                yearDelta == 1 -> 8
                else -> -25
            }
            Pair(item, score + yearAdjust)
        }
        .sortedByDescending { it.second }
        .toList()
    val bestScore = scored.firstOrNull()?.second ?: return emptyList()
    val minScore = maxOf(65, bestScore - 8)
    return scored.takeWhile { it.second >= minScore }.map { it.first }
}

// VOD quality words, in the order they must be tested: the more specific
// token always wins, so "FHD" is never read as the "HD" inside it.
//
// Three different guards, each for a reason that cost a regression once:
//  - Every token refuses a letter or digit IN FRONT of it, so "UHD" does
//    not fire inside a word like "NEUHDORF".
//  - Numbers refuse a trailing digit or X + digit (the width in a pixel
//    pair). "1920x1080" and "1080p" still identify the vertical resolution.
//  - 4K/UHD/FHD also allow a letter after them ("UHDRemux", "4KHDR") -
//    they are unambiguous, so a run-together name still resolves. HD does
//    NOT get that freedom: "HDR" is a colour range, not a resolution, and
//    reading it as HD would be a wrong fact on screen.
//
// "SD" is deliberately absent. It is also the language code for Sindhi,
// and portals that prefix a title with the language ("AL - ", "AR - ",
// "SD - ") are common - there is no way to tell the two apart, so the
// badge stays empty rather than claim the worst quality for a language.
private val VOD_QUALITY_4K_REGEX = Regex("""(?<![A-Z0-9])(?:4K|UHD)(?![0-9])|(?<!\d)2160(?!\d|X\d)""")
