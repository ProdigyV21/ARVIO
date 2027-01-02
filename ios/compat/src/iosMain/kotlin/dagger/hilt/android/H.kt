package dagger.hilt.android
annotation class AndroidEntryPoint
annotation class HiltAndroidApp
object EntryPointAccessors { @Suppress("UNCHECKED_CAST") fun <T : Any> fromApplication(c: android.content.Context, k: java.lang.Class<T>): T = arvio.compat.di.Di.graph.entryPoint(k.kclass) as T? ?: error("No entry point ${k.name}"); inline fun <reified T : Any> fromApplication(c: android.content.Context): T = fromApplication(c, java.lang.Class.of(T::class)) }
