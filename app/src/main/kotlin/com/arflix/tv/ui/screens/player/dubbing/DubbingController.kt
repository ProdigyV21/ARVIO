@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.player.dubbing

import android.content.Context
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import com.arflix.tv.R
import com.arflix.tv.ui.screens.player.audiosync.AudioSampleSink
import com.arflix.tv.ui.screens.player.audiosync.AudioSyncDecoder
import com.arflix.tv.ui.screens.player.audiosync.AudioSyncExtractorsFactory
import com.arflix.tv.ui.screens.player.audiosync.SileroVad
import com.arflix.tv.ui.screens.player.audiosync.SileroVadWeights
import com.arflix.tv.ui.screens.player.audiosync.SpeechAnalyzer
import com.arflix.tv.ui.screens.player.audiosync.SpeechTimeline
import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AI dubbing of the playing film: its sound is copied while the player loads it, ahead of
 * playback, turned into lines in another language with a voice for everybody who speaks, and
 * mixed back in by [mixer]. The result is kept on the device, and played from there the next time.
 *
 * A live channel ([isLive]) is dubbed the same way, but nothing of it is kept.
 *
 * Belongs to one player screen. [start], [stop], [onPlayhead], [onSource] and [release] come from
 * the main thread; the film's sound from the player's loading thread.
 */
internal class DubbingController(context: Context, private val isLive: Boolean = false) {
    private val appContext = context.applicationContext
    private val timeline = DubTimeline()
    private val shelf = DubShelf(DubShelf.directory(appContext))
    val mixer = DubMixer(timeline)

    private val _status = MutableStateFlow<DubStatus>(DubStatus.Off)
    val status: StateFlow<DubStatus> = _status.asStateFlow()

    @Volatile private var run: Run? = null
    @Volatile private var sourceGeneration = 0
    @Volatile private var audioFormat: Format? = null

    /**
     * The film that plays: the title and its exact length, which every copy with the same timing
     * shares. Null while that is not known.
     */
    @Volatile var film: String? = null

    /** The player gets a channel as it is broadcast, so a pause in the loading is not the end of it. */
    @Volatile var isComing = false

    /** What a live channel shows now, instead of what was playing when the dub was chosen. Asked from any thread. */
    @Volatile var onAir: () -> DubFilm? = { null }

    /** The subtitles there are for a part of the film, in milliseconds. Asked from any thread. */
    @Volatile var subtitles: (fromMs: Long, toMs: Long) -> List<String> = { _, _ -> emptyList() }

    /** The subtitles in the language to speak that end after a place in the film, for a dub that reads them aloud. */
    @Volatile var cues: (fromMs: Long) -> List<DubCue> = { emptyList() }

    /** The same in the language the film is in, for a dub that can translate them. */
    @Volatile var originalCues: (fromMs: Long) -> List<DubCue> = { emptyList() }

    @Volatile private var positionUs = 0L
    @Volatile private var positionAtMs = 0L
    @Volatile private var playing = false
    @Volatile private var speed = 1f

    val isOn: Boolean get() = run != null

    /** Why the dub is not heard though it is on, or null. */
    val gap: DubGap?
        get() {
            val run = run ?: return null
            return when {
                speed != 1f -> DubGap.SPEED
                gate.isHolding -> DubGap.WAITING
                gate.gaveUp -> DubGap.LATE
                else -> run.gapAt(positionUs)
            }
        }

    private val gate = DubGate(
        SystemClock::elapsedRealtime,
        DubLog::i,
        // A channel comes no faster than it plays, so whatever is not taken now is missing later.
        mostLoadedUs = if (isLive) Long.MAX_VALUE / 2 else DubGate.MOST_LOADED_US,
    ) { positionUs -> run?.isReady(positionUs) ?: true }

    init {
        // The sound output is emptied when the film starts from another place, before it loads there.
        mixer.onFlush = { if (isOn && speed == 1f) gate.arm() }
        mixer.waits = { isOn && gate.isHolding }
        mixer.stopsFilm = { isOn && gate.stopsFilm }
    }

    /** Asked by the player before it starts from a place: whether to wait for the dub first. */
    fun holdsFilm(positionUs: Long, couldStart: Boolean): Boolean = isOn && gate.holds(positionUs, couldStart)

    /** The player has loaded as much as it has room for while the film waits. */
    fun onMemoryFull() = gate.onMemoryFull()

    /** Whether (part of) the dub of this film with this [DubbingSetup.key] is kept. Looks at the disk. */
    fun isKept(key: String): Boolean = film?.let { shelf.has("$it|$key") } == true

    /**
     * Starts dubbing as [setup] says. The player must load the film again afterwards:
     * what it already holds has passed the copy. [again]: without the dub that is kept.
     */
    fun start(setup: DubbingSetup, playingAudio: Format?, again: Boolean = false) {
        stop()
        if (again) film?.let { shelf.forget("$it|${setup.key}") }
        audioFormat = playingAudio
        sourceGeneration++
        mixer.enabled = true
        _status.value = DubStatus.Starting
        DubLog.i("on: into ${setup.key}, from ${playingAudio?.sampleMimeType} ${playingAudio?.channelCount}ch ${playingAudio?.language}")
        run = Run(setup).also { it.start() }
        if (speed == 1f) gate.arm()
    }

    fun stop() {
        val ended = run ?: return
        run = null
        gate.release()
        sourceGeneration++
        mixer.enabled = false
        mixer.originalSpeaks = { _, _ -> false }
        ended.release()
        timeline.clear()
        _status.value = DubStatus.Off
        DubLog.i("off")
    }

    /** Another film or source is about to load. */
    fun onSource() {
        audioFormat = null
        film = null
        reload()
    }

    /** The player is about to load the same film again. */
    fun reload() {
        sourceGeneration++
        run?.clear()
    }

    /** True when the dub was listening to another audio track, so the film must load again. */
    fun onAudioTrack(format: Format?): Boolean {
        if (format == null || run == null) return false
        val before = audioFormat
        audioFormat = format
        return before != null && !sameTrack(before, format)
    }

    fun onPlayhead(positionMs: Long, isPlaying: Boolean, playbackSpeed: Float) {
        positionUs = positionMs * 1_000L
        positionAtMs = SystemClock.elapsedRealtime()
        playing = isPlaying
        // Back at the normal speed there is no dub yet for what comes next.
        if (isOn && speed != 1f && playbackSpeed == 1f) gate.interrupt()
        speed = playbackSpeed
        if (isPlaying) gate.onPlaying()
    }

    fun release() = stop()

    /** Copies the film's sound while the player reads it; does nothing while dubbing is off. */
    fun wrapExtractors(factory: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory {
        override fun createExtractors(): Array<Extractor> =
            AudioSyncExtractorsFactory(factory, newTap()).createExtractors()

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
            AudioSyncExtractorsFactory(factory, newTap()).createExtractors(uri, responseHeaders)
    }

    /** Takes the copy for what the player is about to load, until it loads something else. */
    fun newTap(): AudioSampleSink = Tap(sourceGeneration)

    /** Where the film waits for its dub, or [DubGate.NONE]. */
    private fun heldAtUs(): Long = if (gate.isHolding) gate.heldAtUs else DubGate.NONE

    private fun playheadUs(): Long =
        if (playing) positionUs + ((SystemClock.elapsedRealtime() - positionAtMs) * 1_000L * speed).toLong() else positionUs

    private inner class Tap(private val generation: Int) : AudioSampleSink {
        private val target: Run? get() = run?.takeIf { generation == sourceGeneration }

        override fun wantsSamples(format: Format): Boolean {
            val run = target ?: return false
            val wanted = audioFormat ?: format.also { audioFormat = it }
            return sameTrack(format, wanted) && run.accepts(format)
        }

        override fun onSample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) {
            val run = target ?: return
            try {
                while (target != null && gate.stopsLoading(timeUs)) Thread.sleep(BUSY_WAIT_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
            if (run.isKept(timeUs)) return
            // Too close to being heard to be translated; don't spend the decoder on it.
            val heldAtUs = heldAtUs()
            val usefulFromUs = when {
                heldAtUs != DubGate.NONE -> heldAtUs - HELD_BEFORE_US
                gate.isHolding -> Long.MIN_VALUE
                else -> playheadUs() + MIN_USEFUL_AHEAD_US
            }
            if (timeUs < usefulFromUs) return
            while (!run.offer(format, timeUs, data, offset, size)) {
                // The decoder is behind. The player has enough loaded, so its loading can wait.
                if (target == null || !run.accepts(format) || timeUs < playheadUs() + CAN_WAIT_AHEAD_US) return
                try {
                    Thread.sleep(BUSY_WAIT_MS)
                } catch (_: InterruptedException) {
                    // The player cancelled this load (a seek).
                    Thread.currentThread().interrupt()
                    return
                }
            }
        }

        override fun onDiscontinuity() {
            target?.discontinuity()
        }
    }

    private inner class Run(private val setup: DubbingSetup) {
        @Volatile private var store: DubAudioStore? = null
        @Volatile private var decoder: AudioSyncDecoder? = null
        @Volatile private var released = false
        private val startedAtMs = SystemClock.elapsedRealtime()
        private var loop: DubLoop? = null
        private val pace = DubPace(SystemClock::elapsedRealtime)
        private var longestLateMs = Long.MAX_VALUE

        /** The dub of this film that is kept, and which one that is. */
        @Volatile private var archive: DubArchive? = null
        private var archiveOf: String? = null
        @Volatile private var unknownSinceMs = startedAtMs

        private val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_LESS_FAVORABLE)
            try {
                val audio = DubAudioStore.fileBacked(appContext.cacheDir)
                val weights = appContext.resources.openRawResource(R.raw.silero_vad_v5_16k).use { SileroVadWeights.read(it) }
                val dub = DubLoop(
                    store = audio,
                    timeline = timeline,
                    nowMs = SystemClock::elapsedRealtime,
                    studio = newStudio(),
                    onStatus = ::report,
                    isComing = { isComing && !gate.isFull },
                )
                synchronized(this) {
                    if (released) {
                        dub.stop()
                        return@Thread
                    }
                    loop = dub
                    store = audio
                    decoder = newDecoder(audio, weights)
                }
                mixer.originalSpeaks = dub::originalSpeaks
                while (!released) {
                    if (audio.newestFrame == DubAudioStore.NONE && playing && nothingToHear()) break
                    if (!findArchive(dub)) {
                        Thread.sleep(TICK_MS)
                        continue
                    }
                    // A film that starts is held by the player's load control, which knows the place first.
                    if (gate.stopsFilm && !playing) gate.holds(positionUs, couldStart = true)
                    val heldAtUs = heldAtUs()
                    if (heldAtUs != DubGate.NONE) {
                        val mixedUs = if (gate.stopsFilm) DubLoop.OUTPUT_BUFFER_US else 0L
                        dub.tick(Playhead(heldAtUs, speed, held = true, mixedUs = mixedUs))
                    } else if (!gate.stopsFilm) {
                        val timeUs = playheadUs()
                        dub.tick(Playhead(timeUs, speed, isAlone = gate.gaveUp))
                        if (playing && speed == 1f) {
                            if (!dub.isOvertaken) {
                                if (dub.isReady(timeUs)) gate.onDubbed()
                            } else if (gate.interrupt() && pace.isTooSlow()) {
                                report(DubStatus.Failed(DubFailure.PACE))
                                break
                            }
                            if (pace.isLateFor(longestLateMs, gate.gaveUp)) {
                                report(DubStatus.Failed(DubFailure.PACE))
                                break
                            }
                        }
                    }
                    Thread.sleep(TICK_MS)
                }
            } catch (_: InterruptedException) {
            } catch (error: Throwable) {
                DubLog.w("stopped: $error")
                report(DubStatus.Unsupported)
            }
        }, "Dubbing").apply { isDaemon = true }

        private fun newStudio(): DubStudio {
            val film = DubFilm(setup.title, setup.overview, setup.languageName) { fromMs, toMs -> subtitles(fromMs, toMs) }
            val playing = { onAir() ?: film }
            val studio = when (setup.engine) {
                DubEngine.LOCAL -> LocalDub.studio(appContext, setup.languageCode) { fromMs -> cues(fromMs) }
                DubEngine.GOOGLE -> GeminiDubStudio(setup.apiKey, setup.languageName, playing)
                DubEngine.GOOGLE_FREE ->
                    FreeDubStudio(setup.apiKey, setup.languageName, { fromMs -> cues(fromMs) }, { fromMs -> originalCues(fromMs) }, playing = playing)
            }
            gate.maxWaitMs = studio.terms.maxWaitMs
            longestLateMs = studio.terms.longestLateMs
            return studio
        }

        /** Opens what is kept of the film that plays. False while it is not known which film that is. */
        private fun findArchive(dub: DubLoop): Boolean {
            if (isLive) return true
            val film = film?.let { "$it|${setup.key}" }
            val track = audioFormat?.let { "${it.id?.replace(periodPrefix, "")}|${it.sampleMimeType}|${it.language}" }
            val wanted = if (film == null || track == null) null else "$film|$track"
            if (wanted != archiveOf) {
                archive = null
                val found = if (film == null || track == null) null else shelf.open(film, track)
                dub.keepIn(found)
                archive = found
                archiveOf = wanted
            }
            return when {
                wanted != null -> true
                // Without it a dub would be paid for that may be there already.
                film == null -> SystemClock.elapsedRealtime() - unknownSinceMs > FILM_UNKNOWN_MS
                else -> !shelf.has(film)
            }
        }

        /** Whether the dub needs nothing of the film's sound at [timeUs]. */
        fun isKept(timeUs: Long): Boolean {
            val frame = DubAudioStore.frameAt(timeUs)
            if (archive?.covers(maxOf(0, frame - KEPT_MARGIN_AFTER), frame + KEPT_MARGIN_BEFORE) != true) return false
            heardAnything = true
            return true
        }

        @Volatile private var heardAnything = false

        /** The player has been playing for a while and none of its sound came through the copy. */
        private fun nothingToHear(): Boolean {
            if (heardAnything || SystemClock.elapsedRealtime() - startedAtMs < NOTHING_HEARD_MS) return false
            report(DubStatus.Unsupported)
            return true
        }

        fun start() = thread.start()

        /** Also true when none of the film's sound reached the copy: there is nothing to wait for. */
        fun isReady(positionUs: Long): Boolean = !heardAnything || loop?.isReady(positionUs) == true

        fun gapAt(positionUs: Long): DubGap? = loop?.gapAt(positionUs)

        fun accepts(format: Format): Boolean = decoder?.accepts(format) ?: !released

        /** False when the sample must be offered again (still starting, or the decoder is busy). */
        fun offer(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int): Boolean {
            heardAnything = true
            return decoder?.offer(format, timeUs, data, offset, size) == true
        }

        fun discontinuity() {
            decoder?.discontinuity()
            store?.restart()
        }

        fun clear() {
            unknownSinceMs = SystemClock.elapsedRealtime()
            // First, because what is still to be kept needs the film's sound.
            loop?.restart()
            decoder?.discontinuity()
            store?.clear()
            loop?.restart()
        }

        fun release() {
            synchronized(this) { released = true }
            thread.interrupt()
            decoder?.release()
            loop?.stop()
        }

        private fun report(status: DubStatus) {
            if (run === this) _status.value = status
        }

        private fun newDecoder(audio: DubAudioStore, weights: SileroVadWeights): AudioSyncDecoder {
            val analyzer = SpeechAnalyzer(SileroVad(weights), SpeechTimeline())
            analyzer.chunkListener = object : SpeechAnalyzer.ChunkListener {
                override fun onChunk(frame: Int, chunk: FloatArray, probability: Float) = audio.put(frame, chunk, probability)

                override fun onReset() = Unit
            }
            return AudioSyncDecoder(
                analyzer = analyzer,
                liveAnalyzer = analyzer,
                threadPriority = Process.THREAD_PRIORITY_LESS_FAVORABLE,
                onUnsupportedFormat = { mime ->
                    DubLog.w("no decoder for $mime ahead of playback")
                    report(DubStatus.Unsupported)
                },
            )
        }
    }

    companion object {
        private const val TICK_MS = 30L
        private const val BUSY_WAIT_MS = 20L
        private const val MIN_USEFUL_AHEAD_US = 1_000_000L
        private const val HELD_BEFORE_US = 500_000L
        private const val CAN_WAIT_AHEAD_US = 12_000_000L
        private const val NOTHING_HEARD_MS = 20_000L
        private const val FILM_UNKNOWN_MS = 5_000L
        /** Around a part that is not kept, in frames of 32 ms, its neighbours are listened to as well. */
        private const val KEPT_MARGIN_AFTER = 188 // 6 s
        private const val KEPT_MARGIN_BEFORE = 94 // 3 s
        private val periodPrefix = Regex("^\\d+:")

        /** Track ids gain a prefix ("0:2") on the way from the file to the player's track list. */
        internal fun sameTrack(a: Format, b: Format): Boolean {
            if (a.sampleMimeType != b.sampleMimeType) return false
            val aId = a.id?.replace(periodPrefix, "")
            val bId = b.id?.replace(periodPrefix, "")
            if (!aId.isNullOrEmpty() && !bId.isNullOrEmpty()) return aId == bId
            return a.language == b.language && a.channelCount == b.channelCount && a.sampleRate == b.sampleRate
        }
    }
}
