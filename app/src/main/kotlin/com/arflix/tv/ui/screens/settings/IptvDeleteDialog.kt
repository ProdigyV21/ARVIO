package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.ui.screens.tv.live.ignoreHeldOk
import com.arflix.tv.ui.theme.MotionDialog

/** IPTV sources the person asked to delete, waiting for a yes. */
internal data class IptvDeleteRequest(
    val playlistIds: Set<String> = emptySet(),
    val portalIds: Set<String> = emptySet(),
    val everything: Boolean = false,
) {
    val isEmpty: Boolean get() = !everything && playlistIds.isEmpty() && portalIds.isEmpty()

    /** The name to ask about when this is a single source. */
    fun singleName(playlists: List<IptvPlaylistEntry>, portals: List<StalkerPortalEntry>): String? {
        if (everything || playlistIds.size + portalIds.size != 1) return null
        return playlists.firstOrNull { it.id in playlistIds }?.name ?: portals.firstOrNull { it.id in portalIds }?.name
    }
}

/** Asks before IPTV sources are deleted; a list with its login is a lot of typing with a remote. */
@Composable
internal fun IptvDeleteDialogHost(viewModel: SettingsViewModel) {
    val request by viewModel.iptvDeleteRequest.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val asked = request ?: return
    val name = asked.singleName(uiState.iptvPlaylists, uiState.iptvStalkerPortals)?.takeIf { it.isNotBlank() }
    MotionDialog(
        onDismissRequest = viewModel::cancelIptvDelete,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // The press on Delete that opened this must not answer it.
        Box(Modifier.fillMaxSize().ignoreHeldOk()) {
            AccountDisconnectConfirmDialog(
                title = when {
                    asked.everything -> stringResource(R.string.tv_remove_all_title)
                    name != null -> stringResource(R.string.source_remove_title, name)
                    else -> stringResource(R.string.iptv_delete_some_title, asked.playlistIds.size + asked.portalIds.size)
                },
                description = stringResource(if (asked.everything) R.string.iptv_delete_all_desc else R.string.iptv_delete_one_desc),
                confirmLabel = stringResource(R.string.settings_remove),
                onConfirm = viewModel::confirmIptvDelete,
                onDismiss = viewModel::cancelIptvDelete,
            )
        }
    }
}
