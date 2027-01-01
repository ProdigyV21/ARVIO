@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer.source
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory

class TrackGroupArray(vararg g: TrackGroup) { private val l = g.toList(); val length get() = l.size; val isEmpty get() = l.isEmpty(); fun get(i: Int) = l[i]; fun indexOf(g: TrackGroup) = l.indexOf(g); companion object { val EMPTY = TrackGroupArray() } }
/** What to play and who fetches it. */
open class MediaSource internal constructor(private val item: MediaItem, internal val factory: DataSource.Factory, internal val type: Int, internal val policy: LoadErrorHandlingPolicy?, internal val extraAudio: MediaSource? = null, internal val subtitleFactory: DataSource.Factory? = null) { fun getMediaItem() = item; val mediaItem get() = item
    class MediaPeriodId(val periodUid: Any, val windowSequenceNumber: Long = 0)
    interface Factory { fun createMediaSource(item: MediaItem): MediaSource; fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy): Factory; fun setDrmSessionManagerProvider(p: Any): Factory = this; fun getSupportedTypes(): IntArray = intArrayOf(0, 1, 2, 3, 4) } }
class MergingMediaSource(vararg s: MediaSource) : MediaSource(s[0].mediaItem, s[0].factory, s[0].type, s[0].policy, s.getOrNull(1)) { constructor(a: Boolean, vararg s: MediaSource) : this(*s); constructor(a: Boolean, b: Boolean, vararg s: MediaSource) : this(*s) }
class DefaultMediaSourceFactory private constructor(private var d: DataSource.Factory) : MediaSource.Factory { private var p: LoadErrorHandlingPolicy? = null; constructor(c: Context) : this(DefaultDataSource.Factory(c) as DataSource.Factory); constructor(c: Context, e: ExtractorsFactory) : this(DefaultDataSource.Factory(c) as DataSource.Factory); constructor(c: DataSource.Factory, e: ExtractorsFactory? = null) : this(c)
    fun setDataSourceFactory(f: DataSource.Factory) = apply { d = f }; override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = apply { this.p = p }; fun setLiveTargetOffsetMs(x: Long) = this; fun setLiveMaxOffsetMs(x: Long) = this; fun setLiveMinOffsetMs(x: Long) = this; fun setLiveMinSpeed(x: Float) = this; fun setLiveMaxSpeed(x: Float) = this; fun setSubtitleParserFactory(x: Any) = this; fun experimentalParseSubtitlesDuringExtraction(b: Boolean) = this
    override fun createMediaSource(item: MediaItem): MediaSource { val l = item.localConfiguration; return MediaSource(item, d, if (l == null) C.CONTENT_TYPE_OTHER else Util.inferContentTypeForUriAndMimeType(l.uri, l.mimeType), p) } }
object ProgressiveMediaSource { class Factory(private val d: DataSource.Factory, e: ExtractorsFactory? = null) : MediaSource.Factory { private var p: LoadErrorHandlingPolicy? = null; override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = apply { this.p = p }; fun setContinueLoadingCheckIntervalBytes(i: Int) = this; override fun createMediaSource(item: MediaItem): MediaSource = MediaSource(item, d, C.CONTENT_TYPE_OTHER, p) } }
