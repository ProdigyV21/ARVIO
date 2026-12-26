package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser

/**
 * Leaves picture subtitles (PGS, VobSub) undecoded while the file downloads.
 *
 * Media3 decodes every subtitle track of a film on the download thread, selected or not, and packs
 * each picture as a PNG. A disc copy can carry thirty picture tracks, which took up to a sixth of
 * the download thread's time on a TV box. Left as they are, only the track on screen is decoded,
 * when it is shown. Needs a text renderer that still decodes subtitles itself
 * (TextRenderer.experimentalSetLegacyDecodingEnabled).
 */
@OptIn(UnstableApi::class)
internal class SelectedBitmapSubtitles(
    private val delegate: SubtitleParser.Factory = DefaultSubtitleParserFactory(),
) : SubtitleParser.Factory by delegate {
    override fun supportsFormat(format: Format): Boolean = when (format.sampleMimeType) {
        MimeTypes.APPLICATION_PGS, MimeTypes.APPLICATION_VOBSUB -> false
        else -> delegate.supportsFormat(format)
    }
}
