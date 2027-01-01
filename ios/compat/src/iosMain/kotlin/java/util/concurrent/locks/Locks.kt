@file:Suppress("unused")
package java.util.concurrent.locks

import java.lang.InterruptedException
import java.util.concurrent.TimeUnit
import platform.Foundation.*

/** Waiting that Thread.interrupt() can end. */
object Parking {
    private val table = NSLock()
    private val waiting = HashMap<java.lang.Thread, NSCondition>()

    internal fun register(t: java.lang.Thread, c: NSCondition?) {
        table.lock()
        if (c == null) waiting.remove(t) else waiting[t] = c
        table.unlock()
    }

    internal fun wake(t: java.lang.Thread) {
        table.lock()
        val c = waiting[t]
        table.unlock()
        if (c != null) {
            c.lock()
            c.broadcast()
            c.unlock()
        }
    }

    internal fun sleep(t: java.lang.Thread, millis: Long) {
        val c = NSCondition()
        c.lock()
        register(t, c)
        val end = java.lang.System.nanoTime() + millis * 1_000_000
        while (!t.isInterrupted) {
            val left = end - java.lang.System.nanoTime()
            if (left <= 0) break
            c.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left / 1e9))
        }
        register(t, null)
        c.unlock()
    }
}

/** A condition variable with its lock; the base of everything below. */
open class Sync {
    internal val c = NSCondition()
    internal inline fun <R> locked(block: () -> R): R {
        c.lock()
        try { return block() } finally { c.unlock() }
    }
    /** Call while holding the lock. Returns false when the time is over. nanos < 0 waits without end. */
    internal fun waitFor(nanos: Long = -1, interruptible: Boolean = true, ready: () -> Boolean): Boolean {
        if (ready()) return true
        if (nanos == 0L) return false
        val t = java.lang.Thread.currentThread()
        val end = if (nanos < 0) 0 else java.lang.System.nanoTime() + nanos
        Parking.register(t, c)
        try {
            while (!ready()) {
                if (interruptible && t.takeInterrupt()) throw InterruptedException()
                if (nanos < 0) c.wait() else {
                    val left = end - java.lang.System.nanoTime()
                    if (left <= 0) return false
                    c.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left / 1e9))
                }
            }
            return true
        } finally {
            Parking.register(t, null)
        }
    }
}

interface Lock {
    fun lock()
    fun unlock()
    fun tryLock(): Boolean
    fun tryLock(time: Long, unit: TimeUnit): Boolean
    fun lockInterruptibly() = lock()
    fun newCondition(): Condition
}

interface Condition {
    fun await()
    fun await(time: Long, unit: TimeUnit): Boolean
    fun awaitNanos(nanos: Long): Long
    fun signal()
    fun signalAll()
}

open class ReentrantLock(fair: Boolean = false) : Lock {
    private val s = Sync()
    private var owner: java.lang.Thread? = null
    private var holds = 0
    val isLocked: Boolean get() = s.locked { holds > 0 }
    val isHeldByCurrentThread: Boolean get() = s.locked { owner === java.lang.Thread.currentThread() }
    private fun take(n: Long, interruptible: Boolean, count: Int = 1): Boolean {
        val me = java.lang.Thread.currentThread()
        return s.locked {
            if (!s.waitFor(n, interruptible) { holds == 0 || owner === me }) false
            else { owner = me; holds += count; true }
        }
    }
    override fun lock() { take(-1, false) }
    override fun lockInterruptibly() { take(-1, true) }
    override fun tryLock(): Boolean = take(0, false)
    override fun tryLock(time: Long, unit: TimeUnit): Boolean = take(unit.toNanos(time).coerceAtLeast(0), true)
    override fun unlock() {
        s.locked {
            check(owner === java.lang.Thread.currentThread()) { "lock is not held" }
            if (--holds == 0) { owner = null; s.c.broadcast() }
        }
    }
    override fun newCondition(): Condition = object : Condition {
        private val w = Sync()
        private var turn = 0L
        private var wakes = 0
        private var sleepers = 0
        private fun doWait(nanos: Long): Boolean {
            val n = holds
            var ok = false
            w.c.lock()
            sleepers++
            val gen = turn
            s.locked { holds = 0; owner = null; s.c.broadcast() }
            try {
                ok = w.waitFor(nanos) { turn != gen || wakes > 0 }
                if (ok && turn == gen) wakes--
            } finally {
                sleepers--
                w.c.unlock()
                take(-1, false, n)
            }
            return ok
        }
        override fun await() { doWait(-1) }
        override fun await(time: Long, unit: TimeUnit): Boolean = doWait(unit.toNanos(time).coerceAtLeast(0))
        override fun awaitNanos(nanos: Long): Long {
            val end = java.lang.System.nanoTime() + nanos
            doWait(nanos.coerceAtLeast(0))
            return end - java.lang.System.nanoTime()
        }
        override fun signal() { w.locked { if (wakes < sleepers) wakes++; w.c.broadcast() } }
        override fun signalAll() { w.locked { turn++; wakes = 0; w.c.broadcast() } }
    }
}

class ReentrantReadWriteLock(fair: Boolean = false) {
    private val one = ReentrantLock()
    fun readLock(): Lock = one
    fun writeLock(): Lock = one
}

inline fun <T> Lock.withLockJvm(action: () -> T): T { lock(); try { return action() } finally { unlock() } }
