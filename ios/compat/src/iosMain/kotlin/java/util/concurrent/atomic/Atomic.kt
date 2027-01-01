@file:Suppress("unused")
package java.util.concurrent.atomic

import kotlin.concurrent.AtomicInt as KInt
import kotlin.concurrent.AtomicLong as KLong
import kotlin.concurrent.AtomicReference as KRef

class AtomicInteger(v: Int = 0) : Number() {
    private val a = KInt(v)
    fun get() = a.value
    fun set(v: Int) { a.value = v }
    fun lazySet(v: Int) { a.value = v }
    fun getAndSet(v: Int) = a.getAndSet(v)
    fun compareAndSet(e: Int, v: Int) = a.compareAndSet(e, v)
    fun incrementAndGet() = a.addAndGet(1)
    fun decrementAndGet() = a.addAndGet(-1)
    fun getAndIncrement() = a.getAndAdd(1)
    fun getAndDecrement() = a.getAndAdd(-1)
    fun addAndGet(d: Int) = a.addAndGet(d)
    fun getAndAdd(d: Int) = a.getAndAdd(d)
    inline fun updateAndGet(f: (Int) -> Int): Int { while (true) { val o = get(); val n = f(o); if (compareAndSet(o, n)) return n } }
    inline fun getAndUpdate(f: (Int) -> Int): Int { while (true) { val o = get(); if (compareAndSet(o, f(o))) return o } }
    inline fun accumulateAndGet(x: Int, f: (Int, Int) -> Int): Int = updateAndGet { f(it, x) }
    override fun toByte() = get().toByte()
    override fun toDouble() = get().toDouble()
    override fun toFloat() = get().toFloat()
    override fun toInt() = get()
    override fun toLong() = get().toLong()
    override fun toShort() = get().toShort()
    override fun toString() = get().toString()
}

class AtomicLong(v: Long = 0) : Number() {
    private val a = KLong(v)
    fun get() = a.value
    fun set(v: Long) { a.value = v }
    fun lazySet(v: Long) { a.value = v }
    fun getAndSet(v: Long) = a.getAndSet(v)
    fun compareAndSet(e: Long, v: Long) = a.compareAndSet(e, v)
    fun incrementAndGet() = a.addAndGet(1L)
    fun decrementAndGet() = a.addAndGet(-1L)
    fun getAndIncrement() = a.getAndAdd(1L)
    fun addAndGet(d: Long) = a.addAndGet(d)
    fun getAndAdd(d: Long) = a.getAndAdd(d)
    inline fun updateAndGet(f: (Long) -> Long): Long { while (true) { val o = get(); val n = f(o); if (compareAndSet(o, n)) return n } }
    inline fun getAndUpdate(f: (Long) -> Long): Long { while (true) { val o = get(); if (compareAndSet(o, f(o))) return o } }
    inline fun accumulateAndGet(x: Long, f: (Long, Long) -> Long): Long = updateAndGet { f(it, x) }
    override fun toByte() = get().toByte()
    override fun toDouble() = get().toDouble()
    override fun toFloat() = get().toFloat()
    override fun toInt() = get().toInt()
    override fun toLong() = get()
    override fun toShort() = get().toShort()
    override fun toString() = get().toString()
}

class AtomicBoolean(v: Boolean = false) {
    private val a = KInt(if (v) 1 else 0)
    fun get() = a.value != 0
    fun set(v: Boolean) { a.value = if (v) 1 else 0 }
    fun getAndSet(v: Boolean) = a.getAndSet(if (v) 1 else 0) != 0
    fun compareAndSet(e: Boolean, v: Boolean) = a.compareAndSet(if (e) 1 else 0, if (v) 1 else 0)
    override fun toString() = get().toString()
}

class AtomicReference<T>(v: T) {
    private val a = KRef(v)
    fun get(): T = a.value
    fun set(v: T) { a.value = v }
    fun getAndSet(v: T): T = a.getAndSet(v)
    fun compareAndSet(e: T, v: T) = a.compareAndSet(e, v)
    inline fun updateAndGet(f: (T) -> T): T { while (true) { val o = get(); val n = f(o); if (compareAndSet(o, n)) return n } }
    inline fun getAndUpdate(f: (T) -> T): T { while (true) { val o = get(); if (compareAndSet(o, f(o))) return o } }
    override fun toString() = get().toString()
}
/** AtomicReference<T?>() without a value. */
@Suppress("FunctionName", "UNCHECKED_CAST")
fun <T> AtomicReference(): AtomicReference<T> = AtomicReference(null as T)

class AtomicIntegerArray(n: Int) {
    private val a = Array(n) { KInt(0) }
    fun get(i: Int) = a[i].value
    fun set(i: Int, v: Int) { a[i].value = v }
    fun incrementAndGet(i: Int) = a[i].addAndGet(1)
    fun length() = a.size
}
