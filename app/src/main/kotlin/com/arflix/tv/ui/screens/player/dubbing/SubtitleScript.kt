package com.arflix.tv.ui.screens.player.dubbing

import com.arflix.tv.ui.screens.player.subtitles.bilingual.TimedText
import kotlin.math.abs

/** Something the subtitles have one person say. [isNewTurn]: a dash in the subtitle gives it to somebody else. */
internal data class ScriptLine(val startUs: Long, val endUs: Long, val text: String, val isNewTurn: Boolean = false)

/**
 * What is said in each scene, taken from the subtitles.
 *
 * They are written to be read: with tags, sounds in brackets, two people in one of them, and a
 * little before or after the voice. This makes lines of them that can be spoken in its place.
 */
internal class SubtitleScript(private val isHebrew: Boolean) {
    /** The start of the subtitle and the words of each line that was given out. */
    private val given = HashSet<Pair<Long, String>>()
    private var lastFromUs = 0L
    private var lastUntilUs = Long.MIN_VALUE

    /** The lines that begin in [scene]. [cues]: the subtitles there are, for more than that scene. */
    fun linesOf(scene: DubScene, cues: List<TimedText>): List<ScriptLine> {
        // Anywhere else in the film, nothing has been given out yet.
        if (scene.fromUs < lastFromUs || scene.fromUs > lastUntilUs + NEXT_US) given.clear()
        lastFromUs = scene.fromUs
        lastUntilUs = scene.untilUs
        val lines = ArrayList<ScriptLine>()
        for (cue in cues.distinctBy { it.startMs to it.text }.sortedBy { it.startMs }) {
            if (cue.endMs * 1_000 <= scene.fromUs - LATE_US || cue.startMs * 1_000 >= scene.untilUs) continue
            for (line in split(cue, scene)) place(line, cue.startMs to line.text, scene)?.let(lines::add)
        }
        return lines
    }

    /** [line] where its voice is, or null when it belongs to another scene or to nobody. */
    private fun place(line: ScriptLine, key: Pair<Long, String>, scene: DubScene): ScriptLine? {
        if (line.endUs <= scene.fromUs) return null
        // It began before, and was spoken there.
        if (line.startUs < scene.fromUs && key in given) return null
        var startUs = line.startUs
        if (scene.voices.isNotEmpty()) {
            val voices = scene.framesOf(line.startUs - EARLY_US, line.endUs).filter { scene.voices[it] }
            if (voices.size < FEWEST_FRAMES) {
                // Words in the picture, or somebody whose voice comes in the next scene.
                return null
            }
            val onsetUs = scene.timeOf(voices.first())
            if (onsetUs > startUs && onsetUs - startUs <= minOf(LATE_US, (line.endUs - startUs) / 2)) startUs = onsetUs
        }
        if (startUs >= scene.untilUs) return null
        if (startUs < scene.fromUs) {
            // The film was entered in the middle of it.
            if (line.endUs - scene.fromUs < (line.endUs - line.startUs) * MOST_MISSED) return null
            startUs = scene.fromUs
        }
        given += key
        return line.copy(startUs = startUs, endUs = maxOf(line.endUs, startUs + SHORTEST_US))
    }

    /** One line for everybody who speaks in [cue]. */
    private fun split(cue: TimedText, scene: DubScene): List<ScriptLine> {
        val fromUs = cue.startMs * 1_000
        val untilUs = cue.endMs * 1_000
        val turns = turnsOf(cue.text, isHebrew)
        if (turns.size < 2) return turns.map { ScriptLine(fromUs, untilUs, it) }
        val letters = turns.sumOf { it.length }
        var startUs = fromUs
        var read = 0
        return turns.mapIndexed { index, text ->
            read += text.length
            val guessUs = fromUs + (untilUs - fromUs) * read / letters
            val endUs = if (index == turns.lastIndex) untilUs else pauseNear(guessUs, startUs, untilUs, scene) ?: guessUs
            ScriptLine(startUs, endUs, text, isNewTurn = index > 0).also { startUs = endUs }
        }
    }

    /** The end of the longest pause near [guessUs]: where the next one begins to speak. */
    private fun pauseNear(guessUs: Long, fromUs: Long, untilUs: Long, scene: DubScene): Long? {
        if (scene.voices.isEmpty()) return null
        val reach = (untilUs - fromUs) / 4
        var longest = SHORTEST_PAUSE - 1
        var best: Long? = null
        var quiet = 0
        for (frame in scene.framesOf(maxOf(fromUs, guessUs - reach), minOf(untilUs, guessUs + reach))) {
            if (!scene.voices[frame]) {
                quiet++
            } else {
                if (quiet > longest) {
                    longest = quiet
                    best = scene.timeOf(frame)
                }
                quiet = 0
            }
        }
        return best
    }

    companion object {
        private const val NEXT_US = 1_000_000L
        /** Subtitles come this much too early at most, or too late. */
        private const val LATE_US = 1_000_000L
        private const val EARLY_US = 200_000L
        private const val SHORTEST_US = 400_000L
        private const val MOST_MISSED = 0.4
        private const val FEWEST_FRAMES = 3
        private const val SHORTEST_PAUSE = 2

        private const val JOIN_US = 300_000L
        private const val LONGEST_JOINED_US = 8_000_000L
        private const val MOST_LETTERS = 140

        /** A sentence that goes on from one subtitle to the next is spoken as one. [said]: each line, and how it is to be spoken. */
        internal fun joined(said: List<Pair<ScriptLine, DubLine>>): List<DubLine> {
            val lines = ArrayList<DubLine>()
            for ((written, line) in said) {
                val before = lines.lastOrNull()
                val goesOn = before != null && before.speaker == line.speaker && before.voice == line.voice && !written.isNewTurn &&
                    !endsSentence(before.text) && line.startUs - before.endUs <= JOIN_US &&
                    line.endUs - before.startUs <= LONGEST_JOINED_US && before.text.length + line.text.length < MOST_LETTERS
                if (goesOn && before != null) {
                    lines[lines.lastIndex] = before.copy(endUs = line.endUs, text = "${before.text} ${line.text}", listener = before.listener ?: line.listener)
                } else {
                    lines += line
                }
            }
            return lines
        }

        /** The words of a subtitle that are spoken, for one after the other who speaks. Empty when nobody does. */
        internal fun turnsOf(cue: String, isHebrew: Boolean): List<String> {
            var text = cue.replace(TAGS, "").replace(CONTROLS, "").replace("\\N", "\n").replace(DASHES, "-").replace(ANSWER, "\n-")
            if (isHebrew) {
                text = text.replace(VOWEL_POINTS, "").replace('־', '-').replace(QUOTED_NAME, "$1$2").replace(LOST_MARK, "$1' ")
            }
            if (SONG.containsMatchIn(text) || CREDITS.containsMatchIn(text)) return emptyList()
            val rows = text.replace(SOUNDS, " ").lines().map { fixEnds(it, isHebrew) }.filter { row -> row.any { it.isLetterOrDigit() } }
            val turns = ArrayList<String>()
            // One dash alone may be anything; where two rows are spoken by two people, at least the second has one.
            val isDialogue = rows.drop(1).any { it.startsWith("-") }
            for (row in rows) {
                val words = row.trimStart('-', ' ').replace(NAME, "")
                if (turns.isEmpty() || (isDialogue && row.startsWith("-"))) turns += words else turns[turns.lastIndex] += " $words"
            }
            return turns.map { it.replace(SPACES, " ").trim() }.filter { turn -> turn.any { it.isLetterOrDigit() } }
        }

        /**
         * Hebrew subtitles are often made for players that put the marks of a row on the wrong side,
         * and so have them there in the file: ".שלום" for "שלום.".
         */
        private fun fixEnds(row: String, isHebrew: Boolean): String {
            var text = row.replace("...", "…").replace(QUOTE_BEFORE_MARK, "").replace(QUOTES, " ").trim()
            if (isHebrew) text = text.trimStart('\'')
            val marks = text.takeWhile { it in MARKS }
            if (marks.isEmpty() || marks.length == text.length) return text
            text = text.drop(marks.length).trim()
            // Elsewhere they say that a sentence goes on.
            if (!isHebrew) return text
            // Then the dash of a dialogue is on the wrong side as well.
            if (text.endsWith("-")) text = "-" + text.dropLast(1).trimEnd()
            return if (text.last() in MARKS) text else text + marks
        }

        /** Whether whoever speaks [text] has finished the sentence. */
        fun endsSentence(text: String): Boolean = text.trimEnd('"', '\'', ')', ' ').lastOrNull()?.let { it in ".!?…" } != false

        private const val MARKS = ".,!?:;…"
        private val TAGS = Regex("<[^>]*>|\\{[^}]*\\}")
        private val CONTROLS = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]")
        private val VOWEL_POINTS = Regex("[\\u0591-\\u05BD\\u05BF-\\u05C7]")
        private val SOUNDS = Regex("\\[[^\\]]*\\]|\\([^)]*\\)|\\*[^*\\n]*\\*")
        private val SONG = Regex("[♪♫♬]")
        private val DASHES = Regex("[‐-―]")
        /** Two people in one row: "Coming? -Yes." */
        private val ANSWER = Regex("(?<=[.!?…]) +- ?(?=[\\p{L}\\d])")
        private val SPACES = Regex("\\s+")
        /** Quotation marks around words, as against the ones inside an abbreviation. */
        private val QUOTE_BEFORE_MARK = Regex("[\"“”„״»](?=[,.!?…;:])")
        private val QUOTES = Regex("(?<![\\p{L}])[\"“”„״]|[\"“”„״](?![\\p{L}])|[«»]")
        /** The mark of a letter that counts, on the wrong side of the space: "א 'מקבלת". */
        private val LOST_MARK = Regex("(?<!\\p{L})(\\p{L}) '(?=\\p{L})")
        /** A name in quotation marks behind a letter that belongs to the word before: ב"הארץ". An abbreviation has only one. */
        private val QUOTED_NAME = Regex("(?<!\\p{L})([בלהמשוכ]{1,2})[\"“”״](\\p{L}{2}[^\"“”״\\n]*)[\"“”״](?!\\p{L})")
        private val NAME = Regex("^\\p{Lu}[\\p{Lu} .'\\-]+:\\s*")
        private val CREDITS = Regex(
            "https?:|www\\.|\\.(?:com|net|org|co\\.il)\\b|OpenSubtitles|תורגם (?:על ידי|ע\"י|וסונכרן)|סונכרן|תרגום וסנ?כרון|תרגום:|הובא ע|צפייה מהנה|צפיה מהנה|" +
                "(?:subtitles?|subs|captions?|synced|sync) by |subtitling:|untertitel(?: von|:|ung:)|subt[ií]tulos (?:por|de )|subt[ií]tulos:|" +
                "sottotitoli (?:di|a cura)|sottotitoli:|субтитры[: ]|переведено|перевод:",
            RegexOption.IGNORE_CASE,
        )

        private fun DubScene.timeOf(frame: Int): Long = soundFromUs + frame * DubAudioStore.FRAME_US

        private fun DubScene.framesOf(fromUs: Long, untilUs: Long): IntRange {
            val first = ((fromUs - soundFromUs) / DubAudioStore.FRAME_US).coerceAtLeast(0)
            val last = ((untilUs - soundFromUs) / DubAudioStore.FRAME_US).coerceAtMost(voices.size - 1L)
            return first.toInt()..last.toInt()
        }
    }
}
