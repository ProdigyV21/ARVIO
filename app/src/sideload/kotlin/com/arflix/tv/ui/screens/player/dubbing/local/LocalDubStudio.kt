package com.arflix.tv.ui.screens.player.dubbing.local

import android.os.Process
import android.os.SystemClock
import com.arflix.tv.ui.screens.player.dubbing.DubCue
import com.arflix.tv.ui.screens.player.dubbing.DubFailure
import com.arflix.tv.ui.screens.player.dubbing.DubLine
import com.arflix.tv.ui.screens.player.dubbing.DubLog
import com.arflix.tv.ui.screens.player.dubbing.DubScene
import com.arflix.tv.ui.screens.player.dubbing.DubStudio
import com.arflix.tv.ui.screens.player.dubbing.DubTerms
import com.arflix.tv.ui.screens.player.dubbing.DubTimeline
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import com.arflix.tv.ui.screens.player.subtitles.bilingual.TimedText
import java.io.Closeable
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The dub made on this device, without any service: it reads the film's subtitles aloud, with a
 * voice for everybody who speaks.
 *
 * [languageCode]: one of [LocalDubModel.LANGUAGES]. [cues]: all the subtitles in it that are known
 * by now and end after a place in the film (in milliseconds).
 */
internal class LocalDubStudio(
    private val files: File,
    private val languageCode: String,
    private val cues: (fromMs: Long) -> List<DubCue>,
) : DubStudio {
    private val writers = threads("DubWriter")
    private val script = SubtitleScript(isHebrew = languageCode == LocalDubModel.HEBREW)
    private var ear: SpeakerEar? = null
    private var print: SpeakerPrint? = null
    private var manOrWoman: ManOrWoman? = null
    private val pace = SpeakingPace(SharedVoice.LINES_AT_ONCE)
    private val createdAtMs = SystemClock.elapsedRealtime()

    @Volatile private var closed = false
    @Volatile private var isTooSlow = false

    override val terms = DubTerms(
        // One more than are spoken, so that the next one can start right away.
        linesAtOnce = SharedVoice.LINES_AT_ONCE + 1,
        lineTimeoutMs = 60_000L,
        sceneTimeoutMs = 60_000L,
        // It answers every time, and a second request would only have to wait for the first.
        repeatAfterMs = Long.MAX_VALUE,
        maxWaitMs = 15_000L,
        longestLateMs = 60_000L,
        lineLeadMs = 5_000L,
        saysWhatIsWritten = true,
        actors = ACTORS,
    )

    init {
        SharedVoice.use()
        // Opening it takes seconds, and the first line will be there soon.
        SharedVoice.workers.execute {
            runCatching { SharedVoice.speak(files, languageCode) {} }.onSuccess { pace.onOpened(SharedVoice.openedInMs) }
        }
    }

    override fun write(scene: DubScene, writer: DubStudio.Writer): Closeable {
        val request = Request()
        run(writers, request) {
            try {
                val lines = script.linesOf(scene, waitForCues(scene, request) ?: return@run)
                val ear = ear ?: newEar().also { ear = it }
                val said = lines.map { line -> line to ear.whoSays(line, scene) }
                val spoken = joined(said).let { if (languageCode == LocalDubModel.HEBREW) HebrewListener.found(it, scene.before) else it }
                for (line in spoken) if (!request.over) writer.onLine(line)
                if (!request.over) writer.onWritten()
            } catch (_: NoSubtitles) {
                writer.onLost(DubFailure.NO_SUBTITLES, 0L)
            } catch (error: Exception) {
                DubLog.w("the lines of a scene were not made: $error")
                if (!request.over) writer.onLost(DubFailure.CONNECTION, 0L)
            }
        }
        return request
    }

    override fun speak(line: DubLine, actor: String, onSpoken: (ShortArray) -> Unit, onLost: (DubFailure) -> Unit): Closeable {
        val request = Request()
        run(SharedVoice.workers, request) {
            val lineMs = (line.endUs - line.startUs) / 1_000
            var startedAtMs = 0L
            val samples = try {
                SharedVoice.speak(files, languageCode) { voice ->
                    startedAtMs = SystemClock.elapsedRealtime()
                    voice.speak(line, actor) {
                        if (pace.isHopeless(lineMs, tookMs = SystemClock.elapsedRealtime() - startedAtMs)) isTooSlow = true
                        !isTooSlow && !request.over && !closed
                    }
                }
            } catch (error: Throwable) {
                DubLog.w("a line was not spoken: $error")
                if (!request.over) onLost(if (SharedVoice.isOpen) DubFailure.CONNECTION else DubFailure.DEVICE)
                return@run
            }
            val tookMs = SystemClock.elapsedRealtime() - startedAtMs
            when {
                samples != null -> {
                    pace.onSpoken(samples.size * 1_000L / DubTimeline.RATE, tookMs)
                    if (!request.over) onSpoken(samples)
                }
                isTooSlow -> onLost(DubFailure.PACE)
                else -> pace.onDropped(lineMs, tookMs)
            }
        }
        return request
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching {
            writers.execute {
                print?.close()
                manOrWoman?.close()
            }
        }
        writers.shutdown()
        SharedVoice.leave(isUseless = isTooSlow)
    }

    private class NoSubtitles : Exception()

    /** Waits until the subtitles for [scene] have loaded and are translated. Null when it is no longer wanted. */
    private fun waitForCues(scene: DubScene, request: Request): List<TimedText>? {
        val untilMs = scene.untilUs / 1_000
        val startedAtMs = SystemClock.elapsedRealtime()
        while (!request.over && !closed) {
            val known = cues(scene.soundFromUs / 1_000 - CONTEXT_MS)
            val waitedMs = SystemClock.elapsedRealtime() - startedAtMs
            val isLoaded = known.any { it.endMs >= untilMs }
            val isPending = known.any { it.text == null && it.startMs < untilMs }
            val patienceMs = when {
                isLoaded && !isPending -> 0L
                isPending -> TRANSLATION_MS
                known.isEmpty() && startedAtMs - createdAtMs < FIRST_CUES_MS -> FIRST_CUES_MS
                else -> MORE_CUES_MS
            }
            if (waitedMs >= patienceMs) {
                if (known.isEmpty() && cues(Long.MIN_VALUE).isEmpty()) throw NoSubtitles()
                return known.mapNotNull { cue -> cue.text?.let { TimedText(cue.startMs, cue.endMs, it) } }
            }
            Thread.sleep(POLL_MS)
        }
        return null
    }

    private fun newEar(): SpeakerEar {
        val print = runCatching { SpeakerPrint(File(files, SPEAKERS)) }.onFailure { DubLog.w("speakers are told apart by pitch only: $it") }.getOrNull()
        val manOrWoman = runCatching { ManOrWoman(File(files, MAN_OR_WOMAN), File(files, SOUND_NAMES)) }
            .onFailure { DubLog.w("men and women are told apart by pitch only: $it") }.getOrNull()
        this.print = print
        this.manOrWoman = manOrWoman
        return SpeakerEar({ manOrWoman?.of(it) }) { print?.of(it) }.also { it.onHeard = DubLog::i }
    }

    private class Request : Closeable {
        @Volatile var over = false

        override fun close() {
            over = true
        }
    }

    private fun run(worker: ExecutorService, request: Request, work: () -> Unit) {
        runCatching { worker.execute { if (!request.over && !closed) work() } }
    }

    companion object {
        const val SPEAKERS = "speakers.onnx"
        const val MAN_OR_WOMAN = "sounds.onnx"
        const val SOUND_NAMES = "sounds.csv"

        private const val CONTEXT_MS = 3_000L
        private const val POLL_MS = 200L
        /** A subtitle that is not part of the film's file is fetched when the film starts. */
        private const val FIRST_CUES_MS = 12_000L
        private const val MORE_CUES_MS = 1_500L
        /** Translations are asked for a while before they are shown. */
        private const val TRANSLATION_MS = 45_000L

        private const val JOIN_US = 300_000L
        private const val LONGEST_JOINED_US = 8_000_000L
        private const val MOST_LETTERS = 140

        /** Names of voice files; "+15" has one speak 15% higher. There are no children among the voices. */
        internal val ACTORS = mapOf(
            DubVoice.MAN to listOf("daniel", "jonathan", "ethan", "michael", "david", "ariel", "adam"),
            DubVoice.WOMAN to listOf("noa", "tamar", "lily", "shira", "yael", "emma", "maya", "sara"),
            DubVoice.BOY to listOf("shira+18", "yael+25"),
            DubVoice.GIRL to listOf("lily+25", "tamar+22"),
        )
        val VOICES: List<String> = ACTORS.values.flatten().map { it.substringBefore('+') }.distinct()

        internal fun threads(name: String, count: Int = 1): ExecutorService = Executors.newFixedThreadPool(count) { work ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_LESS_FAVORABLE)
                work.run()
            }, name).apply { isDaemon = true }
        }

        /** A sentence that goes on from one subtitle to the next is spoken as one. */
        internal fun joined(said: List<Pair<ScriptLine, Person>>): List<DubLine> {
            val lines = ArrayList<DubLine>()
            for ((line, person) in said) {
                val before = lines.lastOrNull()
                val goesOn = before != null && before.speaker == person.name && !line.isNewTurn &&
                    !SubtitleScript.endsSentence(before.text) && line.startUs - before.endUs <= JOIN_US &&
                    line.endUs - before.startUs <= LONGEST_JOINED_US && before.text.length + line.text.length < MOST_LETTERS
                if (goesOn && before != null) {
                    lines[lines.lastIndex] = before.copy(endUs = line.endUs, text = "${before.text} ${line.text}")
                } else {
                    lines += DubLine(line.startUs, line.endUs, person.name, person.voice, "", line.text)
                }
            }
            return lines
        }
    }
}
