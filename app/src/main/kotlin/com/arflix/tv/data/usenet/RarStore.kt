package com.arflix.tv.data.usenet

import java.io.IOException

/**
 * Reads just enough of a RAR volume (RAR 4 or RAR 5) to find where a file's bytes sit, so a
 * *stored* (uncompressed, unencrypted) file can be streamed straight out of the volumes. Most
 * video releases on Usenet are packed this way. Compressed or encrypted archives can't be streamed
 * and are reported as such.
 */
object RarStore {
    private val RAR4_SIG = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)
    private val RAR5_SIG = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)

    /** A file entry in one volume: its piece of data starts at [dataOffset] and runs [dataSize]. */
    data class Entry(
        val name: String,
        val dataOffset: Long,
        val dataSize: Long,
        val unpackedSize: Long,
        val stored: Boolean,
        val encrypted: Boolean,
        val directory: Boolean,
        val continuesFromPrevious: Boolean,
        val continuesInNext: Boolean
    )

    data class Volume(val format: Int, val volumeNumber: Int?, val headersEncrypted: Boolean, val entries: List<Entry>)

    class UnsupportedArchiveException(message: String) : IOException(message)

    fun isRar(head: ByteArray): Boolean = head.startsWith(RAR4_SIG) || head.startsWith(RAR5_SIG)

    /**
     * Parses the headers of one volume. [read] returns up to `len` bytes at `offset` of the volume
     * (fewer only at its end). [maxEntries] stops early: the streaming path only needs the first
     * file of each volume, and every further header can sit a whole volume later.
     */
    fun parseVolume(volumeSize: Long, maxEntries: Int = Int.MAX_VALUE, read: (Long, Int) -> ByteArray): Volume {
        val sig = read(0, 8)
        return when {
            sig.startsWith(RAR5_SIG) -> parseRar5(volumeSize, maxEntries, read)
            sig.startsWith(RAR4_SIG) -> parseRar4(volumeSize, maxEntries, read)
            else -> throw IOException("Not a RAR volume")
        }
    }

    // ---- RAR 4 ------------------------------------------------------------------------------

    private fun parseRar4(volumeSize: Long, maxEntries: Int, read: (Long, Int) -> ByteArray): Volume {
        val entries = ArrayList<Entry>()
        var pos = RAR4_SIG.size.toLong()
        var headersEncrypted = false
        var volumeNumber: Int? = null
        var guard = 0
        while (pos + 7 <= volumeSize && entries.size < maxEntries && guard++ < 10_000) {
            val base = read(pos, 7)
            if (base.size < 7) break
            val type = base[2].toInt() and 0xff
            val flags = u16(base, 3)
            val headSize = u16(base, 5)
            if (headSize < 7) throw IOException("Broken RAR header")
            val header = if (headSize > 7) read(pos, headSize) else base
            if (header.size < headSize) break
            var addSize = 0L
            if (flags and 0x8000 != 0 && headSize >= 11) addSize = u32(header, 7)
            when (type) {
                0x73 -> { // main header
                    if (flags and 0x0080 != 0) headersEncrypted = true
                }
                0x74 -> { // file header
                    val packLow = u32(header, 7)
                    val unpLow = u32(header, 11)
                    val method = header[25].toInt() and 0xff
                    val nameSize = u16(header, 26)
                    var p = 32
                    var packSize = packLow
                    var unpSize = unpLow
                    if (flags and 0x0100 != 0) {
                        packSize = packLow or (u32(header, 32) shl 32)
                        unpSize = unpLow or (u32(header, 36) shl 32)
                        p = 40
                    }
                    val rawName = header.copyOfRange(p, (p + nameSize).coerceAtMost(header.size))
                    // Unicode names: "ascii\0encoded" — the ASCII part is enough for matching.
                    val zero = rawName.indexOf(0)
                    val name = String(if (zero >= 0) rawName.copyOf(zero) else rawName, Charsets.UTF_8)
                    entries += Entry(
                        name = name,
                        dataOffset = pos + headSize,
                        dataSize = packSize,
                        unpackedSize = unpSize,
                        stored = method == 0x30,
                        encrypted = flags and 0x0004 != 0,
                        directory = flags and 0x00E0 == 0x00E0,
                        continuesFromPrevious = flags and 0x0001 != 0,
                        continuesInNext = flags and 0x0002 != 0
                    )
                    addSize = packSize
                }
                0x7B -> { // end of archive: volume number lives here (flag 0x0008)
                    val at = if (flags and 0x0002 != 0) 11 else 7
                    if (flags and 0x0008 != 0 && header.size >= at + 2) volumeNumber = u16(header, at)
                    break
                }
            }
            pos += headSize + addSize
        }
        return Volume(4, volumeNumber, headersEncrypted, entries)
    }

    // ---- RAR 5 ------------------------------------------------------------------------------

    private fun parseRar5(volumeSize: Long, maxEntries: Int, read: (Long, Int) -> ByteArray): Volume {
        val entries = ArrayList<Entry>()
        var pos = RAR5_SIG.size.toLong()
        var volumeNumber: Int? = null
        var headersEncrypted = false
        var guard = 0
        while (pos + 7 <= volumeSize && entries.size < maxEntries && guard++ < 10_000) {
            val lead = read(pos, 4 + 3)
            if (lead.size < 5) break
            val sizeField = VInt(lead, 4)
            val headerSize = sizeField.value
            if (headerSize <= 0 || headerSize > 2 * 1024 * 1024) throw IOException("Broken RAR5 header")
            val headerStart = pos + 4 + sizeField.length
            val h = read(headerStart, headerSize.toInt())
            if (h.size < headerSize) break
            val cur = Cursor(h)
            val type = cur.vint()
            val flags = cur.vint()
            val extraSize = if (flags and 0x0001L != 0L) cur.vint() else 0L
            val dataSize = if (flags and 0x0002L != 0L) cur.vint() else 0L
            val dataOffset = headerStart + headerSize
            when (type.toInt()) {
                1 -> { // main archive header
                    val archiveFlags = cur.vint()
                    if (archiveFlags and 0x0002L != 0L) volumeNumber = cur.vint().toInt()
                    else if (archiveFlags and 0x0001L != 0L) volumeNumber = 0
                }
                2 -> { // file header
                    val fileFlags = cur.vint()
                    val unpacked = cur.vint()
                    cur.vint() // attributes
                    if (fileFlags and 0x0002L != 0L) cur.skip(4)
                    if (fileFlags and 0x0004L != 0L) cur.skip(4)
                    val compression = cur.vint()
                    cur.vint() // host OS
                    val nameLen = cur.vint().toInt()
                    val name = String(cur.bytes(nameLen), Charsets.UTF_8)
                    var encrypted = false
                    if (extraSize > 0) {
                        val extraStart = (h.size - extraSize).toInt().coerceAtLeast(0)
                        val extra = Cursor(h, extraStart)
                        while (extra.pos < h.size) {
                            val recSize = extra.vint()
                            val recStart = extra.pos
                            val recType = extra.vint()
                            if (recType == 0x01L) encrypted = true
                            extra.pos = (recStart + recSize).toInt()
                            if (recSize <= 0) break
                        }
                    }
                    entries += Entry(
                        name = name,
                        dataOffset = dataOffset,
                        dataSize = dataSize,
                        unpackedSize = unpacked,
                        stored = (compression shr 7) and 0x7L == 0L,
                        encrypted = encrypted,
                        directory = fileFlags and 0x0001L != 0L,
                        continuesFromPrevious = flags and 0x0008L != 0L,
                        continuesInNext = flags and 0x0010L != 0L
                    )
                }
                4 -> { headersEncrypted = true; break }
                5 -> break
            }
            pos = dataOffset + dataSize
        }
        return Volume(5, volumeNumber, headersEncrypted, entries)
    }

    // ---- helpers ----------------------------------------------------------------------------

    private class VInt(buf: ByteArray, at: Int) {
        var value = 0L
        var length = 0
        init {
            var shift = 0
            var i = at
            while (i < buf.size && shift < 64) {
                val b = buf[i].toInt() and 0xff
                value = value or ((b and 0x7f).toLong() shl shift)
                i++
                shift += 7
                if (b and 0x80 == 0) break
            }
            length = i - at
        }
    }

    private class Cursor(val buf: ByteArray, var pos: Int = 0) {
        fun vint(): Long {
            if (pos >= buf.size) throw IOException("RAR5 header too short")
            val v = VInt(buf, pos)
            pos += v.length
            return v.value
        }
        fun skip(n: Int) { pos += n }
        fun bytes(n: Int): ByteArray {
            val end = (pos + n).coerceAtMost(buf.size)
            val out = buf.copyOfRange(pos.coerceAtMost(end), end)
            pos = end
            return out
        }
    }

    private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)
    private fun u32(b: ByteArray, at: Int): Long =
        (b[at].toLong() and 0xff) or ((b[at + 1].toLong() and 0xff) shl 8) or
            ((b[at + 2].toLong() and 0xff) shl 16) or ((b[at + 3].toLong() and 0xff) shl 24)

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun ByteArray.indexOf(value: Int): Int {
        for (i in indices) if (this[i].toInt() == value) return i
        return -1
    }
}
