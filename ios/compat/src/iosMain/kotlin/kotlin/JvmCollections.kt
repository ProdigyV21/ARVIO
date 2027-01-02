@file:Suppress("unused", "UNCHECKED_CAST", "EXTENSION_SHADOWED_BY_MEMBER")
package kotlin.collections

import java.util.TreeMap
import java.util.TreeSet

fun LongArray.binarySearch(e: Long, from: Int = 0, to: Int = size): Int { var lo = from; var hi = to - 1; while (lo <= hi) { val m = (lo + hi) ushr 1; val c = this[m].compareTo(e); if (c < 0) lo = m + 1 else if (c > 0) hi = m - 1 else return m }; return -(lo + 1) }
fun IntArray.binarySearch(e: Int, from: Int = 0, to: Int = size): Int { var lo = from; var hi = to - 1; while (lo <= hi) { val m = (lo + hi) ushr 1; val c = this[m].compareTo(e); if (c < 0) lo = m + 1 else if (c > 0) hi = m - 1 else return m }; return -(lo + 1) }
fun FloatArray.binarySearch(e: Float, from: Int = 0, to: Int = size): Int { var lo = from; var hi = to - 1; while (lo <= hi) { val m = (lo + hi) ushr 1; val c = this[m].compareTo(e); if (c < 0) lo = m + 1 else if (c > 0) hi = m - 1 else return m }; return -(lo + 1) }
// Methods that java.util.Map, List and Collection have on the JVM.
fun <K, V> Map<out K, V>.getOrDefault(key: K, default: V): V = (this as Map<K, V>).let { if (it.containsKey(key)) it[key] as V else default }
fun <K, V> MutableMap<K, V>.putIfAbsent(key: K, value: V): V? = this[key] ?: run { this[key] = value; null }
fun <K, V> MutableMap<K, V>.computeIfAbsent(key: K, f: (K) -> V): V = this[key] ?: f(key).also { if (it != null) this[key] = it }
fun <K, V> MutableMap<K, V>.computeIfPresent(key: K, f: (K, V) -> V?): V? { val o = this[key] ?: return null; val n = f(key, o); if (n == null) remove(key) else this[key] = n; return n }
fun <K, V> MutableMap<K, V>.compute(key: K, f: (K, V?) -> V?): V? { val n = f(key, this[key]); if (n == null) remove(key) else this[key] = n; return n }
fun <K, V : Any> MutableMap<K, V>.merge(key: K, value: V, f: (V, V) -> V?): V? { val o = this[key]; val n = if (o == null) value else f(o, value); if (n == null) remove(key) else this[key] = n; return n }
fun <K, V> MutableMap<K, V>.remove(key: K, value: V): Boolean = if (containsKey(key) && this[key] == value) { remove(key); true } else false
fun <K, V> MutableMap<K, V>.replace(key: K, value: V): V? = if (containsKey(key)) put(key, value) else null
fun <K, V> MutableMap<K, V>.replaceAll(f: (K, V) -> V) { for (e in entries) e.setValue(f(e.key, e.value)) }
fun <T> MutableCollection<T>.removeIf(p: (T) -> Boolean): Boolean { var r = false; val i = iterator(); while (i.hasNext()) if (p(i.next())) { i.remove(); r = true }; return r }

fun <K : Comparable<K>, V> Map<out K, V>.toSortedMap(): TreeMap<K, V> = TreeMap<K, V>().also { it.putAll(this) }
fun <K, V> Map<out K, V>.toSortedMap(c: Comparator<in K>): TreeMap<K, V> = TreeMap<K, V>(c).also { it.putAll(this) }
fun <K : Comparable<K>, V> sortedMapOf(vararg p: Pair<K, V>): TreeMap<K, V> = TreeMap<K, V>().also { it.putAll(p) }
fun <K, V> sortedMapOf(c: Comparator<in K>, vararg p: Pair<K, V>): TreeMap<K, V> = TreeMap<K, V>(c).also { it.putAll(p) }
fun <T : Comparable<T>> Iterable<T>.toSortedSet(): TreeSet<T> = TreeSet<T>().also { it.addAll(this) }
fun <T> Iterable<T>.toSortedSet(c: Comparator<in T>): TreeSet<T> = TreeSet<T>(c).also { it.addAll(this) }
fun <T : Comparable<T>> sortedSetOf(vararg e: T): TreeSet<T> = TreeSet<T>().also { it.addAll(e) }
fun <T> sortedSetOf(c: Comparator<in T>, vararg e: T): TreeSet<T> = TreeSet<T>(c).also { it.addAll(e) }
fun <T> Iterable<T>.shuffled(r: java.util.Random): List<T> = toMutableList().also { l -> for (i in l.size - 1 downTo 1) { val j = r.nextInt(i + 1); val t = l[i]; l[i] = l[j]; l[j] = t } }
fun <K, V> Map<K, V>.toProperties(): java.util.Properties = java.util.Properties().also { p -> forEach { (k, v) -> p[k.toString()] = v.toString() } }
fun <T> java.util.Enumeration<T>.toList(): List<T> = java.util.Collections.list(this)
fun <T> Iterator<T>.toJvmList(): List<T> = asSequence().toList()
