package com.arflix.tv.player.dvmkv

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * Zeroed pieces of many sizes on many places in an ordinary film: HEVC, AAC and SRT with an index
 * at the end (30 s, 2 s clusters that each start with a keyframe). Whatever is hit, everything in
 * the clusters before and after the damage has to come through untouched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MatroskaDamageSweepTest {

    private val intact: ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("mkv/cues_hevc.mkv")).readBytes()
    private val clusters: List<Int> = clusterOffsets()

    @Test fun `only the damaged clusters are lost, wherever the damage is`() {
        assertTrue("clusters: $clusters", clusters.size >= 10)
        val all = read(intact)
        val from = clusters.associateWith { read(intact, seekTo = it) }
        var cases = 0
        for (length in listOf(1, 7, 64, 900, 5_000, 20_000)) {
            var start = clusters[1]
            while (start + length < clusters.last()) {
                val file = intact.copyOf().also { it.fill(0, start, start + length) }
                val firstLost = clusters.last { it <= start }
                val firstWhole = clusters.first { it >= start + length }
                val actual = read(file)
                for (track in all.keys) {
                    val expectedAfter = from.getValue(firstWhole).getValue(track)
                    val expectedBefore = all.getValue(track).dropLast(from.getValue(firstLost).getValue(track).size)
                    val samples = actual.getValue(track)
                    val where = "track $track, $length bytes at $start"
                    assertEquals(where, expectedBefore, samples.take(expectedBefore.size))
                    assertEquals(where, expectedAfter, samples.takeLast(expectedAfter.size))
                }
                cases++
                start += 1_009
            }
        }
        assertTrue("only $cases cases", cases > 200)
    }

    @Test fun `seeking into the damage lands behind it`() {
        val start = clusters[4]
        val file = intact.copyOf().also { it.fill(0, start, clusters[6] + 100) }
        val expected = read(intact, seekTo = clusters[7])
        assertEquals(expected, read(file, seekTo = start))
    }

    private fun clusterOffsets(): List<Int> {
        val offsets = mutableListOf<Int>()
        var from = 0
        while (true) {
            val rest = intact.copyOfRange(from, intact.size)
            val match = MatroskaExtractor.findClusterStart(rest, rest.size)
            if (match < 0) return offsets
            offsets += from + match
            from += match + 4
        }
    }

    private data class Sample(val timeUs: Long, val flags: Int, val size: Int)

    /** Samples per track id; [seekTo] first reads the header and index, then jumps like the player does. */
    private fun read(file: ByteArray, seekTo: Int? = null): Map<Int, List<Sample>> {
        val output = Output()
        val extractor = MatroskaExtractor(DefaultSubtitleParserFactory(), 0, null)
        extractor.init(output)
        fun inputAt(position: Long) =
            DefaultExtractorInput(Reader(file, position.toInt()), position, file.size.toLong())
        var input = inputAt(0)
        val holder = PositionHolder()
        var pendingSeek = seekTo
        while (true) {
            if (pendingSeek != null && output.seekMap != null) {
                extractor.seek(pendingSeek.toLong(), 0)
                output.tracks.values.forEach { it.samples.clear() }
                input = inputAt(pendingSeek.toLong())
                pendingSeek = null
            }
            when (extractor.read(input, holder)) {
                Extractor.RESULT_SEEK -> input = inputAt(holder.position)
                Extractor.RESULT_END_OF_INPUT -> return output.tracks.mapValues { it.value.samples.toList() }
            }
        }
    }

    private class Reader(private val data: ByteArray, private var position: Int) : DataReader {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - position)
            data.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }
    }

    private class Output : ExtractorOutput {
        val tracks = sortedMapOf<Int, Track>()
        var seekMap: SeekMap? = null
        override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { Track() }
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) { this.seekMap = seekMap }
    }

    private class Track : TrackOutput {
        val samples = mutableListOf<Sample>()
        override fun format(format: Format) = Unit
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            input.read(ByteArray(length), 0, length)
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
        override fun sampleMetadata(
            timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
        ) {
            samples += Sample(timeUs, flags, size)
        }
    }
}
