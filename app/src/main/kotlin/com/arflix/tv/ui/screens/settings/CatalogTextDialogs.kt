package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.YouTubeCollection

/** Renames a row of Home. */
@Composable
internal fun CatalogRenameDialog(name: String, onNameChange: (String) -> Unit, onRename: () -> Unit, onDismiss: () -> Unit) {
    val opened = remember { name }
    InputModal(
        title = stringResource(R.string.rename_catalog),
        fields = listOf(InputField(label = stringResource(R.string.settings_label_title), value = name, onValueChange = onNameChange)),
        onConfirm = {
            if (name.isNotBlank()) {
                // A built-in name that was left alone keeps following the app's language.
                if (name.trim() != opened) onRename()
                onDismiss()
            }
        },
        onDismiss = onDismiss
    )
}

/** Takes a YouTube link; stays open with a message when it is not one. */
@Composable
internal fun YouTubeLinkDialog(link: String, onLinkChange: (String) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit) {
    var wrong by remember { mutableStateOf(false) }
    InputModal(
        title = stringResource(R.string.youtube_add_link),
        fields = listOf(
            InputField(
                label = stringResource(R.string.youtube_link_label),
                value = link,
                placeholder = "https://youtu.be/...",
                onValueChange = {
                    onLinkChange(it)
                    wrong = false
                }
            )
        ),
        problem = when {
            !wrong -> null
            link.isBlank() -> stringResource(R.string.setup_address_missing)
            else -> stringResource(R.string.catalog_url_invalid)
        },
        onConfirm = { if (YouTubeCollection.videoIdFromUrl(link) == null) wrong = true else onAdd() },
        onDismiss = onDismiss
    )
}
