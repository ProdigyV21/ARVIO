@file:Suppress("unused")
package androidx.media3.exoplayer.analytics
import androidx.media3.common.Format
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.audio.AudioSink
class PlayerId(val name: String = "") { companion object { val UNSET = PlayerId() } }
interface AnalyticsListener { class EventTime(val realtimeMs: Long, val currentPlaybackPositionMs: Long, val totalBufferedDurationMs: Long)
    fun onLoadStarted(eventTime: EventTime, loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo, mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData) {}; fun onAudioDecoderReleased(eventTime: EventTime, decoderName: String) {}; fun onAudioUnderrun(eventTime: EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {}
    fun onVideoInputFormatChanged(eventTime: EventTime, format: Format, reuse: DecoderReuseEvaluation?) {}; fun onAudioInputFormatChanged(eventTime: EventTime, format: Format, reuse: DecoderReuseEvaluation?) {}; fun onDroppedVideoFrames(eventTime: EventTime, droppedFrames: Int, elapsedMs: Long) {}; fun onAudioTrackInitialized(eventTime: EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {}; fun onAudioTrackReleased(eventTime: EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {}; fun onAudioPositionAdvancing(eventTime: EventTime, playoutStartSystemTimeMs: Long) {}; fun onVideoDecoderInitialized(eventTime: EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {}; fun onAudioDecoderInitialized(eventTime: EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {}; fun onBandwidthEstimate(eventTime: EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {} }
