@file:Suppress("DEPRECATION")
package javax.net.ssl

import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import kotlinx.cinterop.*
import platform.Security.*
import platform.posix.size_tVar

abstract class SSLSocket : Socket() {
    abstract fun startHandshake()
    abstract val session: SSLSession
    open var sslParameters: SSLParameters = SSLParameters()
    open var enabledProtocols: Array<String> = arrayOf("TLSv1.2")
    open val supportedProtocols: Array<String> get() = arrayOf("TLSv1.2")
    open var useClientMode = true
}

/** TLS on a plain socket, with what iOS has for that. */
internal class TlsSocket(private var raw: Socket?, private var host: String?, private val trustAll: Boolean) : SSLSocket() {
    private var ctx: SSLContextRef? = null
    private var self: StableRef<TlsSocket>? = null
    private val starting = java.util.concurrent.locks.ReentrantLock()
    private var stands = false
    private val reading = java.util.concurrent.locks.ReentrantLock()
    private val writing = java.util.concurrent.locks.ReentrantLock()
    private var error: Exception? = null
    private var gone = false
    override val session = object : SSLSession { override val peerHost get() = host; override val protocol get() = "TLSv1.2" }
    override var soTimeout: Int
        get() = raw?.soTimeout ?: super.soTimeout
        set(v) { super.soTimeout = v; raw?.soTimeout = v }
    override val isConnected get() = raw?.isConnected == true
    override val isClosed get() = gone
    override fun connect(s: java.net.SocketAddress, timeout: Int) { val r = Socket(); r.soTimeout = super.soTimeout; r.connect(s, timeout); raw = r; if (host == null) host = (s as java.net.InetSocketAddress).hostName }

    /** The reader and the writer may both come first; the other one waits until the connection stands. */
    override fun startHandshake() { starting.lock(); try { if (!stands) { handshake(); stands = true } } finally { starting.unlock() } }
    private fun handshake() {
        if (gone) throw SocketException("Socket closed")
        val r = raw ?: throw SocketException("Socket is not connected")
        val c = SSLCreateContext(null, SSLProtocolSide.kSSLClientSide, SSLConnectionType.kSSLStreamType) ?: throw SSLException("no TLS")
        val me = StableRef.create(this); self = me; ctx = c
        SSLSetIOFuncs(c, staticCFunction { p, d, n -> p!!.asStableRef<TlsSocket>().get().pull(d!!.reinterpret(), n!!) }, staticCFunction { p, d, n -> p!!.asStableRef<TlsSocket>().get().push(d!!.reinterpret(), n!!) })
        SSLSetConnection(c, me.asCPointer())
        SSLSetProtocolVersionMin(c, kTLSProtocol12)
        host?.let { SSLSetPeerDomainName(c, it, it.encodeToByteArray().size.convert()) }
        if (trustAll) SSLSetSessionOption(c, kSSLSessionOptionBreakOnServerAuth, true)
        while (true) { val e = SSLHandshake(c); if (e == 0) break; if (e == -9841 && trustAll) continue; val x = error; error = null; close(); throw x ?: SSLHandshakeException("TLS handshake with $host failed ($e)") }
    }
    private val ins by lazy { raw!!.getInputStream() }
    private val outs by lazy { raw!!.getOutputStream() }
    /** SSL wants all the bytes it asks for, or to hear that there are no more. */
    private fun pull(d: CPointer<ByteVar>, n: CPointer<size_tVar>): Int {
        val want = n.pointed.value.toInt(); val b = ByteArray(want); var k = 0
        try { while (k < want) { val x = ins.read(b, k, want - k); if (x < 0) break; k += x } } catch (e: SocketTimeoutException) { error = e } catch (e: Exception) { error = e; give(d, b, k); n.pointed.value = k.convert(); return -9806 }
        give(d, b, k); n.pointed.value = k.convert()
        return if (k == want) 0 else if (error is SocketTimeoutException) -9803 else -9805
    }
    private fun give(d: CPointer<ByteVar>, b: ByteArray, k: Int) { if (k > 0) b.usePinned { platform.posix.memcpy(d, it.addressOf(0), k.convert()) } }
    private fun push(d: CPointer<ByteVar>, n: CPointer<size_tVar>): Int = try { outs.write(d.readBytes(n.pointed.value.toInt())); 0 } catch (e: Exception) { error = e; n.pointed.value = 0u; -9806 }

    override fun getInputStream(): InputStream = object : InputStream() {
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            startHandshake(); reading.lock()
            try { memScoped {
                val n = alloc<size_tVar>()
                while (true) {
                    val e = b.usePinned { SSLRead(ctx ?: throw SocketException("Socket closed"), it.addressOf(off), len.convert(), n.ptr) }
                    if (n.value > 0u) return n.value.toInt()
                    if (gone) throw SocketException("Socket closed")
                    if (e == -9803) { error = null; throw SocketTimeoutException("Read timed out") }
                    if (e == -9805 || e == -9816) return -1
                    if (e != 0) { val x = error; error = null; throw x ?: SSLException("TLS read failed ($e)") }
                }
            } } finally { reading.unlock() }
            @Suppress("UNREACHABLE_CODE") return -1
        }
        override fun available(): Int = memScoped { val n = alloc<size_tVar>(); ctx?.let { SSLGetBufferedReadSize(it, n.ptr) }; n.value.toInt() }
        override fun close() = this@TlsSocket.close()
    }
    override fun getOutputStream(): OutputStream = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len == 0) return
            startHandshake(); writing.lock()
            try { memScoped { val n = alloc<size_tVar>(); var k = 0; b.usePinned { while (k < len) { val e = SSLWrite(ctx ?: throw SocketException("Socket closed"), it.addressOf(off + k), (len - k).convert(), n.ptr); k += n.value.toInt(); if (e != 0) { val x = error; error = null; throw x ?: SSLException("TLS write failed ($e)") } } } } } finally { writing.unlock() }
        }
        override fun close() = this@TlsSocket.close()
    }
    override fun close() {
        if (gone) return
        gone = true; raw?.close()
        // Closing the socket ends a running read, after that nobody uses the context any more.
        starting.lock(); reading.lock(); writing.lock()
        try { ctx?.let { platform.CoreFoundation.CFRelease(it) }; ctx = null; self?.dispose(); self = null } finally { writing.unlock(); reading.unlock(); starting.unlock() }
    }
}
