@file:Suppress("unused")
package java.math

enum class RoundingMode { UP, DOWN, CEILING, FLOOR, HALF_UP, HALF_DOWN, HALF_EVEN, UNNECESSARY }

/** Small replacement: exact text of the number, arithmetic in Double. */
class BigDecimal(private val text: String) : Number(), Comparable<BigDecimal> {
    constructor(v: Int) : this(v.toString())
    constructor(v: Double) : this(v.toString())
    private val v = text.toDouble()
    fun setScale(n: Int, r: RoundingMode = RoundingMode.HALF_UP): BigDecimal {
        val f = (1..n).fold(1.0) { a, _ -> a * 10 }
        return when (r) {
            RoundingMode.DOWN -> BigDecimal(java.util.Formatter.fixed(kotlin.math.truncate(v * f) / f, n))
            RoundingMode.FLOOR -> BigDecimal(java.util.Formatter.fixed(kotlin.math.floor(v * f) / f, n))
            RoundingMode.CEILING, RoundingMode.UP -> BigDecimal(java.util.Formatter.fixed(kotlin.math.ceil(v * f) / f, n))
            else -> BigDecimal(java.util.Formatter.fixed(v, n))
        }
    }
    fun stripTrailingZeros() = if ('.' in text) BigDecimal(text.trimEnd('0').trimEnd('.')) else this
    fun toPlainString() = if (text.contains('e', true)) java.util.Formatter.fixed(v, 10).trimEnd('0').trimEnd('.') else text
    fun toLongExact() = toLong()
    fun toIntExact(): Int { if (v != v.toInt().toDouble()) throw ArithmeticException(); return v.toInt() }
    fun signum() = v.compareTo(0.0)
    operator fun plus(o: BigDecimal) = BigDecimal(v + o.v)
    operator fun minus(o: BigDecimal) = BigDecimal(v - o.v)
    operator fun times(o: BigDecimal) = BigDecimal(v * o.v)
    operator fun div(o: BigDecimal) = BigDecimal(v / o.v)
    fun multiply(o: BigDecimal) = this * o
    fun divide(o: BigDecimal) = this / o
    fun add(o: BigDecimal) = this + o
    fun subtract(o: BigDecimal) = this - o
    fun longValueExact(): Long { if (v != kotlin.math.floor(v) || kotlin.math.abs(v) > 9.2e18) throw ArithmeticException("Rounding necessary"); return toLong() }
    override fun compareTo(other: BigDecimal) = v.compareTo(other.v)
    override fun equals(other: Any?) = other is BigDecimal && other.v == v
    override fun hashCode() = v.hashCode()
    override fun toString() = text
    override fun toByte() = v.toInt().toByte()
    override fun toDouble() = v
    override fun toFloat() = v.toFloat()
    override fun toInt() = v.toInt()
    override fun toLong() = text.toLongOrNull() ?: v.toLong()
    override fun toShort() = v.toInt().toShort()
    companion object { val ZERO = BigDecimal("0"); fun valueOf(v: Double) = BigDecimal(v.toString()); fun valueOf(v: Long) = BigDecimal(v.toString()) }
}

/** Unsigned big number with the operations key derivation needs. */
class BigInteger private constructor(private val mag: IntArray, private val sign: Int) : Number(), Comparable<BigInteger> {
    constructor(s: String, radix: Int = 10) : this(parse(s.removePrefix("-"), radix), if (s.startsWith("-")) -1 else 1)
    constructor(signum: Int, bytes: ByteArray) : this(fromBytes(bytes), 1)
    private val isZero get() = mag.isEmpty()
    fun signum() = if (isZero) 0 else sign
    fun toString(radix: Int): String {
        if (isZero) return "0"
        val out = StringBuilder(); var m = mag
        while (m.isNotEmpty()) { val (q, r) = divSmall(m, radix); out.append(r.digitToChar(radix).lowercaseChar()); m = q }
        if (sign < 0) out.append('-')
        return out.reverse().toString()
    }
    override fun toString() = toString(10)
    override fun toLong(): Long { var r = 0L; for (i in minOf(1, mag.size - 1) downTo 0) r = r shl 32 or (mag[i].toLong() and 0xffffffffL); return r * sign }
    override fun toInt() = toLong().toInt(); override fun toDouble() = toString().toDouble(); override fun toFloat() = toDouble().toFloat(); override fun toShort() = toInt().toShort(); override fun toByte() = toInt().toByte()
    fun toByteArray(): ByteArray { if (isZero) return ByteArray(1); val b = ByteArray(mag.size * 4) { (mag[mag.size - 1 - it / 4] ushr (24 - 8 * (it % 4))).toByte() }; val z = b.indexOfFirst { it != 0.toByte() }; return if (b[z] < 0) byteArrayOf(0) + b.copyOfRange(z, b.size) else b.copyOfRange(z, b.size) }
    fun multiply(o: BigInteger): BigInteger { val r = IntArray(mag.size + o.mag.size); for (i in mag.indices) { var c = 0L; for (j in o.mag.indices) { val t = (mag[i].toLong() and M) * (o.mag[j].toLong() and M) + (r[i + j].toLong() and M) + c; r[i + j] = t.toInt(); c = t ushr 32 }; r[i + o.mag.size] = c.toInt() }; return BigInteger(trim(r), sign * o.sign) }
    fun add(o: BigInteger): BigInteger { val n = maxOf(mag.size, o.mag.size); val r = IntArray(n + 1); var c = 0L; for (i in 0..n) { val t = (mag.getOrElse(i) { 0 }.toLong() and M) + (o.mag.getOrElse(i) { 0 }.toLong() and M) + c; r[i] = t.toInt(); c = t ushr 32 }; return BigInteger(trim(r), 1) }
    operator fun plus(o: BigInteger) = add(o)
    operator fun times(o: BigInteger) = multiply(o)
    override fun compareTo(other: BigInteger): Int { if (mag.size != other.mag.size) return mag.size - other.mag.size; for (i in mag.indices.reversed()) { val c = mag[i].toUInt().compareTo(other.mag[i].toUInt()); if (c != 0) return c }; return 0 }
    override fun equals(other: Any?) = other is BigInteger && other.mag.contentEquals(mag) && other.signum() == signum()
    override fun hashCode() = mag.contentHashCode()
    companion object {
        private const val M = 0xffffffffL
        val ZERO = BigInteger("0"); val ONE = BigInteger("1")
        fun valueOf(l: Long) = BigInteger(l.toString())
        private fun trim(a: IntArray): IntArray { var n = a.size; while (n > 0 && a[n - 1] == 0) n--; return a.copyOf(n) }
        private fun divSmall(m: IntArray, d: Int): Pair<IntArray, Int> { val q = IntArray(m.size); var r = 0L; for (i in m.indices.reversed()) { val t = (r shl 32) or (m[i].toLong() and M); q[i] = (t.toULong() / d.toULong()).toInt(); r = (t.toULong() % d.toULong()).toLong() }; return trim(q) to r.toInt() }
        private fun parse(s: String, radix: Int): IntArray { var a = IntArray(0); for (ch in s) { var c = ch.digitToInt(radix).toLong(); val r = IntArray(a.size + 1); for (i in a.indices) { val t = (a[i].toLong() and M) * radix + c; r[i] = t.toInt(); c = t ushr 32 }; r[a.size] = c.toInt(); a = trim(r) }; return a }
        private fun fromBytes(b: ByteArray): IntArray { val n = (b.size + 3) / 4; val r = IntArray(n); for (i in b.indices) { val k = b.size - 1 - i; r[k / 4] = r[k / 4] or ((b[i].toInt() and 0xff) shl (8 * (k % 4))) }; return trim(r) }
    }
}
