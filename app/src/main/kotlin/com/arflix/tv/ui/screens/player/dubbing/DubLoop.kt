package com.arflix.tv.ui.screens.player.dubbing

import java.io.Closeable
import kotlin.math.abs

/**
 * Where the film is. [held]: it stands there until the dub is ready. [mixedUs]: how much of the
 * sound after it can no longer be changed. [isAlone]: it plays on without its dub, and does not wait
 * for it any more.
 */
internal data class Playhead(
    val timeUs: Long,
    val speed: Float = 1f,
    val held: Boolean = false,
    val mixedUs: Long = 0L,
    val isAlone: Boolean = false,
)

internal sealed interface DubStatus {
    data object Off : DubStatus

    /** On, but no dubbed line has been placed yet. */
    data object Starting : DubStatus
    data object Speaking : DubStatus
    data class Failed(val reason: DubFailure) : DubStatus

    /** This film's sound cannot be read ahead of playback. */
    data object Unsupported : DubStatus
}

/**
 * Keeps the dub ahead of the film.
 *
 * The film's sound is taken a scene at a time, from one pause to another. The [DubStudio] writes
 * the lines of a scene and speaks them, all at once; each is then fitted to the place it has in the
 * original. That takes seconds for half a minute of film, so the dub is soon far ahead. Scenes
 * are written one after another, because each needs to know who was heard in those before. After a
 * start or a seek the film waits ([isReady]) for the first lines, and later on when it is about to
 * get to a line that is not there yet ([isOvertaken]).
 *
 * What the [DubArchive] has from an earlier viewing is played as it is.
 *
 * [tick] is called every few tens of milliseconds from one thread.
 */
internal class DubLoop(
    private val store: DubAudioStore,
    private val timeline: DubTimeline,
    private val nowMs: () -> Long,
    private val studio: DubStudio,
    private val onStatus: (DubStatus) -> Unit,
    private val log: (String) -> Unit = DubLog::i,
    /** More is on its way, however long the last of it is ago: a channel comes a few seconds at a time. */
    private val isComing: () -> Boolean = { false },
) {
    private val keeper = DubKeeper(store, timeline)
    private val terms = studio.terms
    private val lineLead = (terms.lineLeadMs * 1_000 / DubAudioStore.FRAME_US).toInt()
    private val cast = DubCast(terms.actors)

    /** Scenes in the order of the film, until all their lines are in place. */
    private val scenes = ArrayList<Scene>()
    /** The lines written last. */
    private val before = ArrayDeque<DubLine>()
    /** Lines that came too late to be heard. They are put in place, for the next viewing, once the film has passed. */
    private val late = ArrayList<Placed>()

    /** The next frame of the film to take into a scene, once known. */
    private var next = NONE
    /** From here up to [next] the film is dubbed (or known to be silent). */
    private var coveredFrom = NONE
    private var lastPlay = NONE
    /** Where the line placed last ends. */
    private var endsUs = 0L

    private val writing = Trouble()
    private val speaking = Trouble()
    private var retryAtMs = 0L
    /** Where the lines were refused, to find out whether they are refused again. */
    private var refusedAt = NONE
    @Volatile private var stopped = false
    private var status: DubStatus = DubStatus.Starting
    private var originalLevel = 0f

    private var newest = NONE
    private var newestSinceMs = 0L
    private var held = false

    /**
     * How far ahead of a film that plays on without its dub the next scene is taken. It grows with
     * every line that comes too late: a device that needs longer than this would always be behind.
     */
    private var headStart = SCENE_LEAD

    /** The part of the film that can be played with its dub, as of the last [tick]. */
    @Volatile private var ready = LongRange.EMPTY

    fun isReady(timeUs: Long): Boolean = stopped || timeUs in ready

    /** The film gets to a line in a moment that has no dub, though it is being worked on. */
    @Volatile var isOvertaken = false
        private set

    /**
     * A part of the film that somebody speaks in and that has no dub, in frames. [toKeep]: the
     * archive is still to be told that there is nothing to keep here, so that it is tried again.
     */
    private class Hole(val from: Int, val until: Int, val gap: DubGap, var toKeep: Boolean)

    @Volatile private var holes = emptyList<Hole>()

    /** Why the film has no dub at a place it has got to, or null. */
    fun gapAt(timeUs: Long): DubGap? = gapAt(DubAudioStore.frameAt(timeUs))

    private fun gapAt(frame: Int): DubGap? = holes.find { frame in it.from until it.until }?.gap

    private var undubbedSince = NONE
    private var undubbedUntil = NONE

    /** Whether the original has speech at a media time, as far as that is known. */
    fun originalSpeaks(fromUs: Long, toUs: Long): Boolean =
        keeper.originalSpeaks(DubAudioStore.frameAt(fromUs), DubAudioStore.frameAt(toUs) + 1)

    /** From here on the dub is played from and added to [archive], which belongs to another film than the one before. */
    @Synchronized
    fun keepIn(archive: DubArchive?) {
        val before = keeper.archive
        if (before != null) {
            restart()
            cast.clear()
            before.close()
        } else if (keeper.isKeeping) {
            // What was dubbed so far may be gone from the timeline already.
            keeper.begin(next, cut = false)
        }
        if (stopped) archive?.close()
        keeper.archive = archive.takeUnless { stopped }
    }

    @Synchronized
    fun tick(playhead: Playhead) {
        if (stopped) return
        held = playhead.held
        val play = DubAudioStore.frameAt(playhead.timeUs)
        if (store.newestFrame != newest) {
            newest = store.newestFrame
            newestSinceMs = nowMs()
        }
        if (playhead.speed != 1f) {
            // The dub cannot be sped up along with the film.
            restart()
            lastPlay = play
            ready = 0L..Long.MAX_VALUE
            isOvertaken = false
            return
        }
        val cameFrom = lastPlay
        val jumped = cameFrom != NONE && abs(play - cameFrom) > JUMP
        lastPlay = play
        if (jumped) {
            // A film that waits can be caught up with; one that plays needs a head start.
            val until = if (held) next else next - CAUGHT_UP
            // What was heard without its dub is likely what one goes back for.
            val isMissed = holes.any { it.gap == DubGap.LATE && play < it.until && it.from < cameFrom && !keeper.covers(it.from) }
            if (coveredFrom == NONE || play < maxOf(coveredFrom, next - KEEP) || play > until || isMissed) restart(keeper.covers(play))
        }
        if (coveredFrom == NONE && keeper.covers(play)) beginKept(play)
        hurry()
        if (stopped) return
        if (scenes.all { it.written }) {
            skipKept()
            takeScene(play, playhead.isAlone)
        }
        if (playhead.isAlone) leaveBehind(play + headStart)
        speak()
        place(playhead.timeUs, playhead.timeUs + if (held) playhead.mixedUs else OUTPUT_BUFFER_US)
        if (next != NONE) keep()
        if (!keeper.load(play)) restart()
        ready = if (!held && gapAt(play) != null) {
            LongRange.EMPTY
        } else {
            playhead.timeUs..minOf(readyUntil(play), play + DubKeeper.AHEAD) * DubAudioStore.FRAME_US
        }
        isOvertaken = !held && playhead.timeUs !in ready && (missingFrom(play + MIXED) ?: Int.MAX_VALUE) < play + MIXED + REACTION
        if (!held) noteUndubbed(play)
    }

    /** The next place at or after [frame] where somebody is heard and the dub is still to come. */
    private fun missingFrom(frame: Int): Int? {
        var missing = store.nextHeard(maxOf(frame, next))
        for (scene in scenes) {
            for (line in scene.lines) {
                if (!line.placed && line.startFrame >= frame) missing = minOf(missing ?: line.startFrame, line.startFrame)
            }
            if (scene.written) continue
            val heard = store.nextHeard(maxOf(frame, scene.lines.lastOrNull()?.endFrame ?: scene.from))
            if (heard != null && heard < scene.to) missing = minOf(missing ?: heard, heard)
        }
        return missing
    }

    /** Tells the log where the film was heard in its own voices, which is what dubbing is to prevent. */
    private fun noteUndubbed(play: Int) {
        val timeUs = play * DubAudioStore.FRAME_US
        if (store.isSpeech(play) && !timeline.speaks(timeUs - NEAR_US, timeUs + NEAR_US)) {
            if (undubbedSince == NONE) undubbedSince = play
            undubbedUntil = play
        } else if (undubbedSince != NONE && abs(play - undubbedUntil) > LEAD_IN) {
            if (undubbedUntil - undubbedSince > LEAD_IN) log("heard without a dub from ${ms(undubbedSince)}ms to ${ms(undubbedUntil)}ms")
            undubbedSince = NONE
        }
    }

    private fun leaveOut(from: Int, until: Int, gap: DubGap, isKept: Boolean = false) {
        holes = holes.filter { it.until > lastPlay - KEEP } + Hole(from, until, gap, toKeep = !isKept)
    }

    /** Hands over what is final, apart from the [holes]. [last]: and nothing follows it. */
    private fun keep(last: Boolean = false) {
        val until = settled()
        for (hole in holes.filter { it.toKeep && it.from < until }.sortedBy { it.from }) {
            keeper.keep(hole.from, last = true)
            keeper.begin(hole.until, cut = false)
            hole.toKeep = false
        }
        keeper.keep(until, last)
    }

    /** The film is where its dub is kept: that covers it from [frame] on. */
    private fun beginKept(frame: Int) {
        coveredFrom = keeper.archive?.stretchStart(frame) ?: frame
        timeline.dubbedFromUs = coveredFrom * DubAudioStore.FRAME_US
        log("the dub from ${ms(coveredFrom)}ms is kept from an earlier viewing")
        next = keeper.missingFrom(frame)
        keeper.begin(next, cut = true)
        show(DubStatus.Speaking)
    }

    /** Moves on over what needs no dub: kept parts, and silence in front of them. */
    private fun skipKept() {
        while (next != NONE) {
            next = keeper.missingFrom(next)
            val kept = keeper.nextKept(next) ?: return
            if (!store.isSilence(next, kept)) return
            next = kept
        }
    }

    /** Up to here the dub is final: every line that could still change it is in place. */
    private fun settled(): Int {
        var until = next
        for (scene in scenes) {
            if (!scene.written) until = minOf(until, scene.lines.lastOrNull()?.startFrame ?: scene.from)
            for (line in scene.lines) if (!line.placed) until = minOf(until, line.startFrame)
        }
        for (line in late) until = minOf(until, DubAudioStore.frameAt(line.startUs) - 1)
        return until
    }

    /** The last frame from which the film can play on without overtaking its dub. */
    private fun readyUntil(play: Int): Int {
        val known = if (coveredFrom != NONE && play >= coveredFrom) maxOf(play, next) else play
        val speech = store.nextSpeech(known)
        // When no more is loaded until the film goes on, there is nothing to wait for but what can be taken now.
        var until = if (loadsNoMore() && (speech ?: store.newestFrame) >= store.newestFrame - LEAD_IN) {
            store.newestFrame
        } else {
            (speech ?: maxOf(known, store.newestFrame)) - SCENE_LEAD
        }
        for (scene in scenes) {
            if (!scene.written) until = minOf(until, scene.lines.lastOrNull()?.let { it.startFrame - lineLead } ?: (scene.from - scene.lead()))
            for (line in scene.lines) if (!line.placed) until = minOf(until, line.startFrame - lineLead)
        }
        return until
    }

    /** Everything ends here; the film goes back to its own voices. */
    @Synchronized
    fun stop() {
        stopped = true
        restart()
        keepIn(null)
        studio.close()
    }

    /** Forget what was prepared (a seek, another source). [kept]: the film goes on where its dub is kept. */
    @Synchronized
    fun restart(kept: Boolean = false) {
        if (coveredFrom != NONE) {
            keep(last = true)
            keeper.leave(kept)
        }
        scenes.forEach { it.drop() }
        scenes.clear()
        late.clear()
        next = NONE
        coveredFrom = NONE
        endsUs = 0L
        ready = LongRange.EMPTY
        isOvertaken = false
        refusedAt = NONE
        holes = emptyList()
    }

    /** Takes the next scene of the film, if it is time for one and it has loaded. */
    private fun takeScene(play: Int, isAlone: Boolean) {
        if (nowMs() < retryAtMs) return
        val from = when {
            isAlone -> maxOf(next, play + headStart)
            next != NONE && (held || next >= play + CAUGHT_UP) -> maxOf(next, play)
            held -> play
            else -> play + headStart
        }
        val speech = store.nextSpeech(from) ?: return
        val start = maxOf(from, speech - LEAD_IN)
        if (start - play > WORK_AHEAD) return
        val kept = keeper.nextKept(from)
        if (kept != null && kept <= start) {
            // Nobody speaks before the part that is kept.
            reach(kept, play)
            next = kept
            return
        }
        val end = sceneEnd(start, start - play, kept) ?: return
        reach(start, play)
        next = end.frame
        log("the scene from ${ms(start)}ms to ${ms(end.frame)}ms, ${ms(start - play)}ms ahead")
        scenes += Scene(start, end.frame, end.inLine).also { it.write() }
    }

    /** The dub goes on at [start]. Whatever is said between [next] and there is left as it is. */
    private fun reach(start: Int, play: Int) {
        val from = if (coveredFrom == NONE) play else next
        // Not from [from] on: nothing is late before somebody speaks, and a single sound is not a voice.
        val voice = (from until start).firstOrNull(store::isSpeech)
        if (!held && voice != null && (voice until start).count(store::isSpeech) >= VOICE) leaveOut(voice, start, DubGap.LATE, isKept = true)
        if (coveredFrom == NONE) {
            coveredFrom = if (held) play else start
            keeper.begin(coveredFrom, cut = false)
            // Unless it starts in the middle of a line, none of the original has to be heard.
            if (held || store.isQuiet(start - QUIET, start + QUIET)) timeline.dubbedFromUs = coveredFrom * DubAudioStore.FRAME_US
        } else if (!keeper.isKeeping || !store.isSilence(next, start)) {
            keep(last = true)
            keeper.begin(start, cut = false)
        }
    }

    private class End(val frame: Int, val inLine: Boolean)

    /** Where a scene from [start] ends: at the longest pause in its second half. Null: wait for more of the film. */
    private fun sceneEnd(start: Int, lead: Int, kept: Int?): End? {
        val limit = store.knownUntil(start, minOf(start + LONGEST_SCENE, store.newestFrame + 1), hole = LEAD_IN)
        if (kept != null && kept <= limit) return End(kept, inLine = false)
        val soon = held || lead < SOON
        val enough = if (held) FIRST_SCENE else if (soon) SHORT_SCENE else LONG_SCENE
        if (limit - start < enough && !(soon && loadsNoMore() && limit - start > LEAD_IN)) return null
        var longest = 0
        var end = limit
        var quiet = 0
        for (frame in start + (limit - start) / 2 until limit) {
            quiet = if (store.isSpeech(frame)) 0 else quiet + 1
            if (quiet >= maxOf(longest, PAUSE)) {
                longest = quiet
                end = frame - quiet / 2
            }
        }
        // In the middle of a line: with time to spare, its end is worth waiting for.
        val canWait = if (held) limit - start < WHOLE_LINE else lead > LINE_LEAD && limit - start < LONGEST_SCENE
        if (longest == 0 && canWait && isComing()) return null
        return End(end, inLine = longest == 0)
    }

    /** The film ends here, or the player has loaded all it wants to. */
    private fun loadsNoMore(): Boolean =
        newest != NONE && nowMs() - newestSinceMs > (if (held) HELD_STALLED_MS else STALLED_MS) && !isComing()

    /**
     * The film goes on without its dub. Whoever says one line after the other from where it is now
     * stays behind it for good, so those before [frame] are left out: they would not be ready in time.
     */
    private fun leaveBehind(frame: Int) {
        for (scene in scenes) for (line in scene.lines) {
            if (line.startFrame < frame && !line.isOver && line.request == null) line.giveUp()
        }
    }

    /** Has the lines spoken that nobody works on yet, the next ones first. */
    private fun speak() {
        var busy = scenes.sumOf { scene -> scene.lines.count { it.request != null } }
        for (scene in scenes) {
            for (line in scene.lines) {
                if (busy >= terms.linesAtOnce) return
                if (line.isOver || line.request != null || nowMs() < line.retryAtMs) continue
                // The last line of a scene that was cut in a line belongs to the next one.
                if (scene.inLine && !scene.written && line === scene.lines.last()) continue
                line.speak()
                busy++
            }
        }
    }

    /** Puts what has been spoken in its place, line after line. */
    private fun place(playUs: Long, mixedUntilUs: Long) {
        val passed = late.filter { it.endUs < playUs - PASSED_US }
        passed.forEach { it.add() }
        late.removeAll(passed)
        while (scenes.isNotEmpty()) {
            val scene = scenes.first()
            for ((index, line) in scene.lines.withIndex()) {
                if (line.placed) continue
                // How much room it has shows in where the following line starts.
                if (!line.isOver || (index == scene.lines.lastIndex && !scene.written)) return
                val take = line.take
                if (take == null) {
                    leaveOut(line.startFrame, line.endFrame, DubGap.LATE)
                } else {
                    place(line.line, take, scene.lines.getOrNull(index + 1)?.line?.startUs, playUs, mixedUntilUs)
                }
                line.placed = true
            }
            if (!scene.written) return
            scenes.removeAt(0)
        }
    }

    private fun place(line: DubLine, take: DubTake, followingUs: Long?, playUs: Long, mixedUntilUs: Long) {
        // Not over the end of the line before, as long as that is hardly noticed.
        val latestUs = line.startUs + MAX_DELAY_US
        var startUs = maxOf(line.startUs, minOf(endsUs, latestUs))
        val isLate = mixedUntilUs > maxOf(startUs, playUs)
        // Just as little later it can still be heard from its beginning.
        if (isLate && mixedUntilUs <= latestUs) startUs = mixedUntilUs
        val freeUntilUs = minOf(followingUs ?: Long.MAX_VALUE, line.endUs + MAX_OVER_US)
        val samples = take.fit(maxOf(freeUntilUs, line.endUs) - startUs)
        val frame = DubAudioStore.frameAt(line.startUs)
        store.speechLevel(frame, DubAudioStore.frameAt(line.endUs) + 1)?.let {
            originalLevel = if (originalLevel == 0f) it else originalLevel + (it - originalLevel) * LEVEL_CHANGE
        }
        val gain = if (originalLevel > 0f && take.level > 0f) (originalLevel / take.level).coerceIn(MIN_GAIN, MAX_GAIN) else 1f
        val placed = Placed(startUs, samples, gain)
        endsUs = placed.endUs
        if (isLate && startUs < mixedUntilUs && placed.endUs > playUs - PASSED_US) {
            log("the line at ${startUs / 1_000}ms is ${(mixedUntilUs - startUs) / 1_000}ms late")
            late += placed
            headStart = (headStart + DubAudioStore.frameAt(mixedUntilUs - startUs) + MARGIN).coerceAtMost(LONGEST_START)
            leaveOut(frame, DubAudioStore.frameAt(line.endUs) + 1, DubGap.LATE, isKept = true)
            return
        }
        placed.add()
        show(DubStatus.Speaking)
    }

    private inner class Placed(val startUs: Long, val samples: ShortArray, val gain: Float) {
        val endUs = startUs + samples.size * 1_000_000L / DubTimeline.RATE

        fun add() = timeline.add(DubTimeline.sampleAt(startUs), samples, samples.size, gain)
    }

    /** Requests that get no answer are made again. */
    private fun hurry() {
        val now = nowMs()
        for (scene in scenes.toList()) {
            scene.hurry()
            for (line in scene.lines) if (line.request != null && now - line.askedAtMs > terms.lineTimeoutMs) line.failed(DubFailure.CONNECTION)
        }
    }

    /**
     * How long one of the two services has been of no use. Each has its own: as long as scenes are
     * written, nobody would notice that not one of their lines is spoken.
     */
    private class Trouble {
        var failures = 0
        var sinceMs = 0L
        var lastMs = 0L

        fun over() {
            failures = 0
        }
    }

    /** [retryMs]: how long the service asks to be left alone. */
    private fun fail(trouble: Trouble, failure: DubFailure, retryMs: Long = 0L) {
        val now = nowMs()
        // Long ago: where nobody speaks for a while, nothing is asked for.
        if (now - trouble.lastMs > FORGET_MS) trouble.over()
        if (trouble.failures++ == 0) trouble.sinceMs = now
        trouble.lastMs = now + retryMs
        // As long as the film has its dub, it can go on trying.
        val isLong = trouble.failures >= MIN_FAILURES && now - trouble.sinceMs > GIVE_UP_MS &&
            !isReady(lastPlay * DubAudioStore.FRAME_US)
        // Used up for the day rather than for this minute.
        if (!failure.isFinal && retryMs <= LONGEST_WAIT_MS && !isLong) return
        log("given up: $failure")
        stopped = true
        restart()
        show(DubStatus.Failed(failure))
    }

    private fun show(new: DubStatus) {
        if (new == status) return
        status = new
        onStatus(new)
    }

    private fun ms(frames: Int): Long = frames * DubAudioStore.FRAME_US / 1_000

    private inner class Scene(val from: Int, to: Int, val inLine: Boolean) {
        val lines = ArrayList<Line>()
        var to = to
            private set
        var written = false
        private var movedAtMs = nowMs()
        private var isRepeated = false
        private val writers = ArrayList<Writer>()
        private var request: DubScene? = null
        private var dropped = false

        fun write() {
            var soundFrom = from
            while (soundFrom > from - CONTEXT && store.has(soundFrom - 1)) soundFrom--
            val sound = ByteArray((to - soundFrom) * DubAudioStore.FRAME_BYTES)
            for (frame in soundFrom until to) store.read(frame, sound, (frame - soundFrom) * DubAudioStore.FRAME_BYTES)
            val soundFromUs = soundFrom * DubAudioStore.FRAME_US
            val fromUs = from * DubAudioStore.FRAME_US
            request = DubScene(
                sound = sound,
                soundFromUs = soundFromUs,
                fromUs = fromUs,
                before = before.filter { it.startUs in soundFromUs until fromUs },
                cast = cast.latest(CAST),
                voices = BooleanArray(to - soundFrom) { store.isSpeech(soundFrom + it) },
            )
            ask()
        }

        private fun ask() {
            val writer = Writer()
            writers += writer
            writer.request = studio.write(checkNotNull(request), writer)
        }

        /**
         * Nearly every answer starts after 3 s, but now and then one takes 10 s or never comes. A
         * second request is there sooner, and the first of the two to answer is the one that counts.
         */
        fun hurry() {
            if (written) return
            val waited = nowMs() - movedAtMs
            if (waited > if (lines.isEmpty()) terms.sceneTimeoutMs else BROKEN_OFF_MS) {
                lost(DubFailure.CONNECTION, 0L)
            } else if (lines.isEmpty() && !isRepeated && waited > terms.repeatAfterMs) {
                log("nothing yet for the scene from ${ms(from)}ms, asking once more")
                isRepeated = true
                ask()
            }
        }

        /** How far ahead of the film it has to be to have its first lines in time, now that it is being written. */
        fun lead(): Int = maxOf(lineLead, SCENE_LEAD - ((nowMs() - movedAtMs) * 1_000 / DubAudioStore.FRAME_US).toInt())

        fun drop() {
            dropped = true
            writers.forEach { it.request?.close() }
            lines.forEach { it.request?.close() }
        }

        private inner class Writer : DubStudio.Writer {
            var request: Closeable? = null

            override fun onLine(line: DubLine) = synchronized(this@DubLoop) {
                if (isTheOne()) add(line)
            }

            override fun onWritten() = synchronized(this@DubLoop) {
                if (isTheOne()) allWritten()
            }

            override fun onLost(failure: DubFailure, retryMs: Long) = synchronized(this@DubLoop) {
                if (dropped || written || this !in writers) return
                if (writers.size == 1 || failure.isFinal) return lost(failure, retryMs)
                writers -= this
            }

            /** Whoever answers first writes the scene. */
            private fun isTheOne(): Boolean {
                if (dropped || written || this !in writers) return false
                writers.filter { it !== this }.forEach { it.request?.close() }
                writers.retainAll { it === this }
                return true
            }
        }

        private fun add(line: DubLine) {
            movedAtMs = nowMs()
            lines += Line(line, cast.actorFor(line))
            log("${line.startUs / 1_000}-${line.endUs / 1_000}ms ${line.speaker} (${line.voice}, ${line.delivery}), ${lines.last().actor}: ${line.text}")
        }

        private fun allWritten() {
            // Cut in the middle of its last line: that one goes to the next scene as a whole.
            val last = lines.lastOrNull()
            if (inLine && lines.size > 1 && last != null && last.line.endUs > to * DubAudioStore.FRAME_US - CUT_REACH_US) {
                lines.remove(last)
                last.request?.close()
                end(maxOf(last.startFrame - LINE_IN, from + 1))
            }
            writing.over()
            finished()
        }

        private fun lost(failure: DubFailure, retryMs: Long) {
            writers.forEach { it.request?.close() }
            if (failure == DubFailure.REFUSED) {
                val again = refusedAt != NONE && abs(from - refusedAt) < LONG_SCENE
                refusedAt = if (again || lines.isNotEmpty()) NONE else from
                if (again) {
                    // The film goes on as it is here, and the dub after it.
                    log("no lines for the scene from ${ms(from)}ms to ${ms(to)}ms")
                    leaveOut(from, to, DubGap.REFUSED)
                    return finished()
                }
            }
            // The lines there are stay; the rest of the scene is taken again.
            val last = lines.lastOrNull()
            if (last == null) {
                scenes.remove(this)
                end(from)
            } else {
                end(DubAudioStore.frameAt(last.line.endUs).coerceIn(from + 1, to))
                finished()
            }
            if (failure == DubFailure.REFUSED) return
            retryAtMs = nowMs() + maxOf(retryMs, minOf(MAX_RETRY_MS, FIRST_RETRY_MS shl writing.failures.coerceAtMost(4)))
            fail(writing, failure, retryMs)
        }

        private fun end(frame: Int) {
            if (next == to) next = frame
            to = frame
        }

        private fun finished() {
            written = true
            for (line in lines) before.addLast(line.line)
            while (before.size > CAST) before.removeFirst()
        }
    }

    private inner class Line(val line: DubLine, val actor: String) {
        val startFrame = DubAudioStore.frameAt(line.startUs)
        val endFrame = DubAudioStore.frameAt(line.endUs) + 1
        var take: DubTake? = null
        var request: Closeable? = null
        var askedAtMs = 0L
        var retryAtMs = 0L
        var placed = false
        private var tries = 0

        /** Spoken, or nobody could say it and the original stays. */
        val isOver: Boolean get() = take != null || tries >= MAX_TRIES && request == null

        /** Nobody is to say it (any more). */
        fun giveUp() {
            tries = MAX_TRIES
        }

        fun speak() {
            tries++
            askedAtMs = nowMs()
            val current = tries
            request = studio.speak(line, actor, { samples -> spoken(DubTake(samples), current) }, { answer(current) { failed(it) } })
        }

        private fun spoken(new: DubTake, attempt: Int) = answer(attempt) {
            if (terms.saysWhatIsWritten || new.says(line.text)) {
                request = null
                take = new
                speaking.over()
            } else {
                log("the line at ${line.startUs / 1_000}ms was not read out as written")
                failed(null)
            }
        }

        private fun answer(attempt: Int, use: () -> Unit) = synchronized(this@DubLoop) {
            if (request != null && attempt == tries && !stopped) use()
        }

        /** [failure]: null when only this line went wrong. */
        fun failed(failure: DubFailure?) {
            request?.close()
            request = null
            retryAtMs = nowMs() + FIRST_RETRY_MS * tries
            fail(speaking, failure ?: DubFailure.CONNECTION)
        }
    }

    companion object {
        private const val NONE = DubAudioStore.NONE

        // In frames of 32 ms.
        /** A scene this far ahead has its first lines in time (they take about 5 s). */
        private const val SCENE_LEAD = 219 // 7 s
        /** With this much time left a scene is taken, whether somebody is speaking or not. */
        private const val LINE_LEAD = 313 // 10 s
        /** A channel that waits has to load more than this anyway before it can start. */
        private const val WHOLE_LINE = 375 // 12 s
        /** How far ahead of the film scenes are taken. What is dubbed and never watched is paid for too. */
        private const val WORK_AHEAD = 1_562 // 50 s
        /** The longest head start: enough for a slow device, and it still gets some way ahead of the film. */
        private const val LONGEST_START = 938 // 30 s
        /** Added to how late a line was, as the next one may take longer. */
        private const val MARGIN = 47 // 1.5 s
        private const val LONGEST_SCENE = 780 // 25 s
        /** Taken when there is time enough: worth a request, and the dub gets further ahead. */
        private const val LONG_SCENE = 375 // 12 s
        /** Taken when the film gets there [SOON] or waits for it, and has not loaded more. */
        private const val SHORT_SCENE = 188 // 6 s
        private const val FIRST_SCENE = 250 // 8 s
        private const val SOON = 625 // 20 s
        private const val CAUGHT_UP = 94 // 3 s
        /** How much of what was dubbed is still in the timeline, counted back from [next]. */
        private const val KEEP = 2_812 // 90 s
        private const val JUMP = 94 // 3 s
        private const val LEAD_IN = 16 // 0.5 s
        /** Less than this is not somebody who speaks. */
        private const val VOICE = 12 // 0.4 s
        private const val LINE_IN = 3
        private const val QUIET = 6
        /** [OUTPUT_BUFFER_US], and the time it takes to stop the film. */
        private const val MIXED = 22
        private const val REACTION = 12
        private const val PAUSE = 8 // 0.25 s
        /** The sound before a scene that is sent along, to recognise the voices by. */
        private const val CONTEXT = 188 // 6 s

        /** As many people, and lines, as the next scene is told about. */
        private const val CAST = 12
        private const val MAX_TRIES = 4

        private const val CUT_REACH_US = 600_000L
        private const val MAX_DELAY_US = 600_000L
        /** A line may run on for this long when nobody else speaks. */
        private const val MAX_OVER_US = 700_000L
        /** The sound is mixed this long before it is heard. */
        const val OUTPUT_BUFFER_US = 700_000L
        private const val PASSED_US = 500_000L
        /** The original is only heard where the dub is further away than this, see [DubMixer]. */
        private const val NEAR_US = 2_500_000L

        private const val BROKEN_OFF_MS = 6_000L
        private const val STALLED_MS = 2_000L
        private const val HELD_STALLED_MS = 700L
        private const val FIRST_RETRY_MS = 500L
        private const val MAX_RETRY_MS = 8_000L
        private const val LONGEST_WAIT_MS = 90_000L
        private const val GIVE_UP_MS = 45_000L
        private const val MIN_FAILURES = 4
        private const val FORGET_MS = 30_000L

        private const val LEVEL_CHANGE = 0.5f
        /** The voices speak loudly, and film dialogue is often mixed 15 dB below that. */
        private const val MIN_GAIN = 0.08f
        private const val MAX_GAIN = 3f
    }
}
