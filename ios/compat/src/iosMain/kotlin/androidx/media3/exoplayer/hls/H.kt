@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer.hls
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
interface HlsExtractorFactory { val soundTaps: List<androidx.media3.extractor.SoundTap> get() = emptyList(); companion object { val DEFAULT: HlsExtractorFactory = DefaultHlsExtractorFactory() } }
class DefaultHlsExtractorFactory(f: Int = 0, b: Boolean = true) : HlsExtractorFactory
object HlsMediaSource { const val METADATA_TYPE_ID3 = 1; class Factory(private val d: DataSource.Factory) : MediaSource.Factory { private var p: LoadErrorHandlingPolicy? = null; override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = apply { this.p = p }; private var e: HlsExtractorFactory? = null; fun setExtractorFactory(x: HlsExtractorFactory?) = apply { e = x }; fun setAllowChunklessPreparation(b: Boolean) = this; fun setTimestampAdjusterInitializationTimeoutMs(x: Long) = this; fun setUseSessionKeys(b: Boolean) = this; override fun createMediaSource(item: MediaItem): MediaSource = e.let { e -> MediaSource(item, d, C.CONTENT_TYPE_HLS, p, reads = MediaSource.Reads({ e?.soundTaps ?: emptyList() })) } } }
