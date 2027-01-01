@file:Suppress("unused", "UNUSED_PARAMETER")
package com.google.firebase.crashlytics
/** The iPhone and iPad app sends no crash reports to Google; what would be sent goes to the app's own log. */
class FirebaseCrashlytics private constructor() { fun setCustomKey(k: String, v: String) {}; fun setCustomKey(k: String, v: Boolean) {}; fun setCustomKey(k: String, v: Int) {}; fun setCustomKey(k: String, v: Long) {}; fun log(m: String) {}; fun recordException(t: Throwable) { android.util.Log.w("Crash", "Reported", t) }; fun setUserId(u: String) {}; fun setCrashlyticsCollectionEnabled(b: Boolean) {}; fun deleteUnsentReports() {}; fun sendUnsentReports() {}; companion object { private val one = FirebaseCrashlytics(); fun getInstance() = one } }
