package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.util.LocalDeviceType

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun HomeServerSettings(
    connections: List<HomeServerConnection>,
    isWorking: Boolean,
    isPlexWorking: Boolean,
    error: String?,
    focusedIndex: Int,
    onConnect: () -> Unit,
    onConnectPlex: () -> Unit,
    onEditConnection: (HomeServerConnection) -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val hasConnections = connections.isNotEmpty()

    if (isMobile) {
        // Mobile UI: use MobileSettingsCategory/MobileSettingsRow style
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_connections)) {
                MobileSettingsRow(
                    icon = Icons.Default.Cloud,
                    title = stringResource(R.string.settings_add_server),
                    subtitle = stringResource(R.string.settings_add_server_subtitle),
                    value = if (isWorking) stringResource(R.string.settings_working) else if (hasConnections) stringResource(R.string.settings_add_another) else "",
                    isFocused = false,
                    onClick = onConnect
                )
                MobileSettingsRow(
                    icon = Icons.Default.QrCode,
                    title = stringResource(R.string.settings_connect_with_code),
                    subtitle = stringResource(R.string.settings_connect_code_subtitle),
                    value = if (isPlexWorking) stringResource(R.string.settings_waiting) else "",
                    isFocused = false,
                    showDivider = hasConnections,
                    onClick = onConnectPlex
                )
                connections.forEachIndexed { index, connection ->
                    val libraries = connection.collections.count { it.enabled }
                    val description = listOfNotNull(
                        homeServerKindLabel(connection.serverKind).takeIf { it.isNotBlank() },
                        connection.userName.takeIf { it.isNotBlank() },
                        if (libraries > 0) stringResource(R.string.settings_collections_count, libraries) else null
                    ).joinToString("  |  ").ifBlank { connection.serverUrl }
                    MobileSettingsRow(
                        icon = Icons.Default.Cloud,
                        title = connection.displayName.ifBlank { connection.serverName }.ifBlank { connection.serverUrl },
                        subtitle = description,
                        value = "",
                        isFocused = false,
                        showDivider = index < connections.size - 1,
                        onClick = { onEditConnection(connection) }
                    )
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
                MobileSettingsRow(
                    icon = Icons.Default.Settings,
                    title = stringResource(R.string.settings_test_connection),
                    subtitle = if (!hasConnections) stringResource(R.string.settings_connect_server_first) else stringResource(R.string.settings_test_reach_servers),
                    value = "",
                    isFocused = false,
                    onClick = { if (hasConnections) onTest() }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Delete,
                    title = stringResource(R.string.settings_disconnect_all),
                    subtitle = if (!hasConnections) stringResource(R.string.settings_no_server_connected) else stringResource(R.string.settings_remove_all_servers),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { if (hasConnections) onDisconnect() }
                )
            }
            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = ArflixTypography.caption.copy(fontSize = 11.sp),
                    color = Color(0xFFFF6B6B),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    } else {
        // TV UI: existing layout
        Column {
            SettingsRow(
                icon = Icons.Default.Cloud,
                title = stringResource(R.string.settings_add_server),
                subtitle = stringResource(R.string.settings_add_server_subtitle),
                value = if (isWorking) stringResource(R.string.settings_working) else if (hasConnections) stringResource(R.string.settings_add_another) else stringResource(R.string.connect),
                isFocused = focusedIndex == 0,
                onClick = onConnect,
                modifier = Modifier.settingsFocusSlot(0)
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_connect_with_code),
                description = stringResource(R.string.settings_connect_code_description),
                actionLabel = if (isPlexWorking) stringResource(R.string.settings_waiting) else stringResource(R.string.settings_code),
                isFocused = focusedIndex == 1,
                onClick = onConnectPlex,
                modifier = Modifier.settingsFocusSlot(1)
            )

            connections.forEachIndexed { index, connection ->
                Spacer(modifier = Modifier.height(16.dp))
                val libraries = connection.collections.count { it.enabled }
                val description = listOfNotNull(
                    homeServerKindLabel(connection.serverKind).takeIf { it.isNotBlank() },
                    connection.userName.takeIf { it.isNotBlank() },
                    if (libraries > 0) stringResource(R.string.settings_collections_count, libraries) else null
                ).joinToString("  |  ").ifBlank { connection.serverUrl }

                SettingsActionRow(
                    title = connection.displayName.ifBlank { connection.serverName }.ifBlank { connection.serverUrl },
                    description = description,
                    actionLabel = stringResource(R.string.settings_change),
                    isFocused = focusedIndex == index + 2,
                    onClick = { onEditConnection(connection) },
                    modifier = Modifier.settingsFocusSlot(index + 2)
                )
            }

            val testIndex = connections.size + 2
            val disconnectIndex = connections.size + 3

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_test_connection),
                description = if (!hasConnections) stringResource(R.string.settings_connect_server_first) else stringResource(R.string.settings_test_reach_servers),
                actionLabel = if (isWorking) stringResource(R.string.settings_working) else stringResource(R.string.settings_test),
                isFocused = focusedIndex == testIndex,
                onClick = { if (hasConnections) onTest() },
                modifier = Modifier.settingsFocusSlot(testIndex)
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_disconnect_all),
                description = if (!hasConnections) stringResource(R.string.settings_no_server_connected) else stringResource(R.string.settings_remove_all_servers),
                actionLabel = stringResource(R.string.settings_remove),
                isFocused = focusedIndex == disconnectIndex,
                onClick = { if (hasConnections) onDisconnect() },
                modifier = Modifier.settingsFocusSlot(disconnectIndex)
            )

            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = error,
                    style = ArflixTypography.caption,
                    color = Color(0xFFFF6B6B)
                )
            }
        }
    }
}

@Composable
private fun homeServerKindLabel(kind: HomeServerKind): String {
    return when (kind) {
        HomeServerKind.JELLYFIN,
        HomeServerKind.EMBY,
        HomeServerKind.PLEX -> stringResource(R.string.settings_media_server)
        HomeServerKind.UNKNOWN -> ""
    }
}
