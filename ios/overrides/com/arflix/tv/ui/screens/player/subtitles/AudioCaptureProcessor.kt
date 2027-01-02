package com.arflix.tv.ui.screens.player.subtitles

import kotlin.concurrent.Volatile

/** The sound of what plays, for subtitles written by ear. The player's sound reader calls [onChunk]. */
class AudioCaptureProcessor {
    /** Set to receive (pcm16kHz, captureTimeMs) pairs; null = capture inactive. */
    @Volatile var onChunk: ((ByteArray, Long) -> Unit)? = null
}
