@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.tv.live.dubbing

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.hls.HlsExtractorFactory
import androidx.media3.extractor.ExtractorsFactory
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.repository.IdleReturnCoordinator
import com.arflix.tv.di.RepositoryAccessEntryPoint
import com.arflix.tv.ui.components.localizeLanguageLabel
import com.arflix.tv.ui.screens.player.audiosync.AudioSampleSink
import com.arflix.tv.ui.screens.player.audiosync.selectedAudioFormat
import com.arflix.tv.ui.screens.player.dubbing.DubEngine
import com.arflix.tv.ui.screens.player.dubbing.DubFailure
import com.arflix.tv.ui.screens.player.dubbing.DubFilm
import com.arflix.tv.ui.screens.player.dubbing.DubGap
import com.arflix.tv.ui.screens.player.dubbing.DubMessage
import com.arflix.tv.ui.screens.player.dubbing.DubStatus
import com.arflix.tv.ui.screens.player.dubbing.DubbingController
import com.arflix.tv.ui.screens.player.dubbing.DubbingNotice
import com.arflix.tv.ui.screens.player.dubbing.DubbingSetup
import com.arflix.tv.ui.screens.player.dubbing.dubEngines
import com.arflix.tv.ui.screens.player.dubbing.dubbingLanguages
import com.arflix.tv.ui.screens.player.dubbing.googleFailure
import com.arflix.tv.ui.screens.player.dubbing.isSpokenIn
import com.arflix.tv.ui.screens.tv.live.DISABLED_PREFERENCES
import com.arflix.tv.ui.screens.tv.live.LiveTrackOption
import com.arflix.tv.ui.screens.tv.live.aisubs.AudioTapHlsExtractorFactory
import com.arflix.tv.ui.screens.tv.live.aisubs.LiveTapSinks
import com.arflix.tv.util.normalizeLanguageCode
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import java.util.Locale

/** What a dub was chosen for: a channel, or a recording of it. It goes no further than that. */
internal data class LiveDubTarget(val channelId: String?, val recordingFromMs: Long?)

/**
 * The dubs to offer for a channel: Google's, into each of the subtitle languages, with [key]. Whoever
 * has none yet is offered them as well, and told how to get one.
 */
internal fun liveDubbingSetups(
    key: String,
    preferred: String,
    secondary: String,
    device: Locale,
): List<DubbingSetup> {
    fun language(preference: String) = preference.trim().takeUnless { it.lowercase(Locale.ROOT) in DISABLED_PREFERENCES }.orEmpty()
    return dubbingLanguages(language(preferred), language(secondary), device).flatMap { code ->
        dubEngines(code, hasLocal = false).map { engine ->
            DubbingSetup(
                engine = engine,
                apiKey = key,
                languageCode = code,
                languageName = Locale.forLanguageTag(code).getDisplayName(Locale.ENGLISH),
                title = "",
                overview = "",
            )
        }
    }
}

/**
 * AI dubbing of the live channel that plays, by Google with the viewer's own key. It is offered to
 * everybody: whoever has no key yet is told what is missing.
 *
 * The dub this device makes is not offered here, because it reads out subtitles and channels hardly
 * have any. A dub starts only for who picks it in the audio menu, as it may cost money, and ends with
 * the channel, when the app is left, and when nobody has touched the remote for [LONGEST_UNTOUCHED_MS].
 *
 * Apart from the Live TV screen, whose own function is as large as Android's compiler can take.
 * Everything here belongs to the main thread, except for what the player asks.
 */
internal class LiveDubbing(context: Context) {
    private val controller = DubbingController(context, isLive = true)
    val renderers = LiveDubRenderersFactory(context, controller.mixer)
    private val input: IdleReturnCoordinator by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, RepositoryAccessEntryPoint::class.java).idleReturnCoordinator()
    }

    private var setups by mutableStateOf(emptyList<DubbingSetup>())
    /** The [DubbingSetup.key] of the dub that is on. */
    private var spoken by mutableStateOf<String?>(null)
    private var gap by mutableStateOf<DubGap?>(null)
    /** Why the dub ended, as long as that is on the screen. */
    private var ending by mutableStateOf<DubMessage?>(null)
    private var dubbed: LiveDubTarget? = null
    private var isHls = false
    /** Not a recording, which is there as a whole. */
    private var isBroadcast = false
    private var replacedPassthrough = false

    fun loadControl(delegate: LoadControl, targetBufferBytes: Int): LoadControl =
        LiveDubLoadControl(delegate, targetBufferBytes, controller::isOn, controller::holdsFilm, controller::onMemoryFull)

    /** The player is about to load [target], from the beginning of what it gets of it. */
    fun onSource(target: LiveDubTarget, isHls: Boolean) {
        this.isHls = isHls
        if (target != dubbed) stop()
        isBroadcast = target.recordingFromMs == null
        controller.isComing = isBroadcast
        onRestart()
    }

    /** The player is about to load the same channel again, from another place. */
    fun onRestart() {
        // The player names an HLS track otherwise than the file it is in, so there it is the first one that counts.
        if (isHls) controller.onSource() else controller.reload()
        controller.onPlayhead(0L, isPlaying = false, playbackSpeed = 1f)
    }

    /** Copies the sound of a channel while it is loaded; does nothing while there is no dub. */
    fun listen(extractors: ExtractorsFactory): ExtractorsFactory = controller.wrapExtractors(extractors)

    fun listen(extractors: HlsExtractorFactory): HlsExtractorFactory =
        AudioTapHlsExtractorFactory(extractors) { LiveTapSinks(controller.newTap(), Deaf) }

    /** [tracks], and a row for each dub to offer. While there is one, that is what is heard. */
    @Composable
    fun options(tracks: List<LiveTrackOption>, playing: Tracks): List<LiveTrackOption> {
        val language = playing.selectedAudioFormat()?.language?.let(::normalizeLanguageCode)
        val dubs = setups.filter { it.key == spoken || !isSpokenIn(language, it.languageCode) }.map {
            val text = if (it.engine == DubEngine.GOOGLE) R.string.player_dubbing_google else R.string.live_dubbing_free
            val label = stringResource(text, localizeLanguageLabel(it.languageName))
            LiveTrackOption(ROW + it.key, label, selected = it.key == spoken)
        }
        return (if (spoken == null) tracks else tracks.map { it.copy(selected = false) }) + dubs
    }

    /**
     * Somebody chose [option] in the audio menu. True when that is a dub: it starts, or ends if it
     * was on, and [restart] has the channel loaded again, as what is loaded was not listened to.
     */
    fun pick(option: String, player: Player, target: LiveDubTarget, restart: () -> Unit): Boolean {
        val setup = setups.find { ROW + it.key == option }
        val wasOn = spoken
        val replaced = stop()
        val needsKey = setup?.needsKey == true
        ending = if (needsKey) DubMessage(R.string.live_dubbing_needs_key) else null
        if (setup == null || setup.key == wasOn || needsKey) {
            if (replaced) restart()
            return setup != null
        }
        spoken = setup.key
        dubbed = target
        replacedPassthrough = replaced || renderers.isPassingThrough
        renderers.pcmOnly = true
        controller.start(setup, if (isHls) null else player.currentTracks.selectedAudioFormat())
        restart()
        return true
    }

    /** True when the channel must be loaded again to sound as it did before. */
    private fun stop(): Boolean {
        if (!controller.isOn) return false
        controller.stop()
        spoken = null
        dubbed = null
        renderers.pcmOnly = false
        return replacedPassthrough.also { replacedPassthrough = false }
    }

    /**
     * Follows the player, and shows why it stands still or why the dub ended.
     * [playing]: what the screen has chosen. [isWatched]: the channel is played at all.
     * [menuOpen]: [load] then tells what there is to offer.
     */
    @Composable
    fun Follow(
        player: ExoPlayer,
        playing: LiveDubTarget,
        isWatched: Boolean,
        channelName: String?,
        programme: IptvProgram?,
        menuOpen: Boolean,
        load: suspend () -> List<DubbingSetup>,
        restart: () -> Unit,
    ) {
        val status by controller.status.collectAsState()
        SideEffect {
            val language = setups.find { it.key == spoken }?.languageName
            val film = if (language == null) null else {
                DubFilm(programme?.title.orEmpty(), programme?.description.orEmpty(), language, channelName.orEmpty()) { _, _ -> emptyList() }
            }
            controller.onAir = { film }
        }
        LaunchedEffect(menuOpen) { if (menuOpen) setups = load() }
        LaunchedEffect(playing, isWatched) { if (playing != dubbed || !isWatched) stop() }
        LaunchedEffect(status) {
            ending = DubMessage(endOf(status) ?: return@LaunchedEffect)
            if (stop()) restart()
        }
        LaunchedEffect(ending) {
            if (ending == null) return@LaunchedEffect
            delay(ENDING_MS)
            ending = null
        }
        LaunchedEffect(player, spoken) {
            reportPlayhead(player)
            if (spoken == null || input.untouchedForMs() <= LONGEST_UNTOUCHED_MS) return@LaunchedEffect
            ending = DubMessage(R.string.live_dubbing_untouched)
            if (stop()) restart()
        }
        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    if (!isHls && controller.onAudioTrack(tracks.selectedAudioFormat())) restart()
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
        DisposableEffect(controller) { onDispose { controller.release() } }
        DubbingNotice(ending, gap, loading = null)
    }

    /** Until the dub ends, or should end because nobody seems to be there. */
    private suspend fun reportPlayhead(player: Player) {
        val window = Timeline.Window()
        while (controller.isOn && input.untouchedForMs() <= LONGEST_UNTOUCHED_MS) {
            // The player counts from the start of what is still on the server, the dub from where the channel was tuned in.
            val timeline = player.currentTimeline
            val windowMs = if (timeline.isEmpty) 0L else timeline.getWindow(player.currentMediaItemIndex, window).positionInFirstPeriodMs
            controller.onPlayhead(windowMs + player.currentPosition, player.isPlaying, player.playbackParameters.speed)
            // After a dropped connection the player loads nothing more, and what it has is all there is.
            controller.isComing = isBroadcast && player.isLoading
            gap = if (player.playWhenReady) controller.gap else null
            delay(100)
        }
        gap = null
    }

    private fun endOf(status: DubStatus): Int? = when (status) {
        is DubStatus.Failed -> if (status.reason == DubFailure.PACE) R.string.live_dubbing_pace else googleFailure(status.reason)
        DubStatus.Unsupported -> R.string.player_dubbing_unsupported
        else -> null
    }

    /** For what the dub has no use for. */
    private object Deaf : AudioSampleSink {
        override fun wantsSamples(format: androidx.media3.common.Format) = false
        override fun onSample(format: androidx.media3.common.Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) = Unit
        override fun onDiscontinuity() = Unit
    }

    companion object {
        /** Before the [DubbingSetup.key] in the audio menu. */
        private const val ROW = "dub:"
        private const val ENDING_MS = 12_000L
        /** Longer than most films. A TV that was left on would go on paying. */
        const val LONGEST_UNTOUCHED_MS = 2 * 3_600_000L
    }
}
