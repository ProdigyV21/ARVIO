package com.arflix.tv.data.usenet

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * A Usenet provider (news server) account. [backup] marks a block/fill account: it is only asked
 * for articles the other providers are missing, so it doesn't eat into a block account's data.
 */
data class UsenetServerConfig(
    val host: String = "",
    val port: Int = 563,
    val ssl: Boolean = true,
    val username: String = "",
    val password: String = "",
    val connections: Int = 8,
    val backup: Boolean = false
) {
    val isComplete: Boolean get() = host.isNotBlank() && port in 1..65535
}

/** Where article bodies come from: one provider ([NntpPool]) or several ([NntpProviderGroup]). */
interface NntpArticleSource : Closeable {
    /** The article body; throws [NntpArticleMissingException] when no provider has it. */
    fun body(messageId: String): ByteArray
    fun stat(messageId: String): Boolean
}

open class NntpException(val code: Int, message: String) : IOException(message)
class NntpArticleMissingException(messageId: String) : NntpException(430, "Article missing: <$messageId>")
class NntpAuthException(message: String) : NntpException(481, message)

/**
 * One NNTP connection (RFC 3977, AUTHINFO from RFC 4643). Blocking; use from an IO thread and from
 * one thread at a time — [NntpPool] hands connections out.
 */
class NntpConnection(
    private val config: UsenetServerConfig,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    private val sslSocketFactory: SSLSocketFactory? = null
) : Closeable {
    private var socket: Socket? = null
    private lateinit var input: InputStream
    private lateinit var output: OutputStream
    private var authenticated = false
    val isOpen: Boolean get() = socket?.isClosed == false

    fun connect() {
        val plain = Socket()
        plain.connect(InetSocketAddress(config.host, config.port), connectTimeoutMs)
        plain.soTimeout = readTimeoutMs
        plain.tcpNoDelay = true
        plain.receiveBufferSize = 512 * 1024
        val s: Socket = if (config.ssl) {
            val factory = sslSocketFactory ?: (SSLSocketFactory.getDefault() as SSLSocketFactory)
            val ssl = factory.createSocket(plain, config.host, config.port, true) as SSLSocket
            ssl.soTimeout = readTimeoutMs
            ssl.startHandshake()
            // SSLSocket checks the chain but not the host name. (SSLParameters'
            // endpointIdentificationAlgorithm would, but needs API 24; the app supports 23.)
            if (sslSocketFactory == null &&
                !HttpsURLConnection.getDefaultHostnameVerifier().verify(config.host, ssl.session)
            ) {
                runCatching { ssl.close() }
                throw SSLPeerUnverifiedException("Certificate does not match ${config.host}")
            }
            ssl
        } else plain
        socket = s
        input = BufferedInputStream(s.getInputStream(), 256 * 1024)
        output = s.getOutputStream()
        val greeting = readStatus()
        if (greeting.first != 200 && greeting.first != 201) {
            close()
            throw NntpException(greeting.first, "Server refused connection: ${greeting.second}")
        }
        if (config.username.isNotEmpty()) authenticate()
    }

    private fun authenticate() {
        var (code, text) = command("AUTHINFO USER ${config.username}")
        if (code == 381) {
            val r = command("AUTHINFO PASS ${config.password}")
            code = r.first; text = r.second
        }
        if (code != 281) {
            close()
            throw NntpAuthException("Login refused ($code): $text")
        }
        authenticated = true
    }

    /** Checks the article exists without downloading it. */
    fun stat(messageId: String): Boolean {
        val (code, text) = commandWithAuth("STAT <$messageId>")
        return when (code) {
            223 -> true
            430, 423 -> false
            else -> throw NntpException(code, "STAT failed: $text")
        }
    }

    /** The article body, dot-unstuffed, lines ending in CRLF. */
    fun body(messageId: String): ByteArray {
        val (code, text) = commandWithAuth("BODY <$messageId>")
        return when (code) {
            222 -> readMultiline()
            430, 423 -> throw NntpArticleMissingException(messageId)
            else -> throw NntpException(code, "BODY failed: $text")
        }
    }

    private fun commandWithAuth(line: String): Pair<Int, String> {
        val r = command(line)
        if ((r.first == 480 || r.first == 450) && !authenticated && config.username.isNotEmpty()) {
            authenticate()
            return command(line)
        }
        if (r.first == 480) throw NntpAuthException("Server requires a login")
        return r
    }

    private fun command(line: String): Pair<Int, String> {
        output.write((line + "\r\n").toByteArray(Charsets.UTF_8))
        output.flush()
        return readStatus()
    }

    private fun readStatus(): Pair<Int, String> {
        val line = readLine() ?: throw IOException("Connection closed by server")
        val text = String(line, Charsets.ISO_8859_1)
        val code = text.take(3).toIntOrNull() ?: throw IOException("Bad NNTP response: $text")
        return code to text.drop(4)
    }

    private val lineBuf = ByteArrayOutputStream(256)

    /** One line without its CRLF, or null at end of stream. */
    private fun readLine(): ByteArray? {
        lineBuf.reset()
        while (true) {
            val b = input.read()
            if (b < 0) return if (lineBuf.size() == 0) null else lineBuf.toByteArray()
            if (b == '\n'.code) {
                val bytes = lineBuf.toByteArray()
                return if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.copyOf(bytes.size - 1) else bytes
            }
            lineBuf.write(b)
        }
    }

    /** Reads up to the lone "." line. Works on a raw buffer: article bodies are ~0.5-1 MB. */
    private fun readMultiline(): ByteArray {
        val out = ByteArrayOutputStream(800 * 1024)
        val buf = ByteArray(64 * 1024)
        // State across buffer reads: are we at the start of a line, and how far into ".\r\n".
        var lineStart = true
        var pendingDot = false
        var pendingDotCr = false
        while (true) {
            val n = input.read(buf)
            if (n < 0) throw IOException("Connection closed inside an article")
            var k = 0
            while (k < n) {
                val b = buf[k]
                if (pendingDotCr) {
                    if (b == '\n'.code.toByte()) {
                        // ".\r\n" — end of article. Anything left in the buffer belongs to no one
                        // (we send one command at a time), so it is safe to drop.
                        return out.toByteArray()
                    }
                    // "." CR then something else: keep it as data.
                    out.write('\r'.code); pendingDotCr = false; lineStart = false
                    continue
                }
                if (pendingDot) {
                    pendingDot = false
                    when (b) {
                        '\r'.code.toByte() -> { pendingDotCr = true; k++; continue }
                        '.'.code.toByte() -> { out.write('.'.code); lineStart = false; k++; continue } // ".." -> "."
                        else -> { lineStart = false; continue } // a lone leading dot (non-conforming): drop it
                    }
                }
                if (lineStart && b == '.'.code.toByte()) {
                    pendingDot = true
                    k++
                    continue
                }
                out.write(b.toInt())
                lineStart = b == '\n'.code.toByte()
                k++
            }
        }
    }

    fun quit() {
        runCatching { if (isOpen) command("QUIT") }
        close()
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
    }
}

/**
 * Up to [UsenetServerConfig.connections] connections, opened on demand and reused. [withConnection]
 * blocks while all are busy. A connection that failed mid-command is thrown away, not reused.
 */
class NntpPool(
    val config: UsenetServerConfig,
    private val factory: () -> NntpConnection = { NntpConnection(config) }
) : NntpArticleSource {
    private val size = config.connections.coerceIn(1, 50)
    private val permits = Semaphore(size, true)
    private val idle = ArrayBlockingQueue<NntpConnection>(size)
    private val closed = AtomicBoolean(false)

    fun <T> withConnection(block: (NntpConnection) -> T): T {
        if (closed.get()) throw IOException("Usenet connection pool closed")
        if (!permits.tryAcquire(2, TimeUnit.MINUTES)) throw IOException("No free Usenet connection")
        var conn: NntpConnection? = null
        try {
            conn = idle.poll()?.takeIf { it.isOpen } ?: factory().also { it.connect() }
            val result = block(conn)
            if (!closed.get()) idle.offer(conn) else conn.quit()
            conn = null
            return result
        } catch (e: NntpArticleMissingException) {
            // The connection itself is fine.
            conn?.let { if (!closed.get()) idle.offer(it) else it.close() }
            conn = null
            throw e
        } finally {
            conn?.close()
            permits.release()
        }
    }

    /** Fetches one article body, retrying once on a fresh connection after a network error. */
    override fun body(messageId: String): ByteArray = retrying { it.body(messageId) }

    override fun stat(messageId: String): Boolean = retrying { it.stat(messageId) }

    private fun <T> retrying(block: (NntpConnection) -> T): T {
        var last: IOException? = null
        repeat(3) {
            try {
                return withConnection(block)
            } catch (e: NntpArticleMissingException) {
                throw e
            } catch (e: NntpAuthException) {
                throw e
            } catch (e: IOException) {
                if (closed.get()) throw e
                last = e
            }
        }
        throw last ?: IOException("Usenet request failed")
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        while (true) {
            val c = idle.poll() ?: break
            Thread { c.quit() }.start()
        }
    }
}

/**
 * Several providers used as one: each article is asked of the providers in order (main providers
 * first, then backup/block accounts) until one has it. A provider that fails with a connection or
 * login error is skipped for [downForMs] so a dead server doesn't slow every article down.
 */
class NntpProviderGroup(
    pools: List<NntpPool>,
    private val downForMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis
) : NntpArticleSource {
    /** Main providers in the user's order, then the backups in theirs. */
    val pools: List<NntpPool> = pools.filterNot { it.config.backup } + pools.filter { it.config.backup }
    private val downUntil = LongArray(this.pools.size)

    init {
        require(this.pools.isNotEmpty()) { "No Usenet provider" }
    }

    override fun body(messageId: String): ByteArray = firstWith(messageId) { it.body(messageId) }

    override fun stat(messageId: String): Boolean = try {
        firstWith(messageId) { pool -> if (pool.stat(messageId)) true else throw NntpArticleMissingException(messageId) }
    } catch (e: NntpArticleMissingException) {
        false
    }

    private fun <T> firstWith(messageId: String, block: (NntpPool) -> T): T {
        var error: IOException? = null
        var tried = 0
        val now = clock()
        for (pass in 0..1) {
            pools.forEachIndexed { i, pool ->
                // Skip providers that just failed; only when every provider is down, try them anyway.
                val down = synchronized(downUntil) { downUntil[i] > now }
                if (down != (pass == 1)) return@forEachIndexed
                tried++
                try {
                    return block(pool)
                } catch (e: NntpArticleMissingException) {
                    // Try the next provider.
                } catch (e: IOException) {
                    synchronized(downUntil) { downUntil[i] = clock() + downForMs }
                    error = e
                }
            }
            if (tried > 0) break
        }
        throw error ?: NntpArticleMissingException(messageId)
    }

    override fun close() {
        pools.forEach { it.close() }
    }
}
