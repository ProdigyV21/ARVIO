package com.arflix.tv.device

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.audio.AudioCapabilities

/** How a video format is decoded here. */
enum class DecodeSupport { HARDWARE, SOFTWARE, NONE }

/** Video formats people meet in releases and live TV, in the order the page lists them. */
enum class VideoFormat(val label: String, val mime: String, val profile: Int?) {
    H264("H.264 (AVC)", "video/avc", null),
    HEVC("HEVC (H.265)", "video/hevc", null),
    HEVC_10BIT("HEVC 10-bit", "video/hevc", CodecProfileLevel.HEVCProfileMain10),
    AV1("AV1", "video/av01", null),
    AV1_10BIT("AV1 10-bit", "video/av01", 2 /* AV1ProfileMain10, API 29 */),
    VP9("VP9", "video/x-vnd.on2.vp9", null),
    VP9_10BIT("VP9 10-bit", "video/x-vnd.on2.vp9", CodecProfileLevel.VP9Profile2),
    MPEG2("MPEG-2", "video/mpeg2", null),
    VC1("VC-1", "video/wvc1", null),
}

data class VideoCapability(
    val format: VideoFormat,
    val support: DecodeSupport,
    /** Largest size the best decoder reports, e.g. 3840 × 2160, and its frame rate there. */
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFps: Int,
)

/** Surround and lossless audio formats, and how each one leaves this device. */
enum class AudioFormat(val label: String, val mime: String, val encoding: Int?) {
    AAC("AAC", "audio/mp4a-latm", null),
    AC3("Dolby Digital", "audio/ac3", C.ENCODING_AC3),
    EAC3("Dolby Digital Plus", "audio/eac3", C.ENCODING_E_AC3),
    EAC3_ATMOS("Dolby Atmos (DD+)", "audio/eac3-joc", C.ENCODING_E_AC3_JOC),
    TRUEHD("Dolby TrueHD / Atmos", "audio/true-hd", C.ENCODING_DOLBY_TRUEHD),
    DTS("DTS", "audio/vnd.dts", C.ENCODING_DTS),
    DTS_HD("DTS-HD MA / DTS:X", "audio/vnd.dts.hd", C.ENCODING_DTS_HD),
    FLAC("FLAC", "audio/flac", null),
    OPUS("Opus", "audio/opus", null),
}

/** How ARVIO plays an audio format here, best first. */
enum class AudioRoute {
    /** Sent untouched to the TV, soundbar or receiver, which decodes it (Atmos and DTS:X stay intact). */
    PASSTHROUGH,
    /** Decoded by the device's own decoder. */
    DEVICE,
    /** Decoded by ARVIO's built-in (FFmpeg) decoder. */
    APP,
    NONE,
}

data class AudioCapability(val format: AudioFormat, val route: AudioRoute)

data class MediaSupport(
    val video: List<VideoCapability>,
    /** Dolby Vision profiles the decoder reports (5, 7, 8 …); empty when it has no Dolby Vision decoder. */
    val dolbyVisionProfiles: List<Int>,
    val audio: List<AudioCapability>,
    /** Most channels the current audio output takes in PCM (2 = stereo, 6 = 5.1, 8 = 7.1). */
    val maxOutputChannels: Int,
    val audioOutputs: List<String>,
) {
    fun video(format: VideoFormat): VideoCapability? = video.firstOrNull { it.format == format }
    fun audio(format: AudioFormat): AudioRoute = audio.firstOrNull { it.format == format }?.route ?: AudioRoute.NONE
    /** Surround formats that reach the TV or receiver untouched. */
    val passthrough: List<String> get() = audio.filter { it.route == AudioRoute.PASSTHROUGH }.map { it.format.label }
}

/** What the device's decoders and audio output report. Not a playback test. Call off the main thread. */
object MediaCapabilities {

    @OptIn(UnstableApi::class)
    fun read(context: Context): MediaSupport {
        val decoders = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder } }
            .getOrDefault(emptyList())
        val video = VideoFormat.entries.map { videoCapability(decoders, it) }
        val audioCaps = runCatching { AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null) }.getOrNull()
        val ffmpeg = runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)
        val audio = AudioFormat.entries.map { format ->
            val route = when {
                format.encoding != null && audioCaps?.supportsEncoding(format.encoding) == true -> AudioRoute.PASSTHROUGH
                decoders.any { info -> supports(info, format.mime) } -> AudioRoute.DEVICE
                ffmpeg && runCatching { FfmpegLibrary.supportsFormat(format.mime) }.getOrDefault(false) -> AudioRoute.APP
                else -> AudioRoute.NONE
            }
            AudioCapability(format, route)
        }
        return MediaSupport(
            video = video,
            dolbyVisionProfiles = dolbyVisionProfiles(decoders),
            audio = audio,
            maxOutputChannels = maxOutputChannels(context, audioCaps),
            audioOutputs = audioOutputs(context),
        )
    }

    /**
     * Over HDMI, the layout the TV or receiver reports (2, 6 or 8 channels). Speakers, Bluetooth
     * and headphones get stereo. Media3's own count is a placeholder (10) when nothing limits it.
     */
    @OptIn(UnstableApi::class)
    private fun maxOutputChannels(context: Context, audioCaps: AudioCapabilities?): Int {
        val hdmiTypes = buildSet {
            add(AudioDeviceInfo.TYPE_HDMI)
            add(AudioDeviceInfo.TYPE_HDMI_ARC)
            if (Build.VERSION.SDK_INT >= 30) add(AudioDeviceInfo.TYPE_HDMI_EARC)
        }
        val hdmi = runCatching {
            context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
                .filter { it.type in hdmiTypes }
        }.getOrDefault(emptyList())
        if (hdmi.isEmpty()) return 2
        val reported = hdmi.flatMap { it.channelCounts.toList() }.filter { it in 1..16 }.maxOrNull()
        return (reported ?: audioCaps?.maxChannelCount ?: 2).coerceAtMost(8)
    }

    private fun supports(info: MediaCodecInfo, mime: String): Boolean =
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated && !info.isSoftwareOnly
        else listOf("OMX.google.", "c2.android.", "c2.google.", "OMX.ffmpeg.").none { info.name.startsWith(it, ignoreCase = true) }

    private fun videoCapability(decoders: List<MediaCodecInfo>, format: VideoFormat): VideoCapability {
        val matching = decoders.filter { info ->
            supports(info, format.mime) && (format.profile == null || runCatching {
                info.getCapabilitiesForType(format.mime).profileLevels.any { it.profile == format.profile }
            }.getOrDefault(false))
        }
        if (matching.isEmpty()) return VideoCapability(format, DecodeSupport.NONE, 0, 0, 0)
        val hardware = matching.filter(::isHardware)
        val best = hardware.ifEmpty { matching }
        var maxWidth = 0
        var maxHeight = 0
        var maxFps = 0
        best.forEach { info ->
            val caps = runCatching { info.getCapabilitiesForType(format.mime).videoCapabilities }.getOrNull() ?: return@forEach
            // The largest common video size this decoder takes, and its frame rate there.
            val size = listOf(3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720, 720 to 576)
                .firstOrNull { (w, h) -> runCatching { caps.isSizeSupported(w, h) }.getOrDefault(false) }
                ?: return@forEach
            val fps = runCatching { caps.getSupportedFrameRatesFor(size.first, size.second).upper }.getOrDefault(30.0)
            if (size.second > maxHeight || (size.second == maxHeight && fps > maxFps)) {
                maxWidth = size.first
                maxHeight = size.second
                maxFps = fps.coerceAtMost(240.0).toInt()
            }
        }
        return VideoCapability(
            format = format,
            support = if (hardware.isNotEmpty()) DecodeSupport.HARDWARE else DecodeSupport.SOFTWARE,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            maxFps = maxFps,
        )
    }

    /** CodecProfileLevel.DolbyVisionProfile* bits to the profile numbers people use. */
    private val DOLBY_VISION_PROFILES = listOf(
        16 to 4, // DvheDtr
        32 to 5, // DvheStn
        64 to 6, // DvheDth
        128 to 7, // DvheDtb
        256 to 8, // DvheSt
        512 to 9, // DvavSe
        1024 to 10, // Dvav110 (AV1)
    )

    private fun dolbyVisionProfiles(decoders: List<MediaCodecInfo>): List<Int> {
        val mime = "video/dolby-vision"
        val reported = decoders.filter { supports(it, mime) }.flatMap { info ->
            runCatching { info.getCapabilitiesForType(mime).profileLevels.map { it.profile } }.getOrDefault(emptyList())
        }.toSet()
        return DOLBY_VISION_PROFILES.filter { (bit, _) -> bit in reported }.map { it.second }
    }

    private fun audioOutputs(context: Context): List<String> = runCatching {
        context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            .mapNotNull { output ->
                when (output.type) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
                    AudioDeviceInfo.TYPE_HDMI -> "HDMI"
                    AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headphones"
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
                    else -> if (Build.VERSION.SDK_INT >= 30 && output.type == AudioDeviceInfo.TYPE_HDMI_EARC) "HDMI eARC" else null
                }
            }.distinct()
    }.getOrDefault(emptyList())
}
