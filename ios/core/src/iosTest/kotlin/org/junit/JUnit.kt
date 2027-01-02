@file:Suppress("unused")
package org.junit

import kotlin.math.abs

typealias Test = kotlin.test.Test
typealias Before = kotlin.test.BeforeTest
typealias After = kotlin.test.AfterTest
typealias Ignore = kotlin.test.Ignore
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.FIELD) annotation class Rule
fun measureTimeMillis(f: () -> Unit): Long = measureNanoTime(f) / 1_000_000
fun measureNanoTime(f: () -> Unit): Long { val t = System.nanoTime(); f(); return System.nanoTime() - t }
fun interface ThrowingRunnable { fun run() }

/** JUnit's checks, message first as there. */
object Assert {
    fun fail(m: String? = null): Nothing = throw AssertionError(m ?: "failed")
    private fun same(a: Any?, b: Any?): Boolean = when {
        a is Array<*> && b is Array<*> -> a.contentDeepEquals(b)
        else -> a == b
    }
    fun assertEquals(e: Any?, a: Any?) = assertEquals(null, e, a)
    fun assertEquals(m: String?, e: Any?, a: Any?) { if (!same(e, a)) fail("${m ?: ""} expected <$e> but was <$a>") }
    fun assertEquals(e: Long, a: Long) = assertEquals(null, e as Any, a as Any)
    fun assertEquals(m: String?, e: Long, a: Long) = assertEquals(m, e as Any, a as Any)
    fun assertEquals(e: Double, a: Double, d: Double) = assertEquals(null, e, a, d)
    fun assertEquals(e: Float, a: Float, d: Float) = assertEquals(null, e, a, d)
    fun assertEquals(m: String?, e: Double, a: Double, d: Double) { if (e.compareTo(a) != 0 && !(abs(e - a) <= d)) fail("${m ?: ""} expected <$e> but was <$a>") }
    fun assertEquals(m: String?, e: Float, a: Float, d: Float) { if (e.compareTo(a) != 0 && !(abs(e - a) <= d)) fail("${m ?: ""} expected <$e> but was <$a>") }
    fun assertNotEquals(e: Any?, a: Any?) = assertNotEquals(null, e, a)
    fun assertNotEquals(m: String?, e: Any?, a: Any?) { if (same(e, a)) fail("${m ?: ""} did not expect <$a>") }
    fun assertNotEquals(e: Float, a: Float, d: Float) { if (abs(e - a) <= d) fail("did not expect <$a>") }
    fun assertNotEquals(e: Double, a: Double, d: Double) { if (abs(e - a) <= d) fail("did not expect <$a>") }
    fun assertTrue(a: Boolean) = assertTrue(null, a)
    fun assertTrue(m: String?, a: Boolean) { if (!a) fail(m ?: "expected true") }
    fun assertFalse(a: Boolean) = assertFalse(null, a)
    fun assertFalse(m: String?, a: Boolean) { if (a) fail(m ?: "expected false") }
    fun assertNull(a: Any?) = assertNull(null, a)
    fun assertNull(m: String?, a: Any?) { if (a != null) fail("${m ?: ""} expected null but was <$a>") }
    fun assertNotNull(a: Any?) = assertNotNull(null, a)
    fun assertNotNull(m: String?, a: Any?) { if (a == null) fail("${m ?: ""} expected something, was null") }
    fun assertSame(e: Any?, a: Any?) = assertSame(null, e, a)
    fun assertSame(m: String?, e: Any?, a: Any?) { if (e !== a && !(e is Enum<*> && e == a) && !(e is Number && e == a) && !(e is String && e == a)) fail("${m ?: ""} expected the same <$e>, was <$a>") }
    fun assertNotSame(e: Any?, a: Any?) { if (e === a) fail("expected another one") }
    fun assertArrayEquals(e: ByteArray?, a: ByteArray?) { if (!e.contentEquals(a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(m: String?, e: ByteArray?, a: ByteArray?) { if (!e.contentEquals(a)) fail("${m ?: ""} bytes differ") }
    fun assertArrayEquals(e: IntArray?, a: IntArray?) { if (!e.contentEquals(a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(e: BooleanArray?, a: BooleanArray?) { if (!e.contentEquals(a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(e: ShortArray?, a: ShortArray?) { if (!e.contentEquals(a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(e: LongArray?, a: LongArray?) { if (!e.contentEquals(a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(e: Array<*>?, a: Array<*>?) { if (!(e contentDeepEquals a)) fail("expected <${e?.toList()}> but was <${a?.toList()}>") }
    fun assertArrayEquals(e: FloatArray, a: FloatArray, d: Float) { if (e.size != a.size || e.indices.any { abs(e[it] - a[it]) > d }) fail("expected <${e.toList()}> but was <${a.toList()}>") }
    fun assertArrayEquals(e: DoubleArray, a: DoubleArray, d: Double) { if (e.size != a.size || e.indices.any { abs(e[it] - a[it]) > d }) fail("expected <${e.toList()}> but was <${a.toList()}>") }
    @Suppress("UNCHECKED_CAST")
    fun <T : Throwable> assertThrows(k: Class<T>, r: ThrowingRunnable): T { try { r.run() } catch (e: Throwable) { if (k.isInstance(e)) return e as T; fail("expected ${k.name}, was $e") }; fail("expected ${k.name}") }
    fun <T : Throwable> assertThrows(m: String?, k: Class<T>, r: ThrowingRunnable): T = assertThrows(k, r)
}
