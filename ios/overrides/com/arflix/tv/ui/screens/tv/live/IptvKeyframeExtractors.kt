package com.arflix.tv.ui.screens.tv.live

import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsExtractorFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory

internal const val IPTV_HLS_CHUNKLESS_PREPARATION = false

/** mpv starts on any picture, and reads DVB subtitles and LATM sound by itself. */
internal fun iptvHlsExtractorFactory(): HlsExtractorFactory = DefaultHlsExtractorFactory()
internal fun iptvExtractorsFactory(): ExtractorsFactory = DefaultExtractorsFactory()
