@file:Suppress("unused", "UNCHECKED_CAST")
package java.util

typealias ArrayList<E> = kotlin.collections.ArrayList<E>
typealias HashMap<K, V> = kotlin.collections.HashMap<K, V>
typealias HashSet<E> = kotlin.collections.HashSet<E>
typealias LinkedHashSet<E> = kotlin.collections.LinkedHashSet<E>
typealias NoSuchElementException = kotlin.NoSuchElementException
typealias ConcurrentModificationException = kotlin.ConcurrentModificationException
typealias List<E> = kotlin.collections.MutableList<E>
typealias Map<K, V> = kotlin.collections.MutableMap<K, V>
typealias Set<E> = kotlin.collections.MutableSet<E>
typealias Comparator<T> = kotlin.Comparator<T>

/** Keeps entries in order of insertion, or of use; removeEldestEntry can drop the oldest. */
open class LinkedHashMap<K, V>(n: Int = 16, load: Float = 0.75f, private val accessOrder: Boolean = false) : AbstractMutableMap<K, V>() {
    constructor(from: kotlin.collections.Map<out K, V>) : this() { putAll(from) }
    private class Node<K, V>(override val key: K, var v: V) : MutableMap.MutableEntry<K, V> {
        var prev: Node<K, V>? = null
        var next: Node<K, V>? = null
        override val value: V get() = v
        override fun setValue(newValue: V): V { val o = v; v = newValue; return o }
        override fun equals(other: Any?) = other is kotlin.collections.Map.Entry<*, *> && other.key == key && other.value == v
        override fun hashCode() = key.hashCode() xor v.hashCode()
        override fun toString() = "$key=$v"
    }
    private val map = kotlin.collections.HashMap<K, Node<K, V>>()
    private var head: Node<K, V>? = null
    private var tail: Node<K, V>? = null
    private fun link(e: Node<K, V>) { e.prev = tail; e.next = null; if (tail == null) head = e else tail!!.next = e; tail = e }
    private fun unlink(e: Node<K, V>) {
        if (e.prev == null) head = e.next else e.prev!!.next = e.next
        if (e.next == null) tail = e.prev else e.next!!.prev = e.prev
        e.prev = null; e.next = null
    }
    private fun touch(e: Node<K, V>) { if (accessOrder && tail !== e) { unlink(e); link(e) } }
    protected open fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = false
    override val size: Int get() = map.size
    override fun containsKey(key: K) = map.containsKey(key)
    override fun get(key: K): V? = map[key]?.let { touch(it); it.v }
    override fun put(key: K, value: V): V? {
        val e = map[key]
        if (e != null) { val o = e.v; e.v = value; touch(e); return o }
        val n = Node(key, value)
        map[key] = n
        link(n)
        if (removeEldestEntry(head!!)) remove(head!!.key)
        return null
    }
    override fun remove(key: K): V? { val e = map.remove(key) ?: return null; unlink(e); return e.v }
    override fun clear() { map.clear(); head = null; tail = null }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = map.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean { put(element.key, element.value); return true }
        override fun clear() = this@LinkedHashMap.clear()
        override fun iterator() = object : MutableIterator<MutableMap.MutableEntry<K, V>> {
            private var at = head
            private var last: Node<K, V>? = null
            override fun hasNext() = at != null
            override fun next(): MutableMap.MutableEntry<K, V> { val e = at ?: throw NoSuchElementException(); last = e; at = e.next; return e }
            override fun remove() { this@LinkedHashMap.remove(last!!.key) }
        }
    }
}

interface NavigableMap<K, V> : MutableMap<K, V>
typealias SortedMap<K, V> = TreeMap<K, V>
typealias SortedSet<E> = TreeSet<E>
typealias NavigableSet<E> = TreeSet<E>

open class TreeMap<K, V>(cmp: kotlin.Comparator<in K>? = null) : AbstractMutableMap<K, V>(), NavigableMap<K, V> {
    constructor(from: kotlin.collections.Map<out K, V>) : this(null as kotlin.Comparator<in K>?) { putAll(from) }
    private val cmp: kotlin.Comparator<in K> = cmp ?: kotlin.Comparator { a, b -> (a as Comparable<Any?>).compareTo(b) }
    private class Node<K, V>(override val key: K, var v: V) : MutableMap.MutableEntry<K, V> {
        override val value: V get() = v
        override fun setValue(newValue: V): V { val o = v; v = newValue; return o }
        override fun equals(other: Any?) = other is kotlin.collections.Map.Entry<*, *> && other.key == key && other.value == v
        override fun hashCode() = key.hashCode() xor v.hashCode()
        override fun toString() = "$key=$v"
    }
    private val a = kotlin.collections.ArrayList<Node<K, V>>()
    private fun find(k: K): Int { var lo = 0; var hi = a.size - 1; while (lo <= hi) { val m = (lo + hi) ushr 1; val c = cmp.compare(a[m].key, k); if (c < 0) lo = m + 1 else if (c > 0) hi = m - 1 else return m }; return -(lo + 1) }
    override val size: Int get() = a.size
    override fun get(key: K): V? { val i = find(key); return if (i >= 0) a[i].v else null }
    override fun containsKey(key: K) = find(key) >= 0
    override fun put(key: K, value: V): V? { val i = find(key); if (i >= 0) { val o = a[i].v; a[i].v = value; return o }; a.add(-(i + 1), Node(key, value)); return null }
    override fun remove(key: K): V? { val i = find(key); return if (i >= 0) a.removeAt(i).v else null }
    override fun clear() = a.clear()
    fun firstKey(): K = a.first().key
    fun lastKey(): K = a.last().key
    fun firstEntry(): MutableMap.MutableEntry<K, V>? = a.firstOrNull()
    fun lastEntry(): MutableMap.MutableEntry<K, V>? = a.lastOrNull()
    fun floorEntry(k: K): MutableMap.MutableEntry<K, V>? { val i = find(k); return a.getOrNull(if (i >= 0) i else -(i + 1) - 1) }
    fun ceilingEntry(k: K): MutableMap.MutableEntry<K, V>? { val i = find(k); return a.getOrNull(if (i >= 0) i else -(i + 1)) }
    fun lowerEntry(k: K): MutableMap.MutableEntry<K, V>? { val i = find(k); return a.getOrNull((if (i >= 0) i else -(i + 1)) - 1) }
    fun higherEntry(k: K): MutableMap.MutableEntry<K, V>? { val i = find(k); return a.getOrNull(if (i >= 0) i + 1 else -(i + 1)) }
    fun floorKey(k: K) = floorEntry(k)?.key
    fun ceilingKey(k: K) = ceilingEntry(k)?.key
    fun lowerKey(k: K) = lowerEntry(k)?.key
    fun higherKey(k: K) = higherEntry(k)?.key
    fun pollFirstEntry(): MutableMap.MutableEntry<K, V>? = a.removeFirstOrNull()
    fun pollLastEntry(): MutableMap.MutableEntry<K, V>? = a.removeLastOrNull()
    /** The entries from [a] to [b]; clearing it clears them here too. */
    fun subMap(from: K, inFrom: Boolean, to: K, inTo: Boolean): TreeMap<K, V> { val me = this; val r = object : TreeMap<K, V>(cmp) { override fun clear() { for (k in keys.toList()) me.remove(k); super.clear() } }; a.forEach { val x = cmp.compare(it.key, from); val y = cmp.compare(it.key, to); if ((x > 0 || (inFrom && x == 0)) && (y < 0 || (inTo && y == 0))) r[it.key] = it.v }; return r }
    fun subMap(from: K, to: K): TreeMap<K, V> = subMap(from, true, to, false)
    fun headMap(k: K, inclusive: Boolean = false): TreeMap<K, V> = TreeMap<K, V>(cmp).also { r -> a.forEach { val c = cmp.compare(it.key, k); if (c < 0 || (inclusive && c == 0)) r[it.key] = it.v } }
    fun tailMap(k: K, inclusive: Boolean = true): TreeMap<K, V> = TreeMap<K, V>(cmp).also { r -> a.forEach { val c = cmp.compare(it.key, k); if (c > 0 || (inclusive && c == 0)) r[it.key] = it.v } }
    fun descendingMap(): kotlin.collections.Map<K, V> = LinkedHashMap<K, V>().also { r -> a.asReversed().forEach { r[it.key] = it.v } }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = a.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean { put(element.key, element.value); return true }
        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> = a.iterator() as MutableIterator<MutableMap.MutableEntry<K, V>>
    }
}

open class TreeSet<E>(private val cmp: kotlin.Comparator<in E>? = null) : AbstractMutableSet<E>() {
    fun subSet(from: E, inFrom: Boolean, to: E, inTo: Boolean): TreeSet<E> { val r = TreeSet<E>(cmp); val n = synchronized(this) { m.subMap(from, inFrom, to, inTo).keys.toList() }; r.addAll(n); return r }
    constructor(from: Collection<E>) : this(null as kotlin.Comparator<in E>?) { addAll(from) }
    private val m = TreeMap<E, Boolean>(cmp)
    override val size: Int get() = m.size
    override fun add(element: E): Boolean = m.put(element, true) == null
    override fun remove(element: E): Boolean = m.remove(element) != null
    override fun contains(element: E): Boolean = m.containsKey(element)
    override fun clear() = m.clear()
    override fun iterator(): MutableIterator<E> { val it = m.entries.iterator(); return object : MutableIterator<E> { override fun hasNext() = it.hasNext(); override fun next() = it.next().key; override fun remove() = it.remove() } }
    fun toSnapshot(): MutableList<E> = m.entries.mapTo(ArrayList()) { it.key }
    fun first(): E = m.firstKey()
    fun last(): E = m.lastKey()
    fun floor(e: E): E? = m.floorKey(e)
    fun ceiling(e: E): E? = m.ceilingKey(e)
    fun lower(e: E): E? = m.lowerKey(e)
    fun higher(e: E): E? = m.higherKey(e)
    fun pollFirst(): E? = m.pollFirstEntry()?.key
    fun pollLast(): E? = m.pollLastEntry()?.key
}

open class PriorityQueue<E>(n: Int = 11, private val cmp: kotlin.Comparator<in E>? = null) : AbstractMutableCollection<E>() {
    constructor(cmp: kotlin.Comparator<in E>) : this(11, cmp)
    private val h = ArrayList<E>()
    private fun less(a: E, b: E) = (if (cmp != null) cmp.compare(a, b) else (a as Comparable<Any?>).compareTo(b)) < 0
    override val size: Int get() = h.size
    override fun add(element: E): Boolean {
        h.add(element); var i = h.size - 1
        while (i > 0) { val p = (i - 1) / 2; if (!less(h[i], h[p])) break; val t = h[i]; h[i] = h[p]; h[p] = t; i = p }
        return true
    }
    fun offer(e: E) = add(e)
    fun peek(): E? = h.firstOrNull()
    fun poll(): E? {
        if (h.isEmpty()) return null
        val r = h[0]; val l = h.removeAt(h.size - 1)
        if (h.isNotEmpty()) {
            h[0] = l; var i = 0
            while (true) { var c = 2 * i + 1; if (c >= h.size) break; if (c + 1 < h.size && less(h[c + 1], h[c])) c++; if (!less(h[c], h[i])) break; val t = h[i]; h[i] = h[c]; h[c] = t; i = c }
        }
        return r
    }
    override fun remove(element: E): Boolean { val i = h.indexOf(element); if (i < 0) return false; val rest = h.filterIndexed { x, _ -> x != i }; h.clear(); rest.forEach { add(it) }; return true }
    override fun clear() = h.clear()
    override fun iterator(): MutableIterator<E> = h.iterator()
}

/** java.util.ArrayDeque, on top of Kotlin's own. */
class ArrayDeque<E>(n: Int = 16) : AbstractMutableList<E>() {
    constructor(from: Collection<E>) : this(16) { addAll(from) }
    private val d = kotlin.collections.ArrayDeque<E>()
    override val size: Int get() = d.size
    override fun get(index: Int): E = d[index]
    override fun set(index: Int, element: E): E = d.set(index, element)
    override fun add(index: Int, element: E) = d.add(index, element)
    override fun add(element: E): Boolean = d.add(element)
    override fun removeAt(index: Int): E = d.removeAt(index)
    override fun clear() = d.clear()
    fun addFirst(e: E) = d.addFirst(e)
    fun addLast(e: E) = d.addLast(e)
    fun offer(e: E): Boolean = d.add(e)
    fun offerLast(e: E): Boolean = d.add(e)
    fun offerFirst(e: E): Boolean { d.addFirst(e); return true }
    fun push(e: E) = d.addFirst(e)
    fun pop(): E = d.removeFirst()
    fun poll(): E? = d.removeFirstOrNull()
    fun pollFirst(): E? = d.removeFirstOrNull()
    fun pollLast(): E? = d.removeLastOrNull()
    fun peek(): E? = d.firstOrNull()
    fun peekFirst(): E? = d.firstOrNull()
    fun peekLast(): E? = d.lastOrNull()
    fun removeFirst(): E = d.removeFirst()
    fun removeLast(): E = d.removeLast()
    fun element(): E = d.first()
    fun remove(): E = d.removeFirst()
}
typealias LinkedList<E> = ArrayDeque<E>
typealias Queue<E> = ArrayDeque<E>
typealias Deque<E> = ArrayDeque<E>

class SynchronizedSet<E>(private val s: MutableSet<E>) : AbstractMutableSet<E>() {
    override val size: Int get() = synchronized(this) { s.size }
    override fun isEmpty() = size == 0
    override fun add(element: E) = synchronized(this) { s.add(element) }
    override fun remove(element: E) = synchronized(this) { s.remove(element) }
    override fun contains(element: E) = synchronized(this) { s.contains(element) }
    override fun clear() = synchronized(this) { s.clear() }
    override fun iterator(): MutableIterator<E> { val it = synchronized(this) { s.toList() }.iterator(); return object : MutableIterator<E> { var l: E? = null; override fun hasNext() = it.hasNext(); override fun next() = it.next().also { l = it }; override fun remove() { this@SynchronizedSet.remove(l as E) } } }
}
class SynchronizedMap<K, V>(private val m: MutableMap<K, V>) : AbstractMutableMap<K, V>() {
    override val size: Int get() = synchronized(this) { m.size }
    override fun get(key: K) = synchronized(this) { m[key] }
    override fun containsKey(key: K) = synchronized(this) { m.containsKey(key) }
    override fun put(key: K, value: V) = synchronized(this) { m.put(key, value) }
    override fun remove(key: K) = synchronized(this) { m.remove(key) }
    override fun clear() = synchronized(this) { m.clear() }
    // As in Java, walking over it needs the caller's own synchronized(map).
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = m.entries
    override val keys: MutableSet<K> get() = m.keys
    override val values: MutableCollection<V> get() = m.values
}
class SynchronizedList<E>(private val l: MutableList<E>) : AbstractMutableList<E>() {
    override val size: Int get() = synchronized(this) { l.size }
    override fun get(index: Int) = synchronized(this) { l[index] }
    override fun set(index: Int, element: E) = synchronized(this) { l.set(index, element) }
    override fun add(index: Int, element: E) = synchronized(this) { l.add(index, element) }
    override fun add(element: E) = synchronized(this) { l.add(element) }
    override fun removeAt(index: Int) = synchronized(this) { l.removeAt(index) }
    override fun clear() = synchronized(this) { l.clear() }
}

object Collections {
    fun <E> synchronizedSet(s: MutableSet<E>): MutableSet<E> = SynchronizedSet(s)
    fun <K, V> synchronizedMap(m: MutableMap<K, V>): MutableMap<K, V> = SynchronizedMap(m)
    fun <E> synchronizedList(l: MutableList<E>): MutableList<E> = SynchronizedList(l)
    fun <E> newSetFromMap(m: MutableMap<E, Boolean>): MutableSet<E> = object : AbstractMutableSet<E>() {
        override val size: Int get() = m.size
        override fun add(element: E) = m.put(element, true) == null
        override fun remove(element: E) = m.remove(element) != null
        override fun contains(element: E) = m.containsKey(element)
        override fun clear() = m.clear()
        override fun iterator() = m.keys.iterator()
    }
    fun <E> emptyList(): kotlin.collections.List<E> = kotlin.collections.emptyList()
    fun <K, V> emptyMap(): kotlin.collections.Map<K, V> = kotlin.collections.emptyMap()
    fun <E> singletonList(e: E): kotlin.collections.List<E> = listOf(e)
    fun <E> unmodifiableList(l: kotlin.collections.List<E>): kotlin.collections.List<E> = l
    fun <K, V> unmodifiableMap(m: kotlin.collections.Map<K, V>): kotlin.collections.Map<K, V> = m
    fun <E> unmodifiableSet(m: kotlin.collections.Set<E>): kotlin.collections.Set<E> = m
    fun <E> list(e: Enumeration<E>): ArrayList<E> = ArrayList<E>().also { l -> while (e.hasMoreElements()) l.add(e.nextElement()) }
    fun <E : Comparable<E>> max(c: Collection<E>): E = c.max()
}
interface Enumeration<E> { fun hasMoreElements(): Boolean; fun nextElement(): E }

object Arrays {
    fun fill(a: ByteArray, v: Byte) = a.fill(v)
    fun fill(a: FloatArray, v: Float) = a.fill(v)
    fun fill(a: IntArray, v: Int) = a.fill(v)
    fun fill(a: LongArray, v: Long) = a.fill(v)
    fun equals(a: ByteArray?, b: ByteArray?) = a.contentEquals(b)
    fun hashCode(a: ByteArray?) = a.contentHashCode()
    fun copyOf(a: ByteArray, n: Int) = a.copyOf(n)
    fun copyOfRange(a: ByteArray, s: Int, e: Int) = a.copyOfRange(s, e)
    fun toString(a: IntArray) = a.contentToString()
    fun toString(a: ByteArray) = a.contentToString()
    fun <T> asList(vararg a: T): kotlin.collections.List<T> = a.toList()
    fun sort(a: FloatArray) = a.sort()
}
object Objects {
    fun hash(vararg v: Any?): Int = v.contentHashCode()
    fun equals(a: Any?, b: Any?) = a == b
    fun hashCode(a: Any?) = a.hashCode()
    fun toString(a: Any?) = a.toString()
    fun requireNonNull(a: Any?) = a!!
}

class WeakHashMap<K : Any, V> : AbstractMutableMap<K, V>() {
    private class Node<V>(val ref: kotlin.native.ref.WeakReference<Any>, var v: V)
    private val m = kotlin.collections.HashMap<Int, MutableList<Node<V>>>()
    private fun clean() { val i = m.entries.iterator(); while (i.hasNext()) { val e = i.next(); e.value.removeAll { it.ref.get() == null }; if (e.value.isEmpty()) i.remove() } }
    private fun node(k: K) = m[k.hashCode()]?.firstOrNull { it.ref.get() == k }
    override val size: Int get() { clean(); return m.values.sumOf { it.size } }
    override fun get(key: K): V? = node(key)?.v
    override fun containsKey(key: K) = node(key) != null
    override fun put(key: K, value: V): V? { node(key)?.let { val o = it.v; it.v = value; return o }; if (m.size % 64 == 63) clean(); m.getOrPut(key.hashCode()) { ArrayList() }.add(Node(kotlin.native.ref.WeakReference(key), value)); return null }
    override fun remove(key: K): V? { val n = node(key) ?: return null; m[key.hashCode()]!!.remove(n); return n.v }
    override fun clear() = m.clear()
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() {
        clean()
        val l = m.values.flatten().mapNotNull { n -> (n.ref.get() as K?)?.let { k -> E(k, n.v) } }
        return object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
            override val size: Int get() = l.size
            override fun add(element: MutableMap.MutableEntry<K, V>): Boolean = throw UnsupportedOperationException()
            override fun iterator() = object : MutableIterator<MutableMap.MutableEntry<K, V>> { val i = l.iterator(); var last: E? = null; override fun hasNext() = i.hasNext(); override fun next() = i.next().also { last = it }; override fun remove() { this@WeakHashMap.remove(last!!.key) } }
        }
    }
    private inner class E(override val key: K, override val value: V) : MutableMap.MutableEntry<K, V> { override fun setValue(newValue: V): V { put(key, newValue); return value } }
}
class IdentityHashMap<K : Any, V> : AbstractMutableMap<K, V>() {
    private val l = ArrayList<Pair<K, V>>()
    override val size get() = l.size
    override fun get(key: K) = l.firstOrNull { it.first === key }?.second
    override fun containsKey(key: K) = l.any { it.first === key }
    override fun put(key: K, value: V): V? { val i = l.indexOfFirst { it.first === key }; return if (i >= 0) { val o = l[i].second; l[i] = key to value; o } else { l.add(key to value); null } }
    override fun remove(key: K): V? { val i = l.indexOfFirst { it.first === key }; return if (i >= 0) l.removeAt(i).second else null }
    override fun clear() = l.clear()
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = LinkedHashMap<K, V>().also { m -> l.forEach { m[it.first] = it.second } }.entries
}
class EnumMap<K : Enum<K>, V>(type: java.lang.Class<K>) : TreeMap<K, V>()
typealias BitSet = BitSetImpl
class BitSetImpl(n: Int = 64) {
    private var w = LongArray(maxOf(1, (n + 63) / 64))
    operator fun get(i: Int) = i / 64 < w.size && (w[i / 64] ushr (i % 64)) and 1L != 0L
    fun set(i: Int) { if (i / 64 >= w.size) w = w.copyOf(maxOf(w.size * 2, i / 64 + 1)); w[i / 64] = w[i / 64] or (1L shl (i % 64)) }
    fun set(i: Int, v: Boolean) { if (v) set(i) else clear(i) }
    fun clear(i: Int) { if (i / 64 < w.size) w[i / 64] = w[i / 64] and (1L shl (i % 64)).inv() }
    fun clear() { w.fill(0) }
    fun cardinality() = w.sumOf { it.countOneBits() }
}

open class Random internal constructor(private val r: kotlin.random.Random) {
    constructor() : this(kotlin.random.Random.Default)
    constructor(seed: Long) : this(kotlin.random.Random(seed))
    fun nextInt() = r.nextInt()
    fun nextInt(n: Int) = r.nextInt(n)
    fun nextInt(a: Int, b: Int) = r.nextInt(a, b)
    fun nextLong() = r.nextLong()
    fun nextFloat() = r.nextFloat()
    fun nextDouble() = r.nextDouble()
    fun nextBoolean() = r.nextBoolean()
    fun nextGaussian(): Double { var a: Double; var s: Double; do { a = 2 * nextDouble() - 1; val b = 2 * nextDouble() - 1; s = a * a + b * b } while (s >= 1 || s == 0.0); return a * kotlin.math.sqrt(-2 * kotlin.math.ln(s) / s) }
    fun nextBytes(b: ByteArray) { r.nextBytes(b) }
}

class UUID(val mostSignificantBits: Long, val leastSignificantBits: Long) : Comparable<UUID> {
    override fun toString(): String {
        val h = mostSignificantBits.toULong().toString(16).padStart(16, '0') + leastSignificantBits.toULong().toString(16).padStart(16, '0')
        return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}"
    }
    override fun equals(other: Any?) = other is UUID && other.mostSignificantBits == mostSignificantBits && other.leastSignificantBits == leastSignificantBits
    override fun hashCode() = (mostSignificantBits xor leastSignificantBits).hashCode()
    override fun compareTo(other: UUID) = toString().compareTo(other.toString())
    companion object {
        fun randomUUID(): UUID = fromString(platform.Foundation.NSUUID().UUIDString)
        fun fromString(s: String): UUID {
            val p = s.split("-")
            require(p.size == 5) { "Invalid UUID string: $s" }
            val h = p[0].padStart(8, '0') + p[1].padStart(4, '0') + p[2].padStart(4, '0') + p[3].padStart(4, '0') + p[4].padStart(12, '0')
            return UUID(h.substring(0, 16).toULong(16).toLong(), h.substring(16).toULong(16).toLong())
        }
        fun nameUUIDFromBytes(b: ByteArray): UUID {
            val d = java.security.MessageDigest.getInstance("MD5").digest(b)
            d[6] = ((d[6].toInt() and 0x0f) or 0x30).toByte()
            d[8] = ((d[8].toInt() and 0x3f) or 0x80).toByte()
            fun l(o: Int) = (0 until 8).fold(0L) { a, i -> (a shl 8) or (d[o + i].toLong() and 0xff) }
            return UUID(l(0), l(8))
        }
    }
}

class Base64 {
    class Encoder(private val b: kotlin.io.encoding.Base64) {
        fun encodeToString(a: ByteArray): String = b.encode(a)
        fun encode(a: ByteArray): ByteArray = b.encodeToByteArray(a)
        fun withoutPadding() = Encoder(b.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT))
    }
    class Decoder(private val b: kotlin.io.encoding.Base64) {
        fun decode(s: String): ByteArray = b.decode(s)
        fun decode(s: ByteArray): ByteArray = b.decode(s)
    }
    companion object {
        private val opt = kotlin.io.encoding.Base64.PaddingOption.PRESENT_OPTIONAL
        fun getEncoder() = Encoder(kotlin.io.encoding.Base64.Default)
        fun getUrlEncoder() = Encoder(kotlin.io.encoding.Base64.UrlSafe)
        fun getMimeEncoder() = Encoder(kotlin.io.encoding.Base64.Mime)
        fun getDecoder() = Decoder(kotlin.io.encoding.Base64.Default.withPadding(opt))
        fun getUrlDecoder() = Decoder(kotlin.io.encoding.Base64.UrlSafe.withPadding(opt))
        fun getMimeDecoder() = Decoder(kotlin.io.encoding.Base64.Mime.withPadding(opt))
    }
}

open class Timer(name: String = "timer", daemon: Boolean = true) {
    private val e = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
    fun schedule(t: TimerTask, delay: Long) { t.f = e.schedule({ t.run() }, delay, java.util.concurrent.TimeUnit.MILLISECONDS) }
    fun schedule(t: TimerTask, delay: Long, period: Long) { t.f = e.scheduleWithFixedDelay({ t.run() }, delay, period, java.util.concurrent.TimeUnit.MILLISECONDS) }
    fun cancel() { e.shutdownNow() }
}
abstract class TimerTask : java.lang.Runnable { internal var f: java.util.concurrent.Future<*>? = null; fun cancel(): Boolean = f?.cancel(false) ?: false }

class Scanner(s: String) { private val l = s.lines().iterator(); fun hasNextLine() = l.hasNext(); fun nextLine() = l.next() }
class StringTokenizer(s: String, d: String = " \t\n\r") { private val p = s.split(*d.toCharArray()).filter { it.isNotEmpty() }.iterator(); fun hasMoreTokens() = p.hasNext(); fun nextToken() = p.next() }
class Properties : LinkedHashMap<String, String>() { fun getProperty(k: String): String? = get(k); fun setProperty(k: String, v: String) { put(k, v) } }
open class MissingResourceException(message: String? = null) : RuntimeException(message)
class Optional<T : Any> private constructor(private val v: T?) {
    val isPresent get() = v != null
    fun get(): T = v ?: throw NoSuchElementException()
    fun orElse(o: T?): T? = v ?: o
    companion object { fun <T : Any> ofNullable(v: T?) = Optional(v); fun <T : Any> of(v: T) = Optional(v); fun <T : Any> empty() = Optional<T>(null) }
}
