package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class PickerTab { Favorites, Group, Groups }

/** One row of the list: a channel, a game, or a group to open. */
private sealed class PickerRow(val key: String) {
    class Channel(val channel: EnrichedChannel) : PickerRow("c:${channel.id}")
    class Game(val tile: MultiviewTile) : PickerRow("g:${tile.key}")
    class Group(val group: MultiviewGroup) : PickerRow("f:${group.name}")
    data object Back : PickerRow("back")
}

/**
 * Picks the stream for a new or swapped tile. A search field sits on top. For Live TV channels
 * ([catalog]) three tabs sit under it: Favourites, the group open in the guide, and every group
 * (open one to see its channels). Search looks through every channel, so a playlist with tens of
 * thousands of channels is a few letters away. For games, search narrows the list of live games.
 */
@Composable
internal fun MultiviewPicker(
    title: String,
    emptyText: String,
    candidates: List<MultiviewTile>,
    catalog: MultiviewChannelCatalog?,
    present: Set<String>,
    onDismiss: () -> Unit,
    onPick: (MultiviewTile) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var openGroup by remember { mutableStateOf<String?>(null) }
    // Back inside an opened group goes back to the groups, not out of the picker.
    Dialog(onDismissRequest = { if (openGroup != null && query.isBlank()) openGroup = null else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val favorites by produceState<List<EnrichedChannel>?>(null, catalog) {
            value = catalog?.let { withContext(Dispatchers.Default) { multiviewFavoriteChannels(it.channels, it.favoriteIds) } }.orEmpty()
        }
        val groups by produceState<List<MultiviewGroup>>(emptyList(), catalog) {
            value = catalog?.let { withContext(Dispatchers.Default) { multiviewGroups(it.channels) } }.orEmpty()
        }
        val hasGroup = catalog?.groupChannels?.isNotEmpty() == true
        var tab by remember { mutableStateOf<PickerTab?>(null) }
        // Start where the channels most likely are: favourites, else the open group, else all groups.
        LaunchedEffect(favorites) {
            val favs = favorites ?: return@LaunchedEffect
            if (tab == null) tab = when {
                favs.isNotEmpty() -> PickerTab.Favorites
                hasGroup -> PickerTab.Group
                else -> PickerTab.Groups
            }
        }

        val rows by produceState<List<PickerRow>?>(null, query, tab, openGroup, favorites, groups, candidates, catalog) {
            val q = query.trim()
            val group = openGroup
            if (q.isNotEmpty()) delay(200) // let the user finish typing
            value = withContext(Dispatchers.Default) {
                when {
                    catalog == null && q.isEmpty() -> candidates.map { PickerRow.Game(it) }
                    catalog == null -> multiviewSearch(candidates, q) { "${it.title} ${it.channel.name}" }.map { PickerRow.Game(it) }
                    q.isNotEmpty() -> multiviewSearch(catalog.channels, q) { it.name }.map { PickerRow.Channel(it) }
                    tab == PickerTab.Favorites -> favorites.orEmpty().map { PickerRow.Channel(it) }
                    tab == PickerTab.Group -> catalog.groupChannels.take(MULTIVIEW_PICKER_LIMIT).map { PickerRow.Channel(it) }
                    tab == PickerTab.Groups && group != null ->
                        listOf(PickerRow.Back) + multiviewChannelsInGroup(catalog.channels, group).map { PickerRow.Channel(it) }
                    tab == PickerTab.Groups -> groups.map { PickerRow.Group(it) }
                    else -> emptyList()
                }.filter { row ->
                    when (row) {
                        is PickerRow.Channel -> "channel:${row.channel.id}" !in present
                        is PickerRow.Game -> row.tile.key !in present
                        else -> true
                    }
                }
            }
        }

        val firstRow = remember { FocusRequester() }
        val searchFocus = remember { FocusRequester() }
        // Focus lands on the list once it has rows, and on the search field when there is nothing to pick.
        var placedFocus by remember { mutableStateOf(false) }
        LaunchedEffect(rows) {
            val list = rows ?: return@LaunchedEffect
            if (placedFocus) return@LaunchedEffect
            placedFocus = true
            runCatching { if (list.isNotEmpty()) firstRow.requestFocus() else searchFocus.requestFocus() }
        }

        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp).clip(RoundedCornerShape(14.dp))
                .background(LiveColors.Panel).border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(14.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = LiveColors.Fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
                hint = stringResource(if (catalog != null) R.string.multiview_search_channels else R.string.multiview_search_games),
                modifier = Modifier.focusRequester(searchFocus),
            )
            if (catalog != null && query.isBlank()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val favCount = favorites?.size ?: 0
                    if (favCount > 0) item(key = "fav") {
                        PickerChip(stringResource(R.string.multiview_filter_favorites, favCount), tab == PickerTab.Favorites) {
                            tab = PickerTab.Favorites; openGroup = null
                        }
                    }
                    if (hasGroup) item(key = "group") {
                        PickerChip(stringResource(R.string.multiview_filter_group), tab == PickerTab.Group) {
                            tab = PickerTab.Group; openGroup = null
                        }
                    }
                    item(key = "groups") {
                        PickerChip(stringResource(R.string.multiview_filter_groups, groups.size), tab == PickerTab.Groups) {
                            tab = PickerTab.Groups; openGroup = null
                        }
                    }
                }
            }
            val list = rows
            when {
                list == null -> Box(Modifier.fillMaxWidth().height(120.dp))
                list.isEmpty() -> {
                    Text(
                        if (query.isNotBlank()) stringResource(R.string.multiview_no_results, query.trim()) else emptyText,
                        color = LiveColors.FgDim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp),
                    )
                    MultiviewMenuRow(stringResource(R.string.close), Icons.Default.Close, Modifier, onDismiss)
                }
                else -> LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(list, key = { _, row -> row.key }) { index, row ->
                        val mod = if (index == 0) Modifier.focusRequester(firstRow) else Modifier
                        when (row) {
                            is PickerRow.Channel -> PickerListRow(
                                title = row.channel.name,
                                subtitle = catalog?.nowTitle?.invoke(row.channel.id),
                                modifier = mod,
                                leading = { ChannelLogo(row.channel, size = 40.dp) },
                                onClick = { catalog?.let { onPick(it.tile(row.channel)) } },
                            )
                            is PickerRow.Game -> PickerListRow(
                                title = row.tile.title,
                                subtitle = row.tile.subtitle ?: row.tile.channel.name.takeIf { it != row.tile.title },
                                modifier = mod,
                                onClick = { onPick(row.tile) },
                            )
                            is PickerRow.Group -> PickerListRow(
                                title = row.group.name,
                                subtitle = stringResource(R.string.multiview_group_count, row.group.count),
                                modifier = mod,
                                leading = { Icon(Icons.Default.Folder, null, tint = LiveColors.FgDim, modifier = Modifier.size(22.dp)) },
                                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = LiveColors.FgDim) },
                                onClick = { openGroup = row.group.name; placedFocus = false },
                            )
                            PickerRow.Back -> PickerListRow(
                                title = openGroup.orEmpty(),
                                subtitle = stringResource(R.string.multiview_all_groups_back),
                                modifier = mod,
                                leading = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = LiveColors.FgDim, modifier = Modifier.size(22.dp)) },
                                onClick = { openGroup = null; placedFocus = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSearchField(query: String, onQueryChange: (String) -> Unit, hint: String, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val leaveField = leaveSearchField()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(LiveColors.PanelDeep)
            .border(if (focused) 2.dp else 1.dp, if (focused) LiveColors.FocusRing else LiveColors.Divider, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Search, null, tint = LiveColors.FgDim, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(hint, color = LiveColors.FgMute, fontSize = 14.sp, maxLines = 1)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = LiveColors.Fg, fontSize = 14.sp),
                cursorBrush = SolidColor(LiveColors.FocusRing),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { leaveField() }),
                modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }.upAndDownLeaveField(),
            )
        }
        if (query.isNotEmpty()) Icon(Icons.Default.Close, null, tint = LiveColors.FgDim,
            modifier = Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).clickable { onQueryChange("") })
    }
}

@Composable
private fun PickerChip(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> Color.White
        selected -> LiveColors.PanelRaised
        else -> Color.Transparent
    }
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(bg)
            .border(1.dp, if (selected || focused) Color.White else LiveColors.DividerStrong, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(label, color = if (focused) Color.Black else LiveColors.Fg, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun PickerListRow(
    title: String,
    subtitle: String?,
    modifier: Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, color = if (focused) Color.Black else LiveColors.Fg, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = if (focused) Color(0xFF3A3A3A) else LiveColors.FgDim,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}
