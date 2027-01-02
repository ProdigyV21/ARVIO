@file:Suppress("unused")
package java.io

import java.nio.charset.Charset
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.posix.*

typealias IOException = okio.IOException
fun IOException(cause: Throwable?): okio.IOException = okio.IOException(cause?.toString(), cause)
typealias EOFException = okio.EOFException
typealias FileNotFoundException = okio.FileNotFoundException
open class InterruptedIOException(message: String? = null) : okio.IOException(message)
open class UnsupportedEncodingException(message: String? = null) : okio.IOException(message)
open class UncheckedIOException(cause: okio.IOException) : RuntimeException(cause)
open class NotSerializableException(message: String? = null) : okio.IOException(message)
fun interface Closeable : AutoCloseable { override fun close() }
interface Flushable { fun flush() }
interface Serializable

abstract class InputStream : Closeable {
    abstract fun read(): Int
    open fun read(b: ByteArray): Int = read(b, 0, b.size)
    open fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val f = read(); if (f < 0) return -1
        b[off] = f.toByte(); var n = 1
        while (n < len) { val c = read(); if (c < 0) break; b[off + n++] = c.toByte() }
        return n
    }
    open fun skip(n: Long): Long { var left = n; val t = ByteArray(minOf(8192L, maxOf(n, 1L)).toInt()); while (left > 0) { val r = read(t, 0, minOf(left, t.size.toLong()).toInt()); if (r < 0) break; left -= r }; return n - left }
    open fun available(): Int = 0
    override fun close() {}
    open fun mark(limit: Int) {}
    open fun reset() { throw IOException("mark/reset not supported") }
    open fun markSupported(): Boolean = false
    open fun readAllBytes(): ByteArray = readBytes()
    open fun readNBytes(n: Int): ByteArray { val b = ByteArray(n); var o = 0; while (o < n) { val r = read(b, o, n - o); if (r < 0) break; o += r }; return if (o == n) b else b.copyOf(o) }
    fun transferTo(o: OutputStream): Long = copyTo(o)
}
abstract class OutputStream : Closeable, Flushable {
    abstract fun write(b: Int)
    open fun write(b: ByteArray) = write(b, 0, b.size)
    open fun write(b: ByteArray, off: Int, len: Int) { for (i in off until off + len) write(b[i].toInt()) }
    override fun flush() {}
    override fun close() {}
}
open class FilterInputStream(protected val `in`: InputStream) : InputStream() {
    override fun read() = `in`.read()
    override fun read(b: ByteArray, off: Int, len: Int) = `in`.read(b, off, len)
    override fun skip(n: Long) = `in`.skip(n)
    override fun available() = `in`.available()
    override fun close() = `in`.close()
    override fun mark(limit: Int) = `in`.mark(limit)
    override fun reset() = `in`.reset()
    override fun markSupported() = `in`.markSupported()
}
open class FilterOutputStream(protected val out: OutputStream) : OutputStream() {
    override fun write(b: Int) = out.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
    override fun flush() = out.flush()
    override fun close() { flush(); out.close() }
}
open class ByteArrayInputStream(private val a: ByteArray, private var p: Int = 0, n: Int = a.size) : InputStream() {
    private val end = minOf(a.size, p + n); private var m = p
    override fun read(): Int = if (p < end) a[p++].toInt() and 0xff else -1
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (p >= end) return -1; val n = minOf(len, end - p); a.copyInto(b, off, p, p + n); p += n; return n }
    override fun skip(n: Long): Long { val k = minOf(n, (end - p).toLong()).coerceAtLeast(0); p += k.toInt(); return k }
    override fun available() = end - p
    override fun mark(limit: Int) { m = p }
    override fun reset() { p = m }
    override fun markSupported() = true
}
open class ByteArrayOutputStream(n: Int = 32) : OutputStream() {
    private var a = ByteArray(maxOf(n, 16)); private var c = 0
    private fun room(n: Int) { if (c + n > a.size) a = a.copyOf(maxOf(a.size * 2, c + n)) }
    override fun write(b: Int) { room(1); a[c++] = b.toByte() }
    override fun write(b: ByteArray, off: Int, len: Int) { room(len); b.copyInto(a, c, off, off + len); c += len }
    fun toByteArray() = a.copyOf(c)
    fun size() = c
    fun reset() { c = 0 }
    fun writeTo(o: OutputStream) = o.write(a, 0, c)
    override fun toString() = a.decodeToString(0, c)
    fun toString(cs: String) = Charset.forName(cs).decodeBytes(a, 0, c)
}
open class BufferedInputStream(i: InputStream, n: Int = 8192) : FilterInputStream(i) {
    private var b = ByteArray(n); private var p = 0; private var c = 0; private var m = -1; private var ml = 0
    private fun fill(): Boolean {
        if (m >= 0 && c - m < ml) { if (m > 0) { b.copyInto(b, 0, m, c); c -= m; p -= m; m = 0 }; if (c == b.size) b = b.copyOf(minOf(b.size * 2, maxOf(ml, b.size) + 8192)) } else { m = -1; p = 0; c = 0 }
        val r = `in`.read(b, c, b.size - c); if (r <= 0) return false; c += r; return true
    }
    override fun read(): Int { if (p >= c && !fill()) return -1; return b[p++].toInt() and 0xff }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (p >= c) { if (m < 0 && len >= this.b.size) return `in`.read(b, off, len); if (!fill()) return -1 }
        val n = minOf(len, c - p); this.b.copyInto(b, off, p, p + n); p += n; return n
    }
    override fun skip(n: Long): Long { if (p < c) { val k = minOf(n, (c - p).toLong()); p += k.toInt(); return k }; if (m >= 0) { if (!fill()) return 0; val k = minOf(n, (c - p).toLong()); p += k.toInt(); return k }; return `in`.skip(n) }
    override fun available() = c - p + `in`.available()
    override fun mark(limit: Int) { m = p; ml = limit }
    override fun reset() { if (m < 0) throw IOException("mark is no longer valid"); p = m }
    override fun markSupported() = true
}
class BufferedOutputStream(o: OutputStream, n: Int = 8192) : FilterOutputStream(o) {
    private val b = ByteArray(n); private var c = 0
    private fun push() { if (c > 0) { out.write(b, 0, c); c = 0 } }
    override fun write(b: Int) { if (c == this.b.size) push(); this.b[c++] = b.toByte() }
    override fun write(b: ByteArray, off: Int, len: Int) { if (len >= this.b.size) { push(); out.write(b, off, len); return }; if (c + len > this.b.size) push(); b.copyInto(this.b, c, off, off + len); c += len }
    override fun flush() { push(); out.flush() }
}
class PushbackInputStream(i: InputStream, n: Int = 1) : FilterInputStream(i) {
    private var back = ByteArray(0)
    fun unread(b: Int) { back = byteArrayOf(b.toByte()) + back }
    fun unread(b: ByteArray) { back = b + back }
    fun unread(b: ByteArray, o: Int, n: Int) { back = b.copyOfRange(o, o + n) + back }
    override fun read(): Int { if (back.isNotEmpty()) { val r = back[0].toInt() and 0xff; back = back.copyOfRange(1, back.size); return r }; return super.read() }
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (back.isNotEmpty()) { val n = minOf(len, back.size); back.copyInto(b, off, 0, n); back = back.copyOfRange(n, back.size); return n }; return super.read(b, off, len) }
}
class SequenceInputStream(private val a: InputStream, private val b: InputStream) : InputStream() {
    private var first = true
    override fun read(): Int { if (first) { val r = a.read(); if (r >= 0) return r; first = false }; return b.read() }
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (first) { val r = a.read(b, off, len); if (r >= 0) return r; first = false }; return this.b.read(b, off, len) }
    override fun close() { a.close(); b.close() }
}
interface DataInput
interface DataOutput
class DataInputStream(i: InputStream) : FilterInputStream(i), DataInput {
    fun readFully(b: ByteArray) = readFully(b, 0, b.size)
    fun readFully(b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val r = read(b, o + k, n - k); if (r < 0) throw EOFException(); k += r } }
    private fun be(n: Int): Long { var r = 0L; repeat(n) { val c = read(); if (c < 0) throw EOFException(); r = r shl 8 or c.toLong() }; return r }
    fun readByte() = be(1).toByte()
    fun readUnsignedByte() = be(1).toInt()
    fun readBoolean() = be(1) != 0L
    fun readShort() = be(2).toShort()
    fun readUnsignedShort() = be(2).toInt()
    fun readInt() = be(4).toInt()
    fun readLong() = be(8)
    fun readFloat() = Float.fromBits(readInt())
    fun readDouble() = Double.fromBits(readLong())
    fun readUTF(): String { val b = ByteArray(readUnsignedShort()); readFully(b); return b.decodeToString() }
    fun skipBytes(n: Int) = skip(n.toLong()).toInt()
}
class DataOutputStream(o: OutputStream) : FilterOutputStream(o), DataOutput {
    private fun be(v: Long, n: Int) { for (i in n - 1 downTo 0) write((v ushr (8 * i)).toInt() and 0xff) }
    fun writeByte(v: Int) = be(v.toLong(), 1)
    fun writeBoolean(v: Boolean) = be(if (v) 1 else 0, 1)
    fun writeShort(v: Int) = be(v.toLong(), 2)
    fun writeInt(v: Int) = be(v.toLong(), 4)
    fun writeLong(v: Long) = be(v, 8)
    fun writeFloat(v: Float) = writeInt(v.toBits())
    fun writeDouble(v: Double) = writeLong(v.toBits())
    fun writeUTF(s: String) { val b = s.encodeToByteArray(); writeShort(b.size); write(b) }
    fun writeBytes(s: String) = write(s.encodeToByteArray())
}

abstract class Reader : Closeable {
    abstract fun read(b: CharArray, off: Int, len: Int): Int
    open fun read(): Int { val c = CharArray(1); return if (read(c, 0, 1) <= 0) -1 else c[0].code }
    open fun read(b: CharArray): Int = read(b, 0, b.size)
    open fun skip(n: Long): Long { var k = 0L; while (k < n && read() >= 0) k++; return k }
    open fun ready() = true
    open fun mark(limit: Int) { throw IOException("mark not supported") }
    open fun reset() { throw IOException("reset not supported") }
    open fun markSupported() = false
    override fun close() {}
}
class StringReader(private val s: String) : Reader() {
    private var p = 0; private var m = 0
    internal fun rest(): String { val r = s.substring(p); p = s.length; return r }
    override fun read(b: CharArray, off: Int, len: Int): Int { if (len == 0) return 0; if (p >= s.length) return -1; val n = minOf(len, s.length - p); s.toCharArray(b, off, p, p + n); p += n; return n }
    override fun read(): Int = if (p < s.length) s[p++].code else -1
    override fun mark(limit: Int) { m = p }
    override fun reset() { p = m }
    override fun markSupported() = true
}
open class FilterReader(protected val `in`: Reader) : Reader() {
    override fun read(b: CharArray, off: Int, len: Int) = `in`.read(b, off, len)
    override fun read() = `in`.read()
    override fun close() = `in`.close()
}
open class InputStreamReader(private val i: InputStream, private val cs: Charset = Charset.UTF8) : Reader() {
    constructor(i: InputStream, cs: String) : this(i, Charset.forName(cs))
    private val raw = ByteArray(16384); private var left = 0
    private var out = CharArray(0); private var p = 0; private var end = false
    private val utf8 = cs == Charset.UTF8
    private val whole = !utf8 && cs.name() !in setOf("ISO-8859-1", "US-ASCII") && !cs.name().startsWith("windows-125") && !cs.name().startsWith("ISO-8859")
    private fun fill(): Boolean {
        if (end) return false
        if (whole) { val b = i.readBytes(); end = true; out = cs.decodeBytes(b, 0, b.size).toCharArray(); p = 0; return out.isNotEmpty() }
        while (true) {
            val r = i.read(raw, left, raw.size - left)
            var n = left + maxOf(r, 0)
            if (r < 0) { end = true; if (n == 0) return false }
            var use = n
            if (utf8 && !end) { // leave an unfinished character for the next round
                var k = n - 1; var back = 0
                while (k >= 0 && back < 4) {
                    val c = raw[k].toInt() and 0xff
                    if (c and 0xC0 == 0x80) { k--; back++; continue }
                    val need = when { c >= 0xF0 -> 4; c >= 0xE0 -> 3; c >= 0xC0 -> 2; else -> 1 }
                    if (need > back + 1) use = k
                    break
                }
            }
            left = n - use
            if (use > 0) { out = cs.decodeBytes(raw, 0, use).toCharArray(); p = 0; raw.copyInto(raw, 0, use, n); if (out.isNotEmpty()) return true }
            if (end) return false
        }
    }
    override fun read(b: CharArray, off: Int, len: Int): Int { if (len == 0) return 0; if (p >= out.size && !fill()) return -1; val n = minOf(len, out.size - p); out.copyInto(b, off, p, p + n); p += n; return n }
    override fun read(): Int { if (p >= out.size && !fill()) return -1; return out[p++].code }
    override fun close() = i.close()
}
class BufferedReader(private val r: Reader, n: Int = 8192) : Reader() {
    private var b = CharArray(n); private var p = 0; private var c = 0; private var skipLf = false; private var m = -1; private var ml = 0
    private fun fill(): Boolean {
        if (m >= 0 && c - m <= ml) { b.copyInto(b, 0, m, c); c -= m; p -= m; m = 0; if (c == b.size) b = b.copyOf(b.size * 2) } else { m = -1; p = 0; c = 0 }
        val k = r.read(b, c, b.size - c); if (k <= 0) return false; c += k; return true
    }
    override fun read(): Int { if (p >= c && !fill()) return -1; if (skipLf) { skipLf = false; if (b[p] == '\n') { p++; if (p >= c && !fill()) return -1 } }; return b[p++].code }
    override fun read(b: CharArray, off: Int, len: Int): Int { if (len == 0) return 0; if (p >= c && !fill()) return -1; if (skipLf) { skipLf = false; if (this.b[p] == '\n') { p++; if (p >= c && !fill()) return -1 } }; val n = minOf(len, c - p); this.b.copyInto(b, off, p, p + n); p += n; return n }
    override fun mark(limit: Int) { m = p; ml = limit }
    override fun reset() { if (m < 0) throw IOException("mark is no longer valid"); p = m }
    override fun markSupported() = true
    fun readLine(): String? {
        var sb: StringBuilder? = null
        while (true) {
            if (p >= c && !fill()) return sb?.toString()
            if (skipLf) { skipLf = false; if (b[p] == '\n') { p++; continue } }
            var k = p
            while (k < c && b[k] != '\n' && b[k] != '\r') k++
            val s = b.concatToString(p, k)
            if (k < c) { skipLf = b[k] == '\r'; p = k + 1; return if (sb == null) s else sb.append(s).toString() }
            p = k
            sb = (sb ?: StringBuilder()).append(s)
        }
    }
    override fun close() = r.close()
}
abstract class Writer : Closeable, Flushable, Appendable {
    abstract fun write(b: CharArray, off: Int, len: Int)
    open fun write(s: String) { val c = s.toCharArray(); write(c, 0, c.size) }
    open fun write(s: String, off: Int, len: Int) = write(s.substring(off, off + len))
    open fun write(c: Int) = write(charArrayOf(c.toChar()), 0, 1)
    open fun write(c: CharArray) = write(c, 0, c.size)
    override fun append(value: Char): Writer { write(value.code); return this }
    override fun append(value: CharSequence?): Writer { write(value.toString()); return this }
    override fun append(value: CharSequence?, startIndex: Int, endIndex: Int): Writer { write(value.toString().substring(startIndex, endIndex)); return this }
    override fun flush() {}
    override fun close() {}
}
open class StringWriter : Writer() {
    private val b = StringBuilder()
    override fun write(b: CharArray, off: Int, len: Int) { this.b.appendRange(b, off, off + len) }
    override fun write(s: String) { b.append(s) }
    override fun toString() = b.toString()
}
open class OutputStreamWriter(private val o: OutputStream, private val cs: Charset = Charset.UTF8) : Writer() {
    override fun write(b: CharArray, off: Int, len: Int) = o.write(cs.encodeString(b.concatToString(off, off + len)))
    override fun write(s: String) = o.write(cs.encodeString(s))
    override fun flush() = o.flush()
    override fun close() { flush(); o.close() }
}
class BufferedWriter(private val w: Writer, n: Int = 8192) : Writer() {
    private val b = StringBuilder(); private val max = n
    override fun write(b: CharArray, off: Int, len: Int) { this.b.appendRange(b, off, off + len); if (this.b.length >= max) push() }
    override fun write(s: String) { b.append(s); if (b.length >= max) push() }
    private fun push() { if (b.isNotEmpty()) { w.write(b.toString()); b.setLength(0) } }
    fun newLine() = write("\n")
    override fun flush() { push(); w.flush() }
    override fun close() { push(); w.close() }
}
class PrintWriter(private val w: Writer) : Writer() {
    constructor(o: OutputStream, autoFlush: Boolean = false) : this(OutputStreamWriter(o))
    override fun write(b: CharArray, off: Int, len: Int) = w.write(b, off, len)
    override fun write(s: String) = w.write(s)
    fun print(s: Any?) = w.write(s.toString())
    fun println(s: Any? = "") = w.write(s.toString() + "\n")
    override fun flush() = w.flush()
    override fun close() = w.close()
}
open class PrintStream(private val o: OutputStream) : FilterOutputStream(o) {
    open fun println(s: Any? = "") { o.write((s.toString() + "\n").encodeToByteArray()) }
    open fun print(s: Any?) { o.write(s.toString().encodeToByteArray()) }
    object Log : PrintStream(ByteArrayOutputStream(16)) {
        override fun println(s: Any?) { arvio.compat.note(s.toString()) }
        override fun print(s: Any?) { arvio.compat.note(s.toString()) }
        override fun write(b: Int) {}
        override fun write(b: ByteArray, off: Int, len: Int) {}
    }
}

fun interface FileFilter { fun accept(f: File): Boolean }
fun interface FilenameFilter { fun accept(dir: File, name: String): Boolean }

class File(p: String) : Comparable<File>, Serializable {
    constructor(parent: File?, child: String) : this(if (parent == null) child else parent.path.trimEnd('/') + "/" + child.trimStart('/'))
    constructor(parent: String?, child: String) : this(if (parent == null) child else parent.trimEnd('/') + "/" + child.trimStart('/'))
    constructor(u: java.net.URI) : this(u.getPath() ?: "")
    val path: String = if (p.length > 1) p.trimEnd('/').ifEmpty { "/" } else p
    val name: String get() = path.substringAfterLast('/')
    val parent: String? get() = path.lastIndexOf('/').let { if (it < 0) null else if (it == 0) (if (path.length > 1) "/" else null) else path.substring(0, it) }
    val parentFile: File? get() = parent?.let { File(it) }
    val absolutePath: String get() = if (path.startsWith("/")) path else NSFileManager.defaultManager.currentDirectoryPath + "/" + path
    val absoluteFile: File get() = File(absolutePath)
    val canonicalPath: String get() { val out = ArrayList<String>(); for (s in absolutePath.split('/')) when (s) { "", "." -> {}; ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1); else -> out.add(s) }; return "/" + out.joinToString("/") }
    val canonicalFile: File get() = File(canonicalPath)
    private inline fun <R> st(none: R, f: (stat) -> R): R = memScoped { val s = alloc<stat>(); if (stat(path, s.ptr) != 0) none else f(s) }
    fun exists(): Boolean = access(path, F_OK) == 0
    val isDirectory: Boolean get() = st(false) { it.st_mode.toInt() and S_IFMT == S_IFDIR }
    val isFile: Boolean get() = st(false) { it.st_mode.toInt() and S_IFMT == S_IFREG }
    val isHidden: Boolean get() = name.startsWith(".")
    val isAbsolute: Boolean get() = path.startsWith("/")
    fun length(): Long = st(0L) { it.st_size }
    fun lastModified(): Long = st(0L) { it.st_mtimespec.tv_sec * 1000L + it.st_mtimespec.tv_nsec / 1_000_000L }
    fun setLastModified(t: Long): Boolean = memScoped { val v = allocArray<timeval>(2); for (i in 0..1) { v[i].tv_sec = t / 1000; v[i].tv_usec = ((t % 1000) * 1000).toInt() }; utimes(path, v) == 0 }
    fun canRead() = access(path, R_OK) == 0
    fun canWrite() = access(path, W_OK) == 0
    fun canExecute() = access(path, X_OK) == 0
    fun setExecutable(b: Boolean, owner: Boolean = true) = true
    fun setReadable(b: Boolean, owner: Boolean = true) = true
    fun setWritable(b: Boolean, owner: Boolean = true) = true
    fun setReadOnly() = true
    fun mkdir(): Boolean = mkdir(path, 0x1EDu.toUShort()) == 0
    fun mkdirs(): Boolean = if (exists()) false else NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null)
    fun createNewFile(): Boolean { val fd = open(path, O_CREAT or O_EXCL or O_WRONLY, 0x1A4); if (fd < 0) { if (errno == EEXIST) return false; throw IOException("Could not create $path: ${strerror(errno)?.toKString()}") }; close(fd); return true }
    fun delete(): Boolean = remove(path) == 0
    fun deleteOnExit() {}
    fun renameTo(o: File): Boolean = rename(path, o.path) == 0
    fun list(): Array<String>? { val d = opendir(path) ?: return null; val r = ArrayList<String>(); while (true) { val e = readdir(d) ?: break; val n = e.pointed.d_name.toKString(); if (n != "." && n != "..") r.add(n) }; closedir(d); return r.toTypedArray() }
    fun list(f: FilenameFilter): Array<String>? = list()?.filter { f.accept(this, it) }?.toTypedArray()
    fun listFiles(): Array<File>? = list()?.map { File(this, it) }?.toTypedArray()
    fun listFiles(f: FileFilter?): Array<File>? = listFiles()?.filter { f == null || f.accept(it) }?.toTypedArray()
    fun listFiles(f: FilenameFilter): Array<File>? = listFiles()?.filter { f.accept(this, it.name) }?.toTypedArray()
    fun listFiles(f: (File) -> Boolean): Array<File>? = listFiles()?.filter(f)?.toTypedArray()
    fun listFiles(f: (File, String) -> Boolean): Array<File>? = listFiles()?.filter { f(this, it.name) }?.toTypedArray()
    private fun fs(k: String): Long = (NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null)?.get(k) as? NSNumber)?.longLongValue ?: 0
    val usableSpace: Long get() = (NSURL.fileURLWithPath(path).resourceValuesForKeys(listOf(NSURLVolumeAvailableCapacityForImportantUsageKey), null)?.get(NSURLVolumeAvailableCapacityForImportantUsageKey) as? NSNumber)?.longLongValue?.takeIf { it > 0 } ?: fs(NSFileSystemFreeSize!!)
    val freeSpace: Long get() = usableSpace
    val totalSpace: Long get() = fs(NSFileSystemSize!!)
    fun toURI(): java.net.URI = java.net.URI("file", null, absolutePath, null)
    fun toPath(): java.nio.file.Path = java.nio.file.Path(this)
    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun toString() = path
    companion object {
        const val separator = "/"
        const val separatorChar = '/'
        fun createTempFile(prefix: String, suffix: String?, dir: File? = null): File { val d = dir ?: File(NSTemporaryDirectory()); d.mkdirs(); return File(d, prefix + NSUUID().UUIDString + (suffix ?: ".tmp")).also { it.createNewFile() } }
    }
}

private fun fail(path: String): Nothing = if (errno == ENOENT) throw FileNotFoundException("$path: open failed: ENOENT (No such file or directory)") else throw IOException("$path: ${strerror(errno)?.toKString()}")

class FileDescriptor(val fd: Int) { fun sync() { fsync(fd) }; fun valid() = fd >= 0 }

class RandomAccessFile(f: File, mode: String) : Closeable {
    constructor(p: String, mode: String) : this(File(p), mode)
    private var h = open(f.path, if (mode == "r") O_RDONLY else O_RDWR or O_CREAT, 0x1A4)
    init { if (h < 0) fail(f.path) }
    val fd get() = FileDescriptor(h)
    val channel: java.nio.channels.FileChannel get() = java.nio.channels.FileChannel(h) { close() }
    fun length(): Long = memScoped { val s = alloc<stat>(); fstat(h, s.ptr); s.st_size }
    fun setLength(n: Long) { if (ftruncate(h, n) != 0) throw IOException("setLength failed") }
    fun seek(p: Long) { lseek(h, p, SEEK_SET) }
    val filePointer: Long get() = lseek(h, 0, SEEK_CUR)
    fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
    fun read(b: ByteArray) = read(b, 0, b.size)
    fun read(b: ByteArray, o: Int, n: Int): Int { if (n == 0) return 0; if (h < 0) throw IOException("Stream Closed"); val r = b.usePinned { platform.posix.read(h, it.addressOf(o), n.toULong()) }; if (r < 0) throw IOException("read failed: ${strerror(errno)?.toKString()}"); return if (r == 0L) -1 else r.toInt() }
    fun readFully(b: ByteArray) = readFully(b, 0, b.size)
    fun readFully(b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val r = read(b, o + k, n - k); if (r < 0) throw EOFException(); k += r } }
    fun readByte(): Byte { val c = read(); if (c < 0) throw EOFException(); return c.toByte() }
    fun readInt(): Int { val b = ByteArray(4); readFully(b); return java.nio.ByteBuffer.wrap(b).getInt() }
    fun readLong(): Long { val b = ByteArray(8); readFully(b); return java.nio.ByteBuffer.wrap(b).getLong() }
    fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    fun write(b: ByteArray) = write(b, 0, b.size)
    fun write(b: ByteArray, o: Int, n: Int) = writeAll(h, b, o, n)
    override fun close() { if (h >= 0) { close(h); h = -1 } }
}
internal fun writeAll(h: Int, b: ByteArray, o: Int, n: Int) {
    if (n == 0) return
    if (h < 0) throw IOException("Stream Closed")
    b.usePinned { p -> var k = 0; while (k < n) { val r = platform.posix.write(h, p.addressOf(o + k), (n - k).toULong()); if (r < 0) { if (errno == EINTR) continue; throw IOException("write failed: ${strerror(errno)?.toKString()}") }; k += r.toInt() } }
}
class FileInputStream(f: File) : InputStream() {
    constructor(p: String) : this(File(p))
    private var h = open(f.path, O_RDONLY)
    init { if (h < 0) fail(f.path) }
    val fd get() = FileDescriptor(h)
    val channel: java.nio.channels.FileChannel get() = java.nio.channels.FileChannel(h) { close() }
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (h < 0) throw IOException("Stream Closed"); val r = b.usePinned { platform.posix.read(h, it.addressOf(off), len.toULong()) }; if (r < 0) throw IOException("read failed: ${strerror(errno)?.toKString()}"); return if (r == 0L) -1 else r.toInt() }
    override fun skip(n: Long): Long { val a = lseek(h, 0, SEEK_CUR); return lseek(h, n, SEEK_CUR) - a }
    override fun available(): Int = memScoped { val s = alloc<stat>(); fstat(h, s.ptr); (s.st_size - lseek(h, 0, SEEK_CUR)).coerceIn(0, Int.MAX_VALUE.toLong()).toInt() }
    override fun close() { if (h >= 0) { close(h); h = -1 } }
}
class FileOutputStream(f: File, append: Boolean = false) : OutputStream() {
    constructor(p: String, append: Boolean = false) : this(File(p), append)
    private var h = open(f.path, O_WRONLY or O_CREAT or (if (append) O_APPEND else O_TRUNC), 0x1A4)
    init { if (h < 0) fail(f.path) }
    val fd get() = FileDescriptor(h)
    val channel: java.nio.channels.FileChannel get() = java.nio.channels.FileChannel(h) { close() }
    override fun write(b: Int) = writeAll(h, byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, off: Int, len: Int) = writeAll(h, b, off, len)
    override fun close() { if (h >= 0) { close(h); h = -1 } }
}
class FileReader(f: File) : InputStreamReader(FileInputStream(f))
class FileWriter(f: File, append: Boolean = false) : OutputStreamWriter(FileOutputStream(f, append))
class PipedInputStream(n: Int = 65536) : InputStream() {
    internal val q = java.util.concurrent.LinkedBlockingQueue<ByteArray>(64); private var cur = ByteArray(0); private var p = 0; private var end = false
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; while (p >= cur.size) { if (end) return -1; cur = q.take(); p = 0; if (cur.isEmpty()) end = true }; val n = minOf(len, cur.size - p); cur.copyInto(b, off, p, p + n); p += n; return n }
}
class PipedOutputStream(private val i: PipedInputStream) : OutputStream() {
    override fun write(b: Int) = i.q.put(byteArrayOf(b.toByte()))
    override fun write(b: ByteArray, off: Int, len: Int) { if (len > 0) i.q.put(b.copyOfRange(off, off + len)) }
    override fun close() = i.q.put(ByteArray(0))
}
