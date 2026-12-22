package com.arflix.tv.data.usenet

import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import kotlin.concurrent.thread

/** Test helpers: a yEnc encoder, an in-memory NNTP server, NZB and stored-RAR writers. */
object UsenetTestKit {

    fun crc32(data: ByteArray, off: Int = 0, len: Int = data.size): Long =
        CRC32().apply { update(data, off, len) }.value

    /** yEnc-encodes [data] (bytes [begin], [begin]+data.size) of a file of [fileSize] bytes. */
    fun yencEncode(
        data: ByteArray,
        name: String,
        fileSize: Long,
        part: Int? = null,
        total: Int? = null,
        begin: Long = 0,
        lineLength: Int = 128
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun line(s: String) = out.write((s + "\r\n").toByteArray(Charsets.ISO_8859_1))
        if (part != null) {
            line("=ybegin part=$part total=${total ?: part} line=$lineLength size=$fileSize name=$name")
            line("=ypart begin=${begin + 1} end=${begin + data.size}")
        } else {
            line("=ybegin line=$lineLength size=$fileSize name=$name")
        }
        var col = 0
        for ((i, b) in data.withIndex()) {
            var c = ((b.toInt() and 0xff) + 42) and 0xff
            val first = col == 0
            val last = col >= lineLength - 1 || i == data.lastIndex
            val critical = c == 0 || c == 10 || c == 13 || c == '='.code ||
                ((first || last) && (c == 9 || c == 32)) || (first && c == '.'.code)
            if (critical) {
                out.write('='.code); col++
                c = (c + 64) and 0xff
            }
            out.write(c); col++
            if (col >= lineLength) { out.write('\r'.code); out.write('\n'.code); col = 0 }
        }
        if (col > 0) { out.write('\r'.code); out.write('\n'.code) }
        val crc = java.lang.Long.toHexString(crc32(data))
        if (part != null) line("=yend size=${data.size} part=$part pcrc32=$crc") else line("=yend size=${data.size} crc32=$crc")
        return out.toByteArray()
    }

    /** Posts [data] as articles of [partSize] bytes into [server]; returns its NZB <file> entry. */
    fun post(server: FakeNntpServer, name: String, data: ByteArray, partSize: Int, idPrefix: String = name): NzbFile {
        val total = (data.size + partSize - 1) / partSize
        val segments = (0 until total).map { k ->
            val begin = k * partSize
            val chunk = data.copyOfRange(begin, minOf(data.size, begin + partSize))
            val body = yencEncode(chunk, name, data.size.toLong(), k + 1, total, begin.toLong())
            val id = "$idPrefix.$k@test"
            server.articles[id] = body
            NzbSegment(k + 1, body.size.toLong(), id)
        }
        return NzbFile("Test [1/1] - \"$name\" yEnc (1/$total)", "tester <t@t>", listOf("alt.binaries.test"), segments)
    }

    fun nzbXml(files: List<NzbFile>): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<!DOCTYPE nzb PUBLIC \"-//newzBin//DTD NZB 1.1//EN\" \"http://www.newzbin.com/DTD/nzb/nzb-1.1.dtd\">\n")
        sb.append("<nzb xmlns=\"http://www.newzbin.com/DTD/2003/nzb\">\n<head><meta type=\"title\">Test</meta></head>\n")
        files.forEach { f ->
            sb.append("<file poster=\"${f.poster.replace("<", "&lt;").replace(">", "&gt;")}\" date=\"1700000000\" subject=\"${f.subject.replace("\"", "&quot;")}\">\n")
            sb.append("<groups>").append(f.groups.joinToString("") { "<group>$it</group>" }).append("</groups>\n<segments>\n")
            f.segments.forEach { s -> sb.append("<segment bytes=\"${s.bytes}\" number=\"${s.number}\">${s.messageId}</segment>\n") }
            sb.append("</segments>\n</file>\n")
        }
        sb.append("</nzb>\n")
        return sb.toString().toByteArray()
    }

    // ---- stored RAR writers -------------------------------------------------------------------

    private fun vint(v: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var x = v
        do {
            var b = (x and 0x7f).toInt()
            x = x ushr 7
            if (x != 0L) b = b or 0x80
            out.write(b)
        } while (x != 0L)
        return out.toByteArray()
    }

    private fun le16(v: Int) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte())
    private fun le32(v: Long) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte(), ((v shr 16) and 0xff).toByte(), ((v shr 24) and 0xff).toByte())

    private fun rar5Block(header: ByteArray): ByteArray {
        val sized = vint(header.size.toLong()) + header
        return le32(crc32(sized)) + sized
    }

    /** RAR 5 volumes storing [data] as [name], [volumeData] bytes of it per volume. */
    fun rar5Volumes(name: String, data: ByteArray, volumeData: Int): List<ByteArray> {
        val n = maxOf(1, (data.size + volumeData - 1) / volumeData)
        return (0 until n).map { v ->
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))
            val archFlags = (if (n > 1) 0x0001L else 0L) or (if (v > 0) 0x0002L else 0L)
            out.write(rar5Block(vint(1) + vint(0) + vint(archFlags) + (if (v > 0) vint(v.toLong()) else ByteArray(0))))
            val chunk = data.copyOfRange(v * volumeData, minOf(data.size, (v + 1) * volumeData))
            val hFlags = 0x0002L or (if (v > 0) 0x0008L else 0L) or (if (v < n - 1) 0x0010L else 0L)
            val nameBytes = name.toByteArray()
            val fileHeader = vint(2) + vint(hFlags) + vint(chunk.size.toLong()) +
                vint(0x0004) + vint(data.size.toLong()) + vint(0x20) + le32(if (v == n - 1) crc32(data) else crc32(chunk)) +
                vint(0) + vint(0) + vint(nameBytes.size.toLong()) + nameBytes
            out.write(rar5Block(fileHeader))
            out.write(chunk)
            out.write(rar5Block(vint(5) + vint(0) + vint(if (v < n - 1) 1 else 0)))
            out.toByteArray()
        }
    }

    private fun rar4Block(typeAndRest: ByteArray): ByteArray {
        // typeAndRest = HEAD_TYPE .. end of header, with HEAD_SIZE already inside.
        val crc = (crc32(typeAndRest) and 0xffff).toInt()
        return le16(crc) + typeAndRest
    }

    /** RAR 4 (RAR 2.9 format) volumes storing [data] as [name]. */
    fun rar4Volumes(name: String, data: ByteArray, volumeData: Int, compressed: Boolean = false): List<ByteArray> {
        val n = maxOf(1, (data.size + volumeData - 1) / volumeData)
        return (0 until n).map { v ->
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00))
            val mainFlags = (if (n > 1) 0x0001 else 0) or (if (v == 0) 0x0100 else 0)
            out.write(rar4Block(byteArrayOf(0x73) + le16(mainFlags) + le16(13) + le16(0) + le32(0)))
            val chunk = data.copyOfRange(v * volumeData, minOf(data.size, (v + 1) * volumeData))
            val nameBytes = name.toByteArray()
            val flags = 0x8000 or (if (v > 0) 0x0001 else 0) or (if (v < n - 1) 0x0002 else 0)
            val crc = if (v == n - 1) crc32(data) else crc32(chunk)
            val headSize = 32 + nameBytes.size
            val body = byteArrayOf(0x74) + le16(flags) + le16(headSize) +
                le32(chunk.size.toLong()) + le32(data.size.toLong()) + byteArrayOf(2) + le32(crc) +
                le32(0x5A000000L) + byteArrayOf(29, if (compressed) 0x33 else 0x30) + le16(nameBytes.size) + le32(0x20) + nameBytes
            out.write(rar4Block(body))
            out.write(chunk)
            val endFlags = 0x4000 or (if (v < n - 1) 0x0001 else 0)
            out.write(rar4Block(byteArrayOf(0x7B) + le16(endFlags) + le16(7)))
            out.toByteArray()
        }
    }
}

/** A minimal NNTP server: greeting, AUTHINFO, STAT, BODY, QUIT. */
class FakeNntpServer(
    private val username: String? = null,
    private val password: String? = null,
    /** Logins the account allows at once; one more is refused with 502, like real providers do. */
    @Volatile var maxLogins: Int = Int.MAX_VALUE
) : AutoCloseable {
    private val sockets = ConcurrentHashMap.newKeySet<Socket>()

    /** Hangs up on everyone, as servers do with connections that sat idle. */
    fun dropConnections() = sockets.forEach { runCatching { it.close() } }

    val articles = ConcurrentHashMap<String, ByteArray>()
    val bodyRequests = AtomicInteger(0)
    val openConnections = AtomicInteger(0)
    val maxConnections = AtomicInteger(0)
    private val server = ServerSocket(0)
    val port: Int get() = server.localPort
    @Volatile private var running = true

    init {
        thread(isDaemon = true, name = "fake-nntp") {
            while (running) {
                val s = try { server.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { handle(s) }
            }
        }
    }

    private fun handle(socket: Socket) {
        val now = openConnections.incrementAndGet()
        maxConnections.accumulateAndGet(now) { a, b -> maxOf(a, b) }
        sockets += socket
        socket.use { s ->
            val input = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
            val out = s.getOutputStream()
            fun send(line: String) { out.write((line + "\r\n").toByteArray(Charsets.ISO_8859_1)); out.flush() }
            if (now > maxLogins) { send("502 too many connections"); return@use }
            send("200 fake news server ready")
            var user: String? = null
            var authed = username == null
            while (true) {
                val line = try { input.readLine() } catch (_: Exception) { null } ?: break
                val parts = line.split(' ', limit = 3)
                when (parts[0].uppercase()) {
                    "AUTHINFO" -> when (parts.getOrNull(1)?.uppercase()) {
                        "USER" -> { user = parts.getOrNull(2); send("381 password required") }
                        "PASS" -> if (user == username && parts.getOrNull(2) == password) { authed = true; send("281 ok") } else send("481 bad login")
                        else -> send("501 syntax")
                    }
                    "STAT", "BODY" -> {
                        if (!authed) { send("480 auth required"); continue }
                        val id = parts.getOrNull(1)?.trim()?.removePrefix("<")?.removeSuffix(">").orEmpty()
                        val body = articles[id]
                        if (body == null) { send("430 no such article"); continue }
                        if (parts[0].equals("STAT", true)) { send("223 0 <$id>"); continue }
                        bodyRequests.incrementAndGet()
                        val buf = ByteArrayOutputStream()
                        buf.write("222 0 <$id>\r\n".toByteArray())
                        // Dot-stuff lines that start with '.'.
                        var lineStart = true
                        for (b in body) {
                            if (lineStart && b == '.'.code.toByte()) buf.write('.'.code)
                            buf.write(b.toInt())
                            lineStart = b == '\n'.code.toByte()
                        }
                        buf.write(".\r\n".toByteArray())
                        out.write(buf.toByteArray()); out.flush()
                    }
                    "QUIT" -> { send("205 bye"); break }
                    else -> send("500 unknown command")
                }
            }
        }
        sockets -= socket
        openConnections.decrementAndGet()
    }

    override fun close() {
        running = false
        server.close()
    }
}
