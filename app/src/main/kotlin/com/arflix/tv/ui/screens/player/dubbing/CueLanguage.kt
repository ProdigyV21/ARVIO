package com.arflix.tv.ui.screens.player.dubbing

import com.arflix.tv.util.subtitleLanguageServes

/** Tells which language subtitles are written in, so that nothing is read aloud as if it were another one. */
internal object CueLanguage {
    /**
     * Whether [cues] are in the language [code], as far as they are there yet. Null: nothing to tell by.
     * [tag]: the language their track names, as a code; empty when it does not.
     */
    fun isIn(code: String, cues: List<DubCue>, tag: String): Boolean? {
        val text = cues.asSequence().mapNotNull { it.text }.take(ENOUGH_CUES).joinToString("\n")
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return null
        val alphabet = when (code) {
            "he" -> 'א'..'ת'
            "ru" -> 'Ѐ'..'ӿ'
            else -> 'A'..'ɏ'
        }
        return when {
            letters.count { it in alphabet } <= letters.length / 2 -> false
            // Many tracks say something else than what is in them, but hardly anything else is written in these letters.
            code == "he" -> true
            tag.isNotEmpty() -> subtitleLanguageServes(tag, code)
            code == "ru" -> letters.none { it in NOT_RUSSIAN }
            else -> mostLikely(text) == code
        }
    }

    /** The language with the most of its small words in [text]. */
    private fun mostLikely(text: String): String? {
        val words = WORD.findAll(text.lowercase()).map { it.value }.toList()
        return SMALL_WORDS.mapValues { (_, small) -> words.count { it in small } }.maxBy { it.value }.takeIf { it.value > 0 }?.key
    }

    private const val ENOUGH_CUES = 200
    private val WORD = Regex("\\p{L}+")
    /** Ukrainian, Serbian and so on. */
    private const val NOT_RUSSIAN = "іїєґјљњћђџўІЇЄҐЈЉЊЋЂЏЎ"

    /** Of the languages that can be spoken, and of those that are easily taken for one of them. */
    private val SMALL_WORDS = mapOf(
        "en" to "the you and to is it of that what this have are not with your i my we do don was he she",
        "de" to "ich du das ist nicht und die der wir sie es was ein eine mit auf zu mir mich hast bin",
        "es" to "el los las una que está es por y pero qué muy yo con lo no me te se tu estoy mi",
        "it" to "il che di è non sono una per ho ma della questo gli cosa mi ti ci lo hai sei",
        "fr" to "je le les est pas vous et une des que dans tu il elle nous ce qui c'est mais moi",
        "pt" to "não você um uma é com os eu isso para do da ele ela mas meu minha está que o",
        "nl" to "ik het een je niet van dat en ze maar zijn wat we hij is de heb mijn ben",
        "sv" to "jag är och det inte att du vi en som har han hon med vad för på",
        "da" to "jeg er og det ikke at du vi en som har han hun med hvad for på",
        "pl" to "nie to się na jest co że ja jak tak do mnie czy ale",
        "ro" to "nu și este că să ce un o am eu mai asta sunt pentru",
    ).mapValues { (_, words) -> words.split(' ').toSet() }
}
