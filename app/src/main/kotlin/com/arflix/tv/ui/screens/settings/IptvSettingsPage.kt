package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.ui.components.DragHandleReorderColumn
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.DangerRed
import com.arflix.tv.ui.theme.Pink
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

/** Where each row of the TV lists page stands, for the remote. */
internal data class TvListRows(val lists: Int) {
    val add: Int = 0
    val channelOrder: Int = lists + 1
    val favoritesOnHome: Int = lists + 2
    val refresh: Int = lists + 3
    val moreOptions: Int = lists + 4
    val last: Int = moreOptions

    /** Which list is on row [index], if one is. */
    fun listAt(index: Int): Int? = (index - 1).takeIf { it in 0 until lists }
    fun rowOf(list: Int): Int = list + 1
}

/** The TV lists of this profile, and what counts for all of them. */
@Composable
internal fun IptvSettings(
    lists: List<TvList>,
    /** Channel count, last refresh and last problem per list. */
    statuses: Map<String, com.arflix.tv.data.repository.IptvSourceStatus>,
    accounts: Map<String, com.arflix.tv.data.repository.IptvAccountInfo>,
    isLoading: Boolean,
    error: String?,
    progressText: String?,
    progressPercent: Int,
    focusedIndex: Int,
    sortOrder: String,
    favoritesOnHome: Boolean,
    onAdd: () -> Unit,
    onOpenMenu: (TvList) -> Unit,
    onSortOrder: () -> Unit,
    onFavoritesOnHome: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onMoreOptions: () -> Unit,
    hours24: Boolean = true,
    /** The list that is carried along with the remote. */
    heldId: String? = null,
    // Touch only: several lists picked at once, and a row dragged by its handle.
    onRemoveSelected: (IptvSourceSection, Set<String>) -> Unit = { _, _ -> },
    onMoveBy: (TvList, Int) -> Unit = { _, _ -> },
    pageScrollState: ScrollState? = null,
) {
    val order = stringResource(
        when (sortOrder) {
            "number" -> R.string.settings_iptv_order_number
            "name" -> R.string.settings_iptv_order_name
            else -> R.string.settings_iptv_order_provider
        }
    )
    val refreshAbout = when {
        isLoading && !progressText.isNullOrBlank() -> stringResource(R.string.settings_progress_format, progressText, progressPercent.coerceIn(0, 100))
        isLoading -> stringResource(R.string.settings_refreshing_channels_epg)
        error != null -> error
        else -> stringResource(R.string.tv_refresh_all_about)
    }
    if (LocalDeviceType.current.isTouchDevice()) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            MobileTvLists(lists, statuses, accounts, isLoading, hours24, onAdd, onOpenMenu, onRemoveSelected, onMoveBy, pageScrollState)
            MobileSettingsCategory(title = stringResource(R.string.tv_all_lists)) {
                MobileSettingsRow(
                    icon = Icons.Default.List, title = stringResource(R.string.settings_iptv_channel_order),
                    subtitle = stringResource(R.string.settings_iptv_channel_order_description),
                    value = order, isFocused = false, onClick = onSortOrder,
                )
                MobileSettingsRow(
                    icon = Icons.Default.Star, title = stringResource(R.string.settings_iptv_favorites_home),
                    subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
                    value = stringResource(if (favoritesOnHome) R.string.on else R.string.off), toggleChecked = favoritesOnHome,
                    isFocused = false, onClick = { onFavoritesOnHome(!favoritesOnHome) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.Refresh, title = stringResource(R.string.tv_refresh_all), subtitle = refreshAbout,
                    value = null, enabled = lists.isNotEmpty() && !isLoading, isFocused = false, onClick = onRefresh,
                )
                MobileSettingsRow(
                    icon = Icons.Default.Tune, title = stringResource(R.string.tv_more_options),
                    subtitle = stringResource(R.string.tv_more_options_about),
                    value = "", isFocused = false, showDivider = false, onClick = onMoreOptions,
                )
            }
        }
        return
    }
    val rows = TvListRows(lists.size)
    Column {
        SettingsRow(
            icon = Icons.Default.Add, title = stringResource(R.string.tv_list_add), subtitle = stringResource(R.string.tv_list_add_about),
            value = "", isFocused = focusedIndex == rows.add, onClick = onAdd, modifier = Modifier.settingsFocusSlot(rows.add),
        )
        lists.forEachIndexed { index, list ->
            Spacer(Modifier.height(10.dp))
            SourceRow(
                name = list.name,
                state = tvListState(list, statuses[list.id], accounts[list.id], isLoading, hours24 = hours24),
                focused = focusedIndex == rows.rowOf(index),
                held = list.id == heldId,
                onClick = { onOpenMenu(list) },
                modifier = Modifier.settingsFocusSlot(rows.rowOf(index)),
                icon = { SourceIcon(Icons.Default.LiveTv) },
            )
        }
        Text(
            stringResource(R.string.tv_all_lists),
            style = ArflixTypography.caption.copy(fontSize = 13.sp, letterSpacing = 0.sp), color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp),
        )
        SettingsRow(
            icon = Icons.Default.List, title = stringResource(R.string.settings_iptv_channel_order),
            subtitle = stringResource(R.string.settings_iptv_channel_order_description), value = order,
            isFocused = focusedIndex == rows.channelOrder, onClick = onSortOrder, modifier = Modifier.settingsFocusSlot(rows.channelOrder),
        )
        Spacer(Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.settings_iptv_favorites_home), subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
            isEnabled = favoritesOnHome, isFocused = focusedIndex == rows.favoritesOnHome, onToggle = onFavoritesOnHome,
            modifier = Modifier.settingsFocusSlot(rows.favoritesOnHome),
        )
        Spacer(Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Refresh, title = stringResource(R.string.tv_refresh_all), subtitle = refreshAbout, value = null,
            isFocused = focusedIndex == rows.refresh, onClick = onRefresh, modifier = Modifier.settingsFocusSlot(rows.refresh),
        )
        Spacer(Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Tune, title = stringResource(R.string.tv_more_options), subtitle = stringResource(R.string.tv_more_options_about),
            value = "", isFocused = focusedIndex == rows.moreOptions, onClick = onMoreOptions, modifier = Modifier.settingsFocusSlot(rows.moreOptions),
        )
    }
}

/** On a phone a tap opens the page of a list, holding it picks several to remove at once. */
@Composable
private fun MobileTvLists(
    lists: List<TvList>,
    statuses: Map<String, com.arflix.tv.data.repository.IptvSourceStatus>,
    accounts: Map<String, com.arflix.tv.data.repository.IptvAccountInfo>,
    isLoading: Boolean,
    hours24: Boolean,
    onAdd: () -> Unit,
    onOpenMenu: (TvList) -> Unit,
    onRemoveSelected: (IptvSourceSection, Set<String>) -> Unit,
    onMoveBy: (TvList, Int) -> Unit,
    pageScrollState: ScrollState?,
) {
    var selection by remember { mutableStateOf(IptvSourceSelection()) }
    val playlistIds = lists.filter { it.section == IptvSourceSection.PLAYLISTS }.map { it.id }.toSet()
    val portalIds = lists.filter { it.section == IptvSourceSection.PORTALS }.map { it.id }.toSet()
    LaunchedEffect(playlistIds, portalIds) { selection = selection.retain(playlistIds, portalIds) }
    val accent = resolveAccentColor(fallback = Pink)
    if (selection.isActive) {
        SelectionBar(
            count = selection.ids.size,
            onRemove = {
                val selected = selection.retain(playlistIds, portalIds)
                if (selected.ids.isNotEmpty()) onRemoveSelected(selected.section, selected.ids)
                selection = IptvSourceSelection()
            },
            onCancel = { selection = IptvSourceSelection() },
        )
    }
    MobileSettingsCategory(title = stringResource(R.string.tv_lists)) {
        MobileSettingsRow(
            icon = Icons.Default.Add, title = stringResource(R.string.tv_list_add), subtitle = stringResource(R.string.tv_list_add_about),
            value = "", isFocused = false, showDivider = lists.isNotEmpty(), onClick = onAdd,
        )
        // Playlists and portals are saved apart, so each is dragged among its own kind.
        lists.groupBy { it.section }.forEach { (section, group) ->
            DragHandleReorderColumn(
                items = group,
                key = { it.id },
                onDrop = { list, from, to -> onMoveBy(list, to - from) },
                heldBackground = BackgroundElevated,
                heldAccent = accent,
                pageScrollState = pageScrollState,
                enabled = !selection.isActive && group.size > 1,
            ) { list, _, _, handle, isHeld ->
                Column {
                    MobileSourceRow(
                        name = list.name,
                        state = tvListState(list, statuses[list.id], accounts[list.id], isLoading, hours24 = hours24),
                        selected = if (selection.isActive) selection.contains(section, list.id) else null,
                        onClick = { if (selection.isActive) selection = selection.toggle(section, list.id) else onOpenMenu(list) },
                        onLongClick = { if (!selection.isActive) selection = selection.toggle(section, list.id) },
                        icon = { SourceIcon(Icons.Default.LiveTv) },
                        end = if (group.size > 1) ({ MobileReorderHandle(handle = handle, isHeld = isHeld, accent = accent) }) else null,
                    )
                    if (list != lists.last() && !isHeld) MobileSourceDivider()
                }
            }
        }
    }
}

/** How many are picked on a phone, with the button that removes them. */
@Composable
internal fun SelectionBar(count: Int, onRemove: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_n_selected, count), style = ArflixTypography.sectionTitle, color = TextPrimary)
        Spacer(Modifier.weight(1f))
        if (count > 0) {
            Box(Modifier.size(40.dp).background(DangerRed, RoundedCornerShape(10.dp)).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.size(40.dp).background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp)).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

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
