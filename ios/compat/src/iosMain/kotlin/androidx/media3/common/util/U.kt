@file:Suppress("unused")
package androidx.media3.common.util
import arvio.compat.text.Regex
import arvio.compat.text.matches
import android.net.Uri
import androidx.media3.common.C
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.TYPEALIAS, AnnotationTarget.FIELD, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER) @RequiresOptIn(level = RequiresOptIn.Level.WARNING) annotation class UnstableApi
fun interface Consumer<T> { fun accept(t: T) }
class StuckPlayerException(val stuckType: Int = 0, val timeoutMs: Int = 0) : IllegalStateException("Player stuck") { companion object { const val STUCK_BUFFERING_NOT_LOADING = 1; const val STUCK_BUFFERING_NO_PROGRESS = 2; const val STUCK_PLAYING_NO_PROGRESS = 3; const val STUCK_PLAYING_NOT_ENDING = 4 } }
object Util {
    fun inferContentType(u: Uri): Int { val p = (u.path ?: "").lowercase(); return if (u.scheme.equals("rtsp", true)) C.CONTENT_TYPE_RTSP else if (p.endsWith(".mpd")) C.CONTENT_TYPE_DASH else if (p.endsWith(".m3u8")) C.CONTENT_TYPE_HLS else if (Regex(".*\\.isml?(/(manifest(.*)?)?)?").matches(p)) C.CONTENT_TYPE_SS else C.CONTENT_TYPE_OTHER }
    fun inferContentTypeForUriAndMimeType(u: Uri, m: String?): Int = when (m) { null -> inferContentType(u); androidx.media3.common.MimeTypes.APPLICATION_MPD -> C.CONTENT_TYPE_DASH; androidx.media3.common.MimeTypes.APPLICATION_M3U8 -> C.CONTENT_TYPE_HLS; androidx.media3.common.MimeTypes.APPLICATION_SS -> C.CONTENT_TYPE_SS; androidx.media3.common.MimeTypes.APPLICATION_RTSP -> C.CONTENT_TYPE_RTSP; else -> C.CONTENT_TYPE_OTHER }
    fun usToMs(us: Long) = if (us == C.TIME_UNSET || us == C.TIME_END_OF_SOURCE) us else us / 1000; fun msToUs(ms: Long) = if (ms == C.TIME_UNSET || ms == C.TIME_END_OF_SOURCE) ms else ms * 1000
}
