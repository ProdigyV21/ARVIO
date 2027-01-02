package dagger.hilt
import kotlin.reflect.KClass
annotation class InstallIn(vararg val value: KClass<*>)
annotation class EntryPoint
object EntryPoints { fun <T : Any> get(c: Any, k: java.lang.Class<T>): T = dagger.hilt.android.EntryPointAccessors.fromApplication(c as android.content.Context, k) }
