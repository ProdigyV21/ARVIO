package com.arflix.tv.ui.screens.player.dubbing

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class DubMixerTest {
    private val timeline = DubTimeline()
    private val mixer = DubMixer(timeline).apply { enabled = true }

    private fun speakBetween(fromMs: Long, toMs: Long, value: Short = 6_000) {
        val samples = ShortArray(((toMs - fromMs) * 24).toInt()) { value }
        timeline.add(DubTimeline.sampleAt(fromMs * 1_000), samples, samples.size, 1f)
    }

    /** Runs [seconds] of a constant signal through the mixer and returns the output frames. */
    private fun play(channels: Int, seconds: Int, frame: ShortArray): Array<ShortArray> {
        val processor = mixer.processor
        processor.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive)
        val out = ArrayList<ShortArray>()
        repeat(seconds * 50) {
            val input = ByteBuffer.allocateDirect(960 * channels * 2).order(ByteOrder.nativeOrder())
            repeat(960) { frame.forEach(input::putShort) }
            input.flip()
            processor.queueInput(input)
            assertFalse(input.hasRemaining())
            val output = processor.output
            while (output.hasRemaining()) out += ShortArray(channels) { output.getShort() }
        }
        return out.toTypedArray()
    }

    private fun Array<ShortArray>.at(ms: Int) = this[ms * 48]

    @Test
    fun `surround keeps music and effects and replaces only the centre`() {
        speakBetween(1_000, 2_000)
        val out = play(6, 4, shortArrayOf(1_000, 1_100, 9_000, 300, 1_200, 1_300))
        val spoken = out.at(1_500)
        assertEquals(listOf(1_000, 1_100, 300, 1_200, 1_300), listOf(0, 1, 3, 4, 5).map { spoken[it].toInt() })
        assertEquals(6_000 * 1.4, spoken[2].toDouble(), 20.0)
        assertEquals(9_000.0, out.at(200)[2].toDouble(), 2.0)
        assertEquals(9_000.0, out.at(3_500)[2].toDouble(), 2.0)
    }

    @Test
    fun `stereo lowers what both sides share`() {
        speakBetween(1_000, 2_000, value = 3_000)
        val out = play(2, 3, shortArrayOf(8_000, 8_000))
        assertEquals(3_000.0, out.at(1_500)[0].toDouble(), 20.0)
        assertEquals(8_000.0, out.at(100)[1].toDouble(), 2.0)
    }

    /** Loudness of [channel] in a second of dub, for voices (300 Hz) and music (440 Hz) spread as given. */
    private fun leftOver(channels: Int, channel: Int, voices: FloatArray, music: FloatArray): Double {
        val timeline = DubTimeline()
        timeline.add(DubTimeline.sampleAt(500_000), ShortArray(2_500 * 24) { 501 }, 2_500 * 24, 1f)
        val processor = DubMixer(timeline).apply { enabled = true }.processor
        processor.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val kept = ArrayList<Double>()
        for (block in 0 until 150) {
            val input = ByteBuffer.allocateDirect(960 * channels * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until 960) {
                val at = (block * 960 + i) / 48_000.0
                val voice = 6_000 * kotlin.math.sin(2 * Math.PI * 300 * at)
                val tune = 2_000 * kotlin.math.sin(2 * Math.PI * 440 * at)
                for (c in 0 until channels) input.putShort((voices[c] * voice + music[c] * tune).toInt().toShort())
            }
            input.flip()
            processor.queueInput(input)
            val output = processor.output
            while (output.hasRemaining()) {
                val frame = ShortArray(channels) { output.getShort() }
                if (block >= 100) kept += frame[channel].toDouble()
            }
        }
        val mean = kept.average()
        return kotlin.math.sqrt(kept.sumOf { (it - mean) * (it - mean) } / kept.size)
    }

    @Test
    fun `voices repeated in other channels go too, and their music stays`() {
        val spread = floatArrayOf(0.5f, 0.5f, 1f, 0f, 0.3f, 0f)
        val musicLeft = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f)
        val tune = 2_000 / kotlin.math.sqrt(2.0)
        assertEquals(tune, leftOver(6, 0, spread, musicLeft), 60.0)
        assertTrue(leftOver(6, 1, spread, musicLeft) < 60)
        assertTrue(leftOver(6, 4, spread, musicLeft) < 60)
        assertEquals(tune, leftOver(6, 5, spread, musicLeft), 60.0)
    }

    @Test
    fun `a voice off the middle of stereo goes too`() {
        assertTrue(leftOver(2, 0, floatArrayOf(1f, 0.5f), FloatArray(2)) < 60)
        assertTrue(leftOver(2, 1, floatArrayOf(1f, 0.5f), FloatArray(2)) < 60)
    }

    @Test
    fun `the original goes on until the first dubbed line`() {
        mixer.originalSpeaks = { _, _ -> true }
        speakBetween(3_000, 4_000)
        assertFalse(mixer.dubHolds(1_500_000))
        assertFalse(mixer.dubHolds(2_800_000))
        assertTrue(mixer.dubHolds(2_950_000))
        assertTrue(mixer.dubHolds(5_500_000))
        // A film that waited for its dub has none of the original before that line.
        timeline.dubbedFromUs = 1_000_000
        assertTrue(mixer.dubHolds(1_500_000))
    }

    @Test
    fun `an original line that outlasts its translation stays down`() {
        speakBetween(1_000, 2_000)
        assertFalse(mixer.dubHolds(3_000_000))
        mixer.originalSpeaks = { fromUs, _ -> fromUs in 800_000L..3_400_000L }
        assertTrue(mixer.dubHolds(3_000_000))
    }

    @Test
    fun `speech without any dub near it is left alone`() {
        speakBetween(1_000, 2_000)
        mixer.originalSpeaks = { _, _ -> true }
        assertFalse(mixer.dubHolds(8_000_000))
    }

    @Test
    fun `off means the sound is not touched at all`() {
        mixer.enabled = false
        mixer.processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        mixer.processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertFalse(mixer.processor.isActive)
    }

    @Test
    fun `lines that overlap are mixed and old places are given up`() {
        speakBetween(1_000, 1_500, value = 1_000)
        speakBetween(1_250, 1_750, value = 2_000)
        val out = FloatArray(1)
        timeline.read(DubTimeline.sampleAt(1_400_000).toDouble(), 1.0, 1, out)
        assertEquals(3_000 / 32_768f, out[0], 0.001f)
        // Much later the same slot holds something else.
        speakBetween(101_000, 101_500, value = 500)
        assertFalse(timeline.speaks(1_050_000, 1_060_000))
        timeline.read(DubTimeline.sampleAt(101_100_000).toDouble(), 1.0, 1, out)
        assertTrue(abs(out[0] - 500 / 32_768f) < 0.001f)
    }

    @Test
    fun `sound that waits for its dub is not taken, but counts as ready`() {
        var taken = 0
        val output = java.lang.reflect.Proxy.newProxyInstance(
            AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "handleBuffer" -> true.also { taken++ }
                "hasPendingData" -> false
                else -> null
            }
        } as AudioSink
        val sink = mixer.wrapSink(output)
        val sound = ByteBuffer.allocateDirect(8)
        var waits = true
        mixer.waits = { waits }
        assertFalse(sink.hasPendingData())
        assertFalse(sink.handleBuffer(sound, 0, 1))
        assertTrue(sink.hasPendingData())
        assertEquals(0, taken)
        waits = false
        assertTrue(sink.handleBuffer(sound, 0, 1))
        assertEquals(1, taken)
        assertFalse(sink.hasPendingData())
    }
}
