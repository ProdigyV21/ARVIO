@file:Suppress("unused", "UNUSED_PARAMETER")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.net.nsd

import java.nio.charset.toBytes
import kotlinx.cinterop.ObjCSignatureOverride
import platform.Foundation.*
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

class NsdServiceInfo { var serviceName: String = ""; var serviceType: String = ""; private var p = 0; val port get() = p; fun setPort(x: Int) { p = x }; var host: java.net.InetAddress? = null; internal val a = LinkedHashMap<String, ByteArray>(); val attributes: Map<String, ByteArray> get() = a; fun setAttribute(k: String, v: String) { a[k] = v.encodeToByteArray() }; internal var ns: NSNetService? = null; val hostAddresses: List<java.net.InetAddress> get() = listOfNotNull(host) }
/** Bonjour: finds and announces ARVIO on the home network. */
class NsdManager {
    interface RegistrationListener { fun onServiceRegistered(info: NsdServiceInfo); fun onServiceUnregistered(info: NsdServiceInfo); fun onRegistrationFailed(info: NsdServiceInfo, error: Int); fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) }
    interface DiscoveryListener { fun onServiceFound(info: NsdServiceInfo); fun onServiceLost(info: NsdServiceInfo); fun onDiscoveryStarted(type: String); fun onDiscoveryStopped(type: String); fun onStartDiscoveryFailed(type: String, error: Int); fun onStopDiscoveryFailed(type: String, error: Int) }
    interface ResolveListener { fun onServiceResolved(info: NsdServiceInfo); fun onResolveFailed(info: NsdServiceInfo, error: Int) }
    private val reg = HashMap<RegistrationListener, Pair<NSNetService, NsdServiceInfo>>(); private val find = HashMap<DiscoveryListener, Pair<NSNetServiceBrowser, NSObject>>(); private val busy = HashSet<NSObject>()
    private fun ui(b: () -> Unit) = dispatch_async(dispatch_get_main_queue(), b)
    private fun type(t: String) = t.trimEnd('.') + "."
    fun registerService(i: NsdServiceInfo, p: Int, l: RegistrationListener) = ui {
        val s = NSNetService("local.", type(i.serviceType), i.serviceName, i.port)
        s.setTXTRecordData(NSNetService.dataFromTXTRecordDictionary(i.a.entries.associate { (k, v) -> k as Any? to NSString.create(string = v.decodeToString()).dataUsingEncoding(NSUTF8StringEncoding) })); s.publish(); reg[l] = s to i; l.onServiceRegistered(i) }
    fun unregisterService(l: RegistrationListener) = ui { reg.remove(l)?.let { it.first.stop(); l.onServiceUnregistered(it.second) } }
    fun discoverServices(t: String, p: Int, l: DiscoveryListener) = ui {
        val b = NSNetServiceBrowser(); val d = object : NSObject(), NSNetServiceBrowserDelegateProtocol {
            @ObjCSignatureOverride override fun netServiceBrowser(browser: NSNetServiceBrowser, didFindService: NSNetService, moreComing: Boolean) = l.onServiceFound(info(didFindService))
            @ObjCSignatureOverride override fun netServiceBrowser(browser: NSNetServiceBrowser, didRemoveService: NSNetService, moreComing: Boolean) = l.onServiceLost(info(didRemoveService)) }
        b.delegate = d; find[l] = b to d; b.searchForServicesOfType(type(t), "local."); l.onDiscoveryStarted(t) }
    fun stopServiceDiscovery(l: DiscoveryListener) = ui { find.remove(l)?.let { it.first.stop(); l.onDiscoveryStopped("") } }
    private fun info(s: NSNetService) = NsdServiceInfo().apply { serviceName = s.name; serviceType = s.type; ns = s }
    fun resolveService(i: NsdServiceInfo, l: ResolveListener) = ui {
        val s = i.ns ?: NSNetService("local.", type(i.serviceType), i.serviceName)
        val d = object : NSObject(), NSNetServiceDelegateProtocol {
            private var done = false
            override fun netServiceDidResolveAddress(sender: NSNetService) { if (done) return; val h = sender.addresses?.firstNotNullOfOrNull { ip(it as NSData) } ?: return; done = true; busy.remove(this); sender.stop()
                val o = info(sender); o.setPort(sender.port.toInt()); o.host = h; sender.TXTRecordData()?.let { t -> NSNetService.dictionaryFromTXTRecordData(t).forEach { (k, v) -> o.a[k as String] = (v as NSData).toBytes() } }; l.onServiceResolved(o) }
            override fun netService(sender: NSNetService, didNotResolve: Map<Any?, *>) { if (done) return; done = true; busy.remove(this); l.onResolveFailed(i, 0) } }
        busy.add(d); s.delegate = d; s.resolveWithTimeout(5.0) }
    /** The IPv4 address in a socket address, as the TV's page needs it. */
    private fun ip(d: NSData): java.net.InetAddress? { val b = d.toBytes(); if (b.size < 8 || b[1].toInt() != platform.posix.AF_INET) return null; return java.net.InetAddress.getByAddress(b.copyOfRange(4, 8)) }
    companion object { const val PROTOCOL_DNS_SD = 1 }
}
