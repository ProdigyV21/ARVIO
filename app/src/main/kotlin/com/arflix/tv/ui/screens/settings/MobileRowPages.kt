package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.ui.components.AboutCreditsDialog
import com.arflix.tv.ui.components.MobileHomeHeroStyleSetting
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.screens.details.discord.DiscordRpcManager
import com.arflix.tv.ui.screens.music.MusicSourcesDialog
import com.arflix.tv.ui.screens.music.MusicSourcesViewModel
import com.arflix.tv.ui.screens.music.musicCacheDescription
import com.arflix.tv.ui.screens.music.musicCacheSize
import com.arflix.tv.ui.screens.music.musicSourcesSummary
import com.arflix.tv.ui.screens.news.NewsSettingsDialog
import com.arflix.tv.ui.screens.news.NewsSettingsDialogHost
import com.arflix.tv.ui.screens.news.NewsSettingsViewModel
import com.arflix.tv.ui.screens.news.newsSourcesSummary
import com.arflix.tv.ui.screens.news.newsTopicsSummary
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiProfiles
import com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.updater.UpdateStatus
import com.arflix.tv.util.LocalAppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a phone page made of settings rows opens. */
internal class MobileRowActions(
    val openPage: (String) -> Unit,
    val openChoice: (Int) -> Unit,
    val openAssistant: () -> Unit,
    val switchProfile: () -> Unit,
    val openQualityFilters: () -> Unit,
    val openUiMode: () -> Unit,
    val openUserAgent: () -> Unit,
    val openCustomPoster: () -> Unit,
    val openAiModel: () -> Unit,
    val openAiKey: () -> Unit,
    val openAiQr: () -> Unit,
)

/** The pages that are made of [mobileRowGroups] or, for Accounts and AI subtitles, of rows of their own. */
internal val MOBILE_ROW_PAGES = setOf(
    MobilePages.ACCOUNTS, MobilePages.SOURCES, MobilePages.HOME, MobilePages.PLAYBACK, MobilePages.SUBTITLES, MobilePages.APPEARANCE, MobilePages.SYSTEM,
    MobilePages.PLAYBACK_MORE, MobilePages.SUBTITLES_MORE, MobilePages.APPEARANCE_MORE, MobilePages.AI_SUBTITLES, MobilePages.NEWS, MobilePages.MUSIC,
)

/** Settings whose name already says everything; a line below would only repeat it. */
private val NAME_SAYS_IT = setOf(10, 13, 14, 20, 22, 23, 41)

/** Choices that need a word of explanation; the others show just their value. */
private val EXPLAINED_CHOICES = setOf(SECONDARY_AUDIO_ROW, 2, 15, VOD_BUFFER_ROW, LIVE_BUFFER_ROW, 46, 25)

@Composable
internal fun MobileRowPage(page: String, state: SettingsUiState, viewModel: SettingsViewModel, actions: MobileRowActions) {
    when (page) {
        MobilePages.ACCOUNTS -> AccountRows(state, viewModel, actions)
        MobilePages.AI_SUBTITLES -> AiSubtitleRows(state, viewModel, actions)
        else -> {
            if (page == MobilePages.SYSTEM) UpdateRows(state, viewModel)
            SettingRows(page, state, viewModel, actions)
            if (page == MobilePages.SYSTEM) AboutRow()
            if (page == MobilePages.NEWS) Text(
                text = stringResource(R.string.news_saved_on_device),
                style = ArflixTypography.caption,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun SettingRows(page: String, state: SettingsUiState, viewModel: SettingsViewModel, actions: MobileRowActions) {
    val specs = rememberSettingSpecs(viewModel)
    val byRow = remember(specs) { specs.filter { it.row != null }.associateBy { it.row } }
    val groups = remember(page, state.isKidsProfile) { mobileRowGroups(page) }
    groups.forEachIndexed { index, group ->
        MobileSettingsCategory(title = group.title?.let { stringResource(it) }.orEmpty()) {
            // The look of Home on a phone; the TV has other ones.
            if (page == MobilePages.HOME && index == groups.lastIndex) MobileHomeHeroStyleSetting()
            group.rows.forEachIndexed { place, row ->
                SettingRow(row, byRow[row], divider = place < group.rows.lastIndex, icons = group.rows.all { it in TV_SETTINGS_LINK_ROWS }, state, viewModel, actions)
            }
        }
    }
}

@Composable
private fun SettingRow(
    row: Int,
    spec: SettingSpec?,
    divider: Boolean,
    /** Only a card of links has icons; between settings one would stand out. */
    icons: Boolean,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    actions: MobileRowActions,
) {
    val resources = LocalContext.current.resources
    val language = LocalAppLanguage.current
    val title = spec?.let { stringResource(it.title) }.orEmpty()
    val about = spec?.about?.let { stringResource(it) }.orEmpty()

    /** A row that opens something, with what is set now. */
    @Composable
    fun Opens(value: String, subtitle: String = "", name: String = title, onClick: () -> Unit) =
        MobileSettingsRow(title = name, subtitle = subtitle, value = value, isToggle = false, showDivider = divider, onClick = onClick)

    when (row) {
        in TV_SETTINGS_LINK_ROWS -> LinkRow(row, state, divider, icons, actions)
        BILINGUAL_SUBTITLES_ROW -> BilingualSettingsRow(showDivider = divider)
        16 -> Opens(spec?.labelOf(resources, language, state.qualityFilterPresetLabel).orEmpty(), about, onClick = actions.openQualityFilters)
        18 -> Opens(uiModeLabel(state.deviceModeOverride), about, onClick = actions.openUiMode)
        35 -> Opens(formatUserAgentPreview(state.customUserAgent, 20), onClick = actions.openUserAgent)
        CUSTOM_POSTER_ROW -> Opens(customPosterTemplatePreview(state.customPosterTemplate, 18), about, onClick = actions.openCustomPoster)
        53 -> Opens(
            playbackCacheLimitLabel(state.playbackCacheLimitGb, state.playbackCacheMaxBytes),
            stringResource(R.string.playback_cache_size_desc, formatPlaybackCacheBytes(state.playbackCacheUsedBytes)),
        ) { actions.openChoice(R.string.playback_cache_size) }
        54 -> MobileSettingsRow(title = title, subtitle = about, value = null, showDivider = divider, onClick = viewModel::clearPlaybackCache)
        60 -> {
            var open by remember { mutableStateOf(false) }
            if (open) PlaybackCompatibilityDialog { open = false }
            Opens("", about) { open = true }
        }
        REMOTE_ROW -> {
            var open by remember { mutableStateOf(false) }
            if (open) RemoteDialog { open = false }
            Opens("", about) { open = true }
        }
        STORAGE_ROW -> {
            var open by remember { mutableStateOf(false) }
            if (open) {
                LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
                StorageOverviewDialog(usage = state.storageUsage, clearing = state.storageClearing, onClear = viewModel::clearStoragePart, onDismiss = { open = false })
            }
            Opens("", about) { open = true }
        }
        62, 63 -> {
            val news: NewsSettingsViewModel = hiltViewModel()
            val selection by news.selection.collectAsStateWithLifecycle()
            var dialog by remember { mutableStateOf<NewsSettingsDialog?>(null) }
            NewsSettingsDialogHost(dialog, news) { dialog = null }
            Opens("", if (row == 62) newsTopicsSummary(selection) else newsSourcesSummary(selection)) {
                dialog = if (row == 62) NewsSettingsDialog.TOPICS else NewsSettingsDialog.SOURCES
            }
        }
        MUSIC_SOURCES_ROW -> {
            val music: MusicSourcesViewModel = hiltViewModel()
            val library by music.library.collectAsStateWithLifecycle()
            var open by remember { mutableStateOf(false) }
            if (open) MusicSourcesDialog(music) { open = false }
            Opens("", musicSourcesSummary(library)) { open = true }
        }
        MUSIC_CACHE_ROW -> {
            val music: MusicSourcesViewModel = hiltViewModel()
            val bytes by music.cacheBytes.collectAsStateWithLifecycle()
            val size = musicCacheSize(bytes)
            MobileSettingsRow(
                title = title,
                subtitle = listOf(size, musicCacheDescription(music.cacheLimitBytes)).filter { it.isNotEmpty() }.joinToString(". "),
                value = null, showDivider = divider, onClick = music::clearCache,
            )
        }
        else -> if (spec != null) {
            if (spec.isSwitch) {
                val on = spec.value() == ON
                MobileSettingsRow(
                    title = title,
                    subtitle = if (row in NAME_SAYS_IT) "" else about,
                    value = "", toggleChecked = on, showDivider = divider,
                    onClick = { spec.set(if (on) OFF else ON) },
                )
            } else {
                Opens(spec.labelOf(resources, language, spec.value()), if (row in EXPLAINED_CHOICES) about else "") { actions.openChoice(spec.title) }
            }
        }
    }
}

/** A row that opens another page, with its icon and what is set there. */
@Composable
private fun LinkRow(row: Int, state: SettingsUiState, divider: Boolean, icon: Boolean, actions: MobileRowActions) {
    val target = tvSettingsLinkTarget(row).orEmpty()
    MobileSettingsRow(
        icon = if (icon) linkIcon(row) else null,
        title = tvLinkTitle(row, target),
        subtitle = linkStatus(row, state) ?: tvLinkAbout(row, target),
        value = "",
        isToggle = false,
        showDivider = divider,
        onClick = {
            when (row) {
                LINK_TELEGRAM_ROW -> actions.openPage(MobilePages.TELEGRAM)
                LINK_USENET_ROW -> actions.openPage(MobilePages.USENET)
                LINK_ASSISTANT_ROW -> actions.openAssistant()
                else -> MobilePages.of(target)?.let(actions.openPage)
            }
        },
    )
}

@Composable
private fun AccountRows(state: SettingsUiState, viewModel: SettingsViewModel, actions: MobileRowActions) {
    MobileSettingsCategory(title = "") {
        AccountRow(
            Icons.Default.Cloud, stringResource(R.string.settings_arvio_cloud),
            if (state.isLoggedIn) state.accountEmail ?: stringResource(R.string.settings_cloud_connected) else stringResource(R.string.settings_cloud_account_sub_desc),
        ) { actions.openPage(MobilePages.CLOUD) }
        val services = trackingServices(state)
        val discord = DiscordRpcManager.isSupported
        AccountRow(
            Icons.Default.History, stringResource(R.string.settings_tracking_integrations),
            if (services.isEmpty()) stringResource(R.string.settings_trakt_desc) else stringResource(R.string.settings_sum_connected, services.joinToString(", ")),
            divider = discord,
        ) { actions.openPage(MobilePages.TRACKING) }
        if (discord) DiscordRow()
    }
    MobileSettingsCategory(title = stringResource(R.string.settings_group_profile)) {
        AccountRow(Icons.Default.SwitchAccount, stringResource(R.string.switch_profile), "", onClick = actions.switchProfile)
        MobileSettingsRow(
            title = stringResource(R.string.skip_profile),
            subtitle = stringResource(R.string.skip_profile_desc),
            value = "", toggleChecked = state.skipProfileSelection, showDivider = false,
            onClick = { viewModel.setSkipProfileSelection(!state.skipProfileSelection) },
        )
    }
}

@Composable
private fun AccountRow(icon: ImageVector, title: String, about: String, divider: Boolean = true, onClick: () -> Unit) =
    MobileSettingsRow(icon = icon, title = title, subtitle = about, value = "", isToggle = false, showDivider = divider, onClick = onClick)

@Composable
private fun DiscordRow() {
    val context = LocalContext.current
    val signedIn by DiscordRpcManager.isLoggedInFlow.collectAsStateWithLifecycle(initialValue = false)
    val name by DiscordRpcManager.usernameFlow.collectAsStateWithLifecycle(initialValue = null)
    MobileSettingsRow(
        iconRes = R.drawable.ic_discord,
        title = "Discord",
        subtitle = if (signedIn && !name.isNullOrBlank()) stringResource(R.string.settings_connected_as, name.orEmpty()) else stringResource(R.string.discord_about),
        value = stringResource(if (signedIn) R.string.settings_disconnect else R.string.connect),
        isToggle = false,
        showDivider = false,
        onClick = { if (signedIn) DiscordRpcManager.logout() else DiscordRpcManager.login(context) },
    )
}

@Composable
private fun UpdateRows(state: SettingsUiState, viewModel: SettingsViewModel) {
    MobileSettingsCategory(title = "") {
        MobileSettingsRow(
            icon = Icons.Default.SystemUpdate,
            title = stringResource(R.string.app_update),
            subtitle = stringResource(R.string.settings_sum_version, BuildConfig.VERSION_NAME),
            value = stringResource(if (state.updateStatus is UpdateStatus.UpdateAvailable) R.string.settings_update_available else R.string.settings_check_updates),
            isToggle = false,
            onClick = { viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true) },
        )
        MobileSettingsRow(
            icon = Icons.Default.Notifications,
            title = stringResource(R.string.settings_quiet_update_notifications),
            subtitle = stringResource(R.string.settings_quiet_update_notifications_desc),
            value = "", toggleChecked = state.quietUpdateNotifications, showDivider = false,
            onClick = { viewModel.setQuietUpdateNotifications(!state.quietUpdateNotifications) },
        )
    }
}

@Composable
private fun AboutRow() {
    var open by remember { mutableStateOf(false) }
    if (open) AboutCreditsDialog { open = false }
    MobileSettingsCategory(title = "") {
        MobileSettingsRow(
            icon = Icons.Default.Info,
            title = stringResource(R.string.about_credits),
            subtitle = stringResource(R.string.about_credits_description),
            value = "", isToggle = false, showDivider = false, onClick = { open = true },
        )
    }
}

@Composable
private fun AiSubtitleRows(state: SettingsUiState, viewModel: SettingsViewModel, actions: MobileRowActions) {
    val context = LocalContext.current
    val store by produceState<CustomAiConfigStore?>(null, context) {
        value = withContext(Dispatchers.IO) { CustomAiConfigStore.from(context) }
    }
    val profiles = store?.let { opened -> opened.profiles.collectAsState().value } ?: CustomAiProfiles()
    val ownService = profiles.active.takeIf { it.isActive }
    MobileSettingsCategory(title = "") {
        MobileSettingsRow(
            icon = Icons.Default.AutoAwesome,
            title = stringResource(R.string.ai_subtitle_translation_title),
            subtitle = stringResource(R.string.ai_subtitle_translation_desc),
            value = "", toggleChecked = state.subtitleAiEnabled,
            onClick = { viewModel.setSubtitleAiEnabled(!state.subtitleAiEnabled) },
        )
        MobileSettingsRow(
            icon = Icons.Default.AutoAwesome,
            title = stringResource(if (ownService == null) R.string.ai_model_title else R.string.custom_ai_builtin_matching),
            subtitle = if (ownService == null) aiModelSubtitle() else stringResource(R.string.custom_ai_using_service, ownService.displayName),
            value = aiModelLabel(state.subtitleAiModel), isToggle = false,
            onClick = actions.openAiModel,
        )
        MobileSettingsRow(
            icon = Icons.Default.AutoAwesome,
            title = stringResource(R.string.ai_auto_select_title),
            subtitle = stringResource(R.string.ai_auto_select_desc),
            value = "", toggleChecked = state.subtitleAiAutoSelect,
            onClick = { viewModel.setSubtitleAiAutoSelect(!state.subtitleAiAutoSelect) },
        )
        MobileSettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.ai_remove_hi_title),
            subtitle = stringResource(R.string.ai_remove_hi_desc),
            value = "", toggleChecked = state.subtitleRemoveHearingImpaired,
            onClick = { viewModel.setSubtitleRemoveHearingImpaired(!state.subtitleRemoveHearingImpaired) },
        )
        MobileSettingsRow(
            icon = Icons.Default.VpnKey,
            title = stringResource(R.string.ai_api_key_title),
            subtitle = stringResource(R.string.ai_api_key_desc),
            value = maskAiApiKey(state.subtitleAiApiKey, stringResource(R.string.ai_key_not_set)), isToggle = false,
            onClick = actions.openAiKey,
        )
        MobileSettingsRow(
            icon = Icons.Default.QrCode,
            title = stringResource(R.string.ai_scan_qr_title),
            subtitle = stringResource(R.string.ai_scan_qr_desc),
            value = "", isToggle = false, showDivider = false,
            onClick = actions.openAiQr,
        )
    }
    store?.let { opened ->
        MobileSettingsCategory(title = stringResource(R.string.custom_ai_title)) {
            CustomAiSection(
                store = opened,
                profiles = profiles,
                targetLanguageName = state.defaultSubtitle.takeUnless { it.equals("Off", ignoreCase = true) }.orEmpty(),
            )
        }
    }
    MobileSettingsCategory(title = stringResource(R.string.settings_iptv_tab_live)) { LiveAiSubsMobileRows() }
    if (state.subtitleAiEnabled && ownService == null) Text(
        text = aiModelDisclaimer(state.subtitleAiModel),
        style = ArflixTypography.caption.copy(fontSize = 11.sp),
        color = TextSecondary.copy(alpha = 0.5f),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
