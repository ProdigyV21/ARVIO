package com.arflix.tv.data.repository

/**
 * How a profile arranged its Live TV: hidden, renamed, ordered and favourite categories and
 * channels, and its guide corrections. Categories are `playlistId|group` keys, except favourites,
 * which are saved by group name. [lockedGroups] is only there to read; it needs the parent's PIN.
 */
data class IptvTvArrangement(
    val hiddenGroups: List<String> = emptyList(),
    val lockedGroups: List<String> = emptyList(),
    val favoriteGroups: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList(),
    val groupNames: Map<String, String> = emptyMap(),
    val channelOrder: Map<String, List<String>> = emptyMap(),
    val favoriteChannels: List<String> = emptyList(),
    val guideSources: Map<String, String> = emptyMap(),
    val guideOffsets: Map<String, Int> = emptyMap(),
    /** Channel id -> the user's own name for it. */
    val channelNames: Map<String, String> = emptyMap(),
    val channelFolders: List<IptvChannelFolder> = emptyList(),
)
