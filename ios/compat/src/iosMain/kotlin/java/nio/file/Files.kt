@file:Suppress("unused")
package java.nio.file

import java.io.File
import java.io.IOException

class Path(private val f: File) { fun toFile() = f; override fun toString() = f.path; fun resolve(s: String) = Path(File(f, s)) }
interface CopyOption
enum class StandardCopyOption : CopyOption { REPLACE_EXISTING, COPY_ATTRIBUTES, ATOMIC_MOVE }
open class AtomicMoveNotSupportedException(m: String? = null) : IOException(m)
open class NoSuchFileException(m: String? = null) : IOException(m)
object Files {
    fun move(a: Path, b: Path, vararg o: CopyOption): Path { if (!a.toFile().renameTo(b.toFile())) { if (!a.toFile().exists()) throw NoSuchFileException(a.toString()); throw IOException("Could not move $a") }; return b }
    fun copy(a: Path, b: Path, vararg o: CopyOption): Path { with(kotlin.io.Unit0) { a.toFile().copyToFile(b.toFile()) }; return b }
    fun copy(i: java.io.InputStream, b: Path, vararg o: CopyOption): Long = java.io.FileOutputStream(b.toFile()).use { i.transferTo(it) }
    fun deleteIfExists(a: Path) = a.toFile().delete()
    fun delete(a: Path) { if (!a.toFile().delete()) throw NoSuchFileException(a.toString()) }
    fun exists(a: Path) = a.toFile().exists()
    fun size(a: Path) = a.toFile().length()
    fun createDirectories(a: Path): Path { a.toFile().mkdirs(); return a }
}
