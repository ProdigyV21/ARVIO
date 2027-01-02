@file:Suppress("unused")
package java.text

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.Engine
import java.time.format.FormatStyle
import java.time.format.partsOf
import java.time.temporal.Fields
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import platform.Foundation.*

class ParseException(m: String, val errorOffset: Int) : Exception(m)
class ParsePosition(var index: Int) { var errorIndex = -1 }
abstract class Format { abstract fun format(o: Any?): String }

open class DateFormat internal constructor(pattern: String, internal val locale: Locale) : Format() {
    private val e = Engine(partsOf(pattern), locale, true)
    var timeZone: TimeZone = TimeZone.getDefault()
    var isLenient = true
    override fun format(o: Any?): String = when (o) { is Date -> format(o); is Number -> format(Date(o.toLong())); else -> throw IllegalArgumentException("Cannot format given Object as a Date") }
    open fun format(d: Date): String = StringBuilder().also { e.write(d.toInstant().atZone(timeZone.z).fields(), it) }.toString()
    open fun parse(s: String): Date? = ParsePosition(0).let { p -> parse(s, p) ?: throw ParseException("Unparseable date: \"$s\"", p.errorIndex) }
    fun parse(s: String, p: ParsePosition): Date? {
        val f = Fields(); val r = e.read(s, p.index, f)
        if (r < 0) { p.errorIndex = -1 - r; return null }
        return try {
            // SimpleDateFormat lets values run over (month 13 is January) unless told not to.
            val y = f.year ?: 1970; val m = f.month ?: 1; val d = f.day ?: 1; val h = f.hours() ?: 0
            val l = if (isLenient) LocalDateTime.of(LocalDate.of(y, 1, 1).plusMonths(m - 1L).plusDays(d - 1L), java.time.LocalTime.MIDNIGHT).plusSeconds(h * 3600L + (f.minute ?: 0) * 60L + (f.second ?: 0)).plusNanos((f.nano ?: 0).toLong())
            else LocalDateTime.of(LocalDate.of(y, m, d), java.time.LocalTime.of(h, f.minute ?: 0, f.second ?: 0, f.nano ?: 0))
            p.index = r
            Date((f.offset?.let { l.toInstant(it) } ?: l.atZone(f.zone ?: timeZone.z).toInstant()).toEpochMilli())
        } catch (e: DateTimeException) { p.errorIndex = p.index; null }
    }
    companion object {
        const val FULL = 0; const val LONG = 1; const val MEDIUM = 2; const val SHORT = 3; const val DEFAULT = 2
        private fun st(n: Int) = FormatStyle.entries[n]
        fun getDateInstance(s: Int = DEFAULT, l: Locale = Locale.getDefault()): DateFormat = SimpleDateFormat(DateTimeFormatter.pattern(st(s), null, l), l)
        fun getTimeInstance(s: Int = DEFAULT, l: Locale = Locale.getDefault()): DateFormat = SimpleDateFormat(DateTimeFormatter.pattern(null, st(s), l), l)
        fun getDateTimeInstance(d: Int = DEFAULT, t: Int = DEFAULT, l: Locale = Locale.getDefault()): DateFormat = SimpleDateFormat(DateTimeFormatter.pattern(st(d), st(t), l), l)
    }
}
open class SimpleDateFormat(private val pattern: String, l: Locale = Locale.getDefault()) : DateFormat(pattern, l) { fun toPattern() = pattern }

open class NumberFormat internal constructor(private val style: NSNumberFormatterStyle, private val l: Locale, private val whole: Boolean = false, private val pattern: String? = null) : Format() {
    var maximumFractionDigits = if (whole || style == NSNumberFormatterPercentStyle) 0 else if (style == NSNumberFormatterCurrencyStyle) 2 else 3
        set(v) { field = v; if (minimumFractionDigits > v) minimumFractionDigits = v; made = null }
    var minimumFractionDigits = if (style == NSNumberFormatterCurrencyStyle) 2 else 0
        set(v) { field = v; if (maximumFractionDigits < v) maximumFractionDigits = v; made = null }
    var minimumIntegerDigits = 1
        set(v) { field = v; made = null }
    var isGroupingUsed = true
        set(v) { field = v; made = null }
    var currency: java.util.Currency? = null
        set(v) { field = v; made = null }
    var roundingMode: java.math.RoundingMode = java.math.RoundingMode.HALF_EVEN
        set(v) { field = v; made = null }
    private var made: NSNumberFormatter? = null
    private fun f() = made ?: NSNumberFormatter().also { x ->
        x.locale = l.ns; x.numberStyle = style
        if (pattern != null) { x.positiveFormat = pattern; x.negativeFormat = "-$pattern"; x.roundingMode = NSNumberFormatterRoundHalfEven } else {
            x.maximumFractionDigits = maximumFractionDigits.toULong(); x.minimumFractionDigits = minimumFractionDigits.toULong(); x.minimumIntegerDigits = minimumIntegerDigits.toULong(); x.usesGroupingSeparator = isGroupingUsed
            x.roundingMode = when (roundingMode) { java.math.RoundingMode.HALF_UP -> NSNumberFormatterRoundHalfUp; java.math.RoundingMode.DOWN -> NSNumberFormatterRoundDown; java.math.RoundingMode.UP -> NSNumberFormatterRoundUp; java.math.RoundingMode.FLOOR -> NSNumberFormatterRoundFloor; java.math.RoundingMode.CEILING -> NSNumberFormatterRoundCeiling; else -> NSNumberFormatterRoundHalfEven }
            currency?.let { x.currencyCode = it.currencyCode }
        }
        made = x
    }
    override fun format(o: Any?): String = when (o) { is Long -> format(o); is Int -> format(o.toLong()); is Number -> format(o.toDouble()); else -> throw IllegalArgumentException("Cannot format given Object as a Number") }
    fun format(n: Long): String = f().stringFromNumber(NSNumber(longLong = n)) ?: n.toString()
    fun format(n: Int): String = format(n.toLong())
    fun format(n: Double): String = f().stringFromNumber(NSNumber(double = n)) ?: n.toString()
    fun parse(s: String): Number? = f().numberFromString(s)?.let { if (it.doubleValue == it.longLongValue.toDouble()) it.longLongValue else it.doubleValue } ?: throw ParseException("Unparseable number: \"$s\"", 0)
    companion object {
        fun getInstance(l: Locale = Locale.getDefault()) = NumberFormat(NSNumberFormatterDecimalStyle, l)
        fun getNumberInstance(l: Locale = Locale.getDefault()) = NumberFormat(NSNumberFormatterDecimalStyle, l)
        fun getIntegerInstance(l: Locale = Locale.getDefault()) = NumberFormat(NSNumberFormatterDecimalStyle, l, true)
        fun getPercentInstance(l: Locale = Locale.getDefault()) = NumberFormat(NSNumberFormatterPercentStyle, l)
        fun getCurrencyInstance(l: Locale = Locale.getDefault()) = NumberFormat(NSNumberFormatterCurrencyStyle, l)
    }
}
class DecimalFormatSymbols(val locale: Locale = Locale.getDefault()) { companion object { fun getInstance(l: Locale = Locale.getDefault()) = DecimalFormatSymbols(l) } }
class DecimalFormat(pattern: String, s: DecimalFormatSymbols = DecimalFormatSymbols()) : NumberFormat(NSNumberFormatterDecimalStyle, s.locale, false, pattern)

object Normalizer {
    enum class Form { NFD, NFC, NFKD, NFKC }
    fun normalize(s: CharSequence, f: Form): String {
        val t = s.toString()
        if (t.all { it < '\u0080' }) return t
        val n = t as NSString
        return when (f) { Form.NFD -> n.decomposedStringWithCanonicalMapping; Form.NFC -> n.precomposedStringWithCanonicalMapping; Form.NFKD -> n.decomposedStringWithCompatibilityMapping; Form.NFKC -> n.precomposedStringWithCompatibilityMapping }
    }
    fun isNormalized(s: CharSequence, f: Form) = normalize(s, f) == s.toString()
}
class Collator private constructor(private val l: Locale) : Comparator<Any?> {
    var strength = TERTIARY
    var decomposition = 0
    override fun compare(a: Any?, b: Any?): Int { val x = a.toString() as NSString; val y = b.toString(); return x.compare(y, options = if (strength == PRIMARY) NSCaseInsensitiveSearch or NSDiacriticInsensitiveSearch else if (strength == SECONDARY) NSCaseInsensitiveSearch else 0uL, range = NSMakeRange(0u, x.length), locale = l.ns).toInt() }
    companion object { const val PRIMARY = 0; const val SECONDARY = 1; const val TERTIARY = 2; fun getInstance(l: Locale = Locale.getDefault()) = Collator(l) }
}
class BreakIterator private constructor(private val l: Locale, private val kind: NSStringEnumerationOptions) {
    private var b = intArrayOf(0); private var i = 0
    fun setText(s: String) { val r = ArrayList<Int>(); r.add(0); val n = s as NSString; n.enumerateSubstringsInRange(NSMakeRange(0u, n.length), kind) { _, _, e, _ -> e.useContents2 { r.add(it) } }; if (r.last() != s.length) r.add(s.length); b = r.distinct().toIntArray(); i = 0 }
    fun first(): Int { i = 0; return b[0] }
    fun last(): Int { i = b.size - 1; return b[i] }
    fun next(): Int = if (i + 1 < b.size) b[++i] else DONE
    fun previous(): Int = if (i > 0) b[--i] else DONE
    fun current() = b[i]
    fun following(o: Int): Int { i = b.indexOfFirst { it > o }; if (i < 0) { i = b.size - 1; return DONE }; return b[i] }
    fun preceding(o: Int): Int { i = b.indexOfLast { it < o }; if (i < 0) { i = 0; return DONE }; return b[i] }
    companion object { const val DONE = -1; fun getWordInstance(l: Locale = Locale.getDefault()) = BreakIterator(l, NSStringEnumerationByWords); fun getCharacterInstance(l: Locale = Locale.getDefault()) = BreakIterator(l, NSStringEnumerationByComposedCharacterSequences); fun getSentenceInstance(l: Locale = Locale.getDefault()) = BreakIterator(l, NSStringEnumerationBySentences); fun getLineInstance(l: Locale = Locale.getDefault()) = BreakIterator(l, NSStringEnumerationByWords) }
}
private fun kotlinx.cinterop.CValue<NSRange>.useContents2(f: (Int) -> Unit) = NSMaxRange(this).let { f(it.toInt()) }
