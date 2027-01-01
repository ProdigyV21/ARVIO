@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer.audio
interface AudioSink { class AudioTrackConfig(val encoding: Int, val sampleRate: Int, val channelConfig: Int, val tunneling: Boolean, val offload: Boolean, val bufferSize: Int) }
/** iOS sends decoded sound to every speaker; what the receiver supports is the system's business. */
class AudioCapabilities private constructor() { val maxChannelCount = 8; fun supportsEncoding(e: Int) = e == 2; companion object { fun getCapabilities(c: android.content.Context) = AudioCapabilities(); fun getCapabilities(c: android.content.Context, a: Any?, d: Any?) = AudioCapabilities() } }
