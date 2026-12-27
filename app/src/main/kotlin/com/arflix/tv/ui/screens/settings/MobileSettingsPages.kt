package com.arflix.tv.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.localizeSettingValue
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiProfiles
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MobileSettingsSubPage(
    page: String,
    onNavigate: (String) -> Unit,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    openChoice: (Int) -> Unit,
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
    // Tracking integrations
    onConnectTrakt: () -> Unit = {},
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {},
    onConnectMdbList: () -> Unit = {},
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit = {},
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onSwitchProfile: () -> Unit = {}
) {

    val scrollState = rememberScrollState()
    LaunchedEffect(page) {
        scrollState.scrollTo(0)
    }
    var showStalkerRename by remember { mutableStateOf(false) }
    var stalkerRenameId by remember { mutableStateOf("") }
    var stalkerRenameName by remember { mutableStateOf("") }

    // The categories page is caught before the shared scrolling column and gets the full height
    // to itself. Press-and-hold reordering needs a list that scrolls itself while a row is held
    // against an edge, and that is impossible inside a page that is already scrolling. Every other
    // sub-page carries on unchanged below; the back arrow and the title live in the caller.
    if (page == "IPTV_CATEGORIES") {
        val categoriesPlaylistId = uiState.iptvSelectedPlaylistId.orEmpty()
        IptvCategoriesSettings(
            playlistId = categoriesPlaylistId,
            availableGroups = uiState.iptvAvailableGroups,
            hiddenGroups = uiState.iptvHiddenGroups,
            groupOrder = uiState.iptvGroupOrder,
            focusedIndex = -1,
            focusedActionIndex = 0,
            onToggleHidden = { viewModel.toggleIptvHiddenGroup(categoriesPlaylistId, it) },
            onReset = { viewModel.resetIptvGroupOrder(categoriesPlaylistId) },
            onBulkToggle = { visible -> viewModel.setAllIptvGroupsVisible(categoriesPlaylistId, visible) },
            onMoveUp = { viewModel.moveIptvGroupUp(categoriesPlaylistId, it) },
            onMoveDown = { viewModel.moveIptvGroupDown(categoriesPlaylistId, it) },
            showCategoryTabs = uiState.iptvSelectedHasCatalogTabs,
            selectedTab = uiState.iptvCategoryTab,
            onSelectTab = { tab -> viewModel.setIptvCategoryTab(tab) },
            catalogCategories = when (uiState.iptvCategoryTab.catalogKind()) {
                StalkerCatalogKind.MOVIES -> uiState.iptvStalkerVodCategories
                StalkerCatalogKind.SERIES -> uiState.iptvStalkerSeriesCategories
                null -> emptyList()
            },
            hiddenCatalogCategories = when (uiState.iptvCategoryTab.catalogKind()) {
                StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                null -> emptyList()
            },
            isCatalogLoading = uiState.isIptvStalkerCategoriesLoading,
            isCatalogLoaded = uiState.iptvStalkerCategoriesLoaded,
            onToggleCatalogCategory = { categoryId ->
                uiState.iptvCategoryTab.catalogKind()?.let { kind ->
                    viewModel.toggleIptvHiddenStalkerCategory(kind, categoriesPlaylistId, categoryId)
                }
            },
            onBulkToggleCatalogCategories = { visible ->
                uiState.iptvCategoryTab.catalogKind()?.let { kind ->
                    viewModel.setAllIptvStalkerCategoriesVisible(kind, categoriesPlaylistId, visible)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 0.dp)
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        when (page) {
            "Stream Integrations" -> {
                StreamIntegrationsScreen(
                    items = uiState.streamProviderItems,
                    searchMode = uiState.streamSearchMode,
                    onSearchModeChange = { viewModel.setStreamSearchMode(it) },
                    onToggle = { viewModel.toggleStreamProvider(it.id) },
                    onMoveUp = { viewModel.moveStreamProviderUp(it.id) },
                    onMoveDown = { viewModel.moveStreamProviderDown(it.id) },
                    onMoveBy = { item, steps -> viewModel.moveStreamProviderBy(item.id, steps) },
                    pageScrollState = scrollState
                )
            }
            "Playback & Controls" -> {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_playback)) {
                    var showCompatibility by remember { mutableStateOf(false) }
                    if (showCompatibility) PlaybackCompatibilityDialog { showCompatibility = false }
                    MobileSettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.playback_compatibility),
                        subtitle = stringResource(R.string.playback_compatibility_desc),
                        value = null,
                        isFocused = false,
                        onClick = { showCompatibility = true }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.PlayArrow,
                        title = stringResource(R.string.auto_play_next_title),
                        value = stringResource(if (uiState.autoPlayNext) R.string.on else R.string.off),
                        toggleChecked = uiState.autoPlayNext,
                        isFocused = false,
                        onClick = { viewModel.setAutoPlayNext(!uiState.autoPlayNext) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.auto_source_failover),
                        subtitle = stringResource(R.string.auto_source_failover_desc),
                        value = stringResource(if (uiState.autoSourceFailover) R.string.on else R.string.off),
                        toggleChecked = uiState.autoSourceFailover,
                        isFocused = false,
                        onClick = { viewModel.setAutoSourceFailover(!uiState.autoSourceFailover) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.OpenInNew,
                        title = stringResource(R.string.external_player),
                        subtitle = stringResource(R.string.external_player_desc),
                        value = stringResource(if (uiState.externalPlayer) R.string.on else R.string.off),
                        toggleChecked = uiState.externalPlayer,
                        isFocused = false,
                        onClick = { viewModel.setExternalPlayer(!uiState.externalPlayer) }
                    )
                    if (com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE) MobileSettingsRow(
                        icon = Icons.Default.Image,
                        title = stringResource(R.string.seek_thumbnails),
                        subtitle = stringResource(R.string.seek_thumbnails_desc),
                        value = stringResource(if (uiState.seekThumbnailsEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.seekThumbnailsEnabled,
                        isFocused = false,
                        onClick = { viewModel.setSeekThumbnailsEnabled(!uiState.seekThumbnailsEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.PlayArrow,
                        title = stringResource(R.string.autoplay),
                        value = stringResource(if (uiState.autoPlaySingleSource) R.string.on else R.string.off),
                        toggleChecked = uiState.autoPlaySingleSource,
                        isFocused = false,
                        onClick = { viewModel.setAutoPlaySingleSource(!uiState.autoPlaySingleSource) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.auto_play_min_quality),
                        value = uiState.autoPlayMinQuality,
                        isFocused = false,
                        onClick = { openChoice(R.string.auto_play_min_quality) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.auto_play_max_quality),
                        value = uiState.autoPlayMaxQuality,
                        isFocused = false,
                        onClick = { openChoice(R.string.auto_play_max_quality) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.auto_play_max_size),
                        value = if (uiState.autoPlayMaxSizeGb == 0) stringResource(R.string.autoplay_unlimited) else "${uiState.autoPlayMaxSizeGb} GB",
                        isFocused = false,
                        onClick = { openChoice(R.string.auto_play_max_size) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.trailer_auto_play),
                        value = stringResource(if (uiState.trailerAutoPlay) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerAutoPlay,
                        isFocused = false,
                        onClick = { viewModel.setTrailerAutoPlay(!uiState.trailerAutoPlay) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.trailer_sound),
                        value = stringResource(if (uiState.trailerSoundEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerSoundEnabled,
                        isFocused = false,
                        onClick = { viewModel.setTrailerSoundEnabled(!uiState.trailerSoundEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.trailer_delay),
                        value = "${uiState.trailerDelaySeconds}s",
                        isFocused = false,
                        onClick = { openChoice(R.string.trailer_delay) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.trailer_in_cards),
                        value = stringResource(if (uiState.trailerInCards) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerInCards,
                        isFocused = false,
                        onClick = { viewModel.setTrailerInCards(!uiState.trailerInCards) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.frame_rate),
                        value = uiState.frameRateMatchingMode,
                        isFocused = false,
                        onClick = { openChoice(R.string.frame_rate) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.dv_compat_title),
                        subtitle = stringResource(R.string.dv_compat_desc),
                        value = stringResource(if (uiState.dolbyVisionCompatEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.dolbyVisionCompatEnabled,
                        isFocused = false,
                        onClick = { viewModel.setDolbyVisionCompatEnabled(!uiState.dolbyVisionCompatEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.quality_filters),
                        value = uiState.qualityFilterPresetLabel,
                        isFocused = false,
                        showDivider = false,
                        onClick = openQualityFiltersModal
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.settings_section_playback_cache)) {
                    val bufferContext = LocalContext.current
                    val vodBuffer by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.vod(bufferContext) }.collectAsState()
                    val liveBuffer by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.live(bufferContext) }.collectAsState()
                    MobileSettingsRow(
                        icon = Icons.Default.Speed,
                        title = stringResource(R.string.playback_buffer_vod),
                        subtitle = stringResource(R.string.playback_buffer_vod_desc),
                        value = playbackBufferLabel(vodBuffer),
                        isFocused = false,
                        onClick = { openChoice(R.string.playback_buffer_vod) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.LiveTv,
                        title = stringResource(R.string.playback_buffer_live),
                        subtitle = stringResource(R.string.playback_buffer_live_desc),
                        value = playbackBufferLabel(liveBuffer),
                        isFocused = false,
                        onClick = { openChoice(R.string.playback_buffer_live) }
                    )
                    val publicGuide by remember(bufferContext) { com.arflix.tv.data.repository.AddonGuidePrefs.enabled(bufferContext) }.collectAsState()
                    MobileSettingsRow(
                        icon = Icons.Default.LiveTv,
                        title = stringResource(R.string.addon_public_guide),
                        subtitle = stringResource(R.string.addon_public_guide_desc),
                        value = stringResource(if (publicGuide) R.string.on else R.string.off),
                        toggleChecked = publicGuide,
                        isFocused = false,
                        onClick = { com.arflix.tv.data.repository.AddonGuidePrefs.toggle(bufferContext) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.playback_cache_size),
                        subtitle = stringResource(R.string.playback_cache_size_desc, formatPlaybackCacheBytes(uiState.playbackCacheUsedBytes)),
                        value = playbackCacheLimitLabel(uiState.playbackCacheLimitGb, uiState.playbackCacheMaxBytes),
                        isFocused = false,
                        onClick = { openChoice(R.string.playback_cache_size) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.clear_playback_cache),
                        subtitle = stringResource(R.string.clear_playback_cache_desc),
                        value = null,
                        isFocused = false,
                        onClick = { viewModel.clearPlaybackCache() }
                    )
                    var showStorageOverview by remember { mutableStateOf(false) }
                    if (showStorageOverview) {
                        LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
                        StorageOverviewDialog(
                            usage = uiState.storageUsage,
                            clearing = uiState.storageClearing,
                            onClear = viewModel::clearStoragePart,
                            onDismiss = { showStorageOverview = false },
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.storage_overview),
                        subtitle = stringResource(R.string.storage_overview_desc),
                        value = null,
                        isFocused = false,
                        showDivider = false,
                        onClick = { showStorageOverview = true }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.settings_section_controls)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Person,
                        title = stringResource(R.string.skip_profile),
                        value = stringResource(if (uiState.skipProfileSelection) R.string.on else R.string.off),
                        toggleChecked = uiState.skipProfileSelection,
                        isFocused = false,
                        onClick = { viewModel.setSkipProfileSelection(!uiState.skipProfileSelection) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.dns_provider),
                        value = uiState.dnsProvider,
                        isFocused = false,
                        onClick = { openChoice(R.string.dns_provider) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.custom_user_agent),
                        value = formatUserAgentPreview(uiState.customUserAgent, 20),
                        isFocused = false,
                        showDivider = false,
                        onClick = openCustomUserAgentDialog
                    )
                }
            }
            "Audio & Subtitles" -> {
                // Bilingual subtitles: style of the two-language subtitles (separate from the
                // Secondary Subtitle setting).
                com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsEntry()
                MobileSettingsCategory(title = stringResource(R.string.settings_section_subtitles)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_size),
                        value = uiState.subtitleSize,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_size) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_color),
                        value = uiState.subtitleColor,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_color) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_offset),
                        value = uiState.subtitleOffset,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_offset) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_style),
                        value = uiState.subtitleStyle,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_style) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_outline_color),
                        subtitle = stringResource(R.string.subtitle_outline_color_desc),
                        value = uiState.subtitleOutlineColor,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_outline_color) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_font),
                        subtitle = stringResource(R.string.subtitle_font_desc),
                        value = uiState.subtitleFont,
                        isFocused = false,
                        onClick = { openChoice(R.string.subtitle_font) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_stylized),
                        subtitle = stringResource(R.string.subtitle_stylized_desc),
                        value = stringResource(if (uiState.subtitleStylized) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleStylized,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.toggleSubtitleStylized() }
                    )
                    // AI-independent: the timing-based match scan needs no API key.
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.ai_find_best_match_title),
                        subtitle = stringResource(R.string.ai_find_best_match_desc),
                        value = stringResource(if (uiState.subtitleAiFindBestMatch) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiFindBestMatch,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiFindBestMatch(!uiState.subtitleAiFindBestMatch) }
                    )
                    if (BuildConfig.AUDIO_SYNC_AVAILABLE) {
                        MobileSettingsRow(
                            icon = Icons.Default.Subtitles,
                            title = stringResource(R.string.subtitle_hearing_sync_title),
                            subtitle = stringResource(
                                if (uiState.subtitleHearingSyncLowMemory) R.string.subtitle_hearing_sync_desc_low_memory
                                else R.string.subtitle_hearing_sync_desc
                            ),
                            value = stringResource(if (uiState.subtitleHearingSync) R.string.on else R.string.off),
                            toggleChecked = uiState.subtitleHearingSync,
                            isToggle = true,
                            isFocused = false,
                            onClick = { viewModel.setSubtitleHearingSync(!uiState.subtitleHearingSync) }
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_preload_title),
                        subtitle = stringResource(R.string.subtitle_preload_desc),
                        value = stringResource(if (uiState.subtitlePreloadEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitlePreloadEnabled,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setSubtitlePreloadEnabled(!uiState.subtitlePreloadEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.filter_subtitles),
                        subtitle = stringResource(R.string.filter_subtitles_desc),
                        value = stringResource(if (uiState.filterSubtitlesByLanguage) R.string.on else R.string.off),
                        toggleChecked = uiState.filterSubtitlesByLanguage,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setFilterSubtitlesByLanguage(!uiState.filterSubtitlesByLanguage) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.use_forced_subtitles),
                        subtitle = stringResource(R.string.use_forced_subtitles_desc),
                        value = stringResource(if (uiState.useForcedSubtitles) R.string.on else R.string.off),
                        toggleChecked = uiState.useForcedSubtitles,
                        isToggle = true,
                        isFocused = false,
                        showDivider = false,
                        onClick = { viewModel.setUseForcedSubtitles(!uiState.useForcedSubtitles) }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.ai_subtitles_section)) {
                    val context = LocalContext.current
                    val customAiStore by produceState<CustomAiConfigStore?>(null, context) {
                        value = withContext(Dispatchers.IO) { CustomAiConfigStore.from(context) }
                    }
                    val store = customAiStore
                    val customProfiles = if (store != null) {
                        val profiles by store.profiles.collectAsState()
                        profiles
                    } else {
                        CustomAiProfiles()
                    }
                    val activeCustomService = customProfiles.active.takeIf { it.isActive }
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(R.string.ai_subtitle_translation_title),
                        subtitle = stringResource(R.string.ai_subtitle_translation_desc),
                        value = stringResource(if (uiState.subtitleAiEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiEnabled,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiEnabled(!uiState.subtitleAiEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(
                            if (activeCustomService == null) R.string.ai_model_title else R.string.custom_ai_builtin_matching
                        ),
                        subtitle = if (activeCustomService == null) aiModelSubtitle()
                        else stringResource(R.string.custom_ai_using_service, activeCustomService.displayName),
                        value = aiModelLabel(uiState.subtitleAiModel),
                        isFocused = false,
                        onClick = onSubtitleAiModelClick
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(R.string.ai_auto_select_title),
                        subtitle = stringResource(R.string.ai_auto_select_desc),
                        value = stringResource(if (uiState.subtitleAiAutoSelect) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiAutoSelect,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiAutoSelect(!uiState.subtitleAiAutoSelect) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.ai_remove_hi_title),
                        subtitle = stringResource(R.string.ai_remove_hi_desc),
                        value = stringResource(if (uiState.subtitleRemoveHearingImpaired) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleRemoveHearingImpaired,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleRemoveHearingImpaired(!uiState.subtitleRemoveHearingImpaired) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VpnKey,
                        title = stringResource(R.string.ai_api_key_title),
                        subtitle = stringResource(R.string.ai_api_key_desc),
                        value = maskAiApiKey(uiState.subtitleAiApiKey, stringResource(R.string.ai_key_not_set)),
                        isFocused = false,
                        onClick = onSubtitleAiApiKeyClick
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.QrCode,
                        title = stringResource(R.string.ai_scan_qr_title),
                        subtitle = stringResource(R.string.ai_scan_qr_desc),
                        value = "",
                        isFocused = false,
                        showDivider = false,
                        onClick = onSubtitleAiQrClick
                    )
                    if (store != null) {
                        CustomAiSection(
                            store = store,
                            profiles = customProfiles,
                            targetLanguageName = uiState.defaultSubtitle.takeUnless {
                                it.equals("Off", ignoreCase = true)
                            }.orEmpty(),
                        )
                    }
                    LiveAiSubsMobileRows()
                    if (uiState.subtitleAiEnabled && activeCustomService == null) {
                        Text(
                            text = aiModelDisclaimer(uiState.subtitleAiModel),
                            style = ArflixTypography.caption.copy(fontSize = 11.sp),
                            color = TextSecondary.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }
            "News" -> {
                val newsSettings: com.arflix.tv.ui.screens.news.NewsSettingsViewModel = hiltViewModel()
                val selection by newsSettings.selection.collectAsStateWithLifecycle()
                var dialog by remember { mutableStateOf<com.arflix.tv.ui.screens.news.NewsSettingsDialog?>(null) }
                com.arflix.tv.ui.screens.news.NewsSettingsDialogHost(dialog, newsSettings) { dialog = null }
                val visible = "news" !in uiState.hiddenNavigationSections
                MobileSettingsCategory(title = stringResource(R.string.nav_news)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Newspaper,
                        title = stringResource(R.string.navigation_show_news),
                        subtitle = stringResource(R.string.settings_profile_scoped),
                        value = stringResource(if (visible) R.string.on else R.string.off),
                        toggleChecked = visible,
                        onClick = { viewModel.setNavigationSectionVisible("news", !visible) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Tune,
                        title = stringResource(R.string.news_topics_section),
                        subtitle = com.arflix.tv.ui.screens.news.newsTopicsSummary(selection),
                        value = null,
                        onClick = { dialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Newspaper,
                        title = stringResource(R.string.news_sources_section),
                        subtitle = com.arflix.tv.ui.screens.news.newsSourcesSummary(selection),
                        value = null,
                        showDivider = false,
                        onClick = { dialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES }
                    )
                }
                Text(
                    text = stringResource(R.string.news_saved_on_device),
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            "Device" -> {
                var showStorageOverview by remember { mutableStateOf(false) }
                if (showStorageOverview) {
                    LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
                    StorageOverviewDialog(
                        usage = uiState.storageUsage,
                        clearing = uiState.storageClearing,
                        onClear = viewModel::clearStoragePart,
                        onDismiss = { showStorageOverview = false },
                    )
                }
                DeviceMobilePage(openStorage = { showStorageOverview = true })
            }
            "Music" -> {
                val musicSources: com.arflix.tv.ui.screens.music.MusicSourcesViewModel = hiltViewModel()
                val library by musicSources.library.collectAsStateWithLifecycle()
                val cacheBytes by musicSources.cacheBytes.collectAsStateWithLifecycle()
                var sourcesOpen by remember { mutableStateOf(false) }
                if (sourcesOpen) com.arflix.tv.ui.screens.music.MusicSourcesDialog(musicSources) { sourcesOpen = false }
                MobileSettingsCategory(title = stringResource(R.string.nav_music)) {
                    listOf("music", "music_phone").forEach { section ->
                        val visible = section !in uiState.hiddenNavigationSections
                        MobileSettingsRow(
                            icon = Icons.Default.LibraryMusic,
                            title = navigationVisibilityTitle(section),
                            subtitle = stringResource(R.string.settings_profile_scoped),
                            value = stringResource(if (visible) R.string.on else R.string.off),
                            toggleChecked = visible,
                            onClick = { viewModel.setNavigationSectionVisible(section, !visible) }
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.LibraryMusic,
                        title = stringResource(R.string.music_sources_title),
                        subtitle = com.arflix.tv.ui.screens.music.musicSourcesSummary(library),
                        value = null,
                        onClick = { sourcesOpen = true }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.music_cache_clear),
                        subtitle = com.arflix.tv.ui.screens.music.musicCacheDescription(musicSources.cacheLimitBytes),
                        value = com.arflix.tv.ui.screens.music.musicCacheSize(cacheBytes),
                        showDivider = false,
                        onClick = musicSources::clearCache
                    )
                }
            }
            "Appearance" -> {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_appearance)) {
                    com.arflix.tv.ui.components.MobileHomeHeroStyleSetting()
                    MobileSettingsRow(
                        icon = Icons.Default.Bookmark,
                        title = stringResource(R.string.watchlist_on_home),
                        subtitle = stringResource(R.string.watchlist_on_home_desc),
                        value = stringResource(if (uiState.watchlistOnHome) R.string.on else R.string.off),
                        toggleChecked = uiState.watchlistOnHome,
                        isFocused = false,
                        onClick = { viewModel.setWatchlistOnHome(!uiState.watchlistOnHome) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Bookmark,
                        title = stringResource(R.string.coming_up_on_home),
                        subtitle = stringResource(R.string.coming_up_on_home_desc),
                        value = stringResource(if (uiState.comingUpOnHome) R.string.on else R.string.off),
                        toggleChecked = uiState.comingUpOnHome,
                        isFocused = false,
                        onClick = { viewModel.setComingUpOnHome(!uiState.comingUpOnHome) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.ui_mode),
                        value = uiState.deviceModeOverride.replaceFirstChar { it.uppercase() },
                        isFocused = false,
                        onClick = openUiModeWarningDialog
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Widgets,
                        title = stringResource(R.string.card_layout),
                        value = uiState.cardLayoutMode,
                        isFocused = false,
                        onClick = { openChoice(R.string.card_layout) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Image,
                        title = stringResource(R.string.custom_poster_template),
                        subtitle = stringResource(R.string.custom_poster_template_desc),
                        value = customPosterTemplatePreview(uiState.customPosterTemplate, 18),
                        isFocused = false,
                        onClick = openCustomPosterDialog
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.oled_black_background),
                        subtitle = stringResource(R.string.oled_black_background_desc),
                        value = stringResource(if (uiState.oledBlackBackground) R.string.on else R.string.off),
                        toggleChecked = uiState.oledBlackBackground,
                        isFocused = false,
                        onClick = { viewModel.setOledBlackBackground(!uiState.oledBlackBackground) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.clock_format),
                        value = uiState.clockFormat,
                        isFocused = false,
                        onClick = { openChoice(R.string.clock_format) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.show_budget),
                        value = stringResource(if (uiState.showBudget) R.string.on else R.string.off),
                        toggleChecked = uiState.showBudget,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setShowBudget(!uiState.showBudget) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Star,
                        title = stringResource(R.string.show_episode_ratings),
                        value = stringResource(if (uiState.showEpisodeRatings) R.string.on else R.string.off),
                        toggleChecked = uiState.showEpisodeRatings,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setShowEpisodeRatings(!uiState.showEpisodeRatings) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.anime_episode_structuring),
                        subtitle = stringResource(R.string.anime_episode_structuring_desc),
                        value = stringResource(
                            if (uiState.animeStructuringStyle == AnimeStructuringStyle.BROADCAST)
                                R.string.anime_structuring_broadcast
                            else
                                R.string.anime_structuring_standard
                        ),
                        isFocused = false,
                        showDivider = true,
                        onClick = { openChoice(R.string.anime_episode_structuring) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VisibilityOff,
                        title = stringResource(R.string.spoiler_blur),
                        value = stringResource(if (uiState.spoilerBlurEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.spoilerBlurEnabled,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setSpoilerBlurEnabled(!uiState.spoilerBlurEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.accent_color),
                        value = localizeSettingValue(uiState.accentColor),
                        isFocused = false,
                        showDivider = true,
                        onClick = { openChoice(R.string.accent_color) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.smooth_scrolling),
                        subtitle = stringResource(R.string.smooth_scrolling_desc),
                        value = stringResource(if (uiState.smoothScrolling) R.string.on else R.string.off),
                        toggleChecked = uiState.smoothScrolling,
                        isFocused = false,
                        showDivider = false,
                        onClick = { viewModel.setSmoothScrolling(!uiState.smoothScrolling) }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.navigation_sections)) {
                    com.arflix.tv.util.OPTIONAL_NAVIGATION_SECTIONS
                        .filter { it !in com.arflix.tv.util.KIDS_HIDDEN_NAVIGATION_SECTIONS || !uiState.isKidsProfile }
                        // The News and Music switches live on their own pages.
                        .filter { it !in MOBILE_OWN_PAGE_SECTIONS }
                        .forEach { section ->
                            val visible = section !in uiState.hiddenNavigationSections
                            MobileSettingsRow(
                                icon = when (section) {
                                    "search" -> Icons.Default.Search
                                    "watchlist" -> Icons.Default.Bookmark
                                    else -> Icons.Default.LiveTv
                                },
                                title = navigationVisibilityTitle(section),
                                subtitle = stringResource(R.string.settings_profile_scoped),
                                value = stringResource(if (visible) R.string.on else R.string.off),
                                toggleChecked = visible,
                                isFocused = false,
                                onClick = { viewModel.setNavigationSectionVisible(section, !visible) }
                            )
                        }
                }
            }
            "Addons" -> {
                StremioAddonsSettings(
                    addons = stremioAddons,
                    isRefreshingAddons = uiState.isRefreshingAddons,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onToggleAddon = { viewModel.toggleAddon(it) },
                    onDeleteAddon = { viewModel.removeAddon(it) },
                    onAddCustomAddon = onAddCustomAddonClick,
                    onBrowseCommunityAddons = onBrowseCommunityAddonsClick,
                    onRefreshAddons = { viewModel.refreshAddons() }
                )
            }
            "Plugins & Extensions" -> {
                com.arflix.tv.ui.screens.plugin.PluginScreen(
                    focusedIndex = -1,
                    onFocusedIndexChanged = {},
                    onMaxIndexChanged = {},
                    enterTrigger = -1,
                    onEnterTriggerHandled = {},
                    onModalStateChanged = {},
                    onBackPressed = { onNavigate("MAIN") },
                    onNavigateToSection = {}
                )
            }
            "Catalogs" -> {
                CatalogsSettings(
                    catalogs = uiState.catalogs,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onAddCatalog = onAddCatalogClick,
                    onImportCatalogPack = onImportCatalogPackClick,
                    builtInCollectionsEnabled = uiState.builtInCollectionsEnabled,
                    onToggleBuiltInCollections = { viewModel.toggleBuiltInCollections() },
                    onRenameCatalog = onRenameCatalogClick,
                    onMoveCatalogUp = { viewModel.moveCatalogUp(it.id) },
                    onMoveCatalogDown = { viewModel.moveCatalogDown(it.id) },
                    onDeleteCatalog = onDeleteCatalogClick,
                    onUnpackCatalog = { viewModel.unpackCatalog(it.id) },
                    onMoveCatalogBy = { catalog, steps -> viewModel.moveCatalogBy(catalog.id, steps) },
                    pageScrollState = scrollState
                )
            }
            "TV" -> {
                IptvSettings(
                    playlists = uiState.iptvPlaylists,
                    channelCount = uiState.iptvChannelCount,
                    isLoading = uiState.isIptvLoading,
                    error = uiState.iptvError?.localizedText(),
                    statusMessage = uiState.iptvStatusMessage?.localizedText(),
                    statusType = uiState.iptvStatusType,
                    progressText = uiState.iptvProgressText,
                    progressPercent = uiState.iptvProgressPercent,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onConfigure = onAddIptvClick,
                    onDeleteSelectedPlaylists = { viewModel.askIptvDelete(IptvDeleteRequest(playlistIds = it)) },
                    onDeleteSelectedPortals = { viewModel.askIptvDelete(IptvDeleteRequest(portalIds = it)) },
                    stalkerPortals = uiState.iptvStalkerPortals,
                    onAddStalkerPortal = onAddStalkerPortal,
                    onEditStalkerPortal = onEditStalkerPortal,
                    onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                    onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                    onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                    onRemoveStalkerPortal = { id -> viewModel.askIptvDelete(IptvDeleteRequest(portalIds = setOf(id))) },
                    onManageStalkerCategories = { id -> viewModel.setIptvSelectedPlaylistId(id); onNavigate("IPTV_CATEGORIES") },
                    onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                    accountInfo = uiState.iptvAccountInfo,
                    sourceStatuses = uiState.iptvSourceStatuses,
                    onEditPlaylist = onEditIptvClick,
                    onTogglePlaylist = { idx ->
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val item = updated.getOrNull(idx) ?: return@IptvSettings
                        updated[idx] = item.copy(enabled = !item.enabled)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onMovePlaylistUp = { idx ->
                        if (idx <= 0) return@IptvSettings
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val item = updated.removeAt(idx)
                        updated.add(idx - 1, item)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onMovePlaylistDown = { idx ->
                        val updated = uiState.iptvPlaylists.toMutableList()
                        if (idx !in 0 until updated.lastIndex) return@IptvSettings
                        val item = updated.removeAt(idx)
                        updated.add(idx + 1, item)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onDeletePlaylist = { idx ->
                        uiState.iptvPlaylists.getOrNull(idx)?.let { viewModel.askIptvDelete(IptvDeleteRequest(playlistIds = setOf(it.id))) }
                    },
                    onRefresh = { viewModel.refreshIptvAndAccountInfo() },
                    onDelete = { viewModel.askIptvDelete(IptvDeleteRequest(everything = true)) },
                    onManageCategories = { playlistId ->
                        viewModel.setIptvSelectedPlaylistId(playlistId)
                        onNavigate("IPTV_CATEGORIES")
                    },
                    sortOrder = uiState.iptvSortOrder,
                    onSortOrderClick = { openChoice(R.string.settings_iptv_channel_order) },
                    vodSearchEnabled = uiState.vodSearchEnabled,
                    onVodSearchToggle = viewModel::setVodSearchEnabled,
                    epgVodActionsEnabled = uiState.epgVodActionsEnabled,
                    onEpgVodActionsToggle = viewModel::setEpgVodActionsEnabled,
                    fallbackChannelLogosEnabled = uiState.fallbackChannelLogosEnabled,
                    onFallbackChannelLogosToggle = viewModel::setFallbackChannelLogosEnabled,
                    startLastChannelEnabled = uiState.iptvStartLastChannel,
                    mergeSourceChannelsEnabled = uiState.iptvMergeSourceChannels,
                    onMergeSourceChannelsToggle = viewModel::setIptvMergeSourceChannels,
                    onStartLastChannelToggle = viewModel::setIptvStartLastChannel,
                    favoritesOnHomeEnabled = uiState.iptvFavoritesOnHome,
                    onFavoritesOnHomeToggle = viewModel::setIptvFavoritesOnHome,
                    onMovePlaylistBy = { id, steps -> viewModel.moveIptvPlaylistBy(id, steps) },
                    onMoveStalkerPortalBy = { id, steps -> viewModel.onMoveStalkerPortalBy(id, steps) },
                    pageScrollState = scrollState,
                )
            }
            "Home Server" -> {
                HomeServerSettings(
                    connections = uiState.homeServerConnections,
                    isWorking = uiState.isHomeServerConnecting,
                    isPlexWorking = uiState.isPlexHomeServerPolling || uiState.plexHomeServerAuth != null,
                    error = uiState.homeServerError?.localizedText(),
                    focusedIndex = -1,
                    onConnect = onConnectHomeServerClick,
                    onConnectPlex = onConnectPlexHomeServerClick,
                    onEditConnection = { connection ->
                        onConnectHomeServerClick()
                    },
                    onTest = { viewModel.testHomeServerConnection() },
                    onDisconnect = { viewModel.disconnectHomeServer() }
                )
            }
            "Tracking Integrations" -> {
                TrackingIntegrationsPage(
                    uiState = uiState,
                    onConnectTrakt = onConnectTrakt,
                    onCancelTrakt = onCancelTrakt,
                    onDisconnectTrakt = onDisconnectTrakt,
                    onConnectMdbList = onConnectMdbList,
                    onCancelMdbList = onCancelMdbList,
                    onDisconnectMdbList = onDisconnectMdbList,
                    onConnectSimkl = onConnectSimkl,
                    onCancelSimkl = onCancelSimkl,
                    onDisconnectSimkl = onDisconnectSimkl,
                    onToggleWeTrakr = { viewModel.toggleWeTrakr() },
                    onReadMode = { feature, mode -> viewModel.setTrackingReadMode(feature, mode) },
                    onWriteTarget = { provider, enabled ->
                        viewModel.setTrackingWriteTarget(provider, enabled)
                    },
                    onForceSync = { viewModel.forceTraktSync() }
                )
            }
            "Privacy & Data" -> {
                MobilePrivacySubPage(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
            "Cloud Sync & Account" -> {
                MobileCloudAccountSubPage(
                    uiState = uiState,
                    viewModel = viewModel,
                    stremioAddons = stremioAddons,
                    onSwitchProfile = onSwitchProfile,
                    context = LocalContext.current
                )
            }
            "Telegram" -> {
                com.arflix.tv.ui.screens.settings.telegram.TelegramSettingsScreen(
                    onBack = { onNavigate("MAIN") },
                    showHeader = false
                )
            }
            "Usenet" -> {
                com.arflix.tv.ui.screens.settings.usenet.UsenetSettingsScreen(
                    onBack = { onNavigate("MAIN") },
                    showHeader = false
                )
            }
        }
    }

    if (showStalkerRename) {
        InputModal(
            title = stringResource(R.string.settings_stalker_rename_title),
            fields = listOf(
                InputField(
                    label = stringResource(R.string.settings_stalker_portal_name_label),
                    value = stalkerRenameName,
                    placeholder = stringResource(R.string.settings_stalker_portal_name_placeholder),
                    onValueChange = { stalkerRenameName = it }
                )
            ),
            onConfirm = {
                viewModel.onRenameStalkerPortal(stalkerRenameId, stalkerRenameName)
                showStalkerRename = false
            },
            onDismiss = { showStalkerRename = false }
        )
    }
}

@Composable
private fun MobilePrivacySubPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    MobileSettingsCategory(title = stringResource(R.string.settings_diagnostics_sharing).uppercase()) {
        MobileSettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.settings_usage_statistics),
            subtitle = stringResource(R.string.settings_usage_statistics_desc),
            value = stringResource(if (uiState.usageStatisticsEnabled) R.string.on else R.string.off),
            toggleChecked = uiState.usageStatisticsEnabled,
            isFocused = false,
            onClick = { viewModel.setUsageStatisticsEnabled(!uiState.usageStatisticsEnabled) }
        )
        MobileSettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.settings_diagnostics_sharing),
            subtitle = stringResource(R.string.settings_diagnostics_sharing_desc),
            value = stringResource(if (uiState.diagnosticsSharingEnabled) R.string.on else R.string.off),
            toggleChecked = uiState.diagnosticsSharingEnabled,
            isFocused = false,
            showDivider = false,
            onClick = { viewModel.setDiagnosticsSharingEnabled(!uiState.diagnosticsSharingEnabled) }
        )
    }

    MobileSettingsCategory(title = stringResource(R.string.settings_privacy_policy).uppercase()) {
        MobileSettingsRow(
            icon = Icons.Default.Link,
            title = stringResource(R.string.settings_privacy_policy),
            subtitle = stringResource(R.string.settings_privacy_policy_desc),
            value = stringResource(R.string.settings_open),
            isExternalLink = true,
            isFocused = false,
            showDivider = false,
            onClick = { openExternalUrl(context, PRIVACY_POLICY_URL) }
        )
    }
}

@Composable
private fun MobileCloudAccountSubPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    onSwitchProfile: () -> Unit,
    context: android.content.Context
) {
    val catalogsCount = uiState.catalogs.size
    val addonsCount = stremioAddons.size
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }

    // Section 1: SYNC STATS (2x2 chip grid like Tracking Integrations)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_section_sync_stats),
            style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
            color = TextSecondary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackingStatChip(
                    label = stringResource(R.string.watchlist),
                    value = uiState.watchlistCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                TrackingStatChip(
                    label = stringResource(R.string.continue_watching),
                    value = uiState.historyCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackingStatChip(
                    label = stringResource(R.string.addons),
                    value = addonsCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                TrackingStatChip(
                    label = stringResource(R.string.catalogs),
                    value = catalogsCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    var showForcePullConfirmDialog by remember { mutableStateOf(false) }

    if (showForcePullConfirmDialog) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_cloud_pull_confirm_title),
            description = stringResource(R.string.settings_cloud_pull_confirm_desc),
            confirmLabel = stringResource(R.string.settings_cloud_restore),
            onConfirm = {
                showForcePullConfirmDialog = false
                viewModel.forceCloudPullOnly()
            },
            onDismiss = { showForcePullConfirmDialog = false }
        )
    }

    if (showSignOutConfirmDialog) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_cloud_disconnect_confirm_title),
            description = stringResource(R.string.settings_cloud_disconnect_confirm_desc),
            confirmLabel = stringResource(R.string.settings_sign_out),
            onConfirm = {
                showSignOutConfirmDialog = false
                viewModel.logout()
            },
            onDismiss = { showSignOutConfirmDialog = false }
        )
    }

    // Section 2: ACCOUNT PROFILE & STATUS
    MobileSettingsCategory(title = stringResource(R.string.cloud_account).uppercase()) {
        if (uiState.isLoggedIn) {
            MobileSettingsRow(
                icon = Icons.Default.Person,
                title = uiState.accountEmail ?: stringResource(R.string.cloud_account),
                subtitle = stringResource(R.string.settings_cloud_active),
                value = "",
                isFocused = false,
                showDivider = true,
                onClick = {}
            )
            MobileSettingsRow(
                icon = Icons.Default.SwitchAccount,
                title = stringResource(R.string.switch_profile),
                subtitle = "",
                value = "",
                isFocused = false,
                showDivider = true,
                onClick = onSwitchProfile
            )
            MobileSettingsRow(
                icon = Icons.Default.ExitToApp,
                iconTint = androidx.compose.ui.graphics.Color(0xFFFF5252),
                title = stringResource(R.string.settings_sign_out),
                subtitle = stringResource(R.string.settings_sign_out_desc),
                value = "",
                isFocused = false,
                showDivider = false,
                onClick = { showSignOutConfirmDialog = true }
            )
        } else {
            MobileSettingsRow(
                icon = Icons.Default.Person,
                title = stringResource(R.string.sign_in),
                subtitle = stringResource(R.string.settings_cloud_signin_sub),
                value = "",
                isFocused = false,
                showDivider = false,
                onClick = { viewModel.openCloudEmailPasswordDialog() }
            )
        }
    }

    val handleCloudAction = { action: () -> Unit ->
        if (uiState.isLoggedIn) {
            action()
        } else {
            viewModel.openCloudEmailPasswordDialog()
        }
    }

    // Section 3: MANUAL CLOUD OPERATIONS
    MobileSettingsCategory(title = stringResource(R.string.settings_section_cloud_actions)) {
        MobileSettingsRow(
            icon = Icons.Default.Sync,
            title = stringResource(R.string.settings_force_sync),
            subtitle = uiState.lastCloudSyncStatus?.localizedText()
                ?: stringResource(R.string.settings_cloud_manual_sync_sub),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
            isFocused = false,
            showDivider = true,
            onClick = { handleCloudAction { viewModel.forceCloudSyncNow() } }
        )
        MobileSettingsRow(
            icon = Icons.Default.Upload,
            title = stringResource(R.string.settings_force_push),
            subtitle = stringResource(R.string.settings_force_push_desc),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_action_push),
            isFocused = false,
            showDivider = true,
            onClick = { handleCloudAction { viewModel.forceCloudPushOnly() } }
        )
        MobileSettingsRow(
            icon = Icons.Default.Download,
            title = stringResource(R.string.settings_force_pull),
            subtitle = stringResource(R.string.settings_force_pull_desc),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_action_pull),
            isFocused = false,
            showDivider = false,
            onClick = { handleCloudAction { showForcePullConfirmDialog = true } }
        )
    }

    // Section 4: ACCOUNT SECURITY & DELETION
    MobileSettingsCategory(title = stringResource(R.string.settings_section_account_security)) {
        MobileSettingsRow(
            icon = Icons.Default.Delete,
            title = stringResource(R.string.settings_account_data_deletion),
            subtitle = stringResource(R.string.settings_account_data_deletion_desc),
            value = stringResource(R.string.settings_open),
            isExternalLink = true,
            isFocused = false,
            showDivider = false,
            onClick = { openExternalUrl(context, ACCOUNT_DELETION_URL) }
        )
    }
}
