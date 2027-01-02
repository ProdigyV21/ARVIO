@file:Suppress("unused")
package android.util

import java.io.File
import java.util.Locale

object Log {
    const val VERBOSE = 2; const val DEBUG = 3; const val INFO = 4; const val WARN = 5; const val ERROR = 6; const val ASSERT = 7
    /** In the app's log since it started; iOS has no logcat to read back. */
    private val kept = ArrayDeque<String>(); private val lock = platform.Foundation.NSLock()
    fun recent(): List<String> { lock.lock(); try { return kept.toList() } finally { lock.unlock() } }
    private fun out(p: Char, t: String?, m: String?, e: Throwable?): Int { val s = "$p/$t: $m" + (e?.let { "\n" + getStackTraceString(it) } ?: ""); lock.lock(); kept.addLast(s); if (kept.size > 2000) kept.removeFirst(); lock.unlock(); if (p != 'V') arvio.compat.note(s); return s.length }
    fun v(t: String?, m: String?, e: Throwable? = null) = out('V', t, m, e); fun d(t: String?, m: String?, e: Throwable? = null) = out('D', t, m, e); fun i(t: String?, m: String?, e: Throwable? = null) = out('I', t, m, e); fun w(t: String?, m: String?, e: Throwable? = null) = out('W', t, m, e); fun w(t: String?, e: Throwable) = out('W', t, "", e); fun e(t: String?, m: String?, e: Throwable? = null) = out('E', t, m, e); fun wtf(t: String?, m: String?, e: Throwable? = null) = out('E', t, m, e)
    fun println(p: Int, t: String?, m: String) = out("??VDIWE"[p.coerceIn(2, 6)], t, m, null)
    /** As with setprop on Android: start the app with `-log.<tag> YES` to follow one part. */
    fun isLoggable(t: String?, l: Int) = l >= INFO || platform.Foundation.NSUserDefaults.standardUserDefaults.boolForKey("log.$t")
    fun getStackTraceString(e: Throwable?): String = e?.stackTraceToString().orEmpty()
}
object Base64 {
    const val DEFAULT = 0; const val NO_PADDING = 1; const val NO_WRAP = 2; const val CRLF = 4; const val URL_SAFE = 8; const val NO_CLOSE = 16
    fun encodeToString(x: ByteArray?, f: Int): String { val b = x ?: throw NullPointerException(); var s = (if (f and URL_SAFE != 0) kotlin.io.encoding.Base64.UrlSafe else kotlin.io.encoding.Base64).encode(b); if (f and NO_PADDING != 0) s = s.trimEnd('='); if (f and NO_WRAP == 0 && s.isNotEmpty()) { val nl = if (f and CRLF != 0) "\r\n" else "\n"; s = s.chunked(76).joinToString(nl, postfix = nl) }; return s }
    fun encodeToString(b: ByteArray, o: Int, n: Int, f: Int) = encodeToString(b.copyOfRange(o, o + n), f)
    fun encode(b: ByteArray, f: Int): ByteArray = encodeToString(b, f).encodeToByteArray()
    fun decode(s: String, f: Int): ByteArray {
        val u = f and URL_SAFE != 0; val t = StringBuilder(s.length + 3)
        for (c in s) { if (c == '=') break; if (c.isLetterOrDigit() && c < '\u0080') t.append(c) else if (c == if (u) '-' else '+') t.append('+') else if (c == if (u) '_' else '/') t.append('/') else if (c == '\n' || c == '\r' || c == ' ' || c == '\t') continue else throw IllegalArgumentException("bad base-64") }
        if (t.length % 4 == 1) throw IllegalArgumentException("bad base-64")
        while (t.length % 4 != 0) t.append('=')
        return kotlin.io.encoding.Base64.withPadding(kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL).let { d -> try { d.decode(t) } catch (_: IllegalArgumentException) { loose(t.toString()) } }
    }
    private fun loose(s: String): ByteArray { val a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"; val o = java.io.ByteArrayOutputStream(); var v = 0; var n = 0; for (c in s) { if (c == '=') break; v = (v shl 6) or a.indexOf(c); n += 6; if (n >= 8) { n -= 8; o.write(v shr n and 255) } }; return o.toByteArray() }
    fun decode(b: ByteArray, f: Int): ByteArray = decode(b.decodeToString(), f)
}
class AtomicFile(private val f: File) {
    private val n = File(f.path + ".new")
    val baseFile get() = f
    fun exists() = f.exists(); fun delete() { f.delete(); n.delete() }; val lastModifiedTime get() = f.lastModified()
    fun startWrite(): java.io.FileOutputStream { f.parentFile?.mkdirs(); return java.io.FileOutputStream(n) }
    fun finishWrite(o: java.io.FileOutputStream?) { o?.flush(); o?.close(); platform.posix.rename(n.path, f.path) }
    fun failWrite(o: java.io.FileOutputStream?) { o?.close(); n.delete() }
    fun openRead() = java.io.FileInputStream(f); fun readFully(): ByteArray = openRead().use { it.readBytes() }
}
class DisplayMetrics { var density = 1f; var scaledDensity = 1f; var densityDpi = 160; var widthPixels = 0; var heightPixels = 0; var xdpi = 160f; var ydpi = 160f }
object TypedValue { const val COMPLEX_UNIT_PX = 0; const val COMPLEX_UNIT_DIP = 1; const val COMPLEX_UNIT_SP = 2; fun applyDimension(u: Int, v: Float, m: DisplayMetrics) = when (u) { 0 -> v; 1 -> v * m.density; else -> v * m.scaledDensity } }
class Size(val width: Int, val height: Int)
class Rational(val numerator: Int, val denominator: Int) { fun toFloat() = numerator.toFloat() / denominator }
class Range<T : Comparable<T>>(val lower: T, val upper: T) { operator fun contains(v: T) = v in lower..upper }
open class Pair<A, B>(val first: A, val second: B)
open class LruCache<K : Any, V : Any>(private var max: Int) {
    private val m = LinkedHashMap<K, V>(); private var n = 0; private val lock = platform.Foundation.NSRecursiveLock()
    protected open fun sizeOf(key: K, value: V) = 1; protected open fun create(key: K): V? = null; protected open fun entryRemoved(evicted: Boolean, key: K, oldValue: V, newValue: V?) {}
    private inline fun <T> l(f: () -> T): T { lock.lock(); try { return f() } finally { lock.unlock() } }
    operator fun get(k: K): V? = l { val v = m.remove(k); if (v != null) { m[k] = v; v } else create(k)?.also { put(k, it) } }
    fun put(k: K, v: V): V? { val old = l { val o = m.remove(k); if (o != null) n -= sizeOf(k, o); m[k] = v; n += sizeOf(k, v); o }; if (old != null) entryRemoved(false, k, old, v); trimToSize(max); return old }
    operator fun set(k: K, v: V) { put(k, v) }
    fun remove(k: K): V? { val o = l { m.remove(k)?.also { n -= sizeOf(k, it) } }; if (o != null) entryRemoved(false, k, o, null); return o }
    fun trimToSize(x: Int) { while (true) { val e = l { if (n <= x || m.isEmpty()) null else m.entries.first().let { it.key to it.value }.also { m.remove(it.first); n -= sizeOf(it.first, it.second) } } ?: return; entryRemoved(true, e.first, e.second, null) } }
    fun resize(x: Int) { max = x; trimToSize(x) }; fun evictAll() = trimToSize(-1); fun size() = l { n }; fun maxSize() = max; fun snapshot(): Map<K, V> = l { LinkedHashMap(m) }
}
class SparseArray<T>(n: Int = 10) { private val m = java.util.TreeMap<Int, T>(); operator fun get(k: Int): T? = m[k]; fun get(k: Int, d: T): T = m[k] ?: d; fun put(k: Int, v: T) { m[k] = v }; operator fun set(k: Int, v: T) { m[k] = v }; fun size() = m.size; fun keyAt(i: Int) = m.keys.elementAt(i); fun valueAt(i: Int): T = m.values.elementAt(i); fun remove(k: Int) { m.remove(k) }; fun clear() = m.clear(); fun indexOfKey(k: Int) = m.keys.indexOf(k) }
class ArraySet<T> : MutableSet<T> by LinkedHashSet()
class ArrayMap<K, V> : MutableMap<K, V> by LinkedHashMap()
enum class JsonToken { BEGIN_ARRAY, END_ARRAY, BEGIN_OBJECT, END_OBJECT, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }
class JsonReader(r: java.io.Reader) : java.io.Closeable {
    private val g = com.google.gson.stream.JsonReader(r)
    var isLenient: Boolean by g::isLenient
    fun beginObject() = g.beginObject(); fun endObject() = g.endObject(); fun beginArray() = g.beginArray(); fun endArray() = g.endArray(); fun hasNext() = g.hasNext(); fun nextName(): String = g.nextName(); fun nextString(): String = g.nextString(); fun nextInt() = g.nextInt(); fun nextLong() = g.nextLong(); fun nextDouble() = g.nextDouble(); fun nextBoolean() = g.nextBoolean(); fun nextNull() = g.nextNull(); fun skipValue() = g.skipValue(); fun peek() = JsonToken.valueOf(g.peek().name); override fun close() = g.close()
}
object Patterns { val WEB_URL = java.util.regex.Pattern.compile("(https?://)?[\\w.-]+\\.[a-z]{2,}(:\\d+)?(/\\S*)?", java.util.regex.Pattern.CASE_INSENSITIVE); val EMAIL_ADDRESS = java.util.regex.Pattern.compile("[a-zA-Z0-9+._%\\-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9\\-]{0,64}(\\.[a-zA-Z0-9][a-zA-Z0-9\\-]{0,25})+") }
