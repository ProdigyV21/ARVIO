package com.arflix.tv.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.repository.AddonGuidePrefs
import com.arflix.tv.p2p.P2pSettings
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.screens.player.PlaybackBufferPrefs
import com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.ui.theme.VisualEffects
import com.arflix.tv.util.LocalDeviceType
import java.util.Locale

/** What people look for most, shown before anything is typed. */
private val OFTEN_LOOKED_FOR = listOf(
    R.string.settings_help_iptv_playlist, R.string.addons, R.string.settings_home_server, R.string.default_subtitle, R.string.subtitle_size,
    R.string.app_language, R.string.setting_next_episode, R.string.accent_color,
)

/** Names of apps, formats and services people type; the same in every language. */
private val ALSO_CALLED = mapOf(
    R.string.settings_help_iptv_playlist to "iptv m3u xtream stalker ministra portal epg mac",
    R.string.addons to "stremio addon add-on manifest",
    R.string.settings_home_server to "plex jellyfin emby silo server",
    R.string.settings_tracking_integrations to "trakt simkl mdblist wetrakr discord",
    R.string.settings_arvio_cloud to "cloud sync account login email",
    R.string.p2p_torrents to "p2p torrent torrserver",
    R.string.usenet_title to "nzb newznab nntp",
    R.string.dv_compat_title to "dolby vision hdr dv",
    R.string.frame_rate to "fps hz 24p judder",
    R.string.dns_provider to "dns cloudflare",
    R.string.playback_buffer_vod to "buffering",
    R.string.playback_buffer_live to "buffering",
    R.string.external_player to "vlc mpv mx player",
    R.string.ai_api_key_title to "gemini groq openai",
    R.string.app_update to "version apk",
)

/**
 * Every setting of this device with its value. It is read anew when one of them changes, also for
 * the ones that are not kept in [SettingsUiState].
 */
@Composable
internal fun rememberSettingSpecs(viewModel: SettingsViewModel): List<SettingSpec> {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val vod by remember(context) { PlaybackBufferPrefs.vod(context) }.collectAsState()
    val live by remember(context) { PlaybackBufferPrefs.live(context) }.collectAsState()
    val guide by remember(context) { AddonGuidePrefs.enabled(context) }.collectAsState()
    val timeshift by remember(context) { LiveTimeshiftPrefs.minutes(context) }.collectAsState()
    val torrents by P2pSettings.enabled.collectAsState()
    val colors by remember(context) { VisualEffects.titleColors(context) }.collectAsState()
    val light by remember(context) { VisualEffects.lightMode(context) }.collectAsState()
    return remember(context, state, vod, live, guide, timeshift, torrents, colors, light) { assistantSettingSpecs(viewModel, context) }
}

/** "Find a setting": switches turn at once, a choice opens its values and a page opens itself. */
@Composable
internal fun FindSettingHost(
    viewModel: SettingsViewModel,
    openChoice: (Int) -> Unit,
    /** A list of values lies on top. */
    covered: Boolean,
    onOpenPlace: (SettingPlace) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val registry = rememberAssistantSettings(viewModel)
    val specs = rememberSettingSpecs(viewModel)
    val english = remember(context, configuration) {
        context.createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.ENGLISH) }).resources
    }
    val all = remember(specs, registry, english) {
        registry.findable(specs) { spec -> listOfNotNull(english.getString(spec.title), ALSO_CALLED[spec.title]).joinToString(" ") }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, all) {
        if (query.isBlank()) OFTEN_LOOKED_FOR.mapNotNull { title -> specs.firstOrNull { it.title == title }?.id?.let { id -> all.firstOrNull { it.id == id } } }
        else findSettings(query, all)
    }
    val inputs = remember { SetupInputs() }
    val touch = LocalDeviceType.current.isTouchDevice()
    // With a remote, Back first leaves the keyboard for the results.
    val back = { if (!touch && inputs.editing != null && query.isNotBlank()) inputs.close() else onDismiss() }
    MotionDialog(
        onDismissRequest = back,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FindSettingPanel(
            query = query,
            results = results,
            inputs = inputs,
            touch = touch,
            hasFocus = !covered,
            onQuery = { query = it },
            onOpen = open@{ found ->
                val spec = specs.firstOrNull { it.id == found.id } ?: return@open
                inputs.close()
                when {
                    viewModel.isManaged || spec.options.size < 2 || spec.title in OWN_DIALOG -> registry.placeOf(spec.id)?.let(onOpenPlace)
                    spec.isSwitch -> spec.set(if (found.checked == true) OFF else ON)
                    else -> openChoice(spec.title)
                }
            },
            onDismiss = onDismiss,
        )
    }
}

/** Settings whose own screen offers more than their ready-made values. */
private val OWN_DIALOG = setOf(R.string.setting_hide_qualities)
