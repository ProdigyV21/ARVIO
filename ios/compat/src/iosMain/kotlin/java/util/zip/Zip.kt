@file:Suppress("unused")
package java.util.zip

import java.io.*
import kotlinx.cinterop.*
import platform.zlib.*

open class ZipException(m: String? = null) : IOException(m)
class DataFormatException(m: String? = null) : Exception(m)
class CRC32 : Checksum { private var c: uLong = 0u
    override fun update(b: Int) = update(byteArrayOf(b.toByte()), 0, 1)
    override fun update(b: ByteArray, o: Int, n: Int) { if (n > 0) b.usePinned { c = crc32(c, it.addressOf(o).reinterpret(), n.toUInt()) } }
    override val value: Long get() = c.toLong()
    override fun reset() { c = 0u }
}
class Adler32 : Checksum { private var c: uLong = 1u
    override fun update(b: Int) = update(byteArrayOf(b.toByte()), 0, 1)
    override fun update(b: ByteArray, o: Int, n: Int) { if (n > 0) b.usePinned { c = adler32(c, it.addressOf(o).reinterpret(), n.toUInt()) } }
    override val value: Long get() = c.toLong()
    override fun reset() { c = 1u }
}
interface Checksum { fun update(b: Int); fun update(b: ByteArray) = update(b, 0, b.size); fun update(b: ByteArray, o: Int, n: Int); val value: Long; fun reset() }

class Inflater(nowrap: Boolean = false) {
    internal constructor(bits: Int, u: Unit) : this(false) { inflateReset2(z.ptr, bits) }
    private var freed = false
    private val z = nativeHeap.alloc<z_stream>().also { platform.posix.memset(it.ptr, 0, sizeOf<z_stream>().convert()); inflateInit2_(it.ptr, if (nowrap) -15 else 15, ZLIB_VERSION, sizeOf<z_stream>().toInt()) }
    private var b = ByteArray(0); private var at = 0; private var left = 0; private var done = false; private var dict = false
    private val cleaner = kotlin.native.ref.createCleaner(z) { inflateEnd(it.ptr); nativeHeap.free(it) }
    fun setInput(x: ByteArray, o: Int = 0, n: Int = x.size) { b = x; at = o; left = n }
    fun needsInput() = left <= 0
    fun needsDictionary() = dict
    fun finished() = done
    val remaining get() = left
    val totalIn: Int get() = z.total_in.toInt()
    val totalOut: Int get() = z.total_out.toInt()
    val bytesRead: Long get() = z.total_in.toLong()
    val bytesWritten: Long get() = z.total_out.toLong()
    fun inflate(o: ByteArray) = inflate(o, 0, o.size)
    fun inflate(o: ByteArray, off: Int, n: Int): Int {
        if (n == 0 || done) return 0
        val src = if (left > 0) b else EMPTY
        return src.usePinned { i -> o.usePinned { p ->
            z.next_in = i.addressOf(if (left > 0) at else 0).reinterpret(); z.avail_in = left.toUInt(); z.next_out = p.addressOf(off).reinterpret(); z.avail_out = n.toUInt()
            val r = inflate(z.ptr, Z_SYNC_FLUSH)
            val used = left - z.avail_in.toInt(); at += used; left -= used
            when (r) { Z_STREAM_END -> done = true; Z_NEED_DICT -> dict = true; Z_OK, Z_BUF_ERROR -> {}; else -> throw DataFormatException(z.msg?.toKString() ?: "invalid data") }
            n - z.avail_out.toInt()
        } }
    }
    fun reset() { inflateReset(z.ptr); done = false; dict = false; left = 0 }
    fun end() {}
    private companion object { val EMPTY = ByteArray(1) }
}
class Deflater(level: Int = -1, nowrap: Boolean = false, bits: Int = if (nowrap) -15 else 15) {
    private val z = nativeHeap.alloc<z_stream>().also { platform.posix.memset(it.ptr, 0, sizeOf<z_stream>().convert()); deflateInit2_(it.ptr, level, Z_DEFLATED, bits, 8, Z_DEFAULT_STRATEGY, ZLIB_VERSION, sizeOf<z_stream>().toInt()) }
    private val cleaner = kotlin.native.ref.createCleaner(z) { deflateEnd(it.ptr); nativeHeap.free(it) }
    private var b = ByteArray(1); private var at = 0; private var left = 0; private var fin = false; private var done = false
    fun setLevel(n: Int) { deflateParams(z.ptr, n, Z_DEFAULT_STRATEGY) }
    fun setInput(x: ByteArray, o: Int = 0, n: Int = x.size) { b = x; at = o; left = n }
    fun finish() { fin = true }
    fun finished() = done
    fun needsInput() = left <= 0
    fun deflate(o: ByteArray, off: Int = 0, n: Int = o.size, sync: Boolean = false): Int {
        if (n == 0 || done) return 0
        return (if (left > 0) b else ByteArray(1)).usePinned { i -> o.usePinned { p ->
            z.next_in = i.addressOf(if (left > 0) at else 0).reinterpret(); z.avail_in = left.toUInt(); z.next_out = p.addressOf(off).reinterpret(); z.avail_out = n.toUInt()
            val r = deflate(z.ptr, if (fin) Z_FINISH else if (sync) Z_SYNC_FLUSH else Z_NO_FLUSH)
            val used = left - z.avail_in.toInt(); at += used; left -= used
            if (r == Z_STREAM_END) done = true
            n - z.avail_out.toInt()
        } }
    }
    fun reset() { deflateReset(z.ptr); fin = false; done = false; left = 0 }
    fun end() {}
    companion object { const val BEST_SPEED = 1; const val BEST_COMPRESSION = 9; const val DEFAULT_COMPRESSION = -1; const val NO_COMPRESSION = 0 }
}
open class InflaterInputStream(i: InputStream, protected val inf: Inflater = Inflater(), n: Int = 16384) : FilterInputStream(i) {
    protected val buf = ByteArray(n)
    protected var ended = false
    protected var filled = 0
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (ended) return -1
        try {
            while (true) {
                val n = inf.inflate(b, off, len)
                if (n > 0) return n
                if (inf.finished() || inf.needsDictionary()) { if (next()) continue; ended = true; return -1 }
                if (inf.needsInput()) { val r = `in`.read(buf, 0, buf.size); if (r < 0) throw EOFException("Unexpected end of ZLIB input stream"); filled = r; inf.setInput(buf, 0, r) }
            }
        } catch (e: DataFormatException) { throw ZipException(e.message) }
    }
    /** A gzip file can hold more than one part. */
    protected open fun next(): Boolean = false
    override fun available() = if (ended) 0 else 1
    override fun skip(n: Long): Long { var k = 0L; val t = ByteArray(8192); while (k < n) { val r = read(t, 0, minOf(8192L, n - k).toInt()); if (r < 0) break; k += r }; return k }
    override fun markSupported() = false
}
class GZIPInputStream(i: InputStream, n: Int = 16384) : InflaterInputStream(i, Inflater(31, Unit), n) {
    init {
        val h = ByteArray(2); var k = 0
        while (k < 2) { val r = `in`.read(h, k, 2 - k); if (r < 0) throw EOFException(); k += r }
        if (h[0] != 0x1f.toByte() || h[1] != 0x8b.toByte()) throw ZipException("Not in GZIP format")
        inf.setInput(h, 0, 2)
    }
    override fun next(): Boolean {
        var n = inf.remaining
        if (n == 0) { n = `in`.read(buf, 0, buf.size); if (n <= 0) return false; filled = n; inf.reset(); inf.setInput(buf, 0, n); return buf[0] == 0x1f.toByte() }
        val at = filled - n; if (buf[at] != 0x1f.toByte()) return false
        inf.reset(); inf.setInput(buf, at, n); return true
    }
}
open class DeflaterOutputStream(o: OutputStream, protected val def: Deflater = Deflater(), n: Int = 16384) : FilterOutputStream(o) {
    private val buf = ByteArray(n); private var closed = false
    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, off: Int, len: Int) { if (len == 0) return; def.setInput(b, off, len); while (!def.needsInput()) { val n = def.deflate(buf); if (n > 0) out.write(buf, 0, n) } }
    open fun finish() { def.finish(); while (!def.finished()) { val n = def.deflate(buf); if (n > 0) out.write(buf, 0, n) } }
    override fun flush() = out.flush()
    override fun close() { if (!closed) { closed = true; finish(); out.close() } }
}
open class GZIPOutputStream(o: OutputStream, n: Int = 16384) : DeflaterOutputStream(o, Deflater(-1, false, 31), n)

class ZipEntry(val name: String) { var size = -1L; var compressedSize = -1L; var crc = -1L; var method = 8; var time = 0L; val isDirectory get() = name.endsWith("/") }
class ZipInputStream(i: InputStream) : FilterInputStream(PushbackInputStream(i, 65536)) {
    private val p = `in` as PushbackInputStream
    private var inf: Inflater? = null; private var left = 0L; private var open = false; private val buf = ByteArray(8192); private var fill = 0; private var desc = false
    private fun le(b: ByteArray, o: Int, n: Int): Long { var r = 0L; for (k in n - 1 downTo 0) r = r shl 8 or (b[o + k].toLong() and 0xff); return r }
    private fun full(n: Int): ByteArray? { val b = ByteArray(n); var k = 0; while (k < n) { val r = p.read(b, k, n - k); if (r < 0) return if (k == 0) null else throw EOFException(); k += r }; return b }
    val nextEntry: ZipEntry? get() {
        closeEntry()
        val h = full(30) ?: return null
        if (le(h, 0, 4) != 0x04034b50L) return null
        val flag = le(h, 6, 2).toInt(); val m = le(h, 8, 2).toInt(); val name = (full(le(h, 26, 2).toInt()) ?: ByteArray(0)).decodeToString(); val extra = full(le(h, 28, 2).toInt()) ?: ByteArray(0)
        desc = flag and 8 != 0
        var cs = le(h, 18, 4); var us = le(h, 22, 4)
        if (cs == 0xffffffffL || us == 0xffffffffL) { var o = 0; while (o + 4 <= extra.size) { val id = le(extra, o, 2).toInt(); val n = le(extra, o + 2, 2).toInt(); if (id == 1) { if (us == 0xffffffffL) us = le(extra, o + 4, 8); if (cs == 0xffffffffL) cs = le(extra, o + 12, 8) }; o += 4 + n } }
        inf = if (m == 8) Inflater(true) else null; left = cs; open = true
        return ZipEntry(name).also { it.method = m; if (!desc) { it.size = us; it.compressedSize = cs; it.crc = le(h, 14, 4) } }
    }
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!open) return -1
        val f = inf
        if (f == null) { if (left <= 0) { end(); return -1 }; val r = p.read(b, off, minOf(len.toLong(), left).toInt()); if (r > 0) left -= r; return r }
        try { while (true) { val n = f.inflate(b, off, len); if (n > 0) return n; if (f.finished()) { if (f.remaining > 0) p.unread(buf, fill - f.remaining, f.remaining); end(); return -1 }; if (f.needsInput()) { fill = p.read(buf, 0, buf.size); if (fill < 0) throw EOFException(); f.setInput(buf, 0, fill) } } } catch (e: DataFormatException) { throw ZipException(e.message) }
    }
    private fun end() { open = false; if (desc) { val b = full(16) ?: return; if (le(b, 0, 4) != 0x08074b50L) p.unread(b, 12, 4) } }
    fun closeEntry() { if (open) { val t = ByteArray(8192); while (read(t, 0, t.size) >= 0) {} } }
}
