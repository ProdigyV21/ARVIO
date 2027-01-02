@file:Suppress("unused")
package com.google.common.truth

/** The part of Truth that the tests use. */
open class Subject(protected val a: Any?) {
    protected fun check(ok: Boolean, m: String) { if (!ok) throw AssertionError("$m, was <$a>") }
    fun isEqualTo(e: Any?) { val x = a; val same = when { x is ByteArray && e is ByteArray -> x.contentEquals(e); x is IntArray && e is IntArray -> x.contentEquals(e); x is Long && e is Int -> x == e.toLong(); x is Int && e is Long -> x.toLong() == e; else -> x == e }; check(same, "expected <$e>") }
    fun isNotEqualTo(e: Any?) = check(a != e, "did not expect <$e>")
    fun isNull() = check(a == null, "expected null"); fun isNotNull() = check(a != null, "expected something")
    fun isSameInstanceAs(e: Any?) = check(a === e || a is Enum<*> && a == e, "expected the same <$e>"); fun isNotSameInstanceAs(e: Any?) = check(a !== e, "expected another one")
    fun isInstanceOf(k: Class<*>) = check(k.isInstance(a), "expected a ${k.name}")
    fun isIn(l: Iterable<*>) = check(a in l, "expected one of $l"); fun isAnyOf(vararg l: Any?) = check(a in l, "expected one of ${l.toList()}")
}
class BooleanSubject(a: Boolean?) : Subject(a) { fun isTrue() = check(a == true, "expected true"); fun isFalse() = check(a == false, "expected false") }
open class ComparableSubject<T : Comparable<T>>(private val v: T?) : Subject(v) {
    fun isLessThan(x: T) = check(v!! < x, "expected less than <$x>"); fun isAtMost(x: T) = check(v!! <= x, "expected at most <$x>"); fun isGreaterThan(x: T) = check(v!! > x, "expected more than <$x>"); fun isAtLeast(x: T) = check(v!! >= x, "expected at least <$x>")
}
class LongSubject(v: Long?) : ComparableSubject<Long>(v) { private val n = v; fun isLessThan(x: Int) = isLessThan(x.toLong()); fun isAtMost(x: Int) = isAtMost(x.toLong()); fun isGreaterThan(x: Int) = isGreaterThan(x.toLong()); fun isAtLeast(x: Int) = isAtLeast(x.toLong()); fun isWithin(d: Long) = Near { e: Long -> check(kotlin.math.abs(n!! - e) <= d, "expected about <$e>") } }
class Near<T>(private val f: (T) -> Unit) { fun of(e: T) = f(e) }
class DoubleSubject(private val v: Double?) : ComparableSubject<Double>(v) { fun isWithin(d: Double) = Near { e: Double -> check(kotlin.math.abs(v!! - e) <= d, "expected about <$e>") }; fun isNaN() = check(v!!.isNaN(), "expected NaN") }
class FloatSubject(private val v: Float?) : ComparableSubject<Float>(v) { fun isWithin(d: Float) = Near { e: Float -> check(kotlin.math.abs(v!! - e) <= d, "expected about <$e>") } }
class StringSubject(private val s: String?) : ComparableSubject<String>(s) {
    fun contains(x: CharSequence) = check(s!!.contains(x), "expected <$x> in it"); fun doesNotContain(x: CharSequence) = check(!s!!.contains(x), "did not expect <$x> in it"); fun startsWith(x: String) = check(s!!.startsWith(x), "expected to start with <$x>"); fun endsWith(x: String) = check(s!!.endsWith(x), "expected to end with <$x>")
    fun isEmpty() = check(s!!.isEmpty(), "expected empty"); fun isNotEmpty() = check(s!!.isNotEmpty(), "expected not empty"); fun hasLength(n: Int) = check(s!!.length == n, "expected length $n"); fun matches(r: String) = check(s!!.matches(Regex(r)), "expected to match $r")
}
class Ordered(private val f: () -> Unit) { fun inOrder() = f() }
class IterableSubject(private val l: Iterable<*>?) : Subject(l) {
    fun isEmpty() = check(l!!.none(), "expected empty"); fun isNotEmpty() = check(l!!.any(), "expected not empty"); fun hasSize(n: Int) = check(l!!.count() == n, "expected $n of them")
    fun contains(x: Any?) = check(l!!.contains(x), "expected <$x> in it"); fun doesNotContain(x: Any?) = check(!l!!.contains(x), "did not expect <$x> in it"); fun containsNoDuplicates() = check(l!!.toList().let { it.size == it.toSet().size }, "expected no doubles")
    fun containsExactly(vararg x: Any?) = exactly(x.toList()); fun containsExactlyElementsIn(x: Iterable<*>) = exactly(x.toList()); fun containsExactlyElementsIn(x: Array<*>) = exactly(x.toList())
    private fun exactly(e: List<*>): Ordered { val left = l!!.toMutableList(); for (i in e) check(left.remove(i), "expected exactly $e, missing <$i>"); check(left.isEmpty(), "expected exactly $e, too many $left"); return Ordered { check(l.toList() == e, "expected in this order $e") } }
    fun containsAtLeast(vararg x: Any?) = atLeast(x.toList()); fun containsAtLeastElementsIn(x: Iterable<*>) = atLeast(x.toList()); fun containsAnyOf(vararg x: Any?) = check(x.any { it in l!! }, "expected one of ${x.toList()}"); fun containsNoneOf(vararg x: Any?) = check(x.none { it in l!! }, "expected none of ${x.toList()}"); fun containsNoneIn(x: Iterable<*>) = check(x.none { it in l!! }, "expected none of $x")
    private fun atLeast(e: List<*>): Ordered { for (i in e) check(i in l!!, "expected <$i> in it"); return Ordered { val k = l!!.toList(); var at = -1; for (i in e) { val n = k.withIndex().firstOrNull { it.index > at && it.value == i }?.index ?: -1; check(n > at, "expected in this order $e"); at = n } } }
}
class MapSubject(private val m: Map<*, *>?) : Subject(m) {
    fun isEmpty() = check(m!!.isEmpty(), "expected empty"); fun isNotEmpty() = check(m!!.isNotEmpty(), "expected not empty"); fun hasSize(n: Int) = check(m!!.size == n, "expected $n of them"); fun containsKey(k: Any?) = check(m!!.keys.contains(k), "expected key <$k>"); fun doesNotContainKey(k: Any?) = check(!m!!.keys.contains(k), "did not expect key <$k>"); fun containsEntry(k: Any?, v: Any?) = check(m!!.entries.any { it.key == k && it.value == v }, "expected <$k>=<$v>")
    fun containsExactly(vararg x: Any?): Ordered { val e = LinkedHashMap<Any?, Any?>(); for (i in x.indices step 2) e[x[i]] = x[i + 1]; return containsExactlyEntriesIn(e) }
    fun containsExactlyEntriesIn(e: Map<*, *>): Ordered { check(m == e, "expected exactly $e"); return Ordered { check(m!!.keys.toList() == e.keys.toList(), "expected in this order $e") } }
}
class ThrowableSubject(private val t: Throwable?) : Subject(t) { fun hasMessageThat() = StringSubject(t!!.message); fun hasCauseThat() = ThrowableSubject(t!!.cause) }
class ArraySubject(private val x: List<*>?, a: Any?) : Subject(a) { fun asList() = IterableSubject(x); fun isEmpty() = check(x!!.isEmpty(), "expected empty"); fun hasLength(n: Int) = check(x!!.size == n, "expected $n of them") }
object Truth {
    fun assertThat(a: Boolean?) = BooleanSubject(a); fun assertThat(a: String?) = StringSubject(a); fun assertThat(a: Long?) = LongSubject(a); fun assertThat(a: Int?) = ComparableSubject(a); fun assertThat(a: Double?) = DoubleSubject(a); fun assertThat(a: Float?) = FloatSubject(a)
    fun assertThat(a: Iterable<*>?) = IterableSubject(a); fun assertThat(a: Map<*, *>?) = MapSubject(a); fun assertThat(a: Throwable?) = ThrowableSubject(a); fun assertThat(a: ByteArray?) = ArraySubject(a?.toList(), a); fun assertThat(a: IntArray?) = ArraySubject(a?.toList(), a); fun assertThat(a: FloatArray?) = ArraySubject(a?.toList(), a); fun assertThat(a: Array<*>?) = ArraySubject(a?.toList(), a)
    fun <T : Comparable<T>> assertThat(a: T?) = ComparableSubject(a); fun assertThat(a: Any?) = Subject(a)
    fun assertWithMessage(m: String) = Said(m)
}
class Said(private val m: String) {
    fun that(a: Boolean?) = BooleanSubject(a); fun that(a: String?) = StringSubject(a); fun that(a: Int?) = ComparableSubject(a); fun that(a: Iterable<*>?) = IterableSubject(a); fun that(a: Map<*, *>?) = MapSubject(a); fun that(a: Any?) = Subject(a) }
