package com.arflix.tv.ui.screens.player.subtitles.bilingual

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.LineTap

/** Keeps the lines of every text subtitle inside the film that the player comes across. */
class SubtitleTextTapExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val store: EmbeddedSubtitleStore,
    private val currentSourceKey: () -> String?,
    private val enabledProvider: () -> Boolean = { true },
) : ExtractorsFactory {
    override val soundTaps get() = delegate.soundTaps
    override val lineTaps: List<LineTap> get() = if (!enabledProvider()) delegate.lineTaps else delegate.lineTaps + object : LineTap {
        override fun onTrack(source: String, track: Int, format: Format) {
            store.bindExtractorSource(store.currentGeneration(), source)
            store.onTrack(source, EmbeddedTextTrack(track, format.id, format.language, format.label, format.sampleMimeType, format.codecs, format.selectionFlags and C.SELECTION_FLAG_FORCED != 0))
        }
        override fun onLine(source: String, track: Int, startUs: Long, endUs: Long, text: String) =
            store.onCue(source, track, startUs / 1000, endUs / 1000, text)
    }
}
