package com.arflix.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.arflix.tv.ui.screens.player.engine.exoplayer.VobSubEndTimeParser
import com.arflix.tv.ui.screens.player.engine.exoplayer.embeddedTrackNumber
import com.arflix.tv.ui.screens.player.engine.exoplayer.vobSubDisplayTimeUs
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** VobSub pictures stayed 5 seconds whatever their own end time said. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class VobSubEndTimeTest {

    /** A picture that ffmpeg made to be shown for 3 seconds (263 x 1024 ticks of 90 kHz). */
    private val packet = hex(
        "003f00210f200f201250de1250de1250de0f200f200f201250de1250de0f200f2000000039030040" +
        "040ff0050820bd0960a1060004001301ff0107003902ff"
    )
    private val threeSecondsUs = 263L * 1024 * 1_000_000 / 90_000

    @Test fun `media3 shows every picture for 5 seconds, which is the bug`() {
        assertEquals(5_000_000L, parse(stockParser(), packet).durationUs)
    }

    @Test fun `a picture goes at its own end time`() {
        val shown = parse(VobSubEndTimeParser(stockParser()), packet)

        assertEquals(threeSecondsUs, shown.durationUs)
        assertEquals(1, shown.cues.size)
    }

    @Test fun `a compressed picture too`() {
        val compressed = ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(packet) } }

        val shown = parse(VobSubEndTimeParser(stockParser()), compressed.toByteArray())

        assertEquals(threeSecondsUs, shown.durationUs)
        assertEquals(1, shown.cues.size)
    }

    @Test fun `it reads from the given place in a larger buffer`() {
        val padded = ByteArray(7) { 0x55 } + packet + ByteArray(5) { 0x55 }

        assertEquals(threeSecondsUs, vobSubDisplayTimeUs(padded, 7, packet.size))
    }

    @Test fun `without a usable end time the 5 seconds stay`() {
        val commands = packet.indexOfStop()
        val noStop = packet.copyOf().also { it[commands + 4] = 0xFF.toByte() }
        val atOnce = packet.copyOf().also { it[commands] = 0; it[commands + 1] = 0 }
        val absurd = packet.copyOf().also { it[commands] = 0xFF.toByte(); it[commands + 1] = 0xFF.toByte() }

        for (odd in listOf(noStop, atOnce, absurd)) {
            assertEquals(C.TIME_UNSET, vobSubDisplayTimeUs(odd, 0, odd.size))
            assertEquals(5_000_000L, parse(VobSubEndTimeParser(stockParser()), odd).durationUs)
        }
        for (length in 0 until commands + 5) {
            assertEquals("cut at $length", C.TIME_UNSET, vobSubDisplayTimeUs(packet.copyOf(length), 0, length))
        }
    }

    @Test fun `only the film's own tracks count as embedded`() {
        assertEquals(3, embeddedTrackNumber("3"))
        assertEquals(3, embeddedTrackNumber("0:3"))
        assertEquals(12, embeddedTrackNumber("0:0:12"))
        for (other in listOf(null, "", "1:3", "0:arvio-addon-sub:prov|3", "0:1:3")) {
            assertNull("$other", embeddedTrackNumber(other))
        }
    }

    /** Where the last command block starts, the one with the end time. */
    private fun ByteArray.indexOfStop(): Int {
        val first = ((this[2].toInt() and 0xFF) shl 8) or (this[3].toInt() and 0xFF)
        return ((this[first + 2].toInt() and 0xFF) shl 8) or (this[first + 3].toInt() and 0xFF)
    }

    private fun stockParser(): SubtitleParser = DefaultSubtitleParserFactory().create(
        Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_VOBSUB)
            .setInitializationData(listOf(IDX.toByteArray()))
            .build()
    )

    private fun parse(parser: SubtitleParser, data: ByteArray): CuesWithTiming {
        val shown = mutableListOf<CuesWithTiming>()
        parser.parse(data, 0, data.size, SubtitleParser.OutputOptions.allCues()) { shown += it }
        return shown.single()
    }

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val IDX = "size: 320x180\npalette: 000000, 0000ff, 00ff00, ff0000, ffff00, ff00ff, 00ffff, ffffff, " +
            "808000, 8080ff, 800080, 80ff80, 008080, ff8080, 555555, aaaaaa\n"
    }
}
