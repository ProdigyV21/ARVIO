package com.arflix.tv.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two visual switches in Settings > Interface. They depend on what this device can draw, so
 * they are kept per device and never synced to the account.
 */
object VisualEffects {
    private const val FILE = "arvio_visual_effects"
    private const val LIGHT_MODE = "light_mode"
    private const val TITLE_COLORS = "title_colors"

    private val light = MutableStateFlow(false)
    private val colors = MutableStateFlow(true)
    @Volatile private var loaded = false

    /** For slow boxes: no trailers by themselves, no zoom between pages, no coloured light. Off by default. */
    fun lightMode(context: Context): StateFlow<Boolean> {
        load(context)
        return light.asStateFlow()
    }

    /** Light behind the rows in the colour of the focused title. On by default. */
    fun titleColors(context: Context): StateFlow<Boolean> {
        load(context)
        return colors.asStateFlow()
    }

    fun toggleLightMode(context: Context) = setLightMode(context, !lightMode(context).value)

    fun toggleTitleColors(context: Context) = setTitleColors(context, !titleColors(context).value)

    fun setLightMode(context: Context, on: Boolean) = set(context, LIGHT_MODE, light, on)

    fun setTitleColors(context: Context, on: Boolean) = set(context, TITLE_COLORS, colors, on)

    private fun set(context: Context, key: String, state: MutableStateFlow<Boolean>, on: Boolean) {
        load(context)
        prefs(context).edit().putBoolean(key, on).apply()
        state.value = on
    }

    private fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = prefs(context)
            light.value = prefs.getBoolean(LIGHT_MODE, false)
            colors.value = prefs.getBoolean(TITLE_COLORS, true)
            loaded = true
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

@Composable
fun isLightMode(): Boolean {
    val on by VisualEffects.lightMode(LocalContext.current).collectAsStateWithLifecycle()
    return on
}

/** Whether Home takes its light from the focused title. Light mode turns it off. */
@Composable
fun titleColorsEnabled(): Boolean {
    val on by VisualEffects.titleColors(LocalContext.current).collectAsStateWithLifecycle()
    return on && !isLightMode()
}
