package com.arflix.tv.ui.screens.settings

import android.content.res.Resources
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.arflix.tv.ui.components.DragHandleReorderColumn
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.screens.home.builtInCategoryTitle
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.DangerRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun CatalogsSettings(
    catalogs: List<CatalogConfig>,
    focusedIndex: Int,
    onAddCatalog: () -> Unit,
    onImportCatalogPack: () -> Unit,
    builtInCollectionsEnabled: Boolean,
    onToggleBuiltInCollections: () -> Unit,
    onOpenMenu: (CatalogConfig) -> Unit,
    /** The row that is carried along with the remote. */
    heldId: String? = null,
    /** Touch only: several rows picked at once. */
    onRemoveSelected: (List<CatalogConfig>) -> Unit = {},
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
                SelectionBar(
                    count = selectedIds.size,
                    onRemove = {
                        onRemoveSelected(catalogs.filter { it.id in selectedIds })
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    onCancel = { selectionMode = false; selectedIds = emptySet() },
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_add_catalog)) {
                MobileSettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_catalog), subtitle = stringResource(R.string.add_catalog_desc), value = "", isFocused = false, showDivider = true, onClick = onAddCatalog)
                MobileSettingsRow(icon = Icons.Default.Widgets, title = stringResource(R.string.settings_catalog_pack_import_title), subtitle = stringResource(R.string.settings_catalog_pack_import_desc), value = "", isFocused = false, showDivider = true, onClick = onImportCatalogPack)
                MobileSettingsRow(icon = if (builtInCollectionsEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff, title = stringResource(R.string.settings_builtin_collections_title), subtitle = stringResource(R.string.settings_builtin_collections_desc), value = stringResource(if (builtInCollectionsEnabled) R.string.on else R.string.off), toggleChecked = builtInCollectionsEnabled, isFocused = false, showDivider = false, onClick = onToggleBuiltInCollections)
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
                        val currentPackId = catalog.packId
                        val prevPackId = previousCatalog?.packId
                        val showPackHeader = currentPackId != null && currentPackId != prevPackId && catalog.isBulkDeletablePack
                        val isSelected = selectedIds.contains(catalog.id)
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
                                        text = localizedPackName(catalog),
                                        style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                                        color = Pink
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Pink.copy(alpha = 0.2f)))
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            MobileSourceRow(
                                name = catalogRowTitle(catalog),
                                state = null,
                                about = catalogSubtitle(catalog),
                                selected = if (selectionMode) isSelected else null,
                                onClick = {
                                    if (selectionMode) {
                                        selectedIds = if (isSelected) selectedIds - catalog.id else selectedIds + catalog.id
                                        if (selectedIds.isEmpty()) selectionMode = false
                                    } else onOpenMenu(catalog)
                                },
                                onLongClick = { if (!selectionMode) { selectionMode = true; selectedIds = setOf(catalog.id) } },
                                icon = { SourceIcon(Icons.Default.Widgets) },
                                end = if (catalogs.size > 1) ({ MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent) }) else null,
                            )
                            if (shownIndex < catalogs.size - 1 && !isHeld) MobileSourceDivider()
                        }
                    }
                }
            }
        }
    } else {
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
                val packId = catalog.packId
                TvCatalogSettingsRow(
                    catalog = catalog,
                    rowFocusIndex = index + 3,
                    isRowFocused = focusedIndex == index + 3,
                    isHeld = catalog.id == heldId,
                    showPackHeader = packId != null && packId != catalogs.getOrNull(index - 1)?.packId && catalog.isBulkDeletablePack,
                    onOpenMenu = onOpenMenu,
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
    isHeld: Boolean,
    showPackHeader: Boolean,
    onOpenMenu: (CatalogConfig) -> Unit,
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
                            text = localizedPackName(catalog),
                            style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                            color = Pink
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                SourceRow(
                    name = catalogRowTitle(catalog),
                    state = null,
                    about = catalogSubtitle(catalog),
                    focused = isRowFocused,
                    held = isHeld,
                    onClick = { onOpenMenu(catalog) },
                    modifier = Modifier.settingsFocusSlot(rowFocusIndex),
                    icon = { SourceIcon(Icons.Default.Widgets) },
                )
                Spacer(modifier = Modifier.height(10.dp))
}

/** The name of a row, with a mark on the ones ARVIO brought itself. */
@Composable
private fun catalogRowTitle(catalog: CatalogConfig): String {
    val title = localizedCatalogTitle(catalog)
    if (!catalog.isPreinstalled || catalog.collectionRailKey != null) return title
    return when (catalog.kind) {
        CatalogKind.COLLECTION -> stringResource(R.string.settings_title_builtin_collection, title)
        CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_title_builtin_rail, title)
        else -> stringResource(R.string.settings_title_builtin, title)
    }
}

/** Where the titles of a row come from. */
@Composable
internal fun catalogSubtitle(catalog: CatalogConfig): String {
    val group = catalog.collectionGroup?.let { localizedGroupName(it) }
    val fallback = stringResource(R.string.settings_collection_fallback)
    val source = when {
        // Kept left to right on its own, so right-to-left text around it does not cut it up.
        showsSourceUrl(catalog) && catalog.sourceUrl != null -> "\u2066${catalog.sourceUrl}\u2069"
        catalog.kind == CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_group_rail, (if (catalog.collectionRailKey != null) catalog.packName else group) ?: fallback)
        catalog.kind == CatalogKind.COLLECTION -> stringResource(R.string.settings_group_collection, group ?: fallback)
        catalog.sourceType == CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_preinstalled_catalog)
        catalog.sourceType == CatalogSourceType.ADDON -> stringResource(R.string.settings_from_source, catalog.addonName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_source_addon))
        catalog.sourceType == CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_from_home_server)
        catalog.sourceType == CatalogSourceType.YOUTUBE -> stringResource(R.string.youtube_video_count, YouTubeCollection.decode(catalog.sourceRef).size)
        else -> catalog.sourceUrl ?: stringResource(R.string.settings_custom_catalog)
    }
    return stringResource(R.string.settings_catalog_pack_line, localizedPackName(catalog), source)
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
internal fun localizedCatalogTitle(catalog: CatalogConfig): String =
    if (catalog.isPreinstalled && catalog.collectionRailKey == null && builtInCatalogTitles[catalog.id] == catalog.title) {
        // Home gives a rail of collections an id of its own.
        val rail = catalog.collectionGroup.takeIf { catalog.kind == CatalogKind.COLLECTION_RAIL }
        val rowId = rail?.let { "collection_row_${it.name.lowercase(java.util.Locale.US)}" } ?: catalog.id
        builtInCategoryTitle(Category(rowId, catalog.title, emptyList()))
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

@Composable
private fun localizedPackName(catalog: CatalogConfig): String =
    localizedPackName(catalog, LocalContext.current.resources)

/** [effectivePackName] in the app's language; the packs people import keep their own names. */
internal fun localizedPackName(catalog: CatalogConfig, resources: Resources): String {
    if (catalog.packName != null) return catalog.packName
    return when (catalog.sourceType) {
        CatalogSourceType.PREINSTALLED -> resources.getString(R.string.settings_pack_system)
        CatalogSourceType.ADDON -> resources.getString(R.string.settings_pack_addons)
        CatalogSourceType.HOME_SERVER -> resources.getString(R.string.settings_pack_home_server)
        CatalogSourceType.TRAKT -> resources.getString(R.string.settings_pack_from, "Trakt")
        CatalogSourceType.SIMKL -> resources.getString(R.string.settings_pack_from, "SIMKL")
        CatalogSourceType.MDBLIST -> resources.getString(R.string.settings_pack_from, "MDBList")
        CatalogSourceType.TMDB -> resources.getString(R.string.settings_pack_from, "TMDB")
        CatalogSourceType.YOUTUBE -> catalog.effectivePackName
    }
}
