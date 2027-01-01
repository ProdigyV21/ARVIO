@file:Suppress("unused")
package kotlin.io

import java.io.*
import java.nio.charset.Charset

const val DEFAULT_BUFFER_SIZE = 8192
internal object Unit0 { fun File.copyToFile(t: File) { inputStream().use { i -> t.outputStream().use { o -> i.copyTo(o) } } } }

inline fun <T : Closeable?, R> T.use(block: (T) -> R): R {
    kotlin.contracts.contract { callsInPlace(block, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    var e: Throwable? = null
    try { return block(this) } catch (x: Throwable) { e = x; throw x } finally {
        if (this != null) { if (e == null) close() else try { close() } catch (_: Throwable) {} }
    }
}

open class FileSystemException(val file: File, val other: File? = null, val reason: String? = null) : java.io.IOException(reason ?: file.path)
open class FileAlreadyExistsException(file: File, other: File? = null, reason: String? = null) : FileSystemException(file, other, reason)
open class NoSuchFileException(file: File, other: File? = null, reason: String? = null) : FileSystemException(file, other, reason)

fun InputStream.copyTo(o: OutputStream, size: Int = 65536): Long { val b = ByteArray(size); var t = 0L; while (true) { val n = read(b); if (n < 0) return t; o.write(b, 0, n); t += n } }
fun InputStream.readBytes(): ByteArray { val o = ByteArrayOutputStream(maxOf(8192, available())); copyTo(o); return o.toByteArray() }
fun InputStream.buffered(n: Int = 8192): BufferedInputStream = this as? BufferedInputStream ?: BufferedInputStream(this, n)
fun InputStream.reader(c: Charset = Charset.UTF8) = InputStreamReader(this, c)
fun InputStream.bufferedReader(c: Charset = Charset.UTF8) = BufferedReader(InputStreamReader(this, c))
operator fun InputStream.iterator(): Iterator<Byte> = readBytes().iterator()
fun OutputStream.buffered(n: Int = 8192): BufferedOutputStream = this as? BufferedOutputStream ?: BufferedOutputStream(this, n)
fun OutputStream.writer(c: Charset = Charset.UTF8) = OutputStreamWriter(this, c)
fun OutputStream.bufferedWriter(c: Charset = Charset.UTF8) = BufferedWriter(OutputStreamWriter(this, c))
fun String.byteInputStream(c: Charset = Charset.UTF8) = ByteArrayInputStream(c.encodeString(this))
fun ByteArray.inputStream() = ByteArrayInputStream(this)
fun ByteArray.inputStream(off: Int, n: Int) = ByteArrayInputStream(this, off, n)
fun String.reader() = StringReader(this)
fun Reader.buffered(n: Int = 8192): BufferedReader = this as? BufferedReader ?: BufferedReader(this, n)
fun Reader.readText(): String { val b = StringBuilder(); val c = CharArray(8192); while (true) { val n = read(c, 0, c.size); if (n < 0) break; b.appendRange(c, 0, n) }; return b.toString() }
fun Reader.readLines(): List<String> = useLines { it.toList() }
fun Reader.forEachLine(f: (String) -> Unit) = useLines { it.forEach(f) }
inline fun <T> Reader.useLines(block: (Sequence<String>) -> T): T = buffered().use { block(it.lineSequence()) }
fun BufferedReader.lineSequence(): Sequence<String> = generateSequence { readLine() }.constrainOnce()
fun Reader.copyTo(w: Writer, n: Int = 8192): Long { val c = CharArray(n); var t = 0L; while (true) { val k = read(c, 0, n); if (k < 0) return t; w.write(c, 0, k); t += k } }
fun Writer.buffered(n: Int = 8192): BufferedWriter = this as? BufferedWriter ?: BufferedWriter(this, n)

val File.extension: String get() = name.substringAfterLast('.', "")
val File.nameWithoutExtension: String get() = name.substringBeforeLast(".")
val File.invariantSeparatorsPath: String get() = path
fun File.inputStream() = FileInputStream(this)
fun File.outputStream() = FileOutputStream(this)
fun File.reader(c: Charset = Charset.UTF8) = InputStreamReader(FileInputStream(this), c)
fun File.writer(c: Charset = Charset.UTF8) = OutputStreamWriter(FileOutputStream(this), c)
fun File.bufferedReader(c: Charset = Charset.UTF8, n: Int = 8192) = BufferedReader(reader(c), n)
fun File.bufferedWriter(c: Charset = Charset.UTF8, n: Int = 8192) = BufferedWriter(writer(c), n)
fun File.printWriter(c: Charset = Charset.UTF8) = PrintWriter(bufferedWriter(c))
fun File.readBytes(): ByteArray = inputStream().use { i -> val n = length().toInt(); val b = ByteArray(n); var o = 0; while (o < n) { val r = i.read(b, o, n - o); if (r < 0) break; o += r }; if (o < n) b.copyOf(o) else { val rest = i.readBytes(); if (rest.isEmpty()) b else b + rest } }
fun File.writeBytes(a: ByteArray) = outputStream().use { it.write(a) }
fun File.appendBytes(a: ByteArray) = FileOutputStream(this, true).use { it.write(a) }
fun File.readText(c: Charset = Charset.UTF8): String = readBytes().let { c.decodeBytes(it, 0, it.size) }
fun File.writeText(s: String, c: Charset = Charset.UTF8) = writeBytes(c.encodeString(s))
fun File.appendText(s: String, c: Charset = Charset.UTF8) = appendBytes(c.encodeString(s))
fun File.readLines(c: Charset = Charset.UTF8): List<String> = bufferedReader(c).readLines()
fun File.forEachLine(c: Charset = Charset.UTF8, f: (String) -> Unit) = bufferedReader(c).forEachLine(f)
inline fun <T> File.useLines(c: Charset = Charset.UTF8, block: (Sequence<String>) -> T): T = bufferedReader(c).useLines(block)
fun File.resolve(s: String) = if (s.startsWith("/")) File(s) else File(this, s)
fun File.resolve(f: File) = resolve(f.path)
fun File.resolveSibling(s: String) = File(parentFile, s)
fun File.startsWith(f: File) = path == f.path || path.startsWith(f.path.trimEnd('/') + "/")
fun File.relativeTo(b: File) = File(toRelativeString(b))
fun File.toRelativeString(b: File) = if (path == b.path) "" else path.removePrefix(b.path.trimEnd('/') + "/")
fun File.normalize() = canonicalFile
fun File.copyTo(t: File, overwrite: Boolean = false, bufferSize: Int = 65536): File {
    if (!exists()) throw NoSuchFileException(this, null, "The source file doesn't exist.")
    if (t.exists() && !overwrite) throw FileAlreadyExistsException(this, t, "The destination file already exists.")
    if (isDirectory) { t.mkdirs(); return t }
    t.parentFile?.mkdirs()
    inputStream().use { i -> t.outputStream().use { o -> i.copyTo(o, bufferSize) } }
    return t
}
fun File.copyRecursively(t: File, overwrite: Boolean = false): Boolean { if (isDirectory) { t.mkdirs(); listFiles()?.forEach { it.copyRecursively(File(t, it.name), overwrite) } } else copyTo(t, overwrite); return true }
fun File.deleteRecursively(): Boolean { var ok = true; if (isDirectory) listFiles()?.forEach { ok = it.deleteRecursively() && ok }; return (delete() || !exists()) && ok }
fun File.walkTopDown(): FileTreeWalk = FileTreeWalk(this, true)
fun File.walkBottomUp(): FileTreeWalk = FileTreeWalk(this, false)
fun File.walk(): FileTreeWalk = walkTopDown()
class FileTreeWalk(private val root: File, private val topDown: Boolean, private val depth: Int = Int.MAX_VALUE) : Sequence<File> {
    fun maxDepth(d: Int) = FileTreeWalk(root, topDown, d)
    /** A folder that can't be read is passed over here in any case. */
    fun onFail(f: (File, java.io.IOException) -> Unit) = this
    private fun go(f: File, d: Int): Sequence<File> = sequence { if (topDown) yield(f); if (d > 0 && f.isDirectory) f.listFiles()?.forEach { yieldAll(go(it, d - 1)) }; if (!topDown) yield(f) }
    override fun iterator() = go(root, depth).iterator()
}
fun createTempFile(prefix: String = "tmp", suffix: String? = null, directory: File? = null): File = File.createTempFile(prefix, suffix, directory)
