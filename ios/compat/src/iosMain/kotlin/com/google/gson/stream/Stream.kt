@file:Suppress("unused")
package com.google.gson.stream

import java.io.Reader

enum class JsonToken { BEGIN_ARRAY, END_ARRAY, BEGIN_OBJECT, END_OBJECT, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }
open class MalformedJsonException(m: String? = null) : java.io.IOException(m)

/** The streaming reader of Gson, lenient in the same places. Lists of 100,000 channels go through it. */
open class JsonReader private constructor(private val r: Reader?, text: String?) : java.io.Closeable {
    constructor(r: Reader) : this(if (r is java.io.StringReader) null else r, (r as? java.io.StringReader)?.rest())
    internal constructor(s: String) : this(null, s)
    private var b: CharArray = text?.toCharArray() ?: CharArray(8192)
    private var p = 0
    private var n = if (text != null) b.size else 0
    private var eof = r == null
    private var base = 0L
    var isLenient = false
    private var stack = IntArray(32); private var depth = 1
    private var names = arrayOfNulls<String>(32); private var index = IntArray(32)
    private var t: JsonToken? = null
    private var s: String = ""
    private var quoted = false

    init { stack[0] = EMPTY_DOC }

    private fun fill(keep: Int): Boolean {
        if (eof) return false
        // keep the characters from `keep` on
        if (keep > 0) { b.copyInto(b, 0, keep, n); n -= keep; p -= keep; base += keep }
        if (n == b.size) b = b.copyOf(b.size * 2)
        val k = r!!.read(b, n, b.size - n)
        if (k <= 0) { eof = true; return false }
        if (base == 0L && n == 0 && b[0] == '\uFEFF') { b.copyInto(b, 0, 1, k); n = k - 1; return n > 0 || fill(keep) }
        n += k
        return true
    }
    private fun bad(m: String): Nothing = throw MalformedJsonException("$m at line 1 column ${base + p + 1} path $path")
    private fun lenient() { if (!isLenient) bad("Use JsonReader.setLenient(true) to accept malformed JSON") }
    private fun ws(need: Boolean): Int {
        while (true) {
            while (p < n) {
                val c = b[p++]
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') continue
                if (c == '/') { lenient(); if (p >= n && !fill(p - 1)) return c.code; if (b[p] == '*') { p++; var q = '\u0000'; while (true) { if (p >= n && !fill(p)) bad("Unterminated comment"); val d = b[p++]; if (q == '*' && d == '/') break; q = d }; continue }; if (b[p] == '/') { line(); continue }; return c.code }
                if (c == '#') { lenient(); line(); continue }
                if (c == '\uFEFF' && base == 0L && p == 1) continue
                return c.code
            }
            if (!fill(p)) { if (need) throw java.io.EOFException("End of input at line 1 column ${base + p + 1} path $path"); return -1 }
        }
    }
    private fun line() { while (true) { if (p >= n && !fill(p)) return; val c = b[p++]; if (c == '\n' || c == '\r') return } }
    private fun push(x: Int) { if (depth == stack.size) { stack = stack.copyOf(depth * 2); names = names.copyOf(depth * 2); index = index.copyOf(depth * 2) }; index[depth] = 0; names[depth] = null; stack[depth++] = x }
    private fun string(q: Char): String {
        var sb: StringBuilder? = null
        var from = p
        while (true) {
            while (p < n) {
                val c = b[p++]
                if (c == q) { val e = b.concatToString(from, p - 1); return if (sb == null) e else sb.append(e).toString() }
                if (c == '\\') {
                    val o = (sb ?: StringBuilder().also { sb = it })
                    o.appendRange(b, from, p - 1)
                    if (p >= n && !fill(p)) bad("Unterminated escape sequence")
                    when (val e = b[p++]) {
                        'u' -> { while (n - p < 4) if (!fill(p)) bad("Unterminated escape sequence"); var v = 0; for (i in 0 until 4) { val d = b[p + i].digitToIntOrNull(16) ?: bad("Malformed Unicode escape"); v = v * 16 + d }; p += 4; o.append(v.toChar()) }
                        't' -> o.append('\t'); 'b' -> o.append('\b'); 'n' -> o.append('\n'); 'r' -> o.append('\r'); 'f' -> o.append('\u000C')
                        '\n', '\'', '"', '\\', '/' -> o.append(e)
                        else -> bad("Invalid escape sequence")
                    }
                    from = p
                }
            }
            (sb ?: StringBuilder().also { sb = it }).appendRange(b, from, n)
            p = n
            if (!fill(p)) bad("Unterminated string")
            from = p
        }
    }
    private fun bare(): String {
        var sb: StringBuilder? = null
        while (true) {
            val at = p
            while (p < n) { when (b[p]) { '/', '\\', ';', '#', '=', '{', '}', '[', ']', ':', ',', ' ', '\t', '\u000C', '\r', '\n' -> { val e = b.concatToString(at, p); return if (sb == null) e else sb.append(e).toString() }; else -> p++ } }
            sb = (sb ?: StringBuilder()).appendRange(b, at, p)
            if (!fill(p)) return sb.toString()
        }
    }
    private fun isNumber(x: String): Boolean {
        var i = 0; val l = x.length
        if (i < l && x[i] == '-') i++
        if (i >= l) return false
        if (x[i] == '0') i++ else if (x[i] in '1'..'9') { while (i < l && x[i] in '0'..'9') i++ } else return false
        if (i < l && x[i] == '.') { i++; val a = i; while (i < l && x[i] in '0'..'9') i++; if (i == a) return false }
        if (i < l && (x[i] == 'e' || x[i] == 'E')) { i++; if (i < l && x[i] in "+-") i++; val a = i; while (i < l && x[i] in '0'..'9') i++; if (i == a) return false }
        return i == l
    }
    fun peek(): JsonToken = t ?: next().also { t = it }
    private fun next(): JsonToken {
        when (stack[depth - 1]) {
            EMPTY_ARRAY -> stack[depth - 1] = ARRAY
            ARRAY -> when (ws(true)) { ']'.code -> return JsonToken.END_ARRAY; ';'.code -> lenient(); ','.code -> {}; else -> bad("Unterminated array") }
            EMPTY_OBJECT, OBJECT -> {
                if (stack[depth - 1] == OBJECT) when (ws(true)) { '}'.code -> return JsonToken.END_OBJECT; ';'.code -> lenient(); ','.code -> {}; else -> bad("Unterminated object") }
                val first = stack[depth - 1] == EMPTY_OBJECT
                stack[depth - 1] = DANGLING
                when (ws(true)) {
                    '"'.code -> s = string('"'); '\''.code -> { lenient(); s = string('\'') }
                    '}'.code -> if (first) return JsonToken.END_OBJECT else bad("Expected name")
                    else -> { lenient(); p--; s = bare(); if (s.isEmpty()) bad("Expected name") }
                }
                return JsonToken.NAME
            }
            DANGLING -> { stack[depth - 1] = OBJECT; when (ws(true)) { ':'.code -> {}; '='.code -> { lenient(); if ((p < n || fill(p)) && b[p] == '>') p++ }; else -> bad("Expected ':'") } }
            EMPTY_DOC -> { if (isLenient) guard(); stack[depth - 1] = DOC }
            DOC -> { if (ws(false) < 0) return JsonToken.END_DOCUMENT; lenient(); p-- }
            else -> throw IllegalStateException("JsonReader is closed")
        }
        when (ws(true)) {
            ']'.code -> { if (stack[depth - 1] == ARRAY && index[depth - 1] == 0) return JsonToken.END_ARRAY; lenient(); p--; return JsonToken.NULL }
            ';'.code, ','.code -> { if (stack[depth - 1] != ARRAY) bad("Unexpected value"); lenient(); p--; return JsonToken.NULL }
            '"'.code -> { s = string('"'); quoted = true; return JsonToken.STRING }
            '\''.code -> { lenient(); s = string('\''); quoted = true; return JsonToken.STRING }
            '['.code -> return JsonToken.BEGIN_ARRAY
            '{'.code -> return JsonToken.BEGIN_OBJECT
        }
        p--
        val x = bare()
        if (x.isEmpty()) bad("Expected value")
        when (x.lowercase()) { "true", "false" -> { s = x.lowercase(); quoted = false; return JsonToken.BOOLEAN }; "null" -> return JsonToken.NULL }
        s = x; quoted = false
        if (isNumber(x)) return JsonToken.NUMBER
        lenient()
        return JsonToken.STRING
    }
    private fun guard() { if (ws(false) >= 0) p--; if (n - p >= 5 && b[p] == ')' && b[p + 1] == ']' && b[p + 2] == '}' && b[p + 3] == '\'' && b[p + 4] == '\n') p += 5 }
    private fun took() { t = null; index[depth - 1]++ }
    private fun need(x: JsonToken) { if (peek() != x) throw IllegalStateException("Expected $x but was ${peek()} at line 1 column ${base + p + 1} path $path") }
    open fun beginArray() { need(JsonToken.BEGIN_ARRAY); t = null; push(EMPTY_ARRAY) }
    open fun endArray() { need(JsonToken.END_ARRAY); depth--; took() }
    open fun beginObject() { need(JsonToken.BEGIN_OBJECT); t = null; push(EMPTY_OBJECT) }
    open fun endObject() { need(JsonToken.END_OBJECT); depth--; names[depth] = null; took() }
    open fun hasNext(): Boolean { val x = peek(); return x != JsonToken.END_ARRAY && x != JsonToken.END_OBJECT && x != JsonToken.END_DOCUMENT }
    open fun nextName(): String { need(JsonToken.NAME); t = null; names[depth - 1] = s; return s }
    open fun nextString(): String { val x = peek(); if (x != JsonToken.STRING && x != JsonToken.NUMBER) throw IllegalStateException("Expected a string but was $x at line 1 column ${base + p + 1} path $path"); took(); return s }
    open fun nextBoolean(): Boolean { need(JsonToken.BOOLEAN); took(); return s == "true" }
    open fun nextNull() { need(JsonToken.NULL); took() }
    private fun num(): String { val x = peek(); if (x != JsonToken.STRING && x != JsonToken.NUMBER) throw IllegalStateException("Expected a number but was $x at line 1 column ${base + p + 1} path $path"); return s }
    open fun nextDouble(): Double { val v = num().toDouble(); if (!isLenient && (v.isNaN() || v.isInfinite())) bad("JSON forbids NaN and infinities: $v"); took(); return v }
    open fun nextInt(): Int { val x = num(); val v = x.toIntOrNull() ?: x.toDouble().let { if (it.toInt().toDouble() != it) throw NumberFormatException("Expected an int but was $x at line 1 column ${base + p + 1} path $path"); it.toInt() }; took(); return v }
    open fun nextLong(): Long { val x = num(); val v = x.toLongOrNull() ?: x.toDouble().let { if (it.toLong().toDouble() != it) throw NumberFormatException("Expected a long but was $x at line 1 column ${base + p + 1} path $path"); it.toLong() }; took(); return v }
    open fun skipValue() { var d = 0; do { when (peek()) { JsonToken.BEGIN_ARRAY -> { beginArray(); d++ }; JsonToken.BEGIN_OBJECT -> { beginObject(); d++ }; JsonToken.END_ARRAY -> { endArray(); d-- }; JsonToken.END_OBJECT -> { endObject(); d-- }; JsonToken.NAME -> { nextName(); if (d == 0) { names[depth - 1] = "<skipped>"; return } }; JsonToken.END_DOCUMENT -> return; else -> took() } } while (d > 0) }
    val path: String get() { val o = StringBuilder("$"); for (i in 1 until depth) when (stack[i]) { EMPTY_ARRAY, ARRAY -> o.append('[').append(index[i]).append(']'); EMPTY_OBJECT, OBJECT, DANGLING -> { o.append('.'); names[i]?.let { o.append(it) } } }; return o.toString() }
    internal fun wasQuoted() = quoted
    override fun close() { t = null; depth = 1; stack[0] = CLOSED; r?.close() }
    private companion object { const val EMPTY_ARRAY = 1; const val ARRAY = 2; const val EMPTY_OBJECT = 3; const val DANGLING = 4; const val OBJECT = 5; const val EMPTY_DOC = 6; const val DOC = 7; const val CLOSED = 8 }
}

open class JsonWriter(private val w: java.io.Writer) : java.io.Closeable, java.io.Flushable {
    private val kinds = ArrayList<Char>(); private val any = ArrayList<Boolean>(); private var name: String? = null
    var isHtmlSafe = false; var isLenient = false; var serializeNulls = true; private var ind = ""
    fun setIndent(s: String) { ind = s }
    private fun nl() { if (ind.isNotEmpty()) { w.write("\n"); repeat(kinds.size) { w.write(ind) } } }
    private fun before() {
        name?.let { if (any.last()) w.write(","); any[any.size - 1] = true; nl(); str(it); w.write(if (ind.isEmpty()) ":" else ": "); name = null; return }
        if (kinds.isNotEmpty() && kinds.last() == '[') { if (any.last()) w.write(","); any[any.size - 1] = true; nl() } else if (kinds.isNotEmpty()) throw IllegalStateException("Nesting problem.")
    }
    private fun open(c: Char): JsonWriter { before(); kinds.add(c); any.add(false); w.write(c.toString()); return this }
    private fun shut(c: Char): JsonWriter { if (name != null) throw IllegalStateException("Dangling name: $name"); val had = any.removeAt(any.size - 1); kinds.removeAt(kinds.size - 1); if (had) nl(); w.write(c.toString()); return this }
    open fun beginArray() = open('['); open fun endArray() = shut(']'); open fun beginObject() = open('{'); open fun endObject() = shut('}')
    open fun name(s: String): JsonWriter { name = s; return this }
    open fun value(s: String?): JsonWriter { if (s == null) return nullValue(); before(); str(s); return this }
    open fun value(b: Boolean): JsonWriter { before(); w.write(b.toString()); return this }
    open fun value(b: Boolean?): JsonWriter = if (b == null) nullValue() else value(b as Boolean)
    open fun value(n: Long): JsonWriter { before(); w.write(n.toString()); return this }
    open fun value(n: Double): JsonWriter { if (!isLenient && (n.isNaN() || n.isInfinite())) throw IllegalArgumentException("Numeric values must be finite, but was $n"); before(); w.write(n.toString()); return this }
    open fun value(n: Number?): JsonWriter { if (n == null) return nullValue(); val s = n.toString(); if (!isLenient && (s == "NaN" || s == "Infinity" || s == "-Infinity")) throw IllegalArgumentException("Numeric values must be finite, but was $s"); before(); w.write(s); return this }
    open fun jsonValue(s: String?): JsonWriter { if (s == null) return nullValue(); before(); w.write(s); return this }
    open fun nullValue(): JsonWriter { if (name != null && !serializeNulls) { name = null; return this }; before(); w.write("null"); return this }
    private fun str(s: String) {
        w.write("\"")
        var from = 0
        for (i in s.indices) {
            val c = s[i]
            val r = when { c == '"' -> "\\\""; c == '\\' -> "\\\\"; c < ' ' -> when (c) { '\t' -> "\\t"; '\b' -> "\\b"; '\n' -> "\\n"; '\r' -> "\\r"; '\u000C' -> "\\f"; else -> "\\u" + c.code.toString(16).padStart(4, '0') }
                c == '\u2028' -> "\\u2028"; c == '\u2029' -> "\\u2029"; isHtmlSafe && (c == '<' || c == '>' || c == '&' || c == '=' || c == '\'') -> "\\u00" + c.code.toString(16); else -> continue }
            if (i > from) w.write(s.substring(from, i))
            w.write(r); from = i + 1
        }
        w.write(if (from == 0) s else s.substring(from)); w.write("\"")
    }
    override fun flush() = w.flush()
    override fun close() = w.close()
}
