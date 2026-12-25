package com.arflix.tv.player.dvmkv

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import java.io.IOException
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * A missing piece of a download is a run of zeros inside the MKV. media3 throws on it, which ended the
 * movie there for good. The fixture is 40 s long with ~2 s clusters; clusters start at the offsets below.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MatroskaDamagedFileTest {

    private val intact: ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("mkv/no_cues.mkv")).readBytes()

    private val zeroed = damaged { 0 }

    /** From the middle of the cluster at 45924 to the middle of the one at 57649. */
    private fun damaged(byte: () -> Byte) =
        intact.copyOf().also { for (i in 47_000 until 59_000) it[i] = byte() }

    @Test fun `stock media3 stops at a zeroed piece, which is the bug`() {
        val stock = androidx.media3.extractor.mkv.MatroskaExtractor(DefaultSubtitleParserFactory())
        assertThrows(IllegalStateException::class.java) { readAll(zeroed, stock) }
    }

    @Test fun `playback goes on after a zeroed piece`() = assertOnlyTheDamageIsLost(readAll(zeroed))

    @Test fun `a piece of random bytes never stops playback`() {
        // Random bytes can pass for an element that swallows much of this small file, so only
        // what comes before them is sure to survive.
        val before = readAll(intact).video().filter { it.timeUs < 12_000_000 }
        for (seed in 1..300) {
            val random = Random(seed)
            val video = readAll(damaged { random.nextInt().toByte() }).video()
            assertEquals("seed $seed", before, video.take(before.size))
        }
    }

    @Test fun `the picture returns with a keyframe, not with frames that need a lost one`() {
        val video = readAll(zeroed).video()
        val firstAfter = video.zipWithNext().first { (a, b) -> b.timeUs - a.timeUs > 1_000_000 }.second
        assertTrue(firstAfter.keyframe)
    }

    @Test fun `a connection lost inside the damaged piece resumes from there`() {
        assertEquals(readAll(zeroed).video(), readAll(zeroed, failAt = 52_000).video())
    }

    @Test fun `a file cut off in the middle is an error, not a movie watched to the end`() {
        assertThrows(IOException::class.java) { readAll(intact.copyOf(70_000)) }
    }

    @Test fun `damage in the last cluster ends the movie`() {
        val output = readAll(intact.copyOf().also { it.fill(0, 128_000, it.size) })
        assertTrue(output.video().last().timeUs > 35_000_000)
    }

    @Test fun `an intact file gives every frame`() {
        val stock = androidx.media3.extractor.mkv.MatroskaExtractor(DefaultSubtitleParserFactory())
        val expected = readAll(intact, stock)
        val actual = readAll(intact)
        assertEquals(expected.video(), actual.video())
        assertEquals(expected.audio(), actual.audio())
    }

    private fun assertOnlyTheDamageIsLost(output: Output) {
        val all = readAll(intact)
        for ((expected, actual) in listOf(all.video() to output.video(), all.audio() to output.audio())) {
            val lost = expected - actual.toSet()
            assertTrue("nothing was lost", lost.isNotEmpty())
            assertTrue("lost ${lost.first()}..${lost.last()}", lost.last().timeUs - lost.first().timeUs < 9_000_000)
            assertEquals(expected.last(), actual.last())
            assertEquals(expected.first(), actual.first())
        }
    }

    private fun readAll(
        file: ByteArray,
        extractor: Extractor = MatroskaExtractor(DefaultSubtitleParserFactory(), 0, null),
        failAt: Int = -1,
    ): Output {
        val output = Output()
        extractor.init(output)
        var fail = failAt
        fun inputAt(position: Long) = DefaultExtractorInput(Reader(file, position.toInt(), fail), position, file.size.toLong())
        var input = inputAt(0)
        val holder = PositionHolder()
        while (true) {
            try {
                when (extractor.read(input, holder)) {
                    Extractor.RESULT_SEEK -> input = inputAt(holder.position)
                    Extractor.RESULT_END_OF_INPUT -> return output
                }
            } catch (e: ConnectionLost) {
                fail = -1
                input = inputAt(input.position)
            }
        }
    }

    private class ConnectionLost : IOException()

    private class Reader(private val data: ByteArray, private var position: Int, private val failAt: Int) : DataReader {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (failAt in 0..position) throw ConnectionLost()
            if (position >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - position, 1000)
            data.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }
    }

    private data class Sample(val timeUs: Long, val keyframe: Boolean)

    private class Output : ExtractorOutput {
        private val tracks = mutableMapOf<Int, Track>()
        override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { Track() }
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) = Unit
        fun video() = tracks.values.single { MimeTypes.isVideo(it.format?.sampleMimeType) }.samples
        fun audio() = tracks.values.single { MimeTypes.isAudio(it.format?.sampleMimeType) }.samples
    }

    private class Track : TrackOutput {
        var format: Format? = null
        val samples = mutableListOf<Sample>()
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            input.read(ByteArray(length), 0, length)
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
        override fun sampleMetadata(
            timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
        ) {
            samples += Sample(timeUs, flags and C.BUFFER_FLAG_KEY_FRAME != 0)
        }
    }
}
