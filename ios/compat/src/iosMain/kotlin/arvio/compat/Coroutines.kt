@file:Suppress("unused", "INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package arvio.compat

import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.*
import kotlinx.coroutines.IO as realIO

/** Kotlin on iOS has no elements that travel from thread to thread with a coroutine. These dispatchers carry them. */
object Dispatchers {
    val Default: CoroutineDispatcher = Carrier(kotlinx.coroutines.Dispatchers.Default)
    val IO: CoroutineDispatcher = Carrier(kotlinx.coroutines.Dispatchers.realIO)
    val Main: MainCoroutineDispatcher = MainCarrier(kotlinx.coroutines.Dispatchers.Main)
    val Unconfined: CoroutineDispatcher get() = kotlinx.coroutines.Dispatchers.Unconfined
}
private fun carried(c: CoroutineContext, block: Runnable): Runnable {
    val l = c.fold(null as ArrayList<ThreadContextElement<Any?>>?) { a, e -> if (e is ThreadContextElement<*>) (a ?: ArrayList()).also { @Suppress("UNCHECKED_CAST") it.add(e as ThreadContextElement<Any?>) } else a } ?: return block
    return Runnable {
        val old = l.map { it.updateThreadContext(c) }
        try { block.run() } finally { for (i in l.indices.reversed()) l[i].restoreThreadContext(c, old[i]) }
    }
}
private class Carrier(private val d: CoroutineDispatcher, private val always: Boolean = false) : CoroutineDispatcher() {
    override fun isDispatchNeeded(context: CoroutineContext) = always || d.isDispatchNeeded(context)
    override fun dispatch(context: CoroutineContext, block: Runnable) = d.dispatch(context, carried(context, block))
    override fun limitedParallelism(parallelism: Int, name: String?): CoroutineDispatcher = Carrier(d.limitedParallelism(parallelism, name))
    override fun toString() = d.toString()
}
private class MainCarrier(private val d: MainCoroutineDispatcher) : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher by lazy { if (d.immediate === d) this else MainCarrier(d.immediate) }
    override fun isDispatchNeeded(context: CoroutineContext) = d.isDispatchNeeded(context)
    override fun dispatch(context: CoroutineContext, block: Runnable) = d.dispatch(context, carried(context, block))
    override fun toString() = d.toString()
}
/** withContext, which also puts thread elements in place right away. */
suspend fun <T> withContext(context: CoroutineContext, block: suspend CoroutineScope.() -> T): T {
    kotlin.contracts.contract { callsInPlace(block, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    if (!context.fold(false) { a, e -> a || e is ThreadContextElement<*> }) return kotlinx.coroutines.withContext(context, block)
    val d = (context[ContinuationInterceptor] ?: coroutineContext[ContinuationInterceptor]) as? CoroutineDispatcher ?: Dispatchers.Default
    return kotlinx.coroutines.withContext(context + Carrier(d, true), block)
}
