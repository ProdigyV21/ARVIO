@file:Suppress("unused")
package android.content.pm

import android.content.ComponentName
import android.content.Intent

open class PackageItemInfo
object ApplicationInfo { val flags = 0; val packageName = "com.arvio.tv"; val sourceDir = ""; val uid = 0; val targetSdkVersion = 35; val minSdkVersion = 24; val nativeLibraryDir = ""; const val FLAG_DEBUGGABLE = 2; const val FLAG_SYSTEM = 1; const val FLAG_LARGE_HEAP = 1 shl 20; const val CATEGORY_VIDEO = 2 }
class PackageInfo(val versionName: String?, val longVersionCode: Long) { val firstInstallTime: Long get() = java.io.File(platform.Foundation.NSBundle.mainBundle.bundlePath).lastModified(); val lastUpdateTime: Long get() = firstInstallTime; val versionCode get() = longVersionCode.toInt(); val packageName = "com.arvio.tv" }
class ActivityInfo { val name = ""; val packageName = ""
    companion object { const val SCREEN_ORIENTATION_UNSPECIFIED = -1; const val SCREEN_ORIENTATION_LANDSCAPE = 0; const val SCREEN_ORIENTATION_PORTRAIT = 1; const val SCREEN_ORIENTATION_SENSOR_LANDSCAPE = 6; const val SCREEN_ORIENTATION_SENSOR_PORTRAIT = 7; const val SCREEN_ORIENTATION_FULL_SENSOR = 10; const val SCREEN_ORIENTATION_USER_LANDSCAPE = 11; const val SCREEN_ORIENTATION_USER_PORTRAIT = 12; const val SCREEN_ORIENTATION_FULL_USER = 13; const val SCREEN_ORIENTATION_LOCKED = 14; const val SCREEN_ORIENTATION_SENSOR = 4; const val SCREEN_ORIENTATION_USER = 2 } }
object ServiceInfo { const val FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1; const val FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK = 2; const val FOREGROUND_SERVICE_TYPE_SPECIAL_USE = 1 shl 30 }
class ResolveInfo { val activityInfo = ActivityInfo() ; fun loadLabel(p: PackageManager): CharSequence = "" }
class InstallSourceInfo { val installingPackageName: String? = null }
object PackageManager {
    const val PERMISSION_GRANTED = 0; const val PERMISSION_DENIED = -1; const val FEATURE_LEANBACK = "android.software.leanback"; const val FEATURE_TELEVISION = "android.hardware.type.television"; const val FEATURE_TOUCHSCREEN = "android.hardware.touchscreen"; const val FEATURE_PICTURE_IN_PICTURE = "android.software.picture_in_picture"; const val FEATURE_MICROPHONE = "android.hardware.microphone"; const val MATCH_DEFAULT_ONLY = 65536; const val GET_META_DATA = 128; const val FEATURE_TELEPHONY = "android.hardware.telephony"
    fun hasSystemFeature(f: String) = f == FEATURE_TOUCHSCREEN || f == FEATURE_MICROPHONE || f == FEATURE_PICTURE_IN_PICTURE
    class NameNotFoundException(m: String? = null) : Exception(m)
    private val bundle get() = platform.Foundation.NSBundle.mainBundle
    fun getPackageInfo(n: String, f: Int): PackageInfo { if (n != "com.arvio.tv") throw NameNotFoundException(n); return PackageInfo(bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String, (bundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.toLongOrNull() ?: 0) }
    fun getApplicationInfo(n: String, f: Int): ApplicationInfo { if (n != "com.arvio.tv") throw NameNotFoundException(n); return ApplicationInfo }
    fun getLaunchIntentForPackage(n: String): Intent? = null
    fun getLeanbackLaunchIntentForPackage(n: String): Intent? = null
    fun queryIntentActivities(i: Intent, f: Int): List<ResolveInfo> = emptyList()
    fun resolveActivity(i: Intent, f: Int): ResolveInfo? = if (i.resolveActivity(this) != null) ResolveInfo() else null
    fun canRequestPackageInstalls() = false
    fun getInstallerPackageName(n: String): String? = null
    fun getInstallSourceInfo(n: String) = InstallSourceInfo()
    fun getApplicationLabel(i: ApplicationInfo): CharSequence = "ARVIO"
    fun setComponentEnabledSetting(c: ComponentName, s: Int, f: Int) {}
}
