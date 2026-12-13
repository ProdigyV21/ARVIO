package com.arflix.tv.util

import android.app.Activity

/** The GitHub/APK build has no Play Store review flow. */
internal object InAppReview {
    const val AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun launch(activity: Activity, onFinished: (launched: Boolean) -> Unit) = onFinished(false)
}
