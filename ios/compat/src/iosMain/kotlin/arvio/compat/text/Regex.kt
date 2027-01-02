@file:Suppress("unused", "UNCHECKED_CAST")
package arvio.compat.text

import kotlin.concurrent.AtomicReference
import kotlin.native.ref.createCleaner
import kotlinx.cinterop.*
import platform.posix.RTLD_LAZY
import platform.posix.dlopen
import platform.posix.dlsym

/*
 * Kotlin's own Regex on iOS misses matches with IGNORE_CASE and knows less than Android's. Android uses ICU, and iOS
 * has the same library, so the app's expressions run on that. tools/prepare.py gives the app this class under the
 * usual name.
 */
private typealias Chars = CPointer<UShortVar>
private typealias Err = CPointer<IntVar>

private object Icu {
    private val lib = dlopen("/usr/lib/libicucore.A.dylib", RTLD_LAZY)
    private fun at(n: String): COpaquePointer = dlsym(lib, n) ?: error("no $n")
    val open = at("uregex_open").reinterpret<CFunction<(Chars?, Int, UInt, COpaquePointer?, Err?) -> COpaquePointer?>>()
    val clone = at("uregex_clone").reinterpret<CFunction<(COpaquePointer?, Err?) -> COpaquePointer?>>()
    val close = at("uregex_close").reinterpret<CFunction<(COpaquePointer?) -> Unit>>()
    val text = at("uregex_setText").reinterpret<CFunction<(COpaquePointer?, Chars?, Int, Err?) -> Unit>>()
    val find = at("uregex_find").reinterpret<CFunction<(COpaquePointer?, Int, Err?) -> Byte>>()
    val matches = at("uregex_matches").reinterpret<CFunction<(COpaquePointer?, Int, Err?) -> Byte>>()
    val starts = at("uregex_lookingAt").reinterpret<CFunction<(COpaquePointer?, Int, Err?) -> Byte>>()
    val groups = at("uregex_groupCount").reinterpret<CFunction<(COpaquePointer?, Err?) -> Int>>()
    val start = at("uregex_start").reinterpret<CFunction<(COpaquePointer?, Int, Err?) -> Int>>()
    val end = at("uregex_end").reinterpret<CFunction<(COpaquePointer?, Int, Err?) -> Int>>()
    val name = at("uregex_groupNumberFromName").reinterpret<CFunction<(COpaquePointer?, Chars?, Int, Err?) -> Int>>()
}

private val nothing = CharArray(1)
private fun chars(s: CharSequence): CharArray = if (s.isEmpty()) nothing else s.toString().toCharArray()

/** One expression, made ready. Searching needs a copy of its own; one is kept for the next search. */
internal class Engine(given: String, flags: Int) {
    /** ICU's door for C refuses an empty expression. */
    private val pattern = given.ifEmpty { "(?:)" }
    private class Held(val base: COpaquePointer) { val spare = AtomicReference<COpaquePointer?>(null) }
    private val held: Held
    val groupCount: Int
    init {
        val p = chars(pattern)
        val base = memScoped {
            val e = alloc<IntVar>(); e.value = 0
            val where = allocArray<IntVar>(32)
            val r = p.usePinned { Icu.open(it.addressOf(0).reinterpret(), pattern.length, flags.toUInt(), where, e.ptr) }
            if (e.value > 0 || r == null) throw java.util.regex.PatternSyntaxException("Error ${e.value} near index ${where[1]}\n$pattern")
            r
        }
        held = Held(base)
        groupCount = memScoped { val e = alloc<IntVar>(); e.value = 0; Icu.groups(base, e.ptr) }
    }
    @Suppress("unused") private val cleaner = createCleaner(held) { h -> h.spare.getAndSet(null)?.let { Icu.close(it) }; Icu.close(h.base) }
    fun take(): COpaquePointer = held.spare.getAndSet(null) ?: memScoped { val e = alloc<IntVar>(); e.value = 0; Icu.clone(held.base, e.ptr) ?: error("regex copy ${e.value}") }
    fun give(h: COpaquePointer) { if (!held.spare.compareAndSet(null, h)) Icu.close(h) }
    fun group(name: String): Int = memScoped {
        val e = alloc<IntVar>(); e.value = 0
        val n = chars(name).usePinned { Icu.name(held.base, it.addressOf(0).reinterpret(), name.length, e.ptr) }
        if (e.value > 0) -1 else n
    }
}

/** A search through one text. Every answer is a list of begin and end for the whole match and each group, -1 where a group took no part. */
internal class Scan(private val engine: Engine, text: CharSequence) {
    private val length = text.length
    private class Hold(val engine: Engine, val re: COpaquePointer, val text: Pinned<CharArray>) {
        private val open = kotlin.concurrent.AtomicInt(1)
        val isOpen get() = open.value != 0
        fun close() {
            if (!open.compareAndSet(1, 0)) return
            memScoped { val e = alloc<IntVar>(); e.value = 0; Icu.text(re, nothingPinned.addressOf(0).reinterpret(), 0, e.ptr) }
            text.unpin(); engine.give(re)
        }
    }
    private val hold: Hold
    init {
        val re = engine.take(); val t = chars(text).pin()
        memScoped { val e = alloc<IntVar>(); e.value = 0; Icu.text(re, t.addressOf(0).reinterpret(), length, e.ptr) }
        hold = Hold(engine, re, t)
    }
    @Suppress("unused") private val cleaner = createCleaner(hold) { it.close() }
    fun close() = hold.close()
    val isOpen get() = hold.isOpen
    private inline fun run(f: (Err) -> Byte): IntArray? = memScoped {
        val e = alloc<IntVar>(); e.value = 0
        if (f(e.ptr).toInt() == 0 || e.value > 0) return null
        IntArray((engine.groupCount + 1) * 2) { i -> if (i and 1 == 0) Icu.start(hold.re, i shr 1, e.ptr) else Icu.end(hold.re, i shr 1, e.ptr) }
    }
    fun find(from: Int): IntArray? = if (from > length) null else run { Icu.find(hold.re, from, it) }
    fun whole(): IntArray? = run { Icu.matches(hold.re, 0, it) }
    fun at(from: Int): IntArray? = if (from > length) null else run { Icu.starts(hold.re, from, it) }
    companion object {
        private val nothingPinned = nothing.pin()
        fun after(m: IntArray) = if (m[0] == m[1]) m[1] + 1 else m[1]
    }
}
internal inline fun <T> Engine.scan(s: CharSequence, f: (Scan) -> T): T { val x = Scan(this, s); try { return f(x) } finally { x.close() } }

private class Found(val rx: Regex, val s: CharSequence, val at: IntArray) : MatchResult {
    override val range: IntRange get() = at[0] until at[1]
    override val value: String get() = s.substring(at[0], at[1])
    private fun text(i: Int): String? = if (at[i * 2] < 0) null else s.substring(at[i * 2], at[i * 2 + 1])
    override val groups: MatchGroupCollection = object : AbstractCollection<MatchGroup?>(), MatchNamedGroupCollection {
        override val size get() = at.size / 2
        override fun isEmpty() = false
        override fun iterator(): Iterator<MatchGroup?> = indices.asSequence().map { this[it] }.iterator()
        override fun get(index: Int): MatchGroup? { if (index !in 0 until size) throw IndexOutOfBoundsException("No group $index"); return text(index)?.let { MatchGroup(it, at[index * 2] until at[index * 2 + 1]) } }
        override fun get(name: String): MatchGroup? { val n = rx.engine.group(name); if (n < 0) throw IllegalArgumentException("No group with name <$name>"); return get(n) }
    }
    override val groupValues: List<String> = object : AbstractList<String>() {
        override val size get() = at.size / 2
        override fun get(index: Int): String { if (index !in 0 until size) throw IndexOutOfBoundsException("No group $index"); return text(index) ?: "" }
    }
    override fun next(): MatchResult? = rx.find0(s, Scan.after(at))
}

class Regex private constructor(val pattern: String, val options: Set<RegexOption>, flags: Int) {
    constructor(pattern: String) : this(pattern, emptySet(), 0)
    constructor(pattern: String, option: RegexOption) : this(pattern, setOf(option), flag(option))
    constructor(pattern: String, options: Set<RegexOption>) : this(pattern, options, options.fold(0) { a, o -> a or flag(o) })
    internal constructor(pattern: String, flags: Int) : this(pattern, RegexOption.entries.filterTo(mutableSetOf()) { flags and flag(it) != 0 }, flags)
    internal val engine = Engine(if (flags and 16 != 0) escape(pattern) else pattern, flags and 16.inv() and 47)
    private val bits = flags

    infix fun matches(input: CharSequence): Boolean = engine.scan(input) { it.whole() != null }
    fun containsMatchIn(input: CharSequence): Boolean = engine.scan(input) { it.find(0) != null }
    fun matchEntire(input: CharSequence): MatchResult? = engine.scan(input) { it.whole() }?.let { Found(this, input, it) }
    fun matchAt(input: CharSequence, index: Int): MatchResult? = engine.scan(input) { it.at(index) }?.let { Found(this, input, it) }
    fun matchesAt(input: CharSequence, index: Int): Boolean = engine.scan(input) { it.at(index) != null }
    fun find(input: CharSequence, startIndex: Int = 0): MatchResult? { if (startIndex !in 0..input.length) throw IndexOutOfBoundsException("Start index out of bounds: $startIndex, input length: ${input.length}"); return find0(input, startIndex) }
    internal fun find0(s: CharSequence, from: Int): MatchResult? = if (from > s.length) null else engine.scan(s) { it.find(from) }?.let { Found(this, s, it) }
    /** Looks for a few at a time, and for more each time, so that a long text isn't copied for every match. */
    fun findAll(input: CharSequence, startIndex: Int = 0): Sequence<MatchResult> {
        if (startIndex !in 0..input.length) throw IndexOutOfBoundsException("Start index out of bounds: $startIndex, input length: ${input.length}")
        return sequence {
            var from = startIndex; var n = 8; var more = true
            while (more) {
                val l = ArrayList<IntArray>()
                engine.scan(input) { x -> while (l.size < n) { val m = x.find(from); if (m == null) { more = false; break }; l.add(m); from = Scan.after(m) } }
                for (m in l) yield(Found(this@Regex, input, m))
                if (n < 4096) n *= 2
            }
        }
    }
    private inline fun each(s: CharSequence, limit: Int, f: (IntArray) -> Unit) = engine.scan(s) { x -> var from = 0; var n = 0; while (n != limit) { val m = x.find(from) ?: break; f(m); n++; from = Scan.after(m) } }
    fun replace(input: CharSequence, replacement: String): String = put(input, replacement, -1)
    fun replaceFirst(input: CharSequence, replacement: String): String = put(input, replacement, 1)
    private fun put(s: CharSequence, r: String, limit: Int): String {
        val plain = r.indexOf('$') < 0 && r.indexOf('\\') < 0
        var b: StringBuilder? = null; var last = 0
        each(s, limit) { m -> val o = b ?: StringBuilder(s.length + 16).also { b = it }; o.append(s, last, m[0]); if (plain) o.append(r) else fill(o, s, m, r); last = m[1] }
        return b?.append(s, last, s.length)?.toString() ?: s.toString()
    }
    /** What "$1", "${name}" and "\$" stand for, as in Java. */
    private fun fill(o: StringBuilder, s: CharSequence, m: IntArray, r: String) {
        var i = 0
        while (i < r.length) {
            val c = r[i++]
            if (c == '\\') { if (i == r.length) throw IllegalArgumentException("character to be escaped is missing"); o.append(r[i++]); continue }
            if (c != '$') { o.append(c); continue }
            if (i == r.length) throw IllegalArgumentException("Illegal group reference: group index is missing")
            var g: Int
            if (r[i] == '{') {
                val e = r.indexOf('}', i); if (e < 0) throw IllegalArgumentException("named capturing group is missing trailing '}'")
                val n = r.substring(i + 1, e); g = n.toIntOrNull() ?: engine.group(n); if (g < 0) throw IllegalArgumentException("No group with name {$n}"); i = e + 1
            } else {
                g = r[i].digitToIntOrNull() ?: throw IllegalArgumentException("Illegal group reference"); i++
                while (i < r.length) { val d = r[i].digitToIntOrNull() ?: break; val n = g * 10 + d; if (n > engine.groupCount) break; g = n; i++ }
            }
            if (g > engine.groupCount) throw IndexOutOfBoundsException("No group $g")
            if (m[g * 2] >= 0) o.append(s, m[g * 2], m[g * 2 + 1])
        }
    }
    fun replace(input: CharSequence, transform: (MatchResult) -> CharSequence): String {
        val l = ArrayList<IntArray>(); each(input, -1) { l.add(it) }
        if (l.isEmpty()) return input.toString()
        val o = StringBuilder(input.length + 16); var last = 0
        for (m in l) { o.append(input, last, m[0]).append(transform(Found(this, input, m))); last = m[1] }
        return o.append(input, last, input.length).toString()
    }
    fun split(input: CharSequence, limit: Int = 0): List<String> {
        require(limit >= 0) { "Limit must be non-negative, but was $limit" }
        val l = ArrayList<String>(); var last = 0
        each(input, if (limit == 0) -1 else limit - 1) { m -> l.add(input.substring(last, m[0])); last = m[1] }
        l.add(input.substring(last, input.length)); return l
    }
    fun splitToSequence(input: CharSequence, limit: Int = 0): Sequence<String> = split(input, limit).asSequence()
    fun toPattern(): java.util.regex.Pattern = java.util.regex.Pattern(this, bits)
    override fun toString() = pattern
    companion object {
        private fun flag(o: RegexOption) = when (o) { RegexOption.IGNORE_CASE -> 2; RegexOption.MULTILINE -> 8; RegexOption.LITERAL -> 16; RegexOption.UNIX_LINES -> 1; RegexOption.COMMENTS -> 4; RegexOption.DOT_MATCHES_ALL -> 32; else -> 0 }
        fun fromLiteral(literal: String) = Regex(literal, RegexOption.LITERAL)
        fun escape(literal: String): String = if ("\\E" !in literal) "\\Q$literal\\E" else literal.split("\\E").joinToString("\\E\\\\E\\Q", "\\Q", "\\E")
        fun escapeReplacement(literal: String): String = literal.replace("\\", "\\\\").replace("$", "\\$")
    }
}

infix fun CharSequence.matches(regex: Regex): Boolean = regex.matches(this)
operator fun CharSequence.contains(regex: Regex): Boolean = regex.containsMatchIn(this)
fun CharSequence.replace(regex: Regex, replacement: String): String = regex.replace(this, replacement)
fun CharSequence.replace(regex: Regex, transform: (MatchResult) -> CharSequence): String = regex.replace(this, transform)
fun CharSequence.replaceFirst(regex: Regex, replacement: String): String = regex.replaceFirst(this, replacement)
fun CharSequence.split(regex: Regex, limit: Int = 0): List<String> = regex.split(this, limit)
fun CharSequence.splitToSequence(regex: Regex, limit: Int = 0): Sequence<String> = regex.splitToSequence(this, limit)
fun String.toRegex(): Regex = Regex(this)
fun String.toRegex(option: RegexOption): Regex = Regex(this, option)
fun String.toRegex(options: Set<RegexOption>): Regex = Regex(this, options)
