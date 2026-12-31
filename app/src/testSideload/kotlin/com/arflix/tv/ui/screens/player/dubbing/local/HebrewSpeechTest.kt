package com.arflix.tv.ui.screens.player.dubbing.local

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The way from written Hebrew to what the voice model reads, against the answers of the original Python code. */
class HebrewSpeechTest {
    private val expected = JSONObject(checkNotNull(javaClass.classLoader?.getResource("dubbing/hebrew.json")).readText())

    private fun pairs(array: JSONArray) = (0 until array.length()).map { array.getJSONArray(it) }.map { it.getString(0) to it.get(1) }

    @Test
    fun `numbers are written out`() {
        val wrong = pairs(expected.getJSONArray("numbers")).mapNotNull { (text, words) ->
            HebrewNumbers.spellOut(text).takeIf { it != words }?.let { "$text: $it, not $words" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `large numbers in a film are amounts and not codes`() {
        assertEquals("חמישים אלף דולר", HebrewNumbers.spellOut("50000 דולר"))
        assertEquals("שלושה מיליון דולר", HebrewNumbers.spellOut("3,000,000 דולר"))
        assertEquals("שני מיליון", HebrewNumbers.spellOut("2,000,000"))
        assertEquals("עשרים וארבע שבע", HebrewNumbers.spellOut("24/7"))
        assertEquals("קוד חמש אפס אפס אפס אפס", HebrewNumbers.spellOut("קוד 50000"))
    }

    @Test
    fun `a number that cannot be read stays as it is`() {
        assertEquals("99999999999%", HebrewNumbers.spellOut("99999999999%"))
    }

    @Test
    fun `the answers of the model are read as the original does`() {
        val decoder = expected.getJSONObject("decoder")
        val metadata = decoder.getJSONObject("metadata").let { all -> all.keys().asSequence().associateWith(all::getString) }
        val reader = HebrewDecoder(metadata)
        val cases = decoder.getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            fun floats(name: String) = case.getJSONArray(name).let { all -> FloatArray(all.length()) { all.getDouble(it).toFloat() } }
            val text = reader.normalize(case.getString("text"))
            assertArrayEquals(longs(case.getJSONArray("ids")), reader.ids(text))
            assertEquals(case.getString("ipa"), reader.read(text, floats("consonants"), floats("vowels"), floats("stress")))
        }
    }

    @Test
    fun `phonetic letters get the numbers the voice has learned`() {
        val phonetics = expected.getJSONObject("phonetics")
        val reader = PhoneticText(phonetics.getJSONObject("vocabulary").toString())
        for ((text, ids) in pairs(phonetics.getJSONArray("cases"))) assertArrayEquals(text, longs(ids as JSONArray), reader.encode(text, "he"))
        for ((text, normal) in pairs(expected.getJSONArray("normalized"))) assertEquals(normal, PhoneticText.normalize(text, "he"))
    }

    private fun longs(array: JSONArray) = LongArray(array.length()) { array.getLong(it) }

    @Test
    fun `latin words are read by their sound and abbreviations by their letters`() {
        assertEquals("אף בי איי", LatinInHebrew.spellOut("FBI"))
        assertEquals("אני עובד בגוגל", LatinInHebrew.spellOut("אני עובד בGoogl"))
        assertEquals("ג'והן", LatinInHebrew.spellOut("John"))
    }

    @Test
    fun `the voice keeps its pitch and length when its rate changes`() {
        val wave = FloatArray(44_100) { (0.5 * sin(2 * PI * 1_000 * it / 44_100)).toFloat() }
        val samples = LocalVoice.toDubRate(wave, 0, wave.size)
        assertEquals(24_000, samples.size)
        val worst = (100 until 23_900).maxOf { abs(samples[it] / 32_767.0 - 0.5 * sin(2 * PI * 1_000 * it / 24_000)) }
        assertEquals(0.0, worst, 0.004)
    }

    @Test
    fun `what the lower rate has no room for is taken out`() {
        val wave = FloatArray(44_100) { (0.5 * sin(2 * PI * 15_000 * it / 44_100)).toFloat() }
        assertEquals(0, LocalVoice.toDubRate(wave, 0, wave.size).drop(100).dropLast(100).maxOf { abs(it.toInt()) } / 330)
    }

    @Test
    fun `a slow device takes fewer steps, and a fast one all`() {
        val slow = LocalVoice.Pace(linesAtOnce = 1)
        repeat(3) { slow.onSpoken(2.0, tookMs = 9_000, shapingMs = 8_000, steps = slow.steps) }
        assertEquals(4, slow.steps)
        val fast = LocalVoice.Pace(linesAtOnce = 1)
        repeat(3) { fast.onSpoken(2.0, tookMs = 400, shapingMs = 300, steps = fast.steps) }
        assertEquals(8, fast.steps)
    }
}
