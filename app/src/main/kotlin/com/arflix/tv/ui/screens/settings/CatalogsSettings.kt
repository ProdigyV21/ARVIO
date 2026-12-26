package com.arflix.tv.ui.screens.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.CollectionGroupKind
import com.arflix.tv.data.model.effectivePackName
import com.arflix.tv.data.model.isBulkDeletablePack
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.YouTubeCollection
import com.arflix.tv.ui.components.CatalogueRowLayoutToggleButton
import com.arflix.tv.ui.components.DragHandleReorderColumn
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.screens.home.localizedCategoryTitle
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.DangerRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun CatalogsSettings(
    catalogs: List<CatalogConfig>,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onAddCatalog: () -> Unit,
    onImportCatalogPack: () -> Unit,
    builtInCollectionsEnabled: Boolean,
    onToggleBuiltInCollections: () -> Unit,
    onRenameCatalog: (CatalogConfig) -> Unit,
    onMoveCatalogUp: (CatalogConfig) -> Unit,
    onMoveCatalogDown: (CatalogConfig) -> Unit,
    onDeleteCatalog: (CatalogConfig) -> Unit,
    onUnpackCatalog: (CatalogConfig) -> Unit,
    header: @Composable () -> Unit = {},
    // Touch only: a row dragged by its handle moves several places in one go.
    onMoveCatalogBy: (CatalogConfig, Int) -> Unit = { _, _ -> },
    pageScrollState: ScrollState? = null
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    if (isMobile) {
        val heldAccent = resolveAccentColor(fallback = Pink)
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (selectionMode) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_n_selected, selectedIds.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectedIds.isNotEmpty()) {
                        Box(modifier = Modifier.size(36.dp).clickable { selectedIds.forEach { id -> val cat = catalogs.find { it.id == id }; if (cat != null) onDeleteCatalog(cat) }; selectionMode = false; selectedIds = emptySet() }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Box(modifier = Modifier.size(36.dp).clickable { selectionMode = false; selectedIds = emptySet() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_add_catalog)) {
                MobileSettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_catalog), subtitle = stringResource(R.string.add_catalog_desc), value = "", isFocused = false, showDivider = true, onClick = onAddCatalog)
                MobileSettingsRow(icon = Icons.Default.Widgets, title = stringResource(R.string.settings_catalog_pack_import_title), subtitle = stringResource(R.string.settings_catalog_pack_import_desc), value = "", isFocused = false, showDivider = true, onClick = onImportCatalogPack)
                MobileSettingsRow(icon = if (builtInCollectionsEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff, title = stringResource(R.string.settings_builtin_collections_title), subtitle = stringResource(R.string.settings_builtin_collections_desc), value = stringResource(if (builtInCollectionsEnabled) R.string.on else R.string.off), isFocused = false, showDivider = false, onClick = onToggleBuiltInCollections)
            }
            if (catalogs.isNotEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_my_catalogs)) {
                    DragHandleReorderColumn(
                        items = catalogs,
                        key = { it.id },
                        onDrop = { catalog, from, to -> onMoveCatalogBy(catalog, to - from) },
                        heldBackground = BackgroundElevated,
                        heldAccent = heldAccent,
                        pageScrollState = pageScrollState,
                        enabled = !selectionMode && catalogs.size > 1
                    ) { catalog, shownIndex, previousCatalog, handle, isHeld ->
                        // Pack headers follow the order as shown, so they stay right while a row is held.
                        val index = shownIndex
                        val catalogTitle = localizedCatalogTitle(catalog)
                        val title = if (catalog.isPreinstalled && catalog.collectionRailKey == null) { when (catalog.kind) { CatalogKind.COLLECTION -> stringResource(R.string.settings_title_builtin_collection, catalogTitle); CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_title_builtin_rail, catalogTitle); else -> stringResource(R.string.settings_title_builtin, catalogTitle) } } else catalogTitle
                        val currentPackId = catalog.packId
                        val prevPackId = previousCatalog?.packId
                        val showPackHeader = currentPackId != null && currentPackId != prevPackId && catalog.isBulkDeletablePack
                        val collectionFallback = stringResource(R.string.settings_collection_fallback)
                        val addonFallback = stringResource(R.string.settings_source_addon)
                        val subtitle = run {
                            val baseSubtitle = when {
                                catalog.kind == CatalogKind.COLLECTION_RAIL -> {
                                    val group = (if (catalog.collectionRailKey != null) catalog.packName else catalog.collectionGroup?.let { localizedGroupName(it) }) ?: collectionFallback
                                    stringResource(R.string.settings_group_rail, group)
                                }
                                catalog.kind == CatalogKind.COLLECTION -> {
                                    val group = catalog.collectionGroup?.let { localizedGroupName(it) } ?: collectionFallback
                                    stringResource(R.string.settings_group_collection, group)
                                }
                                catalog.sourceType == CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_preinstalled_catalog)
                                catalog.sourceType == CatalogSourceType.ADDON -> {
                                    val addonLabel = catalog.addonName?.takeIf { it.isNotBlank() } ?: addonFallback
                                    stringResource(R.string.settings_from_source, addonLabel)
                                }
                                catalog.sourceType == CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_from_home_server)
                                catalog.sourceType == CatalogSourceType.YOUTUBE -> stringResource(R.string.youtube_video_count, YouTubeCollection.decode(catalog.sourceRef).size)
                                else -> catalog.sourceUrl ?: stringResource(R.string.settings_custom_catalog)
                            }
                            stringResource(R.string.settings_catalog_pack_line, localizedPackName(catalog), baseSubtitle)
                        }
                        val isSelected = selectedIds.contains(catalog.id)
                        val layoutToggleEnabled = catalog.kind != CatalogKind.COLLECTION_RAIL
                        val layoutRowKey = remember(catalog.id, catalog.kind) { catalogueLayoutRowKey(catalog) }
                        Column {
                            if (showPackHeader) {
                                if (index > 0) {
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Archive,
                                        contentDescription = null,
                                        tint = Pink,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = localizedPackName(catalog).uppercase(),
                                        style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                                        color = Pink
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Pink.copy(alpha = 0.2f)))
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = { if (selectionMode) { selectedIds = if (isSelected) selectedIds - catalog.id else selectedIds + catalog.id; if (selectedIds.isEmpty()) selectionMode = false } else onRenameCatalog(catalog) },
                                        onLongClick = { if (!selectionMode) { selectionMode = true; selectedIds = setOf(catalog.id) } }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectionMode) {
                                    Icon(if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                } else {
                                    Icon(Icons.Default.Widgets, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(subtitle, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!selectionMode) {
                                    CatalogueRowLayoutToggleButton(rowKey = layoutRowKey, enabled = layoutToggleEnabled)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (catalog.packId != null && catalog.isBulkDeletablePack) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clickable { onUnpackCatalog(catalog) }
                                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Unarchive,
                                                contentDescription = stringResource(R.string.settings_cd_unpack_catalog_row),
                                                tint = Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                }
                                if (!selectionMode && catalogs.size > 1) {
                                    MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                                }
                            }
                            if (shownIndex < catalogs.size - 1 && !isHeld) {
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                            }
                        }
                    }
                }
            }
        }
    } else {
        // Keep off-screen catalog controls and their preference observers out of composition.
        val layoutRowKeys = remember(catalogs) { catalogs.map(::catalogueLayoutRowKey) }
        val layoutModes = com.arflix.tv.ui.components.rememberCatalogueRowLayoutModes(layoutRowKeys)
        val listState = rememberLazyListState()
        LaunchedEffect(focusedIndex, catalogs.size) {
            if (focusedIndex < 0) return@LaunchedEffect
            androidx.compose.runtime.withFrameNanos { }
            val target = (focusedIndex + 1).coerceAtMost(catalogs.size + 3) // Heading is item zero.
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == target }
            if (item == null) {
                listState.animateScrollToItem(target)
            } else {
                val delta = settingsCategoryScrollDelta(
                    item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset,
                    center = false
                )
                if (delta != 0f) listState.animateScrollBy(delta, tween(100, easing = FastOutSlowInEasing))
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
          item(key = "heading", contentType = "SettingsScreen.heading") {
            header()
            if (selectionMode) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_n_selected, selectedIds.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectedIds.isNotEmpty()) { Box(modifier = Modifier.size(36.dp).clickable { selectedIds.forEach { id -> val cat = catalogs.find { it.id == id }; if (cat != null) onDeleteCatalog(cat) }; selectionMode = false; selectedIds = emptySet() }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp)) }; Spacer(modifier = Modifier.width(12.dp)) }
                    Box(modifier = Modifier.size(36.dp).clickable { selectionMode = false; selectedIds = emptySet() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
            }
            Text(text = stringResource(R.string.catalogs), style = ArflixTypography.caption, color = TextSecondary.copy(alpha = 0.65f), modifier = Modifier.padding(bottom = 20.dp))
          }
          item(key = "add", contentType = "SettingsScreen.add") {
            SettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_catalog), subtitle = stringResource(R.string.add_catalog_desc), value = stringResource(R.string.settings_badge_add), isFocused = focusedIndex == 0, onClick = onAddCatalog, modifier = Modifier.settingsFocusSlot(0))
            Spacer(modifier = Modifier.height(16.dp))
          }
          item(key = "import", contentType = "SettingsScreen.import") {
            SettingsRow(icon = Icons.Default.Widgets, title = stringResource(R.string.settings_catalog_pack_import_title), subtitle = stringResource(R.string.settings_catalog_pack_import_desc), value = stringResource(R.string.settings_catalog_pack_import_badge), isFocused = focusedIndex == 1, onClick = onImportCatalogPack, modifier = Modifier.settingsFocusSlot(1))
            Spacer(modifier = Modifier.height(16.dp))
          }
          item(key = "collections", contentType = "SettingsScreen.collections") {
            SettingsRow(icon = if (builtInCollectionsEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff, title = stringResource(R.string.settings_builtin_collections_title), subtitle = stringResource(R.string.settings_builtin_collections_desc), value = stringResource(if (builtInCollectionsEnabled) R.string.on else R.string.off), isFocused = focusedIndex == 2, onClick = onToggleBuiltInCollections, modifier = Modifier.settingsFocusSlot(2))
            Spacer(modifier = Modifier.height(16.dp))
          }
            itemsIndexed(catalogs, key = { _, catalog -> "catalog:${catalog.id}" }, contentType = { _, _ -> "catalog" }) { index, catalog ->
                val rowFocusIndex = index + 3; val isRowFocused = focusedIndex == rowFocusIndex
                val currentPackId = catalog.packId
                val prevPackId = if (index > 0) catalogs[index - 1].packId else null
                val showPackHeader = currentPackId != null && currentPackId != prevPackId && catalog.isBulkDeletablePack
                TvCatalogSettingsRow(
                    catalog = catalog,
                    rowFocusIndex = rowFocusIndex,
                    isRowFocused = isRowFocused,
                    focusedActionIndex = if (isRowFocused) focusedActionIndex else -1,
                    isSelected = selectedIds.contains(catalog.id),
                    showPackHeader = showPackHeader,
                    layoutMode = layoutModes[catalogueLayoutRowKey(catalog)] ?: com.arflix.tv.ui.components.CardLayoutMode.LANDSCAPE,
                    onRenameCatalog = onRenameCatalog,
                    onMoveCatalogUp = onMoveCatalogUp,
                    onMoveCatalogDown = onMoveCatalogDown,
                    onUnpackCatalog = onUnpackCatalog,
                    onDeleteCatalog = onDeleteCatalog
                )
            }
        }
    }
}

// A restartable row boundary lets Compose skip unchanged neighbours on DPAD moves.
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvCatalogSettingsRow(
    catalog: CatalogConfig,
    rowFocusIndex: Int,
    isRowFocused: Boolean,
    focusedActionIndex: Int,
    isSelected: Boolean,
    showPackHeader: Boolean,
    layoutMode: com.arflix.tv.ui.components.CardLayoutMode,
    onRenameCatalog: (CatalogConfig) -> Unit,
    onMoveCatalogUp: (CatalogConfig) -> Unit,
    onMoveCatalogDown: (CatalogConfig) -> Unit,
    onUnpackCatalog: (CatalogConfig) -> Unit,
    onDeleteCatalog: (CatalogConfig) -> Unit
) {

                if (showPackHeader) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Archive,
                            contentDescription = null,
                            tint = Pink,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = localizedPackName(catalog).uppercase(),
                            style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                            color = Pink
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val catalogTitle = localizedCatalogTitle(catalog)
                val title = if (catalog.isPreinstalled && catalog.collectionRailKey == null) { when (catalog.kind) { CatalogKind.COLLECTION -> stringResource(R.string.settings_title_builtin_collection, catalogTitle); CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_title_builtin_rail, catalogTitle); else -> stringResource(R.string.settings_title_builtin, catalogTitle) } } else catalogTitle
                val collectionFallback = stringResource(R.string.settings_collection_fallback)
                val addonFallback = stringResource(R.string.settings_source_addon)
                val shownUrl = catalog.sourceUrl.takeIf { showsSourceUrl(catalog) }
                val subtitle = run {
                    val baseSubtitle = when {
                        shownUrl != null -> ""
                        catalog.kind == CatalogKind.COLLECTION_RAIL -> {
                            val group = (if (catalog.collectionRailKey != null) catalog.packName else catalog.collectionGroup?.let { localizedGroupName(it) }) ?: collectionFallback
                            stringResource(R.string.settings_group_rail, group)
                        }
                        catalog.kind == CatalogKind.COLLECTION -> {
                            val group = catalog.collectionGroup?.let { localizedGroupName(it) } ?: collectionFallback
                            stringResource(R.string.settings_group_collection, group)
                        }
                        catalog.sourceType == CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_preinstalled_catalog)
                        catalog.sourceType == CatalogSourceType.ADDON -> {
                            val addonLabel = catalog.addonName?.takeIf { it.isNotBlank() } ?: addonFallback
                            stringResource(R.string.settings_from_source, addonLabel)
                        }
                        catalog.sourceType == CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_from_home_server)
                        catalog.sourceType == CatalogSourceType.YOUTUBE -> stringResource(R.string.youtube_video_count, YouTubeCollection.decode(catalog.sourceRef).size)
                        else -> catalog.sourceUrl ?: stringResource(R.string.settings_custom_catalog)
                    }
                    stringResource(R.string.settings_catalog_pack_line, localizedPackName(catalog), baseSubtitle)
                }
                val layoutToggleEnabled = catalog.kind != CatalogKind.COLLECTION_RAIL
                val layoutRowKey = remember(catalog.id, catalog.kind) { catalogueLayoutRowKey(catalog) }
                val focusRingColor = resolveAccentColor(fallback = Pink)
                // Moving a row can reuse its pixels instead of rasterizing six
                // outlined action chips and both text lines on every scroll frame.
                Row(modifier = Modifier.settingsFocusSlot(rowFocusIndex).fillMaxWidth().graphicsLayer {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }.background(if (isSelected) Pink.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (isRowFocused) 2.dp else 0.dp, color = if (isRowFocused) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onRenameCatalog(catalog) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (isRowFocused || isSelected) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        val subtitleStyle = ArflixTypography.caption.copy(fontSize = 13.sp)
                        val subtitleColor = TextSecondary.copy(alpha = 0.7f)
                        Row {
                            Text(subtitle, style = subtitleStyle, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            // On its own: cutting a link inside right-to-left text draws it over the buttons.
                            if (shownUrl != null) Text(
                                shownUrl, Modifier.weight(1f, fill = false),
                                style = subtitleStyle.copy(textDirection = TextDirection.Ltr),
                                color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    CatalogActionChip(icon = Icons.Default.Edit, isFocused = isRowFocused && focusedActionIndex == 0, onClick = { onRenameCatalog(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.ArrowUpward, isFocused = isRowFocused && focusedActionIndex == 1, onClick = { onMoveCatalogUp(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.ArrowDownward, isFocused = isRowFocused && focusedActionIndex == 2, onClick = { onMoveCatalogDown(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogueRowLayoutToggleButton(
                        rowKey = layoutRowKey,
                        enabled = layoutToggleEnabled,
                        forceFocused = isRowFocused && focusedActionIndex == 3,
                        layoutMode = layoutMode
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.Unarchive, isFocused = isRowFocused && focusedActionIndex == 4, enabled = catalog.packId != null && catalog.isBulkDeletablePack, onClick = { onUnpackCatalog(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.Delete, isFocused = isRowFocused && focusedActionIndex == 5, isDestructive = true, enabled = true, onClick = { onDeleteCatalog(catalog) })
                }
                Spacer(modifier = Modifier.height(10.dp))
}

internal fun catalogueLayoutRowKey(catalog: CatalogConfig): String {
    return if (catalog.kind == CatalogKind.COLLECTION) {
        "collection:${catalog.id}"
    } else {
        "home:${catalog.id}"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CatalogActionChip(
    icon: ImageVector,
    isFocused: Boolean,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit = {}
) {
    // Support both D-pad focus AND touch pressed state. Focus is shown as a themed
    // border only (never a fill), matching every other settings control.
    val accent = resolveAccentColor(fallback = Pink)
    var isPressed by remember { mutableStateOf(false) }
    val visualActive = isFocused || isPressed
    val borderAccent = if (isDestructive) DangerRed else accent
    val bgColor = when {
        !enabled -> Color.Black.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val fgColor = when {
        !enabled -> Color.White.copy(alpha = 0.5f)
        visualActive && isDestructive -> DangerRed
        visualActive -> Color.White
        else -> Color.White.copy(alpha = 0.7f)
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .onPreviewKeyEvent { event ->
                if (!enabled || !isFocused || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.Enter, Key.DirectionCenter -> {
                        onClick()
                        true
                    }
                    else -> false
                }
            }
            .clickable(enabled = enabled, onClick = onClick)
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(
                width = if (visualActive) 2.dp else 1.dp,
                color = if (visualActive) borderAccent else Color.White.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(16.dp)
        )
    }
}

private val builtInCatalogTitles by lazy {
    MediaRepository.buildPreinstalledDefaults().associate { it.id to it.title }
}

/** A built-in catalog as Home names it, in the app's language; a name the user chose stays. */
@Composable
private fun localizedCatalogTitle(catalog: CatalogConfig): String =
    if (catalog.isPreinstalled && catalog.collectionRailKey == null && builtInCatalogTitles[catalog.id] == catalog.title) {
        // Home gives a rail of collections an id of its own.
        val rail = catalog.collectionGroup.takeIf { catalog.kind == CatalogKind.COLLECTION_RAIL }
        val rowId = rail?.let { "collection_row_${it.name.lowercase(java.util.Locale.US)}" } ?: catalog.id
        localizedCategoryTitle(Category(rowId, catalog.title, emptyList()))
    } else {
        catalog.title
    }

@Composable
private fun localizedGroupName(group: CollectionGroupKind): String = stringResource(
    when (group) {
        CollectionGroupKind.FEATURED -> R.string.featured
        CollectionGroupKind.SERVICE -> R.string.services
        CollectionGroupKind.GENRE -> R.string.genres
        CollectionGroupKind.DECADE -> R.string.decades
        CollectionGroupKind.FRANCHISE -> R.string.franchises
        CollectionGroupKind.NETWORK -> R.string.networks
    }
)

/** Whether the row names its catalog by the link it came from, having nothing better to show. */
private fun showsSourceUrl(catalog: CatalogConfig): Boolean =
    catalog.sourceUrl != null && catalog.kind == CatalogKind.STANDARD && catalog.sourceType !in setOf(
        CatalogSourceType.PREINSTALLED, CatalogSourceType.ADDON, CatalogSourceType.HOME_SERVER, CatalogSourceType.YOUTUBE
    )

/** [effectivePackName] in the app's language; the packs people import keep their own names. */
@Composable
private fun localizedPackName(catalog: CatalogConfig): String {
    if (catalog.packName != null) return catalog.packName
    return when (catalog.sourceType) {
        CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_pack_system)
        CatalogSourceType.ADDON -> stringResource(R.string.settings_pack_addons)
        CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_pack_home_server)
        CatalogSourceType.TRAKT -> stringResource(R.string.settings_pack_from, "Trakt")
        CatalogSourceType.SIMKL -> stringResource(R.string.settings_pack_from, "SIMKL")
        CatalogSourceType.MDBLIST -> stringResource(R.string.settings_pack_from, "MDBList")
        CatalogSourceType.TMDB -> stringResource(R.string.settings_pack_from, "TMDB")
        CatalogSourceType.YOUTUBE -> catalog.effectivePackName
    }
}
