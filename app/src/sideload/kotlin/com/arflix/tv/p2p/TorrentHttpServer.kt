package com.arflix.tv.p2p

import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * libtorrent4j session + a minimal localhost HTTP server that streams one file of a torrent.
 * Pieces are fetched in order (sequential mode) with deadlines on a read-ahead window starting
 * at the requested byte, so seeks (HTTP Range) jump the queue. Only one torrent is kept at a
 * time and everything lives in [cacheDir], deleted on stop.
 */
internal class TorrentHttpServer(private val cacheDir: File) {
    private val session = SessionManager(false)
    private var serverSocket: ServerSocket? = null
    private val pool: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "arvio-p2p-http").apply { isDaemon = true }
    }
    @Volatile private var running = false
    @Volatile private var focused: Pair<String, Int>? = null

    @Volatile
    var baseUrl: String = ""
        private set

    fun start(timeoutMs: Long) {
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
        val settings = SettingsPack()
            .connectionsLimit(80)
            .activeDownloads(2)
        settings.setEnableDht(true)
        session.start(SessionParams(settings))
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!session.isRunning && System.currentTimeMillis() < deadline) Thread.sleep(50)
        check(session.isRunning) { "torrent session did not start" }
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        baseUrl = "http://127.0.0.1:${socket.localPort}"
        running = true
        pool.execute { acceptLoop(socket) }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        runCatching {
            SessionHandle(session.swig()).torrents().forEach { session.remove(it, SessionHandle.DELETE_FILES) }
        }
        runCatching { session.stop() }
        pool.shutdownNow()
        cacheDir.deleteRecursively()
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            pool.execute { runCatching { client.use { handle(it) } } }
        }
    }

    // ---------- HTTP ----------

    private fun handle(socket: Socket) {
        socket.soTimeout = 60_000
        val input = BufferedInputStream(socket.getInputStream())
        val out = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase(Locale.US)
        val target = parts[1]
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase(Locale.US)] = line.substring(colon + 1).trim()
        }
        val body = headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..65_536 }?.let { len ->
            val buf = ByteArray(len)
            var read = 0
            while (read < len) {
                val n = input.read(buf, read, len - read)
                if (n < 0) break
                read += n
            }
            String(buf, 0, read, Charsets.UTF_8)
        }.orEmpty()
        val path = target.substringBefore('?')
        val query = parseQuery(target.substringAfter('?', ""))
        when {
            path == "/echo" -> respond(out, 200, "text/plain", "ARVIO built-in torrent engine")
            path == "/stream" -> {
                val link = query["link"].orEmpty()
                if (link.isBlank()) return respond(out, 400, "text/plain", "missing link")
                val handle = addAndAwaitMetadata(link, 55_000)
                    ?: return respond(out, 504, "text/plain", "no metadata from peers")
                respond(out, 200, "audio/x-mpegurl", m3u(handle))
            }
            path.startsWith("/play/") -> {
                val hex = path.removePrefix("/play/").substringBefore('/').lowercase(Locale.US)
                val index = query["index"]?.toIntOrNull() ?: 1
                play(out, socket, hex, index, headers["range"], method == "HEAD")
            }
            path == "/torrents" -> {
                val hex = Regex("\"hash\"\\s*:\\s*\"([0-9a-fA-F]{40})\"").find(body)?.groupValues?.get(1)
                val handle = hex?.let { findHandle(it) }
                    ?: return respond(out, 404, "application/json", "{}")
                val st = handle.status()
                respond(
                    out, 200, "application/json",
                    "{\"hash\":\"${hex.lowercase(Locale.US)}\",\"active_peers\":${st.numPeers()}," +
                        "\"connected_seeders\":${st.numSeeds()},\"download_speed\":${st.downloadRate()}}"
                )
            }
            else -> respond(out, 404, "text/plain", "not found")
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }

    private fun parseQuery(q: String): Map<String, String> = q.split('&').filter { it.isNotEmpty() }.associate { kv ->
        val k = kv.substringBefore('=')
        val v = kv.substringAfter('=', "")
        decode(k) to decode(v)
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun respond(out: OutputStream, code: Int, type: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeHead(out, code, linkedMapOf("Content-Type" to type, "Content-Length" to bytes.size.toString()))
        out.write(bytes)
        out.flush()
    }

    private fun writeHead(out: OutputStream, code: Int, headers: Map<String, String>) {
        val reason = when (code) {
            200 -> "OK"; 206 -> "Partial Content"; 400 -> "Bad Request"; 404 -> "Not Found"
            416 -> "Range Not Satisfiable"; 504 -> "Gateway Timeout"; else -> "Error"
        }
        val sb = StringBuilder("HTTP/1.1 $code $reason\r\n")
        headers.forEach { (k, v) -> sb.append(k).append(": ").append(v).append("\r\n") }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    // ---------- torrents ----------

    private fun findHandle(hex: String): TorrentHandle? =
        runCatching { session.find(Sha1Hash.parseHex(hex.lowercase(Locale.US))) }.getOrNull()?.takeIf { it.isValid }

    /** Adds [link] (magnet, bare btih hash or .torrent URL) and waits for its metadata. */
    private fun addAndAwaitMetadata(link: String, timeoutMs: Long): TorrentHandle? {
        val trimmed = link.trim()
        val hash: Sha1Hash = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            val conn = URL(trimmed).openConnection().apply {
                connectTimeout = 10_000
                readTimeout = 20_000
            }
            val ti = TorrentInfo(conn.getInputStream().use { it.readBytes() })
            val h = ti.infoHash()
            keepOnly(h)
            if (findHandle(h.toHex()) == null) {
                session.download(ti, cacheDir, null, null, null, TorrentFlags.SEQUENTIAL_DOWNLOAD)
            }
            h
        } else {
            val bare = trimmed.removePrefix("urn:btih:").removePrefix("btih:")
            val magnet = if (trimmed.startsWith("magnet:", true)) trimmed else "magnet:?xt=urn:btih:$bare"
            val h = AddTorrentParams.parseMagnetUri(magnet).infoHashes.best
            keepOnly(h)
            session.download(magnet, cacheDir, TorrentFlags.SEQUENTIAL_DOWNLOAD)
            h
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (running && System.currentTimeMillis() < deadline) {
            val handle = findHandle(hash.toHex())
            if (handle != null && handle.status().hasMetadata()) {
                // Nothing downloads until a file is played.
                if (focused?.first != hash.toHex()) {
                    val n = handle.torrentFile()?.numFiles() ?: 0
                    handle.prioritizeFiles(Array(n) { Priority.IGNORE })
                }
                return handle
            }
            Thread.sleep(200)
        }
        return null
    }

    /** One torrent at a time: low-RAM TV boxes can't afford parallel swarms or caches. */
    private fun keepOnly(hash: Sha1Hash) {
        val keep = hash.toHex()
        SessionHandle(session.swig()).torrents().forEach { th ->
            if (th.isValid && th.infoHash().toHex() != keep) session.remove(th, SessionHandle.DELETE_FILES)
        }
        if (focused?.first != keep) focused = null
    }

    private fun m3u(handle: TorrentHandle): String {
        val ti = handle.torrentFile() ?: return "#EXTM3U\n"
        val fs = ti.files()
        val hex = handle.infoHash().toHex()
        val sb = StringBuilder("#EXTM3U\n")
        for (i in 0 until fs.numFiles()) {
            sb.append("#EXTINF:0,").append(fs.fileName(i)).append('\n')
            sb.append(baseUrl).append("/play/").append(hex).append("?index=").append(i + 1).append('\n')
        }
        return sb.toString()
    }

    private fun play(out: OutputStream, socket: Socket, hex: String, index: Int, range: String?, headOnly: Boolean) {
        val handle = findHandle(hex) ?: return respond(out, 404, "text/plain", "unknown torrent")
        val ti = handle.torrentFile() ?: return respond(out, 404, "text/plain", "no metadata")
        val fs = ti.files()
        val fi = index - 1
        if (fi !in 0 until fs.numFiles()) return respond(out, 404, "text/plain", "no such file")
        val size = fs.fileSize(fi)
        val fileOffset = fs.fileOffset(fi)
        val pieceLen = ti.pieceLength().toLong()
        val lastPiece = ((fileOffset + size - 1) / pieceLen).toInt()
        focus(handle, hex, fi, lastPiece)

        var start = 0L
        var end = size - 1
        val m = range?.let { Regex("bytes=(\\d*)-(\\d*)").find(it) }
        if (m != null) {
            val a = m.groupValues[1]
            val b = m.groupValues[2]
            if (a.isEmpty() && b.isNotEmpty()) {
                start = (size - b.toLong()).coerceAtLeast(0)
            } else {
                start = a.toLongOrNull() ?: 0L
                if (b.isNotEmpty()) end = minOf(b.toLong(), size - 1)
            }
            if (start >= size || start > end) {
                writeHead(out, 416, linkedMapOf("Content-Range" to "bytes */$size"))
                out.flush()
                return
            }
        }
        val headers = linkedMapOf(
            "Content-Type" to mimeType(fs.fileName(fi)),
            "Accept-Ranges" to "bytes",
            "Content-Length" to (end - start + 1).toString()
        )
        if (m != null) headers["Content-Range"] = "bytes $start-$end/$size"
        writeHead(out, if (m != null) 206 else 200, headers)
        if (headOnly) {
            out.flush()
            return
        }

        val file = File(fs.filePath(fi, handle.savePath()))
        val buffer = ByteArray(64 * 1024)
        var raf: RandomAccessFile? = null
        try {
            var pos = start
            while (pos <= end && running && !socket.isClosed) {
                val piece = ((fileOffset + pos) / pieceLen).toInt()
                prioritizeWindow(handle, piece, lastPiece, pieceLen)
                if (!awaitPiece(handle, piece, socket)) break
                val pieceEndInFile = (piece + 1).toLong() * pieceLen - fileOffset
                val chunkEnd = minOf(end + 1, pieceEndInFile)
                val f = raf ?: RandomAccessFile(file, "r").also { raf = it }
                f.seek(pos)
                while (pos < chunkEnd) {
                    val n = f.read(buffer, 0, minOf(buffer.size.toLong(), chunkEnd - pos).toInt())
                    if (n <= 0) return
                    out.write(buffer, 0, n)
                    pos += n
                }
            }
            out.flush()
        } finally {
            runCatching { raf?.close() }
        }
    }

    /** Only the played file downloads, in order; its last pieces early (MP4/MKV indexes). */
    private fun focus(handle: TorrentHandle, hex: String, fileIndex: Int, lastPiece: Int) {
        if (focused == hex to fileIndex) return
        focused = hex to fileIndex
        val n = handle.torrentFile()?.numFiles() ?: return
        handle.prioritizeFiles(Array(n) { if (it == fileIndex) Priority.DEFAULT else Priority.IGNORE })
        handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        handle.resume()
        for (p in maxOf(0, lastPiece - 1)..lastPiece) handle.setPieceDeadline(p, 1_500)
    }

    /** Deadlines on ~16 MB ahead of the read position so a seek is served first. */
    private fun prioritizeWindow(handle: TorrentHandle, piece: Int, lastPiece: Int, pieceLen: Long) {
        val window = (16L * 1024 * 1024 / pieceLen).toInt().coerceIn(4, 64)
        val stop = minOf(lastPiece, piece + window)
        for (p in piece..stop) {
            if (!handle.havePiece(p)) handle.setPieceDeadline(p, (p - piece) * 200)
        }
    }

    private fun awaitPiece(handle: TorrentHandle, piece: Int, socket: Socket): Boolean {
        val deadline = System.currentTimeMillis() + 120_000
        while (!handle.havePiece(piece)) {
            if (!running || socket.isClosed || !handle.isValid || System.currentTimeMillis() > deadline) return false
            Thread.sleep(50)
        }
        return true
    }

    private fun mimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts", "m2ts" -> "video/mp2t"
        "mpg", "mpeg" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "flv" -> "video/x-flv"
        else -> "application/octet-stream"
    }
}
