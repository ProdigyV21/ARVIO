package com.arflix.tv.data.repository

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val MAX_IPTV_CHANNEL_NAME_LENGTH = 80
internal const val MAX_IPTV_CHANNEL_FOLDERS = 100

/**
 * A folder of channels the user made in Live TV. It holds channel ids from any playlist, portal or
 * add-on, in the user's own order; removing a channel or the folder never touches the playlist.
 */
data class IptvChannelFolder(
    val id: String = "",
    val name: String = "",
    val channels: List<String> = emptyList(),
    /** Channels keep the number of their own list, instead of 1, 2, 3 in the folder's order. */
    val listNumbers: Boolean = false,
)

/**
 * The names and folders of the profile on screen, filled while Live TV is open. App-wide because a
 * channel's name is shown in many places; Compose follows a change by itself.
 */
object IptvChannelEdits {
    /** Channel id -> the name the user gave it. */
    var names: Map<String, String> by mutableStateOf(emptyMap())
        private set
    var folders: List<IptvChannelFolder> by mutableStateOf(emptyList())
        private set

    fun show(names: Map<String, String>, folders: List<IptvChannelFolder>) {
        this.names = names
        this.folders = folders
    }
}

private val whitespace = Regex("\\s+")

internal fun cleanChannelEditName(raw: String?): String =
    raw.orEmpty().replace(whitespace, " ").trim().take(MAX_IPTV_CHANNEL_NAME_LENGTH).trim()

/** Drops blank ids and names. Tolerates Gson nulls from other versions. */
internal fun normalizeIptvChannelNames(raw: Map<String, String?>?): Map<String, String> = buildMap {
    raw?.forEach { (rawId, rawName) ->
        @Suppress("USELESS_ELVIS")
        val id = StalkerPortalSupport.migrateLegacyChannelId((rawId ?: "").trim())
        val name = cleanChannelEditName(rawName)
        if (id.isNotEmpty() && name.isNotEmpty()) put(id, name)
    }
}

/** Drops folders without an id or name and repeated channels. Tolerates Gson nulls from other versions. */
@Suppress("USELESS_ELVIS", "UNNECESSARY_SAFE_CALL")
internal fun normalizeIptvChannelFolders(raw: List<IptvChannelFolder?>?): List<IptvChannelFolder> =
    raw.orEmpty().mapNotNull { folder ->
        val id = (folder?.id ?: "").trim()
        val name = cleanChannelEditName(folder?.name)
        if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
        val channels = (folder?.channels ?: emptyList<String?>())
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .map(StalkerPortalSupport::migrateLegacyChannelId)
            .distinct()
        IptvChannelFolder(id, name, channels, folder?.listNumbers == true)
    }.distinctBy { it.id }.take(MAX_IPTV_CHANNEL_FOLDERS)

/** Gives a channel its own name; a blank name brings the playlist's back. */
fun IptvTvArrangement.withChannelName(channelId: String, name: String): IptvTvArrangement {
    val cleaned = cleanChannelEditName(name)
    return copy(channelNames = if (cleaned.isEmpty()) channelNames - channelId else channelNames + (channelId to cleaned))
}

fun IptvTvArrangement.withNewFolder(id: String, name: String, channelId: String?): IptvTvArrangement {
    val cleaned = cleanChannelEditName(name)
    if (cleaned.isEmpty() || channelFolders.size >= MAX_IPTV_CHANNEL_FOLDERS || channelFolders.any { it.id == id }) return this
    return copy(channelFolders = channelFolders + IptvChannelFolder(id, cleaned, listOfNotNull(channelId)))
}

private fun IptvTvArrangement.changeFolder(id: String, change: (IptvChannelFolder) -> IptvChannelFolder) =
    copy(channelFolders = channelFolders.map { if (it.id == id) change(it) else it })

fun IptvTvArrangement.withFolderName(id: String, name: String): IptvTvArrangement {
    val cleaned = cleanChannelEditName(name)
    return if (cleaned.isEmpty()) this else changeFolder(id) { it.copy(name = cleaned) }
}

fun IptvTvArrangement.withFolderListNumbers(id: String, listNumbers: Boolean): IptvTvArrangement =
    changeFolder(id) { it.copy(listNumbers = listNumbers) }

fun IptvTvArrangement.withoutFolder(id: String): IptvTvArrangement =
    copy(channelFolders = channelFolders.filterNot { it.id == id })

/** Puts a channel in a folder, or takes it out. */
fun IptvTvArrangement.withChannelInFolder(id: String, channelId: String, inside: Boolean): IptvTvArrangement =
    changeFolder(id) { folder ->
        val without = folder.channels - channelId
        when {
            !inside -> folder.copy(channels = without)
            channelId in folder.channels -> folder
            else -> folder.copy(channels = without + channelId)
        }
    }

fun IptvTvArrangement.withFolderMoved(id: String, down: Boolean): IptvTvArrangement =
    copy(channelFolders = channelFolders.movedPast(channelFolders.indexOfFirst { it.id == id }, down) { true })

/** [shown]: the ids on screen. Channels the playlist no longer has are stepped over, so one press is one row. */
fun IptvTvArrangement.withChannelMoved(id: String, channelId: String, down: Boolean, shown: Set<String>): IptvTvArrangement =
    changeFolder(id) { it.copy(channels = it.channels.movedPast(it.channels.indexOf(channelId), down) { other -> other in shown }) }

private fun <T> List<T>.movedPast(from: Int, down: Boolean, counts: (T) -> Boolean): List<T> {
    if (from !in indices) return this
    val step = if (down) 1 else -1
    var to = from + step
    while (to in indices && !counts(this[to])) to += step
    if (to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
