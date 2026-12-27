package com.arflix.tv.ui.screens.settings

import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.RuntimeKind
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StreamSearchMode
import com.arflix.tv.data.model.effectivePackId
import com.arflix.tv.data.model.effectivePackName
import com.arflix.tv.data.model.isBulkDeletablePack
import com.arflix.tv.data.model.settingsPageUrl
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.AppTopBarContentTopInset
import com.arflix.tv.ui.components.CloudEmailPasswordModal
import com.arflix.tv.ui.components.CloudPairModal
import com.arflix.tv.ui.components.IptvPlaylistModal
import com.arflix.tv.ui.components.IptvSourceType
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.Toast
import com.arflix.tv.ui.components.ToastType as ComponentToastType
import com.arflix.tv.ui.components.iptvConnectionLimitLabel
import com.arflix.tv.ui.components.iptvProviderAllowanceLabel
import com.arflix.tv.ui.components.scrollEdgeFade
import com.arflix.tv.ui.components.slideWithTopBar
import com.arflix.tv.ui.components.toggleCatalogueRowLayoutMode
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.focus.isArvioDpadNavigationKey
import com.arflix.tv.ui.focus.rememberArvioDpadRepeatGate
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.updater.installableApk
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.hasTranslatedMenus
import com.arflix.tv.util.tr
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Pause on a settings section before its panel is composed (TV section column). */
private const val SETTINGS_SECTION_SETTLE_MS = 250L

/**
 * Settings screen
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    autoStartCloudAuth: Boolean = false,
    initialSection: String? = null,
    /** The row of [initialSection] to start on, for a link to one setting. */
    initialRow: Int? = null,
    /** The same on a phone: the name of the setting to scroll to on that page. */
    initialSetting: String? = null,
    installPackUrl: String? = null,
    installAddonUrl: String? = null,
    onNavigateToHome: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToTv: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTelegramSettings: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToUsenetSettings: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onBack: () -> Unit = {},
    onSubPageChanged: (Boolean) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Back from Android's "install unknown apps" screen: continue the update install.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.continueInstallAfterPermission()
        onPauseOrDispose { }
    }
    var showCredits by remember { mutableStateOf(false) }
    var showPlaybackCompatibility by remember { mutableStateOf(false) }
    if (showPlaybackCompatibility) {
        PlaybackCompatibilityDialog { showPlaybackCompatibility = false }
    }
    var showStorage by remember { mutableStateOf(false) }
    if (showStorage) {
        LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
        StorageOverviewDialog(
            usage = uiState.storageUsage,
            clearing = uiState.storageClearing,
            onClear = viewModel::clearStoragePart,
            onDismiss = { showStorage = false },
        )
    }
    var showDeviceDetails by remember { mutableStateOf(false) }
    if (showDeviceDetails) {
        DeviceDetailsDialog { showDeviceDetails = false }
    }
    var showDeviceMedia by remember { mutableStateOf(false) }
    if (showDeviceMedia) {
        MediaSupportDialog { showDeviceMedia = false }
    }
    if (showCredits) {
        com.arflix.tv.ui.components.AboutCreditsDialog { showCredits = false }
    }
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRtlLayoutDirection = LocalLayoutDirection.current == LayoutDirection.Rtl

    val sections = TV_SETTINGS_MENU
    // Telegram, Usenet and the assistant are screens of their own, so this screen starts anew when they close.
    // The link that opened them is kept here, to put the focus back on it.
    var leftFromRow by rememberSaveable { mutableStateOf<Int?>(null) }
    val returnRow = remember { leftFromRow }
    LaunchedEffect(Unit) { leftFromRow = null }
    val initialLocation = remember(initialSection) {
        tvSettingsLocation(
            when (returnRow) {
                null -> initialSection
                LINK_ASSISTANT_ROW -> HOME_SECTION
                else -> SOURCES_SECTION
            }
        )
    }
    val openAssistant = {
        leftFromRow = LINK_ASSISTANT_ROW
        onNavigateToAssistant()
    }

    // Auto-start cloud auth if requested (e.g. from profile selection page)
    LaunchedEffect(autoStartCloudAuth) {
        if (autoStartCloudAuth && !uiState.isLoggedIn) {
            if (isTouchDevice) {
                viewModel.openCloudEmailPasswordDialog()
            } else {
                viewModel.startCloudAuth()
            }
        }
    }

    val arrivesAtTopLevel = initialSection == null && returnRow == null
    var isSidebarFocused by remember { mutableStateOf(arrivesAtTopLevel) }
    val hasProfile = currentProfile != null
    val maxSidebarIndex = topBarMaxIndex(hasProfile)
    var sidebarFocusIndex by remember { mutableIntStateOf(com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.SETTINGS, hasProfile)) }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(sidebarFocusIndex, hasProfile) { sidebarFocusIndex = it }
    var sectionIndex by remember { mutableIntStateOf(initialLocation?.menuIndex ?: 0) }
    // The page opened from a link on the menu entry's page, or null on that page itself.
    // Always null while the focus is in the section column.
    var linkedPage by remember { mutableStateOf(initialLocation?.page) }
    // The section the right-hand panel shows. The section column moves at once, but the
    // panel only follows once the user pauses on a section: composing a full settings
    // panel for every section passed while holding the D-pad cost 80-150 ms frames on
    // real TVs.
    var contentSection by remember {
        mutableStateOf(initialLocation?.page ?: sections[initialLocation?.menuIndex ?: 0])
    }
    var mobilePage by remember(initialSection) {
        mutableStateOf(
            when (initialSection) {
                "iptv" -> "TV"
                "stremio" -> "Addons"
                "home_server" -> "Home Server"
                "catalogs" -> "Catalogs"
                in MobilePages.ALL -> initialSection.orEmpty()
                else -> "MAIN"
            }
        )
    }
    var settingToReveal by rememberSaveable { mutableStateOf(initialSetting) }
    val currentOnSubPageChanged by rememberUpdatedState(onSubPageChanged)
    LaunchedEffect(mobilePage) {
        currentOnSubPageChanged(mobilePage != "MAIN")
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnSubPageChanged(false)
        }
    }
    var contentFocusIndex by remember {
        mutableIntStateOf((returnRow ?: initialRow)?.let { row -> tvRowIndex(contentSection, row) } ?: 0)
    }
    var pluginsMaxIndex by remember { mutableIntStateOf(0) }
    var pluginsEnterTrigger by remember { mutableIntStateOf(-1) }
    var pluginsModalOpen by remember { mutableStateOf(false) }
    var activeZone by remember { mutableStateOf(if (arrivesAtTopLevel) Zone.SIDEBAR else Zone.CONTENT) }
    // sectionIndex is observed outside composition here and below: reading it in the
    // SettingsScreen body restarted the whole (very large) screen on every section step.
    // The panel fades in (and settles up a few dp) when it switches section. Read only in the
    // panel's graphicsLayer block, so the fade itself never recomposes the screen.
    val panelFade = remember { androidx.compose.animation.core.Animatable(1f) }
    val panelFadeScope = rememberCoroutineScope()
    LaunchedEffect(activeZone) {
        snapshotFlow { linkedPage ?: sections[sectionIndex] }.collectLatest { section ->
            if (contentSection == section) return@collectLatest
            if (!isTouchDevice && activeZone == Zone.SECTION) kotlinx.coroutines.delay(SETTINGS_SECTION_SETTLE_MS)
            // Hide before the new panel composes, so it never shows a frame at full opacity.
            panelFade.snapTo(0f)
            contentSection = section
            panelFadeScope.launch {
                panelFade.animateTo(1f, com.arflix.tv.ui.theme.Motion.enter(com.arflix.tv.ui.theme.Motion.STANDARD))
            }
        }
    }

    // Sub-focus for stream integration rows: 0 = toggle, 1 = up, 2 = down, 3 = configure
    var integrationActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for addon rows: 0 = toggle, 1 = delete
    var addonActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for catalog rows: 0 = edit, 1 = up, 2 = down, 3 = layout, 4 = delete
    var catalogActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for IPTV playlist rows: 0 = categories, 1 = enable, 2 = edit, 3 = up, 4 = down, 5 = delete
    // For IPTV category rows: 0 = visibility, 1 = hold and move
    var iptvActionIndex by remember { mutableIntStateOf(0) }
    // The category group currently "held" by its move chip, or null when none
    // is held. While a group is held, D-pad up/down carries it along instead of
    // moving the focus to the next row. It is remembered by name because the
    // ordered list lags behind a move by a frame or more.
    var iptvHeldGroup by remember { mutableStateOf<String?>(null) }
    var showIptvCategoriesSettings by remember { mutableStateOf(false) }
    // Rename dialog state
    var showCatalogRename by remember { mutableStateOf(false) }
    var kidsCatalogOptions by remember { mutableStateOf<CatalogConfig?>(null) }
    var youTubeManagerCatalogId by remember { mutableStateOf<String?>(null) }
    var showYouTubeAddInput by remember { mutableStateOf(false) }
    var youTubeAddUrl by remember { mutableStateOf("") }
    var renameCatalogId by remember { mutableStateOf("") }
    var renameCatalogTitle by remember { mutableStateOf("") }

    // Catalog Pack states
    var showCatalogPackInput by remember { mutableStateOf(false) }
    var catalogPackInputUrl by remember { mutableStateOf("") }
    var showDeletePackConfirm by remember { mutableStateOf(false) }
    var deletePackId by remember { mutableStateOf("") }
    var deletePackName by remember { mutableStateOf("") }

    LaunchedEffect(installPackUrl) {
        if (!installPackUrl.isNullOrBlank()) {
            viewModel.loadPackManifest(installPackUrl)
        }
    }

    // Saved so the link is not offered again when the user comes back to this screen.
    var handledInstallAddonUrl by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(installAddonUrl) {
        if (!installAddonUrl.isNullOrBlank() && installAddonUrl != handledInstallAddonUrl) {
            handledInstallAddonUrl = installAddonUrl
            viewModel.requestAddonInstall(installAddonUrl, fromLink = true)
        }
    }
    // TV only: the addon whose settings page is shown as a QR code.
    var addonConfigureTarget by remember { mutableStateOf<com.arflix.tv.data.model.Addon?>(null) }
    var showCommunityAddons by remember { mutableStateOf(false) }
    LaunchedEffect(showCommunityAddons) {
        if (showCommunityAddons) viewModel.loadCommunityAddons()
    }

    // Input modal states
    var showCustomAddonInput by remember { mutableStateOf(false) }
    var customAddonUrl by remember { mutableStateOf("") }
    var showIptvInput by remember { mutableStateOf(false) }
    var editingIptvIndex by remember { mutableIntStateOf(-1) }
    var showStalkerInput by remember { mutableStateOf(false) }
    var stalkerEditPortal by remember { mutableStateOf("") }
    var stalkerEditMac by remember { mutableStateOf("") }
    var stalkerEditName by remember { mutableStateOf("") }
    // null = adding a new portal; non-null = editing the portal with this id.
    var stalkerEditId by remember { mutableStateOf<String?>(null) }
    var showStalkerRename by remember { mutableStateOf(false) }
    var stalkerRenameId by remember { mutableStateOf("") }
    var stalkerRenameName by remember { mutableStateOf("") }
    var showCatalogInput by remember { mutableStateOf(false) }
    var catalogInputUrl by remember { mutableStateOf("") }
    var showSubtitlePicker by remember { mutableStateOf(false) }
    var subtitlePickerIndex by remember { mutableIntStateOf(0) }
    var showSecondarySubtitlePicker by remember { mutableStateOf(false) }
    var secondarySubtitlePickerIndex by remember { mutableIntStateOf(0) }
    var showAudioLanguagePicker by remember { mutableStateOf(false) }
    var audioLanguagePickerIndex by remember { mutableIntStateOf(0) }
    var showSecondaryAudioPicker by remember { mutableStateOf(false) }
    var secondaryAudioPickerIndex by remember { mutableIntStateOf(0) }
    var showDnsProviderPicker by remember { mutableStateOf(false) }
    var dnsProviderPickerIndex by remember { mutableIntStateOf(0) }
    var showContentLanguagePicker by remember { mutableStateOf(false) }
    var contentLanguagePickerIndex by remember { mutableIntStateOf(0) }
    var showUiModeWarningDialog by remember { mutableStateOf(false) }
    var nextUiMode by remember { mutableStateOf("") }
    var showQualityFiltersModal by remember { mutableStateOf(false) }
    val newsSettingsViewModel: com.arflix.tv.ui.screens.news.NewsSettingsViewModel = hiltViewModel()
    val newsSelection by newsSettingsViewModel.selection.collectAsStateWithLifecycle()
    var newsDialog by remember { mutableStateOf<com.arflix.tv.ui.screens.news.NewsSettingsDialog?>(null) }
    IptvDeleteDialogHost(viewModel)
    com.arflix.tv.ui.screens.news.NewsSettingsDialogHost(newsDialog, newsSettingsViewModel) { newsDialog = null }
    val musicSourcesViewModel: com.arflix.tv.ui.screens.music.MusicSourcesViewModel = hiltViewModel()
    val musicLibrary by musicSourcesViewModel.library.collectAsStateWithLifecycle()
    val musicCacheBytes by musicSourcesViewModel.cacheBytes.collectAsStateWithLifecycle()
    var showMusicSources by remember { mutableStateOf(false) }
    if (showMusicSources) {
        com.arflix.tv.ui.screens.music.MusicSourcesDialog(musicSourcesViewModel) { showMusicSources = false }
    }
    var showQualityFilterEditor by remember { mutableStateOf(false) }
    var editingQualityFilterId by remember { mutableStateOf<String?>(null) }
    var qualityFilterDeviceName by remember { mutableStateOf("") }
    var showAiModelDialog by remember { mutableStateOf(false) }
    var showAiApiKeyDialog by remember { mutableStateOf(false) }
    var showBilingualSettingsDialog by remember { mutableStateOf(false) }
    var showHomeBillboardDialog by remember { mutableStateOf(false) }
    var showCustomPosterDialog by remember { mutableStateOf(false) }
    var showCustomUserAgentDialog by remember { mutableStateOf(false) }
    var qualityFilterRegexPattern by remember { mutableStateOf("") }
    var showHomeServerInput by remember { mutableStateOf(false) }
    var showPlexHomeServerInput by remember { mutableStateOf(false) }
    var homeServerUrl by remember { mutableStateOf("") }
    var homeServerDisplayName by remember { mutableStateOf("") }
    var homeServerUsername by remember { mutableStateOf("") }
    var homeServerPassword by remember { mutableStateOf("") }
    var plexHomeServerDisplayName by remember { mutableStateOf("") }
    var plexHomeServerUrl by remember { mutableStateOf("") }

    val stremioAddons = remember(uiState.addons) {
        uiState.addons.filter { it.runtimeKind == RuntimeKind.STREMIO }
    }

    // The categories page in one place, so the focus arithmetic below and the
    // page itself can never disagree about which list is on screen.
    val iptvTabBarVisible = uiState.iptvSelectedHasCatalogTabs
    val iptvCatalogKind = uiState.iptvCategoryTab.catalogKind()
    val iptvCatalogCategories = when (iptvCatalogKind) {
        StalkerCatalogKind.MOVIES -> uiState.iptvStalkerVodCategories
        StalkerCatalogKind.SERIES -> uiState.iptvStalkerSeriesCategories
        null -> emptyList()
    }
    val orderedLiveGroups = remember(
        uiState.iptvSelectedPlaylistId, uiState.iptvAvailableGroups, uiState.iptvGroupOrder
    ) {
        orderedIptvGroups(
            uiState.iptvSelectedPlaylistId.orEmpty(),
            uiState.iptvAvailableGroups,
            uiState.iptvGroupOrder
        )
    }

    val sectionMaxIndex: (String) -> Int = { section ->
        when (section) {
            in tvGeneralSectionIds -> (tvGeneralRowsForSection(section).size - 1).coerceAtLeast(0)
            "iptv" -> if (showIptvCategoriesSettings) {
                if (iptvCatalogKind != null) {
                    // Tab bar + (bulk-toggle row) + category rows.
                    lastStalkerCategoryIndex(iptvCatalogCategories.size)
                } else {
                val groups = orderedLiveGroups
                // (Tab bar) + reset row + (bulk-toggle row) + category rows.
                groups.size + (firstIptvGroupIndex(groups, iptvTabBarVisible) - 1)
                }
            } else {
                // Add-Playlist + M3U rows + Stalker rows + order + VOD search
                // + EPG actions + favorites-on-home + refresh + clear + fallback logos + start in last channel
                // + merge channels from several sources
                9 + uiState.iptvPlaylists.size + uiState.iptvStalkerPortals.size
            }
            "stream_integrations" -> uiState.streamProviderItems.size
            "home_server" -> uiState.homeServerConnections.size + 3
            "catalogs" -> uiState.catalogs.size + 2 // Add + Import + Built-in collections toggle + catalogs
            "stremio" -> stremioAddons.size + 2 // rows + refresh + community + add button
            "plugins" -> pluginsMaxIndex
            in tvAccountSectionIds -> tvAccountRows(section).lastIndex
            else -> 0
        }
    }

    val focusRequester = remember { FocusRequester() }
    val scrollState = key(contentSection, showIptvCategoriesSettings) { rememberScrollState() }
    val sectionScrollState = rememberScrollState()
    // Keeps a focused row clear of the faded edges, with the heading above it in view.
    val revealMargin = with(androidx.compose.ui.platform.LocalDensity.current) { 32.dp.toPx() }
    val focusTracker = remember(contentSection, showIptvCategoriesSettings) { SettingsFocusTracker() }
    val sectionFocusTracker = remember { SettingsFocusTracker() }
    val openSubtitlePicker = {
        viewModel.refreshSubtitleOptions()
        val options = uiState.subtitleOptions
        subtitlePickerIndex = options.indexOfFirst { it.equals(uiState.defaultSubtitle, ignoreCase = true) }
            .coerceAtLeast(0)
        showSubtitlePicker = true
    }
    val openSecondarySubtitlePicker = {
        viewModel.refreshSubtitleOptions()
        val options = uiState.subtitleOptions
        secondarySubtitlePickerIndex = options.indexOfFirst { it.equals(uiState.secondarySubtitle, ignoreCase = true) }
            .coerceAtLeast(0)
        showSecondarySubtitlePicker = true
    }
    val openAudioLanguagePicker = {
        viewModel.refreshAudioLanguageOptions()
        val options = uiState.audioLanguageOptions
        audioLanguagePickerIndex = options.indexOfFirst { it.equals(uiState.defaultAudioLanguage, ignoreCase = true) }
            .coerceAtLeast(0)
        showAudioLanguagePicker = true
    }
    val openSecondaryAudioPicker = {
        viewModel.refreshAudioLanguageOptions()
        secondaryAudioPickerIndex = secondaryAudioLanguageOptions(uiState.audioLanguageOptions)
            .indexOfFirst { it.equals(uiState.secondaryAudioLanguage, ignoreCase = true) }
            .coerceAtLeast(0)
        showSecondaryAudioPicker = true
    }
    val openDnsProviderPicker = {
        val options = uiState.dnsProviderOptions
        dnsProviderPickerIndex = options.indexOfFirst { it.equals(uiState.dnsProvider, ignoreCase = true) }
            .coerceAtLeast(0)
        showDnsProviderPicker = true
    }
    val openIptvCategories: (String) -> Unit = { playlistId ->
        viewModel.setIptvSelectedPlaylistId(playlistId)
        showIptvCategoriesSettings = true
        activeZone = Zone.CONTENT
        contentFocusIndex = 0
        iptvActionIndex = 0
        iptvHeldGroup = null
    }
    val openContentLanguagePicker = {
        contentLanguagePickerIndex = TMDB_LANGUAGES.indexOfFirst { it.first == uiState.contentLanguage }.coerceAtLeast(0)
        showContentLanguagePicker = true
    }
    val openUiModeWarningDialog = {
        nextUiMode = when (uiState.deviceModeOverride) {
            "auto" -> "tv"
            "tv" -> "tablet"
            "tablet" -> "phone"
            else -> "auto"
        }
        showUiModeWarningDialog = true
    }

    LaunchedEffect(showSubtitlePicker, uiState.subtitleOptions) {
        if (showSubtitlePicker) {
            val options = uiState.subtitleOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.defaultSubtitle, ignoreCase = true) }
            subtitlePickerIndex = if (targetIndex >= 0) targetIndex else subtitlePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showSecondarySubtitlePicker, uiState.subtitleOptions) {
        if (showSecondarySubtitlePicker) {
            val options = uiState.subtitleOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.secondarySubtitle, ignoreCase = true) }
            secondarySubtitlePickerIndex = if (targetIndex >= 0) targetIndex else secondarySubtitlePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showAudioLanguagePicker, uiState.audioLanguageOptions) {
        if (showAudioLanguagePicker) {
            val options = uiState.audioLanguageOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.defaultAudioLanguage, ignoreCase = true) }
            audioLanguagePickerIndex = if (targetIndex >= 0) targetIndex else audioLanguagePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showDnsProviderPicker, uiState.dnsProviderOptions) {
        if (showDnsProviderPicker) {
            val options = uiState.dnsProviderOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.dnsProvider, ignoreCase = true) }
            dnsProviderPickerIndex = if (targetIndex >= 0) targetIndex else dnsProviderPickerIndex.coerceIn(0, maxIndex)
        }
    }

    // Reset content scroll AND position cache when switching sections.
    LaunchedEffect(contentSection, uiState.catalogs.size) {
        if (contentSection == "catalogs") {
            contentFocusIndex = contentFocusIndex.coerceAtMost(uiState.catalogs.size + 2)
        }
    }

    // Also while focus is elsewhere: leaving the column in the middle of a held key must not leave
    // the selected section out of view.
    LaunchedEffect(Unit) {
        if (isTouchDevice) return@LaunchedEffect
        snapshotFlow { sectionIndex }.collectLatest { index ->
            androidx.compose.runtime.withFrameNanos { }
            sectionFocusTracker.revealDelta(index, revealMargin)?.let { delta ->
                val target = if (index == 0) 0
                    else (sectionScrollState.value + delta).toInt().coerceIn(0, sectionScrollState.maxValue)
                if (target != sectionScrollState.value) sectionScrollState.animateScrollTo(target, tween(100, easing = FastOutSlowInEasing))
                return@collectLatest
            }
            val maxScroll = sectionScrollState.maxValue
            if (maxScroll <= 0) return@collectLatest
            val maxIndex = sections.lastIndex.coerceAtLeast(1)
            val ratio = index.coerceIn(0, maxIndex).toFloat() / maxIndex.toFloat()
            val targetScroll = (maxScroll * ratio).toInt().coerceIn(0, maxScroll)
            if (abs(sectionScrollState.value - targetScroll) > 24) {
                // Keep the transition short and cancellable. A long default spring
                // makes rapid DPAD presses feel delayed and leaves the sidebar behind.
                sectionScrollState.animateScrollTo(
                    targetScroll,
                    animationSpec = tween(100, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // TV reveals measured rows; touch uses native bring-into-view. A new
    // subpage gets its own tracker even if its first focused index is unchanged.
    LaunchedEffect(
        focusTracker,
        contentSection,
        activeZone,
        uiState.catalogs.size,
        uiState.addons.size
    ) {
        if (activeZone != Zone.CONTENT) return@LaunchedEffect
        if (!isTouchDevice && contentSection == "catalogs") return@LaunchedEffect

        // Observe focus outside composition. Restarting the whole SettingsScreen for
        // every row move recreates unrelated panels and their callbacks on the UI thread.
        snapshotFlow { contentFocusIndex }.collectLatest { focusedIndex ->
            if (!isTouchDevice) {
                // Let newly selected sections attach; never retain detached coordinates.
                androidx.compose.runtime.withFrameNanos { }
                // The focused row opens its explanation: measure once that is laid out.
                val grouped = contentSection in tvGeneralSectionIds
                if (grouped) androidx.compose.runtime.withFrameNanos { }
                focusTracker.revealDelta(focusedIndex, if (grouped) revealMargin else 0f)?.let { delta ->
                    // The first row brings the section's title back with it.
                    val target = if (grouped && focusedIndex == 0) 0
                        else (scrollState.value + delta).toInt().coerceIn(0, scrollState.maxValue)
                    if (target != scrollState.value) scrollState.animateScrollTo(target, tween(100, easing = FastOutSlowInEasing))
                    return@collectLatest
                }
            }

            val requester = focusTracker.requesters[focusedIndex]
            if (requester != null && isTouchDevice) {
                runCatching { requester.bringIntoView() }
                return@collectLatest
            }

            // Fall back to the ratio only while measured positions are unknown.
            val maxScroll = scrollState.maxValue
            val currentScroll = scrollState.value
            if (maxScroll <= 0) return@collectLatest
            val currentSection = contentSection
            val maxIndex = sectionMaxIndex(currentSection).coerceAtLeast(1)
            val clampedFocus = focusedIndex.coerceIn(0, maxIndex)
            val ratio = clampedFocus.toFloat() / maxIndex.toFloat()
            val targetScroll = (maxScroll * ratio).toInt().coerceIn(0, maxScroll)
            if (abs(currentScroll - targetScroll) > 24) {
                if (isTouchDevice) {
                    scrollState.animateScrollTo(targetScroll)
                } else {
                    scrollState.animateScrollTo(
                        targetScroll,
                        animationSpec = tween(100, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    LaunchedEffect(showIptvInput) {
        if (!showIptvInput) {
            editingIptvIndex = -1
        }
    }

    var showCloudDisconnectConfirm by remember { mutableStateOf(false) }
    var showTraktDisconnectConfirm by remember { mutableStateOf(false) }
    var showMdbListDisconnectConfirm by remember { mutableStateOf(false) }
    var cloudDialogEmail by remember { mutableStateOf("") }
    var cloudDialogPassword by remember { mutableStateOf("") }

    LaunchedEffect(uiState.showCloudEmailPasswordDialog) {
        if (uiState.showCloudEmailPasswordDialog) {
            cloudDialogEmail = ""
            cloudDialogPassword = ""
        }
    }

    LaunchedEffect(uiState.shouldSwitchProfile) {
        if (uiState.shouldSwitchProfile) {
            viewModel.onCloudProfileSwitchHandled()
            onSwitchProfile()
        }
    }

    fun openCatalogEditor(catalog: CatalogConfig) {
        if (uiState.isKidsProfile && com.arflix.tv.data.repository.KidsTrustedTitles.isTrustedSource(catalog)) {
            kidsCatalogOptions = catalog
        } else if (uiState.isKidsProfile && com.arflix.tv.data.repository.KidsTrustedCatalogs.isApprovable(catalog)) {
            viewModel.openKidsCatalogApproval(catalog)
        } else {
            renameCatalogId = catalog.id
            renameCatalogTitle = catalog.title
            showCatalogRename = true
        }
    }

    val hasBlockingModal by remember { derivedStateOf {
        showCustomAddonInput ||
        showCommunityAddons ||
        showIptvInput ||
        showStalkerInput ||
        showStalkerRename ||
        showHomeServerInput ||
        showPlexHomeServerInput ||
        showCatalogInput ||
        showCatalogRename ||
        kidsCatalogOptions != null ||
        uiState.kidsListApproval != null ||
        uiState.kidsCatalogApproval != null ||
        youTubeManagerCatalogId != null ||
        showYouTubeAddInput ||
        uiState.pendingYouTubeUrl != null ||
        showSubtitlePicker ||
        showSecondarySubtitlePicker ||
        showAudioLanguagePicker ||
        showDnsProviderPicker ||
        showContentLanguagePicker ||
        showUiModeWarningDialog ||
        showQualityFiltersModal ||
        newsDialog != null ||
        showMusicSources ||
        showQualityFilterEditor ||
        showCredits || showPlaybackCompatibility || showStorage ||
        addonConfigureTarget != null ||
        showAiModelDialog ||
        showAiApiKeyDialog ||
        showBilingualSettingsDialog ||
        showHomeBillboardDialog ||
        showCustomPosterDialog ||
        showCustomUserAgentDialog ||
        uiState.aiKeyServerState.isActive ||
        uiState.showCloudPairDialog ||
        uiState.showCloudEmailPasswordDialog ||
        uiState.traktCode != null ||
        uiState.weTrakrCode != null ||
        uiState.simklUserCode != null ||
        uiState.mdbListCode != null ||
        uiState.showMdbListApiKeyDialog ||
        uiState.plexHomeServerAuth != null ||
        uiState.showAppUpdateDialog ||
        uiState.showUnknownSourcesDialog ||
        showCloudDisconnectConfirm ||
        showTraktDisconnectConfirm ||
        showMdbListDisconnectConfirm ||
        showCatalogPackInput ||
        showDeletePackConfirm ||
        uiState.isPackLoading ||
        uiState.packError != null ||
        uiState.pendingPackManifest != null ||
        pluginsModalOpen
    } }

    val inputFocusModifier = rememberSettingsInputFocusModifier(focusRequester, !isTouchDevice, hasBlockingModal)

    // Same D-pad repeat throttle as Home and Details, so holding a direction
    // key walks the settings lists at a readable pace instead of blurring.
    val dpadRepeatGate = rememberArvioDpadRepeatGate(
        horizontalMinRepeatIntervalMs = 80L,
        verticalMinRepeatIntervalMs = 112L
    )

    val resetRowActions: () -> Unit = {
        integrationActionIndex = 0
        addonActionIndex = 0
        iptvActionIndex = 0
        iptvHeldGroup = null
        catalogActionIndex = 0
    }
    // Swaps the panel at once: the page and the focus on it have to change together.
    val showPage: (String?, Int) -> Unit = { page, focusIndex ->
        resetRowActions()
        showIptvCategoriesSettings = false
        linkedPage = page
        contentSection = page ?: sections[sectionIndex]
        contentFocusIndex = focusIndex
        panelFadeScope.launch {
            panelFade.snapTo(0f)
            panelFade.animateTo(1f, com.arflix.tv.ui.theme.Motion.enter(com.arflix.tv.ui.theme.Motion.STANDARD))
        }
    }
    val openSettingsLink: (Int) -> Unit = { rowId ->
        when (rowId) {
            LINK_TELEGRAM_ROW -> {
                leftFromRow = rowId
                onNavigateToTelegramSettings()
            }
            LINK_ASSISTANT_ROW -> openAssistant()
            LINK_USENET_ROW -> {
                leftFromRow = rowId
                onNavigateToUsenetSettings()
            }
            else -> {
                activeZone = Zone.CONTENT
                showPage(tvSettingsLinkTarget(rowId), 0)
                if (rowId == LINK_SOURCE_ORDER_ROW && uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) {
                    integrationActionIndex = 1
                }
            }
        }
    }
    // One step out of the panel: from a linked page to the page it was opened from, and from
    // there to the section column.
    val leaveContent: () -> Unit = {
        val page = linkedPage
        if (page != null) {
            showPage(null, tvSettingsLinkIndex(sections[sectionIndex], page))
        } else {
            resetRowActions()
            activeZone = Zone.SECTION
        }
    }

    // One press used to reach two receivers: this screen's key handling consumed
    // Key.Back on the way down, and the system's back dispatcher invoked
    // BackHandler on its own afterwards - so the categories screen closed and the
    // zone stepped back as well, two views for one press. Consuming the key event
    // cannot prevent that: the app sets android:enableOnBackInvokedCallback, so
    // the dispatcher hears about the press through its own channel and does not
    // care whether a view swallowed the key. Everywhere else the two receivers
    // happened to do the same thing, which is why the double step stayed
    // invisible until the categories screen made them differ.
    //
    // BackHandler is therefore the only owner of Back. It is also the one that
    // always arrives: on API 33+ through the back dispatcher, below that through
    // Activity.onKeyUp, which now reaches it because nothing consumes the key any
    // more. Key.Escape keeps its own branch in the key handling below - no
    // dispatcher speaks for it - and calls the same lambda, so the two can never
    // drift apart.
    val topBarReveal = com.arflix.tv.ui.components.rememberTopBarReveal(activeZone == Zone.SIDEBAR)
    val goBack: () -> Unit = {
        when (activeZone) {
            Zone.SIDEBAR -> onBack()
            Zone.SECTION -> {
                activeZone = Zone.SIDEBAR
                isSidebarFocused = true
            }
            Zone.CONTENT -> {
                val inIptvCategories =
                    linkedPage == "iptv" && showIptvCategoriesSettings
                when {
                    // Let go of the group, but stay on the categories screen.
                    inIptvCategories && iptvHeldGroup != null -> iptvHeldGroup = null
                    inIptvCategories -> {
                        showIptvCategoriesSettings = false
                        contentFocusIndex = 0
                        iptvActionIndex = 0
                    }
                    else -> leaveContent()
                }
            }
        }
    }

    BackHandler(enabled = !isTouchDevice && !hasBlockingModal) {
        // Here and not in goBack(): Left leaves a page the same way, but keeps the bar as it is.
        topBarReveal.show()
        goBack()
    }
    BackHandler(enabled = isTouchDevice && mobilePage == "MAIN" && currentProfile == null && !hasBlockingModal) { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
            .then(inputFocusModifier)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                    if (isTouchDevice) return@onPreviewKeyEvent false
                    if (hasBlockingModal) return@onPreviewKeyEvent false

                // One physical OK press is one action, even when a remote repeats it.
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter)) {
                    return@onPreviewKeyEvent true
                }

                if (event.type == KeyEventType.KeyUp && isArvioDpadNavigationKey(event.key)) {
                    dpadRepeatGate.reset()
                }
                if (
                    event.type == KeyEventType.KeyDown &&
                    isArvioDpadNavigationKey(event.key) &&
                    dpadRepeatGate.shouldSkip(
                        keyCode = event.nativeKeyEvent.keyCode,
                        repeatCount = event.nativeKeyEvent.repeatCount,
                        nowMs = SystemClock.elapsedRealtime()
                    )
                ) {
                    return@onPreviewKeyEvent true
                }

                if (event.type == KeyEventType.KeyDown) {
                    topBarReveal.onKeyDown(event.key, activeZone == Zone.SIDEBAR,
                        reachesTop = (if (activeZone == Zone.CONTENT) contentFocusIndex else sectionIndex) <= 1)
                    val currentSection = linkedPage ?: sections[sectionIndex]
                    val focusedStremioAddon = stremioAddons.getOrNull(contentFocusIndex)
                    val focusedStremioAddonMaxAction = focusedStremioAddon
                        ?.let { addonRowActions(it).size - 1 }
                        ?: 0

                    val isRtl = isRtlLayoutDirection
                    val actualKey = event.key
                    val logicalKey = if (isRtl) {
                        when (actualKey) {
                            Key.DirectionLeft -> Key.DirectionRight
                            Key.DirectionRight -> Key.DirectionLeft
                            else -> actualKey
                        }
                    } else actualKey

                    // "Hold and move": while a category group is held, D-pad
                    // up/down carries the group along instead of moving the
                    // focus. Returns true when the press was consumed by it.
                    val moveHeldIptvGroup: (Boolean) -> Boolean = handler@{ moveUp ->
                        val heldGroup = iptvHeldGroup
                        // Never on the movies or series tab: there is no order
                        // to carry a category along in (see the tab bar).
                        if (heldGroup == null || currentSection != "iptv" ||
                            !showIptvCategoriesSettings || iptvCatalogKind != null
                        ) {
                            return@handler false
                        }
                        val heldPlaylistId = uiState.iptvSelectedPlaylistId.orEmpty()
                        val heldGroups = orderedLiveGroups
                        val heldFirstIndex = firstIptvGroupIndex(heldGroups, iptvTabBarVisible)
                        if (heldGroup !in heldGroups || contentFocusIndex - heldFirstIndex !in heldGroups.indices) {
                            // The group is gone (the playlist reloaded) or the focus is not on a
                            // category row at all - let go and navigate normally. The position
                            // itself stays with contentFocusIndex: reading it back out of the
                            // ordered list would lag behind a move that is still being written.
                            iptvHeldGroup = null
                            return@handler false
                        }
                        val target = heldGroupMoveTarget(contentFocusIndex, heldFirstIndex, heldGroups.size, moveUp)
                        if (target != null) {
                            if (moveUp) viewModel.moveIptvGroupUp(heldPlaylistId, heldGroup)
                            else viewModel.moveIptvGroupDown(heldPlaylistId, heldGroup)
                            contentFocusIndex = target
                        }
                        // At the very top or bottom nothing moves, but the group
                        // stays held and the press is swallowed.
                        true
                    }

                    // Sub-focus column the categories screen keeps when the focus
                    // steps to [targetIndex]. Only there - the playlist rows carry
                    // six chips and the catalog rows five, so clamping them needs a
                    // rule per row type and is a change of its own.
                    val nextIptvActionIndex: (Int) -> Int = { targetIndex ->
                        if (currentSection == "iptv" && showIptvCategoriesSettings) {
                            when {
                                // Landing on the tab bar: the column is the tab
                                // cursor, so it shows which tab is open rather
                                // than starting at the left every time.
                                iptvTabBarVisible && targetIndex == 0 -> uiState.iptvCategoryTab.ordinal
                                // A catalog row carries one chip, so there is
                                // no column to keep.
                                iptvCatalogKind != null -> 0
                                else -> {
                                    val groups = orderedLiveGroups
                                    keptIptvActionIndex(
                                        actionIndex = iptvActionIndex,
                                        targetFocusIndex = targetIndex,
                                        firstGroupIndex = firstIptvGroupIndex(groups, iptvTabBarVisible),
                                        groupCount = groups.size
                                    )
                                }
                            }
                        } else 0
                    }

                    when (logicalKey) {
                        // Key.Back deliberately absent: BackHandler owns it, see goBack().
                        Key.Escape -> {
                            goBack()
                            true
                        }
                        Key.DirectionLeft -> {
                            when (activeZone) {
                                Zone.CONTENT -> {
                                    iptvHeldGroup = null
                                    val m3uCount = uiState.iptvPlaylists.size
                                    val stalkerCount = uiState.iptvStalkerPortals.size
                                    val stalkerStart = m3uCount + 1
                                    val stalkerEnd = m3uCount + stalkerCount
                                    if (currentSection == "stream_integrations") {
                                        if (contentFocusIndex == 0 && integrationActionIndex > 0) {
                                            integrationActionIndex--
                                        } else if (contentFocusIndex > 0 && integrationActionIndex > 0) {
                                            integrationActionIndex--
                                        } else {
                                            goBack()
                                        }
                                    } else if (currentSection == "stremio" && contentFocusIndex < stremioAddons.size && addonActionIndex > 0) {
                                        addonActionIndex--
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvTabBarVisible && contentFocusIndex == 0 && iptvActionIndex > 0
                                    ) {
                                        val previous = StalkerCategoryTab.entries.getOrNull(iptvActionIndex - 1)
                                        if (previous != null) {
                                            iptvActionIndex--
                                            viewModel.setIptvCategoryTab(previous)
                                        }
                                    } else if (currentSection == "iptv" &&
                                        iptvActionIndex > 0 &&
                                        (
                                            showIptvCategoriesSettings && contentFocusIndex > 0 ||
                                                !showIptvCategoriesSettings && (contentFocusIndex in 1..m3uCount || (stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd))
                                            )
                                    ) {
                                        iptvActionIndex--
                                    } else if (currentSection == "catalogs" && contentFocusIndex > 2 && catalogActionIndex > 0) {
                                        catalogActionIndex--
                                    } else {
                                        goBack()
                                    }
                                }
                                Zone.SECTION -> {
                                    Unit
                                }
                                Zone.SIDEBAR -> {
                                    if (sidebarFocusIndex > 0) {
                                        sidebarFocusIndex = (sidebarFocusIndex - 1).coerceIn(0, maxSidebarIndex)
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    if (sidebarFocusIndex < maxSidebarIndex) {
                                        sidebarFocusIndex = (sidebarFocusIndex + 1).coerceIn(0, maxSidebarIndex)
                                    }
                                }
                                Zone.SECTION -> {
                                    activeZone = Zone.CONTENT
                                    integrationActionIndex = if (currentSection == "stream_integrations" && contentFocusIndex == 0) {
                                        if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) 1 else 0
                                    } else {
                                        0
                                    }
                                    addonActionIndex = 0
                                    iptvActionIndex = 0
                                    iptvHeldGroup = null
                                    catalogActionIndex = 0
                                }
                                Zone.CONTENT -> {
                                    iptvHeldGroup = null
                                    val m3uCount = uiState.iptvPlaylists.size
                                    val stalkerCount = uiState.iptvStalkerPortals.size
                                    val stalkerStart = m3uCount + 1
                                    val stalkerEnd = m3uCount + stalkerCount
                                    if (currentSection == "stream_integrations") {
                                        val maxAction = if (contentFocusIndex == 0) {
                                            1
                                        } else {
                                            if (uiState.streamProviderItems.size > 1) 2 else 0
                                        }
                                        if (integrationActionIndex < maxAction) {
                                            integrationActionIndex++
                                        }
                                    } else if (currentSection == "stremio" &&
                                        contentFocusIndex in 0 until stremioAddons.size &&
                                        addonActionIndex < focusedStremioAddonMaxAction
                                    ) {
                                        addonActionIndex++
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvTabBarVisible && contentFocusIndex == 0
                                    ) {
                                        // On the tab bar the cursor and the open
                                        // tab are the same thing: stepping to the
                                        // next button opens it, no OK needed.
                                        val next = StalkerCategoryTab.entries.getOrNull(iptvActionIndex + 1)
                                        if (next != null) {
                                            iptvActionIndex++
                                            viewModel.setIptvCategoryTab(next)
                                        }
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvCatalogKind == null &&
                                        contentFocusIndex >= firstIptvGroupIndex(
                                            orderedLiveGroups,
                                            iptvTabBarVisible
                                        ) &&
                                        iptvActionIndex < 1
                                    ) {
                                        iptvActionIndex++
                                    } else if (currentSection == "iptv" && !showIptvCategoriesSettings && contentFocusIndex in 1..m3uCount && iptvActionIndex < iptvRowMaxAction()) {
                                        iptvActionIndex++
                                    } else if (currentSection == "iptv" && !showIptvCategoriesSettings && stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd && iptvActionIndex < iptvRowMaxAction()) {
                                        iptvActionIndex++
                                    } else if (currentSection == "catalogs" && contentFocusIndex > 2 && catalogActionIndex < 5) {
                                        catalogActionIndex++
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> Unit
                                Zone.SECTION -> {
                                    if (sectionIndex > 0) {
                                        sectionIndex--
                                        contentFocusIndex = 0 // Reset content focus when changing section
                                        integrationActionIndex = 0
                                        addonActionIndex = 0
                                        iptvActionIndex = 0
                                        iptvHeldGroup = null
                                        catalogActionIndex = 0
                                        showIptvCategoriesSettings = false
                                    } else {
                                        activeZone = Zone.SIDEBAR
                                        isSidebarFocused = true
                                    }
                                }
                                Zone.CONTENT -> {
                                    if (!moveHeldIptvGroup(true)) {
                                        if (contentFocusIndex > 0) {
                                            contentFocusIndex--
                                            integrationActionIndex = if (currentSection == "stream_integrations" && contentFocusIndex == 0) {
                                                if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) 1 else 0
                                            } else {
                                                0
                                            }
                                            addonActionIndex = 0 // Reset to toggle when changing rows
                                            iptvActionIndex = nextIptvActionIndex(contentFocusIndex)
                                            iptvHeldGroup = null
                                            catalogActionIndex = 0
                                        } else if (linkedPage == null) {
                                            // Not on a page reached from a row, such as the playlists
                                            // and their categories: walking up a list runs into its
                                            // top edge all the time, and handing the focus to the
                                            // section column there drops the user out of the page they
                                            // are working in. Back leaves it, Up does not.
                                            activeZone = Zone.SECTION
                                        }
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionDown -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    activeZone = Zone.SECTION
                                    isSidebarFocused = false
                                }
                                Zone.SECTION -> {
                                    if (sectionIndex < sections.size - 1) {
                                        sectionIndex++
                                        contentFocusIndex = 0 // Reset content focus when changing section
                                        integrationActionIndex = 0
                                        addonActionIndex = 0
                                        iptvActionIndex = 0
                                        iptvHeldGroup = null
                                        catalogActionIndex = 0
                                        showIptvCategoriesSettings = false
                                    }
                                }
                                Zone.CONTENT -> {
                                    if (!moveHeldIptvGroup(false)) {
                                        val maxIndex = sectionMaxIndex(currentSection)
                                        if (contentFocusIndex < maxIndex) {
                                            contentFocusIndex++
                                            integrationActionIndex = 0
                                            addonActionIndex = 0 // Reset to toggle when changing rows
                                            iptvActionIndex = nextIptvActionIndex(contentFocusIndex)
                                            iptvHeldGroup = null
                                            catalogActionIndex = 0
                                        }
                                    }
                                }
                            }
                            true
                        }
                        Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    if (hasProfile && sidebarFocusIndex == 0) {
                                        onSwitchProfile()
                                    } else {
                                        when (topBarFocusedItem(sidebarFocusIndex, hasProfile)) {
                                            SidebarItem.SEARCH -> onNavigateToSearch()
                                            SidebarItem.HOME -> onNavigateToHome()
                                            SidebarItem.TV -> onNavigateToTv()
                                            SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                                            SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open()
                                            SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open()
                                            SidebarItem.SETTINGS -> { /* Already here */ }
                                            null -> Unit
                                        }
                                    }
                                }
                                Zone.SECTION -> activeZone = Zone.CONTENT
                                Zone.CONTENT -> {
                                    when (currentSection) {
                                        in tvGeneralSectionIds -> {
                                            when (tvGeneralRowsForSection(currentSection).getOrNull(contentFocusIndex)) {
                                                in TV_SETTINGS_LINK_ROWS ->
                                                    openSettingsLink(tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                0 -> openContentLanguagePicker()
                                                1 -> openSubtitlePicker()
                                                2 -> openSecondarySubtitlePicker()
                                                3 -> openAudioLanguagePicker()
                                                SECONDARY_AUDIO_ROW -> openSecondaryAudioPicker()
                                                AUTO_SOURCE_FAILOVER_ROW -> viewModel.setAutoSourceFailover(!uiState.autoSourceFailover)
                                                P2P_TORRENTS_ROW -> com.arflix.tv.p2p.P2pSettings.toggle()
                                                EXTERNAL_PLAYER_ROW -> viewModel.setExternalPlayer(!uiState.externalPlayer)
                                                4 -> viewModel.cycleSubtitleSize()
                                                5 -> viewModel.cycleSubtitleColor()
                                                6 -> viewModel.cycleSubtitleOffset()
                                                7 -> viewModel.cycleSubtitleStyle()
                                                SUBTITLE_OUTLINE_COLOR_ROW -> viewModel.cycleSubtitleOutlineColor()
                                                42 -> viewModel.cycleSubtitleFont()
                                                8 -> viewModel.toggleSubtitleStylized()
                                                9 -> viewModel.setFilterSubtitlesByLanguage(!uiState.filterSubtitlesByLanguage)
                                                45 -> viewModel.setUseForcedSubtitles(!uiState.useForcedSubtitles)
                                                BILINGUAL_SUBTITLES_ROW -> showBilingualSettingsDialog = true
                                                10 -> viewModel.setAutoPlayNext(!uiState.autoPlayNext)
                                                11 -> viewModel.setAutoPlaySingleSource(!uiState.autoPlaySingleSource)
                                                12 -> viewModel.cycleAutoPlayMinQuality()
                                                43 -> viewModel.cycleAutoPlayMaxQuality()
                                                44 -> viewModel.cycleAutoPlayMaxSize()
                                                13 -> viewModel.setTrailerAutoPlay(!uiState.trailerAutoPlay)
                                                14 -> viewModel.setTrailerSoundEnabled(!uiState.trailerSoundEnabled)
                                                15 -> viewModel.cycleFrameRateMatchingMode()
                                                16 -> showQualityFiltersModal = true
                                                17 -> viewModel.toggleCardLayoutMode()
                                                18 -> openUiModeWarningDialog()
                                                20 -> viewModel.setOledBlackBackground(!uiState.oledBlackBackground)
                                                21 -> viewModel.cycleClockFormat()
                                                22 -> viewModel.setShowBudget(!uiState.showBudget)
                                                41 -> viewModel.setShowEpisodeRatings(!uiState.showEpisodeRatings)
                                                46 -> viewModel.cycleAnimeStructuringStyle()
                                                 36 -> viewModel.setSmoothScrolling(!uiState.smoothScrolling)
                                                23 -> viewModel.setSpoilerBlurEnabled(!uiState.spoilerBlurEnabled)
                                                24 -> viewModel.cycleAccentColor()
                                                25 -> openDnsProviderPicker()
                                                26 -> viewModel.setShowLoadingStats(!uiState.showLoadingStats)
                                                35 -> showCustomUserAgentDialog = true
                                                27 -> viewModel.cycleVolumeBoost()
                                                28 -> viewModel.setSubtitleAiEnabled(!uiState.subtitleAiEnabled)
                                                29 -> showAiModelDialog = true
                                                30 -> viewModel.setSubtitleAiAutoSelect(!uiState.subtitleAiAutoSelect)
                                                38 -> viewModel.setSubtitleAiFindBestMatch(!uiState.subtitleAiFindBestMatch)
                                                48 -> viewModel.setSubtitleHearingSync(!uiState.subtitleHearingSync)
                                                39 -> viewModel.setSubtitlePreloadEnabled(!uiState.subtitlePreloadEnabled)
                                                40 -> viewModel.setDolbyVisionCompatEnabled(!uiState.dolbyVisionCompatEnabled)
                                                31 -> viewModel.setSubtitleRemoveHearingImpaired(!uiState.subtitleRemoveHearingImpaired)
                                                32 -> showAiApiKeyDialog = true
                                                33 -> viewModel.startAiKeyServer()
                                                51, 52 -> onLiveAiSubsRowClick(context, tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                34 -> viewModel.cycleTrailerDelay()
                                                47 -> viewModel.cycleGuideRowCount()
                                                37 -> viewModel.setTrailerInCards(!uiState.trailerInCards)
                                                49 -> viewModel.cycleHomeStyle()
                                                HOME_BILLBOARD_ROW -> showHomeBillboardDialog = true
                                                CUSTOM_POSTER_ROW -> showCustomPosterDialog = true
                                                TITLE_COLORS_ROW -> com.arflix.tv.ui.theme.VisualEffects.toggleTitleColors(context)
                                                LIGHT_MODE_ROW -> com.arflix.tv.ui.theme.VisualEffects.toggleLightMode(context)
                                                50 -> viewModel.setWatchlistOnHome(!uiState.watchlistOnHome)
                                                59 -> viewModel.setComingUpOnHome(!uiState.comingUpOnHome)
                                                53 -> viewModel.cyclePlaybackCacheSize()
                                                VOD_BUFFER_ROW -> com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleVod(context)
                                                LIVE_BUFFER_ROW -> com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleLive(context)
                                                LIVE_TIMESHIFT_ROW -> com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs.cycle(context)
                                                ADDON_PUBLIC_GUIDE_ROW -> com.arflix.tv.data.repository.AddonGuidePrefs.toggle(context)
                                                54 -> viewModel.clearPlaybackCache()
                                                60 -> showPlaybackCompatibility = true
                                                STORAGE_ROW -> showStorage = true
                                                in DEVICE_ROWS -> onDeviceRowClick(
                                                    tvGeneralRowsForSection(currentSection)[contentFocusIndex],
                                                    openDetails = { showDeviceDetails = true },
                                                    openStorage = { showStorage = true },
                                                    openMedia = { showDeviceMedia = true },
                                                )
                                                55 -> viewModel.setShowAddonStreamDetails(!uiState.showAddonStreamDetails)
                                                SEEK_THUMBNAILS_ROW -> viewModel.setSeekThumbnailsEnabled(!uiState.seekThumbnailsEnabled)
                                                62 -> newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS
                                                63 -> newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES
                                                MUSIC_SOURCES_ROW -> showMusicSources = true
                                                MUSIC_CACHE_ROW -> musicSourcesViewModel.clearCache()
                                                in 56..58, NEWS_TAB_ROW, MUSIC_TAB_ROW, MUSIC_PHONE_TAB_ROW -> {
                                                    val section = navigationSectionForRow(
                                                        tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                    viewModel.setNavigationSectionVisible(section, section in uiState.hiddenNavigationSections)
                                                }
                                            }
                                        }
                                        "iptv" -> {
                                            if (showIptvCategoriesSettings && iptvCatalogKind != null) {
                                                val portalId = uiState.iptvSelectedPlaylistId.orEmpty()
                                                val categories = iptvCatalogCategories
                                                val firstCategoryIdx = firstStalkerCategoryIndex(categories.size)
                                                val hiddenKeys = when (iptvCatalogKind) {
                                                    StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                                                    StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                                                }
                                                when {
                                                    // The tab bar: opening the tab
                                                    // the cursor already sits on
                                                    // is a no-op by design.
                                                    contentFocusIndex == 0 -> {
                                                        StalkerCategoryTab.entries.getOrNull(iptvActionIndex)
                                                            ?.let { viewModel.setIptvCategoryTab(it) }
                                                    }
                                                    contentFocusIndex == 1 && categories.isNotEmpty() -> {
                                                        val allHidden = categories.all {
                                                            com.arflix.tv.data.model.PlaylistGroupKey.build(portalId, it.id) in hiddenKeys
                                                        }
                                                        viewModel.setAllIptvStalkerCategoriesVisible(
                                                            kind = iptvCatalogKind,
                                                            portalId = portalId,
                                                            visible = allHidden
                                                        )
                                                    }
                                                    contentFocusIndex in firstCategoryIdx..lastStalkerCategoryIndex(categories.size) -> {
                                                        categories.getOrNull(contentFocusIndex - firstCategoryIdx)?.let { category ->
                                                            viewModel.toggleIptvHiddenStalkerCategory(
                                                                kind = iptvCatalogKind,
                                                                portalId = portalId,
                                                                categoryId = category.id
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (showIptvCategoriesSettings) {
                                                val playlistId = uiState.iptvSelectedPlaylistId.orEmpty()
                                                val orderedGroups = orderedLiveGroups
                                                val tabOffset = if (iptvTabBarVisible) 1 else 0
                                                val firstGroupIdx = firstIptvGroupIndex(orderedGroups, iptvTabBarVisible)
                                                val hasBulkToggle = orderedGroups.isNotEmpty()
                                                when {
                                                    iptvTabBarVisible && contentFocusIndex == 0 -> {
                                                        StalkerCategoryTab.entries.getOrNull(iptvActionIndex)
                                                            ?.let { viewModel.setIptvCategoryTab(it) }
                                                    }
                                                    contentFocusIndex == tabOffset -> {
                                                        viewModel.resetIptvGroupOrder(playlistId)
                                                    }
                                                    contentFocusIndex == tabOffset + 1 && hasBulkToggle -> {
                                                        val allHidden = orderedGroups.all {
                                                            com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) in uiState.iptvHiddenGroups
                                                        }
                                                        viewModel.setAllIptvGroupsVisible(playlistId, visible = allHidden)
                                                    }
                                                    contentFocusIndex in firstGroupIdx..orderedGroups.size + (firstGroupIdx - 1) -> {
                                                        val group = orderedGroups.getOrNull(contentFocusIndex - firstGroupIdx)
                                                        if (!group.isNullOrBlank()) {
                                                            when (iptvActionIndex) {
                                                                0 -> viewModel.toggleIptvHiddenGroup(playlistId, group)
                                                                // One neutral chip, so there is no direction to act on:
                                                                // it takes hold of the group and D-pad up/down move it.
                                                                // Pressing it again lets go.
                                                                1 -> iptvHeldGroup = if (iptvHeldGroup == null) group else null
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                val m3uCount = uiState.iptvPlaylists.size
                                                val stalkerCount = uiState.iptvStalkerPortals.size
                                                val stalkerStart = m3uCount + 1
                                                val stalkerEnd = m3uCount + stalkerCount
                                                when {
                                                    contentFocusIndex == 0 -> {
                                                        editingIptvIndex = -1
                                                        showIptvInput = true
                                                    }
                                                    contentFocusIndex in 1..m3uCount -> {
                                                        val idx = contentFocusIndex - 1
                                                        val updated = uiState.iptvPlaylists.toMutableList()
                                                        val playlist = updated.getOrNull(idx)
                                                        if (playlist != null) {
                                                            when (iptvActionIndex) {
                                                                0 -> openIptvCategories(playlist.id)
                                                                1 -> {
                                                                    updated[idx] = playlist.copy(enabled = !playlist.enabled)
                                                                    viewModel.saveIptvPlaylists(updated)
                                                                }
                                                                2 -> { editingIptvIndex = idx; showIptvInput = true }
                                                                3 -> {
                                                                    if (idx > 0) {
                                                                        val item = updated.removeAt(idx)
                                                                        updated.add(idx - 1, item)
                                                                        viewModel.saveIptvPlaylists(updated)
                                                                    }
                                                                }
                                                                4 -> {
                                                                    if (idx < updated.lastIndex) {
                                                                        val item = updated.removeAt(idx)
                                                                        updated.add(idx + 1, item)
                                                                        viewModel.saveIptvPlaylists(updated)
                                                                    }
                                                                }
                                                                else -> updated.getOrNull(idx)?.let { viewModel.askIptvDelete(IptvDeleteRequest(playlistIds = setOf(it.id))) }
                                                            }
                                                        }
                                                    }
                                                    stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd -> {
                                                        val sIdx = contentFocusIndex - stalkerStart
                                                        val portal = uiState.iptvStalkerPortals.getOrNull(sIdx)
                                                        if (portal != null) {
                                                            when (iptvActionIndex) {
                                                                0 -> openIptvCategories(portal.id)
                                                                1 -> viewModel.onToggleStalkerPortal(portal.id)
                                                                2 -> {
                                                                    stalkerEditId = portal.id
                                                                    stalkerEditPortal = portal.portalUrl
                                                                    stalkerEditMac = portal.macAddress
                                                                    stalkerEditName = portal.name
                                                                    showStalkerInput = true
                                                                }
                                                                3 -> viewModel.onMoveStalkerPortalUp(portal.id)
                                                                4 -> viewModel.onMoveStalkerPortalDown(portal.id)
                                                                else -> viewModel.askIptvDelete(IptvDeleteRequest(portalIds = setOf(portal.id)))
                                                            }
                                                        }
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 1 -> {
                                                        val next = when (uiState.iptvSortOrder) {
                                                            "provider" -> "number"
                                                            "number" -> "name"
                                                            else -> "provider"
                                                        }
                                                        viewModel.setIptvSortOrder(next)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 2 -> {
                                                        viewModel.setVodSearchEnabled(!uiState.vodSearchEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 3 -> {
                                                        viewModel.setEpgVodActionsEnabled(!uiState.epgVodActionsEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 4 -> {
                                                        viewModel.setIptvFavoritesOnHome(!uiState.iptvFavoritesOnHome)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 5 -> {
                                                        viewModel.refreshIptv(force = true)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 6 -> {
                                                        viewModel.askIptvDelete(IptvDeleteRequest(everything = true))
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 7 -> {
                                                        viewModel.setFallbackChannelLogosEnabled(!uiState.fallbackChannelLogosEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 8 -> {
                                                        viewModel.setIptvStartLastChannel(!uiState.iptvStartLastChannel)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 9 -> {
                                                        viewModel.setIptvMergeSourceChannels(!uiState.iptvMergeSourceChannels)
                                                    }
                                                }
                                            }
                                        }
                                        "stream_integrations" -> {
                                            if (contentFocusIndex == 0) {
                                                val targetMode = if (integrationActionIndex == 0) {
                                                    StreamSearchMode.PARALLEL
                                                } else {
                                                    StreamSearchMode.SEQUENTIAL
                                                }
                                                viewModel.setStreamSearchMode(targetMode)
                                            } else {
                                                val item = uiState.streamProviderItems.getOrNull(contentFocusIndex - 1)
                                                if (item != null) {
                                                    when (integrationActionIndex) {
                                                        0 -> viewModel.toggleStreamProvider(item.id)
                                                        1 -> viewModel.moveStreamProviderUp(item.id)
                                                        2 -> viewModel.moveStreamProviderDown(item.id)
                                                        else -> viewModel.toggleStreamProvider(item.id)
                                                    }
                                                }
                                            }
                                        }
                                        "home_server" -> {
                                            when (contentFocusIndex) {
                                       0 -> {
                                           homeServerUrl = ""
                                           homeServerDisplayName = ""
                                           homeServerUsername = ""
                                           homeServerPassword = ""
                                           showHomeServerInput = true
                                       }
                                       1 -> {
                                           plexHomeServerDisplayName = ""
                                           plexHomeServerUrl = ""
                                           showPlexHomeServerInput = true
                                       }
                                       in 2..(uiState.homeServerConnections.size + 1) -> {
                                           val connection = uiState.homeServerConnections.getOrNull(contentFocusIndex - 2)
                                           homeServerUrl = connection?.serverUrl.orEmpty()
                                           homeServerDisplayName = connection?.displayName.orEmpty()
                                           homeServerUsername = connection?.userName.orEmpty()
                                           homeServerPassword = ""
                                           showHomeServerInput = true
                                       }
                                                uiState.homeServerConnections.size + 2 -> viewModel.testHomeServerConnection()
                                                uiState.homeServerConnections.size + 3 -> viewModel.disconnectHomeServer()
                                            }
                                        }
                                        "assistant" -> openAssistant()
                                        "catalogs" -> {
                                            if (contentFocusIndex == 0) {
                                                showCatalogInput = true
                                            } else if (contentFocusIndex == 1) {
                                                showCatalogPackInput = true
                                            } else if (contentFocusIndex == 2) {
                                                viewModel.toggleBuiltInCollections()
                                            } else {
                                                val catalog = uiState.catalogs.getOrNull(contentFocusIndex - 3)
                                                if (catalog != null) {
                                                    when (catalogActionIndex) {
                                                        0 -> {
                                                            if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                                                                youTubeManagerCatalogId = catalog.id
                                                            } else {
                                                                openCatalogEditor(catalog)
                                                            }
                                                        }
                                                        1 -> viewModel.moveCatalogUp(catalog.id)
                                                        2 -> viewModel.moveCatalogDown(catalog.id)
                                                        3 -> scope.launch {
                                                            if (catalog.kind != CatalogKind.COLLECTION_RAIL) {
                                                                toggleCatalogueRowLayoutMode(context, catalogueLayoutRowKey(catalog))
                                                            }
                                                        }
                                                        4 -> {
                                                            if (catalog.packId != null && catalog.isBulkDeletablePack) {
                                                                viewModel.unpackCatalog(catalog.id)
                                                            }
                                                        }
                                                        else -> {
                                                            if (catalog.isBulkDeletablePack) {
                                                                deletePackId = catalog.effectivePackId
                                                                deletePackName = catalog.effectivePackName
                                                                showDeletePackConfirm = true
                                                            } else {
                                                                viewModel.removeCatalog(catalog.id)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        "stremio" -> {
                                            when {
                                                contentFocusIndex in 0 until stremioAddons.size -> {
                                                    val addon = stremioAddons[contentFocusIndex]
                                                    when (addonRowActions(addon).getOrNull(addonActionIndex)) {
                                                        AddonRowAction.CONFIGURE -> addonConfigureTarget = addon
                                                        AddonRowAction.DELETE -> {
                                                            viewModel.removeAddon(addon.id)
                                                            addonActionIndex = 0
                                                            if (contentFocusIndex >= stremioAddons.size && contentFocusIndex > 0) {
                                                                contentFocusIndex--
                                                            }
                                                        }
                                                        else -> viewModel.toggleAddon(addon.id)
                                                    }
                                                }
                                                contentFocusIndex == stremioAddons.size -> {
                                                    viewModel.refreshAddons()
                                                }
                                                contentFocusIndex == stremioAddons.size + 1 -> {
                                                    showCommunityAddons = true
                                                }
                                                else -> {
                                                    showCustomAddonInput = true
                                                }
                                            }
                                        }
                                        in tvAccountSectionIds -> {
                                            when (tvAccountRows(currentSection).getOrNull(contentFocusIndex)) {
                                                ACCOUNT_PROFILE_PICKER_ROW ->
                                                    viewModel.setSkipProfileSelection(!uiState.skipProfileSelection)
                                                0 -> {
                                                    if (uiState.isLoggedIn) {
                                                        showCloudDisconnectConfirm = true
                                                    } else {
                                                        viewModel.startCloudAuth()
                                                    }
                                                }
                                                1 -> {
                                                    if (uiState.isTraktAuthenticated) {
                                                        showTraktDisconnectConfirm = true
                                                    } else if (uiState.isTraktPolling) {
                                                        viewModel.cancelTraktAuth()
                                                    } else {
                                                        viewModel.startTraktAuth()
                                                    }
                                                }
                                                2 -> {
                                                    // A rejected connection is replaced by connecting again.
                                                    if (uiState.isMdbListConnected && !uiState.mdbListReconnectRequired) {
                                                        showMdbListDisconnectConfirm = true
                                                    } else if (uiState.isMdbListPolling) {
                                                        viewModel.cancelMdbListAuth()
                                                    } else {
                                                        viewModel.startMdbListAuth()
                                                    }
                                                }
                                                3 -> {
                                                    if (uiState.isSimklConnected || uiState.isSimklPolling) {
                                                        viewModel.disconnectSimkl()
                                                    } else {
                                                        viewModel.startSimklAuth()
                                                    }
                                                }
                                                4 -> viewModel.toggleWeTrakr()
                                                10 -> if (uiState.isWeTrakrConnected) viewModel.setTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, !uiState.trackingWriteToWeTrakr)
                                                5 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                                                    nextTrackingMode(uiState.trackingWatchlistReadMode, uiState)
                                                )
                                                6 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                                                    nextTrackingMode(uiState.trackingContinueReadMode, uiState)
                                                )
                                                7 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                                                    nextTrackingMode(uiState.trackingWatchedReadMode, uiState)
                                                )
                                                8 -> if (uiState.isTraktAuthenticated) {
                                                    viewModel.setTrackingWriteTarget(
                                                        com.arflix.tv.data.repository.sync.SyncProvider.TRAKT,
                                                        !uiState.trackingWriteToTrakt
                                                    )
                                                }
                                                9 -> if (uiState.isSimklConnected) {
                                                    viewModel.setTrackingWriteTarget(
                                                        com.arflix.tv.data.repository.sync.SyncProvider.SIMKL,
                                                        !uiState.trackingWriteToSimkl
                                                    )
                                                }
                                                13 -> {
                                                    if (com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported) {
                                                        if (com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.value) {
                                                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                                                        } else {
                                                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                                                        }
                                                    }
                                                }
                                                14 -> viewModel.forceCloudSyncNow()
                                                15 -> viewModel.forceTraktSync()
                                                16 -> {
                                                    val status = uiState.updateStatus
                                                    when {
                                                        // Also retries after Android's confirmation was cancelled.
                                                        status.installableApk() != null ->
                                                            viewModel.installAppUpdateOrRequestPermission()
                                                        // Still handing the APK to Android.
                                                        status is com.arflix.tv.updater.UpdateStatus.Installing -> Unit
                                                        else -> viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true)
                                                    }
                                                }
                                                17 -> viewModel.setQuietUpdateNotifications(!uiState.quietUpdateNotifications)
                                                18 -> viewModel.setDiagnosticsSharingEnabled(!uiState.diagnosticsSharingEnabled)
                                                19 -> openExternalUrl(context, PRIVACY_POLICY_URL)
                                                20 -> openExternalUrl(context, ACCOUNT_DELETION_URL)
                                                21 -> showCredits = true
                                                22 -> viewModel.setUsageStatisticsEnabled(!uiState.usageStatisticsEnabled)
                                            }
                                        }
                                        "plugins" -> {
                                            pluginsEnterTrigger = contentFocusIndex
                                        }
                                        else -> Unit
                                    }
                                }
                                else -> {}
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        if (isTouchDevice) {
            MobileSettingsLayout(
                page = mobilePage,
                settingToReveal = settingToReveal,
                onNavigate = {
                    mobilePage = it
                    settingToReveal = null
                },
                uiState = uiState,
                viewModel = viewModel,
                stremioAddons = stremioAddons,
                onSwitchProfile = onSwitchProfile,
                openContentLanguagePicker = openContentLanguagePicker,
                openSubtitlePicker = openSubtitlePicker,
                openSecondarySubtitlePicker = openSecondarySubtitlePicker,
                openAudioLanguagePicker = openAudioLanguagePicker,
                openSecondaryAudioPicker = openSecondaryAudioPicker,
                openDnsProviderPicker = openDnsProviderPicker,
                openUiModeWarningDialog = openUiModeWarningDialog,
                openQualityFiltersModal = { showQualityFiltersModal = true },
                onSubtitleAiModelClick = { showAiModelDialog = true },
                onSubtitleAiApiKeyClick = { showAiApiKeyDialog = true },
                onSubtitleAiQrClick = { viewModel.startAiKeyServer() },
                onAddIptvClick = { editingIptvIndex = -1; showIptvInput = true },
                onEditIptvClick = { idx -> editingIptvIndex = idx; showIptvInput = true },
                onAddStalkerPortal = {
                    stalkerEditId = null
                    stalkerEditPortal = ""
                    stalkerEditMac = ""
                    stalkerEditName = ""
                    showStalkerInput = true
                },
                onEditStalkerPortal = { portal ->
                    stalkerEditId = portal.id
                    stalkerEditPortal = portal.portalUrl
                    stalkerEditMac = portal.macAddress
                    stalkerEditName = portal.name
                    showStalkerInput = true
                },
                onAddCatalogClick = { showCatalogInput = true },
                onImportCatalogPackClick = { showCatalogPackInput = true },
                onRenameCatalogClick = { catalog ->
                    if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                        youTubeManagerCatalogId = catalog.id
                    } else {
                        openCatalogEditor(catalog)
                    }
                },
                onDeleteCatalogClick = { catalog ->
                    if (catalog.isBulkDeletablePack) {
                        deletePackId = catalog.effectivePackId
                        deletePackName = catalog.effectivePackName
                        showDeletePackConfirm = true
                    } else {
                        viewModel.removeCatalog(catalog.id)
                    }
                },
                onConnectHomeServerClick = {
                    val connection = uiState.homeServerConnection
                    homeServerUrl = connection?.serverUrl.orEmpty()
                    homeServerDisplayName = connection?.displayName.orEmpty()
                    homeServerUsername = connection?.userName.orEmpty()
                    homeServerPassword = ""
                    showHomeServerInput = true
                },
                onConnectPlexHomeServerClick = {
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = true
                },
                onAddCustomAddonClick = { showCustomAddonInput = true },
                onBrowseCommunityAddonsClick = { showCommunityAddons = true },
                openCustomUserAgentDialog = { showCustomUserAgentDialog = true },
                openCustomPosterDialog = { showCustomPosterDialog = true },
                onNavigateToTelegram = onNavigateToTelegramSettings,
                onNavigateToAssistant = onNavigateToAssistant,
                onDisconnectCloud = { showCloudDisconnectConfirm = true },
                onDisconnectTrakt = { showTraktDisconnectConfirm = true }
            )
        } else {
            AppTopBar(
                selectedItem = SidebarItem.SETTINGS,
                isFocused = activeZone == Zone.SIDEBAR,
                focusedIndex = sidebarFocusIndex,
                profile = currentProfile,
                reveal = topBarReveal,
                modifier = Modifier.zIndex(1f)
            )

            Row(
                modifier = Modifier
                    // The version line stands at the bottom edge, so the page grows along.
                    .slideWithTopBar(topBarReveal, 74.dp, resizeEachFrame = true)
                    .fillMaxSize()
                    .padding(top = AppTopBarContentTopInset)
                    .padding(start = 34.dp, end = 42.dp, bottom = 28.dp)
            ) {
                // Settings internal sidebar
                Column(
                    modifier = Modifier
                        .width(236.dp)
                        .fillMaxSize()
                ) {
                    val availableUpdate = uiState.updateStatus as? com.arflix.tv.updater.UpdateStatus.UpdateAvailable
                    SettingsSidebarHeader(availableUpdate?.update?.tag)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onGloballyPositioned { sectionFocusTracker.viewport = it }
                            .scrollEdgeFade(sectionScrollState, appBackgroundDark())
                            .verticalScroll(sectionScrollState)
                    ) {
                      SettingsRecomposeScope {
                        sections.forEachIndexed { index, section ->
                            SettingsSectionItem(
                                modifier = Modifier.onGloballyPositioned { sectionFocusTracker.coordinates[index] = it },
                                icon = tvSettingsMenuIcon(section),
                                title = tvSettingsSectionTitle(section),
                                isSelected = sectionIndex == index,
                                isFocused = activeZone == Zone.SECTION && sectionIndex == index,
                                onClick = {
                                    linkedPage = null
                                    sectionIndex = index
                                    contentFocusIndex = 0
                                    resetRowActions()
                                    showIptvCategoriesSettings = false
                                    activeZone = Zone.SECTION
                                }
                            )
                        }
                      }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.settings_app_version_label, BuildConfig.VERSION_NAME),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = 11.dp)
                    )
                }

                // Content area
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("settings-content")
                        // While the user steps through the section column the panel does not
                        // change (it follows after SETTINGS_SECTION_SETTLE_MS). Keep it in a
                        // cached layer then, so each step redraws only the column instead of
                        // replaying the whole panel. Read in the layer block: no recomposition.
                        .graphicsLayer {
                            compositingStrategy = if (activeZone == Zone.SECTION) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                            val fade = panelFade.value
                            alpha = fade
                            translationY = (1f - fade) * com.arflix.tv.ui.theme.Motion.PANEL_OFFSET_DP * this.density
                        }
                        .onGloballyPositioned { focusTracker.viewport = it }
                        .then(
                            if (contentSection == "catalogs") Modifier
                            else Modifier.scrollEdgeFade(scrollState, appBackgroundDark()).verticalScroll(scrollState)
                        )
                        .padding(start = 28.dp)
                ) {
                  if (contentSection != "catalogs") {
                    TvSettingsSectionHeader(
                        section = contentSection,
                        uiState = uiState,
                        addonCount = stremioAddons.size,
                        // sectionIndex only when needed: see its declaration.
                        parentSection = if (linkedPage != null) sections[sectionIndex] else null
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                  }
                  CompositionLocalProvider(LocalSettingsFocusTracker provides focusTracker) {
                    when (contentSection) {
                        in tvGeneralSectionIds -> {
                        TvGeneralSettingsRows(
                            section = contentSection,
                            uiState = uiState,
                            onOpenLink = openSettingsLink,
                            defaultSubtitle = uiState.defaultSubtitle,
                            secondarySubtitle = uiState.secondarySubtitle,
                            defaultAudioLanguage = uiState.defaultAudioLanguage,
                            dnsProvider = uiState.dnsProvider,
                            cardLayoutMode = uiState.cardLayoutMode,
                            frameRateMatchingMode = uiState.frameRateMatchingMode,
                            autoPlayNext = uiState.autoPlayNext,
                            autoPlaySingleSource = uiState.autoPlaySingleSource,
                            autoPlayMinQuality = uiState.autoPlayMinQuality,
                            autoPlayMaxQuality = uiState.autoPlayMaxQuality,
                            autoPlayMaxSizeGb = uiState.autoPlayMaxSizeGb,
                            contentLanguage = uiState.contentLanguage,
                            subtitleSize = uiState.subtitleSize,
                            subtitleColor = uiState.subtitleColor,
                            subtitleOffset = uiState.subtitleOffset,
                            subtitleStyle = uiState.subtitleStyle,
                            subtitleOutlineColor = uiState.subtitleOutlineColor,
                            subtitleFont = uiState.subtitleFont,
                            subtitleStylized = uiState.subtitleStylized,
                            deviceModeOverride = uiState.deviceModeOverride,
                            oledBlackBackground = uiState.oledBlackBackground,
                            clockFormat = uiState.clockFormat,
                            showBudget = uiState.showBudget,
                            volumeBoostDb = uiState.volumeBoostDb,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onSubtitleClick = openSubtitlePicker,
                            onSecondarySubtitleClick = openSecondarySubtitlePicker,
                            onAudioLanguageClick = openAudioLanguagePicker,
                            onCardLayoutToggle = { viewModel.toggleCardLayoutMode() },
                            onFrameRateMatchingClick = { viewModel.cycleFrameRateMatchingMode() },
                            onDnsProviderClick = openDnsProviderPicker,
                            onAutoPlayToggle = { viewModel.setAutoPlayNext(it) },
                            onAutoPlaySingleSourceToggle = { viewModel.setAutoPlaySingleSource(it) },
                            onAutoPlayMinQualityClick = { viewModel.cycleAutoPlayMinQuality() },
                            onAutoPlayMaxQualityClick = { viewModel.cycleAutoPlayMaxQuality() },
                            onAutoPlayMaxSizeClick = { viewModel.cycleAutoPlayMaxSize() },
                            trailerAutoPlay = uiState.trailerAutoPlay,
                            onTrailerAutoPlayToggle = { viewModel.setTrailerAutoPlay(it) },
                            trailerSoundEnabled = uiState.trailerSoundEnabled,
                            onTrailerSoundEnabledToggle = { viewModel.setTrailerSoundEnabled(it) },
                            trailerInCards = uiState.trailerInCards,
                            onTrailerInCardsToggle = { viewModel.setTrailerInCards(it) },
                            netflixHomeStyle = uiState.netflixHomeStyle,
                            onNetflixHomeStyleToggle = { viewModel.setNetflixHomeStyle(it) },
                            netflixHomeBackdrop = uiState.netflixHomeBackdrop,
                            onHomeStyleCycle = viewModel::cycleHomeStyle,
                            watchlistOnHome = uiState.watchlistOnHome,
                            onWatchlistOnHomeToggle = viewModel::setWatchlistOnHome,
                            comingUpOnHome = uiState.comingUpOnHome,
                            onComingUpOnHomeToggle = viewModel::setComingUpOnHome,
                            trailerDelaySeconds = uiState.trailerDelaySeconds,
                            onTrailerDelayClick = { viewModel.cycleTrailerDelay() },
                            guideRowCount = uiState.guideRowCount,
                            onGuideRowCountClick = { viewModel.cycleGuideRowCount() },
                            onDeviceModeClick = openUiModeWarningDialog,
                            onContentLanguageClick = openContentLanguagePicker,
                            onOledBlackBackgroundToggle = { viewModel.setOledBlackBackground(it) },
                            onClockFormatClick = { viewModel.cycleClockFormat() },
                            onShowBudgetToggle = { viewModel.setShowBudget(it) },
                            showEpisodeRatings = uiState.showEpisodeRatings,
                            onShowEpisodeRatingsToggle = { viewModel.setShowEpisodeRatings(it) },
                            animeStructuringStyle = uiState.animeStructuringStyle,
                            onAnimeStructuringStyleToggle = { viewModel.cycleAnimeStructuringStyle() },
                            smoothScrolling = uiState.smoothScrolling,
                            onSmoothScrollingToggle = { viewModel.setSmoothScrolling(it) },
                            spoilerBlurEnabled = uiState.spoilerBlurEnabled,
                            onSpoilerBlurToggle = { viewModel.setSpoilerBlurEnabled(it) },
                            accentColor = uiState.accentColor,
                            onAccentColorClick = { viewModel.cycleAccentColor() },
                            showLoadingStats = uiState.showLoadingStats,
                            onShowLoadingStatsToggle = { viewModel.setShowLoadingStats(it) },
                            onVolumeBoostClick = { viewModel.cycleVolumeBoost() },
                            onSubtitleSizeClick = { viewModel.cycleSubtitleSize() },
                            onSubtitleColorClick = { viewModel.cycleSubtitleColor() },
                            onSubtitleOffsetClick = { viewModel.cycleSubtitleOffset() },
                            onSubtitleStyleClick = { viewModel.cycleSubtitleStyle() },
                            onSubtitleOutlineColorClick = { viewModel.cycleSubtitleOutlineColor() },
                            onSubtitleFontClick = { viewModel.cycleSubtitleFont() },
                            onSubtitleStylizedToggle = { viewModel.toggleSubtitleStylized() },
                            filterSubtitlesByLanguage = uiState.filterSubtitlesByLanguage,
                            onFilterSubtitlesByLanguageToggle = { viewModel.setFilterSubtitlesByLanguage(it) },
                            useForcedSubtitles = uiState.useForcedSubtitles,
                            onUseForcedSubtitlesToggle = { viewModel.setUseForcedSubtitles(it) },
                            qualityFilterValue = uiState.qualityFilterPresetLabel,
                            onQualityFiltersClick = { showQualityFiltersModal = true },
                            subtitleAiEnabled = uiState.subtitleAiEnabled,
                            subtitleAiAutoSelect = uiState.subtitleAiAutoSelect,
                            subtitleAiFindBestMatch = uiState.subtitleAiFindBestMatch,
                            subtitleHearingSync = uiState.subtitleHearingSync,
                            subtitleHearingSyncLowMemory = uiState.subtitleHearingSyncLowMemory,
                            subtitlePreloadEnabled = uiState.subtitlePreloadEnabled,
                            dolbyVisionCompatEnabled = uiState.dolbyVisionCompatEnabled,
                            subtitleAiApiKey = uiState.subtitleAiApiKey,
                            subtitleAiModel = uiState.subtitleAiModel,
                            subtitleRemoveHearingImpaired = uiState.subtitleRemoveHearingImpaired,
                            onSubtitleAiEnabledToggle = { viewModel.setSubtitleAiEnabled(it) },
                            onSubtitleAiModelClick = { showAiModelDialog = true },
                            onSubtitleAiAutoSelectToggle = { viewModel.setSubtitleAiAutoSelect(it) },
                            onSubtitleAiFindBestMatchToggle = { viewModel.setSubtitleAiFindBestMatch(it) },
                            onSubtitleHearingSyncToggle = { viewModel.setSubtitleHearingSync(it) },
                            onSubtitlePreloadToggle = { viewModel.setSubtitlePreloadEnabled(it) },
                            onDolbyVisionCompatToggle = { viewModel.setDolbyVisionCompatEnabled(it) },
                            onSubtitleRemoveHearingImpairedToggle = { viewModel.setSubtitleRemoveHearingImpaired(it) },
                            onBilingualSubtitlesClick = { showBilingualSettingsDialog = true },
                            homeBillboard = uiState.homeBillboard,
                            onHomeBillboardClick = { showHomeBillboardDialog = true },
                            customPosterTemplate = uiState.customPosterTemplate,
                            onCustomPosterClick = { showCustomPosterDialog = true },
                            onSubtitleAiApiKeyClick = { showAiApiKeyDialog = true },
                            onSubtitleAiQrClick = { viewModel.startAiKeyServer() },
                            customUserAgent = uiState.customUserAgent,
                            onCustomUserAgentClick = { showCustomUserAgentDialog = true },
                            playbackCacheLimitGb = uiState.playbackCacheLimitGb,
                            playbackCacheUsedBytes = uiState.playbackCacheUsedBytes,
                            playbackCacheMaxBytes = uiState.playbackCacheMaxBytes,
                            onPlaybackCacheSizeClick = { viewModel.cyclePlaybackCacheSize() },
                            onClearPlaybackCacheClick = { viewModel.clearPlaybackCache() },
                            onPlaybackCompatibilityClick = { showPlaybackCompatibility = true },
                            onStorageClick = { showStorage = true },
                            onDeviceRow = { rowId ->
                                onDeviceRowClick(
                                    rowId,
                                    openDetails = { showDeviceDetails = true },
                                    openStorage = { showStorage = true },
                                    openMedia = { showDeviceMedia = true },
                                )
                            },
                            showAddonStreamDetails = uiState.showAddonStreamDetails,
                            onShowAddonStreamDetailsToggle = { viewModel.setShowAddonStreamDetails(it) },
                            seekThumbnailsEnabled = uiState.seekThumbnailsEnabled,
                            onSeekThumbnailsToggle = { viewModel.setSeekThumbnailsEnabled(it) },
                            secondaryAudioLanguage = uiState.secondaryAudioLanguage,
                            onSecondaryAudioClick = openSecondaryAudioPicker,
                            autoSourceFailover = uiState.autoSourceFailover,
                            onAutoSourceFailoverToggle = { viewModel.setAutoSourceFailover(it) },
                            externalPlayer = uiState.externalPlayer,
                            onExternalPlayerToggle = { viewModel.setExternalPlayer(it) },
                            hiddenNavigationSections = uiState.hiddenNavigationSections,
                            onNavigationSectionVisibleChange = viewModel::setNavigationSectionVisible,
                            newsTopicsSummary = com.arflix.tv.ui.screens.news.newsTopicsSummary(newsSelection),
                            newsSourcesSummary = com.arflix.tv.ui.screens.news.newsSourcesSummary(newsSelection),
                            onNewsTopicsClick = { newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS },
                            onNewsSourcesClick = { newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES },
                            musicSourcesSummary = com.arflix.tv.ui.screens.music.musicSourcesSummary(musicLibrary),
                            onMusicSourcesClick = { showMusicSources = true },
                            musicCacheSize = com.arflix.tv.ui.screens.music.musicCacheSize(musicCacheBytes),
                            musicCacheDescription = com.arflix.tv.ui.screens.music.musicCacheDescription(musicSourcesViewModel.cacheLimitBytes),
                            onMusicCacheClear = musicSourcesViewModel::clearCache
                        )
                        if (showAiModelDialog) {
                            AiModelDialog(
                                currentModel = uiState.subtitleAiModel,
                                onModelSelected = { model ->
                                    if (model == null) viewModel.setSubtitleAiPremium() else viewModel.setSubtitleAiModel(model)
                                    showAiModelDialog = false
                                },
                                onDismiss = { showAiModelDialog = false }
                            )
                        }
                        if (showHomeBillboardDialog) {
                            com.arflix.tv.ui.screens.home.HomeBillboardSettingsDialog(
                                config = uiState.homeBillboard,
                                onChange = viewModel::updateHomeBillboard,
                                onDismiss = { showHomeBillboardDialog = false }
                            )
                        }
                        if (showBilingualSettingsDialog) {
                            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsDialog(
                                onDismiss = { showBilingualSettingsDialog = false },
                                inPlayer = false,
                            )
                        }
                        if (showAiApiKeyDialog) {
                            AiApiKeyDialog(
                                currentKey = uiState.subtitleAiApiKey,
                                model = uiState.subtitleAiModel,
                                onSave = { key ->
                                    viewModel.saveSubtitleAiApiKey(key)
                                    showAiApiKeyDialog = false
                                },
                                onDismiss = { showAiApiKeyDialog = false }
                            )
                        }
                        if (showCustomPosterDialog) {
                            CustomPosterTemplateDialog(
                                currentValue = uiState.customPosterTemplate,
                                onSave = { value ->
                                    viewModel.setCustomPosterTemplate(value).also { if (it) showCustomPosterDialog = false }
                                },
                                onDismiss = { showCustomPosterDialog = false }
                            )
                        }
                        if (showCustomUserAgentDialog) {
                            CustomUserAgentDialog(
                                currentValue = uiState.customUserAgent,
                                onSave = { value ->
                                    viewModel.setCustomUserAgent(value)
                                    showCustomUserAgentDialog = false
                                },
                                onDismiss = { showCustomUserAgentDialog = false }
                            )
                        }
                        if (uiState.aiKeyServerState.isActive) {
                            AiKeyQrOverlay(
                                qrBitmap = uiState.aiKeyServerState.qrBitmap,
                                serverUrl = uiState.aiKeyServerState.serverUrl,
                                keyReceived = uiState.aiKeyServerState.keyReceived,
                                onClose = { viewModel.stopAiKeyServer() }
                            )
                        }
                        } // end "general" block
                        "stream_integrations" -> StreamIntegrationsScreen(
                            items = uiState.streamProviderItems,
                            searchMode = uiState.streamSearchMode,
                            onSearchModeChange = { viewModel.setStreamSearchMode(it) },
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = integrationActionIndex,
                            onToggle = { viewModel.toggleStreamProvider(it.id) },
                            onMoveUp = { viewModel.moveStreamProviderUp(it.id) },
                            onMoveDown = { viewModel.moveStreamProviderDown(it.id) }
                        )
                        "iptv" -> if (showIptvCategoriesSettings) {
                            IptvCategoriesSettings(
                                playlistId = uiState.iptvSelectedPlaylistId ?: "",
                                availableGroups = uiState.iptvAvailableGroups,
                                hiddenGroups = uiState.iptvHiddenGroups,
                                groupOrder = uiState.iptvGroupOrder,
                                focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                                focusedActionIndex = iptvActionIndex,
                                onToggleHidden = { viewModel.toggleIptvHiddenGroup(uiState.iptvSelectedPlaylistId ?: "", it) },
                                onToggleHold = { group -> iptvHeldGroup = if (iptvHeldGroup == null) group else null },
                                onReset = { viewModel.resetIptvGroupOrder(uiState.iptvSelectedPlaylistId ?: "") },
                                onBulkToggle = { visible -> viewModel.setAllIptvGroupsVisible(uiState.iptvSelectedPlaylistId ?: "", visible) },
                                heldGroup = iptvHeldGroup,
                                showCategoryTabs = iptvTabBarVisible,
                                selectedTab = uiState.iptvCategoryTab,
                                onSelectTab = { tab -> viewModel.setIptvCategoryTab(tab) },
                                catalogCategories = iptvCatalogCategories,
                                hiddenCatalogCategories = when (iptvCatalogKind) {
                                    StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                                    StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                                    null -> emptyList()
                                },
                                isCatalogLoading = uiState.isIptvStalkerCategoriesLoading,
                                isCatalogLoaded = uiState.iptvStalkerCategoriesLoaded,
                                onToggleCatalogCategory = { categoryId ->
                                    iptvCatalogKind?.let { kind ->
                                        viewModel.toggleIptvHiddenStalkerCategory(
                                            kind = kind,
                                            portalId = uiState.iptvSelectedPlaylistId ?: "",
                                            categoryId = categoryId
                                        )
                                    }
                                },
                                onBulkToggleCatalogCategories = { visible ->
                                    iptvCatalogKind?.let { kind ->
                                        viewModel.setAllIptvStalkerCategoriesVisible(
                                            kind = kind,
                                            portalId = uiState.iptvSelectedPlaylistId ?: "",
                                            visible = visible
                                        )
                                    }
                                }
                            )
                        } else IptvSettings(
                            playlists = uiState.iptvPlaylists,
                            channelCount = uiState.iptvChannelCount,
                            isLoading = uiState.isIptvLoading,
                            error = uiState.iptvError?.localizedText(),
                            statusMessage = uiState.iptvStatusMessage?.localizedText(),
                            statusType = uiState.iptvStatusType,
                            progressText = uiState.iptvProgressText,
                            progressPercent = uiState.iptvProgressPercent,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = iptvActionIndex,
                            onConfigure = { editingIptvIndex = -1; showIptvInput = true },
                            onDeleteSelectedPlaylists = { viewModel.askIptvDelete(IptvDeleteRequest(playlistIds = it)) },
                            onDeleteSelectedPortals = { viewModel.askIptvDelete(IptvDeleteRequest(portalIds = it)) },
                            stalkerPortals = uiState.iptvStalkerPortals,
                            onAddStalkerPortal = { stalkerEditId = null; stalkerEditPortal = ""; stalkerEditMac = ""; stalkerEditName = ""; showStalkerInput = true },
                            onEditStalkerPortal = { portal -> stalkerEditId = portal.id; stalkerEditPortal = portal.portalUrl; stalkerEditMac = portal.macAddress; stalkerEditName = portal.name; showStalkerInput = true },
                            onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                            onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                            onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                            onRemoveStalkerPortal = { id -> viewModel.askIptvDelete(IptvDeleteRequest(portalIds = setOf(id))) },
                            onManageStalkerCategories = { id -> openIptvCategories(id) },
                            onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                            accountInfo = uiState.iptvAccountInfo,
                            sourceStatuses = uiState.iptvSourceStatuses,
                            onEditPlaylist = { idx -> editingIptvIndex = idx; showIptvInput = true },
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
                            onManageCategories = openIptvCategories,
                            sortOrder = uiState.iptvSortOrder,
                            onSortOrderChange = { viewModel.setIptvSortOrder(it) },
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
                        )
                        "TV" -> IptvSettings(
                            playlists = uiState.iptvPlaylists,
                            channelCount = uiState.iptvChannelCount,
                            isLoading = uiState.isIptvLoading,
                            error = uiState.iptvError?.localizedText(),
                            statusMessage = uiState.iptvStatusMessage?.localizedText(),
                            statusType = uiState.iptvStatusType,
                            progressText = uiState.iptvProgressText,
                            progressPercent = uiState.iptvProgressPercent,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = iptvActionIndex,
                            onConfigure = { editingIptvIndex = -1; showIptvInput = true },
                            onDeleteSelectedPlaylists = { viewModel.askIptvDelete(IptvDeleteRequest(playlistIds = it)) },
                            onDeleteSelectedPortals = { viewModel.askIptvDelete(IptvDeleteRequest(portalIds = it)) },
                            stalkerPortals = uiState.iptvStalkerPortals,
                            onAddStalkerPortal = { stalkerEditId = null; stalkerEditPortal = ""; stalkerEditMac = ""; stalkerEditName = ""; showStalkerInput = true },
                            onEditStalkerPortal = { portal -> stalkerEditId = portal.id; stalkerEditPortal = portal.portalUrl; stalkerEditMac = portal.macAddress; stalkerEditName = portal.name; showStalkerInput = true },
                            onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                            onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                            onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                            onRemoveStalkerPortal = { id -> viewModel.askIptvDelete(IptvDeleteRequest(portalIds = setOf(id))) },
                            onManageStalkerCategories = { id -> openIptvCategories(id) },
                            onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                            accountInfo = uiState.iptvAccountInfo,
                            sourceStatuses = uiState.iptvSourceStatuses,
                            onEditPlaylist = { idx -> editingIptvIndex = idx; showIptvInput = true },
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
                            onManageCategories = openIptvCategories,
                            sortOrder = uiState.iptvSortOrder,
                            onSortOrderChange = { viewModel.setIptvSortOrder(it) },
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
                        )
                        "home_server" -> HomeServerSettings(
                            connections = uiState.homeServerConnections,
                            isWorking = uiState.isHomeServerConnecting,
                            isPlexWorking = uiState.isPlexHomeServerPolling || uiState.plexHomeServerAuth != null,
                            error = uiState.homeServerError?.localizedText(),
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onConnect = {
                                homeServerUrl = ""
                                homeServerDisplayName = ""
                                homeServerUsername = ""
                                homeServerPassword = ""
                                showHomeServerInput = true
                            },
                            onConnectPlex = {
                                plexHomeServerDisplayName = ""
                                plexHomeServerUrl = ""
                                showPlexHomeServerInput = true
                            },
                            onEditConnection = { connection ->
                                homeServerUrl = connection.serverUrl
                                homeServerDisplayName = connection.displayName
                                homeServerUsername = connection.userName
                                homeServerPassword = ""
                                showHomeServerInput = true
                            },
                            onTest = { viewModel.testHomeServerConnection() },
                            onDisconnect = { viewModel.disconnectHomeServer() }
                        )
                        "assistant" -> AssistantSettings(isFocused = activeZone == Zone.CONTENT, onOpen = openAssistant)
                        "catalogs" -> CatalogsSettings(
                            catalogs = uiState.catalogs,
                            header = {
                                TvSettingsSectionHeader("catalogs", uiState, stremioAddons.size, parentSection = HOME_SECTION)
                                Spacer(Modifier.height(12.dp))
                            },
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = catalogActionIndex,
                            onAddCatalog = { showCatalogInput = true },
                            onImportCatalogPack = { showCatalogPackInput = true },
                            builtInCollectionsEnabled = uiState.builtInCollectionsEnabled,
                            onToggleBuiltInCollections = { viewModel.toggleBuiltInCollections() },
                            onRenameCatalog = { catalog ->
                                if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                                    youTubeManagerCatalogId = catalog.id
                                } else {
                                    openCatalogEditor(catalog)
                                }
                            },
                            onMoveCatalogUp = { catalog -> viewModel.moveCatalogUp(catalog.id) },
                            onMoveCatalogDown = { catalog -> viewModel.moveCatalogDown(catalog.id) },
                            onDeleteCatalog = { catalog ->
                                if (catalog.isBulkDeletablePack) {
                                    deletePackId = catalog.effectivePackId
                                    deletePackName = catalog.effectivePackName
                                    showDeletePackConfirm = true
                                } else {
                                    viewModel.removeCatalog(catalog.id)
                                }
                            },
                            onUnpackCatalog = { catalog -> viewModel.unpackCatalog(catalog.id) }
                        )
                        "stremio" -> StremioAddonsSettings(
                            addons = stremioAddons,
                            isRefreshingAddons = uiState.isRefreshingAddons,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = addonActionIndex,
                            onToggleAddon = { viewModel.toggleAddon(it) },
                            onDeleteAddon = { viewModel.removeAddon(it) },
                            onConfigureAddon = { addonConfigureTarget = it },
                            onAddCustomAddon = { showCustomAddonInput = true },
                            onBrowseCommunityAddons = { showCommunityAddons = true },
                            onRefreshAddons = { viewModel.refreshAddons() }
                        )
                        "plugins" -> {
                            com.arflix.tv.ui.screens.plugin.PluginScreen(
                                focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                                onFocusedIndexChanged = { contentFocusIndex = it },
                                onMaxIndexChanged = { pluginsMaxIndex = it },
                                enterTrigger = if (activeZone == Zone.CONTENT) pluginsEnterTrigger else -1,
                                onEnterTriggerHandled = { pluginsEnterTrigger = -1 },
                                onModalStateChanged = { pluginsModalOpen = it },
                                onBackPressed = leaveContent,
                                onNavigateToSection = leaveContent
                            )
                        }
                        in tvAccountSectionIds -> AccountsSettings(
                            rows = tvAccountRows(contentSection),
                            isCloudAuthenticated = uiState.isLoggedIn,
                            cloudEmail = uiState.accountEmail,
                            cloudHint = null,
                            isTraktAuthenticated = uiState.isTraktAuthenticated,
                            isForceCloudSyncing = uiState.isForceCloudSyncing,
                            lastCloudSyncStatus = uiState.lastCloudSyncStatus?.localizedText(),
                            diagnosticsSharingEnabled = uiState.diagnosticsSharingEnabled,
                            usageStatisticsEnabled = uiState.usageStatisticsEnabled,
                            isSelfUpdateSupported = uiState.isSelfUpdateSupported,
                            updateStatus = uiState.updateStatus,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onConnectCloud = {
                                if (isTouchDevice) {
                                    viewModel.openCloudEmailPasswordDialog()
                                } else {
                                    viewModel.startCloudAuth()
                                }
                            },
                            onDisconnectCloud = { showCloudDisconnectConfirm = true },
                            onConnectTrakt = { viewModel.startTraktAuth() },
                            onCancelTrakt = { viewModel.cancelTraktAuth() },
                            onDisconnectTrakt = { showTraktDisconnectConfirm = true },
                            isMdbListConnected = uiState.isMdbListConnected,
                            onConnectMdbList = { viewModel.startMdbListAuth() },
                            onCancelMdbList = { viewModel.cancelMdbListAuth() },
                            onDisconnectMdbList = { showMdbListDisconnectConfirm = true },
                            isSimklConnected = uiState.isSimklConnected,
                            onConnectSimkl = { viewModel.startSimklAuth() },
                            onCancelSimkl = { viewModel.cancelSimklAuth() },
                            onDisconnectSimkl = { viewModel.disconnectSimkl() },
                            onToggleWeTrakr = { viewModel.toggleWeTrakr() },
                            trackingUiState = uiState,
                            onTrackingReadMode = viewModel::setTrackingReadMode,
                            onTrackingWriteTarget = viewModel::setTrackingWriteTarget,
                            onForceCloudSync = { viewModel.forceCloudSyncNow() },
                            onForceTraktSync = { viewModel.forceTraktSync() },
                            onSwitchProfile = onSwitchProfile,
                            onCheckUpdates = { viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true) },
                            onInstallUpdate = { viewModel.installAppUpdateOrRequestPermission() },
                            quietUpdateNotifications = uiState.quietUpdateNotifications,
                            onQuietUpdateNotificationsToggle = viewModel::setQuietUpdateNotifications,
                            onDiagnosticsSharingToggle = viewModel::setDiagnosticsSharingEnabled,
                            onUsageStatisticsToggle = viewModel::setUsageStatisticsEnabled,
                            onOpenPrivacy = { openExternalUrl(context, PRIVACY_POLICY_URL) },
                            onOpenCredits = { showCredits = true },
                            onOpenDataDeletion = { openExternalUrl(context, ACCOUNT_DELETION_URL) },
                            onSkipProfileSelectionToggle = viewModel::setSkipProfileSelection
                        )
                    }
                  }
                }
            }
        }

        // Custom Addon Input Modal
        if (showCustomAddonInput) {
            InputModal(
                title = stringResource(R.string.add_addon),
                phoneInput = true,
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_label_url), value = customAddonUrl, onValueChange = { customAddonUrl = it })
                ),
                onConfirm = {
                    if (customAddonUrl.isNotBlank()) {
                        viewModel.addCustomAddon(customAddonUrl.trim())
                        customAddonUrl = ""
                        showCustomAddonInput = false
                    }
                },
                onDismiss = {
                    customAddonUrl = ""
                    showCustomAddonInput = false
                }
            )
        }

        if (showHomeServerInput) {
            InputModal(
                title = stringResource(R.string.settings_home_server),
                phoneInput = true,
                supportingText = stringResource(R.string.settings_home_server_https_note) + "\n\n" + stringResource(R.string.homeserver_silo_help),
                fields = listOf(
                    InputField(
                        label = stringResource(R.string.settings_label_server_name),
                        value = homeServerDisplayName,
                        placeholder = stringResource(R.string.settings_ph_server_name),
                        onValueChange = { homeServerDisplayName = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_server_url),
                        value = homeServerUrl,
                        placeholder = stringResource(R.string.settings_ph_server_url),
                        onValueChange = { homeServerUrl = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_username),
                        value = homeServerUsername,
                        placeholder = stringResource(R.string.settings_ph_username_token),
                        onValueChange = { homeServerUsername = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_password_token),
                        value = homeServerPassword,
                        isSecret = true,
                        onValueChange = { homeServerPassword = it }
                    )
                ),
                onConfirm = {
                    if (homeServerUrl.isNotBlank()) {
                        viewModel.connectHomeServer(
                            serverUrl = homeServerUrl.trim(),
                            username = homeServerUsername.trim(),
                            password = homeServerPassword,
                            displayName = homeServerDisplayName.trim()
                        )
                        homeServerDisplayName = ""
                        homeServerPassword = ""
                        showHomeServerInput = false
                    }
                },
                onDismiss = {
                    homeServerDisplayName = ""
                    homeServerPassword = ""
                    showHomeServerInput = false
                }
            )
        }
        if (showPlexHomeServerInput) {
            InputModal(
                title = stringResource(R.string.settings_connect_with_code),
                supportingText = stringResource(R.string.settings_home_server_https_note),
                fields = listOf(
                    InputField(
                        label = stringResource(R.string.settings_label_server_name),
                        value = plexHomeServerDisplayName,
                        placeholder = stringResource(R.string.settings_ph_server_name),
                        onValueChange = { plexHomeServerDisplayName = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_server_url_optional),
                        value = plexHomeServerUrl,
                        placeholder = stringResource(R.string.settings_ph_server_url_discover),
                        onValueChange = { plexHomeServerUrl = it }
                    )
                ),
                onConfirm = {
                    viewModel.startPlexHomeServerAuth(
                        serverUrl = plexHomeServerUrl.trim(),
                        displayName = plexHomeServerDisplayName.trim()
                    )
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = false
                },
                onDismiss = {
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = false
                }
            )
        }
        if (showIptvInput || showStalkerInput) {
            val editingPlaylist = if (showIptvInput && editingIptvIndex in uiState.iptvPlaylists.indices) {
                uiState.iptvPlaylists[editingIptvIndex]
            } else null
            val isEditingStalker = showStalkerInput && stalkerEditId != null
            val isEditingIptv = showIptvInput && editingPlaylist != null
            val isEditing = isEditingStalker || isEditingIptv

            val resolvedInitialName = when {
                showStalkerInput -> stalkerEditName
                editingPlaylist != null -> editingPlaylist.name
                else -> ""
            }

            val sourceInfo = if (showStalkerInput) {
                ResolvedIptvSource(IptvSourceType.STALKER, stalkerEditPortal, "", "")
            } else if (editingPlaylist != null) {
                val rawUrl = editingPlaylist.m3uUrl.trim()
                val parts = rawUrl.split("\\s+".toRegex()).filter { it.isNotBlank() }
                if (parts.size == 3 && !rawUrl.contains("get.php")) {
                    ResolvedIptvSource(IptvSourceType.XTREAM, parts[0], parts[1], parts[2])
                } else {
                    val uri = try { android.net.Uri.parse(rawUrl) } catch (_: Exception) { null }
                    val u = uri?.getQueryParameter("username").orEmpty()
                    val p = uri?.getQueryParameter("password").orEmpty()
                    if ((rawUrl.contains("get.php") || rawUrl.contains("player_api.php")) && u.isNotBlank() && p.isNotBlank()) {
                        val base = "${uri!!.scheme}://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}"
                        ResolvedIptvSource(IptvSourceType.XTREAM, base, u, p)
                    } else {
                        ResolvedIptvSource(IptvSourceType.M3U, rawUrl, "", "")
                    }
                }
            } else {
                ResolvedIptvSource(IptvSourceType.M3U, "", "", "")
            }

            val resolvedEpg = editingPlaylist?.settingsEpgInput().orEmpty()

            val resolvedMac = when {
                showStalkerInput -> stalkerEditMac
                else -> ""
            }

            // When a Stalker portal is being edited its own flags win; a missing
            // flag means "on" (see StalkerPortalEntry).
            val editingStalkerPortal = if (showStalkerInput) {
                uiState.iptvStalkerPortals.firstOrNull { it.id == stalkerEditId }
            } else null

            val resolvedImportLiveTv = if (showStalkerInput) {
                editingStalkerPortal?.importLiveTv ?: true
            } else {
                editingPlaylist?.importLiveTv ?: true
            }
            val resolvedImportVod = if (showStalkerInput) {
                editingStalkerPortal?.importVod ?: true
            } else {
                editingPlaylist?.importVod ?: true
            }
            val resolvedImportSeries = if (showStalkerInput) {
                editingStalkerPortal?.importSeries ?: true
            } else {
                editingPlaylist?.importSeries ?: true
            }
            val playlistEnabled = editingPlaylist?.enabled ?: true
            // Account details belong to the saved source, so only an existing one offers "Refresh now".
            val accountSourceId = when {
                isEditingStalker -> editingStalkerPortal?.id
                isEditingIptv -> editingPlaylist?.id
                else -> null
            }
            val accountFingerprint = when {
                isEditingStalker -> editingStalkerPortal?.let { com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(it) }
                isEditingIptv -> editingPlaylist?.let { com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(it) }
                else -> null
            }
            val accountInfo = accountSourceId
                ?.let { uiState.iptvAccountInfo[it] }
                ?.takeIf { it.sourceFingerprint == accountFingerprint }
            val accountCheckedAtLabel = iptvAccountCheckedAtLabel(accountInfo?.checkedAtMs)

            key(
                if (showStalkerInput) "stalker_${stalkerEditId ?: "new"}"
                else if (isEditingIptv) "iptv_${editingPlaylist.id}"
                else "iptv_new"
            ) {
                // Set by the add dialog just before it calls a save callback below.
                var newSourceConnectionLimit by remember { mutableStateOf(IptvConnectionLimit.AUTO) }
                IptvPlaylistModal(
                    isEditing = isEditing,
                    initialSourceType = sourceInfo.sourceType,
                    initialName = resolvedInitialName,
                    initialUrl = sourceInfo.url,
                    initialXtreamUser = sourceInfo.xtreamUser,
                    initialXtreamPass = sourceInfo.xtreamPass,
                    initialEpg = resolvedEpg,
                    initialBackupUrls = com.arflix.tv.data.repository.IptvSourceFailover.toFormInput(
                        editingPlaylist?.backupUrls,
                        sourceInfo.xtreamUser,
                        sourceInfo.xtreamPass,
                    ),
                    initialStalkerBackupUrls = editingStalkerPortal?.backupUrls.orEmpty().joinToString("\n"),
                    initialMacAddress = resolvedMac,
                    initialImportLiveTv = resolvedImportLiveTv,
                    initialImportVod = resolvedImportVod,
                    initialImportSeries = resolvedImportSeries,
                    onSaveIptv = { name, url, xtreamUser, xtreamPass, epg, importLiveTv, importVod, importSeries, backupUrls ->
                        val hasXtream = xtreamUser.isNotBlank() && xtreamPass.isNotBlank()
                        val finalM3uUrl = if (hasXtream) {
                            "${url.trim()} ${xtreamUser.trim()} ${xtreamPass.trim()}"
                        } else {
                            url.trim()
                        }
                        val finalEpgUrl = if (hasXtream && epg.isBlank()) {
                            "${url.trim()} ${xtreamUser.trim()} ${xtreamPass.trim()}"
                        } else {
                            epg.trim()
                        }
                        val finalEpgUrls = splitSettingsEpgInput(finalEpgUrl)
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val entry = com.arflix.tv.data.repository.IptvPlaylistEntry(
                            id = editingPlaylist?.id ?: "list_${java.util.UUID.randomUUID()}",
                            name = name.trim(),
                            m3uUrl = finalM3uUrl,
                            epgUrl = finalEpgUrls.firstOrNull().orEmpty(),
                            enabled = playlistEnabled,
                            epgUrls = finalEpgUrls,
                            importLiveTv = importLiveTv,
                            importVod = importVod,
                            importSeries = importSeries,
                            // Settings this form does not show stay as they were.
                            epgEnabled = editingPlaylist?.epgEnabled ?: true,
                            catchupEnabled = editingPlaylist?.catchupEnabled ?: true,
                            backupUrls = com.arflix.tv.data.repository.IptvSourceFailover.fromFormInput(
                                backupUrls,
                                if (hasXtream) xtreamUser else "",
                                if (hasXtream) xtreamPass else "",
                            ).ifEmpty { null }
                        )
                        if (editingPlaylist != null && editingIptvIndex in updated.indices) {
                            updated[editingIptvIndex] = entry
                        } else {
                            updated.add(entry)
                        }
                        viewModel.saveIptvPlaylists(updated, newSourceConnectionLimit)
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    onSaveStalker = { name, portalUrl, macAddress, importLiveTv, importVod, importSeries, backupUrls ->
                        val id = stalkerEditId
                        if (id != null) {
                            viewModel.onEditStalkerPortal(
                                id,
                                portalUrl.trim(),
                                macAddress.trim(),
                                name.trim(),
                                importLiveTv,
                                importVod,
                                importSeries,
                                backupUrls
                            )
                        } else {
                            viewModel.onAddStalkerPortal(
                                portalUrl.trim(),
                                macAddress.trim(),
                                name.trim(),
                                importLiveTv,
                                importVod,
                                importSeries,
                                connectionLimit = newSourceConnectionLimit,
                                backupUrls = backupUrls
                            )
                        }
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    onDismiss = {
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    accountCheckedAtLabel = accountCheckedAtLabel,
                    isAccountRefreshing = accountSourceId != null && accountSourceId in uiState.iptvAccountInfoRefreshing,
                    onRefreshAccount = accountSourceId?.let { id -> { viewModel.refreshIptvAccountInfo(id) } },
                    providerAllowanceLabel = if (accountSourceId != null && sourceInfo.sourceType == IptvSourceType.XTREAM) {
                        iptvProviderAllowanceLabel(accountInfo?.maxConnections)
                    } else null,
                    connectionLimitLabel = iptvConnectionLimitLabel(uiState.iptvConnectionLimits[accountSourceId]),
                    onStepConnectionLimit = accountSourceId?.let { id -> { viewModel.stepIptvConnectionLimit(id) } },
                    onNewSourceConnectionLimit = { newSourceConnectionLimit = it },
                    onTestSource = viewModel::testIptvSource
                )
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

        if (showCatalogInput) {
            LaunchedEffect(Unit) { viewModel.refreshSimklListsConnection() }
            CatalogDiscoveryModal(
                query = uiState.catalogSearchQuery,
                results = uiState.catalogSearchResults,
                isSearching = uiState.isCatalogSearching,
                error = uiState.catalogSearchError?.localizedText(),
                manualUrl = catalogInputUrl,
                simklConnected = uiState.isSimklV2Connected,
                simklConnecting = uiState.isSimklAuthStarting || uiState.isSimklPolling,
                onConnectSimkl = viewModel::startSimklAuth,
                addedCatalogUrls = uiState.catalogs.mapNotNull { it.sourceUrl }.toSet(),
                onQueryChange = viewModel::setCatalogSearchQuery,
                onSearch = { viewModel.searchCatalogLists() },
                onAddResult = viewModel::addDiscoveredCatalog,
                onManualUrlChange = { catalogInputUrl = it },
                onManualAdd = {
                    if (catalogInputUrl.isNotBlank()) {
                        viewModel.addCatalog(catalogInputUrl)
                        catalogInputUrl = ""
                        showCatalogInput = false
                    }
                },
                onDismiss = {
                    catalogInputUrl = ""
                    viewModel.clearCatalogDiscovery()
                    showCatalogInput = false
                }
            )
        }

        val youTubeManagerCatalog = youTubeManagerCatalogId?.let { id -> uiState.catalogs.firstOrNull { it.id == id } }
        if (youTubeManagerCatalog != null && !showYouTubeAddInput && !showCatalogRename && uiState.pendingYouTubeUrl == null) {
            YouTubeCollectionModal(
                catalog = youTubeManagerCatalog,
                onAddVideo = { youTubeAddUrl = ""; showYouTubeAddInput = true },
                onRename = {
                    renameCatalogId = youTubeManagerCatalog.id
                    renameCatalogTitle = youTubeManagerCatalog.title
                    showCatalogRename = true
                },
                onMoveVideo = { video, delta -> viewModel.moveYouTubeVideo(youTubeManagerCatalog.id, video, delta) },
                onRemoveVideo = { video -> viewModel.removeYouTubeVideo(youTubeManagerCatalog.id, video) },
                onDismiss = { youTubeManagerCatalogId = null }
            )
        }

        if (showYouTubeAddInput) {
            InputModal(
                title = stringResource(R.string.youtube_add_link),
                fields = listOf(
                    InputField(label = stringResource(R.string.youtube_link_label), value = youTubeAddUrl, placeholder = "https://youtu.be/...", onValueChange = { youTubeAddUrl = it })
                ),
                onConfirm = {
                    if (youTubeAddUrl.isNotBlank()) viewModel.addYouTubeVideo(youTubeAddUrl)
                    showYouTubeAddInput = false
                },
                onDismiss = { showYouTubeAddInput = false }
            )
        }

        if (uiState.pendingYouTubeUrl != null) {
            androidx.compose.runtime.key(uiState.youTubeApprovalFailures) {
                com.arflix.tv.ui.screens.profile.PinEntryDialog(
                    title = stringResource(R.string.profile_parent_pin_enter),
                    onPinConfirmed = viewModel::confirmYouTubeAddition,
                    storedPin = currentProfile?.parentPin,
                    onDismiss = viewModel::dismissYouTubeApproval,
                    pinError = uiState.youTubeApprovalError?.localizedText().orEmpty()
                )
            }
        }

        kidsCatalogOptions?.let { catalog ->
            KidsListOptionsDialog(
                title = catalog.title,
                onRename = {
                    kidsCatalogOptions = null
                    renameCatalogId = catalog.id
                    renameCatalogTitle = catalog.title
                    showCatalogRename = true
                },
                onApprove = {
                    kidsCatalogOptions = null
                    viewModel.requestKidsListApproval(catalog)
                },
                onDismiss = { kidsCatalogOptions = null }
            )
        }

        uiState.kidsCatalogApproval?.let { approval ->
            if (approval.needsPin) {
                androidx.compose.runtime.key(approval.pinAttempts) {
                    com.arflix.tv.ui.screens.profile.PinEntryDialog(
                        title = stringResource(R.string.profile_parent_pin_enter),
                        onPinConfirmed = viewModel::confirmKidsCatalogPin,
                        storedPin = currentProfile?.parentPin,
                        onDismiss = viewModel::dismissKidsCatalogApproval,
                        pinError = approval.error?.localizedText().orEmpty()
                    )
                }
            } else {
                KidsCatalogOptionsDialog(
                    title = approval.catalog.title,
                    approved = approval.approved,
                    onRename = {
                        viewModel.dismissKidsCatalogApproval()
                        renameCatalogId = approval.catalog.id
                        renameCatalogTitle = approval.catalog.title
                        showCatalogRename = true
                    },
                    onToggleApproval = viewModel::requestKidsCatalogPin,
                    onDismiss = viewModel::dismissKidsCatalogApproval
                )
            }
        }

        uiState.kidsListApproval?.let { approval ->
            if (approval.needsPin) {
                androidx.compose.runtime.key(approval.pinAttempts) {
                    com.arflix.tv.ui.screens.profile.PinEntryDialog(
                        title = stringResource(R.string.profile_parent_pin_enter),
                        onPinConfirmed = viewModel::confirmKidsListPin,
                        storedPin = currentProfile?.parentPin,
                        onDismiss = viewModel::dismissKidsListApproval,
                        pinError = approval.error?.localizedText().orEmpty()
                    )
                }
            } else {
                KidsListTitleDialog(
                    approval = approval,
                    error = approval.error?.localizedText(),
                    onApprove = viewModel::approveKidsListTitle,
                    onMore = viewModel::loadMoreKidsListTitles,
                    onDismiss = viewModel::dismissKidsListApproval
                )
            }
        }

        if (showCatalogRename) {
            InputModal(
                title = stringResource(R.string.rename_catalog),
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_label_title), value = renameCatalogTitle, onValueChange = { renameCatalogTitle = it })
                ),
                onConfirm = {
                    if (renameCatalogTitle.isNotBlank()) {
                        viewModel.renameCatalog(renameCatalogId, renameCatalogTitle)
                        showCatalogRename = false
                    }
                },
                onDismiss = {
                    showCatalogRename = false
                }
            )
        }

        if (showCatalogPackInput) {
            InputModal(
                title = stringResource(R.string.settings_catalog_pack_import_title),
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_catalog_pack_url_label), value = catalogPackInputUrl, onValueChange = { catalogPackInputUrl = it })
                ),
                onConfirm = {
                    if (catalogPackInputUrl.isNotBlank()) {
                        viewModel.loadPackManifest(catalogPackInputUrl)
                        catalogPackInputUrl = ""
                        showCatalogPackInput = false
                    }
                },
                onDismiss = {
                    catalogPackInputUrl = ""
                    showCatalogPackInput = false
                }
            )
        }

        if (uiState.pendingAddonInstall != null || uiState.isAddonInstallLoading) {
            AddonInstallDialog(
                pending = uiState.pendingAddonInstall,
                isLoading = uiState.isAddonInstallLoading,
                onInstall = { viewModel.confirmAddonInstall(replaceExisting = false) },
                onReplace = { viewModel.confirmAddonInstall(replaceExisting = true) },
                onKeepBoth = { viewModel.confirmAddonInstall(replaceExisting = false) },
                onDismiss = { viewModel.cancelAddonInstall() }
            )
        }

        if (showCommunityAddons) {
            CommunityAddonsBrowser(
                addons = uiState.communityAddons,
                installedAddons = stremioAddons,
                isLoading = uiState.isCommunityAddonsLoading,
                failed = uiState.communityAddonsFailed,
                busyUrls = uiState.communityAddonBusyUrls,
                onRetry = { viewModel.loadCommunityAddons(forceRefresh = true) },
                onInstall = viewModel::installCommunityAddon,
                onUninstall = viewModel::uninstallCommunityAddon,
                onOpenUrl = { openExternalUrl(context, it) },
                onDismiss = { showCommunityAddons = false },
                // The browser is its own window, so the screen's toast would be hidden behind it.
                overlay = {
                    uiState.toastMessage?.let { message ->
                        Toast(
                            message = message.localizedText(),
                            type = when (uiState.toastType) {
                                ToastType.SUCCESS -> ComponentToastType.SUCCESS
                                ToastType.ERROR -> ComponentToastType.ERROR
                                ToastType.INFO -> ComponentToastType.INFO
                            },
                            isVisible = true,
                            onDismiss = { viewModel.dismissToast() }
                        )
                    }
                }
            )
        }

        val configureTarget = addonConfigureTarget
        val configureTargetUrl = configureTarget?.settingsPageUrl
        if (configureTarget != null && configureTargetUrl != null) {
            AddonConfigureQrDialog(
                addonName = configureTarget.name,
                url = configureTargetUrl,
                onDismiss = { addonConfigureTarget = null }
            )
        }

        if (uiState.pendingPackManifest != null || uiState.isPackLoading || uiState.packError != null) {
            CatalogPackImportDialog(
                pendingPack = uiState.pendingPackManifest,
                isLoading = uiState.isPackLoading,
                error = uiState.packError?.localizedText(),
                onConfirm = { manifest ->
                    viewModel.confirmInstallPack(uiState.pendingPackUrl ?: "")
                },
                onDismiss = {
                    viewModel.clearPendingPack()
                }
            )
        }

        if (showDeletePackConfirm) {
            CatalogPackDeleteConfirmDialog(
                packName = deletePackName,
                onConfirm = {
                    viewModel.removeCatalogPack(deletePackId)
                    showDeletePackConfirm = false
                },
                onDismiss = {
                    showDeletePackConfirm = false
                }
            )
        }

        if (showQualityFiltersModal) {
            QualityFiltersModal(
                filters = uiState.qualityFilters,
                onDismiss = { showQualityFiltersModal = false },
                onAdd = {
                    editingQualityFilterId = null
                    qualityFilterDeviceName = ""
                    qualityFilterRegexPattern = ""
                    showQualityFilterEditor = true
                },
                onEdit = { filter ->
                    editingQualityFilterId = filter.id
                    qualityFilterDeviceName = filter.deviceName
                    qualityFilterRegexPattern = filter.regexPattern
                    showQualityFilterEditor = true
                },
                onToggle = { viewModel.toggleQualityFilter(it) },
                onDelete = { viewModel.deleteQualityFilter(it) }
            )
        }

        if (showQualityFilterEditor) {
            QualityFilterEditorModal(
                title = if (editingQualityFilterId == null) stringResource(R.string.settings_add_quality_filter) else stringResource(R.string.settings_edit_quality_filter),
                deviceName = qualityFilterDeviceName,
                regexPattern = qualityFilterRegexPattern,
                onDeviceNameChange = { qualityFilterDeviceName = it },
                onRegexPatternChange = { qualityFilterRegexPattern = it },
                onDismiss = { showQualityFilterEditor = false },
                onSave = {
                    val id = editingQualityFilterId
                    val success = if (id == null) {
                        viewModel.addQualityFilter(qualityFilterDeviceName, qualityFilterRegexPattern)
                    } else {
                        viewModel.updateQualityFilter(id, qualityFilterDeviceName, qualityFilterRegexPattern)
                    }
                    if (success) {
                        showQualityFilterEditor = false
                    }
                }
            )
        }

        if (showSubtitlePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.default_subtitle),
                options = uiState.subtitleOptions,
                selected = uiState.defaultSubtitle,
                focusedIndex = subtitlePickerIndex,
                onFocusChange = { subtitlePickerIndex = it },
                onSelect = {
                    viewModel.setDefaultSubtitle(it)
                    showSubtitlePicker = false
                },
                onDismiss = { showSubtitlePicker = false }
            )
        }

        if (showSecondarySubtitlePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.secondary_subtitle),
                options = uiState.subtitleOptions,
                selected = uiState.secondarySubtitle,
                focusedIndex = secondarySubtitlePickerIndex,
                onFocusChange = { secondarySubtitlePickerIndex = it },
                onSelect = {
                    viewModel.setSecondarySubtitle(it)
                    showSecondarySubtitlePicker = false
                },
                onDismiss = { showSecondarySubtitlePicker = false }
            )
        }

        if (showAudioLanguagePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.default_audio),
                options = uiState.audioLanguageOptions,
                selected = uiState.defaultAudioLanguage,
                focusedIndex = audioLanguagePickerIndex,
                onFocusChange = { audioLanguagePickerIndex = it },
                onSelect = {
                    viewModel.setDefaultAudioLanguage(it)
                    showAudioLanguagePicker = false
                },
                onDismiss = { showAudioLanguagePicker = false }
            )
        }

        if (showSecondaryAudioPicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.secondary_audio),
                options = secondaryAudioLanguageOptions(uiState.audioLanguageOptions),
                selected = uiState.secondaryAudioLanguage,
                focusedIndex = secondaryAudioPickerIndex,
                onFocusChange = { secondaryAudioPickerIndex = it },
                onSelect = {
                    viewModel.setSecondaryAudioLanguage(it)
                    showSecondaryAudioPicker = false
                },
                onDismiss = { showSecondaryAudioPicker = false }
            )
        }

        if (showDnsProviderPicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.dns_provider),
                options = uiState.dnsProviderOptions,
                selected = uiState.dnsProvider,
                focusedIndex = dnsProviderPickerIndex,
                onFocusChange = { dnsProviderPickerIndex = it },
                onSelect = {
                    showDnsProviderPicker = false
                    viewModel.setDnsProvider(it)
                },
                onDismiss = { showDnsProviderPicker = false }
            )
        }

        if (showContentLanguagePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.app_language),
                options = TMDB_LANGUAGES.map { it.second },
                selected = TMDB_LANGUAGES.firstOrNull { it.first == uiState.contentLanguage }?.second ?: "English",
                focusedIndex = contentLanguagePickerIndex,
                onFocusChange = { contentLanguagePickerIndex = it },
                onSelect = { displayName ->
                    val code = TMDB_LANGUAGES.firstOrNull { it.second == displayName }?.first ?: "en-US"
                    viewModel.setContentLanguage(code)
                    showContentLanguagePicker = false
                },
                onDismiss = { showContentLanguagePicker = false },
                optionLabel = { name ->
                    val code = TMDB_LANGUAGES.firstOrNull { it.second == name }?.first
                    if (code == null || hasTranslatedMenus(code)) name
                    else stringResource(R.string.app_language_menus_in_english, name)
                },
            )
        }

        if (isTouchDevice && showAiModelDialog) {
            AiModelDialog(
                currentModel = uiState.subtitleAiModel,
                onModelSelected = { model ->
                    if (model == null) viewModel.setSubtitleAiPremium() else viewModel.setSubtitleAiModel(model)
                    showAiModelDialog = false
                },
                onDismiss = { showAiModelDialog = false }
            )
        }

        if (isTouchDevice && showAiApiKeyDialog) {
            AiApiKeyDialog(
                currentKey = uiState.subtitleAiApiKey,
                model = uiState.subtitleAiModel,
                onSave = { key ->
                    viewModel.saveSubtitleAiApiKey(key)
                    showAiApiKeyDialog = false
                },
                onDismiss = { showAiApiKeyDialog = false }
            )
        }

        if (isTouchDevice && showCustomPosterDialog) {
            CustomPosterTemplateDialog(
                currentValue = uiState.customPosterTemplate,
                onSave = { value ->
                    viewModel.setCustomPosterTemplate(value).also { if (it) showCustomPosterDialog = false }
                },
                onDismiss = { showCustomPosterDialog = false }
            )
        }

        if (isTouchDevice && showCustomUserAgentDialog) {
            CustomUserAgentDialog(
                currentValue = uiState.customUserAgent,
                onSave = { value ->
                    viewModel.setCustomUserAgent(value)
                    showCustomUserAgentDialog = false
                },
                onDismiss = { showCustomUserAgentDialog = false }
            )
        }

        if (isTouchDevice && uiState.aiKeyServerState.isActive) {
            AiKeyQrOverlay(
                qrBitmap = uiState.aiKeyServerState.qrBitmap,
                serverUrl = uiState.aiKeyServerState.serverUrl,
                keyReceived = uiState.aiKeyServerState.keyReceived,
                onClose = { viewModel.stopAiKeyServer() }
            )
        }

        if (showCloudDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.settings_cloud_disconnect_confirm_title),
                description = stringResource(R.string.settings_cloud_disconnect_confirm_desc),
                onConfirm = {
                    showCloudDisconnectConfirm = false
                    viewModel.logout()
                },
                onDismiss = { showCloudDisconnectConfirm = false }
            )
        }

        if (showTraktDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.settings_trakt_disconnect_confirm_title),
                description = stringResource(R.string.settings_trakt_disconnect_confirm_desc),
                onConfirm = {
                    showTraktDisconnectConfirm = false
                    viewModel.disconnectTrakt()
                },
                onDismiss = { showTraktDisconnectConfirm = false }
            )
        }

        if (showMdbListDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.mdblist_disconnect_confirm_title),
                description = stringResource(R.string.mdblist_disconnect_confirm_desc),
                onConfirm = {
                    showMdbListDisconnectConfirm = false
                    viewModel.disconnectMdbList()
                },
                onDismiss = { showMdbListDisconnectConfirm = false }
            )
        }

        if (uiState.showCloudEmailPasswordDialog) {
            CloudEmailPasswordModal(
                email = cloudDialogEmail,
                password = cloudDialogPassword,
                onEmailChange = { cloudDialogEmail = it },
                onPasswordChange = { cloudDialogPassword = it },
                onDismiss = { viewModel.closeCloudEmailPasswordDialog() },
                onSignIn = { viewModel.completeCloudAuthWithEmailPassword(cloudDialogEmail, cloudDialogPassword, createAccount = false) },
                onCreateAccount = { viewModel.completeCloudAuthWithEmailPassword(cloudDialogEmail, cloudDialogPassword, createAccount = true) },
                onOpenPrivacy = { openExternalUrl(context, PRIVACY_POLICY_URL) }
            )
        }

        if (uiState.showCloudPairDialog) {
            CloudPairModal(
                verificationUrl = uiState.cloudVerificationUrl.orEmpty(),
                userCode = uiState.cloudUserCode.orEmpty(),
                isWorking = uiState.isCloudAuthWorking,
                onDismiss = { viewModel.cancelCloudAuth() },
                onUseEmailPassword = { viewModel.openCloudEmailPasswordDialog() }
            )
        }

        uiState.traktCode?.let { traktCode ->
            TraktActivationModal(
                verificationUrl = traktCode.verificationUrl,
                userCode = traktCode.userCode,
                // Same split Plex already makes: the TV tells you to scan, the phone tells you to
                // tap. Deliberately service-neutral names so SIMKL can reuse them.
                instruction = if (LocalDeviceType.current.isTouchDevice()) {
                    stringResource(R.string.settings_activation_instruction_touch)
                } else {
                    stringResource(
                        R.string.settings_activation_instruction_tv,
                        traktCode.verificationUrl
                    )
                },
                onOpenUrl = {
                    openExternalUrl(
                        context,
                        traktActivationUrl(traktCode.verificationUrl, traktCode.userCode)
                    )
                },
                openUrlLabel = stringResource(R.string.settings_open_trakt_page),
                showCopyCode = false,
                qrData = traktActivationUrl(traktCode.verificationUrl, traktCode.userCode),
                expiresAtMillis = uiState.traktCodeExpiresAtMillis,
                outcome = uiState.traktAuthOutcome,
                onRetry = { viewModel.startTraktAuth() },
                onDismiss = { viewModel.cancelTraktAuth() }
            )
        }

        uiState.weTrakrCode?.let { code ->
            val clipboardManager = LocalClipboardManager.current
            TraktActivationModal(
                verificationUrl = code.verificationUrl,
                userCode = code.userCode,
                title = stringResource(R.string.settings_connect_wetrakr),
                instruction = if (LocalDeviceType.current.isTouchDevice()) {
                    stringResource(R.string.settings_activation_visit_instruction, code.verificationUrl)
                } else {
                    stringResource(R.string.settings_activation_instruction_tv, code.verificationUrl)
                },
                onOpenUrl = {
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(code.userCode))
                    openExternalUrl(context, code.verificationUrl)
                },
                openUrlLabel = stringResource(R.string.settings_wetrakr_copy_open),
                qrData = code.verificationUrl,
                expiresAtMillis = code.expiresAt,
                onDismiss = viewModel::toggleWeTrakr
            )
        }

        uiState.simklUserCode?.let { simklCode ->
            val verificationUrl = uiState.simklVerificationUrl ?: "https://simkl.com/pin"
            val isV2 = verificationUrl.contains("user_code=")
            val isTouch = LocalDeviceType.current.isTouchDevice()
            val clipboardManager = LocalClipboardManager.current
            TraktActivationModal(
                title = stringResource(R.string.settings_simkl_connect_title),
                // Not the shared settings_activation_instruction_* lines: both promise the code
                // travels with the link or QR, which SIMKL's PIN page does not support.
                instruction = if (isV2) {
                    stringResource(R.string.settings_activation_visit_instruction, "simkl.com/pin")
                } else if (isTouch) {
                    stringResource(R.string.settings_simkl_instruction_touch, verificationUrl)
                } else {
                    stringResource(R.string.settings_activation_visit_instruction, verificationUrl)
                },
                verificationUrl = verificationUrl,
                userCode = simklCode,
                // SIMKL's PIN page (auth v1) ignores a code in the link, so unlike Trakt the
                // phone button copies the code first and the user pastes it on the page.
                onOpenUrl = {
                    if (!isV2) clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(simklCode))
                    openExternalUrl(context, verificationUrl)
                },
                openUrlLabel = stringResource(if (isV2) R.string.settings_simkl_open else R.string.settings_simkl_copy_and_open),
                qrData = verificationUrl,
                showCopyCode = false,
                expiresAtMillis = uiState.simklCodeExpiresAtMillis,
                onDismiss = { viewModel.cancelSimklAuth() }
            )
        }

        uiState.mdbListCode?.let { mdbListCode ->
            val verificationUrl = uiState.mdbListUrl ?: "https://mdblist.com/oauth/device"
            val infoUrl = if (verificationUrl.contains("/device")) {
                verificationUrl.substringBefore("/device") + "/device"
            } else {
                verificationUrl.substringBefore("?").trimEnd('/')
            }
            TraktActivationModal(
                title = stringResource(R.string.mdblist_connect_title),
                instruction = stringResource(R.string.settings_activation_visit_instruction, infoUrl),
                verificationUrl = verificationUrl,
                userCode = mdbListCode,
                onOpenUrl = { openExternalUrl(context, verificationUrl) },
                onDismiss = { viewModel.cancelMdbListAuth() },
                secondaryActionLabel = stringResource(R.string.mdblist_connect_with_key),
                onSecondaryAction = {
                    viewModel.cancelMdbListAuth()
                    viewModel.openMdbListApiKeyDialog()
                }
            )
        }

        if (uiState.showMdbListApiKeyDialog) {
            MdbListConnectDialog(
                connecting = uiState.mdbListConnecting,
                onConnect = { key -> viewModel.connectMdbListApiKey(key) },
                onDismiss = { viewModel.dismissMdbListApiKeyDialog() }
            )
        }

        uiState.plexHomeServerAuth?.let { plexAuth ->
            TraktActivationModal(
                title = stringResource(R.string.settings_connect_with_code),
                instruction = when (plexAuth.serverKind) {
                    HomeServerKind.JELLYFIN -> stringResource(R.string.settings_jellyfin_auth_instruction)
                    else -> if (LocalDeviceType.current.isTouchDevice()) {
                        stringResource(R.string.settings_plex_auth_touch_instruction)
                    } else {
                        stringResource(R.string.settings_plex_auth_tv_instruction)
                    }
                },
                verificationUrl = plexAuth.verificationUrl,
                userCode = plexAuth.code,
                onOpenUrl = { openExternalUrl(context, plexAuth.verificationUrl) },
                onDismiss = { viewModel.cancelPlexHomeServerAuth() }
            )
        }

        val isDiscordDialogVisible by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isAuthDialogVisibleFlow.collectAsStateWithLifecycle()
        val discordAuthUrl by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.authUrlFlow.collectAsStateWithLifecycle()
        val isDiscordAuthLoading by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isAuthLoadingFlow.collectAsStateWithLifecycle()

        if (isDiscordDialogVisible && !discordAuthUrl.isNullOrBlank()) {
            DiscordActivationModal(
                authUrl = discordAuthUrl!!,
                isLoading = isDiscordAuthLoading,
                onDismiss = {
                    com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.closeAuthDialog()
                }
            )
        }

        if (uiState.showAppUpdateDialog) {
            com.arflix.tv.ui.components.AppUpdateModal(
                status = uiState.updateStatus,
                onDownload = { viewModel.downloadAppUpdate() },
                onCancelDownload = { viewModel.cancelDownloadAppUpdate() },
                onInstall = { viewModel.installAppUpdateOrRequestPermission() },
                onDismiss = { viewModel.dismissAppUpdateDialog() },
                onIgnore = { viewModel.ignoreAppUpdate() }
            )
        }

        if (uiState.showUnknownSourcesDialog) {
            UnknownSourcesModal(
                onDismiss = { viewModel.dismissAppUpdateDialog() },
                onOpenSettings = { viewModel.openUnknownSourcesSettings() }
            )
        }

        if (showUiModeWarningDialog) {
            UiModeWarningDialog(
                nextMode = nextUiMode,
                onConfirm = {
                    viewModel.setDeviceModeOverride(nextUiMode)
                    showUiModeWarningDialog = false
                },
                onDismiss = {
                    showUiModeWarningDialog = false
                }
            )
        }

        // Toast notification
        uiState.toastMessage?.let { message ->
            Toast(
                message = message.localizedText(),
                type = when (uiState.toastType) {
                    ToastType.SUCCESS -> ComponentToastType.SUCCESS
                    ToastType.ERROR -> ComponentToastType.ERROR
                    ToastType.INFO -> ComponentToastType.INFO
                },
                isVisible = true,
                onDismiss = { viewModel.dismissToast() }
            )
        }

    }
}

/** App languages as (code, displayName): fully translated ones first, both groups alphabetical. */
val TMDB_LANGUAGES = listOf(
    "af-ZA" to "Afrikaans",
    "sq-AL" to "Albanian (Shqip)",
    "ar-SA" to "Arabic",
    "eu-ES" to "Basque (Euskara)",
    "bn-BD" to "Bengali",
    "bg-BG" to "Bulgarian",
    "ca-ES" to "Catalan",
    "zh-CN" to "Chinese (Simplified)",
    "zh-TW" to "Chinese (Traditional)",
    "hr-HR" to "Croatian (Hrvatski)",
    "cs-CZ" to "Czech (Cesky)",
    "da-DK" to "Danish (Dansk)",
    "nl-NL" to "Dutch (Nederlands)",
    "en-US" to "English",
    "et-EE" to "Estonian",
    "tl-PH" to "Filipino/Tagalog",
    "fi-FI" to "Finnish (Suomi)",
    "fr-FR" to "French (Francais)",
    "gl-ES" to "Galician (Galego)",
    "de-DE" to "German (Deutsch)",
    "el-GR" to "Greek",
    "gu-IN" to "Gujarati",
    "he-IL" to "Hebrew",
    "hi-IN" to "Hindi",
    "hu-HU" to "Hungarian (Magyar)",
    "id-ID" to "Indonesian",
    "it-IT" to "Italian (Italiano)",
    "ja-JP" to "Japanese",
    "kn-IN" to "Kannada",
    "ko-KR" to "Korean",
    "lv-LV" to "Latvian",
    "lt-LT" to "Lithuanian",
    "ms-MY" to "Malay",
    "ml-IN" to "Malayalam",
    "mr-IN" to "Marathi",
    "no-NO" to "Norwegian (Norsk)",
    "fa-IR" to "Persian (Farsi)",
    "pl-PL" to "Polish (Polski)",
    "pt-PT" to "Portuguese (Portugues)",
    "pt-BR" to "Português (Brasil)",
    "pa-IN" to "Punjabi",
    "ro-RO" to "Romanian (Romana)",
    "ru-RU" to "Russian",
    "sr-RS" to "Serbian (Srpski)",
    "sk-SK" to "Slovak (Slovensky)",
    "sl-SI" to "Slovenian (Slovenscina)",
    "es-ES" to "Spanish (Espanol)",
    "sw-KE" to "Swahili",
    "sv-SE" to "Swedish (Svenska)",
    "ta-IN" to "Tamil",
    "te-IN" to "Telugu",
    "th-TH" to "Thai",
    "tr-TR" to "Turkish (Turkce)",
    "uk-UA" to "Ukrainian",
    "ur-PK" to "Urdu",
    "vi-VN" to "Vietnamese"
).sortedBy { (code, _) -> !hasTranslatedMenus(code) }
