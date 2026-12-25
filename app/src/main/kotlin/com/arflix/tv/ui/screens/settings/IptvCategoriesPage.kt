package com.arflix.tv.ui.screens.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.dragReorderItem
import com.arflix.tv.ui.components.rememberDragReorderState
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun IptvCategoriesSettings(
    playlistId: String,
    availableGroups: List<String>,
    hiddenGroups: List<String>,
    groupOrder: List<String>,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onToggleHidden: (String) -> Unit,
    onReset: () -> Unit,
    onBulkToggle: (visible: Boolean) -> Unit = {},
    // The three-button bar and everything behind it. Off for M3U and Xtream
    // sources, which have no catalog categories to pick - their page is the
    // live TV list alone, exactly as before.
    showCategoryTabs: Boolean = false,
    selectedTab: StalkerCategoryTab = StalkerCategoryTab.LIVE,
    onSelectTab: (StalkerCategoryTab) -> Unit = {},
    catalogCategories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory> = emptyList(),
    hiddenCatalogCategories: List<String> = emptyList(),
    isCatalogLoading: Boolean = false,
    // False until this portal's names have been stored by a channel load. An
    // empty list then means "not fetched yet", not "this portal has none".
    isCatalogLoaded: Boolean = false,
    onToggleCatalogCategory: (String) -> Unit = {},
    onBulkToggleCatalogCategories: (visible: Boolean) -> Unit = {},
    // Hold-and-move is a D-pad affair: the phone route renders rows without
    // chips at all, so both of these stay at their defaults there.
    heldGroup: String? = null,
    onToggleHold: (String) -> Unit = {},
    // The phone route moves a group by name while the finger is still down. The
    // TV route never calls these: there, the D-pad does the moving.
    onMoveUp: (String) -> Unit = {},
    onMoveDown: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val heldAccent = resolveAccentColor(fallback = Pink)
    val orderedGroups = remember(groupOrder, availableGroups, playlistId) {
        orderedIptvGroups(
            playlistId = playlistId,
            availableGroups = availableGroups,
            groupOrder = groupOrder
        )
    }
    val categoryListState = rememberLazyListState()
    // The tab bar takes focus index 0 when it is there; the bulk toggle
    // occupies the index after Reset whenever there are categories, so the
    // first category row sits two below Reset. The same functions the D-pad
    // handling uses, so the two can never drift apart.
    val tabOffset = if (showCategoryTabs) 1 else 0
    val firstGroupIndex = firstIptvGroupIndex(orderedGroups, showCategoryTabs)

    // Bulk button reflects the current state: when every category is hidden
    // it offers "Show all", otherwise "Hide all".
    val allCategoriesHidden = remember(orderedGroups, hiddenGroups, playlistId) {
        if (orderedGroups.isEmpty()) false
        else orderedGroups.all { com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) in hiddenGroups }
    }

    LaunchedEffect(isMobile, focusedIndex, orderedGroups.size, heldGroup, firstGroupIndex) {
        if (!isMobile && focusedIndex >= firstGroupIndex && orderedGroups.isNotEmpty()) {
            val row = (focusedIndex - firstGroupIndex).coerceIn(0, orderedGroups.lastIndex)
            val info = categoryListState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == row }
            if (item != null) {
                // Only held/reordered groups need centering. Normal navigation
                // reveals overflow without moving rows that are already visible.
                val delta = settingsCategoryScrollDelta(
                    item.offset, item.size,
                    info.viewportStartOffset, info.viewportEndOffset,
                    center = heldGroup != null
                )
                if (delta != 0f) {
                    categoryListState.animateScrollBy(delta, tween(100, easing = FastOutSlowInEasing))
                }
            } else {
                val offset = if (heldGroup != null) centeredScrollOffset(
                    viewportSize = info.viewportEndOffset - info.viewportStartOffset,
                    itemSize = info.visibleItemsInfo.firstOrNull()?.size ?: 0
                ) else 0
                categoryListState.animateScrollToItem(row, offset)
            }
        }
    }

    Column(modifier = modifier) {
        if (!isMobile) {
            Text(
                text = stringResource(R.string.settings_iptv_categories),
                style = ArflixTypography.sectionTitle,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        if (showCategoryTabs) {
            StalkerCategoryTabBar(
                selectedTab = selectedTab,
                cursorTab = StalkerCategoryTab.entries.getOrNull(focusedActionIndex) ?: selectedTab,
                isFocused = focusedIndex == 0,
                onSelectTab = onSelectTab
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (selectedTab != StalkerCategoryTab.LIVE) {
            StalkerCatalogCategoryList(
                portalId = playlistId,
                categories = catalogCategories,
                hiddenCategories = hiddenCatalogCategories,
                isLoading = isCatalogLoading,
                isLoaded = isCatalogLoaded,
                focusedIndex = focusedIndex,
                onToggleCategory = onToggleCatalogCategory,
                onBulkToggle = onBulkToggleCatalogCategories,
                // Exactly what the live TV list below does: the phone page
                // fills the height it was given, the TV page sits in a column
                // that scrolls as a whole and must not ask for a weight there.
                modifier = if (isMobile) Modifier.weight(1f) else Modifier
            )
            return@Column
        }

        if (isMobile) {
            // The TV row squeezes its title, its description and its badge into one line and
            // relies on a focus frame to be readable; on a phone that came out overlapping.
            MobileSettingsRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.settings_reset_order),
                subtitle = stringResource(R.string.settings_reset_order_desc),
                // No badge on the phone: the row is the button, and the badge took away so much
                // width that the title was cut off mid-word.
                value = "",
                onClick = onReset,
                showDivider = false
            )
        } else {
            SettingsRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.settings_reset_order),
                subtitle = stringResource(R.string.settings_reset_order_desc),
                value = stringResource(R.string.settings_badge_reset),
                isFocused = focusedIndex == tabOffset,
                onClick = onReset,
                modifier = Modifier.settingsFocusSlot(tabOffset)
            )
        }

        if (orderedGroups.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            val bulkTitle = if (allCategoriesHidden) stringResource(R.string.settings_iptv_show_all) else stringResource(R.string.settings_iptv_hide_all)
            val bulkSubtitle = if (allCategoriesHidden) stringResource(R.string.settings_iptv_show_all_desc) else stringResource(R.string.settings_iptv_hide_all_desc)
            val bulkIcon = if (allCategoriesHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff
            if (isMobile) {
                MobileSettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = "",
                    onClick = { onBulkToggle(allCategoriesHidden) },
                    showDivider = true
                )
            } else {
                SettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = stringResource(R.string.settings_badge_reset),
                    isFocused = focusedIndex == tabOffset + 1,
                    onClick = { onBulkToggle(allCategoriesHidden) },
                    modifier = Modifier.settingsFocusSlot(tabOffset + 1)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isMobile) {
            if (orderedGroups.isEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_categories)) {
                    Text(
                        text = stringResource(R.string.settings_no_categories_available),
                        style = ArflixTypography.body,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                MobileIptvCategoryReorderList(
                    playlistId = playlistId,
                    orderedGroups = orderedGroups,
                    hiddenGroups = hiddenGroups,
                    onToggleHidden = onToggleHidden,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            if (orderedGroups.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_no_categories_available),
                    style = ArflixTypography.body,
                    color = TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(
                    state = categoryListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(
                        items = orderedGroups,
                        key = { _, group -> com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group) },
                        contentType = { _, _ -> "SettingsScreen.items" },
                    ) { index, group ->
                        val rowFocusIndex = index + firstGroupIndex
                        val isRowFocused = focusedIndex == rowFocusIndex
                        val isRowHeld = heldGroup != null && group == heldGroup
                        val groupKey = com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group)
                        val isHidden = hiddenGroups.contains(groupKey)

                        Row(
                            modifier = Modifier
                                .settingsFocusSlot(rowFocusIndex)
                                .fillMaxWidth()
                                .background(
                                    when {
                                        isRowHeld -> heldAccent.copy(alpha = 0.20f)
                                        isRowFocused -> Color.White.copy(alpha = 0.08f)
                                        else -> Color.Transparent
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .then(
                                    if (isRowHeld) Modifier.border(2.dp, heldAccent, RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .clickable { onToggleHidden(group) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isRowHeld) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = stringResource(R.string.settings_cd_drag_reorder),
                                    tint = heldAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group,
                                    style = ArflixTypography.body,
                                    color = if (isRowFocused) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (isHidden) stringResource(R.string.settings_hidden) else stringResource(R.string.settings_visible),
                                    style = ArflixTypography.caption,
                                    color = TextSecondary.copy(alpha = 0.7f)
                                )
                            }

                            CatalogActionChip(
                                icon = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                                isFocused = isRowFocused && focusedActionIndex == 0,
                                onClick = { onToggleHidden(group) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            // One chip, not an up and a down arrow: it takes hold of
                            // the group, and the D-pad does the moving from there.
                            // Two direction buttons next to a hold-and-move gesture
                            // say the same thing twice.
                            CatalogActionChip(
                                icon = Icons.Default.SwapVert,
                                isFocused = isRowFocused && focusedActionIndex == 1,
                                onClick = { onToggleHold(group) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The three-button bar above the categories list: live TV, movies, series.
 *
 * Only a Stalker portal gets it, because only a Stalker portal has a movie and
 * a series catalog to narrow. [selectedTab] is the list currently on screen;
 * [cursorTab] is where the D-pad sits, which is the same thing while the bar
 * has focus and stays put when the focus walks down into the list.
 */
@Composable
private fun StalkerCategoryTabBar(
    selectedTab: StalkerCategoryTab,
    cursorTab: StalkerCategoryTab,
    isFocused: Boolean,
    onSelectTab: (StalkerCategoryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = resolveAccentColor(fallback = Pink)
    Row(
        modifier = modifier
            .settingsFocusSlot(0)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StalkerCategoryTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val hasCursor = isFocused && tab == cursorTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        when {
                            isSelected -> accent.copy(alpha = 0.28f)
                            else -> Color.White.copy(alpha = 0.06f)
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .then(
                        if (hasCursor) Modifier.border(2.dp, accent, RoundedCornerShape(12.dp))
                        else Modifier
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(
                        when (tab) {
                            StalkerCategoryTab.LIVE -> R.string.settings_iptv_tab_live
                            StalkerCategoryTab.MOVIES -> R.string.settings_iptv_tab_movies
                            StalkerCategoryTab.SERIES -> R.string.settings_iptv_tab_series
                        }
                    ),
                    style = ArflixTypography.body,
                    color = if (isSelected || hasCursor) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * The movies resp. series list: one checkbox row per catalog category of the
 * portal, plus the same bulk toggle the live TV list has.
 *
 * Deliberately simpler than the live TV list next door - no reset row and no
 * hold-and-move chip. A catalog category is only ever searched or not, and the
 * order of the checkboxes changes nothing about a lookup, so a reorder gesture
 * here would be a control that does nothing.
 *
 * An empty [categories] is not an error: plenty of portal builds do not
 * implement `get_categories` at all, and the text says so and leaves every
 * category searched.
 */
@Composable
private fun StalkerCatalogCategoryList(
    portalId: String,
    categories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>,
    hiddenCategories: List<String>,
    isLoading: Boolean,
    isLoaded: Boolean,
    focusedIndex: Int,
    onToggleCategory: (String) -> Unit,
    onBulkToggle: (visible: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val listState = rememberLazyListState()
    val firstCategoryIndex = firstStalkerCategoryIndex(categories.size)
    val allHidden = remember(categories, hiddenCategories, portalId) {
        categories.isNotEmpty() && categories.all {
            com.arflix.tv.data.model.PlaylistGroupKey.build(portalId, it.id) in hiddenCategories
        }
    }
    val hiddenForPortal = remember(hiddenCategories, portalId) {
        hiddenCategories
            .asSequence()
            .map { com.arflix.tv.data.model.PlaylistGroupKey(it) }
            .filter { it.playlistId == portalId }
            .map { it.groupName }
            .toHashSet()
    }

    LaunchedEffect(isMobile, focusedIndex, categories.size) {
        if (!isMobile && focusedIndex >= firstCategoryIndex && categories.isNotEmpty()) {
            val row = (focusedIndex - firstCategoryIndex).coerceIn(0, categories.lastIndex)
            val info = listState.layoutInfo
            listState.animateScrollToItem(
                row,
                centeredScrollOffset(
                    viewportSize = info.viewportEndOffset - info.viewportStartOffset,
                    itemSize = info.visibleItemsInfo.firstOrNull()?.size ?: 0
                )
            )
        }
    }

    Column(modifier = modifier) {
        if (categories.isNotEmpty()) {
            val bulkTitle = if (allHidden) stringResource(R.string.settings_iptv_show_all)
            else stringResource(R.string.settings_iptv_hide_all)
            val bulkSubtitle = if (allHidden) stringResource(R.string.settings_iptv_show_all_desc)
            else stringResource(R.string.settings_iptv_hide_all_desc)
            val bulkIcon = if (allHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff
            if (isMobile) {
                MobileSettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = "",
                    onClick = { onBulkToggle(allHidden) },
                    showDivider = true
                )
            } else {
                SettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = stringResource(R.string.settings_badge_reset),
                    isFocused = focusedIndex == 1,
                    onClick = { onBulkToggle(allHidden) },
                    modifier = Modifier.settingsFocusSlot(1)
                )
            }
            // On TV the hint sits directly under the bulk row, as it always has.
            // The phone puts it under the CATEGORIES heading instead, where the
            // live TV page has its own heading - the two pages are read as one.
            if (hiddenForPortal.isEmpty() && !isMobile) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_iptv_catalog_all_searched),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (categories.isEmpty()) {
            Text(
                // Three states, not two. "Nothing stored yet" is a page opened
                // before the first channel load finished and reads as such;
                // only a portal that answered with no categories gets told it
                // has none.
                text = stringResource(
                    when {
                        isLoading -> R.string.settings_iptv_catalog_loading
                        !isLoaded -> R.string.settings_iptv_catalog_not_loaded
                        else -> R.string.settings_iptv_catalog_unsupported
                    }
                ),
                style = ArflixTypography.body,
                color = TextSecondary,
                modifier = Modifier.padding(16.dp)
            )
            return@Column
        }

        if (isMobile) {
            // Everything below is the live TV categories page, rebuilt row for
            // row: the same CATEGORIES heading, the same card, the same hairline
            // between rows and the same row. Only the drag handle is missing,
            // because an order changes nothing here (G-T5).
            Text(
                text = stringResource(R.string.settings_section_categories),
                style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
                color = TextSecondary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
            if (hiddenForPortal.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_iptv_catalog_all_searched),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                )
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BackgroundElevated)
            ) {
                itemsIndexed(
                    items = categories,
                    key = { _, category -> category.id },
                    contentType = { _, _ -> "SettingsScreen.items2" },
                ) { index, category ->
                    MobileStalkerCatalogRow(
                        title = category.title,
                        isHidden = category.id in hiddenForPortal,
                        showDivider = index < categories.lastIndex,
                        onClick = { onToggleCategory(category.id) }
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            itemsIndexed(
                items = categories,
                key = { _, category -> category.id },
                contentType = { _, _ -> "SettingsScreen.items3" },
            ) { index, category ->
                val rowFocusIndex = index + firstCategoryIndex
                val isRowFocused = focusedIndex == rowFocusIndex
                val isHidden = category.id in hiddenForPortal
                Row(
                    modifier = Modifier
                        .settingsFocusSlot(rowFocusIndex)
                        .fillMaxWidth()
                        .background(
                            Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .settingsFocusOutline(isRowFocused, cornerRadius = 12.dp)
                        .clickable { onToggleCategory(category.id) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.title,
                            style = ArflixTypography.body,
                            color = if (isRowFocused) TextPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (isHidden) R.string.settings_iptv_catalog_skipped
                                else R.string.settings_iptv_catalog_searched
                            ),
                            style = ArflixTypography.caption,
                            color = TextSecondary.copy(alpha = 0.7f)
                        )
                    }
                    CatalogActionChip(
                        icon = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                        isFocused = isRowFocused,
                        onClick = { onToggleCategory(category.id) }
                    )
                }
            }
        }
    }
}

/**
 * The phone list of IPTV categories: tap a row to show or hide it, press and hold it to move it.
 *
 * A LazyColumn with stable keys is what makes the second gesture work. It reports where every row
 * actually sits and how tall it is, it scrolls itself while a row is held against an edge, and it
 * slides the other rows out of the way on its own. None of that is available in the plain Column
 * the phone settings pages are otherwise built from, which is why this page escapes them.
 */
@Composable
private fun MobileIptvCategoryReorderList(
    playlistId: String,
    orderedGroups: List<String>,
    hiddenGroups: List<String>,
    onToggleHidden: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    // The gesture hands back the row's key, and the key is what the move is addressed by. Nothing
    // here counts positions: a group that has already moved keeps its name, its position does not.
    val groupsByKey = remember(playlistId, orderedGroups) {
        orderedGroups.associateBy { com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) }
    }
    val reorderState = rememberDragReorderState(listState) { key, from, to ->
        val group = groupsByKey[key]
        if (group != null) {
            if (to > from) onMoveDown(group) else onMoveUp(group)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_section_categories),
            style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
            color = TextSecondary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        LazyColumn(
            state = listState,
            // While a row is held the list must not follow the finger as well: the
            // gesture belongs to the row, and the only scrolling a move needs is the
            // one the list does by itself at its edges.
            userScrollEnabled = reorderState.draggedKey == null,
            contentPadding = PaddingValues(
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(BackgroundElevated)
        ) {
            itemsIndexed(
                items = orderedGroups,
                key = { _, group -> com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group) },
                contentType = { _, _ -> "SettingsScreen.items4" },
            ) { index, group ->
                val groupKey = com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group)
                MobileIptvCategoryRow(
                    group = group,
                    isHidden = hiddenGroups.contains(groupKey),
                    isDragged = reorderState.isDragging(groupKey),
                    showDivider = index < orderedGroups.lastIndex,
                    onClick = {
                        if (!reorderState.consumeClickAfterPickUp()) onToggleHidden(group)
                    },
                    modifier = dragReorderItem(reorderState, groupKey)
                )
            }
        }
    }
}

/**
 * The name of a playlist or portal on the phone, with a small arrow after it that says the row opens
 * something: a tap brings up [MobileSourceMenuSheet]. Hidden in the selection mode, where a tap
 * selects instead.
 */
@Composable
internal fun MobileSourceRowTitle(name: String, showMenuHint: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (showMenuHint) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** A short upright line between the part of a row that opens its menu and the switch and handle. */
@Composable
internal fun MobileSourceRowDivider() {
    Box(modifier = Modifier.padding(horizontal = 12.dp).width(1.dp).height(28.dp).background(Color.White.copy(alpha = 0.08f)))
}

/**
 * What a tap on a playlist or portal opens on the phone: its categories, the editor (name, address,
 * MAC) and delete. Deleting asks for a second tap, as one tap in a menu is too easy to hit by mistake.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun MobileSourceMenuSheet(
    title: String,
    onDismiss: () -> Unit,
    onCategories: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var deleteArmed by remember { mutableStateOf(false) }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slides the sheet down before acting, as a swipe or a tap beside it does.
    fun closeThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) {
                onDismiss()
                action()
            }
        }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BackgroundElevated,
        contentColor = TextPrimary
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                title,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
            )
            MobileSourceMenuItem(Icons.Default.List, stringResource(R.string.settings_source_menu_categories), TextPrimary) {
                closeThen(onCategories)
            }
            MobileSourceMenuItem(Icons.Default.Edit, stringResource(R.string.settings_source_menu_edit), TextPrimary) {
                closeThen(onEdit)
            }
            MobileSourceMenuItem(
                Icons.Default.Delete,
                stringResource(if (deleteArmed) R.string.settings_source_menu_delete_confirm else R.string.delete),
                ErrorRed
            ) {
                if (deleteArmed) closeThen(onDelete) else deleteArmed = true
            }
        }
    }
}

@Composable
private fun MobileSourceMenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = ArflixTypography.body.copy(fontSize = 15.sp), color = color)
    }
}

/**
 * The handle at the end of a phone row that is held and dragged to move the row - see
 * [DragHandleReorderColumn]. 40dp, so a thumb finds it; the icon inside stays the size of the
 * others on the row.
 */
@Composable
internal fun MobileReorderHandle(handle: Modifier, isHeld: Boolean, accent: Color) {
    Spacer(modifier = Modifier.width(8.dp))
    Box(modifier = Modifier.size(40.dp).then(handle), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = stringResource(R.string.settings_cd_drag_reorder),
            tint = if (isHeld) accent else TextSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * One category row on the phone. Built here rather than reusing MobileSettingsRow, which belongs to
 * every phone settings page: this one carries a drag handle and a held state that none of the
 * others have any use for. The handle is a sign that the row can be moved, not a button - the whole
 * row is what gets held.
 */
@Composable
private fun MobileIptvCategoryRow(
    group: String,
    isHidden: Boolean,
    isDragged: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val heldAccent = resolveAccentColor(fallback = Pink)
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Opaque underneath, so a held row covers the rows it floats over.
            .background(BackgroundElevated)
            .background(if (isDragged) heldAccent.copy(alpha = 0.20f) else Color.Transparent)
            .then(
                // The same frame the remote control draws around a held group, so both ways of
                // moving a group look like the same thing happening.
                if (isDragged) Modifier.border(2.dp, heldAccent, RoundedCornerShape(12.dp))
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isHidden) stringResource(R.string.settings_hidden) else stringResource(R.string.settings_visible),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = stringResource(R.string.settings_cd_drag_reorder),
                tint = if (isDragged) heldAccent else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
        if (showDivider && !isDragged) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}

/**
 * One catalog category row on the phone: tap it to include or exclude the
 * category from a lookup.
 *
 * Deliberately a near-copy of [MobileIptvCategoryRow] rather than a shared
 * composable: the two rows must *look* the same, but the live TV one carries a
 * drag handle, a held state and a reorder gesture that none of this has any use
 * for (G-T5 - an order changes nothing in a catalog lookup). Folding both into
 * one composable would mean a handful of flags that only ever say "not here",
 * and the next person to touch the live TV row would silently change this one.
 * The measurements are what is shared, and they are kept in step by hand.
 */
@Composable
private fun MobileStalkerCatalogRow(
    title: String,
    isHidden: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BackgroundElevated)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    // The excluded rows are the ones the eye should skip, so they
                    // step back a shade - the same thing a hidden live TV group
                    // says with its crossed-out eye.
                    color = if (isHidden) TextSecondary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        if (isHidden) R.string.settings_iptv_catalog_skipped
                        else R.string.settings_iptv_catalog_searched
                    ),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary
                )
            }
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}
