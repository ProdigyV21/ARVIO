package com.arflix.tv.data.repository

/**
 * The episode a guide names for a programme. It goes in front of the description ("S2 E5 · The
 * party. A surprise…"), so it shows in every place where the description does.
 */
internal class GuideEpisode {
    private var number: String? = null
    private val title = GuideLanguageText()

    fun clear() {
        number = null
        title.clear()
    }

    fun offerNumber(text: String, system: String?) {
        if (number == null) number = episodeNumber(text, system)
    }

    fun offerTitle(text: String, lang: String?) = title.offer(text, lang)

    fun inFrontOf(description: String?): String? {
        val about = description.orEmpty()
        val shownNumber = number?.takeUnless { EPISODE.containsMatchIn(about.take(40)) }
        val shownTitle = title.value?.take(MAX_TITLE_CHARS)?.takeUnless { about.startsWith(it, ignoreCase = true) }
        val head = listOfNotNull(shownNumber, shownTitle).joinToString(" · ")
        return when {
            head.isEmpty() -> description
            about.isEmpty() -> head
            head.last() in ".!?…" -> "$head $about"
            else -> "$head. $about"
        }
    }

    companion object {
        private const val MAX_TITLE_CHARS = 80
        private val EPISODE = Regex("""\bS(\d{1,4})\s*[.:]?\s*E[Pp]?(\d{1,4})\b""", RegexOption.IGNORE_CASE)
        private val SEASON_X_EPISODE = Regex("""^(\d{1,3})x(\d{1,4})$""", RegexOption.IGNORE_CASE)
        private val EPISODE_ONLY = Regex("""^E(?:p(?:isode)?)?\.?\s*(\d{1,5})$""", RegexOption.IGNORE_CASE)

        /** "S2 E5", from `1.4.` (XMLTV counts from zero), `S02E05` or `2x05`; null for anything else. */
        fun episodeNumber(text: String, system: String?): String? {
            val value = text.trim()
            if (system.equals("xmltv_ns", ignoreCase = true)) {
                val parts = value.split('.').map { it.substringBefore('/').trim().toIntOrNull()?.takeIf { number -> number >= 0 }?.plus(1) }
                val episode = parts.getOrNull(1) ?: return null
                return listOfNotNull(parts[0]?.let { "S$it" }, "E$episode").joinToString(" ")
            }
            (EPISODE.find(value) ?: SEASON_X_EPISODE.find(value))?.let { found ->
                return "S${found.groupValues[1].toInt()} E${found.groupValues[2].toInt()}"
            }
            return EPISODE_ONLY.find(value)?.let { "E${it.groupValues[1].toInt()}" }
        }
    }
}
