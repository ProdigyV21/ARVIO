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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * Issue #1219: seeking forward in an MKV without Cues restarted the video at 0:00, because media3
 * marks such files unseekable. The fixture is a 40 s H.264/AAC MKV with ~2 s clusters whose Cues
 * were turned into a Void element (scripts/test-fixtures/mkv_strip_cues.py).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MatroskaIndexlessSeekTest {

    private val file: ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("mkv/no_cues.mkv")).readBytes()

    @Test fun `stock media3 cannot seek in an MKV without Cues, which is the bug`() {
        val output = RecordingOutput()
        val extractor = androidx.media3.extractor.mkv.MatroskaExtractor(DefaultSubtitleParserFactory())
        readUntilSeekMap(extractor, output)

        assertFalse(output.seekMap!!.isSeekable)
    }

    @Test fun `ARVIO's extractor seeks in an MKV without Cues`() {
        val output = RecordingOutput()
        val extractor = arvioExtractor()
        readUntilSeekMap(extractor, output)
        val seekMap = output.seekMap!!

        assertTrue(seekMap.isSeekable)
        assertEquals(40.0, seekMap.durationUs / 1_000_000.0, 0.2)
    }

    @Test fun `a seek lands on a keyframe near the target, not at the start`() {
        for (targetS in listOf(10L, 20L, 33L)) {
            val firstKeyframeUs = firstVideoKeyframeAfterSeek(targetS * 1_000_000)
            val landedS = firstKeyframeUs / 1_000_000.0
            assertTrue("target ${targetS}s landed at ${landedS}s", landedS in (targetS - 6.0)..(targetS + 0.5))
        }
    }

    @Test fun `seeking back to the start plays from the first frame`() {
        assertEquals(0L, firstVideoKeyframeAfterSeek(0))
    }

    @Test fun `cluster detection needs a valid header, not just the ID bytes`() {
        val fake = byteArrayOf(0x1F, 0x43, 0xB6.toByte(), 0x75, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val real = byteArrayOf(0x55, 0x1F, 0x43, 0xB6.toByte(), 0x75, 0x88.toByte(), 0xE7.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)

        assertEquals(-1, MatroskaExtractor.findClusterStart(fake, fake.size))
        assertEquals(1, MatroskaExtractor.findClusterStart(real, real.size))
    }

    private fun arvioExtractor() =
        MatroskaExtractor(DefaultSubtitleParserFactory(), /* flags= */ 0, /* dolbyVisionSampleTransformer= */ null)

    private fun readUntilSeekMap(extractor: Extractor, output: RecordingOutput) {
        extractor.init(output)
        var input = DefaultExtractorInput(ByteArrayReader(file, 0), 0, file.size.toLong())
        val holder = PositionHolder()
        while (output.seekMap == null) {
            when (extractor.read(input, holder)) {
                Extractor.RESULT_SEEK -> input = DefaultExtractorInput(
                    ByteArrayReader(file, holder.position.toInt()), holder.position, file.size.toLong(),
                )
                Extractor.RESULT_END_OF_INPUT -> error("no seek map")
            }
        }
    }

    /** Reads the file, seeks like ProgressiveMediaPeriod does, returns the first video keyframe time. */
    private fun firstVideoKeyframeAfterSeek(targetUs: Long): Long {
        val output = RecordingOutput()
        val extractor = arvioExtractor()
        readUntilSeekMap(extractor, output)
        val position = output.seekMap!!.getSeekPoints(targetUs).first.position
        extractor.seek(position, targetUs)
        output.clearSamples()
        var input = DefaultExtractorInput(ByteArrayReader(file, position.toInt()), position, file.size.toLong())
        val holder = PositionHolder()
        while (true) {
            output.videoKeyframes().firstOrNull()?.let { return it }
            when (extractor.read(input, holder)) {
                Extractor.RESULT_SEEK -> input = DefaultExtractorInput(
                    ByteArrayReader(file, holder.position.toInt()), holder.position, file.size.toLong(),
                )
                Extractor.RESULT_END_OF_INPUT -> error("no keyframe after seek to $targetUs")
            }
        }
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
        val tracks = mutableListOf<RecordingTrack>()
        var seekMap: SeekMap? = null
        override fun track(id: Int, type: Int): TrackOutput =
            tracks.firstOrNull { it.id == id } ?: RecordingTrack(id, type).also { tracks += it }
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) { this.seekMap = seekMap }
        fun clearSamples() = tracks.forEach { it.keyframesUs.clear() }
        fun videoKeyframes(): List<Long> =
            tracks.filter { MimeTypes.isVideo(it.format?.sampleMimeType) }.flatMap { it.keyframesUs }
    }

    private class RecordingTrack(val id: Int, val type: Int) : TrackOutput {
        var format: Format? = null
        val keyframesUs = mutableListOf<Long>()
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val read = input.read(ByteArray(length), 0, length)
            return if (read == C.RESULT_END_OF_INPUT && allowEndOfInput) C.RESULT_END_OF_INPUT else read
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
        override fun sampleMetadata(
            timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
        ) {
            if (flags and C.BUFFER_FLAG_KEY_FRAME != 0) keyframesUs += timeUs
        }
    }
}
