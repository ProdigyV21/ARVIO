@file:Suppress("unused", "UNUSED_PARAMETER", "ClassName")
package com.google.firebase.analytics
/** The iPhone and iPad app sends no usage figures to Google. */
class FirebaseAnalytics private constructor() { enum class ConsentType { ANALYTICS_STORAGE, AD_STORAGE, AD_USER_DATA, AD_PERSONALIZATION }; enum class ConsentStatus { GRANTED, DENIED }; object Event { const val SCREEN_VIEW = "screen_view" }; object Param { const val SCREEN_NAME = "screen_name"; const val SCREEN_CLASS = "screen_class" }
    fun setConsent(m: Map<ConsentType, ConsentStatus>) {}; fun setAnalyticsCollectionEnabled(b: Boolean) {}; fun setUserId(s: String?) {}; fun setUserProperty(k: String, v: String?) {}; fun resetAnalyticsData() {}; fun logEvent(n: String, b: android.os.Bundle?) {}; companion object { private val one = FirebaseAnalytics(); fun getInstance(c: android.content.Context) = one } }
