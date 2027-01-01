@file:Suppress("unused", "FunctionName", "INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package kotlin.text
import arvio.compat.text.Regex
import arvio.compat.text.replace

import java.nio.charset.Charset
import java.util.Locale

object Charsets {
    val UTF_8 = Charset.UTF8
    val US_ASCII = Charset.ASCII
    val ISO_8859_1 = Charset.LATIN1
    val UTF_16 = Charset.UTF16
    val UTF_16BE = Charset.UTF16BE
    val UTF_16LE = Charset.UTF16LE
}
fun charset(name: String): Charset = Charset.forName(name)
fun String.toByteArray(charset: Charset = Charsets.UTF_8): ByteArray = charset.encodeString(this)
fun String(bytes: ByteArray, charset: Charset = Charsets.UTF_8): String = charset.decodeBytes(bytes, 0, bytes.size)
fun String(bytes: ByteArray, offset: Int, length: Int, charset: Charset = Charsets.UTF_8): String = charset.decodeBytes(bytes, offset, length)
fun String(chars: CharArray): String = chars.concatToString()
fun String(chars: CharArray, offset: Int, length: Int): String = chars.concatToString(offset, offset + length)
fun String(codePoints: IntArray, offset: Int, length: Int): String = buildString { for (i in offset until offset + length) appendCodePoint(codePoints[i]) }
fun String(b: StringBuilder): String = b.toString()
/** What String(...) in the app's code is turned into; Kotlin marks the plain name as gone. */
fun jString(): String = ""
fun jString(s: String): String = s
fun jString(chars: CharArray): String = chars.concatToString()
fun jString(chars: CharArray, offset: Int, length: Int): String = chars.concatToString(offset, offset + length)
fun jString(bytes: ByteArray, charset: Charset = Charsets.UTF_8): String = charset.decodeBytes(bytes, 0, bytes.size)
fun jString(bytes: ByteArray, offset: Int, length: Int, charset: Charset = Charsets.UTF_8): String = charset.decodeBytes(bytes, offset, length)
fun jString(codePoints: IntArray, offset: Int, length: Int): String = buildString { for (i in offset until offset + length) appendCodePoint(codePoints[i]) }
fun jString(b: StringBuilder): String = b.toString()
fun ByteArray.toString(charset: Charset): String = charset.decodeBytes(this, 0, size)

fun String.format(vararg args: Any?): String = java.util.Formatter.format(Locale.getDefault(), this, args)
fun String.format(locale: Locale?, vararg args: Any?): String = java.util.Formatter.format(locale ?: Locale.ROOT, this, args)
fun String.Companion.format(format: String, vararg args: Any?): String = java.util.Formatter.format(Locale.getDefault(), format, args)
fun String.Companion.format(locale: Locale?, format: String, vararg args: Any?): String = java.util.Formatter.format(locale ?: Locale.ROOT, format, args)
fun String.Companion.valueOf(v: Any?): String = v.toString()

fun String.lowercase(locale: Locale): String = if (locale.isPlainCase) lowercase() else locale.lower(this)
fun String.uppercase(locale: Locale): String = if (locale.isPlainCase) uppercase() else locale.upper(this)
fun Char.lowercase(locale: Locale): String = toString().lowercase(locale)
fun Char.uppercase(locale: Locale): String = toString().uppercase(locale)
fun Char.titlecase(locale: Locale): String = titlecase()
fun String.toLowerCase(locale: Locale = Locale.getDefault()): String = lowercase(locale)
fun String.toUpperCase(locale: Locale = Locale.getDefault()): String = uppercase(locale)
fun String.capitalize(locale: Locale): String = replaceFirstChar { it.titlecase(locale) }
fun String.compareToIgnoreCase(o: String): Int = compareTo(o, ignoreCase = true)
fun String.equalsIgnoreCase(o: String?): Boolean = equals(o, ignoreCase = true)

fun String.codePointAt(i: Int): Int { val h = this[i]; return if (h.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) java.lang.Character.toCodePoint(h, this[i + 1]) else h.code }
fun String.codePointBefore(i: Int): Int { val l = this[i - 1]; return if (l.isLowSurrogate() && i >= 2 && this[i - 2].isHighSurrogate()) java.lang.Character.toCodePoint(this[i - 2], l) else l.code }
fun String.codePointCount(s: Int, e: Int): Int { var n = 0; var i = s; while (i < e) { i += java.lang.Character.charCount(codePointAt(i)); n++ }; return n }
fun String.offsetByCodePoints(index: Int, n: Int): Int { var i = index; if (n >= 0) repeat(n) { i += java.lang.Character.charCount(codePointAt(i)) } else repeat(-n) { i -= java.lang.Character.charCount(codePointBefore(i)) }; return i }
fun CharSequence.codePoints(): java.util.stream.IntStream { val s = toString(); val l = ArrayList<Int>(); var i = 0; while (i < s.length) { val c = s.codePointAt(i); l.add(c); i += java.lang.Character.charCount(c) }; return java.util.stream.IntStream(l) }
fun CharSequence.chars(): java.util.stream.IntStream = java.util.stream.IntStream(map { it.code })
fun StringBuilder.appendCodePoint(cp: Int): StringBuilder { append(java.lang.Character.toChars(cp).concatToString()); return this }
fun StringBuilder.append(s: CharSequence, a: Int, b: Int): StringBuilder = appendRange(s, a, b)
fun StringBuilder.append(c: CharArray, off: Int, n: Int): StringBuilder = appendRange(c, off, off + n)
fun StringBuilder.delete(a: Int, b: Int): StringBuilder = deleteRange(a, minOf(b, length))
fun StringBuilder.deleteCharAt(i: Int): StringBuilder = deleteAt(i)
fun StringBuilder.replace(a: Int, b: Int, s: String): StringBuilder = setRange(a, minOf(b, length), s)
fun StringBuilder.jSetCharAt(i: Int, c: Char) { set(i, c) }
fun StringBuilder.setCharAt(i: Int, c: Char) { set(i, c) }
fun String.toPattern(flags: Int = 0): java.util.regex.Pattern = java.util.regex.Pattern.compile(this, flags)
fun Regex.toPattern(): java.util.regex.Pattern = java.util.regex.Pattern.compile(pattern)
fun String.getChars(a: Int, b: Int, d: CharArray, at: Int) { toCharArray(d, at, a, b) }
fun String.toCharArrayJvm(): CharArray = toCharArray()
fun Int.toBigDecimal(): java.math.BigDecimal = java.math.BigDecimal(this)
fun Long.toBigDecimal(): java.math.BigDecimal = java.math.BigDecimal(toString())
fun Double.toBigDecimal(): java.math.BigDecimal = java.math.BigDecimal(this)
fun String.toBigDecimal(): java.math.BigDecimal = java.math.BigDecimal(this)
fun String.toBigDecimalOrNull(): java.math.BigDecimal? = toDoubleOrNull()?.let { java.math.BigDecimal(this) }
fun String.toBigInteger(radix: Int = 10): java.math.BigInteger = java.math.BigInteger(this, radix)
fun String.intern(): String = this
val CASE_INSENSITIVE_ORDER_JVM: Comparator<String> = Comparator { a, b -> a.compareTo(b, ignoreCase = true) }
val String.Companion.CASE_INSENSITIVE_ORDER: Comparator<String> get() = CASE_INSENSITIVE_ORDER_JVM
