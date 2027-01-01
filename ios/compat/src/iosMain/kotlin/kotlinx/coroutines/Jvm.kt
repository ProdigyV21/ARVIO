@file:Suppress("unused", "INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
// The parts of coroutines that only exist on the JVM.
package kotlinx.coroutines

import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

interface ThreadContextElement<S> : CoroutineContext.Element { fun updateThreadContext(context: CoroutineContext): S; fun restoreThreadContext(context: CoroutineContext, oldState: S) }
private class LocalKey(private val l: Any) : CoroutineContext.Key<CoroutineContext.Element> { override fun equals(other: Any?) = other is LocalKey && other.l === l; override fun hashCode() = l.hashCode() }
fun <T> java.lang.ThreadLocal<T>.asContextElement(value: T = get()): ThreadContextElement<T> { val l = this; return object : AbstractCoroutineContextElement(LocalKey(l)), ThreadContextElement<T> {
    override fun updateThreadContext(context: CoroutineContext): T { val o = l.get(); l.set(value); return o }
    override fun restoreThreadContext(context: CoroutineContext, oldState: T) = l.set(oldState)
} }
fun Executor.asCoroutineDispatcher(): CoroutineDispatcher { val e = this; return object : CoroutineDispatcher() { override fun dispatch(context: CoroutineContext, block: Runnable) = e.execute(java.lang.Runnable { block.run() }) } }
fun ExecutorService.asCoroutineDispatcher(): CoroutineDispatcher = (this as Executor).asCoroutineDispatcher()
@OptIn(InternalCoroutinesApi::class)
/** Blocking work that stops waiting when the coroutine is cancelled. */
suspend fun <T> runInterruptible(context: CoroutineContext = EmptyCoroutineContext, block: () -> T): T = arvio.compat.withContext(context) {
    val t = java.lang.Thread.currentThread()
    val h = coroutineContext.job.invokeOnCompletion(onCancelling = true) { if (it != null) t.interrupt() }
    try { block() } catch (e: java.lang.InterruptedException) { throw CancellationException("Blocking call was interrupted due to parent cancellation", e) } finally { h.dispose(); java.lang.Thread.interrupted() }
}
