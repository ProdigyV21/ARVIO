@file:Suppress("unused")
package java.nio.charset

import kotlinx.cinterop.*
import platform.Foundation.*

open class UnsupportedCharsetException(name: String) : IllegalArgumentException(name)
open class IllegalCharsetNameException(name: String) : IllegalArgumentException(name)
open class CharacterCodingException : java.io.IOException("Input is not in this character set")
enum class CodingErrorAction { REPORT, REPLACE, IGNORE }

open class Charset internal constructor(private val label: String, private val ns: ULong) {
    fun name(): String = label
    fun displayName(): String = label
    override fun toString() = label
    override fun equals(other: Any?) = other is Charset && other.label == label
    override fun hashCode() = label.hashCode()

    internal fun encode(s: String): ByteArray = encodeString(s)
    fun encodeString(s: String): ByteArray = when (label) {
        "UTF-8" -> s.encodeToByteArray()
        "US-ASCII" -> ByteArray(s.length) { val c = s[it].code; if (c < 128) c.toByte() else '?'.code.toByte() }
        "ISO-8859-1" -> ByteArray(s.length) { val c = s[it].code; if (c < 256) c.toByte() else '?'.code.toByte() }
        "UTF-16BE", "UTF-16" -> { val bom = label == "UTF-16"; val o = if (bom) 2 else 0; ByteArray(s.length * 2 + o).also { b -> if (bom) { b[0] = -2; b[1] = -1 }; for (i in s.indices) { b[o + i * 2] = (s[i].code shr 8).toByte(); b[o + i * 2 + 1] = s[i].code.toByte() } } }
        "UTF-16LE" -> ByteArray(s.length * 2).also { b -> for (i in s.indices) { b[i * 2 + 1] = (s[i].code shr 8).toByte(); b[i * 2] = s[i].code.toByte() } }
        else -> (s as NSString).dataUsingEncoding(ns, true)?.toBytes() ?: s.encodeToByteArray()
    }
    fun decodeBytes(b: ByteArray, off: Int, len: Int, strict: Boolean = false): String = when (label) {
        "UTF-8" -> try { b.decodeToString(off, off + len, strict) } catch (e: kotlin.text.CharacterCodingException) { throw CharacterCodingException() }
        "US-ASCII" -> CharArray(len) { val c = b[off + it].toInt(); if (c >= 0) c.toChar() else '\uFFFD' }.concatToString()
        "ISO-8859-1" -> CharArray(len) { (b[off + it].toInt() and 0xff).toChar() }.concatToString()
        "UTF-16LE" -> utf16(b, off, len, false)
        "UTF-16BE" -> utf16(b, off, len, true)
        "UTF-16" -> if (len >= 2 && b[off] == (-1).toByte() && b[off + 1] == (-2).toByte()) utf16(b, off + 2, len - 2, false) else if (len >= 2 && b[off] == (-2).toByte() && b[off + 1] == (-1).toByte()) utf16(b, off + 2, len - 2, true) else utf16(b, off, len, true)
        else -> if (len == 0) "" else b.usePinned { p ->
            (NSString.create(data = NSData.create(bytes = p.addressOf(off), length = len.toULong()), encoding = ns) as String?)
        } ?: CharArray(len) { (b[off + it].toInt() and 0xff).toChar() }.concatToString()
    }
    private fun utf16(b: ByteArray, off: Int, len: Int, big: Boolean) = CharArray(len / 2) { val x = b[off + it * 2].toInt() and 0xff; val y = b[off + it * 2 + 1].toInt() and 0xff; (if (big) x shl 8 or y else y shl 8 or x).toChar() }.concatToString()
    fun encode(s: java.nio.CharBuffer): java.nio.ByteBuffer = java.nio.ByteBuffer.wrap(encodeString(s.toString()))
    fun decode(b: java.nio.ByteBuffer): java.nio.CharBuffer { val a = ByteArray(b.remaining()); b.get(a); return java.nio.CharBuffer(decodeBytes(a, 0, a.size)) }
    fun newDecoder() = CharsetDecoder(this)

    companion object {
        val UTF8 = Charset("UTF-8", NSUTF8StringEncoding)
        val ASCII = Charset("US-ASCII", NSASCIIStringEncoding)
        val LATIN1 = Charset("ISO-8859-1", NSISOLatin1StringEncoding)
        val UTF16 = Charset("UTF-16", NSUTF16StringEncoding)
        val UTF16BE = Charset("UTF-16BE", NSUTF16BigEndianStringEncoding)
        val UTF16LE = Charset("UTF-16LE", NSUTF16LittleEndianStringEncoding)
        fun defaultCharset() = UTF8
        fun isSupported(name: String) = try { forName(name); true } catch (e: IllegalArgumentException) { false }
        fun forName(name: String): Charset = when (val n = name.trim().uppercase()) {
            "UTF-8", "UTF8" -> UTF8
            "US-ASCII", "ASCII" -> ASCII
            "ISO-8859-1", "ISO8859-1", "LATIN1" -> LATIN1
            "UTF-16" -> UTF16
            "UTF-16BE" -> UTF16BE
            "UTF-16LE" -> UTF16LE
            "WINDOWS-1252", "CP1252" -> Charset("windows-1252", NSWindowsCP1252StringEncoding)
            "WINDOWS-1251", "CP1251" -> Charset("windows-1251", NSWindowsCP1251StringEncoding)
            "WINDOWS-1250", "CP1250" -> Charset("windows-1250", NSWindowsCP1250StringEncoding)
            "WINDOWS-1253", "CP1253" -> Charset("windows-1253", NSWindowsCP1253StringEncoding)
            "WINDOWS-1254", "CP1254" -> Charset("windows-1254", NSWindowsCP1254StringEncoding)
            "ISO-8859-2" -> Charset("ISO-8859-2", NSISOLatin2StringEncoding)
            "SHIFT_JIS", "SHIFT-JIS", "WINDOWS-31J" -> Charset("Shift_JIS", NSShiftJISStringEncoding)
            "EUC-JP" -> Charset("EUC-JP", NSJapaneseEUCStringEncoding)
            else -> {
                if (!n.all { it.isLetterOrDigit() || it in "-_:." }) throw IllegalCharsetNameException(name)
                // CFStringEncodings for the names without an NSStringEncoding constant
                val cf = mapOf("WINDOWS-1255" to 0x505u, "CP1255" to 0x505u, "WINDOWS-1256" to 0x506u, "CP1256" to 0x506u, "WINDOWS-1257" to 0x507u, "WINDOWS-1258" to 0x508u, "WINDOWS-874" to 0x41Du,
                    "ISO-8859-3" to 0x203u, "ISO-8859-4" to 0x204u, "ISO-8859-5" to 0x205u, "ISO-8859-6" to 0x206u, "ISO-8859-7" to 0x207u, "ISO-8859-8" to 0x208u, "ISO-8859-9" to 0x209u, "ISO-8859-13" to 0x20Du, "ISO-8859-15" to 0x20Fu,
                    "KOI8-R" to 0xA02u, "KOI8-U" to 0xA08u, "BIG5" to 0xA03u, "GB2312" to 0x930u, "GBK" to 0x631u, "GB18030" to 0x632u, "EUC-KR" to 0x940u, "TIS-620" to 0x41Du, "MACROMAN" to 0u)[n] ?: throw UnsupportedCharsetException(name)
                Charset(name, 0x80000000uL or cf.toULong())
            }
        }
    }
}
class CharsetDecoder(private val cs: Charset) {
    private var strict = true
    fun onMalformedInput(a: CodingErrorAction) = apply { strict = a == CodingErrorAction.REPORT }
    fun onUnmappableCharacter(a: CodingErrorAction) = this
    fun decode(b: java.nio.ByteBuffer): java.nio.CharBuffer { val a = ByteArray(b.remaining()); b.get(a); return java.nio.CharBuffer(cs.decodeBytes(a, 0, a.size, strict)) }
}
object StandardCharsets {
    val UTF_8 = Charset.UTF8
    val US_ASCII = Charset.ASCII
    val ISO_8859_1 = Charset.LATIN1
    val UTF_16 = Charset.UTF16
    val UTF_16BE = Charset.UTF16BE
    val UTF_16LE = Charset.UTF16LE
}

fun NSData.toBytes(): ByteArray { val n = length.toInt(); val a = ByteArray(n); if (n > 0) a.usePinned { platform.posix.memcpy(it.addressOf(0), bytes, length) }; return a }
fun ByteArray.toNSData(off: Int = 0, len: Int = size): NSData = if (len == 0) NSData() else usePinned { NSData.create(bytes = it.addressOf(off), length = len.toULong()) }
