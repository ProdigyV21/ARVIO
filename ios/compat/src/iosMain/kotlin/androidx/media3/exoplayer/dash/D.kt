package androidx.media3.exoplayer.dash
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
object DashMediaSource { class Factory(private val d: DataSource.Factory) : MediaSource.Factory { private var p: LoadErrorHandlingPolicy? = null; override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = apply { this.p = p }; override fun createMediaSource(item: MediaItem): MediaSource = MediaSource(item, d, C.CONTENT_TYPE_DASH, p) } }
