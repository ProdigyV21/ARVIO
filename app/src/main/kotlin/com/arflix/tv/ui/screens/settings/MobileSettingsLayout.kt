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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Widgets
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.LocalSettingToReveal
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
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
    openContentLanguagePicker: () -> Unit,
    openSubtitlePicker: () -> Unit,
    openSecondarySubtitlePicker: () -> Unit = {},
    openAudioLanguagePicker: () -> Unit,
    openSecondaryAudioPicker: () -> Unit,
    openDnsProviderPicker: () -> Unit,
    openUiModeWarningDialog: () -> Unit,
    openQualityFiltersModal: () -> Unit,
    onSubtitleAiModelClick: () -> Unit,
    onSubtitleAiApiKeyClick: () -> Unit,
    onSubtitleAiQrClick: () -> Unit,
    onAddIptvClick: () -> Unit,
    onConfigureStalkerClick: () -> Unit = {},
    onEditIptvClick: (Int) -> Unit,
    onAddStalkerPortal: () -> Unit = {},
    onEditStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    onAddCatalogClick: () -> Unit,
    onImportCatalogPackClick: () -> Unit,
    onRenameCatalogClick: (CatalogConfig) -> Unit,
    onDeleteCatalogClick: (CatalogConfig) -> Unit,
    onConnectHomeServerClick: () -> Unit,
    onConnectPlexHomeServerClick: () -> Unit,
    onAddCustomAddonClick: () -> Unit,
    onBrowseCommunityAddonsClick: () -> Unit,
    openCustomUserAgentDialog: () -> Unit = {},
    openCustomPosterDialog: () -> Unit = {},
    onNavigateToTelegram: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onDisconnectCloud: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {}
) {
    // Every phone sub-page is opened from the main list and goes back to it. The
    // categories list is the one exception: it is opened from the TV sources page,
    // so sending Back to the main list skips a level and loses the page the user
    // was actually on.
    val backTarget = if (page == "IPTV_CATEGORIES") "TV" else "MAIN"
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

    PredictiveBackHandler(enabled = page != "MAIN") { progressFlow ->
        try {
            isPredictiveBackActive = true
            isPredictiveBackCommitted = false
            progressFlow.collect { backEvent ->
                swipeEdge = backEvent.swipeEdge
                progressAnimatable.snapTo(backEvent.progress)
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

    var lastSubPage by remember { mutableStateOf(if (page != "MAIN") page else "") }
    val displayedSubPage = if (page != "MAIN") page else lastSubPage
    LaunchedEffect(page) {
        if (page != "MAIN") {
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
                    if (page != "MAIN" && isPredictiveBackActive && backProgress > 0f) {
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
                if (uiState.isLoggedIn) {
                    Text(
                        text = stringResource(R.string.log_out),
                        style = ArflixTypography.button,
                        color = Pink,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(min = 72.dp)
                            .clickable { onDisconnectCloud() }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            }
            CompositionLocalProvider(LocalSettingToReveal provides settingToReveal.takeIf { page == "MAIN" }) {
                MobileSettingsMainPage(
                    uiState = uiState,
                    viewModel = viewModel,
                    onNavigate = onNavigate,
                    openContentLanguagePicker = openContentLanguagePicker,
                    openSubtitlePicker = openSubtitlePicker,
                    openSecondarySubtitlePicker = openSecondarySubtitlePicker,
                    openAudioLanguagePicker = openAudioLanguagePicker,
                    openSecondaryAudioPicker = openSecondaryAudioPicker,
                    onSwitchProfile = onSwitchProfile,
                    onNavigateToTelegram = onNavigateToTelegram,
                    onNavigateToAssistant = onNavigateToAssistant
                )
            }
        }

        if (page != "MAIN" && isPredictiveBackActive && backProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f * (1f - backProgress)))
            )
        }

        AnimatedVisibility(
            visible = page != "MAIN",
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
                        if (page == "MAIN" && isPredictiveBackCommitted) {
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
                        openDnsProviderPicker = openDnsProviderPicker,
                        openUiModeWarningDialog = openUiModeWarningDialog,
                        openQualityFiltersModal = openQualityFiltersModal,
                        onSubtitleAiModelClick = onSubtitleAiModelClick,
                        onSubtitleAiApiKeyClick = onSubtitleAiApiKeyClick,
                        onSubtitleAiQrClick = onSubtitleAiQrClick,
                        onAddIptvClick = onAddIptvClick,
                        onConfigureStalkerClick = onConfigureStalkerClick,
                        onEditIptvClick = onEditIptvClick,
                        onAddStalkerPortal = onAddStalkerPortal,
                        onEditStalkerPortal = onEditStalkerPortal,
                        onAddCatalogClick = onAddCatalogClick,
                        onImportCatalogPackClick = onImportCatalogPackClick,
                        onRenameCatalogClick = onRenameCatalogClick,
                        onDeleteCatalogClick = onDeleteCatalogClick,
                        onConnectHomeServerClick = onConnectHomeServerClick,
                        onConnectPlexHomeServerClick = onConnectPlexHomeServerClick,
                        onAddCustomAddonClick = onAddCustomAddonClick,
                        onBrowseCommunityAddonsClick = onBrowseCommunityAddonsClick,
                        openCustomUserAgentDialog = openCustomUserAgentDialog,
                        openCustomPosterDialog = openCustomPosterDialog,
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
private fun mobileCategoryTitle(page: String): String = mobilePageTitle(page)?.let { stringResource(it) } ?: page

/** Name of a page of the phone layout; null for a page that is called what its id says. */
internal fun mobilePageTitle(page: String): Int? = when (page) {
    "Stream Integrations" -> R.string.settings_stream_integrations
    "Playback & Controls" -> R.string.settings_cat_playback_controls
    "Audio & Subtitles" -> R.string.settings_cat_audio_subtitles
    "Appearance" -> R.string.interface_label
    "News" -> R.string.nav_news
    "Music" -> R.string.nav_music
    "Addons" -> R.string.addons
    "Plugins & Extensions" -> R.string.settings_cat_plugins_extensions
    "Catalogs" -> R.string.catalogs
    "Assistant" -> R.string.assistant_title
    "TV" -> R.string.iptv
    "Home Server" -> R.string.settings_home_server
    "Tracking Integrations" -> R.string.settings_tracking_integrations
    "Privacy & Data" -> R.string.settings_privacy_data_title
    "Cloud Sync & Account" -> R.string.settings_cloud_account_sub_title
    "IPTV_CATEGORIES" -> R.string.settings_iptv_categories
    "Device" -> R.string.device_section
    else -> null
}

@Composable
private fun MobileSettingsMainPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onNavigate: (String) -> Unit,
    openContentLanguagePicker: () -> Unit,
    openSubtitlePicker: () -> Unit,
    openSecondarySubtitlePicker: () -> Unit = {},
    openAudioLanguagePicker: () -> Unit,
    openSecondaryAudioPicker: () -> Unit,
    onSwitchProfile: () -> Unit,
    onNavigateToTelegram: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {}
) {
    val context = LocalContext.current
    var showCredits by remember { mutableStateOf(false) }
    if (showCredits) {
        com.arflix.tv.ui.components.AboutCreditsDialog { showCredits = false }
    }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 16.dp + LocalBottomBarInset.current
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(contentType = "SettingsScreen.item") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_languages)) {
                MobileSettingsRow(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.app_language),
                    value = TMDB_LANGUAGES.firstOrNull { it.first == uiState.contentLanguage }?.second ?: uiState.contentLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openContentLanguagePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.VolumeUp,
                    title = stringResource(R.string.default_audio),
                    value = uiState.defaultAudioLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openAudioLanguagePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.VolumeUp,
                    title = stringResource(R.string.secondary_audio),
                    value = uiState.secondaryAudioLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openSecondaryAudioPicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.Subtitles,
                    title = stringResource(R.string.default_subtitle),
                    value = uiState.defaultSubtitle,
                    isToggle = false,
                    isFocused = false,
                    onClick = openSubtitlePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.Subtitles,
                    title = stringResource(R.string.secondary_subtitle),
                    value = uiState.secondarySubtitle,
                    isToggle = false,
                    isFocused = false,
                    showDivider = false,
                    onClick = openSecondarySubtitlePicker
                )
            }
        }

        item(contentType = "SettingsScreen.item2") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_categories)) {
                val categories = buildList {
                    add("Stream Integrations" to Icons.Default.Tune)
                    add("Playback & Controls" to Icons.Default.PlayArrow)
                    add("Audio & Subtitles" to Icons.Default.Speaker)
                    add("Appearance" to Icons.Default.Palette)
                    if (!uiState.isKidsProfile) add("News" to Icons.Default.Newspaper)
                    if (!uiState.isKidsProfile) add("Music" to Icons.Default.LibraryMusic)
                    add("Addons" to Icons.Default.Extension)
                    if (BuildConfig.FEATURE_PLUGINS_ENABLED) {
                        add("Plugins & Extensions" to Icons.Default.Apps)
                    }
                    add("Catalogs" to Icons.Default.Widgets)
                    if (ASSISTANT_AVAILABLE && !uiState.isKidsProfile) add("Assistant" to Icons.Default.AutoAwesome)
                    add("TV" to Icons.Default.LiveTv)
                    add("Home Server" to Icons.Default.Cloud)
                    add("Device" to Icons.Default.Memory)
                }
                categories.forEachIndexed { index, (name, icon) ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (name == "Assistant") onNavigateToAssistant() else onNavigate(name) }
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(text = mobileCategoryTitle(name), style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, modifier = Modifier.weight(1f))
                            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                        if (index < categories.lastIndex) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }

        item(contentType = "SettingsScreen.item3") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_user_account)) {
                MobileSettingsRow(
                    icon = Icons.Default.Person,
                    title = stringResource(R.string.cloud_account),
                    subtitle = if (uiState.isLoggedIn) (uiState.accountEmail ?: "") else stringResource(R.string.settings_cloud_account_sub_desc),
                    value = "",
                    isFocused = false,
                    onClick = { onNavigate("Cloud Sync & Account") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.settings_tracking_integrations),
                    value = when {
                        uiState.isTraktAuthenticated -> "Trakt"
                        uiState.isMdbListConnected -> "MDBList"
                        uiState.isSimklConnected -> "Simkl"
                        uiState.isWeTrakrConnected -> "WeTrakr"
                        else -> ""
                    },
                    isFocused = false,
                    onClick = { onNavigate("Tracking Integrations") }
                )
                MobileSettingsRow(
                    iconRes = R.drawable.ic_telegram,
                    title = "Telegram",
                    subtitle = when {
                        uiState.isTelegramConnected && !uiState.telegramUserName.isNullOrBlank() ->
                            stringResource(R.string.settings_connected_as, uiState.telegramUserName.orEmpty())
                        uiState.isTelegramConnected ->
                            stringResource(R.string.connected)
                        else -> ""
                    },
                    value = if (uiState.isTelegramConnected) stringResource(R.string.connected) else stringResource(R.string.connect),
                    isExternalLink = false,
                    isFocused = false,
                    onClick = { onNavigate("Telegram") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Dns,
                    title = stringResource(R.string.usenet_title),
                    subtitle = stringResource(R.string.usenet_settings_desc),
                    value = "",
                    isFocused = false,
                    onClick = { onNavigate("Usenet") }
                )
                val isDiscordLoggedIn by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.collectAsStateWithLifecycle(initialValue = false)
                val discordUsername by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.usernameFlow.collectAsStateWithLifecycle(initialValue = null)
                val isDiscordSupported = com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported
                val context = LocalContext.current
                MobileSettingsRow(
                    iconRes = R.drawable.ic_discord,
                    title = "Discord RPC",
                    subtitle = when {
                        !isDiscordSupported -> stringResource(R.string.discord_not_included_in_build)
                        isDiscordLoggedIn && !discordUsername.isNullOrBlank() -> stringResource(R.string.settings_connected_as, discordUsername.orEmpty())
                        else -> ""
                    },
                    value = when {
                        !isDiscordSupported -> stringResource(R.string.unavailable)
                        isDiscordLoggedIn -> stringResource(R.string.settings_disconnect)
                        else -> stringResource(R.string.connect)
                    },
                    enabled = isDiscordSupported,
                    isFocused = false,
                    onClick = {
                        if (isDiscordLoggedIn) {
                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                        } else {
                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                        }
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.SystemUpdate,
                    title = stringResource(R.string.app_version),
                    subtitle = "V${BuildConfig.VERSION_NAME}",
                    value = if (uiState.updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable) stringResource(R.string.settings_update_available) else stringResource(R.string.settings_check_updates),
                    isFocused = false,
                    onClick = { viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true) }
                )
                MobileSettingsRow(
                    icon = Icons.Default.SystemUpdate,
                    title = stringResource(R.string.settings_quiet_update_notifications),
                    subtitle = stringResource(R.string.settings_quiet_update_notifications_desc),
                    value = stringResource(if (uiState.quietUpdateNotifications) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { viewModel.setQuietUpdateNotifications(!uiState.quietUpdateNotifications) }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.settings_privacy_data_title),
                    subtitle = stringResource(R.string.settings_privacy_data_sub_desc),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { onNavigate("Privacy & Data") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Link,
                    title = stringResource(R.string.about_credits),
                    subtitle = stringResource(R.string.about_credits_description),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { showCredits = true }
                )
            }
        }
    }
}
