@file:Suppress("unused")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.media

import android.os.Handler
import android.os.Looper
import kotlinx.cinterop.useContents
import platform.AVFAudio.*
import platform.UIKit.UISlider
import platform.UIKit.UIView
import platform.VideoToolbox.VTIsHardwareDecodeSupported

/** The iPhone's or iPad's own volume, in the 15 steps Android shows. */
class AudioManager {
    private val s get() = AVAudioSession.sharedInstance()
    private var before = 0
    fun getStreamMaxVolume(s: Int) = MAX
    fun getStreamMinVolume(s: Int) = 0
    fun getStreamVolume(s: Int): Int = (Volume.now() * MAX + .5f).toInt()
    fun isStreamMute(s: Int) = getStreamVolume(s) == 0
    fun setStreamVolume(s: Int, v: Int, f: Int) { Volume.set(v.coerceIn(0, MAX) / MAX.toFloat()) }
    fun adjustStreamVolume(s: Int, d: Int, f: Int) {
        val v = getStreamVolume(s)
        when (d) { ADJUST_RAISE -> setStreamVolume(s, v + 1, f); ADJUST_LOWER -> setStreamVolume(s, v - 1, f); ADJUST_TOGGLE_MUTE -> if (v > 0) { before = v; setStreamVolume(s, 0, f) } else setStreamVolume(s, if (before > 0) before else MAX / 3, f); ADJUST_MUTE -> { before = v; setStreamVolume(s, 0, f) }; ADJUST_UNMUTE -> setStreamVolume(s, before, f) }
    }
    fun adjustVolume(d: Int, f: Int) = adjustStreamVolume(STREAM_MUSIC, d, f)
    fun playSoundEffect(k: Int) {}
    fun playSoundEffect(k: Int, v: Float) {}
    fun getProperty(k: String): String? = when (k) { PROPERTY_OUTPUT_SAMPLE_RATE -> s.sampleRate.toInt().toString(); else -> null }
    val isMusicActive: Boolean get() = s.isOtherAudioPlaying()
    val isVolumeFixed get() = false
    var mode = 0
    fun requestAudioFocus(r: AudioFocusRequest) = AUDIOFOCUS_REQUEST_GRANTED
    fun requestAudioFocus(l: OnAudioFocusChangeListener?, s: Int, d: Int) = AUDIOFOCUS_REQUEST_GRANTED
    fun abandonAudioFocusRequest(r: AudioFocusRequest) = AUDIOFOCUS_REQUEST_GRANTED
    fun abandonAudioFocus(l: OnAudioFocusChangeListener?) = AUDIOFOCUS_REQUEST_GRANTED
    fun getDevices(f: Int): Array<AudioDeviceInfo> = s.currentRoute.outputs.map { o -> o as AVAudioSessionPortDescription
        AudioDeviceInfo(when (o.portType) { AVAudioSessionPortHDMI -> AudioDeviceInfo.TYPE_HDMI; AVAudioSessionPortBluetoothA2DP, AVAudioSessionPortBluetoothLE, AVAudioSessionPortBluetoothHFP -> AudioDeviceInfo.TYPE_BLUETOOTH_A2DP; AVAudioSessionPortHeadphones -> AudioDeviceInfo.TYPE_WIRED_HEADPHONES; AVAudioSessionPortUSBAudio -> AudioDeviceInfo.TYPE_USB_DEVICE; AVAudioSessionPortLineOut -> AudioDeviceInfo.TYPE_LINE_ANALOG; AVAudioSessionPortBuiltInSpeaker -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER; AVAudioSessionPortBuiltInReceiver -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE; else -> AudioDeviceInfo.TYPE_IP }, o.portName, intArrayOf(maxOf(o.channels?.size ?: 0, 2))) }.toTypedArray()
    fun registerAudioDeviceCallback(c: AudioDeviceCallback, h: Handler?) {}
    fun unregisterAudioDeviceCallback(c: AudioDeviceCallback) {}
    fun interface OnAudioFocusChangeListener { fun onAudioFocusChange(focusChange: Int) }
    companion object {
        private const val MAX = 15
        const val STREAM_MUSIC = 3; const val GET_DEVICES_OUTPUTS = 2; const val GET_DEVICES_INPUTS = 1; const val ADJUST_RAISE = 1; const val ADJUST_LOWER = -1; const val ADJUST_SAME = 0; const val ADJUST_MUTE = -100; const val ADJUST_UNMUTE = 100; const val ADJUST_TOGGLE_MUTE = 101; const val FLAG_SHOW_UI = 1
        const val AUDIOFOCUS_GAIN = 1; const val AUDIOFOCUS_GAIN_TRANSIENT = 2; const val AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3; const val AUDIOFOCUS_LOSS = -1; const val AUDIOFOCUS_LOSS_TRANSIENT = -2; const val AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3; const val AUDIOFOCUS_REQUEST_GRANTED = 1; const val AUDIOFOCUS_REQUEST_FAILED = 0
        const val PROPERTY_OUTPUT_SAMPLE_RATE = "android.media.property.OUTPUT_SAMPLE_RATE"; const val ACTION_AUDIO_BECOMING_NOISY = "android.media.AUDIO_BECOMING_NOISY"; const val DIRECT_PLAYBACK_BITSTREAM_SUPPORTED = 4; const val AUDIO_SESSION_ID_GENERATE = 0
        fun getDirectPlaybackSupport(f: AudioFormat, a: AudioAttributes) = 0
    }
}
/** iOS lets an app change the volume only through its own volume slider. */
object Volume {
    private var view: UIView? = null; private var asked = -1f; private var askedAt = 0L
    fun now(): Float { if (asked >= 0 && android.os.SystemClock.elapsedRealtime() - askedAt < 400) return asked; return AVAudioSession.sharedInstance().outputVolume }
    fun set(v: Float) { asked = v; askedAt = android.os.SystemClock.elapsedRealtime(); platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { val w = host() ?: return@dispatch_async; (w.subviews.firstOrNull { it is UISlider } as? UISlider)?.setValue(v, false) } }
    /** In the window but out of sight, so that iOS does not draw its own volume bar over the app's. */
    fun host(): UIView? { view?.let { if (it.window != null) return it }; val w = platform.UIKit.UIApplication.sharedApplication.windows.firstOrNull() as? platform.UIKit.UIWindow ?: return null; val m = view ?: platform.MediaPlayer.MPVolumeView(platform.CoreGraphics.CGRectMake(-2000.0, -2000.0, 100.0, 40.0)).also { it.alpha = 0.01; view = it }; w.addSubview(m); return m }
}
class AudioDeviceInfo internal constructor(val type: Int, val productName: CharSequence, val channelCounts: IntArray) {
    val id = type; val isSink = true; val encodings = IntArray(0); val sampleRates = IntArray(0); val channelMasks = IntArray(0)
    companion object { const val TYPE_UNKNOWN = 0; const val TYPE_BUILTIN_EARPIECE = 1; const val TYPE_BUILTIN_SPEAKER = 2; const val TYPE_WIRED_HEADSET = 3; const val TYPE_WIRED_HEADPHONES = 4; const val TYPE_LINE_ANALOG = 5; const val TYPE_LINE_DIGITAL = 6; const val TYPE_BLUETOOTH_SCO = 7; const val TYPE_BLUETOOTH_A2DP = 8; const val TYPE_HDMI = 9; const val TYPE_HDMI_ARC = 10; const val TYPE_USB_DEVICE = 11; const val TYPE_USB_ACCESSORY = 12; const val TYPE_IP = 20; const val TYPE_USB_HEADSET = 22; const val TYPE_HEARING_AID = 23; const val TYPE_BLE_HEADSET = 26; const val TYPE_BLE_SPEAKER = 27; const val TYPE_HDMI_EARC = 29 }
}
abstract class AudioDeviceCallback { open fun onAudioDevicesAdded(a: Array<AudioDeviceInfo>) {}; open fun onAudioDevicesRemoved(a: Array<AudioDeviceInfo>) {} }
class AudioAttributes private constructor(val usage: Int, val contentType: Int) {
    class Builder { private var u = 0; private var c = 0; fun setUsage(x: Int) = apply { u = x }; fun setContentType(x: Int) = apply { c = x }; fun setLegacyStreamType(x: Int) = this; fun setFlags(x: Int) = this; fun build() = AudioAttributes(u, c) }
    companion object { const val USAGE_UNKNOWN = 0; const val USAGE_MEDIA = 1; const val USAGE_ASSISTANCE_SONIFICATION = 13; const val USAGE_GAME = 14; const val CONTENT_TYPE_UNKNOWN = 0; const val CONTENT_TYPE_SPEECH = 1; const val CONTENT_TYPE_MUSIC = 2; const val CONTENT_TYPE_MOVIE = 3 }
}
class AudioFocusRequest private constructor() { class Builder(g: Int) { fun setAudioAttributes(a: AudioAttributes) = this; fun setOnAudioFocusChangeListener(l: AudioManager.OnAudioFocusChangeListener) = this; fun setWillPauseWhenDucked(b: Boolean) = this; fun setAcceptsDelayedFocusGain(b: Boolean) = this; fun build() = AudioFocusRequest() } }
class AudioFormat private constructor(val encoding: Int, val sampleRate: Int, val channelMask: Int) {
    val channelCount get() = channelMask.countOneBits()
    class Builder { private var e = 0; private var r = 0; private var m = 0; fun setEncoding(x: Int) = apply { e = x }; fun setSampleRate(x: Int) = apply { r = x }; fun setChannelMask(x: Int) = apply { m = x }; fun build() = AudioFormat(e, r, m) }
    companion object { const val ENCODING_INVALID = 0; const val ENCODING_PCM_16BIT = 2; const val ENCODING_PCM_8BIT = 3; const val ENCODING_PCM_FLOAT = 4; const val ENCODING_AC3 = 5; const val ENCODING_E_AC3 = 6; const val ENCODING_DTS = 7; const val ENCODING_DTS_HD = 8; const val ENCODING_DOLBY_TRUEHD = 14; const val ENCODING_E_AC3_JOC = 18; const val ENCODING_PCM_24BIT_PACKED = 21; const val ENCODING_PCM_32BIT = 22
        const val CHANNEL_OUT_FRONT_LEFT = 4; const val CHANNEL_OUT_FRONT_RIGHT = 8; const val CHANNEL_OUT_FRONT_CENTER = 16; const val CHANNEL_OUT_MONO = 4; const val CHANNEL_OUT_STEREO = 12; const val CHANNEL_OUT_5POINT1 = 252; const val CHANNEL_OUT_7POINT1_SURROUND = 6396; const val CHANNEL_IN_MONO = 16 }
}
object AudioTrack { fun isDirectPlaybackSupported(f: AudioFormat, a: AudioAttributes) = false }

/** What this iPhone or iPad decodes in hardware, and what the built-in player decodes itself. */
class MediaCodecList(k: Int) {
    val codecInfos: Array<MediaCodecInfo> get() = all
    fun findDecoderForFormat(f: MediaFormat): String? { val m = f.getString(MediaFormat.KEY_MIME) ?: return null; return all.firstOrNull { c -> c.supportedTypes.any { it.equals(m, true) } }?.name }
    companion object {
        const val REGULAR_CODECS = 0; const val ALL_CODECS = 1
        private fun code(s: String) = s.fold(0u) { a, c -> (a shl 8) or c.code.toUInt() }
        private fun hw(s: String) = VTIsHardwareDecodeSupported(code(s))
        private fun codec(hw: Boolean, mime: String, vararg p: Int, w: Int = 3840, h: Int = 2160, fps: Double = 60.0) = MediaCodecInfo((if (hw) "apple.videotoolbox." else "ffmpeg.") + mime.substringAfter('/'), arrayOf(mime), hw, p.map { MediaCodecInfo.CodecProfileLevel().apply { profile = it } }.toTypedArray(), MediaCodecInfo.VideoCapabilities(w, h, fps))
        private val all: Array<MediaCodecInfo> by lazy {
            val l = ArrayList<MediaCodecInfo>(); val hevc = hw("hvc1"); val av1 = hw("av01"); val vp9 = hw("vp09")
            l += codec(hw("avc1"), "video/avc", 1, 2, 8); if (hevc) l += codec(true, "video/hevc", 1, 2, 4096); l += codec(false, "video/hevc", 1, 2, 4096, w = 1920, h = 1080)
            if (av1) l += codec(true, "video/av01", 1, 2); l += codec(false, "video/av01", 1, 2, w = 1920, h = 1080); if (vp9) l += codec(true, "video/x-vnd.on2.vp9", 1, 4); l += codec(false, "video/x-vnd.on2.vp9", 1, 4, w = 1920, h = 1080)
            l += codec(false, "video/mpeg2", w = 1920, h = 1080); l += codec(false, "video/wvc1", w = 1920, h = 1080); l += codec(false, "video/mp4v-es", w = 1920, h = 1080)
            if (hw("dvh1")) l += codec(true, "video/dolby-vision", 32, 256)
            for (m in listOf("audio/mp4a-latm", "audio/mpeg", "audio/mpeg-L2", "audio/opus", "audio/vorbis", "audio/flac")) l += MediaCodecInfo("ffmpeg." + m.substringAfter('/'), arrayOf(m), false, emptyArray(), null)
            l.toTypedArray()
        }
    }
}
class MediaCodecInfo internal constructor(val name: String, val supportedTypes: Array<String>, val isHardwareAccelerated: Boolean, private val p: Array<CodecProfileLevel>, private val v: VideoCapabilities?) {
    val isEncoder = false; val isSoftwareOnly get() = !isHardwareAccelerated; val isVendor get() = isHardwareAccelerated; val canonicalName get() = name; val isAlias = false
    fun getCapabilitiesForType(t: String): CodecCapabilities { require(supportedTypes.any { it.equals(t, true) }) { "codec does not support type" }; return CodecCapabilities(p, v) }
    class CodecCapabilities internal constructor(val profileLevels: Array<CodecProfileLevel>, val videoCapabilities: VideoCapabilities?) { fun isFeatureSupported(f: String) = false; val maxSupportedInstances = 16; companion object { const val FEATURE_SecurePlayback = "secure-playback"; const val FEATURE_TunneledPlayback = "tunneled-playback" } }
    class VideoCapabilities internal constructor(private val w: Int, private val h: Int, private val fps: Double) { fun isSizeSupported(x: Int, y: Int) = x <= w && y <= h; fun areSizeAndRateSupported(x: Int, y: Int, r: Double) = isSizeSupported(x, y) && r <= fps * 2; fun getSupportedFrameRatesFor(x: Int, y: Int) = android.util.Range(1.0, if (x <= 1920) fps * 2 else fps) }
    class CodecProfileLevel { var profile = 0; var level = 0
        companion object { const val HEVCProfileMain = 1; const val HEVCProfileMain10 = 2; const val HEVCProfileMain10HDR10 = 4096; const val VP9Profile0 = 1; const val VP9Profile2 = 4; const val AVCProfileHigh = 8; const val AVCProfileHigh10 = 16; const val DolbyVisionProfileDvheStn = 32; const val DolbyVisionProfileDvheDtb = 128; const val DolbyVisionProfileDvheSt = 256; const val DolbyVisionProfileDvheDtr = 16; const val DolbyVisionProfileDvavSe = 512 } }
}
class MediaFormat { private val m = HashMap<String, Any>(); fun getString(k: String): String? = m[k] as? String; fun setString(k: String, v: String?) { if (v == null) m.remove(k) else m[k] = v }; fun getInteger(k: String): Int = m[k] as? Int ?: throw NullPointerException(k); fun getInteger(k: String, d: Int) = m[k] as? Int ?: d; fun setInteger(k: String, v: Int) { m[k] = v }; fun getLong(k: String): Long = (m[k] as? Number)?.toLong() ?: throw NullPointerException(k); fun setLong(k: String, v: Long) { m[k] = v }; fun getFloat(k: String): Float = (m[k] as? Number)?.toFloat() ?: throw NullPointerException(k); fun setFloat(k: String, v: Float) { m[k] = v }; fun containsKey(k: String) = k in m; fun setByteBuffer(k: String, v: java.nio.ByteBuffer) { m[k] = v }; fun getByteBuffer(k: String) = m[k] as? java.nio.ByteBuffer
    companion object { const val KEY_MIME = "mime"; const val KEY_FRAME_RATE = "frame-rate"; const val KEY_WIDTH = "width"; const val KEY_HEIGHT = "height"; const val KEY_SAMPLE_RATE = "sample-rate"; const val KEY_CHANNEL_COUNT = "channel-count"; const val KEY_CHANNEL_MASK = "channel-mask"; const val KEY_PCM_ENCODING = "pcm-encoding"; const val KEY_DURATION = "durationUs"; const val KEY_LANGUAGE = "language"; const val MIMETYPE_VIDEO_AVC = "video/avc"; const val MIMETYPE_VIDEO_HEVC = "video/hevc"; const val MIMETYPE_VIDEO_AV1 = "video/av01"; const val MIMETYPE_VIDEO_DOLBY_VISION = "video/dolby-vision"; const val MIMETYPE_AUDIO_AAC = "audio/mp4a-latm"; const val MIMETYPE_AUDIO_AC3 = "audio/ac3"; const val MIMETYPE_AUDIO_EAC3 = "audio/eac3"
        fun createAudioFormat(m: String, r: Int, c: Int) = MediaFormat().apply { setString(KEY_MIME, m); setInteger(KEY_SAMPLE_RATE, r); setInteger(KEY_CHANNEL_COUNT, c) }; fun createVideoFormat(m: String, w: Int, h: Int) = MediaFormat().apply { setString(KEY_MIME, m); setInteger(KEY_WIDTH, w); setInteger(KEY_HEIGHT, h) } }
}
/** The player reports the frame rate itself; files are not opened a second time for it. */
class MediaExtractor { val trackCount = 0; val sampleTime = -1L; fun setDataSource(u: String) { throw java.io.IOException("Not available") }; fun setDataSource(u: String, h: Map<String, String>?) { throw java.io.IOException("Not available") }; fun getTrackFormat(i: Int) = MediaFormat(); fun selectTrack(i: Int) {}; fun advance() = false; fun release() {}; fun seekTo(t: Long, m: Int) {}; companion object { const val SEEK_TO_PREVIOUS_SYNC = 0 } }

/** Only what photos need: how the picture was held. */
class ExifInterface(s: java.io.InputStream) {
    private val o = orientation(s.readBytes())
    fun getAttributeInt(t: String, d: Int) = if (t == TAG_ORIENTATION && o > 0) o else d
    private fun orientation(b: ByteArray): Int {
        fun u(i: Int) = if (i < b.size) b[i].toInt() and 255 else 0
        if (u(0) != 0xFF || u(1) != 0xD8) return 0; var p = 2
        while (p + 4 < b.size && u(p) == 0xFF) { val n = u(p + 2) * 256 + u(p + 3)
            if (u(p + 1) == 0xE1 && u(p + 4) == 'E'.code && u(p + 5) == 'x'.code) { val t = p + 10; val le = u(t) == 'I'.code
                fun s2(i: Int) = if (le) u(i) or (u(i + 1) shl 8) else (u(i) shl 8) or u(i + 1)
                fun s4(i: Int) = if (le) s2(i) or (s2(i + 2) shl 16) else (s2(i) shl 16) or s2(i + 2)
                val d = t + s4(t + 4); for (k in 0 until s2(d)) { val e = d + 2 + k * 12; if (s2(e) == 0x112) return s2(e + 8) }; return 0 }
            if (u(p + 1) == 0xDA) return 0; p += 2 + n }
        return 0
    }
    companion object { const val TAG_ORIENTATION = "Orientation"; const val ORIENTATION_UNDEFINED = 0; const val ORIENTATION_NORMAL = 1; const val ORIENTATION_FLIP_HORIZONTAL = 2; const val ORIENTATION_ROTATE_180 = 3; const val ORIENTATION_FLIP_VERTICAL = 4; const val ORIENTATION_TRANSPOSE = 5; const val ORIENTATION_ROTATE_90 = 6; const val ORIENTATION_TRANSVERSE = 7; const val ORIENTATION_ROTATE_270 = 8 }
}
