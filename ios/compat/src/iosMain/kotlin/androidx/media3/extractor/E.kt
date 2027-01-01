package androidx.media3.extractor
/** mpv reads every kind of file itself; these names only pass through. */
interface ExtractorsFactory { fun setSubtitleParserFactory(f: Any): ExtractorsFactory = this; fun experimentalSetTextTrackTranscodingEnabled(b: Boolean): ExtractorsFactory = this }
class DefaultExtractorsFactory : ExtractorsFactory { fun setConstantBitrateSeekingEnabled(b: Boolean) = this; fun setTsExtractorFlags(f: Int) = this; fun setTsExtractorTimestampSearchBytes(f: Int) = this; fun setMp3ExtractorFlags(f: Int) = this; fun setMatroskaExtractorFlags(f: Int) = this; fun setMp4ExtractorFlags(f: Int) = this; fun setAdtsExtractorFlags(f: Int) = this }
