@file:Suppress("UnsafeOptInUsageError")

package com.arflix.tv.ui.screens.player

import com.arflix.tv.remote.chosen
import com.arflix.tv.ui.components.localizeLanguageLabel
import com.arflix.tv.ui.screens.player.mobile.ArvioMobilePlayer
import com.arflix.tv.ui.screens.player.mobile.MobileIconButton
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.platform.LocalLayoutDirection

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import com.arflix.tv.util.findActivity
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.arflix.tv.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween as animTween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.ArflixApplication
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.EpisodeIdentity
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.ui.screens.details.isAwaitingDebridDownload
import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.ui.components.KeepScreenOn
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.Toast
import com.arflix.tv.ui.components.ToastType
import com.arflix.tv.ui.components.NextEpisodeOverlay
import com.arflix.tv.ui.components.StreamSelector
import com.arflix.tv.data.repository.addonNoticeRows
import com.arflix.tv.data.repository.externalLinksOf
import com.arflix.tv.data.repository.isAddonNoticeRow
import com.arflix.tv.data.repository.isExternalLinkRow
import com.arflix.tv.ui.components.WaveLoadingDots
import com.arflix.tv.ui.components.PlaybackQualityBadgeRow
import com.arflix.tv.ui.components.buildPlaybackBadges
import androidx.compose.ui.text.style.TextOverflow
import com.arflix.tv.util.ExternalAppLauncher
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.util.isUhdVideo
import com.arflix.tv.util.weightedSubtitleScore
import com.arflix.tv.ui.screens.player.tv.TvSkipIntroButton as SkipIntroButton
import com.arflix.tv.ui.screens.player.engine.exoplayer.FullViewportSubtitlePlayerView
import com.arflix.tv.ui.screens.player.engine.exoplayer.requiresVideoFrameSubtitleViewport
import com.arflix.tv.ui.screens.player.engine.exoplayer.AiSubtitleRenderersFactory
import com.arflix.tv.ui.screens.player.engine.exoplayer.HeavyFilmLoadControl
import com.arflix.tv.ui.screens.player.engine.exoplayer.ParallelDownloadDataSource
import com.arflix.tv.ui.screens.player.engine.exoplayer.RedirectPinningDataSource
import com.arflix.tv.ui.screens.player.engine.exoplayer.SelectedBitmapSubtitles
import com.arflix.tv.ui.screens.player.engine.exoplayer.SelectedEmbeddedSubtitle
import com.arflix.tv.ui.screens.player.engine.exoplayer.RedirectPins
import com.arflix.tv.ui.screens.player.engine.exoplayer.SubtitleSlotDataSource
import com.arflix.tv.ui.screens.player.engine.exoplayer.SubtitleSlots
import com.arflix.tv.ui.screens.player.engine.PlayerEngine
import com.arflix.tv.ui.screens.player.engine.PlayerEngineFactory
import com.arflix.tv.ui.screens.player.engine.PlayerEngineType
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAutoSync
import com.arflix.tv.ui.screens.player.subtitles.RETIMED_SUBTITLE_ID_SUFFIX
import com.arflix.tv.ui.screens.player.common.NextEpisodePromptGate
import com.arflix.tv.ui.screens.player.common.PlaybackEpisodeKey
import com.arflix.tv.ui.skin.LocalAccentColorOverride
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.PurpleDark
import com.arflix.tv.ui.theme.PurpleLight
import com.arflix.tv.ui.theme.PurplePrimary
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.Locale
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.shadow
import kotlin.math.abs
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.cast.CastManager
import com.arflix.tv.cast.CastManagerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.PictureInPicture
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon as DrawableIcon
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.arflix.tv.ui.screens.player.preview.SeekPreviewFrame
import com.arflix.tv.ui.screens.player.preview.SeekPreviewFilmstrip
import com.arflix.tv.ui.screens.player.preview.SeekPreviewPlaybackGuard
import com.arflix.tv.ui.screens.player.preview.seekPreviewWindow
import com.arflix.tv.ui.screens.player.preview.captureRenderedSeekPreview
import com.arflix.tv.ui.screens.player.preview.RENDERED_PREVIEW_COPY_TIMEOUT_MS
import com.arflix.tv.ui.screens.player.preview.renderedPreviewCopyIsCurrent
import com.arflix.tv.ui.screens.player.preview.supportsNativeKeyframes
import com.arflix.tv.ui.screens.player.preview.quantizeSeekPreviewPosition
import com.arflix.tv.ui.screens.player.preview.seekPreviewOverlay
import com.arflix.tv.ui.screens.player.preview.SeekPreviewFrameProvider
import com.arflix.tv.ui.screens.player.preview.SeekPreviewSource
import com.arflix.tv.ui.screens.player.preview.allowSecondarySeekPreviewExtraction
import com.arflix.tv.ui.screens.player.preview.seekPreviewDecodeFitsMemory
import com.arflix.tv.ui.screens.player.preview.SeekInteraction
import com.arflix.tv.ui.screens.player.preview.SeekSurface
import com.arflix.tv.ui.screens.player.preview.SeekPhase
import com.arflix.tv.ui.screens.player.preview.SeekPreviewCapability
import com.arflix.tv.ui.screens.player.preview.loadSeekPreviewFrame
import com.arflix.tv.ui.screens.player.preview.nativePreviewCacheIdentity
import com.arflix.tv.ui.screens.player.preview.acceleratedSeekPreviewStepMs

enum class AspectRatioMode(val label: String, val resizeMode: Int) {
    AUTO("Auto", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FIT("Fit to Screen", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    CROP("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

    companion object {
        fun fromLabel(label: String?): AspectRatioMode {
            if (label.isNullOrBlank()) return AUTO
            return when (label.trim().lowercase()) {
                "auto" -> AUTO
                "fit", "fit to screen" -> FIT
                "fill", "stretch" -> STRETCH
                "zoom", "crop" -> CROP
                else -> entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) } ?: AUTO
            }
        }
    }
}

private const val PIP_ACTION_REWIND = "com.arflix.tv.pip.REWIND"
private const val PIP_ACTION_PLAY_PAUSE = "com.arflix.tv.pip.PLAY_PAUSE"
private const val PIP_ACTION_FORWARD = "com.arflix.tv.pip.FORWARD"
private const val QUICK_SEEK_DISMISS_DELAY_MS = 2_200L
private const val SEEK_PREVIEW_DEBOUNCE_MS = 60L
private const val MAX_SUBTITLE_OFFSET_MS = 120_000L

/** How many sources a phone remote lists. */
private const val REMOTE_SOURCES = 60
private const val SUBTITLE_OFFSET_STEP_MS = 100L

/**
 * Resolves a [PlayerMessage] against the app language. Nested messages (e.g. the reference-source
 * label inside a match status) are resolved first so they are localized too.
 */
@Composable
internal fun PlayerMessage.localizedText(): String = when (this) {
    is PlayerMessage.Raw -> text
    is PlayerMessage.Res -> {
        val args = mutableListOf<Any>()
        formatArgs.forEach { arg ->
            args += if (arg is PlayerMessage) arg.localizedText() else arg
        }
        stringResource(resourceId, *args.toTypedArray())
    }
}

/**
 * Netflix-style Player UI for Android TV
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    mediaType: MediaType,
    mediaId: Int,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    tmdbSeasonNumber: Int? = seasonNumber,
    tmdbEpisodeNumber: Int? = episodeNumber,
    kitsuId: Int? = null,
    kitsuEpisodeNumber: Int? = null,
    imdbId: String? = null,
    streamUrl: String? = null,
    preferredAddonId: String? = null,
    preferredSourceName: String? = null,
    preferredBingeGroup: String? = null,
    startPositionMs: Long? = null,
    isLiveStream: Boolean = false,
    iptvSourceId: String? = null,
    // Set when playing a downloaded title: the ViewModel then serves everything from the local
    // OfflineDownload record and skips all network work.
    offlineDownloadId: String? = null,
    viewModel: PlayerViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onPlayNext: (EpisodeIdentity, String?, String?, String?) -> Unit = { _, _, _, _ -> },
    onOpenAddonSettings: (() -> Unit)? = null,
) {
    PlayerScreenContent(
        args = PlayerScreenArgs(
            mediaType, mediaId, seasonNumber, episodeNumber, tmdbSeasonNumber, tmdbEpisodeNumber,
            kitsuId, kitsuEpisodeNumber, imdbId, streamUrl, preferredAddonId, preferredSourceName,
            preferredBingeGroup, startPositionMs, isLiveStream, iptvSourceId, offlineDownloadId, onBack, onPlayNext, onOpenAddonSettings
        ),
        viewModel = viewModel
    )
}

private fun isDashPlaybackUrl(urlLower: String): Boolean =
    urlLower.contains(".mpd") || urlLower.contains("/dash") || urlLower.contains("format=dash")

/**
 * [PlayerScreen]'s arguments as one object. The body reads them as `args.x` where it needs
 * them instead of holding 17 parameters in registers for the whole (very large) function:
 * above 256 registers R8 has to shuffle values into low registers and it miscompiles this
 * method (release-only VerifyError / wrong values, e.g. a LaunchedEffect key). Keep the
 * function's register count down: put new logic in separate functions, not in its body.
 */
@androidx.compose.runtime.Immutable
private data class PlayerScreenArgs(
    val mediaType: MediaType,
    val mediaId: Int,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val tmdbSeasonNumber: Int?,
    val tmdbEpisodeNumber: Int?,
    val kitsuId: Int?,
    val kitsuEpisodeNumber: Int?,
    val imdbId: String?,
    val streamUrl: String?,
    val preferredAddonId: String?,
    val preferredSourceName: String?,
    val preferredBingeGroup: String?,
    val startPositionMs: Long?,
    val isLiveStream: Boolean,
    val iptvSourceId: String?,
    val offlineDownloadId: String?,
    val onBack: () -> Unit,
    val onPlayNext: (EpisodeIdentity, String?, String?, String?) -> Unit,
    val onOpenAddonSettings: (() -> Unit)? = null,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerScreenContent(args: PlayerScreenArgs, viewModel: PlayerViewModel) {
    val playerAccent = LocalAccentColorOverride.current ?: Color.White
    val context = LocalContext.current
    val isAudioSyncAvailable = remember(context) { isExplicitAudioSyncAvailable(context) }
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(Unit) {
        val previewBlock = com.arflix.tv.ui.components.TrailerPlaybackPool.fullPlayback()
        onDispose { previewBlock.close() }
    }
    val rawUiState by viewModel.uiState.collectAsStateWithLifecycle()
    // A YouTube clip from a title's sources shows its own title and tracks (see asYouTubeClipView).
    val uiState = remember(rawUiState) { rawUiState.asYouTubeClipView() }
    val latestUiState by rememberUpdatedState(uiState)
    val startupTrace = remember { com.arflix.tv.ui.screens.player.engine.exoplayer.PlaybackStartupTrace() }
    val clockFormat = rememberPlayerClockFormat()
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val deviceType = LocalDeviceType.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val castManager = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, CastManagerEntryPoint::class.java).castManager()
    }
    val castState by castManager.castState.collectAsStateWithLifecycle()
    val isCasting = castState is CastManager.CastState.Casting
    val castAvailable = castState !is CastManager.CastState.NotAvailable
    val castError by castManager.castError.collectAsStateWithLifecycle()
    LaunchedEffect(castError) {
        val msgRes = castError ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, context.getString(msgRes), android.widget.Toast.LENGTH_LONG).show()
        castManager.clearCastError()
    }
    // Hide cast button for streams that require custom request headers (Authorization, Referer, etc.)
    // since the Chromecast default receiver fetches the URL directly without those headers.
    val streamNeedsHeaders = uiState.selectedStream
        ?.behaviorHints?.proxyHeaders?.request?.isNotEmpty() == true
    var showCastChooser by remember { mutableStateOf(false) }
    // A TV with ARVIO plays the title itself, so it only needs to be one other devices can look up.
    // Read again for every chooser: the remote, where TVs are paired, leads back here.
    val arvioTvs = remember(context, showCastChooser) {
        if (args.isLiveStream || args.mediaId <= 0) emptyList() else com.arflix.tv.remote.RemoteTvs(context).paired()
    }
    val showCastButton = castAvailable && !streamNeedsHeaders || arvioTvs.isNotEmpty()
    val playbackActivityManager = remember(context) {
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    val playbackMemoryClassMb = remember(playbackActivityManager) {
        playbackActivityManager?.memoryClass ?: 384
    }
    val isLowRamPlaybackDevice = remember(playbackActivityManager) {
        playbackActivityManager?.isLowRamDevice == true
    }
    val isConstrainedPlaybackDevice = remember(deviceType, isLowRamPlaybackDevice, playbackMemoryClassMb) {
        deviceType == com.arflix.tv.util.DeviceType.TV &&
            (isLowRamPlaybackDevice || playbackMemoryClassMb <= 384)
    }
    val playbackMemoryBudget = remember(context) { com.arflix.tv.util.playbackMemoryBudget(context) }
    // Read once per player: changing it rebuilds the player, so a change applies to the next title.
    val playbackBufferSize = remember(context) { PlaybackBufferPrefs.vod(context).value }
    val playbackBufferProfile = remember(isLowRamPlaybackDevice, playbackMemoryClassMb, deviceType, playbackMemoryBudget, playbackBufferSize) {
        buildPlaybackBufferProfile(
            memoryClassMb = playbackMemoryClassMb,
            isLowRamDevice = isLowRamPlaybackDevice,
            isTvDevice = deviceType == com.arflix.tv.util.DeviceType.TV
        ).let { it.copy(targetBufferBytes = minOf(it.targetBufferBytes, playbackMemoryBudget.maxPlaybackBytes)) }
            .withSize(playbackBufferSize, runtimeHeapMb())
    }
    // No device-name decoder guessing — hardware-first for video and
    // never branches on Build.MODEL/HARDWARE. The old (amlogic/sei/"Box R") heuristic force-fed
    // capable boxes to the FFmpeg *software* video decoder ("Box R" even caught the Homatics Box R
    // 4K Plus), causing audio-but-no-video → source skip. Video is now hardware-first for EVERY
    // device (buildVideoRenderers forces MODE_ON), with enableDecoderFallback +
    // forceDisableMediaCodecAsynchronousQueueing handling real hardware failures/hangs reactively.
    val preferExtensionDecoder = false
    // Permissive on EVERY device. Phones used to be strict (to stop black video on 4K remux/DV),
    // but strict mode disqualifies a hardware decoder whenever it under-reports its level: a Redmi
    // Note 13 Pro (Sept 2026) reports NoSupport for ordinary 4K HEVC Main10 (hvc1.2.4.L150) that its
    // MediaTek decoder plays fine, and strict mode gave audio + a 0x0 video and a source skip on
    // every such file. There is nothing else to hand the track to — the sideload FFmpeg extension's
    // video renderer is an unimplemented stub (supportsFormat always "unsupported") — so strict only
    // ever meant "no video". DV is handled by DvCompat, a truly failing decoder by the black-video
    // recovery ladder.
    val allowVideoExceedCodecCapabilities = remember(preferExtensionDecoder) {
        !preferExtensionDecoder
    }
    val allowAudioExceedCodecCapabilities = remember(preferExtensionDecoder) {
        !preferExtensionDecoder
    }
    val allowRendererExceedCodecCapabilities = remember(preferExtensionDecoder) {
        !preferExtensionDecoder
    }

    // Remember the exact orientation state from before entering the player
    val previousOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    }

    // Keep playback in landscape while the player is visible, regardless of the
    // device's auto-rotate lock. Restore the app's prior orientation afterward.
    DisposableEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = previousOrientation
        }
    }

    // Initialize Cast SDK once on mobile entry. No-op on TV (CastState.NotAvailable).
    DisposableEffect(deviceType) {
        castManager.initialize(isMobile = deviceType.isTouchDevice())
        onDispose { }
    }

    // Discord RPC cleanup on player screen exit
    DisposableEffect(Unit) {
        onDispose {
            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.disconnect()
        }
    }

    KeepScreenOn()
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasPlaybackStarted by remember { mutableStateOf(false) }  // Track if playback has actually started
    var firstVideoFrameRendered by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var currentPlaybackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var currentPlaybackSpeed by remember { mutableFloatStateOf(1.0f) }
    var nextEpisodeTransitionInProgress by remember { mutableStateOf(false) }
    var placeholderCheckedSource by remember { mutableStateOf<String?>(null) }
    var placeholderHandledSource by remember { mutableStateOf<String?>(null) }
    // The source and placeholder status last written to the failover log, so each change logs once.
    var placeholderLoggedCheck by remember { mutableStateOf<String?>(null) }
    // The placeholder source still waiting for the source search to find something to switch to.
    var placeholderAwaitingSources by remember { mutableStateOf<String?>(null) }
    // Provider labels can differ for the same request; different access headers remain eligible.
    var placeholderRequests by remember { mutableStateOf(emptySet<PlaybackRequestIdentity>()) }
    var loadedSource by remember { mutableStateOf<String?>(null) }
    var currentSourceIsLive by remember { mutableStateOf(args.isLiveStream) }
    var confirmedSource by remember { mutableStateOf<String?>(null) }
    fun selectedSourceKey(): String? =
        latestUiState.selectedStreamUrl?.let { "${latestUiState.streamSelectionNonce}|$it" }
    fun matchedIptvVodPlayback(): Boolean = isMatchedIptvVodPlayback(
        args.mediaType, args.mediaId, args.tmdbSeasonNumber ?: args.seasonNumber,
        args.tmdbEpisodeNumber ?: args.episodeNumber, latestUiState.selectedStream?.addonId, args.isLiveStream
    )
    fun playbackVideoStatus(): PlaybackVideoStatus = classifyPlaybackVideo(
        durationMs = playbackTrackingDurationMs(duration, currentSourceIsLive, matchedIptvVodPlayback()),
        expectedDurationMs = latestUiState.expectedDurationMs,
        playbackUrl = latestUiState.selectedStreamUrl,
        metadataPending = latestUiState.isLoadingPlaybackMetadata,
        isLive = args.isLiveStream || (currentSourceIsLive && !matchedIptvVodPlayback()),
        allowUnknownDurationVod = matchedIptvVodPlayback() && hasPlaybackStarted
    )
    fun playingCheckedRealSource(): Boolean = canPersistPlaybackSource(
        selectedSourceKey(), loadedSource, placeholderCheckedSource, playbackVideoStatus()
    )

    // Direct D-pad seek state, separate from the full controls overlay.
    var seekInteraction by remember { mutableStateOf(SeekInteraction()) }
    val showSkipOverlay = seekInteraction.quickVisible
    val lastSkipTime = seekInteraction.lastInputMs
    val skipPreviewPosition = seekInteraction.targetMs
    val isControlScrubbing = seekInteraction.browsing && seekInteraction.surface != SeekSurface.Quick
    val scrubPreviewPosition = seekInteraction.targetMs

    // Volume state
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: android.media.AudioManager::class.java.getDeclaredConstructor().newInstance() }
    var currentVolume by remember { mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var showVolumeIndicator by remember { mutableStateOf(false) }
    var showAspectIndicator by remember { mutableStateOf(false) }
    var aspectIndicatorTrigger by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var volumeBeforeMute by remember { mutableIntStateOf(currentVolume) }

    // Focus requesters for TV navigation
    val playButtonFocusRequester = remember { FocusRequester() }
    val trackbarFocusRequester = remember { FocusRequester() }
    val subtitleButtonFocusRequester = remember { FocusRequester() }
    val sourceButtonFocusRequester = remember { FocusRequester() }
    val rewindButtonFocusRequester = remember { FocusRequester() }
    val forwardButtonFocusRequester = remember { FocusRequester() }
    val aspectButtonFocusRequester = remember { FocusRequester() }
    val nextEpisodeButtonFocusRequester = remember { FocusRequester() }
    val containerFocusRequester = remember { FocusRequester() }
    val skipIntroFocusRequester = remember { FocusRequester() }
    val subtitleSettingsBtnFocusRequester = remember { FocusRequester() }
    val pipButtonFocusRequester = remember { FocusRequester() }

    // Focus state - 0=Play, 1=Subtitles
    var focusedButton by remember { mutableIntStateOf(0) }
    var showSubtitleMenu by remember { mutableStateOf(false) }
    var showSourceMenu by remember { mutableStateOf(false) }

    var seekPreviewFrame by remember { mutableStateOf<SeekPreviewFrame?>(null) }
    var previewVideoFormat by remember { mutableStateOf<androidx.media3.common.Format?>(null) }
    var trackbarFocused by remember { mutableStateOf(false) }
    var unavailablePreviewTarget by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    // Post-episode "Up Next" prompt (issue #86). Shown on STATE_ENDED for TV shows:
    // a 10-second countdown lets the user stop watching or immediately Continue. On timeout we
    // advance to the next episode. Otherwise completion returns to the previous screen.
    var showNextEpisodePrompt by remember { mutableStateOf(false) }
    var pendingNextIdentity by remember { mutableStateOf<EpisodeIdentity?>(null) }
    var pendingNextAddonId by remember { mutableStateOf<String?>(null) }
    var pendingNextSourceName by remember { mutableStateOf<String?>(null) }
    var pendingNextBingeGroup by remember { mutableStateOf<String?>(null) }
    var nextEpisodeIdentity by remember { mutableStateOf<EpisodeIdentity?>(null) }
    var nextEpisodeAirDateSource by remember { mutableStateOf<PlaybackEpisodeKey?>(null) }
    var nextEpisodeAirDateResolution by remember {
        mutableStateOf<NextEpisodeAirDateResolution>(NextEpisodeAirDateResolution.Pending)
    }
    var previousEpisodeIdentity by remember { mutableStateOf<EpisodeIdentity?>(null) }
    LaunchedEffect(args.mediaType, args.mediaId, args.seasonNumber, args.episodeNumber, args.tmdbSeasonNumber, args.tmdbEpisodeNumber, args.kitsuId, args.kitsuEpisodeNumber) {
        nextEpisodeIdentity = null
        nextEpisodeAirDateSource = if (
            args.mediaType == MediaType.TV && args.seasonNumber != null && args.episodeNumber != null
        ) {
            PlaybackEpisodeKey(
                mediaId = args.mediaId,
                seasonNumber = args.seasonNumber,
                episodeNumber = args.episodeNumber,
                tmdbSeasonNumber = args.tmdbSeasonNumber ?: args.seasonNumber,
                tmdbEpisodeNumber = args.tmdbEpisodeNumber ?: args.episodeNumber,
                kitsuId = args.kitsuId,
                kitsuEpisodeNumber = args.kitsuEpisodeNumber,
            )
        } else {
            null
        }
        nextEpisodeAirDateResolution = NextEpisodeAirDateResolution.Pending
        if (args.mediaType == MediaType.TV && args.seasonNumber != null && args.episodeNumber != null) {
            val current = EpisodeIdentity(
                displaySeason = args.seasonNumber,
                displayEpisode = args.episodeNumber,
                tmdbSeason = args.tmdbSeasonNumber ?: args.seasonNumber,
                tmdbEpisode = args.tmdbEpisodeNumber ?: args.episodeNumber,
                kitsuId = args.kitsuId,
                kitsuEpisode = args.kitsuEpisodeNumber
            )
            val next = try {
                withTimeoutOrNull(10_000L) {
                    viewModel.adjacentEpisodeIdentity(args.mediaId, current, forward = true)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            nextEpisodeIdentity = next
            nextEpisodeAirDateResolution = if (next == null) {
                NextEpisodeAirDateResolution.Blocked(
                    NextEpisodeAirDateBlockReason.MissingEpisode,
                )
            } else {
                viewModel.resolveNextEpisodeAirDate(args.mediaId, next)
            }
            // Previous-episode metadata must not delay the end-of-episode decision.
            previousEpisodeIdentity = try {
                withTimeoutOrNull(10_000L) {
                    viewModel.adjacentEpisodeIdentity(args.mediaId, current, forward = false)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        } else {
            nextEpisodeAirDateResolution = NextEpisodeAirDateResolution.Blocked(
                NextEpisodeAirDateBlockReason.MissingEpisode,
            )
            previousEpisodeIdentity = null
        }
    }
    var nextEpisodePromptButton by remember { mutableIntStateOf(0) } // 0 = next, 1 = cancel
    val nextEpisodePromptGate = remember { NextEpisodePromptGate() }
    val playNextEpisode: (EpisodeIdentity, String?, String?, String?) -> Unit =
        { nextIdentity, nextAddonId, nextSourceName, nextBingeGroup ->
            if (!nextEpisodeTransitionInProgress) {
                val shouldSaveProgress = playingCheckedRealSource()
                nextEpisodeTransitionInProgress = true

                val positionSnapshot = currentPosition
                val durationSnapshot = playbackTrackingDurationMs(duration, currentSourceIsLive, matchedIptvVodPlayback())
                val playbackStateSnapshot = currentPlaybackState
                val progressPercentSnapshot = if (durationSnapshot > 0L) {
                    ((positionSnapshot.toDouble() / durationSnapshot.toDouble()) * 100.0)
                        .toInt()
                        .coerceIn(0, 100)
                } else {
                    0
                }

                coroutineScope.launch {
                    try {
                        if (shouldSaveProgress) {
                            withTimeoutOrNull(2_000L) {
                                viewModel.saveProgressAndWait(
                                    position = positionSnapshot,
                                    duration = durationSnapshot,
                                    progressPercent = progressPercentSnapshot,
                                    isPlaying = false,
                                    playbackState = playbackStateSnapshot
                                )
                            }
                        }
                    } catch (cancellation: kotlinx.coroutines.CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        // A failed tracking write must not block the next episode.
                    }

                    args.onPlayNext(
                        nextIdentity,
                        nextAddonId,
                        nextSourceName,
                        nextBingeGroup
                    )
                }
            }
        }

    val playPendingNextEpisode: () -> Unit = playNext@{
        showNextEpisodePrompt = false
        val identity = pendingNextIdentity ?: return@playNext
        playNextEpisode(
            identity,
            pendingNextAddonId,
            pendingNextSourceName,
            pendingNextBingeGroup
        )
    }
    var currentAspectRatioMode by remember { mutableStateOf(AspectRatioMode.AUTO) }
    var torrentPeerStats by remember { mutableStateOf<com.arflix.tv.data.repository.TorrentSwarmStats?>(null) }
    // The selected torrent's hash, so the swarm shows while TorrServer is still
    // fetching metadata (before a play URL exists) and on the loading screen.
    val selectedTorrentHash = uiState.selectedStream?.let { s ->
        s.infoHash?.trim()?.takeIf { it.length == 40 }
            ?: Regex("(?i)btih:([a-f0-9]{40})").find(s.url.orEmpty())?.groupValues?.get(1)
    }?.lowercase()
    LaunchedEffect(uiState.selectedStreamUrl, selectedTorrentHash) {
        torrentPeerStats = null
        val url = uiState.selectedStreamUrl?.takeIf { it.contains("link=") }
        if (url == null && selectedTorrentHash == null) return@LaunchedEffect
        while (true) {
            torrentPeerStats = viewModel.torrentPeerStats(url, selectedTorrentHash)
            kotlinx.coroutines.delay(3_000L)
        }
    }
    val playerResizeMode = currentAspectRatioMode.resizeMode
    var subtitleMenuIndex by remember { mutableIntStateOf(0) }
    var subtitleMenuTab by remember { mutableIntStateOf(0) } // 0 = Subtitles, 1 = Audio
    var subtitleLangIndex by remember { mutableIntStateOf(0) }
    var subtitleTrackIndex by remember { mutableIntStateOf(0) }
    var subtitlePanelFocus by remember { mutableIntStateOf(0) } // 0=lang panel, 1=track panel
    // In-player subtitle settings panel state
    var showSubtitleSettings by remember { mutableStateOf(false) }
    var showBilingualSettingsDialog by remember { mutableStateOf(false) }
    var subtitleSettingsRow by remember { mutableIntStateOf(0) }  // 0=Delay, 1=Size, 2=Vertical, 3=Bilingual
    var subtitleSyncOffsetMs by remember { mutableLongStateOf(0L) }
    var subtitleSizePct by remember { mutableIntStateOf(uiState.subtitleSizePct) }
    var subtitleVerticalPct by remember { mutableIntStateOf(uiState.subtitleVerticalPct) }
    LaunchedEffect(uiState.subtitleSizePct) {
        subtitleSizePct = uiState.subtitleSizePct
    }
    LaunchedEffect(uiState.subtitleVerticalPct) {
        subtitleVerticalPct = uiState.subtitleVerticalPct
    }
    // One path for D-pad, TV buttons and touch controls: update the visible overlay now, then
    // persist the same clamped value for ordinary subtitles and the next playback session.
    val updateSubtitleSize: (Int) -> Unit = { percent ->
        subtitleSizePct = percent.coerceIn(50, 250)
        viewModel.setSubtitleSizePct(subtitleSizePct)
    }
    val updateSubtitleVertical: (Int) -> Unit = { percent ->
        subtitleVerticalPct = percent.coerceIn(1, 88)
        viewModel.setSubtitleVerticalPct(subtitleVerticalPct)
    }
    val bilingualSettingsStore = remember {
        com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSubtitleSettingsStore.from(context)
    }
    val bilingualSettings by bilingualSettingsStore.settings.collectAsState()
    val bilingualFrame by viewModel.translationManager.bilingualBus.frame.collectAsState()
    var restartingStreamForBilingual by remember { mutableStateOf(false) }
    fun bilingualTapEnabledNow(): Boolean =
        bilingualSettingsStore.settings.value.smartEnabled || latestUiState.smartBilingualRequest.requestedForVideo
    val stepBilingualSetting: (Int) -> Unit = { delta ->
        val modes = listOf(
            null,
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualGenerationMode.AUTO,
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualGenerationMode.MERGE,
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualGenerationMode.AI_TRANSLATE,
        )
        val curIdx = if (!bilingualSettings.smartEnabled) 0
        else modes.indexOf(bilingualSettings.generationMode).coerceAtLeast(1)
        val next = modes[(curIdx + delta + modes.size) % modes.size]
        if (next == null) {
            bilingualSettingsStore.update { it.copy(smartEnabled = false) }
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualPlayerBridge.stopSmartMode()
        } else {
            bilingualSettingsStore.update { it.copy(smartEnabled = true, generationMode = next) }
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualPlayerBridge.requestSmartMode()
        }
    }
    var useVideoFrameSubtitleViewport by remember { mutableStateOf(false) }
    var hasActiveSubtitleCues by remember { mutableStateOf(false) }
    val appLanguage = com.arflix.tv.util.LocalAppLanguage.current
    val subtitleGroups = remember(appLanguage, uiState.subtitles, uiState.preferredSubtitleLang, uiState.secondarySubtitleLang, uiState.selectedStream, uiState.isAiAvailable, uiState.aiTargetLanguageName) {
        val streamSource = uiState.selectedStream?.source ?: ""
        val languageOrder = subtitleLanguageOrder(
            uiState.preferredSubtitleLang, uiState.secondarySubtitleLang, appLanguage, defaultSystemLanguage(),
        )
        val groups = uiState.subtitles.mapIndexed { idx, sub -> Pair(idx, sub) }
            .groupBy { (_, sub) -> subtitleGroupName(sub.lang) }
            .entries
            .sortedWith(compareBy(
                { (langName, _) -> subtitleLanguageRank(langName, languageOrder) },
                { (langName, _) -> langName }
            ))
            .map { (langName, items) ->
                Pair(langName, items.sortedWith(
                    compareByDescending<Pair<Int, Subtitle>> { (_, sub) -> if (sub.isEmbedded) 1 else 0 }
                        .thenByDescending { (_, sub) -> subtitleMatchScore(streamSource, sub) }
                        .thenBy { (_, sub) -> sub.groupIndex ?: Int.MAX_VALUE }
                        .thenBy { (_, sub) -> sub.trackIndex ?: Int.MAX_VALUE }
                ))
            }
            .toMutableList()
        // When no subtitles exist in the target language yet, inject a synthetic empty group so
        // the "Find Best Match" entry (AI-independent) and the AI option stay reachable.
        val headerGroupName = uiState.matchLanguageName.ifBlank {
            if (uiState.isAiAvailable) uiState.aiTargetLanguageName else ""
        }
        if (headerGroupName.isNotBlank() &&
            groups.none { (name, _) -> name.equals(headerGroupName, ignoreCase = true) }) {
            groups.add(0, Pair(headerGroupName, emptyList()))
        }
        // "Find Best Match" is rendered inside the target-language (e.g. Hebrew) group as its
        // first item, alongside the AI translation option — not as a global picker entry.
        groups.toList()
    }
    // Audio tracks from ExoPlayer
    var audioTracks by remember { mutableStateOf<List<AudioTrackInfo>>(emptyList()) }
    var selectedAudioIndex by remember { mutableIntStateOf(0) }
    // Once the user picks an audio track for the current stream, stop auto-applying
    // the preferred-language selection so we don't fight their choice.
    var userPickedAudioForStream by remember { mutableStateOf(false) }

    // Error modal focus
    var errorModalFocusIndex by remember { mutableIntStateOf(0) }

    // Buffering watchdog - detect stuck buffering
    var bufferingStartTime by remember { mutableStateOf<Long?>(null) }
    val bufferingTimeoutMs = 25_000L // Mid-playback timeout for stuck buffering
    var userSelectedSourceManually by remember { mutableStateOf(false) }
    // One hand-off per player screen: coming back from the external app must not reopen it.
    var externalPlayerHandled by remember { mutableStateOf(false) }
    val allowStartupSourceFallback = true
    val allowMidPlaybackSourceFallback = false
    val initialBufferingTimeoutMs = remember(uiState.selectedStream, userSelectedSourceManually) {
        estimateInitialStartupTimeoutMs(
            stream = uiState.selectedStream,
            isManualSelection = userSelectedSourceManually
        )
    }

    // Track stream selection time (for future diagnostics)
    var streamSelectedTime by remember { mutableStateOf<Long?>(null) }
    // Post-selection status for the loading overlay ("Loading subtitles…" during the preload
    // gate, "Loading video stream…" while preparing). Overrides uiState.streamLoadPhase, which
    // only covers source discovery and goes blank once a source is picked.
    // Holds a string resource id, not rendered text: the phase is compared below to decide
    // whether to append the pending addon names, and a localized literal would break that check.
    var startupPhase by remember { mutableStateOf<Int?>(null) }
    // Failover notice, displayed ON TOP of startupPhase for a fixed minimum time: a fast source
    // switch (resolve can take <100ms) would otherwise overwrite it as an unreadable blink.
    // Overlaying instead of delaying keeps the actual failover at full speed.
    var switchNotice by remember { mutableStateOf<String?>(null) }
    var switchNoticeUntilMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(switchNoticeUntilMs) {
        if (switchNotice != null) {
            val remaining = switchNoticeUntilMs - System.currentTimeMillis()
            if (remaining > 0) delay(remaining)
            switchNotice = null
        }
    }
    var playbackIssueReported by remember { mutableStateOf(false) }
    var startupRecoverAttempted by remember { mutableStateOf(false) }
    var startupHardFailureReported by remember { mutableStateOf(false) }
    var startupSameSourceRetryCount by remember { mutableIntStateOf(0) }
    var startupSameSourceRefreshAttempted by remember { mutableStateOf(false) }
    var startupUrlLock by remember { mutableStateOf<String?>(null) }
    var pendingStartupFailover by remember { mutableStateOf(false) }
    var pendingStartupFailoverMessage by remember { mutableStateOf<PlayerMessage?>(null) }
    var pendingStartupFailureRecorded by remember { mutableStateOf(false) }
    var dvStartupFallbackStage by remember { mutableIntStateOf(0) } // 0=none, 1=HEVC forced, 2=AVC forced
    var midPlaybackRecoveryAttempts by remember { mutableIntStateOf(0) }
    var blackVideoRecoveryStage by remember { mutableIntStateOf(0) } // 0=none, 1=HEVC forced, 2=AVC forced
    var blackVideoReadySinceMs by remember { mutableStateOf<Long?>(null) }
    var readyPlayingSinceMs by remember { mutableStateOf<Long?>(null) }
    val heavyStartupMaxRetries = 1
    var rebufferRecoverAttempted by remember { mutableStateOf(false) }
    var longRebufferCount by remember { mutableIntStateOf(0) }
    var autoAdvanceAttempts by remember { mutableIntStateOf(0) }
    var triedStreamIndexes by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isAutoAdvancing by remember { mutableStateOf(false) }
    var lastProgressReportSecond by remember(selectedSourceKey()) { mutableLongStateOf(-1L) }
    var lastProgressReportPlaying by remember(selectedSourceKey()) { mutableStateOf<Boolean?>(null) }
    // Guard against accessing a released ExoPlayer from long-running coroutines (can crash on some devices).
    // AtomicBoolean gives cross-thread visibility; Compose state drives recomposition.
    val playerReleasedAtomic = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val lastRenderedVideoFrameUs = remember {
        java.util.concurrent.atomic.AtomicLong(androidx.media3.common.C.TIME_UNSET)
    }
    val playbackFrameRate = remember { com.arflix.tv.util.PlaybackFrameRate() }
    val observedFrameRates = remember(context) { com.arflix.tv.util.PlaybackFrameRates.get(context) }
    val observedContentId = remember(args.mediaType, args.mediaId, args.imdbId, args.seasonNumber,
        args.episodeNumber, args.kitsuId, args.kitsuEpisodeNumber) {
        "${args.mediaType}|${args.mediaId}|${args.imdbId}|${args.seasonNumber}|${args.episodeNumber}|${args.kitsuId}|${args.kitsuEpisodeNumber}"
    }
    val observedRateKey = remember(uiState.selectedStream, uiState.selectedStreamUrl, args.isLiveStream, observedContentId) {
        val stream = uiState.selectedStream
        val url = uiState.selectedStreamUrl
        if (!com.arflix.tv.ui.screens.player.engine.exoplayer.useVodPlaybackPolicy(stream, args.isLiveStream, url)) null
        else com.arflix.tv.util.observedFrameRateKey(
            url!!, stream?.behaviorHints?.proxyHeaders?.request.orEmpty().safePlaybackHeaders(),
            stream?.behaviorHints?.filename, stream?.sizeBytes ?: stream?.behaviorHints?.videoSize,
            observedContentId,
            stream?.addonId.orEmpty()
        )
    }
    LaunchedEffect(observedRateKey, confirmedSource, loadedSource) {
        val key = observedRateKey ?: return@LaunchedEffect
        if (confirmedSource == null || confirmedSource != selectedSourceKey() || confirmedSource != loadedSource) return@LaunchedEffect
        playbackFrameRate.rate.collect { fps -> if (fps > 0f) observedFrameRates.record(key, fps) }
    }
    var frameRateSurface by remember { mutableStateOf<android.view.Surface?>(null) }
    var playerReleased by remember { mutableStateOf(false) }
    /** The player left on its own after an idle period; its exit must not save progress. */
    var leftForIdle by remember { mutableStateOf(false) }

    // Picture-in-Picture state
    var isInPipMode by remember { mutableStateOf(false) }

    // Render Material ImageVectors into bitmaps for PiP RemoteActions — same icon pack, no XML files.
    val pipDensity = LocalDensity.current
    val pipRewindPainter  = rememberVectorPainter(Icons.Default.Replay10)
    val pipPlayPainter    = rememberVectorPainter(Icons.Default.PlayArrow)
    val pipPausePainter   = rememberVectorPainter(Icons.Default.Pause)
    val pipForwardPainter = rememberVectorPainter(Icons.Default.Forward10)

    fun vectorToDrawableIcon(painter: androidx.compose.ui.graphics.painter.Painter): DrawableIcon {
        // Scale icon proportionally to the PiP window size.
        // PiP is typically ~35% of screen width at 16:9; action buttons fill ~30% of window height.
        val metrics = context.resources.displayMetrics
        val pipWindowHeightPx = (metrics.widthPixels * 0.35f * 9f / 16f).toInt()
        val proportionalSizePx = (pipWindowHeightPx * 0.30f).toInt()
        val minSizePx = with(pipDensity) { 48.dp.roundToPx() }
        val sizePx = proportionalSizePx.coerceAtLeast(minSizePx)

        val imageBitmap = ImageBitmap(sizePx, sizePx)
        val scope = CanvasDrawScope()
        val drawSize = androidx.compose.ui.geometry.Size(sizePx.toFloat(), sizePx.toFloat())
        scope.draw(pipDensity, LayoutDirection.Ltr, ComposeCanvas(imageBitmap), drawSize) {
            with(painter) { draw(drawSize, colorFilter = ColorFilter.tint(androidx.compose.ui.graphics.Color.White)) }
        }
        return DrawableIcon.createWithBitmap(imageBitmap.asAndroidBitmap())
    }

    // Helper to build PiP params with current playback state
    fun buildPipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val makeIntent = { action: String, code: Int ->
            PendingIntent.getBroadcast(
                context, code,
                Intent(action).apply { `package` = context.packageName },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val rewindLabel = context.getString(R.string.player_cd_rewind)
        val forwardLabel = context.getString(R.string.player_cd_forward)
        val playPauseLabel = if (isPlaying) context.getString(R.string.player_cd_pause) else context.getString(R.string.play)
        val actions = listOf(
            RemoteAction(
                vectorToDrawableIcon(pipRewindPainter),
                rewindLabel, rewindLabel, makeIntent(PIP_ACTION_REWIND, 10)
            ),
            RemoteAction(
                vectorToDrawableIcon(if (isPlaying) pipPausePainter else pipPlayPainter),
                playPauseLabel,
                playPauseLabel,
                makeIntent(PIP_ACTION_PLAY_PAUSE, 11)
            ),
            RemoteAction(
                vectorToDrawableIcon(pipForwardPainter),
                forwardLabel, forwardLabel, makeIntent(PIP_ACTION_FORWARD, 12)
            )
        )
        return PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(actions)
            .build()
    }

    // Enter PiP mode
    val enterPipMode: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            buildPipParams()?.let { params -> activity?.enterPictureInPictureMode(params) }
        }
    }

    // Detect PiP mode changes via lifecycle — touch devices only (ON_PAUSE = entering PiP, ON_RESUME = exiting)
    DisposableEffect(lifecycleOwner, activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !deviceType.isTouchDevice()) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (activity?.isInPictureInPictureMode == true) {
                        isInPipMode = true
                        showControls = false
                    }
                }
                Lifecycle.Event.ON_RESUME -> isInPipMode = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Update PiP params when play/pause changes so the PiP overlay button stays in sync — touch only
    LaunchedEffect(isInPipMode, isPlaying) {
        if (isInPipMode && deviceType.isTouchDevice() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            buildPipParams()?.let { params -> activity?.setPictureInPictureParams(params) }
        }
    }

    // Load media
    LaunchedEffect(args.mediaType, args.mediaId, args.seasonNumber, args.episodeNumber, args.tmdbSeasonNumber, args.tmdbEpisodeNumber, args.kitsuId, args.kitsuEpisodeNumber, args.imdbId, args.preferredAddonId, args.preferredSourceName, args.preferredBingeGroup, args.startPositionMs, args.isLiveStream, args.offlineDownloadId) {
        // Last line of the kids filter: whatever led here, an over-age or unrated title
        // does not play on a kids profile.
        if (!viewModel.isAllowedForKids(args.mediaType, args.mediaId)) {
            android.widget.Toast.makeText(
                context, R.string.kids_title_blocked, android.widget.Toast.LENGTH_LONG
            ).show()
            args.onBack()
            return@LaunchedEffect
        }
        playbackIssueReported = false
        startupRecoverAttempted = false
        startupHardFailureReported = false
        startupSameSourceRetryCount = 0
        startupSameSourceRefreshAttempted = false
        startupUrlLock = null
        pendingStartupFailover = false
        pendingStartupFailoverMessage = null
        pendingStartupFailureRecorded = false
        dvStartupFallbackStage = 0
        blackVideoRecoveryStage = 0
        blackVideoReadySinceMs = null
        firstVideoFrameRendered = false
        rebufferRecoverAttempted = false
        longRebufferCount = 0
        autoAdvanceAttempts = 0
        triedStreamIndexes = emptySet()
        placeholderRequests = emptySet()
        placeholderAwaitingSources = null
        placeholderHandledSource = null
        placeholderLoggedCheck = null
        isAutoAdvancing = false
        userSelectedSourceManually = false
        readyPlayingSinceMs = null
        viewModel.loadMedia(
            mediaType = args.mediaType,
            mediaId = args.mediaId,
            seasonNumber = args.tmdbSeasonNumber,
            episodeNumber = args.tmdbEpisodeNumber,
            displaySeasonNumber = args.seasonNumber,
            displayEpisodeNumber = args.episodeNumber,
            animeQueryOverride = args.kitsuId?.let { id -> args.kitsuEpisodeNumber?.let { episode -> "kitsu:$id:$episode" } },
            providedImdbId = args.imdbId,
            providedStreamUrl = args.streamUrl,
            preferredAddonId = args.preferredAddonId,
            preferredSourceName = args.preferredSourceName,
            preferredBingeGroup = args.preferredBingeGroup,
            startPositionMs = args.startPositionMs,
            isLiveStreamPlayback = args.isLiveStream,
            providedIptvSourceId = args.iptvSourceId,
            offlineDownloadId = args.offlineDownloadId
        )
    }

    // Track current stream index for auto-advancement on error
    var currentStreamIndex by remember { mutableIntStateOf(0) }
    fun tryAdvanceToNextStream(
        skipAddonId: String? = null,
        recordCurrentFailure: Boolean = true,
        reason: String = context.getString(R.string.player_fail_source_didnt_start)
    ): Boolean {
        if (!latestUiState.autoSourceFailover) {
            // Settings > Playback "Switch source automatically" is off: stay on this source
            // and let the caller show why it failed, so the user can retry or pick another.
            sourceFailoverLog("automatic source switching is off; staying on ${latestUiState.selectedStream.failoverSummary()} reason=$reason")
            return false
        }
        val streams = latestUiState.streams
        return if (streams.size <= 1) {
            sourceFailoverLog(
                "no next source after ${latestUiState.selectedStream.failoverSummary()} reason=$reason " +
                    "sources=${streams.size} searching=${latestUiState.sourceSearchActive}"
            )
            viewModel.onFailoverAttempt(success = false)
            false
        } else {
            val nextIndex = (1 until streams.size)
                .map { offset -> (currentStreamIndex + offset) % streams.size }
                .firstOrNull { idx ->
                    val candidate = streams[idx]
                    candidate.url?.isNotBlank() == true &&
                        viewModel.isEligibleForAutomaticPlayback(candidate) &&
                        idx !in triedStreamIndexes &&
                        canTryFailoverSource(candidate, latestUiState.selectedStream, latestUiState.selectedStreamUrl, placeholderRequests) &&
                        (skipAddonId.isNullOrBlank() || candidate.addonId != skipAddonId) &&
                        !viewModel.isPlaybackHostTemporarilyBad(candidate)
                } ?: -1

            if (nextIndex < 0) {
                sourceFailoverLog(
                    "no next source after ${latestUiState.selectedStream.failoverSummary()} reason=$reason " +
                        "sources=${streams.size} tried=${triedStreamIndexes.size} " +
                        "blankUrl=${streams.count { it.url.isNullOrBlank() }} " +
                        "awaitingDownload=${streams.count(::isAwaitingDebridDownload)} " +
                        "notAutoplayable=${streams.count { !viewModel.isEligibleForAutomaticPlayback(it) }} " +
                        "badHost=${streams.count { viewModel.isPlaybackHostTemporarilyBad(it) }} " +
                        "skipAddon=${skipAddonId ?: "-"}"
                )
                viewModel.onFailoverAttempt(success = false)
                false
            } else {
                sourceFailoverLog(
                    "switching source reason=$reason from=${latestUiState.selectedStream.failoverSummary()} " +
                        "to=${streams[nextIndex].failoverSummary()} index=$currentStreamIndex->$nextIndex/${streams.size}"
                )
                viewModel.onFailoverAttempt(success = true)
                autoAdvanceAttempts += 1
                playbackStartupDiag(
                    "advancing source from index=$currentStreamIndex to index=$nextIndex " +
                        "from=${latestUiState.selectedStream?.addonId}/${latestUiState.selectedStream?.quality}/${latestUiState.selectedStream?.size} " +
                        "to=${streams[nextIndex].addonId}/${streams[nextIndex].quality}/${streams[nextIndex].size}"
                )
                if (recordCurrentFailure) {
                    viewModel.onSelectedStreamPlaybackFailure()
                }
                currentStreamIndex = nextIndex
                triedStreamIndexes = triedStreamIndexes + nextIndex
                val next = streams[nextIndex]
                val desc = listOf(next.quality, next.size).filter { it.isNotBlank() }.joinToString(" · ")
                switchNotice = if (desc.isNotBlank()) {
                    context.getString(R.string.player_switch_notice_to, reason, desc)
                } else {
                    context.getString(R.string.player_switch_notice, reason)
                }
                switchNoticeUntilMs = System.currentTimeMillis() + 3_500L
                userSelectedSourceManually = false
                playbackIssueReported = false
                startupRecoverAttempted = false
                startupHardFailureReported = false
                startupSameSourceRetryCount = 0
                startupSameSourceRefreshAttempted = false
                startupUrlLock = null
                pendingStartupFailover = false
                pendingStartupFailoverMessage = null
                pendingStartupFailureRecorded = false
                dvStartupFallbackStage = 0
                rebufferRecoverAttempted = false
                longRebufferCount = 0
                isAutoAdvancing = true
                viewModel.selectStream(streams[nextIndex])
                true
            }
        }
    }

    // A placeholder found while the source search was still running: try the next source each
    // time more sources arrive, and stop once the search is over or another source is playing.
    LaunchedEffect(placeholderAwaitingSources, uiState.streams, uiState.sourceSearchActive,
        uiState.streamSelectionNonce, userSelectedSourceManually) {
        val waitingSource = placeholderAwaitingSources ?: return@LaunchedEffect
        // Let the index sync below place the playing source in the new list first; otherwise the
        // search starts from the old one-entry list's index and skips the new list's first source.
        kotlinx.coroutines.yield()
        if (waitingSource != selectedSourceKey() || userSelectedSourceManually) {
            placeholderAwaitingSources = null
            return@LaunchedEffect
        }
        if (tryAdvanceToNextStream(
                recordCurrentFailure = false,
                reason = context.getString(R.string.player_fail_source_not_ready)
            )
        ) {
            placeholderAwaitingSources = null
            streamSelectedTime = System.currentTimeMillis()
            startupRecoverAttempted = false
        } else if (!uiState.sourceSearchActive) {
            placeholderAwaitingSources = null
        }
    }

    LaunchedEffect(
        pendingStartupFailover,
        uiState.streams,
        uiState.sourceSearchActive,
        uiState.streamSelectionNonce
    ) {
        if (!pendingStartupFailover || hasPlaybackStarted || userSelectedSourceManually) {
            return@LaunchedEffect
        }

        if (tryAdvanceToNextStream(recordCurrentFailure = !pendingStartupFailureRecorded)) {
            return@LaunchedEffect
        }

        val sourceSearchStillActive = uiState.sourceSearchActive ||
            uiState.streamProgress != null ||
            uiState.streamLoadPhase != null
        if (!sourceSearchStillActive && !playbackIssueReported) {
            playbackIssueReported = true
            pendingStartupFailover = false
            viewModel.reportPlaybackError(
                pendingStartupFailoverMessage
                    ?: PlayerMessage.Res(R.string.player_fail_startup_generic)
            )
        }
    }

    fun markPlaybackStarted(reason: String) {
        if (hasPlaybackStarted) return
        hasPlaybackStarted = true
        pendingStartupFailover = false
        pendingStartupFailoverMessage = null
        pendingStartupFailureRecorded = false
        midPlaybackRecoveryAttempts = 0
        val startupMs = streamSelectedTime?.let { startedAt ->
            (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
        } ?: 0L
        playbackStartupDiag(
            "started reason=$reason startupMs=$startupMs retries=$startupSameSourceRetryCount refresh=$startupSameSourceRefreshAttempted failovers=$autoAdvanceAttempts"
        )
        viewModel.onPlaybackStarted(
            startupMs = startupMs,
            startupRetries = startupSameSourceRetryCount + if (startupSameSourceRefreshAttempted) 1 else 0,
            autoFailovers = autoAdvanceAttempts,
            networkTiming = startupTrace.finish().summary()
        )
    }

    val baseRequestHeaders = remember {
        mapOf(
            "Accept" to "*/*",
            "Accept-Encoding" to "identity",
            "Connection" to "keep-alive"
        )
    }
    val playbackCookieJar = remember { PlaybackCookieJar() }
    val vodPolicyEnabled = com.arflix.tv.ui.screens.player.engine.exoplayer.useVodPlaybackPolicy(
        uiState.selectedStream, args.isLiveStream, uiState.selectedStreamUrl
    )
    val progressiveRetry = remember(vodPolicyEnabled, uiState.selectedStreamUrl, uiState.streamSelectionNonce) {
        if (vodPolicyEnabled) com.arflix.tv.ui.screens.player.engine.exoplayer.VodLoadErrorHandlingPolicy(true) else null
    }
    val adaptiveRetry = remember(vodPolicyEnabled, uiState.selectedStreamUrl, uiState.streamSelectionNonce) {
        if (vodPolicyEnabled) com.arflix.tv.ui.screens.player.engine.exoplayer.VodLoadErrorHandlingPolicy(false) else null
    }
    val playbackHttpClient = remember(playbackCookieJar, vodPolicyEnabled) {
        OkHttpProvider.playbackClient.newBuilder()
            .cookieJar(playbackCookieJar)
            .eventListenerFactory(startupTrace.listenerFactory)
            .apply {
                if (vodPolicyEnabled) readTimeout(
                    com.arflix.tv.ui.screens.player.engine.exoplayer.VOD_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS
                )
            }
            .build()
    }
    val iptvVodGate = rememberIptvVodGate()
    val mediaCache = remember(context) { com.arflix.tv.player.cache.PlaybackCache.get(context) }
    val seekPreviewProvider = remember(playbackHttpClient, playbackMemoryClassMb, mediaCache) {
        SeekPreviewFrameProvider(
            context = context,
            playbackClient = playbackHttpClient,
            memoryClassMb = playbackMemoryClassMb,
            playbackCache = mediaCache,
        )
    }
    DisposableEffect(seekPreviewProvider) {
        onDispose { seekPreviewProvider.close() }
    }
    val httpDataSourceFactory = remember(playbackHttpClient) {
        OkHttpDataSource.Factory(playbackHttpClient)
            .setUserAgent(OkHttpProvider.userAgent)
            .setDefaultRequestProperties(baseRequestHeaders)
    }
    // Files are opened several times (header, index, resume position, seeks): follow an add-on
    // link's redirect once per playback instead of on every open.
    val redirectPins = remember { RedirectPins() }
    val pinnedHttpDataSourceFactory = remember(httpDataSourceFactory) {
        RedirectPinningDataSource.Factory(httpDataSourceFactory, redirectPins)
    }
    // Films, not HLS/DASH segments: a heavy one is fetched over several connections.
    val parallelDownload = remember { ParallelDownloadDataSource.Shared() }
    // HTTP/2 would put them all on a single connection again.
    val pieceDataSourceFactory = remember(playbackHttpClient) {
        OkHttpDataSource.Factory(playbackHttpClient.newBuilder().protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build())
            .setUserAgent(OkHttpProvider.userAgent)
            .setDefaultRequestProperties(baseRequestHeaders)
    }
    val filmDataSourceFactory = remember(pinnedHttpDataSourceFactory, pieceDataSourceFactory) {
        ParallelDownloadDataSource.Factory(pinnedHttpDataSourceFactory, parallelDownload, pieceDataSourceFactory)
    }
    // Wrap the OkHttp factory so file:// URIs also work — matched subtitles are served from a
    // local cache file (already downloaded by the scan) instead of re-fetching addon servers.
    // http/https still routes through the same OkHttp client as before.
    val fileCapableDataSourceFactory = remember(pinnedHttpDataSourceFactory) {
        androidx.media3.datasource.DefaultDataSource.Factory(context, pinnedHttpDataSourceFactory)
    }
    val cacheDataSourceFactory = remember(fileCapableDataSourceFactory, mediaCache) {
        CacheDataSource.Factory()
            .setCache(mediaCache)
            .setUpstreamDataSourceFactory(fileCapableDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
    // Dolby Vision compatibility (see com.arflix.tv.player.dv): on devices
    // whose display/decoder can't do DV, profile-7 remux MKVs are rewritten on the fly to their
    // HDR10 HEVC base layer. The policy is probed once; the per-prepare decision (user toggle +
    // per-URL force from the black-video watchdog) is read through the provider so it always
    // reflects the CURRENT state — extractors are created at prepare time.
    val dvPolicy = remember { com.arflix.tv.player.dv.DolbyVisionBaseLayerPolicy.resolve(context, bridgeReady = false) }
    val dvForcedStripUrls = remember { mutableSetOf<String>() }
    // Audio recovery rungs (applied via the track selector before giving up on a
    // source): a URL first gets safe-audio (constrain channels + no tunneling), then audio-disabled
    // (video keeps playing). Each fires once per URL; cleared on new-source load.
    val safeAudioForcedUrls = remember { mutableSetOf<String>() }
    val surroundFallbackUrls = remember { mutableSetOf<String>() }
    // Sources moved off software TrueHD (SoftwareTrueHdGuard) — once per URL, so a user who then
    // picks TrueHD again from the audio menu keeps it.
    val trueHdAvoidedUrls = remember { mutableSetOf<String>() }
    val audioDisabledForcedUrls = remember { mutableSetOf<String>() }
    fun dvStripEnabledNow(): Boolean =
        latestUiState.dolbyVisionCompatEnabled ||
            dvForcedStripUrls.contains(latestUiState.selectedStreamUrl.orEmpty())
    val selectedEmbeddedSubtitle = remember { SelectedEmbeddedSubtitle() }
    val dvStripExtractorsFactory = remember(dvPolicy) {
        if (!dvPolicy.mapToHevc) null else {
            android.util.Log.i(
                "DvCompat",
                "policy=${dvPolicy.decision} displayDv=${dvPolicy.displayDv} hdr10=${dvPolicy.displayHdr10} dvP7Decoder=${dvPolicy.codecSupportsDvheDtb} — DV strip available"
            )
            com.arflix.tv.player.dv.DolbyVisionStripExtractorsFactory(
                seekFriendlyExtractorsFactory(),
                subtitleParserFactory = SelectedBitmapSubtitles(),
                enabledProvider = ::dvStripEnabledNow,
                selectedSubtitleTrack = selectedEmbeddedSubtitle::trackNumber,
            )
        }
    }

    // Sync by hearing (audiosync.ArvioAudioSync): every extractor also copies the playing stream's
    // audio to the audio sync — idle unless it is listening. DV stripping, when on, stays underneath.
    // Bilingual subtitles: the second-subtitle text tap copies the text of every embedded subtitle
    // track (selected or not) while the extractor demuxes it anyway, so the bilingual layer can
    // merge a second embedded language without a second player/decoder or any AI call.
    val embeddedSubtitleStore = remember { com.arflix.tv.ui.screens.player.subtitles.bilingual.EmbeddedSubtitleStore() }
    val dubbing = remember { com.arflix.tv.ui.screens.player.dubbing.DubbingController(context) }
    val audioTapExtractorsFactory = remember(dvStripExtractorsFactory) {
        dubbing.wrapExtractors(com.arflix.tv.ui.screens.player.subtitles.bilingual.SubtitleTextTapExtractorsFactory(
            com.arflix.tv.ui.screens.player.audiosync.AudioSyncTaps.wrapExtractors(
                dvStripExtractorsFactory ?: com.arflix.tv.player.dv.DolbyVisionStripExtractorsFactory(
                    seekFriendlyExtractorsFactory(),
                    subtitleParserFactory = SelectedBitmapSubtitles(),
                    enabledProvider = { false },
                    selectedSubtitleTrack = selectedEmbeddedSubtitle::trackNumber,
                )
            ) { latestUiState.selectedStreamUrl },
            embeddedSubtitleStore,
            currentSourceKey = { latestUiState.selectedStreamUrl },
            enabledProvider = { bilingualTapEnabledNow() || dubbing.isOn },
        ))
    }

    // Non-cached factory for heavy/debrid progressive streams to avoid disk I/O bottleneck.
    // The DV variant only differs by the rewriting ExtractorsFactory (MKV-only inside).
    val directProgressiveFactory = remember(filmDataSourceFactory, progressiveRetry) {
        ProgressiveMediaSource.Factory(filmDataSourceFactory, audioTapExtractorsFactory)
            .also { factory -> progressiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
    }
    val directProgressiveDvFactory = remember(filmDataSourceFactory, dvStripExtractorsFactory, progressiveRetry) {
        dvStripExtractorsFactory?.let {
            ProgressiveMediaSource.Factory(filmDataSourceFactory, audioTapExtractorsFactory)
                .also { factory -> progressiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
        }
    }

    val iptvVodMediaSources = remember(playbackHttpClient, audioTapExtractorsFactory) {
        IptvVodMediaSources(context, playbackHttpClient, OkHttpProvider.userAgent, audioTapExtractorsFactory)
    }

    // Protocol-specific media source factories for faster startup
    val hlsFactory = remember(httpDataSourceFactory, adaptiveRetry) {
        HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(true)
            .also { factory -> adaptiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
    }
    val dashFactory = remember(httpDataSourceFactory, adaptiveRetry) {
        DashMediaSource.Factory(httpDataSourceFactory)
            .also { factory -> adaptiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
    }
    val mediaSourceFactory = remember(httpDataSourceFactory, adaptiveRetry) {
        DefaultMediaSourceFactory(context, audioTapExtractorsFactory)
            .setDataSourceFactory(cacheDataSourceFactory)
            .also { factory -> adaptiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
    }
    // Every video starts with a few empty subtitle tracks, so an add-on subtitle that arrives
    // later can be shown without reloading the video.
    val subtitleSlots = remember { SubtitleSlots() }
    var subtitleSlotsAttached by remember { mutableStateOf(false) }
    val withSubtitleSlots = remember(httpDataSourceFactory, subtitleSlots) {
        val subtitleFiles = androidx.media3.datasource.DefaultDataSource.Factory(context, httpDataSourceFactory)
        val wrap: (androidx.media3.datasource.DataSource.Factory) -> androidx.media3.datasource.DataSource.Factory =
            { media -> SubtitleSlotDataSource.Factory(media, subtitleFiles, subtitleSlots) }
        wrap
    }
    // Sidecar subtitle configs only merge through a DefaultMediaSourceFactory, but the cached one
    // above would route heavy/debrid video through the disk cache (I/O bottleneck). This variant
    // keeps file:// support for local subtitle copies while streaming video uncached, like
    // directProgressiveFactory.
    val sidecarMediaSourceFactory = remember(filmDataSourceFactory, withSubtitleSlots, adaptiveRetry) {
        DefaultMediaSourceFactory(context, audioTapExtractorsFactory)
            .setDataSourceFactory(
                withSubtitleSlots(androidx.media3.datasource.DefaultDataSource.Factory(context, filmDataSourceFactory))
            )
            .also { factory -> adaptiveRetry?.let { factory.setLoadErrorHandlingPolicy(it) } }
    }

    // ExoPlayer - tuned for both small and very large files. The byte cap scales
    // with the device heap so 4K/debrid streams get breathing room without pushing
    // low-RAM TVs into GC pressure.
    val aiRenderersFactory = remember {
        AiSubtitleRenderersFactory(
            context = context,
            translationManager = viewModel.translationManager,
            scope = coroutineScope
        ).also { it.dubMixer = dubbing.mixer }
    }

    // Wire AudioCaptureProcessor → GeminiLiveTranslationService when live audio is active.
    LaunchedEffect(uiState.isLiveAudioTranslating) {
        aiRenderersFactory.audioCaptureProcessor?.onChunk = if (uiState.isLiveAudioTranslating) {
            { bytes: ByteArray, captureMs: Long -> viewModel.geminiLiveService.sendAudioChunk(bytes, captureMs) }
        } else {
            null
        }
    }
    // Let "Find best match" read the selected reference track's buffered (upcoming) cues,
    // so built-in matching can complete before dialogue is spoken.
    LaunchedEffect(aiRenderersFactory) {
        viewModel.bufferedReferenceIntervalsProvider = { max ->
            aiRenderersFactory.extractBufferedReferenceIntervals(max)
        }
        viewModel.bufferedCueTextsProvider = { max ->
            aiRenderersFactory.extractBufferedCueTexts(max)
        }
        viewModel.bufferedReferenceCuesProvider = { max ->
            aiRenderersFactory.extractBufferedReferenceCues(max)
        }
    }
    // The auto-match correction reaches the renderer only while its own track is the selected one.
    LaunchedEffect(uiState.autoSync, uiState.autoSyncSubtitleKey, uiState.selectedSubtitle) {
        val selectedKey = uiState.selectedSubtitle?.let { "${it.provider}|${it.id}" }
        aiRenderersFactory.autoSync.set(
            uiState.autoSync?.takeIf { uiState.autoSyncSubtitleKey != null && uiState.autoSyncSubtitleKey == selectedKey }
        )
    }
    DisposableEffect(aiRenderersFactory) {
        onDispose {
            aiRenderersFactory.audioCaptureProcessor?.onChunk = null
            aiRenderersFactory.autoSync.set(null)
            viewModel.bufferedReferenceIntervalsProvider = null
            viewModel.bufferedCueTextsProvider = null
            viewModel.bufferedReferenceCuesProvider = null
            viewModel.selectedTextTrackProvider = null
            viewModel.geminiLiveService.disconnect()
        }
    }

    val compatibility = remember(activity) {
        PlaybackCompatibility.session {
            @Suppress("DEPRECATION")
            activity?.windowManager?.defaultDisplay?.refreshRate
        }
    }
    val exoPlayer = remember(isConstrainedPlaybackDevice, preferExtensionDecoder, playbackBufferProfile, compatibility) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                playbackBufferProfile.minBufferMs,
                playbackBufferProfile.maxBufferMs,
                playbackBufferProfile.bufferForPlaybackMs,
                playbackBufferProfile.bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(playbackBufferProfile.targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(playbackBufferProfile.prioritizeTimeOverSizeThresholds)
            .setBackBuffer(playbackBufferProfile.backBufferMs, playbackBufferProfile.prioritizeTimeOverSizeThresholds)
            .build()

        ExoPlayer.Builder(context)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            .setMediaSourceFactory(mediaSourceFactory)
            .setRenderersFactory(
                aiRenderersFactory
                    // Use hardware decoders first; extension decoders only as fallback.
                    // On this SEI/Amlogic TV the C2 hardware decoder hangs during allocation,
                    // so prefer the bundled FFmpeg decoder while keeping the selected source.
                    .setExtensionRendererMode(
                        if (preferExtensionDecoder) {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                        } else {
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                        }
                    )
                    // Several Android TV firmware builds hang inside CCodec async allocation.
                    // Keep codec startup on the synchronous path for safer first-frame startup.
                    .forceDisableMediaCodecAsynchronousQueueing()
                    .experimentalSetEnableMediaCodecVideoRendererPrewarming(false)
                    // Enable fallback decoders for any format issues
                    .setEnableDecoderFallback(true)
            )
            .setLoadControl(HeavyFilmLoadControl(loadControl, parallelDownload, playbackBufferProfile.targetBufferBytes, dubbing::holdsFilm, dubbing::onMemoryFull))
            // Configure track selection for maximum compatibility
            .setTrackSelector(
                androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
                    parameters = buildUponParameters()
                        // Prefer original audio language when available
                        .setPreferredAudioLanguages(*preferredAudioLanguageList(uiState.preferredAudioLanguage, uiState.secondaryAudioLanguage))
                        // Allow decoder fallback for unsupported codecs
                        .setAllowVideoMixedMimeTypeAdaptiveness(true)
                        .setAllowVideoNonSeamlessAdaptiveness(true)
                        // Allow any audio/video codec combination
                        .setAllowAudioMixedMimeTypeAdaptiveness(true)
                        // Disable HDR requirement - play HDR as SDR if needed
                        .setForceLowestBitrate(false)
                        // Phones/tablets must not pick a video track above the hardware renderer's
                        // capability: that can produce audio/subtitles with a permanently black
                        // video surface on 4K remux/DV files. Keep audio permissive for DTS/TrueHD
                        // style tracks, but keep video renderer selection strict on touch devices.
                        .setExceedVideoConstraintsIfNecessary(allowVideoExceedCodecCapabilities)
                        .setExceedAudioConstraintsIfNecessary(allowAudioExceedCodecCapabilities)
                        .setExceedRendererCapabilitiesIfNecessary(allowRendererExceedCodecCapabilities)
                        .build()
                }
            )
            .setAudioAttributes(
                // Configure audio attributes for movie/TV playback
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .build().apply {
                addAnalyticsListener(compatibility)
                addListener(compatibility)
                com.arflix.tv.util.PlaybackReviewCredit.attach(this, context)
                // Ensure volume is at maximum
                volume = 1.0f
                setVideoFrameMetadataListener { presentationTimeUs, _, format, _ ->
                    lastRenderedVideoFrameUs.set(presentationTimeUs)
                    playbackFrameRate.onFrame(presentationTimeUs, format.frameRate)
                }
                addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                    // Running audio decoder + its input, to catch FFmpeg decoding TrueHD on 32-bit ARM.
                    // The two events arrive in either order (first init vs. later re-init).
                    private var audioDecoderName: String? = null
                    private var audioInputFormat: androidx.media3.common.Format? = null

                    override fun onAudioDecoderInitialized(
                        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                        decoderName: String,
                        initializedTimestampMs: Long,
                        initializationDurationMs: Long,
                    ) {
                        audioDecoderName = decoderName
                        avoidSoftwareTrueHd()
                    }

                    override fun onAudioDecoderReleased(
                        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                        decoderName: String,
                    ) {
                        if (audioDecoderName == decoderName) audioDecoderName = null
                    }

                    override fun onAudioInputFormatChanged(
                        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                        format: androidx.media3.common.Format,
                        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                    ) {
                        audioInputFormat = format
                        avoidSoftwareTrueHd()
                    }

                    private fun avoidSoftwareTrueHd() {
                        val guard = com.arflix.tv.ui.screens.player.engine.exoplayer.SoftwareTrueHdGuard
                        val trueHd = audioInputFormat
                        if (playerReleasedAtomic.get() || trueHd == null ||
                            !guard.isAtRisk(audioDecoderName, trueHd)
                        ) return
                        val source = latestUiState.selectedStreamUrl.orEmpty()
                        if (source.isBlank() || !trueHdAvoidedUrls.add(source)) return
                        val player = this@apply
                        val alternate = guard.dolbyAlternative(trueHd, player.currentTracks)
                        if (alternate == null) {
                            playbackStartupDiag("software TrueHD on 32-bit ARM: no Dolby Digital track to switch to")
                            return
                        }
                        compatibility.onRecovery(PlaybackCompatibility.Recovery.TRUEHD_TRACK)
                        playbackStartupDiag("software TrueHD on 32-bit ARM: switched to Dolby Digital track")
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setOverrideForType(alternate).build()
                    }

                    override fun onVideoInputFormatChanged(
                        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                        format: androidx.media3.common.Format,
                        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                    ) {
                        playbackFrameRate.onInputFormat(format.frameRate)
                        previewVideoFormat = format
                    }

                    override fun onLoadStarted(
                        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                        loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                        mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
                    ) {
                        if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA && mediaLoadData.trackType != C.TRACK_TYPE_TEXT) {
                            embeddedSubtitleStore.bindLoadSource(loadEventInfo.uri.toString())
                        }
                    }
                })

                // Add error listener to try next stream on codec errors
                addListener(com.arflix.tv.util.UsageAnalytics.playbackListener(live = false))
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        currentPlaybackState = playbackState
                        if (playbackState == Player.STATE_READY) {
                            iptvVodGate.noteReady(System.currentTimeMillis())
                            if (viewModel.onPlaybackRecovered()) {
                                // A later failure in the same film must be retried and reported again.
                                playbackIssueReported = false
                                midPlaybackRecoveryAttempts = 0
                            }
                        }
                        if (restartingStreamForBilingual &&
                            (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED)
                        ) {
                            restartingStreamForBilingual = false
                        }
                        if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                            duration = this@apply.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                            currentSourceIsLive = this@apply.isCurrentMediaItemLive
                        }
                        if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
                            hasActiveSubtitleCues = false
                        }
                        val stateStr = when (playbackState) {
                            Player.STATE_IDLE -> "IDLE"
                            Player.STATE_BUFFERING -> "BUFFERING"
                            Player.STATE_READY -> "READY"
                            Player.STATE_ENDED -> "ENDED"
                            else -> "UNKNOWN($playbackState)"
                        }
                        if (BuildConfig.DEBUG) {
                        }
                    }

                    // Feed the selected text track's rendered cues to "Find best match" so it can
                    // read a built-in subtitle's timing (embedded tracks have no URL to parse).
                    override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                        hasActiveSubtitleCues = cueGroup.cues.any { !it.text.isNullOrBlank() }
                        val shouldUseVideoFrame = cueGroup.cues.requiresVideoFrameSubtitleViewport(
                            preserveAuthoredTextPositioning = latestUiState.subtitleStylized
                        )
                        if (useVideoFrameSubtitleViewport != shouldUseVideoFrame) {
                            useVideoFrameSubtitleViewport = shouldUseVideoFrame
                        }
                        viewModel.onPlayerCues(
                            cueGroup.cues.isNotEmpty(),
                            cueGroup.presentationTimeUs / 1000L,
                            cueGroup.cues.firstOrNull()?.text?.toString()
                        )
                    }

                    override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                        currentPlaybackSpeed = playbackParameters.speed
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        if (BuildConfig.DEBUG) {
                        }
                    }

                    override fun onRenderedFirstFrame() {
                        if (playerReleasedAtomic.get()) return
                        firstVideoFrameRendered = true
                        markPlaybackStarted("first_frame")
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (playerReleasedAtomic.get()) return
                        restartingStreamForBilingual = false
                        // This device closed that session on purpose, so it says nothing about the source.
                        if (com.arflix.tv.network.isIptvStreamSessionClosed(error)) return

                        // If playback was already running (has started), transient IO/timeout errors
                        // during seek or normal playback should attempt recovery by re-preparing
                        // at the current position instead of failing over to another source.
                        if (hasPlaybackStarted) {
                            val isTransientError =
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                            if (isTransientError && iptvVodGate.session != null) {
                                midPlaybackRecoveryAttempts = iptvVodGate.nextRungAttempt(midPlaybackRecoveryAttempts, System.currentTimeMillis())
                                if (midPlaybackRecoveryAttempts <= 3) {
                                    iptvVodGate.launchRung(
                                        coroutineScope, this@apply, error, android.os.SystemClock.elapsedRealtime(),
                                        viewModel::iptvAccountUsage, viewModel::reportIptvAccountBusy,
                                    )
                                    return
                                }
                            } else if (isTransientError && midPlaybackRecoveryAttempts < 3) {
                                midPlaybackRecoveryAttempts++
                                val pos = currentPosition.coerceAtLeast(0L)
                                val wasPlaying = playWhenReady
                                reloadAt(pos, wasPlaying)
                                return
                            }
                        }

                        // Source/decoder/network errors on startup should fail over to another source.
                        // Error codes: https://developer.android.com/reference/androidx/media3/common/PlaybackException
                        val isSourceError = error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT ||
                            // Audio-track failures were missing here, which left the audio recovery
                            // ladder below unreachable for the two codes it was written for:
                            // onPlayerError did nothing at all and playback hung silently.
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED

                        if (isSourceError) {
                            val sourceLikelyDv = isLikelyDolbyVisionStream(latestUiState.selectedStream)
                            if (!hasPlaybackStarted && sourceLikelyDv && dvStartupFallbackStage < 2) {
                                val selector = this@apply.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
                                val preferredMime = if (dvStartupFallbackStage == 0) {
                                    MimeTypes.VIDEO_H265
                                } else {
                                    MimeTypes.VIDEO_H264
                                }
                                selector?.let {
                                    it.parameters = it.buildUponParameters()
                                        .setPreferredVideoMimeType(preferredMime)
                                        .setExceedRendererCapabilitiesIfNecessary(allowRendererExceedCodecCapabilities)
                                        .setExceedVideoConstraintsIfNecessary(allowVideoExceedCodecCapabilities)
                                        .build()
                                }
                                dvStartupFallbackStage += 1
                                val keepPlaying = this@apply.playWhenReady
                                this@apply.stop()
                                this@apply.prepare()
                                this@apply.playWhenReady = keepPlaying
                                return
                            }
                            val heavy = isLikelyHeavyStream(latestUiState.selectedStream)
                            val timeoutMessage = buildString {
                                append(error.message.orEmpty())
                                append(' ')
                                append(error.cause?.message.orEmpty())
                            }.lowercase()
                            val isTimeoutError =
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                                    "timeout" in timeoutMessage ||
                                    "timed out" in timeoutMessage ||
                                    "sockettimeout" in timeoutMessage ||
                                    "etimedout" in timeoutMessage
                            // "Unrecognized input format" on the first open is the file itself (a web
                            // page, an info row, a wrong container), not a slow link: retrying and
                            // re-fetching the same source cost ~45 s before failover. Only worth it
                            // when there is nothing else to switch to.
                            val unrecognizedWithAlternatives =
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
                                    latestUiState.streams.size > 1
                            val isTransientStartupReadError = !unrecognizedWithAlternatives && (
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                                    isTimeoutError
                                )

                            // For heavy sources, retry same source first instead of failing immediately.
                            if (!hasPlaybackStarted && heavy && isTimeoutError && startupSameSourceRetryCount < heavyStartupMaxRetries) {
                                startupSameSourceRetryCount += 1
                                val wasPlaying = playWhenReady
                                stop()
                                prepare()
                                playWhenReady = wasPlaying
                                return
                            }
                            if (!hasPlaybackStarted && isTransientStartupReadError && startupSameSourceRetryCount < 1) {
                                startupSameSourceRetryCount += 1
                                val player = this@apply
                                val wasPlaying = player.playWhenReady
                                playbackStartupDiag(
                                    "same-source startup retry code=${error.errorCode} " +
                                        "streams=${latestUiState.streams.size} sourceSearch=${latestUiState.sourceSearchActive}"
                                )
                                coroutineScope.launch {
                                    delay(650)
                                    if (!playerReleasedAtomic.get() && !hasPlaybackStarted && latestUiState.selectedStreamUrl != null) {
                                        runCatching {
                                            player.stop()
                                            player.prepare()
                                            player.playWhenReady = wasPlaying
                                        }
                                    }
                                }
                                return
                            }
                            // A source reopened after the app was closed can carry a link that has
                            // since expired (source lists are kept on disk for hours, and a restored
                            // player screen keeps its old URL). Before giving the source up, fetch a
                            // fresh source list once and play the SAME source from it.
                            if (!hasPlaybackStarted && isTransientStartupReadError && !startupSameSourceRefreshAttempted &&
                                !userSelectedSourceManually && latestUiState.selectedStream != null
                            ) {
                                startupSameSourceRefreshAttempted = true
                                if (viewModel.refetchSameSourceFresh()) {
                                    playbackStartupDiag("same-source fresh re-fetch code=${error.errorCode}")
                                    return
                                }
                            }
                            if (!hasPlaybackStarted && heavy && isTimeoutError) {
                                // One-time full re-resolve of same source to refresh debrid URL/headers.
                                if (!startupSameSourceRefreshAttempted) {
                                    startupSameSourceRefreshAttempted = true
                                    latestUiState.selectedStream?.let { viewModel.selectStream(it, this@apply.currentPosition) }
                                    return
                                }
                            }

                            // True when the failing renderer is the AUDIO one. A decoder that dies
                            // mid-stream surfaces as ERROR_CODE_DECODING_FAILED with no audio hint
                            // in its message, so neither the error code nor the text sniff below
                            // recognized it and the whole source was thrown away.
                            val audioRendererError =
                                (error as? androidx.media3.exoplayer.ExoPlaybackException)
                                    ?.takeIf { it.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER }
                                    ?.let { MimeTypes.isAudio(it.rendererFormat?.sampleMimeType) } == true

                            // Rung 0 — keep the SOUND. A hardware audio decoder can crash while
                            // running and take an otherwise perfect source down with it (Pixel 7:
                            // c2.dolby.eac3.decoder.eac3 dies ~0.5 s into a 5.1 E-AC3 track while
                            // reporting format_supported=YES). setEnableDecoderFallback does not
                            // cover this: it only reacts to codec INIT failures. Block the crashed
                            // decoder and re-prepare — track selection then hands the track to the
                            // bundled FFmpeg software renderer, so the audio survives instead of
                            // being constrained or muted by the rungs below.
                            val crashedAudioDecoder =
                                (error.cause as? androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException)
                                    ?.codecInfo?.name
                            if (audioRendererError &&
                                crashedAudioDecoder != null &&
                                aiRenderersFactory.blockAudioDecoder(
                                    crashedAudioDecoder,
                                    (error as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
                                )
                            ) {
                                compatibility.onRecovery(PlaybackCompatibility.Recovery.SOFTWARE)
                                playbackStartupDiag(
                                    "audio recovery: software decoder after crash in $crashedAudioDecoder"
                                )
                                val player = this@apply
                                val resumeAt = player.currentPosition.coerceAtLeast(0L)
                                val keepPlaying = player.playWhenReady
                                player.stop()
                                player.prepare()
                                player.seekTo(resumeAt)
                                player.playWhenReady = keepPlaying
                                return
                            }

                            // An encoded AudioTrack can fail without any MediaCodec crashing.
                            // Try a compatible surround track before the normal PCM recovery.
                            val outputFailure = error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
                            val failedFormat = (error as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
                                ?: this@apply.audioFormat
                            val source = latestUiState.selectedStreamUrl.orEmpty()
                            if (outputFailure && source.isNotBlank() && source !in surroundFallbackUrls) {
                                val alternate = com.arflix.tv.ui.screens.player.engine.exoplayer.compatibleSurroundTrack(
                                    failedFormat, this@apply.currentTracks
                                )
                                if (alternate != null) {
                                    surroundFallbackUrls.add(source)
                                    compatibility.onRecovery(PlaybackCompatibility.Recovery.SURROUND_TRACK)
                                    val player = this@apply
                                    val resumeAt = player.currentPosition.coerceAtLeast(0L)
                                    val keepPlaying = player.playWhenReady
                                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(alternate).build()
                                    player.stop()
                                    player.prepare()
                                    player.seekTo(resumeAt)
                                    player.playWhenReady = keepPlaying
                                    return
                                }
                            }
                            if (outputFailure && aiRenderersFactory.blockAudioPassthrough(failedFormat)) {
                                compatibility.onRecovery(PlaybackCompatibility.Recovery.PCM)
                                playbackStartupDiag("audio recovery: PCM after failed passthrough ${failedFormat?.sampleMimeType}")
                                val resumeAt = this@apply.currentPosition.coerceAtLeast(0L)
                                val keepPlaying = this@apply.playWhenReady
                                this@apply.stop()
                                this@apply.prepare()
                                this@apply.seekTo(resumeAt)
                                this@apply.playWhenReady = keepPlaying
                                return
                            }

                            // Audio recovery ladder — try to save the SAME source
                            // before skipping. An audio-track init/write failure (e.g. TrueHD/DTS
                            // the device can't render, or a channel layout it rejects) shouldn't
                            // lose an otherwise-good video source. Rung 1: constrain channels + no
                            // tunneling. Rung 2: drop audio entirely so video still plays.
                            val isAudioFailure =
                                audioRendererError ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                                    "audiotrack" in timeoutMessage || "audio track" in timeoutMessage
                            if (isAudioFailure) {
                                val currentUrl = latestUiState.selectedStreamUrl.orEmpty()
                                val selector = this@apply.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
                                val resumeAt = this@apply.currentPosition.coerceAtLeast(0L)
                                val keepPlaying = this@apply.playWhenReady
                                if (selector != null && currentUrl.isNotBlank() &&
                                    safeAudioForcedUrls.add(currentUrl)
                                ) {
                                    compatibility.onRecovery(PlaybackCompatibility.Recovery.CONSTRAINED)
                                    playbackStartupDiag("audio recovery: safe-audio for source")
                                    selector.parameters = selector.buildUponParameters()
                                        .setConstrainAudioChannelCountToDeviceCapabilities(true)
                                        .setTunnelingEnabled(false)
                                        .build()
                                    this@apply.stop(); this@apply.prepare()
                                    this@apply.seekTo(resumeAt); this@apply.playWhenReady = keepPlaying
                                    return
                                }
                                if (selector != null && currentUrl.isNotBlank() &&
                                    audioDisabledForcedUrls.add(currentUrl)
                                ) {
                                    compatibility.onRecovery(PlaybackCompatibility.Recovery.DISABLED)
                                    playbackStartupDiag("audio recovery: audio-disabled for source")
                                    selector.parameters = selector.buildUponParameters()
                                        .setDisabledTrackTypes(setOf(C.TRACK_TYPE_AUDIO))
                                        .build()
                                    this@apply.stop(); this@apply.prepare()
                                    this@apply.seekTo(resumeAt); this@apply.playWhenReady = keepPlaying
                                    return
                                }
                            }

                            // Auto-advance when the startup URL is clearly dead — HTTP 4xx/5xx
                            // or DNS/SSL/network failures. Even if the user manually picked this
                            // source, a dead URL isn't something they "selected" — it should
                            // skip to the next one rather than spin on a pulsing logo forever.
                            // Guarded below so only autoplay advances; manual selections stay pinned.
                            val isDnsFailure = "unknownhost" in timeoutMessage ||
                                "unable to resolve host" in timeoutMessage ||
                                "no address associated with hostname" in timeoutMessage
                            val deadAddonId = if (isDnsFailure) latestUiState.selectedStream?.addonId else null
                            if (!hasPlaybackStarted &&
                                allowStartupSourceFallback &&
                                !userSelectedSourceManually &&
                                tryAdvanceToNextStream(deadAddonId, reason = classifyPlaybackFailure(context, error))
                            ) {
                                return
                            }
                            val sourceSearchStillActive = latestUiState.sourceSearchActive ||
                                latestUiState.streamProgress != null ||
                                latestUiState.streamLoadPhase != null
                            if (!hasPlaybackStarted &&
                                allowStartupSourceFallback &&
                                !userSelectedSourceManually &&
                                sourceSearchStillActive
                            ) {
                                pendingStartupFailover = true
                                pendingStartupFailoverMessage = playbackErrorMessageFor(error, hasPlaybackStarted, latestUiState.selectedStream)
                                if (!pendingStartupFailureRecorded) {
                                    pendingStartupFailureRecorded = true
                                    viewModel.onSelectedStreamPlaybackFailure()
                                }
                                playbackStartupDiag(
                                    "waiting for more sources after startup error code=${error.errorCode} " +
                                        "streams=${latestUiState.streams.size}"
                                )
                                return
                            }
                            if (!playbackIssueReported) {
                                playbackIssueReported = true
                                viewModel.onSelectedStreamPlaybackFailure()
                                viewModel.reportPlaybackError(playbackErrorMessageFor(error, hasPlaybackStarted, latestUiState.selectedStream), playerStopped = true)
                            }
                        }
                    }

                    override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                        selectedEmbeddedSubtitle.update(tracks)
                        // Extract audio tracks from ExoPlayer
                        val extractedAudioTracks = mutableListOf<AudioTrackInfo>()
                        var trackIndex = 0
                        tracks.groups.forEachIndexed { groupIndex, group ->
                            if (group.type == C.TRACK_TYPE_AUDIO) {
                                for (i in 0 until group.length) {
                                    val format = group.getTrackFormat(i)
                                    val track = AudioTrackInfo(
                                        index = trackIndex,
                                        groupIndex = groupIndex,
                                        trackIndex = i,
                                        language = format.language,
                                        label = format.label,
                                        channelCount = format.channelCount,
                                        sampleRate = format.sampleRate,
                                        codec = format.sampleMimeType
                                    )
                                    extractedAudioTracks.add(track)
                                    trackIndex++
                                }
                            }
                        }
                        audioTracks = extractedAudioTracks

                        // Find currently selected audio track
                        val currentAudioGroup = tracks.groups.find { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                        if (currentAudioGroup != null) {
                            val currentGroupIndex = tracks.groups.indexOf(currentAudioGroup)
                            val selectedTrackIndex = (0 until currentAudioGroup.length)
                                .firstOrNull { currentAudioGroup.isTrackSelected(it) }
                            val matchingTrack = extractedAudioTracks.firstOrNull { track ->
                                track.groupIndex == currentGroupIndex &&
                                    (selectedTrackIndex == null || track.trackIndex == selectedTrackIndex)
                            }
                            if (matchingTrack != null) {
                                selectedAudioIndex = extractedAudioTracks.indexOf(matchingTrack)
                            }
                        }

                        // Extract embedded subtitles
                        val textTracks = mutableListOf<Subtitle>()
                        val subtitleByTrackId = latestUiState.subtitles.associateBy { subtitleTrackId(it) }
                        tracks.groups.forEachIndexed { groupIndex, group ->
                            if (group.type == C.TRACK_TYPE_TEXT) {
                                for (i in 0 until group.length) {
                                    val format = group.getTrackFormat(i)
                                    val formatTrackId = format.id?.trim().orEmpty()
                                    // Slots show subtitles that are in the menu already.
                                    if (SubtitleSlots.isSlotTrack(formatTrackId)) continue
                                    // A track we side-loaded carries the addon prefix (ExoPlayer may
                                    // prepend "{periodIndex}:" → e.g. "0:arvio-addon-sub:prov|id").
                                    // Anything WITHOUT the prefix is a genuine muxed/built-in track —
                                    // deterministic, no fuzzy label/lang guessing.
                                    val isAddon = formatTrackId.contains(ADDON_SUB_ID_PREFIX)
                                    val matched = if (isAddon) {
                                        // Colon-safe: key off our prefix, never the last ':' — addon
                                        // ids can themselves contain colons (e.g. GTSubs "9892399:he").
                                        // substringAfter also drops ExoPlayer's leading "periodIndex:".
                                        subtitleByTrackId[formatTrackId.substringAfter(ADDON_SUB_ID_PREFIX)]
                                    } else {
                                        null
                                    }
                                    val lang = format.language ?: matched?.lang ?: "und"
                                    val label = format.label ?: matched?.label ?: getFullLanguageName(lang)
                                    // Forced/signage detection: the container flag OR a name hint —
                                    // release groups often ship promo/"songs & signs" tracks without
                                    // setting the flag, so the name is a second signal.
                                    val trackTexts = listOfNotNull(format.label, format.language, format.id)
                                    val hasForcedFlag = format.selectionFlags and C.SELECTION_FLAG_FORCED != 0
                                    val isForced = hasForcedFlag ||
                                        trackTexts.any { it.contains("forced", ignoreCase = true) } ||
                                        trackTexts.any { it.contains("songs", ignoreCase = true) && it.contains("sign", ignoreCase = true) }
                                    // Image-based subtitle tracks (PGS/VOBSUB/DVB) carry no text — they
                                    // can't be AI-translated, so flag them to exclude as a translation source.
                                    // MIME is the primary signal, but some containers report a
                                    // null/generic sampleMimeType for PGS/VOBSUB tracks. Cross-check
                                    // the label/id the same way isForced does, so an image track can
                                    // never be picked as the AI translation source.
                                    // Media3 parses subtitles during extraction and rewrites the
                                    // sample MIME to application/x-media3-cues, stashing the REAL
                                    // one in Format.codecs. Reading sampleMimeType alone therefore
                                    // reports every track as text and lets a PGS/VOBSUB image track
                                    // be picked as the AI translation source.
                                    val originalSubtitleMime =
                                        if (format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) {
                                            format.codecs ?: format.sampleMimeType
                                        } else {
                                            format.sampleMimeType
                                        }
                                    // Label cross-check only for EMBEDDED tracks: addon labels carry
                                    // release names (".BluRay.AVC.DTS-HD.MA-PGS"), and a false positive
                                    // there would drop a perfectly good text sub from the find-best-match
                                    // candidates, which also consult isBitmap.
                                    val isBitmap = isBitmapSubtitleMime(originalSubtitleMime) ||
                                        (!isAddon && trackTexts.any { t ->
                                            t.contains("pgs", ignoreCase = true) ||
                                                t.contains("vobsub", ignoreCase = true) ||
                                                t.contains("dvbsub", ignoreCase = true)
                                        })
                                    textTracks.add(Subtitle(
                                        id = if (isAddon) {
                                            matched?.id ?: formatTrackId.substringAfter(ADDON_SUB_ID_PREFIX)
                                        } else {
                                            formatTrackId.ifBlank { "embedded_${groupIndex}_$i" }
                                        },
                                        url = if (isAddon) matched?.url.orEmpty() else "",
                                        lang = lang,
                                        label = label,
                                        provider = if (isAddon) matched?.provider.orEmpty() else "",
                                        isEmbedded = !isAddon,
                                        groupIndex = groupIndex,
                                        trackIndex = i,
                                        isForced = isForced,
                                        hasForcedFlag = hasForcedFlag,
                                        isBitmap = isBitmap,
                                    ))
                                }
                            }
                        }
                        // The forced-subtitles rule needs to know what language is being SPOKEN,
                        // and this is the only place that knows it. onTracksChanged also fires when
                        // the viewer switches audio track, so the rule re-runs on its own.
                        viewModel.updatePlayerAudioLanguage(
                            extractedAudioTracks.getOrNull(selectedAudioIndex)?.language
                        )
                        viewModel.updatePlayerTextTracks(textTracks)
                    }
                })
            }
    }

    // Previews are made off the main player: a separate low-priority process decodes one keyframe
    // at a time, and background preparation pauses on a thin buffer or dropped frames.
    val seekThumbnailsEnabled = uiState.seekThumbnailsEnabled
    val useNativeSeekKeyframes = seekThumbnailsEnabled && uiState.selectedStreamUrl?.let {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    } == true &&
        supportsNativeKeyframes(previewVideoFormat?.width ?: 0,
        previewVideoFormat?.height ?: 0, previewVideoFormat?.sampleMimeType)
    val allowSecondarySeekPreviewDecoder = allowSecondarySeekPreviewExtraction(
        playbackMemoryClassMb, uiState.selectedStream?.addonId
    ) && (useNativeSeekKeyframes || seekPreviewDecodeFitsMemory(playbackMemoryClassMb, isLowRamPlaybackDevice,
        previewVideoFormat?.width ?: 0, previewVideoFormat?.height ?: 0, previewVideoFormat?.sampleMimeType))
    val previewStatus by seekPreviewProvider.status.collectAsState()
    val previewCacheRevision by seekPreviewProvider.cacheRevision.collectAsState()
    LaunchedEffect(uiState.selectedStreamUrl, uiState.streamSelectionNonce) {
        seekInteraction = SeekInteraction()
        seekPreviewFrame = null
        previewVideoFormat = null
    }
    LaunchedEffect(
        uiState.selectedStreamUrl, uiState.streamSelectionNonce, duration, args.isLiveStream,
        uiState.selectedStream?.preview, allowSecondarySeekPreviewDecoder, useNativeSeekKeyframes,
    ) {
        if (!seekThumbnailsEnabled) {
            seekPreviewProvider.configure(null)
            return@LaunchedEffect
        }
        val url = uiState.selectedStreamUrl
        val selected = uiState.selectedStream
        val headers = selected?.behaviorHints?.proxyHeaders?.request.orEmpty().safePlaybackHeaders()
        val lowerUrl = url?.lowercase().orEmpty()
        seekPreviewProvider.configure(
            url?.let {
                SeekPreviewSource(
                    url = it,
                    headers = baseRequestHeaders + headers,
                    cacheIdentity = buildSeekPreviewCacheIdentity(
                        args.mediaType, args.mediaId, args.seasonNumber, args.episodeNumber, selected,
                    ),
                    durationMs = duration,
                    isLive = args.isLiveStream,
                    isAdaptive = isLikelyHlsPlaybackUrl(it, selected) ||
                        lowerUrl.contains(".mpd") || lowerUrl.contains("/dash") ||
                        lowerUrl.contains("format=dash"),
                    allowExtraction = allowSecondarySeekPreviewDecoder,
                    maxWidthPx = if (isConstrainedPlaybackDevice) 480 else 640,
                    preview = selected?.preview,
                    useNativeKeyframes = useNativeSeekKeyframes,
                    sizeBytes = selected?.let {
                        (it.sizeBytes ?: it.behaviorHints?.videoSize ?: parseSizeToBytes(it.size)).takeIf { size -> size > 0 }
                    },
                )
            }
        )
    }

    val latestSeekBrowsing by rememberUpdatedState(seekInteraction.browsing)
    LaunchedEffect(hasPlaybackStarted, isPlaying, isBuffering, previewStatus.sourceGeneration, isCasting) {
        if (!seekThumbnailsEnabled || !hasPlaybackStarted || !isPlaying || isBuffering || args.isLiveStream || isCasting) return@LaunchedEffect
        delay(3_000)
        if (exoPlayer.isPlaying && !latestSeekBrowsing &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            // Bind and load native code only: no remote reads or speculative decoding.
            seekPreviewProvider.prepareWorker()
        }
    }

    val controlsPreviewPosition = if (isControlScrubbing || seekInteraction.phase == SeekPhase.Exiting) scrubPreviewPosition else currentPosition
    // Touch drags move by the pixel; previews use the 10-second cache bucket so a drag reuses
    // frames instead of restarting a lookup on every move. The seek itself stays exact.
    val previewTarget = if (seekInteraction.phase == SeekPhase.Idle) currentPosition
        else if (seekInteraction.surface == SeekSurface.Touch) quantizeSeekPreviewPosition(seekInteraction.targetMs, duration)
        else seekInteraction.targetMs
    val previewRequested = seekThumbnailsEnabled && !isCasting && !args.isLiveStream && hasPlaybackStarted && duration > 0L &&
        seekInteraction.browsing
    val previewFrameForTarget = seekPreviewFrame?.takeIf {
        seekPreviewProvider.matchesTarget(it, previewTarget)
    }
    val displayPreviewFrame = seekPreviewFrame?.takeIf {
        seekPreviewProvider.matchesDisplayTarget(it, previewTarget)
    }
    val previewAvailable = seekThumbnailsEnabled && (displayPreviewFrame != null || (previewStatus.capability != SeekPreviewCapability.UNAVAILABLE &&
        unavailablePreviewTarget != (previewStatus.sourceGeneration to previewTarget)))
    val showQuickSeekPreview = seekInteraction.previewSession &&
        seekInteraction.surface == SeekSurface.Quick && previewAvailable
    var restoredPreviewWindow by remember { mutableStateOf<List<SeekPreviewFrame>>(emptyList()) }
    // Disk restoration increments cacheRevision itself. Do not cancel this batch
    // after each restored neighbor; live memory arrivals are observed below.
    LaunchedEffect(previewRequested, previewTarget, previewStatus.sourceGeneration) {
        restoredPreviewWindow = if (previewRequested) seekPreviewProvider.cachedWindowAt(previewTarget) else emptyList()
    }
    val previewNeighbors = remember(previewTarget, previewCacheRevision, previewStatus.sourceGeneration, previewRequested, restoredPreviewWindow) {
        if (!previewRequested) emptyList() else seekPreviewWindow(previewTarget, duration)
            .mapNotNull { at -> seekPreviewProvider.memoryFrameAt(at) ?: restoredPreviewWindow.firstOrNull {
                seekPreviewProvider.matchesTarget(it, at)
            } }
    }
    LaunchedEffect(previewRequested, previewTarget, previewFrameForTarget) {
        if (previewRequested && previewFrameForTarget != null) {
            android.util.Log.println(android.util.Log.INFO, "SeekPreviewUi", "display target=$previewTarget actual=${previewFrameForTarget.positionMs} origin=${previewFrameForTarget.origin}")
        }
    }
    LaunchedEffect(previewRequested, previewTarget, displayPreviewFrame) {
        if (previewRequested && displayPreviewFrame?.approximate == true) {
            android.util.Log.println(android.util.Log.INFO, "SeekPreviewUi",
                "approximate target=$previewTarget actual=${displayPreviewFrame.positionMs} origin=${displayPreviewFrame.origin}")
        }
    }

    // Keep the previous bitmap owned until its replacement is ready, but never display it
    // under a different timestamp. A cancelled request cannot publish into the next target.
    LaunchedEffect(
        previewRequested, previewTarget, previewStatus.sourceGeneration, previewStatus.capability,
        uiState.selectedStreamUrl, uiState.streamSelectionNonce,
    ) {
        if (!previewRequested) {
            seekPreviewProvider.endSeekGesture()
            return@LaunchedEffect
        }
        seekPreviewProvider.noteSeekTarget(previewTarget, seekInteraction.originMs)
        unavailablePreviewTarget = null
        seekPreviewProvider.memoryFrameAt(previewTarget)?.let { frame ->
            if (seekPreviewProvider.matchesTarget(frame, previewTarget)) seekPreviewFrame = frame
        }
        if (seekPreviewProvider.matchesTarget(seekPreviewFrame, previewTarget)) {
            seekPreviewProvider.warmWindow(previewTarget)
            return@LaunchedEffect
        }
        // Memory first (no I/O), so every scrub step shows a nearby picture at once.
        seekPreviewProvider.memoryNearbyFrameAt(previewTarget)?.let { nearby ->
            if (seekPreviewProvider.matchesDisplayTarget(nearby, previewTarget)) seekPreviewFrame = nearby
        }
        if (!seekPreviewProvider.matchesDisplayTarget(seekPreviewFrame, previewTarget)) {
            seekPreviewProvider.cachedDisplayFrameAt(previewTarget)?.let { nearby ->
                if (seekPreviewProvider.matchesDisplayTarget(nearby, previewTarget)) seekPreviewFrame = nearby
            }
        }
        if (previewStatus.capability == SeekPreviewCapability.UNAVAILABLE) return@LaunchedEffect
        delay(SEEK_PREVIEW_DEBOUNCE_MS)
        val frame = loadSeekPreviewFrame(seekPreviewProvider, previewTarget, playbackPaused = !exoPlayer.playWhenReady)
        if (frame != null && seekPreviewProvider.matchesTarget(frame, previewTarget)) {
            seekPreviewFrame = frame
            seekPreviewProvider.warmWindow(previewTarget)
        } else {
            unavailablePreviewTarget = previewStatus.sourceGeneration to previewTarget
        }
    }

    // Monitor continuously: a previously healthy buffer is not permission to keep downloading.
    // Low-memory TVs and heavy remuxes also accumulate rewind previews, without a second
    // video connection or decoder. Only cache a copy tied to a renderer timestamp.
    LaunchedEffect(hasPlaybackStarted, isPlaying, isBuffering, seekInteraction.phase,
        previewStatus.sourceGeneration, frameRateSurface, isCasting) {
        val surface = frameRateSurface
        if (!seekThumbnailsEnabled || Build.VERSION.SDK_INT < 24 || surface == null || !hasPlaybackStarted || !isPlaying ||
            isBuffering || seekInteraction.browsing || isCasting || args.isLiveStream) return@LaunchedEffect
        var lastBucket = -1L
        while (!playerReleased && surface.isValid) {
            delay(500L)
            val position = exoPlayer.currentPosition
            val bucket = quantizeSeekPreviewPosition(position, duration)
            val format = exoPlayer.videoFormat ?: continue
            if (bucket == lastBucket || kotlin.math.abs(position - bucket) > 750L || !exoPlayer.isPlaying ||
                exoPlayer.playbackState != Player.STATE_READY ||
                !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                format.width <= 0 || format.height <= 0 || format.rotationDegrees != 0 ||
                format.pixelWidthHeightRatio != 1f) continue
            val pts = lastRenderedVideoFrameUs.get() / 1_000L
            if (com.arflix.tv.BuildConfig.DEBUG) android.util.Log.d("SeekPreviewCapture",
                "candidate position=$position pts=$pts size=${format.width}x${format.height} sar=${format.pixelWidthHeightRatio} generation=${seekPreviewProvider.sourceGeneration}")
            if (pts < 0 || kotlin.math.abs(pts - position) > 500L) continue
            lastBucket = bucket
            if (seekPreviewProvider.memoryFrameAt(pts) != null) continue
            val generation = seekPreviewProvider.sourceGeneration
            val width = 320
            val height = (width.toLong() * format.height / format.width).toInt().coerceIn(1, 320)
            val bitmap = kotlinx.coroutines.withTimeoutOrNull(RENDERED_PREVIEW_COPY_TIMEOUT_MS) {
                captureRenderedSeekPreview(surface, width, height)
            } ?: continue
            // Discard copies crossing a seek, surface replacement, or delayed render.
            val afterPts = lastRenderedVideoFrameUs.get() / 1_000L
            if (latestSeekBrowsing || generation != seekPreviewProvider.sourceGeneration ||
                !exoPlayer.isPlaying || !renderedPreviewCopyIsCurrent(pts, afterPts, exoPlayer.currentPosition)) {
                bitmap.recycle()
            } else {
                val retained = seekPreviewProvider.rememberRenderedFrame(pts, bitmap, generation)
                if (com.arflix.tv.BuildConfig.DEBUG) android.util.Log.d("SeekPreviewCapture", "retained=${retained != null} pts=$pts")
                if (retained?.bitmap !== bitmap) bitmap.recycle()
            }
        }
    }
    val previewPlaybackGuard = remember(previewStatus.sourceGeneration) { SeekPreviewPlaybackGuard() }
    LaunchedEffect(hasPlaybackStarted, isBuffering, isPlaying, seekInteraction.phase,
        previewStatus.sourceGeneration, isCasting) {
        if (!seekThumbnailsEnabled || !hasPlaybackStarted || isBuffering || !isPlaying || seekInteraction.browsing ||
            args.isLiveStream || isCasting) return@LaunchedEffect
        val guard = previewPlaybackGuard
        val connectivity = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val previewPlaybackListener = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                droppedFrames: Int, elapsedMs: Long) {
                android.util.Log.println(android.util.Log.INFO, "SeekPreviewPlayback", "dropped=$droppedFrames intervalMs=$elapsedMs")
                if (droppedFrames >= 3) guard.onPlaybackStrain(android.os.SystemClock.elapsedRealtime())
            }
            override fun onAudioUnderrun(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                android.util.Log.println(android.util.Log.INFO, "SeekPreviewPlayback", "audioUnderrun=true")
                guard.onPlaybackStrain(android.os.SystemClock.elapsedRealtime())
            }
        }
        exoPlayer.addAnalyticsListener(previewPlaybackListener)
        var warming: Job? = null
        var nextWarmAt = 0L
        var nextDiagnosticAt = 0L
        try {
            while (!playerReleased) {
                val now = android.os.SystemClock.elapsedRealtime()
                val format = exoPlayer.videoFormat
                val imageOnly = uiState.selectedStream?.preview != null
                val nativeSafe = useNativeSeekKeyframes && allowSecondarySeekPreviewDecoder && !isLowRamPlaybackDevice
                val minimumPreviewBufferMs = if (nativeSafe && !imageOnly) 4_000L else 8_000L
                val resourceSafe = imageOnly || nativeSafe || (!isLowRamPlaybackDevice && !isConstrainedPlaybackDevice && playbackMemoryClassMb >= 256 &&
                    !isLikelyHeavyStream(uiState.selectedStream) && format != null &&
                    format.width in 1..1920 && format.height in 1..1080 &&
                    format.sampleMimeType == MimeTypes.VIDEO_H264)
                val safe = guard.mayWarm(now, exoPlayer.isPlaying,
                    exoPlayer.playbackState == Player.STATE_READY && exoPlayer.playerError == null,
                    exoPlayer.totalBufferedDuration, latestSeekBrowsing,
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                    resourceSafe && !connectivity.isActiveNetworkMetered, minimumPreviewBufferMs)
                if (now >= nextDiagnosticAt) {
                    nextDiagnosticAt = now + 10_000L
                    android.util.Log.println(android.util.Log.INFO, "SeekPreviewPlayback",
                        "preparation safe=$safe bufferedMs=${exoPlayer.totalBufferedDuration} loading=${exoPlayer.isLoading} native=$nativeSafe lowRam=$isLowRamPlaybackDevice metered=${connectivity.isActiveNetworkMetered}")
                }
                if (!safe && warming?.isActive == true) {
                    warming?.cancel()
                    seekPreviewProvider.cancelPending()
                } else if (safe && warming?.isActive != true && now >= nextWarmAt &&
                    (imageOnly || !nativeSafe || !exoPlayer.isLoading)) {
                    val buffered = exoPlayer.totalBufferedDuration
                    nextWarmAt = now + if (imageOnly) 1_000L else if (buffered >= 30_000L) 2_000L else 3_000L
                    warming = launch { seekPreviewProvider.warmPlayback(exoPlayer.currentPosition, buffered, minimumPreviewBufferMs) }
                }
                delay(250L)
            }
        } finally {
            warming?.cancel()
            guard.onPlaybackInterrupted()
            exoPlayer.removeAnalyticsListener(previewPlaybackListener)
            // A new foreground request owns cancellation while entering paused browsing.
            if (!latestSeekBrowsing) seekPreviewProvider.cancelPending()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // Don't pause when entering PiP — video should keep playing in the window.
                    val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        activity?.isInPictureInPictureMode == true
                    if (!inPip && exoPlayer.isPlaying) {
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (exoPlayer.isPlaying) exoPlayer.pause()
                    val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        activity?.isInPictureInPictureMode == true
                    if (!inPip) iptvVodGate.closeForBackground(exoPlayer)
                }
                // Reopens through the stream effect's admission check at the saved position.
                Lifecycle.Event.ON_START -> iptvVodGate.reopenAfterBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // BroadcastReceiver for PiP control actions (rewind, play/pause, forward) — touch devices only
    // Which text track the player has ACTUALLY selected, as (groupIndex, trackIndex) in
    // currentTracks.groups. Auto-match reads its reference from the text renderer's buffer, and a
    // selection change takes a moment to land — read before it does and the buffer still holds the
    // previous track (From S01E10: a perfect subtitle shifted 4s against the one shown before it).
    LaunchedEffect(exoPlayer) {
        viewModel.selectedTextTrackProvider = {
            exoPlayer.currentTracks.groups.withIndex().firstNotNullOfOrNull { (groupIndex, group) ->
                if (group.type != C.TRACK_TYPE_TEXT || !group.isSelected) {
                    null
                } else {
                    (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { groupIndex to it }
                }
            }
        }
    }

    val playerDubbing = remember(exoPlayer) {
        com.arflix.tv.ui.screens.player.dubbing.PlayerDubbing(
            dubbing, aiRenderersFactory, exoPlayer, embeddedSubtitleStore, isReleased = { playerReleased },
        ) { iptvVodGate.reload(coroutineScope, exoPlayer) }
    }
    val dubbingMenu = playerDubbing.menu(
        setups = if (args.isLiveStream || isCasting || audioTracks.isEmpty()) emptyList() else viewModel.dubbingSetups(),
        title = "${args.mediaType}/${args.mediaId}/${args.seasonNumber}/${args.episodeNumber}",
        hasStarted = hasPlaybackStarted,
        menuOpen = showSubtitleMenu,
        audioLanguage = audioTracks.getOrNull(selectedAudioIndex)?.language,
    )

    // Sync by hearing (sideload build only): the playhead, the duration and the selected audio track.
    DisposableEffect(exoPlayer) {
        if (!com.arflix.tv.BuildConfig.AUDIO_SYNC_AVAILABLE) return@DisposableEffect onDispose {}
        viewModel.bindAudioSyncPlayer(
            positionMs = { if (playerReleased) 0L else exoPlayer.currentPosition },
            durationMs = { if (playerReleased) 0L else exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0L },
        )
        val audioTrackListener = object : androidx.media3.common.Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                viewModel.onAudioSyncTrackSelected(
                    with(com.arflix.tv.ui.screens.player.audiosync.AudioSyncTaps) { tracks.selectedAudio() }
                )
            }
        }
        exoPlayer.addListener(audioTrackListener)
        onDispose {
            exoPlayer.removeListener(audioTrackListener)
            viewModel.bindAudioSyncPlayer(positionMs = { 0L }, durationMs = { 0L })
        }
    }
    DisposableEffect(exoPlayer) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !deviceType.isTouchDevice()) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context, intent: Intent) {
                if (playerReleased) return
                when (intent.action) {
                    PIP_ACTION_REWIND ->
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                    PIP_ACTION_PLAY_PAUSE ->
                        exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                    PIP_ACTION_FORWARD -> {
                        val dur = exoPlayer.duration
                        exoPlayer.seekTo(
                            (exoPlayer.currentPosition + 10_000L)
                                .coerceAtMost(if (dur > 0L) dur else Long.MAX_VALUE)
                        )
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(PIP_ACTION_REWIND)
            addAction(PIP_ACTION_PLAY_PAUSE)
            addAction(PIP_ACTION_FORWARD)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    val playerEngine: PlayerEngine = remember(exoPlayer) {
        PlayerEngineFactory.createEngine(
            type = PlayerEngineType.EXOPLAYER,
            context = context,
            exoPlayer = exoPlayer,
            scope = coroutineScope
        )
    }
    DisposableEffect(playerEngine) {
        onDispose { playerEngine.release() }
    }

    val exitTransition = rememberPlayerExitTransition(
        animateExit = deviceType.isTouchDevice(),
        pause = { if (!playerReleased) exoPlayer.pause() },
        leave = {
            activity?.requestedOrientation = previousOrientation
            args.onBack()
        }
    )
    val onExitPlayer: () -> Unit = {
        if (viewModel.idleReturnCoordinator.shouldDiscardPlayer || viewModel.idleReturnCoordinator.isIdle()) {
            leftForIdle = true
            viewModel.discardProgressForIdle()
        }
        exitTransition.requestExit()
    }

    val errorActions = playerErrorActions(uiState.error, uiState.isSetupError, args.onOpenAddonSettings != null)
    LaunchedEffect(uiState.error) { errorModalFocusIndex = 0 }
    fun runErrorAction(action: PlayerErrorAction) {
        when (action) {
            PlayerErrorAction.RETRY -> viewModel.retry()
            PlayerErrorAction.PLAY_ANYWAY -> viewModel.playIptvAnyway()
            PlayerErrorAction.OPEN_ADDONS -> args.onOpenAddonSettings?.invoke()
            PlayerErrorAction.BACK -> onExitPlayer()
        }
    }

    fun leaveIdlePlayer() {
        if (playerReleased || exitTransition.isExiting || isInPipMode || exoPlayer.isPlaying) return
        leftForIdle = true
        viewModel.discardProgressForIdle()
        onExitPlayer()
    }

    // A player left paused through a long idle (TV switched off on a paused episode) goes back
    // to the previous screen, which then shows the progress pulled from the other devices.
    DisposableEffect(Unit) {
        viewModel.idleReturnCoordinator.isPlayerOpen = true
        onDispose { viewModel.idleReturnCoordinator.isPlayerOpen = false }
    }
    LaunchedEffect(Unit) {
        val coordinator = viewModel.idleReturnCoordinator
        val idleReturnsAtStart = coordinator.idleReturns.value
        launch {
            // The box slept (or the user came back): idle ended before any timer could fire.
            coordinator.idleReturns.collect { generation ->
                if (generation != idleReturnsAtStart) leaveIdlePlayer()
            }
        }
        while (true) {
            // The box stayed awake with the TV off: leave once the idle period has passed.
            delay((coordinator.idleThresholdMs / 4).coerceIn(5_000L, 60_000L))
            if (coordinator.shouldDiscardPlayer) leaveIdlePlayer()
        }
    }
    LaunchedEffect(isInPipMode) {
        if (!isInPipMode && viewModel.idleReturnCoordinator.shouldDiscardPlayer) leaveIdlePlayer()
    }
    val cancelNextEpisodePrompt: () -> Unit = {
        showNextEpisodePrompt = false
        onExitPlayer()
    }
    val playbackEpisodeKey = if (args.mediaType == MediaType.TV && args.seasonNumber != null && args.episodeNumber != null) {
        PlaybackEpisodeKey(args.mediaId, args.seasonNumber, args.episodeNumber,
            args.tmdbSeasonNumber ?: args.seasonNumber, args.tmdbEpisodeNumber ?: args.episodeNumber,
            args.kitsuId, args.kitsuEpisodeNumber)
    } else null
    val finishPlayback: () -> Unit = finishPlayback@{
        if (!playingCheckedRealSource()) return@finishPlayback
        // Preserve the final watched/progress write, but a slow tracking server must not hold
        // navigation hostage. The save job belongs to the ViewModel, not this waiting coroutine.
        showControls = true
        val finalPosition = exoPlayer.currentPosition
        val finalDuration = playbackTrackingDurationMs(
            exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: duration,
            exoPlayer.isCurrentMediaItemLive, matchedIptvVodPlayback()
        )
        coroutineScope.launch {
            try {
                withTimeoutOrNull(2_000L) {
                    viewModel.saveProgressAndWait(finalPosition, finalDuration, 100, false, Player.STATE_ENDED)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Tracking failures do not prevent leaving a finished video.
            }
            onExitPlayer()
        }
    }
    PlayerCompletionEffect(
        ended = currentPlaybackState == Player.STATE_ENDED,
        enabled = hasPlaybackStarted && !args.isLiveStream && !isCasting,
        blocked = exitTransition.isExiting || nextEpisodeTransitionInProgress ||
            showNextEpisodePrompt || showSourceMenu || showSubtitleMenu || showSubtitleSettings || uiState.error != null ||
            !playingCheckedRealSource(),
        waitingForNextEpisode = uiState.autoPlayNext && playbackEpisodeKey != null &&
            (nextEpisodeAirDateSource != playbackEpisodeKey || nextEpisodeAirDateResolution == NextEpisodeAirDateResolution.Pending),
        offerNextEpisode = uiState.autoPlayNext && playbackEpisodeKey != null && nextEpisodeIdentity != null &&
            nextEpisodeAirDateResolution == NextEpisodeAirDateResolution.Allowed,
        onNextEpisode = {
            val next = nextEpisodeIdentity
            if (next != null && nextEpisodePromptGate.tryOpen(
                    playbackEpisodeKey, true, nextEpisodeAirDateResolution
                )) {
                val selected = latestUiState.selectedStream
                pendingNextIdentity = next
                pendingNextAddonId = selected?.addonId?.takeIf { it.isNotBlank() }
                pendingNextSourceName = selected?.source?.takeIf { it.isNotBlank() }
                pendingNextBingeGroup = selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                nextEpisodePromptButton = 0
                showNextEpisodePrompt = true
                viewModel.prefetchNextEpisode(next)
            } else {
                finishPlayback()
            }
        },
        onFinish = finishPlayback,
    )
    DisposableEffect(exoPlayer, exitTransition) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && viewModel.idleReturnCoordinator.shouldDiscardPlayer && !playerReleased) {
                    leftForIdle = true
                    viewModel.discardProgressForIdle()
                    exoPlayer.pause()
                    leaveIdlePlayer()
                    return
                }
                if (playWhenReady && exitTransition.isExiting && !playerReleased) exoPlayer.pause()
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    // Observe audio delay & route to video offset renderer
    LaunchedEffect(uiState.audioDelayMs) {
        aiRenderersFactory.audioDelayUs.set(uiState.audioDelayMs * 1000L)
    }

    LaunchedEffect(exoPlayer) {
        currentPlaybackSpeed = exoPlayer.playbackParameters.speed
    }

    // Auto-skip intro & outro enforcement
    LaunchedEffect(currentPosition, uiState.activeSkipInterval, uiState.autoSkipIntro, uiState.autoSkipOutro, uiState.skipIntervalDismissed) {
        val skip = uiState.activeSkipInterval
        if (skip != null && !uiState.skipIntervalDismissed && isPlaying && !seekInteraction.browsing) {
            val isIntro = skip.type.lowercase() in listOf("intro", "op", "mixed-op", "recap")
            val isOutro = skip.type.lowercase() in listOf("outro", "ed", "mixed-ed")
            if (isIntro && uiState.autoSkipIntro && currentPosition in skip.startMs..skip.endMs) {
                playerEngine.seekTo((skip.endMs + 500L).coerceAtLeast(0L))
                viewModel.dismissSkipInterval()
            } else if (isOutro && skip.autoSkip && uiState.autoSkipOutro && currentPosition in skip.startMs..skip.endMs) {
                playerEngine.seekTo((skip.endMs + 500L).coerceAtLeast(0L))
                viewModel.dismissSkipInterval()
            }
        }
    }

    val finishSeek: (Boolean) -> Unit = finishSeek@{ commit ->
        val interaction = seekInteraction
        if (interaction.phase == SeekPhase.Idle || interaction.phase == SeekPhase.Exiting) return@finishSeek
        seekPreviewProvider.cancelPending()
        if (interaction.browsing) {
            if (isCasting) {
                if (commit) castManager.seekTo(interaction.targetMs)
            } else if (!playerReleased) {
                if (commit) {
                    exoPlayer.seekTo(interaction.targetMs)
                    currentPosition = interaction.targetMs
                }
                exoPlayer.playWhenReady = interaction.resumeAfterBrowse
                android.util.Log.println(android.util.Log.INFO, "SeekPreviewUi", "finish commit=$commit target=${interaction.targetMs} resume=${interaction.resumeAfterBrowse}")
            }
        }
        seekInteraction = interaction.finish()
    }
    val closeQuickSeekOverlay: (Boolean) -> Unit = { finishSeek(it) }
    val stepSeek: (SeekSurface, Long) -> Unit = stepSeek@{ surface, deltaMs ->
        if (isCasting) {
            if (deltaMs > 0L) castManager.skipForward(deltaMs) else castManager.skipBack(-deltaMs)
            return@stepSeek
        }
        if (playerReleased || duration <= 0L) return@stepSeek
        val previous = seekInteraction
        val next = previous.step(
            surface, deltaMs, exoPlayer.currentPosition, duration, exoPlayer.playWhenReady,
            android.os.SystemClock.elapsedRealtime(),
        )
        if (next.browsing && !previous.browsing) exoPlayer.pause()
        if (next.phase == SeekPhase.QuickSkip) {
            exoPlayer.seekTo(next.targetMs)
            currentPosition = next.targetMs
        }
        seekInteraction = next
        if (next.browsing && !previous.browsing && surface == SeekSurface.Quick) {
            runCatching { containerFocusRequester.requestFocus() }
        }
        android.util.Log.println(android.util.Log.INFO, "SeekPreviewUi", "input phase=${next.phase} target=${next.targetMs} surface=$surface")
        seekPreviewProvider.memoryFrameAt(next.targetMs)?.let { frame ->
            if (seekPreviewProvider.matchesTarget(frame, next.targetMs)) seekPreviewFrame = frame
        }
    }
    val queueQuickSeek: (Long) -> Unit = { stepSeek(SeekSurface.Quick, it) }
    val queueControlsSeek: (Long) -> Unit = { stepSeek(SeekSurface.Controls, it) }
    val skipWithoutPreview: (Long) -> Unit = { delta ->
        if (seekInteraction.browsing) finishSeek(false)
        if (isCasting) {
            if (delta > 0L) castManager.skipForward(delta) else castManager.skipBack(-delta)
        } else if (!playerReleased && duration > 0L) {
            val target = (exoPlayer.currentPosition + delta).coerceIn(0L, duration)
            exoPlayer.seekTo(target)
            currentPosition = target
        }
    }
    val commitControlsSeekNow: () -> Unit = { finishSeek(true) }
    val dragSeek: (Long) -> Unit = { position ->
        if (!playerReleased && duration > 0L) {
            val previous = seekInteraction
            seekInteraction = previous.dragTo(
                position, if (isCasting) currentPosition else exoPlayer.currentPosition,
                duration, exoPlayer.playWhenReady,
            )
            if (!isCasting && !previous.browsing) exoPlayer.pause()
        }
    }
    val latestDragSeek by rememberUpdatedState(dragSeek)
    val latestFinishSeek by rememberUpdatedState(finishSeek)
    val latestQuickSeek by rememberUpdatedState(queueQuickSeek)

    val waitingForSeekPreview = previewRequested && previewFrameForTarget == null && previewAvailable
    LaunchedEffect(seekInteraction.phase, seekInteraction.lastInputMs, seekInteraction.surface, waitingForSeekPreview) {
        val pending = seekInteraction
        val remaining = pending.autoCommitDelayMs(android.os.SystemClock.elapsedRealtime(), waitingForSeekPreview)
            ?: return@LaunchedEffect
        // Give a newly delivered frame time to be seen before committing.
        delay(if (!waitingForSeekPreview && previewFrameForTarget != null) remaining.coerceAtLeast(2_000L) else remaining)
        // On a cold jump the center arrives first. Let its four neighbors finish
        // while playback is paused, instead of cancelling the second forward
        // frame every time the center's display timer expires. Remote input,
        // OK/Back and lifecycle changes still cancel this bounded wait.
        if (!waitingForSeekPreview && previewFrameForTarget != null) {
            withTimeoutOrNull(4_000L) {
                while (seekInteraction === pending &&
                    com.arflix.tv.ui.screens.player.preview.seekPreviewNeighborTargets(
                        pending.targetMs, duration,
                    ).any { seekPreviewProvider.memoryFrameAt(it) == null }) {
                    delay(100L)
                }
            }
        }
        if (seekInteraction === pending &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            finishSeek(true)
        }
    }

    LaunchedEffect(seekInteraction.phase) {
        val exiting = seekInteraction
        if (exiting.phase == SeekPhase.Exiting) {
            delay(150L)
            if (seekInteraction === exiting) seekInteraction = exiting.afterExit()
        }
    }

    // Tracks the last confirmed position from the Chromecast so we can resume
    // ExoPlayer from it after disconnecting (remoteMediaClient is null by then).
    var lastCastPositionMs by remember { mutableStateOf(0L) }
    var localPlaybackHandedOff by remember { mutableStateOf(false) }

    // When cast session starts: pause local ExoPlayer and hand the URL off to Chromecast.
    // When cast session ends: resume local ExoPlayer from the last reported cast position.
    LaunchedEffect(castState) {
        when (castState) {
            is CastManager.CastState.Casting -> {
                val url = uiState.selectedStreamUrl ?: return@LaunchedEffect
                val posMs = if (!playerReleased) exoPlayer.currentPosition else 0L
                if (!playerReleased) {
                    lastCastPositionMs = posMs
                    localPlaybackHandedOff = true
                    exoPlayer.pause()
                    iptvVodGate.closeForCast(exoPlayer)
                }
                castManager.loadMedia(
                    url = url,
                    title = uiState.title,
                    imageUrl = uiState.backdropUrl,
                    mimeType = guessCastMimeType(url),
                    positionMs = posMs
                )
            }
            is CastManager.CastState.NotConnected -> {
                // remoteMediaClient is null here — use the position tracked by the poll loop
                val resumePos = lastCastPositionMs
                if (!playerReleased && iptvVodGate.reopenAfterCast(resumePos)) {
                    // The stream effect reopens it at the cast's last position.
                } else if (!playerReleased && localPlaybackHandedOff && !exoPlayer.isPlaying) {
                    exoPlayer.seekTo(resumePos)
                    exoPlayer.play()
                }
                localPlaybackHandedOff = false
                lastCastPositionMs = 0L
            }
            else -> Unit
        }
    }

    // Poll RemoteMediaClient state at 500 ms intervals while casting so the
    // progress bar and play/pause icon reflect what the Chromecast is doing.
    LaunchedEffect(isCasting) {
        if (!isCasting) return@LaunchedEffect
        while (true) {
            val pos = castManager.getApproximatePosition()
            if (pos > 0L) lastCastPositionMs = pos
            currentPosition = pos
            val remoteDuration = castManager.getApproximateDuration()
            if (remoteDuration > 0L) duration = remoteDuration
            progress = if (duration > 0L) {
                (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            } else 0f
            isPlaying = castManager.isRemotePlaying()
            // Update Discord RPC
            val titleVal = latestUiState.title
            val subtitleVal = if (args.mediaType == MediaType.TV) {
                val epPart = if (args.seasonNumber != null && args.episodeNumber != null) "S${args.seasonNumber}E${args.episodeNumber}" else ""
                val epTitle = latestUiState.episodeTitle
                if (!epTitle.isNullOrBlank()) {
                    if (epPart.isNotEmpty()) "$epPart - $epTitle" else epTitle
                } else {
                    epPart
                }
            } else {
                ""
            }
            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.updatePlayback(
                title = titleVal ?: "ARVIO",
                subtitle = subtitleVal,
                isPlaying = isPlaying,
                progressMs = currentPosition,
                durationMs = duration,
                largeImage = latestUiState.posterUrl ?: latestUiState.logoUrl ?: ""
            )
            delay(500)
        }
    }

    LaunchedEffect(uiState.preferredAudioLanguage, uiState.secondaryAudioLanguage) {
        if (playerReleased) return@LaunchedEffect
        val trackSelector = exoPlayer.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
        if (trackSelector != null) {
            val params = trackSelector.buildUponParameters()
                .setPreferredAudioLanguages(*preferredAudioLanguageList(uiState.preferredAudioLanguage, uiState.secondaryAudioLanguage))
                .build()
            trackSelector.parameters = params
        }
    }

    // Reset the manual-pick guard whenever the playing stream changes so the
    // preferred-language auto-selection runs fresh for the new file.
    LaunchedEffect(uiState.selectedStreamUrl) {
        userPickedAudioForStream = false
    }

    // Deterministically apply the preferred audio language once tracks are known.
    // ExoPlayer's setPreferredAudioLanguage only matches on the container's language
    // tag, so Polish "Lektor"/"Dubbing" tracks that ship with a missing or non-standard
    // tag get skipped and playback falls back to the default track (often Russian on
    // multi-audio releases). We additionally match on the track label here so the user's
    // chosen language wins regardless of how the track was tagged.
    LaunchedEffect(audioTracks, uiState.preferredAudioLanguage, uiState.secondaryAudioLanguage, userPickedAudioForStream) {
        if (playerReleased || userPickedAudioForStream) return@LaunchedEffect
        if (audioTracks.size < 2) return@LaunchedEffect
        val matchIndex = pickAudioTrackByLanguage(
            audioTracks, uiState.preferredAudioLanguage, uiState.secondaryAudioLanguage, ::findPreferredAudioTrackIndex
        )
        if (matchIndex == null || matchIndex == selectedAudioIndex) return@LaunchedEffect
        audioTracks.getOrNull(matchIndex)?.let { track ->
            applyAudioTrackSelection(exoPlayer, track, audioTracks)?.let {
                selectedAudioIndex = it
            }
        }
    }

    // Frame rate matching: set ExoPlayer strategy + actual display mode switching
    val frameRateActivity = activity
    LaunchedEffect(exoPlayer, uiState.frameRateMatchingMode) {
        if (playerReleased) return@LaunchedEffect
        val seamless = uiState.frameRateMatchingMode.equals("Seamless only", ignoreCase = true)
        exoPlayer.setVideoChangeFrameRateStrategy(
            if (seamless) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        )
        if (!uiState.frameRateMatchingMode.equals("Always", ignoreCase = true)) {
            frameRateActivity?.let { com.arflix.tv.util.FrameRateUtils.restoreOriginalMode(it) }
        }
    }

    LaunchedEffect(exoPlayer, frameRateActivity, frameRateSurface, uiState.frameRateMatchingMode) {
        if (!uiState.frameRateMatchingMode.equals("Always", ignoreCase = true)) return@LaunchedEffect
        val targetActivity = frameRateActivity ?: return@LaunchedEffect
        playbackFrameRate.rate.collectLatest { fps ->
            if (!playerReleased && fps > 0f) {
                // Fire TV/HDMI mode selection owns AFR when a compatible mode exists.
                // Do not simultaneously ask SurfaceFlinger for a different display mode.
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    frameRateSurface?.takeIf { it.isValid }?.let { surface ->
                        runCatching {
                            surface.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                                android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
                        }
                    }
                }
                val modeHandled = com.arflix.tv.util.FrameRateUtils.matchFrameRateAndWait(targetActivity, fps)
                compatibility.onFrameRateRequest(fps)
                if (!modeHandled && !playerReleased && android.os.Build.VERSION.SDK_INT >= 31) {
                    frameRateSurface?.takeIf { it.isValid }?.let { surface ->
                        runCatching {
                            surface.setFrameRate(fps, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                                android.view.Surface.CHANGE_FRAME_RATE_ALWAYS)
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(frameRateSurface, uiState.frameRateMatchingMode) {
        val surface = frameRateSurface
        val wasAlways = uiState.frameRateMatchingMode.equals("Always", ignoreCase = true)
        onDispose {
            if (wasAlways && android.os.Build.VERSION.SDK_INT >= 31 && surface?.isValid == true) {
                runCatching {
                    surface.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
                }
            }
        }
    }

    // Restore original display mode when leaving the player
    DisposableEffect(frameRateActivity) {
        onDispose {
            frameRateActivity?.let { com.arflix.tv.util.FrameRateUtils.restoreOriginalMode(it) }
        }
    }

    LaunchedEffect(uiState.selectedStreamUrl, uiState.streams) {
        val currentUrl = uiState.selectedStreamUrl ?: return@LaunchedEffect
        val selected = uiState.selectedStream
        val idxByRequest = playingRequestIndex(uiState.streams, selected, currentUrl)
        val idx = if (idxByRequest >= 0) {
            idxByRequest
        } else {
            uiState.streams.indexOfFirst { candidate ->
                selected != null &&
                    candidate.addonId == selected.addonId &&
                    candidate.source == selected.source &&
                    candidate.behaviorHints?.bingeGroup == selected.behaviorHints?.bingeGroup
            }
        }
        if (idx >= 0) {
            currentStreamIndex = idx
            if (isAutoAdvancing) {
                triedStreamIndexes = triedStreamIndexes + idx
                isAutoAdvancing = false
            } else {
                triedStreamIndexes = setOf(idx)
                autoAdvanceAttempts = 0
            }
        }
    }

    var wasBilingualTapActive by remember { mutableStateOf(bilingualTapEnabledNow()) }
    LaunchedEffect(
        bilingualSettings.smartEnabled,
        uiState.smartBilingualRequest.requestedForVideo,
        uiState.selectedStreamUrl,
    ) {
        val now = bilingualTapEnabledNow()
        if (!now || uiState.selectedStreamUrl == null) {
            restartingStreamForBilingual = false
            embeddedSubtitleStore.clear()
        } else if (!wasBilingualTapActive && hasPlaybackStarted && !isCasting &&
            embeddedSubtitleStore.tracks().isEmpty() &&
            uiState.subtitles.any { it.isEmbedded && !it.isBitmap } &&
            exoPlayer.playbackState != Player.STATE_IDLE &&
            exoPlayer.currentMediaItem != null &&
            iptvVodGate.session == null
        ) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val wasPlaying = exoPlayer.isPlaying
            viewModel.translationManager.bilingualNotice.value =
                com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualNotice(
                    com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualNotice.Kind.RESTARTING_FOR_BILINGUAL
                )
            embeddedSubtitleStore.openSource(
                exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString() ?: uiState.selectedStreamUrl
            )
            exoPlayer.stop()
            exoPlayer.seekTo(pos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = wasPlaying
            restartingStreamForBilingual = exoPlayer.playbackState != Player.STATE_READY
        }
        wasBilingualTapActive = now
    }
    DisposableEffect(embeddedSubtitleStore) {
        onDispose { embeddedSubtitleStore.clear() }
    }

    // Update player when stream URL changes. Attach currently-known external subtitle tracks once,
    // then switch subtitle tracks via track overrides (no media source rebuild needed).
    LaunchedEffect(uiState.selectedStreamUrl, uiState.streamSelectionNonce, exitTransition.isExiting, iptvVodGate.reopenSignal) {
        if (playerReleased || exitTransition.isExiting) return@LaunchedEffect
        val url = uiState.selectedStreamUrl
        if (BuildConfig.DEBUG) {
        }
        if (url != null && uiState.externalPlayer && !args.isLiveStream && !externalPlayerHandled) {
            externalPlayerHandled = true
            val headers = uiState.selectedStream?.behaviorHints?.proxyHeaders?.request.orEmpty().safePlaybackHeaders()
            val title = listOfNotNull(uiState.title.takeIf { it.isNotBlank() }, uiState.episodeTitle?.takeIf { it.isNotBlank() })
                .joinToString(" · ")
            if (ExternalPlayerLauncher.launch(context, url, title, headers, args.startPositionMs ?: 0L)) {
                exoPlayer.stop()
                args.onBack()
                return@LaunchedEffect
            }
            android.widget.Toast.makeText(context, R.string.external_player_missing, android.widget.Toast.LENGTH_LONG).show()
        }
        if (url != null) {
            startupTrace.begin()
            // Track when stream was selected (before any blocking probes)
            streamSelectedTime = System.currentTimeMillis()
            val prepareStartMs = streamSelectedTime ?: System.currentTimeMillis()
            bufferingStartTime = null
            // A background or cast reopen carries on the same source, so its errors still reach the rungs.
            val iptvVodReopening = iptvVodGate.hasPendingReopen && startupUrlLock == url
            if (!iptvVodReopening) hasPlaybackStarted = false  // Reset for new stream
            startupPhase = R.string.player_phase_loading_stream
            firstVideoFrameRendered = false
            readyPlayingSinceMs = null
            playbackIssueReported = false
            rebufferRecoverAttempted = false
            longRebufferCount = 0
            ArflixApplication.trimImageMemory()

            val streamHeaders = uiState.selectedStream
                ?.behaviorHints
                ?.proxyHeaders
                ?.request
                .orEmpty()
                .safePlaybackHeaders()

            playbackFrameRate.reset()

            val isNewStartupSource = startupUrlLock != url
            if (isNewStartupSource) {
                val hadSurroundFallback = startupUrlLock?.let {
                    it in surroundFallbackUrls || it in trueHdAvoidedUrls
                } == true
                startupUrlLock = url
                startupRecoverAttempted = false
                startupHardFailureReported = false
                startupSameSourceRetryCount = 0
                startupSameSourceRefreshAttempted = false
                pendingStartupFailover = false
                pendingStartupFailoverMessage = null
                pendingStartupFailureRecorded = false
                dvStartupFallbackStage = 0
                blackVideoRecoveryStage = 0
                blackVideoReadySinceMs = null
                firstVideoFrameRendered = false
                compatibility.reset()
                val selector = exoPlayer.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
                selector?.let {
                    // Reset per-source track state, then re-apply any audio-recovery rung this
                    // exact URL already earned (the selector params are global, so a new source
                    // must clear a previous source's disabled/constrained audio).
                    val audioDisabled = audioDisabledForcedUrls.contains(url)
                    val safeAudio = safeAudioForcedUrls.contains(url)
                    it.parameters = it.buildUponParameters()
                        .apply { if (hadSurroundFallback) clearOverridesOfType(C.TRACK_TYPE_AUDIO) }
                        .setPreferredVideoMimeType(null)
                        .setExceedVideoConstraintsIfNecessary(allowVideoExceedCodecCapabilities)
                        .setExceedAudioConstraintsIfNecessary(allowAudioExceedCodecCapabilities)
                        .setExceedRendererCapabilitiesIfNecessary(allowRendererExceedCodecCapabilities)
                        .setDisabledTrackTypes(if (audioDisabled) setOf(C.TRACK_TYPE_AUDIO) else emptySet())
                        .setConstrainAudioChannelCountToDeviceCapabilities(safeAudio || audioDisabled)
                        .setTunnelingEnabled(if (safeAudio || audioDisabled) false else it.parameters.tunnelingEnabled)
                        .build()
                }
            }
            httpDataSourceFactory.setDefaultRequestProperties(baseRequestHeaders + streamHeaders)
            pieceDataSourceFactory.setDefaultRequestProperties(baseRequestHeaders + streamHeaders)
            // Credentials for the add-on's host may not follow a redirect to another one.
            val redirectsAllowed = streamHeaders.keys.none { it.equals("Authorization", ignoreCase = true) }
            redirectPins.startPlayback(enabled = redirectsAllowed)
            parallelDownload.startPlayback(redirectsAllowed)

            // Track when stream was selected
            // (Moved up before frame rate probe)

            // "Preload Subtitles" mode: hold prepare until the ViewModel finished downloading the
            // preferred-language subs to local files (or the gate times out), then side-load ALL
            // of them into the initial MediaItem. Switching between them later is a pure track
            // override — no MediaItem rebuild, no visible reload. Only local file:// copies are
            // attached: the historical "never preload all subs" revert was about ExoPlayer eagerly
            // fetching every REMOTE side-loaded config at prepare.
            // Only for sources that can't have subtitle slots; everything else starts right away
            // and shows its subtitle when it arrives. DASH can have several periods, which don't
            // merge with side-loaded tracks, and live streams have no subtitle files.
            val isHlsStream = isLikelyHlsPlaybackUrl(url, latestUiState.selectedStream)
            val urlLower = url.lowercase()
            val isDashStream = isDashPlaybackUrl(urlLower)
            val useSubtitleSlots = !args.isLiveStream && (isHlsStream || !isDashStream)
            subtitleSlots.clear()
            subtitleSlotsAttached = useSubtitleSlots
            var sidecarSubtitles = if (useSubtitleSlots) subtitleSlots.configurations() else emptyList()
            if (latestUiState.subtitlePreloadEnabled && !useSubtitleSlots) {
                if (!latestUiState.subtitlePreloadComplete) {
                    startupPhase = R.string.player_phase_loading_subtitles
                }
                val gateStartMs = System.currentTimeMillis()
                val gateReady = withTimeoutOrNull(SUBTITLE_PRELOAD_GATE_TIMEOUT_MS) {
                    snapshotFlow { latestUiState.subtitlePreloadComplete }.first { it }
                } != null
                sidecarSubtitles = buildExternalSubtitleConfigurations(
                    latestUiState.preloadedSubtitles.filter { it.url.startsWith("file:") }
                )
                playbackStartupDiag(
                    "subtitle preload gate ${if (gateReady) "ready" else "TIMEOUT"} " +
                        "waitMs=${System.currentTimeMillis() - gateStartMs} attached=${sidecarSubtitles.size}"
                )
                // Startup watchdog bills elapsed time from streamSelectedTime — don't charge the
                // gate to it, or slow subtitle addons would trigger source failover.
                streamSelectedTime = System.currentTimeMillis()
                startupRecoverAttempted = false
            }

            // Only add the selected subtitle to ExoPlayer (not all 30+).
            // Loading all external subs slows down preparation and causes non-UTF8 subs to fail.
            // (Preloaded LOCAL copies above are the exception — reading them at prepare is free.)
            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(url))
            if (isHlsStream) {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            if (sidecarSubtitles.isNotEmpty()) {
                mediaItemBuilder.setSubtitleConfigurations(sidecarSubtitles)
                // DefaultMediaSourceFactory infers DASH from an explicit MIME type, not from the
                // "/dash"/"format=dash" URL shapes the dedicated-factory routing recognizes.
                if (isDashStream && !isHlsStream) {
                    mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            val mediaItem = mediaItemBuilder.build()

            // Use protocol-specific media source for faster startup:
            // - HLS: chunkless preparation enabled (saves 1-3s)
            // - DASH/Progressive: dedicated factories for optimal handling
            val isHeavy = isLikelyHeavyStream(latestUiState.selectedStream)
            val isRemoteHttp = urlLower.startsWith("http://") || urlLower.startsWith("https://")
            val iptvPolicy = viewModel.iptvVodPolicy(iptvVodStreamFor(latestUiState.selectedStream, url))
            if (iptvVodReopening) {
                val admission = iptvVodGate.admitReopen(iptvPolicy, viewModel::iptvAccountUsage)
                if (latestUiState.selectedStreamUrl != url || playerReleased || exitTransition.isExiting) return@LaunchedEffect
                if (admission is com.arflix.tv.network.IptvAdmission.Full) {
                    iptvVodGate.takeReopen()?.let { viewModel.reportIptvReopenBusy(it.positionMs) }
                    return@LaunchedEffect
                }
                streamSelectedTime = System.currentTimeMillis()
            }
            val iptvVodSession = iptvVodGate.open(exoPlayer, iptvPolicy)
            if (iptvVodSession != null && !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                iptvVodGate.deferOpen(exoPlayer, uiState.savedPosition)
                return@LaunchedEffect
            }
            val isLocalFile = urlLower.startsWith("file:")
            val mediaSource: MediaSource = when {
                // Offline playback of a downloaded file. Must come first: the heavy/4K branch
                // below uses an OkHttp-only factory that cannot open a file:// URI, and the
                // cached branch would copy a file that is already on disk into the disk cache.
                // sidecarMediaSourceFactory is file-capable, uncached and DV-strip aware.
                isLocalFile -> sidecarMediaSourceFactory.createMediaSource(mediaItem)
                latestUiState.selectedStream?.addonId == com.arflix.tv.data.repository.YouTubeCollection.ADDON_ID ->
                    youTubeCollectionMediaSource(
                        context, audioTapExtractorsFactory, mediaItem, latestUiState.selectedStream?.youTubeAudioUrl,
                        withSubtitleSlots
                    )
                iptvVodSession != null -> iptvVodMediaSources.create(
                    iptvVodSession, baseRequestHeaders + streamHeaders, mediaItem,
                    isHlsStream, isDashStream, hasSidecars = sidecarSubtitles.isNotEmpty(),
                    panelCheckAllowed = iptvVodGate.panelCheckAllowed,
                    wrapSidecarData = withSubtitleSlots
                )
                // Sidecar subtitle configs only merge through a DefaultMediaSourceFactory; the
                // sidecar variant streams video uncached (like directProgressiveFactory) and
                // resolves HLS/DASH from the MIME hints set above.
                sidecarSubtitles.isNotEmpty() ->
                    sidecarMediaSourceFactory.apply {
                        if (vodPolicyEnabled) setLoadErrorHandlingPolicy(
                            if (isHlsStream || isDashStream) adaptiveRetry!! else progressiveRetry!!
                        )
                    }.createMediaSource(mediaItem)
                isHlsStream ->
                    hlsFactory.createMediaSource(mediaItem)
                isDashStream ->
                    dashFactory.createMediaSource(mediaItem)
                isHeavy || isRemoteHttp ->
                    // Bypass disk cache for large/debrid progressive streams to avoid I/O
                    // bottleneck. The DV variant additionally rewrites DV P7 MKUs to their
                    // HDR10 base layer (enabled-check happens inside the extractors factory).
                    (directProgressiveDvFactory ?: directProgressiveFactory).createMediaSource(mediaItem)
                else -> mediaSourceFactory.createMediaSource(mediaItem)
            }

            // Keep the old frame visible while the next source prepares. Clearing
            // media items here created a black gap before autoplay/manual sources.
            runCatching {
                exoPlayer.playWhenReady = false
            }

            val iptvVodReopen = iptvVodGate.takeReopen()?.takeIf { iptvVodReopening }
            dubbing.onSource()
            val resumePosition = iptvVodReopen?.positionMs ?: uiState.savedPosition
            placeholderCheckedSource = null
            currentSourceIsLive = args.isLiveStream
            embeddedSubtitleStore.openSource(mediaItem.localConfiguration?.uri?.toString() ?: url)
            if (resumePosition > 0L) {
                exoPlayer.setMediaSource(mediaSource, resumePosition)
            } else {
                exoPlayer.setMediaSource(mediaSource)
            }
            // Let ExoPlayer's RAM-aware LoadControl handle startup buffering.
            // No manual startup gate - trust the CDN/debrid while keeping enough safety margin.
            exoPlayer.playWhenReady = iptvVodReopen?.playWhenReady ?: true
            loadedSource = "${uiState.streamSelectionNonce}|$url"
            if (uiState.frameRateMatchingMode.equals("Always", ignoreCase = true)) {
                observedRateKey?.let(observedFrameRates::get)?.let { fps ->
                    activity?.let { com.arflix.tv.util.FrameRateUtils.applyFrameRateMode(it, fps) }
                }
            }
            startupTrace.preparing()
            exoPlayer.prepare()
            iptvVodGate.afterPrepare()
            if (iptvVodReopening && hasPlaybackStarted) iptvVodGate.reattachSubtitleWhenReady()
            startupPhase = R.string.player_phase_starting_playback
            playbackStartupDiag(
                "prepare issued setupMs=${System.currentTimeMillis() - prepareStartMs} source=${uiState.selectedStream?.addonId}/${uiState.selectedStream?.quality}/${uiState.selectedStream?.size} host=${runCatching { Uri.parse(url).host }.getOrNull().orEmpty()}"
            )

            // Prefer currently selected subtitle language (if any), otherwise keep text disabled.
            // latestUiState, not the captured uiState: the preload gate above can wait several
            // seconds, during which the auto-selection flow usually picks a subtitle.
            val subtitle = latestUiState.selectedSubtitle
            if (subtitle != null) {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setPreferredTextLanguage(subtitle.lang)
                    .setSelectUndeterminedTextLanguage(true)
                    .setIgnoredTextSelectionFlags(0)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
            } else {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }

        }
    }

    // When new external subtitles arrive after initial load, rebuild the MediaItem once.
    // Subtitle rebuild removed: we now load only the selected subtitle on-demand.
    // When user switches subtitles, the LaunchedEffect below rebuilds the MediaItem with the new sub.
    var subtitleRebuildDone by remember { mutableStateOf(false) }
    var initialSubtitleCount by remember { mutableIntStateOf(-1) }
    LaunchedEffect(uiState.subtitles.size) {
        if (playerReleased) return@LaunchedEffect
        val newCount = uiState.subtitles.size
        if (initialSubtitleCount < 0) { initialSubtitleCount = newCount; return@LaunchedEffect }
        // No longer rebuild with all subs - they're loaded individually on selection
        initialSubtitleCount = newCount
    }
    // Reset rebuild flag when stream changes
    LaunchedEffect(uiState.selectedStreamUrl) { subtitleRebuildDone = false; initialSubtitleCount = -1 }

    // When subtitle selection changes, rebuild MediaItem with just the selected subtitle.
    // This avoids loading all 30+ subtitle files and fixes non-English encoding issues.
    LaunchedEffect(uiState.selectedSubtitle, uiState.subtitleSelectionNonce, hasPlaybackStarted, iptvVodGate.reattachSubtitleSignal) {
        if (playerReleased) return@LaunchedEffect
        val subtitle = uiState.selectedSubtitle
        val url = uiState.selectedStreamUrl ?: return@LaunchedEffect

        if (subtitle == null) {
            // Disable all text tracks
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            return@LaunchedEffect
        }

        if (!hasPlaybackStarted) {
            return@LaunchedEffect
        }

        if (subtitle.isEmbedded && subtitle.groupIndex != null && subtitle.trackIndex != null) {
            // Embedded subs: apply a track override. Track lists refresh asynchronously (e.g.
            // right after a MediaItem rebuild), so retry briefly with freshly-resolved indices
            // instead of a one-shot: a stale one-shot either selected the WRONG track via the
            // preferred-language fallback (find-best-match then scored a candidate against
            // itself) or, if it just disabled text, starved the scan of reference cues.
            repeat(20) { attempt ->
                val groups = exoPlayer.currentTracks.groups
                val fresh = latestUiState.subtitles.firstOrNull {
                    it.isEmbedded && it.id == subtitle.id &&
                        it.groupIndex != null && it.trackIndex != null
                } ?: subtitle
                val gi = fresh.groupIndex
                val ti = fresh.trackIndex
                val valid = gi != null && ti != null && gi in groups.indices &&
                    groups[gi].type == C.TRACK_TYPE_TEXT &&
                    ti < groups[gi].mediaTrackGroup.length
                val params = exoPlayer.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                if (valid) {
                    params
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        // Clear the preferred-language fallback: with an explicit override it's
                        // redundant, and if the override turns invalid it silently selects a
                        // DIFFERENT track.
                        .setPreferredTextLanguage(null)
                        .setOverrideForType(
                            androidx.media3.common.TrackSelectionOverride(
                                groups[gi!!].mediaTrackGroup,
                                ti!!
                            )
                        )
                    exoPlayer.trackSelectionParameters = params.build()
                    return@LaunchedEffect
                }
                // Not ready yet: showing the wrong track is worse than showing nothing.
                params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                exoPlayer.trackSelectionParameters = params.build()
                delay(500)
            }
            return@LaunchedEffect
        }

        // External subtitle side-loaded at startup ("Preload Subtitles"): switching is just a
        // track override — no MediaItem rebuild, no visible reload. This also catches the
        // find-best-match winner: its localized file:// copy keeps the same provider|id-based
        // track id as the attached remote entry (subtitleTrackId never hashes an id-carrying
        // sub's URL).
        if (latestUiState.subtitlePreloadEnabled) {
            // Match on the base id AFTER our prefix — colon-safe (addon ids may contain colons) and
            // it strips ExoPlayer's leading "periodIndex:". Exact (not contains) so a base id can't
            // mis-match its own "…#ofs" offset variant.
            val targetTrackId = subtitleTrackId(subtitle)
            repeat(2) { attempt ->
                val groups = exoPlayer.currentTracks.groups
                for (gi in groups.indices) {
                    val group = groups[gi]
                    if (group.type != C.TRACK_TYPE_TEXT) continue
                    for (ti in 0 until group.length) {
                        val fid = group.getTrackFormat(ti).id?.trim().orEmpty()
                        val matches = fid.isNotBlank() &&
                            fid.substringAfter(ADDON_SUB_ID_PREFIX) == targetTrackId
                        if (matches) {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                // Explicit override — the preferred-language fallback would
                                // silently select a DIFFERENT same-language attached track.
                                .setPreferredTextLanguage(null)
                                .setOverrideForType(
                                    androidx.media3.common.TrackSelectionOverride(
                                        group.mediaTrackGroup,
                                        ti
                                    )
                                )
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .build()
                            return@LaunchedEffect
                        }
                    }
                }
                // Track list can lag right after playback starts — one short retry before
                // falling back to the rebuild path below.
                if (attempt == 0) delay(400)
            }
        }

        // Put it in a free subtitle slot: the video plays on and the text appears once its file
        // is read.
        if (subtitleSlotsAttached && subtitle.url.isNotBlank()) {
            // The downloaded copy has its text encoding fixed; wait for it while it is on its way.
            fun localCopy() = latestUiState.preloadedSubtitles.firstOrNull {
                it.url.startsWith("file:") && it.provider == subtitle.provider && it.id == subtitle.id
            }
            val served = when {
                subtitle.url.startsWith("file:") || !latestUiState.subtitlePreloadEnabled -> subtitle
                else -> withTimeoutOrNull(SUBTITLE_COPY_WAIT_MS) {
                    snapshotFlow { localCopy() ?: subtitle.takeIf { latestUiState.subtitlePreloadComplete } }
                        .first { it != null }
                } ?: subtitle
            }
            val config = buildExternalSubtitleConfigurations(listOf(served)).firstOrNull()
            // The track list can lag right after playback starts.
            repeat(10) {
                val slotGroups = exoPlayer.currentTracks.groups.filter { group ->
                    group.type == C.TRACK_TYPE_TEXT && group.length > 0 &&
                        SubtitleSlots.isSlotTrack(group.getTrackFormat(0).id)
                }
                if (slotGroups.isNotEmpty() && config != null) {
                    val slot = subtitleSlots.assign(config.uri, config.mimeType.orEmpty())
                    val group = slotGroups.firstOrNull { slot != null && slot.isTrack(it.getTrackFormat(0).id) }
                    if (group != null) {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setPreferredTextLanguage(null)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .build()
                        return@LaunchedEffect
                    }
                    // No slot left, or a format without slots (TTML): rebuild below.
                    subtitleSlotsAttached = false
                    return@repeat
                }
                if (subtitleSlotsAttached) delay(300)
            }
        }

        // External subtitle: rebuild MediaItem with just this one subtitle
        if (subtitle.url.isNotBlank() && exoPlayer.playbackState != Player.STATE_IDLE) {
            subtitleSlotsAttached = false
            val currentPosition = exoPlayer.currentPosition
            val wasPlaying = exoPlayer.isPlaying
            // In preload mode keep the local preloaded tracks attached across the rebuild —
            // otherwise the first non-attached pick would strip them and every later switch
            // back would rebuild again.
            val attachSubs = if (latestUiState.subtitlePreloadEnabled) {
                latestUiState.preloadedSubtitles.filter { it.url.startsWith("file:") } + subtitle
            } else {
                listOf(subtitle)
            }
            val subtitleConfigs = buildExternalSubtitleConfigurations(attachSubs)
            val mediaItemBuilder = MediaItem.Builder()
                .setUri(Uri.parse(url))
                .setSubtitleConfigurations(subtitleConfigs)
            if (isLikelyHlsPlaybackUrl(url, latestUiState.selectedStream)) {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            val mediaItem = mediaItemBuilder.build()
            embeddedSubtitleStore.openSource(mediaItem.localConfiguration?.uri?.toString() ?: url)
            if (iptvVodGate.session != null) {
                val urlLower = url.lowercase()
                iptvVodGate.rebuildForSubtitle(exoPlayer) { iptvVodSession ->
                    exoPlayer.setMediaSource(
                        iptvVodMediaSources.create(
                            iptvVodSession,
                            baseRequestHeaders + latestUiState.selectedStream?.behaviorHints?.proxyHeaders?.request.orEmpty().safePlaybackHeaders(),
                            // DefaultMediaSourceFactory infers DASH from an explicit MIME type, not from the URL.
                            if (isDashPlaybackUrl(urlLower)) mediaItem.buildUpon().setMimeType(MimeTypes.APPLICATION_MPD).build() else mediaItem,
                            isLikelyHlsPlaybackUrl(url, latestUiState.selectedStream), isDashPlaybackUrl(urlLower), hasSidecars = true,
                            panelCheckAllowed = iptvVodGate.panelCheckAllowed
                        ),
                        currentPosition
                    )
                    exoPlayer.prepare()
                }
            } else {
                exoPlayer.setMediaItem(mediaItem, currentPosition)
                exoPlayer.prepare()
            }
            if (wasPlaying) exoPlayer.play()

            // Enable the subtitle track after rebuild
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setPreferredTextLanguage(subtitle.lang)
                .setSelectUndeterminedTextLanguage(true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()

            // With several same-language tracks attached (preload mode), the language preference
            // above can land on the wrong one — pin the exact track once the rebuilt track list
            // resolves. Language preference stays as the fallback if the config never loads.
            if (subtitleConfigs.size > 1) {
                val targetTrackId = subtitleTrackId(subtitle)
                repeat(10) {
                    delay(500)
                    val groups = exoPlayer.currentTracks.groups
                    for (gi in groups.indices) {
                        val group = groups[gi]
                        if (group.type != C.TRACK_TYPE_TEXT) continue
                        for (ti in 0 until group.length) {
                            val fid = group.getTrackFormat(ti).id?.trim().orEmpty()
                            val matches = fid.isNotBlank() &&
                                fid.substringAfter(ADDON_SUB_ID_PREFIX) == targetTrackId
                            if (matches) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setPreferredTextLanguage(null)
                                    .setOverrideForType(
                                        androidx.media3.common.TrackSelectionOverride(
                                            group.mediaTrackGroup,
                                            ti
                                        )
                                    )
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .build()
                                return@LaunchedEffect
                            }
                        }
                    }
                }
            }
        }
    }

    // Re-apply embedded subtitle selection when track list updates (e.g., after onTracksChanged)
    LaunchedEffect(uiState.subtitles) {
        if (playerReleased) return@LaunchedEffect
        val subtitle = uiState.selectedSubtitle ?: return@LaunchedEffect
        if (!subtitle.isEmbedded) return@LaunchedEffect

        // Find the resolved version with groupIndex/trackIndex from ExoPlayer.
        // Fall back to lang+label match because generated IDs (embedded_N_i) change when
        // ExoPlayer reassigns group indices after a MediaItem rebuild.
        val resolved = uiState.subtitles.firstOrNull {
            it.id == subtitle.id && it.groupIndex != null && it.trackIndex != null
        } ?: uiState.subtitles.firstOrNull {
            it.isEmbedded && it.lang == subtitle.lang && it.label == subtitle.label &&
                it.groupIndex != null && it.trackIndex != null
        } ?: return@LaunchedEffect

        val groups = exoPlayer.currentTracks.groups
        if (resolved.groupIndex != null && resolved.trackIndex != null &&
            resolved.groupIndex in groups.indices &&
            groups[resolved.groupIndex].type == C.TRACK_TYPE_TEXT
        ) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setOverrideForType(
                    androidx.media3.common.TrackSelectionOverride(
                        groups[resolved.groupIndex].mediaTrackGroup,
                        resolved.trackIndex
                    )
                )
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }
    }

    // Auto-hide controls and return focus to container
    LaunchedEffect(showControls, isPlaying, isCasting, seekInteraction.phase) {
        if (showControls && isPlaying && !isCasting && !seekInteraction.browsing && !showSubtitleMenu && !showSourceMenu && !showSubtitleSettings) {
            delay(5000)
            showControls = false
            // Return focus to container so it can receive key events
            delay(100)
            try {
                containerFocusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    // Sync in-player subtitle delay with the renderer factory (microseconds = ms * 1000)
    LaunchedEffect(subtitleSyncOffsetMs) {
        aiRenderersFactory.syncOffsetUs.set(subtitleSyncOffsetMs * 1000L)
    }
    // Every subtitle track has its own timing, so a manual delay tuned for one track is not
    // carried over to another (e.g. an addon subtitle -> the embedded one). A retimed copy of the
    // same track keeps the delay, and turning subtitles off and back on to the same track too.
    val subtitleDelayKey = subtitleDelayTrackKey(uiState.selectedSubtitle)
    var lastSubtitleDelayKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(subtitleDelayKey) {
        if (subtitleDelayKey != null) {
            val previous = lastSubtitleDelayKey
            if (previous != null && previous != subtitleDelayKey && subtitleSyncOffsetMs != 0L) {
                subtitleSyncOffsetMs = 0L
            }
            lastSubtitleDelayKey = subtitleDelayKey
        }
    }

    // When cast starts: keep controls permanently visible.
    LaunchedEffect(isCasting) {
        if (isCasting) showControls = true
    }

    // Request focus on play button when controls are shown.
    // hasPlaybackStarted is also a key because the controls are inside
    // AnimatedVisibility(visible = hasPlaybackStarted && showControls),
    // so the play button isn't in composition until playback begins.
    val canFocusPlaybackControls by rememberUpdatedState(
        showControls && hasPlaybackStarted && !showSubtitleMenu && !showSourceMenu && !showSubtitleSettings && uiState.error == null
    )
    LaunchedEffect(showControls, hasPlaybackStarted) {
        if (!canFocusPlaybackControls) return@LaunchedEffect
        // Allow attachment, but do not restart this request when a menu closes:
        // that menu owns restoration to the button that opened it.
        repeat(3) {
            androidx.compose.runtime.withFrameNanos { }
            if (!canFocusPlaybackControls) return@LaunchedEffect
            if (runCatching { playButtonFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    // Auto-hide skip overlay and reset - use lastSkipTime as key to restart on each skip
    LaunchedEffect(lastSkipTime, seekInteraction.phase) {
        if (seekInteraction.phase == SeekPhase.QuickSkip && lastSkipTime > 0) {
            delay(QUICK_SEEK_DISMISS_DELAY_MS)
            closeQuickSeekOverlay(true)
        }
    }

    // Auto-hide volume indicator
    LaunchedEffect(aspectIndicatorTrigger) {
        if (aspectIndicatorTrigger > 0) {
            showAspectIndicator = true
            kotlinx.coroutines.delay(1200)
            showAspectIndicator = false
        }
    }
    LaunchedEffect(showVolumeIndicator) {
        if (showVolumeIndicator) {
            kotlinx.coroutines.delay(1500)
            showVolumeIndicator = false
        }
    }

    // Volume helpers
    fun adjustVolume(direction: Int) {
        val newVolume = (currentVolume + direction).coerceIn(0, maxVolume)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume, 0)
        currentVolume = newVolume
        isMuted = newVolume == 0
        showVolumeIndicator = true
    }

    fun toggleMute() {
        if (isMuted) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBeforeMute, 0)
            currentVolume = volumeBeforeMute
            isMuted = false
        } else {
            volumeBeforeMute = currentVolume
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            currentVolume = 0
            isMuted = true
        }
        showVolumeIndicator = true
    }

    fun selectSourceManually(stream: StreamSource): Boolean {
        if (isAddonNoticeRow(stream)) {
            android.widget.Toast.makeText(
                context,
                listOf(stream.source, stream.description).filterNot { it.isNullOrBlank() }.joinToString(": "),
                android.widget.Toast.LENGTH_LONG
            ).show()
            return false
        }
        if (isExternalLinkRow(stream)) {
            if (!ExternalAppLauncher.open(context, externalLinksOf(stream))) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.source_no_app_for_link, stream.source),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            return false
        }
        // Both touch and TV keep the title's saved position when leaving an unverified/stand-in clip.
        val resumePosition = exoPlayer.currentPosition.takeIf { playingCheckedRealSource() }
        userSelectedSourceManually = true
        playbackIssueReported = false
        startupRecoverAttempted = false
        startupHardFailureReported = false
        startupSameSourceRetryCount = 0
        startupSameSourceRefreshAttempted = false
        startupUrlLock = null
        pendingStartupFailover = false
        pendingStartupFailoverMessage = null
        pendingStartupFailureRecorded = false
        rebufferRecoverAttempted = false
        longRebufferCount = 0
        viewModel.selectStream(stream, resumePosition)
        return true
    }

    if (showCastChooser) {
        PlayerCastChooser(
            args, castManager, arvioTvs,
            canCast = { castAvailable && !streamNeedsHeaders && castManager.isCastableUrl(uiState.selectedStreamUrl) },
            player = exoPlayer,
            onDismiss = { showCastChooser = false },
        )
    }
    val remotePlayback = {
        remotePlayback(
            args, uiState, audioTracks, selectedAudioIndex,
            isLive = args.isLiveStream || (currentSourceIsLive && !matchedIptvVodPlayback()), isPlaying = isPlaying,
            isLoading = !isCasting && !isPlaying &&
                exoPlayer.isHeldUp(seekInteraction, hasPlaybackStarted, asksUser = uiState.error != null || showSourceMenu ||
                    // Nothing follows a live stream, or the clip of a source that is not ready when ARVIO looks for no other.
                    exoPlayer.playbackState == Player.STATE_ENDED && !uiState.isLoading && (args.isLiveStream ||
                        placeholderHandledSource == selectedSourceKey() && placeholderAwaitingSources == null)),
            positionMs = currentPosition, durationMs = playbackTrackingDurationMs(duration, currentSourceIsLive, matchedIptvVodPlayback()), speed = currentPlaybackSpeed, subtitleDelayMs = subtitleSyncOffsetMs,
            hasNext = nextEpisodeIdentity != null, hasPrevious = previousEpisodeIdentity != null,
        )
    }
    com.arflix.tv.remote.RemotePlayerEffect(
        playback = remotePlayback,
        onCommand = { command ->
            when (command) {
                is com.arflix.tv.remote.RemoteCommand.Seek ->
                    if (isCasting) castManager.seekTo(command.positionMs)
                    else if (!playerReleased && duration > 0L) {
                        if (seekInteraction.browsing) finishSeek(false)
                        exoPlayer.seekTo(command.positionMs.coerceAtMost(duration))
                        currentPosition = command.positionMs.coerceAtMost(duration)
                    }
                is com.arflix.tv.remote.RemoteCommand.Audio -> remotePlayback()?.audio?.chosen(command.index, command.label)?.let { index ->
                    playerDubbing.stop(byUser = true)
                    userPickedAudioForStream = true
                    applyAudioTrackSelection(exoPlayer, audioTracks[index], audioTracks)?.let { selectedAudioIndex = it }
                }
                is com.arflix.tv.remote.RemoteCommand.Subtitle ->
                    if (command.index < 0) viewModel.disableSubtitles()
                    else remotePlayback()?.subtitles?.chosen(command.index, command.label)?.let { viewModel.selectSubtitle(uiState.subtitles[it]) }
                is com.arflix.tv.remote.RemoteCommand.SubtitleDelay -> subtitleSyncOffsetMs = command.delayMs
                is com.arflix.tv.remote.RemoteCommand.Speed -> {
                    currentPlaybackSpeed = command.speed
                    exoPlayer.setPlaybackSpeed(command.speed)
                    playerEngine.setPlaybackSpeed(command.speed)
                }
                is com.arflix.tv.remote.RemoteCommand.Source ->
                    remotePlayback()?.sources?.chosen(command.index, command.label)?.let { selectSourceManually(remoteSources(uiState)[it]) }
                else -> Unit
            }
        },
    )

    // Update progress periodically
    LaunchedEffect(exoPlayer, isCasting) {
        while (!playerReleasedAtomic.get()) {
            if (playerReleasedAtomic.get()) break
            if (isCasting) { delay(500); continue }
            currentPosition = runCatching { exoPlayer.currentPosition }.getOrDefault(currentPosition)
            val rawDuration = exoPlayer.duration
            duration = if (rawDuration > 0L && rawDuration != C.TIME_UNSET) rawDuration else 0L
            currentSourceIsLive = exoPlayer.isCurrentMediaItemLive
            progress = if (duration > 0L) {
                (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            isPlaying = exoPlayer.isPlaying
            isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady

            // Update Discord RPC
            val titleVal = latestUiState.title
            val subtitleVal = if (args.mediaType == MediaType.TV) {
                val epPart = if (args.seasonNumber != null && args.episodeNumber != null) "S${args.seasonNumber}E${args.episodeNumber}" else ""
                val epTitle = latestUiState.episodeTitle
                if (!epTitle.isNullOrBlank()) {
                    if (epPart.isNotEmpty()) "$epPart - $epTitle" else epTitle
                } else {
                    epPart
                }
            } else {
                ""
            }
            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.updatePlayback(
                title = titleVal ?: "ARVIO",
                subtitle = subtitleVal,
                isPlaying = isPlaying,
                progressMs = currentPosition,
                durationMs = duration,
                largeImage = latestUiState.posterUrl ?: latestUiState.logoUrl ?: ""
            )
            val loopNowMs = System.currentTimeMillis()
            val readyAndPlaying = exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying
            if (readyAndPlaying) {
                if (readyPlayingSinceMs == null) {
                    readyPlayingSinceMs = loopNowMs
                }
            } else {
                readyPlayingSinceMs = null
            }

            // An addon's stand-in video ("downloading", "not cached yet") plays like the real file.
            // Recheck as duration/title metadata arrives; READY alone does not mean it is known.
            // ENDED counts too: resuming past a stand-in clip can jump straight to its end.
            val checkedSource = selectedSourceKey()
            if (checkedSource != null &&
                checkedSource == loadedSource &&
                (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_ENDED)
            ) {
                placeholderCheckedSource = checkedSource
                val videoStatus = playbackVideoStatus()
                if ("$checkedSource|$videoStatus" != placeholderLoggedCheck) {
                    placeholderLoggedCheck = "$checkedSource|$videoStatus"
                    sourceFailoverLog(
                        "placeholder check ${latestUiState.selectedStream.failoverSummary()} status=$videoStatus " +
                            "durationMs=$duration expectedDurationMs=${latestUiState.expectedDurationMs} " +
                            "metadataPending=${latestUiState.isLoadingPlaybackMetadata} " +
                            "manual=$userSelectedSourceManually fallbackAllowed=$allowStartupSourceFallback"
                    )
                }
                if (videoStatus == PlaybackVideoStatus.PLACEHOLDER &&
                    checkedSource != placeholderHandledSource
                ) {
                    placeholderHandledSource = checkedSource
                    playbackRequestIdentity(latestUiState.selectedStream, latestUiState.selectedStreamUrl)?.let {
                        placeholderRequests = placeholderRequests + it
                    }
                    if (!userSelectedSourceManually &&
                        allowStartupSourceFallback &&
                        tryAdvanceToNextStream(reason = context.getString(R.string.player_fail_source_not_ready))
                    ) {
                        streamSelectedTime = System.currentTimeMillis()
                        startupRecoverAttempted = false
                        continue
                    }
                    // A source picked on the details screen starts before the player has the
                    // other sources; switch once they arrive (see the effect on placeholderAwaitingSources).
                    if (!userSelectedSourceManually && allowStartupSourceFallback && latestUiState.sourceSearchActive) {
                        placeholderAwaitingSources = checkedSource
                    }
                    // Picked by hand, or nothing left to switch to: the clip itself says what is
                    // going on (often "downloading"), so it keeps playing with the reason on top.
                    viewModel.onSelectedStreamPlaybackFailure(reportError = false)
                    android.widget.Toast.makeText(
                        context, R.string.player_toast_placeholder_video, android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }

            if (playingCheckedRealSource()) {
                viewModel.onPlaybackPosition(currentPosition, if (currentSourceIsLive) 0L else duration)
            }
            if (hasPlaybackStarted && playingCheckedRealSource() && confirmedSource != checkedSource) {
                confirmedSource = checkedSource
                viewModel.onSelectedSourceConfirmed()
            }

            // Buffering watchdog - detect long buffering but do not force a source error popup.
            if (isBuffering && hasPlaybackStarted && exoPlayer.playWhenReady && !seekInteraction.browsing) {
                if (bufferingStartTime == null) {
                    bufferingStartTime = loopNowMs
                } else {
                    val bufferingDuration = loopNowMs - (bufferingStartTime ?: 0L)
                    if (bufferingDuration > bufferingTimeoutMs) {
                        bufferingStartTime = null
                        longRebufferCount += 1
                        viewModel.onLongRebufferDetected()
                        if (allowMidPlaybackSourceFallback &&
                            !userSelectedSourceManually &&
                            longRebufferCount >= 1 &&
                            tryAdvanceToNextStream(
                                reason = context.getString(R.string.player_fail_buffering_slow)
                            )
                        ) {
                            continue
                        }
                        if (!rebufferRecoverAttempted) {
                            rebufferRecoverAttempted = true
                            // Avoid hard re-prepare loops that can worsen long-form buffering.
                            // Nudge playback state only; let load control continue buffering.
                            exoPlayer.playWhenReady = true
                        }
                    }
                }
            } else {
                bufferingStartTime = null
                if (exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY) {
                    longRebufferCount = 0
                }
            }

            // Initial startup watchdog: while first frame has not really started, enforce bounded startup.
            val startupPending = uiState.selectedStreamUrl != null && !hasPlaybackStarted &&
                !iptvVodGate.isClosedForBackground && !iptvVodGate.hasPendingReopen
            if (startupPending) {
                val selectedAt = streamSelectedTime ?: System.currentTimeMillis()
                val startupBufferDuration = loopNowMs - selectedAt
                val isHeavyStartupSource = isLikelyHeavyStream(uiState.selectedStream)
                if (!startupRecoverAttempted && startupBufferDuration > initialBufferingTimeoutMs) {
                    startupRecoverAttempted = true
                    playbackStartupDiag(
                        "startup timeout elapsedMs=$startupBufferDuration state=${exoPlayer.playbackState} " +
                            "isPlaying=${exoPlayer.isPlaying} heavy=$isHeavyStartupSource manual=$userSelectedSourceManually"
                    )
                    if (!isHeavyStartupSource) {
                        exoPlayer.playWhenReady = true
                    }
                }
                val hardTimeoutMs = (initialBufferingTimeoutMs + if (isHeavyStartupSource) 12_000L else 8_000L)
                    .coerceAtMost(45_000L)
                if (!startupHardFailureReported && startupBufferDuration > hardTimeoutMs) {
                    playbackStartupDiag(
                        "hard startup timeout elapsedMs=$startupBufferDuration hardTimeoutMs=$hardTimeoutMs " +
                            "state=${exoPlayer.playbackState} failovers=$autoAdvanceAttempts"
                    )
                    // Distinguish the two failure shapes: still BUFFERING = the stream is too slow
                    // to load (uncached/slow host); READY without a frame = the device couldn't
                    // decode the video (codec/resolution). The user sees which it is.
                    val startupReason = if (exoPlayer.playbackState == Player.STATE_READY) {
                        context.getString(R.string.player_fail_device_cannot_play)
                    } else {
                        context.getString(R.string.player_fail_source_too_slow)
                    }
                    if (allowStartupSourceFallback &&
                        !userSelectedSourceManually &&
                        tryAdvanceToNextStream(reason = startupReason)
                    ) {
                        // Restart the startup clock immediately: the real reset happens only after
                        // the next stream resolves (async). Without this, the loop re-evaluates the
                        // stale clock on the very next iteration and fires a failover burst that
                        // burns through the entire source list in milliseconds.
                        streamSelectedTime = System.currentTimeMillis()
                        startupRecoverAttempted = false
                        continue
                    }
                    startupHardFailureReported = true
                    playbackIssueReported = true
                    viewModel.onSelectedStreamPlaybackFailure()
                    viewModel.reportPlaybackError(
                        if (autoAdvanceAttempts > 0 || startupSameSourceRetryCount > 0) {
                            PlayerMessage.Res(R.string.player_fail_no_start_after_retries)
                        } else {
                            PlayerMessage.Res(R.string.player_fail_no_start_in_time)
                        }
                    )
                }
            }

            // Black-screen recovery:
            // Some TV/device/container combinations can enter READY and advance the clock
            // before any video frame is actually rendered. Do not treat that as started.
            val hasVideoTrack = exoPlayer.currentTracks.groups.any { group ->
                group.type == C.TRACK_TYPE_VIDEO && group.length > 0
            }
            val blackVideoState =
                uiState.selectedStreamUrl != null &&
                    exoPlayer.playbackState == Player.STATE_READY &&
                    exoPlayer.playWhenReady &&
                    hasVideoTrack &&
                    !firstVideoFrameRendered
            if (blackVideoState) {
                if (blackVideoReadySinceMs == null) {
                    blackVideoReadySinceMs = loopNowMs
                } else {
                    val stuckMs = loopNowMs - (blackVideoReadySinceMs ?: 0L)
                    val thresholdMs = when (blackVideoRecoveryStage) {
                        0 -> 4_500L
                        1 -> 7_000L
                        else -> 9_000L
                    }
                    if (stuckMs >= thresholdMs && blackVideoRecoveryStage < 2) {
                        val selector = exoPlayer.trackSelector as? androidx.media3.exoplayer.trackselection.DefaultTrackSelector
                        val preferredMime = if (blackVideoRecoveryStage == 0) {
                            MimeTypes.VIDEO_H265
                        } else {
                            MimeTypes.VIDEO_H264
                        }
                        selector?.let {
                            it.parameters = it.buildUponParameters()
                                .setPreferredVideoMimeType(preferredMime)
                                .setExceedRendererCapabilitiesIfNecessary(allowRendererExceedCodecCapabilities)
                                .setExceedVideoConstraintsIfNecessary(allowVideoExceedCodecCapabilities)
                                .build()
                        }
                        val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val keepPlaying = exoPlayer.playWhenReady
                        playbackStartupDiag(
                            "black video recovery stage=$blackVideoRecoveryStage preferred=$preferredMime " +
                                "size=${exoPlayer.videoSize.width}x${exoPlayer.videoSize.height}"
                        )
                        exoPlayer.seekTo(resumeAt)
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = keepPlaying
                        blackVideoRecoveryStage += 1
                        blackVideoReadySinceMs = loopNowMs
                    } else if (stuckMs >= thresholdMs && blackVideoRecoveryStage >= 2 && !startupHardFailureReported) {
                        playbackStartupDiag(
                            "black video failure no_first_frame elapsedMs=$stuckMs " +
                                "state=${exoPlayer.playbackState} failovers=$autoAdvanceAttempts"
                        )
                        // Last resort before abandoning the source: if this looks like Dolby
                        // Vision and the strip pipeline exists but wasn't active for this URL
                        // (policy said the device handles DV natively, or the toggle is off),
                        // force-strip THIS url and re-prepare once before giving up on it.
                        val currentUrl = latestUiState.selectedStreamUrl.orEmpty()
                        if (dvStripExtractorsFactory != null &&
                            currentUrl.isNotBlank() &&
                            !dvStripEnabledNow() &&
                            isLikelyDolbyVisionStream(latestUiState.selectedStream) &&
                            dvForcedStripUrls.add(currentUrl)
                        ) {
                            android.util.Log.i("DvCompat", "black-video exhausted — forcing DV strip for this source")
                            val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val keepPlaying = exoPlayer.playWhenReady
                            exoPlayer.stop()
                            exoPlayer.seekTo(resumeAt)
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = keepPlaying
                            blackVideoRecoveryStage = 0
                            blackVideoReadySinceMs = null
                            continue
                        }
                        if (allowStartupSourceFallback &&
                            !userSelectedSourceManually &&
                            tryAdvanceToNextStream(
                                reason = context.getString(R.string.player_fail_no_video_decode)
                            )
                        ) {
                            continue
                        }
                        startupHardFailureReported = true
                        playbackIssueReported = true
                        viewModel.onSelectedStreamPlaybackFailure()
                        viewModel.reportPlaybackError(
                            PlayerMessage.Res(R.string.player_fail_render_failed)
                        )
                    }
                }
            } else {
                blackVideoReadySinceMs = null
            }

            // Mark playback as started only after a real first frame for video sources.
            // Audio-only streams can still start from READY/isPlaying.
            if (!hasPlaybackStarted &&
                readyAndPlaying &&
                (!hasVideoTrack || firstVideoFrameRendered)
            ) {
                markPlaybackStarted(
                    if (hasVideoTrack) "ready_playing_after_first_frame" else "ready_playing_audio_only"
                )
            }

            // Checked before any progress is saved: a live stream's window looks like a duration.
            if (exoPlayer.isCurrentMediaItemLive) viewModel.onLivePlaybackDetected()

            // Someone watching without touching the remote is not idle.
            if (exoPlayer.isPlaying) viewModel.idleReturnCoordinator.markActive()

            if (!leftForIdle && canReportPlaybackProgress(currentPosition, duration, matchedIptvVodPlayback()) && playingCheckedRealSource()) {
                val currentSecond = (currentPosition / 1000L).coerceAtLeast(0L)
                val shouldReport = shouldReportPlaybackProgress(
                    lastProgressReportSecond, currentSecond, lastProgressReportPlaying, exoPlayer.isPlaying
                )
                if (shouldReport) {
                    lastProgressReportSecond = currentSecond
                    lastProgressReportPlaying = exoPlayer.isPlaying
                    val trackingDuration = playbackTrackingDurationMs(duration, currentSourceIsLive, matchedIptvVodPlayback())
                    val progressPercent = if (trackingDuration > 0L) (currentPosition.toFloat() / trackingDuration.toFloat() * 100).toInt() else 0
                    viewModel.saveProgress(
                        currentPosition,
                        trackingDuration,
                        progressPercent,
                        isPlaying = exoPlayer.isPlaying,
                        playbackState = exoPlayer.playbackState
                    )
                }

            }

            val tickDelayMs = when {
                !hasPlaybackStarted -> 150L
                uiState.activeSkipInterval != null && !uiState.skipIntervalDismissed -> 200L
                else -> 500L
            }
            delay(tickDelayMs)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            playerReleasedAtomic.set(true)
            playerReleased = true
            if (viewModel.idleReturnCoordinator.shouldDiscardPlayer || viewModel.idleReturnCoordinator.isIdle()) {
                viewModel.discardProgressForIdle()
            }
            // Leaving after an idle period saves nothing: the position is the one left here
            // before going idle, and stamping it now would bury newer progress made elsewhere.
            if (!nextEpisodeTransitionInProgress && !leftForIdle && playingCheckedRealSource()) {
                runCatching {
                    if (exoPlayer.isCurrentMediaItemLive) viewModel.onLivePlaybackDetected()
                    val safeDuration = playbackTrackingDurationMs(
                        exoPlayer.duration, exoPlayer.isCurrentMediaItemLive, matchedIptvVodPlayback()
                    )
                    val safeProgressPercent = if (safeDuration > 0L) {
                        ((exoPlayer.currentPosition.toDouble() / safeDuration.toDouble()) * 100.0)
                            .toInt()
                            .coerceIn(0, 100)
                    } else {
                        0
                    }
                    viewModel.saveProgress(
                        exoPlayer.currentPosition,
                        safeDuration,
                        safeProgressPercent,
                        isPlaying = false,
                        playbackState = exoPlayer.playbackState,
                        closing = true
                    )
                }
            }
            runCatching { exoPlayer.release() }
            iptvVodGate.close()
            // Restore the system stream volume if the player left it at zero.
            // setStreamVolume(STREAM_MUSIC, 0) silences HDMI ARC, optical, and
            // Bluetooth receivers globally — not just this app — so we must undo
            // it when leaving the player, regardless of whether the user muted
            // intentionally or accidentally scrolled the volume down.
            if (isMuted || currentVolume == 0) {
                val restoreLevel = volumeBeforeMute.coerceAtLeast(1)
                runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restoreLevel, 0) }
            }
        }
    }

    // Volume boost via system LoudnessEnhancer attached to the ExoPlayer audio session.
    // Re-attached whenever the audio session id changes (new stream / source switch) or
    // the user changes the boost in Settings (though in practice that requires reopening
    // the player since Settings changes don't propagate mid-session yet). 0 dB = no
    // effect created, no CPU cost. Issue #88.
    DisposableEffect(uiState.volumeBoostDb, uiState.audioNormalization, exoPlayer.audioSessionId) {
        val sessionId = exoPlayer.audioSessionId
        val targetGainMb = if (uiState.audioNormalization) {
            maxOf(uiState.volumeBoostDb * 100, 500)
        } else {
            uiState.volumeBoostDb * 100
        }
        val enhancer: android.media.audiofx.AudioEffect? =
            if (uiState.audioNormalization && sessionId != C.AUDIO_SESSION_ID_UNSET) {
                // Leveling compresses loud peaks and lifts quiet dialogue (night audio).
                com.arflix.tv.util.NightAudio.attach(sessionId, uiState.volumeBoostDb)
            } else if (targetGainMb > 0 && sessionId != C.AUDIO_SESSION_ID_UNSET) {
                try {
                    android.media.audiofx.LoudnessEnhancer(sessionId).apply {
                        setTargetGain(targetGainMb)
                        enabled = true
                    }
                } catch (e: Throwable) {
                    android.util.Log.w("PlayerScreen", "LoudnessEnhancer unavailable on this device: ${e.message}")
                    null
                }
            } else {
                null
            }
        onDispose {
            runCatching {
                enhancer?.enabled = false
                enhancer?.release()
            }
        }
    }

    // Close menus and pause playback when an error occurs so the error overlay is prominent and idle
    LaunchedEffect(uiState.error) {
        if (uiState.error == PlayerMessage.Res(R.string.stream_no_sources_match) &&
            (uiState.streams.isNotEmpty() || uiState.addonNotices.any { it.opensOtherApp })) {
            showSourceMenu = true
            showControls = true
            viewModel.acknowledgeAutoplayNoMatch()
            return@LaunchedEffect
        }
        if (uiState.error != null) {
            showSourceMenu = false
            showSubtitleMenu = false
            showSubtitleSettings = false
            showNextEpisodePrompt = false
            runCatching {
                exoPlayer.pause()
                playerEngine.pause()
            }
        }
    }

    // Request focus on the container when not showing controls
    LaunchedEffect(showControls, showSubtitleMenu, showSourceMenu, showNextEpisodePrompt, uiState.error) {
        if (!showControls && !showSubtitleMenu && !showSourceMenu && !showNextEpisodePrompt && uiState.error == null) {
            delay(100)
            try {
                containerFocusRequester.requestFocus()
            } catch (_: Exception) {}
        }
        if (uiState.error != null) {
            delay(100)
            try {
                containerFocusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    BackHandler(enabled = showSubtitleMenu) {
        showSubtitleMenu = false
        showControls = true
        coroutineScope.launch {
            delay(120)
            runCatching { subtitleButtonFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = showSourceMenu) {
        if (uiState.selectedStreamUrl.isNullOrBlank()) {
            onExitPlayer()
            return@BackHandler
        }
        showSourceMenu = false
        showControls = true
        coroutineScope.launch {
            delay(120)
            runCatching { sourceButtonFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = showSubtitleSettings) {
        showSubtitleSettings = false
        showControls = true
        coroutineScope.launch {
            delay(120)
            runCatching { subtitleSettingsBtnFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = showNextEpisodePrompt) {
        cancelNextEpisodePrompt()
    }

    BackHandler(enabled = uiState.error != null) {
        onExitPlayer()
    }

    BackHandler(
        enabled = !showSubtitleMenu && !showSourceMenu && !showNextEpisodePrompt && !showSubtitleSettings && uiState.error == null
    ) {
        if (showSkipOverlay) {
            closeQuickSeekOverlay(false)
        } else if (seekInteraction.browsing) {
            finishSeek(false)
        } else if (showControls && !deviceType.isTouchDevice()) {
            showControls = false
        } else {
            onExitPlayer()
        }
    }

    val playerDeviceType = LocalDeviceType.current
    val isTouchDevice = playerDeviceType.isTouchDevice()
    // TV: subtitles make room for the seek bar and buttons while those are on screen.
    val tvControlsOnScreen = !isTouchDevice && hasPlaybackStarted && showControls && !showSubtitleMenu &&
        !showSourceMenu && !showSubtitleSettings && !isInPipMode
    val shownSubtitleVerticalPct = subtitleVerticalPctAbove(tvControlsOnScreen, subtitleVerticalPct)
    val isTablet = playerDeviceType == com.arflix.tv.util.DeviceType.TABLET
    val isPhone = playerDeviceType == com.arflix.tv.util.DeviceType.PHONE
    // Read subtitle appearance prefs
    val subtitleSizePref = uiState.subtitleSize
    val subtitleColorPref = uiState.subtitleColor
    val subtitleStylePref = uiState.subtitleStyle
    val subtitleOutlinePref = uiState.subtitleOutlineColor
    val subtitleFontPref = uiState.subtitleFont
    val subtitleStylizedPref = uiState.subtitleStylized
    val subtitleOffsetPref = uiState.subtitleOffset
    val aspectModeLabel = com.arflix.tv.ui.screens.player.mobile.aspectModeDisplayLabel(currentAspectRatioMode.label)
    val cycleAspectRatio: () -> Unit = {
        currentAspectRatioMode = when (currentAspectRatioMode) {
            AspectRatioMode.AUTO -> AspectRatioMode.FIT
            AspectRatioMode.FIT -> AspectRatioMode.STRETCH
            AspectRatioMode.STRETCH -> AspectRatioMode.CROP
            AspectRatioMode.CROP -> AspectRatioMode.AUTO
        }
        aspectIndicatorTrigger++
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(containerFocusRequester)
            .focusable()
            .onPreviewKeyEvent { exitTransition.isExiting }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (event.nativeKeyEvent.repeatCount > 0 &&
                        event.key in listOf(Key.Enter, Key.DirectionCenter, Key.MediaPlayPause)) return@onKeyEvent true
                    // Fire TV / Bluetooth media remote keys. These must be handled at the
                    // top of the key handler so they work regardless of which overlay
                    // (error, menus, post-episode prompt) is currently visible. Previously
                    // only Key.MediaPlayPause was handled, and only when the subtitle menu
                    // was open \u2014 useless for the common case of watching with a Fire TV
                    // stick remote that has dedicated FF/RW/Play buttons. Issue #68 (part).
                    when (event.key) {
                        Key.MediaPlayPause -> {
                            if (seekInteraction.browsing) finishSeek(true)
                            else exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                            showControls = true
                            return@onKeyEvent true
                        }
                        Key.MediaPlay -> {
                            if (seekInteraction.browsing) finishSeek(true)
                            exoPlayer.playOrReload(iptvVodGate.session == null)
                            showControls = true
                            return@onKeyEvent true
                        }
                        Key.MediaPause -> {
                            if (seekInteraction.browsing) finishSeek(false)
                            exoPlayer.pause()
                            showControls = true
                            return@onKeyEvent true
                        }
                        Key.MediaStop -> {
                            onExitPlayer()
                            return@onKeyEvent true
                        }
                        Key.MediaRewind -> {
                            showControls = false
                            queueQuickSeek(-10_000L)
                            return@onKeyEvent true
                        }
                        Key.MediaFastForward -> {
                            showControls = false
                            queueQuickSeek(10_000L)
                            return@onKeyEvent true
                        }
                        Key.MediaNext -> {
                            // Jump to next episode if this is a TV series and we have a
                            // current episode. No-op for movies (there is no next).
                            if (args.mediaType == MediaType.TV && nextEpisodeIdentity != null) {
                                val selected = uiState.selectedStream
                                val next = nextEpisodeIdentity ?: return@onKeyEvent true
                                playNextEpisode(
                                    next,
                                    selected?.addonId?.takeIf { it.isNotBlank() },
                                    selected?.source?.takeIf { it.isNotBlank() },
                                    selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                                )
                                return@onKeyEvent true
                            }
                        }
                        Key.MediaPrevious -> {
                            // Jump to previous episode for TV series. Movies: no-op.
                            if (args.mediaType == MediaType.TV && previousEpisodeIdentity != null) {
                                val selected = uiState.selectedStream
                                val previous = previousEpisodeIdentity ?: return@onKeyEvent true
                                args.onPlayNext(
                                    previous,
                                    selected?.addonId?.takeIf { it.isNotBlank() },
                                    selected?.source?.takeIf { it.isNotBlank() },
                                    selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                                )
                                return@onKeyEvent true
                            }
                        }
                        else -> Unit // fall through to normal handling
                    }

                    if (showNextEpisodePrompt) {
                        return@onKeyEvent when (event.key) {
                            Key.DirectionLeft -> {
                                nextEpisodePromptButton = 0
                                true
                            }
                            Key.DirectionRight -> {
                                nextEpisodePromptButton = 1
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (nextEpisodePromptButton == 0) {
                                    playPendingNextEpisode()
                                } else {
                                    cancelNextEpisodePrompt()
                                }
                                true
                            }
                            Key.Back, Key.Escape -> {
                                cancelNextEpisodePrompt()
                                true
                            }
                            else -> true
                        }
                    }

                    if ((event.key == Key.Back || event.key == Key.Escape) &&
                        !showSubtitleMenu && !showSourceMenu && !showNextEpisodePrompt && !showSubtitleSettings && uiState.error == null
                    ) {
                        if (showSkipOverlay) {
                            closeQuickSeekOverlay(false)
                        } else if (seekInteraction.browsing) {
                            finishSeek(false)
                        } else if (showControls && !deviceType.isTouchDevice()) {
                            showControls = false
                        } else {
                            onExitPlayer()
                        }
                        return@onKeyEvent true
                    }

                    // Handle error modal
                    if (uiState.error != null) {
                        return@onKeyEvent when (event.key) {
                            Key.DirectionLeft -> {
                                if (errorModalFocusIndex > 0) errorModalFocusIndex--
                                true
                            }
                            Key.DirectionRight -> {
                                if (errorModalFocusIndex < errorActions.lastIndex) errorModalFocusIndex++
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                errorActions.getOrNull(errorModalFocusIndex)?.let(::runErrorAction)
                                true
                            }
                            Key.Back, Key.Escape -> {
                                onExitPlayer()
                                true
                            }
                            else -> false
                        }
                    }

                    // Handle subtitle settings panel
                    if (showSubtitleSettings) {
                        return@onKeyEvent when (event.key) {
                            Key.DirectionUp -> {
                                subtitleSettingsRow = (subtitleSettingsRow - 1).coerceAtLeast(0)
                                true
                            }
                            Key.DirectionDown -> {
                                subtitleSettingsRow = (subtitleSettingsRow + 1).coerceAtMost(3)
                                true
                            }
                            Key.DirectionLeft -> {
                                when (subtitleSettingsRow) {
                                    0 -> subtitleSyncOffsetMs = (subtitleSyncOffsetMs - SUBTITLE_OFFSET_STEP_MS).coerceAtLeast(-MAX_SUBTITLE_OFFSET_MS)
                                    1 -> updateSubtitleSize(subtitleSizePct - 10)
                                    2 -> updateSubtitleVertical(subtitleVerticalPct - 1)
                                    3 -> stepBilingualSetting(-1)
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                when (subtitleSettingsRow) {
                                    0 -> subtitleSyncOffsetMs = (subtitleSyncOffsetMs + SUBTITLE_OFFSET_STEP_MS).coerceAtMost(MAX_SUBTITLE_OFFSET_MS)
                                    1 -> updateSubtitleSize(subtitleSizePct + 10)
                                    2 -> updateSubtitleVertical(subtitleVerticalPct + 1)
                                    3 -> stepBilingualSetting(1)
                                }
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (subtitleSettingsRow == 3) {
                                    showSubtitleSettings = false
                                    showBilingualSettingsDialog = true
                                }
                                true
                            }
                            Key.Back, Key.Escape -> {
                                showSubtitleSettings = false
                                showControls = true
                                coroutineScope.launch {
                                    delay(120)
                                    runCatching { subtitleSettingsBtnFocusRequester.requestFocus() }
                                }
                                true
                            }
                            else -> true
                        }
                    }

                    // Handle subtitle/audio menu — two-panel layout: lang panel | track panel | audio tab
                    if (showSubtitleMenu) {
                        return@onKeyEvent when (event.key) {
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            if (event.key == Key.MediaPause) {
                                exoPlayer.pause()
                            } else if (event.key == Key.MediaPlay) {
                                exoPlayer.playOrReload(iptvVodGate.session == null)
                            } else {
                                exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                            }
                            showControls = true
                            true
                        }
                        Key.Back, Key.Escape -> {
                                showSubtitleMenu = false
                                showControls = true
                                coroutineScope.launch {
                                    delay(150)
                                    try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                                }
                                true
                            }
                            Key.DirectionUp -> {
                                when {
                                    subtitleMenuTab == 1 -> { if (subtitleMenuIndex > 0) subtitleMenuIndex-- }
                                    subtitlePanelFocus == 0 -> { if (subtitleLangIndex > 0) subtitleLangIndex-- }
                                    else -> { if (subtitleTrackIndex > 0) subtitleTrackIndex-- }
                                }
                                true
                            }
                            Key.DirectionDown -> {
                                when {
                                    subtitleMenuTab == 1 -> {
                                        val rows = audioTracks.size + (dubbingMenu?.rows?.size ?: 0)
                                        if (subtitleMenuIndex < rows - 1) subtitleMenuIndex++
                                    }
                                    subtitlePanelFocus == 0 -> {
                                        if (subtitleLangIndex < subtitleGroups.size) subtitleLangIndex++
                                    }
                                    else -> {
                                        val group = subtitleGroups.getOrNull(subtitleLangIndex - 1)
                                        val headerCount = group?.first?.let { groupName ->
                                            tvSubtitleGroupHeadersFor(
                                                groupName = groupName,
                                                uiState = latestUiState,
                                                isAudioSyncAvailable = isAudioSyncAvailable,
                                            ).headerCount
                                        } ?: 0
                                        val trackCount = (group?.second?.size ?: 0) + headerCount
                                        if (subtitleTrackIndex < trackCount - 1) subtitleTrackIndex++
                                    }
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                when {
                                    subtitleMenuTab == 1 -> {
                                        subtitleMenuTab = 0
                                        subtitlePanelFocus = 0
                                    }
                                    subtitlePanelFocus == 1 -> {
                                        subtitlePanelFocus = 0
                                    }
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                when {
                                    subtitleMenuTab == 0 && subtitlePanelFocus == 1 -> {
                                        subtitleMenuTab = 1
                                        subtitleMenuIndex = 0
                                    }
                                    subtitleMenuTab == 0 && subtitleLangIndex > 0 -> {
                                        subtitlePanelFocus = 1
                                        subtitleTrackIndex = enterTvSubtitleTrackIndex(
                                            group = subtitleGroups.getOrNull(subtitleLangIndex - 1),
                                            uiState = latestUiState,
                                            isAudioSyncAvailable = isAudioSyncAvailable,
                                        )
                                    }
                                    subtitleMenuTab == 0 && subtitleLangIndex == 0 -> {
                                        subtitleMenuTab = 1
                                        subtitleMenuIndex = 0
                                    }
                                }
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (subtitleMenuTab == 1) {
                                    dubbingMenu?.choose(subtitleMenuIndex - audioTracks.size)
                                    audioTracks.getOrNull(subtitleMenuIndex)?.let { track ->
                                        playerDubbing.stop(byUser = true)
                                        userPickedAudioForStream = true
                                        applyAudioTrackSelection(exoPlayer, track, audioTracks)?.let {
                                            selectedAudioIndex = it
                                        }
                                    }
                                    showSubtitleMenu = false
                                    showControls = true
                                    coroutineScope.launch {
                                        delay(150)
                                        try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                                    }
                                } else if (subtitlePanelFocus == 0) {
                                    if (subtitleLangIndex == 0) {
                                        viewModel.disableSubtitles()
                                        showSubtitleMenu = false
                                        showControls = true
                                        coroutineScope.launch {
                                            delay(150)
                                            try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                                        }
                                    } else {
                                        // Enter track panel for the selected language
                                        subtitlePanelFocus = 1
                                        subtitleTrackIndex = enterTvSubtitleTrackIndex(
                                            group = subtitleGroups.getOrNull(subtitleLangIndex - 1),
                                            uiState = latestUiState,
                                            isAudioSyncAvailable = isAudioSyncAvailable,
                                        )
                                    }
                                } else {
                                    val group = subtitleGroups.getOrNull(subtitleLangIndex - 1)
                                    val headers = group?.first?.let { groupName ->
                                        tvSubtitleGroupHeadersFor(
                                            groupName = groupName,
                                            uiState = latestUiState,
                                            isAudioSyncAvailable = isAudioSyncAvailable,
                                        )
                                    } ?: TvSubtitleGroupHeaders(
                                        matchGroup = false,
                                        syncAudioGroup = false,
                                        aiGroup = false,
                                    )
                                    // Target-language / selected-track headers: Find Best Match,
                                    // Sync to Audio, AI Translate, then the tracks.
                                    val realIdx = subtitleTrackIndex - headers.headerCount
                                    if (headers.matchGroup && subtitleTrackIndex == 0) {
                                        viewModel.runFindBestMatch()
                                    } else if (headers.syncAudioGroup && subtitleTrackIndex == headers.syncAudioHeaderIdx) {
                                        if (viewModel.uiState.value.isSubtitleAudioSyncRequested) {
                                            viewModel.stopSubtitleAudioSync()
                                        } else {
                                            viewModel.syncCurrentSubtitleToAudio()
                                        }
                                    } else if (headers.aiGroup && subtitleTrackIndex == headers.aiHeaderIdx) {
                                        if (!latestUiState.isAiTranslating) viewModel.activateAiTranslation()
                                    } else {
                                        group?.second?.getOrNull(realIdx)?.second
                                            ?.let { viewModel.selectSubtitle(it) }
                                    }
                                    showSubtitleMenu = false
                                    showControls = true
                                    coroutineScope.launch {
                                        delay(150)
                                        try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                                    }
                                }
                                true
                            }
                            else -> false
                        }
                    }

                    // Handle source menu
                    if (showSourceMenu) {
                        if (event.key == Key.Back || event.key == Key.Escape) {
                            if (uiState.selectedStreamUrl.isNullOrBlank()) {
                                onExitPlayer()
                                return@onKeyEvent true
                            }
                            showSourceMenu = false
                            showControls = true
                            coroutineScope.launch {
                                delay(150)
                                runCatching { sourceButtonFocusRequester.requestFocus() }
                            }
                            return@onKeyEvent true
                        }
                    }

                    when (event.key) {
                        Key.Back, Key.Escape -> {
                            onExitPlayer()
                            true
                        }
                        Key.DirectionLeft -> {
                            if (!showControls) {
                                queueQuickSeek(
                                    -acceleratedSeekPreviewStepMs(event.nativeKeyEvent.repeatCount)
                                )
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionRight -> {
                            if (!showControls) {
                                queueQuickSeek(
                                    acceleratedSeekPreviewStepMs(event.nativeKeyEvent.repeatCount)
                                )
                                true
                            } else {
                                false
                            }
                        }
                        Key.VolumeUp -> {
                            adjustVolume(1)
                            true
                        }
                        Key.VolumeDown -> {
                            adjustVolume(-1)
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> {
                            val skipVisible = uiState.activeSkipInterval != null && !uiState.skipIntervalDismissed
                            // When hidden, prefer focusing the skip button (if present) instead of showing controls.
                            if (!showControls) {
                                if (showSkipOverlay) closeQuickSeekOverlay(false)
                                if (skipVisible && event.key == Key.DirectionUp) {
                                    coroutineScope.launch {
                                        delay(40)
                                        runCatching { skipIntroFocusRequester.requestFocus() }
                                    }
                                } else {
                                    showControls = true
                                }
                                true
                            } else {
                                // Let focused buttons handle navigation
                                false
                            }
                        }
                        Key.Enter, Key.DirectionCenter -> {
                            if (!showControls && showSkipOverlay) {
                                closeQuickSeekOverlay(true)
                                return@onKeyEvent true
                            }
                            // Always toggle play/pause on Enter/Select.
                            // Controls overlay buttons have their own onKeyEvent handlers
                            // that will intercept Enter before this point if they have focus.
                            exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                            if (!showControls) showControls = true
                            true
                        }
                        Key.Spacebar -> {
                            if (seekInteraction.browsing) finishSeek(true)
                            else exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                            showControls = true
                            true
                        }
                        // Any other key shows controls
                        else -> {
                            if (!showControls) {
                                showControls = true
                                true
                            } else {
                                false
                            }
                        }
                    }
                } else false
            }
    ) {
        if (isCasting) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }
        // Keep PlayerView mounted as soon as we have a stream URL.
        // A real video surface must exist during startup, otherwise some streams never transition out of buffering.
        if (uiState.selectedStreamUrl != null && !isCasting) {
            AndroidView(
                factory = { ctx ->
                    FullViewportSubtitlePlayerView(ctx).apply {
                        keepScreenOn = true
                        player = exoPlayer
                        useController = false
                        setKeepContentOnPlayerReset(true)
                        resizeMode = playerResizeMode
                        (videoSurfaceView as? SurfaceView)?.holder?.addCallback(
                            object : android.view.SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                                    frameRateSurface = holder.surface
                                }
                                override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
                                    frameRateSurface = holder.surface
                                }
                                override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                                    frameRateSurface = null
                                }
                            }
                        )

                        // Enable subtitle view with styling based on user preference
                        subtitleView?.apply {
                            applySubtitleAppearance(
                                context = ctx,
                                sizePreference = subtitleSizePref,
                                sizePercent = subtitleSizePct,
                                verticalPercent = shownSubtitleVerticalPct,
                                colorPreference = subtitleColorPref,
                                stylePreference = subtitleStylePref,
                                fontPreference = subtitleFontPref,
                                preserveEmbeddedStyles = subtitleStylizedPref,
                                inPictureInPicture = isInPipMode,
                                outlineColorPreference = subtitleOutlinePref,
                            )
                        }
                    }
                },
                update = { playerView ->
                    playerView.keepScreenOn = true
                    playerView.player = exoPlayer
                    playerView.resizeMode = playerResizeMode
                    playerView.setUseVideoFrameForSubtitles(useVideoFrameSubtitleViewport)
                    playerView.subtitleView?.apply {
                        applySubtitleAppearance(
                            context = playerView.context,
                            sizePreference = subtitleSizePref,
                            sizePercent = subtitleSizePct,
                            verticalPercent = shownSubtitleVerticalPct,
                            colorPreference = subtitleColorPref,
                            stylePreference = subtitleStylePref,
                            fontPreference = subtitleFontPref,
                            preserveEmbeddedStyles = subtitleStylizedPref,
                            inPictureInPicture = isInPipMode,
                            outlineColorPreference = subtitleOutlinePref,
                        )
                        // "Find best match" without AI showing selects the built-in reference
                        // track under the hood to read its timing — hide its raw (e.g. English)
                        // cues while the scan runs. Display-only: the scan's cue collection
                        // listens on the player, not this view. With AI translating, the
                        // on-screen text is the translation, so nothing is hidden — and while an
                        // optimistic pick is still showing, the visible track is the user's own
                        // subtitle, so there is nothing to hide either. The in-player reference
                        // clears provisionalMatch when it takes the track, which is what re-enables
                        // hiding for the rest of the scan.
                        visibility = if (uiState.smartBilingualActive ||
                            (uiState.isFindingBestMatch && !uiState.isAiTranslating &&
                                uiState.provisionalMatch == null)
                        ) {
                            android.view.View.INVISIBLE
                        } else {
                            android.view.View.VISIBLE
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Bilingual subtitles: the smart bilingual layer draws the two lines above the video.
            // Fed by the same single text track; ordinary subtitle tracks (including standalone AI)
            // are drawn by the PlayerView's SubtitleView above.
            com.arflix.tv.ui.screens.player.subtitles.bilingual.SmartBilingualController(
                viewModel = viewModel,
                uiState = uiState,
                store = embeddedSubtitleStore,
                audioLanguage = { exoPlayer.audioFormat?.language },
                restartingStream = restartingStreamForBilingual,
            )
            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSubtitleOverlay(
                manager = viewModel.translationManager,
                aiActive = uiState.smartBilingualActive,
                hidden = false,
                isInPictureInPicture = isInPipMode,
                modifier = Modifier.fillMaxSize(),
                // Player-local values make the TV +/- controls visible before the DataStore write
                // completes; the same numbers are what ordinary subtitles use.
                legacyAppearance = com.arflix.tv.ui.screens.player.subtitles.bilingual.LegacySubtitleAppearance(
                    size = subtitleSizePref,
                    sizePercent = subtitleSizePct,
                    color = subtitleColorPref,
                    position = subtitleOffsetPref,
                    verticalPercent = shownSubtitleVerticalPct,
                    style = subtitleStylePref,
                    font = subtitleFontPref,
                    stylized = subtitleStylizedPref,
                    outlineColor = subtitleOutlinePref,
                ),
            )
        }

        PlayerLoadingOverlay(
            uiState = uiState,
            hasPlaybackStarted = hasPlaybackStarted,
            isTouchDevice = isTouchDevice,
            isInPipMode = isInPipMode,
            showSourceMenu = showSourceMenu,
            onExitPlayer = onExitPlayer,
            startupPhase = startupPhase,
            switchNotice = switchNotice,
            swarmLabel = torrentPeerStats?.label()
        )

        // Buffering indicator - only show after playback has started (mid-stream buffering)
        // Initial buffering is handled by the main loading screen above
        if (isBuffering && hasPlaybackStarted && uiState.selectedStreamUrl != null && !isTouchDevice) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                PulsingLogo(logoUrl = uiState.logoUrl, title = uiState.title)
                torrentPeerStats?.let { stats ->
                    Text(
                        text = stats.label(),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 16.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 72.dp)
                    )
                }
            }
        }

        // Skip intro/recap overlay — only after playback has started to avoid showing
        // on the loading screen (background art + pulsing logo).
        if (hasPlaybackStarted && !isTouchDevice && !seekInteraction.browsing) {
            val activeSkip = uiState.activeSkipInterval
            SkipIntroButton(
                interval = activeSkip,
                dismissed = uiState.skipIntervalDismissed,
                controlsVisible = showControls,
                onSkip = {
                    val end = activeSkip?.endMs ?: return@SkipIntroButton
                    exoPlayer.seekTo((end + 500L).coerceAtLeast(0L))
                    viewModel.dismissSkipInterval()
                },
                focusRequester = skipIntroFocusRequester,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .zIndex(5f) // Ensure it's above the controls overlay scrim.
                    .padding(end = if (isTouchDevice) 24.dp else 48.dp, bottom = if (showControls) 90.dp else 32.dp)
            )
        }

        // AI Translating badge — shown in top-right while subtitle translation is in progress
        val isTranslatingLive by viewModel.isTranslatingLive.collectAsStateWithLifecycle()
        AnimatedVisibility(
            visible = hasPlaybackStarted && uiState.isAiTranslating && isTranslatingLive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 16.dp)
                .zIndex(6f)
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .background(
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color(0xFF7EC8A0),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = stringResource(R.string.player_ai_translating),
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f)
                )
            }
        }

        // (AI-hearing on-screen overlay removed — the hearing still runs under the hood to power
        // "Find Best Match", but its transcription is no longer displayed.)

        // "Find Best Match" indicator — one generic message for the whole run, not a running
        // commentary on its internal stages (those live in logcat via matchStep). When the scan
        // hands over to sync by hearing, the same pill stays up and says so until the audio has
        // confirmed the timing (it can take a minute, and nothing else shows it is still working).
        if (hasPlaybackStarted && (uiState.isFindingBestMatch || uiState.isHearingSync)) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 16.dp, start = 24.dp)
                    .background(
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .zIndex(6f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = androidx.compose.ui.graphics.Color(0xFF7EC8F0)
                )
                Text(
                    text = stringResource(
                        if (uiState.isFindingBestMatch) R.string.player_subtitle_searching_match
                        else R.string.player_subtitle_hearing_sync
                    ),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f)
                )
            }
        }

        // AI translation API error toast
        uiState.aiErrorToast?.let { msg ->
            Toast(
                message = msg.localizedText(),
                type = ToastType.ERROR,
                isVisible = true,
                durationMs = 5000,
                onDismiss = { viewModel.dismissAiErrorToast() }
            )
        }

        // "Find best match" outcome — same top-center pill and spot as the scanning indicator
        // above (a bottom toast would sit on the subtitles and interrupt watching).
        // Held until the video has actually started: a remembered match is applied as soon as the
        // subtitles load — usually behind the loading screen — and its 4s ran out unseen. A tester
        // (Sept 2026) never saw "Remembered: …" and spent a round of debugging on a stale match
        // replaying silently. The remembered toast then stays 6s: it is the only sign that no scan
        // ran, and the cue to tap Find Best Match when the replayed subtitle is wrong.
        uiState.matchToast?.takeIf { hasPlaybackStarted }?.let { msg ->
            val remembered = (msg as? PlayerMessage.Res)?.resourceId.let {
                it == R.string.player_match_remembered || it == R.string.player_match_remembered_offset
            }
            LaunchedEffect(msg) {
                delay(if (remembered) 6000 else 4000)
                viewModel.dismissMatchToast()
            }
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    // Slide below the scanning pill on the rare frames both are visible
                    // (e.g. a remembered-match toast fired before the scan state cleared).
                    .padding(top = if (hasPlaybackStarted && (uiState.isFindingBestMatch || uiState.isHearingSync)) 60.dp else 16.dp)
                    .background(
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .zIndex(6f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = msg.localizedText(),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f)
                )
            }
        }

        // ARVIO Mobile Player Overlay (Phone & Tablet Touch Devices)
        if (isTouchDevice && !isInPipMode) {
            ArvioMobilePlayer(
                uiState = uiState,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                hasPlaybackStarted = hasPlaybackStarted,
                currentPositionMs = currentPosition,
                durationMs = duration,
                bufferedPositionMs = exoPlayer.bufferedPosition,
                audioTracks = audioTracks,
                selectedAudioIndex = selectedAudioIndex,
                currentPlaybackSpeed = currentPlaybackSpeed,
                aspectModeLabel = aspectModeLabel,
                isCasting = isCasting,
                showCastButton = showCastButton,
                showPipButton = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                seekPreviewFrame = displayPreviewFrame,
                onScrubPreviewPosition = { position ->
                    if (position != null) dragSeek(position) else finishSeek(false)
                },
                onTogglePlayPause = {
                    if (isCasting) {
                        if (castManager.isRemotePlaying()) castManager.pause() else castManager.play()
                    } else {
                        playerEngine.togglePlayPause()
                        isPlaying = exoPlayer.isPlaying
                        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady
                    }
                },
                onSeekTo = { targetMs ->
                    if (seekInteraction.browsing) {
                        dragSeek(targetMs)
                        finishSeek(true)
                    } else if (isCasting) {
                        castManager.seekTo(targetMs)
                    } else if (!playerReleased) {
                        playerEngine.seekTo(targetMs)
                    }
                },
                onRewind10 = { skipWithoutPreview(-10_000L) },
                onForward10 = { skipWithoutPreview(10_000L) },
                onCycleAspectRatio = cycleAspectRatio,
                onSelectAspectRatio = { mode ->
                    currentAspectRatioMode = AspectRatioMode.fromLabel(mode)
                },
                onSelectEpisode = { ep ->
                    val selected = uiState.selectedStream
                    playNextEpisode(
                        ep.identity,
                        selected?.addonId?.takeIf { it.isNotBlank() },
                        selected?.source?.takeIf { it.isNotBlank() },
                        selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                    )
                },
                onSelectSource = { stream ->
                    selectSourceManually(stream)
                },
                dubbing = dubbingMenu,
                onSelectAudioTrack = { track ->
                    playerDubbing.stop(byUser = true)
                    userPickedAudioForStream = true
                    applyAudioTrackSelection(exoPlayer, track, audioTracks)?.let {
                        selectedAudioIndex = it
                    }
                },
                onSelectSubtitleTrack = { sub ->
                    if (sub == null) {
                        viewModel.disableSubtitles()
                    } else {
                        viewModel.selectSubtitle(sub)
                    }
                },
                onSelectPlaybackSpeed = { speed ->
                    currentPlaybackSpeed = speed
                    exoPlayer.setPlaybackSpeed(speed)
                    playerEngine.setPlaybackSpeed(speed)
                },
                onSkipIntro = {
                    val end = uiState.activeSkipInterval?.endMs
                    if (end != null) {
                        playerEngine.seekTo((end + 500L).coerceAtLeast(0L))
                        viewModel.dismissSkipInterval()
                    } else {
                        playerEngine.seekTo((currentPosition + 85_000L).coerceAtMost(duration))
                    }
                },
                onSkipOutro = {
                    val end = uiState.activeSkipInterval?.endMs
                    if (end != null) {
                        playerEngine.seekTo((end + 500L).coerceAtLeast(0L))
                        viewModel.dismissSkipInterval()
                    } else {
                        val next = nextEpisodeIdentity ?: return@ArvioMobilePlayer
                        val selected = uiState.selectedStream
                        playNextEpisode(
                            next,
                            selected?.addonId?.takeIf { it.isNotBlank() },
                            selected?.source?.takeIf { it.isNotBlank() },
                            selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                        )
                    }
                },
                canPlayNextEpisode = nextEpisodeIdentity != null &&
                    nextEpisodeAirDateResolution == NextEpisodeAirDateResolution.Allowed,
                onDismissNextEpisode = {
                    nextEpisodePromptGate.dismiss(nextEpisodeAirDateSource)
                },
                onPlayNextEpisode = {
                    if (nextEpisodeAirDateResolution != NextEpisodeAirDateResolution.Allowed) return@ArvioMobilePlayer
                    val next = nextEpisodeIdentity ?: return@ArvioMobilePlayer
                    val selected = uiState.selectedStream
                    playNextEpisode(
                        next,
                        selected?.addonId?.takeIf { it.isNotBlank() },
                        selected?.source?.takeIf { it.isNotBlank() },
                        selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                    )
                },
                onEnterPip = enterPipMode,
                onOpenCastChooser = {
                    if (isCasting) {
                        castManager.disconnect()
                    } else {
                        showCastChooser = true
                    }
                },
                onRetryPlayback = {
                    viewModel.retryPlayback()
                },
                onReloadStreams = {
                    viewModel.reloadStreams()
                },
                onOpenAddons = args.onOpenAddonSettings,
                onUpdateAutoplay = { enabled ->
                    viewModel.setAutoPlayNext(enabled)
                },
                onUpdateAutoSkipIntro = { enabled ->
                    viewModel.setAutoSkipIntro(enabled)
                },
                onUpdateAutoSkipOutro = { enabled ->
                    viewModel.setAutoSkipOutro(enabled)
                },
                onUpdateAudioDelay = { delayMs ->
                    aiRenderersFactory.audioDelayUs.set(delayMs * 1000L)
                    playerEngine.setAudioDelayMs(delayMs)
                    viewModel.setAudioDelayMs(delayMs)
                },
                onUpdateVolumeNormalization = { enabled ->
                    viewModel.setAudioNormalization(enabled)
                },
                onVolumeBoostChange = { db ->
                    viewModel.setVolumeBoostDb(db)
                },
                onToggleLiveAudioTranslation = {
                    viewModel.toggleLiveAudioTranslation()
                },
                onFindBestMatch = {
                    viewModel.runFindBestMatch()
                },
                onSyncSubtitleToAudio = {
                    if (viewModel.uiState.value.isSubtitleAudioSyncRequested) {
                        viewModel.stopSubtitleAudioSync()
                    } else {
                        viewModel.syncCurrentSubtitleToAudio()
                    }
                },
                onActivateAiTranslation = {
                    viewModel.activateAiTranslation()
                },
                subtitleDelayMs = subtitleSyncOffsetMs,
                onUpdateSubtitleDelay = { delayMs ->
                    subtitleSyncOffsetMs = delayMs
                },
                subtitleSizePct = subtitleSizePct,
                onUpdateSubtitleSize = updateSubtitleSize,
                subtitleVerticalPct = subtitleVerticalPct,
                hasActiveSubtitleCues = hasActiveSubtitleCues || (uiState.smartBilingualActive && bilingualFrame != null),
                onUpdateSubtitleVerticalPosition = updateSubtitleVertical,
                onUpdateSubtitlePreload = { enabled ->
                    viewModel.setSubtitlePreloadEnabled(enabled)
                },
                onUpdateFilterSubtitlesByLanguage = { enabled ->
                    viewModel.setFilterSubtitlesByLanguage(enabled)
                },
                onUpdateSubtitleRemoveHearingImpaired = { enabled ->
                    viewModel.setSubtitleRemoveHearingImpaired(enabled)
                },
                onUpdateSubtitleColor = { colorHex ->
                    viewModel.setSubtitleColorPref(when (colorHex.lowercase()) {
                        "#ffe066" -> "Yellow"
                        "#66d9ff" -> "Cyan"
                        "#ff6666" -> "Red"
                        else -> "White"
                    })
                },
                onUpdateSubtitlePosition = { pos ->
                    viewModel.setSubtitleOffsetPref(if (pos == "top") "High" else "Bottom")
                },
                onUpdateSubtitleStyle = { style ->
                    viewModel.setSubtitleStylePref(style)
                },
                onUpdateSubtitleFont = { font ->
                    viewModel.setSubtitleFontPref(font)
                },
                onUpdateSubtitleStylized = { stylized ->
                    viewModel.setSubtitleStylizedPref(stylized)
                },
                onBack = onExitPlayer
            )
        }

        if (!isInPipMode) {
            // Post-episode "Up Next" prompt (issue #86). Shown when a TV episode ends and
            // autoPlayNext is enabled. 10-second countdown auto-advances, or the user can
            // hit Enter to continue immediately or Back/Escape/Close to stop and return to
            // the show overview. Placed after StreamSelector so it renders above the player
            // but below any error/source overlays that might appear simultaneously.
            NextEpisodeOverlay(
                isVisible = showNextEpisodePrompt,
                showTitle = uiState.title,
                // We only know the current episode's title at this point; fetching the next
                // episode's metadata would require an extra TMDB round-trip during playback.
                // Fall back to a generic "Episode N" label — the show title, S/E number, and
                // backdrop image still give users enough context to decide Continue/Cancel.
                episodeTitle = stringResource(R.string.episode, pendingNextIdentity?.displayEpisode ?: 0),
                seasonNumber = pendingNextIdentity?.displaySeason ?: 0,
                episodeNumber = pendingNextIdentity?.displayEpisode ?: 0,
                episodeImage = uiState.backdropUrl,
                countdownSeconds = 10,
                focusedButtonOverride = nextEpisodePromptButton,
                onFocusedButtonChange = { nextEpisodePromptButton = it },
                onPlayNext = playPendingNextEpisode,
                onCancel = cancelNextEpisodePrompt
            )

        }

        if (!isTouchDevice && !isInPipMode) {
            // Netflix-style Controls Overlay
            AnimatedVisibility(
                visible = hasPlaybackStarted && showControls && !showSubtitleMenu && !showSourceMenu && !isInPipMode,
                enter = fadeIn(androidx.compose.animation.core.tween(150)),
                exit = fadeOut(androidx.compose.animation.core.tween(200))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Keeps the title and clock readable on a bright picture. Taller while paused,
                    // when the plot is shown below the title.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(if (!isPlaying && !isBuffering) 300.dp else 200.dp)
                            .background(PlayerTopScrim)
                    )

                    // Top info
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(
                                start = if (isTouchDevice) 20.dp else 28.dp,
                                top = if (isTouchDevice) 18.dp else 30.dp,
                                end = if (isTouchDevice) 24.dp else 48.dp
                            )
                            .zIndex(4f),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        val isPaused = hasPlaybackStarted && !isPlaying && !isBuffering

                        PlayerMetadataChrome(
                            playerUiState = uiState,
                            mediaType = args.mediaType,
                            seasonNumber = args.seasonNumber,
                            episodeNumber = args.episodeNumber,
                            isPaused = isPaused,
                            accentColor = playerAccent,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        // Right side - Cast button (mobile) + Ends At + Clock
                        Column(horizontalAlignment = Alignment.End) {
                            val currentTime = remember { mutableStateOf("") }
                            val endsAtTime = remember { mutableStateOf("") }
                            LaunchedEffect(duration, currentPosition, clockFormat) {
                                while (true) {
                                    val now = System.currentTimeMillis()
                                    currentTime.value = formatPlayerClockTime(now, clockFormat)
                                    if (duration > 0 && currentPosition >= 0) {
                                        val remainingMs = (duration - currentPosition).coerceAtLeast(0L)
                                        endsAtTime.value = formatPlayerClockTime(now + remainingMs, clockFormat)
                                    } else { endsAtTime.value = "" }
                                    kotlinx.coroutines.delay(1000)
                                }
                            }

                            // Cast button — mobile/tablet only; hidden when stream requires custom headers
                            if (isTouchDevice && showCastButton) {
                                val castDeviceName = (castState as? CastManager.CastState.Casting)?.deviceName
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(bottom = if (endsAtTime.value.isNotBlank() || !isTouchDevice) 4.dp else 0.dp)
                                ) {
                                    if (castDeviceName != null) {
                                        androidx.tv.material3.Text(
                                            text = castDeviceName,
                                            style = ArflixTypography.caption.copy(fontSize = 11.sp),
                                            color = Color.White.copy(alpha = 0.85f),
                                            maxLines = 1
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isCasting) Color.White.copy(alpha = 0.2f)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                if (isCasting) {
                                                    castManager.disconnect()
                                                } else {
                                                    showCastChooser = true
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                                            contentDescription = if (isCasting) stringResource(R.string.player_cd_stop_casting) else stringResource(R.string.player_cd_cast_to_tv),
                                            tint = if (isCasting) playerAccent else Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            if (!isTouchDevice) {
                                Text(
                                    currentTime.value,
                                    style = ArflixTypography.sectionTitle.copy(
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = TextPrimary.copy(alpha = 0.92f),
                                    maxLines = 1
                                )
                            }
                            if (endsAtTime.value.isNotBlank()) {
                                Text(
                                    "${stringResource(R.string.ends_at)} ${endsAtTime.value}",
                                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                    color = TextPrimary.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }

                    // Bottom controls - positioned at very bottom.
                    // Gradient made stronger on touch devices so the icon row stays readable
                    // against bright content. Issue #97.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colorStops = if (isTouchDevice) arrayOf(
                                        0.0f to Color.Transparent,
                                        0.2f to Color.Black.copy(alpha = 0.5f),
                                        1.0f to Color.Black.copy(alpha = 0.85f)
                                    ) else arrayOf(
                                        0.0f to Color.Transparent,
                                        0.3f to Color.Black.copy(alpha = 0.5f),
                                        1.0f to Color.Black.copy(alpha = 0.82f)
                                    )
                                )
                            )
                            .padding(horizontal = if (isTouchDevice) 24.dp else 48.dp)
                            .padding(top = if (isTouchDevice) 16.dp else 24.dp, bottom = if (isTouchDevice) 32.dp else 24.dp)
                    ) {
                        // Icon buttons row. On tablet we center the row and use slightly
                        // larger buttons than TV to match the shorter viewing distance and
                        // the Material minimum touch-target of 48dp. Phone keeps the compact
                        // left-aligned layout to fit vertical orientation. Issue #97.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isTablet) Arrangement.Center else Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Three-way sizing: phone (compact) < TV (medium) < tablet (largest).
                            // The old logic made touch devices SMALLER than TV which was
                            // backwards for tablet finger targets.
                            val smallBtn = when {
                                isTablet -> 36.dp
                                isPhone -> 24.dp
                                else -> 28.dp
                            }
                            val smallIcon = when {
                                isTablet -> 22.dp
                                isPhone -> 17.dp
                                else -> 19.dp
                            }
                            val midBtn = when {
                                isTablet -> 40.dp
                                isPhone -> 28.dp
                                else -> 30.dp
                            }
                            val midIcon = when {
                                isTablet -> 24.dp
                                isPhone -> 20.dp
                                else -> 22.dp
                            }
                            val bigBtn = when {
                                isTablet -> 48.dp
                                isPhone -> 34.dp
                                else -> 38.dp
                            }
                            val bigIcon = when {
                                isTablet -> 30.dp
                                isPhone -> 26.dp
                                else -> 28.dp
                            }
                            val gap = when {
                                isTablet -> 16.dp
                                isPhone -> 10.dp
                                else -> 14.dp
                            }
                            val wideGap = when {
                                isTablet -> 20.dp
                                isPhone -> 14.dp
                                else -> 18.dp
                            }

                            // Subtitles
                            PlayerIconButton(icon = Icons.Default.ClosedCaption, contentDescription = "${stringResource(R.string.subtitles)} / ${stringResource(R.string.audio)}",
                                focusRequester = subtitleButtonFocusRequester, size = smallBtn, iconSize = smallIcon,
                                onFocusChanged = { if (it) focusedButton = 1 },
                                onClick = {
                                    subtitleMenuIndex = 0
                                    subtitlePanelFocus = 0
                                    val selected = latestUiState.selectedSubtitle
                                    if (selected == null) {
                                        subtitleLangIndex = 0
                                        subtitleTrackIndex = 0
                                    } else if (latestUiState.isAiAvailable && latestUiState.aiTargetLanguageName.isNotBlank() &&
                                        (latestUiState.isAiTranslating || latestUiState.selectedSubtitle?.let { sub ->
                                            subtitleGroups.none { (_, items) -> items.any { (_, s) -> s.id == sub.id } }
                                        } == true)) {
                                        val aiLangName = latestUiState.aiTargetLanguageName
                                        val idx = subtitleGroups.indexOfFirst { (name, _) -> name.equals(aiLangName, ignoreCase = true) }
                                        subtitleLangIndex = if (idx >= 0) idx + 1 else 0
                                        subtitleTrackIndex = 0
                                    } else {
                                        val langName = subtitleGroupName(selected.lang)
                                        val idx = subtitleGroups.indexOfFirst { (name, _) -> name.equals(langName, ignoreCase = true) }
                                        subtitleLangIndex = if (idx >= 0) idx + 1 else 0
                                        subtitleTrackIndex = enterTvSubtitleTrackIndex(
                                            group = subtitleGroups.getOrNull(subtitleLangIndex - 1),
                                            uiState = latestUiState,
                                            isAudioSyncAvailable = isAudioSyncAvailable,
                                        )
                                    }
                                    showSubtitleMenu = true
                                    // Move focus to container so all D-pad keys go to the menu handler
                                    coroutineScope.launch {
                                        delay(50)
                                        try { containerFocusRequester.requestFocus() } catch (_: Exception) {}
                                    }
                                },
                                onLeftKey = { if (args.mediaType == MediaType.TV) nextEpisodeButtonFocusRequester.requestFocus() else aspectButtonFocusRequester.requestFocus() },
                                onRightKey = { subtitleSettingsBtnFocusRequester.requestFocus() },
                                onDownKey = { trackbarFocusRequester.requestFocus() })

                            Spacer(modifier = Modifier.width(gap))

                            // Subtitle settings (delay, size, vertical position)
                            PlayerIconButton(icon = Icons.Default.Tune, contentDescription = stringResource(R.string.subtitle_settings_title),
                                focusRequester = subtitleSettingsBtnFocusRequester, size = smallBtn, iconSize = smallIcon,
                                onFocusChanged = {},
                                onClick = {
                                    showSubtitleSettings = !showSubtitleSettings
                                    if (showSubtitleSettings) {
                                        subtitleSettingsRow = 0
                                        coroutineScope.launch {
                                            delay(50)
                                            runCatching { containerFocusRequester.requestFocus() }
                                        }
                                    }
                                },
                                onLeftKey = { subtitleButtonFocusRequester.requestFocus() },
                                onRightKey = { sourceButtonFocusRequester.requestFocus() },
                                onDownKey = { trackbarFocusRequester.requestFocus() })

                            Spacer(modifier = Modifier.width(gap))

                            // Sources
                            PlayerIconButton(icon = Icons.Default.Folder, contentDescription = stringResource(R.string.sources),
                                focusRequester = sourceButtonFocusRequester, size = smallBtn, iconSize = smallIcon,
                                onFocusChanged = {},
                                onClick = { showSourceMenu = true; showControls = true },
                                onLeftKey = { subtitleSettingsBtnFocusRequester.requestFocus() },
                                onRightKey = { if (isTouchDevice) playButtonFocusRequester.requestFocus() else rewindButtonFocusRequester.requestFocus() },
                                onDownKey = { trackbarFocusRequester.requestFocus() })

                            if (!isTouchDevice) {
                                Spacer(modifier = Modifier.width(wideGap))

                                // Rewind 10s
                                PlayerIconButton(icon = Icons.Default.Replay10, contentDescription = stringResource(R.string.player_cd_rewind),
                                    focusRequester = rewindButtonFocusRequester, size = midBtn, iconSize = midIcon,
                                    onFocusChanged = {},
                                    onClick = { skipWithoutPreview(-10_000L) },
                                    onLeftKey = { sourceButtonFocusRequester.requestFocus() },
                                    onRightKey = { playButtonFocusRequester.requestFocus() },
                                    onDownKey = { trackbarFocusRequester.requestFocus() })

                                Spacer(modifier = Modifier.width(gap))
                            } else {
                                Spacer(modifier = Modifier.width(wideGap))
                            }

                            // Play/Pause - center, largest
                            PlayerIconButton(icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) stringResource(R.string.player_cd_pause) else stringResource(R.string.play),
                                focusRequester = playButtonFocusRequester, size = bigBtn, iconSize = bigIcon,
                                onFocusChanged = { if (it) focusedButton = 0 },
                                onClick = {
                                    if (isCasting) {
                                        if (castManager.isRemotePlaying()) castManager.pause()
                                        else castManager.play()
                                    } else {
                                        exoPlayer.togglePlayOrReload(iptvVodGate.session == null)
                                    }
                                },
                                onLeftKey = { if (isTouchDevice) sourceButtonFocusRequester.requestFocus() else rewindButtonFocusRequester.requestFocus() },
                                onRightKey = { if (isTouchDevice) aspectButtonFocusRequester.requestFocus() else forwardButtonFocusRequester.requestFocus() },
                                onDownKey = { trackbarFocusRequester.requestFocus() },
                                onUpKey = { val sv = uiState.activeSkipInterval != null && !uiState.skipIntervalDismissed; if (sv) skipIntroFocusRequester.requestFocus() })

                            if (!isTouchDevice) {
                                Spacer(modifier = Modifier.width(gap))

                                // Forward 10s - own focus requester
                                PlayerIconButton(icon = Icons.Default.Forward10, contentDescription = stringResource(R.string.player_cd_forward),
                                    focusRequester = forwardButtonFocusRequester, size = midBtn, iconSize = midIcon,
                                    onFocusChanged = {},
                                    onClick = { skipWithoutPreview(10_000L) },
                                    onLeftKey = { playButtonFocusRequester.requestFocus() },
                                    onRightKey = { aspectButtonFocusRequester.requestFocus() },
                                    onDownKey = { trackbarFocusRequester.requestFocus() })

                                Spacer(modifier = Modifier.width(wideGap))
                            } else {
                                Spacer(modifier = Modifier.width(wideGap))
                            }

                            // Aspect Ratio
                            PlayerIconButton(icon = Icons.Default.AspectRatio, contentDescription = stringResource(R.string.player_cd_aspect, aspectModeLabel),
                                focusRequester = aspectButtonFocusRequester, size = smallBtn, iconSize = smallIcon,
                                onFocusChanged = {},
                                onClick = cycleAspectRatio,
                                onLeftKey = { if (isTouchDevice) playButtonFocusRequester.requestFocus() else forwardButtonFocusRequester.requestFocus() },
                                onRightKey = {
                                    when {
                                        args.mediaType == MediaType.TV -> nextEpisodeButtonFocusRequester.requestFocus()
                                        isTouchDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> pipButtonFocusRequester.requestFocus()
                                        else -> subtitleButtonFocusRequester.requestFocus()
                                    }
                                },
                                onDownKey = { trackbarFocusRequester.requestFocus() })

                            // Live torrent swarm: peers and seeders TorrServer is connected to right now.
                            torrentPeerStats?.let { stats ->
                                Spacer(modifier = Modifier.width(gap))
                                Text(
                                    text = stats.label(),
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }

                            if (args.mediaType == MediaType.TV) {
                                Spacer(modifier = Modifier.width(gap))
                                PlayerIconButton(icon = Icons.Default.SkipNext, contentDescription = stringResource(R.string.next_episode),
                                    focusRequester = nextEpisodeButtonFocusRequester, size = smallBtn, iconSize = smallIcon,
                                    onFocusChanged = {},
                                    onClick = {
                                        val next = nextEpisodeIdentity ?: return@PlayerIconButton
                                        val selected = uiState.selectedStream
                                        playNextEpisode(
                                            next,
                                            selected?.addonId?.takeIf { it.isNotBlank() },
                                            selected?.source?.takeIf { it.isNotBlank() },
                                            selected?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() }
                                        )
                                    },
                                    onLeftKey = { aspectButtonFocusRequester.requestFocus() },
                                    onRightKey = { subtitleButtonFocusRequester.requestFocus() },
                                    onDownKey = { trackbarFocusRequester.requestFocus() })
                            }

                            // PiP button — touch devices only, just right of other buttons, Android 8+
                            if (isTouchDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                Spacer(modifier = Modifier.width(gap))
                                PlayerIconButton(
                                    icon = Icons.Default.PictureInPicture,
                                    contentDescription = stringResource(R.string.player_cd_pip),
                                    focusRequester = pipButtonFocusRequester,
                                    size = smallBtn, iconSize = smallIcon,
                                    onFocusChanged = {},
                                    onClick = { enterPipMode() },
                                    onLeftKey = { if (args.mediaType == MediaType.TV) nextEpisodeButtonFocusRequester.requestFocus() else aspectButtonFocusRequester.requestFocus() },
                                    onRightKey = { subtitleButtonFocusRequester.requestFocus() },
                                    onDownKey = { trackbarFocusRequester.requestFocus() }
                                )
                            }
                        }


                        Spacer(modifier = Modifier.height(if (isTouchDevice) 4.dp else 6.dp))

                        // Preview overlays the controls; entering/exiting seek must not move them.
                        if (seekThumbnailsEnabled && isControlScrubbing && duration > 0L && !isCasting && !args.isLiveStream) {
                            val previewWidth = if (isTouchDevice) 168.dp else 224.dp
                            val previewHeight = previewWidth * 9f / 16f
                            BoxWithConstraints(
                                modifier = Modifier.fillMaxWidth().seekPreviewOverlay().height(previewHeight + 2.dp)
                                    .padding(start = if (isTouchDevice) 48.dp else 55.dp,
                                        end = if (isTouchDevice) 56.dp else 63.dp),
                            ) {
                                val progress = (controlsPreviewPosition.toFloat() / duration).coerceIn(0f, 1f)
                                val offset = (maxWidth * progress - previewWidth / 2f)
                                    .coerceIn(0.dp, (maxWidth - previewWidth).coerceAtLeast(0.dp))
                                if (!isTouchDevice) SeekPreviewFilmstrip(
                                    frame = displayPreviewFrame, neighbors = previewNeighbors,
                                    positionMs = controlsPreviewPosition,
                                    sourceGeneration = previewStatus.sourceGeneration,
                                ) else com.arflix.tv.ui.screens.player.preview.ReadySeekPreview(
                                    frame = displayPreviewFrame,
                                    positionMs = controlsPreviewPosition,
                                    sourceGeneration = previewStatus.sourceGeneration,
                                    modifier = Modifier.offset(x = offset).size(previewWidth, previewHeight),
                                )
                            }
                        }

                        // Trackbar at the very bottom with time labels
                        Row(
                            modifier = Modifier.fillMaxWidth().testTag("player_controls_seekbar"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatTime(controlsPreviewPosition),
                                style = ArflixTypography.label.copy(fontSize = if (isTouchDevice) 12.sp else 13.sp),
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                modifier = Modifier.width(if (isTouchDevice) 48.dp else 55.dp)
                            )

                            // Trackbar
                            var trackbarWidthPx by remember { mutableIntStateOf(0) }
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(if (isTouchDevice) 28.dp else 20.dp)
                                    .onSizeChanged { trackbarWidthPx = it.width }
                                    .focusRequester(trackbarFocusRequester)
                                    .onFocusChanged { state ->
                                        trackbarFocused = state.isFocused
                                        if (!state.isFocused && seekInteraction.browsing &&
                                            seekInteraction.surface == SeekSurface.Controls) finishSeek(false)
                                    }
                                    .focusable()
                                    .pointerInput(duration, isCasting) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                if (duration > 0L && trackbarWidthPx > 0) {
                                                    trackbarFocusRequester.requestFocus()
                                                    latestDragSeek(
                                                        ((offset.x / trackbarWidthPx).coerceIn(0f, 1f) * duration).toLong()
                                                    )
                                                }
                                            },
                                            onDragEnd = { latestFinishSeek(true) },
                                            onDragCancel = { latestFinishSeek(false) },
                                            onHorizontalDrag = { change, dragAmount ->
                                                if (duration > 0L && trackbarWidthPx > 0) {
                                                    change.consume()
                                                    val delta = (dragAmount / trackbarWidthPx * duration).toLong()
                                                    latestDragSeek(seekInteraction.targetMs + delta)
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(duration, isCasting) {
                                        detectTapGestures { offset ->
                                            if (duration > 0L && trackbarWidthPx > 0) {
                                                val position = (
                                                    (offset.x / trackbarWidthPx).coerceIn(0f, 1f) * duration
                                                ).toLong()
                                                if (isCasting) {
                                                    castManager.seekTo(position)
                                                } else if (!playerReleased) {
                                                    exoPlayer.seekTo(position)
                                                }
                                            }
                                        }
                                    }
                                    .onKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown && trackbarFocused) {
                                            when (event.key) {
                                                Key.DirectionLeft -> {
                                                    val step = acceleratedSeekPreviewStepMs(
                                                        event.nativeKeyEvent.repeatCount
                                                    )
                                                    queueControlsSeek(-step)
                                                    true
                                                }
                                                Key.DirectionRight -> {
                                                    val step = acceleratedSeekPreviewStepMs(
                                                        event.nativeKeyEvent.repeatCount
                                                    )
                                                    queueControlsSeek(step)
                                                    true
                                                }
                                                Key.Enter, Key.DirectionCenter -> { commitControlsSeekNow(); true }
                                                Key.DirectionUp -> { finishSeek(false); playButtonFocusRequester.requestFocus(); true }
                                                Key.DirectionDown -> true
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .background(Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                // Visible thin bar centered in the larger touch target
                                val barHeight = if (trackbarFocused) 8.dp else if (isTouchDevice) 6.dp else 4.dp
                                Box(modifier = Modifier.fillMaxWidth().height(barHeight).background(Color.White.copy(alpha = if (trackbarFocused) 0.25f else 0.15f), RoundedCornerShape(8.dp)))
                                val frac = if (duration > 0) (controlsPreviewPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else progress
                                Box(modifier = Modifier.fillMaxWidth().height(barHeight).align(Alignment.Center), contentAlignment = Alignment.CenterStart) {
                                Box(modifier = Modifier.fillMaxWidth(frac).fillMaxHeight().background(
                                    if (trackbarFocused) playerAccent else playerAccent.copy(alpha = 0.8f), RoundedCornerShape(8.dp)
                                ))
                                }
                                val knobSize = if (isTouchDevice) 12.dp else 14.dp
                                Box(
                                    modifier = Modifier.align(Alignment.CenterStart)
                                        .offset(x = (maxWidth * frac - knobSize / 2f)
                                            .coerceIn(0.dp, (maxWidth - knobSize).coerceAtLeast(0.dp)))
                                        .size(knobSize)
                                        .background(Color.White, CircleShape)
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = formatTime(duration),
                                style = ArflixTypography.label.copy(fontSize = if (isTouchDevice) 12.sp else 13.sp),
                                color = Color.White.copy(alpha = 0.5f),
                                maxLines = 1,
                                modifier = Modifier.width(if (isTouchDevice) 48.dp else 55.dp)
                            )
                        }
                    }
                }
            }

            // In-player subtitle settings panel (Delay, Size, Vertical Position)
            AnimatedVisibility(
                visible = showSubtitleSettings && hasPlaybackStarted,
                enter = fadeIn(animTween(150)),
                exit = fadeOut(animTween(150)),
                modifier = Modifier.align(Alignment.Center).zIndex(8f)
            ) {
                PlayerSubtitleSettingsPanel(
                    selectedRow = subtitleSettingsRow,
                    syncOffsetMs = subtitleSyncOffsetMs,
                    sizePct = subtitleSizePct,
                    verticalPct = subtitleVerticalPct,
                    onRowSelect = { subtitleSettingsRow = it },
                    onOffsetDecrease = { subtitleSyncOffsetMs = (subtitleSyncOffsetMs - SUBTITLE_OFFSET_STEP_MS).coerceAtLeast(-MAX_SUBTITLE_OFFSET_MS) },
                    onOffsetIncrease = { subtitleSyncOffsetMs = (subtitleSyncOffsetMs + SUBTITLE_OFFSET_STEP_MS).coerceAtMost(MAX_SUBTITLE_OFFSET_MS) },
                    onSizeDecrease = { updateSubtitleSize(subtitleSizePct - 10) },
                    onSizeIncrease = { updateSubtitleSize(subtitleSizePct + 10) },
                    onVerticalDecrease = { updateSubtitleVertical(subtitleVerticalPct - 1) },
                    onVerticalIncrease = { updateSubtitleVertical(subtitleVerticalPct + 1) },
                    bilingualValue = com.arflix.tv.ui.screens.player.subtitles.bilingual.bilingualSummaryValue(bilingualSettings),
                    onBilingualPrevious = { stepBilingualSetting(-1) },
                    onBilingualNext = { stepBilingualSetting(1) },
                    onOpenBilingualSettings = {
                        showSubtitleSettings = false
                        showBilingualSettingsDialog = true
                    },
                )
            }

            if (showBilingualSettingsDialog) {
                com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsDialog(
                    onDismiss = { showBilingualSettingsDialog = false },
                    aiAvailable = uiState.isAiAvailable || uiState.isAiTranslating,
                    aiTranslating = uiState.isAiTranslating,
                    onEnableAiTranslation = { viewModel.activateAiTranslation() },
                    inPlayer = true,
                )
            }

            // Subtitle/Audio menu
            AnimatedVisibility(
                visible = showSubtitleMenu,
                enter = fadeIn(androidx.compose.animation.core.tween(150)),
                exit = fadeOut(androidx.compose.animation.core.tween(200))
            ) {
                SubtitleMenu(
                    subtitles = uiState.subtitles,
                    selectedSubtitle = uiState.selectedSubtitle,
                    isAiTranslating = uiState.isAiTranslating,
                    autoSync = uiState.autoSync,
                    isAiAvailable = uiState.isAiAvailable,
                    aiTargetLanguageName = uiState.aiTargetLanguageName,
                    matchLanguageName = uiState.matchLanguageName,
                    audioTracks = audioTracks,
                    selectedAudioIndex = selectedAudioIndex,
                    activeTab = subtitleMenuTab,
                    focusedIndex = subtitleMenuIndex,
                    subtitleGroups = subtitleGroups,
                    streamSource = uiState.selectedStream?.source ?: "",
                    subtitleLangIndex = subtitleLangIndex,
                    subtitleTrackIndex = subtitleTrackIndex,
                    subtitlePanelFocus = subtitlePanelFocus,
                    onTabChanged = { tab ->
                        subtitleMenuTab = tab
                        subtitleMenuIndex = 0
                    },
                    onSelectSubtitle = { index ->
                        if (index == 0) {
                            viewModel.disableSubtitles()
                        } else {
                            uiState.subtitles.getOrNull(index - 1)?.let { viewModel.selectSubtitle(it) }
                        }
                        showSubtitleMenu = false
                        showControls = true
                        coroutineScope.launch {
                            delay(150)
                            try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                        }
                    },
                    dubbing = dubbingMenu,
                    onSelectAudio = { track ->
                        playerDubbing.stop(byUser = true)
                        userPickedAudioForStream = true
                        applyAudioTrackSelection(exoPlayer, track, audioTracks)?.let {
                            selectedAudioIndex = it
                        }
                        showSubtitleMenu = false
                        showControls = true
                        coroutineScope.launch {
                            delay(150)
                            try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                        }
                    },
                    isLiveAudioTranslating = uiState.isLiveAudioTranslating,
                    isFindingBestMatch = uiState.isFindingBestMatch,
                    isSubtitleAudioSyncRequested = uiState.isSubtitleAudioSyncRequested,
                    isAudioSyncAvailable = isAudioSyncAvailable,
                    onToggleAi = { viewModel.activateAiTranslation() },
                    onToggleLiveAudio = { viewModel.toggleLiveAudioTranslation() },
                    onFindBestMatch = { viewModel.runFindBestMatch() },
                    onSyncSubtitleToAudio = {
                        if (viewModel.uiState.value.isSubtitleAudioSyncRequested) {
                            viewModel.stopSubtitleAudioSync()
                        } else {
                            viewModel.syncCurrentSubtitleToAudio()
                        }
                    },
                    onClose = {
                        showSubtitleMenu = false
                        showControls = true
                        coroutineScope.launch {
                            delay(150)
                            try { subtitleButtonFocusRequester.requestFocus() } catch (_: Exception) {}
                        }
                    }
                )
            }

            StreamSelector(
                isVisible = showSourceMenu,
                streams = uiState.streams + addonNoticeRows(
                    uiState.addonNotices + uiState.homeServerNotices,
                    stringResource(R.string.source_opens_in_app),
                    isTv = !deviceType.isTouchDevice()
                ),
                selectedStream = uiState.selectedStream,
                recentSource = uiState.recentSource,
                isLoading = uiState.isLoadingStreams,
                hasStreamingAddons = !uiState.isSetupError,
                addonOrderedIds = uiState.addonOrderedIds,
                title = uiState.title,
                subtitle = if (args.seasonNumber != null && args.episodeNumber != null) {
                    "S${args.seasonNumber} E${args.episodeNumber}"
                } else {
                    ""
                },
                preferredAudioLanguage = uiState.sourceBadgeLanguage,
                mediaTitle = uiState.title,
                onFocusedStream = { stream ->
                    if (!isAddonNoticeRow(stream) && !isExternalLinkRow(stream)) viewModel.prewarmStreamsAround(stream, uiState.streams)
                },
                onSelect = { stream: StreamSource ->
                    if (!selectSourceManually(stream)) return@StreamSelector
                    showSourceMenu = false
                    showControls = true
                    coroutineScope.launch {
                        delay(150)
                        runCatching { sourceButtonFocusRequester.requestFocus() }
                    }
                },
                onClose = {
                    if (uiState.selectedStreamUrl.isNullOrBlank()) {
                        onExitPlayer()
                        return@StreamSelector
                    }
                    showSourceMenu = false
                    showControls = true
                    coroutineScope.launch {
                        delay(150)
                        runCatching { sourceButtonFocusRequester.requestFocus() }
                    }
                }
            )

            // Volume indicator
            AnimatedVisibility(
                visible = showVolumeIndicator,
                enter = fadeIn(androidx.compose.animation.core.tween(150)),
                exit = fadeOut(androidx.compose.animation.core.tween(200)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 48.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(16.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isMuted || currentVolume == 0 -> Icons.Default.VolumeMute
                            currentVolume < maxVolume / 2 -> Icons.Default.VolumeDown
                            else -> Icons.Default.VolumeUp
                        },
                        contentDescription = stringResource(R.string.player_cd_volume),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(8.dp)
                            .height(100.dp)
                            .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxSize((currentVolume.toFloat() / maxVolume).coerceIn(0f, 1f))
                                .background(playerAccent, RoundedCornerShape(8.dp))
                                .align(Alignment.BottomCenter)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isMuted) stringResource(R.string.player_muted) else "${currentVolume * 100 / maxVolume}%",
                        style = ArflixTypography.caption,
                        color = Color.White
                    )
                }
            }

            // Aspect ratio indicator - brief center popup
            AnimatedVisibility(
                visible = showAspectIndicator,
                enter = fadeIn(androidx.compose.animation.core.tween(150)),
                exit = fadeOut(androidx.compose.animation.core.tween(200)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = aspectModeLabel,
                        style = ArflixTypography.body.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium),
                        color = Color.White
                    )
                }
            }

            // Direct D-pad seek overlay. This is intentionally separate from the full player controls:
            // left/right opens a focused thumbnail scrubber without covering the playing video.
            AnimatedVisibility(
                visible = showSkipOverlay && duration > 0L && !args.isLiveStream && !isCasting,
                enter = fadeIn(androidx.compose.animation.core.tween(80)),
                exit = fadeOut(androidx.compose.animation.core.tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isTouchDevice) 24.dp else 72.dp,
                            end = if (isTouchDevice) 24.dp else 72.dp,
                            top = 28.dp,
                            bottom = if (isTouchDevice) 22.dp else 34.dp,
                        )
                ) {
                    val previewPosition = skipPreviewPosition.coerceIn(0L, duration)
                    val previewProgress =
                        (previewPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    val previewWidth = if (isTouchDevice) 168.dp else 224.dp
                    val previewHeight = previewWidth * 9f / 16f
                    val previewOffset = (maxWidth * previewProgress - previewWidth / 2f)
                        .coerceIn(0.dp, (maxWidth - previewWidth).coerceAtLeast(0.dp))
                    val knobSize = if (isTouchDevice) 10.dp else 12.dp
                    val knobOffset = (maxWidth * previewProgress - knobSize / 2f)
                        .coerceIn(0.dp, (maxWidth - knobSize).coerceAtLeast(0.dp))

                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (showQuickSeekPreview) {
                          Box(
                            modifier = Modifier.fillMaxWidth().seekPreviewOverlay().height(previewHeight + 2.dp),
                          ) {
                            if (!isTouchDevice) SeekPreviewFilmstrip(
                                frame = displayPreviewFrame, neighbors = previewNeighbors,
                                positionMs = previewPosition,
                                sourceGeneration = previewStatus.sourceGeneration,
                            ) else com.arflix.tv.ui.screens.player.preview.ReadySeekPreview(
                                frame = displayPreviewFrame,
                                positionMs = previewPosition,
                                sourceGeneration = previewStatus.sourceGeneration,
                                modifier = Modifier.offset(x = previewOffset).size(previewWidth, previewHeight),
                            )
                          }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(previewProgress)
                                    .height(5.dp)
                                    .background(Color.White, RoundedCornerShape(8.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .offset(x = knobOffset)
                                    .size(knobSize)
                                    .background(Color.White, CircleShape)
                            )
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatTime(previewPosition), color = Color.White, style = ArflixTypography.label)
                            Text(formatTime(duration), color = Color.White.copy(alpha = 0.65f), style = ArflixTypography.label)
                        }
                    }
                }
            }

            PlayerErrorDialog(
                error = uiState.error,
                isSetupError = uiState.isSetupError,
                actions = errorActions,
                focusedIndex = errorModalFocusIndex,
                onAction = ::runErrorAction
            )
        }

        PlayerExitScrim(exitTransition)
    }
    }
}

@Composable
internal fun PlayerLoadingOverlay(
    uiState: PlayerUiState,
    hasPlaybackStarted: Boolean,
    isTouchDevice: Boolean,
    isInPipMode: Boolean,
    showSourceMenu: Boolean,
    onExitPlayer: () -> Unit,
    startupPhase: Int? = null,
    switchNotice: String? = null,
    swarmLabel: String? = null
) {
    if (!isInPipMode && !showSourceMenu && uiState.error == null &&
        (uiState.isLoading || uiState.selectedStreamUrl == null || !hasPlaybackStarted)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("playerLoadingOverlay")
                .zIndex(50f),
            contentAlignment = Alignment.Center
        ) {
            if (uiState.backdropUrl != null) {
                AsyncImage(
                    model = uiState.backdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.7f))
                )
            }

            if (isTouchDevice) {
                val layoutDirection = LocalLayoutDirection.current
                val systemBarsInsets = WindowInsets.systemBars.asPaddingValues()
                val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()

                val startInset = maxOf(
                    systemBarsInsets.calculateStartPadding(layoutDirection),
                    cutoutInsets.calculateStartPadding(layoutDirection)
                )
                val endInset = maxOf(
                    systemBarsInsets.calculateEndPadding(layoutDirection),
                    cutoutInsets.calculateEndPadding(layoutDirection)
                )
                val maxHorizontalPadding = maxOf(startInset, endInset, 24.dp)
                val topSafePadding = maxOf(
                    systemBarsInsets.calculateTopPadding() + 8.dp,
                    cutoutInsets.calculateTopPadding() + 12.dp,
                    16.dp
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            top = topSafePadding,
                            start = maxHorizontalPadding
                        )
                        .zIndex(52f)
                ) {
                    MobileIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        onClick = onExitPlayer
                    )
                }
            }

            PulsingLogo(
                logoUrl = uiState.logoUrl,
                title = uiState.title,
                progress = if (uiState.showLoadingStats) uiState.streamProgress else null,
                isTouchDevice = isTouchDevice,
                // streamLoadPhase covers source discovery; startupPhase takes over from
                // stream selection ("Loading subtitles…"/"Loading video stream…") until the
                // first frame renders; switchNotice overlays both for 2.5s on failover.
                // Unlike the percentage ring, the phase text is not gated on
                // showLoadingStats — status feedback should always be visible.
                phaseLabel = switchNotice
                    ?: (startupPhase.takeIf { uiState.selectedStreamUrl != null })
                        ?.let { phaseRes ->
                            // Name the addons still being queried so a chronically slow one
                            // identifies itself to the user ("Loading subtitles… (bla)").
                            val pending = uiState.pendingSubtitleAddons
                            if (phaseRes == R.string.player_phase_loading_subtitles && pending.isNotEmpty()) {
                                val shown = pending.take(2).joinToString(", ")
                                val more = pending.size - 2
                                stringResource(
                                    R.string.player_phase_loading_subtitles_detail,
                                    "$shown${if (more > 0) " +$more" else ""}"
                                )
                            } else stringResource(phaseRes)
                        }
                    ?: uiState.streamLoadPhase?.localizedText()
            )

            // Live torrent swarm while a P2P source starts ("👥 12 peers · 5 seeds · 1.4 MB/s").
            swarmLabel?.let { label ->
                Text(
                    text = label,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 16.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 72.dp)
                )
            }
        }
    }
}

/** Dark behind the title and clock; still about 60% where the last line of text ends. */
private val PlayerTopScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.82f),
    0.58f to Color.Black.copy(alpha = 0.6f),
    1f to Color.Transparent,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    focusRequester: FocusRequester,
    size: Dp = 32.dp,
    iconSize: Dp = 22.dp,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLeftKey: () -> Unit = {},
    onRightKey: () -> Unit = {},
    onUpKey: () -> Unit = {},
    onDownKey: () -> Unit = {}
) {
    val btnAccent = LocalAccentColorOverride.current ?: Color.White
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.15f else 1f, label = "iconScale")

    Box(
        modifier = Modifier
            .size(size)
            .focusRequester(focusRequester)
            .onFocusChanged { state -> focused = state.isFocused; onFocusChanged(state.isFocused) }
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.Enter, Key.DirectionCenter -> { onClick(); true }
                        Key.DirectionLeft -> { onLeftKey(); true }
                        Key.DirectionRight -> { onRightKey(); true }
                        Key.DirectionUp -> { onUpKey(); true }
                        Key.DirectionDown -> { onDownKey(); true }
                        else -> false
                    }
                } else false
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(
                color = if (focused) btnAccent else Color.Transparent,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (focused) Color.Black else Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun PulsingLogo(
    logoUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    phaseLabel: String? = null,
    isTouchDevice: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "heartbeat")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1500
                // Two quick beats followed by a short rest (heartbeat).
                1.0f at 0
                1.08f at 160 using FastOutSlowInEasing
                1.02f at 280 using FastOutSlowInEasing
                1.12f at 420 using FastOutSlowInEasing
                1.0f at 620 using FastOutSlowInEasing
                1.0f at 1500
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "heartbeatScale"
    )

    // Smoothly interpolate discrete progress jumps from the ViewModel so the
    // ring doesn't snap between values. Null = indeterminate (no ring shown).
    val animatedProgress by animateFloatAsState(
        targetValue = progress?.coerceIn(0f, 1f) ?: 0f,
        animationSpec = animTween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "progressFraction"
    )

    val ringSize = if (isTouchDevice) 140.dp else 196.dp
    val logoHeight = if (isTouchDevice) 100.dp else 152.dp

    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            if (progress != null) {
                // Track + arc progress ring — renders even at 0% so users see
                // the loader frame immediately rather than a bare logo.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidthPx = 4.dp.toPx()
                    val diameter = size.minDimension - strokeWidthPx
                    val topLeft = Offset(
                        (size.width - diameter) / 2f,
                        (size.height - diameter) / 2f
                    )
                    val arcSize = Size(diameter, diameter)
                    // Track
                    drawArc(
                        color = Color.White.copy(alpha = 0.15f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    )
                    // Filled arc
                    drawArc(
                        color = Color.White,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    )
                }
            }
            Box(
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                contentAlignment = Alignment.Center
            ) {
                if (!logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = logoUrl, contentDescription = title, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.76f).height(logoHeight)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(if (isTouchDevice) 56.dp else 74.dp)
                            .border(3.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isTouchDevice) 14.dp else 18.dp)
                                .background(Color.White.copy(alpha = 0.95f), CircleShape)
                        )
                    }
                }
            }
        }

        if (progress != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "${(animatedProgress * 100f).toInt()}%",
                style = ArflixTypography.sectionTitle.copy(
                    fontSize = if (isTouchDevice) 18.sp else 22.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color.White
            )
        }
        // Independent of the progress ring: post-selection phases ("Loading video stream…",
        // "Loading subtitles…") have no meaningful percentage but still need to show.
        if (!phaseLabel.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(if (progress != null) 8.dp else 16.dp))
            Text(
                text = phaseLabel,
                style = ArflixTypography.caption,
                color = TextSecondary
            )
        }
    }
}

/**
 * Audio track info from ExoPlayer
 */
@androidx.compose.runtime.Immutable
data class AudioTrackInfo(
    val index: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val label: String?,
    val channelCount: Int,
    val sampleRate: Int,
    val codec: String?
)

/**
 * Apply an audio-track selection to the player defensively.
 *
 * The stored [AudioTrackInfo] captures `groupIndex` / `trackIndex` at the moment the
 * `onTracksChanged` listener fires. Between that moment and the user actually picking
 * a track from the menu, the player may have re-prepared (e.g. adaptive stream switch,
 * source reselection, MediaItem rebuild for a new external subtitle), and the current
 * `exoPlayer.currentTracks.groups` layout may no longer match those indices. Calling
 * `TrackSelectionOverride(group, trackIndex)` with a stale `trackIndex >= group.length`
 * throws `IllegalArgumentException` inside Media3 and crashes the player.
 *
 * This helper wraps the selection in try/catch, validates every index before use, and
 * clears any existing audio override before applying the new one so stale overrides
 * from prior selections don't pin the player to a no-longer-present track. Fixes #89.
 *
 * @return the index in [audioTracks] that was actually applied, or `null` if the
 *         selection could not be applied (caller should leave the previous index).
 */
private fun applyAudioTrackSelection(
    exoPlayer: ExoPlayer,
    track: AudioTrackInfo,
    audioTracks: List<AudioTrackInfo>
): Int? {
    return try {
        val params = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage(track.language)

        val trackGroups = exoPlayer.currentTracks.groups
        val groupInRange = track.groupIndex in trackGroups.indices
        if (groupInRange) {
            val group = trackGroups[track.groupIndex]
            val isAudioGroup = group.type == C.TRACK_TYPE_AUDIO
            val trackInRange = track.trackIndex in 0 until group.length
            if (isAudioGroup && trackInRange) {
                params.setOverrideForType(
                    TrackSelectionOverride(
                        group.mediaTrackGroup,
                        track.trackIndex
                    )
                )
            }
            // If the group is stale we still fall through and apply the
            // preferredAudioLanguage hint above — Media3 will pick the closest
            // matching track on its own rather than crashing.
        }

        exoPlayer.trackSelectionParameters = params.build()

        audioTracks.indexOfFirst {
            it.groupIndex == track.groupIndex && it.trackIndex == track.trackIndex
        }.takeIf { it >= 0 } ?: track.index
    } catch (e: IllegalArgumentException) {
        // Stale track/group index after a player re-prepare. Leave the current
        // selection alone instead of crashing; user can retry the menu.
        android.util.Log.w("PlayerScreen", "applyAudioTrackSelection rejected stale index: ${e.message}")
        null
    } catch (e: IllegalStateException) {
        // Player released or in an invalid state.
        android.util.Log.w("PlayerScreen", "applyAudioTrackSelection on invalid player: ${e.message}")
        null
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e

        android.util.Log.e("PlayerScreen", "applyAudioTrackSelection unexpected error", e)
        null
    }
}

/**
 * Find the audio track that best matches the user's preferred audio language.
 *
 * Matching is done on the canonical language name (so "pl", "pol" and "polish" all
 * resolve to the same language) and falls back to the track label, which is where
 * Polish releases commonly carry the language for tracks that ship with a missing or
 * non-standard language tag (e.g. "Lektor PL", "Dubbing", "Polski"). Returns the index
 * into [audioTracks] of the first match, or `null` when no track matches.
 */
private fun findPreferredAudioTrackIndex(
    audioTracks: List<AudioTrackInfo>,
    preferredCode: String
): Int? {
    val prefName = getFullLanguageName(preferredCode)
    if (prefName == "Unknown") return null
    val labelHints = nativeAudioLanguageHints(preferredCode) + prefName.lowercase()
    val index = audioTracks.indexOfFirst { track ->
        val trackLangName = getFullLanguageName(track.language)
        if (trackLangName != "Unknown" && trackLangName.equals(prefName, ignoreCase = true)) {
            return@indexOfFirst true
        }
        val label = track.label?.lowercase()?.trim().orEmpty()
        label.isNotBlank() && labelHints.any { hint -> hint.isNotBlank() && label.contains(hint) }
    }
    return index.takeIf { it >= 0 }
}

/**
 * Common label hints (native names / colloquial terms) used to recognise an audio
 * track's language when its language tag is missing or non-standard. Kept conservative
 * to avoid false positives; covers the languages most affected by untagged tracks.
 */
private fun nativeAudioLanguageHints(preferredCode: String): List<String> {
    return when (getFullLanguageName(preferredCode)) {
        "Polish" -> listOf("polski", "polskie", "polsku", "lektor", "dubbing pl")
        "Russian" -> listOf("русский", "русская", "rus")
        "Ukrainian" -> listOf("українська", "ukr")
        "German" -> listOf("deutsch")
        "French" -> listOf("français", "francais")
        "Spanish" -> listOf("español", "espanol", "castellano")
        "Italian" -> listOf("italiano")
        "Portuguese" -> listOf("português", "portugues")
        "Czech" -> listOf("čeština", "cesky", "dabing")
        else -> emptyList()
    }
}

/**
 * True if the subtitle MIME type is an image/bitmap format (PGS, VOBSUB, DVB).
 * These tracks render as images and carry no text, so they can't be AI-translated.
 */
private fun isBitmapSubtitleMime(mimeType: String?): Boolean {
    val mime = mimeType?.lowercase()?.trim() ?: return false
    return mime == MimeTypes.APPLICATION_PGS ||      // application/pgs (Blu-ray)
        mime == MimeTypes.APPLICATION_VOBSUB ||      // application/vobsub (DVD)
        mime == MimeTypes.APPLICATION_DVBSUBS ||     // application/dvbsubs
        mime.contains("pgs") || mime.contains("vobsub") || mime.contains("dvbsub")
}

/**
 * Language code to full name mapping
 */
private fun getFullLanguageName(code: String?): String {
    if (code.isNullOrBlank()) return "Unknown"
    val raw = code.trim()
    val normalizedCode = raw.lowercase().replace('_', '-')

    val mapped = when {
        normalizedCode in listOf("en", "eng", "english") -> "English"
        normalizedCode in listOf("es", "spa", "spanish", "spn") -> "Spanish"
        // OpenSubtitles' own two-letter codes
        normalizedCode == "sp" -> "Spanish (Spain)"
        normalizedCode == "ea" -> "Spanish (Latin America)"
        normalizedCode == "pb" -> "Portuguese (Brazil)"
        normalizedCode == "ze" -> "Chinese (Bilingual)"
        normalizedCode in listOf("es-419", "es-la") -> "Spanish (Latin America)"
        normalizedCode in listOf("es-es") -> "Spanish (Spain)"
        normalizedCode in listOf("nl", "nld", "dut", "dutch") -> "Dutch"
        normalizedCode in listOf("de", "ger", "deu", "german") -> "German"
        normalizedCode in listOf("fr", "fra", "fre", "french") -> "French"
        normalizedCode in listOf("it", "ita", "italian") -> "Italian"
        normalizedCode in listOf("pt", "por", "portuguese") -> "Portuguese"
        normalizedCode in listOf("pt-br", "pob") -> "Portuguese (Brazil)"
        normalizedCode in listOf("pt-pt") -> "Portuguese (Portugal)"
        normalizedCode in listOf("ru", "rus", "russian") -> "Russian"
        normalizedCode in listOf("ja", "jpn", "japanese") -> "Japanese"
        normalizedCode in listOf("ko", "kor", "korean") -> "Korean"
        normalizedCode in listOf("zh", "chi", "zho", "chinese") -> "Chinese"
        normalizedCode in listOf("zh-cn", "zh-hans", "chs") -> "Chinese (Simplified)"
        normalizedCode in listOf("zh-tw", "zh-hk", "zh-hant", "cht") -> "Chinese (Traditional)"
        normalizedCode in listOf("ar", "ara", "arabic") -> "Arabic"
        normalizedCode in listOf("hi", "hin", "hindi") -> "Hindi"
        normalizedCode in listOf("te", "tel", "telugu") -> "Telugu"
        normalizedCode in listOf("ta", "tam", "tamil") -> "Tamil"
        normalizedCode in listOf("ml", "mal", "malayalam") -> "Malayalam"
        normalizedCode in listOf("kn", "kan", "kannada") -> "Kannada"
        normalizedCode in listOf("mr", "mar", "marathi") -> "Marathi"
        normalizedCode in listOf("bn", "ben", "bengali") -> "Bengali"
        normalizedCode in listOf("gu", "guj", "gujarati") -> "Gujarati"
        normalizedCode in listOf("pa", "pan", "punjabi") -> "Punjabi"
        normalizedCode in listOf("ur", "urd", "urdu") -> "Urdu"
        normalizedCode in listOf("tr", "tur", "turkish") -> "Turkish"
        normalizedCode in listOf("pl", "pol", "polish") -> "Polish"
        normalizedCode in listOf("sv", "swe", "swedish") -> "Swedish"
        normalizedCode in listOf("no", "nor", "nob", "norwegian") -> "Norwegian"
        normalizedCode in listOf("da", "dan", "danish") -> "Danish"
        normalizedCode in listOf("fi", "fin", "finnish") -> "Finnish"
        normalizedCode in listOf("el", "gre", "ell", "greek") -> "Greek"
        normalizedCode in listOf("he", "heb", "hebrew") -> "Hebrew"
        normalizedCode in listOf("id", "ind", "indonesian") -> "Indonesian"
        normalizedCode in listOf("vi", "vie", "vietnamese") -> "Vietnamese"
        normalizedCode in listOf("th", "tha", "thai") -> "Thai"
        normalizedCode in listOf("cs", "ces", "cze", "czech") -> "Czech"
        normalizedCode in listOf("hu", "hun", "hungarian") -> "Hungarian"
        normalizedCode in listOf("ro", "ron", "rum", "romanian") -> "Romanian"
        normalizedCode in listOf("uk", "ukr", "ukrainian") -> "Ukrainian"
        normalizedCode in listOf("ms", "msa", "may", "malay") -> "Malay"
        normalizedCode in listOf("fa", "fas", "per", "persian") -> "Persian"
        normalizedCode in listOf("tl", "tgl", "fil", "tagalog", "filipino") -> "Tagalog"
        normalizedCode in listOf("bg", "bul", "bulgarian") -> "Bulgarian"
        normalizedCode in listOf("sr", "srp", "serbian") -> "Serbian"
        normalizedCode in listOf("hr", "hrv", "croatian") -> "Croatian"
        normalizedCode in listOf("sk", "slk", "slo", "slovak") -> "Slovak"
        normalizedCode in listOf("sl", "slv", "slovenian") -> "Slovenian"
        normalizedCode in listOf("lt", "lit", "lithuanian") -> "Lithuanian"
        normalizedCode in listOf("lv", "lav", "latvian") -> "Latvian"
        normalizedCode in listOf("et", "est", "estonian") -> "Estonian"
        normalizedCode in listOf("is", "isl", "ice", "icelandic") -> "Icelandic"
        normalizedCode in listOf("ca", "cat", "catalan") -> "Catalan"
        normalizedCode in listOf("eu", "eus", "baq", "basque") -> "Basque"
        normalizedCode in listOf("gl", "glg", "galician") -> "Galician"
        normalizedCode in listOf("hy", "hye", "arm", "armenian") -> "Armenian"
        normalizedCode in listOf("ka", "kat", "geo", "georgian") -> "Georgian"
        normalizedCode in listOf("az", "aze", "azerbaijani") -> "Azerbaijani"
        normalizedCode in listOf("kk", "kaz", "kazakh") -> "Kazakh"
        normalizedCode in listOf("uz", "uzb", "uzbek") -> "Uzbek"
        normalizedCode in listOf("mn", "mon", "mongolian") -> "Mongolian"
        normalizedCode in listOf("ne", "nep", "nepali") -> "Nepali"
        normalizedCode in listOf("si", "sin", "sinhala") -> "Sinhala"
        normalizedCode in listOf("my", "mya", "bur", "burmese") -> "Burmese"
        normalizedCode in listOf("km", "khm", "khmer") -> "Khmer"
        normalizedCode in listOf("lo", "lao") -> "Lao"
        normalizedCode in listOf("am", "amh", "amharic") -> "Amharic"
        normalizedCode in listOf("sw", "swa", "swahili") -> "Swahili"
        normalizedCode in listOf("af", "afr", "afrikaans") -> "Afrikaans"
        normalizedCode in listOf("sq", "sqi", "alb", "albanian") -> "Albanian"
        normalizedCode in listOf("bs", "bos", "bosnian") -> "Bosnian"
        normalizedCode in listOf("mk", "mkd", "mac", "macedonian") -> "Macedonian"
        normalizedCode in listOf("cy", "cym", "wel", "welsh") -> "Welsh"
        normalizedCode in listOf("ga", "gle", "irish") -> "Irish"
        normalizedCode in listOf("gd", "gla", "scottish gaelic") -> "Scottish Gaelic"
        normalizedCode in listOf("la", "lat", "latin") -> "Latin"
        normalizedCode in listOf("eo", "epo", "esperanto") -> "Esperanto"
        normalizedCode in listOf("und", "undetermined", "unknown") -> "Unknown"
        else -> null
    }

    if (mapped != null) return mapped

    return runCatching {
        val loc = if (normalizedCode.contains("-")) {
            java.util.Locale.forLanguageTag(normalizedCode)
        } else {
            java.util.Locale.Builder().setLanguage(normalizedCode).build()
        }
        val display = loc.getDisplayLanguage(java.util.Locale.ENGLISH)
        if (display.isNotBlank() && !display.equals(normalizedCode, ignoreCase = true)) {
            display
        } else {
            null
        }
    }.getOrNull() ?: raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

@Composable
private fun rememberPlayerClockFormat(): String {
    val context = LocalContext.current
    var resolvedFormat by remember { mutableStateOf("24h") }

    LaunchedEffect(context) {
        runCatching {
            val prefs = context.settingsDataStore.data.first()
            val saved = prefs.asMap().entries
                .firstOrNull { (key, _) -> key.name.endsWith("_clock_format") }
                ?.value as? String
            resolvedFormat = saved ?: "24h"
        }
    }

    return resolvedFormat
}

private fun formatPlayerClockTime(timestampMs: Long, clockFormat: String): String {
    val pattern = when (clockFormat) {
        "12h" -> "h:mm a"
        else -> "HH:mm"
    }
    val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault())
    return sdf.format(java.util.Date(timestampMs))
}

private fun handleSubtitleMenuKey(
    key: Key,
    currentIndex: Int,
    maxIndex: Int,
    setIndex: (Int) -> Unit,
    onClose: () -> Unit,
    onSelect: () -> Unit
): Boolean {
    return when (key) {
        Key.Back, Key.Escape -> {
            onClose()
            true
        }
        Key.DirectionUp -> {
            if (currentIndex > 0) setIndex(currentIndex - 1)
            true
        }
        Key.DirectionDown -> {
            if (currentIndex < maxIndex - 1) setIndex(currentIndex + 1)
            true
        }
        Key.Enter, Key.DirectionCenter -> {
            onSelect()
            true
        }
        else -> false
    }
}

internal fun subtitleGroupName(lang: String): String =
    getFullLanguageName(lang).ifBlank { lang.ifBlank { "Unknown" } }

internal data class TvSubtitleGroupHeaders(
    val matchGroup: Boolean,
    val syncAudioGroup: Boolean,
    val aiGroup: Boolean,
) {
    val syncAudioHeaderIdx: Int get() = if (matchGroup) 1 else 0
    val aiHeaderIdx: Int get() = syncAudioHeaderIdx + (if (syncAudioGroup) 1 else 0)
    val headerCount: Int get() = aiHeaderIdx + (if (aiGroup) 1 else 0)
}

internal fun tvSubtitleGroupHeaders(
    groupName: String,
    matchLanguageName: String,
    aiTargetLanguageName: String,
    isAiAvailable: Boolean,
    selectedSubtitle: Subtitle?,
    selectedSubtitleGroupName: String,
    isAudioSyncAvailable: Boolean,
    isFindingBestMatch: Boolean = false,
    isAiTranslating: Boolean = false,
    isLiveAudioTranslating: Boolean = false,
): TvSubtitleGroupHeaders {
    val matchGroup = matchLanguageName.isNotBlank() &&
        groupName.equals(matchLanguageName, ignoreCase = true)
    val syncAudioGroup = canShowExplicitAudioSyncAction(
        isAudioSyncAvailable = isAudioSyncAvailable,
        isFindingBestMatch = isFindingBestMatch,
        isAiTranslating = isAiTranslating,
        isLiveAudioTranslating = isLiveAudioTranslating,
        selectedSubtitle = selectedSubtitle,
    ) && selectedSubtitleGroupName.isNotBlank() &&
        groupName.equals(selectedSubtitleGroupName, ignoreCase = true)
    val aiGroup = isAiAvailable && aiTargetLanguageName.isNotBlank() &&
        groupName.equals(aiTargetLanguageName, ignoreCase = true)
    return TvSubtitleGroupHeaders(
        matchGroup = matchGroup,
        syncAudioGroup = syncAudioGroup,
        aiGroup = aiGroup,
    )
}

private fun tvSubtitleGroupHeadersFor(
    groupName: String,
    uiState: PlayerUiState,
    isAudioSyncAvailable: Boolean,
): TvSubtitleGroupHeaders {
    val selectedSub = uiState.selectedSubtitle
    val selectedSubGroup = selectedSub?.let { subtitleGroupName(it.lang) }.orEmpty()
    return tvSubtitleGroupHeaders(
        groupName = groupName,
        matchLanguageName = uiState.matchLanguageName,
        aiTargetLanguageName = uiState.aiTargetLanguageName,
        isAiAvailable = uiState.isAiAvailable,
        selectedSubtitle = selectedSub,
        selectedSubtitleGroupName = selectedSubGroup,
        isAudioSyncAvailable = isAudioSyncAvailable,
        isFindingBestMatch = uiState.isFindingBestMatch,
        isAiTranslating = uiState.isAiTranslating,
        isLiveAudioTranslating = uiState.isLiveAudioTranslating,
    )
}

internal fun initialTvSubtitleTrackIndex(
    groupSubtitles: List<Pair<Int, Subtitle>>,
    selectedSubtitle: Subtitle?,
    headers: TvSubtitleGroupHeaders,
    isAiTranslating: Boolean = false,
    isLiveAudioTranslating: Boolean = false,
): Int {
    if (selectedSubtitle == null || isAiTranslating || isLiveAudioTranslating) return 0
    val rawIdx = groupSubtitles.indexOfFirst { (_, sub) -> isSameSubtitleTrack(selectedSubtitle, sub.id) }
    return if (rawIdx >= 0) rawIdx + headers.headerCount else 0
}

private fun enterTvSubtitleTrackIndex(
    group: Pair<String, List<Pair<Int, Subtitle>>>?,
    uiState: PlayerUiState,
    isAudioSyncAvailable: Boolean,
): Int {
    if (group == null) return 0
    val headers = tvSubtitleGroupHeadersFor(
        groupName = group.first,
        uiState = uiState,
        isAudioSyncAvailable = isAudioSyncAvailable,
    )
    return initialTvSubtitleTrackIndex(
        groupSubtitles = group.second,
        selectedSubtitle = uiState.selectedSubtitle,
        headers = headers,
        isAiTranslating = uiState.isAiTranslating,
        isLiveAudioTranslating = uiState.isLiveAudioTranslating,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubtitleMenu(
    subtitles: List<Subtitle>,
    selectedSubtitle: Subtitle?,
    isAiTranslating: Boolean = false,
    isAiAvailable: Boolean = false,
    aiTargetLanguageName: String = "",
    matchLanguageName: String = "",
    isLiveAudioTranslating: Boolean = false,
    isFindingBestMatch: Boolean = false,
    isSubtitleAudioSyncRequested: Boolean = false,
    isAudioSyncAvailable: Boolean = false,
    // Auto-match timing correction on the selected track, shown as "· fixed +1.0s" on its row.
    autoSync: SubtitleAutoSync? = null,
    audioTracks: List<AudioTrackInfo>,
    selectedAudioIndex: Int,
    dubbing: com.arflix.tv.ui.screens.player.dubbing.DubbingMenu? = null,
    activeTab: Int,
    focusedIndex: Int,
    subtitleGroups: List<Pair<String, List<Pair<Int, Subtitle>>>>,
    subtitleLangIndex: Int,
    subtitleTrackIndex: Int,
    subtitlePanelFocus: Int,
    streamSource: String = "",
    onTabChanged: (Int) -> Unit,
    onSelectSubtitle: (Int) -> Unit,
    onSelectAudio: (AudioTrackInfo) -> Unit,
    onToggleAi: () -> Unit = {},
    onToggleLiveAudio: () -> Unit = {},
    onFindBestMatch: () -> Unit = {},
    onSyncSubtitleToAudio: () -> Unit = {},
    onClose: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val langListState = rememberLazyListState()
    val trackListState = rememberLazyListState()
    val audioListState = rememberLazyListState()

    if (!isMobile) {
        // ── TV layout: two-panel (language list | track list) + Audio tab ─
        LaunchedEffect(subtitleLangIndex) {
            langListState.animateScrollToItem(subtitleLangIndex.coerceAtLeast(0))
        }
        LaunchedEffect(subtitleTrackIndex, subtitlePanelFocus) {
            if (subtitlePanelFocus == 1 && subtitleTrackIndex >= 0) {
                trackListState.animateScrollToItem(subtitleTrackIndex)
            }
        }
        LaunchedEffect(focusedIndex, activeTab) {
            if (activeTab == 1 && focusedIndex >= 0) {
                audioListState.animateScrollToItem(focusedIndex)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable { onClose() },
            contentAlignment = Alignment.CenterEnd
        ) {
            Column(
                modifier = Modifier
                    .width(480.dp)
                    .padding(end = 32.dp)
                    .background(
                        Color.Black.copy(alpha = 0.85f),
                        RoundedCornerShape(16.dp)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                    .padding(16.dp)
                    .clickable(enabled = false) {}
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TabButton(
                        text = stringResource(R.string.subtitles),
                        isSelected = activeTab == 0,
                        onClick = { onTabChanged(0) }
                    )
                    TabButton(
                        text = stringResource(R.string.audio),
                        isSelected = activeTab == 1,
                        onClick = { onTabChanged(1) }
                    )
                }

                if (streamSource.isNotBlank()) {
                    Text(
                        text = streamSource,
                        style = ArflixTypography.caption.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    )
                }

                Box(modifier = Modifier.height(300.dp)) {
                    if (activeTab == 0) {
                        // Two-panel layout: language list (left) | tracks for selected language (right)
                        Row(modifier = Modifier.fillMaxSize()) {
                            // Left panel: language list
                            LazyColumn(
                                state = langListState,
                                modifier = Modifier
                                    .width(150.dp)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                item {
                                    LangPanelItem(
                                        name = stringResource(R.string.off),
                                        count = 0,
                                        isFocused = subtitlePanelFocus == 0 && subtitleLangIndex == 0,
                                        isActivePanel = subtitleLangIndex == 0,
                                        isSelected = selectedSubtitle == null && !isLiveAudioTranslating
                                    )
                                }
                                itemsIndexed(subtitleGroups) { idx, (langName, items) ->
                                    LangPanelItem(
                                        name = localizeLanguageLabel(langName),
                                        count = items.size,
                                        isFocused = subtitlePanelFocus == 0 && subtitleLangIndex == idx + 1,
                                        isActivePanel = subtitleLangIndex == idx + 1,
                                        isSelected = when {
                                            (isAiTranslating || isFindingBestMatch) && aiTargetLanguageName.isNotBlank() &&
                                                langName.equals(aiTargetLanguageName, ignoreCase = true) -> true
                                            else -> selectedSubtitle != null &&
                                                items.any { (_, sub) -> isSameSubtitleTrack(selectedSubtitle, sub.id) }
                                        }
                                    )
                                }
                            }

                            // Vertical divider
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 4.dp)
                                    .background(Color.White.copy(alpha = 0.1f))
                            )

                            // Right panel: tracks for selected language
                            val selectedGroup = subtitleGroups.getOrNull(subtitleLangIndex - 1)
                            if (selectedGroup == null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Row 0 on the left is "Off": say so instead of a lone dash.
                                    Text(
                                        text = stringResource(R.string.mplayer_subtitles_off),
                                        style = ArflixTypography.caption,
                                        color = TextSecondary.copy(alpha = 0.5f)
                                    )
                                }
                            } else {
                                val isLiveAudioGroup = selectedGroup.first == "Live Audio"
                                val selectedSubGroup = selectedSubtitle?.let {
                                    subtitleGroupName(it.lang)
                                }.orEmpty()
                                val headers = tvSubtitleGroupHeaders(
                                    groupName = selectedGroup.first,
                                    matchLanguageName = matchLanguageName,
                                    aiTargetLanguageName = aiTargetLanguageName,
                                    isAiAvailable = isAiAvailable,
                                    selectedSubtitle = selectedSubtitle,
                                    selectedSubtitleGroupName = selectedSubGroup,
                                    isAudioSyncAvailable = isAudioSyncAvailable,
                                    isFindingBestMatch = isFindingBestMatch,
                                    isAiTranslating = isAiTranslating,
                                    isLiveAudioTranslating = isLiveAudioTranslating,
                                )
                                val isMatchGroup = headers.matchGroup
                                val isSyncAudioGroup = headers.syncAudioGroup
                                val isAiGroup = headers.aiGroup
                                val syncAudioHeaderIdx = headers.syncAudioHeaderIdx
                                val aiHeaderIdx = headers.aiHeaderIdx
                                val headerCount = headers.headerCount
                                LazyColumn(
                                    state = trackListState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(start = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (isMatchGroup) {
                                        // First: "Find Best Match" — timing scan, works without AI.
                                        item {
                                            TrackMenuItem(
                                                label = if (isFindingBestMatch) {
                                                    stringResource(R.string.player_subtitle_scanning)
                                                } else {
                                                    stringResource(R.string.player_subtitle_find_best_match)
                                                },
                                                subtitle = stringResource(R.string.auto),
                                                subtitleDetail = stringResource(R.string.player_subtitle_best_match_hint),
                                                isSelected = isFindingBestMatch,
                                                isFocused = subtitlePanelFocus == 1 && subtitleTrackIndex == 0,
                                                onClick = { /* D-pad only */ }
                                            )
                                        }
                                    }
                                    if (isSyncAudioGroup) {
                                        item {
                                            TrackMenuItem(
                                                label = stringResource(
                                                    if (isSubtitleAudioSyncRequested) R.string.player_audio_sync_stop
                                                    else R.string.player_audio_sync_action
                                                ),
                                                subtitle = stringResource(R.string.auto),
                                                subtitleDetail = stringResource(R.string.player_audio_sync_action_hint),
                                                isSelected = isSubtitleAudioSyncRequested,
                                                isFocused = subtitlePanelFocus == 1 && subtitleTrackIndex == syncAudioHeaderIdx,
                                                onClick = { /* D-pad only */ }
                                            )
                                        }
                                    }
                                    if (isAiGroup) {
                                        // Translate the built-in subtitle with AI.
                                        item {
                                            TrackMenuItem(
                                                label = localizeLanguageLabel(aiTargetLanguageName),
                                                subtitle = "AI",
                                                subtitleDetail = null,
                                                isSelected = isAiTranslating,
                                                isFocused = subtitlePanelFocus == 1 && subtitleTrackIndex == aiHeaderIdx,
                                                onClick = { /* D-pad only */ }
                                            )
                                        }
                                    }
                                    itemsIndexed(selectedGroup.second) { idx, (_, subtitle) ->
                                        val score = subtitleMatchScore(streamSource, subtitle)
                                        val langName = getFullLanguageName(subtitle.lang)
                                        val offsetNote = autoSyncNote(
                                            autoSync.takeIf { isSameSubtitleTrack(selectedSubtitle, subtitle.id) },
                                            retimed = isRetimedCopyOf(selectedSubtitle, subtitle.id),
                                        )
                                        // A file can carry ten built-in English tracks. With only the
                                        // language on the main line they all read "English" and nobody —
                                        // viewer or reviewer — can tell which one is playing or pick a
                                        // different one on purpose. The track's own name is the only thing
                                        // that separates them, so it belongs on the line people read.
                                        // Built-in only: addon labels are full release names and would
                                        // overflow the row.
                                        val builtInName = subtitle.label.takeIf {
                                            subtitle.isEmbedded && it.isNotBlank() &&
                                                !it.equals(langName, ignoreCase = true)
                                        }
                                        val shownLanguage = localizeLanguageLabel(langName)
                                        val namedLabel = if (builtInName != null) "$shownLanguage — $builtInName" else shownLanguage
                                        // Built-in tracks show no match % — muxed is assumed synced,
                                        // so a fake 100% is misleading; only addon subs carry a real score.
                                        val mainLabel = (if (!subtitle.isEmbedded && score > 0) "$namedLabel ($score%)" else namedLabel) + offsetNote
                                        val badge: String?
                                        val detail: String?
                                        if (subtitle.isEmbedded && subtitle.url.isBlank()) {
                                            badge = listOfNotNull(
                                                stringResource(R.string.settings_source_builtin),
                                                if (subtitle.isForced) stringResource(R.string.settings_value_forced) else null
                                            ).joinToString(" · ")
                                            detail = null
                                        } else {
                                            badge = listOfNotNull(
                                                subtitle.provider.ifBlank { null },
                                                if (subtitle.isForced) stringResource(R.string.settings_value_forced) else null
                                            ).joinToString(" · ").ifBlank { null }
                                            detail = subtitle.id
                                                .replace(PlayerScreenRegexes.BRACKET_REGEX, "").trim()
                                                .ifBlank { subtitle.id }
                                                .ifBlank { null }
                                        }
                                        val itemIdx = idx + headerCount
                                        TrackMenuItem(
                                            label = mainLabel,
                                            subtitle = badge,
                                            subtitleDetail = detail,
                                            isSelected = !isAiTranslating && !isLiveAudioTranslating && isSameSubtitleTrack(selectedSubtitle, subtitle.id),
                                            isFocused = subtitlePanelFocus == 1 && subtitleTrackIndex == itemIdx,
                                            onClick = { /* D-pad only */ }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Audio tab
                        LazyColumn(
                            state = audioListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (audioTracks.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.no_audio_tracks),
                                        style = ArflixTypography.body,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                itemsIndexed(audioTracks, key = { _, track -> audioTrackKey(track) }) { index, track ->
                                    val languageName = localizeLanguageLabel(getFullLanguageName(track.language))
                                    val trackLabel = track.label?.takeIf { it.isNotBlank() } ?: languageName
                                    val codecInfo = detectAudioCodecLabel(track.codec, trackLabel)
                                    val channelInfo = when (track.channelCount) {
                                        1 -> "Mono"
                                        2 -> "Stereo"
                                        6 -> "5.1"
                                        8 -> "7.1"
                                        else -> if (track.channelCount > 0) "${track.channelCount}ch" else null
                                    }
                                    val subtitleText = listOfNotNull(codecInfo, channelInfo).joinToString(" • ")
                                    TrackMenuItem(
                                        label = trackLabel,
                                        subtitle = subtitleText.ifEmpty { null },
                                        isSelected = index == selectedAudioIndex && dubbing?.isOn != true,
                                        isFocused = focusedIndex == index,
                                        onClick = { onSelectAudio(track) }
                                    )
                                }
                                itemsIndexed(dubbing?.rows.orEmpty(), key = { index, _ -> "dubbing_$index" }) { index, row ->
                                    TrackMenuItem(
                                        label = row.label,
                                        subtitle = row.detail,
                                        isSelected = row.isOn,
                                        isFocused = focusedIndex == audioTracks.size + index,
                                        onClick = {
                                            row.onClick()
                                            onClose()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.subtitles)} • ${stringResource(R.string.back)} • ${stringResource(R.string.close)}",
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.5f)
                    )
                }
            }
        }
    } else {
        // ── Mobile layout (bottom sheet style) ────────────────────────────
        var mobileTab by remember { mutableIntStateOf(activeTab) }
        val mobileListState = rememberLazyListState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { onClose() }
        ) {
            // Bottom sheet panel – occupies ~70% of screen height
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.70f)
                    .align(Alignment.BottomCenter)
                    .background(
                        BackgroundElevated,
                        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    )
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { /* consume clicks so they don't dismiss */ }
            ) {
                // ── Header: title + close button ──────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (mobileTab == 0) {
                            stringResource(R.string.subtitles)
                        } else {
                            stringResource(R.string.audio)
                        },
                        style = ArflixTypography.body.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { onClose() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // ── Tab row ───────────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        stringResource(R.string.subtitles) to 0,
                        stringResource(R.string.audio) to 1
                    ).forEach { (label, tabIndex) ->
                        val selected = mobileTab == tabIndex
                        Box(
                            modifier = Modifier
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() }
                                ) {
                                    mobileTab = tabIndex
                                    onTabChanged(tabIndex)
                                }
                                .background(
                                    if (selected) Color.White.copy(alpha = 0.15f) else Color.Transparent,
                                    RoundedCornerShape(16.dp)
                                )
                                .then(
                                    if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                    else Modifier
                                )
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                style = ArflixTypography.body.copy(
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                // ── Thin divider ──────────────────────────────────────────
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.1f))
                )

                // ── Track list ────────────────────────────────────────────
                LazyColumn(
                    state = mobileListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    if (mobileTab == 0) {
                        // "Off" option
                        item {
                            MobileTrackItem(
                                name = stringResource(R.string.off),
                                description = null,
                                isSelected = selectedSubtitle == null && !isLiveAudioTranslating,
                                onClick = { onSelectSubtitle(0) }
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.06f))
                            )
                        }

                        // Grouped by language
                        subtitleGroups.forEach { (langName, indexedSubs) ->
                            val isLiveAudioGroup = langName == "Live Audio"
                            val selectedSubGroup = selectedSubtitle?.let {
                                subtitleGroupName(it.lang)
                            }.orEmpty()
                            val headers = tvSubtitleGroupHeaders(
                                groupName = langName,
                                matchLanguageName = matchLanguageName,
                                aiTargetLanguageName = aiTargetLanguageName,
                                isAiAvailable = isAiAvailable,
                                selectedSubtitle = selectedSubtitle,
                                selectedSubtitleGroupName = selectedSubGroup,
                                isAudioSyncAvailable = isAudioSyncAvailable,
                                isFindingBestMatch = isFindingBestMatch,
                                isAiTranslating = isAiTranslating,
                                isLiveAudioTranslating = isLiveAudioTranslating,
                            )
                            val isMatchGroup = headers.matchGroup
                            val isSyncAudioGroup = headers.syncAudioGroup
                            val isAiGroup = headers.aiGroup
                            item(key = "mobile_header_$langName") {
                                Text(
                                    text = localizeLanguageLabel(langName).uppercase(),
                                    style = ArflixTypography.caption.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 1.sp
                                    ),
                                    color = TextSecondary.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, top = 8.dp, bottom = 2.dp)
                                )
                            }
                            if (isLiveAudioGroup) {
                                item(key = "mobile_live_audio_item") {
                                    MobileTrackItem(
                                        name = stringResource(R.string.player_audio_translate),
                                        description = "AI",
                                        isSelected = isLiveAudioTranslating,
                                        onClick = { onToggleLiveAudio(); onClose() }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                            if (isMatchGroup) {
                                item(key = "mobile_find_best_match_item") {
                                    MobileTrackItem(
                                        name = if (isFindingBestMatch) {
                                            stringResource(R.string.player_subtitle_scanning)
                                        } else {
                                            stringResource(R.string.player_subtitle_find_best_match)
                                        },
                                        description = stringResource(R.string.auto),
                                        isSelected = isFindingBestMatch,
                                        onClick = { onFindBestMatch(); onClose() }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                            if (isSyncAudioGroup) {
                                item(key = "mobile_sync_to_audio_item") {
                                    MobileTrackItem(
                                        name = stringResource(
                                            if (isSubtitleAudioSyncRequested) R.string.player_audio_sync_stop
                                            else R.string.player_audio_sync_action
                                        ),
                                        description = stringResource(R.string.auto),
                                        isSelected = isSubtitleAudioSyncRequested,
                                        onClick = { onSyncSubtitleToAudio(); onClose() }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                            if (isAiGroup) {
                                item(key = "mobile_ai_item") {
                                    MobileTrackItem(
                                        name = localizeLanguageLabel(aiTargetLanguageName),
                                        description = "AI",
                                        isSelected = isAiTranslating,
                                        onClick = { onToggleAi(); onClose() }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                            indexedSubs.forEach { (originalIndex, sub) ->
                                item(key = "mobile_${sub.id}") {
                                    val score = subtitleMatchScore(streamSource, sub)
                                    val langFullName = getFullLanguageName(sub.lang)
                                    val offsetNote = autoSyncNote(
                                        autoSync.takeIf { isSameSubtitleTrack(selectedSubtitle, sub.id) },
                                        retimed = isRetimedCopyOf(selectedSubtitle, sub.id),
                                    )
                                    // Same reason as the list above: without the track's own name, every
                                    // built-in English track reads "English" and none can be told apart.
                                    val builtInName = sub.label.takeIf {
                                        sub.isEmbedded && it.isNotBlank() &&
                                            !it.equals(langFullName, ignoreCase = true)
                                    }
                                    val shownLanguage = localizeLanguageLabel(langFullName)
                                    val namedLabel = if (builtInName != null) "$shownLanguage — $builtInName" else shownLanguage
                                    // No fake % on built-in tracks; only addon subs carry a real score.
                                    val displayName = (if (!sub.isEmbedded && score > 0) "$namedLabel ($score%)" else namedLabel) + offsetNote
                                    val description = when {
                                        sub.isEmbedded && sub.url.isBlank() -> {
                                            listOfNotNull(
                                                stringResource(R.string.settings_source_builtin),
                                                if (sub.isForced) stringResource(R.string.settings_value_forced) else null
                                            ).joinToString(" · ")
                                        }
                                        else -> listOfNotNull(
                                            sub.provider.ifBlank { null },
                                            if (sub.isForced) stringResource(R.string.settings_value_forced) else null
                                        ).joinToString(" · ").ifBlank { null }
                                    }
                                    MobileTrackItem(
                                        name = displayName,
                                        description = description,
                                        isSelected = !isAiTranslating && !isLiveAudioTranslating && isSameSubtitleTrack(selectedSubtitle, sub.id),
                                        onClick = { onSelectSubtitle(originalIndex + 1) }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                        }
                    } else {
                        // Audio tab
                        if (audioTracks.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.no_audio_tracks),
                                    style = ArflixTypography.body.copy(fontSize = 14.sp),
                                    color = TextSecondary,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        } else {
                            itemsIndexed(audioTracks, key = { _, track -> audioTrackKey(track) }) { index, track ->
                                val languageName = localizeLanguageLabel(getFullLanguageName(track.language))
                                val trackLabel = track.label?.takeIf { it.isNotBlank() } ?: languageName
                                val codecInfo = detectAudioCodecLabel(track.codec, trackLabel)
                                val channelInfo = when (track.channelCount) {
                                    1 -> "Mono"
                                    2 -> "Stereo"
                                    6 -> "5.1"
                                    8 -> "7.1"
                                    else -> if (track.channelCount > 0) "${track.channelCount}ch" else null
                                }
                                val description = listOfNotNull(codecInfo, channelInfo).joinToString(" • ").ifEmpty { null }

                                MobileTrackItem(
                                    name = trackLabel,
                                    description = description,
                                    isSelected = index == selectedAudioIndex,
                                    onClick = { onSelectAudio(track) }
                                )
                                // Divider between items
                                if (index < audioTracks.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TabButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Selected tab shows subtle highlight, not full white (to avoid confusion with list focus)
    Box(
        modifier = modifier
            .clickable { onClick() }
            .background(
                if (isSelected) Color.White.copy(alpha = 0.2f) else Color.Transparent,
                RoundedCornerShape(16.dp)
            )
            .then(
                if (isSelected) Modifier.border(1.dp, Color.White, RoundedCornerShape(16.dp))
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = ArflixTypography.body.copy(
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.sp
            ),
            color = Color.White
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TrackMenuItem(
    label: String,
    subtitle: String?,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    subtitleDetail: String? = null
) {
    // Only use isFocused from parent (programmatic focus via focusedIndex)
    // Don't track actual D-pad focus to avoid double-focus issues
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .background(
                if (isFocused) Color.White else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = ArflixTypography.body.copy(fontSize = 14.sp),
                color = if (isFocused) Color.Black else Color.White
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = ArflixTypography.caption.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (isFocused) Color.Black.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f)
                )
            }
            if (subtitleDetail != null) {
                Text(
                    text = subtitleDetail,
                    style = ArflixTypography.caption.copy(fontSize = 10.sp),
                    color = if (isFocused) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.5f)
                )
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.selected),
                tint = if (isFocused) Color.Black else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LangPanelItem(
    name: String,
    count: Int,
    isFocused: Boolean,
    isActivePanel: Boolean,
    isSelected: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    isFocused -> Color.White
                    isActivePanel -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                },
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = name,
            style = ArflixTypography.body.copy(fontSize = 13.sp),
            color = if (isFocused) Color.Black else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (count > 0) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .background(
                        if (isFocused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.15f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$count",
                    style = ArflixTypography.caption.copy(fontSize = 10.sp),
                    color = if (isFocused) Color.Black else Color.White
                )
            }
        } else if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = if (isFocused) Color.Black else Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/** Single track row for the mobile bottom-sheet subtitle/audio selector. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MobileTrackItem(
    name: String,
    description: String?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = ArflixTypography.body.copy(fontSize = 14.sp),
                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (description != null) {
                Text(
                    text = description,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.selected),
                tint = Color(0xFF4CAF50), // Green checkmark
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(20.dp)
            )
        }
    }
}

// Legacy function for backwards compatibility
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubtitleMenuItem(
    label: String,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    TrackMenuItem(
        label = getFullLanguageName(label),
        subtitle = null,
        isSelected = isSelected,
        isFocused = isFocused,
        onClick = onClick
    )
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val hours = TimeUnit.MILLISECONDS.toHours(ms)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms) % 60
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60

    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824 -> String.format("%.1f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> String.format("%.0f MB", bytes / 1_048_576.0)
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

/** Own chooser listing Google Cast and DLNA TVs on the same Wi-Fi, and paired TVs with ARVIO. */
@Composable
private fun PlayerCastChooser(
    args: PlayerScreenArgs,
    castManager: CastManager,
    arvioTvs: List<com.arflix.tv.remote.RemoteTv>,
    canCast: () -> Boolean,
    player: Player,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // A router may have given a paired TV a new address since.
    val found by remember { if (arvioTvs.isEmpty()) emptyFlow() else com.arflix.tv.remote.findTvs(context) }.collectAsStateWithLifecycle(emptyList())
    // The chooser is gone before the TV answers.
    val scope = LocalLifecycleOwner.current.lifecycleScope
    com.arflix.tv.cast.CastDeviceChooserDialog(
        castManager = castManager,
        canCast = canCast,
        arvioTvs = com.arflix.tv.remote.mergeTvs(arvioTvs, found).filter { it.token.isNotEmpty() },
        onArvioTv = { tv ->
            scope.launch {
                val problem = com.arflix.tv.remote.RemoteTvClient(tv).send(
                    com.arflix.tv.remote.openOnTv(
                        args.mediaType, args.mediaId, args.tmdbSeasonNumber ?: args.seasonNumber, args.tmdbEpisodeNumber ?: args.episodeNumber, player.currentPosition
                    )
                )
                if (problem == null) {
                    player.pause()
                    // From now on this is the TV used last.
                    com.arflix.tv.remote.RemoteTvs(context).save(tv)
                    context.startActivity(com.arflix.tv.remote.PhoneRemoteActivity.intent(context, tv))
                } else {
                    android.widget.Toast.makeText(context, problem, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        },
        onDismiss = onDismiss,
    )
}

/** Without the rows that are a message or lead to another app. */
private fun remoteSources(uiState: PlayerUiState): List<StreamSource> =
    uiState.streams.filterNot { isAddonNoticeRow(it) || isExternalLinkRow(it) }.take(REMOTE_SOURCES)

/** What remotes show of the player; null while there is no title yet. */
private fun remotePlayback(
    args: PlayerScreenArgs,
    uiState: PlayerUiState,
    audioTracks: List<AudioTrackInfo>,
    selectedAudioIndex: Int,
    isLive: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    subtitleDelayMs: Long,
    hasNext: Boolean,
    hasPrevious: Boolean,
): com.arflix.tv.remote.RemotePlayback? = uiState.title.takeIf { it.isNotBlank() }?.let { title ->
    com.arflix.tv.remote.RemotePlayback(
        title = title,
        subtitle = listOfNotNull(
            args.episodeNumber?.let { "S${args.seasonNumber} E$it" },
            uiState.episodeTitle?.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        artwork = uiState.backdropUrl ?: uiState.posterUrl,
        mediaType = if (args.mediaType == MediaType.TV) "tv" else "movie",
        tmdbId = args.mediaId.takeIf { it > 0 },
        // Other devices look the episode up by these; the numbers shown for anime can differ.
        season = args.tmdbSeasonNumber ?: args.seasonNumber,
        episode = args.tmdbEpisodeNumber ?: args.episodeNumber,
        isLive = isLive,
        isPlaying = isPlaying,
        isLoading = isLoading,
        positionMs = positionMs,
        durationMs = if (isLive) 0L else durationMs,
        speed = speed,
        audio = audioTracks.mapIndexed { index, track ->
            val name = track.label?.takeIf { it.isNotBlank() } ?: getFullLanguageName(track.language)
            com.arflix.tv.remote.RemoteTrack(name, index == selectedAudioIndex)
        },
        subtitles = uiState.subtitles.map { subtitle ->
            val language = getFullLanguageName(subtitle.lang)
            val name = if (subtitle.label.startsWith(language, ignoreCase = true)) subtitle.label else listOf(language, subtitle.label).filter { it.isNotBlank() }.joinToString(" · ")
            com.arflix.tv.remote.RemoteTrack(name, isSameSubtitleTrack(uiState.selectedSubtitle, subtitle.id))
        },
        subtitleDelayMs = subtitleDelayMs,
        sources = remoteSources(uiState).map { stream ->
            val name = listOf(stream.quality, stream.size, stream.addonName).filter { it.isNotBlank() }.joinToString(" · ")
            com.arflix.tv.remote.RemoteTrack(name, stream == uiState.selectedStream)
        },
        hasNext = hasNext,
        hasPrevious = hasPrevious,
    )
}

/**
 * A YouTube collection video: its video URL, merged with the separate audio track when the
 * stream has one. Kept out of [PlayerScreen] on purpose: R8 miscompiles that method once it
 * grows (a dropped register move makes ART reject the class with a VerifyError in release
 * builds only; see settings.gradle.kts). Add new playback branches as functions like this one.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun youTubeCollectionMediaSource(
    context: Context,
    extractorsFactory: androidx.media3.extractor.ExtractorsFactory,
    mediaItem: MediaItem,
    audioUrl: String?,
    wrapSidecarData: (androidx.media3.datasource.DataSource.Factory) -> androidx.media3.datasource.DataSource.Factory = { it }
): MediaSource {
    val web = if (!audioUrl.isNullOrBlank()) {
        com.arflix.tv.data.api.YoutubeChunkedDataSourceFactory()
    } else {
        androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setUserAgent(com.arflix.tv.data.api.YOUTUBE_TRAILER_USER_AGENT)
    }
    // The same source also loads side-loaded subtitles, which are local files (Preload Subtitles):
    // DefaultDataSource reads file:// and content:// itself and hands only web URLs to [web].
    val factory = DefaultMediaSourceFactory(context, extractorsFactory)
        .setDataSourceFactory(wrapSidecarData(androidx.media3.datasource.DefaultDataSource.Factory(context, web)))
    val videoSource = factory.createMediaSource(mediaItem)
    if (audioUrl.isNullOrBlank()) return videoSource
    return androidx.media3.exoplayer.source.MergingMediaSource(
        videoSource, factory.createMediaSource(MediaItem.fromUri(audioUrl))
    )
}

private fun detectAudioCodecLabel(codec: String?, trackLabel: String?): String? {
    val haystack = buildString {
        codec?.let {
            append(it)
            append(' ')
        }
        trackLabel?.let { append(it) }
    }.lowercase()

    return when {
        haystack.isBlank() -> null
        haystack.contains("dts:x") || haystack.contains("dtsx") || haystack.contains("dts x") -> "DTS:X"
        haystack.contains("dts-hd") || haystack.contains("dts hd") ||
            haystack.contains("dtshd") || haystack.contains("dca-ma") || haystack.contains("dca-hd") -> "DTS-HD"
        haystack.contains("truehd") && haystack.contains("atmos") -> "TrueHD Atmos"
        haystack.contains("truehd") -> "TrueHD"
        haystack.contains("eac3") || haystack.contains("e-ac3") || haystack.contains("dd+") -> "E-AC3"
        haystack.contains("ac3") || haystack.contains("dd ") || haystack.endsWith("dd") -> "AC3"
        haystack.contains("dts") -> "DTS"
        haystack.contains("aac") -> "AAC"
        haystack.contains("mp3") -> "MP3"
        haystack.contains("opus") -> "Opus"
        haystack.contains("flac") -> "FLAC"
        else -> null
    }
}

// Identity must survive URL swaps (remote → localized file:// copy), so it never hashes the URL
// of an id-carrying sub. Provider-qualified because "Preload Subtitles" attaches many addons'
// subs at once and bare numeric ids can collide across providers. '|' separator, never ':' —
// ExoPlayer prefixes side-loaded format ids with "periodIndex:" and matching strips at the
// last ':'.
// Stamped onto the track id of every EXTERNAL (addon / side-loaded) subtitle we attach to the
// player. Detection is then deterministic: a text track whose format id carries this prefix is one
// we injected (external); anything without it is a genuine muxed (in-container / built-in) track —
// no fuzzy label/lang matching that could misclassify. Ends with ':' so the existing selection
// match (which strips at the last ':', past ExoPlayer's "periodIndex:") still resolves the base id.
private const val ADDON_SUB_ID_PREFIX = "arvio-addon-sub:"

/**
 * True when [selected] is [rowId]'s track. Constant corrections are applied live by the text
 * renderer, so that copy keeps the addon's own id; a cue-by-cue retime is a rewritten file served
 * under "…#retimed" (see [RETIMED_SUBTITLE_ID_SUFFIX]), which this sees through.
 */
private fun isSameSubtitleTrack(selected: Subtitle?, rowId: String): Boolean =
    selected != null && (selected.id == rowId || selected.id == rowId + RETIMED_SUBTITLE_ID_SUFFIX)

/**
 * Identity of the base subtitle track for the manual subtitle delay: the delay resets when this
 * changes. A retimed copy maps to the same key as its source track; null when subtitles are off.
 */
internal fun subtitleDelayTrackKey(subtitle: Subtitle?): String? = subtitle?.let { sub ->
    if (sub.isEmbedded) "embedded|${sub.id}"
    else "${sub.provider}|${sub.id.removeSuffix(RETIMED_SUBTITLE_ID_SUFFIX)}"
}

/** True when [selected] is [rowId]'s retimed copy. */
private fun isRetimedCopyOf(selected: Subtitle?, rowId: String): Boolean =
    selected?.id == rowId + RETIMED_SUBTITLE_ID_SUFFIX

/**
 * Menu suffix for an auto-corrected subtitle: " · fixed +1.0s". The word matters more than the
 * number — it tells the user this row is no longer the file the addon published, which a bare
 * "+1.0s" does not.
 */
@Composable
private fun autoSyncNote(sync: SubtitleAutoSync?, retimed: Boolean = false): String {
    if (retimed) return " · ${stringResource(R.string.player_subtitle_auto_retimed)}"
    if (sync == null || sync.isIdentity) return ""
    val fixed = stringResource(R.string.player_subtitle_auto_fixed)
    return " · $fixed ${formatMatchOffset(sync.offsetMs)}"
}

/** "+2.0s" / "-1.5s". */
private fun formatMatchOffset(ms: Long): String =
    (if (ms >= 0) "+" else "-") + String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(ms) / 1000.0) + "s"

private fun subtitleTrackId(subtitle: Subtitle): String {
    val explicit = subtitle.id.trim()
    if (explicit.isNotBlank()) {
        val provider = subtitle.provider.trim()
        return if (provider.isBlank()) explicit else "$provider|$explicit"
    }

    val normalizedUrl = subtitle.url.trim().ifBlank {
        "${subtitle.lang.trim().lowercase()}|${subtitle.label.trim().lowercase()}"
    }
    val stableHash = normalizedUrl.hashCode().toUInt().toString(16)
    return "ext_$stableHash"
}

// "Preload Subtitles" prepare gate: max time the initial prepare waits for the ViewModel to
// finish downloading preferred-language subs. The subtitle lookup starts together with the source
// search, so normally the files are there before a source is picked. A slow addon may not keep the
// video waiting: subs that land later are attached to the running video (a short reload).
private const val SUBTITLE_PRELOAD_GATE_TIMEOUT_MS = 3_000L

// A picked add-on subtitle waits this long for its downloaded copy before its own link is used.
private const val SUBTITLE_COPY_WAIT_MS = 5_000L

private fun audioTrackKey(track: AudioTrackInfo): String {
    return listOf(
        track.index,
        track.groupIndex,
        track.trackIndex,
        track.language.orEmpty(),
        track.label.orEmpty(),
        track.channelCount,
        track.sampleRate,
        track.codec.orEmpty(),
    ).joinToString(separator = "|")
}

private fun buildExternalSubtitleConfigurations(subtitles: List<Subtitle>): List<MediaItem.SubtitleConfiguration> {
    return subtitles
        .asSequence()
        .filter { !it.isEmbedded }
        .mapNotNull { subtitle ->
            val rawUrl = subtitle.url.trim()
            if (rawUrl.isBlank()) return@mapNotNull null
            val normalizedUrl = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
            runCatching {
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(normalizedUrl))
                    .setId(ADDON_SUB_ID_PREFIX + subtitleTrackId(subtitle))
                    .setMimeType(subtitleMimeTypeFromUrl(normalizedUrl))
                    .setLanguage(subtitle.lang)
                    .setLabel(subtitle.label)
                    .setSelectionFlags(0)
                    .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                    .build()
            }.getOrNull()
        }
        .distinctBy { it.id ?: "${it.uri}" }
        .toList()
}

private fun subtitleMimeTypeFromUrl(url: String): String {
    // Trailing slash before the query is real-world (AIOStreams: ".../sub.vtt/?lang=…") — trim it
    // so the extension check still sees ".vtt"; the SRT fallback would silently fail on WEBVTT.
    val cleanUrl = url.substringBefore('?').trimEnd('/').lowercase()
    return when {
        cleanUrl.endsWith(".vtt") -> MimeTypes.TEXT_VTT
        cleanUrl.endsWith(".srt") || cleanUrl.endsWith(".srt.gz") -> MimeTypes.APPLICATION_SUBRIP
        cleanUrl.endsWith(".ass") || cleanUrl.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        cleanUrl.endsWith(".ttml") || cleanUrl.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
        // OpenSubtitles serves SRT through extensionless URLs - use SRT as default
        // since it's the dominant format from subtitle addons (OpenSubtitles, Comet).
        // SRT and VTT are similar but SRT uses comma for milliseconds (00:01:23,456)
        // while VTT uses period and requires a WEBVTT header. Using SRT avoids silent
        // parse failures when the actual content is SRT.
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}

@androidx.compose.runtime.Immutable
internal data class PlaybackBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferMs: Int,
    val prioritizeTimeOverSizeThresholds: Boolean
)

internal fun buildPlaybackBufferProfile(
    memoryClassMb: Int,
    isLowRamDevice: Boolean,
    isTvDevice: Boolean
): PlaybackBufferProfile {
    val heapMb = memoryClassMb.coerceAtLeast(256)
    val targetMb = when {
        isLowRamDevice || heapMb <= 256 -> 80
        heapMb <= 384 -> 128
        heapMb <= 512 -> 224
        heapMb <= 768 -> 288
        else -> 384
    }
    val minBufferMs = when {
        isLowRamDevice || heapMb <= 256 -> 20_000
        heapMb <= 384 -> 26_000
        heapMb <= 512 -> 34_000
        else -> 40_000
    }
    val maxBufferMs = when {
        isLowRamDevice || heapMb <= 256 -> 70_000
        heapMb <= 384 -> 95_000
        heapMb <= 512 -> 130_000
        else -> 170_000
    }
    val startBufferMs = when {
        isTvDevice && (isLowRamDevice || heapMb <= 384) -> 550
        isTvDevice -> 450
        else -> 350
    }
    val rebufferMs = when {
        isLowRamDevice || heapMb <= 256 -> 4_000
        heapMb <= 384 -> 5_000
        heapMb <= 512 -> 6_500
        else -> 8_000
    }
    // Media3 fixes this duration before track bitrates are known. Keep the existing conservative
    // limits on byte-capped devices: increasing them can crowd out forward loading on remuxes.
    // Only time-prioritized devices get the larger in-memory rewind buffer.
    val backBufferMs = when {
        isLowRamDevice || heapMb <= 256 -> 2_000
        heapMb <= 384 -> 3_000
        heapMb <= 768 -> 5_000
        else -> 20_000
    }

    return PlaybackBufferProfile(
        minBufferMs = minBufferMs,
        maxBufferMs = maxBufferMs,
        bufferForPlaybackMs = startBufferMs,
        bufferForPlaybackAfterRebufferMs = rebufferMs,
        targetBufferBytes = targetMb * 1024 * 1024,
        backBufferMs = backBufferMs,
        prioritizeTimeOverSizeThresholds = !isLowRamDevice && heapMb > 768
    )
}

private fun estimateInitialStartupTimeoutMs(
    stream: StreamSource?,
    isManualSelection: Boolean
): Long {
    var timeoutMs = if (isManualSelection) 12_000L else 6_000L
    if (stream == null) return timeoutMs

    val haystack = buildString {
        append(stream.quality)
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.addonName)
        stream.behaviorHints?.filename?.let {
            append(' ')
            append(it)
        }
    }.lowercase()

    val sizeBytes = parseSizeToBytes(stream.size)

    if (isUhdVideo(haystack)) {
        timeoutMs = timeoutMs.coerceAtLeast(if (isManualSelection) 14_000L else 7_500L)
    }
    if (haystack.contains("remux") || haystack.contains("dolby vision") || haystack.contains(" dovi")) {
        timeoutMs = timeoutMs.coerceAtLeast(if (isManualSelection) 16_000L else 9_000L)
    }

    timeoutMs = when {
        sizeBytes >= 60L * 1024 * 1024 * 1024 -> timeoutMs.coerceAtLeast(if (isManualSelection) 22_000L else 12_000L)
        sizeBytes >= 40L * 1024 * 1024 * 1024 -> timeoutMs.coerceAtLeast(if (isManualSelection) 20_000L else 11_000L)
        sizeBytes >= 30L * 1024 * 1024 * 1024 -> timeoutMs.coerceAtLeast(if (isManualSelection) 18_000L else 10_000L)
        sizeBytes >= 20L * 1024 * 1024 * 1024 -> timeoutMs.coerceAtLeast(if (isManualSelection) 16_000L else 8_500L)
        sizeBytes >= 10L * 1024 * 1024 * 1024 -> timeoutMs.coerceAtLeast(if (isManualSelection) 14_000L else 7_500L)
        else -> timeoutMs
    }

    return timeoutMs.coerceAtMost(if (isManualSelection) 24_000L else 12_000L)
}

private fun playbackErrorMessageFor(
    error: androidx.media3.common.PlaybackException,
    hasPlaybackStarted: Boolean,
    stream: StreamSource?
): PlayerMessage {
    // The Usenet server's reason is already a full sentence; don't wrap it in "... during startup".
    usenetFailureReason(error)?.let { return it }
    homeServerRefusal(error, stream)?.let { return it }
    val reason: PlayerMessage = PlayerMessage.Res(
        when (error.errorCode) {
            androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                R.string.player_err_codec_unsupported

            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT ->
                R.string.player_err_network_timeout

            androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                R.string.player_err_http_rejected

            androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                R.string.player_err_container_invalid

            else -> R.string.player_err_failed_to_play
        }
    )

    return PlayerMessage.Res(
        if (hasPlaybackStarted) {
            R.string.player_err_try_another
        } else {
            R.string.player_err_startup_try_another
        },
        listOf(reason)
    )
}

/**
 * The app's own Usenet stream server answers a failed start with the reason as text ("password
 * protected", "articles are gone from your provider"); show that instead of a generic HTTP error.
 */
private fun usenetFailureReason(error: androidx.media3.common.PlaybackException): PlayerMessage? {
    var cause: Throwable? = error
    while (cause != null) {
        if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            val uri = cause.dataSpec.uri
            if (uri.host == "127.0.0.1" && uri.path.orEmpty().startsWith("/usenet/")) {
                val text = cause.responseBody.toString(Charsets.UTF_8).trim().take(200)
                if (text.isEmpty()) return null
                val sentence = text.trimEnd('.').replaceFirstChar { it.uppercase() }
                return PlayerMessage.Res(R.string.usenet_err_player, listOf(sentence))
            }
            return null
        }
        cause = cause.cause
    }
    return null
}

/**
 * A home server that lists a title and then refuses to play it. "Try another source" is of no use
 * there: with Plex it mostly means playing away from home, which Plex asks a pass for.
 */
private fun homeServerRefusal(error: androidx.media3.common.PlaybackException, stream: StreamSource?): PlayerMessage? {
    val session = stream?.homeServerSession ?: return null
    val status = generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
    if (status != 401 && status != 403) return null
    return if (session.isPlex) {
        PlayerMessage.Res(R.string.player_err_plex_refused)
    } else {
        PlayerMessage.Res(R.string.player_err_home_server_refused, listOf(stream.addonName))
    }
}

/**
 * User-facing reason for a playback failure — unwraps the cause chain for HTTP status
 * (blocked/removed/expired/rate-limited/unavailable), decode/unsupported codecs,
 * container corruption, and network timeouts.
 */
private fun classifyPlaybackFailure(
    context: android.content.Context,
    error: androidx.media3.common.PlaybackException
): String {
    // Walk the cause chain looking for an HTTP status — the most actionable signal.
    var cause: Throwable? = error
    var httpStatus = -1
    while (cause != null && httpStatus < 0) {
        if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            httpStatus = cause.responseCode
        }
        cause = cause.cause
    }
    if (httpStatus > 0) {
        return when (httpStatus) {
            401, 403 -> context.getString(R.string.player_err_source_blocked)
            404 -> context.getString(R.string.player_err_source_removed)
            410 -> context.getString(R.string.player_err_source_expired)
            429 -> context.getString(R.string.player_err_source_rate_limited)
            in 500..599 -> context.getString(R.string.player_err_source_unavailable)
            else -> context.getString(R.string.player_err_source_status, httpStatus)
        }
    }

    val msg = buildString {
        append(error.message.orEmpty())
        append(' ')
        append(error.cause?.message.orEmpty())
    }.lowercase()
    val isDns = "unknownhost" in msg || "unable to resolve host" in msg ||
        "no address associated with hostname" in msg

    return context.getString(
        when {
            isDns -> R.string.player_err_source_offline
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                R.string.player_err_format_unsupported
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                R.string.player_err_format_unsupported
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                R.string.player_err_unplayable_content
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT ||
                error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                "timeout" in msg || "timed out" in msg || "sockettimeout" in msg ->
                R.string.player_fail_source_too_slow
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                R.string.player_err_source_rejected
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                R.string.player_err_source_rejected
            else -> R.string.player_err_playback
        }
    )
}

private fun parseSizeToBytes(sizeStr: String): Long {
    if (sizeStr.isBlank()) return 0L

    val normalized = sizeStr.uppercase()
        .replace(",", ".")
        .replace(PlayerScreenRegexes.MULTI_SPACE_REGEX, " ")
        .trim()

    val match = PlayerScreenRegexes.SIZE_REGEX.find(normalized) ?: return 0L
    val number = match.groupValues[1].toDoubleOrNull() ?: return 0L

    val multiplier = when (match.groupValues[2]) {
        "TB", "TIB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
        "GB", "GIB" -> 1024.0 * 1024.0 * 1024.0
        "MB", "MIB" -> 1024.0 * 1024.0
        "KB", "KIB" -> 1024.0
        else -> 1.0
    }
    return (number * multiplier).toLong()
}

private fun isLikelyHlsPlaybackUrl(url: String, stream: StreamSource?): Boolean {
    val urlLower = url.lowercase()
    if (urlLower.contains(".m3u8") ||
        urlLower.contains("/hls") ||
        urlLower.contains("format=hls")
    ) {
        return true
    }
    if (streamHintsDeclareHls(url, stream)) return true

    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val host = uri.host.orEmpty().lowercase()
    val path = uri.path.orEmpty().lowercase()
    val streamText = buildString {
        append(stream?.addonId.orEmpty())
        append(' ')
        append(stream?.addonName.orEmpty())
        append(' ')
        append(stream?.source.orEmpty())
        append(' ')
        append(stream?.quality.orEmpty())
    }.lowercase()

    // Sports live TV addons such as Highfly proxy the real .m3u8 behind
    // /playlist/<token>, so extension sniffing would otherwise choose the
    // progressive parser and fail with an unsupported container error.
    val looksLikeSportsPlaylist = path.startsWith("/playlist/") &&
        (host.contains("highfly") || streamText.contains("highfly") || streamText.contains("sports"))
    return looksLikeSportsPlaylist
}

private fun isLikelyHeavyStream(stream: StreamSource?): Boolean {
    if (stream == null) return false
    val text = buildString {
        append(stream.quality)
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.addonName)
        stream.behaviorHints?.filename?.let {
            append(' ')
            append(it)
        }
    }.lowercase()
    val sizeBytes = parseSizeToBytes(stream.size)
    return sizeBytes >= 20L * 1024 * 1024 * 1024 ||
        isUhdVideo(text) ||
        text.contains("remux") ||
        text.contains("dolby vision") ||
        text.contains(" dovi")
}

private fun isLikelyDolbyVisionStream(stream: StreamSource?): Boolean {
    if (stream == null) return false
    val text = buildString {
        append(stream.quality)
        append(' ')
        append(stream.source)
        append(' ')
        append(stream.addonName)
        stream.behaviorHints?.filename?.let {
            append(' ')
            append(it)
        }
    }.lowercase()
    return text.contains("dolby vision") ||
        text.contains(" dovi") ||
        text.contains(" dv ") ||
        text.contains(" dvp") ||
        text.contains("hdr10+dv")
}

private const val PLAYER_SCREEN_DIAGNOSTICS = true

/**
 * Why a source was skipped, or why none was left to switch to. A started source gets a
 * "placeholder check" line each time its status changes (pending, real, placeholder); a source
 * with no such line never reached a playable state. Warning
 * level because R8 strips Log.i/d/v from release builds. No URLs, only their host.
 */
private fun sourceFailoverLog(message: String) {
    android.util.Log.w("PlayerSourceFailover", message)
}

private fun StreamSource?.failoverSummary(): String {
    if (this == null) return "none"
    val host = runCatching { java.net.URI(url.orEmpty()).host }.getOrNull() ?: "-"
    val name = source.replace(Regex("""\s+"""), " ").take(60)
    return "[$addonId/$quality/${size.ifBlank { "-" }}/host=$host/\"$name\"]"
}

private fun playbackStartupDiag(message: String) {
    if (PLAYER_SCREEN_DIAGNOSTICS) {
        System.err.println("[PlaybackStartup] $message")
    }
}

private class PlaybackCookieJar : CookieJar {
    private val cookiesByHost = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host
        val current = cookiesByHost[host]?.toMutableList() ?: mutableListOf()
        val now = System.currentTimeMillis()

        cookies.forEach { cookie ->
            if (cookie.expiresAt <= now) return@forEach
            current.removeAll { existing ->
                existing.name == cookie.name &&
                    existing.domain == cookie.domain &&
                    existing.path == cookie.path
            }
            current.add(cookie)
        }

        if (current.isEmpty()) {
            cookiesByHost.remove(host)
        } else {
            cookiesByHost[host] = current
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val host = url.host
        val now = System.currentTimeMillis()
        val list = cookiesByHost[host]?.toMutableList() ?: return emptyList()
        val valid = list.filter { cookie -> cookie.expiresAt > now && cookie.matches(url) }
        if (valid.size != list.size) {
            if (valid.isEmpty()) {
                cookiesByHost.remove(host)
            } else {
                cookiesByHost[host] = valid.toMutableList()
            }
        }
        return valid
    }
}

private fun buildSeekPreviewCacheIdentity(
    mediaType: MediaType,
    mediaId: Int,
    seasonNumber: Int?,
    episodeNumber: Int?,
    stream: StreamSource?,
): String = buildString {
    // Bump when preview rendering changes so malformed frames from older builds are not reused.
    append("v5|")
    append(mediaType.name).append('|').append(mediaId)
    append('|').append(seasonNumber ?: 0).append('|').append(episodeNumber ?: 0)
    if (stream != null) {
        append('|').append(stream.addonId)
        append('|').append(stream.infoHash.orEmpty()).append('|').append(stream.fileIdx ?: -1)
        append('|').append(stream.behaviorHints?.videoHash.orEmpty())
        append('|').append(stream.behaviorHints?.filename.orEmpty())
        append('|').append(stream.sizeBytes ?: stream.behaviorHints?.videoSize ?: 0L)
        append('|').append(stream.source)
        if (stream.infoHash.isNullOrBlank() && stream.behaviorHints?.videoHash.isNullOrBlank()) {
            append('|').append(
                stream.preview?.let(::nativePreviewCacheIdentity) ?: stream.url
            )
        }
    }
}

@Composable
internal fun PlayerMetadataChrome(
    playerUiState: PlayerUiState,
    mediaType: MediaType,
    seasonNumber: Int?,
    episodeNumber: Int?,
    isPaused: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    // A YouTube clip picked from a title's sources shows its own name, not the title's logo and plot.
    val uiState = playerUiState.asYouTubeClipChrome()
    val displayTitle = when {
        mediaType == MediaType.TV && !uiState.episodeTitle.isNullOrBlank() -> uiState.episodeTitle
        else -> uiState.title
    }
    val metaLine = buildPlaybackBaseMetaLine(uiState, mediaType, seasonNumber, episodeNumber)
    val selectedStream = uiState.selectedStream
    val streamSizeLabel = selectedStream?.let { formatStreamSizeInGb(it) }
    val hasQualityBadges = selectedStream?.let { buildPlaybackBadges(it).isNotEmpty() } == true
    val overview = playerPauseOverview(
        mediaType, seasonNumber, episodeNumber, uiState.seasonEpisodes, uiState.overview
    )
    val logoHeight = 44.dp
    val logoWidth = 230.dp
    val chromeHeight = when {
        isPaused && overview.isNotBlank() -> 138.dp
        isPaused -> 104.dp
        else -> 86.dp
    }

    Row(
        modifier = modifier.widthIn(max = if (isPaused) 620.dp else 520.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .width(2.dp)
                .height(chromeHeight)
                .background(accentColor.copy(alpha = if (isPaused) 0.78f else 0.46f))
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.widthIn(max = if (isPaused) 560.dp else 470.dp),
            verticalArrangement = Arrangement.spacedBy(if (isPaused) 5.dp else 4.dp)
        ) {
            if (!uiState.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = uiState.logoUrl,
                    contentDescription = uiState.title,
                    alignment = Alignment.CenterStart,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(logoWidth)
                        .height(logoHeight)
                )
            } else if (displayTitle.isNotBlank()) {
                Text(
                    text = displayTitle,
                    style = ArflixTypography.sectionTitle.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!uiState.logoUrl.isNullOrBlank() && displayTitle.isNotBlank()) {
                Text(
                    text = displayTitle,
                    style = ArflixTypography.sectionTitle.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (metaLine.isNotBlank() || hasQualityBadges || !streamSizeLabel.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(max = 540.dp)
                ) {
                    var hasPreviousMetaPart = false

                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = ArflixTypography.caption.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = TextPrimary.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        hasPreviousMetaPart = true
                    }

                    if (selectedStream != null && hasQualityBadges) {
                        if (hasPreviousMetaPart) PlayerMetaSeparator()
                        PlaybackQualityBadgeRow(stream = selectedStream)
                        hasPreviousMetaPart = true
                    }

                    if (!streamSizeLabel.isNullOrBlank()) {
                        if (hasPreviousMetaPart) PlayerMetaSeparator()
                        Text(
                            text = streamSizeLabel,
                            style = ArflixTypography.caption.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = TextPrimary.copy(alpha = 0.82f),
                            maxLines = 1
                        )
                    }
                }
            }

            if (isPaused && overview.isNotBlank()) {
                Text(
                    text = overview,
                    style = ArflixTypography.body.copy(fontSize = 13.sp),
                    color = TextPrimary.copy(alpha = 0.9f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 540.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayerMetaSeparator() {
    Text(
        text = "|",
        style = ArflixTypography.caption.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        ),
        color = TextPrimary.copy(alpha = 0.45f),
        maxLines = 1
    )
}

@Composable
private fun buildPlaybackBaseMetaLine(
    uiState: PlayerUiState,
    mediaType: MediaType,
    seasonNumber: Int?,
    episodeNumber: Int?
): String {
    val parts = mutableListOf<String>()
    if (mediaType == MediaType.TV) {
        seasonNumber?.let { parts.add(stringResource(R.string.season, it)) }
        episodeNumber?.let { parts.add(stringResource(R.string.episode, it)) }
    } else {
        uiState.releaseYear?.trim()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    }

    return parts.distinct().joinToString(" | ")
}

private fun formatStreamSizeInGb(stream: StreamSource): String? {
    val bytes = sequenceOf(
        parseSizeToBytes(stream.size),
        parseSizeToBytes(stream.source),
        parseSizeToBytes(stream.description.orEmpty()),
        parseSizeToBytes(stream.behaviorHints?.filename.orEmpty()),
        parseSizeToBytes(stream.quality),
        stream.sizeBytes ?: 0L,
        stream.behaviorHints?.videoSize ?: 0L
    ).firstOrNull { it > 0L } ?: return null

    return String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
}

private fun subtitleMatchScore(streamSource: String, subtitle: Subtitle): Int {
    if (subtitle.isEmbedded) return 100
    return weightedSubtitleScore(streamSource, subtitle.id)
}

private object PlayerScreenRegexes {
    val BRACKET_REGEX = Regex("^\\[[^]]+]")
    val MULTI_SPACE_REGEX = Regex("\\s+")
    val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(TIB|GIB|MIB|KIB|TB|GB|MB|KB)""")
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerSubtitleSettingsPanel(
    selectedRow: Int,
    syncOffsetMs: Long,
    sizePct: Int,
    verticalPct: Int,
    onRowSelect: (Int) -> Unit,
    onOffsetDecrease: () -> Unit,
    onOffsetIncrease: () -> Unit,
    onSizeDecrease: () -> Unit,
    onSizeIncrease: () -> Unit,
    onVerticalDecrease: () -> Unit,
    onVerticalIncrease: () -> Unit,
    bilingualValue: String = "",
    onBilingualPrevious: (() -> Unit)? = null,
    onBilingualNext: (() -> Unit)? = null,
    onOpenBilingualSettings: (() -> Unit)? = null,
) {
    val accent = LocalAccentColorOverride.current ?: Color.White

    val absMs = if (syncOffsetMs < 0) -syncOffsetMs else syncOffsetMs
    val offsetLabel = if (syncOffsetMs == 0L) "0.0s"
    else "${if (syncOffsetMs > 0) "+" else "-"}${absMs / 1000}.${(absMs % 1000) / 100}s"

    Column(
        modifier = Modifier
            .width(280.dp)
            .background(Color.Black.copy(alpha = 0.92f), RoundedCornerShape(16.dp))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.subtitle_settings_title),
            style = ArflixTypography.sectionTitle.copy(fontSize = 16.sp),
            color = Color.White,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        PlayerSubtitleSettingRow(
            label = stringResource(R.string.subtitle_delay),
            value = offsetLabel,
            selected = selectedRow == 0,
            accent = accent,
            onClick = { onRowSelect(0) },
            onDecrease = onOffsetDecrease,
            onIncrease = onOffsetIncrease
        )
        PlayerSubtitleSettingRow(
            label = stringResource(R.string.subtitle_size_label),
            value = "${sizePct}%",
            selected = selectedRow == 1,
            accent = accent,
            onClick = { onRowSelect(1) },
            onDecrease = onSizeDecrease,
            onIncrease = onSizeIncrease
        )
        PlayerSubtitleSettingRow(
            label = stringResource(R.string.subtitle_vertical_position),
            value = "${verticalPct}%",
            selected = selectedRow == 2,
            accent = accent,
            onClick = { onRowSelect(2) },
            onDecrease = onVerticalDecrease,
            onIncrease = onVerticalIncrease
        )
        if (onOpenBilingualSettings != null) {
            PlayerSubtitleSettingRow(
                label = com.arflix.tv.ui.screens.player.subtitles.bilingual.bt("Subtitles in two languages"),
                value = bilingualValue,
                selected = selectedRow == 3,
                accent = accent,
                onClick = {
                    onRowSelect(3)
                    onOpenBilingualSettings()
                },
                onValueClick = onOpenBilingualSettings,
                onDecrease = { onBilingualPrevious?.invoke() },
                onIncrease = { onBilingualNext?.invoke() },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerSubtitleSettingRow(
    label: String,
    value: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onValueClick: (() -> Unit)? = null,
) {
    val rowBg = if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent
    val valueColor = if (selected) accent else Color.White

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = ArflixTypography.label.copy(fontWeight = FontWeight.Normal),
            color = Color.White.copy(alpha = 0.55f)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDecrease
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "−",
                    style = ArflixTypography.body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
            Text(
                text = value,
                style = ArflixTypography.body.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                color = valueColor,
                modifier = if (onValueClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onValueClick
                    )
                } else {
                    Modifier
                }
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onIncrease
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    style = ArflixTypography.body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}

private fun guessCastMimeType(url: String): String = when {
    url.contains(".m3u8", ignoreCase = true) -> "application/x-mpegURL"
    url.contains(".mpd", ignoreCase = true)  -> "application/dash+xml"
    else                                     -> "video/mp4"
}
