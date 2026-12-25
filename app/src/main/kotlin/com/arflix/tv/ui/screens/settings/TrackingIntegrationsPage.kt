package com.arflix.tv.ui.screens.settings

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

// ========== Tracking Integrations Mobile Sub-Page ==========

/**
 * Full Tracking Integrations sub-page rendered inside MobileSettingsSubPage.
 * Uses standard MobileSettingsCategory blocks matching the rest of the settings UI.
 */
@Composable
internal fun TrackingIntegrationsPage(
    uiState: SettingsUiState,
    onConnectTrakt: () -> Unit,
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit,
    onConnectMdbList: () -> Unit = {},
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit,
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onToggleWeTrakr: () -> Unit = {},
    onReadMode: (
        com.arflix.tv.data.repository.sync.TrackingFeature,
        com.arflix.tv.data.repository.sync.TrackingReadMode
    ) -> Unit = { _, _ -> },
    onWriteTarget: (com.arflix.tv.data.repository.sync.SyncProvider, Boolean) -> Unit = { _, _ -> },
    onForceSync: () -> Unit = {}
) {
    var showMdbListDisconnectConfirm by remember { mutableStateOf(false) }
    var showTraktDisconnectConfirm by remember { mutableStateOf(false) }
    if (showMdbListDisconnectConfirm) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.mdblist_disconnect_confirm_title),
            description = stringResource(R.string.mdblist_disconnect_confirm_desc),
            onConfirm = {
                showMdbListDisconnectConfirm = false
                onDisconnectMdbList()
            },
            onDismiss = { showMdbListDisconnectConfirm = false }
        )
    }
    if (showTraktDisconnectConfirm) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_trakt_disconnect_confirm_title),
            description = stringResource(R.string.settings_trakt_disconnect_confirm_desc),
            onConfirm = {
                showTraktDisconnectConfirm = false
                onDisconnectTrakt()
            },
            onDismiss = { showTraktDisconnectConfirm = false }
        )
    }

    val activeProviders = buildList {
        if (uiState.isTraktAuthenticated) add("Trakt")
        if (uiState.isMdbListConnected) add("MDBList")
        if (uiState.isSimklConnected) add("Simkl")
        if (uiState.isWeTrakrConnected) add("WeTrakr")
    }
    val activeProvider = if (activeProviders.isNotEmpty()) {
        activeProviders.joinToString(", ")
    } else {
        stringResource(R.string.settings_tracking_none)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Section 1: SYNC STATS (2x2 grid with BackgroundElevated chips)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.settings_tracking_section_stats),
                style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
                color = TextSecondary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_movies),
                        value = if (uiState.syncedMovies > 0) uiState.syncedMovies.toString() else "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_episodes),
                        value = if (uiState.syncedEpisodes > 0) uiState.syncedEpisodes.toString() else "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_provider),
                        value = activeProvider,
                        modifier = Modifier.weight(1f)
                    )
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_last_sync),
                        value = uiState.lastSyncTime ?: "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
            MobileSettingsRow(
                icon = Icons.Default.Sync,
                title = stringResource(R.string.settings_force_trakt_sync),
                subtitle = if (uiState.isSyncing) {
                    stringResource(R.string.settings_syncing_trakt_now)
                } else {
                    stringResource(R.string.settings_force_trakt_sync_desc)
                },
                value = if (uiState.isSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                isFocused = false,
                showDivider = false,
                onClick = { if (!uiState.isSyncing) onForceSync() }
            )
        }

        // Section 2: SERVICES
        MobileSettingsCategory(title = stringResource(R.string.settings_tracking_section_services)) {
            // Trakt
            TrackingServiceRow(
                iconRes = R.drawable.ic_trakt,
                title = "Trakt",
                tagline = stringResource(when {
                    uiState.traktReconnectRequired -> R.string.trakt_reconnect_required
                    uiState.isTraktAuthenticated && uiState.traktUnavailable -> R.string.trakt_session_unavailable
                    else -> R.string.settings_trakt_tagline
                }),
                isConnected = uiState.isTraktAuthenticated,
                isWorking = uiState.isTraktPolling || uiState.isTraktAuthStarting,
                connectedAs = uiState.traktUsername,
                showDivider = true,
                onConnect = {
                    if (uiState.isTraktPolling) {
                        onCancelTrakt()
                    } else {
                        onConnectTrakt()
                    }
                },
                onDisconnect = { showTraktDisconnectConfirm = true }
            )

            // MDBList
            TrackingServiceRow(
                iconRes = R.drawable.ic_mdblist,
                title = "MDBList",
                tagline = stringResource(when {
                    uiState.isMdbListConnected && uiState.mdbListReconnectRequired -> R.string.mdblist_reconnect_required
                    uiState.isMdbListConnected && uiState.mdbListUnavailable -> R.string.mdblist_session_unavailable
                    else -> R.string.settings_mdblist_tagline
                }),
                isConnected = uiState.isMdbListConnected && !uiState.mdbListReconnectRequired,
                isWorking = uiState.mdbListConnecting || uiState.isMdbListPolling,
                connectedAs = if (uiState.isMdbListConnected) (uiState.mdbListUsername ?: stringResource(R.string.connected)) else null,
                showDivider = true,
                onConnect = {
                    if (uiState.isMdbListPolling) {
                        onCancelMdbList()
                    } else {
                        onConnectMdbList()
                    }
                },
                onDisconnect = { showMdbListDisconnectConfirm = true }
            )

            // Simkl
            TrackingServiceRow(
                iconRes = R.drawable.ic_simkl,
                title = "Simkl",
                tagline = stringResource(R.string.settings_simkl_tagline),
                isConnected = uiState.isSimklConnected,
                isWorking = uiState.isSimklAuthStarting || uiState.isSimklPolling,
                connectedAs = if (uiState.isSimklConnected) (uiState.simklUsername ?: stringResource(R.string.connected)) else null,
                comingSoon = false,
                showDivider = true,
                onConnect = {
                    if (uiState.isSimklPolling || uiState.isSimklConnected) {
                        onCancelSimkl()
                    } else {
                        onConnectSimkl()
                    }
                },
                onDisconnect = onDisconnectSimkl
            )

            // WeTrakr
            TrackingServiceRow(
                iconRes = R.drawable.ic_wetrakr,
                title = "WeTrakr",
                tagline = stringResource(R.string.settings_wetrakr_tagline),
                isConnected = uiState.isWeTrakrConnected,
                isWorking = uiState.weTrakrBusy,
                connectedAs = null,
                comingSoon = false,
                showDivider = false,
                onConnect = onToggleWeTrakr,
                onDisconnect = onToggleWeTrakr
            )
        }

        if (uiState.isTraktAuthenticated || uiState.isSimklConnected || uiState.isMdbListConnected || uiState.isWeTrakrConnected) {
            MobileSettingsCategory(title = stringResource(R.string.settings_data_routing)) {
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_watchlist_source),
                    value = trackingModeLabel(uiState.trackingWatchlistReadMode),
                    showDivider = true,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                            nextTrackingMode(uiState.trackingWatchlistReadMode, uiState)
                        )
                    }
                )
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_continue_source),
                    value = trackingModeLabel(uiState.trackingContinueReadMode),
                    showDivider = true,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                            nextTrackingMode(uiState.trackingContinueReadMode, uiState)
                        )
                    }
                )
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_watched_source),
                    value = trackingModeLabel(uiState.trackingWatchedReadMode),
                    showDivider = uiState.isTraktAuthenticated || uiState.isSimklConnected || uiState.isWeTrakrConnected,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                            nextTrackingMode(uiState.trackingWatchedReadMode, uiState)
                        )
                    }
                )
                if (uiState.isTraktAuthenticated) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_routing_update_trakt),
                        value = stringResource(if (uiState.trackingWriteToTrakt) R.string.on else R.string.off),
                        showDivider = uiState.isSimklConnected || uiState.isWeTrakrConnected,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.TRAKT,
                                !uiState.trackingWriteToTrakt
                            )
                        }
                    )
                }
                if (uiState.isSimklConnected) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_routing_update_simkl),
                        value = stringResource(if (uiState.trackingWriteToSimkl) R.string.on else R.string.off),
                        showDivider = uiState.isWeTrakrConnected,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.SIMKL,
                                !uiState.trackingWriteToSimkl
                            )
                        }
                    )
                }
                if (uiState.isWeTrakrConnected) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_wetrakr_update),
                        value = stringResource(if (uiState.trackingWriteToWeTrakr) R.string.on else R.string.off),
                        showDivider = false,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR,
                                !uiState.trackingWriteToWeTrakr
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun trackingModeLabel(mode: com.arflix.tv.data.repository.sync.TrackingReadMode): String = when (mode) {
    com.arflix.tv.data.repository.sync.TrackingReadMode.BOTH -> "Trakt + Simkl"
    com.arflix.tv.data.repository.sync.TrackingReadMode.TRAKT -> "Trakt"
    com.arflix.tv.data.repository.sync.TrackingReadMode.SIMKL -> "Simkl"
    com.arflix.tv.data.repository.sync.TrackingReadMode.WETRAKR -> "WeTrakr"
    com.arflix.tv.data.repository.sync.TrackingReadMode.MDBLIST -> "MDBList"
    com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO -> stringResource(R.string.settings_tracking_mode_automatic)
}

internal fun nextTrackingMode(
    current: com.arflix.tv.data.repository.sync.TrackingReadMode,
    state: SettingsUiState
): com.arflix.tv.data.repository.sync.TrackingReadMode {
    val choices = buildList {
        if (state.isTraktAuthenticated && state.isSimklConnected) {
            add(com.arflix.tv.data.repository.sync.TrackingReadMode.BOTH)
        }
        if (state.isTraktAuthenticated) add(com.arflix.tv.data.repository.sync.TrackingReadMode.TRAKT)
        if (state.isSimklConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.SIMKL)
        if (state.isWeTrakrConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.WETRAKR)
        if (state.isMdbListConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.MDBLIST)
    }.distinct()
    if (choices.isEmpty()) return com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO
    val index = choices.indexOf(current)
    return choices[(index + 1).mod(choices.size)]
}

@Composable
private fun TrackingRoutingRow(
    title: String,
    value: String,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 15.sp),
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = value,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = Pink
            )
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

@Composable
internal fun TrackingStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BackgroundElevated)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = value,
            style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary
        )
    }
}

@Composable
private fun TrackingServiceRow(
    @androidx.annotation.DrawableRes iconRes: Int,
    title: String,
    tagline: String,
    isConnected: Boolean,
    isWorking: Boolean,
    connectedAs: String?,
    comingSoon: Boolean = false,
    showDivider: Boolean = true,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val rowAlpha = if (comingSoon) 0.5f else 1f

    Column(modifier = Modifier.alpha(rowAlpha)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!comingSoon && !isWorking) {
                        Modifier.clickable { if (isConnected) onDisconnect() else onConnect() }
                    } else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = title,
                        style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                        color = TextPrimary
                    )
                    Text(
                        text = tagline,
                        style = ArflixTypography.caption.copy(fontSize = 13.sp),
                        color = TextSecondary
                    )
                    if (isConnected && !connectedAs.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.settings_connected_as, "@$connectedAs"),
                            style = ArflixTypography.caption.copy(fontSize = 12.sp),
                            color = TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            val statusText = when {
                comingSoon -> stringResource(R.string.settings_coming_soon)
                isWorking -> stringResource(R.string.settings_connecting)
                isConnected -> stringResource(R.string.connected)
                else -> stringResource(R.string.connect)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isConnected) Box(Modifier.size(6.dp).background(SuccessGreen, androidx.compose.foundation.shape.CircleShape))
                Text(
                    text = statusText,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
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
