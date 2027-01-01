@file:Suppress("unused")
package java.net

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.cinterop.*
import platform.darwin.*
import platform.posix.*

private fun bytesOf(p: COpaquePointer, n: Int) = ByteArray(n).also { b -> b.usePinned { memcpy(it.addressOf(0), p, n.convert()) } }

open class InetAddress internal constructor(val address: ByteArray, private val host: String?) {
    val hostAddress: String? get() = text(address)
    val hostName: String get() = host ?: text(address)
    val canonicalHostName: String get() = hostName
    private fun u(i: Int) = address[i].toInt() and 0xff
    val isLoopbackAddress: Boolean get() = if (address.size == 4) u(0) == 127 else address.dropLast(1).all { it == 0.toByte() } && u(15) == 1
    val isAnyLocalAddress: Boolean get() = address.all { it == 0.toByte() }
    val isLinkLocalAddress: Boolean get() = if (address.size == 4) u(0) == 169 && u(1) == 254 else u(0) == 0xfe && (u(1) and 0xc0) == 0x80
    val isSiteLocalAddress: Boolean get() = if (address.size == 4) u(0) == 10 || (u(0) == 172 && u(1) in 16..31) || (u(0) == 192 && u(1) == 168) else u(0) == 0xfe && (u(1) and 0xc0) == 0xc0
    val isMulticastAddress: Boolean get() = if (address.size == 4) u(0) in 224..239 else u(0) == 0xff
    fun isReachable(ms: Int): Boolean = false
    override fun equals(other: Any?) = other is InetAddress && other.address.contentEquals(address)
    override fun hashCode() = address.contentHashCode()
    override fun toString() = (host ?: "") + "/" + text(address)
    companion object {
        private fun text(a: ByteArray): String = if (a.size == 4) a.joinToString(".") { (it.toInt() and 0xff).toString() } else (0 until 8).joinToString(":") { (((a[it * 2].toInt() and 0xff) shl 8) or (a[it * 2 + 1].toInt() and 0xff)).toString(16) }
        internal fun of(a: ByteArray, h: String?): InetAddress = if (a.size == 4) Inet4Address(a, h) else Inet6Address(a, h)
        fun getByAddress(a: ByteArray): InetAddress = of(a, null)
        fun getByAddress(h: String?, a: ByteArray): InetAddress = of(a, h)
        fun getLoopbackAddress(): InetAddress = of(byteArrayOf(127, 0, 0, 1), "localhost")
        val loopbackAddress: InetAddress get() = getLoopbackAddress()
        fun getLocalHost(): InetAddress = getLoopbackAddress()
        fun getByName(h: String?): InetAddress = if (h.isNullOrEmpty()) getLoopbackAddress() else getAllByName(h)[0]
        fun getAllByName(name: String): Array<InetAddress> = memScoped {
            val h = name.removePrefix("[").removeSuffix("]")
            val hints = alloc<addrinfo>().also { memset(it.ptr, 0, sizeOf<addrinfo>().convert()); it.ai_socktype = SOCK_STREAM }
            val res = alloc<CPointerVar<addrinfo>>()
            if (getaddrinfo(h, null, hints.ptr, res.ptr) != 0) throw UnknownHostException("Unable to resolve host \"$name\": No address associated with hostname")
            val out = ArrayList<InetAddress>()
            val numeric = h.all { it.isDigit() || it == '.' } || ':' in h
            var p = res.value
            while (p != null) {
                val a = p.pointed
                if (a.ai_family == AF_INET) out.add(of(bytesOf(a.ai_addr!!.reinterpret<sockaddr_in>().pointed.sin_addr.ptr, 4), if (numeric) null else name))
                else if (a.ai_family == AF_INET6) out.add(of(bytesOf(a.ai_addr!!.reinterpret<sockaddr_in6>().pointed.sin6_addr.ptr, 16), if (numeric) null else name))
                p = a.ai_next
            }
            freeaddrinfo(res.value)
            out.toTypedArray()
        }
    }
}
class Inet4Address internal constructor(a: ByteArray, h: String?) : InetAddress(a, h)
class Inet6Address internal constructor(a: ByteArray, h: String?) : InetAddress(a, h)

class NetworkInterface private constructor(val name: String, private val addrs: List<InetAddress>, private val flags: Int) {
    val displayName get() = name
    val isUp get() = flags and IFF_UP != 0
    val isLoopback get() = flags and IFF_LOOPBACK != 0
    val isVirtual get() = false
    val isPointToPoint get() = flags and IFF_POINTOPOINT != 0
    fun supportsMulticast() = flags and IFF_MULTICAST != 0
    val inetAddresses: java.util.Enumeration<InetAddress> get() = en(addrs)
    val interfaceAddresses: List<InterfaceAddress> get() = addrs.map { InterfaceAddress(it) }
    class InterfaceAddress(val address: InetAddress) { val broadcast: InetAddress? get() = null; val networkPrefixLength: Short get() = 24 }
    companion object {
        private fun <T> en(l: List<T>) = object : java.util.Enumeration<T> { private val i = l.iterator(); override fun hasMoreElements() = i.hasNext(); override fun nextElement() = i.next() }
        fun getNetworkInterfaces(): java.util.Enumeration<NetworkInterface>? = memScoped {
            val v = alloc<CPointerVar<ifaddrs>>()
            if (getifaddrs(v.ptr) != 0) return null
            val m = LinkedHashMap<String, Pair<MutableList<InetAddress>, Int>>()
            var p = v.value
            while (p != null) {
                val a = p.pointed; val n = a.ifa_name!!.toKString(); val e = m.getOrPut(n) { ArrayList<InetAddress>() to a.ifa_flags.toInt() }
                val sa = a.ifa_addr
                if (sa != null && sa.pointed.sa_family.toInt() == AF_INET) e.first.add(InetAddress.getByAddress(bytesOf(sa.reinterpret<sockaddr_in>().pointed.sin_addr.ptr, 4)))
                if (sa != null && sa.pointed.sa_family.toInt() == AF_INET6) e.first.add(InetAddress.getByAddress(bytesOf(sa.reinterpret<sockaddr_in6>().pointed.sin6_addr.ptr, 16)))
                p = a.ifa_next
            }
            freeifaddrs(v.value)
            en(m.map { NetworkInterface(it.key, it.value.first, it.value.second) })
        }
        val networkInterfaces get() = getNetworkInterfaces()
    }
}

private fun htons(p: Int): UShort = (((p and 0xff) shl 8) or ((p shr 8) and 0xff)).toUShort()
private fun MemScope.sockaddrFor(a: InetAddress, port: Int): Pair<CPointer<sockaddr>, UInt> =
    if (a is Inet4Address) { val s = alloc<sockaddr_in>(); memset(s.ptr, 0, sizeOf<sockaddr_in>().convert()); s.sin_len = sizeOf<sockaddr_in>().toUByte(); s.sin_family = AF_INET.toUByte(); s.sin_port = htons(port); a.address.usePinned { memcpy(s.sin_addr.ptr, it.addressOf(0), a.address.size.convert()) }; s.ptr.reinterpret<sockaddr>() to sizeOf<sockaddr_in>().toUInt() }
    else { val s = alloc<sockaddr_in6>(); memset(s.ptr, 0, sizeOf<sockaddr_in6>().convert()); s.sin6_len = sizeOf<sockaddr_in6>().toUByte(); s.sin6_family = AF_INET6.toUByte(); s.sin6_port = htons(port); a.address.usePinned { memcpy(s.sin6_addr.ptr, it.addressOf(0), a.address.size.convert()) }; s.ptr.reinterpret<sockaddr>() to sizeOf<sockaddr_in6>().toUInt() }
private fun portOf(h: Int): Int = memScoped { val s = alloc<sockaddr_storage>(); val n = alloc<socklen_tVar>(); n.value = sizeOf<sockaddr_storage>().convert(); getsockname(h, s.ptr.reinterpret(), n.ptr); htons(s.ptr.reinterpret<sockaddr_in>().pointed.sin_port.toInt()).toInt() }
internal fun setTimeout(h: Int, opt: Int, ms: Int) = memScoped { val t = alloc<timeval>(); t.tv_sec = (ms / 1000).toLong(); t.tv_usec = (ms % 1000) * 1000; setsockopt(h, SOL_SOCKET, opt, t.ptr, sizeOf<timeval>().convert()) }
private fun flag(h: Int, level: Int, opt: Int, v: Int) = memScoped { val x = alloc<IntVar>(); x.value = v; setsockopt(h, level, opt, x.ptr, sizeOf<IntVar>().convert()) }

open class Socket internal constructor(internal var h: Int, private var peer: InetAddress?, private var peerPort: Int) : java.io.Closeable {
    constructor() : this(-1, null, 0)
    constructor(host: String, port: Int) : this() { connect(InetSocketAddress(host, port), 0) }
    constructor(a: InetAddress, port: Int) : this() { connect(InetSocketAddress(a, port), 0) }
    private var closed = false
    open var soTimeout: Int = 0
        set(v) { field = v; if (h >= 0) setTimeout(h, SO_RCVTIMEO, v) }
    open var tcpNoDelay: Boolean = false
        set(v) { field = v; if (h >= 0) flag(h, IPPROTO_TCP, 1, if (v) 1 else 0) }
    open var keepAlive: Boolean = false
        set(v) { field = v; if (h >= 0) flag(h, SOL_SOCKET, SO_KEEPALIVE, if (v) 1 else 0) }
    open var receiveBufferSize: Int = 65536
    open var sendBufferSize: Int = 65536
    var reuseAddress = true
    open val isClosed get() = closed
    open val isConnected get() = h >= 0
    val inetAddress: InetAddress? get() = peer
    val port get() = peerPort
    val localPort get() = if (h >= 0) portOf(h) else -1
    val localAddress: InetAddress get() = InetAddress.getLoopbackAddress()
    val remoteSocketAddress: SocketAddress? get() = peer?.let { InetSocketAddress(it, peerPort) }
    open fun connect(s: SocketAddress, timeout: Int = 0) {
        s as InetSocketAddress
        val a = s.address ?: throw UnknownHostException(s.hostName)
        h = socket(if (a is Inet4Address) AF_INET else AF_INET6, SOCK_STREAM, 0)
        if (h < 0) throw SocketException("socket failed")
        flag(h, SOL_SOCKET, SO_NOSIGPIPE, 1)
        memScoped {
            val (p, n) = sockaddrFor(a, s.port)
            val fl = fcntl(h, F_GETFL, 0)
            fcntl(h, F_SETFL, fl or O_NONBLOCK)
            if (connect(h, p, n) != 0 && errno != EINPROGRESS) { val e = errno; close(); throw err(e, s) }
            val f = alloc<pollfd>(); f.fd = h; f.events = POLLOUT.toShort()
            val r = poll(f.ptr, 1u, if (timeout > 0) timeout else 75_000)
            if (r == 0) { close(); throw SocketTimeoutException("failed to connect to ${s.hostName} (port ${s.port}) after ${timeout}ms") }
            val e = alloc<IntVar>(); val el = alloc<socklen_tVar>(); el.value = sizeOf<IntVar>().convert()
            getsockopt(h, SOL_SOCKET, SO_ERROR, e.ptr, el.ptr)
            if (e.value != 0) { val x = e.value; close(); throw err(x, s) }
            fcntl(h, F_SETFL, fl)
        }
        peer = a; peerPort = s.port
        if (soTimeout > 0) soTimeout = soTimeout
        if (tcpNoDelay) tcpNoDelay = true
    }
    private fun err(e: Int, s: InetSocketAddress) = if (e == EHOSTUNREACH || e == ENETUNREACH) NoRouteToHostException("No route to host ${s.hostName}") else ConnectException("Failed to connect to ${s.hostName}:${s.port}: ${strerror(e)?.toKString()}")
    open fun getInputStream(): InputStream = object : InputStream() {
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (h < 0) throw SocketException("Socket closed"); val r = b.usePinned { recv(h, it.addressOf(off), len.toULong(), 0) }; if (r < 0) { if (h < 0) throw SocketException("Socket closed"); if (errno == EAGAIN || errno == EWOULDBLOCK) throw SocketTimeoutException("Read timed out"); throw SocketException("recv failed: ${strerror(errno)?.toKString()}") }; return if (r == 0L) -1 else r.toInt() }
        override fun available(): Int = memScoped { val n = alloc<IntVar>(); if (ioctl(h, 0x4004667FuL, n.ptr) == 0) n.value else 0 }
        override fun close() = this@Socket.close()
    }
    open fun getOutputStream(): OutputStream = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) { if (len == 0) return; b.usePinned { p -> var k = 0; while (k < len) { if (h < 0) throw SocketException("Socket closed"); val r = send(h, p.addressOf(off + k), (len - k).toULong(), 0); if (r < 0) { if (errno == EINTR) continue; throw SocketException("send failed: ${strerror(errno)?.toKString()}") }; k += r.toInt() } } }
        override fun close() = this@Socket.close()
    }
    val inputStream: InputStream get() = getInputStream()
    val outputStream: OutputStream get() = getOutputStream()
    open fun shutdownOutput() { if (h >= 0) shutdown(h, SHUT_WR) }
    open fun shutdownInput() { if (h >= 0) shutdown(h, SHUT_RD) }
    override fun close() { closed = true; if (h >= 0) { val x = h; h = -1; shutdown(x, SHUT_RDWR); close(x) } }
}

class ServerSocket(port: Int = 0, backlog: Int = 50, bind: InetAddress? = null) : java.io.Closeable {
    private var h = socket(AF_INET, SOCK_STREAM, 0)
    var soTimeout = 0
    var reuseAddress = true
    init {
        flag(h, SOL_SOCKET, SO_REUSEADDR, 1)
        memScoped { val (p, n) = sockaddrFor(bind as? Inet4Address ?: InetAddress.getByAddress(ByteArray(4)), port); if (bind(h, p, n) != 0) { close(h); h = -1; throw BindException("bind failed: ${strerror(errno)?.toKString()}") } }
        listen(h, backlog)
    }
    val localPort: Int = portOf(h)
    val isClosed get() = h < 0
    fun accept(): Socket = memScoped {
        if (h < 0) throw SocketException("Socket closed")
        if (soTimeout > 0) { val f = alloc<pollfd>(); f.fd = h; f.events = POLLIN.toShort(); if (poll(f.ptr, 1u, soTimeout) == 0) throw SocketTimeoutException("Accept timed out") }
        val s = alloc<sockaddr_in>(); val n = alloc<socklen_tVar>(); n.value = sizeOf<sockaddr_in>().convert()
        val c = accept(h, s.ptr.reinterpret(), n.ptr)
        if (c < 0) throw SocketException("accept failed")
        flag(c, SOL_SOCKET, SO_NOSIGPIPE, 1)
        Socket(c, InetAddress.getByAddress(bytesOf(s.sin_addr.ptr, 4)), htons(s.sin_port.toInt()).toInt())
    }
    override fun close() { if (h >= 0) { val x = h; h = -1; shutdown(x, SHUT_RDWR); close(x) } }
}

class DatagramPacket(var data: ByteArray, var length: Int = data.size, var address: InetAddress? = null, var port: Int = 0) { var offset = 0 }
open class DatagramSocket(port: Int = 0) : java.io.Closeable {
    /** Not at a port yet; bind follows. */
    constructor(at: java.net.SocketAddress?) : this(0) { if (at != null) bind(at) }
    fun bind(at: java.net.SocketAddress?) { val a = at as? InetSocketAddress; memScoped { val (p, n) = sockaddrFor(a?.address ?: InetAddress.getByAddress(ByteArray(4)), a?.port ?: 0); if (bind(h, p, n) != 0) throw SocketException("bind failed: ${strerror(errno)?.toKString()}") } }
    private var h = socket(AF_INET, SOCK_DGRAM, 0)
    var soTimeout: Int = 0
        set(v) { field = v; setTimeout(h, SO_RCVTIMEO, v) }
    var broadcast: Boolean = false
        set(v) { field = v; flag(h, SOL_SOCKET, SO_BROADCAST, if (v) 1 else 0) }
    var reuseAddress = true
    init { flag(h, SOL_SOCKET, SO_REUSEADDR, 1); if (port > 0) memScoped { val (p, n) = sockaddrFor(InetAddress.getByAddress(ByteArray(4)), port); bind(h, p, n) } }
    val localPort get() = portOf(h)
    val isClosed get() = h < 0
    fun send(d: DatagramPacket) = memScoped { val (p, n) = sockaddrFor(d.address!!, d.port); val r = d.data.usePinned { sendto(h, it.addressOf(0), d.length.toULong(), 0, p, n) }; if (r < 0) throw SocketException("sendto failed: ${strerror(errno)?.toKString()}") }
    fun receive(d: DatagramPacket) = memScoped {
        val s = alloc<sockaddr_in>(); val n = alloc<socklen_tVar>(); n.value = sizeOf<sockaddr_in>().convert()
        val r = d.data.usePinned { recvfrom(h, it.addressOf(0), d.data.size.toULong(), 0, s.ptr.reinterpret(), n.ptr) }
        if (r < 0) { if (errno == EAGAIN) throw SocketTimeoutException("Receive timed out"); throw SocketException("recvfrom failed") }
        d.length = r.toInt(); d.address = InetAddress.getByAddress(bytesOf(s.sin_addr.ptr, 4)); d.port = htons(s.sin_port.toInt()).toInt()
    }
    override fun close() { if (h >= 0) { close(h); h = -1 } }
}
class MulticastSocket(port: Int = 0) : DatagramSocket(port)
