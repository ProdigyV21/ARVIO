package com.arflix.tv.ui.screens.tv.live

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
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.common.util.TimestampAdjuster
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import kotlin.math.min

/**
 * Issue #1141: DVB broadcast MPEG-TS (TVHeadend "pass" profile, Freeview HD) carries AAC in
 * LATM/LOAS with StreamMuxConfig audioMuxVersion 1. The fixture is 2 s of H.264 + AAC-LATM
 * (version 1), made with ffmpeg plus a small ADTS-to-LOAS script; ffmpeg decodes its audio fine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class IptvLatmAudioTest {

    private val fixture: ByteArray =
        checkNotNull(javaClass.classLoader!!.getResourceAsStream("iptv/dvb_latm_v1.ts")).use { it.readBytes() }

    @Test
    fun `stock media3 never gets an audio format for LATM version 1`() {
        // Documents the upstream bug the fix works around: without a format the player never prepares.
        val output = extract(tsExtractor(DefaultTsPayloadReaderFactory(FLAGS)))
        assertThat(output.audio()?.format).isNull()
        assertThat(output.video()?.format).isNotNull()
    }

    @Test
    fun `iptv extractors give LATM version 1 audio a format and samples`() {
        val output = extract(tsExtractor(IptvTsPayloadReaderFactory(FLAGS)))
        val audio = checkNotNull(output.audio())
        val format = checkNotNull(audio.format)
        assertThat(format.sampleMimeType).isEqualTo(MimeTypes.AUDIO_AAC)
        assertThat(format.sampleRate).isEqualTo(48_000)
        assertThat(format.channelCount).isEqualTo(2)
        assertThat(format.initializationData).hasSize(1)
        // AAC-LC, 48 kHz, stereo AudioSpecificConfig.
        assertThat(format.initializationData[0].toList()).containsExactly(0x11.toByte(), 0x90.toByte()).inOrder()
        // 2 s of 1024-sample frames at 48 kHz, minus what the encoder trims.
        assertThat(audio.sampleTimesUs.size).isAtLeast(85)
        val steps = audio.sampleTimesUs.zipWithNext { a, b -> b - a }.filter { it > 0 }
        assertThat(steps.min()).isAtLeast(21_000L)
        assertThat(checkNotNull(output.video()).sampleTimesUs.size).isAtLeast(45)
    }

    // Same TS extractor IptvProgressiveExtractorsFactory builds. (DefaultExtractorsFactory itself
    // is not used here: it loads native extension libraries that the JVM test runner lacks.)
    private fun tsExtractor(payloadReaders: TsPayloadReader.Factory): Extractor = TsExtractor(
        TsExtractor.MODE_SINGLE_PMT,
        0,
        SubtitleParser.Factory.UNSUPPORTED,
        TimestampAdjuster(0),
        payloadReaders,
        TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES,
    )

    private fun extract(extractor: Extractor): FakeOutput {
        val output = FakeOutput()
        extractor.init(output)
        val reader = ByteReader(fixture)
        // Unknown length, like a live stream: the extractor then never asks to seek for the duration.
        val input = DefaultExtractorInput(reader, 0, C.LENGTH_UNSET.toLong())
        assertThat(extractor.sniff(input)).isTrue()
        input.resetPeekPosition()
        val holder = PositionHolder()
        var result = Extractor.RESULT_CONTINUE
        while (result == Extractor.RESULT_CONTINUE) result = extractor.read(input, holder)
        assertThat(result).isEqualTo(Extractor.RESULT_END_OF_INPUT)
        return output
    }

    private companion object {
        const val FLAGS = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
    }

    private class ByteReader(private val data: ByteArray) : DataReader {
        private var position = 0
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= data.size) return C.RESULT_END_OF_INPUT
            val n = min(length, data.size - position)
            System.arraycopy(data, position, buffer, offset, n)
            position += n
            return n
        }
    }

    private class FakeTrack(val type: Int) : TrackOutput {
        var format: Format? = null
        val sampleTimesUs = mutableListOf<Long>()
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val scratch = ByteArray(length)
            return input.read(scratch, 0, length)
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            sampleTimesUs += timeUs
        }
    }

    private class FakeOutput : ExtractorOutput {
        val tracks = mutableListOf<FakeTrack>()
        override fun track(id: Int, type: Int): TrackOutput = FakeTrack(type).also { tracks += it }
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) = Unit
        fun audio() = tracks.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
        fun video() = tracks.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
    }
}
