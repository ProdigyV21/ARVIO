package com.arflix.tv.data.repository
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.model.AutoplayLimits

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.StreamSearchMode
import com.arflix.tv.data.repository.ContinueWatchingItem
import com.arflix.tv.data.news.NewsSourcePreferences
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.ui.components.CARD_LAYOUT_MODE_LANDSCAPE
import com.arflix.tv.ui.components.catalogueRowLayoutKeyFromPreferenceName
import com.arflix.tv.ui.components.catalogueRowLayoutPreferencePrefixFor
import com.arflix.tv.ui.components.mobileHeroStyleKey
import com.arflix.tv.ui.components.normalizeCardLayoutMode
import com.arflix.tv.ui.components.profileCatalogueRowLayoutModeKey
import com.arflix.tv.util.LAST_APP_LANGUAGE_KEY
import com.arflix.tv.util.HOME_PRESENTATION_VERSION
import com.arflix.tv.util.canMergeHomePresentationSetting
import com.arflix.tv.util.restoreHomePresentation
import com.arflix.tv.util.resolveAppLanguage
import com.arflix.tv.util.IPTV_FAVORITES_ON_HOME
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.BackgroundThreadPriority
import com.arflix.tv.util.ACCENT_COLOR_KEY
import com.arflix.tv.util.OLED_BLACK_BACKGROUND_KEY
import com.arflix.tv.util.SKIP_PROFILE_SELECTION_KEY
import com.arflix.tv.util.cloudSyncStateDataStore
import com.arflix.tv.util.settingsDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.max
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconcile local addons to the cloud list — the cloud is authoritative. A local addon that is
 * ABSENT from the cloud was removed on another device, so it is dropped here; this is what makes
 * addon REMOVALS propagate across devices. (The previous behavior UNIONED the two lists, re-adding
 * anything the cloud had dropped, which is exactly why a removal never took effect on other
 * devices.)
 *
 * The tricky case is an EMPTY cloud list, which could be either an intentional "removed everything"
 * or a blank/partial pull. They are told apart by a set-level timestamp: [cloudAddonsUpdatedAt] is
 * bumped on any user add/remove. An empty cloud is honored (all local addons dropped) only when it
 * is genuinely NEWER than what we have ([cloudAddonsUpdatedAt] > [localAddonsUpdatedAt]); otherwise
 * the empty is treated as a bad pull and local addons are preserved.
 *
 * The Boolean (kept for the call sites) is always false: we adopt the cloud, nothing to re-push.
 */
internal fun reconcileAddonsWithCloud(
    cloudAddons: List<Addon>,
    localAddons: List<Addon>,
    cloudAddonsUpdatedAt: Long = 0L,
    localAddonsUpdatedAt: Long = 0L
): Pair<List<Addon>, Boolean> {
    val cloud = cloudAddons.filter { it.id.trim().isNotBlank() }
    if (cloud.isEmpty()) {
        // Intentional removal of everything (STRICTLY newer set-timestamp) → honor it; otherwise
        // this is a blank/partial pull (or a fresh install with default addons) → keep local.
        return if (cloudAddonsUpdatedAt > localAddonsUpdatedAt) {
            emptyList<Addon>() to false
        } else {
            localAddons to false
        }
    }
    // A local set-change newer than the cloud's hasn't been pushed yet — keep it so a stale pull
    // can't revert a just-made local add/remove.
    if (localAddonsUpdatedAt > cloudAddonsUpdatedAt) return localAddons to false
    val reconciled = LinkedHashMap<String, Addon>()
    cloud.forEach { reconciled[it.id.trim()] = it }
    return reconciled.values.toList() to false
}

/**
 * Shared cloud sync logic used by both SettingsViewModel (full push/pull on
 * Settings screen) and ProfileViewModel (pull on profile selection).
 *
 * This repository handles the data layer: build the cloud JSON snapshot,
 * push it to the server, and restore cloud state to local repositories.
 * UI-specific concerns (toasts, loading indicators) are left to the ViewModels.
 */
@Singleton
class CloudSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val profileManager: ProfileManager,
    private val catalogRepository: CatalogRepository,
    private val iptvRepository: IptvRepository,
    private val streamRepository: StreamRepository,
    private val homeServerRepository: HomeServerRepository,
    private val traktRepository: TraktRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val watchlistRepository: WatchlistRepository,
    private val profileAvatarImageManager: ProfileAvatarImageManager,
    private val invalidationBus: CloudSyncInvalidationBus,
    private val pluginDataStore: com.arflix.tv.data.local.PluginDataStore,
    private val syncProviderStore: com.arflix.tv.data.repository.sync.SyncProviderStore,
    private val streamIntegrationRepository: StreamIntegrationRepository
) {
    private val TAG = "CloudSync"
    private val gson = Gson()
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cloudSyncLocalDirtyAtKey = longPreferencesKey("cloud_sync_local_dirty_at")
    private val cloudSyncLastPushAtKey = longPreferencesKey("cloud_sync_last_push_at")
    private val cloudSyncLastAppliedAtKey = longPreferencesKey("cloud_sync_last_applied_at")
    // "<userId>|<sha256 of the local snapshot without updatedAt>|<pushedAtMillis>" of the last
    // successful push, so a push of an unchanged snapshot can be skipped (see pushToCloudLocked).
    private val cloudSyncPushedSnapshotKey = stringPreferencesKey("cloud_sync_pushed_snapshot")
    // Per-field last-writer-wins support (multi-device conflict resolution). `fieldTs` maps a
    // canonical field key ("g:accentColor", "p:<profileId>:autoPlayNext") → epochMs of the last
    // LOCAL change; `fieldBase` stores the value we last stamped, so we can detect local changes by
    // diffing without hooking every write site.
    private val cloudSyncFieldTsKey = stringPreferencesKey("cloud_sync_field_ts")
    private val cloudSyncFieldBaseKey = stringPreferencesKey("cloud_sync_field_base")
    // The same for single items of a list (ItemChangeMerge). In a file of their own: the settings
    // file is written again on every setting change, and these can hold thousands of entries.
    private val itemStampsKey = stringPreferencesKey("item_stamps")
    private val itemBaseKey = stringPreferencesKey("item_base")
    // The save time of the newest account document this device knows completely.
    private val knownDocumentAtKey = longPreferencesKey("known_document_at")
    private val globalDnsProviderKey = stringPreferencesKey(OkHttpProvider.DNS_PROVIDER_PREF_KEY)
    private val customUserAgentKey = stringPreferencesKey(OkHttpProvider.USER_AGENT_PREF_KEY)
    @Volatile
    private var latestLocalDirtyAt: Long = 0L
    private val dirtyStateLock = Any()
    private var localMutationVersion = 0L

    private fun payloadSizeBucket(payload: String): String = when {
        payload.length < 10_000 -> "lt_10kb"
        payload.length < 100_000 -> "lt_100kb"
        payload.length < 1_000_000 -> "lt_1mb"
        else -> "gte_1mb"
    }

    private fun cloudPayloadProfileCount(payload: String): Int? {
        if (payload.isBlank()) return null
        return try {
            val root = JSONObject(payload)
            if (!root.has("profiles")) null else root.optJSONArray("profiles")?.length() ?: 0
        } catch (e: Exception) {
            null
        }
    }

    private fun hasMeaningfulLocalProfiles(profiles: List<Profile>): Boolean {
        if (profiles.isEmpty()) return false
        if (profiles.size > 1) return true

        val profile = profiles.first()
        return !profile.name.equals("Profile 1", ignoreCase = true) ||
            profile.avatarId != 0 ||
            profile.avatarImageVersion > 0L ||
            profile.isKidsProfile ||
            profile.isLocked ||
            !profile.pin.isNullOrBlank()
    }

    suspend fun hasMeaningfulLocalProfiles(): Boolean {
        return hasMeaningfulLocalProfiles(profileRepository.getProfiles())
    }

    private fun shouldRestoreRemoteBeforePush(localPayload: String, remotePayload: String): Boolean {
        val localRank = accountSyncPayloadRestoreRank(localPayload)
        val remoteRank = accountSyncPayloadRestoreRank(remotePayload)

        if (localRank >= 40) return false
        return remoteRank >= 40 && localRank < 40
    }

    private fun mergeAddonsForSharedRestore(addonLists: Iterable<List<Addon>>): List<Addon> {
        val merged = LinkedHashMap<String, Addon>()
        addonLists.flatten().forEach { addon ->
            val id = addon.id.trim()
            if (id.isNotBlank()) {
                val existing = merged[id]
                merged[id] = if (existing == null) addon
                else mergeAddonPreservingSetupAndMetadata(existing, addon, preferIncomingOnTie = false)
            }
        }
        return merged.values.toList()
    }

    private fun parseAddonMetadataByKey(root: JSONObject): Map<String, AddonManifestCacheEntry> {
        val obj = root.optJSONObject("addonMetadataByKey") ?: return emptyMap()
        val result = linkedMapOf<String, AddonManifestCacheEntry>()
        for (rawKey in obj.keys()) {
            val entryObj = obj.optJSONObject(rawKey) ?: continue
            val manifestObj = entryObj.optJSONObject("manifest") ?: continue
            val manifest = parseAddonManifestJson(gson, manifestObj.toString()) ?: continue
            val updatedAt = entryObj.optLong("metadataUpdatedAt", entryObj.optLong("updatedAt", 0L))
            val key = normalizeAddonUrlKey(rawKey).ifBlank { rawKey }
            if (key.isNotBlank()) result[key] = AddonManifestCacheEntry(manifest, updatedAt)
        }
        return result
    }

    private fun enrichAddonsFromCloudMetadata(
        addons: List<Addon>,
        metadataMap: Map<String, AddonManifestCacheEntry>
    ): List<Addon> {
        if (metadataMap.isEmpty()) return addons
        return addons.map { addon ->
            val urlKey = normalizeAddonUrlKey(addon.url)
            val cache = metadataMap[urlKey] ?: metadataMap[addon.id] ?: metadataMap[addon.manifest?.id]
            if (cache != null) enrichAddonWithMetadata(addon, cache.manifest, cache.updatedAt) else addon
        }
    }

    /**
     * Serializes push/pull so they can never overlap. Without this, a manual
     * Save in Settings that coincides with a realtime pull (or a startup pull
     * that coincides with an auto-push) can interleave DataStore writes and
     * leave the local cache diverged from the cloud — which showed up as
     * "sync silently stops, needs logout/login to recover".
     */
    private val cloudSyncMutex = Mutex()

    /** Called after a successful push; true when the account also held changes this device has not read. */
    var onPushCompleted: ((behind: Boolean) -> Unit)? = null

    /**
     * Dirty flag: set to true when a push fails, cleared on next successful push.
     * Callers (HomeViewModel.pullCloudStateOnResume, RealtimeSyncManager periodic sync)
     * can check this and retry the push so failed pushes aren't permanently lost.
     */
    @Volatile
    var isPushDirty: Boolean = false
        private set

    private val remoteRevision = RemoteRevisionTracker()

    /**
     * The account document as downloaded during the current push or pull. One push used to
     * download it twice and one pull up to three times (payload, local rank check, settings
     * merge), which made account-sync-pull the largest server cost by far. Only touched under
     * [cloudSyncMutex]; every push and pull clears it when it starts, and a successful upload
     * clears it, so nothing older than the running operation is ever reused.
     */
    private var operationRemotePayload: String? = null
    private var operationRemoteRevision: String? = null
    private var operationRemotePayloadLoaded = false

    private fun forgetOperationRemotePayload() {
        operationRemotePayload = null
        operationRemoteRevision = null
        operationRemotePayloadLoaded = false
    }

    private suspend fun loadRemotePayloadForOperation(): Result<String?> {
        if (operationRemotePayloadLoaded) return Result.success(operationRemotePayload)
        val result = authRepository.loadAccountSyncDocument()
        result.onSuccess {
            operationRemotePayload = it?.payload
            operationRemoteRevision = it?.revision
            operationRemotePayloadLoaded = true
        }
        return result.map { it?.payload }
    }

    /**
     * True when the account holds something this device has not read or written itself. Costs one tiny
     * request and downloads nothing; a failed request is never reported as news.
     */
    suspend fun remoteHasNews(): Boolean {
        val revision = authRepository.getAccountSyncRevision().getOrNull() ?: return false
        // A push or pull under way may be reading or writing this very revision.
        return cloudSyncMutex.withLock { isNewRemoteRevision(revision) }
    }

    /** The live channel named the account's newest [revision]. False when this device already has it. */
    fun isNewRemoteRevision(revision: String?): Boolean = !remoteRevision.isKnown(revision)

    /** After this device read or wrote the whole document as [revision], saved at [documentAt]. */
    private suspend fun rememberKnownDocument(revision: String?, documentAt: Long) {
        remoteRevision.rebase(revision)
        if (documentAt > 0L) context.cloudSyncStateDataStore.edit { it[knownDocumentAtKey] = documentAt }
    }

    /** An edit by the user in a place that does not report to the sync itself: uploads it within a second. */
    fun uploadSoon(reason: String) {
        markLocalStateDirty()
        invalidationBus.markUserDirty(CloudSyncScope.PROFILE_SETTINGS, reason = reason)
    }

    fun markLocalStateDirty() {
        val dirtyAt = System.currentTimeMillis()
        synchronized(dirtyStateLock) {
            localMutationVersion++
            latestLocalDirtyAt = max(latestLocalDirtyAt, dirtyAt)
            isPushDirty = true
        }
        repositoryScope.launch {
            persistLocalDirty(dirtyAt)
        }
    }

    suspend fun markLocalStateDirtyNow() {
        val dirtyAt = System.currentTimeMillis()
        synchronized(dirtyStateLock) {
            localMutationVersion++
            latestLocalDirtyAt = max(latestLocalDirtyAt, dirtyAt)
            isPushDirty = true
        }
        persistLocalDirty(dirtyAt)
    }

    private suspend fun persistLocalDirty(dirtyAt: Long) {
        if (dirtyAt <= 0L || latestLocalDirtyAt <= 0L) return
        context.settingsDataStore.edit { prefs ->
            if (latestLocalDirtyAt <= 0L) return@edit
            val existing = prefs[cloudSyncLocalDirtyAtKey] ?: 0L
            prefs[cloudSyncLocalDirtyAtKey] = max(existing, dirtyAt)
        }
    }

    private suspend fun markPushFailedDirty() {
        markLocalStateDirtyNow()
    }

    private suspend fun clearLocalDirtyAfterSuccessfulPush(uploadedVersion: Long) {
        context.settingsDataStore.edit { prefs ->
            synchronized(dirtyStateLock) {
                // A successful upload only acknowledges the snapshot it actually sent.
                // Edits made while the network request was in flight still need another push.
                if (localMutationVersion == uploadedVersion) {
                    latestLocalDirtyAt = 0L
                    isPushDirty = false
                    prefs.remove(cloudSyncLocalDirtyAtKey)
                }
            }
            prefs[cloudSyncLastPushAtKey] = System.currentTimeMillis()
        }
    }

    private suspend fun clearStaleLocalDirtyBeforeRemoteRestore() {
        val version = synchronized(dirtyStateLock) { localMutationVersion }
        context.settingsDataStore.edit { prefs ->
            synchronized(dirtyStateLock) {
                if (version == localMutationVersion) {
                    latestLocalDirtyAt = 0L
                    isPushDirty = false
                    prefs.remove(cloudSyncLocalDirtyAtKey)
                }
            }
        }
    }

    suspend fun hasPendingLocalChanges(): Boolean {
        val storedDirtyAt = context.settingsDataStore.data.first()[cloudSyncLocalDirtyAtKey] ?: 0L
        if (storedDirtyAt > 0L) {
            latestLocalDirtyAt = max(latestLocalDirtyAt, storedDirtyAt)
        }
        return isPushDirty || latestLocalDirtyAt > 0L || storedDirtyAt > 0L
    }

    private suspend fun markCloudPayloadApplied(payload: String, payloadHash: Int) {
        val cloudUpdatedAt = try { JSONObject(payload).optLong("updatedAt", 0L) } catch (e: Exception) { 0L }
        context.settingsDataStore.edit { prefs ->
            prefs[cloudSyncLastAppliedAtKey] = cloudUpdatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
            prefs[lastAppliedHashKey] = payloadHash
        }
        val scopes = lastAppliedScopes
        if (scopes.any { it in homeRowScopes }) homeRowsCount.incrementAndGet()
        if (scopes.any { it in continueWatchingScopes }) continueWatchingCount.incrementAndGet()
        if (scopes.isNotEmpty()) _remoteChanges.tryEmit(scopes)
    }

    private val lastAppliedHashKey = androidx.datastore.preferences.core.intPreferencesKey("cloud_sync_last_applied_hash")

    /**
     * Still RESTORED: local state already matches the cloud. Screens that show synced state follow
     * [remoteChanges], which stays silent in this case.
     */
    private suspend fun alreadyUpToDate(payload: String): RestoreResult {
        Log.i(TAG, "Pull skipped identical payload")
        AppLogger.breadcrumb(tag = "CloudSync", message = "pull_skipped_identical_payload", severity = "info")
        rememberKnownDocument(operationRemoteRevision, documentTime(payload))
        return RestoreResult.RESTORED
    }

    private val homeRowsCount = java.util.concurrent.atomic.AtomicLong(0L)
    private val continueWatchingCount = java.util.concurrent.atomic.AtomicLong(0L)

    /** Counts the applied changes Home's rows must be loaded again for. */
    val homeRowsGeneration: Long get() = homeRowsCount.get()

    /** The same for Continue Watching. */
    val continueWatchingGeneration: Long get() = continueWatchingCount.get()

    // Home follows the watchlist, the live channels and the observed settings by itself.
    private val homeRowScopes = setOf(CloudSyncScope.PROFILE_SETTINGS, CloudSyncScope.PROFILES, CloudSyncScope.ADDONS, CloudSyncScope.CATALOGS, CloudSyncScope.ACCOUNT)
    private val continueWatchingScopes = setOf(CloudSyncScope.LOCAL_HISTORY, CloudSyncScope.PROFILE_SETTINGS, CloudSyncScope.PROFILES, CloudSyncScope.ACCOUNT)

    /** What the last applied payload changed on this device; empty when it only confirmed what was here. */
    @Volatile
    private var lastAppliedScopes: Set<CloudSyncScope> = emptySet()

    private val _remoteChanges = MutableSharedFlow<Set<CloudSyncScope>>(extraBufferCapacity = 16)

    /** Another device's changes, right after they were stored here, for the screens that show them. */
    val remoteChanges: Flow<Set<CloudSyncScope>> = _remoteChanges.asSharedFlow()

    enum class RestoreResult { RESTORED, NO_BACKUP, FAILED }

    // ── Data class for per-profile settings stored in cloud ──

    data class CloudProfileSettings(
        val defaultSubtitle: String = "Off",
        val defaultAudioLanguage: String = "Auto (Original)",
        val contentLanguage: String = "en-US",
        val subtitleSize: String = "Medium",
        val subtitleColor: String = "White",
        val subtitleStyle: String = "Bold",
        val subtitleOutlineColor: String? = null,
        val subtitleFont: String = "System",
        val subtitleOffset: String = "Bottom",
        val subtitleStylized: Boolean = true,
        val cardLayoutMode: String = CARD_LAYOUT_MODE_LANDSCAPE,
        val frameRateMatchingMode: String = "Off",
        val autoPlayNext: Boolean = true,
        val autoPlaySingleSource: Boolean = true,
        val autoPlayMinQuality: String = "Any",
        val autoPlayMaxQuality: String? = null,
        val autoPlayMaxSizeGb: Int? = null,
        val homePresentationVersion: Int = 0,
        val trailerAutoPlay: Boolean = true,
        val trailerSoundEnabled: Boolean = false,
        val trailerDelaySeconds: Int = com.arflix.tv.ui.screens.home.DEFAULT_TRAILER_DELAY_SECONDS,
        val trailerInCards: Boolean = true,
        /** [com.arflix.tv.ui.screens.home.TvHomeStyle.id], for the web app. This app reads the two toggles below. */
        val tvHomeStyle: String? = null,
        // The style as every app version knows it. Null from older clients: keep the local style.
        val netflixHomeStyle: Boolean? = null,
        val netflixHomeBackdrop: Boolean? = null,
        /** Home banner slides and their order. Blank (never chosen) or null (older clients) keeps the local choice. */
        val homeBillboard: String? = null,
        val watchlistOnHome: Boolean? = null,
        val hiddenNavigationSections: List<String>? = null,
        val clockFormat: String = "24h",
        val guideRowCount: Int? = null,
        val showBudget: Boolean = true,
        val showEpisodeRatings: Boolean = false,
        val animeEpisodeStructuring: String = AnimeStructuringStyle.BROADCAST.id,
        val iptvFavoritesOnHome: Boolean = true,
        /** Favorite channels play on their Home card (default on). Null from older clients keeps the local choice. */
        val channelPreviewsOnHome: Boolean? = null,
        val showLoadingStats: Boolean? = null,
        // Older clients omit this field; do not reset an opted-in TV on restore.
        val showAddonStreamDetails: Boolean? = null,
        /** Seek-bar thumbnails (default on). Null from older clients keeps the local choice. */
        val seekThumbnailsEnabled: Boolean? = null,
        /** Second-choice audio language ("Off" = none). Null from older clients keeps the local choice. */
        val secondaryAudioLanguage: String? = null,
        /** Custom poster URL template ("" = off). Null from older clients keeps the local value. */
        val customPosterTemplate: String? = null,
        /** Switch to the next source when one fails (default on). Null from older clients keeps the local choice. */
        val autoSourceFailover: Boolean? = null,
        /** Open streams in another video app (default off). Null from older clients keeps the local choice. */
        val externalPlayer: Boolean? = null,
        val spoilerBlurEnabled: Boolean = false,
        val volumeBoostDb: Int = 0,
        val includeSpecials: Boolean = false,
        val dnsProvider: String = "system",
        val subtitleUsageJson: String = "",
        val subtitleSettingsUpdatedAt: Long = 0L,
        val secondarySubtitle: String = "Off",
        val filterSubtitlesByLanguage: Boolean = true,
        val useForcedSubtitles: Boolean = false,
        val homeServerConnectionJson: String? = null,
        val torrServerBaseUrl: String? = null,
        val catalogueRowLayoutModes: Map<String, String> = emptyMap(),
        val streamSearchMode: String = StreamSearchMode.PARALLEL.id,
        val streamProvidersCustomOrder: String = "",
        val streamIntegrationsMacroOrder: String = "",
        val streamMacroEnabledMap: Map<String, Boolean> = emptyMap(),
        val streamProviderEnabledMap: Map<String, Boolean> = emptyMap(),
        /**
         * Addon catalogs a parent approved for this kids profile (KidsTrustedCatalogs). Only the
         * approvals sync; each device records the titles they list as its catalogs load. Null
         * from older clients, which must not clear approvals.
         */
        val kidsCatalogApprovals: List<String>? = null,
        /** The Music tab's addons and the user's liked songs, favourites and playlists (JSON). Null keeps local. */
        val musicAddonsJson: String? = null,
        val musicCollectionsJson: String? = null,
        /** The Music tab's listening history and searches, for its recommendations (JSON). Null keeps local. */
        val musicTasteJson: String? = null,
        /** Followed sports teams and leagues (JSON). Null from older clients keeps the local list. */
        val sportsFollowsJson: String? = null,
        // Appearance/player toggles that used to stay on one device. Null (older clients, or never
        // set here) keeps the local value.
        val smoothScrolling: Boolean? = null,
        val comingUpOnHome: Boolean? = null,
        val autoSkipIntro: Boolean? = null,
        val autoSkipOutro: Boolean? = null,
        val audioNormalization: Boolean? = null,
        /** The exact subtitle size and height behind the named steps above. */
        val subtitleSizePct: Int? = null,
        val subtitleVerticalPct: Int? = null,
        val newsSourcesJson: String? = null,
        val mobileHomeHeroStyle: String? = null,
        /** Show a channel that several sources carry once in Live TV (default on). */
        val iptvMergeSourceChannels: Boolean? = null,
    )

    // ── DataStore key helpers ──

    private fun contentLanguageKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "content_language")
    private fun animeEpisodeStructuringKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, com.arflix.tv.data.model.AnimeStructuringStyle.PREFERENCE_KEY)
    private fun trailerAutoPlayKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "trailer_auto_play")
    private fun trailerSoundEnabledKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "trailer_sound_enabled")
    private fun trailerInCardsKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "trailer_in_cards")
    private fun netflixHomeStyleKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.home.NETFLIX_HOME_STYLE_KEY)
    private fun netflixHomeBackdropKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.home.NETFLIX_HOME_BACKDROP_KEY)
    private fun watchlistOnHomeKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.util.WATCHLIST_ON_HOME)
    private fun trailerDelayKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "trailer_delay_seconds")
    private fun clockFormatKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "clock_format")
    private fun guideRowCountKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "guide_row_count")
    private fun showBudgetKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "show_budget_on_home")
    private fun showEpisodeRatingsKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "show_episode_ratings")
    private fun iptvFavoritesOnHomeKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, IPTV_FAVORITES_ON_HOME)
    private fun channelPreviewsOnHomeKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.util.CHANNEL_PREVIEWS_ON_HOME)
    private fun showLoadingStatsKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "show_loading_stats")
    private fun spoilerBlurKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "spoiler_blur")
    private fun seekThumbnailsKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_PREF)
    private fun customPosterTemplateKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, com.arflix.tv.util.CustomPosterTemplate.PREF_NAME)
    private fun secondaryAudioLanguageKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, com.arflix.tv.ui.screens.player.SECONDARY_AUDIO_LANGUAGE_PREF)
    private fun autoSourceFailoverKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.player.AUTO_SOURCE_FAILOVER_PREF)
    private fun externalPlayerKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.player.EXTERNAL_PLAYER_PREF)
    private fun volumeBoostDbKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "volume_boost_db")
    private fun dnsProviderKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "dns_provider")
    private fun subtitleUsageKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_usage_v1")
    private fun subtitleSettingsUpdatedAtKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_settings_updated_at")

    private fun subtitleSizeKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_size")
    private fun subtitleColorKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_color")
    private fun subtitleOffsetKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_offset")
    private fun subtitleStyleKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_style")
    private fun subtitleOutlineColorKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_outline_color")
    private fun subtitleFontKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "subtitle_font")
    private fun subtitleStylizedKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "subtitle_stylized")
    private fun iptvHiddenGroupsKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "iptv_hidden_groups")
    private fun iptvGroupOrderKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "iptv_group_order")
    private fun secondarySubtitleKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "secondary_subtitle")
    private fun filterSubtitlesByLanguageKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "filter_subtitles_by_lang")
    private fun useForcedSubtitlesKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "use_forced_subtitles")
    private fun defaultSubtitleKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "default_subtitle")
    private fun defaultAudioLanguageKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "default_audio_language")
    private fun cardLayoutModeKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "card_layout_mode")
    private fun frameRateMatchingModeKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "frame_rate_matching_mode")
    private fun autoPlayNextKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "auto_play_next")
    private fun autoPlaySingleSourceKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "auto_play_single_source")
    private fun autoPlayMinQualityKeyFor(profileId: String) =
        profileManager.profileStringKeyFor(profileId, "auto_play_min_quality")
    private fun includeSpecialsKeyFor(profileId: String) =
        profileManager.profileBooleanKeyFor(profileId, "include_specials")
    private fun dnsProviderKey() = profileManager.profileStringKey("dns_provider")
    private fun subtitleUsageKey() = profileManager.profileStringKey("subtitle_usage_v1")
    private fun subtitleSettingsUpdatedAtKey() = profileManager.profileStringKey("subtitle_settings_updated_at")

    // Global AI subtitle keys (non-profile-scoped, device-wide)
    private val subtitleAiEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_ai_enabled")
    private val subtitleAiAutoSelectKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_ai_auto_select")
    private val subtitleAiFindBestMatchKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_ai_find_best_match")
    private val subtitleHearingSyncKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_hearing_sync_v2")
    private val subtitlePreloadEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_preload_enabled")
    private val dolbyVisionCompatKey = androidx.datastore.preferences.core.booleanPreferencesKey("dolby_vision_compat")
    private val subtitleAiApiKeyKey = androidx.datastore.preferences.core.stringPreferencesKey("subtitle_ai_api_key")
    private val subtitleAiModelKey = androidx.datastore.preferences.core.stringPreferencesKey("subtitle_ai_model")
    private val subtitleRemoveHearingImpairedKey = androidx.datastore.preferences.core.booleanPreferencesKey("subtitle_remove_hearing_impaired")

    // Active-profile key shortcuts (used for legacy flat fields in snapshot)
    private fun defaultSubtitleKey() = profileManager.profileStringKey("default_subtitle")
    private fun defaultAudioLanguageKey() = profileManager.profileStringKey("default_audio_language")
    private fun cardLayoutModeKey() = profileManager.profileStringKey("card_layout_mode")
    private fun frameRateMatchingModeKey() = profileManager.profileStringKey("frame_rate_matching_mode")
    private fun autoPlayNextKey() = profileManager.profileBooleanKey("auto_play_next")
    private fun autoPlaySingleSourceKey() = profileManager.profileBooleanKey("auto_play_single_source")
    private fun autoPlayMinQualityKey() = profileManager.profileStringKey("auto_play_min_quality")
    private fun autoPlayMaxQualityKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "auto_play_max_quality")
    private fun autoPlayMaxSizeKeyFor(profileId: String) = profileManager.profileIntKeyFor(profileId, "auto_play_max_size_gb")
    private fun includeSpecialsKey() = profileManager.profileBooleanKey("include_specials")

    private fun catalogueRowLayoutModesForProfile(
        prefs: androidx.datastore.preferences.core.Preferences,
        profileId: String
    ): Map<String, String> {
        val prefix = catalogueRowLayoutPreferencePrefixFor(profileId)
        return prefs.asMap()
            .mapNotNull { (key, value) ->
                val rowKey = catalogueRowLayoutKeyFromPreferenceName(profileId, key.name)
                    ?: return@mapNotNull null
                val normalized = normalizeCardLayoutMode(value as? String)
                if (key.name.startsWith(prefix)) rowKey to normalized else null
            }
            .toMap()
    }

    // ── Normalize helpers ──

    private fun normalizeFrameRateMode(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "off" -> "Off"
            "seamless", "seamless only", "only if seamless", "only_if_seamless" -> "Seamless only"
            "always" -> "Always"
            else -> "Off"
        }
    }

    private fun normalizeAutoPlayMinQuality(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "any" -> "Any"
            "720p", "hd" -> "720p"
            "1080p", "fullhd", "fhd" -> "1080p"
            "4k", "2160p", "uhd" -> "4K"
            else -> "Any"
        }
    }

    // ══════════════════════════════════════════════════════════
    //  PER-FIELD TIMESTAMP LAST-WRITER-WINS (multi-device merge)
    // ══════════════════════════════════════════════════════════
    //
    // The cloud payload is one whole-account blob written last-writer-wins with no clock, so an
    // already-open device can revert a peer's setting by pushing its stale snapshot. To fix that
    // without a backend change, every scalar setting carries a per-field `fieldUpdatedAt` timestamp
    // and both PUSH and APPLY merge field-by-field: a field is only overwritten by a value with a
    // NEWER timestamp. Scope = genuine globals + per-profile settings; list domains keep their
    // existing merges; `defaultSubtitle` keeps its own `subtitleSettingsUpdatedAt` logic.

    private val globalMergeKeys = listOf(
        "accentColor", "oledBlackBackground", "skipProfileSelection", "customUserAgent",
        "dnsProvider", "subtitleAiEnabled", "subtitleAiAutoSelect", "subtitleAiFindBestMatch",
        "subtitlePreloadEnabled", "dolbyVisionCompatEnabled", "subtitleAiApiKey",
        "subtitleAiModel", "subtitleAiPremium", "subtitleRemoveHearingImpaired", "telegramSearchOnClickOnly",
        "subtitleHearingSyncV2", "liveAiSubsEnabled", "liveAiSubsAutoStart", "liveDubbingFreeKey", "localDubbingEnabled", "pluginsEnabled", "liveNightAudio"
    )
    // Per-profile fields excluded from the generic merge (handled by their own logic / not values).
    private val profileMergeExclude = setOf("defaultSubtitle", "subtitleSettingsUpdatedAt")

    /** Canonical field keys present in [root]: "g:<globalKey>" and "p:<profileId>:<field>". */
    private fun mergeKeysOf(root: JSONObject): List<String> {
        val keys = ArrayList<String>()
        for (g in globalMergeKeys) if (root.has(g)) keys.add("g:$g")
        root.optJSONObject("profileSettingsById")?.let { ps ->
            for (pid in ps.keys()) {
                ps.optJSONObject(pid)?.let { p ->
                    for (f in p.keys()) if (f !in profileMergeExclude) keys.add("p:$pid:$f")
                }
            }
        }
        keys.addAll(IptvCloudFields.keys(root))
        keys.addAll(CatalogCloudFields.keys(root))
        return keys
    }

    private fun mergeFieldValue(root: JSONObject, key: String): Any? {
        if (key.startsWith("c:")) return CatalogCloudFields.value(root, key)
        if (key.startsWith("i:")) return IptvCloudFields.value(root, key)
        if (key.startsWith("g:")) {
            val k = key.substring(2)
            return if (root.has(k)) root.get(k) else null
        }
        val rest = key.substring(2)
        val pid = rest.substringBefore(':')
        val field = rest.substringAfter(':')
        val p = root.optJSONObject("profileSettingsById")?.optJSONObject(pid) ?: return null
        return if (p.has(field)) p.get(field) else null
    }

    private fun setMergeFieldValue(root: JSONObject, key: String, value: Any) {
        if (key.startsWith("c:")) {
            CatalogCloudFields.put(root, key, value)
            return
        }
        if (key.startsWith("g:")) {
            root.put(key.substring(2), value)
            return
        }
        val rest = key.substring(2)
        val pid = rest.substringBefore(':')
        val field = rest.substringAfter(':')
        val ps = root.optJSONObject("profileSettingsById") ?: JSONObject().also { root.put("profileSettingsById", it) }
        val p = ps.optJSONObject(pid) ?: JSONObject().also { ps.put(pid, it) }
        p.put(field, value)
    }

    private suspend fun loadJsonMap(key: androidx.datastore.preferences.core.Preferences.Key<String>): JSONObject {
        val raw = context.settingsDataStore.data.first()[key]
        return try {
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(
                throwable = e,
                context = mapOf(
                    "error_area" to "CloudSync",
                    "cloud_flow" to "load_json_map",
                    "pref_key" to key.name
                )
            )
            JSONObject()
        }
    }

    /**
     * Diff current local field values in [localRoot] against the stored baseline; stamp changed
     * fields with now() and persist the timestamp + baseline maps. Returns the timestamp map so the
     * caller can embed it as `fieldUpdatedAt`. Generic — no per-write hooks; a change is stamped on
     * the next snapshot build, within the push debounce.
     */
    private suspend fun stampAndLoadFieldTs(localRoot: JSONObject, capturedTimestamps: JSONObject): JSONObject {
        var tsMap = JSONObject()
        val now = AccountClock.now()
        context.settingsDataStore.edit { prefs ->
            tsMap = prefs[cloudSyncFieldTsKey]?.let(::JSONObject) ?: JSONObject()
            val baseMap = prefs[cloudSyncFieldBaseKey]?.let(::JSONObject) ?: JSONObject()
            IptvCloudFields.reconcileSnapshot(localRoot, tsMap, baseMap, capturedTimestamps)
            CatalogCloudFields.reconcileSnapshot(localRoot, tsMap, baseMap, capturedTimestamps)
            var changed = false
            for (key in mergeKeysOf(localRoot)) {
                val current = mergeFieldValue(localRoot, key)?.toString() ?: continue
                val base = if (baseMap.has(key)) baseMap.optString(key) else null
                if (base == null) {
                    // A first baseline is not evidence of a local edit. Keep it untimestamped
                    // so a fresh installation cannot overwrite a peer's existing preferences.
                    baseMap.put(key, current)
                    changed = true
                } else if (base != current && sameJsonText(base, current)) {
                    // The same content written in another order (by the server or the web) is no edit.
                    baseMap.put(key, current)
                    changed = true
                } else if (base != current) {
                    baseMap.put(key, current)
                    tsMap.put(key, maxOf(now, tsMap.optLong(key, 0) + 1))
                    changed = true
                }
            }
            if (changed) {
                prefs[cloudSyncFieldTsKey] = tsMap.toString()
                prefs[cloudSyncFieldBaseKey] = baseMap.toString()
            }
        }
        return tsMap
    }

    /** Puts `itemChangesByProfile` in [root], with a stamp for every list item changed since the last look. */
    private suspend fun stampItemChanges(root: JSONObject) {
        val stored = context.cloudSyncStateDataStore.data.first()
        val state = ItemChangeMerge.LocalState.parse(stored[itemStampsKey], stored[itemBaseKey])
        if (ItemChangeMerge.stampLocalChanges(root, state, AccountClock.now())) saveItemState(state)
    }

    private suspend fun saveItemState(state: ItemChangeMerge.LocalState) {
        context.cloudSyncStateDataStore.edit {
            it[itemStampsKey] = state.stamps.toString()
            it[itemBaseKey] = state.base.toString()
        }
    }

    /**
     * After applying a merged remote payload, reset the local baseline + timestamps to match it so
     * the next snapshot build doesn't re-stamp remote-applied values as fresh local changes (which
     * would ping-pong them back).
     */
    private suspend fun persistFieldStateFromApplied(appliedRoot: JSONObject) {
        val ts = appliedRoot.optJSONObject("fieldUpdatedAt") ?: JSONObject()
        val base = JSONObject()
        for (key in mergeKeysOf(appliedRoot)) {
            mergeFieldValue(appliedRoot, key)?.let { base.put(key, it.toString()) }
        }
        context.settingsDataStore.edit {
            // A user can edit IPTV while a remote snapshot is being applied.
            // Do not erase its atomic deletion timestamp or its matching baseline.
            val currentTs = it[cloudSyncFieldTsKey]?.let(::JSONObject) ?: JSONObject()
            val currentBase = it[cloudSyncFieldBaseKey]?.let(::JSONObject) ?: JSONObject()
            for (key in currentTs.keys()) {
                if ((key.startsWith("i:") || key.startsWith("c:")) && currentTs.optLong(key) > ts.optLong(key)) {
                    ts.put(key, currentTs.get(key))
                    if (currentBase.has(key)) base.put(key, currentBase.get(key))
                }
            }
            it[cloudSyncFieldTsKey] = ts.toString()
            it[cloudSyncFieldBaseKey] = base.toString()
        }
    }

    /** [otherHadNews]: the other side held a newer change, of a setting or of a single list item. */
    private data class SettingsMergeResult(val json: String, val otherHadNews: Boolean)

    /**
     * Field-level last-writer-wins: returns [baseStr] with each merge field replaced by [otherStr]'s
     * value where [otherStr]'s per-field timestamp is strictly newer; `fieldUpdatedAt` becomes the
     * per-key max. Lists with per-item stamps merge item by item ([ItemChangeMerge]). Used both ways: on PUSH
     * base=local/other=remote (never write a field older than cloud's); on APPLY base=remote/
     * other=local (never let an older remote value overwrite a newer-unpushed local one).
     */
    private fun mergeSettingsByTimestamp(
        baseStr: String,
        otherStr: String,
        unstamped: ItemChangeMerge.Unstamped,
    ): SettingsMergeResult {
        val base = try { JSONObject(baseStr) } catch (e: JSONException) { null } ?: return SettingsMergeResult(baseStr, false)
        val other = try { JSONObject(otherStr) } catch (e: JSONException) { null } ?: return SettingsMergeResult(baseStr, false)
        // Read before the settings merge below replaces whole lists by the newest upload's.
        val baseItems = ItemChangeMerge.read(base)
        val otherItems = ItemChangeMerge.read(other)
        val baseTs = base.optJSONObject("fieldUpdatedAt") ?: JSONObject()
        val otherTs = other.optJSONObject("fieldUpdatedAt") ?: JSONObject()
        val mergedTs = try { JSONObject(baseTs.toString()) } catch (e: JSONException) { JSONObject() }
        val otherWon = HashSet<String>()
        val allKeys = LinkedHashSet<String>().apply { addAll(mergeKeysOf(base)); addAll(mergeKeysOf(other)) }
        for (key in allKeys) {
            if (key.startsWith("i:")) continue
            if (key.startsWith("p:")) {
                val rest = key.substring(2)
                val profileId = rest.substringBefore(':')
                val baseVersion = base.optJSONObject("profileSettingsById")
                    ?.optJSONObject(profileId)?.optInt("homePresentationVersion", 0) ?: 0
                val otherVersion = other.optJSONObject("profileSettingsById")
                    ?.optJSONObject(profileId)?.optInt("homePresentationVersion", 0) ?: 0
                // A legacy timestamp must not reintroduce pre-2.3 defaults on push or pull.
                if (!canMergeHomePresentationSetting(rest.substringAfter(':'), baseVersion, otherVersion)) continue
            }
            val bt = baseTs.optLong(key, 0L)
            val ot = otherTs.optLong(key, 0L)
            if (ot > bt) {
                val v = mergeFieldValue(other, key)
                if (v != null) {
                    setMergeFieldValue(base, key, v)
                    mergedTs.put(key, ot)
                    otherWon.add(key)
                }
            } else if (bt > 0L) {
                mergedTs.put(key, bt)
            }
        }
        base.put("fieldUpdatedAt", mergedTs)
        otherWon.addAll(IptvCloudFields.merge(base, other))
        WatchlistCloudFields.merge(base, other)
        val otherHadNewerItems = ItemChangeMerge.mergeInto(base, baseItems, otherItems, unstamped, AccountClock.now())
        return SettingsMergeResult(base.toString(), otherWon.isNotEmpty() || otherHadNewerItems)
    }

    // ══════════════════════════════════════════════════════════
    //  BUILD CLOUD SNAPSHOT JSON
    // ══════════════════════════════════════════════════════════

    /**
     * Builds the full cloud snapshot JSON for all profiles.
     * This replaces the SettingsViewModel version and does NOT reference any UI state.
     */
    suspend fun buildCloudSnapshotJson(): String = withContext(Dispatchers.IO) {
        // One at a time: an older reading that finishes later would look like the user undoing an edit.
        snapshotMutex.withLock { buildCloudSnapshotJsonOffMain() }
    }

    private val snapshotMutex = Mutex()

    private suspend fun buildCloudSnapshotJsonOffMain(): String {
        val prefs = context.settingsDataStore.data.first()
        val root = JSONObject()
        val profiles = profileRepository.getProfiles()
        val globalDnsProvider = prefs[globalDnsProviderKey] ?: prefs[dnsProviderKey()] ?: "system"

        // Per-profile settings
        val profileSettingsById = buildMap<String, CloudProfileSettings> {
            profiles.forEach { profile ->
                val streamCloudState = streamIntegrationRepository.exportCloudSettingsForProfile(prefs, profile.id)
                put(
                    profile.id,
                    CloudProfileSettings(
                        defaultSubtitle = prefs[defaultSubtitleKeyFor(profile.id)] ?: "Off",
                        defaultAudioLanguage = prefs[defaultAudioLanguageKeyFor(profile.id)] ?: "Auto (Original)",
                        contentLanguage = resolveAppLanguage(prefs, profile.id),

                        homePresentationVersion = HOME_PRESENTATION_VERSION,
                        trailerAutoPlay = prefs[trailerAutoPlayKeyFor(profile.id)] ?: true,
                        trailerSoundEnabled = prefs[trailerSoundEnabledKeyFor(profile.id)] ?: false,
                        trailerDelaySeconds = prefs[trailerDelayKeyFor(profile.id)]?.toIntOrNull() ?: com.arflix.tv.ui.screens.home.DEFAULT_TRAILER_DELAY_SECONDS,
                        trailerInCards = prefs[trailerInCardsKeyFor(profile.id)] ?: true,
                        tvHomeStyle = com.arflix.tv.ui.screens.home.storedTvHomeStyle(prefs, profile.id).id,
                        netflixHomeStyle = prefs[netflixHomeStyleKeyFor(profile.id)] ?: true,
                        netflixHomeBackdrop = prefs[netflixHomeBackdropKeyFor(profile.id)] ?: true,
                        homeBillboard = com.arflix.tv.ui.screens.home.storedHomeBillboard(prefs, profile.id),
                        watchlistOnHome = prefs[watchlistOnHomeKeyFor(profile.id)] ?: false,
                        hiddenNavigationSections = com.arflix.tv.util.navigationSectionsForCloud(prefs, profile.id),
                        clockFormat = prefs[clockFormatKeyFor(profile.id)] ?: "24h",
                        guideRowCount = prefs[guideRowCountKeyFor(profile.id)]?.toIntOrNull()
                            ?.takeIf { it in 6..10 } ?: 0,
                        showBudget = prefs[showBudgetKeyFor(profile.id)] ?: true,
                        showEpisodeRatings = prefs[showEpisodeRatingsKeyFor(profile.id)] ?: false,
                        animeEpisodeStructuring = prefs[animeEpisodeStructuringKeyFor(profile.id)] ?: AnimeStructuringStyle.BROADCAST.id,
                        iptvFavoritesOnHome = prefs[iptvFavoritesOnHomeKeyFor(profile.id)] ?: true,
                        channelPreviewsOnHome = prefs[channelPreviewsOnHomeKeyFor(profile.id)] ?: true,
                        showLoadingStats = prefs[showLoadingStatsKeyFor(profile.id)] ?: true,
                        showAddonStreamDetails = prefs[com.arflix.tv.util.addonStreamDetailsKey(profile.id)] ?: false,
                        seekThumbnailsEnabled = prefs[seekThumbnailsKeyFor(profile.id)] ?: true,
                        secondaryAudioLanguage = prefs[secondaryAudioLanguageKeyFor(profile.id)] ?: "Off",
                        customPosterTemplate = prefs[customPosterTemplateKeyFor(profile.id)].orEmpty(),
                        autoSourceFailover = prefs[autoSourceFailoverKeyFor(profile.id)] ?: true,
                        externalPlayer = prefs[externalPlayerKeyFor(profile.id)] ?: false,
                        spoilerBlurEnabled = prefs[spoilerBlurKeyFor(profile.id)] ?: false,
                        volumeBoostDb = prefs[volumeBoostDbKeyFor(profile.id)]?.toIntOrNull()?.coerceIn(0, 15) ?: 0,
                        dnsProvider = prefs[dnsProviderKeyFor(profile.id)] ?: globalDnsProvider,
                        subtitleUsageJson = prefs[subtitleUsageKeyFor(profile.id)] ?: "",
                        subtitleSettingsUpdatedAt = prefs[subtitleSettingsUpdatedAtKeyFor(profile.id)]?.toLongOrNull() ?: 0L,
                        subtitleSize = prefs[subtitleSizeKeyFor(profile.id)] ?: "Medium",
                        subtitleColor = prefs[subtitleColorKeyFor(profile.id)] ?: "White",
                        subtitleOffset = prefs[subtitleOffsetKeyFor(profile.id)] ?: "Bottom",
                        subtitleStyle = prefs[subtitleStyleKeyFor(profile.id)] ?: "Bold",
                        subtitleOutlineColor = prefs[subtitleOutlineColorKeyFor(profile.id)],
                        subtitleFont = prefs[subtitleFontKeyFor(profile.id)] ?: "System",
                        subtitleStylized = prefs[subtitleStylizedKeyFor(profile.id)] ?: true,
                        secondarySubtitle = prefs[secondarySubtitleKeyFor(profile.id)] ?: "Off",
                        filterSubtitlesByLanguage = prefs[filterSubtitlesByLanguageKeyFor(profile.id)] ?: true,
                        useForcedSubtitles = prefs[useForcedSubtitlesKeyFor(profile.id)] ?: false,
                        homeServerConnectionJson = homeServerRepository.exportCloudConnectionsJsonForProfile(profile.id),
                        torrServerBaseUrl = streamRepository.exportTorrServerBaseUrlForProfile(profile.id),
                        catalogueRowLayoutModes = catalogueRowLayoutModesForProfile(prefs, profile.id),
                        cardLayoutMode = normalizeCardLayoutMode(
                            prefs[cardLayoutModeKeyFor(profile.id)] ?: CARD_LAYOUT_MODE_LANDSCAPE
                        ),
                        frameRateMatchingMode = normalizeFrameRateMode(
                            prefs[frameRateMatchingModeKeyFor(profile.id)] ?: "Off"
                        ),
                        autoPlayNext = prefs[autoPlayNextKeyFor(profile.id)] ?: true,
                        autoPlaySingleSource = prefs[autoPlaySingleSourceKeyFor(profile.id)] ?: true,
                        autoPlayMinQuality = normalizeAutoPlayMinQuality(
                            prefs[autoPlayMinQualityKeyFor(profile.id)] ?: "Any"
                        ),
                        includeSpecials = prefs[includeSpecialsKeyFor(profile.id)] ?: false,
                        autoPlayMaxQuality = AutoplayLimits.normalizeQuality(prefs[autoPlayMaxQualityKeyFor(profile.id)]),
                        autoPlayMaxSizeGb = AutoplayLimits.normalizeSizeGb(prefs[autoPlayMaxSizeKeyFor(profile.id)] ?: 0),
                        streamSearchMode = streamCloudState.searchMode,
                        streamProvidersCustomOrder = streamCloudState.customProviderOrder,
                        streamIntegrationsMacroOrder = streamCloudState.macroCategoryOrder,
                        streamMacroEnabledMap = streamCloudState.macroEnabledMap,
                        streamProviderEnabledMap = streamCloudState.providerEnabledMap,
                        kidsCatalogApprovals = prefs[KidsTrustedCatalogs.approvalsKey(profile.id)]?.sorted(),
                        musicAddonsJson = prefs[com.arflix.tv.music.MusicCloudKeys.addons(profile.id)],
                        musicCollectionsJson = prefs[com.arflix.tv.music.MusicCloudKeys.collections(profile.id)],
                        musicTasteJson = prefs[com.arflix.tv.music.MusicCloudKeys.taste(profile.id)],
                        sportsFollowsJson = prefs[SportsCloudKeys.follows(profile.id)],
                        smoothScrolling = prefs[profileManager.profileBooleanKeyFor(profile.id, "smooth_scrolling")],
                        comingUpOnHome = prefs[profileManager.profileBooleanKeyFor(profile.id, com.arflix.tv.ui.screens.home.COMING_UP_ON_HOME)],
                        autoSkipIntro = prefs[profileManager.profileBooleanKeyFor(profile.id, "auto_skip_intro")],
                        autoSkipOutro = prefs[profileManager.profileBooleanKeyFor(profile.id, "auto_skip_outro")],
                        audioNormalization = prefs[profileManager.profileBooleanKeyFor(profile.id, "audio_normalization")],
                        subtitleSizePct = prefs[profileManager.profileIntKeyFor(profile.id, "subtitle_size_pct")],
                        subtitleVerticalPct = prefs[profileManager.profileIntKeyFor(profile.id, "subtitle_vertical_pct")],
                        newsSourcesJson = prefs[NewsSourcePreferences.key(profile.id)],
                        mobileHomeHeroStyle = prefs[mobileHeroStyleKey(profile.id)],
                        iptvMergeSourceChannels = prefs[profileManager.profileStringKeyFor(profile.id, "iptv_merge_source_channels")] != "false",
                    )
                )
            }
        }

        root.put("version", 1)
        root.put("updatedAt", AccountClock.now())
        // Legacy flat fields (for backward compat with older clients)
        root.put("defaultSubtitle", prefs[defaultSubtitleKey()] ?: "Off")
        root.put("defaultAudioLanguage", prefs[defaultAudioLanguageKey()] ?: "Auto (Original)")
        root.put("cardLayoutMode", normalizeCardLayoutMode(prefs[cardLayoutModeKey()] ?: CARD_LAYOUT_MODE_LANDSCAPE))
        root.put("frameRateMatchingMode", prefs[frameRateMatchingModeKey()] ?: "Off")
        root.put("autoPlayNext", prefs[autoPlayNextKey()] ?: true)
        root.put("autoPlaySingleSource", prefs[autoPlaySingleSourceKey()] ?: true)
        root.put("autoPlayMinQuality", normalizeAutoPlayMinQuality(prefs[autoPlayMinQualityKey()] ?: "Any"))
        root.put("autoPlayMaxQuality", AutoplayLimits.normalizeQuality(prefs[profileManager.profileStringKey("auto_play_max_quality")]))
        root.put("autoPlayMaxSizeGb", AutoplayLimits.normalizeSizeGb(prefs[profileManager.profileIntKey("auto_play_max_size_gb")] ?: 0))
        root.put("includeSpecials", prefs[includeSpecialsKey()] ?: false)
        root.put("dnsProvider", globalDnsProvider)
        root.put("customUserAgent", prefs[customUserAgentKey] ?: "")
        root.put("oledBlackBackground", prefs[OLED_BLACK_BACKGROUND_KEY] ?: false)
        val accentColor = prefs[ACCENT_COLOR_KEY] ?: "White"
        root.put("accentColor", accentColor)
        root.put("focusBorderColor", accentColor)
        root.put("subtitleUsageJson", prefs[subtitleUsageKey()] ?: "")
        root.put("subtitleSettingsUpdatedAt", prefs[subtitleSettingsUpdatedAtKey()]?.toLongOrNull() ?: 0L)
        root.put("skipProfileSelection", prefs[SKIP_PROFILE_SELECTION_KEY] ?: false)

        // Global AI subtitle settings (non-profile-scoped)
        root.put("subtitleAiEnabled", prefs[subtitleAiEnabledKey] ?: false)
        root.put("subtitleAiAutoSelect", prefs[subtitleAiAutoSelectKey] ?: false)
        root.put("subtitleAiFindBestMatch", prefs[subtitleAiFindBestMatchKey] ?: false)
        root.put("subtitlePreloadEnabled", prefs[subtitlePreloadEnabledKey] ?: true)
        root.put("dolbyVisionCompatEnabled", prefs[dolbyVisionCompatKey] ?: true)
        root.put("subtitleAiApiKey", prefs[subtitleAiApiKeyKey] ?: "")
        root.put("subtitleAiModel", prefs[subtitleAiModelKey] ?: "GROQ_LLAMA_70B")
        root.put("subtitleAiPremium", prefs[com.arflix.tv.ui.screens.player.subtitles.ai.SUBTITLE_AI_PREMIUM_KEY] ?: false)
        root.put("subtitleRemoveHearingImpaired", prefs[subtitleRemoveHearingImpairedKey] ?: true)
        // Live TV AI subtitles (global, like the AI subtitle key they share).
        root.put("liveAiSubsEnabled", prefs[com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs.ENABLED] ?: false)
        root.put("liveAiSubsAutoStart", prefs[com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs.AUTO_START] ?: false)
        root.put("liveDubbingFreeKey", com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubPrefs.syncedKey(prefs))
        root.put("localDubbingEnabled", com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubPrefs.isLocalOn(prefs))
        // Only a choice that was made here, like the hearing sync below.
        com.arflix.tv.ui.screens.tv.live.LivePlayerPrefs.nightAudioChoice(context)?.let { root.put("liveNightAudio", it) }
        root.put(
            "telegramSearchOnClickOnly",
            prefs[com.arflix.tv.data.telegram.TelegramRepository.KEY_SEARCH_ON_CLICK_ONLY] ?: true
        )
        // Only an explicit choice: the default differs per device (off on low-memory devices), and
        // an untouched device pushing "on" would switch it on everywhere.
        prefs[subtitleHearingSyncKey]?.let { root.put("subtitleHearingSyncV2", it) }

        root.put("activeProfileId", profileRepository.getActiveProfileId() ?: JSONObject.NULL)
        root.put("profiles", JSONArray(gson.toJson(profiles)))
        val existingAvatarImagesById = loadRemotePayloadForOperation()
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { payload ->
                try {
                    JSONObject(payload).optJSONObject("profileAvatarImagesById")
                } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }
            }
        root.put(
            "profileAvatarImagesById",
            profileAvatarImageManager.buildInlineAvatarImagesJson(profiles, existingAvatarImagesById)
        )
        root.put("profileSettingsById", JSONObject(gson.toJson(profileSettingsById)))

        // Trakt credentials are never written here: each device keeps its own (see TraktSession).
        // A legacy "traktTokens" entry already in the cloud is carried over unchanged on push
        // (mergeRemoteTraktTokens) so older app versions and the web app keep working.

        // MDBList selection (provider + API key) per profile
        val mdbListSyncByProfile = syncProviderStore.exportForProfiles(profiles.map { it.id })
        root.put("mdbListSyncByProfile", JSONObject(gson.toJson(mdbListSyncByProfile)))

        // Dismissed Continue Watching keys per profile (persist hide/remove state)
        val dismissedContinueWatchingByProfile =
            traktRepository.exportDismissedContinueWatchingForProfiles(profiles.map { it.id })
        root.put(
            "dismissedContinueWatchingByProfile",
            JSONObject(gson.toJson(dismissedContinueWatchingByProfile))
        )

        val localContinueWatchingByProfile =
            traktRepository.exportLocalContinueWatchingForProfiles(profiles.map { it.id })
        root.put(
            "localContinueWatchingByProfile",
            JSONObject(gson.toJson(localContinueWatchingByProfile))
        )

        val localWatchedMoviesByProfile =
            traktRepository.exportLocalWatchedMoviesForProfiles(profiles.map { it.id })
        root.put(
            "localWatchedMoviesByProfile",
            JSONObject(gson.toJson(localWatchedMoviesByProfile))
        )

        val localWatchedEpisodesByProfile =
            traktRepository.exportLocalWatchedEpisodesForProfiles(profiles.map { it.id })
        root.put(
            "localWatchedEpisodesByProfile",
            JSONObject(gson.toJson(localWatchedEpisodesByProfile))
        )

        // Addons are shared account state. Keep the per-profile payload shape
        // for older clients, but each profile receives the same shared list.
        // For backwards compatibility with older versions of ARVIO that read
        // stream provider priority directly from the addons list order, order the
        // Stremio addons in the exported snapshot to reflect their configured priority.
        val addonState = streamRepository.exportAddonCloudState()
        val installed = addonState.addons
        val activeProfileCustomOrder = prefs[profileManager.profileStringKeyFor(profileManager.getProfileIdSync(), "stream_providers_custom_order")].orEmpty()
        val activeOrderedStremioIds = if (activeProfileCustomOrder.isNotBlank()) {
            activeProfileCustomOrder.split(",")
                .map { it.trim() }
                .filter { it.startsWith("stremio:") }
                .map { it.removePrefix("stremio:") }
        } else {
            emptyList()
        }
        val sharedAddons = if (activeOrderedStremioIds.isNotEmpty()) {
            val addonMap = installed.associateBy { it.id }
            val prioritized = activeOrderedStremioIds.mapNotNull { addonMap[it] }
            val remaining = installed.filter { it.id !in activeOrderedStremioIds }
            prioritized + remaining
        } else {
            installed
        }
        val addonsByProfile = buildMap<String, List<Addon>> {
            profiles.forEach { profile ->
                val profileCustomOrder = prefs[profileManager.profileStringKeyFor(profile.id, "stream_providers_custom_order")].orEmpty()
                val profileOrderedStremioIds = if (profileCustomOrder.isNotBlank()) {
                    profileCustomOrder.split(",")
                        .map { it.trim() }
                        .filter { it.startsWith("stremio:") }
                        .map { it.removePrefix("stremio:") }
                } else {
                    emptyList()
                }
                val profileAddons = if (profileOrderedStremioIds.isNotEmpty()) {
                    val addonMap = installed.associateBy { it.id }
                    val prioritized = profileOrderedStremioIds.mapNotNull { addonMap[it] }
                    val remaining = installed.filter { it.id !in profileOrderedStremioIds }
                    prioritized + remaining
                } else {
                    sharedAddons
                }
                put(profile.id, profileAddons)
            }
        }
        root.put("addonsByProfile", JSONObject(gson.toJson(addonsByProfile)))
        // Set-level timestamp so an intentional "removed everything" can be told apart from a blank
        // pull on apply (see reconcileAddonsWithCloud).
        root.put("addonsUpdatedAt", addonState.updatedAt)
        root.put("addonChanges", JSONObject(gson.toJson(addonState.changes)))

        // Separate refreshable manifest cache so older clients that omit newer manifest fields
        // cannot overwrite cached catalogs/delegation metadata in the cloud snapshot.
        val localManifestCache = streamRepository.getAddonMetadataCache().toMutableMap()
        installed.forEach { addon ->
            val manifest = addon.manifest ?: return@forEach
            val key = normalizeAddonUrlKey(addon.url).ifBlank { addon.id }
            if (key.isNotBlank()) {
                val existing = localManifestCache[key]
                if (existing == null || addon.metadataUpdatedAt >= existing.updatedAt) {
                    localManifestCache[key] = AddonManifestCacheEntry(manifest, maxOf(existing?.updatedAt ?: 0L, addon.metadataUpdatedAt))
                }
            }
        }
        if (localManifestCache.isNotEmpty()) {
            val metadataJson = JSONObject()
            localManifestCache.forEach { (key, entry) ->
                val obj = JSONObject()
                obj.put("manifest", JSONObject(gson.toJson(entry.manifest)))
                obj.put("catalogs", org.json.JSONArray(gson.toJson(entry.manifest.catalogs)))
                obj.put("resources", org.json.JSONArray(gson.toJson(entry.manifest.resources)))
                if (entry.updatedAt > 0L) obj.put("metadataUpdatedAt", entry.updatedAt)
                metadataJson.put(key, obj)
            }
            root.put("addonMetadataByKey", metadataJson)
        }

        // Catalogs per profile
        val catalogsByProfile = buildMap<String, List<CatalogConfig>> {
            profiles.forEach { profile ->
                put(profile.id, ArvioCollections.withoutTiles(catalogRepository.getCatalogsForProfile(profile.id)))
            }
        }
        root.put("catalogsByProfile", JSONObject(gson.toJson(catalogsByProfile)))

        // Hidden preinstalled catalogs per profile
        val hiddenPreinstalledByProfile = buildMap<String, List<String>> {
            profiles.forEach { profile ->
                put(profile.id, catalogRepository.getHiddenPreinstalledCatalogIdsForProfile(profile.id))
            }
        }
        root.put("hiddenPreinstalledByProfile", JSONObject(gson.toJson(hiddenPreinstalledByProfile)))

        // Hidden addon catalogs per profile — without this, a deletion on one
        // device is undone by another device's next addon sync.
        val hiddenAddonByProfile = buildMap<String, List<String>> {
            profiles.forEach { profile ->
                put(profile.id, catalogRepository.getHiddenAddonCatalogIdsForProfile(profile.id))
            }
        }
        root.put("hiddenAddonByProfile", JSONObject(gson.toJson(hiddenAddonByProfile)))

        val hiddenHomeServerByProfile = buildMap<String, List<String>> {
            profiles.forEach { profile ->
                put(profile.id, catalogRepository.getHiddenHomeServerCatalogIdsForProfile(profile.id))
            }
        }
        root.put("hiddenHomeServerByProfile", JSONObject(gson.toJson(hiddenHomeServerByProfile)))

        // IPTV config per profile (including favorites)
        val iptvByProfile = buildMap<String, IptvCloudProfileState> {
            profiles.forEach { profile ->
                put(profile.id, iptvRepository.exportCloudConfigForProfile(profile.id))
            }
        }
        root.put("iptvByProfile", JSONObject(gson.toJson(iptvByProfile)))

        // Watchlist per profile
        val watchlistByProfile = buildMap<String, WatchlistSyncState> {
            profiles.forEach { profile ->
                put(profile.id, watchlistRepository.exportSyncStateForProfile(profile.id))
            }
        }
        WatchlistCloudFields.put(root, watchlistByProfile)

        // Backward compatibility fields (legacy single-profile clients)
        root.put("addons", JSONArray(gson.toJson(sharedAddons)))
        root.put("catalogs", JSONArray(gson.toJson(ArvioCollections.withoutTiles(catalogRepository.getPersonalCatalogs()))))
        root.put(
            "hiddenPreinstalledCatalogs",
            JSONArray(gson.toJson(catalogRepository.getHiddenPreinstalledCatalogIdsForActiveProfile()))
        )
        val iptvConfig = iptvRepository.observePersonalConfig().first()
        root.put("iptvM3uUrl", iptvConfig.m3uUrl)
        root.put("iptvEpgUrl", iptvConfig.epgUrl)
        root.put("iptvFavoriteGroups", JSONArray(gson.toJson(iptvRepository.observeFavoriteGroups().first())))
        root.put("iptvFavoriteChannels", JSONArray(gson.toJson(iptvRepository.observeFavoriteChannels().first())))

        // Plugin repositories and scrapers (sideload flavor)
        try {
            val pluginRepos = pluginDataStore.repositories.first()
            val pluginScrapers = pluginDataStore.scrapers.first()
            val pluginsEnabled = pluginDataStore.pluginsEnabled.first()
            root.put("pluginRepositories", JSONArray(gson.toJson(pluginRepos)))
            root.put("pluginScrapers", JSONArray(gson.toJson(pluginScrapers)))
            root.put("pluginsEnabled", pluginsEnabled)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }

        // Informational
        val isTraktLinked = traktRepository.hasTrakt()
        root.put("traktLinked", isTraktLinked)
        root.put("traktExpiration", JSONObject.NULL)

        // Per-field last-writer-wins timestamps (multi-device merge). Diff-stamps any locally
        // changed scalar setting and embeds the map so push/apply can merge field-by-field.
        val capturedTimestamps = try {
            prefs[cloudSyncFieldTsKey]?.let(::JSONObject) ?: JSONObject()
        } catch (_: JSONException) {
            JSONObject()
        }
        root.put("fieldUpdatedAt", stampAndLoadFieldTs(root, capturedTimestamps))
        stampItemChanges(root)

        return root.toString()
    }

    @Volatile
    private var lastPushedPayloadHash: Int? = null

    @Volatile
    var pushFailureCount: Int = 0
        private set

    @Volatile
    private var lastPushAttemptAt: Long = 0L

    // ══════════════════════════════════════════════════════════
    //  PUSH LOCAL STATE TO CLOUD
    // ══════════════════════════════════════════════════════════

    /**
     * [skipIfUnchanged]: a forced push whose local snapshot equals the one this account last
     * pushed successfully (within [UNCHANGED_PUSH_MAX_AGE_MS]) returns success without downloading,
     * merging and re-uploading the remote payload. Pass false for an explicit "sync now".
     */
    suspend fun pushToCloud(force: Boolean = false, skipIfUnchanged: Boolean = true): Result<Unit> = withContext(BackgroundThreadPriority) { cloudSyncMutex.withLock {
        forgetOperationRemotePayload()
        pushToCloudLocked(force = force, allowRemoteRestoreBeforePush = !force, skipIfUnchanged = skipIfUnchanged)
    } }

    suspend fun pushLocalSnapshotToCloud(): Result<Unit> = withContext(BackgroundThreadPriority) { cloudSyncMutex.withLock {
        forgetOperationRemotePayload()
        pushToCloudLocked(force = true, allowRemoteRestoreBeforePush = false, skipIfUnchanged = false)
    } }

    private suspend fun pushToCloudLocked(
        force: Boolean = false,
        allowRemoteRestoreBeforePush: Boolean = true,
        skipIfUnchanged: Boolean = false
    ): Result<Unit> {
        val now = System.currentTimeMillis()
        if (!force && pushFailureCount > 0) {
            val requiredBackoffMs = (2_000L * (1 shl (pushFailureCount - 1).coerceAtMost(6))).coerceAtMost(300_000L)
            if (now - lastPushAttemptAt < requiredBackoffMs) {
                AppLogger.breadcrumb(
                    tag = "CloudSync",
                    message = "push_skipped_backoff delay=${requiredBackoffMs}",
                    severity = "info"
                )
                return Result.failure(IllegalStateException("Exponential backoff active: wait ${requiredBackoffMs}ms"))
            }
        }
        lastPushAttemptAt = now

        val userId = authRepository.getCurrentUserIdForSync()
        if (userId.isNullOrBlank()) {
            Log.w(TAG, "Push skipped: no valid cloud user session dirty=$isPushDirty force=$force")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "push_skipped_not_logged_in dirty=$isPushDirty",
                severity = "warning"
            )
            return Result.failure(IllegalStateException("Not logged in"))
        }
        val uploadedVersion = synchronized(dirtyStateLock) { localMutationVersion }
        val payload = try {
            buildCloudSnapshotJson()
        } catch (it: Throwable) {
            if (it is kotlinx.coroutines.CancellationException) throw it
            markPushFailedDirty()
            pushFailureCount++
            AppLogger.recordException(
                throwable = it,
                context = mapOf(
                    "error_area" to "CloudSync",
                    "cloud_flow" to "push_build_payload",
                    "dirty" to isPushDirty.toString()
                )
            )
            return Result.failure(it)
        }

        // Nothing local changed since this account's last successful push: the remote already
        // holds this snapshot merged with its own fields, so downloading, merging and uploading
        // again would only repeat that (the heaviest CPU work of a sync). Only for pushes that
        // would not restore a richer remote first; pulls keep doing that. Edits made while the
        // snapshot was built keep the dirty flag (uploadedVersion).
        val localSnapshotHash = if (skipIfUnchanged) localSnapshotContentHash(payload) else null
        if (
            skipIfUnchanged &&
            !allowRemoteRestoreBeforePush &&
            pushFailureCount == 0 &&
            localSnapshotHash != null &&
            isSnapshotAlreadyPushed(userId, localSnapshotHash)
        ) {
            clearLocalDirtyAfterSuccessfulPush(uploadedVersion)
            AppLogger.breadcrumb(tag = "CloudSync", message = "push_skipped_unchanged_snapshot", severity = "info")
            return Result.success(Unit)
        }

        val existingRemotePayload = loadRemotePayloadForOperation()
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (
            allowRemoteRestoreBeforePush &&
            existingRemotePayload != null &&
            shouldRestoreRemoteBeforePush(payload, existingRemotePayload)
        ) {
            val localProfileCount = cloudPayloadProfileCount(payload)
            val remoteProfileCount = cloudPayloadProfileCount(existingRemotePayload)
            Log.w(
                TAG,
                "Push blocked because remote snapshot is richer; local_profiles=$localProfileCount remote_profiles=$remoteProfileCount"
            )
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "push_blocked_remote_richer local_profiles=$localProfileCount remote_profiles=$remoteProfileCount",
                severity = "warning"
            )
            return try {
                invalidationBus.suppressDuringRemoteApply {
                    clearStaleLocalDirtyBeforeRemoteRestore()
                    applyCloudPayload(existingRemotePayload, readLocal())
                }
                rememberKnownDocument(operationRemoteRevision, documentTime(existingRemotePayload))
                markCloudPayloadApplied(existingRemotePayload, existingRemotePayload.hashCode())
                clearLocalDirtyAfterSuccessfulPush(uploadedVersion)
                Log.i(TAG, "Restored richer remote snapshot before push")
                Result.success(Unit)
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                markPushFailedDirty()
                pushFailureCount++
                Log.w(TAG, "Failed to restore richer remote snapshot before push: ${error.message}", error)
                Result.failure(error)
            }
        }

        val groupOrderMerged = if (existingRemotePayload != null && !iptvRepository.isGroupOrderLocallyDirty()) {
            mergeRemoteGroupOrder(payload, existingRemotePayload)
        } else {
            payload
        }
        val traktMerged = if (existingRemotePayload != null) {
            mergeRemoteTraktTokens(groupOrderMerged, existingRemotePayload)
        } else {
            groupOrderMerged
        }
        val trackingMerged = if (existingRemotePayload != null) {
            mergeRemoteTrackingPreferences(traktMerged, existingRemotePayload)
        } else {
            traktMerged
        }
        // Field-level merge against the already-loaded remote: keep local fields we changed more
        // recently, but never overwrite a cloud field with an older local value. This is what stops
        // a stale device from reverting a peer's setting (even via the pull's pre-push).
        val timestampMerged = if (existingRemotePayload != null) {
            mergeSettingsByTimestamp(trackingMerged, existingRemotePayload, ItemChangeMerge.Unstamped.KEEP_BOTH).json
        } else {
            trackingMerged
        }

        // The profile list merges into the account's instead of replacing it, so a device that
        // missed another device's new profile cannot delete it (ProfileListMerge).
        val effectivePayload = if (existingRemotePayload != null) {
            mergeRemoteProfiles(timestampMerged, existingRemotePayload)
        } else {
            timestampMerged
        }

        val payloadHash = try {
            JSONObject(effectivePayload).apply { remove("updatedAt") }.toString().hashCode()
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }

        if (!force && payloadHash != null && payloadHash == lastPushedPayloadHash && !isPushDirty && pushFailureCount == 0) {
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "push_skipped_duplicate_hash",
                severity = "info"
            )
            return Result.success(Unit)
        }

        val knownDocumentAt = context.cloudSyncStateDataStore.data.first()[knownDocumentAtKey] ?: 0L
        val result = authRepository.saveAccountSyncDocument(effectivePayload, knownDocumentAt)
        // The server copy changed (or may have); a later read in this operation must download it.
        forgetOperationRemotePayload()
        if (result.isSuccess) {
            // Nobody else saved since this device last read the account, so it still knows all of it.
            // Otherwise the revision stays unknown and the other device's changes are read next.
            val saved = result.getOrNull()
            val behind = saved?.revision != null && !remoteRevision.isKnown(saved.previousRevision) &&
                !remoteRevision.isKnown(saved.revision)
            if (saved?.revision != null && !behind) {
                rememberKnownDocument(saved.revision, documentTime(effectivePayload))
            }
            clearLocalDirtyAfterSuccessfulPush(uploadedVersion)
            lastPushedPayloadHash = payloadHash
            rememberPushedSnapshot(userId, localSnapshotHash ?: localSnapshotContentHash(payload))
            pushFailureCount = 0
            Log.i(TAG, "Push succeeded size=${payloadSizeBucket(effectivePayload)}")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "push_success size=${payloadSizeBucket(effectivePayload)} user=${userId.take(8)}",
                severity = "info"
            )
            onPushCompleted?.invoke(behind)
        } else {
            // Mark dirty so the next ON_RESUME or periodic sync retries the push.
            // Without this, a single network hiccup would permanently diverge the
            // cloud state until the user explicitly changes another setting.
            markPushFailedDirty()
            pushFailureCount++
            Log.w(
                TAG,
                "Push failed size=${payloadSizeBucket(effectivePayload)} failures=$pushFailureCount error=${result.exceptionOrNull()?.message}"
            )
            AppLogger.recordException(
                throwable = result.exceptionOrNull() ?: IllegalStateException("Cloud push failed"),
                context = mapOf(
                    "error_area" to "CloudSync",
                    "cloud_flow" to "push_save_payload",
                    "dirty" to isPushDirty.toString(),
                    "payload_size" to payloadSizeBucket(effectivePayload),
                    "failure_count" to pushFailureCount.toString()
                )
            )
        }
        return result.map { }
    }

    private fun documentTime(payload: String): Long =
        try { JSONObject(payload).optLong("updatedAt", 0L) } catch (_: JSONException) { 0L }

    private fun localSnapshotContentHash(payload: String): String? = try {
        val canonical = JSONObject(payload).apply { remove("updatedAt") }.toString()
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    private suspend fun isSnapshotAlreadyPushed(userId: String, snapshotHash: String): Boolean {
        val stored = context.settingsDataStore.data.first()[cloudSyncPushedSnapshotKey] ?: return false
        val parts = stored.split('|')
        if (parts.size != 3) return false
        val pushedAt = parts[2].toLongOrNull() ?: return false
        val age = System.currentTimeMillis() - pushedAt
        return parts[0] == userId && parts[1] == snapshotHash && age in 0..UNCHANGED_PUSH_MAX_AGE_MS
    }

    private suspend fun rememberPushedSnapshot(userId: String, snapshotHash: String?) {
        context.settingsDataStore.edit { prefs ->
            if (snapshotHash == null) {
                prefs.remove(cloudSyncPushedSnapshotKey)
            } else {
                prefs[cloudSyncPushedSnapshotKey] = "$userId|$snapshotHash|${System.currentTimeMillis()}"
            }
        }
    }

    private fun mergeRemoteGroupOrder(localPayload: String, remotePayload: String): String {
        return try {
            val local = JSONObject(localPayload)
            val remote = JSONObject(remotePayload)
            val localByProfile = local.optJSONObject("iptvByProfile") ?: return localPayload
            val remoteByProfile = remote.optJSONObject("iptvByProfile") ?: return localPayload
            val remoteKeys = remoteByProfile.keys()
            while (remoteKeys.hasNext()) {
                val profileId = remoteKeys.next()
                val remoteProfile = remoteByProfile.optJSONObject(profileId) ?: continue
                val localProfile = localByProfile.optJSONObject(profileId) ?: continue
                if (remoteProfile.optInt("groupOrderSchema", 0) < IPTV_GROUP_ORDER_SCHEMA) continue
                val remoteGroupOrder = remoteProfile.optJSONArray("groupOrder") ?: continue
                if (remoteGroupOrder.length() > 0) {
                    localProfile.put("groupOrder", remoteGroupOrder)
                    localProfile.put("groupOrderSchema", remoteProfile.optInt("groupOrderSchema"))
                }
            }
            local.toString()
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; localPayload }
    }

    /**
     * Tracking routing is a profile-scoped domain rather than a normal scalar setting. Keep the
     * newest per-profile selection while pushing so a device that was already open cannot replace
     * a newer Trakt/Simkl choice with its stale snapshot.
     */
    private fun mergeRemoteTrackingPreferences(localPayload: String, remotePayload: String): String {
        return try {
            val localRoot = JSONObject(localPayload)
            val remoteRoot = JSONObject(remotePayload)
            val remoteSelections = remoteRoot.optJSONObject("mdbListSyncByProfile")
                ?: return localPayload
            val localSelections = localRoot.optJSONObject("mdbListSyncByProfile")
                ?: JSONObject().also { localRoot.put("mdbListSyncByProfile", it) }

            val profileIds = remoteSelections.keys()
            while (profileIds.hasNext()) {
                val profileId = profileIds.next()
                val remoteSelection = remoteSelections.optJSONObject(profileId) ?: continue
                val localSelection = localSelections.optJSONObject(profileId)
                if (localSelection == null) {
                    localSelections.put(profileId, JSONObject(remoteSelection.toString()))
                    continue
                }

                mergeTrackingRouting(localSelection, remoteSelection)
                mergeTrackingCredential(
                    local = localSelection,
                    remote = remoteSelection,
                    credentialField = "simklAccessToken",
                    timestampField = "simklCredentialUpdatedAt"
                )
                mergeMdbListCredentials(
                    local = localSelection,
                    remote = remoteSelection
                )
            }
            localRoot.toString()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            localPayload
        }
    }

    private suspend fun mergeRemoteProfiles(localPayload: String, remotePayload: String): String {
        val deletedHere = profileRepository.getDeletedProfileIds()
        return try {
            ProfileListMerge.merge(JSONObject(localPayload), JSONObject(remotePayload), deletedHere).toString()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Profile merge failed; keeping the remote profile list", e)
            // Never fall back to the local list: that is the replacement this merge prevents.
            try {
                val local = JSONObject(localPayload)
                val remote = JSONObject(remotePayload)
                local.put("profiles", remote.optJSONArray("profiles") ?: return localPayload).toString()
            } catch (_: Exception) {
                localPayload
            }
        }
    }

    private fun mergeRemoteTraktTokens(localPayload: String, remotePayload: String): String {
        return try {
            val localRoot = JSONObject(localPayload)
            val remoteTokens = JSONObject(remotePayload).optJSONObject("traktTokens")
                ?: return localPayload
            val localTokens = localRoot.optJSONObject("traktTokens")
                ?: JSONObject().also { localRoot.put("traktTokens", it) }
            val profileIds = remoteTokens.keys()
            while (profileIds.hasNext()) {
                val profileId = profileIds.next()
                val remoteToken = remoteTokens.optJSONObject(profileId) ?: continue
                val localToken = localTokens.optJSONObject(profileId)
                val remoteUpdatedAt = remoteToken.optLong("updatedAt", 0L)
                val localUpdatedAt = localToken?.optLong("updatedAt", 0L) ?: 0L
                if (localToken == null || remoteUpdatedAt >= localUpdatedAt) {
                    localTokens.put(profileId, JSONObject(remoteToken.toString()))
                }
            }
            localRoot.toString()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            localPayload
        }
    }

    private fun mergeTrackingRouting(local: JSONObject, remote: JSONObject) {
        val remoteUpdatedAt = remote.optLong("updatedAt", 0L)
        val localUpdatedAt = local.optLong("updatedAt", 0L)
        if (remoteUpdatedAt < localUpdatedAt) return

        listOf(
            "provider",
            "watchlistReadMode",
            "continueWatchingReadMode",
            "watchedReadMode",
            "writeToTrakt",
            "writeToSimkl",
            "writeToWeTrakr",
            "updatedAt"
        ).forEach { field -> copyOptionalJsonField(local, remote, field) }
    }

    private fun mergeTrackingCredential(
        local: JSONObject,
        remote: JSONObject,
        credentialField: String,
        timestampField: String
    ) {
        val remoteUpdatedAt = remote.optLong(timestampField, 0L)
        val localUpdatedAt = local.optLong(timestampField, 0L)
        val remoteIsModern = remoteUpdatedAt > 0L
        val remoteWins = remoteUpdatedAt > localUpdatedAt ||
            (remoteIsModern && remoteUpdatedAt == localUpdatedAt)
        val legacyRemoteCanRestore = remoteUpdatedAt == 0L && localUpdatedAt == 0L &&
            remote.has(credentialField)
        if (!remoteWins && !legacyRemoteCanRestore) return

        copyOptionalJsonField(local, remote, credentialField)
        copyOptionalJsonField(local, remote, timestampField)
    }

    private fun mergeMdbListCredentials(local: JSONObject, remote: JSONObject) {
        val remoteUpdatedAt = remote.optLong("mdbListCredentialUpdatedAt", 0L)
        val localUpdatedAt = local.optLong("mdbListCredentialUpdatedAt", 0L)
        val remoteIsModern = remoteUpdatedAt > 0L
        val remoteWins = remoteUpdatedAt > localUpdatedAt ||
            (remoteIsModern && remoteUpdatedAt == localUpdatedAt)
        val legacyRemoteCanRestore = remoteUpdatedAt == 0L && localUpdatedAt == 0L &&
            (remote.has("mdbListApiKey") || remote.has("mdbListAccessToken"))
        if (!remoteWins && !legacyRemoteCanRestore) return

        listOf(
            "mdbListApiKey",
            "mdbListAccessToken",
            "mdbListRefreshToken",
            "mdbListTokenExpiresAt",
            "mdbListCredentialUpdatedAt"
        ).forEach { field -> copyOptionalJsonField(local, remote, field) }
    }

    private fun copyOptionalJsonField(target: JSONObject, source: JSONObject, field: String) {
        if (source.has(field)) {
            target.put(field, source.get(field))
        } else {
            target.remove(field)
        }
    }

    // ══════════════════════════════════════════════════════════
    //  PULL CLOUD STATE TO LOCAL
    // ══════════════════════════════════════════════════════════

    /**
     * Restores the full cloud state to local repositories.
     * Returns [RestoreResult] indicating what happened.
     */
    // JSON-heavy (payload parse, snapshot build): callers launch from the main thread.
    suspend fun pullFromCloud(pushPendingLocalFirst: Boolean = true): RestoreResult =
        withContext(Dispatchers.IO + BackgroundThreadPriority) { pullFromCloudOffMain(pushPendingLocalFirst) }

    private suspend fun pullFromCloudOffMain(pushPendingLocalFirst: Boolean): RestoreResult = cloudSyncMutex.withLock {
        forgetOperationRemotePayload()
        val hasPendingLocalChanges = hasPendingLocalChanges()
        if (pushPendingLocalFirst && hasPendingLocalChanges) {
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_pushes_pending_local_first",
                severity = "info"
            )
            val pushResult = pushToCloudLocked()
            if (pushResult.isFailure) {
                AppLogger.recordException(
                    throwable = pushResult.exceptionOrNull() ?: IllegalStateException("Pending local cloud push failed"),
                    context = mapOf(
                        "error_area" to "CloudSync",
                        "cloud_flow" to "pull_pre_push_pending_local"
                    )
                )
                return@withLock RestoreResult.FAILED
            }
        } else if (!pushPendingLocalFirst && hasPendingLocalChanges) {
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_remote_first_skips_pending_local_push",
                severity = "info"
            )
        }

        val payloadResult = loadRemotePayloadForOperation()
        if (payloadResult.isFailure) {
            AppLogger.recordException(
                throwable = payloadResult.exceptionOrNull() ?: IllegalStateException("Cloud pull failed"),
                context = mapOf(
                    "error_area" to "CloudSync",
                    "cloud_flow" to "pull_load_payload"
                )
            )
            return@withLock RestoreResult.FAILED
        }

        val payload = payloadResult.getOrNull().orEmpty()
        if (payload.isBlank()) {
            Log.i(TAG, "Pull found no cloud backup")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_no_backup",
                severity = "info"
            )
            return@withLock RestoreResult.NO_BACKUP
        }

        val remoteRestoreRank = accountSyncPayloadRestoreRank(payload)
        val payloadHash = payload.hashCode()
        val alreadyApplied = context.settingsDataStore.data.first()[lastAppliedHashKey] == payloadHash
        if (alreadyApplied && remoteRestoreRank > 10) return@withLock alreadyUpToDate(payload)
        val local = readLocal()
        val localRestoreRank = local?.json?.let(::accountSyncPayloadRestoreRank) ?: 0
        if (localRestoreRank > remoteRestoreRank && remoteRestoreRank <= 10) {
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_remote_placeholder_seed_local local_rank=$localRestoreRank remote_rank=$remoteRestoreRank",
                severity = "warning"
            )
            val pushResult = pushToCloudLocked()
            return@withLock if (pushResult.isSuccess) RestoreResult.RESTORED else RestoreResult.FAILED
        }

        val cloudProfileCount = cloudPayloadProfileCount(payload)
        if (!pushPendingLocalFirst && cloudProfileCount != null && cloudProfileCount <= 0) {
            val localProfiles = profileRepository.getProfiles()
            if (hasMeaningfulLocalProfiles(localProfiles)) {
                AppLogger.breadcrumb(
                    tag = "CloudSync",
                    message = "pull_remote_profiles_empty_seed_local local_profiles=${localProfiles.size}",
                    severity = "warning"
                )
                val pushResult = pushToCloudLocked()
                return@withLock if (pushResult.isSuccess) RestoreResult.RESTORED else RestoreResult.FAILED
            }

            Log.i(TAG, "Pull found cloud backup without usable profiles")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_remote_profiles_empty_no_restore local_profiles=${localProfiles.size}",
                severity = "warning"
            )
            return@withLock RestoreResult.NO_BACKUP
        }

        if (!pushPendingLocalFirst && cloudProfileCount == null) {
            val localProfiles = profileRepository.getProfiles()
            if (hasMeaningfulLocalProfiles(localProfiles)) {
                AppLogger.breadcrumb(
                    tag = "CloudSync",
                    message = "pull_remote_profiles_missing_seed_local local_profiles=${localProfiles.size}",
                    severity = "warning"
                )
                val pushResult = pushToCloudLocked()
                return@withLock if (pushResult.isSuccess) RestoreResult.RESTORED else RestoreResult.FAILED
            }

            Log.i(TAG, "Pull found legacy cloud backup without profile list")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_remote_profiles_missing_no_restore local_profiles=${localProfiles.size}",
                severity = "warning"
            )
            return@withLock RestoreResult.NO_BACKUP
        }

        if (alreadyApplied) return@withLock alreadyUpToDate(payload)

        try {
            invalidationBus.suppressDuringRemoteApply {
                if (!pushPendingLocalFirst) {
                    clearStaleLocalDirtyBeforeRemoteRestore()
                }
                applyCloudPayload(payload, local)
            }
            rememberKnownDocument(operationRemoteRevision, documentTime(payload))
            markCloudPayloadApplied(payload, payloadHash)
            Log.i(TAG, "Pull restored size=${payloadSizeBucket(payload)}")
            AppLogger.breadcrumb(
                tag = "CloudSync",
                message = "pull_restored size=${payloadSizeBucket(payload)}",
                severity = "info"
            )
            RestoreResult.RESTORED
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Pull failed size=${payloadSizeBucket(payload)} error=${e.message}")
            System.err.println("[CLOUD-SYNC] pullFromCloud failed: ${e.message}")
            AppLogger.recordException(
                throwable = e,
                context = mapOf(
                    "error_area" to "CloudSync",
                    "cloud_flow" to "pull_apply_payload",
                    "payload_size" to payloadSizeBucket(payload)
                )
            )
            RestoreResult.FAILED
        }
    }

    /**
     * Profile ids that have a non-Trakt tracker (MDBList or Simkl) configured in
     * this snapshot. Those trackers decide which titles appear in Continue
     * Watching but store only a percentage, so their saved resume positions have
     * to be merged in rather than replaced, exactly as for Trakt.
     */
    private fun trackerProfileIdsFromPayload(root: JSONObject): Set<String> {
        val json = root.optJSONObject("mdbListSyncByProfile")
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: return emptySet()
        return try {
            val type = TypeToken.getParameterized(
                Map::class.java,
                String::class.java,
                com.arflix.tv.data.repository.sync.SyncProviderStore.ProfileSyncSelection::class.java
            ).type
            val map: Map<String, com.arflix.tv.data.repository.sync.SyncProviderStore.ProfileSyncSelection> =
                gson.fromJson(json, type) ?: emptyMap()
            map.filterValues { selection ->
                !selection.mdbListApiKey.isNullOrBlank() ||
                    !selection.mdbListAccessToken.isNullOrBlank() ||
                    !selection.simklAccessToken.isNullOrBlank()
            }.keys.filter { it.isNotBlank() }.toSet()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            emptySet()
        }
    }

    /** This device's state as a document, and the settings as they were just before it was made. */
    private inner class LocalReading(val json: String, val settings: Preferences)

    private suspend fun readLocal(): LocalReading? = try {
        val settings = context.settingsDataStore.data.first()
        LocalReading(buildCloudSnapshotJson(), settings)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    /**
     * Writes a downloaded document to the settings without undoing what the user changes while that
     * runs: a setting that no longer has the value it had in [expected] keeps the user's.
     */
    private inner class SettingsRestore(private var expected: Preferences) {
        private val editedHere = HashSet<Preferences.Key<*>>()
        private val before = expected
        var keptUserEdit = false
            private set
        /** The settings that got another value. */
        val written = HashSet<String>()

        suspend fun edit(block: suspend (MutablePreferences) -> Unit) {
            expected = context.settingsDataStore.edit { prefs ->
                val current = prefs.asMap().toMap()
                val known = expected.asMap()
                (current.keys + known.keys).filterTo(editedHere) { current[it] != known[it] }
                block(prefs)
                val restored = prefs.asMap().toMap()
                for (key in editedHere.filter { restored[it] != current[it] }) {
                    keptUserEdit = true
                    val merged = (restored[key] as? String)?.let { listWithUserEdit(key, current[key] as? String, it) }
                    @Suppress("UNCHECKED_CAST")
                    val value = merged ?: current[key]
                    if (value == null) prefs.remove(key) else prefs[key as Preferences.Key<Any>] = value
                }
                val result = prefs.asMap()
                (current.keys + result.keys).filter { current[it] != result[it] }.mapTo(written) { it.name }
            }
        }

        /** A list keeps both: what the document brought and what the user just did. */
        private fun listWithUserEdit(key: Preferences.Key<*>, current: String?, merged: String): String? {
            val field = when {
                key.name.endsWith("_music_collections_v1") -> "musicCollectionsJson"
                key.name.endsWith("_music_addons_v1") -> "musicAddonsJson"
                key.name.endsWith("_sports_follows_v1") -> "sportsFollowsJson"
                else -> return null
            }
            return ItemChangeMerge.settingWithLocalEdits(field, before.asMap()[key] as? String, current, merged)
        }
    }

    // Changed by every song or film, and followed live by the screens that show them.
    private val observedSettings = listOf("_music_collections_v1", "_music_taste_v1", "_music_addons_v1", "_sports_follows_v1", "_subtitle_usage_v1",
        "_news_sources", "_mobile_home_hero_style")

    /** The names this version reads; a newer app's or the web's extra fields are nothing new here. */
    private val profileSettingFields: Set<String> by lazy {
        CloudProfileSettings::class.java.declaredFields.mapTo(HashSet()) { it.name } - "tvHomeStyle"
    }

    private fun profileSettingsDiffer(root: JSONObject, localRoot: JSONObject): Boolean {
        val remote = root.optJSONObject("profileSettingsById") ?: return true
        val local = localRoot.optJSONObject("profileSettingsById") ?: return true
        return remote.keys().asSequence().any { profileId ->
            val incoming = remote.optJSONObject(profileId) ?: return@any false
            val own = local.optJSONObject(profileId) ?: return@any true
            incoming.keys().asSequence().any { it in profileSettingFields && !sameJson(incoming.opt(it), own.opt(it)) }
        }
    }

    private suspend fun applyCloudPayload(payload: String, local: LocalReading?) {
        // Field-level merge BEFORE applying: overlay any local scalar setting that is NEWER than the
        // remote's onto the incoming payload, so a pull can't overwrite a not-yet-pushed local
        // change. `defaultSubtitle` is excluded (kept by its own subtitleSettingsUpdatedAt logic
        // below). Legacy payloads have timestamp zero; they must not undo a newer local deletion.
        // The rest of this function writes the merged values exactly as before.
        val settingsMerge = local?.let {
            mergeSettingsByTimestamp(payload, it.json, ItemChangeMerge.Unstamped.ACCOUNT_DECIDES)
        }
        var preservedLocalSettings = settingsMerge?.otherHadNews == true
        val root = JSONObject(settingsMerge?.json ?: payload)
        val localRoot = local?.let { JSONObject(it.json) } ?: JSONObject()
        val remoteRoot by lazy { JSONObject(payload) }
        val settings = SettingsRestore(local?.settings ?: context.settingsDataStore.data.first())
        // Only what differs is written: another device's change of one setting must not make this
        // one load its channels, addons and history again.
        fun differs(vararg fields: String): Boolean =
            local == null || fields.any { root.has(it) && !sameJson(root.opt(it), localRoot.opt(it)) }
        // The parts whose content on this device really changed, for the screens that show them.
        val scopes = mutableSetOf<CloudSyncScope>()
        suspend fun <T> noting(scope: CloudSyncScope, read: suspend () -> T, write: suspend () -> Unit) {
            val before = read()
            write()
            if (read() != before) scopes += scope
        }

        val fallbackDefaultSubtitle = root.optString("defaultSubtitle", "Off")
        val fallbackDefaultAudioLanguage = root.optString("defaultAudioLanguage", "Auto (Original)")
        val fallbackCardLayoutMode = normalizeCardLayoutMode(root.optString("cardLayoutMode", CARD_LAYOUT_MODE_LANDSCAPE))
        val fallbackFrameRateMatchingMode = normalizeFrameRateMode(root.optString("frameRateMatchingMode", "Off"))
        val fallbackAutoPlayNext = root.optBoolean("autoPlayNext", true)
        val fallbackAutoPlaySingleSource = root.optBoolean("autoPlaySingleSource", true)
        val fallbackAutoPlayMinQuality = normalizeAutoPlayMinQuality(root.optString("autoPlayMinQuality", "Any"))
        val fallbackIncludeSpecials = root.optBoolean("includeSpecials", false)
        val fallbackSubtitleSettingsUpdatedAt = root.optLong("subtitleSettingsUpdatedAt", 0L)
        var preservedNewerLocalSubtitle = false

        // ── Profiles ──
        val avatarImagesById = root.optJSONObject("profileAvatarImagesById")
        root.optJSONArray("profiles")?.takeIf {
            differs("profiles", "profileAvatarImagesById").also { if (it) scopes += CloudSyncScope.PROFILES }
        }?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
            val type = TypeToken.getParameterized(List::class.java, Profile::class.java).type
            val deletedIds = ProfileListMerge.deletedIds(root)
            val profiles: List<Profile> = (gson.fromJson<List<Profile>>(json, type) ?: emptyList())
                .filterNot { it.id in deletedIds }
            val activeProfileId = root.optString("activeProfileId").ifBlank { null }
            if (profiles.isNotEmpty()) {
                val localProfilesById = profileRepository.getProfiles().associateBy { it.id }
                val fallbackAvatarVersion = root.optLong("updatedAt", System.currentTimeMillis())
                    .takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                val restoredProfiles = profiles.map { profile ->
                    val inlineAvatar = avatarImagesById
                        ?.optString(profile.id)
                        ?.takeIf { it.isNotBlank() }
                    val localProfile = localProfilesById[profile.id]
                    val profileWithAvatarState = when {
                        profile.avatarImageVersion > 0L -> profile
                        localProfile != null && ProfileListMerge.keepsLocalPhoto(localProfile, profile) -> {
                            profile.copy(
                                avatarId = 0,
                                avatarImageVersion = localProfile.avatarImageVersion,
                                avatarImageStoragePath = localProfile.avatarImageStoragePath
                            )
                        }
                        // Only payloads from before edits were stamped can hold a photo without its version.
                        !inlineAvatar.isNullOrBlank() && profile.updatedAt == null -> {
                            profile.copy(
                                avatarId = 0,
                                avatarImageVersion = fallbackAvatarVersion,
                                avatarImageStoragePath = null
                            )
                        }
                        else -> profile
                    }
                    profileAvatarImageManager.restoreAvatarIfNeeded(profileWithAvatarState, inlineAvatar)
                    profileWithAvatarState
                }
                // Preserve local active profile if it exists in cloud set
                val localActiveId = profileRepository.getActiveProfileId()
                val effectiveActiveId = if (localActiveId != null &&
                    restoredProfiles.any { it.id == localActiveId }
                ) localActiveId else activeProfileId
                profileRepository.replaceProfilesFromCloud(restoredProfiles, effectiveActiveId)
                val effectiveProfile = restoredProfiles.firstOrNull { it.id == effectiveActiveId }
                if (effectiveProfile != null) {
                    profileManager.setCurrentProfileId(effectiveProfile.id)
                    profileManager.setCurrentProfileName(effectiveProfile.name)
                }
            }
        }

        val allProfiles = profileRepository.getProfiles()
        val activeProfileId = profileRepository.getActiveProfileId()
            ?: allProfiles.firstOrNull()?.id ?: "default"
        val homeServerConnectionsToImport = linkedMapOf<String, String?>()
        val torrServerUrlsToImport = linkedMapOf<String, String?>()

        // ── Per-profile settings ──
        val settingsChanged = differs(*globalMergeKeys.toTypedArray()) || profileSettingsDiffer(root, localRoot)
        val hasProfileSettings = root.optJSONObject("profileSettingsById") != null
        if (settingsChanged && hasProfileSettings) root.optJSONObject("profileSettingsById")?.toString()?.let { json ->
            val type = TypeToken.getParameterized(Map::class.java, String::class.java, CloudProfileSettings::class.java).type
            val settingsByProfile: Map<String, CloudProfileSettings> = gson.fromJson(json, type) ?: emptyMap()
            if (settingsByProfile.isNotEmpty()) {
                val localSettings = localRoot.optJSONObject("profileSettingsById")
                fun isNewHere(profileId: String, field: String, value: String) =
                    localSettings?.optJSONObject(profileId)?.opt(field)?.toString() != value
                settings.edit { prefs ->
                    settingsByProfile.forEach { (profileId, state) ->
                        val defaultSubtitleKey = defaultSubtitleKeyFor(profileId)
                        val subtitleUpdatedAtKey = subtitleSettingsUpdatedAtKeyFor(profileId)
                        val localSubtitle = prefs[defaultSubtitleKey]?.trim().orEmpty()
                        val localSubtitleUpdatedAt = prefs[subtitleUpdatedAtKey]?.toLongOrNull() ?: 0L
                        val cloudSubtitle = state.defaultSubtitle.trim().ifBlank { "Off" }
                        val keepLocalSubtitle = localSubtitle.isNotBlank() &&
                            !localSubtitle.equals(cloudSubtitle, ignoreCase = true) &&
                            (
                                localSubtitleUpdatedAt > state.subtitleSettingsUpdatedAt ||
                                    (
                                        state.subtitleSettingsUpdatedAt <= 0L &&
                                            cloudSubtitle.equals("Off", ignoreCase = true) &&
                                            !localSubtitle.equals("Off", ignoreCase = true)
                                        )
                                )

                        if (keepLocalSubtitle) {
                            preservedNewerLocalSubtitle = true
                        } else {
                            prefs[defaultSubtitleKey] = cloudSubtitle
                            if (state.subtitleSettingsUpdatedAt > 0L) {
                                prefs[subtitleUpdatedAtKey] = state.subtitleSettingsUpdatedAt.toString()
                            }
                        }
                        prefs[defaultAudioLanguageKeyFor(profileId)] = state.defaultAudioLanguage
                        prefs[contentLanguageKeyFor(profileId)] = state.contentLanguage
                        if (profileId == activeProfileId) {
                            prefs[LAST_APP_LANGUAGE_KEY] = state.contentLanguage
                            context.getSharedPreferences("app_locale", Context.MODE_PRIVATE)
                                .edit().putString("locale_tag", state.contentLanguage).apply()
                        }

                        restoreHomePresentation(
                            prefs, profileId, state.homePresentationVersion,
                            state.trailerAutoPlay
                        )
                        com.arflix.tv.ui.screens.home.restoreTvHomeStyle(prefs, profileId, state)
                        prefs[trailerSoundEnabledKeyFor(profileId)] = state.trailerSoundEnabled
                        prefs[trailerDelayKeyFor(profileId)] = state.trailerDelaySeconds.toString()
                        prefs[trailerInCardsKeyFor(profileId)] = state.trailerInCards
                        state.watchlistOnHome?.let { prefs[watchlistOnHomeKeyFor(profileId)] = it }
                        com.arflix.tv.ui.screens.home.restoreHomeBillboard(prefs, profileId, state.homeBillboard)
                        com.arflix.tv.util.restoreNavigationSections(prefs, profileId, state.hiddenNavigationSections)
                        prefs[clockFormatKeyFor(profileId)] = state.clockFormat
                        // Older clients omit this field; keep the local preference in that case.
                        state.guideRowCount?.let { count ->
                            prefs[guideRowCountKeyFor(profileId)] =
                                (count.takeIf { it in 6..10 } ?: 0).toString()
                        }
                        prefs[showBudgetKeyFor(profileId)] = state.showBudget
                        prefs[showEpisodeRatingsKeyFor(profileId)] = state.showEpisodeRatings
                        prefs[animeEpisodeStructuringKeyFor(profileId)] = state.animeEpisodeStructuring.ifBlank { AnimeStructuringStyle.BROADCAST.id }
                        prefs[iptvFavoritesOnHomeKeyFor(profileId)] = state.iptvFavoritesOnHome
                        state.channelPreviewsOnHome?.let { prefs[channelPreviewsOnHomeKeyFor(profileId)] = it }
                        state.showLoadingStats?.let { prefs[showLoadingStatsKeyFor(profileId)] = it }
                        state.showAddonStreamDetails?.let { prefs[com.arflix.tv.util.addonStreamDetailsKey(profileId)] = it }
                        state.seekThumbnailsEnabled?.let { prefs[seekThumbnailsKeyFor(profileId)] = it }
                        state.secondaryAudioLanguage?.let { prefs[secondaryAudioLanguageKeyFor(profileId)] = it.ifBlank { "Off" } }
                        state.customPosterTemplate?.let { prefs[customPosterTemplateKeyFor(profileId)] = it.trim() }
                        state.autoSourceFailover?.let { prefs[autoSourceFailoverKeyFor(profileId)] = it }
                        state.externalPlayer?.let { prefs[externalPlayerKeyFor(profileId)] = it }
                        prefs[spoilerBlurKeyFor(profileId)] = state.spoilerBlurEnabled
                        prefs[volumeBoostDbKeyFor(profileId)] = state.volumeBoostDb.coerceIn(0, 15).toString()
                        prefs[dnsProviderKeyFor(profileId)] = state.dnsProvider.ifBlank { "system" }
                        if (state.subtitleUsageJson.isBlank()) {
                            prefs.remove(subtitleUsageKeyFor(profileId))
                        } else {
                            prefs[subtitleUsageKeyFor(profileId)] = state.subtitleUsageJson
                        }
                        prefs[subtitleSizeKeyFor(profileId)] = state.subtitleSize
                        prefs[subtitleColorKeyFor(profileId)] = state.subtitleColor
                        prefs[subtitleOffsetKeyFor(profileId)] = state.subtitleOffset
                        prefs[subtitleStyleKeyFor(profileId)] = state.subtitleStyle
                        // Older backups have no outline colour: keep what this device has.
                        state.subtitleOutlineColor?.let { prefs[subtitleOutlineColorKeyFor(profileId)] = it }
                        prefs[subtitleFontKeyFor(profileId)] = state.subtitleFont
                        prefs[subtitleStylizedKeyFor(profileId)] = state.subtitleStylized
                        prefs[secondarySubtitleKeyFor(profileId)] = state.secondarySubtitle.ifBlank { "Off" }
                        prefs[filterSubtitlesByLanguageKeyFor(profileId)] = state.filterSubtitlesByLanguage
                        prefs[useForcedSubtitlesKeyFor(profileId)] = state.useForcedSubtitles
                        state.homeServerConnectionJson?.takeIf { isNewHere(profileId, "homeServerConnectionJson", it) }?.let { homeServerConnectionJson ->
                            homeServerConnectionsToImport[profileId] = homeServerConnectionJson
                        }
                        state.torrServerBaseUrl?.takeIf { isNewHere(profileId, "torrServerBaseUrl", it) }?.let { torrServerBaseUrl ->
                            torrServerUrlsToImport[profileId] = torrServerBaseUrl
                        }
                        val normalizedProfileLayout = normalizeCardLayoutMode(state.cardLayoutMode)
                        prefs[cardLayoutModeKeyFor(profileId)] = normalizedProfileLayout
                        state.catalogueRowLayoutModes.forEach { (rowKey, mode) ->
                            prefs[profileCatalogueRowLayoutModeKey(profileId, rowKey)] = normalizeCardLayoutMode(mode)
                        }
                        prefs[frameRateMatchingModeKeyFor(profileId)] = normalizeFrameRateMode(state.frameRateMatchingMode)
                        prefs[autoPlayNextKeyFor(profileId)] = state.autoPlayNext
                        prefs[autoPlaySingleSourceKeyFor(profileId)] = state.autoPlaySingleSource
                        prefs[autoPlayMinQualityKeyFor(profileId)] = normalizeAutoPlayMinQuality(state.autoPlayMinQuality)
                        // Older clients omit these fields; absence must not clear a local limit.
                        state.autoPlayMaxQuality?.let { prefs[autoPlayMaxQualityKeyFor(profileId)] = AutoplayLimits.normalizeQuality(it) }
                        state.autoPlayMaxSizeGb?.let { prefs[autoPlayMaxSizeKeyFor(profileId)] = AutoplayLimits.normalizeSizeGb(it) }
                        prefs[includeSpecialsKeyFor(profileId)] = state.includeSpecials
                        streamIntegrationRepository.applyCloudSettingsForProfile(
                            prefs = prefs,
                            profileId = profileId,
                            state = StreamIntegrationProfileCloudState(
                                searchMode = state.streamSearchMode,
                                customProviderOrder = state.streamProvidersCustomOrder,
                                macroCategoryOrder = state.streamIntegrationsMacroOrder,
                                macroEnabledMap = state.streamMacroEnabledMap,
                                providerEnabledMap = state.streamProviderEnabledMap
                            )
                        )
                        state.musicAddonsJson?.let { prefs[com.arflix.tv.music.MusicCloudKeys.addons(profileId)] = it }
                        state.musicCollectionsJson?.let { prefs[com.arflix.tv.music.MusicCloudKeys.collections(profileId)] = it }
                        state.musicTasteJson?.let { prefs[com.arflix.tv.music.MusicCloudKeys.taste(profileId)] = it }
                        state.sportsFollowsJson?.let { prefs[SportsCloudKeys.follows(profileId)] = it }
                        state.smoothScrolling?.let { prefs[profileManager.profileBooleanKeyFor(profileId, "smooth_scrolling")] = it }
                        state.comingUpOnHome?.let { prefs[profileManager.profileBooleanKeyFor(profileId, com.arflix.tv.ui.screens.home.COMING_UP_ON_HOME)] = it }
                        state.autoSkipIntro?.let { prefs[profileManager.profileBooleanKeyFor(profileId, "auto_skip_intro")] = it }
                        state.autoSkipOutro?.let { prefs[profileManager.profileBooleanKeyFor(profileId, "auto_skip_outro")] = it }
                        state.audioNormalization?.let { prefs[profileManager.profileBooleanKeyFor(profileId, "audio_normalization")] = it }
                        state.subtitleSizePct?.let { prefs[profileManager.profileIntKeyFor(profileId, "subtitle_size_pct")] = it.coerceIn(50, 250) }
                        state.subtitleVerticalPct?.let { prefs[profileManager.profileIntKeyFor(profileId, "subtitle_vertical_pct")] = it.coerceIn(1, 88) }
                        state.newsSourcesJson?.let { prefs[NewsSourcePreferences.key(profileId)] = it }
                        state.mobileHomeHeroStyle?.let { prefs[mobileHeroStyleKey(profileId)] = it }
                        state.iptvMergeSourceChannels?.let { merge ->
                            val key = profileManager.profileStringKeyFor(profileId, "iptv_merge_source_channels")
                            if (merge) prefs.remove(key) else prefs[key] = "false"
                        }
                        state.kidsCatalogApprovals?.let { approvals ->
                            val approved = approvals.toSet()
                            val members = KidsTrustedCatalogs.membersKey(profileId)
                            val current = prefs[KidsTrustedCatalogs.approvalsKey(profileId)].orEmpty()
                            prefs[KidsTrustedCatalogs.approvalsKey(profileId)] = approved
                            // An approval removed on another device takes its titles with it here.
                            val revoked = current - approved
                            if (revoked.isNotEmpty()) {
                                prefs[members] = KidsTrustedCatalogs.withoutCatalogs(prefs[members].orEmpty(), revoked)
                            }
                        }
                    }
                }
            }
        }
        if (!hasProfileSettings) {
            // Legacy fallback: single-profile settings
            settings.edit { prefs ->
                val defaultSubtitleKey = defaultSubtitleKeyFor(activeProfileId)
                val subtitleUpdatedAtKey = subtitleSettingsUpdatedAtKeyFor(activeProfileId)
                val localSubtitle = prefs[defaultSubtitleKey]?.trim().orEmpty()
                val localSubtitleUpdatedAt = prefs[subtitleUpdatedAtKey]?.toLongOrNull() ?: 0L
                val cloudSubtitle = fallbackDefaultSubtitle.trim().ifBlank { "Off" }
                val keepLocalSubtitle = localSubtitle.isNotBlank() &&
                    !localSubtitle.equals(cloudSubtitle, ignoreCase = true) &&
                    (
                        localSubtitleUpdatedAt > fallbackSubtitleSettingsUpdatedAt ||
                            (
                                fallbackSubtitleSettingsUpdatedAt <= 0L &&
                                    cloudSubtitle.equals("Off", ignoreCase = true) &&
                                    !localSubtitle.equals("Off", ignoreCase = true)
                                )
                            )
                if (keepLocalSubtitle) {
                    preservedNewerLocalSubtitle = true
                } else {
                    prefs[defaultSubtitleKey] = cloudSubtitle
                    if (fallbackSubtitleSettingsUpdatedAt > 0L) {
                        prefs[subtitleUpdatedAtKey] = fallbackSubtitleSettingsUpdatedAt.toString()
                    }
                }
                prefs[defaultAudioLanguageKeyFor(activeProfileId)] = fallbackDefaultAudioLanguage
                prefs[cardLayoutModeKeyFor(activeProfileId)] = fallbackCardLayoutMode
                prefs[frameRateMatchingModeKeyFor(activeProfileId)] = fallbackFrameRateMatchingMode
                prefs[autoPlayNextKeyFor(activeProfileId)] = fallbackAutoPlayNext
                prefs[autoPlaySingleSourceKeyFor(activeProfileId)] = fallbackAutoPlaySingleSource
                prefs[autoPlayMinQualityKeyFor(activeProfileId)] = fallbackAutoPlayMinQuality
                if (root.has("autoPlayMaxQuality") && !root.isNull("autoPlayMaxQuality")) {
                    prefs[autoPlayMaxQualityKeyFor(activeProfileId)] = AutoplayLimits.normalizeQuality(root.optString("autoPlayMaxQuality"))
                }
                if (root.has("autoPlayMaxSizeGb") && !root.isNull("autoPlayMaxSizeGb")) {
                    prefs[autoPlayMaxSizeKeyFor(activeProfileId)] = AutoplayLimits.normalizeSizeGb(root.optInt("autoPlayMaxSizeGb"))
                }
                prefs[includeSpecialsKeyFor(activeProfileId)] = fallbackIncludeSpecials
                prefs[dnsProviderKeyFor(activeProfileId)] = root.optString("dnsProvider", "system").ifBlank { "system" }
                root.optString("subtitleUsageJson", "").let { usage ->
                    if (usage.isBlank()) prefs.remove(subtitleUsageKeyFor(activeProfileId)) else prefs[subtitleUsageKeyFor(activeProfileId)] = usage
                }
            }
        }
        if (homeServerConnectionsToImport.isNotEmpty() || torrServerUrlsToImport.isNotEmpty()) scopes += CloudSyncScope.PROFILE_SETTINGS
        homeServerConnectionsToImport.forEach { (profileId, json) ->
            homeServerRepository.importCloudConnectionsJsonForProfile(profileId, json)
        }
        torrServerUrlsToImport.forEach { (profileId, url) ->
            streamRepository.importTorrServerBaseUrlForProfile(profileId, url)
        }

        var restoredDnsProvider: String? = null
        var restoredCustomUserAgent: String? = null
        if (
            settingsChanged && (root.has("dnsProvider") ||
            root.has("customUserAgent") ||
            root.has("oledBlackBackground") ||
            root.has("accentColor") ||
            root.has("focusBorderColor"))
        ) {
            settings.edit { prefs ->
                if (root.has("dnsProvider")) {
                    val dnsProvider = root.optString("dnsProvider", "system").ifBlank { "system" }
                    prefs[globalDnsProviderKey] = dnsProvider
                    prefs[dnsProviderKeyFor(activeProfileId)] = dnsProvider
                    restoredDnsProvider = dnsProvider
                }
                if (root.has("customUserAgent")) {
                    val userAgent = root.optString("customUserAgent", "").trim()
                    if (userAgent.isBlank()) {
                        prefs.remove(customUserAgentKey)
                    } else {
                        prefs[customUserAgentKey] = userAgent
                    }
                    restoredCustomUserAgent = userAgent
                }
                if (root.has("oledBlackBackground")) {
                    prefs[OLED_BLACK_BACKGROUND_KEY] = root.optBoolean("oledBlackBackground", false)
                }
                if (root.has("accentColor") || root.has("focusBorderColor")) {
                    prefs[ACCENT_COLOR_KEY] = root.optString(
                        "accentColor",
                        root.optString("focusBorderColor", "White")
                    ).ifBlank { "White" }
                }
            }
            restoredDnsProvider?.let { OkHttpProvider.setDnsProvider(OkHttpProvider.parseDnsProvider(it)) }
            restoredCustomUserAgent?.let { OkHttpProvider.setCustomUserAgent(it) }
        }
        if (settingsChanged && root.has("skipProfileSelection")) {
            settings.edit { prefs ->
                prefs[SKIP_PROFILE_SELECTION_KEY] = root.optBoolean("skipProfileSelection", false)
            }
        }

        // Global AI subtitle settings
        val hasAiSettings = root.has("subtitleAiEnabled") || root.has("subtitleAiApiKey")
        if (settingsChanged && root.has("liveNightAudio")) {
            scopes += CloudSyncScope.PROFILE_SETTINGS
            com.arflix.tv.ui.screens.tv.live.LivePlayerPrefs.saveNightAudio(context, root.optBoolean("liveNightAudio", false))
        }
        if (settingsChanged && hasAiSettings) {
            settings.edit { prefs ->
                prefs[subtitleAiEnabledKey] = root.optBoolean("subtitleAiEnabled", false)
                prefs[subtitleAiAutoSelectKey] = root.optBoolean("subtitleAiAutoSelect", false)
                prefs[subtitleAiFindBestMatchKey] = root.optBoolean("subtitleAiFindBestMatch", false)
                // Only apply when the backup actually carries the field — backups pushed by app
                // versions that predate the setting must not reset it (realtime sync pulls after
                // EVERY push from any device, so one old-version device would keep wiping it).
                if (root.has("subtitlePreloadEnabled")) {
                    prefs[subtitlePreloadEnabledKey] = root.optBoolean("subtitlePreloadEnabled", false)
                }
                // has() guard: backups from app versions predating this field must not reset it.
                if (root.has("dolbyVisionCompatEnabled")) {
                    prefs[dolbyVisionCompatKey] = root.optBoolean("dolbyVisionCompatEnabled", true)
                }
                if (root.has("telegramSearchOnClickOnly")) {
                    prefs[com.arflix.tv.data.telegram.TelegramRepository.KEY_SEARCH_ON_CLICK_ONLY] =
                        root.optBoolean("telegramSearchOnClickOnly", true)
                }
                if (root.has("subtitleHearingSyncV2")) {
                    prefs[subtitleHearingSyncKey] = root.optBoolean("subtitleHearingSyncV2", true)
                }
                val apiKey = root.optString("subtitleAiApiKey", "")
                if (apiKey.isNotBlank()) prefs[subtitleAiApiKeyKey] = apiKey
                val model = root.optString("subtitleAiModel", "GROQ_LLAMA_70B")
                if (model.isNotBlank()) prefs[subtitleAiModelKey] = model
                // has() guard: versions without ARVIO Premium translation must not switch it off.
                if (root.has("subtitleAiPremium")) {
                    prefs[com.arflix.tv.ui.screens.player.subtitles.ai.SUBTITLE_AI_PREMIUM_KEY] =
                        root.optBoolean("subtitleAiPremium", false)
                }
                prefs[subtitleRemoveHearingImpairedKey] = root.optBoolean("subtitleRemoveHearingImpaired", true)
                // has() guards: backups from versions without Live TV AI subtitles must not reset them.
                val live = com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs
                if (root.has("liveAiSubsEnabled")) prefs[live.ENABLED] = root.optBoolean("liveAiSubsEnabled", false)
                if (root.has("liveAiSubsAutoStart")) prefs[live.AUTO_START] = root.optBoolean("liveAiSubsAutoStart", false)
                if (root.has("localDubbingEnabled")) {
                    prefs[com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubPrefs.LOCAL] = root.optBoolean("localDubbingEnabled", false)
                }
                com.arflix.tv.ui.screens.tv.live.dubbing.LiveDubPrefs.takeSyncedKey(prefs, root.optString("liveDubbingFreeKey", ""))
            }
        }
        if (settings.written.isNotEmpty()) {
            val observed = settings.written.all { name -> observedSettings.any { name.endsWith(it) } }
            scopes += if (observed) CloudSyncScope.OBSERVED_SETTINGS else CloudSyncScope.PROFILE_SETTINGS
        }
        if (preservedNewerLocalSubtitle) {
            markLocalStateDirty()
        } else if (settingsChanged) {
            authRepository.saveDefaultSubtitleToProfile(fallbackDefaultSubtitle)
        }
        authRepository.saveAutoPlayNextToProfile(fallbackAutoPlayNext)

        // Trakt tokens in the payload are deliberately not applied: a Trakt sign-in belongs to the
        // device that made it (see TraktSession).

        // ── MDBList selection (provider + API key) ──
        try {
            root.optJSONObject("mdbListSyncByProfile")?.takeIf { differs("mdbListSyncByProfile") }?.toString()?.let { json ->
                val type = TypeToken.getParameterized(
                    Map::class.java,
                    String::class.java,
                    com.arflix.tv.data.repository.sync.SyncProviderStore.ProfileSyncSelection::class.java
                ).type
                val map: Map<String, com.arflix.tv.data.repository.sync.SyncProviderStore.ProfileSyncSelection> =
                    gson.fromJson(json, type) ?: emptyMap()
                noting(CloudSyncScope.ACCOUNT, { syncProviderStore.exportForProfiles(allProfiles.map { it.id }) }) {
                    syncProviderStore.importForProfiles(map)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_mdblist_sync"))
        }

        // ── Addons ──
        if (differs("addonsByProfile", "addons", "addonsUpdatedAt", "addonChanges", "addonMetadataByKey")) try {
            noting(CloudSyncScope.ADDONS, { streamRepository.exportAddonCloudState().addons }) {
                val cloudAddonsTs = root.optLong("addonsUpdatedAt", 0L)
                val changeType = object : TypeToken<Map<String, AddonChange>>() {}.type
                val changes: Map<String, AddonChange>? = root.optJSONObject("addonChanges")?.let {
                    gson.fromJson(it.toString(), changeType)
                }
                val cloudMetadataMap = parseAddonMetadataByKey(root)
                if (cloudMetadataMap.isNotEmpty()) {
                    streamRepository.mergeAddonMetadataCache(cloudMetadataMap)
                }
                // Parsed entry by entry and null-safe (see AddonPayloadParsing.kt): web-written
                // entries can lack Android-only fields, and one bad entry used to drop them all.
                root.optJSONObject("addonsByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                    val map = parseAddonsByProfileJson(gson, json)
                    val rootAddons = parseAddonListJson(gson, root.optJSONArray("addons")?.toString()).orEmpty()
                    val sharedAddons = enrichAddonsFromCloudMetadata(
                        mergeAddonsForSharedRestore(map.values + listOf(rootAddons)),
                        cloudMetadataMap
                    )
                    streamRepository.applyAddonCloudState(sharedAddons, cloudAddonsTs, changes)
                }
                root.optJSONArray("addons")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                    if (!root.has("addonsByProfile")) {
                        val addons = parseAddonListJson(gson, json).orEmpty()
                        streamRepository.applyAddonCloudState(
                            enrichAddonsFromCloudMetadata(addons, cloudMetadataMap),
                            cloudAddonsTs,
                            changes
                        )
                    }
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_addons"))
        }

        // Catalog lists and their hidden IDs must be restored as one profile transaction.
        suspend fun catalogs() = allProfiles.map { profile ->
            listOf(
                catalogRepository.getCatalogsForProfile(profile.id),
                catalogRepository.getHiddenPreinstalledCatalogIdsForProfile(profile.id),
                catalogRepository.getHiddenAddonCatalogIdsForProfile(profile.id),
                catalogRepository.getHiddenHomeServerCatalogIdsForProfile(profile.id),
            )
        }
        if (differs(*CatalogCloudFields.fields.toTypedArray(), "catalogs", "hiddenPreinstalledCatalogs")) try {
            noting(CloudSyncScope.CATALOGS, { catalogs() }) {
                val byProfile = linkedMapOf<String, MutableMap<String, String>>()
                for (field in CatalogCloudFields.fields) {
                    val profiles = root.optJSONObject(field) ?: continue
                    for (id in profiles.keys()) {
                        val value = profiles.optJSONArray(id) ?: continue
                        byProfile.getOrPut(id) { linkedMapOf() }[field] = value.toString()
                    }
                }
                for ((legacy, field) in mapOf("catalogs" to "catalogsByProfile", "hiddenPreinstalledCatalogs" to "hiddenPreinstalledByProfile")) {
                    if (!root.has(field)) root.optJSONArray(legacy)?.let {
                        byProfile.getOrPut(activeProfileId) { linkedMapOf() }[field] = it.toString()
                    }
                }
                val timestamps = root.optJSONObject("fieldUpdatedAt") ?: JSONObject()
                for ((id, fields) in byProfile) {
                    if (catalogRepository.applyCloudCatalogs(id, fields, timestamps)) preservedLocalSettings = true
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_catalogs"))
        }

        // ── IPTV config + favorites ──
        val iptvFields = arrayOf("iptvByProfile", "iptvM3uUrl", "iptvEpgUrl", "iptvFavoriteGroups", "iptvFavoriteChannels")
        if (differs(*iptvFields)) try {
            // What Live TV builds its channel list from. Favourites, hidden groups and the last
            // watched channel are read where they are shown, so they need no new list.
            fun channelListInput(state: IptvCloudProfileState) = state.copy(
                tvSession = IptvTvSessionState(), favoriteGroups = emptyList(), favoriteChannels = emptyList(),
                hiddenGroups = emptyList(), lockedGroups = emptyList(), startLastChannel = false,
            )
            val before = iptvRepository.exportCloudConfigForProfile(activeProfileId)
            var importedActiveProfileIptv = false
            root.optJSONObject("iptvByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = TypeToken.getParameterized(Map::class.java, String::class.java, IptvCloudProfileState::class.java).type
                val map: Map<String, IptvCloudProfileState> = gson.fromJson(json, type) ?: emptyMap()
                map.forEach { (profileId, state) ->
                    val preserved = iptvRepository.importCloudConfigForProfile(
                        profileId, state, root.optJSONObject("fieldUpdatedAt") ?: JSONObject(),
                    )
                    if (preserved) preservedLocalSettings = true
                    if (profileId == activeProfileId) {
                        importedActiveProfileIptv = true
                    }
                }
            }

            // Legacy IPTV flat fields (only used if iptvByProfile is absent)
            val cloudHasIptvKeys = root.has("iptvM3uUrl") || root.has("iptvEpgUrl") ||
                root.has("iptvFavoriteGroups") || root.has("iptvFavoriteChannels")
            val m3u = root.optString("iptvM3uUrl")
            val epg = root.optString("iptvEpgUrl")
            val favorites = root.optJSONArray("iptvFavoriteGroups")?.toString().orEmpty().let { j ->
                if (j.isBlank()) emptyList() else {
                    val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                    gson.fromJson<List<String>>(j, type) ?: emptyList()
                }
            }
            val favoriteChannels = root.optJSONArray("iptvFavoriteChannels")?.toString().orEmpty().let { j ->
                if (j.isBlank()) emptyList() else {
                    val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                    gson.fromJson<List<String>>(j, type) ?: emptyList()
                }
            }
            val localIptv = iptvRepository.observePersonalConfig().first()
            val cloudHasIptvData = m3u.isNotBlank() || epg.isNotBlank() || favorites.isNotEmpty() || favoriteChannels.isNotEmpty()
            val localHasIptvData = localIptv.m3uUrl.isNotBlank() || localIptv.epgUrl.isNotBlank()
            var importedLegacyIptv = false
            if (!root.has("iptvByProfile") && cloudHasIptvKeys && (cloudHasIptvData || !localHasIptvData)) {
                iptvRepository.importCloudConfig(m3u, epg, favorites, favoriteChannels)
                importedLegacyIptv = true
            }

            val after = iptvRepository.exportCloudConfigForProfile(activeProfileId)
            if (after.copy(tvSession = before.tvSession) != before) scopes += CloudSyncScope.IPTV
            if (importedLegacyIptv || (importedActiveProfileIptv && channelListInput(after) != channelListInput(before))) {
                try {
                    iptvRepository.invalidateCache()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_iptv"))
        }

        // ── Watchlist ──
        var preservedLocalWatchlist = false
        suspend fun watchlistKeys() = allProfiles.associate { profile ->
            profile.id to watchlistRepository.exportSyncStateForProfile(profile.id).items.map(::watchlistItemKey)
        }
        if (differs("watchlistByProfile", "watchlistChangesByProfile") ||
            !sameJson(remoteRoot.opt("watchlistChangesByProfile"), root.opt("watchlistChangesByProfile"))
        ) try {
            // Use the actual remote watchlist; comparing against the pre-merged root would hide
            // pending local operations and prevent them being uploaded after a remote-first pull.
            val remoteWatchlists = WatchlistCloudFields.states(remoteRoot)
            val watchlistProfiles = profileRepository.getProfiles().map { it.id }.toSet()
            noting(CloudSyncScope.WATCHLIST, { watchlistKeys() }) {
                watchlistProfiles.forEach { profileId ->
                    val state = remoteWatchlists[profileId] ?: WatchlistSyncState()
                    preservedLocalWatchlist = watchlistRepository.importWatchlistForProfile(profileId, state.items, state.changes) || preservedLocalWatchlist
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_watchlist"))
        }

        // ── Dismissed Continue Watching ──
        val historyDiffers = differs(
            "dismissedContinueWatchingByProfile", "localContinueWatchingByProfile",
            "localWatchedMoviesByProfile", "localWatchedEpisodesByProfile"
        )
        suspend fun history() = allProfiles.map { it.id }.let { ids ->
            listOf(
                traktRepository.exportDismissedContinueWatchingForProfiles(ids),
                traktRepository.exportLocalContinueWatchingForProfiles(ids),
                traktRepository.exportLocalWatchedMoviesForProfiles(ids).mapValues { it.value.toSet() },
                traktRepository.exportLocalWatchedEpisodesForProfiles(ids).mapValues { it.value.toSet() },
            )
        }
        val historyBefore = if (historyDiffers) history() else emptyList()
        if (historyDiffers) try {
            root.optJSONObject("dismissedContinueWatchingByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type
                val map: Map<String, String> = gson.fromJson(json, type) ?: emptyMap()
                traktRepository.importDismissedContinueWatchingForProfiles(map)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_dismissed_cw"))
        }

        // ── Local Continue Watching ──
        if (historyDiffers) try {
            // A profile with no tracker takes the snapshot as its Continue
            // Watching list outright, because that list is all it has.
            //
            // A profile on any tracker takes it as resume positions only: the
            // tracker decides which titles appear, but cannot say where to
            // resume them, because every tracker here records a percentage and
            // none records a position. Skipping this import for tracker
            // profiles — as this used to for Trakt — left every cross-device
            // resume to be guessed from that percentage against a generic
            // catalogue runtime, which is how "continue from" drifted minutes
            // away from the real position. Those entries are merged rather than
            // applied wholesale, so a stale snapshot from one device cannot
            // revive titles or overwrite newer progress made on another.
            root.optJSONObject("localContinueWatchingByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = TypeToken.getParameterized(Map::class.java, String::class.java, TypeToken.getParameterized(List::class.java, ContinueWatchingItem::class.java).type).type
                val map: Map<String, List<ContinueWatchingItem>> = gson.fromJson(json, type) ?: emptyMap()
                val traktProfiles = traktProfileIdsFromPayload(root).toMutableSet()

                val isActiveProfileTrakt = try {
                    traktRepository.isAuthenticated.first()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    false
                }
                val activeProfileIdLocal = profileManager.getProfileIdSync().ifBlank { null }
                if (isActiveProfileTrakt && activeProfileIdLocal != null) {
                    traktProfiles.add(activeProfileIdLocal)
                }

                // MDBList and Simkl have the same percentage-only limitation as
                // Trakt, so their profiles need the same treatment.
                val trackedProfiles = traktProfiles + trackerProfileIdsFromPayload(root)

                val untrackedOnly = map.filterKeys { it !in trackedProfiles }
                if (untrackedOnly.isNotEmpty()) {
                    traktRepository.importLocalContinueWatchingForProfiles(untrackedOnly)
                }
                val trackedOnly = map.filterKeys { it in trackedProfiles }
                if (trackedOnly.isNotEmpty()) {
                    traktRepository.mergeLocalContinueWatchingForProfiles(trackedOnly)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_local_cw"))
        }

        // Marks set or removed here since [local] was read stay on top of what the account says.
        fun listsBefore(field: String): JSONObject? = localRoot.optJSONObject(field)
        if (historyDiffers) try {
            root.optJSONObject("localWatchedMoviesByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = TypeToken.getParameterized(Map::class.java, String::class.java, TypeToken.getParameterized(List::class.java, Int::class.javaObjectType).type).type
                val map: Map<String, List<Int>> = gson.fromJson(json, type) ?: emptyMap()
                val known: Map<String, List<Int>> = listsBefore("localWatchedMoviesByProfile")?.let { gson.fromJson(it.toString(), type) } ?: emptyMap()
                traktRepository.importLocalWatchedMoviesForProfiles(map, known)
            }

            root.optJSONObject("localWatchedEpisodesByProfile")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = TypeToken.getParameterized(Map::class.java, String::class.java, TypeToken.getParameterized(List::class.java, String::class.java).type).type
                val map: Map<String, List<String>> = gson.fromJson(json, type) ?: emptyMap()
                val known: Map<String, List<String>> = listsBefore("localWatchedEpisodesByProfile")?.let { gson.fromJson(it.toString(), type) } ?: emptyMap()
                traktRepository.importLocalWatchedEpisodesForProfiles(map, known)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_local_watched"))
        }

        if (historyDiffers && history() != historyBefore) scopes += CloudSyncScope.LOCAL_HISTORY
        if (CloudSyncScope.LOCAL_HISTORY in scopes || CloudSyncScope.ACCOUNT in scopes || CloudSyncScope.PROFILES in scopes) {
            traktRepository.clearAllProfileCaches()
            watchHistoryRepository.clearProfileCaches()
        }

        // Restore plugin repositories and scrapers
        if (differs("pluginRepositories", "pluginScrapers", "pluginsEnabled")) try {
            scopes += CloudSyncScope.PLUGINS
            // The per-item merge already told an emptied list from one an older app never filled.
            root.optJSONArray("pluginRepositories")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = com.google.gson.reflect.TypeToken.getParameterized(List::class.java, com.arflix.tv.domain.model.PluginRepository::class.java).type
                val repos: List<com.arflix.tv.domain.model.PluginRepository> = gson.fromJson(json, type) ?: emptyList()
                pluginDataStore.saveRepositories(repos)
            }
            root.optJSONArray("pluginScrapers")?.toString()?.takeIf { it.isNotBlank() }?.let { json ->
                val type = com.google.gson.reflect.TypeToken.getParameterized(List::class.java, com.arflix.tv.domain.model.ScraperInfo::class.java).type
                val scrapers: List<com.arflix.tv.domain.model.ScraperInfo> = gson.fromJson(json, type) ?: emptyList()
                pluginDataStore.saveScrapers(scrapers)
            }
            if (root.has("pluginsEnabled")) pluginDataStore.setPluginsEnabled(root.optBoolean("pluginsEnabled", false))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "apply_plugins"))
        }

        // Reset the per-field baseline/timestamps to the merged result so the next snapshot build
        // does not see remote-applied values as fresh local changes (ping-pong guard). If we
        // preserved a newer-local setting, mark dirty so it gets pushed up — safe now that push
        // merges by timestamp and can't revert a peer.
        if (root.has("fieldUpdatedAt")) {
            persistFieldStateFromApplied(root)
        }
        // Under the snapshot lock, so a reading that is under way is not compared with the new state.
        snapshotMutex.withLock { saveItemState(ItemChangeMerge.stateFromApplied(root)) }
        if (preservedLocalSettings || preservedLocalWatchlist || settings.keptUserEdit) uploadSoon("newer change kept on this device")
        lastAppliedScopes = scopes

        System.err.println("[CLOUD-SYNC] Full cloud restore applied successfully")
    }
}

/** A real push still happens at least this often, even when nothing changed locally. */
private const val UNCHANGED_PUSH_MAX_AGE_MS = 12L * 60L * 60L * 1000L

/**
 * Profiles that use Trakt somewhere, read from the cloud payload without taking any credential
 * from it: a legacy shared token entry (written by older app versions or the web app), or the
 * profile's synced tracking choice naming Trakt.
 */
internal fun traktProfileIdsFromPayload(root: JSONObject): Set<String> {
    val out = mutableSetOf<String>()
    root.optJSONObject("traktTokens")?.let { tokens ->
        tokens.keys().forEach { profileId ->
            val token = tokens.optJSONObject(profileId) ?: return@forEach
            val access = token.optString("accessToken").ifBlank { token.optString("access_token") }
            if (profileId.isNotBlank() && access.isNotBlank()) out += profileId
        }
    }
    root.optJSONObject("mdbListSyncByProfile")?.let { selections ->
        selections.keys().forEach { profileId ->
            val selection = selections.optJSONObject(profileId) ?: return@forEach
            val readModes = listOf("watchlistReadMode", "continueWatchingReadMode", "watchedReadMode")
                .map { selection.optString(it).uppercase(java.util.Locale.ROOT) }
            val usesTrakt = selection.optString("provider").equals("TRAKT", ignoreCase = true) ||
                selection.optBoolean("writeToTrakt", false) ||
                readModes.any { it == "TRAKT" || it == "BOTH" }
            if (profileId.isNotBlank() && usesTrakt) out += profileId
        }
    }
    return out
}
