package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.IptvGuideFixes
import com.arflix.tv.data.repository.IptvTvArrangement
import com.arflix.tv.data.repository.normalizeGuideOffsets
import com.arflix.tv.data.repository.normalizeIptvGroupNames
import com.arflix.tv.data.repository.replacePlaylistGroupOrder

/** One change the assistant proposes. [targets] and [source] are the references sent to the server. */
data class AssistantChange(
    val type: String,
    val targets: List<String>,
    val name: String = "",
    val position: Int = 0,
    val minutes: Int = 0,
    val source: String = "",
) {
    val isCatalogChange: Boolean get() = type.startsWith("catalog_")
    val isSettingChange: Boolean get() = type == SETTING_SET
    /** Not a change to confirm: a button that opens the setting. */
    val opensSetting: Boolean get() = type == SETTING_OPEN

    private companion object {
        const val SETTING_SET = "setting_set"
        const val SETTING_OPEN = "setting_open"
    }
}

/** Live TV as the assistant was told about it: what each reference (g3, h12, p1) stands for. */
data class AssistantTvContext(
    val playlists: List<Playlist> = emptyList(),
    val groups: List<Group> = emptyList(),
    val channels: List<Channel>? = null,
) {
    data class Playlist(val ref: String, val id: String, val name: String)
    data class Group(val ref: String, val playlistId: String, val name: String, val label: String, val count: Int) {
        val key: String get() = PlaylistGroupKey.build(playlistId, name)
    }
    data class Channel(val ref: String, val id: String, val name: String, val groupKey: String, val hasGuide: Boolean)

    private val groupsByRef by lazy { groups.associateBy { it.ref } }
    private val channelsByRef by lazy { channels.orEmpty().associateBy { it.ref } }
    fun group(ref: String) = groupsByRef[ref]
    fun channel(ref: String) = channelsByRef[ref]
    fun playlist(ref: String) = playlists.firstOrNull { it.ref == ref }
}

/** [before] with the assistant's Live TV changes made, in order. Unknown references do nothing. */
internal fun applyAssistantTvChanges(
    before: IptvTvArrangement,
    changes: List<AssistantChange>,
    context: AssistantTvContext,
): IptvTvArrangement = changes.fold(before) { state, change ->
    val groups = change.targets.mapNotNull(context::group)
    val channels = change.targets.mapNotNull(context::channel)
    val keys = groups.map { it.key }
    val ids = channels.map { it.id }
    when (change.type) {
        "group_hide" -> state.copy(hiddenGroups = (state.hiddenGroups + keys).distinct())
        "group_show" -> state.copy(hiddenGroups = state.hiddenGroups - keys.toSet())
        "group_show_only" -> {
            val playlists = groups.map { it.playlistId }.toSet()
            val others = context.groups.filter { it.playlistId in playlists && it.key !in keys }.map { it.key }
            if (groups.isEmpty()) state else state.copy(hiddenGroups = (state.hiddenGroups + others).distinct() - keys.toSet())
        }
        "group_rename" -> groups.firstOrNull()?.let {
            state.copy(groupNames = normalizeIptvGroupNames(state.groupNames + (it.key to change.name)))
        } ?: state
        "group_order" -> groups.groupBy { it.playlistId }.entries.fold(state) { next, (playlistId, first) ->
            // context.groups is already in the order the member sees.
            val order = (first.map { it.key } + context.groups.filter { it.playlistId == playlistId }.map { it.key }).distinct()
            next.copy(groupOrder = replacePlaylistGroupOrder(next.groupOrder, order, playlistId))
        }
        "group_favorite" -> state.copy(favoriteGroups = (groups.map { it.name } + state.favoriteGroups).distinct())
        "group_unfavorite" -> state.copy(favoriteGroups = state.favoriteGroups - (keys + groups.map { it.name }).toSet())
        "channel_favorite" -> state.copy(favoriteChannels = (ids + state.favoriteChannels).distinct())
        "channel_unfavorite" -> state.copy(favoriteChannels = state.favoriteChannels - ids.toSet())
        "channel_order" -> state.copy(channelOrder = state.channelOrder + channels.groupBy { it.groupKey }.mapValues { (key, first) ->
            (first.map { it.id } + state.channelOrder[key].orEmpty()).distinct()
        })
        "guide_use" -> {
            val source = context.channel(change.source)?.id
            val target = ids.firstOrNull()
            if (source == null || target == null || source == target) state else state.copy(guideSources = state.guideSources + (target to source))
        }
        "guide_none" -> state.copy(guideSources = state.guideSources + ids.associateWith { IptvGuideFixes.GUIDE_SOURCE_NONE })
        "guide_reset" -> state.copy(guideSources = state.guideSources - ids.toSet())
        "guide_offset" -> change.targets.mapNotNull(context::playlist).fold(state) { next, playlist ->
            next.copy(guideOffsets = (next.guideOffsets - playlist.id) + normalizeGuideOffsets(mapOf(playlist.id to change.minutes)))
        }
        else -> state
    }
}
