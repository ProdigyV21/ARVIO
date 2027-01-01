@file:Suppress("unused")
package java.time.format

import java.time.*
import java.time.temporal.Fields
import java.time.temporal.TemporalAccessor
import java.util.Locale
import platform.Foundation.*

open class DateTimeParseException(message: String, data: CharSequence, val errorIndex: Int, cause: Throwable? = null) : DateTimeException(message, cause) { val parsedString = data.toString() }
enum class TextStyle { FULL, FULL_STANDALONE, SHORT, SHORT_STANDALONE, NARROW, NARROW_STANDALONE }
enum class FormatStyle { FULL, LONG, MEDIUM, SHORT }

/** Names of days and months in one language. */
internal class Names private constructor(l: Locale) {
    private val f = NSDateFormatter().also { it.locale = l.ns; it.calendar = NSCalendar(NSCalendarIdentifierGregorian) }
    private fun a(x: List<*>?) = x.orEmpty().map { it.toString() }
    val months = a(f.monthSymbols); val monthsShort = a(f.shortMonthSymbols); val monthsAlone = a(f.standaloneMonthSymbols); val monthsShortAlone = a(f.shortStandaloneMonthSymbols); val monthsNarrow = a(f.veryShortStandaloneMonthSymbols)
    val days = a(f.weekdaySymbols); val daysShort = a(f.shortWeekdaySymbols); val daysAlone = a(f.standaloneWeekdaySymbols); val daysShortAlone = a(f.shortStandaloneWeekdaySymbols); val daysNarrow = a(f.veryShortStandaloneWeekdaySymbols)
    val am: String = f.AMSymbol; val pm: String = f.PMSymbol
    fun day(d: DayOfWeek, s: TextStyle) = when (s) { TextStyle.FULL -> days; TextStyle.FULL_STANDALONE -> daysAlone; TextStyle.SHORT -> daysShort; TextStyle.SHORT_STANDALONE -> daysShortAlone; else -> daysNarrow }[d.value % 7]
    fun month(m: Month, s: TextStyle) = when (s) { TextStyle.FULL -> months; TextStyle.FULL_STANDALONE -> monthsAlone; TextStyle.SHORT -> monthsShort; TextStyle.SHORT_STANDALONE -> monthsShortAlone; else -> monthsNarrow }[m.ordinal]
    companion object { private val all = java.util.concurrent.ConcurrentHashMap<String, Names>(); fun of(l: Locale): Names = all.getOrPut(l.toLanguageTag()) { Names(l) } }
}

internal sealed class Part {
    class Lit(val s: String) : Part()
    class Let(val c: Char, val n: Int, val next: Boolean) : Part()
    class Opt(val p: List<Part>) : Part()
    class Iso(val kind: Int) : Part()
}
internal fun partsOf(p: String): List<Part> {
    var i = 0
    fun read(nested: Boolean): List<Part> {
        val out = ArrayList<Part>()
        while (i < p.length) {
            val c = p[i]
            when {
                c == '\'' -> { val b = StringBuilder(); i++; if (i < p.length && p[i] == '\'') { b.append('\''); i++ } else { while (i < p.length) { if (p[i] == '\'') { if (i + 1 < p.length && p[i + 1] == '\'') { b.append('\''); i += 2; continue }; break }; b.append(p[i++]) }; if (i >= p.length) throw IllegalArgumentException("Pattern ends with an incomplete string literal: $p"); i++ }; out.add(Part.Lit(b.toString())) }
                c == '[' -> { i++; out.add(Part.Opt(read(true))) }
                c == ']' -> { i++; if (nested) return out; throw IllegalArgumentException("Pattern invalid as it contains ] without previous [") }
                c in 'a'..'z' || c in 'A'..'Z' -> { var n = 1; while (i + n < p.length && p[i + n] == c) n++; i += n; out.add(Part.Let(c, n, i < p.length && (p[i] in 'a'..'z' || p[i] in 'A'..'Z'))) }
                else -> { out.add(Part.Lit(c.toString())); i++ }
            }
        }
        return out
    }
    return read(false)
}

/** Writes and reads dates by pattern; java.text.SimpleDateFormat uses it too. */
internal class Engine(val parts: List<Part>, val locale: Locale, val lenient: Boolean) {
    private val names by lazy { Names.of(locale) }
    private fun pad(v: Int, n: Int) = if (v < 0) "-" + (-v).toString().padStart(n, '0') else v.toString().padStart(n, '0')
    private fun off(o: ZoneOffset, n: Int, z: Boolean, colon: Boolean): String { if (z && o.totalSeconds == 0) return "Z"; val a = kotlin.math.abs(o.totalSeconds); val h = pad(a / 3600, 2); val m = pad(a / 60 % 60, 2); return (if (o.totalSeconds < 0) "-" else "+") + h + if (n == 1 && a / 60 % 60 == 0) "" else (if (colon) ":" else "") + m }
    fun write(f: Fields, o: StringBuilder, ps: List<Part> = parts) {
        fun no(c: Char): Nothing = throw DateTimeException("Unsupported field: $c")
        for (p in ps) when (p) {
            is Part.Lit -> o.append(p.s)
            is Part.Opt -> { val b = StringBuilder(); try { write(f, b, p.p); o.append(b) } catch (_: DateTimeException) {} }
            is Part.Iso -> when (p.kind) {
                0 -> o.append(f.date(f)); 1 -> { val t = f.time(f); o.append(pad(t.hour, 2)).append(':').append(pad(t.minute, 2)).append(':').append(pad(t.second, 2)); if (t.nano > 0) o.append('.').append(t.nano.toString().padStart(9, '0').trimEnd('0')) }
                2 -> o.append(f.offset ?: no('X')); 3 -> f.zone?.let { if (it !is ZoneOffset) o.append("[$it]") }
                4 -> o.append(f.instant ?: throw DateTimeException("Unsupported field: InstantSeconds"))
            }
            is Part.Let -> when (p.c) {
                'y', 'u' -> { val y = f.year ?: no('y'); if (p.n == 2) o.append(pad(y.mod(100), 2)) else o.append(pad(y, p.n)) }
                'M', 'L' -> { val m = f.month ?: no('M'); if (p.n < 3) o.append(pad(m, p.n)) else o.append(names.month(Month.of(m), style(p))) }
                'd' -> o.append(pad(f.day ?: no('d'), p.n))
                'D' -> o.append(pad(f.dateOrNull()?.dayOfYear ?: no('D'), p.n))
                'E', 'e', 'c' -> { val d = f.dow ?: f.dateOrNull()?.dayOfWeek?.value ?: no('E'); if (p.c == 'E' || p.n >= 3) o.append(names.day(DayOfWeek.of(d), style(p))) else o.append(d) }
                'a' -> o.append(if ((f.hours() ?: no('a')) < 12) names.am else names.pm)
                'H' -> o.append(pad(f.hours() ?: no('H'), p.n)); 'k' -> o.append(pad((f.hours() ?: no('k')).let { if (it == 0) 24 else it }, p.n))
                'h' -> o.append(pad((f.hours() ?: no('h')).let { if (it % 12 == 0) 12 else it % 12 }, p.n)); 'K' -> o.append(pad((f.hours() ?: no('K')) % 12, p.n))
                'm' -> o.append(pad(f.minute ?: no('m'), p.n)); 's' -> o.append(pad(f.second ?: no('s'), p.n))
                'S' -> o.append(if (lenient) pad((f.nano ?: 0) / 1_000_000, p.n) else (f.nano ?: no('S')).toString().padStart(9, '0').take(p.n)); 'n' -> o.append(pad(f.nano ?: no('n'), p.n))
                'X' -> o.append(off(f.offset ?: no('X'), p.n, true, p.n == 3 || p.n == 5)); 'x' -> o.append(off(f.offset ?: no('x'), p.n, false, p.n == 3 || p.n == 5))
                'Z' -> o.append(if (p.n == 4 && !lenient) "GMT" + off(f.offset ?: no('Z'), 4, false, true) else off(f.offset ?: no('Z'), 2, p.n == 5, p.n == 5))
                'O' -> o.append("GMT").append((f.offset ?: no('O')).let { if (it.totalSeconds == 0) "" else off(it, 1, false, true) })
                'V' -> o.append((f.zone ?: f.offset ?: no('V')).id)
                'z', 'v' -> o.append((f.zone ?: f.offset ?: no('z')).let { z -> if (z is ZoneOffset) z.id else z.ns.localizedName(if (p.n == 4) NSTimeZoneNameStyle.NSTimeZoneNameStyleStandard else NSTimeZoneNameStyle.NSTimeZoneNameStyleShortStandard, locale.ns) ?: z.id })
                'G' -> o.append("AD")
                else -> throw IllegalArgumentException("Unknown pattern letter: ${p.c}")
            }
        }
    }
    private fun style(p: Part.Let): TextStyle { val alone = p.c == 'L' || p.c == 'c'; return when (p.n) { 4 -> if (alone) TextStyle.FULL_STANDALONE else TextStyle.FULL; 5 -> TextStyle.NARROW; else -> if (alone) TextStyle.SHORT_STANDALONE else TextStyle.SHORT } }
    /** Returns where reading stopped, or -1 - index of the fault. */
    fun read(s: CharSequence, from: Int, f: Fields, ps: List<Part> = parts): Int {
        var i = from
        fun num(min: Int, max: Int): Int? { var v = 0L; var n = 0; while (n < max && i < s.length && s[i].isDigit()) { v = v * 10 + s[i].digitToInt(); i++; n++ }; return if (n < min || v > Int.MAX_VALUE) null else v.toInt() }
        fun pick(vararg l: List<String>): Int? { var best = -1; var at = 0; for (x in l) for ((k, t) in x.withIndex()) for (v in listOf(t, t.removeSuffix("."))) if (v.length > best && v.isNotEmpty() && s.startsWithAt(i, v)) { best = v.length; at = k }; return if (best < 0) null else { i += best; at } }
        fun offset(z: Boolean): ZoneOffset? {
            if (i < s.length && z && s[i] == 'Z') { i++; return ZoneOffset.UTC }
            if (i >= s.length || s[i] !in "+-") return null
            val neg = s[i++] == '-'; val h = num(2, 2) ?: return null; var m = 0
            if (i + 2 < s.length && s[i] == ':' && s[i + 1].isDigit()) i++
            if (i + 1 < s.length && s[i].isDigit() && s[i + 1].isDigit()) m = num(2, 2)!!
            val t = h * 3600 + m * 60; return if (t > 64800) null else ZoneOffset.ofTotalSeconds(if (neg) -t else t)
        }
        for (p in ps) {
            val at = i
            val good: Boolean = when (p) {
                is Part.Lit -> if (s.startsWithAt(i, p.s)) { i += p.s.length; true } else if (lenient && p.s == " ") { while (i < s.length && s[i].isWhitespace()) i++; i > at } else false
                is Part.Opt -> { val g = Fields(); g.take(f); val r = read(s, i, g, p.p); if (r >= 0) { f.take(g); i = r }; true }
                is Part.Iso -> try { val r = Iso2(s, i); when (p.kind) { 0 -> r.date().fill(f); 1 -> r.time().fill(f); 2 -> f.offset = r.offset(); 3 -> if (i < s.length && s[i] == '[') { val e = s.indexOf(']', i); f.zone = ZoneId.of(s.substring(i + 1, e)); r.i = e + 1 }; 4 -> { val l = r.dateTime(); f.instant = l.toInstant(r.offset()) } }; i = r.i; true } catch (e: DateTimeException) { false }
                is Part.Let -> when (p.c) {
                    'y', 'u' -> { val neg = i < s.length && s[i] == '-' && !lenient; if (neg) i++; val a = i; val v = num(if (p.n == 2 || lenient) minOf(p.n, 1) else p.n, if (p.next || p.n == 2 && !lenient) p.n else 9); if (v != null) f.year = if (p.n == 2 && i - a == 2) (if (lenient) (LocalDate.now().year - 80).let { b -> val x = b - b.mod(100) + v; if (x < b) x + 100 else x } else 2000 + v) else if (neg) -v else v; v != null }
                    'M', 'L' -> if (p.n < 3) num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.month = it; it != null } else pick(names.months, names.monthsAlone, names.monthsShort, names.monthsShortAlone).let { if (it != null) f.month = it + 1; it != null }
                    'd' -> num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.day = it; it != null }
                    'D' -> num(1, 3).let { if (it != null) f.doy = it; it != null }
                    'E', 'c', 'e' -> pick(names.days, names.daysAlone, names.daysShort, names.daysShortAlone).let { if (it != null) f.dow = if (it == 0) 7 else it; it != null }
                    'a' -> pick(listOf(names.am, names.pm), listOf("AM", "PM")).let { if (it != null) f.pm = it == 1; it != null }
                    'H', 'k' -> num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.hour = if (p.c == 'k' && it == 24) 0 else it; it != null && (it < 24 || (p.c == 'k' && it == 24) || lenient) }
                    'h', 'K' -> num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.hour12 = it; it != null && it <= 12 }
                    'm' -> num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.minute = it; it != null }
                    's' -> num(if (lenient) 1 else p.n, if (p.next) p.n else 2).let { if (it != null) f.second = it; it != null }
                    'S' -> { val a = i; val v = num(if (lenient) 1 else p.n, if (lenient) 9 else p.n); if (v != null) { if (lenient) f.nano = (v.toLong() * 1_000_000).coerceAtMost(999_999_999).toInt() else { var x = v; repeat(9 - (i - a)) { x *= 10 }; f.nano = x } }; v != null }
                    'n' -> num(1, 9).let { if (it != null) f.nano = it; it != null }
                    'X', 'x' -> offset(p.c == 'X').let { if (it != null) f.offset = it; it != null }
                    'Z', 'z', 'v', 'O', 'V' -> {
                        var o = offset(p.c != 'Z' || p.n == 5 || lenient)
                        if (o == null && p.c != 'Z' || o == null && lenient) { val a = i; while (i < s.length && (s[i].isLetterOrDigit() || s[i] in "/_")) i++; val w = s.substring(a, i); if (w in setOf("GMT", "UTC", "UT", "Z")) o = offset(false) ?: ZoneOffset.UTC else { val z = ABBR[w]?.let { NSTimeZone.timeZoneWithName(it)?.let { _ -> ZoneId.of(it) } } ?: try { ZoneId.of(w) } catch (e: DateTimeException) { null }; if (z != null) f.zone = z else i = a } }
                        if (o != null) f.offset = o; o != null || i > at
                    }
                    'G' -> { i = minOf(s.length, i + 2); true }
                    else -> throw IllegalArgumentException("Unknown pattern letter: ${p.c}")
                }
            }
            if (!good) return -1 - at
        }
        return i
    }
    private fun CharSequence.startsWithAt(i: Int, p: String) = i + p.length <= length && regionMatches(i, p, 0, p.length, ignoreCase = true)
    companion object { val ABBR = mapOf("EST" to "America/New_York", "EDT" to "America/New_York", "CST" to "America/Chicago", "CDT" to "America/Chicago", "MST" to "America/Denver", "MDT" to "America/Denver", "PST" to "America/Los_Angeles", "PDT" to "America/Los_Angeles", "CET" to "Europe/Paris", "CEST" to "Europe/Paris", "BST" to "Europe/London", "EET" to "Europe/Athens", "EEST" to "Europe/Athens", "MSK" to "Europe/Moscow", "JST" to "Asia/Tokyo", "IST" to "Asia/Kolkata", "WET" to "Europe/Lisbon") }
}
private fun Fields.take(o: Fields) { year = o.year; month = o.month; day = o.day; doy = o.doy; dow = o.dow; hour = o.hour; hour12 = o.hour12; pm = o.pm; minute = o.minute; second = o.second; nano = o.nano; offset = o.offset; zone = o.zone; instant = o.instant }
private fun Iso2(s: CharSequence, at: Int) = java.time.Iso(s).also { it.i = at }

class DateTimeFormatter internal constructor(private val e: Engine, val zone: ZoneId? = null) {
    val locale: Locale get() = e.locale
    fun withLocale(l: Locale) = DateTimeFormatter(Engine(e.parts, l, false), zone)
    fun withZone(z: ZoneId?) = DateTimeFormatter(e, z)
    internal fun parts() = e.parts
    fun format(t: TemporalAccessor): String {
        val f = t.fields(); val i = f.instant
        val z = zone
        val g = if (z != null && (i != null || (f.offset != null && f.year != null))) (i ?: Instant.from(t)).atZone(z).fields().also { it.instant = i } else f
        return StringBuilder().also { e.write(g, it) }.toString()
    }
    fun parse(s: CharSequence): TemporalAccessor {
        val f = Fields(); val r = e.read(s, 0, f)
        if (r < 0) throw DateTimeParseException("Text '$s' could not be parsed at index ${-1 - r}", s, -1 - r)
        if (r < s.length) throw DateTimeParseException("Text '$s' could not be parsed, unparsed text found at index $r", s, r)
        if (f.zone == null && f.offset == null) f.zone = zone
        return object : TemporalAccessor { override fun fill(f: Fields) {}; override fun fields() = f; override fun toString() = s.toString() }
    }
    fun <T> parse(s: CharSequence, q: (TemporalAccessor) -> T): T { val p = parse(s); return try { q(p) } catch (e: DateTimeParseException) { throw e } catch (e: DateTimeException) { throw DateTimeParseException("Text '$s' could not be parsed: ${e.message}", s, 0, e) } }
    companion object {
        private fun iso(vararg p: Part) = DateTimeFormatter(Engine(p.toList(), Locale.US, false))
        private val D = Part.Iso(0); private val T = Part.Iso(1); private val O = Part.Iso(2); private val Z = Part.Iso(3); private val TT = Part.Lit("T")
        val ISO_LOCAL_DATE = iso(D)
        val ISO_DATE = iso(D, Part.Opt(listOf(O)))
        val ISO_LOCAL_TIME = iso(T)
        val ISO_TIME = iso(T, Part.Opt(listOf(O)))
        val ISO_LOCAL_DATE_TIME = iso(D, TT, T)
        val ISO_OFFSET_DATE_TIME = iso(D, TT, T, O)
        val ISO_ZONED_DATE_TIME = iso(D, TT, T, O, Z)
        val ISO_DATE_TIME = iso(D, TT, T, Part.Opt(listOf(O, Z)))
        val ISO_INSTANT = iso(Part.Iso(4))
        val BASIC_ISO_DATE = ofPattern("yyyyMMdd", Locale.US)
        val RFC_1123_DATE_TIME = ofPattern("[EEE, ]d MMM yyyy HH:mm[:ss] z", Locale.US)
        fun ofPattern(p: String) = ofPattern(p, Locale.getDefault())
        fun ofPattern(p: String, l: Locale) = DateTimeFormatter(Engine(partsOf(p), l, false))
        private fun st(s: FormatStyle?) = when (s) { null -> NSDateFormatterNoStyle; FormatStyle.FULL -> NSDateFormatterFullStyle; FormatStyle.LONG -> NSDateFormatterLongStyle; FormatStyle.MEDIUM -> NSDateFormatterMediumStyle; else -> NSDateFormatterShortStyle }
        internal fun pattern(d: FormatStyle?, t: FormatStyle?, l: Locale): String = NSDateFormatter().let { it.locale = l.ns; it.dateStyle = st(d); it.timeStyle = st(t); it.dateFormat.orEmpty() }
        private fun localized(d: FormatStyle?, t: FormatStyle?, l: Locale): DateTimeFormatter = ofPattern(pattern(d, t, l), l)
        fun ofLocalizedDate(s: FormatStyle) = Localized(s, null)
        fun ofLocalizedTime(s: FormatStyle) = Localized(null, s)
        fun ofLocalizedDateTime(d: FormatStyle, t: FormatStyle = d) = Localized(d, t)
        class Localized internal constructor(private val d: FormatStyle?, private val t: FormatStyle?) { fun withLocale(l: Locale) = localized(d, t, l); fun format(x: TemporalAccessor) = withLocale(Locale.getDefault()).format(x); fun withZone(z: ZoneId) = withLocale(Locale.getDefault()).withZone(z) }
    }
}
class DateTimeFormatterBuilder {
    private var p = ArrayList<Part>()
    private val outer = ArrayList<ArrayList<Part>>()
    fun optionalStart() = apply { outer.add(p); p = ArrayList() }
    fun optionalEnd() = apply { val o = Part.Opt(p.toList()); p = outer.removeAt(outer.size - 1); p.add(o) }
    fun appendPattern(s: String) = apply { p.addAll(partsOf(s)) }
    fun appendLiteral(c: Char) = apply { p.add(Part.Lit(c.toString())) }
    fun appendLiteral(s: String) = apply { p.add(Part.Lit(s)) }
    fun append(f: DateTimeFormatter) = apply { p.addAll(f.parts()) }
    fun appendOptional(f: DateTimeFormatter) = apply { p.add(Part.Opt(f.parts())) }
    fun parseCaseInsensitive() = this
    fun parseLenient() = this
    fun toFormatter() = toFormatter(Locale.getDefault())
    fun toFormatter(l: Locale): DateTimeFormatter { while (outer.isNotEmpty()) optionalEnd(); return of(l) }
    private fun of(l: Locale) = DateTimeFormatter(Engine(p.toList(), l, false))
}
