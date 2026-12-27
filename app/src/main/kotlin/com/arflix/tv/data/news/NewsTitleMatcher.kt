package com.arflix.tv.data.news

import java.text.Normalizer

/** Why ARVIO knows a title a story is about; shown next to its name. */
enum class NewsTitleSource { WATCHLIST, WATCHING, POPULAR }

/** A film or series a news story can be about. */
data class NewsTitle(
    val id: Int,
    val isSeries: Boolean,
    val name: String,
    val source: NewsTitleSource,
    /** Its other names: the original one, or the one in the viewer's language. */
    val otherNames: List<String> = emptyList(),
)

/**
 * Finds the title a story is about in its headline. A wrong link is worse than none, so a name only
 * counts when it stands in the text exactly as it is written, capitals included, and is either long
 * enough to be no accident or presented as a title (between quotes, or as "Name review").
 */
object NewsTitleMatcher {
    fun find(headline: String, summary: String, titles: List<NewsTitle>): NewsTitle? {
        val head = clean(headline)
        val text = clean("$headline . $summary")
        var best: NewsTitle? = null
        var bestScore = 0
        for (title in titles) for (name in (listOf(title.name) + title.otherNames)) {
            val score = score(clean(name), head, text)
            if (score > bestScore) { bestScore = score; best = title }
        }
        return best
    }

    private fun score(name: String, head: String, text: String): Int {
        if (name.length < 2) return 0
        val words = name.split(' ')
        val inHead = containsPhrase(head, name)
        val named = isPresentedAsTitle(head, name) || isPresentedAsTitle(text, name)
        // "It Ends with Us" and "Stranger Things" say enough by themselves; "Wicked" or "Home Alone" need a sign.
        val capitals = words.count { it.first().isUpperCase() || it.first().isDigit() }
        val telling = words.size >= 2 && capitals >= 2 && name.length >= MIN_TELLING_LENGTH
        return when {
            named -> 1000 + name.length + (if (inHead) 500 else 0)
            telling && inHead -> 500 + name.length
            // A summary mentions other films too ("the director of ..."), so only a long name counts there.
            telling && name.length >= MIN_SUMMARY_LENGTH && containsPhrase(text, name) -> name.length
            else -> 0
        }
    }

    private fun containsPhrase(text: String, phrase: String): Boolean {
        var from = 0
        while (true) {
            val at = text.indexOf(phrase, from)
            if (at < 0) return false
            val end = at + phrase.length
            val before = text.getOrNull(at - 1)
            val after = text.getOrNull(end)
            // Not a part of a longer name either: "Alien" in "Alien Romulus" stands before a capital.
            if (before?.isLetterOrDigit() != true && after?.isLetterOrDigit() != true) return true
            from = end
        }
    }

    private fun isPresentedAsTitle(text: String, name: String): Boolean {
        val quoted = QUOTES.any { (open, close) -> text.contains("$open$name$close") }
        if (quoted) return true
        if (!text.startsWith(name)) return false
        val rest = text.substring(name.length)
        return reviewAfterName.find(rest)?.range?.first == 0 || rest.startsWith(" trailer") || rest.startsWith(" Trailer")
    }

    /**
     * What a headline itself says it is about, for a title ARVIO does not have at hand yet:
     * "Hamnet review – ...", or one name between quotes. Null when it says nothing so clear.
     */
    fun namedTitle(headline: String): String? {
        val head = clean(headline)
        reviewAfterName.find(head)?.let { head.substring(0, it.range.first) }
            ?.takeIf { it.length in 2..60 && it.first().let { c -> c.isUpperCase() || c.isDigit() } }?.let { return it.trim('\'', '"', ' ') }
        val quoted = quotedPart.findAll(head).map { it.groupValues[1] }.toList()
        // A quoted sentence is somebody speaking; a title has capitals and no full stop.
        return quoted.singleOrNull()?.takeIf { part ->
            val words = part.split(' ')
            part.length in 2..50 && words.size <= 7 && part.first().isUpperCase() && part.last().isLetterOrDigit() &&
                (words.size == 1 || words.count { it.isNotEmpty() && it.first().isUpperCase() } * 2 > words.size)
        }
    }

    /** Whether two spellings are the same name, for checking a search result against [namedTitle]. */
    fun sameName(a: String, b: String): Boolean = plain(a) == plain(b)

    private fun plain(name: String): String =
        Normalizer.normalize(clean(name).lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

    private fun clean(text: String): String = text
        .replace('\u2018', '\'').replace('\u2019', '\'').replace('\u201C', '"').replace('\u201D', '"')
        .replace('\u201E', '"').replace('\u201A', '\'').replace('\u00AB', '"').replace('\u00BB', '"')
        .replace(spaces, " ").replace("\" ", "\" ").trim()

    private val spaces = Regex("[\\s\\u00A0\\u202F]+")
    private val quotedPart = Regex("(?<![\\p{L}\\p{N}])['\"]([^'\"]{2,60})['\"](?![\\p{L}\\p{N}])")
    private val QUOTES = listOf("'" to "'", "\"" to "\"", "'" to ",'", "\"" to ",\"", "\" " to " \"")
    /** "Hamnet review - ...", not "Minister announces review of policy". */
    private val reviewAfterName = Regex(" (review|recensie|Review|Recensie|Kritik)(?=$|\\s*[:|,–—-])")
    private const val MIN_TELLING_LENGTH = 9
    private const val MIN_SUMMARY_LENGTH = 12
}
