package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvChannelFolder
import com.arflix.tv.data.repository.IptvConfig
import com.arflix.tv.data.repository.IptvRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The user's own folders are categories like Favorites: a list of channel ids in the user's order,
 * from any source. Their category id is "folder:" plus the folder's id.
 */
private const val FOLDER_PREFIX = "folder:"

internal fun folderCategoryId(folderId: String): String = FOLDER_PREFIX + folderId

/** The folder a category stands for, or null for every other category. */
internal fun folderIdOf(categoryId: String): String? =
    categoryId.takeIf { it.startsWith(FOLDER_PREFIX) }?.removePrefix(FOLDER_PREFIX)

/** Favorites, Recently watched and the user's folders: lists of channels in an order of their own. */
internal fun isChannelListCategory(categoryId: String?): Boolean =
    categoryId == "fav" || categoryId == "recent" || categoryId?.startsWith(FOLDER_PREFIX) == true

internal fun folderCategory(folder: IptvChannelFolder, count: Int = folder.channels.size): LiveCategory =
    LiveCategory(folderCategoryId(folder.id), folder.name, count, CategoryIcon.Folder)

internal fun folderCategoryById(categoryId: String): LiveCategory? {
    val id = folderIdOf(categoryId) ?: return null
    return IptvChannelEdits.folders.firstOrNull { it.id == id }?.let(::folderCategory)
}

/** The menu with the folders under Favorites and Recently watched, and counts of what each list can show now. */
internal fun LiveCategoryTree.withChannelLists(
    rows: Map<String, List<EnrichedChannel>>,
    folders: List<IptvChannelFolder>,
): LiveCategoryTree {
    val counted = top.map { category -> rows[category.id]?.let { category.copy(count = it.size) } ?: category }
    if (folders.isEmpty()) return copy(top = counted)
    val at = counted.indexOfLast { isChannelListCategory(it.id) } + 1
    val own = folders.map { folder -> folderCategory(folder, rows[folderCategoryId(folder.id)]?.size ?: folder.channels.size) }
    return copy(top = counted.take(at) + own + counted.drop(at))
}

/** The category menu as shown: with Sports and the user's folders. */
@Composable
internal fun rememberLiveMenuTree(
    tree: LiveCategoryTree,
    rows: Map<String, List<EnrichedChannel>>,
    sportsHasOwnEntry: Boolean,
): LiveCategoryTree {
    val folders = IptvChannelEdits.folders
    return remember(tree, rows, folders) {
        tree.withSportsDestination(ownEntry = sportsHasOwnEntry).withChannelLists(rows, folders)
    }
}

/** The channels of Favorites, Recently watched and every folder, by category id. */
@Composable
internal fun rememberQuickGuideRows(
    repository: IptvRepository,
    profileId: String?,
    providerId: String,
    config: IptvConfig,
    channels: List<EnrichedChannel>,
    pagedTotal: Int,
    loadedAt: Any?,
    favorites: List<String>,
    recents: Collection<String>,
    hidden: Set<String>,
    restricted: Set<String>,
): Map<String, List<EnrichedChannel>> {
    LaunchedEffect(repository) { repository.showChannelEdits() }
    val folders = IptvChannelEdits.folders
    var rows by remember(profileId, providerId, hidden, restricted) {
        mutableStateOf(mapOf("fav" to emptyList<EnrichedChannel>(), "recent" to emptyList<EnrichedChannel>()))
    }
    LaunchedEffect(profileId, channels, favorites, recents, hidden, restricted, providerId, config, pagedTotal, loadedAt, folders) {
        val candidates = if (pagedTotal > 10_000) withContext(Dispatchers.IO) {
            repository.pagedChannelsByIds((favorites + recents + folders.flatMap { it.channels }).distinct())
                .mapIndexed { index, channel ->
                    channel.enrichForFastStartup(channel.providerChannelNumber?.trim()?.toIntOrNull() ?: (index + 1))
                }
        } else channels
        rows = withContext(Dispatchers.Default) {
            quickGuideChannels(candidates.filter(providerMatcher(providerId, config)),
                favorites, recents, hidden, restricted, pagedTotal <= 8_000, folders)
        }
    }
    return rows
}

/** The channel with the number it has in the open folder, as in the list; elsewhere unchanged. For display only. */
internal fun EnrichedChannel.numberedAsIn(categoryId: String, shown: List<EnrichedChannel>): EnrichedChannel {
    if (folderIdOf(categoryId) == null) return this
    val row = shown.firstOrNull { it.id == id } ?: return this
    return if (row.number == number) this else copy(number = row.number)
}

/** The channels a typed number can still mean: those of the open folder first, else any channel. */
internal fun channelsForTypedNumber(
    typed: String,
    categoryId: String,
    shown: List<EnrichedChannel>,
    all: List<EnrichedChannel>,
): List<EnrichedChannel> {
    if (typed.isBlank()) return emptyList()
    fun List<EnrichedChannel>.matching() = filter { it.number.toString().startsWith(typed) }
    return (if (folderIdOf(categoryId) != null) shown.matching() else emptyList()).ifEmpty { all.matching() }
}

/** The channel to tune to: at once when no longer number is possible, else the exact one after the wait ([done]). */
internal fun channelForTypedNumber(typed: String, matches: List<EnrichedChannel>, done: Boolean): EnrichedChannel? {
    val exact = matches.firstOrNull { it.number.toString() == typed }
    val only = matches.singleOrNull()
    return if (done) exact ?: only else exact?.takeIf { it === only }
}

/** What the channel menu and the category menu can open: one of these at a time. */
internal sealed interface ChannelEditDialog {
    data class RenameChannel(val channel: IptvChannel) : ChannelEditDialog
    data class PickFolders(val channel: IptvChannel) : ChannelEditDialog
    data class NewFolder(val channel: IptvChannel) : ChannelEditDialog
    data class ManageFolder(val folderId: String) : ChannelEditDialog
    data class RenameFolder(val folderId: String) : ChannelEditDialog

    companion object {
        var open: ChannelEditDialog? by mutableStateOf(null)
    }
}
