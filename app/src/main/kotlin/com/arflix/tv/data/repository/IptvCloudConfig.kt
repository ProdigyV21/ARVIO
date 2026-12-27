package com.arflix.tv.data.repository

import androidx.datastore.preferences.core.edit
import com.arflix.tv.util.settingsDataStore
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal suspend fun IptvRepository.clearConfigImpl() {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    context.settingsDataStore.edit { prefs ->
        prefs.remove(m3uUrlKey())
        prefs.remove(epgUrlKey())
        prefs.remove(playlistsKey())
        prefs.remove(stalkerPortalsKey())
        prefs.remove(stalkerPortalUrlKey())
        prefs.remove(stalkerMacAddressKey())
        prefs.remove(favoriteGroupsKey())
        prefs.remove(favoriteChannelsKey())
        prefs.remove(hiddenGroupsKey())
        prefs.remove(lockedGroupsKey())
        prefs.remove(groupOrderKey())
        prefs.remove(groupOrderSchemaKey())
        prefs.remove(tvSessionKey())
        prefs.remove(channelOrderKey())
        prefs.remove(groupNamesKey())
        prefs.remove(guideSourcesKey())
        prefs.remove(guideOffsetsKey())
        prefs.remove(channelNamesKey())
        prefs.remove(channelFoldersKey())
        IptvCloudFields.stamp(prefs, profileId, org.json.JSONObject()
            .put("playlists", org.json.JSONArray()).put("m3uUrl", "").put("epgUrl", "")
            .put("stalkerPortals", org.json.JSONArray()).put("stalkerPortalUrl", "").put("stalkerMacAddress", "")
            .put("favoriteGroups", org.json.JSONArray()).put("favoriteChannels", org.json.JSONArray())
            .put("hiddenGroups", org.json.JSONArray()).put("lockedGroups", org.json.JSONArray())
            .put("groupOrder", org.json.JSONArray()).put("groupOrderSchema", IPTV_GROUP_ORDER_SCHEMA)
            .put("channelOrder", org.json.JSONObject()).put("groupNames", org.json.JSONObject())
            .put("guideSources", org.json.JSONObject()).put("guideOffsets", org.json.JSONObject())
            .put("channelNames", org.json.JSONObject()).put("channelFolders", org.json.JSONArray()))
    }
    groupOrderLocallyDirty = true
    cachedStalkerApis = emptyMap()
    stalkerServersInUse.clear()
    stalkerGuideFailedAt.clear()
    withContext(Dispatchers.IO) { replaceSavedSources(previousConfig) }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "clear iptv config")
}

internal suspend fun IptvRepository.importCloudConfigImpl(
    m3uUrl: String,
    epgUrl: String,
    favoriteGroups: List<String>,
    favoriteChannels: List<String>,
) {
    val normalizedM3u = normalizeStoredIptvUrl(m3uUrl)
    val normalizedEpgUrls = normalizeStoredEpgInputs(epgUrl)
    val normalizedEpg = normalizedEpgUrls.firstOrNull().orEmpty()
    context.settingsDataStore.edit { prefs ->
        if (normalizedM3u.isBlank()) {
            prefs.remove(m3uUrlKey())
        } else {
            prefs[m3uUrlKey()] = encryptConfigValue(normalizedM3u)
        }
        if (normalizedEpg.isBlank()) {
            prefs.remove(epgUrlKey())
        } else {
            prefs[epgUrlKey()] = encryptConfigValue(normalizedEpg)
        }
        prefs[playlistsKey()] = gson.toJson(
            if (normalizedM3u.isNotBlank()) {
                listOf(
                    IptvPlaylistEntry(
                        "list_1",
                        "List 1",
                        normalizedM3u,
                        normalizedEpgUrls.firstOrNull().orEmpty(),
                        epgUrls = normalizedEpgUrls
                    )
                )
            } else {
                emptyList()
            }
        )
        val cleanedFavorites = favoriteGroups
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleanedFavorites.isEmpty()) {
            prefs.remove(favoriteGroupsKey())
        } else {
            prefs[favoriteGroupsKey()] = gson.toJson(cleanedFavorites)
        }

        val cleanedFavoriteChannels = favoriteChannels
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleanedFavoriteChannels.isEmpty()) {
            prefs.remove(favoriteChannelsKey())
        } else {
            prefs[favoriteChannelsKey()] = gson.toJson(cleanedFavoriteChannels)
        }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "import iptv config")
}

internal suspend fun IptvRepository.exportCloudConfigForProfileImpl(profileId: String): IptvCloudProfileState {
    val safeProfileId = profileId.trim().ifBlank { "default" }
    val prefs = context.settingsDataStore.data.first()
    val hiddenRaw = prefs[hiddenGroupsKeyFor(safeProfileId)].orEmpty()
    val lockedRaw = prefs[lockedGroupsKeyFor(safeProfileId)].orEmpty()
    val orderRaw = prefs[groupOrderKeyFor(safeProfileId)].orEmpty()
    val orderSchema = prefs[groupOrderSchemaKeyFor(safeProfileId)]?.toIntOrNull() ?: 0
    val playlistsRaw = prefs[playlistsKeyFor(safeProfileId)].orEmpty()
    val tvSessionRaw = prefs[tvSessionKeyFor(safeProfileId)].orEmpty()
    val channelOrderRaw = prefs[channelOrderKeyFor(safeProfileId)].orEmpty()
    val groupNamesRaw = prefs[groupNamesKeyFor(safeProfileId)].orEmpty()
    val guideFixes = decodeGuideFixes(
        prefs[guideSourcesKeyFor(safeProfileId)].orEmpty(),
        prefs[guideOffsetsKeyFor(safeProfileId)].orEmpty(),
    )
    val playlists = decodePlaylists(playlistsRaw)
    val stalkerPortals = readStalkerPortalsFor(prefs, safeProfileId)
    val validSourceIds = buildSet {
        playlists.forEach { add(it.id) }
        stalkerPortals.forEach { add(it.id) }
    }
    val primary = playlists.firstOrNull()
    val legacyM3uUrl = normalizeStoredIptvUrl(decryptConfigValue(prefs[m3uUrlKeyFor(safeProfileId)].orEmpty()))
    val legacyEpgUrls = normalizeStoredEpgInputs(decryptConfigValue(prefs[epgUrlKeyFor(safeProfileId)].orEmpty()))
    return IptvCloudProfileState(
        m3uUrl = primary?.m3uUrl ?: legacyM3uUrl,
        epgUrl = primary?.epgUrl ?: legacyEpgUrls.firstOrNull().orEmpty(),
        stalkerPortals = stalkerPortals,
        favoriteGroups = decodeFavoriteGroups(prefs[favoriteGroupsKeyFor(safeProfileId)].orEmpty()),
        favoriteChannels = decodeFavoriteChannels(prefs[favoriteChannelsKeyFor(safeProfileId)].orEmpty()),
        hiddenGroups = if (hiddenRaw.isNotBlank()) {
            runCatching {
                val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                StalkerPortalSupport.normalizePlaylistGroupKeys(
                    gson.fromJson<List<String>>(hiddenRaw, type).orEmpty(),
                    validSourceIds,
                )
            }.getOrDefault(emptyList())
        } else emptyList(),
        lockedGroups = if (lockedRaw.isNotBlank()) {
            runCatching {
                val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                StalkerPortalSupport.normalizePlaylistGroupKeys(
                    gson.fromJson<List<String>>(lockedRaw, type).orEmpty(),
                    validSourceIds,
                )
            }.getOrDefault(emptyList())
        } else emptyList(),
        groupOrder = if (orderSchema == IPTV_GROUP_ORDER_SCHEMA && orderRaw.isNotBlank()) {
            runCatching {
                val type = TypeToken.getParameterized(List::class.java, String::class.java).type
                StalkerPortalSupport.normalizePlaylistGroupKeys(
                    gson.fromJson<List<String>>(orderRaw, type).orEmpty(),
                    validSourceIds,
                )
            }.getOrDefault(emptyList())
        } else emptyList(),
        groupOrderSchema = IPTV_GROUP_ORDER_SCHEMA,
        sortOrder = normalizeIptvSortOrder(prefs[sortOrderKeyFor(safeProfileId)]),
        playlists = playlists,
        tvSession = decodeTvSessionState(tvSessionRaw),
        channelOrder = decodeChannelOrder(channelOrderRaw),
        groupNames = decodeGroupNames(groupNamesRaw),
        guideSources = guideFixes.sources,
        guideOffsets = guideFixes.offsetMinutes.mapValues { it.value.toDouble() },
        channelNames = decodeChannelNames(prefs[channelNamesKeyFor(safeProfileId)].orEmpty()),
        channelFolders = decodeChannelFolders(prefs[channelFoldersKeyFor(safeProfileId)].orEmpty()),
        startLastChannel = prefs[startLastChannelKeyFor(safeProfileId)] == "true"
    )
}

internal suspend fun IptvRepository.importCloudConfigForProfileImpl(
    profileId: String,
    state: IptvCloudProfileState,
    incomingFieldTimestamps: org.json.JSONObject?,
): Boolean {
    val safeProfileId = profileId.trim().ifBlank { "default" }
    val previousState = exportCloudConfigForProfile(safeProfileId)
    if (previousState == state) return false
    val normalizedM3u = normalizeStoredIptvUrl(state.m3uUrl)
    val normalizedEpgUrls = normalizeStoredEpgInputs(state.epgUrl)
    val normalizedEpg = normalizedEpgUrls.firstOrNull().orEmpty()
    val importedStalkerPortals = runCatching { state.stalkerPortals }
        .getOrNull()
        .orEmpty()
        .ifEmpty {
            StalkerPortalSupport.migratedPortalFromLegacy(
                runCatching { state.stalkerPortalUrl }.getOrNull().orEmpty(),
                runCatching { state.stalkerMacAddress }.getOrNull().orEmpty(),
            )?.let(::listOf).orEmpty()
        }
    val normalizedStalkerPortals = StalkerPortalSupport.normalizeStalkerPortals(
        importedStalkerPortals,
        MAX_STALKER_PORTALS,
    )
    val normalizedPlaylists = repairIptvPlaylistIds(state.playlists.mapIndexed { index, playlist ->
        normalizePlaylistEntry(playlist, index)
    }.filterNotNull().take(MAX_IPTV_PLAYLISTS))
    val effectivePlaylists = normalizedPlaylists.ifEmpty {
        if (normalizedM3u.isBlank()) emptyList() else listOf(
            IptvPlaylistEntry(
                id = "list_1",
                name = "List 1",
                m3uUrl = normalizedM3u,
                epgUrl = normalizedEpg,
                epgUrls = normalizedEpgUrls,
            )
        )
    }
    val sourcesChanged = previousState.m3uUrl != normalizedM3u || previousState.epgUrl != normalizedEpg ||
        previousState.playlists != effectivePlaylists || previousState.stalkerPortals != normalizedStalkerPortals
    val validSourceIds = buildSet {
        effectivePlaylists.forEach { add(it.id) }
        normalizedStalkerPortals.forEach { add(it.id) }
    }
    val defaultSourceId = effectivePlaylists.firstOrNull()?.id
        ?: normalizedStalkerPortals.firstOrNull()?.id
    fun normalizeCloudGroupKeys(keys: List<String>): List<String> {
        val scoped = keys.map { raw ->
            val trimmed = raw.trim()
            if ('|' !in trimmed && defaultSourceId != null) "$defaultSourceId|$trimmed" else trimmed
        }
        return StalkerPortalSupport.normalizePlaylistGroupKeys(scoped, validSourceIds)
    }
    val normalizedHiddenGroups = normalizeCloudGroupKeys(state.hiddenGroups)
    val normalizedLockedGroups = normalizeCloudGroupKeys(state.lockedGroups)
    val normalizedGroupOrder = state.groupOrder
        .takeIf { state.groupOrderSchema >= IPTV_GROUP_ORDER_SCHEMA }
        .orEmpty()
        .let(::normalizeCloudGroupKeys)
    val normalizedChannelOrder = normalizeIptvChannelOrder(runCatching { state.channelOrder }.getOrNull())
    // Same Portal 1 migration as the other category keys.
    val normalizedGroupNames = normalizeIptvGroupNames(runCatching { state.groupNames }.getOrNull())
        .mapKeys { (key, _) -> StalkerPortalSupport.migrateLegacyPlaylistGroupKey(key) }
    val normalizedGuideSources = normalizeGuideSources(runCatching { state.guideSources }.getOrNull())
    val normalizedGuideOffsets = normalizeGuideOffsets(runCatching { state.guideOffsets }.getOrNull())
    val normalizedChannelNames = normalizeIptvChannelNames(runCatching { state.channelNames }.getOrNull())
    val normalizedChannelFolders = normalizeIptvChannelFolders(runCatching { state.channelFolders }.getOrNull())
    @Suppress("SENSELESS_COMPARISON")
    val importedStartLastChannel = runCatching { state.startLastChannel == true }.getOrDefault(false)
    val normalizedFavoriteChannels = state.favoriteChannels
        .map(StalkerPortalSupport::migrateLegacyChannelId)
        .filter { it.isNotBlank() }
        .distinct()
    val normalizedTvSession = state.tvSession.copy(
        lastChannelId = StalkerPortalSupport.migrateLegacyChannelId(state.tvSession.lastChannelId),
        lastGroupName = state.tvSession.lastGroupName.trim(),
        lastFocusedZone = state.tvSession.lastFocusedZone.trim().ifBlank { "GUIDE" },
        recentChannelIds = state.tvSession.recentChannelIds
            .map(StalkerPortalSupport::migrateLegacyChannelId)
            .filter { it.isNotBlank() }
            .distinct()
            .takeLast(40),
    )
    val isActiveProfile = profileManager.getProfileIdSync() == safeProfileId
    val previousConfig = if (sourcesChanged && isActiveProfile) observeConfig().first() else null
    var preservedConcurrentEdit = false
    context.settingsDataStore.edit { prefs ->
        if (incomingFieldTimestamps != null &&
            IptvCloudFields.hasNewerLocalChange(prefs, safeProfileId, incomingFieldTimestamps)
        ) {
            preservedConcurrentEdit = true
            return@edit
        }
        prefs[m3uUrlKeyFor(safeProfileId)] = encryptConfigValue(normalizedM3u)
        prefs[epgUrlKeyFor(safeProfileId)] = encryptConfigValue(normalizedEpg)
        if (normalizedStalkerPortals.isEmpty()) {
            prefs.remove(stalkerPortalsKeyFor(safeProfileId))
        } else {
            prefs[stalkerPortalsKeyFor(safeProfileId)] = gson.toJson(normalizedStalkerPortals)
        }
        // Clear legacy single-portal keys so the list store is authoritative.
        prefs.remove(stalkerPortalUrlKeyFor(safeProfileId))
        prefs.remove(stalkerMacAddressKeyFor(safeProfileId))
        prefs[favoriteGroupsKeyFor(safeProfileId)] = gson.toJson(state.favoriteGroups.distinct())
        prefs[favoriteChannelsKeyFor(safeProfileId)] = gson.toJson(normalizedFavoriteChannels)
        if (normalizedHiddenGroups.isEmpty()) prefs.remove(hiddenGroupsKeyFor(safeProfileId))
        else prefs[hiddenGroupsKeyFor(safeProfileId)] = gson.toJson(normalizedHiddenGroups)
        if (normalizedLockedGroups.isEmpty()) prefs.remove(lockedGroupsKeyFor(safeProfileId))
        else prefs[lockedGroupsKeyFor(safeProfileId)] = gson.toJson(normalizedLockedGroups)
        if (normalizedGroupOrder.isEmpty()) prefs.remove(groupOrderKeyFor(safeProfileId))
        else prefs[groupOrderKeyFor(safeProfileId)] = gson.toJson(normalizedGroupOrder)
        prefs[groupOrderSchemaKeyFor(safeProfileId)] = IPTV_GROUP_ORDER_SCHEMA.toString()
        prefs[sortOrderKeyFor(safeProfileId)] = normalizeIptvSortOrder(state.sortOrder)
        if (effectivePlaylists.isEmpty()) prefs.remove(playlistsKeyFor(safeProfileId))
        else prefs[playlistsKeyFor(safeProfileId)] = gson.toJson(effectivePlaylists)
        if (normalizedTvSession != IptvTvSessionState()) {
            prefs[tvSessionKeyFor(safeProfileId)] = gson.toJson(normalizedTvSession)
        } else {
            prefs.remove(tvSessionKeyFor(safeProfileId))
        }
        if (normalizedChannelOrder.isEmpty()) prefs.remove(channelOrderKeyFor(safeProfileId))
        else prefs[channelOrderKeyFor(safeProfileId)] = gson.toJson(normalizedChannelOrder)
        if (normalizedGroupNames.isEmpty()) prefs.remove(groupNamesKeyFor(safeProfileId))
        else prefs[groupNamesKeyFor(safeProfileId)] = gson.toJson(normalizedGroupNames)
        if (normalizedGuideSources.isEmpty()) prefs.remove(guideSourcesKeyFor(safeProfileId))
        else prefs[guideSourcesKeyFor(safeProfileId)] = gson.toJson(normalizedGuideSources)
        if (normalizedGuideOffsets.isEmpty()) prefs.remove(guideOffsetsKeyFor(safeProfileId))
        else prefs[guideOffsetsKeyFor(safeProfileId)] = gson.toJson(normalizedGuideOffsets)
        if (normalizedChannelNames.isEmpty()) prefs.remove(channelNamesKeyFor(safeProfileId))
        else prefs[channelNamesKeyFor(safeProfileId)] = gson.toJson(normalizedChannelNames)
        if (normalizedChannelFolders.isEmpty()) prefs.remove(channelFoldersKeyFor(safeProfileId))
        else prefs[channelFoldersKeyFor(safeProfileId)] = gson.toJson(normalizedChannelFolders)
        if (importedStartLastChannel) prefs[startLastChannelKeyFor(safeProfileId)] = "true"
        else prefs.remove(startLastChannelKeyFor(safeProfileId))
    }
    if (preservedConcurrentEdit) return true
    groupOrderLocallyDirty = false
    if (sourcesChanged && profileManager.getProfileIdSync() == safeProfileId) {
        if (previousConfig != null) withContext(Dispatchers.IO) { runCatching { keepChannelsOfUnchangedSources(previousConfig) } }
        cachedStalkerApis = emptyMap()
        stalkerServersInUse.clear()
        stalkerGuideFailedAt.clear()
        invalidateCache()
    }
    return false
}
