package okhttp3.dnsoverhttps

import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.*
import okhttp3.internal.SecureDns

class DnsOverHttps private constructor(private val c: OkHttpClient, private val url: HttpUrl, private val v6: Boolean) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (hostname == url.host) return InetAddress.getAllByName(hostname).toList()
        SecureDns.use(url.toString())
        val r = ArrayList<InetAddress>(); var e: Exception? = null
        for (t in if (v6) listOf(1, 28) else listOf(1)) try { r.addAll(ask(hostname, t)) } catch (x: Exception) { e = x }
        if (r.isEmpty()) throw (e as? UnknownHostException ?: UnknownHostException(hostname))
        return r
    }
    private fun ask(h: String, t: Int): List<InetAddress> {
        val q = okio.Buffer(); q.writeShort(0).writeShort(0x100).writeShort(1).writeShort(0).writeShort(0).writeShort(0)
        for (l in h.split('.')) { val b = l.encodeToByteArray(); if (b.size !in 1..63) throw UnknownHostException(h); q.writeByte(b.size).write(b) }
        q.writeByte(0).writeShort(t).writeShort(1)
        val req = Request.Builder().url(url.newBuilder().addQueryParameter("dns", q.readByteString().base64Url().trimEnd('=')).build()).header("Accept", "application/dns-message").build()
        val b = c.newCall(req).execute().use { if (!it.isSuccessful) throw java.io.IOException("response: ${it.code}"); it.body.bytes() }
        var p = 0; 
        fun u8() = b[p++].toInt() and 255
        fun u16() = u8() * 256 + u8()
       
        fun name() { while (true) { val n = u8(); if (n == 0) return; if (n and 0xC0 == 0xC0) { p++; return }; p += n } }
        u16(); val f = u16(); if (f and 15 == 3) throw UnknownHostException("$h: NXDOMAIN"); if (f and 15 == 2) throw UnknownHostException("$h: SERVFAIL")
        val qs = u16(); val n = u16(); u16(); u16(); repeat(qs) { name(); p += 4 }
        val out = ArrayList<InetAddress>()
        repeat(n) { name(); val k = u16(); p += 6; val l = u16(); if ((k == 1 && l == 4) || (k == 28 && l == 16)) out.add(InetAddress.getByAddress(h, b.copyOfRange(p, p + l))); p += l }
        return out
    }
    class Builder { private var c = OkHttpClient(); private var u: HttpUrl? = null; private var v = true; fun client(x: OkHttpClient) = apply { c = x }; fun url(x: HttpUrl) = apply { u = x }; fun includeIPv6(x: Boolean) = apply { v = x }; fun post(x: Boolean) = this; fun resolvePrivateAddresses(x: Boolean) = this; fun resolvePublicAddresses(x: Boolean) = this; fun bootstrapDnsHosts(x: List<InetAddress>?) = this; fun bootstrapDnsHosts(vararg x: InetAddress) = this; fun systemDns(x: Dns) = this; fun build() = DnsOverHttps(c, u!!, v) }
}
