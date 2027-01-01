@file:Suppress("unused")
package java.nio

open class BufferUnderflowException : RuntimeException()
open class BufferOverflowException : RuntimeException()
enum class ByteOrder { BIG_ENDIAN, LITTLE_ENDIAN; companion object { fun nativeOrder() = LITTLE_ENDIAN } }

abstract class Buffer(protected val cap: Int) {
    protected var pos = 0
    protected var lim = cap
    private var mark = -1
    fun position() = pos
    fun position(p: Int): Buffer { require(p in 0..lim); pos = p; return this }
    fun limit() = lim
    fun limit(l: Int): Buffer { require(l in 0..cap); lim = l; if (pos > l) pos = l; return this }
    fun capacity() = cap
    fun remaining() = lim - pos
    fun hasRemaining() = pos < lim
    fun mark(): Buffer { mark = pos; return this }
    fun reset(): Buffer { pos = mark; return this }
    fun clear(): Buffer { pos = 0; lim = cap; return this }
    fun flip(): Buffer { lim = pos; pos = 0; return this }
    fun rewind(): Buffer { pos = 0; return this }
}

class ByteBuffer private constructor(private val a: ByteArray, private val off: Int, cap: Int) : Buffer(cap), Comparable<ByteBuffer> {
    private var big = true
    val isDirect = false
    fun hasArray() = true
    fun array(): ByteArray = a
    fun arrayOffset() = off
    fun order() = if (big) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
    fun order(o: ByteOrder): ByteBuffer { big = o == ByteOrder.BIG_ENDIAN; return this }
    private fun take(n: Int): Int { if (pos + n > lim) throw BufferUnderflowException(); val p = pos; pos += n; return off + p }
    private fun room(n: Int): Int { if (pos + n > lim) throw BufferOverflowException(); val p = pos; pos += n; return off + p }
    private fun rd(p: Int, n: Int): Long { var r = 0L; for (i in 0 until n) r = if (big) r shl 8 or (a[p + i].toLong() and 0xff) else r or ((a[p + i].toLong() and 0xff) shl (8 * i)); return r }
    private fun wr(p: Int, n: Int, v: Long) { for (i in 0 until n) a[p + i] = (if (big) v ushr (8 * (n - 1 - i)) else v ushr (8 * i)).toByte() }
    fun get(): Byte = a[take(1)]
    operator fun get(i: Int): Byte = a[off + i]
    fun get(d: ByteArray): ByteBuffer = get(d, 0, d.size)
    fun get(d: ByteArray, o: Int, n: Int): ByteBuffer { val p = take(n); a.copyInto(d, o, p, p + n); return this }
    fun put(b: Byte): ByteBuffer { a[room(1)] = b; return this }
    fun put(i: Int, b: Byte): ByteBuffer { a[off + i] = b; return this }
    fun put(d: ByteArray): ByteBuffer = put(d, 0, d.size)
    fun put(d: ByteArray, o: Int, n: Int): ByteBuffer { val p = room(n); d.copyInto(a, p, o, o + n); return this }
    fun put(b: ByteBuffer): ByteBuffer { val t = ByteArray(b.remaining()); b.get(t); return put(t) }
    fun getShort(): Short = rd(take(2), 2).toShort()
    fun getShort(i: Int): Short = rd(off + i, 2).toShort()
    fun getInt(): Int = rd(take(4), 4).toInt()
    fun getInt(i: Int): Int = rd(off + i, 4).toInt()
    fun getLong(): Long = rd(take(8), 8)
    fun getLong(i: Int): Long = rd(off + i, 8)
    fun getFloat(): Float = Float.fromBits(getInt())
    fun getFloat(i: Int): Float = Float.fromBits(getInt(i))
    fun getDouble(): Double = Double.fromBits(getLong())
    fun getChar(): Char = getShort().toInt().toChar()
    val short: Short get() = getShort()
    val int: Int get() = getInt()
    val long: Long get() = getLong()
    val float: Float get() = getFloat()
    val double: Double get() = getDouble()
    val char: Char get() = getChar()
    fun putShort(v: Short): ByteBuffer { wr(room(2), 2, v.toLong()); return this }
    fun putShort(i: Int, v: Short): ByteBuffer { wr(off + i, 2, v.toLong()); return this }
    fun putInt(v: Int): ByteBuffer { wr(room(4), 4, v.toLong()); return this }
    fun putInt(i: Int, v: Int): ByteBuffer { wr(off + i, 4, v.toLong()); return this }
    fun putLong(v: Long): ByteBuffer { wr(room(8), 8, v); return this }
    fun putFloat(v: Float): ByteBuffer = putInt(v.toBits())
    fun putDouble(v: Double): ByteBuffer = putLong(v.toBits())
    fun slice(): ByteBuffer = ByteBuffer(a, off + pos, remaining())
    fun duplicate(): ByteBuffer = ByteBuffer(a, off, cap).also { it.lim = lim; it.pos = pos }
    fun asReadOnlyBuffer(): ByteBuffer = duplicate()
    fun compact(): ByteBuffer { val n = remaining(); a.copyInto(a, off, off + pos, off + lim); pos = n; lim = cap; return this }
    fun asShortBuffer(): ShortBuffer = ShortBuffer(duplicate().slice().order(order()))
    fun asFloatBuffer(): FloatBuffer = FloatBuffer(duplicate().slice().order(order()))
    fun asIntBuffer(): IntBuffer = IntBuffer(duplicate().slice().order(order()))
    fun asLongBuffer(): LongBuffer = LongBuffer(duplicate().slice().order(order()))
    override fun compareTo(other: ByteBuffer): Int = remaining() - other.remaining()
    override fun equals(other: Any?) = other is ByteBuffer && other.remaining() == remaining() && (0 until remaining()).all { a[off + pos + it] == other.a[other.off + other.pos + it] }
    override fun hashCode() = remaining()
    companion object {
        fun allocate(n: Int) = ByteBuffer(ByteArray(n), 0, n)
        fun allocateDirect(n: Int) = allocate(n)
        fun wrap(a: ByteArray) = ByteBuffer(a, 0, a.size)
        fun wrap(a: ByteArray, o: Int, n: Int) = ByteBuffer(a, 0, a.size).also { it.pos = o; it.lim = o + n }
    }
}
class ShortBuffer(private val b: ByteBuffer) : Buffer(b.capacity() / 2) {
    fun get(): Short = b.getShort(2 * pos++)
    operator fun get(i: Int): Short = b.getShort(2 * i)
    fun get(d: ShortArray): ShortBuffer = get(d, 0, d.size)
    fun get(d: ShortArray, o: Int, n: Int): ShortBuffer { for (i in 0 until n) d[o + i] = get(); return this }
    fun put(s: Short): ShortBuffer { b.putShort(2 * pos++, s); return this }
    fun put(d: ShortArray): ShortBuffer = put(d, 0, d.size)
    fun put(d: ShortArray, o: Int, n: Int): ShortBuffer { for (i in 0 until n) put(d[o + i]); return this }
}
class FloatBuffer(private val b: ByteBuffer) : Buffer(b.capacity() / 4) {
    fun get(): Float = b.getFloat(4 * pos++)
    operator fun get(i: Int): Float = b.getFloat(4 * i)
    fun get(d: FloatArray): FloatBuffer { for (i in d.indices) d[i] = get(); return this }
    fun put(s: Float): FloatBuffer { b.putInt(4 * pos++, s.toBits()); return this }
    fun put(d: FloatArray): FloatBuffer { d.forEach { put(it) }; return this }
    companion object { fun wrap(x: FloatArray?): FloatBuffer { val d = x ?: throw NullPointerException(); return FloatBuffer(ByteBuffer.allocate(d.size * 4)).also { it.put(d); it.rewind() } } }
}
class IntBuffer(private val b: ByteBuffer) : Buffer(b.capacity() / 4) { fun get(): Int = b.getInt(4 * pos++); fun put(v: Int): IntBuffer { b.putInt(4 * pos++, v); return this } }
class LongBuffer(private val b: ByteBuffer) : Buffer(b.capacity() / 8) {
    fun get(): Long = b.getLong(8 * pos++)
    fun get(d: LongArray): LongBuffer { for (i in d.indices) d[i] = get(); return this }
    companion object { fun wrap(d: LongArray) = LongBuffer(ByteBuffer.allocate(d.size * 8).also { x -> d.forEach { x.putLong(it) }; x.rewind() }) }
}
class CharBuffer(private val s: String) : CharSequence by s { override fun toString() = s; companion object { fun wrap(s: CharSequence) = CharBuffer(s.toString()) } }
