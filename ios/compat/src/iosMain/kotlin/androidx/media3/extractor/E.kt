package androidx.media3.extractor
/** mpv reads every kind of file itself; these names only pass through. */
interface ExtractorsFactory { fun setSubtitleParserFactory(f: Any): ExtractorsFactory = this; fun experimentalSetTextTrackTranscodingEnabled(b: Boolean): ExtractorsFactory = this
    /** Who wants to hear the sound, and read the lines, of what is played ahead of the player. */
    val soundTaps: List<SoundTap> get() = emptyList(); val lineTaps: List<LineTap> get() = emptyList() }
interface SoundTap { fun wants(format: androidx.media3.common.Format): Boolean; fun onSound(format: androidx.media3.common.Format, timeUs: Long, samples: FloatArray, count: Int, rate: Int); fun onJump() }
interface LineTap { fun onTrack(source: String, track: Int, format: androidx.media3.common.Format); fun onLine(source: String, track: Int, startUs: Long, endUs: Long, text: String) }
class DefaultExtractorsFactory : ExtractorsFactory { fun setConstantBitrateSeekingEnabled(b: Boolean) = this; fun setTsExtractorFlags(f: Int) = this; fun setTsExtractorTimestampSearchBytes(f: Int) = this; fun setMp3ExtractorFlags(f: Int) = this; fun setMatroskaExtractorFlags(f: Int) = this; fun setMp4ExtractorFlags(f: Int) = this; fun setAdtsExtractorFlags(f: Int) = this }
