package androidx.media3.decoder.ffmpeg
object FfmpegLibrary { fun isAvailable() = true; fun supportsFormat(m: String) = true; fun getVersion(): String? = "mpv" }
