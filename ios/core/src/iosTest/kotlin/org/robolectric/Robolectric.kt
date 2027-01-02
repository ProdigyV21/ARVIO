@file:Suppress("unused")
package org.robolectric

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import java.time.Duration

/** Robolectric gives every test a new phone; here it is the same one with everything wiped. */
object RuntimeEnvironment {
    private val app by lazy { object : Application() {}.also { it.start() } }
    fun getApplication(): Application = app
    fun fresh() {
        val data = app.filesDir.parentFile!!
        java.io.File(data, "shared_prefs").listFiles()?.forEach { app.getSharedPreferences(it.name.substringBeforeLast('.'), 0).edit().clear().commit() }
        for (d in listOf("files", "databases", "no_backup")) java.io.File(data, d).listFiles()?.forEach { it.deleteRecursively() }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}

object Shadows { fun shadowOf(l: Looper) = ShadowLooper }
/** The main thread's work is done for real, so waiting takes the time that it says. */
object ShadowLooper {
    fun idle() = arvio.test.TestApp.turn()
    fun idleFor(d: Duration) { val end = SystemClock.elapsedRealtime() + d.toMillis(); do arvio.test.TestApp.turn() while (SystemClock.elapsedRealtime() < end) }
}
