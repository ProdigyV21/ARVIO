package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.IptvSourceFailover
import com.arflix.tv.data.repository.MAX_STALKER_PORTALS
import com.arflix.tv.data.repository.ProviderMessage
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.data.repository.StalkerPortalSupport
import com.arflix.tv.data.repository.TvListKind
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupPhoneCard
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType
import java.util.UUID

/** The open form: a new list, or the one with [sourceId]. */
internal class TvListForm(val sourceId: String? = null)

/** Adds a TV list, or changes the playlist or portal with [sourceId]. */
@Composable
internal fun TvListSetupHost(
    sourceId: String?,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenGroups: (String) -> Unit,
    onWatchTv: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val touch = LocalDeviceType.current.isTouchDevice()
    val inputs = remember { SetupInputs() }
    var savedId by remember { mutableStateOf(sourceId) }
    val setup = remember {
        TvListSetup(
            start = sourceId?.let { savedTvList(it, uiState) },
            scope = scope,
            usedNames = uiState.iptvPlaylists.map { it.name } + uiState.iptvStalkerPortals.map { it.name },
            test = viewModel::testIptvSource,
            save = { savedId = viewModel.saveTvList(it, savedId) },
            close = onDismiss,
        )
    }
    var pickStreams by remember { mutableStateOf(false) }
    val back = {
        if (pickStreams) {
            pickStreams = false
        } else {
            // An open keyboard takes the first Back itself, so this one is meant for the page.
            inputs.close()
            setup.back()
        }
    }
    MotionDialog(
        onDismissRequest = back,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val page = tvListPage(
            setup,
            TvListPageActions(
                touch = touch,
                locale = LocalConfiguration.current.locales[0],
                streamsLabel = iptvConnectionLimitLabel(setup.draft.streams),
                clipboard = if (clipboard.hasText()) ({ clipboard.getText()?.text.orEmpty() }) else null,
                onStreams = { pickStreams = true },
                onGroups = { savedId?.let(onOpenGroups) },
                onWatchTv = onWatchTv,
            ),
        )
        SetupScreen(
            page = page,
            touch = touch,
            inputs = inputs,
            onBack = back,
            backLabel = stringResource(R.string.back),
            hasFocus = !pickStreams,
            side = if (touch) null else { modifier ->
                SetupPhoneCard(
                    page = page,
                    messageLabel = if (setup.view == TvListView.FIELDS) stringResource(R.string.tv_list_paste) else null,
                    onMessage = { setup.useMessage(it) },
                    modifier = modifier,
                )
            },
        )
        if (pickStreams) {
            val setting = ChoiceSetting(
                id = 0,
                title = stringResource(R.string.tv_list_streams_at_once),
                about = stringResource(R.string.tv_list_streams_about),
                options = IptvConnectionLimit.entries.map { ChoiceOption(it.name, iptvConnectionLimitLabel(it)) },
                selected = setup.draft.streams.name,
            )
            SettingChoicePanel(
                title = setting.title,
                settings = listOf(setting),
                openId = setting.id,
                touch = touch,
                onOpen = {},
                onSelect = { _, value ->
                    setup.change(setup.draft.copy(streams = IptvConnectionLimit.valueOf(value)))
                    pickStreams = false
                },
                onDismiss = { pickStreams = false },
            )
        }
    }
}

@Composable
internal fun iptvConnectionLimitLabel(limit: IptvConnectionLimit): String = when (limit) {
    IptvConnectionLimit.AUTO -> stringResource(R.string.iptv_connection_limit_auto)
    IptvConnectionLimit.NO_LIMIT -> stringResource(R.string.iptv_connection_limit_no_limit)
    else -> stringResource(R.string.iptv_connection_limit_at_a_time, limit.explicit ?: 1)
}

/** What is saved for the playlist or portal with [id], as the form shows it. */
private fun savedTvList(id: String, uiState: SettingsUiState): TvListDraft? {
    val streams = uiState.iptvConnectionLimits[id]?.setting ?: IptvConnectionLimit.AUTO
    return uiState.iptvPlaylists.firstOrNull { it.id == id }?.let { tvListDraftOf(it, streams) }
        ?: uiState.iptvStalkerPortals.firstOrNull { it.id == id }?.let { tvListDraftOf(it, streams) }
}

internal fun tvListDraftOf(playlist: IptvPlaylistEntry, streams: IptvConnectionLimit): TvListDraft {
    val url = playlist.m3uUrl.trim()
    // Only what is loaded as a login; another link with a name and password in it stays a link.
    val login = ProviderMessage.read(url).takeIf {
        it.kind == TvListKind.LOGIN && ("get.php" in url || "player_api.php" in url || url.any(Char::isWhitespace))
    }
    val guides = playlist.settingsEpgInput().lines().filterNot { guide ->
        // The provider's own guide goes along with the login by itself.
        val own = ProviderMessage.read(guide)
        login != null && own.kind == TvListKind.LOGIN && own.user == login.user && own.address.equals(login.address, ignoreCase = true)
    }
    return TvListDraft(
        kind = if (login != null) TvListKind.LOGIN else TvListKind.LINK,
        address = login?.address ?: url,
        user = login?.user.orEmpty(),
        password = login?.password.orEmpty(),
        guide = guides.joinToString("\n"),
        backups = IptvSourceFailover.toFormInput(playlist.backupUrls, login?.user.orEmpty(), login?.password.orEmpty()),
        name = playlist.name,
        liveTv = playlist.importLiveTv ?: true,
        films = playlist.importVod ?: true,
        series = playlist.importSeries ?: true,
        streams = streams,
    )
}

internal fun tvListDraftOf(portal: StalkerPortalEntry, streams: IptvConnectionLimit) = TvListDraft(
    kind = TvListKind.PORTAL,
    address = portal.portalUrl,
    mac = portal.macAddress,
    backups = portal.backupUrls.orEmpty().joinToString("\n"),
    name = portal.name,
    liveTv = portal.importLiveTv ?: true,
    films = portal.importVod ?: true,
    series = portal.importSeries ?: true,
    streams = streams,
)

/** The playlist [draft] is saved as; what the form does not show stays as it is in [saved]. */
internal fun TvListDraft.toPlaylist(id: String, saved: IptvPlaylistEntry?): IptvPlaylistEntry {
    val isLogin = kind == TvListKind.LOGIN
    val url = if (isLogin) "$server ${user.trim()} ${password.trim()}" else address.trim()
    val guides = splitSettingsEpgInput(guide.ifBlank { if (isLogin) url else "" })
    return IptvPlaylistEntry(
        id = id,
        name = name.trim(),
        m3uUrl = url,
        epgUrl = guides.firstOrNull().orEmpty(),
        enabled = saved?.enabled ?: true,
        epgUrls = guides,
        importLiveTv = liveTv,
        importVod = films,
        importSeries = series,
        epgEnabled = saved?.epgEnabled ?: true,
        catchupEnabled = saved?.catchupEnabled ?: true,
        backupUrls = IptvSourceFailover.fromFormInput(backups, if (isLogin) user else "", if (isLogin) password else "").ifEmpty { null },
    )
}

/** Saves [draft] as a new list, or over the one with [id]. Returns the id it has. */
private fun SettingsViewModel.saveTvList(draft: TvListDraft, id: String?): String? {
    val state = uiState.value
    if (draft.kind != TvListKind.PORTAL) {
        val savedId = id ?: "list_${UUID.randomUUID()}"
        val saved = state.iptvPlaylists.firstOrNull { it.id == savedId }
        val entry = draft.toPlaylist(savedId, saved)
        val playlists = if (saved == null) state.iptvPlaylists + entry else state.iptvPlaylists.map { if (it.id == savedId) entry else it }
        saveIptvPlaylists(playlists, draft.streams, limitSourceId = savedId)
        return savedId
    }
    if (id != null) {
        onEditStalkerPortal(id, draft.address, draft.mac, draft.name, draft.liveTv, draft.films, draft.series, draft.backups, draft.streams)
        return id
    }
    val newId = StalkerPortalSupport.nextAvailablePortalId(state.iptvStalkerPortals.map { it.id }, MAX_STALKER_PORTALS)
    onAddStalkerPortal(draft.address, draft.mac, draft.name, draft.liveTv, draft.films, draft.series, draft.streams, draft.backups)
    return newId
}
