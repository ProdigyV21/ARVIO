package com.arflix.tv.data.usenet

import com.arflix.tv.R
import com.arflix.tv.util.uiText
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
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

/** Replies that mean "this server doesn't have that article"; 451 is a takedown (DMCA). */
private val MISSING_CODES = setOf(420, 423, 430, 451)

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
                throw SSLPeerUnverifiedException(uiText("Certificate does not match %1\$s", R.string.usenet_err_certificate, config.host))
            }
            ssl
        } else plain
        socket = s
        input = BufferedInputStream(s.getInputStream(), 256 * 1024)
        output = s.getOutputStream()
        val greeting = readStatus()
        if (greeting.first != 200 && greeting.first != 201) {
            close()
            throw NntpException(greeting.first, uiText("Server refused connection: %1\$s", R.string.usenet_err_refused, greeting.second))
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
            in MISSING_CODES -> false
            else -> throw NntpException(code, "STAT failed: $text")
        }
    }

    /** The article body, dot-unstuffed, lines ending in CRLF. */
    fun body(messageId: String): ByteArray {
        val (code, text) = commandWithAuth("BODY <$messageId>")
        return when (code) {
            222 -> readMultiline()
            in MISSING_CODES -> throw NntpArticleMissingException(messageId)
            else -> throw NntpException(code, "BODY failed: $text")
        }
    }

    private fun commandWithAuth(line: String): Pair<Int, String> {
        val r = command(line)
        if ((r.first == 480 || r.first == 450) && !authenticated && config.username.isNotEmpty()) {
            authenticate()
            return command(line)
        }
        if (r.first == 480) throw NntpAuthException(uiText("Server requires a login", R.string.usenet_err_needs_login))
        return r
    }

    private fun command(line: String): Pair<Int, String> {
        output.write((line + "\r\n").toByteArray(Charsets.UTF_8))
        output.flush()
        return readStatus()
    }

    private fun readStatus(): Pair<Int, String> {
        val line = readLine() ?: throw IOException(uiText("Connection closed by server", R.string.usenet_err_closed))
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

/** A new connection was refused while others of the same pool work: the account's limit is reached. */
private class NntpConnectionLimitException(cause: IOException) : IOException(cause.message, cause)

/** Opening a connection timed out; trying again right away would only wait as long once more. */
private class NntpUnreachableException(host: String, cause: IOException) : IOException(uiText("%1\$s does not respond", R.string.usenet_err_silent, host), cause)

/**
 * Up to [UsenetServerConfig.connections] connections, opened on demand and reused. [withConnection]
 * blocks while all are busy. A connection that failed mid-command is thrown away, not reused.
 *
 * When the server refuses one more connection while others work, the account allows fewer than the
 * user filled in: the pool then makes do with the connections it has for [limitForMs].
 */
class NntpPool(
    val config: UsenetServerConfig,
    private val limitForMs: Long = 60_000L,
    private val factory: () -> NntpConnection = { NntpConnection(config) }
) : NntpArticleSource {
    private val size = config.connections.coerceIn(1, 50)
    private val permits = Semaphore(size, true)
    private val idle = ArrayBlockingQueue<NntpConnection>(size)
    private val closed = AtomicBoolean(false)
    /** Logged-in connections, busy or idle. */
    private val live = AtomicInteger(0)
    /** Permits held back since [limitedAt] because the server allows fewer connections. */
    private var heldBack = 0
    private var limitedAt = 0L

    fun <T> withConnection(block: (NntpConnection) -> T): T = withConnection(fresh = false, block)

    /** [fresh]: open a new connection in place of an idle one, which the server may have dropped. */
    private fun <T> withConnection(fresh: Boolean, block: (NntpConnection) -> T): T {
        if (closed.get()) throw IOException("Usenet connection pool closed")
        restoreLimit()
        if (!permits.tryAcquire(2, TimeUnit.MINUTES)) throw IOException(uiText("Usenet request failed", R.string.usenet_err_request))
        var conn: NntpConnection? = null
        var keepPermit = false
        try {
            val reused = idle.poll()
            if (reused != null && (fresh || !reused.isOpen)) drop(reused) else conn = reused
            if (conn == null) {
                val opened = factory()
                try {
                    opened.connect()
                } catch (e: IOException) {
                    opened.close()
                    if (e is NntpException && live.get() > 0) {
                        holdBackPermit()
                        keepPermit = true
                        throw NntpConnectionLimitException(e)
                    }
                    if (e is SocketTimeoutException) throw NntpUnreachableException(config.host, e)
                    throw e
                }
                live.incrementAndGet()
                conn = opened
            }
            val result = block(conn)
            if (!closed.get()) idle.offer(conn) else { live.decrementAndGet(); conn.quit() }
            conn = null
            return result
        } catch (e: NntpArticleMissingException) {
            // The connection itself is fine.
            conn?.let { if (!closed.get()) idle.offer(it) else drop(it) }
            conn = null
            throw e
        } finally {
            conn?.let { drop(it) }
            if (!keepPermit) permits.release()
        }
    }

    private fun drop(conn: NntpConnection) {
        live.decrementAndGet()
        conn.close()
    }

    private fun holdBackPermit() = synchronized(this) {
        heldBack++
        limitedAt = System.nanoTime()
    }

    private fun restoreLimit() = synchronized(this) {
        if (heldBack > 0 && System.nanoTime() - limitedAt > TimeUnit.MILLISECONDS.toNanos(limitForMs)) {
            permits.release(heldBack)
            heldBack = 0
        }
    }

    /** Fetches one article body, retrying on a fresh connection after a network error. */
    override fun body(messageId: String): ByteArray = retrying { it.body(messageId) }

    override fun stat(messageId: String): Boolean = retrying { it.stat(messageId) }

    private fun <T> retrying(block: (NntpConnection) -> T): T {
        var last: IOException? = null
        var failures = 0
        var fresh = false
        while (failures < 3) {
            try {
                return withConnection(fresh, block)
            } catch (e: NntpConnectionLimitException) {
                // Not a failure: wait for one of the working connections. Each round holds back a
                // permit, so this ends.
                last = e
                fresh = false
            } catch (e: NntpArticleMissingException) {
                throw e
            } catch (e: NntpAuthException) {
                throw e
            } catch (e: NntpUnreachableException) {
                throw e
            } catch (e: IOException) {
                if (closed.get()) throw e
                last = e
                failures++
                // After a pause every idle connection may be dead: don't spend the retries on them.
                fresh = true
            }
        }
        throw last ?: IOException(uiText("Usenet request failed", R.string.usenet_err_request))
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        while (true) {
            val c = idle.poll() ?: break
            live.decrementAndGet()
            Thread { c.quit() }.start()
        }
    }
}

/**
 * Several providers used as one: each article is asked of the providers in order (main providers
 * first, then backup/block accounts) until one has it. A provider that can't be reached is skipped
 * for [downForMs], longer each time it fails again, so a dead server doesn't hold up every article.
 */
class NntpProviderGroup(
    pools: List<NntpPool>,
    private val downForMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis
) : NntpArticleSource {
    private class Provider(val pool: NntpPool) {
        var downUntil = 0L
        var failures = 0
        /** One caller is trying the provider again after its time-out. */
        var probing = false
        var error: IOException? = null
    }

    /** Main providers in the user's order, then the backups in theirs. */
    val pools: List<NntpPool> = pools.filterNot { it.config.backup } + pools.filter { it.config.backup }
    private val providers = this.pools.map { Provider(it) }
    private val onlyBackups = this.pools.all { it.config.backup }

    init {
        require(this.pools.isNotEmpty()) { uiText("No Usenet provider set up", R.string.usenet_err_no_provider) }
    }

    override fun body(messageId: String): ByteArray = firstWith(messageId) { it.body(messageId) }

    /** False only when every main provider answered that it is gone; throws when one can't be asked. */
    override fun stat(messageId: String): Boolean = try {
        firstWith(messageId) { pool -> if (pool.stat(messageId)) true else throw NntpArticleMissingException(messageId) }
    } catch (e: NntpArticleMissingException) {
        false
    }

    private fun <T> firstWith(messageId: String, block: (NntpPool) -> T): T {
        val usable = providers.filter { claim(it) }
        var unreachable: IOException? = null
        // With every provider down there is nothing to lose by asking them anyway.
        for (p in usable.ifEmpty { providers }) {
            try {
                return block(p.pool).also { markUp(p) }
            } catch (e: NntpArticleMissingException) {
                markUp(p)
            } catch (e: IOException) {
                markDown(p, e)
                if (blocksVerdict(p)) unreachable = unreachable ?: e
            }
        }
        // "Missing" is only true if the main providers were asked; one that is being skipped may have it.
        if (unreachable == null && usable.isNotEmpty()) {
            unreachable = providers.filter { it !in usable && blocksVerdict(it) }
                .firstNotNullOfOrNull { p -> synchronized(p) { p.error } }
        }
        throw unreachable ?: NntpArticleMissingException(messageId)
    }

    private fun blocksVerdict(p: Provider) = onlyBackups || !p.pool.config.backup

    /** Whether to ask [p] now. When its time-out ends, one caller tries it; the rest keep skipping. */
    private fun claim(p: Provider): Boolean = synchronized(p) {
        if (p.failures == 0) return true
        val now = clock()
        if (now < p.downUntil) return false
        p.downUntil = now + downForMs
        p.probing = true
        true
    }

    private fun markUp(p: Provider) = synchronized(p) {
        p.failures = 0
        p.probing = false
        p.error = null
    }

    private fun markDown(p: Provider, e: IOException) = synchronized(p) {
        // Parallel downloads that fail together count as one failure.
        if (p.failures == 0 || p.probing) {
            p.failures = (p.failures + 1).coerceAtMost(5)
            p.probing = false
            p.downUntil = clock() + downForMs * (1L shl (p.failures - 1))
        }
        p.error = e
    }

    override fun close() {
        pools.forEach { it.close() }
    }
}
