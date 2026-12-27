package com.arflix.tv.ui.screens.settings

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.LocalSettingToReveal
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.appBackgroundDark
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MobileSettingsLayout(
    page: String,
    /** The setting on [page] a link leads to. */
    settingToReveal: String? = null,
    onNavigate: (String) -> Unit,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    onSwitchProfile: () -> Unit,
    onFind: () -> Unit,
    openChoice: (Int) -> Unit,
    openUiModeWarningDialog: () -> Unit,
    openQualityFiltersModal: () -> Unit,
    onSubtitleAiModelClick: () -> Unit,
    onSubtitleAiApiKeyClick: () -> Unit,
    onSubtitleAiQrClick: () -> Unit,
    onAddIptvClick: () -> Unit,
    onConfigureStalkerClick: () -> Unit = {},
    onAddCatalogClick: () -> Unit,
    onImportCatalogPackClick: () -> Unit,
    onAddHomeServerClick: () -> Unit,
    onOpenSourceMenu: (SourceMenuTarget) -> Unit,
    onRemoveCatalogs: (List<CatalogConfig>) -> Unit,
    onAddCustomAddonClick: () -> Unit,
    onBrowseCommunityAddonsClick: () -> Unit,
    openCustomUserAgentDialog: () -> Unit = {},
    openCustomPosterDialog: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {}
) {
    val backTarget = MobilePages.parentOf(page)
    val progressAnimatable = remember { Animatable(0f) }
    val exitOffsetAnimatable = remember { Animatable(0f) }
    val exitAlphaAnimatable = remember { Animatable(1f) }
    var isPredictiveBackActive by remember { mutableStateOf(false) }
    var isPredictiveBackCommitted by remember { mutableStateOf(false) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }

    val targetX = screenWidthPx

    PredictiveBackHandler(enabled = page != MobilePages.MAIN) { progressFlow ->
        try {
            isPredictiveBackActive = true
            isPredictiveBackCommitted = false
            progressFlow.collect { backEvent ->
                swipeEdge = backEvent.swipeEdge
                if (backTarget == MobilePages.MAIN) progressAnimatable.snapTo(backEvent.progress)
            }
            // The main page lies underneath, so a page behind another one just changes places.
            if (backTarget != MobilePages.MAIN) {
                onNavigate(backTarget)
                return@PredictiveBackHandler
            }
            // User completed back gesture (committed).
            // Smoothly glide off-screen to the right and fade out BEFORE calling onNavigate(backTarget),
            // so the card never snaps back to full size / sticks to the screen!
            coroutineScope {
                launch {
                    exitOffsetAnimatable.animateTo(
                        targetValue = targetX,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    exitAlphaAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    progressAnimatable.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
            }
            isPredictiveBackCommitted = true
            onNavigate(backTarget)
        } catch (e: CancellationException) {
            // User cancelled gesture by dragging back to screen edge.
            // Run spring reset inside NonCancellable so coroutine cancellation does not abort it.
            withContext(NonCancellable) {
                try {
                    progressAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                } finally {
                    isPredictiveBackActive = false
                    isPredictiveBackCommitted = false
                    exitOffsetAnimatable.snapTo(0f)
                    exitAlphaAnimatable.snapTo(1f)
                }
            }
        } finally {
            isPredictiveBackActive = false
            progressAnimatable.snapTo(0f)
            if (!isPredictiveBackCommitted) {
                exitOffsetAnimatable.snapTo(0f)
                exitAlphaAnimatable.snapTo(1f)
            }
        }
    }

    val backProgress = progressAnimatable.value
    val subPageScale = 1f - (backProgress * 0.10f)
    val cornerRadius = (backProgress * 28).dp
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    val maxShiftDp = 8.dp
    val subPageXOffset = maxShiftDp * (direction * backProgress)

    var lastSubPage by remember { mutableStateOf(if (page != MobilePages.MAIN) page else "") }
    val displayedSubPage = if (page != MobilePages.MAIN) page else lastSubPage
    LaunchedEffect(page) {
        if (page != MobilePages.MAIN) {
            lastSubPage = page
            isPredictiveBackActive = false
            isPredictiveBackCommitted = false
            progressAnimatable.snapTo(0f)
            exitOffsetAnimatable.snapTo(0f)
            exitAlphaAnimatable.snapTo(1f)
        } else {
            isPredictiveBackActive = false
            progressAnimatable.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (page != MobilePages.MAIN && isPredictiveBackActive && backProgress > 0f) {
                        val bgScale = 0.95f + (backProgress * 0.05f)
                        scaleX = bgScale
                        scaleY = bgScale
                        alpha = 0.7f + (backProgress * 0.3f)
                    }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings),
                    style = ArflixTypography.heroTitle.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            MobileSettingsMainList(
                summaryOf = { mobileEntrySummary(it, uiState, BuildConfig.VERSION_NAME) },
                bottomInset = LocalBottomBarInset.current,
                onFind = onFind,
                onOpen = onNavigate,
            )
        }

        if (page != MobilePages.MAIN && isPredictiveBackActive && backProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f * (1f - backProgress)))
            )
        }

        AnimatedVisibility(
            visible = page != MobilePages.MAIN,
            enter = fadeIn(tween(200)) + slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it },
            exit = if (isPredictiveBackCommitted) {
                ExitTransition.None
            } else {
                fadeOut(tween(250, easing = FastOutSlowInEasing)) + slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (page == MobilePages.MAIN && isPredictiveBackCommitted) {
                            alpha = 0f
                            translationX = targetX
                        } else if (isPredictiveBackActive) {
                            scaleX = subPageScale
                            scaleY = subPageScale
                            translationX = subPageXOffset.toPx() + exitOffsetAnimatable.value
                            alpha = exitAlphaAnimatable.value
                            shape = RoundedCornerShape(cornerRadius)
                            clip = cornerRadius > 0.dp
                            shadowElevation = (backProgress * 16).dp.toPx()
                        }
                    }
                    .background(appBackgroundDark())
                    // The main settings list stays composed underneath this page,
                    // and an opaque background hides it without stopping a touch.
                    // A tap that lands anywhere this page has no control - the gap
                    // under a heading, the space beside a row, the empty area below
                    // a short list - therefore reached whatever sat at the same
                    // spot in the list below, which starts with the app language
                    // row. Opening a sub-page and tapping just under its heading
                    // opened the language picker. Swallow what no child of this
                    // page took; children are hit first, so nothing here loses a
                    // tap it would otherwise have received.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 8.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.IconButton(onClick = { onNavigate(backTarget) }, modifier = Modifier.size(48.dp)) { Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = TextPrimary,
                        modifier = Modifier.size(24.dp)
                    ) }
                    Text(
                        text = mobileCategoryTitle(displayedSubPage),
                        style = ArflixTypography.heroTitle.copy(fontSize = 20.sp),
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                CompositionLocalProvider(LocalSettingToReveal provides settingToReveal) {
                    MobileSettingsSubPage(
                        page = displayedSubPage,
                        onNavigate = onNavigate,
                        uiState = uiState,
                        viewModel = viewModel,
                        stremioAddons = stremioAddons,
                        onSwitchProfile = onSwitchProfile,
                        rowActions = MobileRowActions(
                            openPage = onNavigate,
                            openChoice = openChoice,
                            openAssistant = onNavigateToAssistant,
                            switchProfile = onSwitchProfile,
                            openQualityFilters = openQualityFiltersModal,
                            openUiMode = openUiModeWarningDialog,
                            openUserAgent = openCustomUserAgentDialog,
                            openCustomPoster = openCustomPosterDialog,
                            openAiModel = onSubtitleAiModelClick,
                            openAiKey = onSubtitleAiApiKeyClick,
                            openAiQr = onSubtitleAiQrClick,
                        ),
                        openChoice = openChoice,
                        onAddIptvClick = onAddIptvClick,
                        onConfigureStalkerClick = onConfigureStalkerClick,
                        onAddCatalogClick = onAddCatalogClick,
                        onImportCatalogPackClick = onImportCatalogPackClick,
                        onAddHomeServerClick = onAddHomeServerClick,
                        onOpenSourceMenu = onOpenSourceMenu,
                        onRemoveCatalogs = onRemoveCatalogs,
                        onAddCustomAddonClick = onAddCustomAddonClick,
                        onBrowseCommunityAddonsClick = onBrowseCommunityAddonsClick,
                        onConnectTrakt = { viewModel.startTraktAuth() },
                        onCancelTrakt = { viewModel.cancelTraktAuth() },
                        onDisconnectTrakt = onDisconnectTrakt,
                        onConnectMdbList = { viewModel.startMdbListAuth() },
                        onCancelMdbList = { viewModel.cancelMdbListAuth() },
                        onDisconnectMdbList = { viewModel.disconnectMdbList() },
                        onConnectSimkl = { viewModel.startSimklAuth() },
                        onCancelSimkl = { viewModel.cancelSimklAuth() },
                        onDisconnectSimkl = { viewModel.disconnectSimkl() }
                    )
                }
            }
        }
    }
}

/**
 * Maps a stable mobile-settings page navigation key (kept in English so the
 * `when (page)` routing stays stable) to its localized display title.
 */
@Composable
internal fun mobileCategoryTitle(page: String): String = mobilePageTitle(page)?.let { stringResource(it) } ?: page

/** Name of a page of the phone layout; null for a page that is called what its id says. */
internal fun mobilePageTitle(page: String): Int? = when (page) {
    MobilePages.TRACKING -> R.string.settings_tracking_integrations
    MobilePages.CLOUD -> R.string.settings_arvio_cloud
    MobilePages.CHANNEL_GROUPS -> R.string.settings_iptv_categories
    MobilePages.USENET -> R.string.usenet_title
    else -> MobilePages.sectionOf(page)?.let(::tvSectionTitleRes)
}
