package com.arflix.tv.ui.screens.player.dubbing.local

import org.json.JSONObject
import java.text.Normalizer

/** Phonetic letters as the numbers the voice model reads, written the way it has learned them (from BlueTTS, MIT). */
internal class PhoneticText(vocabulary: String) {
    private val ids: Map<Char, Long> = JSONObject(vocabulary).getJSONObject("char_to_id").let { all ->
        all.keys().asSequence().filter { it.length == 1 }.associate { it[0] to all.getLong(it) }
    }
    private val unknown = JSONObject(vocabulary).optLong("pad_id", 0L)

    /** [phonemes] between marks that say which language it is. */
    fun encode(phonemes: String, languageCode: String): LongArray =
        "<$languageCode>${normalize(phonemes, languageCode)}</$languageCode>".map { ids[it] ?: unknown }.toLongArray()

    companion object {
        fun normalize(phonemes: String, languageCode: String): String {
            var text = Normalizer.normalize(phonemes.trim(), Normalizer.Form.NFD)
            text = text.map { REPLACED[it] ?: it }.joinToString("")
            for (mark in ",.!?;:'") text = text.replace(" $mark", "$mark")
            while ("\"\"" in text) text = text.replace("\"\"", "\"")
            while ("''" in text) text = text.replace("''", "'")
            if (languageCode == LocalDubModel.HEBREW) text = text.replace('r', 'ʁ').replace('g', 'ɡ')
            text = (if (languageCode == LocalDubModel.HEBREW) HEBREW_TS else TS).let { (sound, letter) -> sound.replace(text, letter) }
            for ((sound, letter) in JOINED) text = sound.replace(text, letter)
            text = text.replace(SPACES, " ").trim()
            return if (ENDS.containsMatchIn(text)) text else "$text."
        }

        private val REPLACED = mapOf(
            '“' to '"', '”' to '"', '‘' to '\'', '’' to '\'', '´' to '\'', '`' to '\'', '–' to '-', '‑' to '-', '—' to '-',
            '_' to ' ', '[' to ' ', ']' to ' ', '|' to ' ', '^' to ' ', '$' to ' ',
        )
        private val HEBREW_TS = Regex("t͡s|ʦ") to "ts"
        private val TS = Regex("t͡s|ts(?![\\p{L}\\p{N}_])") to "ʦ"
        private val JOINED = listOf(Regex("t͡ʃ|tʃ") to "ʧ", Regex("d͡ʒ|dʒ") to "ʤ", Regex("d͡z|dz") to "ʣ")
        private val SPACES = Regex("\\s+")
        private val ENDS = Regex("[.!?;:,'\")\\]}…。』】〉》›»]$")
    }
}
