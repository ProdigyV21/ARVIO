package com.arflix.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvVodSearchHit
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

/**
 * Results of a manual search in the Xtream playlist's VOD (#1218). The first
 * row edits the search; every other row is a playlist entry the user can link
 * to the title. Remote: Up/Down moves, OK picks, Back closes.
 */
@Composable
fun IptvVodSearchMenu(
    query: String,
    isSearching: Boolean,
    searched: Boolean,
    isLinking: Boolean,
    hits: List<IptvVodSearchHit>,
    onSearchAgain: () -> Unit,
    onPick: (IptvVodSearchHit) -> Unit,
    onDismiss: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    // Row 0 is "Search again", rows 1.. are the hits.
    var focusedIndex by remember(hits) { mutableIntStateOf(if (hits.isEmpty()) 0 else 1) }
    val rowCount = hits.size + 1
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    // The playlist name only helps when hits come from more than one playlist.
    val showProvider = hits.map { it.sourceId }.distinct().size > 1

    LaunchedEffect(Unit) {
        if (!isMobile) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(focusedIndex, rowCount) {
        listState.animateScrollToItem(focusedIndex.coerceIn(0, rowCount - 1))
    }
    BackHandler { onDismiss() }

    fun activate(index: Int) {
        if (isLinking) return
        if (index == 0) onSearchAgain() else hits.getOrNull(index - 1)?.let(onPick)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(60f)
            .background(Color.Black.copy(alpha = 0.6f))
            .then(
                if (isMobile) {
                    Modifier.clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { onDismiss() }
                } else {
                    Modifier
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (focusedIndex < rowCount - 1) focusedIndex++
                                    true
                                }
                                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                    activate(focusedIndex)
                                    true
                                }
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                else -> true
                            }
                        }
                }
            ),
        contentAlignment = if (isMobile) Alignment.BottomCenter else Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (isMobile) {
                        Modifier
                            .fillMaxWidth()
                            .background(BackgroundElevated, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { /* keep taps on the sheet from closing it */ }
                            .padding(top = 16.dp, bottom = 24.dp + LocalBottomBarHeight.current)
                            .padding(horizontal = 16.dp)
                    } else {
                        Modifier
                            .padding(top = 80.dp)
                            .width(560.dp)
                            .background(BackgroundElevated, RoundedCornerShape(8.dp))
                            .padding(20.dp)
                    }
                )
        ) {
            Text(
                text = stringResource(R.string.iptv_vod_search_title),
                style = ArflixTypography.sectionTitle,
                color = TextPrimary
            )
            Text(
                text = when {
                    isSearching -> stringResource(R.string.iptv_vod_search_searching)
                    searched && hits.isEmpty() -> stringResource(R.string.iptv_vod_search_none)
                    else -> stringResource(R.string.iptv_vod_search_pick)
                },
                style = ArflixTypography.body,
                color = TextSecondary,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(14.dp))
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 460.dp)
            ) {
                item(key = "search_again", contentType = "IptvVodSearchMenu.action") {
                    IptvVodSearchRow(
                        icon = Icons.Default.Search,
                        title = "${stringResource(R.string.iptv_vod_search_again)}: \"$query\"",
                        subtitle = null,
                        isBusy = isSearching,
                        isFocused = !isMobile && focusedIndex == 0,
                        onClick = {
                            focusedIndex = 0
                            activate(0)
                        }
                    )
                }
                itemsIndexed(
                    hits,
                    key = { _, hit -> "${hit.sourceId}|${hit.itemId}" },
                    contentType = { _, _ -> "IptvVodSearchMenu.hit" }
                ) { index, hit ->
                    val subtitle = listOfNotNull(
                        hit.year,
                        hit.providerName.takeIf { showProvider && it.isNotBlank() }
                    ).joinToString(" · ").ifBlank { null }
                    IptvVodSearchRow(
                        icon = Icons.Default.Link,
                        title = hit.name,
                        subtitle = subtitle,
                        isBusy = isLinking && focusedIndex == index + 1,
                        isFocused = !isMobile && focusedIndex == index + 1,
                        onClick = {
                            focusedIndex = index + 1
                            activate(index + 1)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun IptvVodSearchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    isBusy: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    val contentColor = if (isFocused) Color.Black else TextPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isFocused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .border(
                width = if (isFocused) 0.dp else 1.dp,
                color = if (isFocused) Color.Transparent else Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            )
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isFocused) Color.Black else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArflixTypography.body,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = ArflixTypography.caption,
                    color = if (isFocused) Color.Black.copy(alpha = 0.6f) else TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}
