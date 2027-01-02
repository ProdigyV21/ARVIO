package com.arflix.tv.ui.screens.tv.live.dubbing

import android.content.Context
import androidx.media3.exoplayer.DefaultRenderersFactory
import com.arflix.tv.ui.screens.player.dubbing.DubMixer

/** The live player's own renderers, with the dub mixed into the sound while there is one. */
internal class LiveDubRenderersFactory(context: Context, private val mixer: DubMixer) : DefaultRenderersFactory(context) {
    override val voiceOver get() = mixer
    var pcmOnly: Boolean = false
    val isPassingThrough: Boolean get() = false
}
