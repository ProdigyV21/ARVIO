package com.arflix.tv.ui.screens.tv.live.dubbing

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncScope
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.di.RepositoryAccessEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Settings > Language > AI dubbing, synced like the AI subtitles: the Google key that channels, films
 * and series are dubbed with, next to the AI key that everything else uses, and the dub this device makes.
 *
 * Google decides by the key whether something is paid for, and the app cannot tell which kind it
 * is. With a key of its own dubbing never spends the money of somebody who pays for the rest.
 */
internal object LiveDubPrefs {
    private val FREE_KEY = stringPreferencesKey("live_dubbing_free_key")

    /**
     * What is saved once somebody has removed the key. An empty one says nothing: it is also what a
     * device has that was never given a key, or that did not know of it until its last update, and
     * such a device must not take the key away from the others.
     */
    private const val REMOVED = "-"

    fun freeKey(prefs: Preferences): String = prefs[FREE_KEY].orEmpty().trim().takeUnless { it == REMOVED }.orEmpty()

    fun freeKeyFlow(context: Context): Flow<String> = context.settingsDataStore.data.map(::freeKey)

    suspend fun setFreeKey(context: Context, key: String) = change(context) { saveFreeKey(it, key) }

    internal fun saveFreeKey(prefs: MutablePreferences, key: String) {
        prefs[FREE_KEY] = key.trim().ifEmpty { REMOVED }
    }

    /** For the other devices; [takeSyncedKey] is the other end. */
    fun syncedKey(prefs: Preferences): String = prefs[FREE_KEY].orEmpty()

    /** [synced]: empty also when it comes from a version without this setting. */
    fun takeSyncedKey(prefs: MutablePreferences, synced: String) {
        if (synced.isNotBlank()) prefs[FREE_KEY] = synced
    }

    /** Whether the player offers [com.arflix.tv.ui.screens.player.dubbing.local.LocalDub] as well, where it can run. */
    val LOCAL = booleanPreferencesKey("local_dubbing_enabled")

    fun isLocalOn(prefs: Preferences): Boolean = prefs[LOCAL] ?: false

    fun isLocalOnFlow(context: Context): Flow<Boolean> = context.settingsDataStore.data.map(::isLocalOn)

    suspend fun toggleLocal(context: Context) = change(context) { it[LOCAL] = !isLocalOn(it) }

    private suspend fun change(context: Context, write: (MutablePreferences) -> Unit) {
        context.settingsDataStore.edit { write(it) }
        EntryPointAccessors.fromApplication(context, RepositoryAccessEntryPoint::class.java)
            .cloudSyncInvalidationBus().markDirty(CloudSyncScope.PROFILE_SETTINGS, reason = "AI dubbing")
    }
}
