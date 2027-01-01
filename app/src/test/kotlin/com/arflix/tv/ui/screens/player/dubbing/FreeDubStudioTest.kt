package com.arflix.tv.ui.screens.player.dubbing

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Robolectric for the real org.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FreeDubStudioTest {
    private var now = 0L
    private var translated = emptyList<DubCue>()
    private var original = emptyList<DubCue>()
    private var channel: String? = null
    private val asked = ArrayList<Pair<String, String>>()
    /** What a model answers, or why it does not and for how long. */
    private var answers: (model: String) -> Any = { "[]" }

    private val studio by lazy {
        FreeDubStudio("key", "Hebrew", { translated }, { original }, { now += 50; now }, ::answer) {
            DubFilm("Some Film", "", "Hebrew", channel) { _, _ -> emptyList() }
        }
    }

    private fun answer(model: String, body: String, answer: GeminiDubStudio.Answer): Closeable {
        val parts = JSONObject(body).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        asked += model to parts.getJSONObject(1).getString("text")
        when (val found = answers(model)) {
            is String -> {
                found.chunked(7).forEach(answer::onText)
                answer.onEnd()
            }
            is Pair<*, *> -> answer.onLost(found.first as DubFailure, found.second as Long)
        }
        return Closeable { }
    }

    private class Written : DubStudio.Writer {
        val lines = ArrayList<DubLine>()
        var end: Any? = null
        private val over = CountDownLatch(1)

        override fun onLine(line: DubLine) {
            lines += line
        }

        override fun onWritten() = end("written")

        override fun onLost(failure: DubFailure, retryMs: Long) = end(failure to retryMs)

        private fun end(what: Any) {
            end = what
            over.countDown()
        }

        fun wait() = apply { assertTrue(over.await(20, TimeUnit.SECONDS)) }
    }

    /** Ten seconds from 1:40 on, in which somebody speaks at [voices], counted from there. */
    private fun write(vararg voices: ClosedFloatingPointRange<Double>): Written {
        val frames = BooleanArray(312) { frame -> voices.any { frame * 0.032 in it } }
        val scene = DubScene(ByteArray(312 * DubAudioStore.FRAME_BYTES), FROM_US, FROM_US, emptyList(), emptyList(), frames)
        return Written().also { studio.write(scene, it) }.wait()
    }

    private fun cue(from: Double, until: Double, text: String?) =
        DubCue(FROM_US / 1_000 + (from * 1_000).toLong(), FROM_US / 1_000 + (until * 1_000).toLong(), text)

    private fun seconds(us: Long) = (us - FROM_US) / 1e6

    @Test
    fun `the subtitles say what and when, and the model only who`() {
        translated = listOf(cue(1.0, 3.0, "- מה איתך?\n- אני בסדר,"), cue(3.1, 4.5, "תודה."), cue(6.0, 11.0, "יופי."))
        original = listOf(cue(1.0, 3.0, "How are you?"))
        answers = {
            """[{"number":1,"who":"Ann","voice":"woman","to":"man","how":"curious"},{"number":2,"who":"Tom","voice":"man","to":"woman","how":"calm"},
                {"number":3,"who":"Tom","voice":"man","to":"woman","how":"calm"},{"number":4,"who":"Ann","voice":"woman","to":"other","how":"happy"}]"""
        }
        val written = write(1.2..1.9, 2.2..4.4, 6.0..8.0)
        assertEquals("written", written.end)
        assertEquals(listOf("מה איתך?", "אני בסדר, תודה.", "יופי."), written.lines.map { it.text })
        assertEquals(listOf("Ann", "Tom", "Ann"), written.lines.map { it.speaker })
        assertEquals(listOf(DubVoice.WOMAN, DubVoice.MAN, DubVoice.WOMAN), written.lines.map { it.voice })
        assertEquals(listOf(DubListener.MAN, DubListener.WOMAN, null), written.lines.map { it.listener })
        assertEquals(1.2, seconds(written.lines[0].startUs), 0.05)
        assertEquals(4.5, seconds(written.lines[1].endUs), 0.05)
        val (model, words) = asked.single()
        assertEquals(FreeDubStudio.MODELS[0], model)
        assertTrue(words, "3. 3.1-4.5 תודה." in words)
        assertFalse(words, "text:" in words)
    }

    @Test
    fun `whoever answers in the same subtitle is not the one who asked`() {
        translated = listOf(cue(1.0, 3.0, "שלום לך."), cue(3.2, 6.0, "- עובדות.\n- ומה איתך?"), cue(6.2, 11.0, "גם."))
        answers = {
            """[{"number":1,"who":"Ann","voice":"woman"},{"number":2,"who":"Tom","voice":"man","to":"woman"},{"number":3,"who":"Tom","voice":"man","to":"woman"},
                {"number":4,"who":"Tom","voice":"man"}]"""
        }
        val lines = write(1.0..8.0).lines
        assertEquals(listOf("Ann", "Tom", "Ann", "Tom"), lines.map { it.speaker })
        assertEquals(DubVoice.WOMAN to DubListener.MAN, lines[2].voice to lines[2].listener)
    }

    @Test
    fun `just a man is the last man heard, and a name stays the same name`() {
        val lines = listOf(ScriptLine(1_000_000L, 2_000_000L, "שלום."), ScriptLine(3_000_000L, 4_000_000L, "היי."), ScriptLine(5_000_000L, 6_000_000L, "כן."))
        val answer = """[{"number":1,"who":"man","voice":"man"},{"number":2,"who":"Woman","voice":"woman"},{"number":3,"who":"Ben (man)","voice":"man"}]"""
        val cast = listOf(DubCast.Role("Tom", DubVoice.MAN, "Orus"), DubCast.Role("Ben", DubVoice.MAN, "Puck"))
        val said = FreeDubStudio.castOf(answer, lines, isTranslated = true, cast = cast)!!
        assertEquals(listOf("Tom", "Woman", "Ben"), said.map { it.second.speaker })
    }

    @Test
    fun `subtitles in the film's language are translated on the way`() {
        original = listOf(cue(1.0, 3.0, "I am tired."), cue(4.0, 11.0, "Good night."))
        answers = { """[{"number":1,"who":"Ann","voice":"woman","text":"אני עֲיֵפָה."},{"number":2,"who":"Tom","voice":"man","text":"לילה טוב."}]""" }
        val written = write(1.0..3.0, 4.0..6.0)
        assertEquals(listOf("אני עיפה.", "לילה טוב."), written.lines.map { it.text })
        assertTrue("text:" in asked.single().second)
    }

    @Test
    fun `subtitles that are still being translated are not waited for`() {
        translated = listOf(cue(1.0, 3.0, null), cue(4.0, 11.0, "לילה טוב."))
        original = listOf(cue(1.0, 3.0, "I am tired."), cue(4.0, 11.0, "Good night."))
        write(1.0..3.0)
        assertTrue("1. 1.0-3.0 I am tired." in asked.single().second)
    }

    @Test
    fun `a channel is written by ear, and its lines start where a voice does`() {
        channel = "Some channel"
        translated = listOf(cue(1.0, 11.0, "לא מכאן"))
        answers = {
            if (asked.size == 1) {
                """[{"start":1.4,"heard":"Hi.","end":2.4},{"start":2.5,"heard":"Hello.","end":3.4},{"start":6.0,"heard":"So.","end":7.0}]"""
            } else {
                """[{"number":1,"who":"Ann","voice":"woman","text":"היי."},{"number":2,"who":"Tom","voice":"man","text":"שלום."},
                    {"number":3,"who":"Ann","voice":"woman","text":"אז."}]"""
            }
        }
        val written = write(0.96..3.5, 6.4..7.0)
        assertEquals(listOf("היי.", "שלום.", "אז."), written.lines.map { it.text })
        assertEquals(listOf(0.96, 2.5, 6.4), written.lines.map { Math.round(seconds(it.startUs) * 100) / 100.0 })
        assertTrue(asked[0].second, "live on the TV channel \"Some channel\"" in asked[0].second)
        assertTrue(asked[1].second, "3. 6.4-7.0 So." in asked[1].second)
    }

    @Test
    fun `words nobody says cost no request, and voices without a subtitle are written by ear`() {
        translated = listOf(cue(1.0, 3.0, "לונדון, 1950"), cue(12.0, 13.0, "אחר כך"))
        assertEquals("written", write().end)
        assertEquals(0, asked.size)
        write(5.0..8.0)
        assertTrue("everything that is said" in asked.single().second)
    }

    @Test
    fun `a model that is used up or busy gives way to the other one`() {
        channel = "Some channel"
        val (first, second) = FreeDubStudio.MODELS
        answers = { if (it == first) DubFailure.QUOTA to 40_000_000L else "[]" }
        assertEquals("written", write(1.0..3.0).end)
        assertEquals("written", write(1.0..3.0).end)
        assertEquals(listOf(first, second, second), asked.map { it.first })
        asked.clear()
        now += 20_000
        answers = { if (asked.size == 1) DubFailure.CONNECTION to 0L else "[]" }
        assertEquals("written", write(1.0..3.0).end)
        assertEquals(listOf(second, second), asked.map { it.first })
        answers = { DubFailure.CONNECTION to 0L }
        val (failure, retryMs) = write(1.0..3.0).end as Pair<*, *>
        assertEquals(DubFailure.CONNECTION, failure)
        assertTrue("$retryMs", retryMs as Long in 1L..10_000L)
        now += 20_000
        answers = { DubFailure.QUOTA to 40_000_000L }
        val used = write(1.0..3.0).end as Pair<*, *>
        assertEquals(DubFailure.QUOTA, used.first)
        // So long that the dub is over for today.
        assertTrue("${used.second}", used.second as Long > 1_000_000L)
    }

    @Test
    fun `what a model refuses to write is not asked of the other one`() {
        channel = "Some channel"
        answers = { DubFailure.REFUSED to 0L }
        assertEquals(DubFailure.REFUSED to 0L, write(1.0..3.0).end)
        assertEquals(1, asked.size)
    }

    private companion object {
        /** A whole number of frames. */
        const val FROM_US = 100_000_000L
    }
}
