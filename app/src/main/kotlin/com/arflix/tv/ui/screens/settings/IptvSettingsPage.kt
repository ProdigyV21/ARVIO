package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.MAX_IPTV_PLAYLISTS
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.ui.components.DragHandleReorderColumn
import com.arflix.tv.ui.components.IptvSourceType
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.DangerRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

internal fun orderedIptvGroups(
    playlistId: String,
    availableGroups: List<String>,
    groupOrder: List<String>
): List<String> {
    val available = availableGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val availableSet = available.toHashSet()
    val explicitOrder = groupOrder
        .map { com.arflix.tv.data.model.PlaylistGroupKey(it) }
        .filter { it.playlistId == playlistId }
        .map { it.groupName }
        .filter { it in availableSet }
    return (explicitOrder + available).distinct()
}

/**
 * Highest sub-focus action index of a content row in the IPTV settings grid.
 * Both M3U playlist rows and Stalker portal rows carry the same full chip row
 * (categories / toggle / edit / up / down / delete) → max action index 5. The
 * "add" rows (index 0 = add M3U, add Stalker portal) have no sub-focus chips.
 */
internal fun iptvRowMaxAction(): Int = 5

/**
 * Focus index of the first category row inside the IPTV categories screen.
 * Every source with categories carries the bulk-toggle "show all / hide all"
 * row at index 1, between Reset and the categories, so the categories start at
 * 2. Only a source without any categories has nothing to toggle and starts at
 * 1. Nothing about the bulk toggle is Stalker-specific - IptvRepository takes
 * any playlist id - so M3U and Xtream sources get the same row.
 */
internal fun firstIptvGroupIndex(orderedGroups: List<String>): Int =
    if (orderedGroups.isNotEmpty()) 2 else 1

/**
 * The same index once the tab bar sits above the list.
 *
 * A Stalker portal gets a row of three buttons - live TV, movies, series - at
 * focus index 0, which pushes everything below it down by one. Every other
 * source has no bar and keeps the indices it always had, which is what makes
 * this a pure addition for M3U and Xtream playlists.
 */
internal fun firstIptvGroupIndex(orderedGroups: List<String>, hasTabBar: Boolean): Int =
    firstIptvGroupIndex(orderedGroups) + if (hasTabBar) 1 else 0

/**
 * Focus index of the first row on the movies or series tab.
 *
 * Those two are shorter than the live TV list: the tab bar sits at 0 and the
 * bulk "hide all / show all" at 1, so the categories start at 2. There is no
 * reset row, because there is no order to reset - a catalog category is either
 * searched or it is not, and the sequence of the checkboxes changes nothing.
 */
internal fun firstStalkerCategoryIndex(categoryCount: Int): Int =
    if (categoryCount > 0) 2 else 1

/** The last focus index of the movies or series tab. */
internal fun lastStalkerCategoryIndex(categoryCount: Int): Int =
    if (categoryCount > 0) firstStalkerCategoryIndex(categoryCount) + categoryCount - 1 else 0

/**
 * The sub-focus column ("chip") the IPTV categories screen keeps when the focus
 * moves to another row.
 *
 * Moving up or down used to drop back to the first chip every time, which threw
 * the focus off the hold chip on the far right after every single step. Now the
 * column is carried along - but only onto rows that actually have that chip:
 * the Reset row and the bulk-toggle row have none, so there the column clamps
 * back to 0. [targetFocusIndex] is the row the focus is about to land on.
 */
internal fun keptIptvActionIndex(actionIndex: Int, targetFocusIndex: Int, firstGroupIndex: Int, groupCount: Int): Int =
    if (groupCount > 0 && targetFocusIndex - firstGroupIndex in 0 until groupCount) actionIndex else 0

/**
 * Focus index a held IPTV category group lands on after being moved one step,
 * or null when it cannot move any further.
 *
 * [focusedIndex] is the focus index of the row the group currently occupies and
 * [firstGroupIndex] the focus index of the very first category row (1 or 2,
 * see [firstIptvGroupIndex]). The edge case matters: at the top of the list
 * IptvRepository.moveGroupUp silently does nothing, so the focus must not move
 * either - otherwise focus and list drift apart and every further press pushes
 * the wrong group around.
 */
internal fun heldGroupMoveTarget(focusedIndex: Int, firstGroupIndex: Int, groupCount: Int, moveUp: Boolean): Int? {
    if (groupCount <= 0) return null
    val position = focusedIndex - firstGroupIndex
    if (position !in 0 until groupCount) return null
    return when {
        moveUp && position == 0 -> null
        moveUp -> focusedIndex - 1
        position == groupCount - 1 -> null
        else -> focusedIndex + 1
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun IptvSettings(
    playlists: List<com.arflix.tv.data.repository.IptvPlaylistEntry>,
    channelCount: Int,
    isLoading: Boolean,
    error: String?,
    statusMessage: String?,
    statusType: ToastType,
    progressText: String?,
    progressPercent: Int,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onFocusedIndexChanged: (Int) -> Unit = {},
    onConfigure: () -> Unit,
    onEditPlaylist: (Int) -> Unit,
    onTogglePlaylist: (Int) -> Unit,
    onMovePlaylistUp: (Int) -> Unit,
    onMovePlaylistDown: (Int) -> Unit,
    onDeletePlaylist: (Int) -> Unit,
    onDeleteSelectedPlaylists: (Set<String>) -> Unit,
    onDeleteSelectedPortals: (Set<String>) -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    onManageCategories: (String) -> Unit = {},
    sortOrder: String = "provider",
    onSortOrderChange: (String) -> Unit = {},
    stalkerPortals: List<StalkerPortalEntry> = emptyList(),
    onAddStalkerPortal: () -> Unit = {},
    onEditStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    onToggleStalkerPortal: (String) -> Unit = {},
    onMoveStalkerPortalUp: (String) -> Unit = {},
    onMoveStalkerPortalDown: (String) -> Unit = {},
    onRemoveStalkerPortal: (String) -> Unit = {},
    onManageStalkerCategories: (String) -> Unit = {},
    onRenameStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    accountInfo: Map<String, com.arflix.tv.data.repository.IptvAccountInfo> = emptyMap(),
    /** Channel count, last refresh and last problem per playlist or portal id. */
    sourceStatuses: Map<String, com.arflix.tv.data.repository.IptvSourceStatus> = emptyMap(),
    vodSearchEnabled: Boolean = true,
    onVodSearchToggle: (Boolean) -> Unit = {},
    epgVodActionsEnabled: Boolean = true,
    onEpgVodActionsToggle: (Boolean) -> Unit = {},
    fallbackChannelLogosEnabled: Boolean = false,
    onFallbackChannelLogosToggle: (Boolean) -> Unit = {},
    startLastChannelEnabled: Boolean = false,
    onStartLastChannelToggle: (Boolean) -> Unit = {},
    mergeSourceChannelsEnabled: Boolean = true,
    onMergeSourceChannelsToggle: (Boolean) -> Unit = {},
    favoritesOnHomeEnabled: Boolean = true,
    onFavoritesOnHomeToggle: (Boolean) -> Unit = {},
    // Touch only: a row dragged by its handle moves several places in one go.
    onMovePlaylistBy: (playlistId: String, steps: Int) -> Unit = { _, _ -> },
    onMoveStalkerPortalBy: (portalId: String, steps: Int) -> Unit = { _, _ -> },
    pageScrollState: ScrollState? = null,
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var selection by remember { mutableStateOf(IptvSourceSelection()) }
    val selectionMode = selection.isActive

    if (!isMobile) {
        LaunchedEffect(focusedIndex) {
            if (focusedIndex >= 0) {
                onFocusedIndexChanged(focusedIndex)
            }
        }
    }

    if (isMobile) {
        val heldAccent = resolveAccentColor(fallback = Pink)
        val currentPlaylists by rememberUpdatedState(playlists)
        val currentPortals by rememberUpdatedState(stalkerPortals)
        val playlistIds = playlists.map { it.id }.toSet()
        val portalIds = stalkerPortals.map { it.id }.toSet()
        LaunchedEffect(playlistIds, portalIds) {
            selection = selection.retain(playlistIds, portalIds)
        }
        // A tap on a playlist or portal opens its menu; these name the one whose menu is open.
        var menuPlaylistId by remember { mutableStateOf<String?>(null) }
        var menuPortalId by remember { mutableStateOf<String?>(null) }
        playlists.firstOrNull { it.id == menuPlaylistId }?.let { playlist ->
            MobileSourceMenuSheet(
                title = playlist.name,
                onDismiss = { menuPlaylistId = null },
                onCategories = { onManageCategories(playlist.id) },
                onEdit = { currentPlaylists.indexOfFirst { it.id == playlist.id }.takeIf { it >= 0 }?.let(onEditPlaylist) },
                onDelete = { onDeleteSelectedPlaylists(setOf(playlist.id)) }
            )
        }
        stalkerPortals.firstOrNull { it.id == menuPortalId }?.let { portal ->
            MobileSourceMenuSheet(
                title = portal.name,
                onDismiss = { menuPortalId = null },
                onCategories = { onManageStalkerCategories(portal.id) },
                onEdit = { currentPortals.firstOrNull { it.id == portal.id }?.let(onEditStalkerPortal) },
                onDelete = { onDeleteSelectedPortals(setOf(portal.id)) }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_n_selected, selection.ids.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selection.ids.isNotEmpty()) {
                        Box(modifier = Modifier.size(36.dp).clickable {
                            val selected = selection.retain(playlistIds, portalIds)
                            if (selected.ids.isNotEmpty()) {
                                if (selected.section == IptvSourceSection.PORTALS) {
                                    onDeleteSelectedPortals(selected.ids)
                                } else onDeleteSelectedPlaylists(selected.ids)
                            }
                            selection = IptvSourceSelection()
                        }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Box(modifier = Modifier.size(36.dp).clickable { selection = IptvSourceSelection() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_playlists)) {
                MobileSettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_playlist), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_add_tv_lists_hint) else stringResource(R.string.settings_create_another_tv), value = if (playlists.size >= MAX_IPTV_PLAYLISTS) stringResource(R.string.settings_badge_full_short) else "", isFocused = false, showDivider = true, onClick = onConfigure)
                DragHandleReorderColumn(
                    items = playlists,
                    key = { it.id },
                    onDrop = { playlist, from, to -> onMovePlaylistBy(playlist.id, to - from) },
                    heldBackground = BackgroundElevated,
                    heldAccent = heldAccent,
                    pageScrollState = pageScrollState,
                    enabled = !selectionMode && playlists.size > 1
                ) { playlist, shownIndex, _, handle, isHeld ->
                    // The callbacks below address playlists by their place in the stored list; while
                    // a dropped row waits for the stored order the shown place can differ from it.
                    val index = playlists.indexOf(playlist)
                    val isSelected = selection.contains(IptvSourceSection.PLAYLISTS, playlist.id)
                    val epgSourceCount = playlist.settingsEpgInput().lineSequence().count { it.isNotBlank() }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                .then(Modifier.combinedClickable(
                                    onClickLabel = stringResource(R.string.settings_source_menu_open),
                                    onLongClickLabel = stringResource(R.string.settings_source_menu_select),
                                    onClick = { if (selectionMode) selection = selection.toggle(IptvSourceSection.PLAYLISTS, playlist.id) else menuPlaylistId = playlist.id },
                                    onLongClick = { if (!selectionMode) selection = selection.toggle(IptvSourceSection.PLAYLISTS, playlist.id) }
                                ))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                Icon(imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            } else {
                                Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                MobileSourceRowTitle(name = playlist.name, showMenuHint = !selectionMode)
                                // Only the account state (days left, streams): the address is set in the editor.
                                val fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(playlist)
                                val epgSuffix = buildString { when { epgSourceCount > 1 -> append(" • $epgSourceCount EPGs"); epgSourceCount == 1 -> append(" • EPG") } }
                                if (accountInfo[playlist.id]?.sourceFingerprint == fingerprint) {
                                    IptvAccountSubtitle(info = accountInfo[playlist.id], fingerprint = fingerprint, fallback = "", suffix = epgSuffix, textColor = TextSecondary, stacked = true, modifier = Modifier.padding(top = 4.dp))
                                } else if (epgSuffix.isNotEmpty()) {
                                    Text(epgSuffix.removePrefix(" • "), style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                                }
                                IptvSourceStatusLine(sourceStatuses[playlist.id])
                            }
                            if (!selectionMode) {
                                MobileSourceRowDivider()
                                // Toggle chip
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (playlist.enabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).clickable { onTogglePlaylist(index) }.padding(3.dp), contentAlignment = if (playlist.enabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                                if (playlists.size > 1) MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                            }
                        }
                        if (shownIndex < playlists.size - 1 && !isHeld) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
            if (stalkerPortals.isNotEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_stalker_portals)) {
                    DragHandleReorderColumn(
                        items = stalkerPortals,
                        key = { it.id },
                        onDrop = { portal, from, to -> onMoveStalkerPortalBy(portal.id, to - from) },
                        heldBackground = BackgroundElevated,
                        heldAccent = heldAccent,
                        pageScrollState = pageScrollState,
                        enabled = !selectionMode && stalkerPortals.size > 1
                    ) { portal, shownIndex, _, handle, isHeld ->
                    val isSelected = selection.contains(IptvSourceSection.PORTALS, portal.id)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                .then(Modifier.combinedClickable(
                                    onClickLabel = stringResource(R.string.settings_source_menu_open),
                                    onLongClickLabel = stringResource(R.string.settings_source_menu_select),
                                    onClick = { if (selectionMode) selection = selection.toggle(IptvSourceSection.PORTALS, portal.id) else menuPortalId = portal.id },
                                    onLongClick = { if (!selectionMode) selection = selection.toggle(IptvSourceSection.PORTALS, portal.id) }
                                ))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                Icon(imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            } else {
                                Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                MobileSourceRowTitle(name = portal.name, showMenuHint = !selectionMode)
                                val fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(portal)
                                if (accountInfo[portal.id]?.sourceFingerprint == fingerprint) {
                                    IptvAccountSubtitle(info = accountInfo[portal.id], fingerprint = fingerprint, fallback = "", suffix = "", textColor = TextSecondary, stacked = true, modifier = Modifier.padding(top = 4.dp))
                                }
                                IptvSourceStatusLine(sourceStatuses[portal.id])
                            }
                            if (!selectionMode) {
                                MobileSourceRowDivider()
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (portal.enabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).clickable { onToggleStalkerPortal(portal.id) }.padding(3.dp), contentAlignment = if (portal.enabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                                if (stalkerPortals.size > 1) MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                            }
                        }
                        if (shownIndex < stalkerPortals.size - 1 && !isHeld) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }
        MobileSettingsCategory(title = stringResource(R.string.settings_section_options)) {
                val sortDisplayValue = when (sortOrder) {
                    "number" -> stringResource(R.string.settings_iptv_order_number)
                    "name" -> stringResource(R.string.settings_iptv_order_name)
                    else -> stringResource(R.string.settings_iptv_order_provider)
                }
                MobileSettingsRow(
                    icon = Icons.Default.List,
                    title = stringResource(R.string.settings_iptv_channel_order),
                    subtitle = stringResource(R.string.settings_iptv_channel_order_description),
                    value = sortDisplayValue,
                    isFocused = false,
                    onClick = {
                        val next = when (sortOrder) {
                            "provider" -> "number"
                            "number" -> "name"
                            else -> "provider"
                        }
                        onSortOrderChange(next)
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.settings_iptv_vod_search),
                    subtitle = stringResource(R.string.settings_iptv_vod_search_desc),
                    value = stringResource(if (vodSearchEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onVodSearchToggle(!vodSearchEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_epg_vod_actions),
                    subtitle = stringResource(R.string.settings_epg_vod_actions_desc),
                    value = stringResource(if (epgVodActionsEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onEpgVodActionsToggle(!epgVodActionsEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.Star,
                    title = stringResource(R.string.settings_iptv_favorites_home),
                    subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
                    value = stringResource(if (favoritesOnHomeEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    showDivider = false,
                    onClick = { onFavoritesOnHomeToggle(!favoritesOnHomeEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_iptv_fallback_logos),
                    subtitle = stringResource(R.string.settings_iptv_fallback_logos_desc),
                    value = stringResource(if (fallbackChannelLogosEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onFallbackChannelLogosToggle(!fallbackChannelLogosEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.PlayArrow,
                    title = stringResource(R.string.settings_iptv_start_last_channel),
                    subtitle = stringResource(R.string.settings_iptv_start_last_channel_desc),
                    value = stringResource(if (startLastChannelEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onStartLastChannelToggle(!startLastChannelEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_iptv_merge_sources),
                    subtitle = stringResource(R.string.settings_iptv_merge_sources_desc),
                    value = stringResource(if (mergeSourceChannelsEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onMergeSourceChannelsToggle(!mergeSourceChannelsEnabled) },
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
                val refreshSubtitle = when { isLoading -> stringResource(R.string.settings_refreshing_channels_epg); error != null -> error; playlists.none { it.epgUrl.isNotBlank() || it.epgUrls.orEmpty().isNotEmpty() } -> stringResource(R.string.settings_reload_playlists_now); else -> stringResource(R.string.settings_reload_playlist_epg_now) }
                MobileSettingsRow(icon = Icons.Default.Link, title = stringResource(R.string.refresh_iptv), subtitle = refreshSubtitle, value = if (isLoading) stringResource(R.string.loading_label) else "", isFocused = false, onClick = onRefresh)
                MobileSettingsRow(icon = Icons.Default.Delete, title = stringResource(R.string.delete_iptv), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_no_playlists_configured) else stringResource(R.string.settings_remove_playlists_epg), value = "", isFocused = false, showDivider = false, onClick = onDelete)
            }
            if (isLoading && !progressText.isNullOrBlank()) {
                Text(stringResource(R.string.settings_progress_format, progressText, progressPercent.coerceIn(0, 100)), style = ArflixTypography.caption, color = TextSecondary)
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) {
                    Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progressPercent.coerceIn(0, 100) / 100f).background(Pink, CircleShape))
                }
            }
        }
    } else {
        // TV UI
        Column {
            SettingsRow(icon = Icons.Default.LiveTv, title = stringResource(R.string.add_playlist), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_add_iptv_lists_hint) else stringResource(R.string.settings_create_another_iptv), value = if (playlists.size >= MAX_IPTV_PLAYLISTS) stringResource(R.string.settings_badge_full) else stringResource(R.string.settings_badge_add), isFocused = focusedIndex == 0, onClick = onConfigure, modifier = Modifier.settingsFocusSlot(0))
            Spacer(modifier = Modifier.height(6.dp))
            playlists.forEachIndexed { index, playlist ->
                val rowIndex = index + 1
                val epgSourceCount = playlist.settingsEpgInput().lineSequence().count { it.isNotBlank() }
                val focusRingColor = resolveAccentColor(fallback = Pink)
                Row(modifier = Modifier.settingsFocusSlot(rowIndex).fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (focusedIndex == rowIndex) 2.dp else 0.dp, color = if (focusedIndex == rowIndex) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onEditPlaylist(index) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(playlist.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (focusedIndex == rowIndex) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        IptvAccountSubtitle(info = accountInfo[playlist.id], fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(playlist), fallback = playlist.m3uUrl.take(56), suffix = buildString { when { epgSourceCount > 1 -> append(" • $epgSourceCount EPGs"); epgSourceCount == 1 -> append(" • EPG") } }, textColor = TextSecondary.copy(alpha = 0.72f))
                        IptvSourceStatusLine(sourceStatuses[playlist.id])
                    }
                    CatalogActionChip(
                        icon = Icons.Default.List,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 0,
                        onClick = { onManageCategories(playlist.id) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = if (playlist.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 1,
                        onClick = { onTogglePlaylist(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.Edit,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 2,
                        onClick = { onEditPlaylist(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.ArrowUpward,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 3,
                        onClick = { onMovePlaylistUp(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.ArrowDownward,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 4,
                        onClick = { onMovePlaylistDown(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.Delete,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 5,
                        isDestructive = true,
                        onClick = { onDeletePlaylist(index) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            // ── Stalker portals section ──
            if (stalkerPortals.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                stalkerPortals.forEachIndexed { index, portal ->
                    val rowIndex = playlists.size + 1 + index
                    val focusRingColor = resolveAccentColor(fallback = Pink)
                    Row(modifier = Modifier.settingsFocusSlot(rowIndex).fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (focusedIndex == rowIndex) 2.dp else 0.dp, color = if (focusedIndex == rowIndex) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onEditStalkerPortal(portal) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(portal.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (focusedIndex == rowIndex) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(4.dp))
                            IptvAccountSubtitle(info = accountInfo[portal.id], fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(portal), fallback = portal.portalUrl.take(56), suffix = "", textColor = TextSecondary.copy(alpha = 0.72f))
                            IptvSourceStatusLine(sourceStatuses[portal.id])
                        }
                        CatalogActionChip(
                            icon = Icons.Default.List,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 0,
                            onClick = { onManageStalkerCategories(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = if (portal.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 1,
                            onClick = { onToggleStalkerPortal(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.Edit,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 2,
                            onClick = { onEditStalkerPortal(portal) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.ArrowUpward,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 3,
                            onClick = { onMoveStalkerPortalUp(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.ArrowDownward,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 4,
                            onClick = { onMoveStalkerPortalDown(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.Delete,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 5,
                            isDestructive = true,
                            onClick = { onRemoveStalkerPortal(portal.id) }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            val trailingBase = playlists.size + stalkerPortals.size + 1
            SettingsRow(
                icon = Icons.Default.List,
                title = stringResource(R.string.settings_iptv_channel_order),
                subtitle = stringResource(R.string.settings_iptv_channel_order_description),
                value = when (sortOrder) {
                    "number" -> stringResource(R.string.settings_iptv_order_number)
                    "name" -> stringResource(R.string.settings_iptv_order_name)
                    else -> stringResource(R.string.settings_iptv_order_provider)
                },
                isFocused = focusedIndex == trailingBase,
                onClick = {
                    val next = when (sortOrder) {
                        "provider" -> "number"
                        "number" -> "name"
                        else -> "provider"
                    }
                    onSortOrderChange(next)
                },
                modifier = Modifier.settingsFocusSlot(trailingBase)
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_vod_search),
                subtitle = stringResource(R.string.settings_iptv_vod_search_desc),
                isEnabled = vodSearchEnabled,
                isFocused = focusedIndex == trailingBase + 1,
                onToggle = onVodSearchToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 1),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_epg_vod_actions),
                subtitle = stringResource(R.string.settings_epg_vod_actions_desc),
                isEnabled = epgVodActionsEnabled,
                isFocused = focusedIndex == trailingBase + 2,
                onToggle = onEpgVodActionsToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 2),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_favorites_home),
                subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
                isEnabled = favoritesOnHomeEnabled,
                isFocused = focusedIndex == trailingBase + 3,
                onToggle = onFavoritesOnHomeToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 3),
            )
            Spacer(modifier = Modifier.height(16.dp))
            val refreshSubtitle = when { isLoading -> stringResource(R.string.settings_refreshing_channels_epg); error != null -> error; playlists.none { it.epgUrl.isNotBlank() || it.epgUrls.orEmpty().isNotEmpty() } -> stringResource(R.string.settings_reload_playlists_now); else -> stringResource(R.string.settings_reload_playlist_epg_now) }
            SettingsRow(icon = Icons.Default.Link, title = stringResource(R.string.refresh_iptv), subtitle = refreshSubtitle, value = if (isLoading) stringResource(R.string.settings_badge_loading) else stringResource(R.string.settings_badge_refresh), isFocused = focusedIndex == trailingBase + 4, onClick = onRefresh, modifier = Modifier.settingsFocusSlot(trailingBase + 4))
            Spacer(modifier = Modifier.height(16.dp))
            val hasNoSources = playlists.isEmpty() && stalkerPortals.isEmpty()
            SettingsRow(icon = Icons.Default.Delete, title = stringResource(R.string.delete_iptv), subtitle = if (hasNoSources) stringResource(R.string.settings_no_playlists_configured) else stringResource(R.string.settings_remove_playlists_epg), value = if (hasNoSources) stringResource(R.string.settings_badge_empty) else stringResource(R.string.settings_badge_delete), isFocused = focusedIndex == trailingBase + 5, onClick = onDelete, modifier = Modifier.settingsFocusSlot(trailingBase + 5))
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_fallback_logos),
                subtitle = stringResource(R.string.settings_iptv_fallback_logos_desc),
                isEnabled = fallbackChannelLogosEnabled,
                isFocused = focusedIndex == trailingBase + 6,
                onToggle = onFallbackChannelLogosToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 6),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_start_last_channel),
                subtitle = stringResource(R.string.settings_iptv_start_last_channel_desc),
                isEnabled = startLastChannelEnabled,
                isFocused = focusedIndex == trailingBase + 7,
                onToggle = onStartLastChannelToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 7),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_merge_sources),
                subtitle = stringResource(R.string.settings_iptv_merge_sources_desc),
                isEnabled = mergeSourceChannelsEnabled,
                isFocused = focusedIndex == trailingBase + 8,
                onToggle = onMergeSourceChannelsToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 8),
            )
            if (isLoading && !progressText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.settings_progress_format, progressText, progressPercent.coerceIn(0, 100)), style = ArflixTypography.caption, color = TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) { Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progressPercent.coerceIn(0, 100) / 100f).background(Pink, CircleShape)) }
            }
            if (!statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                val statusColor = when (statusType) { ToastType.SUCCESS -> SuccessGreen; ToastType.ERROR -> Color(0xFFFF8A8A); ToastType.INFO -> TextSecondary }
                Box(modifier = Modifier.fillMaxWidth().background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) { Text(statusMessage, style = ArflixTypography.caption, color = statusColor) }
            }
        }
    }
}

internal data class ResolvedIptvSource(
    val sourceType: IptvSourceType,
    val url: String,
    val xtreamUser: String,
    val xtreamPass: String
)

internal fun IptvPlaylistEntry.settingsEpgInput(): String {
    return (epgUrls.orEmpty().ifEmpty { listOf(epgUrl) })
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString("\n")
}

internal fun splitSettingsEpgInput(raw: String): List<String> {
    return raw
        .split('\n', '\r', ',', ';', '|')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
}
