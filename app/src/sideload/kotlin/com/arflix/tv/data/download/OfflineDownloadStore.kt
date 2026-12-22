package com.arflix.tv.data.download

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Its own file, so the offline records never mix with settings or profile data. */
private val Context.downloadsDataStore by preferencesDataStore(name = "downloads_prefs")

/**
 * Persistence for [OfflineDownload] records.
 *
 * The project has no Room dependency, so the whole (small — one entry per downloaded title)
 * list is stored as a single JSON blob in its own preferences DataStore. Downloads are
 * deliberately NOT profile-scoped: the offline launch path runs before a profile is picked,
 * and a downloaded file on this device belongs to the device.
 */
@Singleton
class OfflineDownloadStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val gson = Gson()
    private val listType = object : TypeToken<List<OfflineDownload>>() {}.type

    val downloads: Flow<List<OfflineDownload>> =
        context.downloadsDataStore.data.map { prefs -> decode(prefs[KEY]) }

    suspend fun snapshot(): List<OfflineDownload> = downloads.first()

    suspend fun get(id: String): OfflineDownload? = snapshot().firstOrNull { it.id == id }

    /** Inserts or replaces by [OfflineDownload.id], keeping newest-first order stable. */
    suspend fun upsert(download: OfflineDownload) = mutate { current ->
        val index = current.indexOfFirst { it.id == download.id }
        if (index >= 0) current.toMutableList().also { it[index] = download } else current + download
    }

    /**
     * Read-modify-write of a single entry inside the DataStore transaction, so concurrent
     * progress updates from the worker can't clobber a status change made elsewhere.
     */
    suspend fun update(id: String, transform: (OfflineDownload) -> OfflineDownload) = mutate { current ->
        current.map { if (it.id == id) transform(it) else it }
    }

    suspend fun remove(id: String) = mutate { current -> current.filterNot { it.id == id } }

    private suspend fun mutate(transform: (List<OfflineDownload>) -> List<OfflineDownload>) {
        context.downloadsDataStore.edit { prefs ->
            prefs[KEY] = gson.toJson(transform(decode(prefs[KEY])), listType)
        }
    }

    private fun decode(raw: String?): List<OfflineDownload> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { gson.fromJson<List<OfflineDownload>>(raw, listType).orEmpty() }
            .onFailure { Log.w(TAG, "Failed to decode downloads: ${it.message}") }
            .getOrDefault(emptyList())
    }

    private companion object {
        const val TAG = "OfflineDownloads"
        val KEY = stringPreferencesKey("offline_downloads_json")
    }
}
