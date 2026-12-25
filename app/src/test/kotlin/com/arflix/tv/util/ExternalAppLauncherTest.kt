package com.arflix.tv.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ExternalAppLauncherTest {
    private val application = RuntimeEnvironment.getApplication()
    private val context: Context get() = application

    @Before
    fun failWithoutAnApp() = shadowOf(application).checkActivities(true)

    private fun install(packageName: String, scheme: String) {
        val component = ComponentName(packageName, "$packageName.Main")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme(scheme)
            })
        }
    }

    @Test
    fun `opens the link in the app that takes it`() {
        install("com.amazon.amazonvideo.livingroom", "https")
        assertTrue(ExternalAppLauncher.open(context, listOf("https://watch.amazon.com/detail?gti=1")))
        val started = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://watch.amazon.com/detail?gti=1", started.dataString)
    }

    @Test
    fun `falls through to the next link`() {
        install("com.netflix.mediaclient", "https")
        assertTrue(ExternalAppLauncher.open(context, listOf("nflx://title/1", "https://www.netflix.com/title/1")))
        assertEquals("https://www.netflix.com/title/1", shadowOf(application).nextStartedActivity.dataString)
    }

    @Test
    fun `reports when no app can open it`() {
        assertFalse(ExternalAppLauncher.open(context, listOf("https://www.netflix.com/title/1")))
    }

    @Test
    fun `the tv stand-in for a browser does not count as an app`() {
        install("com.google.android.tv.frameworkpackagestubs", "https")
        assertFalse(ExternalAppLauncher.open(context, listOf("https://www.netflix.com/title/1")))
        assertNull(shadowOf(application).nextStartedActivity)
    }

    @Test
    fun `an intent link keeps its app but not a component or file access`() {
        val link = "intent://watch.amazon.com/detail?gti=1#Intent;scheme=https;" +
            "package=com.amazon.amazonvideo.livingroom;component=com.example/.Private;launchFlags=0x1;end"
        val intent = ExternalAppLauncher.intentFor(context, link)!!
        assertEquals("https://watch.amazon.com/detail?gti=1", intent.dataString)
        assertEquals("com.amazon.amazonvideo.livingroom", intent.`package`)
        assertNull(intent.component)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Test
    fun `local files and scripts are refused`() {
        listOf("file:///sdcard/a.html", "content://a/b", "javascript:alert(1)", "not a link",
            "intent:///sdcard/a.html#Intent;scheme=file;end").forEach {
            assertNull(it, ExternalAppLauncher.intentFor(context, it))
        }
    }
}
