package coil.disk
import okio.Path.Companion.toPath
object DiskCache { class Builder { private val b = coil3.disk.DiskCache.Builder(); fun directory(f: java.io.File) = apply { b.directory(f.absolutePath.toPath()) }; fun maxSizeBytes(n: Long) = apply { b.maxSizeBytes(n) }; fun maxSizePercent(p: Double) = apply { b.maxSizePercent(p) }; fun build(): coil3.disk.DiskCache = b.build() } }
