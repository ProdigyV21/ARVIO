package com.arflix.tv.data.repository

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.StreamIntegrationType
import com.arflix.tv.util.settingsDataStore
import com.google.gson.Gson
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings what was watched on the connected Plex, Jellyfin and Emby servers with other apps into
 * ARVIO: watched titles, where a film was left, and the next episode. The way back is
 * [HomeServerSessionReporter] for plays and [HomeServerRepository.sendWatchedMark] for marks.
 */
@Singleton
class HomeServerWatchSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val homeServers: HomeServerRepository,
    private val traktRepository: TraktRepository,
    private val streamIntegrations: StreamIntegrationRepository,
    private val profileRepository: ProfileRepository,
    private val profileManager: ProfileManager
) {
    private val gson = Gson()
    private val running = Mutex()
    private var lastProfileId = ""
    private var lastRunAtMs = 0L

    /** Returns whether this profile's history changed; does nothing when the last import is recent. */
    suspend fun importIfDue(): Boolean {
        if (!running.tryLock()) return false
        return try {
            val profileId = profileManager.getProfileId()
            val now = System.currentTimeMillis()
            if (profileId == lastProfileId && now - lastRunAtMs in 0 until MIN_INTERVAL_MS) return false
            lastProfileId = profileId
            lastRunAtMs = now
            import(profileId)
        } finally {
            running.unlock()
        }
    }

    private suspend fun import(profileId: String): Boolean {
        homeServers.recogniseUnknownServers()
        if (!streamIntegrations.isIntegrationEnabled(StreamIntegrationType.HOME_SERVER)) return false
        val connections = homeServers.connectionsOfThisProfileOnly(profileRepository.getProfiles().map { it.id })
        if (connections.isEmpty()) return false

        val key = profileManager.profileStringKeyFor(profileId, "home_server_watch_import_v1")
        val importedUntil = decode(context.settingsDataStore.data.first()[key])
        val states = coroutineScope {
            connections.map { connection ->
                async {
                    val server = homeServers.watchStateKey(connection)
                    try {
                        server to homeServers.readWatchState(connection, importedUntil[server] ?: 0L)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Watch state not read: ${e.message}")
                        null
                    }
                }
            }.awaitAll()
        }
        val answered = states.filterNotNull()
        if (answered.isEmpty()) return false
        val changed = traktRepository.importHomeServerWatchState(
            state = answered.map { it.second }.reduce(HomeServerWatchState::plus),
            isComplete = answered.size == states.size
        )
        // By the server's own clock, so one that runs behind does not lose what comes next.
        val newest = answered.mapNotNull { (server, state) ->
            state.watched.maxOfOrNull { it.lastPlayedAtMs }?.takeIf { it > 0L }?.let { server to it }
        }.toMap()
        if (newest.any { (server, at) -> importedUntil[server] != at }) {
            context.settingsDataStore.edit { it[key] = gson.toJson(importedUntil + newest) }
        }
        return changed
    }

    private fun decode(json: String?): Map<String, Long> = runCatching {
        JsonParser.parseString(json.orEmpty()).asJsonObject.entrySet().associate { it.key to it.value.asLong }
    }.getOrDefault(emptyMap())

    private companion object {
        const val TAG = "HomeServerWatchSync"
        const val MIN_INTERVAL_MS = 5 * 60_000L
    }
}
