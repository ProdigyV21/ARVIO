package java.nio.channels

import java.nio.ByteBuffer
import kotlinx.cinterop.*
import platform.posix.*

open class ClosedByInterruptException : java.io.IOException("closed by interrupt")
class FileChannel internal constructor(private val h: Int, private val onClose: () -> Unit) : AutoCloseable {
    fun size(): Long = memScoped { val s = alloc<stat>(); fstat(h, s.ptr); s.st_size }
    fun position(): Long = lseek(h, 0, SEEK_CUR)
    fun position(p: Long): FileChannel { lseek(h, p, SEEK_SET); return this }
    fun read(b: ByteBuffer): Int = read(b, -1)
    fun read(b: ByteBuffer, at: Long): Int {
        val n = b.remaining(); if (n == 0) return 0
        val r = b.array().usePinned { p -> val a = p.addressOf(b.arrayOffset() + b.position()); if (at < 0) read(h, a, n.toULong()) else pread(h, a, n.toULong(), at) }
        if (r < 0) throw java.io.IOException("read failed")
        if (r == 0L) return -1
        b.position(b.position() + r.toInt()); return r.toInt()
    }
    fun write(b: ByteBuffer): Int { val n = b.remaining(); java.io.writeAll(h, b.array(), b.arrayOffset() + b.position(), n); b.position(b.limit()); return n }
    fun write(b: ByteBuffer, at: Long): Int { val n = b.remaining(); if (n > 0) b.array().usePinned { pwrite(h, it.addressOf(b.arrayOffset() + b.position()), n.toULong(), at) }; b.position(b.limit()); return n }
    fun truncate(n: Long): FileChannel { ftruncate(h, n); return this }
    enum class MapMode { READ_ONLY, READ_WRITE, PRIVATE }
    /** In memory here: what is written stays there and doesn't reach the file. */
    fun map(mode: MapMode, at: Long, n: Long): ByteBuffer { val b = ByteBuffer.allocate(n.toInt()); while (b.hasRemaining()) { if (read(b, at + b.position()) <= 0) break }; b.clear(); return b }
    fun force(meta: Boolean) { fsync(h) }
    override fun close() = onClose()
}
