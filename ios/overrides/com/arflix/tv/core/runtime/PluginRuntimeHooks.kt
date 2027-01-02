package com.arflix.tv.core.runtime

import android.app.Activity
import android.app.Application

/** CloudStream add-ons are Android programs, so there is nothing to prepare for them here. */
object PluginRuntimeHooks {
    fun onApplicationCreate(application: Application) = Unit
    fun ensureCloudstreamInitialized() = Unit
    fun onActivityCreate(activity: Activity) = Unit
    fun onActivityDestroy() = Unit
}
