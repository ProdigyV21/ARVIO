package com.arflix.tv.data.telegram

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncInvalidationBus
import com.arflix.tv.data.repository.CloudSyncScope
import com.arflix.tv.util.appString
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.telegramDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.drinkless.tdlib.TdApi
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class TelegramChat(
    val id: Long,
    val title: String,
    val type: String,
    val memberCount: Int,
    val isChannel: Boolean
)

data class TelegramVideoMessage(
    val messageId: Long,
    val chatId: Long,
    val fileName: String,
    val fileId: Int,
    val fileSize: Long,
    val duration: Int,
    val mimeType: String,
    val caption: String
)

@Singleton
class TelegramRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: TelegramClient,
    private val proxy: TelegramStreamingProxy,
    private val invalidationBus: CloudSyncInvalidationBus
) {
    companion object {
        private const val TAG = "TelegramRepository"
        private const val SEARCH_REQUEST_TIMEOUT_MS = 20_000L
        private val KEY_EXCLUDED_CHATS = stringPreferencesKey("excluded_chat_ids")
        private val KEY_HOME_GROUPS = stringPreferencesKey("home_groups")
        private val VIDEO_EXTENSIONS = listOf(".mp4", ".mkv", ".mov", ".avi", ".webm", ".m4v", ".ts")
        /**
         * In the main settings store, not [telegramDataStore]: it is cloud-synced across devices
         * (CloudSyncRepository "telegramSearchOnClickOnly"), and cloud sync only reads that store.
         */
        val KEY_SEARCH_ON_CLICK_ONLY = booleanPreferencesKey("telegram_search_on_click_only")

        fun sessionMarker(context: Context) = File(context.filesDir, "tdlib_session_ok")

        fun wipeTdlibFiles(context: Context) {
            sessionMarker(context).delete()
            File(context.filesDir, "tdlib").deleteRecursively()
            File(context.filesDir, "tdlib_files").deleteRecursively()
            Log.d(TAG, "TDLib database wiped")
        }
    }

    val authState = client.authState

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // The streaming proxy starts lazily on first playback (see TelegramStreamingProxy.getUrl).
        // Disk cleanup runs off the injecting thread: Hilt may build this on the main thread.
        startupScope.launch {
            val hasValidSession = sessionMarker(context).exists()
            if (!hasValidSession) {
                // Wipe any partial database left by a previous crashed session
                // so TDLib doesn't try to open a corrupted database on next Connect.
                File(context.filesDir, "tdlib").deleteRecursively()
                File(context.filesDir, "tdlib_files").deleteRecursively()
            } else {
                // Purge leftover video stream files from previous session on launch
                clearCache()
                client.initialize()
                // Warm the proxy in the background for signed-in users so the first play is instant.
                runCatching { proxy.start() }.onFailure { Log.w(TAG, "Proxy warm-up failed: ${it.message}") }
            }
        }
    }

    fun isAuthenticated(): Boolean = client.authState.value is TelegramAuthState.Ready

    /** Signed in, or still opening a saved session right after the app started. */
    fun isAuthenticatedOrConnecting(): Boolean =
        isAuthenticated() || client.authState.value is TelegramAuthState.Initializing

    fun startAuth() = client.initialize()
    fun requestQrCode() = client.requestQrCode()
    fun submitPhone(phone: String) = client.submitPhone(phone)
    fun submitCode(code: String) = client.submitCode(code)
    fun submitPassword(password: String) = client.submitPassword(password)

    fun disconnect() {
        client.reset()
        wipeTdlibFiles(context)
        // Chat ids belong to the account: another account's groups would show as dead cards.
        CoroutineScope(Dispatchers.IO).launch {
            context.telegramDataStore.edit { prefs -> prefs.remove(KEY_HOME_GROUPS) }
        }
    }

    // ── Home groups: chats the user picked to browse from a Home row ──────────────────────

    /** Device-local, like the excluded chats: chat ids only mean something to this account. */
    val homeGroups: Flow<List<TelegramHomeGroup>> =
        context.telegramDataStore.data.map { prefs -> decodeTelegramHomeGroups(prefs[KEY_HOME_GROUPS]) }

    suspend fun setHomeGroupSelected(chat: TelegramPickableChat, selected: Boolean) {
        context.telegramDataStore.edit { prefs ->
            val current = decodeTelegramHomeGroups(prefs[KEY_HOME_GROUPS])
            val updated = if (selected) {
                if (current.any { it.id == chat.id }) current else current + TelegramHomeGroup(chat.id, chat.title)
            } else {
                current.filterNot { it.id == chat.id }
            }
            prefs[KEY_HOME_GROUPS] = encodeTelegramHomeGroups(updated)
        }
    }

    private fun ownUserId(): Long = (client.authState.value as? TelegramAuthState.Ready)?.userId ?: 0L

    /** Groups and channels the account is in, with Saved Messages first. */
    suspend fun getPickableChats(): List<TelegramPickableChat> {
        val out = mutableListOf<TelegramPickableChat>()
        val userId = ownUserId()
        if (userId != 0L) {
            val saved = runCatching {
                client.sendRequest(TdApi.CreatePrivateChat(userId, false)) as? TdApi.Chat
            }.getOrNull()
            if (saved != null) {
                out.add(TelegramPickableChat(saved.id, context.appString(com.arflix.tv.R.string.telegram_saved_messages), TelegramPickableChat.Kind.SAVED_MESSAGES))
            }
        }
        val chats = runCatching { getChats() }.getOrElse {
            Log.w(TAG, "getPickableChats: loading chats failed: ${it.message}")
            emptyList()
        }
        chats.forEach { chat ->
            out.add(
                TelegramPickableChat(
                    id = chat.id,
                    title = chat.title,
                    kind = if (chat.isChannel) TelegramPickableChat.Kind.CHANNEL else TelegramPickableChat.Kind.GROUP
                )
            )
        }
        return out.distinctBy { it.id }
    }

    /**
     * TDLib keeps no chat database here (useMessageDatabase = false), so after a restart a chat is
     * unknown until the chat list is loaded again; GetChat fails with "Chat not found" until then.
     */
    private suspend fun getChatLoadingIfNeeded(chatId: Long): TdApi.Chat? {
        runCatching { client.sendRequest(TdApi.GetChat(chatId)) as? TdApi.Chat }.getOrNull()?.let { return it }
        if (chatId == ownUserId()) {
            runCatching { client.sendRequest(TdApi.CreatePrivateChat(chatId, false)) as? TdApi.Chat }
                .getOrNull()?.let { return it }
        }
        runCatching { client.sendRequest(TdApi.GetChats().also { it.limit = 200 }) }
        runCatching {
            client.sendRequest(TdApi.GetChats().also { it.chatList = TdApi.ChatListArchive(); it.limit = 100 })
        }
        return runCatching { client.sendRequest(TdApi.GetChat(chatId)) as? TdApi.Chat }.getOrNull()
    }

    /** Local path of the chat's picture, downloading it first; null when the chat has none. */
    suspend fun getChatPhotoPath(chatId: Long): String? {
        val chat = getChatLoadingIfNeeded(chatId) ?: return null
        val file = chat.photo?.big ?: chat.photo?.small ?: return null
        return downloadSmallFile(file)
    }

    /** Local path of a small file (thumbnail, chat photo), downloaded in one go. */
    suspend fun downloadSmallFile(fileId: Int): String? {
        val file = runCatching {
            client.sendRequest(TdApi.DownloadFile(fileId, 1, 0, 0, true), timeoutMs = 20_000L) as? TdApi.File
        }.getOrNull() ?: return null
        return file.local?.takeIf { it.isDownloadingCompleted && it.path.isNotBlank() }?.path
    }

    private suspend fun downloadSmallFile(file: TdApi.File): String? {
        file.local?.takeIf { it.isDownloadingCompleted && it.path.isNotBlank() }?.let { return it.path }
        return downloadSmallFile(file.id)
    }

    /**
     * One page of a chat's videos for one filter: [video] = sent as video, otherwise sent as a
     * file (only video files kept). Searching one chat is not the rate-limited global search.
     */
    suspend fun getChatVideoPage(
        chatId: Long,
        video: Boolean,
        fromMessageId: Long,
        limit: Int = 50
    ): TelegramChatVideoPage {
        if (fromMessageId == 0L) getChatLoadingIfNeeded(chatId)
        val result = try {
            client.sendRequest(TdApi.SearchChatMessages().also { req ->
                req.chatId = chatId
                req.query = ""
                req.fromMessageId = fromMessageId
                req.offset = 0
                req.limit = limit
                req.filter = if (video) TdApi.SearchMessagesFilterVideo() else TdApi.SearchMessagesFilterDocument()
            }, timeoutMs = SEARCH_REQUEST_TIMEOUT_MS)
        } catch (e: TelegramApiException) {
            Log.w(TAG, "getChatVideoPage chat=$chatId video=$video failed: ${e.message}")
            null
        }
        val found = result as? TdApi.FoundChatMessages
            ?: return TelegramChatVideoPage(emptyList(), nextFromMessageId = fromMessageId, answered = false)
        val videos = found.messages.mapNotNull { it.toGroupVideo() }
        return TelegramChatVideoPage(videos, nextFromMessageId = found.nextFromMessageId, answered = true)
    }

    private fun TdApi.Message.toGroupVideo(): TelegramGroupVideo? {
        val (file, name, mime, duration, thumb, mini, caption) = when (val c = content) {
            is TdApi.MessageVideo -> VideoParts(
                c.video.video, c.video.fileName, c.video.mimeType, c.video.duration,
                c.video.thumbnail?.file?.id, c.video.minithumbnail?.data, c.caption?.text
            )
            is TdApi.MessageDocument -> {
                val mime = c.document.mimeType.orEmpty()
                val name = c.document.fileName.orEmpty()
                if (!mime.startsWith("video/") && mime != "application/x-matroska" &&
                    !VIDEO_EXTENSIONS.any { name.endsWith(it, ignoreCase = true) }
                ) return null
                VideoParts(
                    c.document.document, name, mime, 0,
                    c.document.thumbnail?.file?.id, c.document.minithumbnail?.data, c.caption?.text
                )
            }
            else -> return null
        }
        return TelegramGroupVideo(
            messageId = id,
            chatId = chatId,
            title = caption?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }?.take(120)
                ?: name.substringBeforeLast('.').ifBlank { "" },
            fileName = name,
            fileId = file.id,
            fileSize = file.size.takeIf { it > 0 } ?: file.expectedSize,
            durationSeconds = duration,
            date = date,
            mimeType = mime,
            thumbnailFileId = thumb,
            minithumbnail = mini
        )
    }

    private data class VideoParts(
        val file: TdApi.File,
        val name: String,
        val mime: String,
        val duration: Int,
        val thumb: Int?,
        val mini: ByteArray?,
        val caption: String?
    )

    fun getCacheSize(): Long {
        val dir = File(context.filesDir, "tdlib_files")
        return if (dir.exists()) dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else 0L
    }

    fun clearCache() {
        File(context.filesDir, "tdlib_files").listFiles()?.forEach { it.deleteRecursively() }
    }

    suspend fun getChats(limit: Int = 200): List<TelegramChat> {
        val result = client.sendRequest(TdApi.GetChats().also { it.limit = limit })
        val chats = (result as? TdApi.Chats) ?: return emptyList()
        val out = mutableListOf<TelegramChat>()

        for (chatId in chats.chatIds) {
            val chat = client.sendRequest(TdApi.GetChat(chatId)) as? TdApi.Chat ?: continue
            when (val type = chat.type) {
                is TdApi.ChatTypePrivate, is TdApi.ChatTypeSecret -> continue
                is TdApi.ChatTypeSupergroup -> out.add(
                    TelegramChat(
                        id = chatId,
                        title = chat.title,
                        type = "chatTypeSupergroup",
                        memberCount = 0,
                        isChannel = type.isChannel
                    )
                )
                is TdApi.ChatTypeBasicGroup -> out.add(
                    TelegramChat(
                        id = chatId,
                        title = chat.title,
                        type = "chatTypeBasicGroup",
                        memberCount = 0,
                        isChannel = false
                    )
                )
            }
        }

        Log.d(TAG, "Loaded ${out.size} chats")
        return out
    }

    /** Search a single chat for video files matching the query. */
    suspend fun searchVideoMessagesInChat(
        chatId: Long,
        query: String,
        limit: Int = 20
    ): List<TelegramVideoMessage> {
        val filters = listOf(
            TdApi.SearchMessagesFilterDocument(),
            TdApi.SearchMessagesFilterVideo()
        )
        val seen = mutableSetOf<Pair<String, Long>>()
        val results = mutableListOf<TelegramVideoMessage>()

        for (filter in filters) {
            val result = client.sendRequest(TdApi.SearchChatMessages().also { req ->
                req.chatId = chatId
                req.query = query
                req.fromMessageId = 0
                req.offset = 0
                req.limit = limit
                req.filter = filter
            })
            val found = (result as? TdApi.FoundChatMessages) ?: continue

            for (msg in found.messages) {
                when (val content = msg.content) {
                    is TdApi.MessageDocument -> {
                        val mime = content.document.mimeType
                        if (!mime.startsWith("video/") && mime != "application/x-matroska") continue
                        val key = content.document.fileName to content.document.document.size
                        if (seen.add(key)) results.add(TelegramVideoMessage(
                            messageId = msg.id, chatId = msg.chatId,
                            fileName = content.document.fileName, fileId = content.document.document.id,
                            fileSize = content.document.document.size, duration = 0,
                            mimeType = mime, caption = content.caption.text
                        ))
                    }
                    is TdApi.MessageVideo -> {
                        val key = content.video.fileName to content.video.video.size
                        if (seen.add(key)) results.add(TelegramVideoMessage(
                            messageId = msg.id, chatId = msg.chatId,
                            fileName = content.video.fileName, fileId = content.video.video.id,
                            fileSize = content.video.video.size, duration = content.video.duration,
                            mimeType = content.video.mimeType, caption = content.caption.text
                        ))
                    }
                    else -> continue
                }
            }
        }
        return results
    }

    /**
     * One page of a global search across all chats (equivalent to Telethon's iter_messages(None, ...)),
     * keeping the video files. [TelegramPhraseSearch] decides how many pages and which filters a
     * phrasing needs; see there for why global search is kept to as few requests as possible.
     */
    suspend fun searchPage(
        query: String,
        filter: TelegramSearchFilter,
        limit: Int
    ): TelegramSearchPage {
        // Global search answers in 1–9s (Special Ops S1E1, Sept 2026: "פרק 1" 7.9s,
        // "lioness s01e01" 8.9s); the default 10s cut those off on a slower second try.
        val result = client.sendRequest(TdApi.SearchMessages().also { req ->
            req.chatList = null  // null = search all chats (like Telethon's iter_messages(None))
            req.query = query
            req.offset = ""
            req.limit = limit
            req.filter = when (filter) {
                TelegramSearchFilter.ALL -> null
                TelegramSearchFilter.VIDEO -> TdApi.SearchMessagesFilterVideo()
                TelegramSearchFilter.DOCUMENT -> TdApi.SearchMessagesFilterDocument()
            }
        }, timeoutMs = SEARCH_REQUEST_TIMEOUT_MS)
        // No answer (timeout, or TDLib aborted it) is not an empty result — the caller must not
        // treat the lookup as complete.
        val found = result as? TdApi.FoundMessages
            ?: return TelegramSearchPage(emptyList(), answered = false, hasMore = false)

        val videos = found.messages.mapNotNull { msg ->
            when (val content = msg.content) {
                is TdApi.MessageDocument -> {
                    val mime = content.document.mimeType
                    if (!mime.startsWith("video/") && mime != "application/x-matroska") return@mapNotNull null
                    TelegramVideoMessage(
                        messageId = msg.id,
                        chatId = msg.chatId,
                        fileName = content.document.fileName,
                        fileId = content.document.document.id,
                        fileSize = content.document.document.size,
                        duration = 0,
                        mimeType = mime,
                        caption = content.caption.text
                    )
                }
                is TdApi.MessageVideo -> TelegramVideoMessage(
                    messageId = msg.id,
                    chatId = msg.chatId,
                    fileName = content.video.fileName,
                    fileId = content.video.video.id,
                    fileSize = content.video.video.size,
                    duration = content.video.duration,
                    mimeType = content.video.mimeType,
                    caption = content.caption.text
                )
                else -> null
            }
        }.distinctBy { it.fileName to it.fileSize }
        return TelegramSearchPage(videos, answered = true, hasMore = found.nextOffset.isNotEmpty())
    }

    fun getStreamUrl(fileId: Int): String = proxy.getUrl(fileId)

    /**
     * "Only search Telegram when clicking the Telegram source" (Telegram settings, on by default).
     * Every source list used to search Telegram by itself — opening a show, pre-selecting an
     * episode, the player's own list — and global search is what Telegram rate-limits, so the
     * lookups nobody looked at used up the ones the user wanted. When on, a source list shows only
     * what an earlier search found and offers the search as a row the user selects.
     */
    val searchOnClickOnly: Flow<Boolean> =
        context.settingsDataStore.data.map { prefs -> prefs[KEY_SEARCH_ON_CLICK_ONLY] ?: true }

    suspend fun setSearchOnClickOnly(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[KEY_SEARCH_ON_CLICK_ONLY] = enabled }
        invalidationBus.markDirty(CloudSyncScope.PROFILE_SETTINGS, reason = "telegram search on click")
    }

    fun getExcludedChatIds(): Flow<Set<Long>> =
        context.telegramDataStore.data.map { prefs ->
            prefs[KEY_EXCLUDED_CHATS]
                ?.split(",")
                ?.mapNotNull { it.toLongOrNull() }
                ?.toSet()
                ?: emptySet()
        }

    suspend fun setExcludedChatIds(ids: Set<Long>) {
        context.telegramDataStore.edit { prefs ->
            prefs[KEY_EXCLUDED_CHATS] = ids.joinToString(",")
        }
    }

    suspend fun toggleChatExclusion(chatId: Long, exclude: Boolean) {
        val current = getExcludedChatIds().first().toMutableSet()
        if (exclude) current.add(chatId) else current.remove(chatId)
        setExcludedChatIds(current)
    }
}
