package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubListener
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

/**
 * How Hebrew that is written without vowels is said, in phonetic letters. The model is
 * RenikudPlus (Apache-2.0); this follows its own reading of what the model answers.
 *
 * For every letter the model tells how likely each consonant, each vowel and the stress are, the
 * vowel depending on the consonant and the stress on both. The likeliest reading of a word that
 * has exactly one stressed vowel is the one taken.
 */
internal class HebrewPronouncer(file: File, threads: Int) : Pronouncer {
    private val model = OnnxModel(file, threads)
    private val decoder = HebrewDecoder(model.metadata)

    override fun pronounce(text: String, speaker: DubVoice, listener: DubListener?): String {
        val written = decoder.normalize(LatinInHebrew.spellOut(HebrewNumbers.spellOut(text))).take(MAX_LETTERS)
        val ids = decoder.ids(written)
        val (consonants, vowels, stress) = model.run(
            mapOf(
                "input_ids" to Tensor.of(ids, 1, ids.size),
                "attention_mask" to Tensor.of(LongArray(ids.size) { 1L }, 1, ids.size),
                // "I want" is said differently by a man and a woman, and "with you" to a man and a woman.
                "speaker" to Tensor.of(longArrayOf(if (speaker.isMan) MAN else WOMAN), 1),
                "target_speaker" to Tensor.of(
                    longArrayOf(
                        when (listener) {
                            DubListener.MAN -> MAN
                            DubListener.WOMAN -> WOMAN
                            null -> NOT_KNOWN
                        },
                    ),
                    1,
                ),
            ),
            "consonant_logits", "vowel_logits", "stress_logits",
        )
        return decoder.read(written, checkNotNull(consonants.floats), checkNotNull(vowels.floats), checkNotNull(stress.floats))
    }

    override fun close() = model.close()

    private companion object {
        /** Far more than a line has. The model takes 2,046. */
        const val MAX_LETTERS = 600

        const val NOT_KNOWN = 0L
        const val MAN = 1L
        const val WOMAN = 2L
    }
}

/** Turns the model's numbers into phonetic letters. [metadata]: what the model's file says about them. */
internal class HebrewDecoder(metadata: Map<String, String>) {
    private val vocabulary = JSONObject(metadata.getValue("vocab"))
    private val unknown = vocabulary.optLong("[UNK]", 0L)
    private val start = metadata.getValue("cls_token_id").toLong()
    private val end = metadata.getValue("sep_token_id").toLong()
    private val consonants = names(metadata.getValue("consonant_vocab"))
    private val vowels = names(metadata.getValue("vowel_vocab"))
    /** How much more or less likely a consonant makes a vowel, and so on. */
    private val vowelByConsonant = table(metadata.getValue("vowel_cond_consonant"))
    private val stressByConsonant = table(metadata.getValue("stress_cond_consonant"))
    private val stressByVowel = table(metadata.getValue("stress_cond_vowel"))
    private val allowed: Map<Char, BooleanArray> = JSONObject(metadata.getValue("letter_consonant_constraints")).let { all ->
        all.keys().asSequence().associate { letter ->
            val list = all.getJSONArray(letter)
            letter[0] to BooleanArray(consonants.size).also { for (i in 0 until list.length()) it[list.getInt(i)] = true }
        }
    }
    private val withGeresh: Map<Char, String> = JSONObject(metadata["geresh_map"] ?: "{}").let { all ->
        all.keys().asSequence().associate { it[0] to all.getString(it) }
    }

    fun normalize(text: String): String =
        Normalizer.normalize(text.replace(GERESH, "'").replace(GERSHAYIM, "\""), Normalizer.Form.NFD)

    /** One for every letter, and one more at either end. */
    fun ids(text: String): LongArray =
        longArrayOf(start) + text.map { vocabulary.optLong(it.toString(), unknown) } + end

    private class Letter(val plain: Int, val stressed: Int, val gain: Double, val canBeStressed: Boolean)

    fun read(text: String, consonantScores: FloatArray, vowelScores: FloatArray, stressScores: FloatArray): String {
        val letters = arrayOfNulls<Letter>(text.length)
        for (i in text.indices) {
            if (text[i] in 'א'..'ת') letters[i] = letter(text[i], i + 1, consonantScores, vowelScores, stressScores)
        }
        val stressed = HashSet<Int>()
        for (word in WORD.findAll(text)) {
            word.range.filter { letters[it]?.canBeStressed == true }.maxByOrNull { checkNotNull(letters[it]).gain }?.let(stressed::add)
        }
        val out = StringBuilder()
        for (i in text.indices) {
            val letter = letters[i]
            if (letter == null) {
                // Part of how a word is written, not of how it is said.
                if (text[i] != '\'' && text[i] != '"') out.append(text[i])
                continue
            }
            val isStressed = i in stressed
            val choice = if (isStressed) letter.stressed else letter.plain
            val vowel = vowels[choice % vowels.size]
            val consonant = withGeresh[text[i]]?.takeIf { text.getOrNull(i + 1) == '\'' } ?: consonants[choice / vowels.size]
            val stress = if (isStressed && vowel.isNotEmpty()) STRESS else ""
            val endsWord = text.getOrNull(i + 1)?.isLetter() != true
            // At the end of a word the vowel comes before this letter: "ruaχ".
            out.append(if (text[i] == 'ח' && endsWord && vowel == "a") "${stress}aχ" else consonant + stress + vowel)
        }
        return out.toString()
    }

    /** The best reading of the letter at [index] without the stress and with it. */
    private fun letter(letter: Char, index: Int, consonantScores: FloatArray, vowelScores: FloatArray, stressScores: FloatArray): Letter {
        val c = consonants.size
        val v = vowels.size
        val rawConsonants = DoubleArray(c) { consonantScores[index * c + it].toDouble() }
        val rawVowels = DoubleArray(v) { vowelScores[index * v + it].toDouble() }
        val rawStress = DoubleArray(2) { stressScores[index * 2 + it].toDouble() }
        // The model has already added what its own guess at the consonant and vowel makes likely; take that out again.
        val consonantGuess = shares(rawConsonants)
        val vowelGuess = shares(rawVowels)
        val vowelBase = DoubleArray(v) { rawVowels[it] - sum(c) { k -> consonantGuess[k] * vowelByConsonant[k][it] } }
        val stressBase = DoubleArray(2) {
            rawStress[it] - sum(c) { k -> consonantGuess[k] * stressByConsonant[k][it] } - sum(v) { k -> vowelGuess[k] * stressByVowel[k][it] }
        }
        val consonantLogs = logShares(rawConsonants)
        val may = allowed[letter]
        var plain = 0
        var plainScore = Double.NEGATIVE_INFINITY
        var stressed = 0
        var stressedScore = Double.NEGATIVE_INFINITY
        for (consonant in 0 until c) {
            if (may != null && !may[consonant]) continue
            val vowelLogs = logShares(DoubleArray(v) { vowelBase[it] + vowelByConsonant[consonant][it] })
            for (vowel in 0 until v) {
                val stressLogs = logShares(DoubleArray(2) { stressBase[it] + stressByConsonant[consonant][it] + stressByVowel[vowel][it] })
                val score = consonantLogs[consonant] + vowelLogs[vowel]
                if (score + stressLogs[0] > plainScore) {
                    plainScore = score + stressLogs[0]
                    plain = consonant * v + vowel
                }
                // Only a vowel can be stressed.
                if (vowel != 0 && score + stressLogs[1] > stressedScore) {
                    stressedScore = score + stressLogs[1]
                    stressed = consonant * v + vowel
                }
            }
        }
        return Letter(plain, stressed, stressedScore - plainScore, stressedScore > Double.NEGATIVE_INFINITY)
    }

    private inline fun sum(count: Int, of: (Int) -> Double): Double {
        var sum = 0.0
        for (i in 0 until count) sum += of(i)
        return sum
    }

    private fun shares(scores: DoubleArray): DoubleArray {
        val most = scores.max()
        val out = DoubleArray(scores.size) { exp(scores[it] - most) }
        val sum = out.sum()
        return DoubleArray(out.size) { out[it] / sum }
    }

    private fun logShares(scores: DoubleArray): DoubleArray {
        val most = scores.max()
        val log = most + ln(sum(scores.size) { exp(scores[it] - most) })
        return DoubleArray(scores.size) { scores[it] - log }
    }

    private companion object {
        const val STRESS = "ˈ"
        val GERESH = Regex("[׳'`´]")
        val GERSHAYIM = Regex("[״\"]")
        val WORD = Regex("\\S+")

        /** The sounds by number; the one that stands for none becomes empty. */
        fun names(json: String): List<String> {
            val all = JSONObject(json)
            return List(all.length()) { index -> all.getString(index.toString()).takeIf { it != "∅" }.orEmpty() }
        }

        fun table(json: String): List<DoubleArray> {
            val rows = JSONArray(json)
            return List(rows.length()) { row ->
                val values = rows.getJSONArray(row)
                DoubleArray(values.length()) { values.getDouble(it) }
            }
        }
    }
}

/**
 * Words in Latin letters, such as names and abbreviations, written as a Hebrew reader would say
 * them: the model only knows Hebrew ones.
 */
internal object LatinInHebrew {
    fun spellOut(text: String): String = LATIN.replace(text) { match ->
        val word = match.value.filter { it != '\'' && it != '’' }
        if (word.length <= LONGEST_ABBREVIATION && word.all { it.isUpperCase() }) {
            word.map { LETTERS.getValue(it.lowercaseChar()) }.joinToString(" ")
        } else {
            word(word.lowercase())
        }
    }

    private fun word(word: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            val sound = SOUNDS.firstOrNull { (latin, _) -> word.startsWith(latin, i) }
            if (sound == null) {
                i++
                continue
            }
            val (latin, hebrew) = sound
            // A silent e at the end; and a word cannot start with a bare vowel letter.
            val isSilent = latin == "e" && i > 0 && i == word.lastIndex
            if (!isSilent && !(i > 0 && word[i] == word[i - 1] && word[i] !in "aeiou")) {
                if (i == 0 && word[0] in "eiou") out.append('א')
                out.append(hebrew)
            }
            i += latin.length
        }
        if (out.length > 1) FINAL[out.last()]?.let { out.setCharAt(out.lastIndex, it) }
        return out.toString()
    }

    private const val LONGEST_ABBREVIATION = 5
    /** How a letter is written at the end of a word. A foreign p stays as it is, or it would be read as f. */
    private val FINAL = mapOf('מ' to 'ם', 'נ' to 'ן', 'צ' to 'ץ')
    private val LATIN = Regex("[A-Za-z]+(?:['’][A-Za-z]+)*")

    private val LETTERS = ('a'..'z').zip(
        "איי, בי, סי, די, אי, אף, ג'י, אייץ', איי, ג'יי, קיי, אל, אם, אן, או, פי, קיו, אר, אס, טי, יו, וי, דאבל יו, אקס, וואי, זי"
            .split(", "),
    ).toMap()

    private val SOUNDS = listOf(
        "tion" to "שן", "sch" to "ש", "igh" to "יי", "sh" to "ש", "ch" to "צ'", "th" to "ת'", "ph" to "פ", "ck" to "ק",
        "wh" to "וו", "qu" to "קוו", "oo" to "ו", "ee" to "י", "ea" to "י", "ou" to "או", "ow" to "או", "ai" to "יי", "ay" to "יי",
        "ey" to "י", "a" to "א", "b" to "ב", "c" to "ק", "d" to "ד", "e" to "", "f" to "פ", "g" to "ג", "h" to "ה", "i" to "י",
        "j" to "ג'", "k" to "ק", "l" to "ל", "m" to "מ", "n" to "נ", "o" to "ו", "p" to "פ", "q" to "ק", "r" to "ר", "s" to "ס",
        "t" to "ט", "u" to "ו", "v" to "ו", "w" to "וו", "x" to "קס", "y" to "י", "z" to "ז",
    )
}
