package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.model.CatalogDiscoveryResult
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CatalogDiscoveryModal(
    query: String,
    results: List<CatalogDiscoveryResult>,
    isSearching: Boolean,
    error: String?,
    manualUrl: String,
    addedCatalogUrls: Set<String>,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onAddResult: (CatalogDiscoveryResult) -> Unit,
    onManualUrlChange: (String) -> Unit,
    onManualAdd: () -> Unit,
    onDismiss: () -> Unit,
    simklConnected: Boolean = false,
    simklConnecting: Boolean = false,
    onConnectSimkl: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    var editingInput by remember { mutableStateOf<CatalogDiscoveryInputTarget?>(null) }
    val normalizedAddedCatalogUrls = remember(addedCatalogUrls) {
        addedCatalogUrls.map { normalizeCatalogDiscoveryUrl(it) }.toSet()
    }
    fun addResult(result: CatalogDiscoveryResult) {
        val normalizedUrl = normalizeCatalogDiscoveryUrl(result.sourceUrl)
        if (normalizedUrl in normalizedAddedCatalogUrls) return
        onAddResult(result)
    }
    fun submitSearch() {
        focusManager.clearFocus()
        (view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
        onSearch()
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompact = maxWidth < 720.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .padding(
                        horizontal = if (isCompact) 10.dp else 48.dp,
                        vertical = if (isCompact) 10.dp else 34.dp
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .background(Color(0xFF0E0E10), RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .padding(if (isCompact) 10.dp else 18.dp)
            ) {
                if (LocalDeviceType.current.isTouchDevice()) {
                    // Phones: a real heading so the sheet doesn't open straight onto a hint line.
                    Text(
                        stringResource(R.string.add_catalog),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_simkl_lists_hint), style = ArflixTypography.caption,
                        color = TextSecondary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    DiscoveryActionButton(
                        label = stringResource(if (simklConnected) R.string.settings_simkl_lists_connected else R.string.settings_simkl_lists_connect),
                        enabled = !simklConnecting,
                        onClick = onConnectSimkl
                    )
                }
                if (isCompact) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .padding(10.dp)
                    ) {
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_search_lists),
                            value = query,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = "Trakt, MDBList, Simkl…",
                            onClick = { editingInput = CatalogDiscoveryInputTarget.Search }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiscoveryActionButton(
                                label = if (isSearching) stringResource(R.string.settings_searching) else stringResource(R.string.search),
                                onClick = { submitSearch() },
                                highlighted = true,
                                enabled = !isSearching && query.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            )
                            DiscoveryActionButton(
                                label = stringResource(R.string.close),
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_paste_url),
                            value = manualUrl,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = stringResource(R.string.settings_ph_trakt_mdblist),
                            onClick = { editingInput = CatalogDiscoveryInputTarget.ManualUrl }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.settings_add_url),
                            onClick = onManualAdd,
                            enabled = manualUrl.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_search_lists),
                            value = query,
                            modifier = Modifier.weight(1f),
                            placeholder = "Trakt, MDBList, Simkl…",
                            onClick = { editingInput = CatalogDiscoveryInputTarget.Search }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = if (isSearching) stringResource(R.string.settings_searching) else stringResource(R.string.search),
                            onClick = { submitSearch() },
                            highlighted = true,
                            enabled = !isSearching && query.isNotBlank()
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_paste_url),
                            value = manualUrl,
                            modifier = Modifier.weight(1f),
                            placeholder = stringResource(R.string.settings_ph_trakt_mdblist),
                            onClick = { editingInput = CatalogDiscoveryInputTarget.ManualUrl }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.settings_add_url),
                            onClick = onManualAdd,
                            enabled = manualUrl.isNotBlank()
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.close),
                            onClick = onDismiss
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isCompact) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = when {
                                isSearching -> stringResource(R.string.settings_searching_both_sources)
                                results.isNotEmpty() -> stringResource(R.string.settings_lists_found, results.size)
                                else -> stringResource(R.string.settings_searches_trakt_mdblist)
                            },
                            style = ArflixTypography.caption,
                            color = TextSecondary
                        )
                        Text(
                            text = stringResource(R.string.settings_tap_field_to_edit),
                            style = ArflixTypography.caption,
                            color = TextSecondary.copy(alpha = 0.75f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Text(
                        text = when {
                            isSearching -> stringResource(R.string.settings_searching_both_sources)
                            results.isNotEmpty() -> stringResource(R.string.settings_lists_found, results.size)
                            else -> stringResource(R.string.settings_searches_trakt_mdblist)
                        },
                        style = ArflixTypography.caption,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.settings_press_select_to_edit),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.75f)
                    )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.20f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                        .padding(if (isCompact) 8.dp else 12.dp)
                ) {
                    when {
                        isSearching -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                LoadingIndicator(size = 30.dp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(stringResource(R.string.settings_searching_lists), color = TextSecondary, style = ArflixTypography.body)
                            }
                        }
                        error != null -> {
                            Text(
                                text = error,
                                color = TextSecondary,
                                style = ArflixTypography.body,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        results.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_start_with_search),
                                    color = TextPrimary,
                                    style = ArflixTypography.bodyLarge
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.settings_search_examples),
                                    color = TextSecondary,
                                    style = ArflixTypography.body,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 28.dp)
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(results, key = { _, item -> item.id }, contentType = { _, _ -> "SettingsScreen.results" }) { _, item ->
                                    val isAdded = normalizeCatalogDiscoveryUrl(item.sourceUrl) in normalizedAddedCatalogUrls
                                    CatalogDiscoveryResultRow(
                                        result = item,
                                        isAdded = isAdded,
                                        onAdd = { addResult(item) },
                                        compact = isCompact
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    editingInput?.let { target ->
        CatalogDiscoveryTextInputDialog(
            title = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_search_lists) else stringResource(R.string.settings_paste_catalog_url),
            initialValue = if (target == CatalogDiscoveryInputTarget.Search) query else manualUrl,
            placeholder = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_search_lists) else "https://trakt.tv/users/...",
            confirmLabel = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_use_search) else stringResource(R.string.settings_use_url),
            onConfirm = { value ->
                if (target == CatalogDiscoveryInputTarget.Search) {
                    onQueryChange(value)
                } else {
                    onManualUrlChange(value)
                }
                editingInput = null
            },
            onDismiss = { editingInput = null }
        )
    }
}

private enum class CatalogDiscoveryInputTarget {
    Search,
    ManualUrl
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryInputButton(
    label: String,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val inputFocusColor = resolveAccentColor(fallback = Color.White)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.36f))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) inputFocusColor else Color.White.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = ArflixTypography.caption,
            color = TextSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value.ifBlank { placeholder },
            style = ArflixTypography.body,
            color = when {
                value.isBlank() -> TextSecondary.copy(alpha = 0.7f)
                else -> TextPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryTextInputDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val isCompact = maxWidth < 720.dp
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(if (isCompact) 0.92f else 0.76f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(if (isCompact) 16.dp else 20.dp)
            ) {
            Text(title, style = ArflixTypography.sectionTitle, color = TextPrimary)
            Spacer(modifier = Modifier.height(14.dp))
            androidx.compose.material3.TextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { androidx.compose.material3.Text(placeholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                    focusedIndicatorColor = Color.White,
                    unfocusedIndicatorColor = Color.White.copy(alpha = 0.18f),
                    focusedPlaceholderColor = TextSecondary,
                    unfocusedPlaceholderColor = TextSecondary
                )
            )
            Spacer(modifier = Modifier.height(18.dp))
            if (isCompact) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiscoveryActionButton(
                        label = confirmLabel,
                        onClick = { onConfirm(value.trim()) },
                        highlighted = true,
                        enabled = value.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    DiscoveryActionButton(
                        label = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    DiscoveryActionButton(label = stringResource(R.string.cancel), onClick = onDismiss)
                    Spacer(modifier = Modifier.width(10.dp))
                    DiscoveryActionButton(
                        label = confirmLabel,
                        onClick = { onConfirm(value.trim()) },
                        highlighted = true,
                        enabled = value.isNotBlank()
                    )
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryResultRow(
    result: CatalogDiscoveryResult,
    isAdded: Boolean,
    onAdd: () -> Unit,
    compact: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val compactFocusColor = resolveAccentColor(fallback = Color.White)
    val creator = result.creatorName ?: result.creatorHandle
    val creatorMeta = creator?.let { stringResource(R.string.settings_by, it) }
    val itemCountMeta = result.itemCount?.let { stringResource(R.string.settings_items_count, it.toString()) }
    val likesMeta = result.likes?.let { stringResource(R.string.settings_likes_count, it.toString()) } ?: stringResource(R.string.settings_likes_count, "0")
    val updatedMeta = result.updatedAt?.let { stringResource(R.string.settings_updated_meta, formatCatalogDiscoveryDate(it)) }

    if (compact) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                .clickable(onClick = { if (!isAdded) onAdd() })
                .background(
                    Color.Black.copy(alpha = 0.38f),
                    RoundedCornerShape(16.dp)
                )
                .border(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) compactFocusColor else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val posters = result.previewPosterUrls.take(5)
                if (posters.isEmpty()) {
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .size(width = 52.dp, height = 78.dp)
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        )
                    }
                } else {
                    posters.forEach { posterUrl ->
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 52.dp, height = 78.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = result.title,
                style = ArflixTypography.bodyLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(5.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SourceChip(label = sourceLabel(result.sourceType), active = true, compact = true)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = listOfNotNull(itemCountMeta, likesMeta).joinToString("  |  "),
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!creatorMeta.isNullOrBlank()) {
                Text(
                    text = creatorMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!updatedMeta.isNullOrBlank()) {
                Text(
                    text = updatedMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!result.description.isNullOrBlank()) {
                Text(
                    text = result.description,
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            CatalogDiscoveryAddPill(
                isAdded = isAdded,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val resultFocusColor = resolveAccentColor(fallback = Color.White)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(onClick = { if (!isAdded) onAdd() })
            .background(
                Color.Black.copy(alpha = 0.38f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = if (isFocused) 3.dp else 1.dp,
                color = if (isFocused) resultFocusColor else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .width(330.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            val posters = result.previewPosterUrls.take(5)
            if (posters.isEmpty()) {
                repeat(5) {
                    Box(
                        modifier = Modifier
                            .size(width = 60.dp, height = 90.dp)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    )
                }
            } else {
                posters.forEach { posterUrl ->
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 60.dp, height = 90.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(18.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.title,
                style = ArflixTypography.bodyLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                SourceChip(label = sourceLabel(result.sourceType), active = true, compact = true)
                if (!creatorMeta.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = creatorMeta,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!itemCountMeta.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "|",
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.65f),
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = itemCountMeta,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 112.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "|",
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.65f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = likesMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(min = 64.dp, max = 86.dp)
                )
            }

            if (!updatedMeta.isNullOrBlank()) {
                Text(
                    text = updatedMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!result.description.isNullOrBlank()) {
                Text(
                    text = result.description,
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(18.dp))
        CatalogDiscoveryAddPill(isAdded = isAdded)
    }
}

@Composable
private fun CatalogDiscoveryAddPill(
    isAdded: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .widthIn(min = 112.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.46f), RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.74f),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isAdded) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = if (isAdded) stringResource(R.string.settings_added) else stringResource(R.string.add),
                style = ArflixTypography.button,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceChip(
    label: String,
    active: Boolean,
    compact: Boolean = false
) {
    Text(
        text = label,
        style = if (compact) ArflixTypography.label else ArflixTypography.body,
        color = if (active) TextPrimary else TextSecondary,
        modifier = Modifier
            .background(
                if (active) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.06f),
                CircleShape
            )
            .border(
                width = 1.dp,
                color = if (active) Color.White.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.12f),
                shape = CircleShape
            )
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 3.dp else 5.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoveryActionButton(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusAccent = resolveAccentColor(fallback = Pink)
    Box(
        modifier = modifier
            .widthIn(min = if (label.length <= 5) 112.dp else 132.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> Color.Black.copy(alpha = 0.18f)
                    highlighted -> Color.Black.copy(alpha = 0.46f)
                    else -> Color.Black.copy(alpha = 0.36f)
                },
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.18f)
                    isFocused -> focusAccent
                    highlighted -> Color.White.copy(alpha = 0.74f)
                    else -> Color.White.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        val contentColor = when {
            !enabled -> TextSecondary.copy(alpha = 0.72f)
            else -> TextPrimary
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = ArflixTypography.button,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun normalizeCatalogDiscoveryUrl(url: String): String {
    return url.trim().trimEnd('/').lowercase()
}

@Composable
private fun sourceLabel(sourceType: CatalogSourceType): String {
    return when (sourceType) {
        CatalogSourceType.TRAKT -> "Trakt"
        CatalogSourceType.SIMKL -> "SIMKL"
        CatalogSourceType.MDBLIST -> "MDBList"
        CatalogSourceType.TMDB -> "TMDB"
        CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_source_builtin)
        CatalogSourceType.ADDON -> stringResource(R.string.settings_source_addon)
        CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_home_server)
        CatalogSourceType.YOUTUBE -> "YouTube"
    }
}

private fun formatCatalogDiscoveryDate(raw: String): String {
    return raw.substringBefore('T')
        .takeIf { it.length == 10 }
        ?: raw.replace('T', ' ').substringBefore('.').take(16)
}
