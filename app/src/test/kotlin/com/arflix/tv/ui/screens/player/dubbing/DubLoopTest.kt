package com.arflix.tv.ui.screens.player.dubbing

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Runs the loop against a stand-in for the studio that takes as long as the real one was measured
 * to: the first line of a scene after 3 s, the others 0.3 s apart, and 1.3 s to speak each.
 */
class DubLoopTest {
    private var now = 0L
    private var store = newStore()
    private var timeline = DubTimeline()
    private val studio = Studio()
    private val statuses = ArrayList<DubStatus>()
    private var isBroadcast = false
    private var loop = newLoop()

    private fun newStore() = DubAudioStore(8_000, ByteBuffer.allocate(8_000 * DubAudioStore.FRAME_BYTES).order(ByteOrder.LITTLE_ENDIAN))

    private fun newLoop() = DubLoop(store, timeline, { now }, studio, { statuses.add(it) }, { if (System.getenv("DUBLOG") != null) println("$now play ${playMs.toLong()}: $it") }, { isBroadcast })

    @get:Rule val folder = TemporaryFolder()
    @get:Rule val timeout: Timeout = Timeout.seconds(20)
    private val writer = Executors.newSingleThreadExecutor()
    private val shelf by lazy { DubShelf(folder.root, freeBytes = { Long.MAX_VALUE / 2 }, writer = writer, log = {}) }
    private var archive: DubArchive? = null

    @After
    fun tearDown() {
        loop.stop()
        writer.submit {}.get()
        writer.shutdownNow()
    }

    /** The film is opened (again) at [atSec], and its dub is kept. */
    private fun watch(atSec: Double, film: String = "film") {
        loop.stop()
        studio.scenes.clear()
        studio.spoken.clear()
        studio.todo.clear()
        store = newStore()
        timeline = DubTimeline()
        loop = newLoop()
        archive = shelf.open(film, "track").also(loop::keepIn)
        playMs = atSec * 1_000
    }

    /** Like the player: what is kept is not read from the film again, apart from the edges. */
    private fun unkeptFilm(untilSec: Int, vararg speech: ClosedFloatingPointRange<Double>) {
        for (frame in 0 until untilSec * 1_000 / 32) {
            if (archive!!.covers(maxOf(0, frame - 188), frame + 94)) continue
            val sec = frame * 0.032
            val speaks = speech.any { sec in it }
            store.put(frame, FloatArray(512) { if (speaks) 0.25f else 0f }, if (speaks) 0.9f else 0.02f)
        }
    }

    private fun loudest(fromSec: Double, toSec: Double): Float {
        val heard = FloatArray(((toSec - fromSec) * DubTimeline.RATE).toInt())
        timeline.read(fromSec * DubTimeline.RATE, 1.0, heard.size, heard)
        return heard.max()
    }

    private fun keptSec(sec: Double) = archive!!.covers((sec / 0.032).toInt())

    private var playMs = 0.0
    private var playing = true

    /** Hears a line wherever the sound is loud, at most [longest] seconds of it at once. */
    private inner class Studio : DubStudio {
        override var terms = DubTerms()
        val scenes = ArrayList<DubScene>()
        /** Every line that was asked for, and who was to say it. */
        val spoken = ArrayList<Pair<DubLine, String>>()
        val todo = ArrayList<Triple<Long, () -> Boolean, () -> Unit>>()
        var longest = 4.0
        var refuse: DubFailure? = null
        var retryMs = 0L
        /** The connection breaks after this many lines of a scene. */
        var breaksAfter = Int.MAX_VALUE
        var silent = false
        /** How long a scene takes until its first line; null: it is never answered. */
        var writeMs = { _: DubScene -> 3_000L as Long? }
        /** The model will not write these scenes. */
        var refuses = { _: DubScene -> false }
        var speakMs = { _: DubLine -> 1_300L }
        /** What comes back for a line: seconds of speech, or 0 when it is refused. */
        var says = { line: DubLine -> (line.endUs - line.startUs) / 1e6 }
        var speaker = { _: Double -> "Ann" }

        override fun write(scene: DubScene, writer: DubStudio.Writer): Closeable {
            scenes += scene
            var closed = false
            fun later(ms: Long, action: () -> Unit) = todo.add(Triple(now + ms, { closed }, action))
            val firstMs = writeMs(scene)
            if (silent || firstMs == null) return Closeable { closed = true }
            if (refuses(scene)) later(firstMs) { writer.onLost(DubFailure.REFUSED, 0L) } else refuse?.let { later(400) { writer.onLost(it, retryMs) } } ?: run {
                val lines = linesOf(scene)
                lines.take(breaksAfter).forEachIndexed { i, line -> later(firstMs + i * 300) { writer.onLine(line) } }
                val end = firstMs + minOf(lines.size, breaksAfter) * 300
                if (breaksAfter < lines.size) later(end) { writer.onLost(DubFailure.CONNECTION, 0L) } else later(end) { writer.onWritten() }
            }
            return Closeable { closed = true }
        }

        private fun linesOf(scene: DubScene): List<DubLine> {
            val sound = ByteBuffer.wrap(scene.sound).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val loud = (0 until sound.limit() / 512).map { sound.get(it * 512).toInt() != 0 }
            val lines = ArrayList<DubLine>()
            var from = -1
            for (i in 0..loud.size) {
                val speaks = i < loud.size && loud[i]
                if (from >= 0 && (!speaks || (i - from) * 0.032 >= longest)) {
                    val startUs = scene.soundFromUs + from * 32_000L
                    val endUs = scene.soundFromUs + i * 32_000L
                    if (endUs > scene.fromUs + 200_000) {
                        val letters = ((endUs - startUs) / 1e6 * 10).toInt().coerceAtLeast(1)
                        lines += DubLine(maxOf(startUs, scene.fromUs), endUs, speaker(startUs / 1e6), DubVoice.WOMAN, "calm", "x".repeat(letters))
                    }
                    from = -1
                }
                if (speaks && from < 0) from = i
            }
            return lines
        }

        override fun speak(line: DubLine, actor: String, onSpoken: (ShortArray) -> Unit, onLost: (DubFailure) -> Unit): Closeable {
            spoken += line to actor
            var closed = false
            todo.add(
                Triple(now + speakMs(line), { closed }) {
                    val seconds = says(line)
                    if (seconds == 0.0) onLost(DubFailure.CONNECTION) else {
                        val edge = 4_800
                        val length = (seconds * DubTimeline.RATE).toInt()
                        onSpoken(ShortArray(length + 2 * edge) { if (it in edge until edge + length) 8_000 else 0 })
                    }
                },
            )
            return Closeable { closed = true }
        }

        fun run() {
            while (true) {
                val due = todo.filter { it.first <= now }.minByOrNull { it.first } ?: return
                todo.remove(due)
                if (!due.second()) due.third()
            }
        }
    }

    /** Film audio where somebody speaks in the given seconds. */
    private fun film(untilSec: Int, vararg speech: ClosedFloatingPointRange<Double>, fromSec: Int = 0, loudness: Float = 0.25f) {
        for (frame in fromSec * 1_000 / 32 until untilSec * 1_000 / 32) {
            val sec = frame * 0.032
            val speaks = speech.any { sec in it }
            store.put(frame, FloatArray(512) { if (speaks) loudness else 0f }, if (speaks) 0.9f else 0.02f)
        }
    }

    /** The film stands still until the loop says it can go on; returns how long that took. */
    private fun waitUntilReady(): Int {
        val since = now
        while (!loop.isReady((playMs * 1_000).toLong())) {
            check(now - since < 60_000) { "never ready" }
            now += 32
            studio.run()
            loop.tick(Playhead((playMs * 1_000).toLong(), held = true))
        }
        return (now - since).toInt()
    }

    private fun run(seconds: Int, speed: Float = 1f) {
        repeat(seconds * 1_000 / 32) {
            now += 32
            if (playing) playMs += 32 * speed
            studio.run()
            loop.tick(Playhead((playMs * 1_000).toLong(), speed))
        }
    }

    /** Like [run] for so many seconds of film, which stops where the player would stop it. Returns how long it stood still. */
    private fun play(seconds: Int): Int {
        val untilMs = playMs + seconds * 1_000
        var stoodMs = 0
        while (playMs < untilMs) {
            now += 32
            studio.run()
            val timeUs = (playMs * 1_000).toLong()
            if (gate.stopsFilm && gate.holds(timeUs, couldStart = true)) {
                stoodMs += 32
                loop.tick(Playhead(timeUs, held = true, mixedUs = DubLoop.OUTPUT_BUFFER_US))
            } else {
                playMs += 32
                val passed = lines.map { (it.start + it.endInclusive) / 2 }.find { it * 1_000 in playMs - 32..playMs }
                if (passed != null && store.isSpeech((passed / 0.032).toInt()) && !speaksAt(passed)) {
                    missed += passed
                    assertTrue("nothing is said about $passed", gate.gaveUp || loop.gapAt(timeUs) != null || statuses.last() is DubStatus.Failed)
                }
                loop.tick(Playhead(timeUs, isAlone = gate.gaveUp))
                if (loop.isOvertaken) gate.interrupt() else if (loop.isReady(timeUs)) gate.onDubbed()
            }
        }
        return stoodMs
    }

    /** How a live channel went: when it was first heard, and how long it stood still after that. */
    private class Watched(val firstMs: Long, val stoodMs: Int, val behindMs: Int)

    /**
     * Watches a live channel for [seconds]. Of it there is only what has been broadcast: [burstSec] of
     * it when it is tuned in, and then another [chunkSec] each time they are complete. Everybody
     * speaks for [lineSec] with half a second between them.
     */
    private fun watchLive(seconds: Int, chunkSec: Int, burstSec: Int, lineSec: Double): Watched {
        gate.arm()
        var loaded = 0
        var firstMs = 0L
        var stoodMs = 0
        var stands = true
        while (now < seconds * 1_000) {
            now += 32
            val broadcastMs = (now / 1_000 / chunkSec * chunkSec + burstSec) * 1_000
            while ((loaded + 1) * 32 <= broadcastMs) {
                val speaks = loaded * 0.032 % (lineSec + 0.5) < lineSec
                store.put(loaded++, FloatArray(512) { if (speaks) 0.25f else 0f }, if (speaks) 0.9f else 0.02f)
            }
            studio.run()
            val timeUs = (playMs * 1_000).toLong()
            val couldStart = loaded * 32 - playMs >= LIVE_LEAD_MS
            if (gate.stopsFilm) stands = true
            if (stands) stands = gate.holds(timeUs, couldStart) || !couldStart
            if (stands) {
                if (firstMs != 0L) stoodMs += 32
                loop.tick(Playhead(timeUs, held = gate.isHolding, mixedUs = if (gate.stopsFilm) DubLoop.OUTPUT_BUFFER_US else 0L))
                continue
            }
            if (firstMs == 0L) firstMs = now
            playMs += 32
            loop.tick(Playhead(timeUs, isAlone = gate.gaveUp))
            if (loop.isOvertaken) gate.interrupt() else if (loop.isReady(timeUs)) gate.onDubbed()
            if (store.isSpeech(DubAudioStore.frameAt(timeUs)) && !timeline.speaks(timeUs - 1_500_000, timeUs + 1_500_000)) missed += playMs / 1_000
        }
        return Watched(firstMs, stoodMs, (loaded * 32 - playMs).toInt())
    }

    private val gate = DubGate({ now }) { loop.isReady(it) }

    /** Those of [lines] that had no dub when the film in [play] got there. */
    private val missed = ArrayList<Double>()

    private fun speaksAt(sec: Double) = timeline.speaks((sec * 1_000_000).toLong(), (sec * 1_000_000).toLong() + 10_000)

    @Test
    fun `what there is of a channel that broke off is dubbed to the end`() {
        isBroadcast = true
        film(34, 1.0..10.0, 10.5..19.0, 19.5..28.0, 28.5..34.0)
        waitUntilReady()
        run(10)
        assertFalse("the rest of the scene is still to come", speaksAt(31.0))
        isBroadcast = false
        run(12)
        assertTrue(speaksAt(31.0))
        assertTrue(speaksAt(33.0))
    }

    @Test
    fun `a live channel is heard in the dub from its beginning, some way behind what is broadcast`() {
        // Raw MPEG-TS that comes as it is broadcast, and HLS with short and with long pieces.
        isBroadcast = true
        for ((chunkSec, burstSec) in listOf(1 to 2, 2 to 6, 6 to 18, 10 to 30)) for (lineSec in listOf(2.5, 4.0, 9.0)) {
            now = 0L
            playMs = 0.0
            missed.clear()
            loop.stop()
            store = newStore()
            timeline = DubTimeline()
            studio.todo.clear()
            studio.scenes.clear()
            loop = newLoop()
            val channel = watchLive(300, chunkSec, burstSec, lineSec)
            val cuts = studio.scenes.count { it.voices.last() }
            val name = "$chunkSec s at a time, lines of $lineSec s: first after ${channel.firstMs} ms, stood still for ${channel.stoodMs} ms, ${channel.behindMs} ms behind, missed $missed, $cuts of ${studio.scenes.size} scenes end in a line"
            println(name)
            assertTrue(name, channel.firstMs < 22_000)
            assertTrue(name, channel.stoodMs < 15_000)
            assertTrue(name, missed.isEmpty())
            if (lineSec < 5) assertTrue(name, cuts <= 1)
        }
    }

    /** One line follows another without a pause, so there is a voice within a quarter of a second of any place. */
    private fun assertNoHole(fromSec: Double, toSec: Double) {
        var second = fromSec
        while (second < toSec) {
            assertTrue("no dub at $second", timeline.speaks((second * 1e6).toLong() - 250_000, (second * 1e6).toLong() + 250_000))
            second += 0.25
        }
    }

    @Test
    fun `lines land where they are spoken`() {
        film(60, 10.0..13.0, 16.0..18.0, 20.0..26.0)
        run(12)
        for (second in listOf(10.2, 12.8, 16.2, 17.8, 20.2, 25.8)) assertTrue("$second", speaksAt(second))
        for (second in listOf(9.8, 13.3, 15.8, 18.3, 19.8, 26.3)) assertFalse("$second", speaksAt(second))
        assertEquals(DubStatus.Speaking, statuses.last())
    }

    @Test
    fun `the dub is as loud as the voices it replaces`() {
        film(60, 8.0..30.0, loudness = 0.02f)
        run(20)
        assertEquals(0.02f, loudest(20.5, 21.0), 0.002f)
    }

    @Test
    fun `a line that takes too long is spoken faster and does not run into the next`() {
        film(60, 10.0..13.0, 13.5..16.0, 30.0..32.0)
        studio.longest = 10.0
        studio.says = { (it.endUs - it.startUs) / 1e6 * 1.2 }
        run(12)
        assertTrue(speaksAt(13.3))
        assertFalse(speaksAt(17.0))
        assertTrue("both at once", loudest(13.4, 14.0) < 0.35f)
    }

    @Test
    fun `a film that waits starts with its dub`() {
        film(120, 1.0..120.0)
        playMs = 30_000.0
        val waited = waitUntilReady()
        assertTrue("waited $waited", waited in 4_000..6_500)
        assertTrue(timeline.dubbedFromUs in 29_900_000L..30_000_000L)
        repeat(6) {
            run(10)
            assertNoHole(playMs / 1_000 - 9, playMs / 1_000)
        }
    }

    @Test
    fun `it begins with what has loaded when the player loads no more`() {
        film(34, 1.0..34.0)
        playMs = 30_000.0
        assertTrue(waitUntilReady() in 4_000..10_000)
        assertTrue(speaksAt(31.0))
    }

    @Test
    fun `a paused film is not dubbed on and on`() {
        film(240, 1.0..240.0)
        run(20)
        playing = false
        run(60)
        val scenes = studio.scenes.size
        run(60)
        assertEquals(scenes, studio.scenes.size)
        assertTrue(studio.scenes.last().untilUs / 1e6 < 90)
        playing = true
        run(40)
        assertNoHole(playMs / 1_000 - 30, playMs / 1_000)
    }

    @Test
    fun `long stretches without speech are not sent`() {
        film(200, 9.0..13.0, 100.0..104.0)
        run(45)
        assertEquals(1, studio.scenes.size)
        run(60)
        assertEquals(2, studio.scenes.size)
        assertTrue(speaksAt(101.0))
        assertTrue(studio.scenes.last().fromUs > 99_000_000)
    }

    @Test
    fun `scenes end at a pause`() {
        film(200, *lines)
        run(60)
        assertTrue(studio.scenes.size > 2)
        for (scene in studio.scenes) assertTrue("${scene.untilUs}", lines.none { scene.untilUs / 1e6 in it })
    }

    @Test
    fun `where nobody pauses a cut line goes to the next scene as a whole`() {
        // Lines of 3 s with a tenth of a second between them, too short to cut in.
        val dense = (0 until 60).map { 1.0 + it * 3.1..4.0 + it * 3.1 }.toTypedArray()
        film(180, *dense)
        run(100)
        assertTrue(studio.scenes.size > 3)
        val said = studio.spoken.map { it.first }.filter { it.startUs > 12_000_000 }
        for (line in said) assertEquals("at ${line.startUs}", 3.0, (line.endUs - line.startUs) / 1e6, 0.1)
        assertEquals(said.size, said.distinctBy { it.startUs / 1_000_000 }.size)
        assertNoHole(60.0, 100.0)
    }

    @Test
    fun `the next scene hears who spoke before and they keep their voices`() {
        film(200, *lines)
        studio.speaker = { second -> if ((second / 4.5).toInt() % 2 == 0) "Ann" else "Eve" }
        run(70)
        val later = studio.scenes[2]
        assertEquals(6.0, (later.fromUs - later.soundFromUs) / 1e6, 0.1)
        assertTrue(later.before.isNotEmpty())
        assertTrue(later.before.all { it.startUs in later.soundFromUs until later.fromUs })
        assertEquals(setOf("Ann", "Eve"), later.cast.map { it.name }.toSet())
        val actors = studio.spoken.groupBy({ it.first.speaker }, { it.second }).mapValues { it.value.toSet() }
        assertEquals(1, actors.getValue("Ann").size)
        assertEquals(1, actors.getValue("Eve").size)
        assertTrue(actors.getValue("Ann") != actors.getValue("Eve"))
    }

    @Test
    fun `a seek waits only for what is not dubbed yet`() {
        film(240, 1.0..240.0)
        playMs = 10_000.0
        waitUntilReady()
        run(30)
        playMs -= 10_000
        assertTrue(waitUntilReady() < 100)
        run(5)
        playMs += 15_000
        assertTrue(waitUntilReady() < 100)
        playMs = 200_000.0
        assertTrue(waitUntilReady() in 4_000..6_500)
        run(3)
        assertNoHole(200.5, 203.0)
        assertFalse(speaksAt(30.0))
    }

    @Test
    fun `going back is not held up by loading the film again`() {
        film(120, 1.0..120.0)
        playMs = 30_000.0
        waitUntilReady()
        run(20)
        store.clear()
        playMs -= 10_000
        now += 32
        loop.tick(Playhead((playMs * 1_000).toLong(), held = true))
        assertTrue(loop.isReady((playMs * 1_000).toLong()))
    }

    @Test
    fun `nothing to wait for where nobody speaks`() {
        film(60, 25.0..30.0)
        assertTrue(waitUntilReady() < 200)
        run(27)
        assertTrue(speaksAt(26.0))
        // It starts before anybody speaks, so nothing of the original line is left in front of it.
        assertTrue(timeline.dubbedFromUs < 25_000_000L)
    }

    @Test
    fun `a dub is not called late before somebody speaks`() {
        // A film that begins with music, which has a sound in it that could be a voice.
        film(60, 4.0..4.1, 20.0..26.0)
        repeat(26) {
            run(1)
            assertEquals("at ${playMs / 1_000}", null, loop.gapAt((playMs * 1_000).toLong()))
        }
        assertTrue(speaksAt(21.0))
    }

    @Test
    fun `a dub is late from the first voice without it`() {
        film(60, 4.0..30.0)
        run(1)
        assertEquals(null, loop.gapAt(3_500_000L))
        assertEquals(DubGap.LATE, loop.gapAt(4_500_000L))
        run(12)
        assertEquals(null, loop.gapAt((playMs * 1_000).toLong()))
        assertTrue(speaksAt(playMs / 1_000))
    }

    @Test
    fun `a line just before a long silence is waited for`() {
        film(60, 10.0..12.0, 40.0..44.0)
        playMs = 10_000.0
        assertTrue(waitUntilReady() > 3_000)
        assertTrue(speaksAt(10.5))
        assertTrue(speaksAt(11.8))
    }

    @Test
    fun `it waits for the film to load`() {
        film(3, 1.0..3.0)
        run(1)
        assertEquals(0, studio.scenes.size)
        film(60, 1.0..60.0, fromSec = 3)
        run(14)
        assertNoHole(12.0, 20.0)
    }

    @Test
    fun `a film does not wait for a service that refuses`() {
        film(60, 1.0..60.0)
        studio.refuse = DubFailure.KEY
        assertTrue(waitUntilReady() < 1_000)
        assertEquals(1, studio.scenes.size)
        assertEquals(DubStatus.Failed(DubFailure.KEY), statuses.last())
    }

    @Test
    fun `a full minute is waited out and a full day is not`() {
        film(120, 1.0..120.0)
        studio.refuse = DubFailure.QUOTA
        studio.retryMs = 5_000
        run(2)
        studio.refuse = null
        run(3)
        assertEquals(1, studio.scenes.size)
        run(15)
        assertTrue(speaksAt(playMs / 1_000))
        studio.refuse = DubFailure.QUOTA
        studio.retryMs = 40_000_000
        run(30)
        assertEquals(DubStatus.Failed(DubFailure.QUOTA), statuses.last())
    }

    @Test
    fun `without credit it ends at once`() {
        film(120, 1.0..120.0)
        studio.refuse = DubFailure.CREDIT
        run(2)
        assertEquals(DubStatus.Failed(DubFailure.CREDIT), statuses.last())
    }

    @Test
    fun `a scene that breaks off is taken up where it stopped`() {
        film(120, *lines)
        studio.breaksAfter = 2
        play(70)
        val said = studio.spoken.map { it.first }.filter { it.startUs > 12_000_000 }
        assertEquals(said.size, said.distinctBy { it.startUs / 1_000_000 }.size)
        assertEquals(emptyList<Double>(), missed.filter { it > 12 })
    }

    @Test
    fun `a request that hangs is not noticed`() {
        film(200, *lines)
        waitUntilReady()
        play(20)
        var hangs = true
        studio.writeMs = { if (hangs) null.also { hangs = false } else 3_000L }
        assertEquals(0, play(100))
        assertFalse(hangs)
        assertEquals(emptyList<Double>(), missed)
    }

    @Test
    fun `the film waits for slow answers instead of going on without the dub`() {
        film(20, *lines)
        waitUntilReady()
        studio.writeMs = { 11_000L }
        studio.speakMs = { 4_000L }
        var stoodMs = 0
        // Little is loaded ahead, so the scenes are short.
        repeat(120) {
            film(21 + it, *lines, fromSec = 20 + it)
            stoodMs += play(1)
        }
        assertTrue("$stoodMs", stoodMs in 2_000..120_000)
        assertEquals(emptyList<Double>(), missed)
        assertFalse(gate.gaveUp)
    }

    @Test
    fun `where the service is out for long the film waits, goes on and is dubbed again`() {
        film(250, *lines)
        waitUntilReady()
        val backAtMs = now + 50_000
        studio.writeMs = { if (now < backAtMs) null else 3_000L }
        var stoodMs = play(10)
        while (!gate.gaveUp && playMs < 60_000) stoodMs += play(1)
        assertTrue("$stoodMs", stoodMs in 25_000..26_000)
        play(25)
        assertFalse(gate.gaveUp)
        assertTrue("$missed", missed.size in 1..5)
        missed.clear()
        play(60)
        assertEquals(emptyList<Double>(), missed)
        assertEquals(DubStatus.Speaking, statuses.last())
    }

    @Test
    fun `when the service does not come back, that is said once the dub is used up`() {
        film(250, *lines)
        waitUntilReady()
        play(30)
        studio.silent = true
        play(35)
        assertEquals(emptyList<Double>(), missed)
        assertEquals(DubStatus.Speaking, statuses.last())
        assertTrue(play(40) < 26_000)
        assertEquals(DubStatus.Failed(DubFailure.CONNECTION), statuses.last())
    }

    @Test
    fun `a short break in the service costs a wait but no line`() {
        film(250, *lines)
        waitUntilReady()
        play(30)
        val backAtMs = now + 52_000
        studio.writeMs = { if (now < backAtMs) null else 3_000L }
        val stoodMs = play(100)
        assertTrue("$stoodMs", stoodMs in 1_000..25_000)
        assertFalse(gate.gaveUp)
        assertEquals(emptyList<Double>(), missed)
        assertEquals(DubStatus.Speaking, statuses.last())
    }

    @Test
    fun `a scene the model will not write is left in the original, and the dub goes on after it`() {
        film(250, *lines)
        waitUntilReady()
        play(20)
        studio.refuses = { 120_000_000L in it.fromUs until it.untilUs }
        play(130)
        val refused = studio.scenes.filter(studio.refuses)
        assertEquals(2, refused.size)
        assertEquals(DubGap.REFUSED, loop.gapAt(120_000_000L))
        assertTrue("$missed", missed.isNotEmpty() && missed.all { it * 1e6 > refused[0].fromUs && it * 1e6 < refused[0].untilUs })
        assertEquals(DubStatus.Speaking, statuses.last())
        assertFalse(gate.gaveUp)
    }

    @Test
    fun `it ends when scenes are written but nobody can speak them`() {
        film(250, *lines)
        waitUntilReady()
        play(20)
        studio.says = { 0.0 }
        run(30)
        assertEquals(DubStatus.Speaking, statuses.last())
        run(50)
        assertEquals(DubStatus.Failed(DubFailure.CONNECTION), statuses.last())
    }

    @Test
    fun `trouble long ago does not count`() {
        film(250, 10.0..12.0, 100.0..103.0, 110.0..113.0, 200.0..203.0)
        var failing = 5
        studio.says = { if (it.startUs > 50_000_000 && failing-- > 0) 0.0 else (it.endUs - it.startUs) / 1e6 }
        play(220)
        assertEquals(DubStatus.Speaking, statuses.last())
        assertTrue(speaksAt(201.0))
    }

    /** The film with [aheadSec] of it loaded ahead. Returns how often it had to stop. */
    private fun stopsWith(aheadSec: Int, talk: Array<ClosedFloatingPointRange<Double>>): Int {
        lines = talk
        watch(0.0, film = "${talk.size} lines, $aheadSec s")
        gate.release()
        missed.clear()
        film(aheadSec, *talk)
        waitUntilReady()
        val stops = (1..150).count {
            film(aheadSec + it, *talk, fromSec = aheadSec + it - 1)
            play(1) > 0
        }
        assertEquals("with $aheadSec s", emptyList<Double>(), missed)
        if (System.getenv("DUBLOG") != null) println("AHEAD $aheadSec: $stops")
        return stops
    }

    @Test
    fun `sixteen seconds loaded ahead are enough to play without a stop`() {
        val quickTalk = (0 until 90).map { 2.0 + it * 2.0..3.6 + it * 2.0 }.toTypedArray()
        for (talk in listOf(lines, quickTalk)) for (ahead in listOf(16, 20, 30, 50)) {
            assertEquals("with $ahead s", 0, stopsWith(ahead, talk))
        }
        // With very little it goes on as well, but nobody would want to watch it: see DubPace.
        assertTrue(stopsWith(8, lines) > 10)
    }

    @Test
    fun `a word right at the end of the film does not stop it`() {
        film(60, 10.0..12.0, 59.7..60.0)
        play(12)
        assertTrue(play(47) < 1_500)
    }

    @Test
    fun `without an answer it asks again`() {
        film(120, 1.0..120.0)
        studio.silent = true
        run(5)
        studio.silent = false
        run(35)
        assertNoHole(34.0, 40.0)
    }

    @Test
    fun `a line that nobody will say is left out and the others stay`() {
        film(120, *lines)
        studio.says = { if (it.startUs / 1_000_000 == 24L) 0.0 else (it.endUs - it.startUs) / 1e6 }
        run(40)
        assertEquals(4, studio.spoken.count { it.first.startUs / 1_000_000 == 24L })
        assertFalse(speaksAt(26.0))
        assertTrue(speaksAt(21.0))
        assertTrue(speaksAt(30.5))
        assertEquals(DubStatus.Speaking, statuses.last())
    }

    @Test
    fun `a line that was not read out whole is said again`() {
        film(120, *lines)
        var first = true
        studio.says = { line -> if (line.startUs / 1_000_000 == 24L && first) 0.4.also { first = false } else (line.endUs - line.startUs) / 1e6 }
        run(40)
        assertTrue(speaksAt(24.6))
        assertTrue(speaksAt(27.0))
    }

    @Test
    fun `a line that comes too late is not heard from its middle, but kept`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        // From 11 s to 14 s; said at the third try, when the film is in the middle of it.
        val isSlow = { line: DubLine -> line.startUs in 10_500_000..11_500_000 }
        var tries = 0
        studio.speakMs = { if (isSlow(it)) 4_000L else 1_300L }
        studio.says = { if (isSlow(it) && ++tries < 3) 0.0 else (it.endUs - it.startUs) / 1e6 }
        waitUntilReady()
        while (playMs < 13_000) {
            run(1)
            if (playMs < 13_900) assertFalse("at $playMs", speaksAt(13.9))
        }
        assertEquals(3, tries)
        run(5)
        assertTrue(speaksAt(13.0))
        run(20)
        assertTrue(keptSec(12.5))
    }

    /** From now on lines are spoken on this device: [atOnce] at a time, with [work] seconds for each second of speech altogether. */
    private fun speakHere(atOnce: Int, work: Double, opensMs: Long) {
        studio.terms = DubTerms(linesAtOnce = atOnce + 1, lineTimeoutMs = 60_000, sceneTimeoutMs = 60_000, repeatAfterMs = Long.MAX_VALUE, maxWaitMs = 15_000, lineLeadMs = 5_000)
        gate.maxWaitMs = 15_000
        val freeAt = LongArray(atOnce) { now + opensMs }
        studio.speakMs = { line ->
            val worker = freeAt.indices.minBy { freeAt[it] }
            freeAt[worker] = maxOf(now, freeAt[worker]) + ((line.endUs - line.startUs) / 1_000 * work * atOnce).toLong()
            freeAt[worker] - now
        }
    }

    /** Opens the voice, waits as long as the film does and plays [seconds] of non-stop talk. True: given up as too slow. */
    private fun watchHere(atOnce: Int, work: Double, seconds: Int = 200): Boolean {
        lines = (0 until 70).map { 2.0 + it * 3.3..5.0 + it * 3.3 }.toTypedArray()
        speakHere(atOnce, work, opensMs = 20_000L)
        watch(0.0, film = "$atOnce lines at once, $work")
        missed.clear()
        film(240, *lines)
        gate.arm()
        while (gate.holds(0L, couldStart = true)) {
            now += 32
            studio.run()
            loop.tick(Playhead(0L, held = true))
        }
        assertTrue(gate.gaveUp)
        val pace = DubPace { now }
        return (1..seconds).any {
            play(1)
            pace.isLateFor(60_000L, late = gate.gaveUp)
        }
    }

    @Test
    fun `a device that just keeps up catches up with the film after a slow start`() {
        assertFalse(watchHere(atOnce = 1, work = 1.0))
        assertFalse(gate.gaveUp)
        assertTrue("$missed", missed.all { it < 20 })
        // Three lines at once are three times as long under way, and it takes a while to find that out.
        assertFalse(watchHere(atOnce = 3, work = 1.0))
        assertFalse(gate.gaveUp)
        assertTrue("$missed", missed.all { it < 60 })
    }

    @Test
    fun `a device that never gets ahead of the film is given up`() {
        assertTrue(watchHere(atOnce = 3, work = 2.2))
        assertTrue("$playMs", playMs in 55_000.0..70_000.0)
    }

    @Test
    fun `no dub at another speed`() {
        film(120, 1.0..120.0)
        run(20)
        run(10, speed = 1.5f)
        assertFalse(speaksAt(playMs / 1_000))
        val scenes = studio.scenes.size
        run(5, speed = 1.5f)
        assertEquals(scenes, studio.scenes.size)
    }

    /** Lines of 3 s with pauses of 1.5 s. */
    private var lines = (0 until 50).map { 2.0 + it * 4.5..5.0 + it * 4.5 }.toTypedArray()

    private fun assertDubbedOnce(fromSec: Double, toSec: Double) {
        for (line in lines) {
            val middle = (line.start + line.endInclusive) / 2
            if (middle > fromSec && middle + 0.5 < toSec) {
                assertTrue("no dub at $middle", speaksAt(middle))
                // The very first line may be louder, until the voices are measured.
                if (middle > 12) assertTrue("twice at $middle", loudest(middle - 0.5, middle + 0.5) < 0.35f)
            }
        }
    }

    @Test
    fun `watched again it plays the same without a connection`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(100)
        assertDubbedOnce(60.0, 100.0)

        watch(0.0)
        assertTrue(waitUntilReady() < 100)
        run(20)
        assertDubbedOnce(0.0, 20.0)
        run(70)
        assertDubbedOnce(60.0, 90.0)
        assertFalse(speaksAt(lines[15].endInclusive + 0.9))
        assertEquals(0, studio.scenes.size)
        assertEquals(DubStatus.Speaking, statuses.last())
        assertTrue(loop.originalSpeaks(lines[18].start.toLong() * 1_000_000 + 1_000_000, lines[18].start.toLong() * 1_000_000 + 1_100_000))
        assertFalse(loop.originalSpeaks(((lines[18].endInclusive + 0.5) * 1_000_000).toLong(), ((lines[18].endInclusive + 0.6) * 1_000_000).toLong()))
    }

    @Test
    fun `what had no dub is tried again the next time`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        play(5)
        // One scene is refused, and later on nobody will say one line.
        studio.refuses = { 80_000_000L in it.fromUs until it.untilUs }
        studio.says = { if (it.startUs / 1_000_000 == 119L) 0.0 else (it.endUs - it.startUs) / 1e6 }
        play(150)
        assertTrue("$missed", 120.5 in missed && missed.any { it in 75.0..85.0 })
        assertTrue(keptSec(60.0))
        assertFalse(keptSec(80.0))
        assertFalse(keptSec(120.5))
        assertTrue(keptSec(125.0))

        studio.refuses = { false }
        studio.says = { (it.endUs - it.startUs) / 1e6 }
        missed.clear()
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        assertEquals(0, play(150))
        assertEquals(emptyList<Double>(), missed)
        assertTrue(keptSec(80.0) && keptSec(120.5))
        assertTrue("${studio.scenes.size}", studio.scenes.count { it.untilUs < 140_000_000 } in 2..4)
    }

    @Test
    fun `after a part that is kept it goes on live without a wait or a hole`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(40)

        watch(10.0)
        unkeptFilm(200, *lines)
        val keptUntil = archive!!.missingFrom(0) * 0.032
        assertTrue(waitUntilReady() < 100)
        run(5)
        assertEquals(0, studio.scenes.size)
        repeat(9) {
            run(10)
            assertDubbedOnce(playMs / 1_000 - 9, playMs / 1_000)
        }
        assertTrue(studio.scenes.all { it.fromUs / 1e6 >= keptUntil - 0.001 })
        assertTrue(keptSec(100.0))

        watch(0.0)
        assertTrue(archive!!.covers(0, (100.0 / 0.032).toInt()))
    }

    @Test
    fun `only what is missing between two kept parts is dubbed`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(5)
        playMs = 100_000.0
        waitUntilReady()
        run(10)
        assertFalse(keptSec(90.0))
        assertTrue(keptSec(110.0))
        val missing = archive!!.missingFrom(0)

        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        repeat(12) {
            run(10)
            assertDubbedOnce(playMs / 1_000 - 9, playMs / 1_000)
        }
        val between = studio.scenes.filter { it.fromUs < 100_000_000 }
        assertEquals(missing * DubAudioStore.FRAME_US, between.first().fromUs)
        assertEquals(100.0, between.last().untilUs / 1e6, 0.1)
        assertTrue(archive!!.covers(0, (120.0 / 0.032).toInt()))
    }

    @Test
    fun `a kept part ends where nobody is in the middle of a line`() {
        for (seconds in 17..24) {
            watch(0.0, film = "stopped at $seconds")
            unkeptFilm(200, *lines)
            waitUntilReady()
            run(seconds)
            val kept = archive!!
            loop.stop()
            val end = kept.missingFrom(0) * 0.032
            assertTrue("$end", lines.none { end in it })
            assertTrue("$end when stopped at $seconds", end > seconds - 4)
        }
    }

    @Test
    fun `jumping around in a kept film needs no wait`() {
        watch(0.0)
        unkeptFilm(250, *lines)
        waitUntilReady()
        run(180)

        watch(0.0)
        for (second in listOf(120.0, 15.0, 100.0, 104.0, 60.0, 61.0, 2.0, 150.0)) {
            playMs = second * 1_000
            assertTrue("at $second", waitUntilReady() < 100)
            assertDubbedOnce(second, second + 15)
            run(3)
            assertDubbedOnce(second, second + 15)
        }
        assertEquals(0, studio.scenes.size)
    }

    @Test
    fun `when the connection is lost for good, what was made until then is kept`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(20)
        studio.refuse = DubFailure.CONNECTION
        run(75)
        assertEquals(DubStatus.Failed(DubFailure.CONNECTION), statuses.last())
        val until = archive!!.missingFrom(0) * 0.032
        assertTrue("$until", until > 45)
        assertTrue("$until", lines.none { until in it })
    }

    @Test
    fun `a damaged piece is dubbed again`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(80)
        loop.stop()
        writer.submit {}.get()
        java.io.RandomAccessFile(folder.root.listFiles()!!.single(), "rw").use {
            it.seek(it.length() / 2)
            it.write(ByteArray(40) { 99 })
        }
        watch(0.0)
        waitUntilReady()
        // The player reads the film again where it turns out to be missing.
        repeat(65) {
            unkeptFilm(200, *lines)
            run(1)
            assertDubbedOnce(playMs / 1_000 - 5, playMs / 1_000)
        }
        assertTrue(studio.scenes.isNotEmpty())
        assertTrue("${archive!!.missingFrom(0) * 0.032}", archive!!.covers(0, (74.0 / 0.032).toInt()))
    }

    @Test
    fun `without a connection the kept part still plays`() {
        watch(0.0)
        unkeptFilm(200, *lines)
        waitUntilReady()
        run(60)
        studio.refuse = DubFailure.CONNECTION
        watch(0.0)
        assertTrue(waitUntilReady() < 100)
        run(40)
        assertDubbedOnce(20.0, 40.0)
    }

    private companion object {
        /** What a live channel has in hand when it starts. */
        const val LIVE_LEAD_MS = 20_000
    }
}
