package com.arflix.tv.ui.screens.player.dubbing

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.arflix.tv.R
import com.arflix.tv.ui.components.localizeLanguageLabel
import com.arflix.tv.ui.screens.player.audiosync.selectedAudioFormat
import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import com.arflix.tv.ui.screens.player.engine.exoplayer.AiSubtitleRenderersFactory
import com.arflix.tv.ui.screens.player.subtitles.bilingual.EmbeddedSubtitleStore
import com.arflix.tv.util.normalizeLanguageCode
import com.arflix.tv.util.subtitleLanguageServes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The player screen's side of AI dubbing: the rows in its menus, the messages, and loading the film
 * again where that is needed. Apart from the screen, whose own function is as large as Android's
 * compiler can take.
 */
internal class PlayerDubbing(
    private val controller: DubbingController,
    private val renderers: AiSubtitleRenderersFactory,
    private val player: ExoPlayer,
    private val embeddedSubtitles: EmbeddedSubtitleStore,
    private val isReleased: () -> Boolean,
    /** Loads the film again from where it is. */
    private val loadAgain: () -> Unit,
) {
    private var title = ""
    @Volatile private var audioLanguage: String? = null
    /** The dub that is heard or was last, which the status alone does not tell when it is changed. */
    private var spoken by mutableStateOf<DubbingSetup?>(null)
    /** The [DubbingSetup.key] of each dub that is kept of this film. */
    private var kept by mutableStateOf(emptySet<String>())
    /** The local dub that starts as soon as its model has been downloaded. */
    private var awaited by mutableStateOf<DubbingSetup?>(null)
    private val cues = DubCues()
    private var cuesOf: String? = null
    /** Which subtitles are chosen, or null when they are off. */
    @Volatile private var textTrack: TextTrack? = null
    /** What the languages are called on the screen, by the names in the menus. */
    private var labels = emptyMap<String, String>()
    private var replacedPassthrough = false
    private var gap by mutableStateOf<DubGap?>(null)
    /** Why the dub ended, as long as that is on the screen. */
    private var ending by mutableStateOf<DubMessage?>(null)

    /**
     * What a kept dub belongs to. Copies of a film with the same length to the millisecond have the
     * same timing; the name and address of the file change from one viewing to the next.
     */
    private fun film(): String? = player.duration.takeIf { it > 0L }?.let { "$title/$it" }

    /**
     * What the subtitles say between two places: those on the screen, and those inside the file in
     * the film's own language and in the one to speak. They make the lines right where the sound
     * alone leaves names or meaning open.
     */
    private fun subtitles(fromMs: Long, toMs: Long, languageCode: String): List<String> = runCatching {
        val chosen = renderers.extractBufferedReferenceCues(ALL_CUES)
            .filter { it.endMs > fromMs && it.startMs < toMs }.map { it.startMs to it.text }
        val inFile = embeddedSubtitles.tracks()
            .filter { !it.isForced && !it.isBitmap }
            .groupBy { normalizeLanguageCode(it.languageTag.orEmpty()) }
            .filterKeys { it == normalizeLanguageCode(languageCode) || it == normalizeLanguageCode(audioLanguage.orEmpty()) }
            .values.map { tracks -> embeddedSubtitles.cues(tracks.maxBy { embeddedSubtitles.cueCount(it.trackId) }.trackId, fromMs, toMs) }
            .map { cues -> cues.map { it.startMs to it.text } }
        (listOf(chosen) + inFile).flatten()
            .map { (startMs, text) -> "%.1f ".format(Locale.US, (startMs - fromMs) / 1_000.0) + text.replace('\n', ' ').trim() }
            .distinct()
    }.getOrDefault(emptyList())

    /** The subtitles in [languageCode] that end after [fromMs]: those that are chosen (or were before), or else the ones inside the file. */
    private fun cuesIn(languageCode: String, fromMs: Long): List<DubCue> {
        val track = textTrack
        if (track != null) {
            val shown = runCatching { renderers.shownCues() }.getOrDefault(emptyList())
            val translatesTo = renderers.translatesTo?.let(::normalizeLanguageCode)
            if (CueLanguage.isIn(languageCode, shown, translatesTo ?: track.language) ?: (translatesTo == languageCode)) {
                cues.update("${track.name}|$translatesTo", shown)
                return cues.after(fromMs)
            }
        }
        return listOf(cues.after(fromMs), cuesInFile(languageCode, fromMs)).maxBy { it.lastOrNull()?.endMs ?: Long.MIN_VALUE }
    }

    private fun cuesInFile(languageCode: String, fromMs: Long): List<DubCue> = runCatching {
        embeddedSubtitles.tracks()
            .filter { !it.isForced && !it.isBitmap && subtitleLanguageServes(normalizeLanguageCode(it.languageTag.orEmpty()), languageCode) }
            .maxByOrNull { embeddedSubtitles.cueCount(it.trackId) }
            ?.let { found -> embeddedSubtitles.cues(found.trackId, fromMs).map { DubCue(it.startMs, it.endMs, it.text) } }
    }.getOrNull().orEmpty()

    /** The subtitles in the language the film is in that end after [fromMs]: those that are chosen, or else the ones inside the file. */
    private fun originalCues(fromMs: Long): List<DubCue> {
        val language = audioLanguage?.let(::normalizeLanguageCode) ?: return emptyList()
        val chosen = textTrack?.takeIf { renderers.translatesTo == null && subtitleLanguageServes(it.language, language) }
            ?.let { runCatching { renderers.shownCues() }.getOrNull() }.orEmpty().filter { it.endMs > fromMs }
        return chosen.ifEmpty { cuesInFile(language, fromMs) }
    }

    /**
     * The film's sound is read again from here on, since what is already loaded passed the copy, and
     * is decoded in the app, where the dub can be mixed in.
     */
    private fun reload() {
        if (!isReleased() && player.currentMediaItem != null) loadAgain()
    }

    fun stop(byUser: Boolean = false) {
        if (byUser) giveUpDownload()
        if (!controller.isOn) return
        controller.stop()
        renderers.setPcmOnly(false)
        if (replacedPassthrough) reload()
        replacedPassthrough = false
    }

    /** Only for who chooses a dub in the menu, for this one film: it takes data or money, so nothing starts it by itself. */
    private fun start(setup: DubbingSetup, again: Boolean) {
        ending = null
        giveUpDownload()
        spoken = setup
        replacedPassthrough = replacedPassthrough || renderers.isPassingThrough
        renderers.setPcmOnly(true)
        controller.film = film()
        controller.subtitles = { fromMs, toMs -> subtitles(fromMs, toMs, setup.languageCode) }
        if (cuesOf != title) cues.clear()
        cuesOf = title
        textTrack = player.currentTracks.selectedText()
        controller.cues = { fromMs -> cuesIn(setup.languageCode, fromMs) }
        controller.originalCues = ::originalCues
        controller.start(setup, player.currentTracks.selectedAudioFormat(), again)
        reload()
    }

    /**
     * Follows the player while it is on the screen, and returns the rows for its menus.
     * [setups]: one for each dub to offer, none when this film cannot be dubbed.
     * [title]: which film or episode it is.
     */
    @Composable
    fun menu(
        setups: List<DubbingSetup>,
        title: String,
        hasStarted: Boolean,
        menuOpen: Boolean,
        audioLanguage: String?,
    ): DubbingMenu? {
        this.title = title
        this.audioLanguage = audioLanguage
        val status by controller.status.collectAsState()
        val isOn = status != DubStatus.Off
        val spokenNow = spoken.takeIf { isOn }?.key
        val context = LocalContext.current.applicationContext
        val awaitedModel by remember(awaited) {
            awaited?.let { LocalDub.model(it.languageCode) } ?: MutableStateFlow(DubModelState.Absent)
        }.collectAsState()
        // Not the language the film is in already.
        val filmLanguage = audioLanguage?.let(::normalizeLanguageCode)
        val offered = setups.filter { it.key == spokenNow || !isSpokenIn(filmLanguage, it.languageCode) }
        val keys = offered.map { it.key }
        labels = setups.associate { it.languageName to localizeLanguageLabel(it.languageName) }
        // Counts how often the disk was looked at, for the sizes in the rows.
        val checked by produceState(0, menuOpen) {
            withContext(Dispatchers.IO) { LocalDub.check(context) }
            value++
        }
        LaunchedEffect(awaited) { startAwaited() }
        LaunchedEffect(status) { end(status) }
        LaunchedEffect(ending) {
            if (ending == null) return@LaunchedEffect
            delay(ENDING_MS)
            ending = null
        }
        DubbingNotice(ending, gap, (awaitedModel as? DubModelState.Loading)?.percent)
        LaunchedEffect(player, isOn) { reportPlayhead() }
        LaunchedEffect(keys, spokenNow, status, hasStarted, menuOpen) { lookForKept(keys) }
        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    textTrack = tracks.selectedText()
                    if (controller.onAudioTrack(tracks.selectedAudioFormat())) {
                        controller.reload()
                        reload()
                    }
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
        DisposableEffect(controller) { onDispose { controller.release() } }
        val rows = offered.flatMap { setup -> key(setup.key) { rows(setup, spokenNow, checked, context) } }
        return if (rows.isEmpty()) null else DubbingMenu(rows)
    }

    /** The row of one dub, and under it the one to dub again when it is kept. */
    @Composable
    private fun rows(
        setup: DubbingSetup,
        spokenNow: String?,
        checked: Int,
        context: Context,
    ): List<DubbingMenu.Row> {
        val label = labels[setup.languageName] ?: setup.languageName
        val model by remember(setup.key) { LocalDub.model(setup.languageCode) }.collectAsState()
        val missingMb = remember(setup.key, checked) { LocalDub.missingMb(setup.languageCode) }
        val isKept = setup.key in kept
        val isOn = setup.key == spokenNow
        val isLocal = setup.engine == DubEngine.LOCAL
        val isFree = setup.engine != DubEngine.GOOGLE
        val loading = model as? DubModelState.Loading
        val language = DubbingMenu.Row(
            label = stringResource(
                when (setup.engine) {
                    DubEngine.LOCAL -> R.string.player_dubbing_local
                    DubEngine.GOOGLE -> R.string.player_dubbing_google
                    DubEngine.GOOGLE_FREE -> R.string.live_dubbing_free
                },
                label,
            ),
            detail = when {
                isLocal && loading != null ->
                    stringResource(if (awaited == null) R.string.player_dubbing_local_loading else R.string.player_dubbing_local_loading_cancel, loading.percent)
                isLocal && model !is DubModelState.Ready -> stringResource(R.string.player_dubbing_local_absent, missingMb)
                setup.needsKey -> stringResource(R.string.live_dubbing_needs_key)
                isFree && isKept -> stringResource(R.string.player_dubbing_local_kept)
                isLocal -> stringResource(R.string.player_dubbing_local_hint, label)
                isFree -> stringResource(R.string.player_dubbing_free_hint)
                else -> stringResource(if (isKept) R.string.player_dubbing_kept_hint else R.string.player_dubbing_hint)
            },
            isOn = isOn,
            isAction = false,
            onClick = {
                when {
                    isOn -> stop(byUser = true)
                    setup.needsKey -> ending = DubMessage(R.string.live_dubbing_needs_key)
                    isLocal && model !is DubModelState.Ready -> fetchOrCancel(setup, model, context)
                    else -> start(setup, again = false)
                }
            },
        )
        if (!isKept || setup.needsKey || (isLocal && model !is DubModelState.Ready)) return listOf(language)
        val again = DubbingMenu.Row(
            label = stringResource(
                when (setup.engine) {
                    DubEngine.LOCAL -> R.string.player_dubbing_local_again
                    DubEngine.GOOGLE, DubEngine.GOOGLE_FREE -> R.string.player_dubbing_google_again
                },
                label,
            ),
            detail = stringResource(if (isFree) R.string.player_dubbing_local_again_hint else R.string.player_dubbing_again_hint),
            isOn = false,
            isAction = true,
            onClick = {
                kept = kept - setup.key
                start(setup, again = true)
            },
        )
        return listOf(language, again)
    }

    /** The model of the local dub is not here yet: get it, and dub once it is; or, when that is under way already, don't. */
    private fun fetchOrCancel(setup: DubbingSetup, model: DubModelState, context: Context) {
        ending = null
        if (model is DubModelState.Loading && awaited?.key == setup.key) return giveUpDownload()
        // Another dub that is heard would go on until the download is done, and Google's costs money.
        stop()
        // From here on its state tells about this download and not about one before.
        LocalDub.download(context, setup.languageCode)
        awaited = setup
    }

    /** Whoever chooses another sound meanwhile does not want the rest of the download. What is there stays for the next time. */
    private fun giveUpDownload() {
        if (awaited == null) return
        awaited = null
        LocalDub.cancelDownload()
    }

    /** Dubs as soon as the model is there, or says why it is not. */
    private suspend fun startAwaited() {
        val setup = awaited ?: return
        val end = LocalDub.model(setup.languageCode).first { it !is DubModelState.Loading }
        // It gave way to another language.
        if (awaited !== setup) return
        when (end) {
            is DubModelState.Ready -> if (!isReleased()) start(setup, again = false)
            is DubModelState.Failed -> ending = DubMessage(R.string.player_dubbing_local_failed)
            is DubModelState.NoRoom -> ending = DubMessage(R.string.player_dubbing_local_no_room, end.neededMb, end.freeMb)
            is DubModelState.Loading, DubModelState.Absent -> Unit
        }
        awaited = null
    }

    private suspend fun lookForKept(keys: List<String>) {
        while (!isReleased()) {
            if (!controller.isOn) controller.film = film()
            kept = withContext(Dispatchers.IO) { keys.filterTo(HashSet(), controller::isKept) }
            // The first piece of a new dub is there after some seconds.
            if (!controller.isOn || spoken?.key in kept) break
            delay(5_000)
        }
    }

    private suspend fun reportPlayhead() {
        while (controller.isOn && !isReleased()) {
            controller.film = film()
            controller.onPlayhead(player.currentPosition, player.isPlaying, player.playbackParameters.speed)
            // Nobody waits for a film they have paused.
            gap = if (player.playWhenReady) controller.gap else null
            delay(100)
        }
        gap = null
    }

    /** The dub cannot go on: the film gets its own voices back, and the screen says why. */
    private fun end(status: DubStatus) {
        val isLocal = spoken?.engine == DubEngine.LOCAL
        val text = when (status) {
            is DubStatus.Failed -> when (status.reason) {
                DubFailure.PACE -> if (isLocal) R.string.player_dubbing_local_pace else R.string.player_dubbing_pace
                DubFailure.NO_SUBTITLES -> R.string.player_dubbing_local_no_subtitles
                else -> if (isLocal) R.string.player_dubbing_local_device else googleFailure(status.reason)
            }
            DubStatus.Unsupported -> R.string.player_dubbing_unsupported
            else -> return
        }
        val language = spoken?.languageName.orEmpty()
        ending = if (text == R.string.player_dubbing_local_no_subtitles) DubMessage(text, labels[language] ?: language) else DubMessage(text)
        stop()
    }

    private companion object {
        /** More than any film has. */
        const val ALL_CUES = 10_000
        const val ENDING_MS = 12_000L

        /** [name] tells it from others. [language]: as a code, empty when it is not known. */
        class TextTrack(val name: String, val language: String)

        fun Tracks.selectedText(): TextTrack? = groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSelected }.firstNotNullOfOrNull { group ->
            (0 until group.length).firstOrNull(group::isTrackSelected)?.let { group.getTrackFormat(it) }?.let {
                val language = it.language?.takeIf { tag -> tag != C.LANGUAGE_UNDETERMINED } ?: it.label.orEmpty()
                // A label may be anything.
                val code = normalizeLanguageCode(language).takeIf { code -> code.substringBefore('-').length == 2 }
                TextTrack("${it.id}|${it.language}|${it.label}", code.orEmpty())
            }
        }
    }
}
