package com.arflix.tv.ui.screens.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory

/**
 * Extractors for the main player. Without an index, media3 marks MP3/AAC (ADTS)/AMR streams as
 * unseekable and every seek restarts at 0:00 (issue #1219). Constant-bitrate seeking estimates
 * the byte position instead, like VLC does. MKV files without Cues get the same treatment in the
 * vendored Matroska extractor (com.arflix.tv.player.dvmkv).
 */
@UnstableApi
internal fun seekFriendlyExtractorsFactory(): DefaultExtractorsFactory =
    DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
