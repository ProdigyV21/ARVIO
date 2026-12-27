package com.arflix.tv.data.repository

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.util.settingsDataStore
import com.google.gson.reflect.TypeToken

/**
 * A local edit of the current profile's IPTV settings. Every synced field the edit changes gets
 * a fresh cloud timestamp, so the next sync keeps it instead of an older copy from another
 * device; without one, a portal added on one device was replaced by the other device's list.
 * Cloud imports write directly: an applied cloud value is not a new local change.
 */
internal suspend fun IptvRepository.editLocalIptvSettings(transform: suspend (MutablePreferences) -> Unit) {
    val profileId = profileManager.getProfileIdSync()
    context.settingsDataStore.edit { prefs ->
        val before = syncedIptvFieldValues(prefs, profileId)
        transform(prefs)
        val changed = IptvCloudFields.changed(before, syncedIptvFieldValues(prefs, profileId))
        if (changed.length() > 0) IptvCloudFields.stamp(prefs, profileId, changed)
    }
}

private fun IptvRepository.syncedIptvFieldValues(prefs: Preferences, profileId: String): Map<String, Any> {
    fun json(key: Preferences.Key<String>, empty: () -> Any): Any {
        val raw = prefs[key]?.takeIf { it.isNotBlank() } ?: return empty()
        return runCatching<Any> {
            if (raw.trimStart().startsWith("{")) org.json.JSONObject(raw) else org.json.JSONArray(raw)
        }.getOrDefault(raw)
    }
    return mapOf(
        "stalkerPortals" to org.json.JSONArray(gson.toJson(readStalkerPortalsFor(prefs, profileId))),
        "favoriteGroups" to json(favoriteGroupsKeyFor(profileId)) { org.json.JSONArray() },
        "favoriteChannels" to json(favoriteChannelsKeyFor(profileId)) { org.json.JSONArray() },
        "hiddenGroups" to json(hiddenGroupsKeyFor(profileId)) { org.json.JSONArray() },
        "lockedGroups" to json(lockedGroupsKeyFor(profileId)) { org.json.JSONArray() },
        "groupOrder" to json(groupOrderKeyFor(profileId)) { org.json.JSONArray() },
        "channelOrder" to json(channelOrderKeyFor(profileId)) { org.json.JSONObject() },
        "groupNames" to json(groupNamesKeyFor(profileId)) { org.json.JSONObject() },
        "guideSources" to json(guideSourcesKeyFor(profileId)) { org.json.JSONObject() },
        "guideOffsets" to json(guideOffsetsKeyFor(profileId)) { org.json.JSONObject() },
        "channelNames" to json(channelNamesKeyFor(profileId)) { org.json.JSONObject() },
        "channelFolders" to json(channelFoldersKeyFor(profileId)) { org.json.JSONArray() },
        "startLastChannel" to (prefs[startLastChannelKeyFor(profileId)] == "true"),
        "sortOrder" to normalizeIptvSortOrder(prefs[sortOrderKeyFor(profileId)]),
    )
}

internal fun IptvRepository.m3uUrlKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_m3u_url")

internal fun IptvRepository.m3uUrlKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_m3u_url")

internal fun IptvRepository.epgUrlKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_epg_url")

internal fun IptvRepository.playlistsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_playlists_json")

internal fun IptvRepository.stalkerPortalsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_stalker_portals_json")

internal fun IptvRepository.stalkerPortalsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_stalker_portals_json")

// Legacy single-portal keys kept only to read+ migrate pre-list data.
internal fun IptvRepository.stalkerPortalUrlKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_stalker_portal_url")

internal fun IptvRepository.stalkerPortalUrlKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_stalker_portal_url")

internal fun IptvRepository.stalkerMacAddressKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_stalker_mac_address")

internal fun IptvRepository.stalkerMacAddressKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_stalker_mac_address")

internal fun IptvRepository.sortOrderKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_sort_order")

internal fun IptvRepository.sortOrderKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_sort_order")

internal fun IptvRepository.epgUrlKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_epg_url")

internal fun IptvRepository.favoriteGroupsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_favorite_groups")

internal fun IptvRepository.favoriteGroupsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_favorite_groups")

internal fun IptvRepository.favoriteChannelsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_favorite_channels")

internal fun IptvRepository.favoriteChannelsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_favorite_channels")

internal fun IptvRepository.decodeFavoriteGroups(prefs: Preferences): List<String> {
    val raw = prefs[favoriteGroupsKey()].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        gson.fromJson<List<String>>(raw, type)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?: emptyList()
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodePlaylists(raw: String): List<IptvPlaylistEntry> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, IptvPlaylistEntry::class.java).type
        repairIptvPlaylistIds(gson.fromJson<List<IptvPlaylistEntry>>(raw, type)
            ?.mapIndexed { index, playlist ->
                normalizePlaylistEntry(playlist, index)
            }
            ?.filterNotNull()
            ?: emptyList())
    }.getOrDefault(emptyList())
}

private fun normalizeStalkerPortalEntry(
    portal: StalkerPortalEntry,
    index: Int
): StalkerPortalEntry? = StalkerPortalSupport.normalizeStalkerPortalEntry(portal, index)

private fun decodeStalkerPortals(raw: String): List<StalkerPortalEntry> =
    StalkerPortalSupport.decodeStalkerPortals(raw, MAX_STALKER_PORTALS)

/**
 * Reads the persisted Stalker portal list. When the list store is empty but
 * the legacy single-portal fields are set, migrates them into `Portal 1`
 * (id `stalker1`) once so existing users keep their portal after the update.
 */
internal fun IptvRepository.readStalkerPortals(prefs: Preferences): List<StalkerPortalEntry> {
    val listRaw = prefs[stalkerPortalsKey()].orEmpty()
    if (listRaw.isNotBlank()) return decodeStalkerPortals(listRaw)
    val legacyUrl = decryptConfigValue(prefs[stalkerPortalUrlKey()].orEmpty()).trim().trimEnd('/')
    val legacyMac = prefs[stalkerMacAddressKey()].orEmpty().trim().uppercase()
    return StalkerPortalSupport.migratedPortalFromLegacy(legacyUrl, legacyMac)?.let { listOf(it) } ?: emptyList()
}

internal fun IptvRepository.readStalkerPortalsFor(
    prefs: Preferences,
    profileId: String
): List<StalkerPortalEntry> {
    val listRaw = prefs[stalkerPortalsKeyFor(profileId)].orEmpty()
    if (listRaw.isNotBlank()) return decodeStalkerPortals(listRaw)
    val legacyUrl = decryptConfigValue(prefs[stalkerPortalUrlKeyFor(profileId)].orEmpty()).trim().trimEnd('/')
    val legacyMac = prefs[stalkerMacAddressKeyFor(profileId)].orEmpty().trim().uppercase()
    return StalkerPortalSupport.migratedPortalFromLegacy(legacyUrl, legacyMac)?.let { listOf(it) } ?: emptyList()
}

/**
 * Hidden Stalker VOD resp. series categories, the catalog counterpart of
 * [hiddenGroupsKey]. Profile-bound like every other IPTV preference.
 *
 * Two keys rather than one: a movie category and a series category of the
 * same portal can carry the same id, and one shared set would let hiding a
 * film group hide a series group with it.
 */
internal fun IptvRepository.hiddenStalkerCategoriesKey(kind: StalkerCatalogKind): Preferences.Key<String> =
    profileManager.profileStringKey(hiddenStalkerCategoriesPrefName(kind))

private fun hiddenStalkerCategoriesPrefName(kind: StalkerCatalogKind): String = when (kind) {
    StalkerCatalogKind.MOVIES -> "iptv_hidden_vod_categories"
    StalkerCatalogKind.SERIES -> "iptv_hidden_series_categories"
}

internal fun IptvRepository.hiddenGroupsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_hidden_groups")

internal fun IptvRepository.hiddenGroupsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_hidden_groups")

internal fun IptvRepository.lockedGroupsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_locked_groups")

internal fun IptvRepository.lockedGroupsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_locked_groups")

internal fun IptvRepository.groupOrderKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_group_order")

internal fun IptvRepository.groupOrderKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_group_order")

internal fun IptvRepository.groupOrderSchemaKey(): Preferences.Key<String> =
    profileManager.profileStringKey("iptv_group_order_schema")

internal fun IptvRepository.groupOrderSchemaKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_group_order_schema")

internal fun IptvRepository.playlistsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_playlists_json")

internal fun IptvRepository.channelOrderKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_channel_order")

internal fun IptvRepository.channelOrderKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_channel_order")

internal fun IptvRepository.groupNamesKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_group_names")

internal fun IptvRepository.groupNamesKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_group_names")

internal fun IptvRepository.channelNamesKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_channel_names")

internal fun IptvRepository.channelNamesKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_channel_names")

internal fun IptvRepository.channelFoldersKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_channel_folders")

internal fun IptvRepository.channelFoldersKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_channel_folders")

internal fun IptvRepository.guideSourcesKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_guide_sources")

internal fun IptvRepository.guideSourcesKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_guide_sources")

internal fun IptvRepository.guideOffsetsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_guide_offsets")

internal fun IptvRepository.guideOffsetsKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_guide_offsets")

internal fun IptvRepository.startLastChannelKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_start_last_channel")

internal fun IptvRepository.mergeSourceChannelsKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_merge_source_channels")

internal fun IptvRepository.startLastChannelKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_start_last_channel")

internal fun IptvRepository.decodeGuideFixes(sourcesRaw: String, offsetsRaw: String): IptvGuideFixes {
    val mapType = TypeToken.getParameterized(Map::class.java, String::class.java, Any::class.java).type
    val sources = runCatching {
        val type = TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type
        if (sourcesRaw.isBlank()) emptyMap() else normalizeGuideSources(gson.fromJson<Map<String, String>>(sourcesRaw, type))
    }.getOrDefault(emptyMap())
    val offsets = runCatching {
        if (offsetsRaw.isBlank()) emptyMap() else normalizeGuideOffsets(gson.fromJson<Map<String, Any?>>(offsetsRaw, mapType))
    }.getOrDefault(emptyMap())
    return IptvGuideFixes(sources, offsets)
}

internal fun IptvRepository.tvSessionKey(): Preferences.Key<String> = profileManager.profileStringKey("iptv_tv_session")

internal fun IptvRepository.tvSessionKeyFor(profileId: String): Preferences.Key<String> =
    profileManager.profileStringKeyFor(profileId, "iptv_tv_session")

internal fun IptvRepository.decodeHiddenGroups(prefs: Preferences): List<String> {
    val raw = prefs[hiddenGroupsKey()].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        val list = gson.fromJson<List<String>>(raw, type)?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
        val scoped = if (list.any { !it.contains('|') }) {
            val playlistsRaw = prefs[playlistsKey()].orEmpty()
            if (playlistsRaw.isBlank()) {
                list
            } else {
                val playlists = decodePlaylists(playlistsRaw)
                val firstId = playlists.firstOrNull()?.id
                if (firstId != null) {
                    list.map { if (it.contains('|')) it else "$firstId|$it" }.distinct()
                } else list
            }
        } else list
        StalkerPortalSupport.normalizePlaylistGroupKeys(scoped)
    }.getOrDefault(emptyList())
}

/**
 * No legacy shape to repair here, unlike [decodeHiddenGroups]: these keys
 * were written with the `portalId|categoryId` form from their first
 * version, so an entry without the separator is corruption, not history.
 */
internal fun IptvRepository.decodeHiddenStalkerCategories(
    prefs: Preferences,
    kind: StalkerCatalogKind
): List<String> {
    val raw = prefs[hiddenStalkerCategoriesKey(kind)].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        gson.fromJson<List<String>>(raw, type)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() && '|' in it }
            ?.distinct()
            .orEmpty()
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodeLockedGroups(prefs: Preferences): List<String> {
    val raw = prefs[lockedGroupsKey()].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        val list = gson.fromJson<List<String>>(raw, type)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        val playlists = decodePlaylists(prefs[playlistsKey()].orEmpty())
        val firstId = playlists.firstOrNull()?.id
        val scoped = if (firstId != null) {
            list.map { if ('|' in it) it else "$firstId|$it" }
        } else {
            list
        }
        StalkerPortalSupport.normalizePlaylistGroupKeys(scoped)
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodeGroupOrder(prefs: Preferences): List<String> {
    if (prefs[groupOrderSchemaKey()]?.toIntOrNull() != IPTV_GROUP_ORDER_SCHEMA) return emptyList()
    val raw = prefs[groupOrderKey()].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        val list = gson.fromJson<List<String>>(raw, type)?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
        val scoped = if (list.any { !it.contains('|') }) {
            val playlistsRaw = prefs[playlistsKey()].orEmpty()
            if (playlistsRaw.isBlank()) {
                list
            } else {
                val playlists = decodePlaylists(playlistsRaw)
                val firstId = playlists.firstOrNull()?.id
                if (firstId != null) {
                    list.map { if (it.contains('|')) it else "$firstId|$it" }.distinct()
                } else list
            }
        } else list
        StalkerPortalSupport.normalizePlaylistGroupKeys(scoped)
    }.getOrDefault(emptyList())
}

internal fun mergedGroupOrder(savedOrder: List<String>, currentGroups: List<String>): MutableList<String> {
    val current = currentGroups
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
    val currentSet = current.toHashSet()
    val merged = savedOrder
        .map { it.trim() }
        .filter { it.isNotBlank() && (currentSet.isEmpty() || it in currentSet) }
        .distinct()
        .toMutableList()
    current.forEach { group ->
        if (group !in merged) merged.add(group)
    }
    return merged
}

internal fun IptvRepository.decodeFavoriteChannels(prefs: Preferences): List<String> {
    val raw = prefs[favoriteChannelsKey()].orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        gson.fromJson<List<String>>(raw, type)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?: emptyList()
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodeChannelOrder(raw: String): Map<String, List<String>> {
    if (raw.isBlank()) return emptyMap()
    return runCatching {
        val type = TypeToken.getParameterized(
            Map::class.java,
            String::class.java,
            TypeToken.getParameterized(List::class.java, String::class.java).type,
        ).type
        normalizeIptvChannelOrder(gson.fromJson<Map<String, List<String>>>(raw, type))
    }.getOrDefault(emptyMap())
}

internal fun IptvRepository.decodeGroupNames(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return runCatching {
        val type = TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type
        normalizeIptvGroupNames(gson.fromJson<Map<String, String>>(raw, type))
    }.getOrDefault(emptyMap())
}

internal fun IptvRepository.decodeChannelNames(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return runCatching {
        val type = TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type
        normalizeIptvChannelNames(gson.fromJson<Map<String, String?>>(raw, type))
    }.getOrDefault(emptyMap())
}

internal fun IptvRepository.decodeChannelFolders(raw: String): List<IptvChannelFolder> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, IptvChannelFolder::class.java).type
        normalizeIptvChannelFolders(gson.fromJson<List<IptvChannelFolder?>>(raw, type))
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodeTvSessionState(prefs: Preferences): IptvTvSessionState =
    decodeTvSessionState(prefs[tvSessionKey()].orEmpty())

internal fun IptvRepository.decodeTvSessionState(raw: String): IptvTvSessionState {
    if (raw.isBlank()) return IptvTvSessionState()
    return runCatching {
        gson.fromJson(raw, IptvTvSessionState::class.java)?.let { session ->
            session.copy(
                lastChannelId = StalkerPortalSupport.migrateLegacyChannelId(session.lastChannelId),
                lastGroupName = session.lastGroupName.trim(),
                lastFocusedZone = session.lastFocusedZone.trim().ifBlank { "GUIDE" },
                recentChannelIds = runCatching { session.recentChannelIds }
                    .getOrNull()
                    .orEmpty()
                    .map(StalkerPortalSupport::migrateLegacyChannelId)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .takeLast(40)
            )
        } ?: IptvTvSessionState()
    }.getOrDefault(IptvTvSessionState())
}

internal fun IptvRepository.decodeFavoriteGroups(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        gson.fromJson<List<String>>(raw, type)
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?: emptyList()
    }.getOrDefault(emptyList())
}

internal fun IptvRepository.decodeFavoriteChannels(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val type = TypeToken.getParameterized(List::class.java, String::class.java).type
        gson.fromJson<List<String>>(raw, type)
            ?.map(StalkerPortalSupport::migrateLegacyChannelId)
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?: emptyList()
    }.getOrDefault(emptyList())
}
