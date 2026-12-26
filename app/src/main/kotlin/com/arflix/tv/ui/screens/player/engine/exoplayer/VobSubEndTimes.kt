package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.text.SubtitleDecoderFactory
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SimpleSubtitleDecoder
import androidx.media3.extractor.text.Subtitle
import androidx.media3.extractor.text.SubtitleDecoder
import androidx.media3.extractor.text.SubtitleParser
import java.util.zip.Inflater

/**
 * Takes VobSub (DVD) pictures off the screen when they say so.
 *
 * Media3 shows every one of them for 5 seconds and ignores the end time inside the picture, so most
 * lines stayed about 2 seconds too long. Other subtitles are decoded as before.
 */
@OptIn(UnstableApi::class)
internal object VobSubAwareDecoders : SubtitleDecoderFactory {
    private val parsers = DefaultSubtitleParserFactory()

    override fun supportsFormat(format: Format): Boolean = SubtitleDecoderFactory.DEFAULT.supportsFormat(format)

    override fun createDecoder(format: Format): SubtitleDecoder =
        if (format.sampleMimeType == MimeTypes.APPLICATION_VOBSUB) {
            ParserDecoder(VobSubEndTimeParser(parsers.create(format)))
        } else {
            SubtitleDecoderFactory.DEFAULT.createDecoder(format)
        }

    private class ParserDecoder(private val parser: SubtitleParser) : SimpleSubtitleDecoder("VobSubDecoder") {
        override fun decode(data: ByteArray, length: Int, reset: Boolean): Subtitle {
            if (reset) parser.reset()
            return parser.parseToLegacySubtitle(data, 0, length)
        }
    }
}

/** Gives the pictures of [delegate] the display time they carry; without one its own time stays. */
@OptIn(UnstableApi::class)
internal class VobSubEndTimeParser(private val delegate: SubtitleParser) : SubtitleParser {
    private val packet = ParsableByteArray()
    private val inflated = ParsableByteArray()
    private val inflater = Inflater()

    override fun getCueReplacementBehavior(): Int = delegate.cueReplacementBehavior

    override fun reset() = delegate.reset()

    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>,
    ) {
        val displayTimeUs = displayTimeUs(data, offset, length)
        delegate.parse(data, offset, length, outputOptions) { cues ->
            output.accept(
                if (displayTimeUs == C.TIME_UNSET) cues
                else CuesWithTiming(cues.cues, cues.startTimeUs, displayTimeUs)
            )
        }
    }

    private fun displayTimeUs(data: ByteArray, offset: Int, length: Int): Long {
        packet.reset(data, offset + length)
        packet.position = offset
        return if (Util.maybeInflate(packet, inflated, inflater)) {
            vobSubDisplayTimeUs(inflated.data, 0, inflated.limit())
        } else {
            vobSubDisplayTimeUs(data, offset, length)
        }
    }
}

/** Longer than any line is shown: a damaged time, not a real one. */
private const val MAX_DISPLAY_TIME_US = 30_000_000L

/**
 * How long the picture in a VobSub packet is shown, or [C.TIME_UNSET] when it does not say.
 *
 * A packet holds the picture and then a chain of command blocks: when to run it (in units of 1024
 * ticks of 90 kHz), where the next one is, and the commands. The picture goes with command 2.
 */
internal fun vobSubDisplayTimeUs(data: ByteArray, offset: Int, length: Int): Long {
    val end = minOf(offset + length, data.size)
    fun byteAt(position: Int): Int = if (position in offset until end) data[position].toInt() and 0xFF else -1
    fun shortAt(position: Int): Int {
        val high = byteAt(position)
        val low = byteAt(position + 1)
        return if (high < 0 || low < 0) -1 else (high shl 8) or low
    }

    var block = shortAt(offset + 2)
    while (block >= 4) {
        val date = shortAt(offset + block)
        val next = shortAt(offset + block + 2)
        if (date < 0 || next < 0) return C.TIME_UNSET
        var position = offset + block + 4
        while (true) {
            position += when (byteAt(position)) {
                2 -> {
                    val timeUs = date * 1024L * 1_000_000L / 90_000L
                    return if (timeUs in 1..MAX_DISPLAY_TIME_US) timeUs else C.TIME_UNSET
                }
                0, 1 -> 1
                3, 4 -> 3 // Colours, transparency.
                5 -> 7 // Place on the screen.
                6 -> 5 // Where the picture's lines start.
                7 -> 1 + shortAt(position + 1).coerceAtLeast(2) // Colour changes, with their size.
                else -> break
            }
        }
        // The last block points at itself.
        if (next <= block) return C.TIME_UNSET
        block = next
    }
    return C.TIME_UNSET
}
