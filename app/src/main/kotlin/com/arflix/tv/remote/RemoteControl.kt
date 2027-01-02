package com.arflix.tv.remote

import android.app.Activity
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.edit
import com.arflix.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether others may control this device, on the home network and from ARVIO Web, and what does it.
 *
 * The switches and the pairing token belong to this device alone: they are kept out of the profile
 * settings, which the account syncs to other devices.
 */
@Singleton
class RemoteControl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: RemoteHub,
    private val browser: RemoteBrowser,
    private val cloud: RemoteCloud,
) {
    private val prefs = context.getSharedPreferences("remote_control", Context.MODE_PRIVATE)

    private val _homeEnabled = MutableStateFlow(prefs.getBoolean(KEY_HOME, false))
    /** Phones on the home network. */
    val homeEnabled: StateFlow<Boolean> = _homeEnabled.asStateFlow()

    private val _cloudEnabled = MutableStateFlow(prefs.getBoolean(KEY_CLOUD, false))
    /** ARVIO Web, from anywhere. */
    val cloudEnabled: StateFlow<Boolean> = _cloudEnabled.asStateFlow()

    private val _port = MutableStateFlow<Int?>(null)
    /** Null while the server is off. */
    val port: StateFlow<Int?> = _port.asStateFlow()

    private val _token = MutableStateFlow(prefs.getString(KEY_TOKEN, null) ?: newToken())
    /** What a paired phone holds. */
    val token: StateFlow<String> = _token.asStateFlow()

    internal val pairing = RemotePairing { _token.value }

    fun setHomeEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_HOME, enabled) }
        _homeEnabled.value = enabled
        endTimerNobodySees()
    }

    fun setCloudEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_CLOUD, enabled) }
        _cloudEnabled.value = enabled
        endTimerNobodySees()
    }

    /** With both switched off no remote could call the sleep timer off any more, and the TV shows it nowhere. */
    private fun endTimerNobodySees() {
        if (!_homeEnabled.value && !_cloudEnabled.value) hub.setSleepAt(null)
    }

    /** Every phone paired so far is refused from its next request on. */
    fun unpairAll() {
        _token.value = newToken()
        hub.setSleepAt(null)
        // The digits on the screen would let them in again.
        if (pairing.code.value != null) pairing.open()
    }

    private fun newToken(): String {
        val fresh = ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        prefs.edit { putString(KEY_TOKEN, fresh) }
        return fresh
    }

    /** Serves while [activity] is on screen; cancel to stop. */
    suspend fun run(activity: Activity) = coroutineScope {
        launch { hub.commands.collect { perform(activity, it) } }
        launch { hub.state.map { it.sleepAtMs }.distinctUntilChanged().collectLatest { it?.let { at -> sleepAt(at, activity) } } }
        launch { cloudEnabled.collectLatest { on -> if (on) cloud.run(deviceId, deviceName(), desk(atHome = false)) } }
        homeEnabled.collectLatest { on -> if (on) serve(activity) }
    }

    private suspend fun serve(activity: Activity): Unit = withContext(Dispatchers.IO) {
        val name = deviceName()
        val server = RemoteServer.start { port ->
            RemoteServer(port, hub, { _token.value }, pairing::tokenFor, desk(atHome = true), deviceId, name, { remotePage(activity) }, { activity.resources.openRawResource(R.font.inter_variablefont_opsz_wght) })
        } ?: return@withContext
        val announcement = announce(name, server.listeningPort)
        try {
            _port.value = server.listeningPort
            awaitCancellation()
        } finally {
            _port.value = null
            server.stop()
            announcement?.let { runCatching { nsd()?.unregisterService(it) } }
        }
    }

    private fun desk(atHome: Boolean) =
        RemoteDesk(hub, { what, parameter -> browser.browse(what, atHome, parameter) }, { withContext(Dispatchers.Main) { RemoteInput.canType() } })

    /** Lets the ARVIO app on a phone find this device by itself. The QR code works without it. */
    private fun announce(name: String, port: Int): NsdManager.RegistrationListener? {
        val info = NsdServiceInfo().apply { serviceName = name; serviceType = NSD_TYPE; setPort(port); setAttribute(NSD_ID, deviceId) }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        return listener.takeIf { runCatching { nsd()!!.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) }.isSuccess }
    }

    private fun nsd() = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private fun perform(activity: Activity, command: RemoteCommand) {
        // A phone in use is somebody watching, as a press on the TV's own remote is.
        activity.onUserInteraction()
        when (command) {
            is RemoteCommand.Key -> RemoteInput.press(activity, command.keyCode)
            is RemoteCommand.Text -> RemoteInput.type(command.text)
            is RemoteCommand.Sleep ->
                hub.setSleepAt(command.minutes.takeIf { it > 0 }?.let { remoteNow() + it * 60_000L })
            // The open player and the navigation listen to the hub for the rest.
            else -> Unit
        }
    }

    /** Pauses and leaves the app, so that the TV's own screensaver and standby take over. */
    private suspend fun sleepAt(atMs: Long, activity: Activity) {
        val left = atMs - remoteNow()
        // It ran out while ARVIO was not on screen: whoever opened it now wants to watch.
        if (left <= 0) return hub.setSleepAt(null)
        delay(left)
        RemoteInput.press(activity, KeyEvent.KEYCODE_MEDIA_PAUSE)
        hub.setSleepAt(null)
        activity.moveTaskToBack(true)
    }

    /** Only tells TVs apart, which can have the same name; made up here and used for nothing else. */
    private val deviceId: String by lazy {
        prefs.getString(KEY_DEVICE, null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit { putString(KEY_DEVICE, it) } }
    }

    private fun deviceName(): String =
        Settings.Global.getString(context.contentResolver, "device_name")?.takeIf(String::isNotBlank) ?: Build.MODEL

    companion object {
        const val NSD_TYPE = "_arvio-remote._tcp"
        const val NSD_ID = "id"
        private const val KEY_HOME = "enabled"
        private const val KEY_CLOUD = "cloud"
        private const val KEY_TOKEN = "token"
        private const val KEY_DEVICE = "device"
    }
}
