package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubListener
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import java.io.Closeable
import java.io.File
import java.util.Locale

/** Writes what is said in one language in phonetic letters, for [LocalVoice]. Not thread-safe. */
internal interface Pronouncer : Closeable {
    /** [speaker] says it, to [listener] if that is known: some languages say it differently then, and write it the same. */
    fun pronounce(text: String, speaker: DubVoice, listener: DubListener?): String

    companion object {
        /** Opening the one for Hebrew takes seconds. */
        fun of(languageCode: String, files: File, threads: Int): Pronouncer =
            if (languageCode == LocalDubModel.HEBREW) HebrewPronouncer(File(files, LocalVoice.PRONOUNCER), threads)
            else WordPronouncer(files, languageCode)
    }
}

/** polyg2p (Apache-2.0), built by third_party/polyg2p. It knows numbers, times and most abbreviations. */
internal object Polyg2p {
    init {
        System.loadLibrary("polyg2p")
    }

    /** [directory]: where the word lists are. 0 when it cannot be opened. */
    external fun open(directory: String): Long
    external fun pronounce(handle: Long, text: String, language: String): String?
    external fun close(handle: Long)
}

/** Pronounces any language but Hebrew with word lists and rules. */
private class WordPronouncer(files: File, private val languageCode: String) : Pronouncer {
    private var handle = Polyg2p.open(files.path).also { check(it != 0L) { "no pronunciation for $languageCode" } }
    private val variant = if (languageCode == "es" && isLatinAmerican(Locale.getDefault())) "es-419" else languageCode

    override fun pronounce(text: String, speaker: DubVoice, listener: DubListener?): String =
        checkNotNull(Polyg2p.pronounce(handle, SpokenWords.of(text, languageCode), variant)) { "not pronounced" }

    override fun close() {
        Polyg2p.close(handle)
        handle = 0L
    }

    private fun isLatinAmerican(device: Locale) = device.language == "es" && device.country !in setOf("", "ES")
}

/** Words as polyg2p reads them right. */
internal object SpokenWords {
    fun of(text: String, languageCode: String): String = WORD.replace(text.replace(TITLE, "$1")) { found ->
        val word = found.value
        // It spells words in capitals, but in subtitles they are shouted.
        val isShouted = word.count { it.isLetter() } > 1 && word.none { it.isLowerCase() }
        PART.replace(word) { part -> respelled(part.value, isShouted, languageCode) }
    }

    private fun respelled(word: String, isShouted: Boolean, languageCode: String): String {
        val small = word.lowercase(Locale.ROOT)
        return RESPELLED[languageCode]?.get(small) ?: when {
            !isShouted || small in ABBREVIATIONS -> word
            languageCode == "ru" && small.length > 1 && small.none { it in RUSSIAN_VOWELS } -> small.map { RUSSIAN_LETTERS[it] ?: it }.joinToString(" ")
            else -> small
        }
    }

    /** The point after it would be heard as the end of a sentence. */
    private val TITLE = Regex("\\b(Mrs?)\\.(?= )")
    private val PART = Regex("\\p{L}+")
    /** "DON'T" is one word. */
    private val WORD = Regex("\\p{L}+(?:['’]\\p{L}+)*")
    private val ABBREVIATIONS = setOf(
        "fbi", "cia", "nsa", "dea", "atf", "usa", "tv", "dna", "adn", "dns", "ceo", "nypd", "lapd", "kgb", "cnn", "bbc", "atm", "hiv", "irs",
        "eu", "uk", "gps", "dvd", "suv", "vip", "pc", "id", "dj", "lkw", "pkw", "bnd", "lsd", "ufo",
    )
    private val RESPELLED = mapOf(
        "de" to mapOf("ok" to "okay", "mr" to "Mister", "mrs" to "Missis"),
        "es" to mapOf("ok" to "okey"),
        "it" to mapOf("ok" to "okay"),
        "ru" to mapOf("ок" to "окей", "ok" to "окей", "сша" to "сэ шэ а", "цру" to "цэ эр у"),
    )
    private const val RUSSIAN_VOWELS = "аеёиоуыэюя"
    private val RUSSIAN_LETTERS = mapOf(
        'б' to "бэ", 'в' to "вэ", 'г' to "гэ", 'д' to "дэ", 'ж' to "жэ", 'з' to "зэ", 'к' to "ка", 'л' to "эл", 'м' to "эм", 'н' to "эн", 'п' to "пэ",
        'р' to "эр", 'с' to "эс", 'т' to "тэ", 'ф' to "эф", 'х' to "ха", 'ц' to "цэ", 'ч' to "че", 'ш' to "ша", 'щ' to "ща",
    )
}
