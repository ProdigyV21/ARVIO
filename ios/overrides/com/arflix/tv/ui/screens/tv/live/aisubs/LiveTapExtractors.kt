package com.arflix.tv.ui.screens.tv.live.aisubs

import androidx.media3.exoplayer.hls.HlsExtractorFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SoundTap
import com.arflix.tv.ui.screens.player.audiosync.AudioSampleSink
import com.arflix.tv.ui.screens.player.audiosync.asSoundTap

/** The two copies Live TV AI subtitles take of a channel as it downloads. */
internal class LiveTapSinks(val audio: AudioSampleSink, val captions: AudioSampleSink)

internal class LiveTapExtractorsFactory(private val delegate: ExtractorsFactory, private val sinks: LiveTapSinks) : ExtractorsFactory {
    override val soundTaps: List<SoundTap> get() = delegate.soundTaps + sinks.audio.asSoundTap()
    override val lineTaps get() = delegate.lineTaps
}

internal class AudioTapHlsExtractorFactory(private val delegate: HlsExtractorFactory, private val sinks: () -> LiveTapSinks) : HlsExtractorFactory {
    override val soundTaps: List<SoundTap> by lazy { delegate.soundTaps + sinks().audio.asSoundTap() }
}

/** Subtitle streams of a channel. mpv reads and shows them, so nothing arrives here. */
internal class CaptionCueReader(private val onSentence: (CaptionSentence) -> Unit) {
    fun feed(timeUs: Long, data: ByteArray, offset: Int, size: Int) = Unit
    fun reset() = Unit
}
