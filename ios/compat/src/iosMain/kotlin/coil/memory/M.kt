package coil.memory
typealias MemoryCache0 = coil3.memory.MemoryCache
object MemoryCache { class Builder(c: android.content.Context) { private val b = coil3.memory.MemoryCache.Builder(); fun maxSizeBytes(n: Int) = apply { b.maxSizeBytes(n.toLong()) }; fun maxSizePercent(p: Double) = apply { b.maxSizePercent(coil3.PlatformContext.INSTANCE, p) }; fun build(): coil3.memory.MemoryCache = b.build() } }
