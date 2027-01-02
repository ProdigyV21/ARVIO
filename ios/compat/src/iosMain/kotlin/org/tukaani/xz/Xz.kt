package org.tukaani.xz

import java.io.IOException
import java.io.InputStream

class UnsupportedOptionsException(m: String) : IOException(m)
/** Reads .xz files (LZMA2), as some TV guides are packed. Written for ARVIO after the published format. */
class XZInputStream(private val i: InputStream, limitKb: Int = -1) : InputStream() {
    private var check = 0; private var lz: Lzma? = null; private var end = false; private var win = ByteArray(0); private var out = 0; private var pos = 0; private var dict = 0; private var count = 0L; private var needDict = true; private var needProps = true
    private fun b(): Int { val v = i.read(); if (v < 0) throw java.io.EOFException("Unexpected end of xz data"); count++; return v }
    private fun full(a: ByteArray, n: Int) { var o = 0; while (o < n) { val r = i.read(a, o, n - o); if (r < 0) throw java.io.EOFException("Unexpected end of xz data"); o += r }; count += n }
    private fun vli(): Long { var r = 0L; var s = 0; while (true) { val x = b(); r = r or ((x and 127).toLong() shl s); if (x < 128) return r; s += 7; if (s > 62) throw IOException("Corrupt xz data") } }
    private fun stream(first: Int): Boolean { val m = intArrayOf(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0); for (k in 0 until 6) { val x = if (k == 0) first else b(); if (x != m[k]) throw IOException("Not an xz file") }; b(); check = b() and 15; repeat(4) { b() }; return true }
    init { val f = i.read(); if (f < 0) throw java.io.EOFException(); stream(f) }
    /** The next block, or the end. */
    private fun block(): Boolean { while (true) {
        count = 0; val h = b(); if (h == 0) { val n = vli(); repeat(n.toInt()) { vli(); vli() }; while (count % 4 != 0L) b(); repeat(4) { b() }; repeat(12) { b() }; var f = i.read(); while (f == 0) f = i.read(); if (f < 0) return false; stream(f); continue }
        val size = (h + 1) * 4; val fl = b(); if (fl and 0x40 != 0) vli(); if (fl and 0x80 != 0) vli(); if (fl and 3 != 0) throw UnsupportedOptionsException("xz filter"); if (vli() != 0x21L) throw UnsupportedOptionsException("xz filter"); if (vli() != 1L) throw IOException("Corrupt xz data")
        val d = b(); if (d > 37) throw UnsupportedOptionsException("xz dictionary"); dict = (2 or (d and 1)) shl (d / 2 + 11); while (count < size) b()
        if (win.size < dict + CHUNK * 2) win = ByteArray(dict + CHUNK * 2); pos = 0; out = 0; needDict = true; needProps = true; count = 0; return true } }
    private fun chunk(): Boolean {
        val c = b(); if (c == 0) { while (count % 4 != 0L) b(); repeat(when (check) { 0 -> 0; 1 -> 4; 4 -> 8; 10 -> 32; else -> throw UnsupportedOptionsException("xz check") }) { b() }; lz = null; return false }
        if (c >= 0xE0 || c == 1) { needDict = false; pos = 0; out = 0 } else if (needDict) throw IOException("Corrupt xz data")
        if (pos + CHUNK > win.size) { val k = minOf(dict, pos); win.copyInto(win, 0, pos - k, pos); pos = k; out = k }
        if (c < 0x80) { if (c > 2) throw IOException("Corrupt xz data"); val n = (b() shl 8) + b() + 1; var o = pos; while (o < pos + n) { val r = i.read(win, o, pos + n - o); if (r < 0) throw java.io.EOFException(); o += r }; count += n; pos += n; return true }
        val n = ((c and 31) shl 16) + (b() shl 8) + b() + 1; val z = (b() shl 8) + b() + 1
        if (c >= 0xC0) { var p = b(); if (p > 224) throw IOException("Corrupt xz data"); val pb = p / 45; p %= 45; lz = Lzma(p % 9, p / 9, pb); needProps = false } else if (needProps) throw IOException("Corrupt xz data") else if (c >= 0xA0) lz!!.reset()
        full(inb, z); pos = lz!!.run(inb, z, win, pos, pos + n); return true
    }
    private val inb = ByteArray(65536 + 8); private var open = false
    private fun more(): Boolean { while (out == pos) { if (end) return false; if (!open) { if (!block()) { end = true; return false }; open = true }; if (!chunk()) open = false }; return true }
    override fun read(): Int = if (more()) win[out++].toInt() and 255 else -1
    override fun read(a: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (!more()) return -1; val n = minOf(len, pos - out); win.copyInto(a, off, out, out + n); out += n; return n }
    override fun available() = pos - out
    override fun close() = i.close()
    private companion object { const val CHUNK = 1 shl 21 }
}
private class Lzma(private val lc: Int, lp: Int, pb: Int) {
    private val lpm = (1 shl lp) - 1; private val pbm = (1 shl pb) - 1; private val lit = ShortArray(0x300 shl (lc + lp))
    private val isMatch = ShortArray(192); private val isRep = ShortArray(12); private val g0 = ShortArray(12); private val g1 = ShortArray(12); private val g2 = ShortArray(12); private val long0 = ShortArray(192); private val slot = ShortArray(256); private val spec = ShortArray(128); private val align = ShortArray(16); private val len = ShortArray(514); private val rlen = ShortArray(514)
    private var st = 0; private var r0 = 0; private var r1 = 0; private var r2 = 0; private var r3 = 0; private var range = 0; private var code = 0; private lateinit var s: ByteArray; private var p = 0
    init { reset() }
    fun reset() { for (a in arrayOf(lit, isMatch, isRep, g0, g1, g2, long0, slot, spec, align, len, rlen)) a.fill(1024); st = 0; r0 = 0; r1 = 0; r2 = 0; r3 = 0 }
    private fun bit(a: ShortArray, i: Int): Int { if (range ushr 24 == 0) { range = range shl 8; code = (code shl 8) or (s[p++].toInt() and 255) }; val v = a[i].toInt(); val b = (range ushr 11) * v; return if (code xor Int.MIN_VALUE < b xor Int.MIN_VALUE) { range = b; a[i] = (v + ((2048 - v) ushr 5)).toShort(); 0 } else { range -= b; code -= b; a[i] = (v - (v ushr 5)).toShort(); 1 } }
    private fun tree(a: ShortArray, o: Int, n: Int): Int { var m = 1; repeat(n) { m = (m shl 1) or bit(a, o + m) }; return m - (1 shl n) }
    private fun rtree(a: ShortArray, o: Int, n: Int): Int { var m = 1; var r = 0; for (i in 0 until n) { val b = bit(a, o + m); m = (m shl 1) or b; r = r or (b shl i) }; return r }
    private fun direct(n: Int): Int { var r = 0; repeat(n) { if (range ushr 24 == 0) { range = range shl 8; code = (code shl 8) or (s[p++].toInt() and 255) }; range = range ushr 1; code -= range; val t = code shr 31; code += range and t; r = (r shl 1) + (t + 1) }; return r }
    private fun length(a: ShortArray, ps: Int): Int = if (bit(a, 0) == 0) tree(a, 2 + ps * 8, 3) else if (bit(a, 1) == 0) 8 + tree(a, 130 + ps * 8, 3) else 16 + tree(a, 258, 8)
    fun run(src: ByteArray, n: Int, w: ByteArray, from: Int, to: Int): Int {
        s = src; range = -1; code = 0; p = 1; repeat(4) { code = (code shl 8) or (s[p++].toInt() and 255) }; var o = from
        if (left > 0) { val k = minOf(left, to - o); for (x in 0 until k) { w[o] = w[o - r0 - 1]; o++ }; left -= k }
        while (o < to) { if (p > n + 4) throw IOException("Corrupt xz data"); val ps = o and pbm
            if (bit(isMatch, (st shl 4) + ps) == 0) {
                val prev = if (o > 0) w[o - 1].toInt() and 255 else 0; val b = 0x300 * (((o and lpm) shl lc) + (prev ushr (8 - lc))); var m = 1
                if (st >= 7) { var mb = w[o - r0 - 1].toInt() and 255; do { val x = (mb ushr 7) and 1; mb = mb shl 1; val y = bit(lit, b + ((1 + x) shl 8) + m); m = (m shl 1) or y; if (x != y) break } while (m < 256) }
                while (m < 256) m = (m shl 1) or bit(lit, b + m); w[o++] = m.toByte(); st = if (st < 4) 0 else if (st < 10) st - 3 else st - 6; continue }
            var l: Int
            if (bit(isRep, st) != 0) {
                if (bit(g0, st) == 0) { if (bit(long0, (st shl 4) + ps) == 0) { st = if (st < 7) 9 else 11; if (r0 >= o) throw IOException("Corrupt xz data"); w[o] = w[o - r0 - 1]; o++; continue } }
                else { val d = if (bit(g1, st) == 0) r1 else { val x = if (bit(g2, st) == 0) r2 else { val y = r3; r3 = r2; y }; r2 = r1; x }; r1 = r0; r0 = d }
                l = length(rlen, ps) + 2; st = if (st < 7) 8 else 11
            } else {
                r3 = r2; r2 = r1; r1 = r0; l = length(len, ps); st = if (st < 7) 7 else 10; val sl = tree(slot, minOf(l, 3) shl 6, 6); l += 2
                if (sl < 4) r0 = sl else { val k = (sl shr 1) - 1; r0 = (2 or (sl and 1)) shl k; r0 += if (sl < 14) rtree(spec, r0 - sl, k) else (direct(k - 4) shl 4) + rtree(align, 0, 4) }
            }
            if (r0 < 0 || r0 >= o) throw IOException("Corrupt xz data"); val k = minOf(l, to - o); val d = r0 + 1; for (x in 0 until k) { w[o] = w[o - d]; o++ }; left = l - k }
        return o
    }
    /** What is left of a copy that runs on in the next part. */
    private var left = 0
}
