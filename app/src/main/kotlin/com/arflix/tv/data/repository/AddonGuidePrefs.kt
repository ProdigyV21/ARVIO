package com.arflix.tv.data.repository

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings > Playback switch: fill the guide of add-on channels from public guides ([AddonGuideRegions]). On by default. */
object AddonGuidePrefs {
    private const val FILE = "arvio_iptv_prefs"
    private const val KEY = "addon_public_guide_enabled"

    private val state = MutableStateFlow(true)
    @Volatile private var loaded = false

    fun enabled(context: Context): StateFlow<Boolean> {
        load(context)
        return state.asStateFlow()
    }

    fun isEnabled(context: Context): Boolean {
        load(context)
        return state.value
    }

    fun setEnabled(context: Context, on: Boolean) {
        load(context)
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        state.value = on
    }

    fun toggle(context: Context) = setEnabled(context, !isEnabled(context))

    private fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            state.value = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, true)
            loaded = true
        }
    }
}
