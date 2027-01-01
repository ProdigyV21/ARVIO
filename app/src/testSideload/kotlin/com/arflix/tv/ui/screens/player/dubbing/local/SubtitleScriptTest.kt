package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubAudioStore
import com.arflix.tv.ui.screens.player.dubbing.DubLine
import com.arflix.tv.ui.screens.player.dubbing.DubScene
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import com.arflix.tv.ui.screens.player.dubbing.ScriptLine
import com.arflix.tv.ui.screens.player.dubbing.SubtitleScript
import com.arflix.tv.ui.screens.player.subtitles.bilingual.TimedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SubtitleScriptTest {
    /** A scene from [fromS] on in which somebody speaks at [voices], in seconds of the film. */
    private fun scene(fromS: Double, untilS: Double, vararg voices: ClosedFloatingPointRange<Double>, sound: (Double) -> Double = { 0.0 }): DubScene {
        val first = DubAudioStore.frameAt((fromS * 1e6).toLong())
        val last = DubAudioStore.frameAt((untilS * 1e6).toLong())
        val bytes = ByteArray((last - first) * DubAudioStore.FRAME_BYTES)
        for (i in 0 until bytes.size / 2) {
            val value = (sound(first * 0.032 + i / 16_000.0) * 20_000).toInt()
            bytes[i * 2] = value.toByte()
            bytes[i * 2 + 1] = (value shr 8).toByte()
        }
        val fromUs = first * DubAudioStore.FRAME_US
        return DubScene(bytes, fromUs, fromUs, emptyList(), emptyList(), BooleanArray(last - first) { frame -> voices.any { (first + frame) * 0.032 in it } })
    }

    private fun cue(fromS: Double, untilS: Double, text: String) = TimedText((fromS * 1_000).toLong(), (untilS * 1_000).toLong(), text)

    private fun texts(cue: String) = SubtitleScript.turnsOf(cue, isHebrew = true)

    @Test
    fun `only what is spoken is left of a subtitle`() {
        assertEquals(listOf("שלום לך, חבר."), texts("<i>שלום לך,\nחבר.</i>"))
        assertEquals(listOf("בוא הנה!"), texts("{\\an8}[דלת נטרקת] בוא הנה!"))
        assertEquals(emptyList<String>(), texts("♪ לה לה לה ♪"))
        assertEquals(emptyList<String>(), texts("(אנחה)"))
        assertEquals(emptyList<String>(), texts("תורגם על ידי מישהו"))
        assertEquals(emptyList<String>(), texts("www.example.com"))
        assertEquals(listOf("צה\"ל אמר די."), texts("\"צה\"ל אמר די.\""))
        assertEquals(listOf("כתבו בהארץ על ש\"ס."), texts("כתבו ב\"הארץ\" על ש\"ס."))
        assertEquals(listOf("קבוצה א' מקבלת נקודה."), texts("'קבוצה א 'מקבלת נקודה."))
        assertEquals(listOf("ג'ון, צ'יפס"), texts("ג'ון, צ'יפס"))
    }

    @Test
    fun `marks on the wrong side of a row are put right`() {
        assertEquals(listOf("שלום."), texts(".שלום"))
        assertEquals(listOf("מה קורה?"), texts("\u202B?מה קורה\u202C"))
        assertEquals(listOf("מה קורה?", "הכול טוב."), texts("?מה קורה-\n.הכול טוב-"))
    }

    @Test
    fun `languages that are written from the left keep their marks`() {
        fun texts(cue: String) = SubtitleScript.turnsOf(cue, isHebrew = false)
        assertEquals(listOf("y entonces se fue."), texts("...y entonces\nse fue."))
        assertEquals(listOf("¿Qué pasa?", "¡Nada!"), texts("-¿Qué pasa?\n-¡Nada!"))
        assertEquals(listOf("'cause I said so."), texts("'cause I said so."))
        assertEquals(listOf("Das ist Quatsch, sagt er."), texts("„Das ist Quatsch“, sagt er."))
        assertEquals(listOf("Он сказал да."), texts("Он сказал «да»."))
        assertEquals(listOf("Wo bist du?"), texts("MÜLLER: Wo bist du?"))
        assertEquals(listOf("Vieni qui."), texts("*bussano alla porta* Vieni qui."))
        for (credit in listOf("Subtitles by Somebody", "Untertitel: Jemand", "Subtítulos por Alguien", "Sottotitoli a cura di Qualcuno", "Субтитры: Кто-то")) {
            assertEquals(emptyList<String>(), texts(credit))
        }
    }

    @Test
    fun `a dash gives the words to somebody else`() {
        assertEquals(listOf("מה קורה?", "הכול טוב."), texts("- מה קורה?\n- הכול טוב."))
        assertEquals(listOf("מה קורה?", "הכול טוב."), texts("מה קורה?\n–הכול טוב."))
        assertEquals(listOf("אמא-אבא באו"), texts("אמא-אבא\nבאו"))
        assertEquals(listOf("באמת?", "כן, באמת."), texts("באמת? -כן,\nבאמת."))
    }

    @Test
    fun `two people in one subtitle are told apart by the pause between them`() {
        val lines = SubtitleScript(isHebrew = true).linesOf(scene(0.0, 10.0, 1.0..2.2, 2.8..4.0), listOf(cue(1.0, 4.0, "- מה קורה איתך?\n- הכול טוב.")))
        assertEquals(listOf("מה קורה איתך?", "הכול טוב."), lines.map { it.text })
        assertEquals(2.8, lines[1].startUs / 1e6, 0.05)
        assertEquals(listOf(false, true), lines.map { it.isNewTurn })
    }

    @Test
    fun `a line starts with the voice when its subtitle is early`() {
        val lines = SubtitleScript(isHebrew = true).linesOf(scene(0.0, 10.0, 1.6..3.0), listOf(cue(1.0, 3.2, "שלום.")))
        assertEquals(1.6, lines.single().startUs / 1e6, 0.05)
    }

    @Test
    fun `words in the picture are not spoken`() {
        assertEquals(emptyList<ScriptLine>(), SubtitleScript(isHebrew = true).linesOf(scene(0.0, 10.0, 5.0..6.0), listOf(cue(1.0, 3.0, "לונדון, 1950"))))
    }

    @Test
    fun `a line that is heard in the next scene is read there, and none is read twice`() {
        val script = SubtitleScript(isHebrew = true)
        val cues = listOf(cue(1.0, 3.0, "אחת."), cue(9.6, 12.0, "שתיים."), cue(12.5, 14.0, "שלוש."))
        assertEquals(listOf("אחת."), script.linesOf(scene(0.0, 10.0, 1.0..3.0), cues).map { it.text })
        assertEquals(listOf("שתיים.", "שלוש."), script.linesOf(scene(10.0, 20.0, 10.2..12.0, 12.5..14.0), cues).map { it.text })
        // Cut in the middle of the second line, which begins the next scene.
        val cut = SubtitleScript(isHebrew = true)
        assertEquals(listOf("אחת.", "שתיים."), cut.linesOf(scene(0.0, 11.0, 1.0..3.0, 9.6..11.0), cues).map { it.text })
        assertEquals(listOf("שתיים.", "שלוש."), cut.linesOf(scene(9.5, 20.0, 9.6..12.0, 12.5..14.0), cues).map { it.text })
    }

    @Test
    fun `the end of a line from the scene before is not read again`() {
        val script = SubtitleScript(isHebrew = true)
        val cues = listOf(cue(9.2, 11.0, "אחת."), cue(12.5, 14.0, "שתיים."))
        assertEquals(listOf("אחת."), script.linesOf(scene(0.0, 10.0, 9.2..10.0), cues).map { it.text })
        assertEquals(listOf("שתיים."), script.linesOf(scene(10.0, 20.0, 10.0..11.0, 12.5..14.0), cues).map { it.text })
    }

    @Test
    fun `a sentence over two subtitles is spoken as one, by one person only`() {
        fun by(who: String, line: ScriptLine) = line to DubLine(line.startUs, line.endUs, who, DubVoice.MAN, "", line.text)
        val lines = listOf(ScriptLine(0, 2_000_000, "אם תרצה"), ScriptLine(2_100_000, 4_000_000, "נלך מחר."), ScriptLine(4_100_000, 5_000_000, "טוב."))
        assertEquals(listOf("אם תרצה נלך מחר.", "טוב."), SubtitleScript.joined(lines.map { by("1", it) }).map { it.text })
        assertEquals(3, SubtitleScript.joined(lines.zip(listOf("1", "2", "1")) { line, who -> by(who, line) }).size)
    }

    @Test
    fun `men and women are told apart by pitch, and everybody by their voice`() {
        // Whose turn it is, by time.
        fun hz(t: Double) = when {
            t < 3 -> 110.0
            t < 6 -> 210.0
            t < 9 -> 130.0
            else -> 110.0
        }
        val prints = ArrayDeque(listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0.1f, 0f, 1f), floatArrayOf(0.9f, 0.1f, 0.2f)))
        val ear = SpeakerEar { prints.removeFirst() }
        val scene = scene(0.0, 12.0, 0.0..12.0) { t -> (1..4).sumOf { sin(2 * PI * hz(t) * it * t) / it } / 3 }
        val heard = listOf(0.3 to 2.7, 3.3 to 5.7, 6.3 to 8.7, 9.3 to 11.7)
            .map { (from, until) -> ear.whoSays(ScriptLine((from * 1e6).toLong(), (until * 1e6).toLong(), "x"), scene) }
        assertEquals(listOf(DubVoice.MAN, DubVoice.WOMAN, DubVoice.MAN, DubVoice.MAN), heard.map { it.voice })
        assertNotSame(heard[0], heard[2])
        assertSame(heard[0], heard[3])
    }

    @Test
    fun `nobody changes the voice over a small doubt`() {
        assertEquals(DubVoice.MAN, SpeakerEar.voiceOf(175f, isShort = true))
        assertEquals(DubVoice.WOMAN, SpeakerEar.voiceOf(175f))
        assertEquals(DubVoice.MAN, SpeakerEar.voiceOf(175f, before = DubVoice.MAN))
        assertEquals(DubVoice.WOMAN, SpeakerEar.voiceOf(150f, before = DubVoice.WOMAN))
        assertEquals(DubVoice.MAN, SpeakerEar.voiceOf(120f, before = DubVoice.WOMAN))
        assertEquals(DubVoice.WOMAN, SpeakerEar.voiceOf(210f, before = DubVoice.MAN))
        assertEquals(DubVoice.GIRL, SpeakerEar.voiceOf(340f))
        assertEquals(DubVoice.WOMAN, SpeakerEar.voiceOf(340f, isShort = true))
    }

    @Test
    fun `a short line that fits nobody goes to one of the two who talk, and leaves no mark`() {
        val prints = ArrayDeque(listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(-0.5f, 0.05f, 1f), floatArrayOf(0f, 1f, 0f)))
        val ear = SpeakerEar { prints.removeFirst() }
        val scene = scene(0.0, 12.0, 0.0..12.0)
        fun who(from: Double, until: Double) = ear.whoSays(ScriptLine((from * 1e6).toLong(), (until * 1e6).toLong(), "x"), scene)
        val first = who(0.0, 2.0)
        val second = who(2.0, 4.0)
        assertNotSame(first, second)
        assertSame(second, who(4.0, 4.5))
        assertSame(second, who(5.0, 7.0))
        assertEquals(1f, second.likeness(floatArrayOf(0f, 1f, 0f)), 0.001f)
    }

    /** Four seconds for each of [lines], all of them with a voice at [hz]. */
    private fun voicesOf(ear: SpeakerEar, lines: List<Pair<Double, String>>, hz: (Double) -> Double = { 230.0 }): List<Person> {
        val scene = scene(0.0, lines.size * 4.0, 0.0..lines.size * 4.0) { t -> (1..4).sumOf { sin(2 * PI * hz(t) * it * t) / it } / 3 }
        return lines.mapIndexed { index, (seconds, text) ->
            ear.whoSays(ScriptLine(index * 4_000_000L, index * 4_000_000L + (seconds * 1e6).toLong(), text), scene)
        }
    }

    @Test
    fun `a man who shouts stays a man, and a deep voice may be a woman's`() {
        val sounds = ArrayDeque(listOf(3f, -3f))
        val prints = ArrayDeque(listOf(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)))
        val heard = voicesOf(SpeakerEar({ sounds.removeFirst() }) { prints.removeFirst() }, listOf(3.0 to "x", 3.0 to "x")) { if (it < 4) 230.0 else 120.0 }
        assertEquals(listOf(DubVoice.MAN, DubVoice.WOMAN), heard.map { it.voice })
    }

    @Test
    fun `only somebody who is not clearly a man can be a child`() {
        val print = floatArrayOf(1f, 0f)
        assertEquals(DubVoice.GIRL, voicesOf(SpeakerEar({ -1f }) { print }, listOf(3.0 to "x")) { 400.0 }.single().voice)
        assertEquals(DubVoice.MAN, voicesOf(SpeakerEar({ 4f }) { print }, listOf(3.0 to "x")) { 400.0 }.single().voice)
        // One high question of a grown woman.
        assertEquals(DubVoice.WOMAN, voicesOf(SpeakerEar({ -1f }) { print }, listOf(1.0 to "x")) { 360.0 }.single().voice)
    }

    @Test
    fun `a man's line is not given to a woman whose voice is a little like his`() {
        val sounds = ArrayDeque(listOf(-4f, 4f))
        val prints = ArrayDeque(listOf(floatArrayOf(1f, 0f), floatArrayOf(0.4f, 0.9f)))
        val (woman, man) = voicesOf(SpeakerEar({ sounds.removeFirst() }) { prints.removeFirst() }, listOf(3.0 to "x", 3.0 to "x"))
        assertNotSame(woman, man)
        assertEquals(listOf(DubVoice.WOMAN, DubVoice.MAN), listOf(woman.voice, man.voice))
    }

    @Test
    fun `a word after a whole sentence is the other one's answer`() {
        fun last(before: String): Pair<Person, List<Person>> {
            val prints = ArrayDeque(listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f)))
            // The last line is too short for a print.
            val heard = voicesOf(SpeakerEar({ 0f }) { prints.removeFirst() }, listOf(3.0 to "שלום.", 3.0 to before, 0.2 to "כן."))
            return heard.last() to heard
        }
        last("אתה בא?").let { (person, heard) -> assertSame(heard[0], person) }
        last("אני חושב ש").let { (person, heard) -> assertSame(heard[1], person) }
    }

    @Test
    fun `the words tell as well who speaks`() {
        val heard = voicesOf(SpeakerEar({ 1f }) { floatArrayOf(1f, 0f) }, listOf(1.0 to "אני לא יודעת."))
        assertEquals(DubVoice.WOMAN, heard.single().voice)
    }
}
