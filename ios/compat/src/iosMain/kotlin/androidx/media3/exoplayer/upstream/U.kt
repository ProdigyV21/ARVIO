@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer.upstream
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.IOException
class LoadEventInfo(val dataSpec: DataSpec, val uri: android.net.Uri = dataSpec.uri)
class MediaLoadData(val dataType: Int = C.DATA_TYPE_MEDIA, val trackType: Int = C.TRACK_TYPE_DEFAULT)
interface LoadErrorHandlingPolicy { class LoadErrorInfo(val loadEventInfo: LoadEventInfo, val mediaLoadData: MediaLoadData, val exception: IOException, val errorCount: Int); class FallbackOptions(val numberOfLocations: Int, val numberOfExcludedLocations: Int, val numberOfTracks: Int, val numberOfExcludedTracks: Int) { fun isFallbackAvailable(t: Int) = false }; class FallbackSelection(val type: Int, val exclusionDurationMs: Long)
    fun getFallbackSelectionFor(fallbackOptions: FallbackOptions, loadErrorInfo: LoadErrorInfo): FallbackSelection?; fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long; fun getMinimumLoadableRetryCount(dataType: Int): Int; fun onLoadTaskConcluded(loadTaskId: Long) {}; companion object { const val FALLBACK_TYPE_LOCATION = 1; const val FALLBACK_TYPE_TRACK = 2 } }
open class DefaultLoadErrorHandlingPolicy(private val min: Int = -1) : LoadErrorHandlingPolicy { override fun getFallbackSelectionFor(fallbackOptions: LoadErrorHandlingPolicy.FallbackOptions, loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): LoadErrorHandlingPolicy.FallbackSelection? = null; override fun getMinimumLoadableRetryCount(dataType: Int) = if (min >= 0) min else 3
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long { val e = loadErrorInfo.exception; return if (e is ParserException || e is java.io.FileNotFoundException || e is HttpDataSource.InvalidContentTypeException || DataSourceException.isCausedByPositionOutOfRange(e)) C.TIME_UNSET else minOf((loadErrorInfo.errorCount - 1) * 1000L, 5000L) }; companion object { const val DEFAULT_MIN_LOADABLE_RETRY_COUNT = 3 } }
interface BandwidthMeter { val bitrateEstimate: Long }
class DefaultBandwidthMeter private constructor(override val bitrateEstimate: Long) : BandwidthMeter { class Builder(c: Context) { private var b = 1_000_000L; fun setInitialBitrateEstimate(x: Long) = apply { b = x }; fun setResetOnNetworkTypeChange(b: Boolean) = this; fun build() = DefaultBandwidthMeter(b) }; companion object { fun getSingletonInstance(c: Context) = Builder(c).build() } }
interface Allocator { val totalBytesAllocated: Int }
class DefaultAllocator(t: Boolean, s: Int) : Allocator { override val totalBytesAllocated = 0 }
