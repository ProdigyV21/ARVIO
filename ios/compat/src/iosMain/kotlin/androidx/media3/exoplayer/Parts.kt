@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer
import android.content.Context
interface RenderersFactory {
    /** What the app does with subtitles before they show. */
    fun textOutput(output: androidx.media3.exoplayer.text.TextOutput): androidx.media3.exoplayer.text.TextOutput = output
    /** How much later subtitles and sound come, asked time and again. */
    val textOffsetUs: Long get() = 0
    val audioOffsetUs: Long get() = 0
    /** A voice-over that is mixed into the sound, and who wants to hear what plays (16-bit, one channel, 16,000 a second; milliseconds). */
    val voiceOver: VoiceOver? get() = null
    val hears: ((ByteArray, Long) -> Unit)? get() = null
    /** Called on every step of the player; [next]: the lines still to come. */
    fun onPosition(positionUs: Long, next: () -> List<androidx.media3.exoplayer.text.TimedCues>) {}
}
/** A dub of the film, one channel at [rate] samples a second. */
interface VoiceOver { val enabled: Boolean; val rate: Int; fun read(positionUs: Long, count: Int): FloatArray; /** The original makes room. */ fun holds(timeUs: Long): Boolean; /** The film stands still until the dub is there. */ val stops: Boolean; fun onJump() }
/** mpv does the decoding, so these choices have nothing left to change. */
open class DefaultRenderersFactory(c: Context) : RenderersFactory { fun setExtensionRendererMode(m: Int) = this; fun setEnableDecoderFallback(b: Boolean) = this; fun setEnableAudioTrackPlaybackParams(b: Boolean) = this; fun setEnableAudioFloatOutput(b: Boolean) = this; fun setMediaCodecSelector(s: Any) = this; fun setAllowedVideoJoiningTimeMs(t: Long) = this; fun forceEnableMediaCodecAsynchronousQueueing() = this; fun experimentalSetEnableMediaCodecVideoRendererPrewarming(b: Boolean) = this; fun forceDisableMediaCodecAsynchronousQueueing() = this; companion object { const val EXTENSION_RENDERER_MODE_OFF = 0; const val EXTENSION_RENDERER_MODE_ON = 1; const val EXTENSION_RENDERER_MODE_PREFER = 2 } }
interface LoadControl { /** True while the player has to wait, with what it has in hand. */ fun holds(positionUs: Long, bufferedUs: Long): Boolean = false; /** Most seconds and bytes to read ahead, and bytes to keep behind. */ val aheadMs: Int get() = 50_000; val bytes: Int get() = 0; val backMs: Int get() = 0; val startMs: Int get() = 1000; val againMs: Int get() = 2000 }
class DefaultLoadControl internal constructor(override val aheadMs: Int, override val bytes: Int, override val backMs: Int, override val startMs: Int, override val againMs: Int) : LoadControl { class Builder { private var a = 50_000; private var b = 0; private var k = 0; private var s = 1000; private var g = 2000; fun setBufferDurationsMs(min: Int, max: Int, play: Int, again: Int) = apply { a = max; s = play; g = again }; fun setTargetBufferBytes(x: Int) = apply { b = maxOf(0, x) }; fun setBackBuffer(ms: Int, key: Boolean) = apply { k = ms }; fun setPrioritizeTimeOverSizeThresholds(x: Boolean) = this; fun setAllocator(x: Any) = this; fun build() = DefaultLoadControl(a, b, k, s, g) }
    companion object { const val DEFAULT_MIN_BUFFER_MS = 50_000; const val DEFAULT_MAX_BUFFER_MS = 50_000; const val DEFAULT_BUFFER_FOR_PLAYBACK_MS = 1000; const val DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 2000 } }
class SeekParameters(val toleranceBeforeUs: Long, val toleranceAfterUs: Long) { companion object { val EXACT = SeekParameters(0, 0); val CLOSEST_SYNC = SeekParameters(Long.MAX_VALUE, Long.MAX_VALUE); val PREVIOUS_SYNC = SeekParameters(Long.MAX_VALUE, 0); val NEXT_SYNC = SeekParameters(0, Long.MAX_VALUE); val DEFAULT = EXACT } }
class DecoderReuseEvaluation
class DecoderCounters { var droppedBufferCount = 0; var renderedOutputBufferCount = 0 }
class ExoPlaybackException(m: String?, c: Throwable?, code: Int, val type: Int, val rendererFormat: androidx.media3.common.Format? = null, val rendererName: String? = null) : androidx.media3.common.PlaybackException(m, c, code) { val rendererIndex = 0; companion object { const val TYPE_SOURCE = 0; const val TYPE_RENDERER = 1; const val TYPE_UNEXPECTED = 2; const val TYPE_REMOTE = 3 } }
