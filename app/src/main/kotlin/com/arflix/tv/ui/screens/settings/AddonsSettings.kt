package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.model.Addon
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

/** Where each row of the add-ons page stands, for the remote. */
internal data class AddonRows(val addons: Int) {
    val add: Int = 0
    val community: Int = 1
    val refresh: Int = addons + 2
    val last: Int = refresh

    /** Which add-on is on row [index], if one is. */
    fun addonAt(index: Int): Int? = (index - 2).takeIf { it in 0 until addons }
    fun rowOf(addon: Int): Int = addon + 2
}

@Composable
internal fun StremioAddonsSettings(
    addons: List<Addon>,
    isRefreshing: Boolean,
    focusedIndex: Int,
    onAdd: () -> Unit,
    onBrowse: () -> Unit,
    onOpenMenu: (Addon) -> Unit,
    onRefresh: () -> Unit,
) {
    val refreshAbout = stringResource(if (isRefreshing) R.string.settings_pulling_latest_addon else R.string.settings_refresh_addons_desc)
    if (LocalDeviceType.current.isTouchDevice()) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            MobileSettingsCategory(title = "") {
                MobileSettingsRow(
                    icon = Icons.Default.Add, title = stringResource(R.string.addon_form), subtitle = stringResource(R.string.addon_add_about),
                    value = "", isFocused = false, onClick = onAdd,
                )
                MobileSettingsRow(
                    icon = Icons.Default.Explore, title = stringResource(R.string.settings_community_addons), subtitle = stringResource(R.string.settings_community_addons_desc),
                    value = "", isFocused = false, showDivider = addons.isNotEmpty(), onClick = onBrowse,
                )
                if (addons.isNotEmpty()) MobileSettingsRow(
                    icon = Icons.Default.Refresh, title = stringResource(R.string.refresh_addons), subtitle = refreshAbout,
                    value = null, enabled = !isRefreshing, isFocused = false, showDivider = false, onClick = onRefresh,
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.addon_yours)) {
                addons.forEachIndexed { index, addon ->
                    MobileSourceRow(
                        name = addon.name,
                        state = addonState(addon),
                        onClick = { onOpenMenu(addon) },
                        icon = { AddonLogo(addon = addon, size = 28.dp, fallbackTint = TextSecondary) },
                    )
                    if (index < addons.lastIndex) MobileSourceDivider()
                }
                if (addons.isEmpty()) {
                    Text(stringResource(R.string.settings_no_addons_installed), style = ArflixTypography.body, color = TextSecondary, modifier = Modifier.padding(vertical = 14.dp))
                }
            }
        }
        return
    }
    val rows = AddonRows(addons.size)
    Column {
        SettingsRow(
            icon = Icons.Default.Add, title = stringResource(R.string.addon_form), subtitle = stringResource(R.string.addon_add_about),
            value = "", isFocused = focusedIndex == rows.add, onClick = onAdd, modifier = Modifier.settingsFocusSlot(rows.add),
        )
        Spacer(Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Explore, title = stringResource(R.string.settings_community_addons), subtitle = stringResource(R.string.settings_community_addons_desc),
            value = "", isFocused = focusedIndex == rows.community, onClick = onBrowse, modifier = Modifier.settingsFocusSlot(rows.community),
        )
        Text(
            stringResource(if (addons.isEmpty()) R.string.settings_no_addons_installed else R.string.addon_yours),
            style = ArflixTypography.caption.copy(fontSize = 13.sp, letterSpacing = 0.sp), color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp),
        )
        addons.forEachIndexed { index, addon ->
            SourceRow(
                name = addon.name,
                state = addonState(addon),
                focused = focusedIndex == rows.rowOf(index),
                onClick = { onOpenMenu(addon) },
                modifier = Modifier.settingsFocusSlot(rows.rowOf(index)),
                icon = { AddonLogo(addon = addon, size = 30.dp, fallbackTint = TextSecondary) },
            )
            Spacer(Modifier.height(10.dp))
        }
        SettingsRow(
            icon = Icons.Default.Refresh, title = stringResource(R.string.refresh_addons), subtitle = refreshAbout,
            value = null, isFocused = focusedIndex == rows.refresh, onClick = onRefresh, modifier = Modifier.settingsFocusSlot(rows.refresh),
        )
    }
}
