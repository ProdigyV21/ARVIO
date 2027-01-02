@file:Suppress("unused")
package org.xmlpull.v1
import arvio.compat.text.Regex
import arvio.compat.text.replace

import java.io.InputStream
import java.nio.charset.Charset

open class XmlPullParserException(m: String?, c: Throwable? = null) : Exception(m, c)
interface XmlPullParser {
    val eventType: Int; val name: String; val text: String?; val depth: Int; val attributeCount: Int; val lineNumber: Int; val isEmptyElementTag: Boolean
    fun getText(): String? = text
    fun next(): Int; fun nextTag(): Int; fun nextText(): String; fun nextToken(): Int = next(); fun setFeature(n: String, v: Boolean); fun setInput(i: InputStream, e: String?); fun setInput(r: java.io.Reader); fun getAttributeValue(ns: String?, n: String): String?; fun getAttributeValue(i: Int): String; fun getAttributeName(i: Int): String
    companion object { const val START_DOCUMENT = 0; const val END_DOCUMENT = 1; const val START_TAG = 2; const val END_TAG = 3; const val TEXT = 4; const val FEATURE_PROCESS_NAMESPACES = "http://xmlpull.org/v1/doc/features.html#process-namespaces" }
}
/** Reads XML as it comes in, a piece at a time: guides can be hundreds of megabytes. Works on UTF-8; other encodings are converted on the way in. */
class XmlReader : XmlPullParser {
    private var i: InputStream? = null; private var b = ByteArray(1 shl 16); private var p = 0; private var n = 0; private var relaxed = false; private var line = 1
    private var ev = 0; private var nm = ""; private var tx: String? = null; private var dp = 0; private var selfEnd = false; private val stack = ArrayList<String>(); private val an = ArrayList<String>(); private val av = ArrayList<String>(); private val names = HashMap<Int, ArrayList<Pair<ByteArray, String>>>(); private val entities = HashMap<String, String>()
    override val eventType get() = ev; override val name: String get() = nm; override val text get() = tx; override val depth get() = dp; override val attributeCount get() = an.size; override val lineNumber get() = line; override val isEmptyElementTag get() = selfEnd
    override fun setFeature(n: String, v: Boolean) { if (n.endsWith("#relaxed")) relaxed = v }
    override fun setInput(r: java.io.Reader) = setInput(java.io.ByteArrayInputStream(r.readText().encodeToByteArray()), "UTF-8")
    override fun setInput(i: InputStream, e: String?) { this.i = i; p = 0; n = 0; ev = 0; dp = 0; stack.clear(); selfEnd = false; start(e) }
    private fun start(e: String?) {
        need(4); val x = IntArray(4) { if (p + it < n) b[p + it].toInt() and 255 else -1 }; var cs = e
        if (x[0] == 0xEF && x[1] == 0xBB) { p += 3; cs = "UTF-8" } else if (x[0] == 0xFE && x[1] == 0xFF || x[0] == 0 && x[1] == '<'.code) cs = "UTF-16BE" else if (x[0] == 0xFF && x[1] == 0xFE || x[0] == '<'.code && x[1] == 0) cs = "UTF-16LE"
        else if (cs == null) { need(200); val h = b.decodeToString(p, minOf(n, p + 200)); if (h.trimStart().startsWith("<?xml")) cs = Regex("""encoding\s*=\s*["']([A-Za-z0-9._-]+)""").find(h.substringBefore("?>"))?.groupValues?.get(1) }
        if (cs == null || cs.equals("utf-8", true) || cs.equals("utf8", true) || cs.equals("us-ascii", true)) return
        val c = try { Charset.forName(cs) } catch (_: Exception) { return }
        val rest = java.io.SequenceInputStream(java.io.ByteArrayInputStream(b.copyOfRange(p, n)), i!!); i = Recode(java.io.InputStreamReader(rest, c)); p = 0; n = 0; need(1); if (n > 2 && b[0].toInt() and 255 == 0xEF && b[1].toInt() and 255 == 0xBB) p = 3
    }
    private class Recode(private val r: java.io.Reader) : InputStream() { private val c = CharArray(8192); private var o = ByteArray(0); private var q = 0; private var hi: Char? = null
        private fun fill(): Boolean { while (q >= o.size) { val k = r.read(c, 0, c.size); if (k < 0) return false; val s = StringBuilder(); hi?.let { s.append(it) }; hi = null; var e = k; if (e > 0 && c[e - 1].isHighSurrogate()) hi = c[--e]; s.appendRange(c, 0, e); o = s.toString().encodeToByteArray(); q = 0 }; return true }
        override fun read(): Int = if (fill()) o[q++].toInt() and 255 else -1; override fun read(b: ByteArray, off: Int, len: Int): Int { if (!fill()) return -1; val k = minOf(len, o.size - q); o.copyInto(b, off, q, q + k); q += k; return k }; override fun close() = r.close() }
    /** Makes sure that [k] more bytes are there, when the file has them; what is already being read keeps its place from [from] on. */
    private fun need(k: Int, from: Int = p): Int { if (n - p >= k) return 0; var sh = 0; if (from > 0) { b.copyInto(b, 0, from, n); sh = from; n -= from; p -= from }; if (b.size - p < k || b.size - n < 4096) b = b.copyOf(maxOf(b.size * 2, p + k + 4096)); while (n - p < k) { val r = i!!.read(b, n, b.size - n); if (r < 0) break; n += r }; return sh }
    private fun fail(m: String): Nothing = throw XmlPullParserException("$m (position: $ev @$line)")
    private fun str(a: Int, z: Int) = b.decodeToString(a, z)
    /** Tag and attribute names come back thousands of times: one string each. */
    private fun word(a: Int, z: Int): String { var h = z - a; for (k in a until z) h = h * 31 + b[k]; val l = names.getOrPut(h) { ArrayList(1) }; for (e in l) if (e.first.size == z - a) { var same = true; for (k in a until z) if (e.first[k - a] != b[k]) { same = false; break }; if (same) return e.second }; val s = str(a, z); l.add(b.copyOfRange(a, z) to s); return s }
    override fun next(): Int {
        if (selfEnd) { selfEnd = false; stack.removeLast(); ev = 3; dp++; return ev.also { dp = stack.size + 1 } }
        tx = null; an.clear(); av.clear(); if (ev == 3) dp = stack.size
        var acc: StringBuilder? = null
        while (true) {
            need(1); if (p >= n) { if (acc != null && stack.isNotEmpty()) return text(acc.toString()); if (stack.isNotEmpty() && !relaxed) fail("unexpected end of stream"); ev = 1; return ev }
            if (b[p] != LT) {
                var a = p; var amp = false; while (true) { while (p < n && b[p] != LT) { if (b[p] == AMP) amp = true else if (b[p] == NL) line++; p++ }; if (p < n) break; val sh = need(1, a); a -= sh; if (p >= n) break }
                if (stack.isEmpty()) continue; val s = str(a, p).let { if (amp) unescape(it) else it }; if (acc == null) { need(9); if (!(p < n && p + 1 < n && b[p + 1] == '!'.code.toByte())) return text(s) ; acc = StringBuilder(s) } else acc.append(s); continue
            }
            need(9); val c = if (p + 1 < n) b[p + 1].toInt().toChar() else fail("unexpected end of stream")
            if (c == '!') { if (at("<!--")) { skip("-->"); continue }; if (at("<![CDATA[")) { p += 9; val s = until("]]>"); if (acc == null) acc = StringBuilder(); acc.append(s); need(9); continue }; doctype(); continue }
            if (c == '?') { skip("?>"); continue }
            if (acc != null) return text(acc.toString())
            return if (c == '/') end() else begin()
        }
    }
    private fun text(s: String): Int { tx = s.replaceCr(); ev = 4; return ev }
    private fun String.replaceCr() = if ('\r' in this) replace("\r\n", "\n").replace('\r', '\n') else this
    private fun at(s: String): Boolean { if (n - p < s.length) return false; for (k in s.indices) if (b[p + k].toInt() != s[k].code) return false; return true }
    private fun find(s: String): Int { var k = 0; while (true) { while (p + k + s.length <= n) { var ok = true; for (j in s.indices) if (b[p + k + j].toInt() != s[j].code) { ok = false; break }; if (ok) return k; if (b[p + k] == NL) line++; k++ }; val have = n - p; need(have + 1); if (n - p == have) return -1 } }
    private fun skip(s: String) { val k = find(s); if (k < 0) { if (relaxed) { p = n; return }; fail("unterminated $s") }; p += k + s.length }
    private fun until(s: String): String { val k = find(s); if (k < 0) { if (relaxed) return str(p, n).also { p = n }; fail("unterminated $s") }; return str(p, p + k).also { p += k + s.length } }
    private fun doctype() { var d = 0; var q = 0; val o = StringBuilder(); while (true) { need(1); if (p >= n) { if (relaxed) return; fail("unterminated doctype") }; val c = b[p++].toInt(); o.append(c.toChar()); if (q != 0) { if (c == q) q = 0 } else when (c.toChar()) { '"', '\'' -> q = c; '<', '[' -> d++; ']' -> d--; '>' -> { d--; if (d == 0) break } } }
        for (m in Regex("""<!ENTITY\s+([^\s%]+)\s+["']([^"']*)["']""").findAll(o)) entities[m.groupValues[1]] = m.groupValues[2] }
    private fun sp(c: Byte) = c == 32.toByte() || c == NL || c == 9.toByte() || c == 13.toByte()
    /** Brings a whole tag into the buffer and gives its length. */
    private fun tag(): Int { var k = 1; var q: Byte = 0; while (true) { while (p + k < n) { val c = b[p + k]; if (q != 0.toByte()) { if (c == q) q = 0 } else if (c == GT) return k else if (c == QD || c == QS) q = c; if (c == NL) line++; k++ }; val h = n - p; need(h + 1); if (n - p == h) { if (relaxed) { p = n; return -1 }; fail("unexpected end of stream") } } }
    private fun begin(): Int {
        val len = tag(); if (len < 0) { ev = 1; return ev }; var z = p + len; val after = z + 1; selfEnd = b[z - 1] == '/'.code.toByte(); if (selfEnd) z--
        var k = p + 1; while (k < z && !sp(b[k])) k++; if (k == p + 1 && !relaxed) fail("name expected"); nm = word(p + 1, k)
        while (true) { while (k < z && sp(b[k])) k++; if (k >= z) break; val a = k; while (k < z && b[k] != EQ && !sp(b[k])) k++; val an0 = word(a, k); while (k < z && sp(b[k])) k++
            if (k < z && b[k] == EQ) { k++; while (k < z && sp(b[k])) k++; if (k >= z) break; val q = b[k]; if (q == QD || q == QS) { val v = ++k; var amp = false; while (k < z && b[k] != q) { if (b[k] == AMP) amp = true; k++ }; val s = str(v, k); k++; an.add(an0); av.add((if (amp) unescape(s) else s).let { if (it.any { c -> c == '\n' || c == '\t' || c == '\r' }) it.replace("\r\n", " ").map { c -> if (c == '\n' || c == '\t' || c == '\r') ' ' else c }.joinToString("") else it }) } else { if (!relaxed) fail("attr value delimiter missing"); val v = k; while (k < z && !sp(b[k])) k++; an.add(an0); av.add(str(v, k)) } }
            else { if (!relaxed) fail("expected '='"); if (k == a) { k++; continue }; an.add(an0); av.add(an0) } }
        p = after; stack.add(nm); dp = stack.size; ev = 2; return ev
    }
    private fun end(): Int {
        val len = tag(); if (len < 0) { ev = 1; return ev }; var z = p + len; val after = z + 1; while (z > p + 2 && sp(b[z - 1])) z--; val s = word(p + 2, z); p = after
        if (stack.isEmpty()) { if (relaxed) return next(); fail("read unexpected end tag: $s") }
        if (stack.last() != s) { if (!relaxed) fail("expected: /${stack.last()} read: $s"); val at = stack.indexOfLast { it == s }; if (at < 0) return next(); while (stack.size > at + 1) stack.removeLast() }
        dp = stack.size; stack.removeLast(); nm = s; ev = 3; return ev
    }
    private fun unescape(s: String): String { val o = StringBuilder(s.length); var k = 0; while (k < s.length) { val c = s[k]; if (c != '&') { o.append(c); k++; continue }; val e = s.indexOf(';', k); if (e < 0 || e - k > 40) { if (!relaxed) fail("unterminated entity ref"); o.append(c); k++; continue }; val w = s.substring(k + 1, e)
        val r: String? = when (w) { "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; else -> if (w.startsWith("#")) (if (w.startsWith("#x") || w.startsWith("#X")) w.substring(2).toIntOrNull(16) else w.substring(1).toIntOrNull())?.let { cp -> if (cp in 1..0xffff) cp.toChar().toString() else if (cp in 0x10000..0x10ffff) { val v = cp - 0x10000; charArrayOf((0xd800 + (v shr 10)).toChar(), (0xdc00 + (v and 0x3ff)).toChar()).concatToString() } else "" } else entities[w] }
        if (r == null) { if (!relaxed) fail("unresolved: &$w;"); o.append('&'); k++; continue }; o.append(r); k = e + 1 }; return o.toString() }
    override fun getAttributeValue(ns: String?, n: String): String? { for (k in an.indices) if (an[k] == n) return av[k]; return null }
    override fun getAttributeValue(i: Int) = av[i]; override fun getAttributeName(i: Int) = an[i]
    override fun nextTag(): Int { var e = next(); while (e == 4 && tx!!.isBlank()) e = next(); if (e != 2 && e != 3) fail("unexpected type"); return e }
    override fun nextText(): String { if (ev != 2) fail("precondition: START_TAG"); var e = next(); val o = StringBuilder(); while (e == 4) { o.append(tx); e = next() }; if (e != 3) fail("END_TAG expected"); return o.toString() }
    private companion object { const val LT = '<'.code.toByte(); const val GT = '>'.code.toByte(); const val AMP = '&'.code.toByte(); const val NL = 10.toByte(); const val EQ = '='.code.toByte(); const val QD = '"'.code.toByte(); const val QS = '\''.code.toByte() }
}
object XmlPullParserFactory { fun newInstance() = this; var isNamespaceAware = false; fun newPullParser(): XmlPullParser = XmlReader() }
