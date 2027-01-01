package com.arflix.tv.ui.screens.player.dubbing

import android.os.SystemClock
import com.arflix.tv.ui.screens.player.dubbing.GeminiDubStudio.Companion.appendBefore
import com.arflix.tv.ui.screens.player.dubbing.GeminiDubStudio.Companion.appendFilm
import com.arflix.tv.ui.screens.player.dubbing.GeminiDubStudio.Companion.appendSpeaker
import com.arflix.tv.ui.screens.player.subtitles.bilingual.TimedText
import org.json.JSONArray
import java.io.Closeable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * The dub made by Google's models with a key that costs nothing.
 *
 * Its voices are those of [GeminiDubStudio]. The model that writes the lines there may be asked
 * twenty times a day with such a key, which is enough for a few minutes of film. The light ones may
 * be asked for hours; they tell well who speaks, but not so well when. So what is said, and when,
 * comes from the subtitles, and the model only tells whose voice each of them needs, and translates
 * them if they are in the film's own language. Where there are none, as on a live channel, it writes
 * them by ear first.
 */
internal class FreeDubStudio(
    private val apiKey: String,
    private val language: String,
    /** All the subtitles in [language] that are known by now and end after a place in the film (in milliseconds). */
    private val cues: (fromMs: Long) -> List<DubCue>,
    /** The same, in the language the film is in. */
    private val originalCues: (fromMs: Long) -> List<DubCue>,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val ask: (model: String, body: String, GeminiDubStudio.Answer) -> Closeable =
        { model, body, answer -> GeminiDubStudio.ask(apiKey, model, body, answer) },
    private val playing: () -> DubFilm,
) : DubStudio {
    private val voices = GeminiDubStudio(apiKey, language, playing)
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { work -> Thread(work, "DubWriter").apply { isDaemon = true } }
    private val script = SubtitleScript(isHebrew = language == HEBREW)
    private val originalScript = SubtitleScript(isHebrew = false)
    private val models = MODELS.map(::Model)
    private val createdAtMs = nowMs()

    override val terms = DubTerms(
        // Google refuses more than about five at once.
        linesAtOnce = 4,
        sceneTimeoutMs = 25_000L,
        // Each request counts towards the limit of the day.
        repeatAfterMs = Long.MAX_VALUE,
    )

    /** [restsUntilMs]: it is not asked before that, because of [failure]. */
    private class Model(val name: String) {
        var restsUntilMs = 0L
        var failure = DubFailure.CONNECTION
    }

    private class Request : Closeable {
        @Volatile var isOver = false
            private set
        private var call: Closeable? = null

        @Synchronized
        fun waitFor(new: Closeable) {
            call = new
            if (isOver) new.close()
        }

        @Synchronized
        override fun close() {
            isOver = true
            call?.close()
        }
    }

    override fun write(scene: DubScene, writer: DubStudio.Writer): Closeable {
        val request = Request()
        // It may have to wait for the subtitles.
        runCatching {
            worker.execute {
                val written = if (playing().channel == null) linesOf(scene, request) else null
                when {
                    request.isOver -> Unit
                    written == null -> writeByEar(scene, writer, request)
                    written.lines.isEmpty() -> writer.onWritten()
                    else -> writeFrom(written, scene, writer, request)
                }
            }
        }
        return request
    }

    override fun speak(line: DubLine, actor: String, onSpoken: (ShortArray) -> Unit, onLost: (DubFailure) -> Unit): Closeable =
        voices.speak(line, actor, onSpoken, onLost)

    override fun close() {
        worker.shutdownNow()
    }

    /** What the subtitles have somebody say in a scene. [isTranslated]: they are in the language to speak. */
    private class Written(val lines: List<ScriptLine>, val isTranslated: Boolean)

    /** Null when the subtitles don't tell what is said in [scene]. */
    private fun linesOf(scene: DubScene, request: Request): Written? {
        val startedAtMs = nowMs()
        while (!request.isOver) {
            val translated = Known(cues, scene)
            val original = Known(originalCues, scene)
            val isNew = translated.isEmpty && original.isEmpty && startedAtMs - createdAtMs < FIRST_CUES_MS
            if (translated.isComplete || nowMs() - startedAtMs >= if (isNew) FIRST_CUES_MS else MORE_CUES_MS) {
                val best = listOf(translated, original).firstOrNull { it.isUseful } ?: return null
                val lines = (if (best === translated) script else originalScript).linesOf(scene, best.texts)
                // Somebody speaks who is not in the subtitles.
                if (lines.isEmpty() && scene.voices.count { it } >= SOMEBODY) return null
                return Written(lines, isTranslated = best === translated)
            }
            try {
                Thread.sleep(POLL_MS)
            } catch (_: InterruptedException) {
                return null
            }
        }
        return null
    }

    /** The subtitles there are for [scene] by now. */
    private class Known(cues: (Long) -> List<DubCue>, scene: DubScene) {
        private val fromMs = scene.soundFromUs / 1_000
        private val untilMs = scene.untilUs / 1_000
        private val all = cues(fromMs - CONTEXT_MS)
        private val isPending = all.any { it.text == null && it.startMs < untilMs }
        val isEmpty = all.isEmpty()
        val isUseful = !isPending && all.any { it.endMs > fromMs && it.startMs < untilMs }
        val isComplete = !isPending && all.any { it.endMs >= untilMs }
        val texts get() = all.mapNotNull { cue -> cue.text?.let { TimedText(cue.startMs, cue.endMs, it) } }
    }

    private fun writeFrom(written: Written, scene: DubScene, writer: DubStudio.Writer, request: Request) {
        val body = castRequest(scene, playing(), written.lines, written.isTranslated)
        ask(body, request, writer) { answer ->
            val lines = castOf(answer, written.lines, written.isTranslated, scene.before, scene.cast) ?: return@ask writer.onLost(DubFailure.CONNECTION, 0L)
            SubtitleScript.joined(lines).forEach(writer::onLine)
            writer.onWritten()
        }
    }

    /** In two steps, because a light model that has to think of the words and the voices as well loses the time. */
    private fun writeByEar(scene: DubScene, writer: DubStudio.Writer, request: Request) {
        ask(hearRequest(scene, playing()), request, writer) { answer ->
            val lines = heardIn(answer, scene) ?: return@ask writer.onLost(DubFailure.CONNECTION, 0L)
            if (lines.isEmpty()) writer.onWritten() else writeFrom(Written(lines, isTranslated = false), scene, writer, request)
        }
    }

    /** Asks one model after the other until one of them answers. */
    private fun ask(body: String, request: Request, writer: DubStudio.Writer, isAgain: Boolean = false, onAnswer: (String) -> Unit) {
        if (request.isOver) return
        val now = nowMs()
        val model = synchronized(models) { models.firstOrNull { it.restsUntilMs <= now } }
        if (model == null) {
            val next = synchronized(models) { models.minBy { it.restsUntilMs } }
            return writer.onLost(next.failure, next.restsUntilMs - now)
        }
        request.waitFor(ask(model.name, body, object : GeminiDubStudio.Answer {
            private val text = StringBuilder()

            override fun onText(text: String) {
                this.text.append(text)
            }

            override fun onEnd() = onAnswer(text.toString())

            override fun onLost(failure: DubFailure, retryMs: Long) {
                // Another model would find the same in the scene.
                if (failure == DubFailure.REFUSED) return writer.onLost(failure, retryMs)
                // Google is often too busy for one request and not for the next.
                if (failure == DubFailure.CONNECTION && !isAgain) return ask(body, request, writer, isAgain = true, onAnswer)
                synchronized(models) {
                    model.failure = failure
                    model.restsUntilMs = nowMs() + if (failure.isFinal) FOR_GOOD_MS else maxOf(retryMs, BUSY_MS)
                }
                ask(body, request, writer, onAnswer = onAnswer)
            }
        }))
    }

    companion object {
        /** The better one first. Each has a limit of its own. */
        internal val MODELS = listOf("gemini-3.1-flash-lite", "gemini-3.5-flash-lite")
        private const val HEBREW = "Hebrew"

        private const val CONTEXT_MS = 3_000L
        private const val POLL_MS = 100L
        /** Those that are not part of the film's file are loaded again when the dub starts. */
        private const val FIRST_CUES_MS = 4_000L
        /** They come a moment after the sound. */
        private const val MORE_CUES_MS = 1_000L
        /** Long enough for a word, in frames of 32 ms. */
        private const val SOMEBODY = 31

        private const val BUSY_MS = 10_000L
        private const val FOR_GOOD_MS = 24 * 60 * 60_000L

        /** A line that is written by ear starts this much too early at most, or too late. */
        private const val EARLY_US = 900_000L
        private const val LATE_US = 500_000L
        private const val OVERLAP_US = 300_000L
        private const val SHORTEST_US = 400_000L
        private const val PAUSE = 5
        private val VOWEL_POINTS = Regex("[\\u0591-\\u05BD\\u05BF-\\u05C7]")

        /** Has the model say who speaks each of [lines]. */
        internal fun castRequest(scene: DubScene, film: DubFilm, lines: List<ScriptLine>, isTranslated: Boolean): String {
            val language = film.language
            val instructions = buildString {
                append("You choose the voices for the $language dub of ")
                appendFilm(scene, film)
                append("These are its subtitles")
                append(if (isTranslated) " in $language" else "")
                append(", each with the seconds at which it is spoken:\n")
                lines.forEachIndexed { index, line ->
                    val from = GeminiDubStudio.seconds(line.startUs - scene.soundFromUs)
                    append("${index + 1}. $from-${GeminiDubStudio.seconds(line.endUs - scene.soundFromUs)} ${line.text}\n")
                }
                append("Listen to the sound at each of them. Give one answer for every number, in the same order:\n")
                append("number: that of the subtitle.\n")
                append("heard: the first words that are spoken there, in the original language.\n")
                appendSpeaker(language)
                if (!isTranslated) {
                    append(
                        "text: this subtitle as a dubbing studio would record it: natural spoken $language that says everything it says, " +
                            "with the right gender for the speaker and for the person addressed. It has to take the same time to say" +
                            "${GeminiDubStudio.pace(language)}.\n",
                    )
                }
                appendBefore(scene)
            }
            val fields = listOfNotNull(
                "number", "heard", "who", "voice", "to".takeIf { GeminiDubStudio.hidesListener(language) }, "how", "text".takeIf { !isTranslated },
            )
            return GeminiDubStudio.listRequest(scene, instructions, fields)
        }

        /** Each of [lines] with whoever says it. [before]: the lines before them. Null when [answer] is of no use. */
        internal fun castOf(
            answer: String,
            lines: List<ScriptLine>,
            isTranslated: Boolean,
            before: List<DubLine> = emptyList(),
            cast: List<DubCast.Role> = emptyList(),
        ): List<Pair<ScriptLine, DubLine>>? {
            val list = runCatching { JSONArray(answer) }.getOrNull() ?: return null
            val answers = (0 until list.length()).mapNotNull(list::optJSONObject).associateBy { it.optInt("number") }
            var speaker = "?"
            var voice = DubVoice.MAN
            val spoken = before.toMutableList()
            val said = lines.mapIndexedNotNull { index, line ->
                // Without an answer, whoever spoke before goes on.
                val found = answers[index + 1]
                val text = if (isTranslated) line.text else found?.optString("text")?.replace(VOWEL_POINTS, "")?.trim().orEmpty()
                if (text.none { it.isLetterOrDigit() }) return@mapIndexedNotNull null
                if (found != null) {
                    voice = DubVoice.entries.find { it.word == found.optString("voice") } ?: voice
                    speaker = named(found.optString("who"), voice, cast)
                }
                val heard = DubLine(
                    startUs = line.startUs,
                    endUs = line.endUs,
                    speaker = speaker,
                    voice = voice,
                    delivery = found?.optString("how")?.trim().orEmpty(),
                    text = text,
                    listener = DubListener.entries.find { it.word == found?.optString("to") },
                )
                val answered = spoken.lastOrNull()
                val dubbed = if (line.isNewTurn && answered != null) byTheOther(heard, answered, spoken) else heard
                speaker = dubbed.speaker
                voice = dubbed.voice
                spoken += dubbed
                line to dubbed
            }
            return said.takeIf { it.isNotEmpty() }
        }

        /** "man" is nobody's name: it is the last man heard, once one was. */
        private fun named(answer: String, voice: DubVoice, cast: List<DubCast.Role>): String {
            // The cast is given as "Tom (man)", and some answers copy that.
            val who = answer.removeSuffix("(${voice.word})").trim().ifEmpty { "?" }
            if (!who.equals(voice.word, ignoreCase = true) || cast.any { it.name.equals(who, ignoreCase = true) }) return who
            return cast.firstOrNull { it.voice == voice }?.name ?: who
        }

        /**
         * [line] answers [answered] in the same subtitle, so somebody else says it. When the model
         * heard one person, it is this line that it heard wrong: where it begins is only a guess.
         */
        private fun byTheOther(line: DubLine, answered: DubLine, spoken: List<DubLine>): DubLine {
            if (line.speaker != answered.speaker) return line
            val other = spoken.lastOrNull { it.speaker != answered.speaker } ?: return line
            val listener = if (answered.voice == DubVoice.MAN || answered.voice == DubVoice.BOY) DubListener.MAN else DubListener.WOMAN
            return line.copy(speaker = other.speaker, voice = other.voice, listener = listener)
        }

        /** Has the model write the subtitles that are missing. */
        internal fun hearRequest(scene: DubScene, film: DubFilm): String {
            // What comes before is written already.
            val new = DubScene(
                sound = scene.sound.copyOfRange(((scene.fromUs - scene.soundFromUs) / DubAudioStore.FRAME_US).toInt() * DubAudioStore.FRAME_BYTES, scene.sound.size),
                soundFromUs = scene.fromUs,
                fromUs = scene.fromUs,
                before = emptyList(),
                cast = emptyList(),
            )
            val instructions = buildString {
                append("You write down everything that is said in ")
                appendFilm(new, film)
                append(
                    """
                    Write it as subtitles, in the order they start:
                    start: when the first word is heard, in seconds from the beginning of this sound with one decimal, like 7.4.
                    heard: the words that are spoken, exactly, in the original language.
                    end: when the last of these words ends.
                    Whenever somebody else speaks a new subtitle starts, however short it is: a question and its answer are two, and so are a sentence and the "yes" of the other person. At a pause a new one starts too.
                    Leave out singing and sounds without words. If nobody speaks, the list is empty.
                    """.trimIndent(),
                )
            }
            return GeminiDubStudio.listRequest(new, instructions, listOf("start", "heard", "end"))
        }

        /** The subtitles in [answer], each moved to where a voice begins if one does near it. Null when it is of no use. */
        internal fun heardIn(answer: String, scene: DubScene): List<ScriptLine>? {
            val list = runCatching { JSONArray(answer) }.getOrNull() ?: return null
            val lines = ArrayList<ScriptLine>()
            for (found in (0 until list.length()).mapNotNull(list::optJSONObject)) {
                val text = found.optString("heard").trim()
                val startUs = scene.fromUs + (found.optDouble("start", -1.0) * 1_000_000).toLong()
                val endUs = minOf(scene.fromUs + (found.optDouble("end", -1.0) * 1_000_000).toLong(), scene.untilUs)
                if (text.none { it.isLetterOrDigit() } || startUs < scene.fromUs || startUs >= scene.untilUs) continue
                val before = lines.lastOrNull()
                // The lines stay in their order.
                val fromUs = maxOf(voiceNear(startUs, notBeforeUs = before?.let { it.endUs - OVERLAP_US } ?: 0L, scene) ?: startUs, before?.startUs ?: 0L)
                lines += ScriptLine(fromUs, maxOf(endUs, fromUs + SHORTEST_US), text)
            }
            return lines
        }

        /** Where a voice begins that is closest to [timeUs], or null when none does near it. */
        private fun voiceNear(timeUs: Long, notBeforeUs: Long, scene: DubScene): Long? {
            val voices = scene.voices
            return voices.indices
                .filter { frame -> voices[frame] && (maxOf(0, frame - PAUSE) until frame).none { voices[it] } }
                .map { frame -> scene.soundFromUs + frame * DubAudioStore.FRAME_US }
                .filter { it >= maxOf(scene.fromUs, notBeforeUs) && it - timeUs in -LATE_US..EARLY_US }
                .minByOrNull { abs(it - timeUs) }
        }
    }
}
