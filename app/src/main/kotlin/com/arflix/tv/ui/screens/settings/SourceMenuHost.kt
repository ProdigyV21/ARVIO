package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.isBulkDeletablePack
import com.arflix.tv.data.model.isRemovable
import com.arflix.tv.data.model.needsConfiguration
import com.arflix.tv.data.model.settingsPageUrl
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.ui.components.CardLayoutMode
import com.arflix.tv.ui.components.rememberCatalogueRowLayoutModes
import com.arflix.tv.ui.components.toggleCatalogueRowLayoutMode
import com.arflix.tv.ui.screens.tv.live.ignoreHeldOk
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.launch

/** What a menu is open for. */
internal sealed interface SourceMenuTarget {
    data class List(val id: String) : SourceMenuTarget
    data object AllLists : SourceMenuTarget
    data class Server(val id: String) : SourceMenuTarget
    data class AddOn(val id: String) : SourceMenuTarget
    data class Catalog(val id: String) : SourceMenuTarget
}

/** Something the person asked to remove, waiting for a yes. */
internal data class SourceRemoval(val title: String, val about: String, val onConfirm: () -> Unit)

/** What the menus lead to on the page behind them. */
internal class SourceMenuLinks(
    val openListForm: (String) -> Unit,
    val openGroups: (String) -> Unit,
    val openServerForm: (HomeServerConnection) -> Unit,
    val renameServer: (HomeServerConnection) -> Unit,
    val setUpAddon: (Addon) -> Unit,
    /** The catalog and the name it has on screen. */
    val editCatalog: (CatalogConfig, String) -> Unit,
    /** A whole pack goes at once, which has its own question. */
    val removePack: (CatalogConfig) -> Unit,
    /** Picks the row up, so the arrows move it. */
    val move: (SourceMenuTarget) -> Unit,
    val ask: (SourceRemoval) -> Unit,
)

/** The menu for [target]. It follows the saved settings, and closes when its source is gone. */
@Composable
internal fun SourceMenuHost(target: SourceMenuTarget, viewModel: SettingsViewModel, links: SourceMenuLinks, onDismiss: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val menu = when (target) {
        is SourceMenuTarget.List -> listMenuFor(target, viewModel, links, touch)
        SourceMenuTarget.AllLists -> allListsMenu(viewModel)
        is SourceMenuTarget.Server -> serverMenuFor(target, viewModel, links)
        is SourceMenuTarget.AddOn -> addonMenuFor(target, viewModel, links)
        is SourceMenuTarget.Catalog -> catalogMenuFor(target, viewModel, links, touch)
    }
    if (menu == null) {
        LaunchedEffect(target) { onDismiss() }
        return
    }
    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !touch),
    ) {
        SourceMenuPanel(menu, touch, stringResource(R.string.back), onDismiss)
    }
}

@Composable
private fun listMenuFor(target: SourceMenuTarget.List, viewModel: SettingsViewModel, links: SourceMenuLinks, touch: Boolean): SourceMenu? {
    val ui by viewModel.uiState.collectAsState()
    val lists = tvLists(ui.iptvPlaylists, ui.iptvStalkerPortals)
    val list = lists.firstOrNull { it.id == target.id } ?: return null
    val groups by produceState<Pair<Int, Int>?>(null, list.id, ui.iptvHiddenGroups, ui.isIptvLoading) {
        value = viewModel.tvListGroupCount(list.id)
    }
    val hasCatalog by produceState(false, list.id, list.fingerprint) { value = viewModel.tvListHasCatalog(list.id) }
    val account = ui.iptvAccountInfo[list.id]
    val movable = !touch && lists.count { it.section == list.section } > 1
    return tvListMenu(
        list = list,
        state = tvListState(list, ui.iptvSourceStatuses[list.id], account, ui.isIptvLoading, hours24 = ui.clockFormat != "12h"),
        detail = tvListDetail(list, account),
        groups = groups,
        actions = TvListActions(
            show = { viewModel.setTvListShown(list.id, it) },
            films = if (hasCatalog) ({ viewModel.setTvListCatalog(list.id, it) }) else null,
            groups = { links.openGroups(list.id) },
            refresh = { viewModel.refreshTvList(list.id) },
            login = { links.openListForm(list.id) },
            move = if (movable) ({ links.move(target) }) else null,
            remove = {
                viewModel.askIptvDelete(
                    if (list.section == IptvSourceSection.PORTALS) IptvDeleteRequest(portalIds = setOf(list.id))
                    else IptvDeleteRequest(playlistIds = setOf(list.id))
                )
            },
        ),
    )
}

/** What counts for every TV list and is seldom changed. */
@Composable
private fun allListsMenu(viewModel: SettingsViewModel): SourceMenu {
    val ui by viewModel.uiState.collectAsState()
    @Composable
    fun option(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, about: Int, on: Boolean, set: (Boolean) -> Unit) =
        SourceAction(icon, stringResource(title), about = stringResource(about), checked = on) { set(!on) }
    return SourceMenu(
        title = stringResource(R.string.tv_more_options),
        groups = listOf(
            listOf(
                option(Icons.Default.Search, R.string.settings_iptv_vod_search, R.string.settings_iptv_vod_search_desc, ui.vodSearchEnabled, viewModel::setVodSearchEnabled),
                option(Icons.Default.Movie, R.string.settings_epg_vod_actions, R.string.settings_epg_vod_actions_desc, ui.epgVodActionsEnabled, viewModel::setEpgVodActionsEnabled),
                option(Icons.Default.PlayArrow, R.string.settings_iptv_start_last_channel, R.string.settings_iptv_start_last_channel_desc, ui.iptvStartLastChannel, viewModel::setIptvStartLastChannel),
                option(Icons.Default.Image, R.string.settings_iptv_fallback_logos, R.string.settings_iptv_fallback_logos_desc, ui.fallbackChannelLogosEnabled, viewModel::setFallbackChannelLogosEnabled),
                option(Icons.Default.CallMerge, R.string.settings_iptv_merge_sources, R.string.settings_iptv_merge_sources_desc, ui.iptvMergeSourceChannels, viewModel::setIptvMergeSourceChannels),
            ),
            listOfNotNull(
                SourceAction(Icons.Default.Delete, stringResource(R.string.tv_remove_all_lists), danger = true) { viewModel.askIptvDelete(IptvDeleteRequest(everything = true)) }
                    .takeIf { ui.iptvPlaylists.isNotEmpty() || ui.iptvStalkerPortals.isNotEmpty() },
            ),
        ),
    )
}

@Composable
private fun serverMenuFor(target: SourceMenuTarget.Server, viewModel: SettingsViewModel, links: SourceMenuLinks): SourceMenu? {
    val ui by viewModel.uiState.collectAsState()
    val checks by viewModel.homeServerChecks.collectAsState()
    val connection = ui.homeServerConnections.firstOrNull { it.connectionId == target.id } ?: return null
    val title = stringResource(R.string.source_remove_title, connection.title)
    val about = stringResource(R.string.server_remove_about)
    return serverMenu(
        name = connection.title,
        state = serverState(connection, checks[connection.connectionId], ui.isHomeServerConnecting),
        detail = serverDetail(connection),
        onCheck = viewModel::testHomeServerConnection,
        onSignIn = { links.openServerForm(connection) },
        onRename = { links.renameServer(connection) },
        onRemove = { links.ask(SourceRemoval(title, about) { viewModel.disconnectHomeServer(connection.connectionId) }) },
    )
}

@Composable
private fun addonMenuFor(target: SourceMenuTarget.AddOn, viewModel: SettingsViewModel, links: SourceMenuLinks): SourceMenu? {
    val ui by viewModel.uiState.collectAsState()
    val addon = ui.addons.firstOrNull { it.id == target.id } ?: return null
    val title = stringResource(R.string.source_remove_title, addon.name)
    val about = stringResource(R.string.addon_remove_about)
    return addonMenu(
        name = addon.name,
        state = addonState(addon),
        detail = addon.description,
        enabled = addon.isEnabled,
        needsSetUp = addon.needsConfiguration && !addon.isEnabled,
        onUse = { viewModel.toggleAddon(addon.id) },
        onSetUp = addon.settingsPageUrl?.let { { links.setUpAddon(addon) } },
        onRemove = if (addon.isRemovable) ({ links.ask(SourceRemoval(title, about) { viewModel.removeAddon(addon.id) }) }) else null,
    )
}

/** In one line: used, not used, or first to be set up. */
@Composable
internal fun addonState(addon: Addon): SourceState = when {
    addon.isEnabled -> SourceState(SourceTone.GOOD, addon.description.ifBlank { stringResource(R.string.settings_enabled) })
    addon.needsConfiguration -> SourceState(SourceTone.ATTENTION, stringResource(R.string.settings_addon_setup_required))
    else -> SourceState(SourceTone.OFF, stringResource(R.string.source_state_off))
}

@Composable
private fun catalogMenuFor(target: SourceMenuTarget.Catalog, viewModel: SettingsViewModel, links: SourceMenuLinks, touch: Boolean): SourceMenu? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by viewModel.uiState.collectAsState()
    val catalog = ui.catalogs.firstOrNull { it.id == target.id } ?: return null
    val rowKey = catalogueLayoutRowKey(catalog)
    val shapes = rememberCatalogueRowLayoutModes(listOf(rowKey))
    val name = localizedCatalogTitle(catalog)
    val title = stringResource(R.string.source_remove_title, name)
    val about = stringResource(R.string.catalog_remove_about)
    val fixedShape = catalog.kind == CatalogKind.COLLECTION_RAIL
    return catalogMenu(
        name = name,
        detail = catalogSubtitle(catalog),
        wide = if (fixedShape) null else (shapes[rowKey] ?: CardLayoutMode.LANDSCAPE) == CardLayoutMode.LANDSCAPE,
        editsVideos = catalog.sourceType == CatalogSourceType.YOUTUBE,
        onEdit = { links.editCatalog(catalog, name) },
        onShape = { scope.launch { toggleCatalogueRowLayoutMode(context, rowKey) } },
        onMove = if (!touch && ui.catalogs.size > 1) ({ links.move(target) }) else null,
        onUnpack = if (catalog.packId != null && catalog.isBulkDeletablePack) ({ viewModel.unpackCatalog(catalog.id) }) else null,
        onRemove = {
            if (catalog.isBulkDeletablePack) links.removePack(catalog)
            else links.ask(SourceRemoval(title, about) { viewModel.removeCatalog(catalog.id) })
        },
    )
}

/** Asks before something is removed; what was typed for it is gone afterwards. */
@Composable
internal fun SourceRemovalDialog(removal: SourceRemoval, onDismiss: () -> Unit) {
    MotionDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The press that opened this must not answer it.
        Box(Modifier.fillMaxSize().ignoreHeldOk()) {
            AccountDisconnectConfirmDialog(
                title = removal.title,
                description = removal.about,
                confirmLabel = stringResource(R.string.settings_remove),
                onConfirm = {
                    onDismiss()
                    removal.onConfirm()
                },
                onDismiss = onDismiss,
            )
        }
    }
}
