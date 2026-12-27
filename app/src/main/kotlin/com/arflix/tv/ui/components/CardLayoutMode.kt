package com.arflix.tv.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncScope
import com.arflix.tv.di.RepositoryAccessEntryPoint
import com.arflix.tv.util.profilesDataStore
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers

enum class CardLayoutMode {
    LANDSCAPE,
    POSTER
}

const val CARD_LAYOUT_MODE_LANDSCAPE = "Landscape"
const val CARD_LAYOUT_MODE_POSTER = "Poster"

private val cardLayoutModeKey = stringPreferencesKey("card_layout_mode")
private val activeProfileIdKey = stringPreferencesKey("active_profile_id")
private const val CATALOGUE_ROW_LAYOUT_PREFIX = "catalogue_row_layout_"
private object CardLayoutModeRegexes {
    val ALPHANUMERIC_REGEX = Regex("[^a-z0-9_.:-]+")
}

private fun profileCardLayoutModeKey(profileId: String): Preferences.Key<String> {
    return stringPreferencesKey("profile_${profileId}_card_layout_mode")
}

fun catalogueRowLayoutPreferenceName(rowKey: String): String {
    val normalizedRowKey = normalizeCatalogueRowLayoutKey(rowKey)
    return "$CATALOGUE_ROW_LAYOUT_PREFIX$normalizedRowKey"
}

fun profileCatalogueRowLayoutPreferenceName(profileId: String, rowKey: String): String {
    return "profile_${profileId}_${catalogueRowLayoutPreferenceName(rowKey)}"
}

fun catalogueRowLayoutPreferencePrefixFor(profileId: String): String {
    return "profile_${profileId}_$CATALOGUE_ROW_LAYOUT_PREFIX"
}

fun catalogueRowLayoutKeyFromPreferenceName(profileId: String, preferenceName: String): String? {
    val prefix = catalogueRowLayoutPreferencePrefixFor(profileId)
    return preferenceName.removePrefix(prefix).takeIf { it != preferenceName && it.isNotBlank() }
}

fun profileCatalogueRowLayoutModeKey(
    profileId: String,
    rowKey: String
): Preferences.Key<String> {
    return stringPreferencesKey(profileCatalogueRowLayoutPreferenceName(profileId, rowKey))
}

fun normalizeCatalogueRowLayoutKey(rowKey: String): String {
    return rowKey
        .trim()
        .lowercase()
        .replace(CardLayoutModeRegexes.ALPHANUMERIC_REGEX, "_")
        .trim('_')
        .ifBlank { "default" }
}

fun normalizeCardLayoutMode(raw: String?): String {
    return if (raw?.trim()?.equals(CARD_LAYOUT_MODE_POSTER, ignoreCase = true) == true) {
        CARD_LAYOUT_MODE_POSTER
    } else {
        CARD_LAYOUT_MODE_LANDSCAPE
    }
}

fun parseCardLayoutMode(raw: String?): CardLayoutMode {
    return if (normalizeCardLayoutMode(raw) == CARD_LAYOUT_MODE_POSTER) {
        CardLayoutMode.POSTER
    } else {
        CardLayoutMode.LANDSCAPE
    }
}

fun toggledCardLayoutMode(mode: CardLayoutMode): String {
    return if (mode == CardLayoutMode.POSTER) {
        CARD_LAYOUT_MODE_LANDSCAPE
    } else {
        CARD_LAYOUT_MODE_POSTER
    }
}

suspend fun toggleCatalogueRowLayoutMode(
    context: Context,
    rowKey: String
) {
    val normalizedRowKey = normalizeCatalogueRowLayoutKey(rowKey)
    val entryPoint = EntryPointAccessors.fromApplication(
        context,
        RepositoryAccessEntryPoint::class.java
    )
    val profileId = entryPoint.profileManager().getProfileId()
    val key = profileCatalogueRowLayoutModeKey(profileId, normalizedRowKey)
    context.settingsDataStore.edit { prefs ->
        val fallback = normalizeCardLayoutMode(
            prefs[profileCardLayoutModeKey(profileId)] ?: prefs[cardLayoutModeKey]
        )
        val current = parseCardLayoutMode(prefs[key] ?: fallback)
        prefs[key] = toggledCardLayoutMode(current)
    }
    entryPoint.cloudSyncInvalidationBus().markDirty(
        CloudSyncScope.PROFILE_SETTINGS,
        profileId,
        "catalogue row layout"
    )
}

@Composable
fun rememberCardLayoutMode(): CardLayoutMode {
    val context = LocalContext.current
    val modeFlow = remember(context) {
        combine(context.profilesDataStore.data, context.settingsDataStore.data) { profilePrefs, settingsPrefs ->
            val profileId = profilePrefs[activeProfileIdKey].orEmpty().ifBlank { "default" }
            val profileValue = settingsPrefs[profileCardLayoutModeKey(profileId)]
            val legacyValue = settingsPrefs[cardLayoutModeKey]
            parseCardLayoutMode(profileValue ?: legacyValue)
        }
            .distinctUntilChanged()
    }
    val mode by modeFlow.collectAsStateWithLifecycle(initialValue = CardLayoutMode.LANDSCAPE)
    return mode
}

@Composable
fun rememberCatalogueRowLayoutMode(rowKey: String): CardLayoutMode {
    val context = LocalContext.current
    val normalizedRowKey = remember(rowKey) { normalizeCatalogueRowLayoutKey(rowKey) }
    val rowModeFlow = remember(context, normalizedRowKey) {
        combine(context.profilesDataStore.data, context.settingsDataStore.data) { profilePrefs, settingsPrefs ->
            val profileId = profilePrefs[activeProfileIdKey].orEmpty().ifBlank { "default" }
            val rowKey = profileCatalogueRowLayoutModeKey(profileId, normalizedRowKey)
            val profileValue = settingsPrefs[profileCardLayoutModeKey(profileId)]
            val legacyValue = settingsPrefs[cardLayoutModeKey]
            val fallbackValue = normalizeCardLayoutMode(profileValue ?: legacyValue)
            val rowValue = settingsPrefs[rowKey]
            parseCardLayoutMode(rowValue ?: fallbackValue)
        }.distinctUntilChanged()
    }
    val mode by rowModeFlow.collectAsStateWithLifecycle(initialValue = CardLayoutMode.LANDSCAPE)
    return mode
}

internal fun catalogueRowLayoutModes(
    profileId: String,
    settings: Preferences,
    rowKeys: List<String>
): Map<String, CardLayoutMode> {
    val fallback = settings[profileCardLayoutModeKey(profileId)] ?: settings[cardLayoutModeKey]
    return rowKeys.associateWith { rowKey ->
        parseCardLayoutMode(settings[profileCatalogueRowLayoutModeKey(profileId, rowKey)] ?: fallback)
    }
}

@Composable
fun rememberCatalogueRowLayoutModes(rowKeys: List<String>): Map<String, CardLayoutMode> {
    val context = LocalContext.current
    val modesFlow = remember(context, rowKeys) {
        combine(context.profilesDataStore.data, context.settingsDataStore.data) { profilePrefs, settingsPrefs ->
            val profileId = profilePrefs[activeProfileIdKey].orEmpty().ifBlank { "default" }
            catalogueRowLayoutModes(profileId, settingsPrefs, rowKeys)
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }
    val modes by modesFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
    return modes
}
