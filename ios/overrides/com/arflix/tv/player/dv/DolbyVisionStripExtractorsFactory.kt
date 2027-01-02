package com.arflix.tv.player.dv

import androidx.media3.extractor.ExtractorsFactory
import com.arflix.tv.ui.screens.player.engine.exoplayer.SelectedBitmapSubtitles

/** mpv turns Dolby Vision into what the screen can show, so nothing has to be taken out of the film here. */
class DolbyVisionStripExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val stripHdr10PlusSei: Boolean = false,
    private val subtitleParserFactory: SelectedBitmapSubtitles = SelectedBitmapSubtitles(),
    private val enabledProvider: () -> Boolean = { true },
    private val selectedSubtitleTrack: () -> Int = { -1 },
) : ExtractorsFactory
