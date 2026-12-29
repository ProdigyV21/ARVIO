package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvTvArrangement
import com.arflix.tv.data.repository.withChannelInFolder
import com.arflix.tv.data.repository.withChannelMoved
import com.arflix.tv.data.repository.withChannelName
import com.arflix.tv.data.repository.withFolderListNumbers
import com.arflix.tv.data.repository.withFolderMoved
import com.arflix.tv.data.repository.withFolderName
import com.arflix.tv.data.repository.withNewFolder
import com.arflix.tv.data.repository.withoutFolder
import com.arflix.tv.ui.components.TextInputModal
import com.arflix.tv.util.LocalDeviceType
import java.util.UUID
import com.arflix.tv.ui.theme.MotionDialog as Dialog

internal typealias EditChannels = ((IptvTvArrangement) -> IptvTvArrangement) -> Unit

/**
 * The channel menu's own-name and folder actions. [folderId] is the folder the menu was opened in;
 * there the channel can also move, among the [shown] ones, and leave.
 */
internal fun channelEditActions(
    channel: IptvChannel,
    folderId: String?,
    shown: List<EnrichedChannel>,
    close: () -> Unit,
    edit: EditChannels,
): List<ChannelMenuAction> = buildList {
    fun action(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, run: () -> Unit) =
        add(ChannelMenuAction(label, icon) { close(); run() })
    if (folderId != null) {
        val ids = shown.mapTo(HashSet()) { it.id }
        action(R.string.live_folder_channel_up, Icons.Filled.KeyboardArrowUp) {
            edit { it.withChannelMoved(folderId, channel.id, down = false, shown = ids) }
        }
        action(R.string.live_folder_channel_down, Icons.Filled.KeyboardArrowDown) {
            edit { it.withChannelMoved(folderId, channel.id, down = true, shown = ids) }
        }
        action(R.string.live_folder_channel_remove, Icons.Filled.RemoveCircleOutline) {
            edit { it.withChannelInFolder(folderId, channel.id, inside = false) }
        }
    }
    action(R.string.live_menu_folders, Icons.Filled.Folder) { ChannelEditDialog.open = ChannelEditDialog.PickFolders(channel) }
    action(R.string.live_menu_rename_channel, Icons.Filled.Edit) { ChannelEditDialog.open = ChannelEditDialog.RenameChannel(channel) }
    if (channel.id in IptvChannelEdits.names) {
        action(R.string.live_menu_restore_channel_name, Icons.Filled.Replay) { edit { it.withChannelName(channel.id, "") } }
    }
}

/** The windows behind the channel menu and the folder menu. Each is a window of its own, so the guide's keys stay out of it. */
@Composable
internal fun ChannelEditDialogs(edit: EditChannels) {
    fun close() {
        ChannelEditDialog.open = null
    }
    val folders = IptvChannelEdits.folders
    when (val dialog = ChannelEditDialog.open) {
        null -> Unit
        is ChannelEditDialog.RenameChannel -> NameDialog(
            title = stringResource(R.string.live_menu_rename_channel),
            hint = dialog.channel.name,
            current = IptvChannelEdits.names[dialog.channel.id] ?: dialog.channel.name,
            onDismiss = ::close,
        ) { name ->
            // The playlist's own name again is no name of the user's.
            edit { it.withChannelName(dialog.channel.id, name.takeIf { it.trim() != dialog.channel.name.trim() }.orEmpty()) }
            close()
        }
        is ChannelEditDialog.NewFolder -> NameDialog(
            title = stringResource(R.string.live_folder_new),
            hint = stringResource(R.string.live_folder_name),
            current = "",
            onDismiss = ::close,
        ) { name ->
            val id = UUID.randomUUID().toString()
            edit { it.withNewFolder(id, name, dialog.channel.id) }
            close()
        }
        is ChannelEditDialog.RenameFolder -> {
            val folder = folders.firstOrNull { it.id == dialog.folderId } ?: return
            NameDialog(
                title = stringResource(R.string.live_folder_rename),
                hint = folder.name,
                current = folder.name,
                onDismiss = ::close,
            ) { name ->
                edit { it.withFolderName(folder.id, name) }
                close()
            }
        }
        is ChannelEditDialog.PickFolders -> OptionsDialog(
            title = stringResource(R.string.live_menu_folders),
            subtitle = IptvChannelEdits.names[dialog.channel.id] ?: dialog.channel.name,
            onDismiss = ::close,
        ) { first ->
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(folders, key = { it.id }) { folder ->
                    val inside = dialog.channel.id in folder.channels
                    GuideOptionRow(
                        title = folder.name,
                        subtitle = liveChannelsLabel(folder.channels.size),
                        selected = inside,
                        modifier = if (folder == folders.first()) Modifier.focusRequester(first) else Modifier,
                        onClick = { edit { it.withChannelInFolder(folder.id, dialog.channel.id, inside = !inside) } },
                    )
                }
                item(key = "new") {
                    GuideOptionRow(
                        title = stringResource(R.string.live_folder_new),
                        subtitle = null,
                        selected = false,
                        icon = Icons.Filled.Add,
                        modifier = if (folders.isEmpty()) Modifier.focusRequester(first) else Modifier,
                        onClick = { ChannelEditDialog.open = ChannelEditDialog.NewFolder(dialog.channel) },
                    )
                }
            }
        }
        is ChannelEditDialog.ManageFolder -> {
            val folder = folders.firstOrNull { it.id == dialog.folderId } ?: return
            var deleting by remember(folder.id) { mutableStateOf(false) }
            OptionsDialog(
                title = if (deleting) stringResource(R.string.live_folder_delete_question, folder.name) else folder.name,
                subtitle = stringResource(if (deleting) R.string.live_folder_delete_note else R.string.live_folder_hint),
                focusKey = deleting,
                onDismiss = ::close,
            ) { first ->
                if (deleting) {
                    GuideOptionRow(stringResource(R.string.cancel), null, false, { deleting = false },
                        Modifier.focusRequester(first), Icons.Filled.Close)
                    GuideOptionRow(stringResource(R.string.live_folder_delete), null, false, {
                        edit { it.withoutFolder(folder.id) }
                        close()
                    }, icon = Icons.Filled.Delete)
                } else {
                    GuideOptionRow(stringResource(R.string.live_folder_rename), null, false,
                        { ChannelEditDialog.open = ChannelEditDialog.RenameFolder(folder.id) },
                        Modifier.focusRequester(first), Icons.Filled.Edit)
                    if (folders.size > 1) {
                        GuideOptionRow(stringResource(R.string.live_folder_up), null, false,
                            { edit { it.withFolderMoved(folder.id, down = false) } }, icon = Icons.Filled.KeyboardArrowUp)
                        GuideOptionRow(stringResource(R.string.live_folder_down), null, false,
                            { edit { it.withFolderMoved(folder.id, down = true) } }, icon = Icons.Filled.KeyboardArrowDown)
                    }
                    GuideOptionRow(stringResource(R.string.live_folder_own_numbers), null, selected = !folder.listNumbers,
                        onClick = { edit { it.withFolderListNumbers(folder.id, listNumbers = !folder.listNumbers) } })
                    GuideOptionRow(stringResource(R.string.live_folder_delete), null, false, { deleting = true }, icon = Icons.Filled.Delete)
                }
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, hint: String, current: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        TextInputModal(isVisible = true, title = title, hint = hint, initialValue = current, onConfirm = onName, onCancel = onDismiss)
    }
}

@Composable
private fun OptionsDialog(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    /** The cursor goes to the first row again when this changes. */
    focusKey: Any? = null,
    rows: @Composable (first: FocusRequester) -> Unit,
) {
    val touchDevice = LocalDeviceType.current.isTouchDevice()
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(focusKey) {
            if (!touchDevice) {
                withFrameNanos { }
                runCatching { first.requestFocus() }
            }
        }
        Column(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(LiveColors.PanelRaised)
                .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(16.dp))
                .ignoreHeldOk()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = LiveType.ChannelName.copy(color = LiveColors.Fg, fontSize = 18.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = LiveType.SectionTag.copy(color = LiveColors.FgDim), modifier = Modifier.padding(bottom = 6.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            rows(first)
        }
    }
}
