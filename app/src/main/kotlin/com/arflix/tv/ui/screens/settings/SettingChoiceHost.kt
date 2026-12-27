package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.ui.components.settingValueLabel
import com.arflix.tv.ui.screens.home.TvHomeStyle
import com.arflix.tv.ui.screens.player.SubtitleEdgeStyle
import com.arflix.tv.ui.screens.player.resolveSubtitleTypeface
import com.arflix.tv.ui.skin.accentColorFromName
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.LocalDeviceType

/** The settings that together make the look of subtitles; they open together with an example. */
internal val SUBTITLE_LOOK_SETTINGS = listOf(
    R.string.subtitle_size,
    R.string.subtitle_color,
    R.string.subtitle_offset,
    R.string.subtitle_style,
    R.string.subtitle_outline_color,
    R.string.subtitle_font,
)

/** What [title] opens with: the whole subtitle look for one of its parts, otherwise only itself. */
internal fun choiceGroup(title: Int): List<Int> = if (title in SUBTITLE_LOOK_SETTINGS) SUBTITLE_LOOK_SETTINGS else listOf(title)

private fun swatchOf(title: Int, value: String): Color? = when (title) {
    R.string.accent_color -> accentColorFromName(value)
    R.string.subtitle_color -> subtitleTextColor(value)
    R.string.subtitle_outline_color -> Color(SubtitleEdgeStyle.outlineArgb(value))
    else -> null
}

/**
 * Shows every value of the setting named [title] (its string resource). The values, their names and
 * how they are saved come from the same list the assistant uses, see [assistantSettingSpecs].
 */
@Composable
internal fun SettingChoiceHost(title: Int, viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    // Read here, so the check mark moves when a value is saved.
    val state by viewModel.uiState.collectAsState()
    // The languages of installed subtitles and audio tracks are added to the lists.
    LaunchedEffect(title) {
        when (title) {
            R.string.default_subtitle, R.string.secondary_subtitle -> viewModel.refreshSubtitleOptions()
            R.string.default_audio, R.string.secondary_audio -> viewModel.refreshAudioLanguageOptions()
        }
    }
    var openId by remember(title) { mutableIntStateOf(title) }
    val specs = remember(title, state) {
        val all = assistantSettingSpecs(viewModel, context)
        choiceGroup(title).mapNotNull { id -> all.firstOrNull { it.title == id } }
    }
    if (specs.isEmpty()) return
    val settings = specs.map { spec ->
        ChoiceSetting(
            id = spec.title,
            title = context.resources.getString(spec.title),
            // Every Home style has a description of its own, under its name.
            about = if (spec.title == R.string.home_style) "" else spec.about?.let(context.resources::getString).orEmpty(),
            options = spec.options.map {
                val about = if (spec.title == R.string.home_style) TvHomeStyle.fromId(it)?.let { style -> context.resources.getString(style.description()) } else null
                ChoiceOption(it, spec.pickerLabel(context.resources, language, it), swatchOf(spec.title, it), about.orEmpty())
            },
            selected = spec.value(),
        )
    }
    val isLook = title in SUBTITLE_LOOK_SETTINGS
    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false),
    ) {
        SettingChoicePanel(
            title = stringResource(if (isLook) R.string.subtitle_look else title),
            settings = settings,
            openId = openId,
            touch = LocalDeviceType.current.isTouchDevice(),
            onOpen = { openId = it },
            onSelect = { setting, value ->
                specs.firstOrNull { it.title == setting.id }?.takeIf { it.value() != value }?.set?.invoke(value)
                // The look is made of several choices, so its panel stays open.
                if (!isLook) onDismiss()
            },
            onDismiss = onDismiss,
            example = if (!isLook) null else { settingId, value, modifier ->
                fun of(id: Int) = value?.takeIf { settingId == id } ?: settings.firstOrNull { it.id == id }?.selected.orEmpty()
                val look = SubtitleLook(
                    size = of(R.string.subtitle_size),
                    color = of(R.string.subtitle_color),
                    position = of(R.string.subtitle_offset),
                    style = of(R.string.subtitle_style),
                    outline = of(R.string.subtitle_outline_color),
                    font = of(R.string.subtitle_font),
                )
                val family = remember(look.font, look.style) { FontFamily(Typeface(resolveSubtitleTypeface(context, look.font, SubtitleEdgeStyle.isBold(look.style)))) }
                SubtitleLookExample(look, stringResource(R.string.subtitle_look_example), family, modifier)
            },
        )
    }
}

/** The layouts the app can use; picking another one asks for a restart afterwards. */
@Composable
internal fun UiModeChoice(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    val setting = ChoiceSetting(
        id = R.string.setting_screen_layout,
        title = stringResource(R.string.setting_screen_layout),
        about = stringResource(R.string.setting_screen_layout_about),
        options = listOf("auto" to "Auto", "tv" to "TV", "tablet" to "Tablet", "phone" to "Phone")
            .map { (mode, name) -> ChoiceOption(mode, settingValueLabel(name, context.resources, language)) },
        selected = current,
    )
    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false),
    ) {
        SettingChoicePanel(
            title = setting.title,
            settings = listOf(setting),
            openId = setting.id,
            touch = LocalDeviceType.current.isTouchDevice(),
            onOpen = {},
            onSelect = { _, mode -> onPick(mode) },
            onDismiss = onDismiss,
        )
    }
}
