package kotlin.concurrent

import java.util.concurrent.locks.Lock
import java.util.concurrent.locks.ReentrantReadWriteLock

inline fun <T> Lock.withLock(action: () -> T): T {
    kotlin.contracts.contract { callsInPlace(action, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    lock()
    try { return action() } finally { unlock() }
}
inline fun <T> ReentrantReadWriteLock.read(action: () -> T): T = readLock().withLock(action)
inline fun <T> ReentrantReadWriteLock.write(action: () -> T): T = writeLock().withLock(action)

fun thread(start: Boolean = true, isDaemon: Boolean = false, contextClassLoader: Any? = null, name: String? = null, priority: Int = -1, block: () -> Unit): java.lang.Thread {
    val t = java.lang.Thread(java.lang.Runnable { block() }, name)
    if (isDaemon) t.isDaemon = true
    if (start) t.start()
    return t
}
