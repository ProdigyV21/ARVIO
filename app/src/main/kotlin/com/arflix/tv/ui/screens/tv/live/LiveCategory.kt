package com.arflix.tv.ui.screens.tv.live

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.StalkerPortalSupport

/** Broad channel genre derived from M3U group name. */
enum class Genre(@StringRes val labelRes: Int) {
    Sports(R.string.live_cat_sports),
    Movies(R.string.movies),
    Series(R.string.series),
    News(R.string.nav_news),
    Kids(R.string.tmdb_genre_kids),
    Music(R.string.live_cat_music),
    Docs(R.string.live_cat_documentary),
    General(R.string.general);
}

/** Picture quality tier derived from channel name / group. */
enum class Quality(val label: String) {
    SD("SD"), HD("HD"), FHD("FHD"), K4("4K"), UNKNOWN("");
}

/**
 * Enriched channel — wraps [IptvChannel] with fields parsed from its
 * M3U metadata so the spec-level sidebar / EPG / badges can render.
 *
 * We never mutate [IptvChannel]; all core IPTV code keeps working.
 *
 * Marked [Immutable] so row/card composables can skip recomposition when the
 * instance is unchanged — without it every guide clock tick re-compares and
 * re-composes all visible rows.
 */
@Immutable
data class EnrichedChannel(
    val source: IptvChannel,
    val number: Int,
    val country: String?, // ISO-ish 2-letter, uppercase, or null if unresolved
    val genre: Genre,
    val quality: Quality,
    val lang: String,     // 2-letter uppercase language hint
    val brandBg: Color,
    val brandFg: Color,
    val isAdult: Boolean,
) {
    val id: String get() = source.id
    /** The user's own name for the channel, else the playlist's. Matching and guides use [source]'s name. */
    val name: String get() = IptvChannelEdits.names[source.id] ?: source.name
    val streamUrl: String get() = source.streamUrl
    val logo: String? get() = source.logo
    val catchupDays: Int get() = source.catchupDays
}

data class LiveCategoryIndex(
    val byCategory: Map<String, List<EnrichedChannel>>,
    val byId: Map<String, EnrichedChannel>,
    val hiddenIds: Set<String> = emptySet(),
    val restrictedIds: Set<String> = emptySet(),
) {
    fun channelsFor(
        categoryId: String,
        favorites: Collection<String>,
        recents: Collection<String>,
    ): List<EnrichedChannel> {
        return when (categoryId) {
            "fav" -> favorites.mapNotNull(byId::get).filterNot { it.isAdult || it.id in hiddenIds || it.id in restrictedIds }
            "recent" -> recents.toList().asReversed().mapNotNull(byId::get).filterNot { it.isAdult || it.id in hiddenIds || it.id in restrictedIds }
            // Folders: LiveTvScreen reads their rows from rememberQuickGuideRows.
            else -> byCategory[categoryId].orEmpty().filterNot { it.id in restrictedIds }
        }
    }

    companion object {
        val Empty = LiveCategoryIndex(emptyMap(), emptyMap())
    }
}

fun LiveCategoryIndex.isVisibleNonAdultChannel(channelId: String): Boolean {
    val channel = byId[channelId] ?: return false
    return !channel.isAdult && channelId !in hiddenIds && channelId !in restrictedIds
}

private data class ChannelTraits(
    val country: String?,
    val genre: Genre,
    val quality: Quality,
    val lang: String,
    val brandBg: Color,
    val brandFg: Color,
    val isAdult: Boolean,
)

private val ADULT_KEYWORDS = listOf("adult", "xxx", "18+", "erot", "nsfw")
private val TAG_RE = Regex("""[|\-:/,]+""")
private val TRIM_PUNCT = Regex("""^[\s\-|:•\u2022]+|[\s\-|:•\u2022]+$""")

// Bucketing codes. Real ISO countries plus language prefixes commonly used in
// IPTV playlists (EN, JA, KO, ZH, AR, SV, DA, EL, CS, HI, HE, FA) so groups
// like "EN | CHRISTMAS 1 4K" resolve instead of falling into the null bucket.
internal val KNOWN_COUNTRIES = setOf(
    // ISO 3166-1 alpha-2 plus the UK/GB, USA aliases
    "NL", "UK", "GB", "US", "USA", "DE", "FR", "IT", "ES", "PT",
    "BE", "TR", "AR", "IN", "BR", "PL", "EX", "SE", "DK", "NO",
    "FI", "RU", "GR", "RO", "HU", "CZ", "AT", "CH", "IE", "JP",
    "KR", "CN", "TW", "HK", "MX", "CA", "AU", "NZ", "ZA", "AE",
    "SA", "EG", "MA", "UA", "BG", "HR", "RS", "SK", "SI", "LT",
    "LV", "EE", "IL",
    // Language codes used as playlist buckets
    "EN", "JA", "KO", "ZH", "SV", "DA", "EL", "CS", "HI", "HE",
    "FA", "AF",
)

private val COUNTRY_ALIASES = mapOf("GB" to "UK", "USA" to "US")

// When rendering a flag for a language/bucket code that isn't itself a valid
// regional-indicator country, substitute the most-representative country flag.
// "EN" → UK flag, "JA" → JP, etc. Keeps sidebar labels honest ("EN") while
// producing a recognisable flag glyph.
private val FLAG_SUBSTITUTES = mapOf(
    "EN" to "GB",
    "UK" to "GB",
    "JA" to "JP",
    "KO" to "KR",
    "ZH" to "CN",
    "SV" to "SE",
    "DA" to "DK",
    "EL" to "GR",
    "CS" to "CZ",
    "HI" to "IN",
    "HE" to "IL",
    "FA" to "IR",
    "AR" to "SA",
    "AF" to "ZA",
)

fun countryFlag(code: String?): String {
    if (code.isNullOrBlank() || code.length != 2) return "🌐"
    val effective = FLAG_SUBSTITUTES[code.uppercase()] ?: code.uppercase()
    return effective.map { ch ->
        val off = 0x1F1E6 + (ch.code - 'A'.code)
        String(Character.toChars(off))
    }.joinToString("")
}

/** Human-readable country / language-bucket name. Matches the mockup
 *  ("NL Netherlands", "US United States", …). */
private val COUNTRY_NAMES = mapOf(
    "NL" to "Netherlands", "UK" to "UK", "GB" to "UK",
    "US" to "USA", "DE" to "Germany", "FR" to "France",
    "IT" to "Italy", "ES" to "Spain", "PT" to "Portugal", "BE" to "Belgium",
    "TR" to "Turkey", "IN" to "India", "BR" to "Brazil", "PL" to "Poland",
    "SE" to "Sweden", "DK" to "Denmark", "NO" to "Norway", "FI" to "Finland",
    "RU" to "Russia", "GR" to "Greece", "RO" to "Romania", "HU" to "Hungary",
    "CZ" to "Czechia", "AT" to "Austria", "CH" to "Switzerland",
    "IE" to "Ireland", "JP" to "Japan", "KR" to "South Korea", "CN" to "China",
    "TW" to "Taiwan", "HK" to "Hong Kong", "MX" to "Mexico", "CA" to "Canada",
    "AU" to "Australia", "NZ" to "New Zealand", "ZA" to "South Africa",
    "AE" to "UAE", "SA" to "Saudi Arabia", "EG" to "Egypt", "MA" to "Morocco",
    "UA" to "Ukraine", "BG" to "Bulgaria", "HR" to "Croatia", "RS" to "Serbia",
    "SK" to "Slovakia", "SI" to "Slovenia", "LT" to "Lithuania",
    "LV" to "Latvia", "EE" to "Estonia", "IL" to "Israel",
    // Language buckets
    "EN" to "English", "JA" to "Japanese", "KO" to "Korean", "ZH" to "Chinese",
    "AR" to "Arabic", "SV" to "Swedish", "DA" to "Danish", "EL" to "Greek",
    "CS" to "Czech", "HI" to "Hindi", "HE" to "Hebrew", "FA" to "Persian",
    "AF" to "South Africa",
)

fun countryName(code: String): String = COUNTRY_NAMES[code.uppercase()] ?: code

/** Parse a genre out of any slice of text (group name, channel name, etc). */
fun genreFromText(text: String): Genre {
    val t = text.lowercase()
    return when {
        "sport" in t || "espn" in t || "uefa" in t -> Genre.Sports
        "movie" in t || "cinema" in t || "film" in t -> Genre.Movies
        "series" in t || "show" in t -> Genre.Series
        "news" in t || "cnn" in t || "bbc news" in t -> Genre.News
        "kids" in t || "cartoon" in t || "child" in t || "family" in t -> Genre.Kids
        "music" in t || "mtv" in t || "hits" in t -> Genre.Music
        "doc" in t || "history" in t || "discovery" in t || "nat geo" in t -> Genre.Docs
        else -> Genre.General
    }
}

private val SD_QUALITY_TOKEN = Regex("""\b(?:SD|480[PI]?|576[PI]?)\b""")

/** Parse a quality tier out of channel/group name, without guessing missing quality. */
fun qualityFromText(text: String): Quality {
    val t = text.uppercase()
    return when {
        "4K" in t || "UHD" in t || "2160" in t -> Quality.K4
        "FHD" in t || "1080" in t -> Quality.FHD
        "HD" in t || "720" in t -> Quality.HD
        SD_QUALITY_TOKEN.containsMatchIn(t) -> Quality.SD
        else -> Quality.UNKNOWN
    }
}

private fun qualityFromLabel(label: String?): Quality? {
    val normalized = label?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val quality = qualityFromText(normalized)
    return quality.takeUnless { it == Quality.UNKNOWN }
}

private fun IptvChannel.metadataQuality(): Quality = qualityFromLabel(qualityLabel)
    ?: qualityFromText(name).takeUnless { it == Quality.UNKNOWN }
    ?: qualityFromText(group)

/** Extract a 2-letter bucket code from a group/channel name. Accepts ISO
 *  country codes or language prefixes (EN, JA, …) commonly used in IPTV. */
fun countryFromText(text: String): String? {
    val tokens = text.split(TAG_RE).map { it.trim().trim('[', ']', '(', ')') }
    for (tok in tokens) {
        if (tok.length in 2..3) {
            val up = tok.uppercase()
            val canonical = COUNTRY_ALIASES[up] ?: up
            if (canonical.length == 2 && canonical in KNOWN_COUNTRIES) return canonical
        }
    }
    // Fallback: first two/three chars of the string — handles "UK|Sports"
    // and similar no-delimiter prefixes.
    val head = text.trim().take(3).uppercase()
    val two = head.take(2)
    if (two in KNOWN_COUNTRIES) return COUNTRY_ALIASES[two] ?: two
    if (head in COUNTRY_ALIASES) return COUNTRY_ALIASES[head]
    return null
}

fun isAdultGroup(group: String, name: String): Boolean {
    val t = (group + " " + name).lowercase()
    return ADULT_KEYWORDS.any { it in t }
}

fun brandForGenre(genre: Genre): LiveColors.Brand = when (genre) {
    Genre.News    -> LiveColors.BrandNews
    Genre.Sports  -> LiveColors.BrandSport
    Genre.Movies  -> LiveColors.BrandMovies
    Genre.Series  -> LiveColors.BrandSeries
    Genre.Kids    -> LiveColors.BrandKids
    Genre.Music   -> LiveColors.BrandMusic
    Genre.Docs    -> LiveColors.BrandDocs
    Genre.General -> LiveColors.BrandGeneral
}

private fun IptvChannel.traits(): ChannelTraits {
    val combined = "$group | $name"
    val country = this.country
        ?.trim()
        ?.uppercase()
        ?.let { COUNTRY_ALIASES[it] ?: it }
        ?.takeIf { it in KNOWN_COUNTRIES }
        ?: countryFromText(group)
        ?: countryFromText(name)
    val genre = genreFromText(combined)
    val quality = metadataQuality()
    val lang = this.language
        ?.trim()
        ?.uppercase()
        ?.take(2)
        ?.takeIf { it.length == 2 }
        ?: country
        ?: "EN"
    val brand = brandForGenre(genre)
    return ChannelTraits(
        country = country,
        genre = genre,
        quality = quality,
        lang = lang,
        brandBg = brand.bg,
        brandFg = brand.fg,
        isAdult = isAdultGroup(group, name),
    )
}

fun IptvChannel.enrich(number: Int): EnrichedChannel {
    val traits = traits()
    return EnrichedChannel(
        source = this,
        number = number,
        country = traits.country,
        genre = traits.genre,
        quality = traits.quality,
        lang = traits.lang,
        brandBg = traits.brandBg,
        brandFg = traits.brandFg,
        isAdult = traits.isAdult,
    )
}

// ─────────────────────────────────────────────────────────────────────────
// Category tree (spec §5)
// ─────────────────────────────────────────────────────────────────────────

fun IptvChannel.enrichForFastStartup(number: Int): EnrichedChannel {
    val rawCountry = country
        ?.trim()
        ?.uppercase()
        ?.let { COUNTRY_ALIASES[it] ?: it }
        ?.takeIf { it in KNOWN_COUNTRIES }
    val lang = language
        ?.trim()
        ?.uppercase()
        ?.take(2)
        ?.takeIf { it.length == 2 }
        ?: rawCountry
        ?: "EN"
    val quality = metadataQuality()
    val brand = LiveColors.BrandGeneral
    return EnrichedChannel(
        source = this,
        number = number,
        country = rawCountry,
        genre = Genre.General,
        quality = quality,
        lang = lang,
        brandBg = brand.bg,
        brandFg = brand.fg,
        isAdult = isAdultGroup(group, name),
    )
}

data class LiveCategory(
    val id: String,
    val label: String,
    val count: Int,
    val iconToken: CategoryIcon,
    val flagEmoji: String? = null,
    val children: List<LiveCategory> = emptyList(),
    val playlistGroupName: String? = null,
    val playlistId: String? = null,
) {
    val isGroup: Boolean get() = children.isNotEmpty()
}

internal fun prepareGuideChannels(
    channels: List<EnrichedChannel>,
    categoryId: String,
    sortOrder: String,
    hiddenGroups: Set<String>,
    restrictedGroups: Set<String>,
    channelOrder: Map<String, List<String>> = emptyMap(),
): List<EnrichedChannel> {
    val visible = channels.filterNot {
        isHiddenPlaylistGroup(it, hiddenGroups) || isRestrictedPlaylistGroup(it, restrictedGroups) ||
            (categoryId in setOf("all", "fav", "recent") && it.isAdult)
    }.distinctBy { it.id }
    return if (categoryId == "fav" || categoryId == "recent") visible
        else applyManualChannelOrder(sortChannelsByConfiguredOrder(visible, sortOrder), categoryId, channelOrder)
}

/**
 * Manual channel order of a playlist category (set in ARVIO Web Settings):
 * channels listed for the category's `playlistId|group` key come first, in
 * that order; every other channel keeps the configured sort order after them.
 * Only playlist categories (`grp:`) are affected; "All", countries and the
 * global sections keep the sort order.
 */
internal fun applyManualChannelOrder(
    channels: List<EnrichedChannel>,
    categoryId: String,
    channelOrder: Map<String, List<String>>,
): List<EnrichedChannel> {
    if (channelOrder.isEmpty() || channels.size < 2 || !categoryId.startsWith("grp:")) return channels
    val ranks = HashMap<String, Map<String, Int>>()
    fun rankOf(channel: EnrichedChannel): Int {
        val key = playlistGroupKey(channelPlaylistId(channel.id), channel.source.group)
        val rank = ranks.getOrPut(key) {
            channelOrder[key]?.withIndex()?.associate { (index, id) -> id to index }.orEmpty()
        }
        return rank[channel.id] ?: Int.MAX_VALUE
    }
    if (channels.none { rankOf(it) != Int.MAX_VALUE }) return channels
    return channels.sortedBy(::rankOf)
}

internal fun sortChannelsByConfiguredOrder(
    channels: List<EnrichedChannel>,
    sortOrder: String,
): List<EnrichedChannel> = when (sortOrder) {
    "number" -> channels.sortedWith { first, second ->
        val firstNumber = first.source.providerChannelNumber?.trim()?.toBigDecimalOrNull()
        val secondNumber = second.source.providerChannelNumber?.trim()?.toBigDecimalOrNull()
        when {
            firstNumber != null && secondNumber != null -> firstNumber.compareTo(secondNumber)
            firstNumber != null -> -1
            secondNumber != null -> 1
            else -> 0
        }
    }
    "name" -> channels.sortedWith { first, second ->
        first.name.compareTo(second.name, ignoreCase = true)
    }
    else -> channels
}

enum class CategoryIcon { Favorite, Recent, All, Grid, Sport, Movie, News, Kids, Docs, Music, Lock, Country, SubEntry, Folder }

/**
 * Display-localization for category labels. The stored [LiveCategory.label] stays in English
 * so grouping/comparison logic keeps working; only the rendered text is localized here.
 * Dynamic labels (country names, "4K | Ultra HD", playlist group names, …) pass through.
 */
@Composable
fun liveCategoryLabel(raw: String): String = when (raw) {
    "Favorites" -> stringResource(R.string.live_cat_favorites)
    "Recently Watched" -> stringResource(R.string.live_cat_recently_watched)
    "All Channels" -> stringResource(R.string.live_label_all_channels)
    "Sports" -> stringResource(R.string.live_cat_sports)
    "Adult" -> stringResource(R.string.live_cat_adult)
    "Ungrouped" -> stringResource(R.string.live_cat_ungrouped)
    "Sports · Global" -> stringResource(R.string.live_cat_global_sports)
    "Movies · Global" -> stringResource(R.string.live_cat_global_movies)
    "News · Global" -> stringResource(R.string.live_cat_global_news)
    "Kids · Global" -> stringResource(R.string.live_cat_global_kids)
    "Documentary" -> stringResource(R.string.live_cat_documentary)
    "Music" -> stringResource(R.string.live_cat_music)
    // Playlists often say "Undefined" for channels without a group; that is our "Ungrouped".
    "Undefined", "undefined" -> stringResource(R.string.live_cat_ungrouped)
    else -> tidyPlaylistGroupName(raw)
}

/** "Entertainment;Music" (a channel in two groups) reads as "Entertainment · Music". */
internal fun tidyPlaylistGroupName(raw: String): String =
    if (';' !in raw) raw else raw.split(';').map(String::trim).filter(String::isNotEmpty).joinToString(" · ")

/** "%d channels" with a singular for one channel, in the languages whose wording we know. */
@Composable
fun liveChannelsLabel(count: Int): String =
    if (count == 1) stringResource(R.string.live_channel_count_one, count)
    else singularChannelLabel(stringResource(R.string.live_channels_count, count), count)

internal fun singularChannelLabel(label: String, count: Int): String =
    if (count != 1) label else when (label) {
        "1 channels" -> "1 channel"
        "1 kanalen" -> "1 kanaal"
        "1 canales" -> "1 canal"
        else -> label
    }

/**
 * Category display names set in ARVIO Web Settings (iptvByProfile.groupNames:
 * `playlistId|group` -> name). Provided by [LiveTvScreen] for the sidebar and
 * the group home; everything else keeps working on the playlist's own name.
 */
val LocalLiveGroupNames = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

/** The name the user gave this playlist category in ARVIO Web, or null (also for non-playlist categories). */
internal fun customGroupName(category: LiveCategory, names: Map<String, String>): String? {
    if (names.isEmpty()) return null
    val playlistId = category.playlistId?.removePrefix("source:")?.takeIf { it.isNotBlank() } ?: return null
    val group = category.playlistGroupName ?: return null
    return names[playlistGroupKey(playlistId, group)]
}

/** The label shown for a category: the user's own name for a playlist category, else [fallback] localized. */
@Composable
fun liveCategoryDisplayLabel(category: LiveCategory, fallback: String = category.label): String =
    customGroupName(category, LocalLiveGroupNames.current) ?: liveCategoryLabel(fallback)

/** Display-localization for [LiveSection.label] section headers. Unknown headers pass through. */
@Composable
fun liveSectionLabel(raw: String): String = when (raw) {
    "PLAYLIST" -> stringResource(R.string.settings_section_categories)
    "ADULT" -> stringResource(R.string.live_section_adult)
    "HIDDEN" -> stringResource(R.string.live_section_hidden)
    else -> raw
}

data class LiveSection(val id: String, val label: String, val categories: List<LiveCategory>)

data class LiveCategoryTree(
    val top: List<LiveCategory>,
    val global: LiveSection,
    val countries: LiveSection,
    val adult: LiveSection,
    val hidden: LiveSection = LiveSection("hidden", "HIDDEN", emptyList()),
) {
    val allSections: List<LiveSection> = listOf(global, countries, adult)
    fun byId(id: String): LiveCategory? {
        if (folderIdOf(id) != null) return folderCategoryById(id)
        fun findIn(category: LiveCategory): LiveCategory? {
            if (category.id == id) return category
            category.children.forEach { child ->
                findIn(child)?.let { return it }
            }
            return null
        }
        top.forEach { category ->
            findIn(category)?.let { return it }
        }
        for (section in allSections) {
            for (cat in section.categories) {
                findIn(cat)?.let { return it }
            }
        }
        return null
    }
}

internal fun playlistGroupLabel(group: String): String {
    return group.trim().ifBlank { "Ungrouped" }
}

/**
 * Resolves the playlist id used to build a hidden-group key (`playlistId|group`)
 * for a given channel id. M3U/Xtream ids are shaped `<playlistId>:<origId>`, so
 * the first segment is the playlist id. Stalker ids are shaped
 * `stalker:<portalId>:<origId>`; hidden groups for Stalker portals are stored
 * under the *portal* id (e.g. `stalker1|group`), not the literal `stalker`
 * prefix, so the portal segment must be returned for the key to match.
 */
internal fun channelPlaylistId(channelId: String): String =
    StalkerPortalSupport.playlistIdFromChannelId(channelId)

private fun playlistGroupKey(playlistId: String, group: String): String {
    return com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, playlistGroupLabel(group))
}

fun isHiddenPlaylistGroup(channel: EnrichedChannel, hiddenGroups: Set<String>): Boolean {
    if (hiddenGroups.isEmpty()) return false
    val playlistId = channelPlaylistId(channel.id)
    return playlistGroupKey(playlistId, channel.source.group) in hiddenGroups
}

fun isRestrictedPlaylistGroup(channel: EnrichedChannel, restrictedGroups: Set<String>): Boolean {
    if (restrictedGroups.isEmpty()) return false
    val playlistId = channelPlaylistId(channel.id)
    return playlistGroupKey(playlistId, channel.source.group) in restrictedGroups
}

fun isRestrictedPlaylistGroup(channel: IptvChannel, restrictedGroups: Set<String>): Boolean {
    if (restrictedGroups.isEmpty()) return false
    val playlistId = channelPlaylistId(channel.id)
    return playlistGroupKey(playlistId, channel.group) in restrictedGroups
}

internal fun isHiddenPlaylistGroup(channel: IptvChannel, hiddenGroups: Set<String>): Boolean {
    if (hiddenGroups.isEmpty()) return false
    val playlistId = channelPlaylistId(channel.id)
    return playlistGroupKey(playlistId, channel.group) in hiddenGroups
}

fun playlistGroupCategoryId(playlistId: String, group: String): String {
    val normalized = playlistGroupLabel(group).lowercase()
    return "grp:$playlistId:${normalized.hashCode().toUInt().toString(16)}"
}

/**
 * Build the category tree from a list of enriched channels. Counts are
 * computed up front so the sidebar can render without filtering again.
 */
fun buildCategoryTree(
    channels: List<EnrichedChannel>,
    favoritesCount: Int,
    recentCount: Int,
    hiddenGroups: Set<String> = emptySet(),
    groupOrder: List<String> = emptyList(),
): LiveCategoryTree {
    data class CountryAccumulator(
        var total: Int = 0,
        var general: Int = 0,
        var k4: Int = 0,
        var fhd: Int = 0,
        var sports: Int = 0,
        var movies: Int = 0,
        var news: Int = 0,
        var kids: Int = 0,
        var series: Int = 0,
        var docs: Int = 0,
    )

    var allCount = 0
    var adultCount = 0
    var ultraHdCount = 0
    var sportsCount = 0
    var moviesCount = 0
    var newsCount = 0
    var kidsCount = 0
    var docsCount = 0
    var musicCount = 0
    val countryAccumulators = LinkedHashMap<String, CountryAccumulator>()
    val playlistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroups = hiddenGroups.toHashSet()

    channels.forEach { channel ->
        val playlistId = channelPlaylistId(channel.id)
        val hiddenPlaylistId = playlistId
        val groupLabel = playlistGroupLabel(channel.source.group)
        val groupKey = playlistGroupKey(hiddenPlaylistId, groupLabel)
        val groupId = playlistGroupCategoryId(playlistId, channel.source.group)
        val targetCounts = if (groupKey in hiddenPlaylistGroups) hiddenPlaylistGroupCounts else playlistGroupCounts
        val groupCount = targetCounts[groupId]?.second ?: 0
        targetCounts[groupId] = groupLabel to (groupCount + 1)
        if (groupKey in hiddenPlaylistGroups) {
            return@forEach
        }

        if (channel.isAdult) {
            adultCount += 1
            return@forEach
        }

        allCount += 1
        when (channel.quality) {
            Quality.K4 -> ultraHdCount += 1
            else -> Unit
        }
        when (channel.genre) {
            Genre.Sports -> sportsCount += 1
            Genre.Movies -> moviesCount += 1
            Genre.News -> newsCount += 1
            Genre.Kids -> kidsCount += 1
            Genre.Docs -> docsCount += 1
            Genre.Music -> musicCount += 1
            else -> Unit
        }

        val countryCode = channel.country
        if (!countryCode.isNullOrBlank()) {
            val country = countryAccumulators.getOrPut(countryCode) { CountryAccumulator() }
            country.total += 1
            when (channel.genre) {
                Genre.General -> country.general += 1
                Genre.Sports -> country.sports += 1
                Genre.Movies -> country.movies += 1
                Genre.News -> country.news += 1
                Genre.Kids -> country.kids += 1
                Genre.Series -> country.series += 1
                Genre.Docs -> country.docs += 1
                else -> Unit
            }
            when (channel.quality) {
                Quality.K4 -> country.k4 += 1
                Quality.FHD -> country.fhd += 1
                else -> Unit
            }
        }
    }

    val autoGlobal = listOf(
        LiveCategory("g-4k",     "4K | Ultra HD",      ultraHdCount, CategoryIcon.Grid),
        LiveCategory("g-sports", "Sports · Global",    sportsCount, CategoryIcon.Sport),
        LiveCategory("g-movies", "Movies · Global",    moviesCount, CategoryIcon.Movie),
        LiveCategory("g-news",   "News · Global",      newsCount,   CategoryIcon.News),
        LiveCategory("g-kids",   "Kids · Global",      kidsCount,   CategoryIcon.Kids),
        LiveCategory("g-docs",   "Documentary",        docsCount,   CategoryIcon.Docs),
        LiveCategory("g-music",  "Music",              musicCount,  CategoryIcon.Music),
    ).filter { it.count > 0 }

    val countryCategories = countryAccumulators
        .entries
        .sortedByDescending { it.value.total }
        .map { (code, counts) ->
            val subs = buildList {
                fun addChild(tag: String, count: Int) {
                    if (count <= 0) return
                    add(
                        LiveCategory(
                            id = "$code-$tag",
                            label = "$code | ${tag.replaceFirstChar(Char::uppercase)}",
                            count = count,
                            iconToken = CategoryIcon.SubEntry,
                        )
                    )
                }
                addChild("general", counts.general)
                addChild("4k", counts.k4)
                addChild("fhd", counts.fhd)
                addChild("sports", counts.sports)
                addChild("movies", counts.movies)
                addChild("news", counts.news)
                addChild("kids", counts.kids)
                addChild("entertainment", counts.series)
                addChild("documentary", counts.docs)
            }
            LiveCategory(
                id = code,
                label = countryName(code),
                count = counts.total,
                iconToken = CategoryIcon.Country,
                flagEmoji = countryFlag(code),
                children = subs,
            )
        }

    val adultCategories = listOf(
        LiveCategory("adult", "Adult", adultCount, CategoryIcon.Lock),
    ).filter { it.count > 0 }
    val top = listOf(
        LiveCategory("fav", "Favorites", favoritesCount, CategoryIcon.Favorite),
        LiveCategory("recent", "Recently Watched", recentCount, CategoryIcon.Recent),
        LiveCategory(
            id = "all",
            label = "All Channels",
            count = allCount,
            iconToken = CategoryIcon.All,
            children = autoGlobal + countryCategories + adultCategories,
        ),
    )
    val playlistGroups = orderPlaylistGroups(playlistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val hiddenGroups = orderPlaylistGroups(hiddenPlaylistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val global = LiveSection("playlist", "PLAYLIST", playlistGroups)
    val countries = LiveSection("matched", "MATCHED", emptyList())
    val adult = LiveSection("adult", "ADULT", emptyList())
    val hidden = LiveSection("hidden", "HIDDEN", hiddenGroups)

    return LiveCategoryTree(top = top, global = global, countries = countries, adult = adult, hidden = hidden)
}

fun buildCategoryTree(
    channels: List<IptvChannel>,
    favorites: Set<String>,
    recents: Set<String>,
    hiddenGroups: Set<String> = emptySet(),
    groupOrder: List<String> = emptyList(),
): LiveCategoryTree {
    data class RawCountryAccumulator(
        var total: Int = 0,
        var general: Int = 0,
        var k4: Int = 0,
        var fhd: Int = 0,
        var sports: Int = 0,
        var movies: Int = 0,
        var news: Int = 0,
        var kids: Int = 0,
        var series: Int = 0,
        var docs: Int = 0,
    )

    var allCount = 0
    var adultCount = 0
    var ultraHdCount = 0
    var sportsCount = 0
    var moviesCount = 0
    var newsCount = 0
    var kidsCount = 0
    var docsCount = 0
    var musicCount = 0
    val countryAccumulators = LinkedHashMap<String, RawCountryAccumulator>()
    val playlistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroups = hiddenGroups.toHashSet()

    channels.forEach { channel ->
        val playlistId = channelPlaylistId(channel.id)
        val hiddenPlaylistId = playlistId
        val traits = channel.traits()
        val groupLabel = playlistGroupLabel(channel.group)
        val groupKey = playlistGroupKey(hiddenPlaylistId, groupLabel)
        val groupId = playlistGroupCategoryId(playlistId, channel.group)
        val targetCounts = if (groupKey in hiddenPlaylistGroups) hiddenPlaylistGroupCounts else playlistGroupCounts
        val groupCount = targetCounts[groupId]?.second ?: 0
        targetCounts[groupId] = groupLabel to (groupCount + 1)
        if (groupKey in hiddenPlaylistGroups) {
            return@forEach
        }

        if (traits.isAdult) {
            adultCount += 1
            return@forEach
        }

        allCount += 1
        if (traits.quality == Quality.K4) ultraHdCount += 1
        when (traits.genre) {
            Genre.Sports -> sportsCount += 1
            Genre.Movies -> moviesCount += 1
            Genre.News -> newsCount += 1
            Genre.Kids -> kidsCount += 1
            Genre.Docs -> docsCount += 1
            Genre.Music -> musicCount += 1
            else -> Unit
        }

        val countryCode = traits.country
        if (!countryCode.isNullOrBlank()) {
            val country = countryAccumulators.getOrPut(countryCode) { RawCountryAccumulator() }
            country.total += 1
            when (traits.genre) {
                Genre.General -> country.general += 1
                Genre.Sports -> country.sports += 1
                Genre.Movies -> country.movies += 1
                Genre.News -> country.news += 1
                Genre.Kids -> country.kids += 1
                Genre.Series -> country.series += 1
                Genre.Docs -> country.docs += 1
                else -> Unit
            }
            when (traits.quality) {
                Quality.K4 -> country.k4 += 1
                Quality.FHD -> country.fhd += 1
                else -> Unit
            }
        }
    }

    val autoGlobal = listOf(
        LiveCategory("g-4k", "4K | Ultra HD", ultraHdCount, CategoryIcon.Grid),
        LiveCategory("g-sports", "Sports · Global", sportsCount, CategoryIcon.Sport),
        LiveCategory("g-movies", "Movies · Global", moviesCount, CategoryIcon.Movie),
        LiveCategory("g-news", "News · Global", newsCount, CategoryIcon.News),
        LiveCategory("g-kids", "Kids · Global", kidsCount, CategoryIcon.Kids),
        LiveCategory("g-docs", "Documentary", docsCount, CategoryIcon.Docs),
        LiveCategory("g-music", "Music", musicCount, CategoryIcon.Music),
    ).filter { it.count > 0 }

    val countryCategories = countryAccumulators
        .entries
        .sortedByDescending { it.value.total }
        .map { (code, counts) ->
            val subs = buildList {
                fun addChild(tag: String, count: Int) {
                    if (count <= 0) return
                    add(
                        LiveCategory(
                            id = "$code-$tag",
                            label = "$code | ${tag.replaceFirstChar(Char::uppercase)}",
                            count = count,
                            iconToken = CategoryIcon.SubEntry,
                        )
                    )
                }
                addChild("general", counts.general)
                addChild("4k", counts.k4)
                addChild("fhd", counts.fhd)
                addChild("sports", counts.sports)
                addChild("movies", counts.movies)
                addChild("news", counts.news)
                addChild("kids", counts.kids)
                addChild("entertainment", counts.series)
                addChild("documentary", counts.docs)
            }
            LiveCategory(
                id = code,
                label = countryName(code),
                count = counts.total,
                iconToken = CategoryIcon.Country,
                flagEmoji = countryFlag(code),
                children = subs,
            )
        }

    val adultCategories = listOf(LiveCategory("adult", "Adult", adultCount, CategoryIcon.Lock)).filter { it.count > 0 }
    val channelIds = channels.asSequence()
        .filterNot { channel -> isAdultGroup(channel.group, channel.name) || isHiddenPlaylistGroup(channel, hiddenGroups) }
        .map { it.id }
        .toHashSet()
    val top = listOf(
        LiveCategory("fav", "Favorites", favorites.count { it in channelIds }, CategoryIcon.Favorite),
        LiveCategory("recent", "Recently Watched", recents.count { it in channelIds }, CategoryIcon.Recent),
        LiveCategory(
            id = "all",
            label = "All Channels",
            count = allCount,
            iconToken = CategoryIcon.All,
            children = autoGlobal + countryCategories + adultCategories,
        ),
    )
    val playlistGroups = orderPlaylistGroups(playlistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val hiddenGroups = orderPlaylistGroups(hiddenPlaylistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val global = LiveSection("playlist", "PLAYLIST", playlistGroups)
    val countries = LiveSection("matched", "MATCHED", emptyList())
    val adult = LiveSection("adult", "ADULT", emptyList())
    val hidden = LiveSection("hidden", "HIDDEN", hiddenGroups)

    return LiveCategoryTree(top = top, global = global, countries = countries, adult = adult, hidden = hidden)
}

internal fun playlistIdFromGroupCategoryId(id: String): String? {
    if (!id.startsWith("grp:")) return null
    return id.removePrefix("grp:")
        .substringBefore(':', missingDelimiterValue = "")
        .takeIf { it.isNotBlank() }
}

private fun orderPlaylistGroups(
    groups: LinkedHashMap<String, Pair<String, Int>>,
    groupOrder: List<String>,
): List<Map.Entry<String, Pair<String, Int>>> {
    if (groups.isEmpty()) return emptyList()
    if (groupOrder.isEmpty()) return groups.entries.toList()
    val orderMap = groupOrder.asSequence()
        .flatMap { rawOrder ->
            val trimmed = rawOrder.trim()
            val groupName = com.arflix.tv.data.model.PlaylistGroupKey(trimmed).groupName
            sequenceOf(trimmed, playlistGroupLabel(groupName))
        }
        .distinct()
        .withIndex()
        .associate { (index, key) -> key to index }
    return groups.entries.sortedWith(
        compareBy<Map.Entry<String, Pair<String, Int>>> { entry ->
            val playlistId = playlistIdFromGroupCategoryId(entry.key).orEmpty()
            val label = playlistGroupLabel(entry.value.first)
            orderMap[playlistGroupKey(playlistId, label)]
                ?: orderMap[label]
                ?: Int.MAX_VALUE
        }
            .thenBy { entry -> groups.keys.indexOf(entry.key) }
    )
}

private fun rawCategoryMatcher(
    categoryId: String,
    favorites: Set<String>,
    recents: Set<String>,
): (IptvChannel) -> Boolean {
    if (categoryId == "all") return { ch -> !ch.traits().isAdult }
    if (categoryId == "fav") return { ch -> ch.id in favorites && !ch.traits().isAdult }
    if (categoryId == "recent") return { ch -> ch.id in recents && !ch.traits().isAdult }
    if (categoryId == "adult") return { ch -> ch.traits().isAdult }
    if (categoryId.startsWith("grp:")) return { ch -> playlistGroupCategoryId(channelPlaylistId(ch.id), ch.group) == categoryId }
    if (categoryId == "g-4k") return { ch -> ch.traits().let { !it.isAdult && it.quality == Quality.K4 } }
    if (categoryId == "g-sports") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.Sports } }
    if (categoryId == "g-movies") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.Movies } }
    if (categoryId == "g-news") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.News } }
    if (categoryId == "g-kids") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.Kids } }
    if (categoryId == "g-docs") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.Docs } }
    if (categoryId == "g-music") return { ch -> ch.traits().let { !it.isAdult && it.genre == Genre.Music } }
    if (categoryId.length == 2 && categoryId.all { it.isUpperCase() }) {
        return { ch -> ch.traits().let { !it.isAdult && it.country == categoryId } }
    }
    if ("-" in categoryId) {
        val parts = categoryId.split("-", limit = 2)
        val cc = parts.getOrNull(0).orEmpty()
        val tag = parts.getOrNull(1).orEmpty()
        return { ch: IptvChannel ->
            val traits = ch.traits()
            if (traits.country != cc || traits.isAdult) {
                false
            } else {
                when (tag) {
                    "general" -> traits.genre == Genre.General
                    "4k" -> traits.quality == Quality.K4
                    "fhd" -> traits.quality == Quality.FHD
                    "sports" -> traits.genre == Genre.Sports
                    "movies" -> traits.genre == Genre.Movies
                    "news" -> traits.genre == Genre.News
                    "kids" -> traits.genre == Genre.Kids
                    "entertainment" -> traits.genre == Genre.Series
                    "documentary" -> traits.genre == Genre.Docs
                    else -> false
                }
            }
        }
    }
    return { ch -> !ch.traits().isAdult }
}

fun buildFastStartupChannelState(
    channels: List<IptvChannel>,
    favorites: Set<String>,
    recents: Set<String>,
    hiddenGroups: Set<String> = emptySet(),
    groupOrder: List<String> = emptyList(),
): EnrichedChannels {
    if (channels.isEmpty()) return EnrichedChannels.Empty

    val allChannels = ArrayList<EnrichedChannel>(channels.size)
    val byId = LinkedHashMap<String, EnrichedChannel>(channels.size)
    val buckets = LinkedHashMap<String, MutableList<EnrichedChannel>>()
    val hiddenIds = LinkedHashSet<String>()
    val playlistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenPlaylistGroups = hiddenGroups.toHashSet()
    val favoritesSet = favorites.toHashSet()
    val recentsSet = recents.toHashSet()

    var allCount = 0
    var favoriteCount = 0
    var recentCount = 0
    var adultCount = 0
    var ultraHdCount = 0

    fun add(categoryId: String, channel: EnrichedChannel) {
        buckets.getOrPut(categoryId) { ArrayList() }.add(channel)
    }

    channels.forEachIndexed { index, rawChannel ->
        val channel = rawChannel.enrichForFastStartup(index + 1)
        val playlistId = channelPlaylistId(rawChannel.id)
        val hiddenPlaylistId = playlistId
        val groupLabel = playlistGroupLabel(rawChannel.group)
        val groupKey = playlistGroupKey(hiddenPlaylistId, groupLabel)
        val groupId = playlistGroupCategoryId(playlistId, rawChannel.group)
        val hidden = groupKey in hiddenPlaylistGroups

        allChannels += channel
        byId[channel.id] = channel
        add(groupId, channel)

        val targetCounts = if (hidden) hiddenPlaylistGroupCounts else playlistGroupCounts
        val groupCount = targetCounts[groupId]?.second ?: 0
        targetCounts[groupId] = groupLabel to (groupCount + 1)

        if (hidden) {
            hiddenIds += channel.id
            return@forEachIndexed
        }
        if (channel.isAdult) {
            adultCount += 1
            add("adult", channel)
            return@forEachIndexed
        }

        allCount += 1
        add("all", channel)
        if (channel.id in favoritesSet) favoriteCount += 1
        if (channel.id in recentsSet) recentCount += 1
        if (channel.quality == Quality.K4) {
            ultraHdCount += 1
            add("g-4k", channel)
        }
        channel.country?.takeIf { it.isNotBlank() }?.let { country ->
            add(country, channel)
        }
    }

    val autoGlobal = listOf(
        LiveCategory("g-4k", "4K | Ultra HD", ultraHdCount, CategoryIcon.Grid),
    ).filter { it.count > 0 }
    val adultCategories = listOf(
        LiveCategory("adult", "Adult", adultCount, CategoryIcon.Lock),
    ).filter { it.count > 0 }
    val top = listOf(
        LiveCategory("fav", "Favorites", favoriteCount, CategoryIcon.Favorite),
        LiveCategory("recent", "Recently Watched", recentCount, CategoryIcon.Recent),
        LiveCategory(
            id = "all",
            label = "All Channels",
            count = allCount,
            iconToken = CategoryIcon.All,
            children = autoGlobal + adultCategories,
        ),
    )
    val playlistGroups = orderPlaylistGroups(playlistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val hidden = orderPlaylistGroups(hiddenPlaylistGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    return EnrichedChannels(
        all = allChannels,
        tree = LiveCategoryTree(
            top = top,
            global = LiveSection("playlist", "PLAYLIST", playlistGroups),
            countries = LiveSection("matched", "MATCHED", emptyList()),
            adult = LiveSection("adult", "ADULT", emptyList()),
            hidden = LiveSection("hidden", "HIDDEN", hidden),
        ),
        index = LiveCategoryIndex(
            byCategory = buckets.mapValues { (_, value) -> value.toList() },
            byId = byId,
            hiddenIds = hiddenIds,
        ),
    )
}

fun buildPagedStartupChannelState(
    channels: List<IptvChannel>,
    totalChannelCount: Int,
    playlistGroupCounts: List<Triple<String, String, Int>>,
    favorites: Set<String>,
    recents: Set<String>,
    hiddenGroups: Set<String> = emptySet(),
    groupOrder: List<String> = emptyList(),
    windowOffset: Int = 0,
): EnrichedChannels {
    val visibleWindow = channels.mapIndexed { index, rawChannel ->
        rawChannel.enrichForFastStartup(windowOffset + index + 1)
    }
    val byId = LinkedHashMap<String, EnrichedChannel>(visibleWindow.size)
    val byCategory = LinkedHashMap<String, MutableList<EnrichedChannel>>()
    val hiddenIds = LinkedHashSet<String>()
    val hiddenPlaylistGroups = hiddenGroups.toHashSet()

    fun add(categoryId: String, channel: EnrichedChannel) {
        byCategory.getOrPut(categoryId) { ArrayList() }.add(channel)
    }

    visibleWindow.forEach { channel ->
        byId[channel.id] = channel
        if (channel.id in favorites) add("fav", channel)
        if (channel.id in recents) add("recent", channel)
        val playlistId = channelPlaylistId(channel.source.id)
        val groupKey = playlistGroupKey(playlistId, channel.source.group)
        val groupId = playlistGroupCategoryId(playlistId, channel.source.group)
        add(groupId, channel)
        if (groupKey in hiddenPlaylistGroups) {
            hiddenIds += channel.id
        } else if (channel.isAdult) {
            add("adult", channel)
        } else {
            add("all", channel)
            if (channel.quality == Quality.K4) add("g-4k", channel)
            channel.country?.takeIf { it.isNotBlank() }?.let { add(it, channel) }
        }
    }

    val visibleGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    val hiddenGroupCounts = LinkedHashMap<String, Pair<String, Int>>()
    var visibleTotal = 0
    var hiddenTotal = 0
    playlistGroupCounts.forEach { (playlistId, rawGroup, count) ->
        val label = playlistGroupLabel(rawGroup)
        val key = playlistGroupKey(playlistId, label)
        val id = playlistGroupCategoryId(playlistId, label)
        if (key in hiddenPlaylistGroups) {
            hiddenTotal += count
            hiddenGroupCounts[id] = label to count
        } else {
            visibleTotal += count
            visibleGroupCounts[id] = label to count
        }
    }
    val totalVisible = if (playlistGroupCounts.isNotEmpty()) visibleTotal else totalChannelCount
    val top = listOf(
        LiveCategory("fav", "Favorites", favorites.size, CategoryIcon.Favorite),
        LiveCategory("recent", "Recently Watched", recents.size, CategoryIcon.Recent),
        LiveCategory(
            id = "all",
            label = "All Channels",
            count = totalVisible,
            iconToken = CategoryIcon.All,
            children = listOf(
                LiveCategory("g-4k", "4K | Ultra HD", 0, CategoryIcon.Grid),
            ).filter { it.count > 0 },
        ),
    )
    val playlistGroups = orderPlaylistGroups(visibleGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    val hidden = orderPlaylistGroups(hiddenGroupCounts, groupOrder).map { (id, value) ->
        LiveCategory(
            id = id,
            label = value.first,
            count = value.second,
            iconToken = CategoryIcon.Grid,
            playlistGroupName = value.first,
            playlistId = playlistIdFromGroupCategoryId(id),
        )
    }
    return EnrichedChannels(
        all = visibleWindow,
        tree = LiveCategoryTree(
            top = top,
            global = LiveSection("playlist", "PLAYLIST", playlistGroups),
            countries = LiveSection("matched", "MATCHED", emptyList()),
            adult = LiveSection("adult", "ADULT", emptyList()),
            hidden = LiveSection("hidden", "HIDDEN", hidden),
        ),
        index = LiveCategoryIndex(
            byCategory = byCategory.mapValues { (_, value) -> value.toList() },
            byId = byId,
            hiddenIds = hiddenIds,
        ),
    )
}

fun buildInitialCategoryChannels(
    channels: List<IptvChannel>,
    categoryId: String,
    favorites: Set<String>,
    recents: Set<String>,
    hiddenGroups: Set<String> = emptySet(),
    limit: Int,
): List<EnrichedChannel> {
    if (channels.isEmpty() || limit <= 0) return emptyList()
    if (categoryId == "all") {
        return buildList(limit.coerceAtMost(channels.size)) {
            channels.forEachIndexed { index, channel ->
                if (!isAdultGroup(channel.group, channel.name) && !isHiddenPlaylistGroup(channel, hiddenGroups)) {
                    add(channel.enrichForFastStartup(index + 1))
                    if (size >= limit) return@buildList
                }
            }
        }
    }
    if (categoryId == "fav") {
        return buildList(limit.coerceAtMost(favorites.size)) {
            channels.forEachIndexed { index, channel ->
                if (channel.id in favorites && !isAdultGroup(channel.group, channel.name) && !isHiddenPlaylistGroup(channel, hiddenGroups)) {
                    add(channel.enrichForFastStartup(index + 1))
                    if (size >= limit) return@buildList
                }
            }
        }
    }
    if (categoryId == "recent") {
        val indexById = channels.withIndex().associate { (index, channel) -> channel.id to (index to channel) }
        return buildList(limit.coerceAtMost(recents.size)) {
            recents.toList().asReversed().forEach { id ->
                val (index, channel) = indexById[id] ?: return@forEach
                if (!isAdultGroup(channel.group, channel.name) && !isHiddenPlaylistGroup(channel, hiddenGroups)) {
                    add(channel.enrichForFastStartup(index + 1))
                    if (size >= limit) return@buildList
                }
            }
        }
    }
    val matcher = rawCategoryMatcher(categoryId, favorites, recents)
    return buildList(limit.coerceAtMost(channels.size)) {
        channels.forEachIndexed { index, channel ->
            val isSelectedHiddenGroup = categoryId.startsWith("grp:") &&
                playlistGroupCategoryId(channelPlaylistId(channel.id), channel.group) == categoryId
            if (matcher(channel) && (isSelectedHiddenGroup || !isHiddenPlaylistGroup(channel, hiddenGroups))) {
                add(channel.enrich(index + 1))
                if (size >= limit) return@buildList
            }
        }
    }
}

fun buildCategoryIndex(
    channels: List<EnrichedChannel>,
    hiddenGroups: Set<String> = emptySet(),
    restrictedGroups: Set<String> = emptySet(),
): LiveCategoryIndex {
    if (channels.isEmpty()) return LiveCategoryIndex.Empty

    val byId = LinkedHashMap<String, EnrichedChannel>(channels.size)
    val buckets = LinkedHashMap<String, MutableList<EnrichedChannel>>()
    val hiddenIds = LinkedHashSet<String>()
    val restrictedIds = LinkedHashSet<String>()

    fun add(categoryId: String, channel: EnrichedChannel) {
        buckets.getOrPut(categoryId) { ArrayList() }.add(channel)
    }

    channels.forEach { channel ->
        byId[channel.id] = channel
        add(playlistGroupCategoryId(channelPlaylistId(channel.source.id), channel.source.group), channel)
        if (isHiddenPlaylistGroup(channel, hiddenGroups)) {
            hiddenIds += channel.id
            return@forEach
        }
        if (isRestrictedPlaylistGroup(channel, restrictedGroups)) {
            restrictedIds += channel.id
            return@forEach
        }
        if (channel.isAdult) {
            add("adult", channel)
            return@forEach
        }

        add("all", channel)

        if (channel.quality == Quality.K4) add("g-4k", channel)
        when (channel.genre) {
            Genre.Sports -> add("g-sports", channel)
            Genre.Movies -> add("g-movies", channel)
            Genre.News -> add("g-news", channel)
            Genre.Kids -> add("g-kids", channel)
            Genre.Docs -> add("g-docs", channel)
            Genre.Music -> add("g-music", channel)
            else -> Unit
        }

        val country = channel.country
        if (!country.isNullOrBlank()) {
            add(country, channel)
            when (channel.genre) {
                Genre.General -> add("$country-general", channel)
                Genre.Sports -> add("$country-sports", channel)
                Genre.Movies -> add("$country-movies", channel)
                Genre.News -> add("$country-news", channel)
                Genre.Kids -> add("$country-kids", channel)
                Genre.Series -> add("$country-entertainment", channel)
                Genre.Docs -> add("$country-documentary", channel)
                else -> Unit
            }
            when (channel.quality) {
                Quality.K4 -> add("$country-4k", channel)
                Quality.FHD -> add("$country-fhd", channel)
                else -> Unit
            }
        }
    }

    return LiveCategoryIndex(
        byCategory = buckets.mapValues { (_, value) -> value.toList() },
        byId = byId,
        hiddenIds = hiddenIds,
        restrictedIds = restrictedIds,
    )
}

fun bestCategoryIdForChannel(
    channel: EnrichedChannel,
    tree: LiveCategoryTree,
): String {
    val playlistGroupId = playlistGroupCategoryId(channelPlaylistId(channel.source.id), channel.source.group)
    if (tree.byId(playlistGroupId) != null) return playlistGroupId
    if (channel.isAdult) return "adult"

    val countryId = channel.country
    if (!countryId.isNullOrBlank()) {
        val countryCategory = tree.countries.categories.firstOrNull { it.id == countryId }
        val childId = countryCategory
            ?.children
            ?.firstOrNull { child -> matchesCategoryId(channel, child.id) }
            ?.id
        if (childId != null) return childId
        return countryId
    }

    val globalId = tree.global.categories
        .firstOrNull { global -> matchesCategoryId(channel, global.id) }
        ?.id
    return globalId ?: "all"
}

/** Returns a predicate matching channels for [categoryId]. Implements spec §5. */
fun categoryMatcher(
    categoryId: String,
    favorites: Set<String>,
    recents: Set<String>,
): (EnrichedChannel) -> Boolean {
    return when {
        categoryId == "all"    -> { ch -> !ch.isAdult }
        categoryId == "fav"    -> { ch -> ch.id in favorites && !ch.isAdult }
        categoryId == "recent" -> { ch -> ch.id in recents && !ch.isAdult }
        categoryId == "adult"  -> { ch -> ch.isAdult }
        categoryId.startsWith("grp:") -> { ch -> playlistGroupCategoryId(channelPlaylistId(ch.source.id), ch.source.group) == categoryId }
        categoryId == "g-4k"      -> { ch -> ch.quality == Quality.K4 && !ch.isAdult }
        categoryId == "g-sports"  -> { ch -> ch.genre == Genre.Sports && !ch.isAdult }
        categoryId == "g-movies"  -> { ch -> ch.genre == Genre.Movies && !ch.isAdult }
        categoryId == "g-news"    -> { ch -> ch.genre == Genre.News && !ch.isAdult }
        categoryId == "g-kids"    -> { ch -> ch.genre == Genre.Kids && !ch.isAdult }
        categoryId == "g-docs"    -> { ch -> ch.genre == Genre.Docs && !ch.isAdult }
        categoryId == "g-music"   -> { ch -> ch.genre == Genre.Music && !ch.isAdult }
        categoryId.length == 2 && categoryId.all { it.isUpperCase() } ->
            { ch -> ch.country == categoryId && !ch.isAdult }
        "-" in categoryId -> {
            val (cc, tag) = categoryId.split("-", limit = 2)
            val (genre, quality) = when (tag) {
                "4k"  -> null to Quality.K4
                "fhd" -> null to Quality.FHD
                "sports" -> Genre.Sports to null
                "movies" -> Genre.Movies to null
                "news"   -> Genre.News to null
                "kids"   -> Genre.Kids to null
                "entertainment" -> Genre.Series to null
                "documentary"   -> Genre.Docs to null
                "general" -> Genre.General to null
                else -> null to null
            }
            { ch -> ch.country == cc && !ch.isAdult &&
                (genre == null || ch.genre == genre) &&
                (quality == null || ch.quality == quality) }
        }
        else -> { _ -> false }
    }
}

private fun matchesCategoryId(channel: EnrichedChannel, categoryId: String): Boolean =
    when (categoryId) {
        "adult" -> channel.isAdult
        "g-4k" -> !channel.isAdult && channel.quality == Quality.K4
        "g-sports" -> !channel.isAdult && channel.genre == Genre.Sports
        "g-movies" -> !channel.isAdult && channel.genre == Genre.Movies
        "g-news" -> !channel.isAdult && channel.genre == Genre.News
        "g-kids" -> !channel.isAdult && channel.genre == Genre.Kids
        "g-docs" -> !channel.isAdult && channel.genre == Genre.Docs
        "g-music" -> !channel.isAdult && channel.genre == Genre.Music
        else -> {
            val parts = categoryId.split("-", limit = 2)
            if (parts.size != 2 || parts[0] != channel.country || channel.isAdult) {
                false
            } else {
                when (parts[1]) {
                    "4k" -> channel.quality == Quality.K4
                    "fhd" -> channel.quality == Quality.FHD
                    "sports" -> channel.genre == Genre.Sports
                    "movies" -> channel.genre == Genre.Movies
                    "news" -> channel.genre == Genre.News
                    "kids" -> channel.genre == Genre.Kids
                    "entertainment" -> channel.genre == Genre.Series
                    "documentary" -> channel.genre == Genre.Docs
                    "general" -> channel.genre == Genre.General
                    else -> false
                }
            }
        }
    }
