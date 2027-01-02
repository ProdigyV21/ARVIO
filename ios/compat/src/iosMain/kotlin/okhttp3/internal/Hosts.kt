package okhttp3.internal

internal object Hosts {
    /** Lower case, international names in their ASCII form, no forbidden characters. */
    fun canonical(h: String): String? {
        if (':' in h) { val x = h.removePrefix("[").removeSuffix("]"); return try { java.net.InetAddress.getByName(x).let { if (it is java.net.Inet4Address) it.hostAddress else short(it.address) } } catch (_: Exception) { null } }
        val a = ascii(h).lowercase()
        if (a.isEmpty() || a.any { it <= '\u001f' || it >= '\u007f' || it in " #%/:?@[\\]" }) return null
        if (a.length > 253 || a.split('.').any { it.length > 63 }) return null
        return a
    }
    private fun short(b: ByteArray): String { val w = (0 until 8).map { ((b[it * 2].toInt() and 255) shl 8) or (b[it * 2 + 1].toInt() and 255) }; var at = -1; var len = 1; var i = 0; while (i < 8) { var j = i; while (j < 8 && w[j] == 0) j++; if (j - i > len) { at = i; len = j - i }; i = maxOf(j, i + 1) }; return if (at < 0) w.joinToString(":") { it.toString(16) } else w.take(at).joinToString(":") { it.toString(16) } + "::" + w.drop(at + len).joinToString(":") { it.toString(16) } }
    fun ascii(h: String): String {
        if (h.all { it < '\u0080' }) return h
        return java.text.Normalizer.normalize(h.replace('\u3002', '.'), java.text.Normalizer.Form.NFKC).lowercase().split('.').joinToString(".") { l -> if (l.all { it < '\u0080' }) l else "xn--" + puny(l) }
    }
    private fun puny(s: String): String {
        val cp = ArrayList<Int>(); var i = 0
        while (i < s.length) { val c = s[i]; if (c.isHighSurrogate() && i + 1 < s.length) { cp.add(0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)); i += 2 } else { cp.add(c.code); i++ } }
        val o = StringBuilder(); for (c in cp) if (c < 128) o.append(c.toChar())
        val b = o.length; var h = b; if (b > 0) o.append('-')
        var n = 128; var d = 0; var bias = 72
        while (h < cp.size) {
            val m = cp.filter { it >= n }.min(); d += (m - n) * (h + 1); n = m
            for (c in cp) { if (c < n) d++; if (c == n) { var q = d; var k = 36; while (true) { val t = if (k <= bias) 1 else if (k >= bias + 26) 26 else k - bias; if (q < t) break; val x = t + (q - t) % (36 - t); o.append(if (x < 26) 'a' + x else '0' + (x - 26)); q = (q - t) / (36 - t); k += 36 }; o.append(if (q < 26) 'a' + q else '0' + (q - 26)); var e = if (h == b) d / 700 else d / 2; e += e / (h + 1); k = 0; while (e > 455) { e /= 35; k += 36 }; bias = k + 36 * e / (e + 38); d = 0; h++ } }
            d++; n++
        }
        return o.toString()
    }
}
