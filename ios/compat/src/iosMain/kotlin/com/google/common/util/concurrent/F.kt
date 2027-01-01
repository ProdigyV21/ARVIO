@file:Suppress("unused", "UNCHECKED_CAST")
package com.google.common.util.concurrent
import java.util.concurrent.Executor
interface ListenableFuture<V> : java.util.concurrent.Future<V> { fun addListener(listener: Runnable, executor: Executor) }
class SettableFuture<V> private constructor() : ListenableFuture<V> {
    private val lock = java.util.concurrent.CountDownLatch(1); private val calls = ArrayList<Pair<Runnable, Executor>>(); private var v: Any? = null; private var e: Throwable? = null; private var d = false; private var c = false
    private fun end(f: () -> Unit): Boolean { val l = synchronized(calls) { if (d) return false; f(); d = true; calls.toList().also { calls.clear() } }; lock.countDown(); l.forEach { (r, x) -> x.execute(r) }; return true }
    fun set(x: V) = end { v = x }; fun setException(x: Throwable) = end { e = x }; override fun cancel(mayInterruptIfRunning: Boolean) = end { c = true }
    override val isCancelled: Boolean get() = c; override val isDone: Boolean get() = d
    override fun get(): V { lock.await(); return out() }; override fun get(timeout: Long, unit: java.util.concurrent.TimeUnit): V { if (!lock.await(timeout, unit)) throw java.util.concurrent.TimeoutException(); return out() }
    private fun out(): V { if (c) throw java.util.concurrent.CancellationException(); e?.let { throw java.util.concurrent.ExecutionException(it) }; return v as V }
    override fun addListener(listener: Runnable, executor: Executor) { if (synchronized(calls) { if (!d) calls.add(listener to executor); !d }) return; executor.execute(listener) }
    companion object { fun <V> create() = SettableFuture<V>() }
}
object Futures { fun <V> immediateFuture(v: V): ListenableFuture<V> = SettableFuture.create<V>().also { it.set(v) }; fun immediateVoidFuture(): ListenableFuture<Nothing?> = immediateFuture(null); fun <V> immediateFailedFuture(e: Throwable): ListenableFuture<V> = SettableFuture.create<V>().also { it.setException(e) }; fun <V> immediateCancelledFuture(): ListenableFuture<V> = SettableFuture.create<V>().also { it.cancel(false) } }
object MoreExecutors { fun directExecutor(): Executor = object : Executor { override fun execute(command: Runnable) = command.run() } }
