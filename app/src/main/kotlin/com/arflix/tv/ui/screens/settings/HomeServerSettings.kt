package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dns
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arflix.tv.R
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.HomeServerProblemReason
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.util.LocalDeviceType

/** What came back when a server was last asked; without a [problem] it can be used. */
internal data class HomeServerCheck(val problem: HomeServerProblemReason?)

/** The name to show for a server. */
internal val HomeServerConnection.title: String
    get() = displayName.ifBlank { serverName }.ifBlank { serverUrl }

/** [check] is null until the server has been asked. */
@Composable
internal fun serverState(connection: HomeServerConnection, check: HomeServerCheck?, checking: Boolean): SourceState {
    val libraries = connection.collections.count { it.enabled }
    val works = when (libraries) {
        0 -> stringResource(R.string.server_state_works)
        1 -> stringResource(R.string.server_state_one_library)
        else -> stringResource(R.string.server_state_libraries, libraries)
    }
    return when {
        checking || check == null -> SourceState(SourceTone.BUSY, stringResource(R.string.server_state_checking))
        check.problem == null -> SourceState(SourceTone.GOOD, works)
        else -> SourceState(
            SourceTone.ATTENTION,
            stringResource(
                when (check.problem) {
                    HomeServerProblemReason.SIGN_IN_EXPIRED -> R.string.server_state_sign_in
                    HomeServerProblemReason.UNREACHABLE -> R.string.server_state_no_answer
                    HomeServerProblemReason.REFUSED -> R.string.server_state_refused
                }
            ),
        )
    }
}

/** The kind of server, who is signed in and where it is. */
internal fun serverDetail(connection: HomeServerConnection): String = listOfNotNull(
    serverDraftOf(connection).brand.label.takeIf { connection.serverKind != HomeServerKind.UNKNOWN },
    connection.userName.takeIf { it.isNotBlank() },
    hostOf(connection.serverUrl).takeIf { it.isNotEmpty() && it != connection.title },
).joinToString(", ")

@Composable
internal fun HomeServerSettings(
    connections: List<HomeServerConnection>,
    checks: Map<String, HomeServerCheck>,
    isWorking: Boolean,
    focusedIndex: Int,
    onAdd: () -> Unit,
    onOpenMenu: (HomeServerConnection) -> Unit,
) {
    val addAbout = stringResource(R.string.server_add_about)
    if (LocalDeviceType.current.isTouchDevice()) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            MobileSettingsCategory(title = stringResource(R.string.home_servers)) {
                MobileSettingsRow(
                    icon = Icons.Default.Add,
                    title = stringResource(R.string.server_add),
                    subtitle = addAbout,
                    value = "",
                    isFocused = false,
                    showDivider = connections.isNotEmpty(),
                    onClick = onAdd,
                )
                connections.forEachIndexed { index, connection ->
                    MobileSourceRow(
                        name = connection.title,
                        state = serverState(connection, checks[connection.connectionId], isWorking),
                        onClick = { onOpenMenu(connection) },
                        icon = { SourceIcon(Icons.Default.Dns) },
                    )
                    if (index < connections.lastIndex) MobileSourceDivider()
                }
            }
        }
    } else {
        Column {
            SettingsRow(
                icon = Icons.Default.Add,
                title = stringResource(R.string.server_add),
                subtitle = addAbout,
                value = "",
                isFocused = focusedIndex == 0,
                onClick = onAdd,
                modifier = Modifier.settingsFocusSlot(0),
            )
            connections.forEachIndexed { index, connection ->
                Spacer(Modifier.height(10.dp))
                SourceRow(
                    name = connection.title,
                    state = serverState(connection, checks[connection.connectionId], isWorking),
                    focused = focusedIndex == index + 1,
                    onClick = { onOpenMenu(connection) },
                    modifier = Modifier.settingsFocusSlot(index + 1),
                    icon = { SourceIcon(Icons.Default.Dns) },
                )
            }
        }
    }
}
