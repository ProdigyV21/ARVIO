package com.arflix.tv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class CompressedGuideStreamTest {

    private val xmltv = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n")
        repeat(500) { i ->
            append("<channel id=\"ch$i.pt\"><display-name>Canal $i</display-name></channel>\n")
            append("<programme start=\"20261221180000 +0000\" stop=\"20261221190000 +0000\" channel=\"ch$i.pt\">")
            append("<title>Notícias $i</title></programme>\n")
        }
        append("</tv>\n")
    }

    private fun xz(text: String): ByteArray = ByteArrayOutputStream().also { out ->
        XZOutputStream(out, LZMA2Options()).use { it.write(text.toByteArray()) }
    }.toByteArray()

    private fun gzip(text: String): ByteArray = ByteArrayOutputStream().also { out ->
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
    }.toByteArray()

    private fun read(bytes: ByteArray, url: String): String =
        CompressedGuideStream.open(ByteArrayInputStream(bytes), url).bufferedReader().use { it.readText() }

    private fun detect(bytes: ByteArray, url: String) =
        CompressedGuideStream.detect(BufferedInputStream(ByteArrayInputStream(bytes)), url)

    @Test
    fun xzGuideIsUnpacked() {
        assertEquals(xmltv, read(xz(xmltv), "https://example.com/epg.xml.xz"))
    }

    @Test
    fun xzIsDetectedFromBytesWithoutExtension() {
        val bytes = xz(xmltv)
        assertEquals(CompressedGuideStream.Format.XZ, detect(bytes, "https://example.com/guide?token=1"))
        assertEquals(xmltv, read(bytes, "https://example.com/guide?token=1"))
    }

    @Test
    fun gzipStillWorks() {
        assertEquals(xmltv, read(gzip(xmltv), "https://example.com/epg.xml.gz"))
        assertEquals(xmltv, read(gzip(xmltv), "https://example.com/epg.php"))
    }

    @Test
    fun plainGuidePassesThroughEvenWithCompressedExtension() {
        // Some servers unpack on the fly but keep the .xz/.gz name.
        assertEquals(xmltv, read(xmltv.toByteArray(), "https://example.com/epg.xml.xz"))
        assertEquals(xmltv, read(xmltv.toByteArray(), "https://example.com/epg.xml.gz"))
        assertEquals(xmltv, read(xmltv.toByteArray(), "https://example.com/epg.xml"))
    }

    @Test
    fun streamIsNotConsumedByDetection() {
        val buffered = BufferedInputStream(ByteArrayInputStream(xz(xmltv)))
        CompressedGuideStream.detect(buffered, "")
        assertEquals(0xFD, buffered.read())
    }

    @Test
    fun emptyBodyIsPlain() {
        assertEquals(CompressedGuideStream.Format.PLAIN, detect(ByteArray(0), "https://example.com/epg.xml.xz"))
        assertEquals("", read(ByteArray(0), "https://example.com/epg.xml.xz"))
    }
}
