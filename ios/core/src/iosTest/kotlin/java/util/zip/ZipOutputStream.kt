package java.util.zip

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Makes a zip without packing anything smaller; the app itself only reads them. */
class ZipOutputStream(private val out: OutputStream) : java.io.Closeable {
    private val list = ByteArrayOutputStream(); private var name = ByteArray(0); private var data = ByteArrayOutputStream(); private var at = 0; private var count = 0
    private fun OutputStream.le(n: Long, bytes: Int) = repeat(bytes) { write((n shr (8 * it)).toInt() and 255) }
    fun putNextEntry(e: ZipEntry) { name = e.name.encodeToByteArray(); data = ByteArrayOutputStream() }
    fun write(b: ByteArray) = data.write(b)
    fun closeEntry() {
        val b = data.toByteArray(); val crc = CRC32().also { it.update(b, 0, b.size) }.getValue()
        fun OutputStream.common() { le(10, 2); le(0, 2); le(0, 2); le(0, 4); le(crc, 4); le(b.size.toLong(), 4); le(b.size.toLong(), 4); le(name.size.toLong(), 2); le(0, 2) }
        val start = at; val h = ByteArrayOutputStream(); h.le(0x04034b50, 4); h.common(); h.write(name); h.write(b); out.write(h.toByteArray()); at += h.size()
        list.le(0x02014b50, 4); list.le(10, 2); list.common(); list.le(0, 2); list.le(0, 2); list.le(0, 2); list.le(0, 4); list.le(start.toLong(), 4); list.write(name); count++
    }
    override fun close() {
        out.write(list.toByteArray()); val h = ByteArrayOutputStream(); h.le(0x06054b50, 4); h.le(0, 4); h.le(count.toLong(), 2); h.le(count.toLong(), 2); h.le(list.size().toLong(), 4); h.le(at.toLong(), 4); h.le(0, 2); out.write(h.toByteArray()); out.close()
    }
}
