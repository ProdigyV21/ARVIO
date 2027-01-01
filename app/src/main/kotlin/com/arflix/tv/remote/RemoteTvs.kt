package com.arflix.tv.remote

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.edit
import com.arflix.tv.util.DeviceIpAddress
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import kotlin.coroutines.resume

/** A device this phone can control. [address] is `host:port`; [token] is empty until it is paired, [id] until the TV told it. */
data class RemoteTv(val name: String, val address: String, val token: String = "", val id: String = "")

internal fun Intent.putTv(tv: RemoteTv): Intent = putExtra("name", tv.name).putExtra("address", tv.address).putExtra("token", tv.token).putExtra("id", tv.id)

internal fun Intent.tv(): RemoteTv? = getStringExtra("address")?.let {
    RemoteTv(getStringExtra("name").orEmpty(), it, getStringExtra("token").orEmpty(), getStringExtra("id").orEmpty())
}

/** The TVs this phone is paired with. Like the TV's own switch, they stay on this device. */
internal class RemoteTvs(context: Context) {
    private val prefs = context.getSharedPreferences("remote_tvs", Context.MODE_PRIVATE)

    fun paired(): List<RemoteTv> = runCatching {
        val saved = JSONArray(prefs.getString(KEY, "[]"))
        List(saved.length()) { i -> saved.getJSONObject(i).run { RemoteTv(getString("name"), getString("address"), getString("token"), getString("id")) } }
    }.getOrDefault(emptyList())

    /** The TV used last comes first. */
    fun save(tv: RemoteTv) = write(listOf(tv) + paired().filterNot { it.id == tv.id })

    fun forget(tv: RemoteTv) = write(paired().filterNot { it.id == tv.id })

    private fun write(tvs: List<RemoteTv>) = prefs.edit {
        putString(KEY, JSONArray(tvs.map { JSONObject().put("name", it.name).put("address", it.address).put("token", it.token).put("id", it.id) }).toString())
    }

    private companion object {
        const val KEY = "paired"
    }
}

/**
 * Paired TVs first, at the address they were just found at: a router may have given them a new one.
 * A TV that is still at its old address stays there, whoever else announces its id.
 */
internal fun mergeTvs(paired: List<RemoteTv>, found: List<RemoteTv>): List<RemoteTv> =
    paired.map { tv -> (found.find { it.id == tv.id && it.address == tv.address } ?: found.find { it.id == tv.id })?.copy(token = tv.token) ?: tv } +
        found.filter { tv -> paired.none { it.id == tv.id } }

/** `host` or `host:port` from what somebody typed or pasted; null when it is neither. */
internal fun tvAddress(typed: String): String? {
    val match = Regex("""(?:http://)?([A-Za-z0-9.-]+)(?::(\d{1,5}))?(?:/.*)?""").matchEntire(typed.trim()) ?: return null
    val port = match.groupValues[2].ifEmpty { "${RemoteServer.FIRST_PORT}" }
    return "${match.groupValues[1]}:$port".takeIf { port.toInt() in 1..65_535 }
}

/** The TVs on this network that have the remote switched on, for as long as somebody collects. */
internal fun findTvs(context: Context): Flow<List<RemoteTv>> = callbackFlow {
    val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    val found = LinkedHashMap<String, RemoteTv>()
    val toResolve = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) { toResolve.trySend(info) }
        override fun onServiceLost(info: NsdServiceInfo) {
            launch { found.remove(info.serviceName); send(found.values.toList()) }
        }
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }
    runCatching { nsd?.discoverServices(RemoteControl.NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    launch {
        // Android resolves one service at a time and refuses the next one until then.
        for (info in toResolve) {
            val tv = withTimeoutOrNull(5_000) { nsd?.resolve(info) } ?: continue
            if (tv.address.substringBefore(':') == DeviceIpAddress.get(context)) continue
            found[info.serviceName] = tv
            send(found.values.toList())
        }
    }
    awaitClose { runCatching { nsd?.stopServiceDiscovery(listener) } }
}

@Suppress("DEPRECATION") // The replacement needs Android 14.
private suspend fun NsdManager.resolve(info: NsdServiceInfo): RemoteTv? = suspendCancellableCoroutine { done ->
    resolveService(info, object : NsdManager.ResolveListener {
        override fun onServiceResolved(info: NsdServiceInfo) {
            val hosts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.hostAddresses else listOfNotNull(info.host)
            val id = info.attributes[RemoteControl.NSD_ID]?.toString(Charsets.UTF_8).orEmpty()
            val host = hosts.firstOrNull { it is Inet4Address }?.hostAddress
            if (done.isActive) done.resume(host?.let { RemoteTv(info.serviceName, "$it:${info.port}", id = id) })
        }
        override fun onResolveFailed(info: NsdServiceInfo, error: Int) { if (done.isActive) done.resume(null) }
    })
}
