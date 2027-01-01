@file:Suppress("unused", "UNCHECKED_CAST")
package java.util.concurrent

import java.lang.Runnable
import java.lang.Thread
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.Sync

typealias CancellationException = kotlin.coroutines.cancellation.CancellationException
open class ExecutionException(message: String?, cause: Throwable?) : Exception(message, cause) { constructor(cause: Throwable?) : this(cause?.toString(), cause) }
open class TimeoutException(message: String? = null) : Exception(message)
open class RejectedExecutionException(message: String? = null) : RuntimeException(message)

enum class TimeUnit(private val nanos: Long) {
    NANOSECONDS(1L), MICROSECONDS(1_000L), MILLISECONDS(1_000_000L), SECONDS(1_000_000_000L), MINUTES(60_000_000_000L), HOURS(3_600_000_000_000L), DAYS(86_400_000_000_000L);
    private fun conv(d: Long, to: Long): Long {
        if (nanos == to) return d
        if (nanos < to) return d / (to / nanos)
        val m = nanos / to
        return if (d > Long.MAX_VALUE / m) Long.MAX_VALUE else if (d < Long.MIN_VALUE / m) Long.MIN_VALUE else d * m
    }
    fun toNanos(d: Long) = conv(d, 1L)
    fun toMicros(d: Long) = conv(d, 1_000L)
    fun toMillis(d: Long) = conv(d, 1_000_000L)
    fun toSeconds(d: Long) = conv(d, 1_000_000_000L)
    fun toMinutes(d: Long) = conv(d, 60_000_000_000L)
    fun toHours(d: Long) = conv(d, 3_600_000_000_000L)
    fun toDays(d: Long) = conv(d, 86_400_000_000_000L)
    fun convert(d: Long, u: TimeUnit) = u.conv(d, nanos)
    fun sleep(d: Long) = Thread.sleep(toMillis(d))
}

class CountDownLatch(n: Int) : Sync() {
    private var left = n
    val count: Long get() = locked { left.toLong() }
    fun countDown() { locked { if (left > 0 && --left == 0) c.broadcast() } }
    fun await() { locked { waitFor { left == 0 } } }
    fun await(time: Long, unit: TimeUnit): Boolean = locked { waitFor(unit.toNanos(time).coerceAtLeast(0)) { left == 0 } }
}

class Semaphore(private var permits: Int, fair: Boolean = false) : Sync() {
    fun acquire(n: Int = 1) { locked { waitFor { permits >= n }; permits -= n } }
    fun acquireUninterruptibly() { locked { waitFor(-1, false) { permits >= 1 }; permits -= 1 } }
    fun tryAcquire(): Boolean = locked { if (permits > 0) { permits--; true } else false }
    fun tryAcquire(time: Long, unit: TimeUnit): Boolean = locked { if (waitFor(unit.toNanos(time).coerceAtLeast(0)) { permits > 0 }) { permits--; true } else false }
    fun release(n: Int = 1) { locked { permits += n; c.broadcast() } }
    fun availablePermits(): Int = locked { permits }
}

fun interface Callable<V> { fun call(): V }
fun interface Executor { fun execute(command: Runnable) }
fun interface ThreadFactory { fun newThread(r: Runnable): Thread? }

interface Future<V> {
    fun get(): V
    fun get(time: Long, unit: TimeUnit): V
    fun cancel(mayInterrupt: Boolean): Boolean
    val isDone: Boolean
    val isCancelled: Boolean
}
interface ScheduledFuture<V> : Future<V>

open class FutureTask<V>(private val work: Callable<V>) : Sync(), Future<V>, Runnable {
    constructor(r: Runnable, value: V) : this(Callable { r.run(); value })
    private var state = 0 // 0 new, 1 done, 2 failed, 3 cancelled
    private var value: V? = null
    private var error: Throwable? = null
    private var runner: Thread? = null
    override val isDone: Boolean get() = locked { state != 0 }
    override val isCancelled: Boolean get() = locked { state == 3 }
    override fun run() {
        locked { if (state != 0 || runner != null) return; runner = Thread.currentThread() }
        try {
            val v = work.call()
            finish(1, v, null)
        } catch (e: Throwable) {
            finish(2, null, e)
        }
    }
    private fun finish(s: Int, v: V?, e: Throwable?) {
        locked { if (state == 0) { state = s; value = v; error = e }; runner = null; c.broadcast() }
        done()
    }
    protected open fun done() {}
    override fun get(): V { locked { waitFor { state != 0 } }; return report() }
    override fun get(time: Long, unit: TimeUnit): V {
        if (!locked { waitFor(unit.toNanos(time).coerceAtLeast(0)) { state != 0 } }) throw TimeoutException()
        return report()
    }
    private fun report(): V = when (state) { 1 -> value as V; 2 -> throw ExecutionException(error); else -> throw CancellationException("cancelled") }
    override fun cancel(mayInterrupt: Boolean): Boolean {
        val t = locked { if (state != 0) return false; state = 3; c.broadcast(); runner }
        if (mayInterrupt) t?.interrupt()
        done()
        return true
    }
}

interface ExecutorService : Executor {
    fun submit(r: Runnable): Future<*>
    fun <T> submit(c: Callable<T>): Future<T>
    fun shutdown()
    fun shutdownNow(): List<Runnable>
    fun awaitTermination(time: Long, unit: TimeUnit): Boolean
    fun <T> invokeAll(tasks: Collection<Callable<T>>): List<Future<T>> = tasks.map { submit(it) }.onEach { f -> try { f.get() } catch (_: ExecutionException) {} }
    val isShutdown: Boolean
    val isTerminated: Boolean
}
interface ScheduledExecutorService : ExecutorService {
    fun schedule(r: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*>
    fun scheduleAtFixedRate(r: Runnable, initial: Long, period: Long, unit: TimeUnit): ScheduledFuture<*>
    fun scheduleWithFixedDelay(r: Runnable, initial: Long, delay: Long, unit: TimeUnit): ScheduledFuture<*>
}

open class ThreadPoolExecutor(
    var corePoolSize: Int, var maximumPoolSize: Int, keepAlive: Long, unit: TimeUnit,
    val queue: BlockingQueue<Runnable> = LinkedBlockingQueue(), private val factory: ThreadFactory? = null, private val rejected: Any? = null,
) : Sync(), ScheduledExecutorService {
    private val keepNanos = unit.toNanos(keepAlive)
    private var threads = 0
    private var idle = 0
    private var down = false
    private val delayed = ArrayList<Delayed>()
    private val running = HashSet<Thread>()
    private val jobs = ArrayDeque<Runnable>()
    fun allowCoreThreadTimeOut(b: Boolean) {}
    override val isShutdown: Boolean get() = locked { down }
    override val isTerminated: Boolean get() = locked { down && threads == 0 }
    val activeCount: Int get() = locked { threads - idle }

    private inner class Delayed(val r: Runnable, var at: Long, val period: Long, val fixedRate: Boolean) : FutureTask<Unit>(Callable { r.run() }), ScheduledFuture<Unit> {
        fun fire() {
            if (period <= 0) run() else {
                if (isCancelled) return
                try { r.run() } catch (e: Throwable) { cancel(false); return }
                if (!isCancelled) this@ThreadPoolExecutor.locked {
                    at = if (fixedRate) at + period else java.lang.System.nanoTime() + period
                    if (!down) { delayed.add(this); this@ThreadPoolExecutor.c.broadcast() }
                }
            }
        }
    }

    override fun execute(command: Runnable) {
        locked {
            if (down) throw RejectedExecutionException("executor is shut down")
            jobs.addLast(command)
            grow()
            c.broadcast()
        }
    }
    private fun grow() {
        if (idle < jobs.size + (if (delayed.isEmpty()) 0 else 1) && threads < maxOf(1, if (maximumPoolSize > corePoolSize && corePoolSize == 0) maximumPoolSize else corePoolSize)) {
            threads++
            val body = Runnable { loop() }
            val t = factory?.newThread(body) ?: Thread(body, "pool-thread")
            running.add(t)
            t.start()
        }
    }
    private fun loop() {
        try {
            while (true) {
                var job: Runnable? = null
                var timed: Delayed? = null
                locked {
                    idle++
                    val end = java.lang.System.nanoTime() + maxOf(keepNanos, 5_000_000_000L)
                    while (job == null && timed == null) {
                        val now = java.lang.System.nanoTime()
                        job = jobs.removeFirstOrNull()
                        if (job != null) break
                        delayed.removeAll { it.isCancelled }
                        val next = delayed.minByOrNull { it.at }
                        if (next != null && next.at <= now) { delayed.remove(next); timed = next; break }
                        if (down && (next == null)) { idle--; return }
                        val until = if (next != null) next.at else if (threads > corePoolSize || corePoolSize == 0) end else Long.MAX_VALUE
                        if (until <= now) { idle--; return }
                        if (until == Long.MAX_VALUE) c.wait() else c.waitUntilDate(platform.Foundation.NSDate(timeIntervalSinceReferenceDate = platform.Foundation.NSDate().timeIntervalSinceReferenceDate + (until - now) / 1e9))
                    }
                    idle--
                    if (delayed.isNotEmpty() || jobs.isNotEmpty()) grow()
                }
                try { job?.run(); timed?.fire() } catch (e: Throwable) {
                    val h = Thread.getDefaultUncaughtExceptionHandler()
                    if (h != null) h.uncaughtException(Thread.currentThread(), e)
                }
            }
        } finally {
            locked { threads--; running.remove(Thread.currentThread()); c.broadcast() }
        }
    }
    override fun submit(r: Runnable): Future<*> = FutureTask(r, Unit).also { execute(it) }
    override fun <T> submit(c: Callable<T>): Future<T> = FutureTask(c).also { execute(it) }
    override fun shutdown() { locked { down = true; delayed.clear(); c.broadcast() } }
    override fun shutdownNow(): List<Runnable> {
        val (left, busy) = locked { down = true; delayed.clear(); val l = jobs.toList(); jobs.clear(); c.broadcast(); l to running.toList() }
        busy.forEach { it.interrupt() }
        return left
    }
    override fun awaitTermination(time: Long, unit: TimeUnit): Boolean = locked { waitFor(unit.toNanos(time).coerceAtLeast(0)) { threads == 0 } }
    private fun plan(d: Delayed): ScheduledFuture<*> { locked { if (!down) { delayed.add(d); grow(); c.broadcast() } }; return d }
    override fun schedule(r: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> = plan(Delayed(r, java.lang.System.nanoTime() + unit.toNanos(delay), 0, false))
    override fun scheduleAtFixedRate(r: Runnable, initial: Long, period: Long, unit: TimeUnit): ScheduledFuture<*> = plan(Delayed(r, java.lang.System.nanoTime() + unit.toNanos(initial), unit.toNanos(period), true))
    override fun scheduleWithFixedDelay(r: Runnable, initial: Long, delay: Long, unit: TimeUnit): ScheduledFuture<*> = plan(Delayed(r, java.lang.System.nanoTime() + unit.toNanos(initial), unit.toNanos(delay), false))
    class DiscardPolicy
    class DiscardOldestPolicy
    class CallerRunsPolicy
    class AbortPolicy
}

object Executors {
    fun newSingleThreadExecutor(f: ThreadFactory? = null): ExecutorService = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, factory = f)
    fun newFixedThreadPool(n: Int, f: ThreadFactory? = null): ExecutorService = ThreadPoolExecutor(n, n, 0, TimeUnit.SECONDS, factory = f)
    fun newCachedThreadPool(f: ThreadFactory? = null): ExecutorService = ThreadPoolExecutor(0, 64, 60, TimeUnit.SECONDS, factory = f)
    fun newSingleThreadScheduledExecutor(f: ThreadFactory? = null): ScheduledExecutorService = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, factory = f)
    fun newScheduledThreadPool(n: Int, f: ThreadFactory? = null): ScheduledExecutorService = ThreadPoolExecutor(n, n, 0, TimeUnit.SECONDS, factory = f)
}

interface BlockingQueue<E> : MutableCollection<E> {
    fun put(e: E)
    fun offer(e: E): Boolean
    fun offer(e: E, time: Long, unit: TimeUnit): Boolean
    fun take(): E
    fun poll(): E?
    fun poll(time: Long, unit: TimeUnit): E?
    fun peek(): E?
    fun remainingCapacity(): Int
    fun drainTo(c: MutableCollection<in E>): Int
}

open class LinkedBlockingQueue<E>(private val capacity: Int = Int.MAX_VALUE) : AbstractMutableCollection<E>(), BlockingQueue<E> {
    private val s = Sync()
    private val q = ArrayDeque<E>()
    override val size: Int get() = s.locked { q.size }
    override fun add(element: E): Boolean { if (!offer(element)) throw IllegalStateException("Queue full"); return true }
    override fun put(e: E) { s.locked { s.waitFor { q.size < capacity }; q.addLast(e); s.c.broadcast() } }
    override fun offer(e: E): Boolean = s.locked { if (q.size >= capacity) false else { q.addLast(e); s.c.broadcast(); true } }
    override fun offer(e: E, time: Long, unit: TimeUnit): Boolean = s.locked { if (!s.waitFor(unit.toNanos(time).coerceAtLeast(0)) { q.size < capacity }) false else { q.addLast(e); s.c.broadcast(); true } }
    override fun take(): E = s.locked { s.waitFor { q.isNotEmpty() }; q.removeFirst().also { s.c.broadcast() } }
    override fun poll(): E? = s.locked { q.removeFirstOrNull().also { s.c.broadcast() } }
    override fun poll(time: Long, unit: TimeUnit): E? = s.locked { if (s.waitFor(unit.toNanos(time).coerceAtLeast(0)) { q.isNotEmpty() }) q.removeFirst().also { s.c.broadcast() } else null }
    override fun peek(): E? = s.locked { q.firstOrNull() }
    override fun remainingCapacity(): Int = s.locked { capacity - q.size }
    override fun drainTo(c: MutableCollection<in E>): Int = s.locked { val n = q.size; c.addAll(q); q.clear(); s.c.broadcast(); n }
    override fun clear() { s.locked { q.clear(); s.c.broadcast() } }
    override fun remove(element: E): Boolean = s.locked { q.remove(element).also { s.c.broadcast() } }
    override fun contains(element: E): Boolean = s.locked { q.contains(element) }
    override fun iterator(): MutableIterator<E> = s.locked { q.toMutableList() }.let { snapshot ->
        object : MutableIterator<E> {
            private val it = snapshot.iterator(); private var last: E? = null
            override fun hasNext() = it.hasNext()
            override fun next(): E = it.next().also { last = it }
            override fun remove() { this@LinkedBlockingQueue.remove(last as E) }
        }
    }
}
class ArrayBlockingQueue<E>(capacity: Int, fair: Boolean = false) : LinkedBlockingQueue<E>(capacity)
class SynchronousQueue<E> : LinkedBlockingQueue<E>()
class LinkedBlockingDeque<E>(capacity: Int = Int.MAX_VALUE) : LinkedBlockingQueue<E>(capacity)
class PriorityBlockingQueue<E>(n: Int = 11, private val cmp: Comparator<in E>? = null) : LinkedBlockingQueue<E>()

class ConcurrentLinkedQueue<E>(items: Collection<E> = emptyList()) : AbstractMutableCollection<E>() {
    private val q = ArrayDeque(items)
    override val size: Int get() = synchronized(q) { q.size }
    override fun isEmpty(): Boolean = size == 0
    override fun add(element: E): Boolean = synchronized(q) { q.addLast(element); true }
    fun offer(e: E): Boolean = add(e)
    fun poll(): E? = synchronized(q) { q.removeFirstOrNull() }
    fun peek(): E? = synchronized(q) { q.firstOrNull() }
    override fun remove(element: E): Boolean = synchronized(q) { q.remove(element) }
    override fun clear() = synchronized(q) { q.clear() }
    override fun iterator(): MutableIterator<E> = synchronized(q) { q.toMutableList() }.iterator()
}
typealias ConcurrentLinkedDeque<E> = ConcurrentLinkedQueue<E>

class CopyOnWriteArrayList<E>(items: Collection<E> = emptyList()) : AbstractMutableList<E>() {
    @kotlin.concurrent.Volatile private var a: List<E> = items.toList()
    private val lock = Any()
    override val size: Int get() = a.size
    override fun get(index: Int): E = a[index]
    override fun add(index: Int, element: E) { synchronized(lock) { a = a.toMutableList().apply { add(index, element) } } }
    override fun add(element: E): Boolean { synchronized(lock) { a = a + element }; return true }
    override fun removeAt(index: Int): E = synchronized(lock) { val m = a.toMutableList(); val r = m.removeAt(index); a = m; r }
    override fun remove(element: E): Boolean = synchronized(lock) { val m = a.toMutableList(); val r = m.remove(element); a = m; r }
    override fun set(index: Int, element: E): E = synchronized(lock) { val m = a.toMutableList(); val r = m.set(index, element); a = m; r }
    override fun clear() { synchronized(lock) { a = emptyList() } }
    override fun iterator(): MutableIterator<E> = a.toMutableList().iterator()
    fun addIfAbsent(e: E): Boolean = synchronized(lock) { if (e in a) false else { a = a + e; true } }
}
class CopyOnWriteArraySet<E> : AbstractMutableSet<E>() {
    private val l = CopyOnWriteArrayList<E>()
    override val size: Int get() = l.size
    override fun add(element: E) = l.addIfAbsent(element)
    override fun remove(element: E) = l.remove(element)
    override fun contains(element: E) = l.contains(element)
    override fun clear() = l.clear()
    override fun iterator() = l.iterator()
}

interface ConcurrentMap<K, V> : MutableMap<K, V>

open class ConcurrentHashMap<K, V>(n: Int = 16, load: Float = 0.75f, level: Int = 16) : ConcurrentMap<K, V> {
    constructor(from: Map<K, V>) : this() { putAll(from) }
    private val lock = Any()
    private val m = HashMap<K, V>()
    override val size: Int get() = synchronized(lock) { m.size }
    override fun isEmpty(): Boolean = size == 0
    override fun containsKey(key: K): Boolean = synchronized(lock) { m.containsKey(key) }
    override fun containsValue(value: V): Boolean = synchronized(lock) { m.containsValue(value) }
    override fun get(key: K): V? = synchronized(lock) { m[key] }
    override fun put(key: K, value: V): V? = synchronized(lock) { m.put(key, value) }
    override fun remove(key: K): V? = synchronized(lock) { m.remove(key) }
    fun remove(key: K, value: V): Boolean = synchronized(lock) { if (m.containsKey(key) && m[key] == value) { m.remove(key); true } else false }
    override fun putAll(from: Map<out K, V>) { synchronized(lock) { m.putAll(from) } }
    override fun clear() { synchronized(lock) { m.clear() } }
    fun mappingCount(): Long = size.toLong()
    fun getOrDefault(key: K, default: V): V = get(key) ?: default
    fun putIfAbsent(key: K, value: V): V? = synchronized(lock) { m[key] ?: run { m[key] = value; null } }
    fun replace(key: K, value: V): V? = synchronized(lock) { if (m.containsKey(key)) m.put(key, value) else null }
    fun replace(key: K, old: V, new: V): Boolean = synchronized(lock) { if (m.containsKey(key) && m[key] == old) { m[key] = new; true } else false }
    fun computeIfAbsent(key: K, f: (K) -> V): V = synchronized(lock) { m[key] ?: f(key).also { if (it != null) m[key] = it } }
    fun computeIfPresent(key: K, f: (K, V & Any) -> V?): V? = synchronized(lock) { val o = m[key]; if (o == null) null else f(key, o).also { if (it == null) m.remove(key) else m[key] = it } }
    fun compute(key: K, f: (K, V?) -> V?): V? = synchronized(lock) { f(key, m[key]).also { if (it == null) m.remove(key) else m[key] = it } }
    fun merge(key: K, value: V & Any, f: (V & Any, V & Any) -> V?): V? = synchronized(lock) { val o = m[key]; val r = if (o == null) value else f(o, value); if (r == null) m.remove(key) else m[key] = r; r }
    private fun copy(): List<MutableMap.MutableEntry<K, V>> = synchronized(lock) { m.entries.map { Entry(it.key, it.value) } }
    private inner class Entry(override val key: K, private var v: V) : MutableMap.MutableEntry<K, V> {
        override val value: V get() = v
        override fun setValue(newValue: V): V { val o = v; v = newValue; this@ConcurrentHashMap[key] = newValue; return o }
        override fun equals(other: Any?) = other is Map.Entry<*, *> && other.key == key && other.value == v
        override fun hashCode() = key.hashCode() xor v.hashCode()
        override fun toString() = "$key=$v"
    }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = this@ConcurrentHashMap.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean { this@ConcurrentHashMap[element.key] = element.value; return true }
        override fun iterator() = walk { it }
    }
    override val keys: MutableSet<K> get() = object : AbstractMutableSet<K>() {
        override val size: Int get() = this@ConcurrentHashMap.size
        override fun add(element: K): Boolean = throw UnsupportedOperationException()
        override fun contains(element: K) = this@ConcurrentHashMap.containsKey(element)
        override fun remove(element: K): Boolean = synchronized(lock) { if (m.containsKey(element)) { m.remove(element); true } else false }
        override fun iterator() = walk { it.key }
    }
    override val values: MutableCollection<V> get() = object : AbstractMutableCollection<V>() {
        override val size: Int get() = this@ConcurrentHashMap.size
        override fun add(element: V): Boolean = throw UnsupportedOperationException()
        override fun iterator() = walk { it.value }
    }
    private fun <T> walk(f: (MutableMap.MutableEntry<K, V>) -> T): MutableIterator<T> = object : MutableIterator<T> {
        private val it = copy().iterator()
        private var last: MutableMap.MutableEntry<K, V>? = null
        override fun hasNext() = it.hasNext()
        override fun next(): T { val e = it.next(); last = e; return f(e) }
        override fun remove() { this@ConcurrentHashMap.remove(last!!.key) }
    }
    override fun equals(other: Any?) = other is Map<*, *> && synchronized(lock) { m == other }
    override fun hashCode() = synchronized(lock) { m.hashCode() }
    override fun toString() = synchronized(lock) { m.toString() }
    companion object {
        fun <K> newKeySet(): MutableSet<K> = java.util.SynchronizedSet(HashSet())
        fun <K> newKeySet(n: Int): MutableSet<K> = java.util.SynchronizedSet(HashSet())
    }
}
/** kotlin.collections.getOrPut for a concurrent map keeps the value that came first. */
inline fun <K, V> ConcurrentMap<K, V>.getOrPut(key: K, defaultValue: () -> V): V {
    this[key]?.let { return it }
    val made = defaultValue()
    return (this as ConcurrentHashMap<K, V>).putIfAbsent(key, made) ?: made
}

class ConcurrentSkipListSet<E>(cmp: Comparator<in E>? = null) : java.util.TreeSet<E>(cmp) {
    override fun add(element: E) = synchronized(this) { super.add(element) }
    override fun remove(element: E) = synchronized(this) { super.remove(element) }
    override fun iterator(): MutableIterator<E> = synchronized(this) { super.toSnapshot() }.iterator()
}

class CompletableFuture<T> : Sync(), Future<T> {
    private var done = false; private var v: T? = null; private var e: Throwable? = null
    fun complete(x: T): Boolean = locked { if (done) false else { v = x; done = true; c.broadcast(); true } }
    fun completeExceptionally(x: Throwable): Boolean = locked { if (done) false else { e = x; done = true; c.broadcast(); true } }
    override fun get(): T { locked { waitFor { done } }; e?.let { throw ExecutionException(it) }; return v as T }
    override fun get(time: Long, unit: TimeUnit): T { if (!locked { waitFor(unit.toNanos(time)) { done } }) throw TimeoutException(); e?.let { throw ExecutionException(it) }; return v as T }
    override fun cancel(mayInterrupt: Boolean) = completeExceptionally(CancellationException("cancelled"))
    override val isDone: Boolean get() = locked { done }
    override val isCancelled: Boolean get() = locked { e is CancellationException }
}

class ThreadLocalRandom { companion object { fun current(): kotlin.random.Random = kotlin.random.Random } }
private val unusedCounter = AtomicInteger()
