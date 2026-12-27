package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.repository.IptvChannelFolder

internal fun quickGuideChannels(
    channels: List<EnrichedChannel>,
    favorites: List<String>,
    recents: Collection<String>,
    hidden: Set<String>,
    restricted: Set<String>,
    collapseVariants: Boolean,
    folders: List<IptvChannelFolder> = emptyList(),
): Map<String, List<EnrichedChannel>> {
    val byId = channels.associateBy { it.id }
    // What the user put in a folder shows there, also when its playlist category is hidden. A locked one stays locked.
    val own = folders.associate { folder ->
        folderCategoryId(folder.id) to folder.channels.mapNotNull(byId::get).filterNot { isRestrictedPlaylistGroup(it, restricted) }
    }
    return mapOf("fav" to favorites, "recent" to recents.toList().asReversed()).mapValues { (category, ids) ->
        val visible = prepareGuideChannels(ids.mapNotNull(byId::get), category, "provider", hidden, restricted)
        if (collapseVariants) collapseChannelVariants(visible, buildVariantGroups(visible)) else visible
    } + own
}
