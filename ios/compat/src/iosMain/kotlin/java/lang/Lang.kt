@file:Suppress("unused", "UNCHECKED_CAST")
package java.lang

import kotlin.reflect.KClass
import kotlin.native.identityHashCode
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.posix.*

fun interface Runnable { fun run() }
interface Comparable<T> : kotlin.Comparable<T>
typealias Exception = kotlin.Exception
typealias RuntimeException = kotlin.RuntimeException
typealias IllegalStateException = kotlin.IllegalStateException
typealias IllegalArgumentException = kotlin.IllegalArgumentException
typealias NumberFormatException = kotlin.NumberFormatException
typealias IndexOutOfBoundsException = kotlin.IndexOutOfBoundsException
typealias UnsupportedOperationException = kotlin.UnsupportedOperationException
typealias NullPointerException = kotlin.NullPointerException
typealias Throwable = kotlin.Throwable
typealias Error = kotlin.Error
typealias OutOfMemoryError = kotlin.OutOfMemoryError
typealias StringBuilder = kotlin.text.StringBuilder
typealias Number = kotlin.Number
typealias AutoCloseable = kotlin.AutoCloseable

open class InterruptedException(message: String? = null) : kotlin.Exception(message)
open class SecurityException(message: String? = null, cause: kotlin.Throwable? = null) : kotlin.RuntimeException(message, cause)
open class ReflectiveOperationException(message: String? = null, cause: kotlin.Throwable? = null) : kotlin.Exception(message, cause)
open class ClassNotFoundException(message: String? = null, cause: kotlin.Throwable? = null) : ReflectiveOperationException(message, cause)
open class NoSuchMethodException(message: String? = null) : ReflectiveOperationException(message)
open class NoSuchFieldException(message: String? = null) : ReflectiveOperationException(message)
open class CloneNotSupportedException(message: String? = null) : kotlin.Exception(message)
open class LinkageError(message: String? = null, cause: kotlin.Throwable? = null) : kotlin.Error(message, cause)
open class NoClassDefFoundError(message: String? = null) : LinkageError(message)
open class UnsatisfiedLinkError(message: String? = null) : LinkageError(message)
open class StackOverflowError(message: String? = null) : kotlin.Error(message)

class StackTraceElement(private val text: String) {
    val className: String get() = text
    val methodName: String get() = text
    val fileName: String? get() = null
    val lineNumber: Int get() = 0
    override fun toString() = text
}

open class Process
/** A thing to wait on, inside synchronized(it). */
open class Object {
    private val c = platform.Foundation.NSCondition()
    private var turn = 0L
    fun notifyAll() { c.lock(); turn++; c.broadcast(); c.unlock() }
    fun notify() = notifyAll()
    fun wait(ms: kotlin.Long = 0) {
        val me = Thread.currentThread()
        if (me.takeInterrupt()) throw InterruptedException()
        val end = if (ms > 0) System.nanoTime() + ms * 1_000_000 else kotlin.Long.MAX_VALUE
        c.lock()
        val t = turn
        Monitors.exit(this)
        while (turn == t && !me.isInterrupted) {
            val left = end - System.nanoTime()
            if (left <= 0) break
            c.waitUntilDate(platform.Foundation.NSDate.dateWithTimeIntervalSinceNow(minOf(left / 1e9, .2)))
        }
        c.unlock()
        Monitors.enter(this)
        if (me.takeInterrupt()) throw InterruptedException()
    }
}
class StringBuffer(private val b: kotlin.text.StringBuilder = kotlin.text.StringBuilder()) : CharSequence by b, Appendable by b {
    override fun toString() = b.toString()
}

/** One re-entrant lock per object, made when needed and given back when nobody holds it. */
object Monitors {
    class Monitor {
        var key: Any? = null
        var users = 0
        val lock = NSRecursiveLock()
    }
    private class Stripe {
        val lock = platform.Foundation.NSLock()
        var items = arrayOfNulls<Monitor>(4)
        var size = 0
        val spare = ArrayList<Monitor>()
    }
    private val stripes = Array(128) { Stripe() }
    private fun stripe(o: Any) = stripes[(o.identityHashCode().let { it xor (it ushr 9) }) and 127]

    fun enter(o: Any) {
        val s = stripe(o)
        s.lock.lock()
        var m: Monitor? = null
        for (i in 0 until s.size) if (s.items[i]!!.key === o) { m = s.items[i]; break }
        if (m == null) {
            m = if (s.spare.isNotEmpty()) s.spare.removeAt(s.spare.size - 1) else Monitor()
            m.key = o
            if (s.size == s.items.size) s.items = s.items.copyOf(s.size * 2)
            s.items[s.size++] = m
        }
        m.users++
        s.lock.unlock()
        m.lock.lock()
    }

    fun exit(o: Any) {
        val s = stripe(o)
        s.lock.lock()
        for (i in 0 until s.size) {
            val m = s.items[i]!!
            if (m.key === o) {
                m.lock.unlock()
                if (--m.users == 0) {
                    m.key = null
                    s.items[i] = s.items[s.size - 1]
                    s.items[--s.size] = null
                    if (s.spare.size < 8) s.spare.add(m)
                }
                break
            }
        }
        s.lock.unlock()
    }
}

class Class<T> private constructor(val kclass: KClass<*>, val component: Class<*>? = null) : java.lang.reflect.Type {
    val simpleName: String get() = kclass.simpleName ?: ""
    val name: String get() = kclass.qualifiedName ?: simpleName
    val canonicalName: String? get() = kclass.qualifiedName
    override val typeName: String get() = name
    val classLoader: ClassLoader? get() = ClassLoader
    val isInterface: kotlin.Boolean get() = false
    val isArray: kotlin.Boolean get() = component != null
    val componentType: Class<*>? get() = component
    val isEnum: kotlin.Boolean get() = false
    fun isInstance(o: Any?): kotlin.Boolean = o != null && kclass.isInstance(o)
    fun cast(o: Any?): T { if (o != null && !kclass.isInstance(o)) throw ClassCastException("${o::class.simpleName} cannot be cast to $simpleName"); return o as T }
    fun isAssignableFrom(other: Class<*>): kotlin.Boolean = kclass == other.kclass
    fun getResourceAsStream(name: String): java.io.InputStream? = java.io.File(android.content.res.AppFiles.root, "java/" + name.removePrefix("/")).takeIf { it.isFile }?.let { java.io.FileInputStream(it) }
    fun getDeclaredMethod(name: String, vararg types: Any?): java.lang.reflect.Method = throw NoSuchMethodException(name)
    fun getMethod(name: String, vararg types: Any?): java.lang.reflect.Method = throw NoSuchMethodException(name)
    fun getDeclaredField(name: String): java.lang.reflect.Field = throw NoSuchFieldException(name)
    fun getField(name: String): java.lang.reflect.Field = throw NoSuchFieldException(name)
    fun getDeclaredConstructor(vararg types: Any?): java.lang.reflect.Constructor<*> = throw NoSuchMethodException(name)
    val declaredFields: Array<java.lang.reflect.Field> get() = arvio.compat.gson.ModelRegistry.fieldNames(kclass).map { java.lang.reflect.Field(it) }.toTypedArray()
    val declaredMethods: Array<java.lang.reflect.Method> get() = emptyArray()
    val methods: Array<java.lang.reflect.Method> get() = emptyArray()
    val superclass: Class<*>? get() = null
    val interfaces: Array<Class<*>> get() = emptyArray()
    val enumConstants: Array<Any?>? get() = null
    override fun equals(other: Any?) = other is Class<*> && other.kclass == kclass && other.component == component
    override fun hashCode() = kclass.hashCode()
    override fun toString() = "class $name"
    companion object {
        fun <T : Any> of(k: KClass<T>): Class<T> = Class(k)
        fun <T : Any> arrayOf(k: KClass<T>): Class<Array<T>> = Class<Array<T>>(Array::class as KClass<Array<T>>, Class<T>(k))
        fun forName(name: String): Class<*> = throw ClassNotFoundException(name)
        fun forName(name: String, init: kotlin.Boolean, loader: ClassLoader?): Class<*> = throw ClassNotFoundException(name)
    }
}

object ClassLoader {
    fun loadClass(name: String): Class<*> = throw ClassNotFoundException(name)
    fun getResourceAsStream(name: String): java.io.InputStream? = java.io.File(android.content.res.AppFiles.root, "java/" + name.removePrefix("/")).takeIf { it.isFile }?.let { java.io.FileInputStream(it) }
}

open class Thread(private val target: Runnable? = null, name: String? = null) : Runnable {
    constructor(name: String) : this(null as Runnable?, name)
    constructor(block: () -> Unit) : this(Runnable { block() })
    constructor(block: () -> Unit, name: String) : this(Runnable { block() }, name)
    constructor(group: Any?, target: Runnable?, name: String, stackSize: kotlin.Long) : this(target, name) { this.stack = stackSize }

    var name: String = name ?: "Thread-${nextNumber()}"
    var isDaemon: kotlin.Boolean = false
    var priority: Int = NORM_PRIORITY
    var uncaughtExceptionHandler: UncaughtExceptionHandler? = null
    private var stack = 0L
    private var ns: NSThread? = null
    private val done = java.util.concurrent.CountDownLatch(1)
    @kotlin.concurrent.Volatile private var interrupted = false
    @kotlin.concurrent.Volatile private var started = false
    var id: kotlin.Long = counter.toLong()
    val isAlive: kotlin.Boolean get() = started && done.count > 0
    val isInterrupted: kotlin.Boolean get() = interrupted
    val stackTrace: Array<StackTraceElement> get() = emptyArray()
    fun threadId(): kotlin.Long = id
    val state: State get() = if (!started) State.NEW else if (isAlive) State.RUNNABLE else State.TERMINATED
    enum class State { NEW, RUNNABLE, BLOCKED, WAITING, TIMED_WAITING, TERMINATED }

    override fun run() { target?.run() }

    open fun start() {
        check(!started) { "Thread already started" }
        started = true
        val t = NSThread {
            attach(this)
            try {
                run()
            } catch (e: kotlin.Throwable) {
                val h = uncaughtExceptionHandler ?: getDefaultUncaughtExceptionHandler()
                if (h != null) h.uncaughtException(this, e) else arvio.compat.note("Uncaught in $name: ${e.stackTraceToString()}")
            } finally {
                done.countDown()
            }
        }
        t.name = name
        t.stackSize = (if (stack > 0) stack else 2L * 1024 * 1024).toULong()
        ns = t
        t.start()
    }

    open fun interrupt() {
        interrupted = true
        java.util.concurrent.locks.Parking.wake(this)
    }

    fun join(millis: kotlin.Long = 0) {
        if (millis <= 0) done.await() else done.await(millis, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    internal fun takeInterrupt(): kotlin.Boolean { val r = interrupted; interrupted = false; return r }

    fun interface UncaughtExceptionHandler { fun uncaughtException(thread: Thread, throwable: kotlin.Throwable) }

    companion object {
        const val MIN_PRIORITY = 1
        const val NORM_PRIORITY = 5
        const val MAX_PRIORITY = 10
        private var counter = 0
        private fun nextNumber(): Int = ++counter
        private var default: UncaughtExceptionHandler? = null
        fun setDefaultUncaughtExceptionHandler(h: UncaughtExceptionHandler?) {
            default = h
            if (h != null) kotlin.native.setUnhandledExceptionHook { arvio.compat.note("Uncaught: ${it.stackTraceToString().take(3000)}"); h.uncaughtException(currentThread(), it) }
        }
        fun getDefaultUncaughtExceptionHandler(): UncaughtExceptionHandler? = default
        internal fun attach(t: Thread) { Current.thread = t }
        fun currentThread(): Thread = Current.thread ?: Thread(NSThread.currentThread.name?.takeIf { it.isNotEmpty() } ?: if (NSThread.isMainThread) "main" else "worker").also { Current.thread = it }
        fun sleep(millis: kotlin.Long) {
            val t = currentThread()
            if (t.takeInterrupt()) throw InterruptedException()
            java.util.concurrent.locks.Parking.sleep(t, millis)
            if (t.takeInterrupt()) throw InterruptedException()
        }
        fun interrupted(): kotlin.Boolean = currentThread().takeInterrupt()
        fun yield() { sched_yield() }
        fun holdsLock(o: Any): kotlin.Boolean = false
    }
}

@kotlin.native.concurrent.ThreadLocal
private object Current { var thread: Thread? = null }

open class ThreadLocal<T> {
    private val map = HashMap<kotlin.Long, T>()
    protected open fun initialValue(): T? = null
    fun get(): T = synchronized(map) {
        val id = Thread.currentThread().id
        if (id !in map) map[id] = initialValue() as T
        arvio.compat.plat(map[id])
    }
    fun set(v: T?) { synchronized(map) { map[Thread.currentThread().id] = v as T } }
    fun remove() { synchronized(map) { map.remove(Thread.currentThread().id) } }
    private class Initial<T>(val make: () -> T) : ThreadLocal<T>() { override fun initialValue(): T? = make() }
    companion object { fun <T> withInitial(make: () -> T): ThreadLocal<T> = Initial(make) }
}

object System {
    private val startNano = clock_gettime_nsec_np(CLOCK_UPTIME_RAW.toUInt())
    fun currentTimeMillis(): kotlin.Long = memScoped {
        val t = alloc<timeval>()
        gettimeofday(t.ptr, null)
        t.tv_sec * 1000L + t.tv_usec / 1000
    }
    fun nanoTime(): kotlin.Long = (clock_gettime_nsec_np(CLOCK_UPTIME_RAW.toUInt()) - startNano).toLong() + 1_000_000_000L
    fun identityHashCode(o: Any?): Int = o?.identityHashCode() ?: 0
    fun arraycopy(src: Any, sp: Int, dst: Any, dp: Int, n: Int) {
        when (src) {
            is ByteArray -> src.copyInto(dst as ByteArray, dp, sp, sp + n)
            is FloatArray -> src.copyInto(dst as FloatArray, dp, sp, sp + n)
            is ShortArray -> src.copyInto(dst as ShortArray, dp, sp, sp + n)
            is IntArray -> src.copyInto(dst as IntArray, dp, sp, sp + n)
            is LongArray -> src.copyInto(dst as LongArray, dp, sp, sp + n)
            is CharArray -> src.copyInto(dst as CharArray, dp, sp, sp + n)
            is Array<*> -> (src as Array<Any?>).copyInto(dst as Array<Any?>, dp, sp, sp + n)
            else -> throw IllegalArgumentException("arraycopy")
        }
    }
    fun getProperty(name: String): String? = when (name) {
        "line.separator" -> "\n"
        "file.separator" -> "/"
        "java.io.tmpdir" -> NSTemporaryDirectory()
        "os.version" -> platform.UIKit.UIDevice.currentDevice.systemVersion
        "os.arch" -> "aarch64"
        "os.name" -> "iOS"
        else -> null
    }
    fun getProperty(name: String, default: String): String = getProperty(name) ?: default
    fun setProperty(name: String, value: String): String? = null
    fun getenv(name: String): String? = NSProcessInfo.processInfo.environment[name] as? String
    fun lineSeparator(): String = "\n"
    fun loadLibrary(name: String) { if (name != "tdjni" || arvio.compat.host.Hosts.telegram == null) throw UnsatisfiedLinkError(name) }
    fun gc() {}
    val err: java.io.PrintStream = java.io.PrintStream.Log
    val out: java.io.PrintStream = java.io.PrintStream.Log
}

object Math {
    const val PI = kotlin.math.PI
    fun abs(a: Int) = kotlin.math.abs(a)
    fun abs(a: kotlin.Long) = kotlin.math.abs(a)
    fun abs(a: kotlin.Float) = kotlin.math.abs(a)
    fun abs(a: kotlin.Double) = kotlin.math.abs(a)
    fun max(a: Int, b: Int) = if (a > b) a else b
    fun max(a: kotlin.Long, b: kotlin.Long) = if (a > b) a else b
    fun max(a: kotlin.Float, b: kotlin.Float) = kotlin.math.max(a, b)
    fun max(a: kotlin.Double, b: kotlin.Double) = kotlin.math.max(a, b)
    fun min(a: Int, b: Int) = if (a < b) a else b
    fun min(a: kotlin.Long, b: kotlin.Long) = if (a < b) a else b
    fun min(a: kotlin.Float, b: kotlin.Float) = kotlin.math.min(a, b)
    fun min(a: kotlin.Double, b: kotlin.Double) = kotlin.math.min(a, b)
    fun round(a: kotlin.Float): Int = kotlin.math.floor(a + 0.5f).toInt()
    fun round(a: kotlin.Double): kotlin.Long = kotlin.math.floor(a + 0.5).toLong()
    fun ceil(a: kotlin.Double) = kotlin.math.ceil(a)
    fun floor(a: kotlin.Double) = kotlin.math.floor(a)
    fun pow(a: kotlin.Double, b: kotlin.Double) = platform.posix.pow(a, b)
    fun sqrt(a: kotlin.Double) = kotlin.math.sqrt(a)
    fun sin(a: kotlin.Double) = kotlin.math.sin(a)
    fun cos(a: kotlin.Double) = kotlin.math.cos(a)
    fun log(a: kotlin.Double) = kotlin.math.ln(a)
    fun log10(a: kotlin.Double) = kotlin.math.log10(a)
    fun exp(a: kotlin.Double) = kotlin.math.exp(a)
    fun atan2(a: kotlin.Double, b: kotlin.Double) = kotlin.math.atan2(a, b)
    fun hypot(a: kotlin.Double, b: kotlin.Double) = kotlin.math.hypot(a, b)
    fun random() = kotlin.random.Random.nextDouble()
    fun floorMod(a: Int, b: Int) = a.mod(b)
    fun floorMod(a: kotlin.Long, b: kotlin.Long) = a.mod(b)
    fun floorMod(a: kotlin.Long, b: Int) = a.mod(b)
    fun floorDiv(a: Int, b: Int) = a.floorDiv(b)
    fun floorDiv(a: kotlin.Long, b: kotlin.Long) = a.floorDiv(b)
    fun toRadians(a: kotlin.Double) = a / 180.0 * PI
    fun addExact(a: kotlin.Long, b: kotlin.Long): kotlin.Long { val r = a + b; if (((a xor r) and (b xor r)) < 0) throw ArithmeticException("long overflow"); return r }
    fun subtractExact(a: kotlin.Long, b: kotlin.Long): kotlin.Long { val r = a - b; if (((a xor b) and (a xor r)) < 0) throw ArithmeticException("long overflow"); return r }
    fun rint(a: kotlin.Double) = kotlin.math.round(a)
    fun multiplyExact(a: kotlin.Long, b: kotlin.Long): kotlin.Long { val r = a * b; if (a != 0L && (r / a != b || (a == -1L && b == kotlin.Long.MIN_VALUE))) throw ArithmeticException("long overflow"); return r }
    fun toIntExact(a: kotlin.Long): Int { if (a.toInt().toLong() != a) throw ArithmeticException("integer overflow"); return a.toInt() }
}

class Runtime private constructor() {
    fun availableProcessors(): Int = NSProcessInfo.processInfo.activeProcessorCount.toInt()
    fun maxMemory(): kotlin.Long = minOf(NSProcessInfo.processInfo.physicalMemory.toLong() / 4, 1024L * 1024 * 1024)
    fun totalMemory(): kotlin.Long = maxMemory()
    fun freeMemory(): kotlin.Long = maxMemory() / 2
    fun gc() {}
    /** Android ends the app this way to start it anew. */
    fun exit(code: Int) { platform.posix.exit(code) }
    fun exec(cmd: Any): Process = throw java.io.IOException("not possible on iOS")
    fun exec(cmd: Array<String>): Process = throw java.io.IOException("not possible on iOS")
    companion object { private val one = Runtime(); fun getRuntime(): Runtime = one }
}

object Character {
    const val MIN_RADIX = 2
    fun isLetter(c: Char) = c.isLetter()
    fun isDigit(c: Char) = c.isDigit()
    fun isLetterOrDigit(c: Char) = c.isLetterOrDigit()
    fun isWhitespace(c: Char) = c.isWhitespace()
    fun isUpperCase(c: Char) = c.isUpperCase()
    fun isISOControl(c: Int) = c in 0..0x1f || c in 0x7f..0x9f
    fun isISOControl(c: Char) = c.isISOControl()
    fun digit(c: Char, radix: Int): Int = c.digitToIntOrNull(radix) ?: -1
    fun forDigit(d: Int, radix: Int): Char = d.digitToChar(radix).lowercaseChar()
    fun toUpperCase(c: Char) = c.uppercaseChar()
    fun toLowerCase(c: Char) = c.lowercaseChar()
    fun getNumericValue(c: Char): Int = c.digitToIntOrNull(36) ?: -1
    fun charCount(cp: Int) = if (cp >= 0x10000) 2 else 1
    fun isSupplementaryCodePoint(cp: Int) = cp >= 0x10000
    fun isSurrogate(c: Char) = c.isSurrogate()
    fun isHighSurrogate(c: Char) = c.isHighSurrogate()
    fun isLowSurrogate(c: Char) = c.isLowSurrogate()
    fun toCodePoint(h: Char, l: Char) = ((h.code - 0xD800) shl 10) + (l.code - 0xDC00) + 0x10000
    fun toChars(cp: Int): CharArray = if (cp < 0x10000) charArrayOf(cp.toChar()) else charArrayOf((0xD800 + ((cp - 0x10000) shr 10)).toChar(), (0xDC00 + ((cp - 0x10000) and 0x3FF)).toChar())
    fun isLetter(cp: Int): kotlin.Boolean = Codepoints.category(cp).let { it in 1..5 }
    fun isDigit(cp: Int): kotlin.Boolean = cp < 0x10000 && cp.toChar().isDigit()
    fun isLetterOrDigit(cp: Int): kotlin.Boolean = isLetter(cp) || isDigit(cp)
    fun isWhitespace(cp: Int): kotlin.Boolean = cp < 0x10000 && cp.toChar().isWhitespace()
    fun isEmoji(cp: Int): kotlin.Boolean = cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF
    fun getType(c: Char): Int = Codepoints.category(c.code)
    fun getType(cp: Int): Int = Codepoints.category(cp)
    fun getDirectionality(c: Char): Byte = Codepoints.direction(c.code)
    fun getDirectionality(cp: Int): Byte = Codepoints.direction(cp)
    const val NON_SPACING_MARK: Byte = 6
    const val ENCLOSING_MARK: Byte = 7
    const val COMBINING_SPACING_MARK: Byte = 8
    const val DIRECTIONALITY_LEFT_TO_RIGHT: Byte = 0
    const val DIRECTIONALITY_RIGHT_TO_LEFT: Byte = 1
    const val DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC: Byte = 2
    const val FORMAT: Byte = 16
    const val OTHER_SYMBOL: Byte = 28
    const val SURROGATE: Byte = 19

    /** The blocks the app asks for; any other letter is OTHER. */
    enum class UnicodeBlock {
        BASIC_LATIN, LATIN_1_SUPPLEMENT, LATIN_EXTENDED_A, LATIN_EXTENDED_B, LATIN_EXTENDED_ADDITIONAL, IPA_EXTENSIONS, PHONETIC_EXTENSIONS, PHONETIC_EXTENSIONS_SUPPLEMENT,
        SPACING_MODIFIER_LETTERS, SUPERSCRIPTS_AND_SUBSCRIPTS, LETTERLIKE_SYMBOLS, HALFWIDTH_AND_FULLWIDTH_FORMS, OTHER;
        companion object {
            fun of(c: Char): UnicodeBlock = of(c.code)
            fun of(cp: Int): UnicodeBlock = when (cp) {
                in 0..0x7F -> BASIC_LATIN; in 0x80..0xFF -> LATIN_1_SUPPLEMENT; in 0x100..0x17F -> LATIN_EXTENDED_A; in 0x180..0x24F -> LATIN_EXTENDED_B; in 0x250..0x2AF -> IPA_EXTENSIONS
                in 0x2B0..0x2FF -> SPACING_MODIFIER_LETTERS; in 0x1D00..0x1D7F -> PHONETIC_EXTENSIONS; in 0x1D80..0x1DBF -> PHONETIC_EXTENSIONS_SUPPLEMENT; in 0x1E00..0x1EFF -> LATIN_EXTENDED_ADDITIONAL
                in 0x2070..0x209F -> SUPERSCRIPTS_AND_SUBSCRIPTS; in 0x2100..0x214F -> LETTERLIKE_SYMBOLS; in 0xFF00..0xFFEF -> HALFWIDTH_AND_FULLWIDTH_FORMS
                else -> OTHER
            }
        }
    }
    enum class UnicodeScript {
        LATIN, CYRILLIC, GREEK, HEBREW, ARABIC, HAN, HIRAGANA, KATAKANA, HANGUL, THAI, DEVANAGARI, COMMON, INHERITED, UNKNOWN, BENGALI, TAMIL, TELUGU, ARMENIAN, GEORGIAN;
        companion object {
            fun of(cp: Int): UnicodeScript = when (cp) {
                in 0x41..0x5A, in 0x61..0x7A, 0xAA, 0xBA, in 0xC0..0x24F, in 0x1E00..0x1EFF, in 0xFF21..0xFF3A, in 0xFF41..0xFF5A -> if (cp == 0xD7 || cp == 0xF7) COMMON else LATIN
                in 0x300..0x36F -> INHERITED
                in 0x370..0x3FF, in 0x1F00..0x1FFF -> GREEK
                in 0x400..0x52F, in 0x1C80..0x1C8F, in 0x2DE0..0x2DFF, in 0xA640..0xA69F -> CYRILLIC
                in 0x530..0x58F -> ARMENIAN
                in 0x590..0x5FF, in 0xFB1D..0xFB4F -> HEBREW
                in 0x600..0x6FF, in 0x750..0x77F, in 0x8A0..0x8FF, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> ARABIC
                in 0x900..0x97F -> DEVANAGARI
                in 0x980..0x9FF -> BENGALI
                in 0xB80..0xBFF -> TAMIL
                in 0xC00..0xC7F -> TELUGU
                in 0xE00..0xE7F -> THAI
                in 0x10A0..0x10FF -> GEORGIAN
                in 0x1100..0x11FF, in 0x3130..0x318F, in 0xAC00..0xD7AF -> HANGUL
                in 0x3040..0x309F -> HIRAGANA
                in 0x30A0..0x30FF, in 0xFF66..0xFF9F -> KATAKANA
                in 0x2E80..0x2FDF, 0x3005, 0x3007, in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xF900..0xFAFF, in 0x20000..0x3FFFF -> HAN
                else -> COMMON
            }
        }
    }
}

internal object Codepoints {
    fun category(cp: Int): Int {
        if (cp >= 0x10000) return if (cp in 0x1F000..0x1FFFF) 28 else 5
        return when (cp.toChar().category) {
            CharCategory.UNASSIGNED -> 0
            CharCategory.UPPERCASE_LETTER -> 1
            CharCategory.LOWERCASE_LETTER -> 2
            CharCategory.TITLECASE_LETTER -> 3
            CharCategory.MODIFIER_LETTER -> 4
            CharCategory.OTHER_LETTER -> 5
            CharCategory.NON_SPACING_MARK -> 6
            CharCategory.ENCLOSING_MARK -> 7
            CharCategory.COMBINING_SPACING_MARK -> 8
            CharCategory.DECIMAL_DIGIT_NUMBER -> 9
            CharCategory.LETTER_NUMBER -> 10
            CharCategory.OTHER_NUMBER -> 11
            CharCategory.SPACE_SEPARATOR -> 12
            CharCategory.LINE_SEPARATOR -> 13
            CharCategory.PARAGRAPH_SEPARATOR -> 14
            CharCategory.CONTROL -> 15
            CharCategory.FORMAT -> 16
            CharCategory.PRIVATE_USE -> 18
            CharCategory.SURROGATE -> 19
            CharCategory.DASH_PUNCTUATION -> 20
            CharCategory.START_PUNCTUATION -> 21
            CharCategory.END_PUNCTUATION -> 22
            CharCategory.CONNECTOR_PUNCTUATION -> 23
            CharCategory.OTHER_PUNCTUATION -> 24
            CharCategory.MATH_SYMBOL -> 25
            CharCategory.CURRENCY_SYMBOL -> 26
            CharCategory.MODIFIER_SYMBOL -> 27
            CharCategory.OTHER_SYMBOL -> 28
            CharCategory.INITIAL_QUOTE_PUNCTUATION -> 29
            CharCategory.FINAL_QUOTE_PUNCTUATION -> 30
        }
    }
    fun direction(cp: Int): Byte = when {
        cp in 0x590..0x5FF && category(cp) == 6 -> 8
        cp in 0x590..0x5FF || cp in 0x7C0..0x85F || cp in 0xFB1D..0xFB4F || cp == 0x200F -> 1
        cp in 0x600..0x7BF || cp in 0x8A0..0x8FF || cp in 0xFB50..0xFDFF || cp in 0xFE70..0xFEFF -> if (category(cp) == 9) 6 else 2
        cp in 0x30..0x39 -> 3
        Character.isLetter(cp) -> 0
        cp == 0x20 -> 12
        else -> 13
    }
}

object Integer {
    const val MAX_VALUE = Int.MAX_VALUE
    const val MIN_VALUE = Int.MIN_VALUE
    fun parseInt(s: String) = s.toInt()
    fun parseInt(s: String, radix: Int) = s.toInt(radix)
    fun valueOf(s: String) = s.toInt()
    fun valueOf(i: Int) = i
    fun toHexString(i: Int) = i.toUInt().toString(16)
    fun toString(i: Int, radix: Int) = i.toString(radix)
    fun toUnsignedLong(i: Int) = i.toUInt().toLong()
    fun bitCount(i: Int) = i.countOneBits()
    fun compare(a: Int, b: Int) = a.compareTo(b)
    fun numberOfLeadingZeros(i: Int) = i.countLeadingZeroBits()
    fun numberOfTrailingZeros(i: Int) = i.countTrailingZeroBits()
    fun toBinaryString(i: Int) = i.toUInt().toString(2)
    fun reverse(i: Int): Int { var x = i; var r = 0; repeat(32) { r = (r shl 1) or (x and 1); x = x ushr 1 }; return r }
    fun highestOneBit(i: Int) = i.takeHighestOneBit()
    fun rotateLeft(i: Int, d: Int) = i.rotateLeft(d)
}
object Long {
    const val MAX_VALUE = kotlin.Long.MAX_VALUE
    fun parseLong(s: String) = s.toLong()
    fun toHexString(i: kotlin.Long) = i.toULong().toString(16)
    fun compare(a: kotlin.Long, b: kotlin.Long) = a.compareTo(b)
    fun parseUnsignedLong(s: String, radix: Int) = s.toULong(radix).toLong()
    fun toUnsignedString(i: kotlin.Long) = i.toULong().toString()
}
object Float {
    fun intBitsToFloat(i: Int) = kotlin.Float.fromBits(i)
    fun floatToIntBits(f: kotlin.Float) = f.toBits()
    fun compare(a: kotlin.Float, b: kotlin.Float) = a.compareTo(b)
}
object Double {
    fun compare(a: kotlin.Double, b: kotlin.Double) = a.compareTo(b)
    fun parseDouble(s: String) = s.toDouble()
}
object Boolean {
    const val TRUE = true
    const val FALSE = false
    fun parseBoolean(s: String?) = s.equals("true", ignoreCase = true)
}
object Short { fun reverseBytes(s: kotlin.Short): kotlin.Short = (((s.toInt() and 0xff) shl 8) or ((s.toInt() shr 8) and 0xff)).toShort() }
