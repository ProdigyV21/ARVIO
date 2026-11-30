package com.arflix.tv.data.telegram

import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import org.json.JSONArray
import org.json.JSONObject

/** A Telegram chat the user picked in Settings → Telegram to get its own card on Home. */
data class TelegramHomeGroup(
    val id: Long,
    val title: String
)

/** A chat offered in the Home-groups picker: groups, channels and the user's Saved Messages. */
data class TelegramPickableChat(
    val id: Long,
    val title: String,
    val kind: Kind
) {
    enum class Kind { SAVED_MESSAGES, CHANNEL, GROUP }
}

/** One video of a chat, for browsing a group's own videos (no TMDB title behind them). */
data class TelegramGroupVideo(
    val messageId: Long,
    val chatId: Long,
    /** Caption's first line, else the file name, else empty (the screen words a fallback). */
    val title: String,
    val fileName: String,
    val fileId: Int,
    val fileSize: Long,
    val durationSeconds: Int,
    /** Unix seconds. */
    val date: Int,
    val mimeType: String,
    val thumbnailFileId: Int?,
    /** Tiny inline JPEG Telegram sends with the message, shown until the real thumbnail is in. */
    val minithumbnail: ByteArray?
) {
    override fun equals(other: Any?): Boolean =
        other is TelegramGroupVideo && other.chatId == chatId && other.messageId == messageId

    override fun hashCode(): Int = (chatId * 31 + messageId).hashCode()
}

/** One page of one search filter: [nextFromMessageId] 0 means that filter has nothing older. */
data class TelegramChatVideoPage(
    val videos: List<TelegramGroupVideo>,
    val nextFromMessageId: Long,
    val answered: Boolean
)

const val TELEGRAM_GROUPS_ROW_ID = "telegram_groups"
private const val TELEGRAM_GROUP_STATUS_PREFIX = "telegram_group:"

/**
 * Home cards need a positive id to count as openable, but these are not TMDB titles: keep them
 * far above any TMDB id so no TMDB-keyed cache (logos, ratings) ever matches one.
 */
private const val TELEGRAM_CARD_ID_BASE = 1_900_000_000

fun isTelegramGroupStatus(status: String?): Boolean =
    status?.startsWith(TELEGRAM_GROUP_STATUS_PREFIX) == true

fun telegramGroupChatId(item: MediaItem): Long? =
    item.status?.takeIf { it.startsWith(TELEGRAM_GROUP_STATUS_PREFIX) }
        ?.removePrefix(TELEGRAM_GROUP_STATUS_PREFIX)
        ?.toLongOrNull()

fun TelegramHomeGroup.toHomeCard(photoPath: String?): MediaItem {
    val image = photoPath?.let { "file://$it" }.orEmpty()
    return MediaItem(
        id = TELEGRAM_CARD_ID_BASE + Math.floorMod(id, 200_000_000L).toInt(),
        title = title,
        subtitle = "Telegram",
        mediaType = MediaType.MOVIE,
        image = image,
        backdrop = image.ifBlank { null },
        status = TELEGRAM_GROUP_STATUS_PREFIX + id
    )
}

fun telegramGroupsRow(groups: List<TelegramHomeGroup>, photos: Map<Long, String>): Category? {
    if (groups.isEmpty()) return null
    return Category(
        id = TELEGRAM_GROUPS_ROW_ID,
        title = "Telegram",
        items = groups.map { it.toHomeCard(photos[it.id]) }
    )
}

/** A presentation row like Watchlist: placed after the personal rows at the top of Home. */
fun withTelegramGroupsRow(categories: List<Category>, row: Category?): List<Category> {
    val base = categories.filterNot { it.id == TELEGRAM_GROUPS_ROW_ID }
    if (row == null || row.items.isEmpty()) return base
    val personalRows = setOf("continue_watching", "home_watchlist", "home_coming_up")
    val insertion = base.indexOfLast { it.id in personalRows } + 1
    return base.toMutableList().apply { add(insertion, row) }
}

internal fun encodeTelegramHomeGroups(groups: List<TelegramHomeGroup>): String =
    JSONArray().apply {
        groups.forEach { put(JSONObject().put("id", it.id).put("title", it.title)) }
    }.toString()

internal fun decodeTelegramHomeGroups(raw: String?): List<TelegramHomeGroup> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optLong("id", 0L).takeIf { it != 0L } ?: return@mapNotNull null
            TelegramHomeGroup(id, obj.optString("title"))
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())
}
