package com.arflix.tv.ui.screens.player.dubbing.local

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class OtherLanguagesTest {
    private fun resource(name: String) = JSONObject(checkNotNull(javaClass.classLoader?.getResource("dubbing/$name.json")).readText())

    /** What polyg2p says, how it is written for the voices, and its numbers: the answers of the original Python code. */
    @Test
    fun `phonetic letters get the numbers the voice has learned`() {
        val reader = PhoneticText(resource("hebrew").getJSONObject("phonetics").getJSONObject("vocabulary").toString())
        val expected = resource("languages")
        assertEquals(LocalDub.languages.toSet() - "he", expected.keys().asSequence().toSet())
        for (code in expected.keys()) {
            val cases = expected.getJSONArray(code)
            for (case in (0 until cases.length()).map(cases::getJSONArray)) {
                val said = case.getString(0)
                assertEquals(case.getString(1), PhoneticText.normalize(said, code))
                val ids: JSONArray = case.getJSONArray(2)
                assertArrayEquals(said, LongArray(ids.length(), ids::getLong), reader.encode(said, code))
            }
        }
    }

    @Test
    fun `sounds of two letters are one only where the voice has learned it`() {
        fun normal(text: String, code: String) = PhoneticText.normalize(text, code).trimEnd('.')
        assertEquals("ʦ", normal("t͡s", "de"))
        assertEquals("kæʦ", normal("kæts", "en"))
        assertEquals("tsvaɪ", normal("tsvaɪ", "de"))
        assertEquals("ts", normal("t͡s", "he"))
    }

    @Test
    fun `shouted words are read and not spelled`() {
        assertEquals("get down, don't!", SpokenWords.of("GET DOWN, DON'T!", "en"))
        assertEquals("The FBI is here.", SpokenWords.of("The FBI is here.", "en"))
        assertEquals("I am", SpokenWords.of("I am", "en"))
        assertEquals("nein, das BND.", SpokenWords.of("NEIN, das BND.", "de"))
        assertEquals("¡años!", SpokenWords.of("¡AÑOS!", "es"))
    }

    @Test
    fun `words that would be read wrong are written as they sound`() {
        assertEquals("okay, Mister Smith", SpokenWords.of("OK, Mr. Smith", "de"))
        assertEquals("Mr Smith", SpokenWords.of("Mr. Smith", "en"))
        assertEquals("эф бэ эр и сэ шэ а", SpokenWords.of("ФБР и США", "ru"))
        assertEquals("В доме", SpokenWords.of("В ДОМЕ", "ru"))
    }

    @Test
    fun `a voice that is too loud is turned down and not cut off`() {
        val wave = FloatArray(44_100) { (1.8 * sin(2 * PI * 200 * it / 44_100)).toFloat() }
        fun loudPart(samples: ShortArray, part: Float) = samples.count { abs(it.toInt()) > part * samples.maxOf { s -> abs(s.toInt()) } } / samples.size.toDouble()
        val samples = LocalVoice.toDubRate(wave, 0, wave.size)
        assertEquals(0.95, samples.maxOf { it.toInt() } / 32_767.0, 0.02)
        // A sine is above 99% of its height for 9% of the time. Cut off at 1, this one would be for 63%.
        assertTrue(loudPart(samples, 0.99f) < 0.15)
        val quiet = LocalVoice.toDubRate(FloatArray(wave.size) { wave[it] / 4 }, 0, wave.size)
        assertEquals(0.45, quiet.maxOf { it.toInt() } / 32_767.0, 0.02)
    }
}
