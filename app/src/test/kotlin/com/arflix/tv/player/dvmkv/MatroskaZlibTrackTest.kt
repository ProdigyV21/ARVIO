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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.DeflaterOutputStream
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
 * MKV tracks can be zlib-compressed (ContentCompAlgo 0), mostly picture subtitles. media3 refuses the
 * whole movie because of one such track. Compressed and plain files must give the same samples.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MatroskaZlibTrackTest {

    @Test fun `stock media3 refuses the file, which is the bug`() {
        val stock = androidx.media3.extractor.mkv.MatroskaExtractor(DefaultSubtitleParserFactory())
        val error = assertThrows(IOException::class.java) { readAll(movie("S_HDMV/PGS", Zlib.ON), stock) }
        assertTrue(error.message, error.message!!.contains("ContentCompAlgo 0 not supported"))
    }

    @Test fun `a real file with all its tracks compressed gives the same samples`() {
        for (name in listOf("no_cues.mkv", "cues_hevc.mkv")) {
            val plain = checkNotNull(javaClass.classLoader!!.getResourceAsStream("mkv/$name")).readBytes()
            assertSameSamples(name, plain, compressAllTracks(plain))
        }
    }

    @Test fun `every kind of track is unpacked`() {
        for (codec in CODECS) assertSameSamples(codec, movie(codec, Zlib.OFF), movie(codec, Zlib.ON))
    }

    @Test fun `subtitles still work when they are parsed while reading`() {
        for (codec in listOf("S_TEXT/UTF8", "S_TEXT/ASS")) {
            assertSameSamples(codec, movie(codec, Zlib.OFF), movie(codec, Zlib.ON), flags = 0)
        }
    }

    @Test fun `several samples in one block are unpacked one by one`() {
        for (codec in listOf("A_AC3", "A_DTS", "A_TRUEHD")) {
            assertSameSamples(codec, movie(codec, Zlib.OFF, laced = true), movie(codec, Zlib.ON, laced = true))
        }
    }

    @Test fun `zlib is the default when the file does not name the algorithm`() {
        assertSameSamples("default", movie("S_HDMV/PGS", Zlib.OFF), movie("S_HDMV/PGS", Zlib.UNNAMED))
    }

    @Test fun `a lost connection resumes inside a compressed track`() {
        val file = movie("A_AC3", Zlib.ON)
        val expected = readAll(file)
        for (failAt in 300 until file.size step 97) assertEquals("at $failAt", expected, readAll(file, failAt = failAt))
    }

    @Test fun `a sample larger than the first buffer is unpacked`() {
        val big = listOf(ByteArray(3_000_000) { (it / 1000).toByte() })
        assertSameSamples("big", movie("S_HDMV/PGS", Zlib.OFF, big), movie("S_HDMV/PGS", Zlib.ON, big))
    }

    @Test fun `random damage in compressed samples never crashes or hangs`() {
        val file = movie("A_AC3", Zlib.ON)
        for (seed in 1..200) {
            val random = Random(seed)
            val damaged = file.copyOf()
            repeat(20) { damaged[random.nextInt(file.size / 2, file.size)] = random.nextInt().toByte() }
            try {
                readAll(damaged)
            } catch (_: IOException) {
                // A proper error, which the player handles.
            }
        }
    }

    private fun assertSameSamples(
        name: String, plain: ByteArray, compressed: ByteArray, flags: Int = RAW_SUBTITLES,
    ) {
        val expected = readAll(plain, extractor(flags))
        assertTrue("$name: no samples", expected.values.any { it.isNotEmpty() })
        assertEquals(name, expected, readAll(compressed, extractor(flags)))
    }

    private fun extractor(flags: Int = RAW_SUBTITLES) =
        MatroskaExtractor(DefaultSubtitleParserFactory(), flags, null)

    // Reading

    private data class Sample(val timeUs: Long, val flags: Int, val data: List<Byte>)

    private fun readAll(
        file: ByteArray, extractor: Extractor = extractor(), failAt: Int = -1,
    ): Map<Int, List<Sample>> {
        val tracks = mutableMapOf<Int, Track>()
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { Track() }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        var fail = failAt
        fun inputAt(position: Long) = DefaultExtractorInput(object : DataReader {
            var at = position.toInt()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (fail in 0..at) throw ConnectionLost()
                if (at >= file.size) return C.RESULT_END_OF_INPUT
                val limit = if (fail > at) fail - at else 1000
                val count = minOf(length, file.size - at, limit, 1000)
                file.copyInto(buffer, offset, at, at + count)
                at += count
                return count
            }
        }, position, file.size.toLong())
        var input = inputAt(0)
        val holder = PositionHolder()
        while (true) {
            try {
                when (extractor.read(input, holder)) {
                    Extractor.RESULT_SEEK -> input = inputAt(holder.position)
                    Extractor.RESULT_END_OF_INPUT -> break
                }
            } catch (e: ConnectionLost) {
                fail = -1
                input = inputAt(input.position)
            }
        }
        extractor.release()
        return tracks.mapValues { it.value.samples }
    }

    private class ConnectionLost : IOException()

    private class Track : TrackOutput {
        val samples = mutableListOf<Sample>()
        private var written = ByteArrayOutputStream()
        override fun format(format: Format) = Unit
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val buffer = ByteArray(length)
            val count = input.read(buffer, 0, length)
            if (count > 0) written.write(buffer, 0, count)
            return count
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            val buffer = ByteArray(length)
            data.readBytes(buffer, 0, length)
            written.write(buffer, 0, length)
        }
        override fun sampleMetadata(
            timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
        ) {
            val all = written.toByteArray()
            samples += Sample(timeUs, flags, all.copyOfRange(all.size - offset - size, all.size - offset).toList())
        }
    }

    // Writing

    private enum class Zlib { OFF, ON, UNNAMED }

    private fun samplesFor(codec: String): List<ByteArray> = List(24) { i ->
        when {
            codec.startsWith("S_TEXT") -> (if (codec.endsWith("ASS")) "$i,0,Default,,0,0,0,,Line $i" else "Line $i").toByteArray()
            else -> ByteArray(200 + i * 37) { (it * (i + 1) / 5).toByte() }.also {
                // The sync words that the DTS and TrueHD code looks for in the first bytes.
                if (codec == "A_DTS") byteArrayOf(0x7F, 0xFE.toByte(), 0x80.toByte(), 1).copyInto(it)
                if (codec == "A_TRUEHD") byteArrayOf(0xF8.toByte(), 0x72, 0x6F, 0xBA.toByte()).copyInto(it, 4)
            }
        }
    }

    /** A small MKV with one track of [codec]. */
    private fun movie(
        codec: String, zlib: Zlib, samples: List<ByteArray> = samplesFor(codec), laced: Boolean = false,
    ): ByteArray {
        val type = if (codec.startsWith("S_")) 0x11 else 2
        val private = when (codec) {
            "S_TEXT/ASS" -> el(0x63A2, ASS_HEADER.toByteArray())
            "S_VOBSUB" -> el(0x63A2, "size: 720x576\n".toByteArray())
            "S_DVBSUB" -> el(0x63A2, byteArrayOf(0, 1, 0, 1, 0x10))
            else -> ByteArray(0)
        }
        val audio = if (type == 2) el(0xE1, el(0xB5, byteArrayOf(0x47, 0x3B, 0x80.toByte(), 0)) + el(0x9F, byteArrayOf(2))) else ByteArray(0)
        val track = el(0xAE, el(0xD7, byteArrayOf(1)) + el(0x83, byteArrayOf(type.toByte())) +
            el(0x86, codec.toByteArray()) + private + audio + encodings(zlib))
        val packed = samples.map { if (zlib == Zlib.OFF) it else deflate(it) }
        val cluster = el(0x1F43B675, el(0xE7, byteArrayOf(0)) + (if (laced) packed.chunked(8) else packed.map { listOf(it) })
            .mapIndexed { i, group ->
                val time = i * 100
                val header = byteArrayOf(0x81.toByte(), (time shr 8).toByte(), time.toByte(), if (laced) 2 else 0)
                el(0xA0, el(0xA1, header + (if (laced) xiphLacing(group) else ByteArray(0)) + group.reduce(ByteArray::plus)) +
                    el(0x9B, byteArrayOf(50)))
            }.reduce(ByteArray::plus))
        val info = el(0x1549A966, el(0x2AD7B1, byteArrayOf(0x0F, 0x42, 0x40)))
        return el(0x1A45DFA3, el(0x4282, "matroska".toByteArray())) + el(0x18538067, info + el(0x1654AE6B, track) + cluster)
    }

    private fun xiphLacing(group: List<ByteArray>): ByteArray = byteArrayOf((group.size - 1).toByte()) +
        group.dropLast(1).flatMap { s -> List(s.size / 255) { 255.toByte() } + (s.size % 255).toByte() }

    private fun encodings(zlib: Zlib): ByteArray = when (zlib) {
        Zlib.OFF -> ByteArray(0)
        Zlib.ON -> el(0x6D80, el(0x6240, el(0x5034, el(0x4254, byteArrayOf(0)))))
        Zlib.UNNAMED -> el(0x6D80, el(0x6240, el(0x5034, ByteArray(0))))
    }

    private fun compressAllTracks(file: ByteArray): ByteArray = rewrite(file, 0, file.size)

    /** Copies the elements, compressing blocks. Drops the index, whose positions no longer match. */
    private fun rewrite(file: ByteArray, start: Int, end: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var at = start
        while (at < end) {
            val idLength = Integer.numberOfLeadingZeros(file[at].toInt() and 0xFF) - 23
            val id = (0 until idLength).fold(0L) { v, i -> v shl 8 or (file[at + i].toLong() and 0xFF) }.toInt()
            val sizeAt = at + idLength
            val sizeLength = Integer.numberOfLeadingZeros(file[sizeAt].toInt() and 0xFF) - 23
            val coded = (0 until sizeLength).fold(0L) { v, i -> v shl 8 or (file[sizeAt + i].toLong() and 0xFF) }
            val from = sizeAt + sizeLength
            val to = from + (coded and ((1L shl 7 * sizeLength) - 1)).toInt()
            when (id) {
                0x18538067, 0x1654AE6B, 0x1F43B675, 0xA0 -> out.write(el(id, rewrite(file, from, to)))
                0xAE -> out.write(el(id, file.copyOfRange(from, to) + encodings(Zlib.ON)))
                0xA1, 0xA3 -> {
                    check(file[from + 3].toInt() and 6 == 0) { "laced fixture" }
                    out.write(el(id, file.copyOfRange(from, from + 4) + deflate(file.copyOfRange(from + 4, to))))
                }
                0x114D9B74, 0x1C53BB6B, 0xEC -> Unit
                else -> out.write(file, at, to - at)
            }
            at = to
        }
        return out.toByteArray()
    }

    private fun deflate(data: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(data) } }.toByteArray()

    private fun el(id: Int, payload: ByteArray): ByteArray {
        val idBytes = (3 downTo 0).map { (id ushr it * 8).toByte() }.dropWhile { it == 0.toByte() }.toByteArray()
        val size = ByteArray(8) { if (it == 0) 1 else (payload.size.toLong() ushr (7 - it) * 8).toByte() }
        return idBytes + size + payload
    }

    private companion object {
        const val RAW_SUBTITLES = MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA
        val CODECS = listOf(
            "S_VOBSUB", "S_HDMV/PGS", "S_DVBSUB", "S_TEXT/UTF8", "S_TEXT/ASS",
            "A_AC3", "A_EAC3", "A_DTS", "A_TRUEHD", "A_MPEG/L3",
        )
        const val ASS_HEADER = "[Script Info]\n[V4+ Styles]\nFormat: Name\nStyle: Default\n[Events]\n" +
            "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
    }
}
