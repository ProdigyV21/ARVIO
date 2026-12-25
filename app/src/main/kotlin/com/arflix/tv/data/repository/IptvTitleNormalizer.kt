package com.arflix.tv.data.repository

import com.arflix.tv.util.replaceLiteral
import java.text.Normalizer
import java.util.Locale

/**
 * Title normalization for Xtream VOD/series lookups.
 *
 * Lives at top level so it can be unit-tested without an Android `Context`,
 * mirroring `HomeServerMatcher.normalizeTitle` in `HomeServerRepository.kt`.
 */
internal object IptvTitleNormalizer {
    val BRACKET_CONTENT_REGEX = Regex("""\[[^\]]*]""")
    val PAREN_CONTENT_REGEX = Regex("""\([^\)]*\)""")
    val MULTI_SPACE_REGEX = Regex("\\s+")
    private val YEAR_PAREN_REGEX = Regex("""\((19|20)\d{2}\)""")
    private val SEASON_TOKEN_REGEX = Regex("""\b(s|season)\s*\d{1,2}\b""", RegexOption.IGNORE_CASE)
    private val EPISODE_TOKEN_REGEX = Regex("""\b(e|ep|episode)\s*\d{1,3}\b""", RegexOption.IGNORE_CASE)
    private val RELEASE_TAG_REGEX = Regex(
        """\b(2160p|1080p|720p|480p|4k|uhd|fhd|hdr|dv|dovi|hevc|x265|x264|h264|remux|bluray|bdrip|webrip|web[- ]?dl|proper|repack|multi|dubbed|dual[- ]?audio)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")

    /** Box-drawing bar some IPTV panels use in place of a pipe: "\u2503DE\u2503 Title". */
    private const val BOX_DRAWING_BAR = '\u2503'

    /**
     * Leading language/quality tags in pipes: "|DE| Title", "|DE|HD| Title".
     * The tags share their separators, hence one opening bar followed by
     * repeated "TAG|" groups rather than repeated "|TAG|" groups.
     */
    private val LEADING_PIPE_TAG_REGEX = Regex("""^\s*\|(?:[A-Za-z0-9]{1,6}\|)+\s*""")

    /**
     * Leading language marker: "DE: Title", "GER - Title", "EN| Title".
     *
     * Deliberately an explicit code list instead of a generic two-or-three
     * letter prefix: the generic form also eats real titles such as
     * "IT: Chapter Two". Codes that double as English words ("it", "no", "se",
     * "us") are left out for the same reason.
     */
    private val LANGUAGE_PREFIX_REGEX = Regex(
        """^(?:de|deu|ger|en|eng|fr|fra|fre|es|esp|spa|pt|por|nl|ned|dut|pl|pol|tr|tur|ar|ara|""" +
            """ru|rus|ro|ron|rom|ita|ell|gre|cz|cze|hu|hun|swe|nor|dan|fin|bg|bul|hr|hrv|srp|""" +
            """sk|slo|slv|ua|ukr|mk|mkd|vip|multi|dual)\s*[:\-|]\s*""",
        RegexOption.IGNORE_CASE
    )

    fun normalize(value: String): String {
        if (value.isBlank()) return ""
        // Latin letters fold to a-z; letters of other scripts (Greek, Cyrillic,
        // Arabic, ...) are kept. Dropping them made such titles blank, so a
        // provider named in those languages never matched any title.
        return foldLetters(stripTags(value))
            .lowercase(Locale.US)
            .replaceLiteral(NON_LETTER_DIGIT_REGEX, " ")
            .trim()
            .replaceLiteral(MULTI_SPACE_REGEX, " ")
    }

    private val NON_LETTER_DIGIT_REGEX = Regex("[^\\p{L}\\p{N}]+")

    /**
     * A title search query that keeps every script. [normalize] folds to a-z,
     * which turns Greek, Cyrillic, Arabic, Hebrew or Thai titles into nothing,
     * so a provider whose library is named in such a language matched no title
     * at all. TMDB searches localized titles, so the original letters are kept.
     */
    fun searchQuery(value: String): String {
        if (value.isBlank()) return ""
        return stripTags(value)
            .replaceLiteral(NON_LETTER_DIGIT_REGEX, " ")
            .trim()
            .replaceLiteral(MULTI_SPACE_REGEX, " ")
    }

    private fun stripTags(value: String): String {
        return value
            .replace(BOX_DRAWING_BAR, '|')
            .replaceLiteral(LEADING_PIPE_TAG_REGEX, " ")
            .trimStart()
            .replaceLiteral(LANGUAGE_PREFIX_REGEX, " ")
            .replaceLiteral(BRACKET_CONTENT_REGEX, " ")
            .replaceLiteral(PAREN_CONTENT_REGEX, " ")
            .replaceLiteral(YEAR_PAREN_REGEX, " ")
            .replaceLiteral(SEASON_TOKEN_REGEX, " ")
            .replaceLiteral(EPISODE_TOKEN_REGEX, " ")
            .replaceLiteral(RELEASE_TAG_REGEX, " ")
    }

    /**
     * Maps non-ASCII letters onto their ASCII base. Without this the `[^a-z0-9]+`
     * filter below turns them into a space and splits the word in two — "Doğu"
     * became "do u" instead of "dogu", so the title never matched again.
     *
     * Two steps are needed: [nonDecomposableReplacement] first, because Unicode has
     * no canonical decomposition for letters such as "ß" or the Turkish dotless "ı"
     * (NFD leaves them untouched), then NFD plus removal of the combining marks it
     * splits off for the rest.
     */
    fun foldLetters(value: String): String {
        if (value.all { it.code < 0x80 }) return value
        val mapped = StringBuilder(value.length + 8)
        value.forEach { character ->
            val replacement = nonDecomposableReplacement(character)
            if (replacement != null) mapped.append(replacement) else mapped.append(character)
        }
        return Normalizer.normalize(mapped, Normalizer.Form.NFD).replaceLiteral(DIACRITICS_REGEX, "")
    }

    /**
     * Catalog-side alias for German umlaut transcriptions: providers write "Für"
     * either transliterated ("Fur", which [normalize] already produces) or
     * transcribed ("Fuer"). Collapsing "ue"/"oe"/"ae" onto the transliterated form
     * gives such entries a second index key, so both provider spellings are found.
     *
     * Only ever used to *add* keys on the catalog side — applying it to a query
     * would also rewrite plain-ASCII words ("blue" -> "blu") and change their
     * scoring.
     */
    fun foldUmlautTranscription(value: String): String {
        if (!value.contains("ue") && !value.contains("oe") && !value.contains("ae")) return value
        return value
            .replace("ue", "u")
            .replace("oe", "o")
            .replace("ae", "a")
    }

    private fun nonDecomposableReplacement(character: Char): String? = when (character) {
        'ß' -> "ss"
        'ẞ' -> "SS"
        'ı' -> "i"
        'İ' -> "I"
        'ø' -> "o"
        'Ø' -> "O"
        'æ' -> "ae"
        'Æ' -> "AE"
        'œ' -> "oe"
        'Œ' -> "OE"
        'đ' -> "d"
        'Đ' -> "D"
        'ð' -> "d"
        'Ð' -> "D"
        'ł' -> "l"
        'Ł' -> "L"
        'þ' -> "th"
        'Þ' -> "TH"
        else -> null
    }
}
