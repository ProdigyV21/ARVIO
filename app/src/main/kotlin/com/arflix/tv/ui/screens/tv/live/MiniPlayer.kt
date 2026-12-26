@file:Suppress("UnsafeOptInUsageError")

package com.arflix.tv.ui.screens.tv.live

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.List
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.util.formatGenreName
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.delay

internal enum class LiveTvMiniPlayerLayout {
    STANDARD,
    PORTRAIT_STACKED,
    LANDSCAPE_COMPACT,
}

internal enum class MiniPlayerVideoSizeMode {
    STANDARD,
    FULL_WIDTH_16_9,
    LANDSCAPE_COMPACT,
}

internal fun miniPlayerVideoSizeMode(
    compact: Boolean,
    landscapeCompact: Boolean,
): MiniPlayerVideoSizeMode = when {
    landscapeCompact -> MiniPlayerVideoSizeMode.LANDSCAPE_COMPACT
    compact -> MiniPlayerVideoSizeMode.FULL_WIDTH_16_9
    else -> MiniPlayerVideoSizeMode.STANDARD
}

internal data class LandscapePhoneMiniPlayerSpec(
    val videoWidthDp: Int,
    val videoHeightDp: Int,
    val outerVerticalPaddingDp: Int,
    val showDescription: Boolean,
    val showNextProgramme: Boolean,
) {
    val totalHeightDp: Int = videoHeightDp + outerVerticalPaddingDp
}

internal fun landscapePhoneMiniPlayerSpec(): LandscapePhoneMiniPlayerSpec =
    LandscapePhoneMiniPlayerSpec(
        videoWidthDp = 180,
        videoHeightDp = 101,
        outerVerticalPaddingDp = 14,
        showDescription = false,
        showNextProgramme = false,
    )

internal fun liveTvMiniPlayerLayout(
    isTouchDevice: Boolean,
    availableWidthDp: Int,
    availableHeightDp: Int,
): LiveTvMiniPlayerLayout = when {
    !isTouchDevice -> LiveTvMiniPlayerLayout.STANDARD
    availableWidthDp > availableHeightDp && availableHeightDp < 600 ->
        LiveTvMiniPlayerLayout.LANDSCAPE_COMPACT
    availableWidthDp < 600 -> LiveTvMiniPlayerLayout.PORTRAIT_STACKED
    else -> LiveTvMiniPlayerLayout.STANDARD
}

internal fun landscapeCompactGuideHeightDp(
    availableHeightDp: Int,
    screenHeaderHeightDp: Int = 60,
    miniPlayerContainerPaddingDp: Int = 16,
): Int = (availableHeightDp - screenHeaderHeightDp - miniPlayerContainerPaddingDp -
    landscapePhoneMiniPlayerSpec().totalHeightDp).coerceAtLeast(0)


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MiniPlayerRow(
    exoPlayer: ExoPlayer,
    channel: EnrichedChannel?,
    clockTickMillis: Long,
    nowNext: IptvNowNext?,
    favoriteSet: Set<String>,
    onFavoriteToggle: (String) -> Unit,
    onFullscreenClick: (() -> Unit)? = null,
    onProgrammeGuideClick: (() -> Unit)? = null,
    variantCount: Int = 1,
    onOpenVariants: (() -> Unit)? = null,
    compact: Boolean = false,
    landscapeCompact: Boolean = false,
    playerActive: Boolean = true,
    focusedProgramme: Pair<EnrichedChannel, IptvProgram>? = null,
    onVideoBoundsPositioned: ((Rect) -> Unit)? = null,
    modifier: Modifier = Modifier,
    focusedProgrammeProvider: (() -> Pair<EnrichedChannel, IptvProgram>?)? = null,
    focusedChannelProvider: (() -> Pair<EnrichedChannel, IptvNowNext?>?)? = null,
    videoOnly: Boolean = false,
    /** Whether the channel plays, is still loading or failed; read in the preview only. */
    status: () -> LivePreviewStatus = { LivePreviewStatus.PLAYING },
) {
    val drawerTranslation = LocalLiveDrawerTranslation.current
    // Read rapidly changing programme focus here, not in the surrounding guide.
    val displayedProgramme = focusedProgrammeProvider?.invoke() ?: focusedProgramme
    // Browsing a channel without EPG still has useful metadata. Keep preview
    // selection separate from the channel attached to the video player.
    val focusedChannel = focusedChannelProvider?.invoke()
    val infoChannel = displayedProgramme?.first ?: focusedChannel?.first ?: channel
    val infoNowNext = if (focusedChannel != null) focusedChannel.second else nowNext
    val infoVariantCount = if (infoChannel?.id == channel?.id) variantCount else 1
    val onInfoVariants = onOpenVariants.takeIf { infoChannel?.id == channel?.id }
    val drawerDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    if (videoOnly) {
        VideoCard(exoPlayer = exoPlayer, channel = channel, compact = true, playerActive = playerActive, status = status,
            onFullscreenClick = onFullscreenClick, onVideoBoundsPositioned = onVideoBoundsPositioned,
            modifier = modifier.fillMaxWidth())
        return
    }
    if (landscapeCompact) {
        val spec = landscapePhoneMiniPlayerSpec()
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            VideoCard(
                exoPlayer = exoPlayer,
                channel = channel,
                landscapeCompact = true,
                playerActive = playerActive,
                status = status,
                onFullscreenClick = onFullscreenClick,
                onVideoBoundsPositioned = onVideoBoundsPositioned,
            )
            InfoColumn(
                focusedProgramme = displayedProgramme,
                channel = infoChannel,
                clockTickMillis = clockTickMillis,
                nowNext = infoNowNext,
                isFavorite = channel?.id?.let { it in favoriteSet } == true,
                onFavoriteToggle = onFavoriteToggle,
                variantCount = infoVariantCount,
                onOpenVariants = onInfoVariants,
                landscapeCompact = true,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = spec.videoHeightDp.dp),
            )
        }
    } else if (compact) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VideoCard(
                exoPlayer = exoPlayer,
                channel = channel,
                compact = true,
                playerActive = playerActive,
                status = status,
                onFullscreenClick = onFullscreenClick,
                onVideoBoundsPositioned = onVideoBoundsPositioned,
                modifier = Modifier.fillMaxWidth(),
            )
            InfoColumn(
                focusedProgramme = displayedProgramme,
                channel = infoChannel,
                clockTickMillis = clockTickMillis,
                nowNext = infoNowNext,
                isFavorite = channel?.id?.let { it in favoriteSet } == true,
                onFavoriteToggle = onFavoriteToggle,
                variantCount = infoVariantCount,
                onOpenVariants = onInfoVariants,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 14.dp, top = 1.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val programme = displayedProgramme?.second ?: infoNowNext?.now
            GuideProgrammeSummary(infoChannel, programme,
                Modifier.weight(1f).then(
                    if (programme?.title.isNullOrBlank()) Modifier.heightIn(min = LiveDims.MiniPlayerHeight)
                    else Modifier.height(LiveDims.MiniPlayerHeight)
                ))
            VideoCard(
                exoPlayer = exoPlayer,
                channel = channel,
                playerActive = playerActive,
                status = status,
                onFullscreenClick = onFullscreenClick,
                onVideoBoundsPositioned = onVideoBoundsPositioned,
                modifier = Modifier.graphicsLayer { translationX = drawerDirection * drawerTranslation() },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideProgrammeSummary(
    channel: EnrichedChannel?, programme: IptvProgram?, modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (channel != null) ChannelLogo(
                channel = channel,
                size = 60.dp,
                modifier = Modifier.size(60.dp, 24.dp),
                contentPadding = 0.dp,
                showPlaceholder = false,
            )
            Text(listOfNotNull(channel?.name, channel?.quality?.takeIf { it != Quality.UNKNOWN }?.label).joinToString(" · "),
                color = LiveColors.FgDim, fontSize = 13.sp, lineHeight = 15.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Text(liveProgrammeTitle(programme?.title, channel?.name, stringResource(R.string.live_empty_no_programme)),
            color = LiveColors.Fg, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold,
            maxLines = if (programme?.title.isNullOrBlank()) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("live-programme-title"))
        Text(listOfNotNull(programme?.let(::formatTimeWindow),
            channel?.genre?.name?.let(::formatGenreName), remainingLabel(programme).takeIf(String::isNotBlank)).joinToString("  ·  "),
            color = LiveColors.FgDim, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // How far into the programme we are, for anything on air now.
        val played = programme?.let { liveProgrammeProgress(it, System.currentTimeMillis()) } ?: 0f
        if (played > 0f) {
            val accent = liveAccent()
            Box(Modifier.width(220.dp).height(3.dp).testTag("live-programme-progress").drawBehind {
                val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                drawRoundRect(accent.copy(alpha = 0.18f), cornerRadius = radius)
                drawRoundRect(accent.copy(alpha = 0.9f), size = size.copy(width = size.width * played), cornerRadius = radius)
            })
        }
        // A wrapping channel fallback needs only its content height. A weighted
        // description here would expand the preview and consume the guide below.
        val description = programme?.description.orEmpty()
        if (!programme?.title.isNullOrBlank() || description.isNotBlank()) {
            Text(description, color = LiveColors.Fg, fontSize = 13.sp, lineHeight = 17.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = if (programme?.title.isNullOrBlank()) Modifier else Modifier.weight(1f))
        }
    }
}

/** The preview on the TV page; it fills the place it gets. */
@Composable
internal fun GuidePreviewVideo(
    exoPlayer: ExoPlayer, channel: EnrichedChannel?, playerActive: Boolean, status: () -> LivePreviewStatus,
) = VideoCard(exoPlayer, channel, playerActive = playerActive, status = status, showLiveBug = false, modifier = Modifier.fillMaxSize())

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VideoCard(
    exoPlayer: ExoPlayer,
    channel: EnrichedChannel?,
    compact: Boolean = false,
    landscapeCompact: Boolean = false,
    playerActive: Boolean = true,
    status: () -> LivePreviewStatus = { LivePreviewStatus.PLAYING },
    onFullscreenClick: (() -> Unit)? = null,
    onVideoBoundsPositioned: ((Rect) -> Unit)? = null,
    showLiveBug: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val deviceType = LocalDeviceType.current
    val isTouchDevice = deviceType.isTouchDevice()
    val landscapeSpec = if (landscapeCompact) landscapePhoneMiniPlayerSpec() else null
    val sizeMode = miniPlayerVideoSizeMode(compact, landscapeCompact)

    val playerAlpha by animateFloatAsState(
        targetValue = if (playerActive) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "mini-player-fade",
    )

    Box(
        modifier = modifier
            .then(
                when {
                    sizeMode == MiniPlayerVideoSizeMode.LANDSCAPE_COMPACT -> Modifier.size(
                        requireNotNull(landscapeSpec).videoWidthDp.dp,
                        landscapeSpec.videoHeightDp.dp,
                    )
                    sizeMode == MiniPlayerVideoSizeMode.FULL_WIDTH_16_9 ->
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    else -> Modifier.size(LiveDims.MiniPlayerWidth, LiveDims.MiniPlayerHeight)
                }
            )
            .then(
                if (onVideoBoundsPositioned != null) {
                    Modifier.onGloballyPositioned { coords ->
                        onVideoBoundsPositioned(coords.boundsInRoot())
                    }
                } else {
                    Modifier
                }
            )
            .clickable(enabled = isTouchDevice && onFullscreenClick != null) {
                onFullscreenClick?.invoke()
            }
            .clip(RoundedCornerShape(LiveDims.VideoRadius))
            .background(LiveColors.PanelDeep),
    ) {
        // Fallback brand gradient while video is loading or channel is null.
        if (channel == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(LiveColors.Panel, LiveColors.Bg),
                        )
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(LiveColors.Panel, LiveColors.Bg),
                        )
                    ),
            )
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        if (playerActive) {
                            this.player = exoPlayer
                        }
                        useController = false
                        setKeepContentOnPlayerReset(true)
                    }
                },
                update = { view ->
                    if (playerActive) {
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    } else {
                        if (view.player != null) {
                            view.player = null
                        }
                    }
                },
                onRelease = { view ->
                    if (view.player === exoPlayer) {
                        view.player = null
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = playerAlpha
                    },
            )
            if (showLiveBug) LiveBug(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .graphicsLayer {
                        alpha = playerAlpha
                    },
            )
            if (playerActive) PreviewStatus(status(), Modifier.align(Alignment.Center))
        }

        if (isTouchDevice && onFullscreenClick != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onFullscreenClick.invoke() },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { onFullscreenClick.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.FitScreen,
                    contentDescription = stringResource(R.string.live_cd_fullscreen),
                    tint = Color.White,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

enum class LivePreviewStatus { PLAYING, LOADING, FAILED }

internal fun livePreviewStatus(isBuffering: Boolean, diagnostic: PlaybackDiagnostic?): LivePreviewStatus = when {
    isBuffering -> LivePreviewStatus.LOADING
    diagnostic?.severity == PlaybackDiagnosticSeverity.Error -> LivePreviewStatus.FAILED
    else -> LivePreviewStatus.PLAYING
}

/** Covers the last picture of the previous channel (and the LIVE badge) once a channel has failed. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PreviewStatus(status: LivePreviewStatus, modifier: Modifier = Modifier) {
    if (status == LivePreviewStatus.FAILED) {
        Box(Modifier.fillMaxSize().background(LiveColors.PanelDeep), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.live_diag_playback_failed), color = LiveColors.FgDim, fontSize = 13.sp)
        }
    } else {
        PreviewLoadingLabel(status == LivePreviewStatus.LOADING, modifier)
    }
}

/**
 * Says that the channel is still loading, so a slow or dead one is not just a black picture.
 * Text instead of a ring: a ring would redraw the whole guide on every frame.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PreviewLoadingLabel(loading: Boolean, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        shown = false
        slow = false
        if (!loading) return@LaunchedEffect
        delay(PreviewLoadingRevealMs)
        shown = true
        delay(PlayerBufferingSlowMs - PreviewLoadingRevealMs)
        slow = true
    }
    if (shown) Text(
        text = stringResource(if (slow) R.string.live_player_slow else R.string.live_player_loading),
        color = Color.White,
        fontSize = 13.sp,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** A normal zap is faster than this and shows no label. */
private const val PreviewLoadingRevealMs = 800L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveBug(modifier: Modifier = Modifier) {
    // A steady dot: a pulsing one redrew the whole guide 60 times a second while
    // nothing else moved, which kept weak TV GPUs busy and made scrolling stutter.
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xAA000000))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(LiveColors.LiveRed, CircleShape),
        )
        Text(
            text = stringResource(R.string.live_badge_live),
            style = LiveType.Badge.copy(color = Color.White),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoColumn(
    focusedProgramme: Pair<EnrichedChannel, IptvProgram>? = null,
    channel: EnrichedChannel?,
    clockTickMillis: Long,
    nowNext: IptvNowNext?,
    isFavorite: Boolean,
    onFavoriteToggle: (String) -> Unit,
    variantCount: Int,
    onOpenVariants: (() -> Unit)?,
    landscapeCompact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val landscapeSpec = if (landscapeCompact) landscapePhoneMiniPlayerSpec() else null
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (landscapeCompact) 5.dp else 8.dp),
    ) {
        if (focusedProgramme != null) {
            val (focusedChannel, programme) = focusedProgramme
            Text(focusedChannel.source.name, style = LiveType.SectionTag.copy(color = LiveColors.FgDim))
            Text("${formatClock(programme.startUtcMillis)} - ${formatClock(programme.endUtcMillis)}", style = LiveType.TimeMono.copy(color = LiveColors.FgDim))
            Text(liveProgrammeTitle(programme.title, focusedChannel.name, stringResource(R.string.live_empty_no_programme)),
                style = LiveType.CellTitle.copy(color = LiveColors.Fg),
                maxLines = if (programme.title.isBlank()) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("live-programme-title"))
            programme.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = LiveType.BodySynopsis.copy(color = LiveColors.FgDim), maxLines = if (landscapeCompact) 1 else 3, overflow = TextOverflow.Ellipsis)
            }
            return@Column
        }
        ChannelIdentityRow(channel = channel, variantCount = variantCount, onOpenVariants = onOpenVariants)
        NowCard(
            channel = channel,
            clockTickMillis = clockTickMillis,
            nowNext = nowNext,
            landscapeCompact = landscapeCompact,
        )
        if (landscapeSpec?.showNextProgramme != false) {
            NextRow(nowNext = nowNext)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelIdentityRow(
    channel: EnrichedChannel?,
    variantCount: Int,
    onOpenVariants: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (channel != null) {
            ChannelLogo(channel = channel, size = 30.dp)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                if (channel.genre.name.isNotBlank()) {
                    Text(
                        text = formatGenreName(channel.genre.name),
                        style = LiveType.SectionTag.copy(color = LiveColors.FgMute),
                    )
                }
                Text(
                    text = channel.name,
                    style = LiveType.ChannelName.copy(color = LiveColors.Fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (channel.quality == Quality.K4) {
                        QualityBadge(channel.quality)
                    }
                    if (variantCount > 1) {
                        SourceBadge(variantCount, onOpenVariants)
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(LiveColors.Panel),
            )
            Text(
                text = "—",
                style = LiveType.ChannelName.copy(color = LiveColors.FgMute),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceBadge(count: Int, onOpenVariants: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LiveColors.Panel)
            .then(if (onOpenVariants != null) Modifier.clickable { onOpenVariants() } else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(stringResource(R.string.live_label_sources, count), style = LiveType.Badge.copy(color = liveAccent()))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QualityBadge(q: Quality) {
    if (q == Quality.UNKNOWN) return
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LiveColors.Panel)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(q.label, style = LiveType.Badge.copy(color = LiveColors.Fg))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LangBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LiveColors.Panel)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text.uppercase(), style = LiveType.Badge.copy(color = LiveColors.FgDim))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NowCard(
    channel: EnrichedChannel?,
    clockTickMillis: Long,
    nowNext: IptvNowNext?,
    landscapeCompact: Boolean = false,
) {
    val now = nowNext?.now
    val landscapeSpec = if (landscapeCompact) landscapePhoneMiniPlayerSpec() else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = 0.dp,
                vertical = if (landscapeCompact) 5.dp else 8.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (landscapeCompact) 2.dp else 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.live_badge_now), style = LiveType.SectionTag.copy(color = liveAccent()))
            Text(
                text = formatTimeWindow(now),
                style = LiveType.TimeMono.copy(color = LiveColors.Fg),
            )
            Spacer(Modifier.weight(1f))
            val remaining = remainingLabel(now)
            if (remaining.isNotBlank()) {
                Text(
                    text = remaining,
                    style = LiveType.TimeMono.copy(color = liveAccent()),
                )
            }
        }
        Text(
            text = liveProgrammeTitle(now?.title, channel?.name, stringResource(R.string.live_empty_no_programme)),
            style = LiveType.ProgramTitle.copy(color = LiveColors.Fg),
            maxLines = if (now?.title.isNullOrBlank()) Int.MAX_VALUE else if (landscapeCompact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("live-programme-title"),
        )
        val description = now?.description
        if (landscapeSpec?.showDescription != false && !description.isNullOrBlank()) {
            Text(
                text = description,
                style = LiveType.BodySynopsis.copy(color = LiveColors.FgDim),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val progress = progressOf(now?.takeIf { clockTickMillis >= 0L })
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = liveAccent(),
                trackColor = LiveColors.Panel,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NextRow(nowNext: IptvNowNext?) {
    val next = nowNext?.next ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.live_badge_next), style = LiveType.SectionTag.copy(color = LiveColors.FgMute))
        Text(
            text = formatClock(next.startUtcMillis),
            style = LiveType.TimeMono.copy(color = LiveColors.FgDim),
        )
        Text(
            text = next.title,
            style = LiveType.CellTitle.copy(color = LiveColors.FgDim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun formatTimeWindow(p: IptvProgram?): String {
    if (p == null) return "—"
    return "${formatClock(p.startUtcMillis)} – ${formatClock(p.endUtcMillis)}"
}

internal fun formatClock(utcMillis: Long): String {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = utcMillis
    return "%02d:%02d".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
}

internal fun remainingLabel(p: IptvProgram?): String {
    if (p == null) return ""
    val now = System.currentTimeMillis()
    if (now !in p.startUtcMillis..p.endUtcMillis) return ""
    val minsLeft = ((p.endUtcMillis - now) / 60_000L).coerceAtLeast(0L)
    return if (minsLeft >= 60) "${minsLeft / 60}h ${minsLeft % 60}m left" else "${minsLeft}m left"
}

internal fun progressOf(p: IptvProgram?): Float? {
    if (p == null) return null
    val span = (p.endUtcMillis - p.startUtcMillis).toFloat()
    if (span <= 0f) return null
    val done = (System.currentTimeMillis() - p.startUtcMillis).toFloat()
    return (done / span).coerceIn(0f, 1f)
}
