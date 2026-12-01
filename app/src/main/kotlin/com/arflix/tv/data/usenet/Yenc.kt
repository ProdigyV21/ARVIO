package com.arflix.tv.data.usenet

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/**
 * One decoded yEnc article.
 *
 * [fileSize] is the whole file's size from `=ybegin size=`; [begin] is this part's 0-based offset
 * in that file (from `=ypart begin=`, which counts from 1). A single-part post has no `=ypart`
 * and starts at 0.
 */
class YencPart(
    val name: String,
    val fileSize: Long,
    val part: Int,
    val begin: Long,
    val data: ByteArray,
    val crcOk: Boolean?
) {
    val end: Long get() = begin + data.size
}

class YencException(message: String) : Exception(message)

/**
 * yEnc decoder (the encoding of nearly every binary Usenet post).
 *
 * Each byte is written as (byte + 42) mod 256; NUL, LF, CR and '=' (and, by many encoders, TAB,
 * SPACE and '.') are escaped as '=' followed by (byte + 42 + 64) mod 256. Line breaks carry no data.
 */
object Yenc {
    fun decode(body: ByteArray): YencPart {
        val lines = splitLines(body)
        var i = 0
        // Some servers or posters put text before =ybegin.
        while (i < lines.size && !lines[i].startsWith("=ybegin ")) i++
        if (i >= lines.size) throw YencException("Article holds no yEnc data")
        val header = parseKeywords(lines[i].substring(8))
        val name = header["name"].orEmpty()
        val fileSize = header["size"]?.toLongOrNull() ?: throw YencException("yEnc header without size")
        val part = header["part"]?.toIntOrNull() ?: 1
        i++
        var begin = 0L
        if (i < lines.size && lines[i].startsWith("=ypart ")) {
            val p = parseKeywords(lines[i].substring(7))
            begin = ((p["begin"]?.toLongOrNull() ?: 1L) - 1L).coerceAtLeast(0L)
            i++
        }
        val out = ByteArrayOutputStream(body.size)
        var trailer: Map<String, String> = emptyMap()
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("=yend")) {
                trailer = parseKeywords(line.substring(5))
                break
            }
            decodeLine(line.bytes, out)
            i++
        }
        val data = out.toByteArray()
        val expectedCrc = (trailer["pcrc32"] ?: if (part <= 1 && header["part"] == null) trailer["crc32"] else null)
            ?.toLongOrNull(16)
        val crcOk = expectedCrc?.let { CRC32().apply { update(data) }.value == it }
        return YencPart(name, fileSize, part, begin, data, crcOk)
    }

    private fun decodeLine(line: ByteArray, out: ByteArrayOutputStream) {
        var escaped = false
        for (b in line) {
            val c = b.toInt() and 0xff
            if (escaped) {
                out.write((c - 106) and 0xff)
                escaped = false
            } else if (c == '='.code) {
                escaped = true
            } else {
                out.write((c - 42) and 0xff)
            }
        }
    }

    /** A line as raw bytes plus a Latin-1 view for the `=y` keyword lines. */
    private class Line(val bytes: ByteArray) {
        private val text by lazy { String(bytes, Charsets.ISO_8859_1) }
        fun startsWith(prefix: String): Boolean {
            if (bytes.size < prefix.length) return false
            for (k in prefix.indices) if (bytes[k].toInt() != prefix[k].code) return false
            return true
        }
        fun substring(from: Int): String = text.substring(from.coerceAtMost(text.length))
    }

    private fun splitLines(body: ByteArray): List<Line> {
        val lines = ArrayList<Line>(body.size / 128 + 4)
        var start = 0
        for (k in body.indices) {
            if (body[k] == '\n'.code.toByte()) {
                var end = k
                if (end > start && body[end - 1] == '\r'.code.toByte()) end--
                lines += Line(body.copyOfRange(start, end))
                start = k + 1
            }
        }
        if (start < body.size) {
            var end = body.size
            if (body[end - 1] == '\r'.code.toByte()) end--
            lines += Line(body.copyOfRange(start, end))
        }
        return lines
    }

    /** "part=1 total=50 line=128 size=123 name=a b.mkv" -> keywords (name runs to line end). */
    private fun parseKeywords(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        val nameAt = text.indexOf("name=")
        val head = if (nameAt >= 0) text.substring(0, nameAt) else text
        head.trim().split(Regex("\\s+")).forEach { token ->
            val eq = token.indexOf('=')
            if (eq > 0) out[token.substring(0, eq).lowercase()] = token.substring(eq + 1)
        }
        if (nameAt >= 0) out["name"] = text.substring(nameAt + 5).trim()
        return out
    }
}
