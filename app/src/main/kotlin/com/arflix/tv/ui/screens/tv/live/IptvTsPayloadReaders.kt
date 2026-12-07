package com.arflix.tv.ui.screens.tv.live

import android.net.Uri
import android.util.SparseArray
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.PesReader
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import com.arflix.tv.player.iptvts.LatmReader as IptvLatmReader

/*
 * DVB broadcast streams (TVHeadend, tuners, Freeview HD) send HE-AAC in LATM/LOAS (stream type
 * 0x11), usually with StreamMuxConfig audioMuxVersion 1. Media3's LatmReader never outputs a track
 * format for that version, so the player waits for the audio format forever and live TV times out.
 * These factories swap in ARVIO's fixed copy (iptvts/LatmReader.java) and leave every other stream
 * type to Media3 (issue #1141).
 */

/** [DefaultTsPayloadReaderFactory] with ARVIO's LATM reader for stream type 0x11. */
internal class IptvTsPayloadReaderFactory(
    private val flags: Int,
    private val delegate: TsPayloadReader.Factory = DefaultTsPayloadReaderFactory(flags),
) : TsPayloadReader.Factory {
    override fun createInitialPayloadReaders(): SparseArray<TsPayloadReader> =
        delegate.createInitialPayloadReaders()

    override fun createPayloadReader(streamType: Int, esInfo: TsPayloadReader.EsInfo): TsPayloadReader? {
        if (streamType != TsExtractor.TS_STREAM_TYPE_AAC_LATM) {
            return delegate.createPayloadReader(streamType, esInfo)
        }
        if (flags and DefaultTsPayloadReaderFactory.FLAG_IGNORE_AAC_STREAM != 0) return null
        return PesReader(IptvLatmReader(esInfo.language, esInfo.roleFlags, MimeTypes.VIDEO_MP2T))
    }
}

/**
 * [DefaultExtractorsFactory] whose MPEG-TS extractor uses [IptvTsPayloadReaderFactory]. Other
 * containers come from the default factory unchanged.
 */
internal class IptvProgressiveExtractorsFactory(
    private val tsFlags: Int,
) : ExtractorsFactory {
    private val delegate = DefaultExtractorsFactory().setTsExtractorFlags(tsFlags)
    private var subtitleParserFactory: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    private var textTrackTranscodingEnabled = true

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        this.subtitleParserFactory = subtitleParserFactory
        delegate.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    @Deprecated("Deprecated in Java")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        this.textTrackTranscodingEnabled = textTrackTranscodingEnabled
        @Suppress("DEPRECATION")
        delegate.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun createExtractors(): Array<Extractor> = replaceTs(delegate.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        replaceTs(delegate.createExtractors(uri, responseHeaders))

    private fun replaceTs(extractors: Array<Extractor>): Array<Extractor> =
        Array(extractors.size) { i -> if (extractors[i] is TsExtractor) newTsExtractor() else extractors[i] }

    private fun newTsExtractor(): Extractor = TsExtractor(
        TsExtractor.MODE_SINGLE_PMT,
        if (textTrackTranscodingEnabled) 0 else TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
        subtitleParserFactory,
        TimestampAdjuster(0),
        IptvTsPayloadReaderFactory(tsFlags),
        TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES,
    )
}
