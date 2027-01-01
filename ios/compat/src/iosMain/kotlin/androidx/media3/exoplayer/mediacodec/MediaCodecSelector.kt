package androidx.media3.exoplayer.mediacodec
/** mpv picks the decoder itself. */
interface MediaCodecSelector { companion object { val DEFAULT = object : MediaCodecSelector {}; val PREFER_SOFTWARE = object : MediaCodecSelector {} } }
