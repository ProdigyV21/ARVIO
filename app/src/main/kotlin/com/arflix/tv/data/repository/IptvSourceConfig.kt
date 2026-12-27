package com.arflix.tv.data.repository

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.util.settingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal suspend fun IptvRepository.editTvArrangementImpl(
    reason: String,
    transform: (IptvTvArrangement) -> IptvTvArrangement,
): IptvTvArrangement {
    var before = IptvTvArrangement()
    editLocalIptvSettings { prefs ->
        before = decodeTvArrangement(prefs)
        val after = transform(before)
        fun save(key: Preferences.Key<String>, changed: Boolean, isEmpty: Boolean, value: Any) {
            if (!changed) return
            if (isEmpty) prefs.remove(key) else prefs[key] = gson.toJson(value)
        }
        save(hiddenGroupsKey(), after.hiddenGroups != before.hiddenGroups, after.hiddenGroups.isEmpty(), after.hiddenGroups)
        save(favoriteGroupsKey(), after.favoriteGroups != before.favoriteGroups, after.favoriteGroups.isEmpty(), after.favoriteGroups)
        save(favoriteChannelsKey(), after.favoriteChannels != before.favoriteChannels, after.favoriteChannels.isEmpty(), after.favoriteChannels)
        save(channelOrderKey(), after.channelOrder != before.channelOrder, after.channelOrder.isEmpty(), after.channelOrder)
        save(groupNamesKey(), after.groupNames != before.groupNames, after.groupNames.isEmpty(), after.groupNames)
        save(guideSourcesKey(), after.guideSources != before.guideSources, after.guideSources.isEmpty(), after.guideSources)
        save(guideOffsetsKey(), after.guideOffsets != before.guideOffsets, after.guideOffsets.isEmpty(), after.guideOffsets)
        save(channelNamesKey(), after.channelNames != before.channelNames, after.channelNames.isEmpty(), after.channelNames)
        save(channelFoldersKey(), after.channelFolders != before.channelFolders, after.channelFolders.isEmpty(), after.channelFolders)
        if (after.groupOrder != before.groupOrder) {
            prefs[groupOrderKey()] = gson.toJson(after.groupOrder)
            prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
            groupOrderLocallyDirty = true
        }
    }
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), reason)
    return before
}

internal fun IptvRepository.decodeTvArrangement(prefs: Preferences): IptvTvArrangement {
    val fixes = decodeGuideFixes(prefs[guideSourcesKey()].orEmpty(), prefs[guideOffsetsKey()].orEmpty())
    return IptvTvArrangement(
        hiddenGroups = decodeHiddenGroups(prefs),
        lockedGroups = decodeLockedGroups(prefs),
        favoriteGroups = decodeFavoriteGroups(prefs),
        groupOrder = decodeGroupOrder(prefs),
        groupNames = decodeGroupNames(prefs[groupNamesKey()].orEmpty()),
        channelOrder = decodeChannelOrder(prefs[channelOrderKey()].orEmpty()),
        favoriteChannels = decodeFavoriteChannels(prefs),
        guideSources = fixes.sources,
        guideOffsets = fixes.offsetMinutes,
        channelNames = decodeChannelNames(prefs[channelNamesKey()].orEmpty()),
        channelFolders = decodeChannelFolders(prefs[channelFoldersKey()].orEmpty()),
    )
}

internal suspend fun IptvRepository.saveTvSessionStateImpl(state: IptvTvSessionState) {
    context.settingsDataStore.edit { prefs ->
        if (state == IptvTvSessionState()) {
            prefs.remove(tvSessionKey())
        } else {
            prefs[tvSessionKey()] = gson.toJson(
                state.copy(
                    lastChannelId = StalkerPortalSupport.migrateLegacyChannelId(state.lastChannelId),
                    lastGroupName = state.lastGroupName.trim(),
                    lastFocusedZone = state.lastFocusedZone.trim().ifBlank { "GUIDE" },
                    recentChannelIds = state.recentChannelIds
                        .map(StalkerPortalSupport::migrateLegacyChannelId)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .takeLast(40)
                )
            )
        }
    }
    // No cloud invalidation here: the session (last channel, group, focus zone) is saved
    // while the user browses Live TV, and each invalidation flushed a full account push
    // 750 ms later. The caller marks the state dirty and schedules a delayed push.
}

internal suspend fun IptvRepository.saveConfigImpl(m3uUrl: String, epgUrl: String) {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    val normalizedM3u = normalizeStoredIptvUrl(m3uUrl)
    val normalizedEpgUrls = normalizeStoredEpgInputs(epgUrl)
    val normalizedEpg = normalizedEpgUrls.firstOrNull().orEmpty()
    val primary = if (normalizedM3u.isNotBlank()) listOf(
        IptvPlaylistEntry(
            id = "list_1",
            name = "List 1",
            m3uUrl = normalizedM3u,
            epgUrl = normalizedEpg,
            epgUrls = normalizedEpgUrls
        )
    ) else emptyList()
    val nextConfig = previousConfig.copy(
        m3uUrl = normalizedM3u,
        epgUrl = normalizedEpg,
        playlists = primary,
    )
    val previousSourceKey = epgIndexKey(profileId, previousConfig)
    val sourceChanged = buildSourceSignature(previousConfig) != buildSourceSignature(nextConfig)
    context.settingsDataStore.edit { prefs ->
        val previous = decodePlaylists(prefs[playlistsKey()].orEmpty())
        val changedSourceIds = changedPlaylistSourceIds(previous, primary)
        prefs[m3uUrlKey()] = encryptConfigValue(normalizedM3u)
        prefs[epgUrlKey()] = encryptConfigValue(normalizedEpg)
        prefs[playlistsKey()] = gson.toJson(primary)
        if (previousConfig.playlists != primary || previousConfig.m3uUrl != normalizedM3u || previousConfig.epgUrl != normalizedEpg) {
            IptvCloudFields.stamp(prefs, profileId, org.json.JSONObject()
                .put("playlists", org.json.JSONArray(gson.toJson(primary)))
                .put("m3uUrl", normalizedM3u).put("epgUrl", normalizedEpg))
        }
        val retainedOrder = retainGroupOrderForUnchangedSources(
            decodeGroupOrder(prefs),
            changedSourceIds,
        )
        if (retainedOrder.isEmpty()) prefs.remove(groupOrderKey())
        else prefs[groupOrderKey()] = gson.toJson(retainedOrder)
        prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
    }
    groupOrderLocallyDirty = true
    if (sourceChanged) {
        withContext(Dispatchers.IO) { deletePersistedSourceCaches(previousSourceKey) }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "save iptv config")
}

internal suspend fun IptvRepository.savePlaylistsImpl(playlists: List<IptvPlaylistEntry>) {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    val normalized = repairIptvPlaylistIds(playlists.filterNot { it.id.startsWith("partner-") }.mapIndexed { index, item ->
        normalizePlaylistEntry(item, index)
    }.filterNotNull())
    require(normalized.size <= MAX_IPTV_PLAYLISTS) { "Maximum of $MAX_IPTV_PLAYLISTS IPTV playlists reached" }
    val primary = normalized.firstOrNull()
    if (normalized == previousConfig.playlists) return
    val nextConfig = previousConfig.copy(
        m3uUrl = primary?.m3uUrl.orEmpty(),
        epgUrl = primary?.epgUrl.orEmpty(),
        playlists = normalized,
    )
    val previousSourceKey = epgIndexKey(profileId, previousConfig)
    val sourceChanged = buildSourceSignature(previousConfig) != buildSourceSignature(nextConfig)

    context.settingsDataStore.edit { prefs ->
        val previous = decodePlaylists(prefs[playlistsKey()].orEmpty())
        val changedSourceIds = changedPlaylistSourceIds(previous, normalized)
        prefs[playlistsKey()] = gson.toJson(normalized)
        prefs[m3uUrlKey()] = encryptConfigValue(primary?.m3uUrl.orEmpty())
        prefs[epgUrlKey()] = encryptConfigValue(primary?.epgUrl.orEmpty())
        IptvCloudFields.stamp(prefs, profileId, org.json.JSONObject()
            .put("playlists", org.json.JSONArray(gson.toJson(normalized)))
            .put("m3uUrl", primary?.m3uUrl.orEmpty()).put("epgUrl", primary?.epgUrl.orEmpty()))
        val retainedOrder = retainGroupOrderForUnchangedSources(
            decodeGroupOrder(prefs),
            changedSourceIds,
        )
        if (retainedOrder.isEmpty()) prefs.remove(groupOrderKey())
        else prefs[groupOrderKey()] = gson.toJson(retainedOrder)
        prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()
    }
    groupOrderLocallyDirty = true
    if (sourceChanged) {
        withContext(Dispatchers.IO) { deletePersistedSourceCaches(previousSourceKey) }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "save iptv playlists")
}

internal suspend fun IptvRepository.saveStalkerConfigImpl(portalUrl: String, macAddress: String) {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    val normalizedUrl = stripInvisibleInputChars(portalUrl).trim().trimEnd('/')
    val normalizedMac = stripInvisibleInputChars(macAddress).trim().uppercase().let { mac ->
        if (mac.isNotEmpty() && !mac.startsWith("00:1A:79:")) mac else mac
    }
    // Legacy single-portal save: writes/updates the first portal entry.
    val existing = previousConfig.stalkerPortals
    val nextPortals = if (existing.isEmpty()) {
        listOf(StalkerPortalEntry("stalker1", "Portal 1", normalizedUrl, normalizedMac))
    } else {
        existing.mapIndexed { index, portal ->
            if (index == 0) portal.copy(portalUrl = normalizedUrl, macAddress = normalizedMac)
            else portal
        }
    }
    val nextConfig = previousConfig.copy(stalkerPortals = nextPortals)
    val previousSourceKey = epgIndexKey(profileId, previousConfig)
    val sourceChanged = buildSourceSignature(previousConfig) != buildSourceSignature(nextConfig)
    editLocalIptvSettings { prefs ->
        prefs[stalkerPortalsKey()] = gson.toJson(nextPortals)
        // Clear legacy single-portal keys so the list store becomes the source of truth.
        prefs.remove(stalkerPortalUrlKey())
        prefs.remove(stalkerMacAddressKey())
    }
    cachedStalkerApis = emptyMap()
    stalkerServersInUse.clear()
    stalkerGuideFailedAt.clear()
    groupOrderLocallyDirty = true
    if (sourceChanged) {
        withContext(Dispatchers.IO) { deletePersistedSourceCaches(previousSourceKey) }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "save stalker config")
}

internal suspend fun IptvRepository.clearStalkerConfigImpl() {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    val previousSourceKey = epgIndexKey(profileId, previousConfig)
    val sourceChanged = previousConfig.stalkerPortals.isNotEmpty()
    editLocalIptvSettings { prefs ->
        prefs.remove(stalkerPortalsKey())
        prefs.remove(stalkerPortalUrlKey())
        prefs.remove(stalkerMacAddressKey())
    }
    // Drop both legacy and portal-scoped group preferences.
    (previousConfig.stalkerPortals.map { it.id } + STALKER_PLAYLIST_ID)
        .distinct()
        .forEach { clearGroupPreferences(it) }
    cachedStalkerApis = emptyMap()
    stalkerServersInUse.clear()
    stalkerGuideFailedAt.clear()
    groupOrderLocallyDirty = true
    if (sourceChanged) {
        withContext(Dispatchers.IO) { deletePersistedSourceCaches(previousSourceKey) }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "clear stalker config")
}

internal suspend fun IptvRepository.saveStalkerPortalsImpl(portals: List<StalkerPortalEntry>) {
    val profileId = profileManager.getProfileIdSync()
    val previousConfig = observeConfig().first()
    val normalized = StalkerPortalSupport.normalizeStalkerPortals(
        portals,
        MAX_STALKER_PORTALS,
    )
    val nextConfig = previousConfig.copy(stalkerPortals = normalized)
    val previousSourceKey = epgIndexKey(profileId, previousConfig)
    val sourceChanged = buildSourceSignature(previousConfig) != buildSourceSignature(nextConfig)

    val removedIds = previousConfig.stalkerPortals
        .map { it.id }
        .filterNot { id -> normalized.any { it.id == id } }

    editLocalIptvSettings { prefs ->
        prefs[stalkerPortalsKey()] = gson.toJson(normalized)
        // Clear legacy single-portal keys so the list store stays authoritative.
        prefs.remove(stalkerPortalUrlKey())
        prefs.remove(stalkerMacAddressKey())
    }
    // Drop group preferences for removed portals (independent sets, decision #3).
    removedIds.forEach { clearGroupPreferences(it) }
    cachedStalkerApis = emptyMap()
    stalkerServersInUse.clear()
    stalkerGuideFailedAt.clear()
    groupOrderLocallyDirty = true
    if (sourceChanged) {
        withContext(Dispatchers.IO) { deletePersistedSourceCaches(previousSourceKey) }
    }
    invalidateCache()
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "save stalker portals")
}

internal suspend fun IptvRepository.toggleHiddenStalkerCategoryImpl(
    kind: StalkerCatalogKind,
    portalId: String,
    categoryId: String,
) {
    val trimmedPortal = portalId.trim()
    val trimmedCategory = categoryId.trim()
    if (trimmedPortal.isEmpty() || trimmedCategory.isEmpty()) return
    val key = PlaylistGroupKey.build(trimmedPortal, trimmedCategory)
    context.settingsDataStore.edit { prefs ->
        val existing = decodeHiddenStalkerCategories(prefs, kind).toMutableList()
        if (!existing.remove(key)) existing.add(key)
        if (existing.isEmpty()) prefs.remove(hiddenStalkerCategoriesKey(kind))
        else prefs[hiddenStalkerCategoriesKey(kind)] = gson.toJson(existing.distinct())
    }
    invalidationBus.markDirty(
        CloudSyncScope.IPTV,
        profileManager.getProfileIdSync(),
        "toggle hidden stalker category"
    )
}

internal suspend fun IptvRepository.setStalkerCategoriesHiddenImpl(
    kind: StalkerCatalogKind,
    portalId: String,
    categoryIds: List<String>,
    hidden: Boolean,
) {
    val trimmedPortal = portalId.trim()
    if (trimmedPortal.isEmpty()) return
    val targetKeys = categoryIds
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { PlaylistGroupKey.build(trimmedPortal, it) }
        .toHashSet()
    if (targetKeys.isEmpty()) return
    context.settingsDataStore.edit { prefs ->
        val existing = decodeHiddenStalkerCategories(prefs, kind).toMutableList()
        if (hidden) existing.addAll(targetKeys) else existing.removeAll { it in targetKeys }
        val updated = existing.distinct()
        if (updated.isEmpty()) prefs.remove(hiddenStalkerCategoriesKey(kind))
        else prefs[hiddenStalkerCategoriesKey(kind)] = gson.toJson(updated)
    }
    invalidationBus.markDirty(
        CloudSyncScope.IPTV,
        profileManager.getProfileIdSync(),
        "set stalker categories hidden"
    )
}

internal suspend fun IptvRepository.clearGroupPreferencesImpl(playlistId: String) {
    val trimmedId = playlistId.trim()
    if (trimmedId.isEmpty()) return
    editLocalIptvSettings { prefs ->
        val retainedHidden = decodeHiddenGroups(prefs)
            .filterNot { PlaylistGroupKey(it).playlistId == trimmedId }
        if (retainedHidden.isEmpty()) prefs.remove(hiddenGroupsKey())
        else prefs[hiddenGroupsKey()] = gson.toJson(retainedHidden)

        val retainedLocked = decodeLockedGroups(prefs)
            .filterNot { PlaylistGroupKey(it).playlistId == trimmedId }
        if (retainedLocked.isEmpty()) prefs.remove(lockedGroupsKey())
        else prefs[lockedGroupsKey()] = gson.toJson(retainedLocked)

        val retainedOrder = decodeGroupOrder(prefs)
            .filterNot { PlaylistGroupKey(it).playlistId == trimmedId }
        if (retainedOrder.isEmpty()) prefs.remove(groupOrderKey())
        else prefs[groupOrderKey()] = gson.toJson(retainedOrder)
        prefs[groupOrderSchemaKey()] = IPTV_GROUP_ORDER_SCHEMA.toString()

        // Same reasoning for the two catalog selections: a portal that is
        // gone must not leave a hidden-category set behind that a newly
        // added portal reusing the id would silently inherit.
        StalkerCatalogKind.entries.forEach { kind ->
            val retainedCategories = decodeHiddenStalkerCategories(prefs, kind)
                .filterNot { PlaylistGroupKey(it).playlistId == trimmedId }
            if (retainedCategories.isEmpty()) prefs.remove(hiddenStalkerCategoriesKey(kind))
            else prefs[hiddenStalkerCategoriesKey(kind)] = gson.toJson(retainedCategories)
        }
    }
    groupOrderLocallyDirty = true
    invalidationBus.markDirty(CloudSyncScope.IPTV, profileManager.getProfileIdSync(), "clear group preferences")
}

internal suspend fun IptvRepository.moveFavoriteChannelImpl(channelId: String, delta: Int) {
    val trimmed = channelId.trim()
    if (trimmed.isEmpty() || delta == 0) return
    var changed = false
    editLocalIptvSettings { prefs ->
        val existing = decodeFavoriteChannels(prefs).toMutableList()
        val from = existing.indexOf(trimmed)
        if (from < 0) return@editLocalIptvSettings
        val to = (from + delta).coerceIn(0, existing.lastIndex)
        if (to == from) return@editLocalIptvSettings
        existing.removeAt(from)
        existing.add(to, trimmed)
        prefs[favoriteChannelsKey()] = gson.toJson(existing)
        changed = true
    }
    if (changed) {
        invalidationBus.markDirty(
            CloudSyncScope.IPTV,
            profileManager.getProfileIdSync(),
            "move favorite channel"
        )
    }
}
