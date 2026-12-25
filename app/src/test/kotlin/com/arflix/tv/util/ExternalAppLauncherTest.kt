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
    fun `an intent link keeps its app and extras but not its flags`() {
        val link = "intent://www.netflix.com/watch/70131314#Intent;launchFlags=0x00800001;scheme=https;" +
            "package=com.netflix.ninja;S.source=30;end"
        val intent = ExternalAppLauncher.intentFor(context, link)!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://www.netflix.com/watch/70131314", intent.dataString)
        assertEquals("com.netflix.ninja", intent.`package`)
        assertEquals("30", intent.getStringExtra("source"))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intent.flags)
    }

    @Test
    fun `an intent link may name a screen of another app but not one of ARVIO`() {
        fun link(component: String) = "intent://rakuten.tv/movies/inception#Intent;scheme=tv.wuaki.apptv;component=$component;end"
        val rakuten = ExternalAppLauncher.intentFor(context, link("tv.wuaki.apptv/.activity.TVLaunchActivity"))!!
        assertEquals("tv.wuaki.apptv", rakuten.component?.packageName)
        assertNull(ExternalAppLauncher.intentFor(context, link("${context.packageName}/.Private")))
    }

    @Test
    fun `local files and scripts are refused`() {
        listOf("file:///sdcard/a.html", "content://a/b", "javascript:alert(1)", "not a link",
            "intent:///sdcard/a.html#Intent;scheme=file;end").forEach {
            assertNull(it, ExternalAppLauncher.intentFor(context, it))
        }
    }
}
