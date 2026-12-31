@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.tv.live.dubbing

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.arflix.tv.ui.screens.player.dubbing.DubMixer
import com.arflix.tv.ui.screens.player.engine.exoplayer.AudioDecoderFallback

/** The live player's own renderers, with the dub mixed into the sound while there is one. */
internal class LiveDubRenderersFactory(context: Context, private val mixer: DubMixer) : DefaultRenderersFactory(context) {
    private val output = AudioDecoderFallback()

    /**
     * While set, no sound leaves the app encoded, because nothing can be mixed into that. Takes
     * effect when the player prepares again.
     */
    var pcmOnly: Boolean by output::pcmOnly

    /** True while the sound goes out encoded, for the receiver or TV to decode. */
    val isPassingThrough: Boolean get() = output.isPassingThrough

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        // Before the usual one, as the output only reports to the renderer that was made last.
        val software = WhileMixing(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
        super.buildAudioRenderers(
            context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out,
        )
        out.add(software)
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        val usual = ArrayList<Renderer>()
        super.buildVideoRenderers(
            context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener,
            allowedVideoJoiningTimeMs, usual,
        )
        usual.mapTo(out) { StopsForDub(it) }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = output.wrapSink(
        mixer.wrapSink(
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(mixer.processor))
                .build(),
        ),
    )

    /**
     * Decodes what the device can only pass on to the TV (AC-3 on many boxes) while a dub is mixed
     * into it. Otherwise the channel sounds as it does without dubbing.
     */
    private inner class WhileMixing(renderer: Renderer) : ForwardingRenderer(renderer) {
        private val software = super.getCapabilities()
        private val capabilities = object : RendererCapabilities by software {
            override fun supportsFormat(format: Format): Int =
                if (pcmOnly) software.supportsFormat(format) else RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        }

        override fun getCapabilities(): RendererCapabilities = capabilities
    }

    /** As long as the picture is not ready the player stands still, as it does when it has to load. */
    private inner class StopsForDub(renderer: Renderer) : ForwardingRenderer(renderer) {
        override fun isReady(): Boolean = !mixer.stopsFilm() && super.isReady()
    }
}
