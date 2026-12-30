package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Robolectric for the real org.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class GeminiDubStudioTest {
    private val film = DubFilm("Some Film", "Two sisters look for their father.", "Hebrew") { _, _ -> emptyList() }

    /** Ten seconds from 1:40 on, the first two of them already written. */
    private fun scene(before: List<DubLine> = emptyList(), cast: List<DubCast.Role> = emptyList()) =
        DubScene(ByteArray(320_000), 100_000_000, 102_000_000, before, cast)

    private fun json(start: Double, end: Double, text: String = "שלום", who: String = "Ann", voice: String = "woman") =
        """{"start": $start, "end": $end, "who": "$who", "voice": "$voice", "how": "calm", "text": "$text"}"""

    @Test
    fun `failures are told apart`() {
        assertEquals(DubFailure.KEY, GeminiDubStudio.failureOf(400, ""))
        assertEquals(DubFailure.KEY, GeminiDubStudio.failureOf(1007, "API key not valid"))
        assertEquals(DubFailure.QUOTA, GeminiDubStudio.failureOf(1011, "You exceeded your current quota"))
        assertEquals(DubFailure.CREDIT, GeminiDubStudio.failureOf(402, "Your prepayment credits are depleted."))
        assertEquals(DubFailure.CREDIT, GeminiDubStudio.failureOf(1011, "Your prepayment credits are depleted. Manage your billing"))
        assertEquals(DubFailure.CONNECTION, GeminiDubStudio.failureOf(0, ""))
        assertEquals(DubFailure.CONNECTION, GeminiDubStudio.failureOf(1011, "internal error"))
        assertEquals(12_500L, GeminiDubStudio.retryMs("""{"details": [{"retryDelay": "12.5s"}]}"""))
        assertEquals(0L, GeminiDubStudio.retryMs("nothing"))
    }

    @Test
    fun `why an answer ends`() {
        assertEquals(null, GeminiDubStudio.endOf("""{"candidates":[{"content":{"parts":[{"text":"[{"}]}}]}"""))
        assertEquals("STOP", GeminiDubStudio.endOf("""{"candidates":[{"content":{"parts":[{"text":"]"}]},"finishReason":"STOP"}]}"""))
        assertEquals("SAFETY", GeminiDubStudio.endOf("""{"candidates":[{"finishReason":"SAFETY"}]}"""))
        assertEquals("PROHIBITED_CONTENT", GeminiDubStudio.endOf("""{"promptFeedback":{"blockReason":"PROHIBITED_CONTENT"}}"""))
        assertEquals(null, GeminiDubStudio.endOf("not json"))
    }

    @Test
    fun `lines are found as soon as they are complete`() {
        val reader = DubLineReader(scene())
        val text = "[" + json(2.5, 4.0, "הוא אמר \\\"{די}\\\"") + ",\n" + json(4.5, 6.0, who = "Tom", voice = "boy") + "]"
        val cut = text.indexOf("},") + 1
        assertEquals(0, reader.read(text.substring(0, cut - 1)).size)
        val first = reader.read(text.substring(cut - 1, cut)).single()
        assertEquals("הוא אמר \"{די}\"", first.text)
        assertEquals(102_500_000L, first.startUs)
        assertEquals(104_000_000L, first.endUs)
        val second = reader.read(text.substring(cut)).single()
        assertEquals("Tom", second.speaker)
        assertEquals(DubVoice.BOY, second.voice)
    }

    @Test
    fun `lines from before the scene, after it or without words are left out`() {
        val reader = DubLineReader(scene())
        val lines = reader.read("[" + listOf(json(0.5, 1.9), json(1.5, 3.0), json(4.0, 5.0, "..."), json(9.0, 12.0), json(10.5, 11.0)).joinToString() + "]")
        assertEquals(listOf(102_000_000L, 109_000_000L), lines.map { it.startUs })
        assertEquals(110_000_000L, lines.last().endUs)
    }

    @Test
    fun `the writer is told about the film, its people and its subtitles`() {
        val role = DubCast.Role("Ann", DubVoice.WOMAN, "Kore")
        val before = DubLine(100_400_000, 101_500_000, "Ann", DubVoice.WOMAN, "calm", "שלום")
        val text = GeminiDubStudio.instructions(scene(listOf(before), listOf(role)), film, listOf("2.3 Where is he?"))
        for (part in listOf("\"Some Film\"", "Two sisters", "spoken Hebrew", "10.0 seconds", "Ann (woman)", "The first 2.0 seconds", "0.4 Ann: שלום", "2.3 Where is he?")) {
            assertTrue(part, text.contains(part))
        }
        val bare = GeminiDubStudio.instructions(DubScene(ByteArray(320_000), 0, 0, emptyList(), emptyList()), DubFilm("", "", "French") { _, _ -> emptyList() }, emptyList())
        assertTrue(bare.startsWith("You write the French script for dubbing a film."))
        for (part in listOf("subtitles", "Heard before", "already written", "about:")) assertFalse(part, bare.contains(part))
    }

    @Test
    fun `an actor is told how to play the line, and children apart`() {
        val line = DubLine(0, 1, "Tom", DubVoice.BOY, "happy, [loud]", "שלום")
        assertTrue(GeminiDubStudio.actorLine(line).contains("[a young boy, happy,  loud] שלום"))
        assertTrue(GeminiDubStudio.actorLine(line.copy(voice = DubVoice.MAN)).contains("[happy,  loud] שלום"))
    }
}
