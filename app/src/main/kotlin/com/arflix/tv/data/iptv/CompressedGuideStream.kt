package com.arflix.tv.data.iptv

import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Opens a downloaded playlist or XMLTV guide, unpacking it when it is gzip (.gz)
 * or XZ (.xz) compressed. The format is detected from the first bytes, so a
 * compressed file served under a plain name still works; the file extension is
 * only used as a fallback when the magic bytes are missing.
 */
internal object CompressedGuideStream {

    enum class Format { PLAIN, GZIP, XZ }

    private val XZ_MAGIC = intArrayOf(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00)
    private const val MAGIC_BYTES = 6

    fun open(source: InputStream, url: String): InputStream {
        val buffered = source as? BufferedInputStream ?: BufferedInputStream(source)
        return when (detect(buffered, url)) {
            Format.GZIP -> GZIPInputStream(buffered)
            // XZ decoder memory is bounded by the dictionary size in the stream
            // header; guide files use the default (8 MiB) presets.
            Format.XZ -> BufferedInputStream(XZInputStream(buffered), 64 * 1024)
            Format.PLAIN -> buffered
        }
    }

    /** Reads the leading bytes without consuming them. */
    fun detect(buffered: BufferedInputStream, url: String): Format {
        buffered.mark(MAGIC_BYTES)
        val head = IntArray(MAGIC_BYTES) { -1 }
        for (i in 0 until MAGIC_BYTES) {
            val b = buffered.read()
            if (b < 0) break
            head[i] = b
        }
        buffered.reset()
        if (head[0] == 0x1F && head[1] == 0x8B) return Format.GZIP
        if (XZ_MAGIC.indices.all { head[it] == XZ_MAGIC[it] }) return Format.XZ
        // Only trust the extension when the body doesn't already look like text,
        // so a server that unpacks the file on the fly isn't decoded twice.
        val looksLikeText = head[0] == '<'.code || head[0] == '#'.code ||
            head[0] == 0xEF || head[0] == ' '.code || head[0] == '\n'.code || head[0] == '\r'.code
        if (looksLikeText || head[0] < 0) return Format.PLAIN
        val path = url.substringBefore('#').substringBefore('?').lowercase(Locale.US)
        return when {
            path.endsWith(".gz") -> Format.GZIP
            path.endsWith(".xz") -> Format.XZ
            else -> Format.PLAIN
        }
    }
}
