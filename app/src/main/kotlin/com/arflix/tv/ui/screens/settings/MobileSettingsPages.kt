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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary

@Composable
internal fun MobileSettingsSubPage(
    page: String,
    onNavigate: (String) -> Unit,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    rowActions: MobileRowActions,
    openChoice: (Int) -> Unit,
    onAddIptvClick: () -> Unit,
    onConfigureStalkerClick: () -> Unit = {},
    onAddCatalogClick: () -> Unit,
    onImportCatalogPackClick: () -> Unit,
    onAddHomeServerClick: () -> Unit,
    onOpenSourceMenu: (SourceMenuTarget) -> Unit,
    onRemoveCatalogs: (List<CatalogConfig>) -> Unit,
    onAddCustomAddonClick: () -> Unit,
    onBrowseCommunityAddonsClick: () -> Unit,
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

    // A page starts at its top, except when one returns to it from a page behind it.
    val scrolls = remember { mutableMapOf<String, ScrollState>() }
    val scrollState = remember(page) {
        val behind = generateSequence(page) { MobilePages.parentOf(it) }.takeWhile { it != MobilePages.MAIN }.toSet()
        scrolls.keys.retainAll(behind)
        scrolls.getOrPut(page) { ScrollState(0) }
    }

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
            in MOBILE_ROW_PAGES -> MobileRowPage(page, uiState, viewModel, rowActions)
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
            "Addons" -> {
                StremioAddonsSettings(
                    addons = stremioAddons,
                    isRefreshing = uiState.isRefreshingAddons,
                    focusedIndex = -1,
                    onAdd = onAddCustomAddonClick,
                    onBrowse = onBrowseCommunityAddonsClick,
                    onOpenMenu = { onOpenSourceMenu(SourceMenuTarget.AddOn(it.id)) },
                    onRefresh = { viewModel.refreshAddons() },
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
                    onBackPressed = { onNavigate(MobilePages.parentOf(page)) },
                    onNavigateToSection = {}
                )
            }
            "Catalogs" -> {
                CatalogsSettings(
                    catalogs = uiState.catalogs,
                    focusedIndex = -1,
                    onAddCatalog = onAddCatalogClick,
                    onImportCatalogPack = onImportCatalogPackClick,
                    builtInCollectionsEnabled = uiState.builtInCollectionsEnabled,
                    onToggleBuiltInCollections = { viewModel.toggleBuiltInCollections() },
                    onOpenMenu = { onOpenSourceMenu(SourceMenuTarget.Catalog(it.id)) },
                    onRemoveSelected = onRemoveCatalogs,
                    onMoveCatalogBy = { catalog, steps -> viewModel.moveCatalogBy(catalog.id, steps) },
                    pageScrollState = scrollState
                )
            }
            "TV" -> {
                val lists = remember(uiState.iptvPlaylists, uiState.iptvStalkerPortals) { tvLists(uiState.iptvPlaylists, uiState.iptvStalkerPortals) }
                IptvSettings(
                    lists = lists,
                    statuses = uiState.iptvSourceStatuses,
                    accounts = uiState.iptvAccountInfo,
                    isLoading = uiState.isIptvLoading,
                    error = uiState.iptvError?.localizedText(),
                    progressText = uiState.iptvProgressText,
                    progressPercent = uiState.iptvProgressPercent,
                    focusedIndex = -1,
                    sortOrder = uiState.iptvSortOrder,
                    favoritesOnHome = uiState.iptvFavoritesOnHome,
                    onAdd = onAddIptvClick,
                    onOpenMenu = { onOpenSourceMenu(SourceMenuTarget.List(it.id)) },
                    onSortOrder = { openChoice(R.string.settings_iptv_channel_order) },
                    onFavoritesOnHome = viewModel::setIptvFavoritesOnHome,
                    onRefresh = { viewModel.refreshIptvAndAccountInfo() },
                    onMoreOptions = { onOpenSourceMenu(SourceMenuTarget.AllLists) },
                    hours24 = uiState.clockFormat != "12h",
                    onRemoveSelected = { section, ids ->
                        viewModel.askIptvDelete(if (section == IptvSourceSection.PORTALS) IptvDeleteRequest(portalIds = ids) else IptvDeleteRequest(playlistIds = ids))
                    },
                    onMoveBy = { list, steps -> viewModel.moveTvListBy(list, steps) },
                    pageScrollState = scrollState,
                )
            }
            "Home Server" -> {
                val checks by viewModel.homeServerChecks.collectAsStateWithLifecycle()
                HomeServerSettings(
                    connections = uiState.homeServerConnections,
                    checks = checks,
                    isWorking = uiState.isHomeServerConnecting,
                    focusedIndex = -1,
                    onAdd = onAddHomeServerClick,
                    onOpenMenu = { onOpenSourceMenu(SourceMenuTarget.Server(it.connectionId)) },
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
                    onBack = { onNavigate(MobilePages.parentOf(page)) },
                    showHeader = false
                )
            }
            "Usenet" -> {
                com.arflix.tv.ui.screens.settings.usenet.UsenetSettingsScreen(
                    onBack = { onNavigate(MobilePages.parentOf(page)) },
                    showHeader = false
                )
            }
        }
    }

}

@Composable
private fun MobilePrivacySubPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    MobileSettingsCategory(title = "") {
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

    MobileSettingsCategory(title = "") {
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
    MobileSettingsCategory(title = stringResource(R.string.settings_arvio_cloud)) {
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
    MobileSettingsCategory(title = stringResource(R.string.cloud_by_hand)) {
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
