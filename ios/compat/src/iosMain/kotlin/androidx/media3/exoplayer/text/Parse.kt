package androidx.media3.exoplayer.text
import arvio.compat.text.Regex
import arvio.compat.text.replace
import arvio.compat.text.split

import android.text.Layout
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue

/** Subtitle files read the way Media3 reads them: what is in them, and where on the screen it goes. */
object SubtitleFile {
    fun read(b: ByteArray, mime: String?): List<TimedCues> {
        if (b.isEmpty()) return emptyList()
        val t = text(b).replace("\r\n", "\n").replace('\r', '\n')
        return when { mime == MimeTypes.TEXT_SSA || t.startsWith("[Script Info]") -> ssa(t); mime == MimeTypes.APPLICATION_TTML -> ttml(t); mime == MimeTypes.TEXT_VTT || t.startsWith("WEBVTT") -> vtt(t); else -> srt(t) }.sortedBy { it.startUs } }
    private fun text(b: ByteArray): String { fun at(i: Int) = b.getOrElse(i) { 0 }.toInt() and 255
        if (at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF) return b.decodeToString(3)
        val big = at(0) == 0xFE && at(1) == 0xFF; if (big || at(0) == 0xFF && at(1) == 0xFE) return CharArray((b.size - 2) / 2) { i -> val x = at(2 + 2 * i); val y = at(3 + 2 * i); (if (big) x shl 8 or y else y shl 8 or x).toChar() }.concatToString()
        return b.decodeToString() }

    private val SRT = Regex("""\s*(?:(\d+):)?(\d+):(\d+)(?:[,.](\d+))?\s*-->\s*(?:(\d+):)?(\d+):(\d+)(?:[,.](\d+))?\s*(.*)""")
    private fun us(h: String, m: String, s: String, f: String) = ((h.ifEmpty { "0" }.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + (if (f.isEmpty()) 0L else f.padEnd(3, '0').take(3).toLong())) * 1000
    private fun srt(t: String): List<TimedCues> { val out = ArrayList<TimedCues>(); val l = t.split('\n'); var i = 0
        while (i < l.size) { val g = SRT.matchEntire(l[i++])?.groupValues ?: continue; val b = StringBuilder(); while (i < l.size && l[i].isNotBlank()) { if (b.isNotEmpty()) b.append("<br>"); b.append(l[i++].trim()) }
            var s = b.toString(); val a = Regex("""\{\\an([1-9])\}""").find(s)?.groupValues?.get(1)?.toInt(); s = s.replace(Regex("""\{\\.*?\}"""), ""); if (s.isBlank()) continue
            val c = Cue.Builder().setText(tags(s, false)); if (a != null) place(c, a); out.add(TimedCues(us(g[1], g[2], g[3], g[4]), us(g[5], g[6], g[7], g[8]), listOf(c.build()))) }
        return out }
    /** Numbers of a keypad: 7 is top left, 2 is bottom middle. */
    private fun place(c: Cue.Builder, a: Int) { val x = (a - 1) % 3; val y = (a - 1) / 3; c.setPositionAnchor(x).setPosition(floatArrayOf(.08f, .5f, .92f)[x]).setLineAnchor(floatArrayOf(2f, 1f, 0f)[y].toInt()).setLine(floatArrayOf(.92f, .5f, .08f)[y], Cue.LINE_TYPE_FRACTION).setTextAlignment(arrayOf(Layout.Alignment.ALIGN_NORMAL, Layout.Alignment.ALIGN_CENTER, Layout.Alignment.ALIGN_OPPOSITE)[x]) }

    private fun vtt(t: String): List<TimedCues> { val out = ArrayList<TimedCues>(); val l = t.split('\n'); var i = 0
        while (i < l.size) { val g = SRT.matchEntire(l[i++])?.groupValues ?: continue; val b = StringBuilder(); while (i < l.size && l[i].isNotBlank()) { if (b.isNotEmpty()) b.append("\n"); b.append(l[i++].trim()) }
            val c = Cue.Builder().setText(tags(b.toString(), true)); var line: Float? = null; var size = 1f; var pos: Float? = null; var align = "center"
            for (x in g[9].split(Regex("\\s+"))) { val v = x.substringAfter(':', "").substringBefore(','); when (x.substringBefore(':')) { "line" -> line = if (v.endsWith("%")) v.dropLast(1).toFloatOrNull()?.div(100) else v.toIntOrNull()?.let { if (it < 0) 1f + it * .0533f * 1.2f else it * .0533f * 1.2f }; "size" -> v.removeSuffix("%").toFloatOrNull()?.let { size = it / 100 }; "position" -> pos = v.removeSuffix("%").toFloatOrNull()?.div(100); "align" -> align = v } }
            line?.let { c.setLine(it.coerceIn(0f, 1f), Cue.LINE_TYPE_FRACTION).setLineAnchor(if (it > .5f) Cue.ANCHOR_TYPE_END else Cue.ANCHOR_TYPE_START) }; if (size < 1f) c.setSize(size); val k = when (align) { "start", "left" -> 0; "end", "right" -> 2; else -> 1 }; c.setTextAlignment(arrayOf(Layout.Alignment.ALIGN_NORMAL, Layout.Alignment.ALIGN_CENTER, Layout.Alignment.ALIGN_OPPOSITE)[k]); if (pos != null || k != 1) c.setPosition(pos ?: (k * .5f)).setPositionAnchor(k); out.add(TimedCues(us(g[1], g[2], g[3], g[4]), us(g[5], g[6], g[7], g[8]), listOf(c.build()))) }
        // Lines shown at the same time belong together.
        return out }

    private fun ssa(t: String): List<TimedCues> { val out = ArrayList<TimedCues>(); var f = listOf("Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text"); var sf = emptyList<String>(); val styles = HashMap<String, Map<String, String>>(); var events = false; var w = 384f; var h = 288f
        for (l in t.split('\n')) { val s = l.trim(); if (s.startsWith("[")) { events = s.equals("[Events]", true); continue }; val v = s.substringAfter(':', "").trim(); when (s.substringBefore(':').lowercase()) { "playresx" -> v.toFloatOrNull()?.let { w = it }; "playresy" -> v.toFloatOrNull()?.let { h = it }; "format" -> { val x = v.split(',').map { it.trim() }; if (events) f = x else sf = x }
            "style" -> { val m = sf.zip(v.split(',').map { it.trim() }).toMap(); m["Name"]?.let { styles[it] = m } }
            "dialogue" -> { val p = v.split(",", limit = f.size); if (p.size < f.size) continue; val m = f.zip(p).toMap(); fun at(x: String?) = x?.trim()?.split(':')?.let { q -> if (q.size != 3) null else ((q[0].toLongOrNull() ?: return@let null) * 3600 + (q[1].toLongOrNull() ?: return@let null) * 60) * 1_000_000 + ((q[2].toDoubleOrNull() ?: return@let null) * 1_000_000).toLong() }
                val a = at(m["Start"]) ?: continue; val b = at(m["End"]) ?: continue; val raw = m["Text"].orEmpty(); val st = styles[m["Style"]?.trim()?.removePrefix("*")]; if (Regex("""\\p[1-9]""").containsMatchIn(raw)) continue
                val x = Regex("""\{[^}]*\}""").replace(raw, "").replace("\\N", "\n").replace("\\n", "\n").replace("\\h", "\u00a0"); if (x.isBlank()) continue; val c = Cue.Builder(); val sp = SpannableString(x); if (st != null) { val bold = st["Bold"] == "-1" || st["Bold"] == "1"; val it = st["Italic"] == "-1" || st["Italic"] == "1"; if (bold || it) sp.setSpan(StyleSpan((if (bold) 1 else 0) or (if (it) 2 else 0)), 0, x.length, 33); color(st["PrimaryColour"])?.let { k -> sp.setSpan(ForegroundColorSpan(k), 0, x.length, 33) } }; c.setText(sp)
                val n = Regex("""\\an([1-9])""").find(raw)?.groupValues?.get(1)?.toInt() ?: st?.get("Alignment")?.toIntOrNull()?.takeIf { it in 1..9 }; if (n != null && n != 2) place(c, n); Regex("""\\pos\(\s*([\d.]+)\s*,\s*([\d.]+)\s*\)""").find(raw)?.groupValues?.let { g -> c.setPosition((g[1].toFloat() / w).coerceIn(0f, 1f)).setLine((g[2].toFloat() / h).coerceIn(0f, 1f), Cue.LINE_TYPE_FRACTION).setPositionAnchor(((n ?: 2) - 1) % 3).setLineAnchor(2 - ((n ?: 2) - 1) / 3) }
                out.add(TimedCues(a, b, listOf(c.build()))) } } }
        return out }
    private fun color(s: String?): Int? { val x = s?.trim()?.uppercase()?.removePrefix("&H")?.removeSuffix("&") ?: return null; val v = (if (s.trim().startsWith("&H", true)) x.toLongOrNull(16) else x.toLongOrNull()) ?: return null; val a = 255 - (v shr 24 and 255).toInt(); return (a shl 24) or ((v and 255).toInt() shl 16) or ((v shr 8 and 255).toInt() shl 8) or (v shr 16 and 255).toInt() }

    private fun ttmlTime(s: String): Long? {
        val x = s.trim()
        if (x.isEmpty()) return null
        val p = x.split(':')
        return try {
            if (p.size >= 3) ((p[0].toLong() * 3600 + p[1].toLong() * 60) * 1_000_000 + (p[2].toDouble() * 1_000_000).toLong() + (p.getOrNull(3)?.toLong() ?: 0L) * 1_000_000 / 30)
            else if (x.endsWith("ms")) (x.dropLast(2).toDouble() * 1000).toLong()
            else if (x.endsWith("t")) x.dropLast(1).toLong() / 10
            else if (x.endsWith("s")) (x.dropLast(1).toDouble() * 1_000_000).toLong()
            else null
        } catch (_: NumberFormatException) { null }
    }
    private fun ttmlAttribute(tag: String, k: String): String? = Regex("\\b" + k + "=\"([^\"]*)\"").find(tag)?.groupValues?.get(1)
    private fun ttml(t: String): List<TimedCues> {
        val out = ArrayList<TimedCues>()
        for (g in Regex("""<(?:\w+:)?p\b([^>]*)>(.*?)</(?:\w+:)?p>""", RegexOption.DOT_MATCHES_ALL).findAll(t)) {
            val tag = g.groupValues[1]
            val s = ttmlTime(ttmlAttribute(tag, "begin") ?: continue) ?: continue
            val e = ttmlAttribute(tag, "end")?.let { ttmlTime(it) } ?: ttmlAttribute(tag, "dur")?.let { ttmlTime(it) }?.plus(s) ?: continue
            val x = g.groupValues[2].replace(Regex("\\s*\n\\s*"), " ").replace(Regex("<(?:\\w+:)?br\\s*/?>"), "\n")
            val c = tags(x, true)
            if (c.toString().isNotBlank()) out.add(TimedCues(s, e, listOf(Cue.Builder().setText(c).build())))
        }
        return out }

    private val NAMES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "nbsp" to "\u00a0", "quot" to "\"", "apos" to "'", "lrm" to "\u200e", "rlm" to "\u200f")
    /** Text with its marks for bold, italic, underlined and coloured. */
    private fun tags(s: String, vtt: Boolean): SpannableString { val b = StringBuilder(); val open = ArrayList<Triple<String, Any, Int>>(); val marks = ArrayList<Triple<Any, Int, Int>>(); var i = 0
        while (i < s.length) { val c = s[i]; if (c == '<') { val e = s.indexOf('>', i); if (e < 0) { b.append(s, i, s.length); break }; val x = s.substring(i + 1, e).trim(); i = e + 1; if (x.startsWith("/")) { val n = x.drop(1).trim().lowercase(); val k = open.indexOfLast { it.first == n }; if (k >= 0) open.removeAt(k).let { marks.add(Triple(it.second, it.third, b.length)) } } else { val n = x.takeWhile { it.isLetterOrDigit() }.lowercase(); when (n) { "br" -> b.append('\n'); "b" -> open.add(Triple(n, StyleSpan(1), b.length)); "i" -> open.add(Triple(n, StyleSpan(2), b.length)); "u" -> open.add(Triple(n, UnderlineSpan(), b.length)); "font" -> Regex("""color\s*=\s*["']?([^"'\s>]+)""", RegexOption.IGNORE_CASE).find(x)?.let { g -> try { open.add(Triple(n, ForegroundColorSpan(android.graphics.Color.parseColor(g.groupValues[1])), b.length)) } catch (_: IllegalArgumentException) {} } } }; continue }
            if (c == '&') { val e = s.indexOf(';', i); val n = if (e in i + 2..i + 9) s.substring(i + 1, e) else ""; val v = NAMES[n] ?: if (n.startsWith("#x")) n.drop(2).toIntOrNull(16)?.let { it.toChar().toString() } else if (n.startsWith("#")) n.drop(1).toIntOrNull()?.let { it.toChar().toString() } else null; if (v != null) { b.append(v); i = e + 1; continue } }
            b.append(c); i++ }
        for (o in open) marks.add(Triple(o.second, o.third, b.length)); val r = SpannableString(b.toString()); for (m in marks) if (m.third > m.second) r.setSpan(m.first, m.second, m.third, 33); return r }
}
