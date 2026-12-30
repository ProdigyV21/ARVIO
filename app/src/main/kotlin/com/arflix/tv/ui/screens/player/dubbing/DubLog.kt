package com.arflix.tv.ui.screens.player.dubbing

import android.util.Log
import com.arflix.tv.BuildConfig

/**
 * One tag for following the dubbing in logcat. A release build says nothing but warnings, until
 * `adb shell setprop log.tag.Dubbing DEBUG`: whether a device keeps up only shows on that device.
 */
internal object DubLog {
    private const val TAG = "Dubbing"

    fun i(message: String) {
        // Not Log.i, which is taken out of release builds.
        if (BuildConfig.DEBUG || Log.isLoggable(TAG, Log.DEBUG)) Log.println(Log.INFO, TAG, message)
    }

    fun w(message: String) {
        Log.w(TAG, message)
    }
}
