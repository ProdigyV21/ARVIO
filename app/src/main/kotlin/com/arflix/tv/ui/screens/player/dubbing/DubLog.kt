package com.arflix.tv.ui.screens.player.dubbing

import android.util.Log

/** One tag for following the dubbing in logcat. */
internal object DubLog {
    private const val TAG = "Dubbing"

    fun i(message: String) {
        Log.i(TAG, message)
    }

    fun w(message: String) {
        Log.w(TAG, message)
    }
}
