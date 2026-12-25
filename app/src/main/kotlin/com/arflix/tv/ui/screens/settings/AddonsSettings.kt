package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.isRemovable
import com.arflix.tv.data.model.needsConfiguration
import com.arflix.tv.data.model.settingsPageUrl
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun StremioAddonsSettings(
    addons: List<com.arflix.tv.data.model.Addon> = emptyList(),
    isRefreshingAddons: Boolean = false,
    focusedIndex: Int = -1,
    focusedActionIndex: Int = 0,
    onToggleAddon: (String) -> Unit = {},
    onDeleteAddon: (String) -> Unit = {},
    onConfigureAddon: (com.arflix.tv.data.model.Addon) -> Unit = {},
    onAddCustomAddon: () -> Unit = {},
    onBrowseCommunityAddons: () -> Unit = {},
    onRefreshAddons: () -> Unit = {}
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val context = LocalContext.current

    if (isMobile) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_add_addon)) {
                MobileSettingsRow(
                    icon = Icons.Default.Refresh,
                    title = stringResource(R.string.refresh_addons),
                    subtitle = stringResource(R.string.settings_refresh_addons_desc),
                    value = if (isRefreshingAddons) {
                        stringResource(R.string.settings_pulling_latest_addon)
                    } else {
                        ""
                    },
                    isFocused = false,
                    onClick = {
                        if (!isRefreshingAddons) onRefreshAddons()
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Explore,
                    title = stringResource(R.string.settings_community_addons),
                    subtitle = stringResource(R.string.settings_community_addons_desc),
                    value = "",
                    isFocused = false,
                    onClick = onBrowseCommunityAddons
                )
                MobileSettingsRow(
                    icon = Icons.Default.Add,
                    title = stringResource(R.string.add_addon),
                    subtitle = stringResource(R.string.settings_install_custom_addon),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = onAddCustomAddon
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_my_addons)) {
                if (addons.isEmpty()) {
                    MobileSettingsRow(icon = Icons.Default.Extension, title = stringResource(R.string.settings_no_addons_installed), value = "", isFocused = false, showDivider = false, onClick = {})
                } else {
                    addons.forEachIndexed { index, addon ->
                        val canDelete = addon.isRemovable
                        val settingsUrl = addon.settingsPageUrl
                        val needsSetup = addon.needsConfiguration && !addon.isEnabled
                        Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggleAddon(addon.id) }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AddonLogo(addon = addon, size = 32.dp, fallbackTint = TextSecondary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(addon.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (needsSetup) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    AddonSetupRequiredChip()
                                } else {
                                    Text(addon.description, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            if (needsSetup && settingsUrl != null) {
                                // Replaces the toggle: it cannot be switched on before setup anyway,
                                // and the row is too narrow on phones for both.
                                Box(modifier = Modifier.clickable { openExternalUrl(context, settingsUrl) }.background(AddonSetupRequiredColor, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(stringResource(R.string.settings_addon_setup), style = ArflixTypography.button.copy(fontSize = 13.sp), color = Color.Black, maxLines = 1)
                                }
                            } else {
                                // Toggle switch
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (addon.isEnabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).padding(3.dp), contentAlignment = if (addon.isEnabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 56.dp, end = 8.dp), horizontalArrangement = Arrangement.End) {
                            if (settingsUrl != null && !needsSetup) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Box(modifier = Modifier.size(48.dp).clickable { openExternalUrl(context, settingsUrl) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_addon_configure), tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (canDelete) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Box(modifier = Modifier.size(48.dp).clickable { onDeleteAddon(addon.id) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_cd_delete_addon), tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        }
                        if (index < addons.size - 1) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }
    } else {
        // TV UI
        Column {
            Text(stringResource(R.string.settings_section_stremio_addons), style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp), color = TextSecondary, modifier = Modifier.padding(bottom = 10.dp))
            if (addons.isEmpty()) {
                Text(stringResource(R.string.settings_no_addons_installed), style = ArflixTypography.body, color = TextSecondary)
            } else {
                addons.forEachIndexed { index, addon ->
                    AddonRow(
                        addon = addon,
                        isFocused = focusedIndex == index,
                        focusedAction = if (focusedIndex == index) focusedActionIndex else -1,
                        onToggle = { onToggleAddon(addon.id) },
                        onConfigure = { onConfigureAddon(addon) },
                        onDelete = { onDeleteAddon(addon.id) },
                        modifier = Modifier.settingsFocusSlot(index)
                    )
                    if (index < addons.size - 1) { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size)
                    .fillMaxWidth()
                    .clickable(enabled = !isRefreshingAddons, onClick = onRefreshAddons)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        if (isRefreshingAddons) {
                            R.string.settings_pulling_latest_addon
                        } else {
                            R.string.refresh_addons
                        }
                    ),
                    style = ArflixTypography.button,
                    color = Pink
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size + 1)
                    .fillMaxWidth()
                    .clickable(onClick = onBrowseCommunityAddons)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size + 1, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Explore, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(stringResource(R.string.settings_community_addons), style = ArflixTypography.button, color = Pink)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size + 2)
                    .fillMaxWidth()
                    .clickable(onClick = onAddCustomAddon)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size + 2, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Widgets, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(stringResource(R.string.add_addon), style = ArflixTypography.button, color = Pink)
            }
        }
    }
}

@Composable
private fun AddonStatusChip(
    text: String,
    background: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .background(background, CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun AddonRow(
    addon: com.arflix.tv.data.model.Addon,
    isFocused: Boolean,
    focusedAction: Int = -1,
    onToggle: () -> Unit,
    onConfigure: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = addonRowActions(addon)
    val focusedRowAction = if (isFocused) actions.getOrNull(focusedAction) else null
    val isToggleFocused = focusedRowAction == AddonRowAction.TOGGLE
    val isConfigureFocused = focusedRowAction == AddonRowAction.CONFIGURE
    val isDeleteFocused = focusedRowAction == AddonRowAction.DELETE
    val isEnabled = addon.isEnabled
    val needsSetup = addon.needsConfiguration && !isEnabled
    val focusRingColor = resolveAccentColor(fallback = Pink)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) focusRingColor else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Pink.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                AddonLogo(addon = addon, size = 32.dp, fallbackTint = Pink)
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column {
                Text(
                    text = addon.name,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = addon.description,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddonStatusChip(
                        text = stringResource(R.string.settings_status_installed),
                        background = Color(0xFF2563EB).copy(alpha = 0.18f),
                        textColor = Color(0xFF93C5FD)
                    )
                    AddonStatusChip(
                        text = if (isEnabled) stringResource(R.string.settings_enabled) else stringResource(R.string.settings_disabled),
                        background = if (isEnabled) SuccessGreen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                        textColor = if (isEnabled) SuccessGreen else TextSecondary
                    )
                    if (needsSetup) {
                        AddonStatusChip(
                            text = stringResource(R.string.settings_addon_setup_required),
                            background = AddonSetupRequiredColor,
                            textColor = Color.Black
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .border(
                        width = if (isToggleFocused) 2.dp else 0.dp,
                        color = if (isToggleFocused) focusRingColor else Color.Transparent,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(24.dp)
                        .background(
                            color = if (isEnabled) SuccessGreen else Color.White.copy(alpha = 0.2f),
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

            if (AddonRowAction.CONFIGURE in actions) {
                CatalogActionChip(
                    icon = Icons.Default.Settings,
                    isFocused = isConfigureFocused,
                    onClick = onConfigure
                )
            }

            if (AddonRowAction.DELETE in actions) {
                CatalogActionChip(
                    icon = Icons.Default.Delete,
                    isFocused = isDeleteFocused,
                    isDestructive = true,
                    onClick = onDelete
                )
            }
        }
    }
}
