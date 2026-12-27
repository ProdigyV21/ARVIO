package com.arflix.tv.data.repository

import kotlin.jvm.Transient

internal const val IPTV_GROUP_ORDER_SCHEMA = 3
internal const val MAX_IPTV_PLAYLISTS = 10
/** Longest category display name kept (matches ARVIO Web). */
internal const val MAX_IPTV_GROUP_NAME_LENGTH = 60

internal fun normalizeIptvSortOrder(value: String?): String = when (value?.trim()?.lowercase()) {
    "number" -> "number"
    "name" -> "name"
    else -> "provider"
}

data class IptvConfig(
    val m3uUrl: String = "",
    val epgUrl: String = "",
    val playlists: List<IptvPlaylistEntry> = emptyList(),
    val stalkerPortals: List<StalkerPortalEntry> = emptyList(),
    val sortOrder: String = "provider",
    /** Add-ons with 24/7 channels in Live TV. Filled by the Live TV screen only, never saved. */
    @Transient val addonSources: List<AddonLiveSource> = emptyList()
)

data class IptvPlaylistEntry(
    val id: String,
    val name: String,
    val m3uUrl: String,
    val epgUrl: String = "",
    val enabled: Boolean = true,
    val epgUrls: List<String> = emptyList(),
    // NEW FIELDS: Selective Import
    val importLiveTv: Boolean? = true,
    val importVod: Boolean? = true,
    val importSeries: Boolean? = true,
    val epgEnabled: Boolean? = true,
    val catchupEnabled: Boolean? = true,
    /**
     * Other server addresses for the same service, tried in order when [m3uUrl] fails to
     * load or play ([IptvSourceFailover]). Never saved over [m3uUrl]. Nullable because
     * entries saved before this field existed come back from Gson as null.
     */
    val backupUrls: List<String>? = null
)

/**
 * A single Stalker/Ministra portal configuration. Mirrors [IptvPlaylistEntry]
 * so Stalker portals can be managed (add/edit/remove/reorder/toggle) like M3U
 * playlists. Channel ids are prefixed `stalker:<id>:<origId>` so the existing
 * `startsWith("stalker:")` checks keep matching.
 */
data class StalkerPortalEntry(
    val id: String,
    val name: String,
    val portalUrl: String,
    val macAddress: String,
    val enabled: Boolean = true,
    // Nullable on purpose, exactly as in [IptvPlaylistEntry]: portals are stored
    // as Gson JSON, and this class has parameters without defaults, so Kotlin
    // generates no no-arg constructor and Gson skips the default values. A
    // non-null `Boolean = true` would therefore come back as `false` for every
    // portal saved before these fields existed - silently switching off live TV
    // and VOD for existing users. Always read them as `importLiveTv ?: true`.
    val importLiveTv: Boolean? = true,
    val importVod: Boolean? = true,
    val importSeries: Boolean? = true,
    /**
     * Other addresses of the same portal, tried in order when [portalUrl] does not answer or play
     * ([StalkerBackups]). A line may end with its own MAC address. Null for the same reason as above.
     */
    val backupUrls: List<String>? = null
)

data class IptvLoadProgress(
    val message: String,
    val percent: Int? = null
)

data class IptvCloudProfileState(
    val m3uUrl: String = "",
    val epgUrl: String = "",
    val stalkerPortals: List<StalkerPortalEntry> = emptyList(),
    // Retained for importing cloud snapshots written before multi-portal support.
    val stalkerPortalUrl: String = "",
    val stalkerMacAddress: String = "",
    val favoriteGroups: List<String> = emptyList(),
    val favoriteChannels: List<String> = emptyList(),
    val hiddenGroups: List<String> = emptyList(),
    val lockedGroups: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList(),
    val groupOrderSchema: Int = 0,
    val sortOrder: String = "provider",
    val playlists: List<IptvPlaylistEntry> = emptyList(),
    val tvSession: IptvTvSessionState = IptvTvSessionState(),
    /**
     * Manual channel order inside a category, set from ARVIO Web Settings:
     * `"<playlistId>|<group>"` -> channel ids, listed channels first. Channels
     * that are not listed keep the configured sort order after them.
     */
    val channelOrder: Map<String, List<String>> = emptyMap(),
    /**
     * Category display names set in ARVIO Web Settings: `"<playlistId>|<group>"`
     * -> name. Keys use the playlist's own group name, like [hiddenGroups] and
     * [channelOrder]; only the label shown in Live TV changes.
     */
    val groupNames: Map<String, String> = emptyMap(),
    /** Channel id -> channel whose guide it shows, or "none" ([IptvGuideFixes.sources]). */
    val guideSources: Map<String, String> = emptyMap(),
    /**
     * Playlist/portal id -> minutes added to its guide times ([IptvGuideFixes.offsetMinutes]).
     * Doubles on purpose: JSON numbers from any device parse, and Gson never fails the
     * whole profile on a fractional value.
     */
    val guideOffsets: Map<String, Double> = emptyMap(),
    /** Channel id -> the user's own name for it. The playlist's name, guide and stream stay as they are. */
    val channelNames: Map<String, String> = emptyMap(),
    /** The user's own folders in Live TV, in order. */
    val channelFolders: List<IptvChannelFolder> = emptyList(),
    /** Open the app straight into the last watched channel, full screen. */
    val startLastChannel: Boolean = false
)

/**
 * Drops keys without a playlist part, blank names and names equal to the
 * playlist's own; collapses whitespace. Tolerates Gson nulls from older payloads.
 */
internal fun normalizeIptvGroupNames(raw: Map<String, String>?): Map<String, String> {
    if (raw.isNullOrEmpty()) return emptyMap()
    return buildMap {
        raw.forEach { (key, value) ->
            @Suppress("SENSELESS_COMPARISON", "UNNECESSARY_SAFE_CALL")
            val trimmedKey = key?.trim().orEmpty()
            if ('|' !in trimmedKey) return@forEach
            @Suppress("UNNECESSARY_SAFE_CALL")
            val name = value?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_IPTV_GROUP_NAME_LENGTH).orEmpty()
            if (name.isNotEmpty() && name != trimmedKey.substringAfter('|')) put(trimmedKey, name)
        }
    }
}

/** Drops blank keys/ids and keys without a playlist part; tolerates Gson nulls from older payloads. */
internal fun normalizeIptvChannelOrder(raw: Map<String, List<String>>?): Map<String, List<String>> {
    if (raw.isNullOrEmpty()) return emptyMap()
    return buildMap {
        raw.forEach { (key, ids) ->
            @Suppress("SENSELESS_COMPARISON", "UNNECESSARY_SAFE_CALL")
            val trimmedKey = key?.trim().orEmpty()
            if ('|' !in trimmedKey) return@forEach
            @Suppress("UNNECESSARY_SAFE_CALL")
            val cleaned = ids?.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }?.distinct().orEmpty()
            if (cleaned.isNotEmpty()) put(trimmedKey, cleaned)
        }
    }
}

data class IptvTvSessionState(
    val lastChannelId: String = "",
    val lastGroupName: String = "",
    val lastFocusedZone: String = "GUIDE",
    val lastOpenedAt: Long = 0L,
    val recentChannelIds: List<String> = emptyList()
)

private object IptvRepositoryRegexes {
    val DURATION_PLACEHOLDER_REGEX = Regex("""\$\{duration:(\d+)\}|\{duration:(\d+)\}""")
    val IPTV_URL_REDACT_SECRETS_REGEX = Regex("""(?i)([?&](?:username|user|uname|password|pass|pwd)=)[^&]+""")
    val IPTV_URL_REDACT_PATH_REGEX = Regex("""(?i)(/(?:live|movie|series|timeshift)/)([^/]+)/([^/]+)(/)""")
    val RESOLUTION_TAG_REGEX = Regex("""\b(4K|UHD|FHD|HD|SD|2160P?|1080P?|720P?|576P?|480P?)\b""", RegexOption.IGNORE_CASE)
    val BRACKET_PAREN_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
}
