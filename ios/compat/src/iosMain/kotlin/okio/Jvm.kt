@file:Suppress("unused")
// The parts of Okio that only exist on the JVM.
package okio

import java.io.File
import java.io.InputStream
import java.io.OutputStream

fun BufferedSource.inputStream(): InputStream = object : InputStream() {
    override fun read(): Int = if (this@inputStream.exhausted()) -1 else this@inputStream.readByte().toInt() and 0xff
    override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else this@inputStream.read(b, off, len)
    override fun available(): Int = minOf(this@inputStream.buffer.size, Int.MAX_VALUE.toLong()).toInt()
    override fun close() = this@inputStream.close()
}
fun BufferedSink.outputStream(): OutputStream = object : OutputStream() { override fun write(b: Int) { this@outputStream.writeByte(b) }; override fun write(b: ByteArray, off: Int, len: Int) { this@outputStream.write(b, off, len) }; override fun flush() = this@outputStream.flush(); override fun close() = this@outputStream.close() }
fun InputStream.source(): Source = object : Source { override fun read(sink: Buffer, byteCount: Long): Long { if (byteCount == 0L) return 0; val b = ByteArray(minOf(byteCount, 8192L).toInt()); val n = this@source.read(b, 0, b.size); if (n < 0) return -1; sink.write(b, 0, n); return n.toLong() }; override fun timeout() = Timeout.NONE; override fun close() = this@source.close() }
fun OutputStream.sink(): Sink = object : Sink { override fun write(source: Buffer, byteCount: Long) { var n = byteCount; while (n > 0) { val b = source.readByteArray(minOf(n, 65536L)); this@sink.write(b, 0, b.size); n -= b.size } }; override fun flush() = this@sink.flush(); override fun timeout() = Timeout.NONE; override fun close() = this@sink.close() }
fun File.source(): Source = java.io.FileInputStream(this).source()
fun File.sink(append: Boolean = false): Sink = java.io.FileOutputStream(this, append).sink()
fun File.appendingSink(): Sink = sink(true)
fun BufferedSource.readString(c: java.nio.charset.Charset): String = readByteArray().let { c.decodeBytes(it, 0, it.size) }
fun BufferedSource.readString(n: Long, c: java.nio.charset.Charset): String = readByteArray(n).let { c.decodeBytes(it, 0, it.size) }
