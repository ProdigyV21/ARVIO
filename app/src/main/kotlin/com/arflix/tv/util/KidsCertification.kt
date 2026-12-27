package com.arflix.tv.util

import com.arflix.tv.data.api.TmdbContentRatingsResponse
import com.arflix.tv.data.api.TmdbReleaseDatesResponse

/**
 * Minimum viewing age behind a TMDB certification, for the kids profile filter.
 *
 * Certifications are country specific: the profile's own country and the US are both
 * read and the stricter one counts. A value this table cannot read counts as missing,
 * and a title with nothing readable returns null: the filter then treats it as
 * unrated and blocks it.
 */
object KidsCertification {

    /**
     * Named certifications. Bare numbers ("12", "FSK 16", "R15+", "PG12") are read by
     * [minimumAge] directly, so only the lettered systems need an entry here.
     */
    private val NAMED_AGES = mapOf(
        // US film. PG is "parental guidance suggested", not an age: it covers most current
        // family films (Toy Story, Moana, Coco), so it sits inside the youngest level.
        "G" to 0, "PG" to 7, "PG-13" to 13, "R" to 17, "NC-17" to 18,
        // US TV
        "TV-Y" to 0, "TV-Y7" to 7, "TV-Y7-FV" to 7, "TV-G" to 0, "TV-PG" to 10,
        "TV-14" to 14, "TV-MA" to 17,
        // UK
        "U" to 0, "UC" to 0, "12A" to 12, "R18" to 18,
        // All-ages markers of other systems (BR, NL, FR, KR, CA). "E" (exempt) is left out
        // on purpose: it means unclassified, not suitable for children.
        "L" to 0, "AL" to 0, "TP" to 0, "ALL" to 0, "C" to 0, "C8" to 8,
        // AU
        "M" to 15
    )

    /**
     * Marks that mean something else per country: "A" is for everyone in Denmark and Spain, but
     * adults only in India. Checked before [NAMED_AGES].
     */
    private val COUNTRY_AGES = mapOf(
        "IT" to mapOf("T" to 0),
        "SE" to mapOf("BTL" to 0),
        "DK" to mapOf("A" to 0),
        "ES" to mapOf("A" to 0, "AI" to 0, "A/I" to 0, "APTA" to 0, "TP" to 0),
        "IN" to mapOf("U" to 0, "UA" to 12, "U/A" to 12, "A" to 18, "S" to 18)
    )

    private val DIGITS = Regex("""(\d{1,2})""")

    /** The minimum age for [certification] as used in [region], or null when it cannot be read. */
    fun minimumAge(certification: String?, region: String? = null): Int? {
        val value = certification?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        COUNTRY_AGES[region?.uppercase()]?.get(value)?.let { return it }
        NAMED_AGES[value]?.let { return it }
        val digits = DIGITS.findAll(value).toList()
        // "MA15+", "PG12", "FSK 16" carry one number; anything with two is not a rating.
        return digits.singleOrNull()?.value?.toIntOrNull()?.takeIf { it in 0..21 }
    }

    /**
     * The stricter of the own country's and the US rating. Countries rate the same film
     * differently and TMDB's national values are often incomplete or lenient, so a kids
     * filter trusts whichever asks for the higher age. One readable value is enough.
     */
    fun forMovie(response: TmdbReleaseDatesResponse?, region: String): Int? = strictest(
        ContentRating.selectMovie(response, region),
        ContentRating.selectMovie(response, ContentRating.FALLBACK_REGION)
    )

    fun forTv(response: TmdbContentRatingsResponse?, region: String): Int? = strictest(
        ContentRating.selectTv(response, region),
        ContentRating.selectTv(response, ContentRating.FALLBACK_REGION)
    )

    private fun strictest(vararg ratings: ContentRating.Selection?): Int? =
        ratings.mapNotNull { it?.let { rating -> minimumAge(rating.certification, rating.region) } }.maxOrNull()
}
