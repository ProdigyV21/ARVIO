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
import androidx.media3.extractor.text.SubtitleParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * A jump into the middle of a subtitle has to show it. The fixture
 * (scripts/test-fixtures/mkv_subtitles_across_keyframes.py) has keyframes at 5, 10, 15... seconds
 * and lines at 3-6, 8-11, 13-16..., in a PGS (2), a VobSub (3) and an SRT (4) track.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MatroskaSubtitleJumpTest {

    private val file: ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("mkv/subtitles_across_keyframes.mkv")).readBytes()

    @Test fun `stock media3 misses a subtitle that is already on screen, which is the bug`() {
        val stock = androidx.media3.extractor.mkv.MatroskaExtractor(RawSubtitles, 0)
        val result = jump(stock, targetMs = 15_500)

        assertEquals(listOf(18_000L), result.timesMs(VOBSUB).take(1))
    }

    @Test fun `a jump brings back the picture or line on screen`() {
        val plain = jump(arvio(selected = C.INDEX_UNSET), targetMs = 15_500)
        for (track in listOf(PGS, VOBSUB, SRT)) {
            for (skipLimit in listOf(512 * 1024, 0)) {
                val expected = readAll().samples(track).first { it.timeMs == 13_000L }
                val result = jump(arvio(track, skipLimit), targetMs = 15_500)
                val first = result.samples(track).first()

                assertEquals("track $track", 13_000L, first.timeMs)
                assertArrayEquals("track $track", expected.data, first.data)
                assertTrue("track $track", first.isKeyframe)
                assertEquals("only that one, track $track", 1, result.timesMs(track).count { it < 15_000 })
                assertEquals("video starts where it did", plain.timesMs(VIDEO), result.timesMs(VIDEO))
                assertEquals("requests, track $track", if (skipLimit == 0) 2 else 1, result.requests)
            }
        }
    }

    @Test fun `everything else is the same as without it`() {
        val plain = jump(arvio(selected = C.INDEX_UNSET), targetMs = 15_500)
        val withLine = jump(arvio(PGS), targetMs = 15_500)

        for (track in listOf(VIDEO, VOBSUB, SRT)) {
            assertEquals("track $track", plain.timesMs(track), withLine.timesMs(track))
        }
        assertEquals(listOf(13_000L) + plain.timesMs(PGS), withLine.timesMs(PGS))
    }

    @Test fun `other subtitle tracks are left alone`() {
        val result = jump(arvio(PGS), targetMs = 15_500)

        assertEquals(18_000L, result.timesMs(VOBSUB).first())
        assertEquals(18_000L, result.timesMs(SRT).first())
    }

    @Test fun `a jump costs nothing extra when no subtitle is missed`() {
        val keyframe = jump(arvio(selected = C.INDEX_UNSET), targetMs = 15_500).startPosition

        assertEquals("the line starts after the keyframe",
            jump(arvio(selected = C.INDEX_UNSET), targetMs = 18_500).startPosition,
            jump(arvio(PGS), targetMs = 18_500).startPosition)
        assertEquals("the line has ended", keyframe, jump(arvio(SRT), targetMs = 16_500).startPosition)
        assertEquals("the end is read anyway", keyframe, jump(arvio(PGS), targetMs = 16_500).startPosition)
        assertEquals("no such track", keyframe, jump(arvio(selected = 9), targetMs = 15_500).startPosition)
    }

    @Test fun `a wrong index only costs the subtitle`() {
        // Same length, but no block at any indexed place: the block ids after each header differ.
        val broken = file.copyOf()
        val start = jump(arvio(PGS), targetMs = 15_500).startPosition.toInt()
        for (i in start until start + 8) if (broken[i] == 0xA3.toByte()) broken[i] = 0xEC.toByte()
        val result = jump(arvio(PGS), targetMs = 15_500, data = broken)

        val plain = jump(arvio(selected = C.INDEX_UNSET), targetMs = 15_500)
        for (track in listOf(VIDEO, PGS, VOBSUB, SRT)) {
            assertEquals("track $track", plain.timesMs(track), result.timesMs(track))
        }
    }

    @Test fun `block starts are recognised by their track`() {
        val simple = bytes(0xA3, 0x85, 0x82, 0x01, 0x02, 0x00, 0x55)
        val group = bytes(0xA0, 0x8A, 0x9B, 0x81, 0x10, 0xA1, 0x85, 0x82, 0xFF, 0xFE, 0x00, 0x55)

        assertArrayEquals(longArrayOf(7, 0x0102), MatroskaExtractor.parseBlockStart(simple, 0, simple.size, 2))
        assertArrayEquals(longArrayOf(12, -2), MatroskaExtractor.parseBlockStart(group, 0, group.size, 2))
        assertNull(MatroskaExtractor.parseBlockStart(simple, 0, simple.size, 3))
        assertNull(MatroskaExtractor.parseBlockStart(simple, 1, simple.size, 2))
        for (limit in 0 until 6) assertNull(MatroskaExtractor.parseBlockStart(simple, 0, limit, 2))
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun arvio(selected: Int, skipLimit: Int = 512 * 1024) =
        MatroskaExtractor(RawSubtitles, /* flags= */ 0, /* dolbyVisionSampleTransformer= */ null).apply {
            setSelectedSubtitleTrack { selected }
            maxCatchUpSkipBytes = skipLimit
        }

    private class Sample(val timeMs: Long, val isKeyframe: Boolean, val data: ByteArray)

    private class Result(val output: RecordingOutput, val startPosition: Long, val requests: Int) {
        fun samples(track: Int): List<Sample> = output.tracks.getValue(track).samples
        fun timesMs(track: Int): List<Long> = samples(track).map { it.timeMs }
    }

    private fun readAll(): Result = jump(arvio(C.INDEX_UNSET), targetMs = 0)

    /** Reads up to the index, jumps like ProgressiveMediaPeriod does, and reads to the end. */
    private fun jump(extractor: Extractor, targetMs: Long, data: ByteArray = file): Result {
        val output = RecordingOutput()
        val holder = PositionHolder()
        extractor.init(output)
        var input = inputAt(data, 0)
        while (output.seekMap == null) {
            if (extractor.read(input, holder) == Extractor.RESULT_SEEK) input = inputAt(data, holder.position)
        }
        val start = output.seekMap!!.getSeekPoints(targetMs * 1_000).first.position
        extractor.seek(start, targetMs * 1_000)
        output.tracks.values.forEach { it.samples.clear() }
        input = inputAt(data, start)
        var requests = 1
        while (true) {
            when (extractor.read(input, holder)) {
                Extractor.RESULT_SEEK -> {
                    input = inputAt(data, holder.position)
                    requests++
                }
                Extractor.RESULT_END_OF_INPUT -> return Result(output, start, requests)
            }
        }
    }

    private fun inputAt(data: ByteArray, position: Long) =
        DefaultExtractorInput(ByteArrayReader(data, position.toInt()), position, data.size.toLong())

    private object RawSubtitles : SubtitleParser.Factory {
        override fun supportsFormat(format: Format) = false
        override fun getCueReplacementBehavior(format: Format) = error("not parsed")
        override fun create(format: Format) = error("not parsed")
    }

    private class ByteArrayReader(private val data: ByteArray, private var position: Int) : DataReader {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= data.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, data.size - position)
            data.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }
    }

    private class RecordingOutput : ExtractorOutput {
        val tracks = mutableMapOf<Int, RecordingTrack>()
        var seekMap: SeekMap? = null
        override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { RecordingTrack() }
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) { this.seekMap = seekMap }
    }

    private class RecordingTrack : TrackOutput {
        val samples = mutableListOf<Sample>()
        private var written = ByteArray(0)
        override fun format(format: Format) = Unit
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val buffer = ByteArray(length)
            val read = input.read(buffer, 0, length)
            if (read != C.RESULT_END_OF_INPUT) written += buffer.copyOf(read)
            return read
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            val buffer = ByteArray(length)
            data.readBytes(buffer, 0, length)
            written += buffer
        }
        override fun sampleMetadata(
            timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
        ) {
            val end = written.size - offset
            samples += Sample(timeUs / 1_000, flags and C.BUFFER_FLAG_KEY_FRAME != 0, written.copyOfRange(end - size, end))
            written = written.copyOfRange(end, written.size)
        }
    }

    private companion object {
        const val VIDEO = 1
        const val PGS = 2
        const val VOBSUB = 3
        const val SRT = 4
    }
}
