@file:Suppress("unused")
package org.json

import kotlin.math.abs

open class JSONException(m: String?, c: Throwable? = null) : Exception(m, c)
internal object J {
    fun bool(v: Any?): Boolean? = when (v) { is Boolean -> v; is String -> if (v.equals("true", true)) true else if (v.equals("false", true)) false else null; else -> null }
    fun dbl(v: Any?): Double? = when (v) { is Double -> v; is Number -> v.toDouble(); is String -> v.trim().toDoubleOrNull(); else -> null }
    fun int(v: Any?): Int? = when (v) { is Int -> v; is Double -> v.toInt(); is Number -> v.toInt(); is String -> dbl(v)?.toInt(); else -> null }
    fun long(v: Any?): Long? = when (v) { is Long -> v; is Number -> v.toLong(); is String -> v.trim().toLongOrNull() ?: dbl(v)?.toLong(); else -> null }
    fun str(v: Any?): String? = when (v) { null -> null; is String -> v; is Double -> v.toString(); is Float -> v.toString(); else -> v.toString() }
    fun check(v: Any?): Any? { if (v is Double && (v.isNaN() || v.isInfinite()) || v is Float && (v.isNaN() || v.isInfinite())) throw JSONException("Forbidden numeric value: $v"); return v }
    fun bad(v: Any?, k: Any, t: String): JSONException = if (v == null) JSONException("Value at $k is null.") else JSONException("Value $v at $k of type ${v::class.simpleName} cannot be converted to $t")
    fun wrap(o: Any?): Any? = when (o) { null -> JSONObject.NULL; is JSONArray, is JSONObject, is Boolean, is Byte, is Char, is Double, is Float, is Int, is Long, is Short, is String -> o; JSONObject.NULL -> o; is Collection<*> -> JSONArray(o); is Map<*, *> -> JSONObject(o); is Array<*> -> JSONArray(o.toList()); is IntArray -> JSONArray(o.toList()); is LongArray -> JSONArray(o.toList()); is Enum<*> -> o.toString(); else -> o.toString() }
    fun quote(s: String, o: StringBuilder) { o.append('"'); for (c in s) when (c) { '"', '\\', '/' -> o.append('\\').append(c); '\t' -> o.append("\\t"); '\b' -> o.append("\\b"); '\n' -> o.append("\\n"); '\r' -> o.append("\\r"); '\u000c' -> o.append("\\f"); else -> if (c.code <= 0x1f) o.append("\\u").append(c.code.toString(16).padStart(4, '0')) else o.append(c) }; o.append('"') }
    fun num(n: Number): String { val d = n.toDouble(); check(d); if (n is Double && n == -0.0 && 1 / n < 0) return "-0"; if (n !is Long && n !is Int && n !is Short && n !is Byte && n !is java.math.BigDecimal && n !is java.math.BigInteger) { val l = n.toLong(); if (d == l.toDouble()) return l.toString() }; return str(n)!! }
    fun write(v: Any?, o: StringBuilder, ind: Int, lvl: Int) { fun nl(l: Int) { if (ind > 0) { o.append('\n'); repeat(ind * l) { o.append(' ') } } }
        when (v) { null, JSONObject.NULL -> o.append("null"); is JSONObject -> { if (v.length() == 0) { o.append("{}"); return }; o.append('{'); var f = true; for ((k, x) in v.m) { if (!f) o.append(','); f = false; nl(lvl + 1); quote(k, o); o.append(if (ind > 0) ": " else ":"); write(x, o, ind, lvl + 1) }; nl(lvl); o.append('}') }
            is JSONArray -> { if (v.length() == 0) { o.append("[]"); return }; o.append('['); for (i in 0 until v.length()) { if (i > 0) o.append(','); nl(lvl + 1); write(v.a[i], o, ind, lvl + 1) }; nl(lvl); o.append(']') }
            is Boolean -> o.append(v); is Number -> o.append(num(v)); else -> quote(v.toString(), o) } }
}
class JSONObject() {
    internal val m = LinkedHashMap<String, Any>()
    constructor(s: String) : this(JSONTokener(s))
    constructor(t: JSONTokener) : this() { val v = t.nextValue(); if (v !is JSONObject) throw JSONException("Value $v of type ${v::class.simpleName} cannot be converted to JSONObject"); m.putAll(v.m) }
    constructor(c: Map<*, *>) : this() { for ((k, v) in c) m[k as String? ?: throw NullPointerException("key == null")] = J.wrap(v)!! }
    constructor(c: JSONObject, n: Array<String>) : this() { for (k in n) c.opt(k)?.let { m[k] = it } }
    fun length() = m.size; fun isEmpty() = m.isEmpty(); fun has(k: String) = k in m; fun isNull(k: String): Boolean { val v = m[k]; return v == null || v === NULL }
    fun put(k: String, v: Any?): JSONObject { if (v == null) m.remove(k) else m[k] = J.check(v)!!; return this }
    fun put(k: String, v: Boolean) = put(k, v as Any?); fun put(k: String, v: Int) = put(k, v as Any?); fun put(k: String, v: Long) = put(k, v as Any?); fun put(k: String, v: Double) = put(k, v as Any?)
    fun putOpt(k: String?, v: Any?): JSONObject = if (k == null || v == null) this else put(k, v)
    fun accumulate(k: String, v: Any?): JSONObject { val c = m[k] ?: return put(k, v); if (c is JSONArray) c.put(v) else { val a = JSONArray(); a.put(c); a.put(v); m[k] = a }; return this }
    fun append(k: String, v: Any?): JSONObject { (m.getOrPut(k) { JSONArray() } as JSONArray).put(v); return this }
    fun remove(k: String): Any? = m.remove(k); fun opt(k: String?): Any? = m[k]
    fun get(k: String): Any = m[k] ?: throw JSONException("No value for $k")
    fun getBoolean(k: String) = get(k).let { J.bool(it) ?: throw J.bad(it, k, "boolean") }; fun optBoolean(k: String, d: Boolean = false) = J.bool(m[k]) ?: d
    fun getDouble(k: String) = get(k).let { J.dbl(it) ?: throw J.bad(it, k, "double") }; fun optDouble(k: String, d: Double = Double.NaN) = J.dbl(m[k]) ?: d
    fun getInt(k: String) = get(k).let { J.int(it) ?: throw J.bad(it, k, "int") }; fun optInt(k: String, d: Int = 0) = J.int(m[k]) ?: d
    fun getLong(k: String) = get(k).let { J.long(it) ?: throw J.bad(it, k, "long") }; fun optLong(k: String, d: Long = 0) = J.long(m[k]) ?: d
    fun getString(k: String): String = J.str(get(k))!!; fun optString(k: String): String = J.str(m[k]) ?: ""; fun optString(k: String, d: String): String = J.str(m[k]) ?: d
    /** With a default that may be missing, as Java allows. */
    fun optString(k: String, d: Nothing?): String? = J.str(m[k])
    fun getJSONArray(k: String) = get(k).let { it as? JSONArray ?: throw J.bad(it, k, "JSONArray") }; fun optJSONArray(k: String): JSONArray? = m[k] as? JSONArray
    fun getJSONObject(k: String) = get(k).let { it as? JSONObject ?: throw J.bad(it, k, "JSONObject") }; fun optJSONObject(k: String): JSONObject? = m[k] as? JSONObject
    fun keys(): MutableIterator<String> = m.keys.iterator(); fun keySet(): MutableSet<String> = m.keys; fun names(): JSONArray? = if (m.isEmpty()) null else JSONArray(m.keys.toList())
    fun toJSONArray(n: JSONArray?): JSONArray? { if (n == null || n.length() == 0) return null; val r = JSONArray(); for (i in 0 until n.length()) r.put(opt(J.str(n.opt(i)))); return r }
    override fun toString() = StringBuilder().also { J.write(this, it, 0, 0) }.toString(); fun toString(i: Int) = StringBuilder().also { J.write(this, it, i, 0) }.toString()
    private object Null { override fun equals(other: Any?) = other === this || other == null; override fun hashCode() = 0; override fun toString() = "null" }
    companion object { val NULL: Any = Null; fun quote(s: String?) = if (s == null) "\"\"" else StringBuilder().also { J.quote(s, it) }.toString(); fun numberToString(n: Number) = J.num(n); fun wrap(o: Any?) = J.wrap(o) }
}
class JSONArray() {
    internal val a = ArrayList<Any?>()
    constructor(s: String?) : this(JSONTokener(s ?: throw NullPointerException()))
    constructor(t: JSONTokener) : this() { val v = t.nextValue(); if (v !is JSONArray) throw JSONException("Value $v of type ${v::class.simpleName} cannot be converted to JSONArray"); a.addAll(v.a) }
    constructor(c: Collection<*>?) : this() { c?.forEach { a.add(J.wrap(it)) } }
    constructor(c: Array<*>) : this(c.toList())
    fun length() = a.size
    fun put(v: Any?): JSONArray { a.add(J.check(v)); return this }; fun put(v: Boolean) = put(v as Any?); fun put(v: Int) = put(v as Any?); fun put(v: Long) = put(v as Any?); fun put(v: Double) = put(v as Any?)
    fun put(i: Int, v: Any?): JSONArray { while (a.size <= i) a.add(null); a[i] = J.check(v); return this }
    fun isNull(i: Int): Boolean { val v = opt(i); return v == null || v === JSONObject.NULL }; fun opt(i: Int): Any? = a.getOrNull(i); fun remove(i: Int): Any? = if (i in a.indices) a.removeAt(i) else null
    fun get(i: Int): Any = (if (i in a.indices) a[i] else throw JSONException("Index $i out of range [0..${a.size})")) ?: throw JSONException("Value at $i is null.")
    fun getBoolean(i: Int) = get(i).let { J.bool(it) ?: throw J.bad(it, i, "boolean") }; fun optBoolean(i: Int, d: Boolean = false) = J.bool(opt(i)) ?: d
    fun getDouble(i: Int) = get(i).let { J.dbl(it) ?: throw J.bad(it, i, "double") }; fun optDouble(i: Int, d: Double = Double.NaN) = J.dbl(opt(i)) ?: d
    fun getInt(i: Int) = get(i).let { J.int(it) ?: throw J.bad(it, i, "int") }; fun optInt(i: Int, d: Int = 0) = J.int(opt(i)) ?: d
    fun getLong(i: Int) = get(i).let { J.long(it) ?: throw J.bad(it, i, "long") }; fun optLong(i: Int, d: Long = 0) = J.long(opt(i)) ?: d
    fun getString(i: Int): String = J.str(get(i))!!; fun optString(i: Int): String = J.str(opt(i)) ?: ""; fun optString(i: Int, d: String): String = J.str(opt(i)) ?: d
    fun optString(i: Int, d: Nothing?): String? = J.str(opt(i))
    fun getJSONArray(i: Int) = get(i).let { it as? JSONArray ?: throw J.bad(it, i, "JSONArray") }; fun optJSONArray(i: Int) = opt(i) as? JSONArray
    fun getJSONObject(i: Int) = get(i).let { it as? JSONObject ?: throw J.bad(it, i, "JSONObject") }; fun optJSONObject(i: Int) = opt(i) as? JSONObject
    fun join(s: String) = a.joinToString(s) { v -> StringBuilder().also { J.write(v, it, 0, 0) } }
    override fun toString() = StringBuilder().also { J.write(this, it, 0, 0) }.toString(); fun toString(i: Int) = StringBuilder().also { J.write(this, it, i, 0) }.toString()
    override fun equals(other: Any?) = other is JSONArray && other.a == a; override fun hashCode() = a.hashCode()
}
/** As forgiving as Android's. */
class JSONTokener(s: String) {
    private val s = if (s.startsWith("\ufeff")) s.substring(1) else s; private var p = 0
    fun more() = p < s.length; fun next(): Char = if (p < s.length) s[p++] else '\u0000'; fun back() { if (--p == -1) p = 0 }
    private fun err(m: String) = JSONException("$m$this"); override fun toString() = " at character $p of $s"
    fun syntaxError(m: String) = err(m)
    private fun clean(): Int { while (p < s.length) { val c = s[p++]; when (c) { '\t', ' ', '\n', '\r' -> continue; '/' -> { if (p == s.length) return c.code; when (s[p]) { '*' -> { val e = s.indexOf("*/", p + 1); if (e == -1) throw err("Unterminated comment"); p = e + 2 }; '/' -> { p++; line() }; else -> return c.code } }; '#' -> line(); else -> return c.code } }; return -1 }
    private fun line() { while (p < s.length) { val c = s[p]; if (c == '\r' || c == '\n') { p++; break }; p++ } }
    fun nextClean(): Char = clean().let { if (it == -1) '\u0000' else it.toChar() }
    fun nextValue(): Any { val c = clean(); return when (c) { -1 -> throw err("End of input"); '{'.code -> obj(); '['.code -> arr(); '\''.code, '"'.code -> nextString(c.toChar()); else -> { p--; lit() } } }
    fun nextString(q: Char): String { val b = StringBuilder(); var st = p; while (p < s.length) { val c = s[p++]; if (c == q) { b.append(s, st, p - 1); return b.toString() }; if (c == '\\') { if (p == s.length) throw err("Unterminated escape sequence"); b.append(s, st, p - 1); val e = s[p++]; b.append(when (e) { 'u' -> { if (p + 4 > s.length) throw err("Unterminated escape sequence"); val h = s.substring(p, p + 4); p += 4; (h.toIntOrNull(16) ?: throw err("Invalid escape sequence: $h")).toChar() }; 't' -> '\t'; 'b' -> '\b'; 'n' -> '\n'; 'r' -> '\r'; 'f' -> '\u000c'; else -> e }); st = p } }; throw err("Unterminated string") }
    private fun lit(): Any { val st = p; while (p < s.length && s[p] !in "{}[]/\\:,=;# \t\u000c\r\n") p++; val l = s.substring(st, p); if (l.isEmpty()) throw err("Expected literal value"); if (l.equals("null", true)) return JSONObject.NULL; if (l.equals("true", true)) return true; if (l.equals("false", true)) return false
        if ('.' !in l) { val (n, r) = if (l.startsWith("0x") || l.startsWith("0X")) l.substring(2) to 16 else if (l.startsWith("0") && l.length > 1) l.substring(1) to 8 else l to 10; n.toLongOrNull(r)?.let { return if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it } }
        if (l[0].isDigit() || l[0] == '-' || l[0] == '.' || l[0] == '+') l.toDoubleOrNull()?.let { return it }; return l }
    private fun obj(): JSONObject { val o = JSONObject(); val f = clean(); if (f == '}'.code) return o; if (f != -1) p--
        while (true) { val k = nextValue(); if (k !is String) throw if (k === JSONObject.NULL) err("Names cannot be null") else err("Names must be strings, but $k is of type ${k::class.simpleName}"); val c = clean(); if (c != ':'.code && c != '='.code) throw err("Expected ':' after $k"); if (p < s.length && s[p] == '>') p++; o.m[k] = nextValue(); when (clean()) { '}'.code -> return o; ';'.code, ','.code -> continue; else -> throw err("Unterminated object") } } }
    private fun arr(): JSONArray { val a = JSONArray(); var t = false; while (true) { when (clean()) { -1 -> throw err("Unterminated array"); ']'.code -> { if (t) a.a.add(null); return a }; ','.code, ';'.code -> { a.a.add(null); t = true; continue }; else -> p-- }; a.a.add(nextValue()); when (clean()) { ']'.code -> return a; ','.code, ';'.code -> t = true; else -> throw err("Unterminated array") } } }
}
