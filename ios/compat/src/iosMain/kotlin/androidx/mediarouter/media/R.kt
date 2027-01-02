@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.mediarouter.media
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.framework.CastContext

class MediaRouteSelector internal constructor(val controlCategories: List<String>) { class Builder { private val l = ArrayList<String>(); fun addControlCategory(c: String) = apply { l.add(c) }; fun build() = MediaRouteSelector(l) } }
/** The Chromecasts on the home network, found through Bonjour. */
class MediaRouter private constructor() {
    class RouteInfo internal constructor(val id: String, val name: String, internal val device: CastDevice) { val isDefaultOrBluetooth get() = false; val isEnabled get() = true; fun matchesSelector(s: MediaRouteSelector) = true }
    abstract class Callback { open fun onRouteAdded(router: MediaRouter, route: RouteInfo) {}; open fun onRouteRemoved(router: MediaRouter, route: RouteInfo) {}; open fun onRouteChanged(router: MediaRouter, route: RouteInfo) {} }
    private val found = LinkedHashMap<String, RouteInfo>(); val routes: List<RouteInfo> get() = found.values.toList(); private val calls = ArrayList<Callback>(); private val nsd = NsdManager(); private var on = false
    private val look = object : NsdManager.DiscoveryListener { override fun onServiceFound(info: NsdServiceInfo) = nsd.resolveService(info, object : NsdManager.ResolveListener { override fun onServiceResolved(info: NsdServiceInfo) { val h = info.host ?: return; val t = { k: String -> info.attributes[k]?.decodeToString() }; val id = t("id") ?: info.serviceName; val r = RouteInfo(id, t("fn") ?: info.serviceName, CastDevice(t("fn") ?: info.serviceName, h, info.port)); val new = id !in found; found[id] = r; calls.toList().forEach { if (new) it.onRouteAdded(this@MediaRouter, r) else it.onRouteChanged(this@MediaRouter, r) } }; override fun onResolveFailed(info: NsdServiceInfo, error: Int) {} })
        override fun onServiceLost(info: NsdServiceInfo) {}; override fun onDiscoveryStarted(type: String) {}; override fun onDiscoveryStopped(type: String) {}; override fun onStartDiscoveryFailed(type: String, error: Int) {}; override fun onStopDiscoveryFailed(type: String, error: Int) {} }
    fun addCallback(s: MediaRouteSelector, c: Callback, f: Int = 0) { calls.add(c); if (!on) { on = true; found.clear(); nsd.discoverServices("_googlecast._tcp", NsdManager.PROTOCOL_DNS_SD, look) } }
    fun removeCallback(c: Callback) { calls.remove(c); if (calls.isEmpty() && on) { on = false; nsd.stopServiceDiscovery(look) } }
    fun selectRoute(r: RouteInfo) = CastContext.one.sessionManager.open(r.device)
    companion object { const val CALLBACK_FLAG_PERFORM_ACTIVE_SCAN = 1; const val CALLBACK_FLAG_REQUEST_DISCOVERY = 4; private val one by lazy { MediaRouter() }; fun getInstance(c: Context) = one }
}
