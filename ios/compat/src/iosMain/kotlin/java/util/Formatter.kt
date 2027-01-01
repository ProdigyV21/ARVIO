package java.util

/** java.util.Formatter's patterns: %s %d %f %x %c %b %e %% with flags, width and precision. */
object Formatter {
    fun format(locale: Locale, f: String, args: Array<out Any?>): String {
        val out = StringBuilder()
        var i = 0
        var next = 0
        while (i < f.length) {
            val c = f[i]
            if (c != '%') { out.append(c); i++; continue }
            var j = i + 1
            fun num(): Int? { val s = j; while (j < f.length && f[j].isDigit()) j++; return if (j > s) f.substring(s, j).toInt() else null }
            var index = -1
            val save = j
            val n = num()
            if (n != null && j < f.length && f[j] == '$') { index = n - 1; j++ } else j = save
            val flags = StringBuilder()
            while (j < f.length && f[j] in "-#+ 0,(<") flags.append(f[j++])
            val width = num() ?: 0
            var precision = -1
            if (j < f.length && f[j] == '.') { j++; precision = num() ?: 0 }
            if (j >= f.length) throw IllegalArgumentException("Bad format: $f")
            val conv = f[j++]
            i = j
            if (conv == '%') { out.append(pad("%", width, flags)); continue }
            if (conv == 'n') { out.append('\n'); continue }
            val a = if (index >= 0) args.getOrNull(index) else {
                if (next >= args.size) throw IllegalArgumentException("Missing argument: $f")
                args[next++]
            }
            var s = when (conv) {
                's', 'S' -> a.toString().let { if (precision >= 0) it.take(precision) else it }
                'b', 'B' -> (if (a is Boolean) a else a != null).toString()
                'c', 'C' -> when (a) { is Char -> a.toString(); is Number -> java.lang.Character.toChars(a.toInt()).concatToString(); else -> a.toString() }
                'd' -> if (a == null) "null" else if (a !is Number) throw IllegalArgumentException("%d needs a whole number, not ${a::class.simpleName}") else if (a is Double || a is Float) throw IllegalArgumentException("%d needs a whole number") else sign(a.toString(), flags, locale, a.toString().startsWith("-"))
                'x', 'X' -> when (a) { is Byte -> a.toUByte().toString(16); is Short -> a.toUShort().toString(16); is Int -> a.toUInt().toString(16); is Long -> a.toULong().toString(16); else -> a.toString() }
                'o' -> (a as Number).toLong().toULong().toString(8)
                'f' -> if (a == null) "null" else { val d = (a as Number).toDouble(); if (d.isNaN()) "NaN" else if (d.isInfinite()) (if (d < 0) "-Infinity" else "Infinity") else { val t = fixed(d, if (precision < 0) 6 else precision); sign(t, flags, locale, t.startsWith("-")) } }
                'e', 'E' -> exp((a as Number).toDouble(), if (precision < 0) 6 else precision)
                'g' -> (a as Number).toDouble().toString()
                'h' -> a.hashCode().toUInt().toString(16)
                else -> throw IllegalArgumentException("Unknown format conversion %$conv")
            }
            if (conv.isUpperCase()) s = s.uppercase()
            out.append(pad(s, width, flags))
        }
        return out.toString()
    }

    private fun pad(s: String, w: Int, flags: CharSequence): String = when {
        s.length >= w -> s
        '-' in flags -> s.padEnd(w)
        '0' in flags -> { val neg = s.startsWith("-") || s.startsWith("+"); if (neg) s[0] + s.substring(1).padStart(w - 1, '0') else s.padStart(w, '0') }
        else -> s.padStart(w)
    }

    private fun sign(t: String, flags: CharSequence, l: Locale, neg: Boolean): String {
        val body = if (neg) t.substring(1) else t
        val whole = body.substringBefore('.')
        val frac = if ('.' in body) body.substringAfter('.') else null
        val sym = l.symbols
        val w = if (',' in flags) whole.reversed().chunked(3).joinToString(sym.group.reversed()).reversed() else whole
        var r = if (frac == null) w else w + sym.decimal + frac
        if (sym.zero != '0') r = r.map { if (it in '0'..'9') sym.zero + (it - '0') else it }.toCharArray().concatToString()
        return when { neg && '(' in flags -> "($r)"; neg -> "-$r"; '+' in flags -> "+$r"; ' ' in flags -> " $r"; else -> r }
    }

    /** Rounds half up on the decimal text of the number, as Java does. */
    fun fixed(v: Double, digits: Int): String {
        val neg = v < 0 || (v == 0.0 && 1 / v < 0)
        var (m, e) = decimal(kotlin.math.abs(v)) // value = 0.m * 10^e
        val keep = e + digits
        if (keep < 0) { m = "0"; e = 0 } else if (keep < m.length) {
            val up = m[keep] >= '5'
            m = m.substring(0, keep)
            if (up) {
                val a = m.toCharArray(); var k = a.size - 1
                while (k >= 0) { if (a[k] == '9') { a[k] = '0'; k-- } else { a[k] = a[k] + 1; break } }
                m = a.concatToString()
                if (k < 0) { m = "1$m"; e++ }
            }
        }
        val all = if (e > 0) m.padEnd(e, '0') else "0".repeat(1 - e) + m
        val p = if (e > 0) e else 1
        val whole = all.substring(0, p)
        val frac = all.substring(p).padEnd(digits, '0').take(digits)
        val zero = whole.all { it == '0' } && frac.all { it == '0' }
        return (if (neg && !(zero && v == 0.0 && !(1 / v < 0))) "-" else "") + whole.trimStart('0').ifEmpty { "0" } + if (digits > 0) ".$frac" else ""
    }
    private fun decimal(v: Double): Pair<String, Int> {
        if (v == 0.0) return "0" to 1
        val s = v.toString().lowercase()
        val man = s.substringBefore('e'); var e = if ('e' in s) s.substringAfter('e').toInt() else 0
        val w = man.substringBefore('.'); val f = man.substringAfter('.', "")
        var d = w + f; e += w.length
        val z = d.indexOfFirst { it != '0' }
        d = d.substring(z).trimEnd('0').ifEmpty { "0" }; e -= z
        return d to e
    }
    private fun exp(v: Double, p: Int): String {
        if (v == 0.0) return fixed(0.0, p) + "e+00"
        var e = kotlin.math.floor(kotlin.math.log10(kotlin.math.abs(v))).toInt()
        var t = fixed(v / kotlin.math.exp(e * kotlin.math.ln(10.0)), p)
        if (t.trimStart('-').startsWith("10")) { e++; t = fixed(v / kotlin.math.exp(e * kotlin.math.ln(10.0)), p) }
        return t + "e" + (if (e < 0) "-" else "+") + kotlin.math.abs(e).toString().padStart(2, '0')
    }
}
