@file:Suppress("unused")
package dagger
import kotlin.reflect.KClass
annotation class Module(val includes: Array<KClass<*>> = [], val subcomponents: Array<KClass<*>> = [])
annotation class Provides
annotation class Binds
annotation class BindsOptionalOf
fun interface Lazy<T> { fun get(): T }
/** Made once, when first asked for. */
class LazyOf<T>(f: () -> T) : Lazy<T>, javax.inject.Provider<T> { private val v = lazy(f); override fun get(): T = v.value }
