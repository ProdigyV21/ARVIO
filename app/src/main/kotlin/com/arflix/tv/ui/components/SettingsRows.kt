package com.arflix.tv.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.arflix.tv.R
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.appLocale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import java.util.Locale

private val CANONICAL_LANGUAGE_TAGS: Map<String, String> = mapOf(
    "English" to "en",
    "Chinese" to "zh",
    "Chinese (Simplified)" to "zh-Hans",
    "Chinese (Traditional)" to "zh-Hant",
    "Afrikaans" to "af",
    "Albanian" to "sq",
    "Arabic" to "ar",
    "Armenian" to "hy",
    "Azerbaijani" to "az",
    "Basque" to "eu",
    "Bengali" to "bn",
    "Bosnian" to "bs",
    "Bulgarian" to "bg",
    "Catalan" to "ca",
    "Chinese" to "zh",
    "Chinese (Simplified)" to "zh-Hans",
    "Chinese (Traditional)" to "zh-Hant",
    "Croatian" to "hr",
    "Czech" to "cs",
    "Danish" to "da",
    "Dutch" to "nl",
    "English" to "en",
    "Estonian" to "et",
    "Finnish" to "fi",
    "French" to "fr",
    "Galician" to "gl",
    "Georgian" to "ka",
    "German" to "de",
    "Greek" to "el",
    "Gujarati" to "gu",
    "Hebrew" to "he",
    "Hindi" to "hi",
    "Hungarian" to "hu",
    "Icelandic" to "is",
    "Indonesian" to "id",
    "Irish" to "ga",
    "Italian" to "it",
    "Japanese" to "ja",
    "Kannada" to "kn",
    "Korean" to "ko",
    "Latvian" to "lv",
    "Lithuanian" to "lt",
    "Macedonian" to "mk",
    "Malay" to "ms",
    "Malayalam" to "ml",
    "Marathi" to "mr",
    "Norwegian" to "no",
    "Persian" to "fa",
    "Polish" to "pl",
    "Portuguese" to "pt",
    "Portuguese (Brazil)" to "pt-BR",
    "Portuguese (Portugal)" to "pt-PT",
    "Punjabi" to "pa",
    "Romanian" to "ro",
    "Russian" to "ru",
    "Serbian" to "sr",
    "Slovak" to "sk",
    "Slovenian" to "sl",
    "Spanish" to "es",
    "Spanish (Latin America)" to "es-419",
    "Spanish (Spain)" to "es-ES",
    "Swahili" to "sw",
    "Swedish" to "sv",
    "Tagalog" to "tl",
    "Tamil" to "ta",
    "Telugu" to "te",
    "Thai" to "th",
    "Turkish" to "tr",
    "Ukrainian" to "uk",
    "Urdu" to "ur",
    "Vietnamese" to "vi",
    "Welsh" to "cy",
)

/** An English language name ("Hebrew") in the app's language; anything else is returned as it is. */
@Composable
internal fun localizeLanguageLabel(raw: String): String {
    androidx.compose.ui.platform.LocalConfiguration.current
    return languageLabel(raw, androidx.compose.ui.platform.LocalContext.current.resources, LocalAppLanguage.current)
}

/** [localizeLanguageLabel] outside composition; [appLanguage] is LocalAppLanguage. */
internal fun languageLabel(raw: String, resources: android.content.res.Resources, appLanguage: String): String {
    if (raw == "Unknown") return resources.getString(R.string.mplayer_unknown_language)
    val uiLocale = appLocale(appLanguage)
    if (uiLocale.language == "en") return raw
    if (uiLocale.language == "zh") {
        val isHant = uiLocale.script.equals("Hant", true) ||
            uiLocale.country.uppercase() in setOf("TW", "HK", "MO")
        when (raw) {
            "Chinese (Simplified)" -> return if (isHant) "簡體中文" else "简体中文"
            "Chinese (Traditional)" -> return if (isHant) "繁體中文" else "繁体中文"
        }
    }
    val tag = CANONICAL_LANGUAGE_TAGS[raw] ?: return raw
    val localized = Locale.forLanguageTag(tag).getDisplayName(uiLocale)
    // Devices without a name for a language answer with its code.
    return localized.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) } ?: raw
}

/** Display-only localization of stored setting values (Off/Any/Medium/White...).
 *  The stored/compared value stays English; only the shown label is translated.
 *  Unknown values (720p, 4K, DNS names) pass through unchanged. */
@Composable
internal fun localizeSettingValue(value: String?): String {
    androidx.compose.ui.platform.LocalConfiguration.current
    return settingValueLabel(value.orEmpty(), androidx.compose.ui.platform.LocalContext.current.resources, LocalAppLanguage.current)
}

/** [localizeSettingValue] outside composition; [appLanguage] is LocalAppLanguage. */
internal fun settingValueLabel(value: String, resources: android.content.res.Resources, appLanguage: String): String =
    when (value) {
    "Off", "OFF" -> resources.getString(R.string.off)
    "On" -> resources.getString(R.string.on)
    "Auto" -> resources.getString(R.string.auto)
    "System" -> resources.getString(R.string.settings_group_system)
    "Any" -> resources.getString(R.string.settings_value_any)
    "Unlimited" -> resources.getString(R.string.autoplay_unlimited)
    "Always" -> resources.getString(R.string.settings_value_always)
    "Seamless only" -> resources.getString(R.string.settings_value_seamless)
    "Small" -> resources.getString(R.string.settings_value_small)
    "Medium" -> resources.getString(R.string.settings_value_medium)
    "Large" -> resources.getString(R.string.settings_value_large)
    "Extra Large" -> resources.getString(R.string.settings_value_extra_large)
    "White" -> resources.getString(R.string.settings_value_white)
    "Red" -> resources.getString(R.string.settings_value_red)
    "Orange" -> resources.getString(R.string.settings_value_orange)
    "Yellow" -> resources.getString(R.string.settings_value_yellow)
    "Green" -> resources.getString(R.string.settings_value_green)
    "Blue" -> resources.getString(R.string.settings_value_blue)
    "Indigo" -> resources.getString(R.string.settings_value_indigo)
    "Violet" -> resources.getString(R.string.settings_value_violet)
    "Cyan" -> resources.getString(R.string.settings_value_cyan)
    "Coral" -> resources.getString(R.string.settings_value_coral)
    "Amber" -> resources.getString(R.string.settings_value_amber)
    "Teal" -> resources.getString(R.string.settings_value_teal)
    "Pink" -> resources.getString(R.string.settings_value_pink)
    "Normal" -> resources.getString(R.string.settings_value_normal)
    "Bold" -> resources.getString(R.string.settings_value_bold)
    "Background" -> resources.getString(R.string.settings_value_background)
    "Regular" -> resources.getString(R.string.settings_value_outline)
    "Black" -> resources.getString(R.string.settings_value_black)
    "Gray" -> resources.getString(R.string.settings_value_gray)
    "Low" -> resources.getString(R.string.settings_value_low)
    "Bottom" -> resources.getString(R.string.settings_value_bottom)
    "High" -> resources.getString(R.string.settings_value_high)
    "None" -> resources.getString(R.string.settings_value_none)
    "Forced" -> resources.getString(R.string.settings_value_forced)
    CARD_LAYOUT_MODE_LANDSCAPE -> resources.getString(R.string.settings_value_landscape)
    CARD_LAYOUT_MODE_POSTER -> resources.getString(R.string.settings_value_poster)
    "Auto (Original)" -> resources.getString(R.string.settings_value_auto_original)
    "Tablet" -> resources.getString(R.string.settings_ui_mode_tablet)
    "Phone" -> resources.getString(R.string.settings_ui_mode_phone)
    "System DNS" -> resources.getString(R.string.settings_dns_system)
    "12-hour" -> resources.getString(R.string.settings_clock_12h)
    "24-hour" -> resources.getString(R.string.settings_clock_24h)
    else -> languageLabel(value, resources, appLanguage)
    }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String = "",
    value: String?,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Shown as a dot before the value, for a setting that is a colour. */
    valueColor: Color? = null
) {
    val placement = LocalSettingsRowPlacement.current
    val grouped = placement != null
    val interactionSource = remember { MutableInteractionSource() }
    val foreground = TextPrimary
    val secondary = if (isFocused) Color.White.copy(alpha = 0.8f) else TextSecondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .settingsRowSurface(isFocused, placement),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (icon != null && !grouped) Icon(
                imageVector = icon,
                contentDescription = null,
                tint = secondary,
                modifier = Modifier.size(19.dp)
            )
            if (icon != null && !grouped) Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = ArflixTypography.cardTitle.copy(fontSize = if (grouped) 14.5.sp else 16.sp),
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty() && (!grouped || isFocused)) {
                    Text(
                        text = subtitle,
                        style = ArflixTypography.caption.copy(fontSize = if (grouped) 12.sp else 13.sp, lineHeight = if (grouped) 16.sp else 17.sp),
                        color = secondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))

        // Without a value the row does something; with an empty one it opens something.
        if (value != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (valueColor != null) Box(Modifier.size(13.dp).background(valueColor, CircleShape))
                if (value.isNotBlank()) Text(
                    text = localizeSettingValue(value),
                    style = ArflixTypography.body.copy(fontSize = if (grouped) 13.sp else 14.sp),
                    color = secondary,
                    modifier = Modifier.widthIn(max = 220.dp),
                    maxLines = if (grouped) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = secondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String,
    isEnabled: Boolean,
    isFocused: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val placement = LocalSettingsRowPlacement.current
    val grouped = placement != null
    val interactionSource = remember { MutableInteractionSource() }
    val foreground = TextPrimary
    val secondary = if (isFocused) Color.White.copy(alpha = 0.8f) else TextSecondary
    val toggleDescription = stringResource(if (isEnabled) R.string.on else R.string.off)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer()
            .toggleable(
                value = isEnabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onToggle
            )
            .semantics { stateDescription = toggleDescription }
            .settingsRowSurface(isFocused, placement),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = if (grouped) 14.5.sp else 16.sp),
                color = foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty() && (!grouped || isFocused)) {
                Text(
                    text = subtitle,
                    style = ArflixTypography.caption.copy(fontSize = if (grouped) 12.sp else 13.sp, lineHeight = if (grouped) 16.sp else 17.sp),
                    color = secondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(24.dp)
                .background(
                    color = if (isEnabled) SuccessGreen else Color.White.copy(alpha = if (isFocused) 0.3f else 0.2f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(3.dp),
            contentAlignment = if (isEnabled) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(
                        color = Color.White,
                        shape = RoundedCornerShape(12.dp)
                    )
            )
        }
    }
}

@Composable
fun MobileSettingsCategory(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        if (title.isNotEmpty()) Text(
            text = title,
            style = ArflixTypography.caption.copy(fontSize = 13.sp, letterSpacing = 0.sp),
            color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        // Grouped card, as in the phone's own settings: one rounded surface per section.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.045f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            content()
        }
    }
}

@Composable
fun MobileSettingsRow(
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    iconTint: Color = TextSecondary,
    title: String,
    subtitle: String = "",
    /** What is set now, before an arrow. Empty: only the arrow. Null: the row does something, it opens nothing. */
    value: String?,
    enabled: Boolean = true,
    isFocused: Boolean = false,
    isToggle: Boolean = (value == "On" || value == "Off"),
    isExternalLink: Boolean = false,
    actionIcon: ImageVector? = null,
    showDivider: Boolean = true,
    toggleChecked: Boolean? = null,
    onClick: () -> Unit
) {
    // Older callers still use English display tokens; localized toggles pass their Boolean state.
    val checked = toggleChecked ?: if (isToggle) {
        when (value) {
            "On" -> true
            "Off" -> false
            else -> null
        }
    } else null
    val toggleDescription = if (checked != null) {
        stringResource(if (checked) R.string.on else R.string.off)
    } else ""
    val alpha = if (enabled) 1f else 0.4f
    val safeValue = value.orEmpty()
    val displayValue = localizeSettingValue(safeValue)
    val stackedValue = checked == null && !isExternalLink && actionIcon == null &&
        (displayValue.length > 16 || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f)
    Column(modifier = Modifier.revealedAs(title).alpha(alpha).then(
        if (checked != null) Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { onClick() }
            .semantics { stateDescription = toggleDescription }
        else Modifier.clickable(enabled = enabled, onClick = onClick)
    )) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                when {
                    iconRes != null -> Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                    icon != null -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                if (iconRes != null || icon != null) {
                    Spacer(modifier = Modifier.width(16.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                        color = TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                            color = TextSecondary,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
            if (checked != null || (!stackedValue && value != null) || isExternalLink || actionIcon != null) {
                Spacer(modifier = Modifier.width(16.dp))
                if (checked != null) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(24.dp)
                            .background(
                                color = if (checked) SuccessGreen else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(3.dp),
                        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(
                                    color = Color.White,
                                    shape = RoundedCornerShape(12.dp)
                                )
                        )
                    }
                } else if (isExternalLink || actionIcon != null) {
                    Icon(
                        imageVector = actionIcon ?: Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    if (displayValue.isNotEmpty()) Text(
                        text = displayValue,
                        style = ArflixTypography.caption.copy(
                            fontSize = 13.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                        ),
                        color = TextSecondary,
                        modifier = Modifier.widthIn(max = 148.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (stackedValue && safeValue.isNotEmpty()) Row(
            Modifier.fillMaxWidth()
                .padding(start = 44.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
        ) {
            Text(displayValue, color = TextSecondary, fontSize = 14.sp,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        }
        if (showDivider) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
        }
    }
}
