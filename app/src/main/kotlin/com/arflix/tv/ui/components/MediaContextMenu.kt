package com.arflix.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R

/**
 * Context menu for media cards on home screen
 * Triggered by long press or Menu button
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MediaContextMenu(
    isVisible: Boolean,
    title: String,
    /** TV: the title itself and its logo, for the header, and where its card is on screen. */
    item: com.arflix.tv.data.model.MediaItem? = null,
    logoUrl: String? = null,
    cardBounds: () -> androidx.compose.ui.geometry.Rect? = { null },
    isInWatchlist: Boolean,
    isWatched: Boolean,
    isContinueWatching: Boolean = false,
    onPlay: () -> Unit,
    onViewDetails: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatched: () -> Unit,
    onRemoveFromContinueWatching: (() -> Unit)? = null,
    // Shown when a service with personal lists (Trakt, MDBList) is connected.
    onAddToList: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val menuItems = buildList {
        add(MediaMenuItem(
            icon = Icons.Default.PlayArrow,
            labelRes = R.string.play,
            action = onPlay
        ))
        add(MediaMenuItem(
            icon = Icons.Default.Info,
            labelRes = R.string.details,
            action = onViewDetails
        ))
        add(MediaMenuItem(
            icon = if (isInWatchlist) Icons.Default.Remove else Icons.Default.Add,
            labelRes = if (isInWatchlist) R.string.remove_from_watchlist else R.string.add_to_watchlist,
            action = onToggleWatchlist
        ))
        if (onAddToList != null) {
            add(MediaMenuItem(
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                labelRes = R.string.list_add_to,
                action = onAddToList
            ))
        }
        add(MediaMenuItem(
            icon = if (isWatched) Icons.Default.Visibility else Icons.Default.Check,
            labelRes = if (isWatched) R.string.unwatched else R.string.watched,
            action = onToggleWatched
        ))
        // Add "Remove from Continue Watching" only when applicable
        if (isContinueWatching && onRemoveFromContinueWatching != null) {
            add(MediaMenuItem(
                icon = Icons.Default.Close,
                labelRes = R.string.delete,
                action = onRemoveFromContinueWatching
            ))
        }
    }

    BackHandler(enabled = isVisible) {
        onDismiss()
    }

    if (!isMobile) {
        com.arflix.tv.ui.screens.home.HomeCardMenu(
            isVisible = isVisible,
            title = title,
            item = item,
            logoUrl = logoUrl,
            cardBounds = cardBounds,
            menuItems = menuItems,
            onDismiss = onDismiss
        )
    } else {
        // --- Mobile layout: bottom-sheet style menu ---
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(50f)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    ) { onDismiss() }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.key == Key.Back || event.key == Key.Escape)) {
                            onDismiss()
                            true
                        } else false
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = isVisible,
                    enter = slideInVertically(initialOffsetY = { it }),
                    exit = slideOutVertically(targetOffsetY = { it })
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                BackgroundElevated,
                                RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                            )
                            .clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) { /* consume click so backdrop handler doesn't fire */ }
                            // The mobile bottom bar is drawn over the screen; without its height
                            // the last entries ("Watched", and "Remove" on Continue Watching) sit behind it.
                            .padding(top = 16.dp, bottom = 24.dp + LocalBottomBarHeight.current)
                    ) {
                        // Drag handle indicator
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(36.dp)
                                .height(4.dp)
                                .background(
                                    Color.White.copy(alpha = 0.2f),
                                    RoundedCornerShape(8.dp)
                                )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Title
                        Text(
                            text = title,
                            style = ArflixTypography.sectionTitle,
                            color = TextPrimary,
                            maxLines = 2,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Divider
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.08f))
                        )

                        // Menu items
                        menuItems.forEachIndexed { index, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        item.action()
                                        onDismiss()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = stringResource(item.labelRes),
                                    style = ArflixTypography.body,
                                    color = TextPrimary
                                )
                            }
                            // Subtle divider between items (not after last)
                            if (index < menuItems.size - 1) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .height(1.dp)
                                        .background(Color.White.copy(alpha = 0.05f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class MediaMenuItem(
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    val action: () -> Unit
)
