package com.arflix.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

@Composable
internal fun UpdateActionButton(
    label: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true
) {
    val accent = resolveAccentColor(fallback = Pink)
    val background = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        highlighted -> accent.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val textColor = when {
        !enabled -> TextSecondary.copy(alpha = 0.6f)
        highlighted -> Color.White
        isFocused -> TextPrimary
        else -> TextSecondary
    }
    val borderColor = when {
        !enabled -> Color.White.copy(alpha = 0.1f)
        isFocused -> accent
        highlighted -> accent.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.12f)
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background, RoundedCornerShape(12.dp))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = ArflixTypography.button,
            color = textColor
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AccountsSettings(
    rows: List<Int>,
    isCloudAuthenticated: Boolean,
    cloudEmail: String?,
    cloudHint: String?,
    isTraktAuthenticated: Boolean,
    isMdbListConnected: Boolean,
    onConnectMdbList: () -> Unit,
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit,
    isSimklConnected: Boolean = false,
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onToggleWeTrakr: () -> Unit = {},
    trackingUiState: SettingsUiState,
    onTrackingReadMode: (
        com.arflix.tv.data.repository.sync.TrackingFeature,
        com.arflix.tv.data.repository.sync.TrackingReadMode
    ) -> Unit,
    onTrackingWriteTarget: (com.arflix.tv.data.repository.sync.SyncProvider, Boolean) -> Unit,
    isForceCloudSyncing: Boolean,
    lastCloudSyncStatus: String?,
    diagnosticsSharingEnabled: Boolean,
    usageStatisticsEnabled: Boolean,
    isSelfUpdateSupported: Boolean,
    updateStatus: com.arflix.tv.updater.UpdateStatus,
    focusedIndex: Int,
    onConnectCloud: () -> Unit,
    onDisconnectCloud: () -> Unit,
    onConnectTrakt: () -> Unit,
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit,
    onForceCloudSync: () -> Unit,
    onForceTraktSync: () -> Unit = {},
    onSwitchProfile: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    quietUpdateNotifications: Boolean = false,
    onQuietUpdateNotificationsToggle: (Boolean) -> Unit = {},
    onDiagnosticsSharingToggle: (Boolean) -> Unit,
    onUsageStatisticsToggle: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDataDeletion: () -> Unit,
    onOpenCredits: () -> Unit,
    onSkipProfileSelectionToggle: (Boolean) -> Unit
) {
    Column {
        rows.forEachIndexed { index, rowId ->
            if (index > 0) Spacer(modifier = Modifier.height(16.dp))
            SettingsRecomposeScope {
                when (rowId) {
                    0 -> {
                        AccountRow(
                            name = stringResource(R.string.settings_arvio_cloud),
                            description = cloudEmail ?: stringResource(R.string.settings_cloud_account_desc),
                            isConnected = isCloudAuthenticated,
                            isWorking = false,
                            authCode = null,
                            authUrl = null,
                            isFocused = focusedIndex == index,
                            onConnect = {
                                onConnectCloud()
                            },
                            onDisconnect = onDisconnectCloud,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = cloudHint
                        )
                    }
                    ACCOUNT_PROFILE_PICKER_ROW -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.skip_profile),
                            subtitle = stringResource(R.string.skip_profile_desc),
                            isEnabled = trackingUiState.skipProfileSelection,
                            isFocused = focusedIndex == index,
                            onToggle = onSkipProfileSelectionToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    1 -> {
                        // Trakt.tv
                        AccountRow(
                            name = "Trakt.tv",
                            description = when {
                                trackingUiState.traktReconnectRequired -> stringResource(R.string.trakt_reconnect_required)
                                isTraktAuthenticated && trackingUiState.traktUnavailable -> stringResource(R.string.trakt_session_unavailable)
                                isTraktAuthenticated && !trackingUiState.traktUsername.isNullOrBlank() ->
                                    stringResource(R.string.settings_connected_as, "@${trackingUiState.traktUsername}")
                                else -> stringResource(R.string.settings_trakt_desc)
                            },
                            isConnected = isTraktAuthenticated,
                            isWorking = trackingUiState.isTraktAuthStarting || trackingUiState.isTraktPolling,
                            authCode = trackingUiState.traktCode?.userCode,
                            authUrl = trackingUiState.traktCode?.verificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isTraktPolling) onCancelTrakt() else onConnectTrakt() },
                            onDisconnect = onDisconnectTrakt,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null  // Don't show expiration - Trakt tokens auto-refresh
                        )
                    }
                    2 -> {
                        // MDBList (per-profile alternative to Trakt)
                        AccountRow(
                            name = stringResource(R.string.mdblist_account),
                            description = when {
                                isMdbListConnected && trackingUiState.mdbListReconnectRequired -> stringResource(R.string.mdblist_reconnect_required)
                                isMdbListConnected && trackingUiState.mdbListUnavailable -> stringResource(R.string.mdblist_session_unavailable)
                                isMdbListConnected && !trackingUiState.mdbListUsername.isNullOrBlank() ->
                                    stringResource(R.string.settings_connected_as, "@${trackingUiState.mdbListUsername}")
                                else -> stringResource(R.string.settings_mdblist_tagline)
                            },
                            isConnected = isMdbListConnected && !trackingUiState.mdbListReconnectRequired,
                            isWorking = trackingUiState.mdbListConnecting || trackingUiState.isMdbListPolling,
                            authCode = trackingUiState.mdbListCode,
                            authUrl = trackingUiState.mdbListUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isMdbListPolling) onCancelMdbList() else onConnectMdbList() },
                            onDisconnect = onDisconnectMdbList,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null
                        )
                    }
                    3 -> {
                        // Simkl (per-profile alternative to Trakt)
                        AccountRow(
                            name = "Simkl",
                            description = stringResource(R.string.settings_simkl_tagline),
                            isConnected = isSimklConnected,
                            isWorking = trackingUiState.isSimklAuthStarting || trackingUiState.isSimklPolling,
                            authCode = trackingUiState.simklUserCode,
                            authUrl = trackingUiState.simklVerificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isSimklPolling) onCancelSimkl() else onConnectSimkl() },
                            onDisconnect = onDisconnectSimkl,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null
                        )
                    }
                    4 -> {
                        AccountRow(
                            name = "WeTrakr",
                            description = stringResource(R.string.settings_wetrakr_tagline),
                            isConnected = trackingUiState.isWeTrakrConnected,
                            isWorking = trackingUiState.weTrakrBusy,
                            authCode = trackingUiState.weTrakrCode?.userCode,
                            authUrl = trackingUiState.weTrakrCode?.verificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = onToggleWeTrakr,
                            onDisconnect = onToggleWeTrakr,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    5 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_watchlist_source),
                            description = stringResource(R.string.settings_routing_watchlist_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingWatchlistReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                                    nextTrackingMode(trackingUiState.trackingWatchlistReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    6 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_continue_source),
                            description = stringResource(R.string.settings_routing_continue_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingContinueReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                                    nextTrackingMode(trackingUiState.trackingContinueReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    7 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_watched_source),
                            description = stringResource(R.string.settings_routing_watched_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingWatchedReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                                    nextTrackingMode(trackingUiState.trackingWatchedReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    8 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_routing_update_trakt),
                            subtitle = stringResource(if (isTraktAuthenticated) R.string.settings_routing_update_trakt_on else R.string.settings_routing_update_trakt_off),
                            isEnabled = isTraktAuthenticated && trackingUiState.trackingWriteToTrakt,
                            isFocused = focusedIndex == index,
                            onToggle = { enabled -> if (isTraktAuthenticated) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.TRAKT, enabled) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    9 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_routing_update_simkl),
                            subtitle = stringResource(if (isSimklConnected) R.string.settings_routing_update_simkl_on else R.string.settings_routing_update_simkl_off),
                            isEnabled = isSimklConnected && trackingUiState.trackingWriteToSimkl,
                            isFocused = focusedIndex == index,
                            onToggle = { enabled -> if (isSimklConnected) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.SIMKL, enabled) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    10 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_wetrakr_update),
                            subtitle = stringResource(if (trackingUiState.isWeTrakrConnected) R.string.settings_routing_update_wetrakr_on else R.string.settings_routing_update_wetrakr_off),
                            isEnabled = trackingUiState.isWeTrakrConnected && trackingUiState.trackingWriteToWeTrakr,
                            isFocused = focusedIndex == index,
                            onToggle = { if (trackingUiState.isWeTrakrConnected) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, it) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    13 -> {
                        // Discord RPC
                        val context = LocalContext.current
                        val isDiscordLoggedIn by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.collectAsStateWithLifecycle(initialValue = false)
                        val discordUsername by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.usernameFlow.collectAsStateWithLifecycle(initialValue = null)
                        val isDiscordSupported = com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported
                        AccountRow(
                            name = "Discord Rich Presence",
                            description = when {
                                !isDiscordSupported -> stringResource(R.string.discord_not_included_in_build)
                                isDiscordLoggedIn && !discordUsername.isNullOrBlank() -> stringResource(R.string.settings_connected_as, discordUsername.orEmpty())
                                else -> ""
                            },
                            isConnected = isDiscordLoggedIn,
                            isWorking = false,
                            isEnabled = isDiscordSupported,
                            isFocused = focusedIndex == index,
                            onConnect = {
                                com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                            },
                            onDisconnect = {
                                com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    14 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.force_cloud_sync),
                            description = if (isForceCloudSyncing) {
                                stringResource(R.string.settings_sync_local_cloud_now)
                            } else if (!lastCloudSyncStatus.isNullOrBlank()) {
                                lastCloudSyncStatus
                            } else if (isCloudAuthenticated) {
                                stringResource(R.string.settings_upload_restore_now)
                            } else {
                                stringResource(R.string.settings_signin_to_force_sync)
                            },
                            actionLabel = if (isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                            isFocused = focusedIndex == index,
                            onClick = { if (!isForceCloudSyncing) onForceCloudSync() },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    15 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_force_trakt_sync),
                            description = if (trackingUiState.isSyncing) {
                                stringResource(R.string.settings_syncing_trakt_now)
                            } else {
                                stringResource(R.string.settings_force_trakt_sync_desc)
                            },
                            actionLabel = if (trackingUiState.isSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                            isFocused = focusedIndex == index,
                            onClick = { if (!trackingUiState.isSyncing) onForceTraktSync() },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    16 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.app_update),
                            description = when {
                                !isSelfUpdateSupported -> stringResource(R.string.settings_update_managed_play)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall -> stringResource(R.string.settings_update_ready_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing && updateStatus.preparing != null ->
                                    stringResource(R.string.update_msg_preparing_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing ->
                                    stringResource(R.string.update_msg_android_installing)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Checking -> stringResource(R.string.settings_update_checking)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_update_available_format, updateStatus.update.title.ifBlank { updateStatus.update.tag })
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Success -> stringResource(R.string.settings_update_latest)
                                else -> stringResource(R.string.settings_update_check_releases)
                            },
                            actionLabel = when {
                                !isSelfUpdateSupported -> stringResource(R.string.settings_badge_play)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall -> stringResource(R.string.settings_badge_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing && updateStatus.preparing != null ->
                                    "${((updateStatus.preparing ?: 0f) * 100).toInt()}%"
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Checking -> stringResource(R.string.settings_badge_checking)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_badge_update)
                                else -> stringResource(R.string.settings_badge_check)
                            },
                            isFocused = focusedIndex == index,
                            onClick = {
                                if (updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall) onInstallUpdate() else onCheckUpdates()
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    17 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_quiet_update_notifications),
                            subtitle = stringResource(R.string.settings_quiet_update_notifications_desc),
                            isEnabled = quietUpdateNotifications,
                            isFocused = focusedIndex == index,
                            onToggle = onQuietUpdateNotificationsToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    18 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_diagnostics_sharing),
                            subtitle = stringResource(R.string.settings_diagnostics_sharing_desc),
                            isEnabled = diagnosticsSharingEnabled,
                            isFocused = focusedIndex == index,
                            onToggle = onDiagnosticsSharingToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    19 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_privacy_policy),
                            description = stringResource(R.string.settings_privacy_policy_desc),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenPrivacy,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    20 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_account_data_deletion),
                            description = stringResource(R.string.settings_account_data_deletion_desc),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenDataDeletion,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    21 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.about_credits),
                            description = stringResource(R.string.about_credits_description),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenCredits,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    22 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_usage_statistics),
                            subtitle = stringResource(R.string.settings_usage_statistics_desc),
                            isEnabled = usageStatisticsEnabled,
                            isFocused = focusedIndex == index,
                            onToggle = onUsageStatisticsToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountActionRow(
    title: String,
    description: String,
    actionLabel: String,
    isEnabled: Boolean,
    isFocused: Boolean
) {
    val focusRingColor = resolveAccentColor(fallback = Pink)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) focusRingColor else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (description.isNotEmpty()) {
                Text(
                    text = description,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .background(
                    if (isEnabled) Pink.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f),
                    CircleShape
                )
                .border(
                    1.dp,
                    if (isEnabled) Pink.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.15f),
                    CircleShape
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = actionLabel.uppercase(),
                style = ArflixTypography.label.copy(fontSize = 11.sp, letterSpacing = 0.5.sp),
                color = if (isEnabled) Pink else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingsActionRow(
    title: String,
    description: String,
    actionLabel: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsRow(
        title = title,
        subtitle = description,
        value = actionLabel,
        isFocused = isFocused,
        onClick = onClick,
        modifier = modifier
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AccountDisconnectConfirmDialog(
    title: String,
    description: String,
    confirmLabel: String = stringResource(R.string.settings_disconnect),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var focusedButton by remember { mutableIntStateOf(0) } // 0 = cancel, 1 = disconnect
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // onPreviewKeyEvent on the root Box fires for ANY focused child (Cancel button,
    // Disconnect button, or the Box itself). This is intentional: it intercepts key
    // events BEFORE clickable children can handle them, preventing the Cancel button
    // from firing via its own clickable when the user presses OK/Enter to open the dialog.
    BackHandler {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> { onDismiss(); true }
                    Key.DirectionLeft  -> { focusedButton = if (isRtl) 1 else 0; true }
                    Key.DirectionRight -> { focusedButton = if (isRtl) 0 else 1; true }
                    Key.Enter, Key.DirectionCenter -> {
                        if (focusedButton == 0) onDismiss() else onConfirm()
                        true
                    }
                    else -> false
                }
            }
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .background(BackgroundElevated, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 0) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 0) 2.dp else 0.dp,
                            color = if (focusedButton == 0) Color.White.copy(alpha = 0.5f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onDismiss() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.cancel).uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 1) Pink.copy(alpha = 0.3f) else Pink.copy(alpha = 0.12f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 1) 2.dp else 1.dp,
                            color = if (focusedButton == 1) Pink else Pink.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onConfirm() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel.uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = Pink
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountRow(
    name: String,
    description: String,
    isConnected: Boolean,
    isWorking: Boolean = false,
    isEnabled: Boolean = true,
    authCode: String? = null,
    authUrl: String? = null,
    isFocused: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    expirationText: String? = null
) {
    val foreground = TextPrimary
    val secondary = TextSecondary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isEnabled) {
                if (isConnected) onDisconnect() else onConnect()
            }
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(8.dp)
            )
            .settingsFocusOutline(isFocused)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (description.isNotEmpty()) {
                    Text(
                        text = description,
                        style = ArflixTypography.caption.copy(fontSize = 13.sp),
                        color = secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))

            if (isConnected) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).background(SuccessGreen, androidx.compose.foundation.shape.CircleShape))
                    Text(
                        text = stringResource(R.string.connected),
                        style = ArflixTypography.body.copy(fontSize = 13.sp),
                        color = foreground,
                        maxLines = 1
                    )
                }
            } else if (isWorking) {
                LoadingIndicator(
                    color = foreground,
                    size = 24.dp,
                    strokeWidth = 2.dp
                )
            } else if (isEnabled) {
                    Text(
                        text = stringResource(R.string.connect),
                        style = ArflixTypography.body.copy(fontSize = 13.sp),
                        color = foreground,
                        maxLines = 1
                    )
            } else {
                Text(
                    text = stringResource(R.string.unavailable),
                    style = ArflixTypography.body.copy(fontSize = 13.sp),
                    color = secondary,
                    maxLines = 1
                )
            }
        }

        // Show expiration date when connected
        if (isConnected && expirationText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = expirationText,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary.copy(alpha = 0.7f)
            )
        }

        // Show auth code when polling
        if (!isConnected && isWorking && !authCode.isNullOrBlank() && !authUrl.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.settings_go_to, authUrl),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.enter_code),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = secondary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .background(foreground.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = authCode,
                        style = ArflixTypography.label,
                        color = foreground
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.loading_label),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary.copy(alpha = 0.7f)
            )
        }
    }
}
