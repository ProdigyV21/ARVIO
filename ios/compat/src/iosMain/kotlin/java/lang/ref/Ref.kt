package java.lang.ref

open class Reference<T : Any> internal constructor(private var weak: kotlin.native.ref.WeakReference<T>?, private var strong: T?) {
    open fun get(): T? = strong ?: weak?.get()
    open fun clear() { weak?.clear(); weak = null; strong = null }
}
open class WeakReference<T : Any>(value: T?) : Reference<T>(value?.let { kotlin.native.ref.WeakReference(it) }, null)
/** iOS has no memory-sensitive references, so these behave as weak ones. */
open class SoftReference<T : Any>(value: T?) : Reference<T>(value?.let { kotlin.native.ref.WeakReference(it) }, null)
