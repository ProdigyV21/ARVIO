package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import java.text.NumberFormat
import java.util.Locale

/** What the menu of a TV list can do. Without [move] there is nothing to move it past, or it is dragged. */
internal data class TvListActions(
    val show: (Boolean) -> Unit,
    val films: ((Boolean) -> Unit)?,
    val groups: () -> Unit,
    val refresh: () -> Unit,
    val login: () -> Unit,
    val move: (() -> Unit)?,
    val remove: () -> Unit,
)

/** [groups] is how many channel groups are shown and how many there are, once that is known. */
@Composable
internal fun tvListMenu(
    list: TvList,
    state: SourceState,
    detail: String,
    groups: Pair<Int, Int>?,
    actions: TvListActions,
    locale: Locale = Locale.getDefault(),
): SourceMenu {
    val number = NumberFormat.getIntegerInstance(locale)
    return SourceMenu(
        title = list.name,
        state = state,
        detail = detail.takeIf { it.isNotEmpty() && it != state.text },
        groups = listOf(
            listOfNotNull(
                SourceAction(Icons.Default.Visibility, stringResource(R.string.list_menu_show), checked = list.enabled) { actions.show(!list.enabled) },
                SourceAction(
                    Icons.AutoMirrored.Filled.List, stringResource(R.string.list_menu_groups),
                    value = groups?.let { (shown, all) -> stringResource(R.string.list_menu_groups_shown, number.format(shown), number.format(all)) },
                    opens = true, leaves = true, run = actions.groups,
                ),
                actions.films?.let { films ->
                    SourceAction(Icons.Default.Movie, stringResource(R.string.list_menu_catalog), checked = list.films) { films(!list.films) }
                },
            ),
            listOfNotNull(
                SourceAction(Icons.Default.Refresh, stringResource(R.string.iptv_account_refresh), enabled = list.enabled && state.tone != SourceTone.BUSY, run = actions.refresh),
                SourceAction(Icons.Default.Edit, stringResource(R.string.list_menu_login), about = stringResource(R.string.list_menu_login_about), opens = true, run = actions.login),
                actions.move?.let { SourceAction(Icons.Default.SwapVert, stringResource(R.string.source_menu_move), leaves = true, run = it) },
            ),
            listOf(SourceAction(Icons.Default.Delete, stringResource(R.string.list_menu_remove), danger = true, run = actions.remove)),
        ),
    )
}

/** The menu of a home server. [kind] is Plex, Jellyfin, Emby or Silo. */
@Composable
internal fun serverMenu(
    name: String,
    state: SourceState,
    detail: String,
    onCheck: () -> Unit,
    onSignIn: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
) = SourceMenu(
    title = name,
    state = state,
    detail = detail.takeIf { it.isNotEmpty() },
    groups = listOf(
        listOf(
            SourceAction(Icons.Default.Refresh, stringResource(R.string.server_menu_check), about = stringResource(R.string.server_menu_check_about), enabled = state.tone != SourceTone.BUSY, run = onCheck),
            SourceAction(Icons.Default.VpnKey, stringResource(R.string.server_menu_sign_in), opens = true, run = onSignIn),
            SourceAction(Icons.Default.Edit, stringResource(R.string.source_menu_rename), opens = true, run = onRename),
        ),
        listOf(SourceAction(Icons.Default.Delete, stringResource(R.string.server_menu_remove), danger = true, run = onRemove)),
    ),
)

/** The menu of an add-on; [onSetUp] and [onRemove] are null when it has no such thing. */
@Composable
internal fun addonMenu(
    name: String,
    state: SourceState,
    detail: String,
    enabled: Boolean,
    needsSetUp: Boolean,
    onUse: () -> Unit,
    onSetUp: (() -> Unit)?,
    onRemove: (() -> Unit)?,
): SourceMenu {
    val setUp = onSetUp?.let {
        SourceAction(Icons.Default.Settings, stringResource(if (needsSetUp) R.string.addon_menu_set_up else R.string.addon_menu_settings), opens = true, run = it)
    }
    val use = SourceAction(Icons.Default.Visibility, stringResource(R.string.addon_menu_use), checked = enabled, enabled = !needsSetUp, run = onUse)
    return SourceMenu(
        title = name,
        state = state,
        detail = detail.takeIf { it.isNotEmpty() && it != state.text },
        groups = listOf(
            // An add-on that is not set up cannot be switched on, so that comes first.
            if (needsSetUp) listOfNotNull(setUp, use) else listOfNotNull(use, setUp),
            listOfNotNull(onRemove?.let { SourceAction(Icons.Default.Delete, stringResource(R.string.addon_menu_remove), danger = true, run = it) }),
        ),
    )
}

/** The menu of a row on Home. [wide] is null when its cards have a fixed shape. */
@Composable
internal fun catalogMenu(
    name: String,
    detail: String,
    wide: Boolean?,
    editsVideos: Boolean,
    onEdit: () -> Unit,
    onShape: () -> Unit,
    onMove: (() -> Unit)?,
    onUnpack: (() -> Unit)?,
    onRemove: () -> Unit,
) = SourceMenu(
    title = name,
    detail = detail.takeIf { it.isNotEmpty() },
    groups = listOf(
        listOfNotNull(
            SourceAction(Icons.Default.Edit, stringResource(if (editsVideos) R.string.catalog_menu_videos else R.string.source_menu_rename), opens = true, run = onEdit),
            wide?.let {
                SourceAction(Icons.Default.ViewAgenda, stringResource(R.string.catalog_menu_shape), value = stringResource(if (it) R.string.catalog_menu_wide else R.string.catalog_menu_tall), run = onShape)
            },
            onMove?.let { SourceAction(Icons.Default.SwapVert, stringResource(R.string.source_menu_move), leaves = true, run = it) },
            onUnpack?.let { SourceAction(Icons.Default.Unarchive, stringResource(R.string.catalog_menu_unpack), about = stringResource(R.string.catalog_menu_unpack_about), run = it) },
        ),
        listOf(SourceAction(Icons.Default.Delete, stringResource(R.string.catalog_menu_remove), danger = true, run = onRemove)),
    ),
)
