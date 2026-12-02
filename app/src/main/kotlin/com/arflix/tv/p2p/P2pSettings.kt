package com.arflix.tv.p2p

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "P2P torrents" switch. Saved per device (plain SharedPreferences, never cloud-synced),
 * OFF by default. Off: torrent sources are hidden and the built-in TorrServer never runs.
 */
object P2pSettings {
    private const val PREFS = "arvio_p2p_device"
    private const val KEY_ENABLED = "p2p_torrents_enabled"

    @Volatile
    private var prefs: SharedPreferences? = null
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _enabled.value = p.getBoolean(KEY_ENABLED, false)
            prefs = p
        }
    }

    val isEnabled: Boolean get() = _enabled.value

    fun setEnabled(on: Boolean) {
        prefs?.edit()?.putBoolean(KEY_ENABLED, on)?.apply()
        _enabled.value = on
    }

    fun toggle() = setEnabled(!isEnabled)
}
