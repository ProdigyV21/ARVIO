@file:Suppress("unused", "UNUSED_PARAMETER")
package android.provider
import android.content.ContentResolver
import android.net.Uri
interface BaseColumns { companion object { const val _ID = "_id"; const val _COUNT = "_count" } }
object OpenableColumns { const val DISPLAY_NAME = "_display_name"; const val SIZE = "_size" }
object MediaStore { object Images { object Media { val EXTERNAL_CONTENT_URI: Uri = Uri.parse("content://media/external/images/media") } } }
class Settings {
    object Secure { const val ANDROID_ID = "android_id"
        /** One fixed id for this installation: iOS gives no device number. */
        fun getString(r: ContentResolver, k: String): String? = if (k == ANDROID_ID) id else null
        private val id: String by lazy { arvio.compat.Keychain.get("device.id")?.decodeToString() ?: java.util.UUID.randomUUID().toString().replace("-", "").take(16).also { arvio.compat.Keychain.set("device.id", it.encodeToByteArray()) } } }
    object Global { const val ANIMATOR_DURATION_SCALE = "animator_duration_scale"; const val DEVICE_NAME = "device_name"
        fun getString(r: ContentResolver, k: String): String? = if (k == DEVICE_NAME) platform.UIKit.UIDevice.currentDevice.name else null
        fun getFloat(r: ContentResolver, k: String, d: Float): Float = if (k == ANIMATOR_DURATION_SCALE && platform.UIKit.UIAccessibilityIsReduceMotionEnabled()) 0f else d
        fun getInt(r: ContentResolver, k: String, d: Int) = d }
    object System { const val SCREEN_BRIGHTNESS = "screen_brightness"; fun getUriFor(k: String): Uri? = Uri.parse("content://settings/system/$k"); fun getInt(r: ContentResolver, k: String, d: Int) = if (k == SCREEN_BRIGHTNESS) (platform.UIKit.UIScreen.mainScreen.brightness * 255).toInt() else d; fun getInt(r: ContentResolver, k: String) = getInt(r, k, 0) }
    companion object { const val ACTION_SETTINGS = "android.settings.SETTINGS"; const val ACTION_MANAGE_UNKNOWN_APP_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES"; const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"; const val ACTION_MANAGE_OVERLAY_PERMISSION = "android.settings.action.MANAGE_OVERLAY_PERMISSION"; const val ACTION_ACCESSIBILITY_SETTINGS = "android.settings.ACCESSIBILITY_SETTINGS"; fun canDrawOverlays(c: android.content.Context) = false }
}
