package com.arflix.tv.ui.screens.player.audiosync

import androidx.media3.common.Format
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SoundTap

/** Receives the sound of what is played, ahead of the player. Here it comes decoded: see [pcmBytes]. */
internal interface AudioSampleSink {
    /** Cheap check made for every chunk of audio data; false leaves the track untouched. */
    fun wantsSamples(format: Format): Boolean

    /** [data] is only valid during the call. */
    fun onSample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int)

    /** The reading goes on somewhere else (seek or reload); sample times jump. */
    fun onDiscontinuity()
}

internal class AudioSyncExtractorsFactory(private val delegate: ExtractorsFactory, private val sink: AudioSampleSink) : ExtractorsFactory {
    override val soundTaps: List<SoundTap> get() = delegate.soundTaps + sink.asSoundTap()
    override val lineTaps get() = delegate.lineTaps
}

internal fun AudioSampleSink.asSoundTap(): SoundTap = object : SoundTap {
    override fun wants(format: Format): Boolean = wantsSamples(format)
    override fun onSound(format: Format, timeUs: Long, samples: FloatArray, count: Int, rate: Int) {
        val bytes = pcmBytes(samples, count, rate)
        onSample(format, timeUs, bytes, 0, bytes.size)
    }
    override fun onJump() = onDiscontinuity()
}

/** The rate, and then one channel of sound as floats. */
internal fun pcmBytes(samples: FloatArray, count: Int, rate: Int): ByteArray {
    val out = ByteArray(4 + count * 4)
    fun put(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i)).toByte() }
    put(0, rate)
    for (i in 0 until count) put(4 + i * 4, samples[i].toRawBits())
    return out
}

internal fun pcmOf(data: ByteArray): Pair<Int, FloatArray> {
    fun get(at: Int): Int = (data[at].toInt() and 255) or (data[at + 1].toInt() and 255 shl 8) or (data[at + 2].toInt() and 255 shl 16) or (data[at + 3].toInt() shl 24)
    return get(0) to FloatArray((data.size - 4) / 4) { Float.fromBits(get(4 + it * 4)) }
}

/** Receives the player's own decoded audio (mono) as it is handed to the audio output. */
internal interface PlaybackPcmListener {
    fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean

    /** [mono] is only valid during the call. */
    fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long)
}
