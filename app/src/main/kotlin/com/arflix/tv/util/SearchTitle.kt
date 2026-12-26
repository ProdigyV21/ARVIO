package com.arflix.tv.util

import java.text.Normalizer
import java.util.Locale

private val accents = Regex("\\p{M}+")
private val punctuation = Regex("[^\\p{L}\\p{N}]+")

/** A title the way search compares it: no case, accents or punctuation. */
internal fun normalizeSearchTitle(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(accents, "")
    .lowercase(Locale.ROOT)
    .replace("&", " and ")
    .replace("'", "")
    .replace("\u2019", "")
    .replace(punctuation, " ")
    .trim()

/** A search phrase that ends in a year, such as "the matrix 1999" or "The Matrix (1999)". */
internal data class TitleYearQuery(val title: String, val year: String)

private val trailingYear = Regex("^(.*[\\p{L}\\p{N}!?.'\\u2019)])[\\s,]+[(\\[]?((?:18|19|20)\\d{2})[)\\]]?$")

/**
 * Splits off a trailing year, or null when there is none. The number may still belong to the
 * title ("Blade Runner 2049"), so callers search the whole phrase first.
 */
internal fun splitTitleYear(query: String): TitleYearQuery? =
    trailingYear.matchEntire(query.trim())?.let { TitleYearQuery(it.groupValues[1].trim(), it.groupValues[2]) }
