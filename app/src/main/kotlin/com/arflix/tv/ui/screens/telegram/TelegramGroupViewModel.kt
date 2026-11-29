package com.arflix.tv.ui.screens.telegram

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.telegram.TelegramAuthState
import com.arflix.tv.data.telegram.TelegramGroupVideo
import com.arflix.tv.data.telegram.TelegramRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class TelegramGroupUiState(
    val videos: List<TelegramGroupVideo> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val notConnected: Boolean = false,
    val loadFailed: Boolean = false
)

/**
 * A chat's videos, newest first. Telegram lists videos sent as video and videos sent as a file
 * under two separate search filters, each paged on its own; the two are merged by message id and
 * only shown down to the point both lists have reached, so a later page never slots in above
 * what is already on screen.
 */
@HiltViewModel
class TelegramGroupViewModel @Inject constructor(
    private val repository: TelegramRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val chatId: Long = savedStateHandle.get<String>("chatId")?.toLongOrNull() ?: 0L

    private val _uiState = MutableStateFlow(TelegramGroupUiState())
    val uiState: StateFlow<TelegramGroupUiState> = _uiState.asStateFlow()

    /** fileId → local path of the downloaded thumbnail. */
    val thumbnails = mutableStateMapOf<Int, String>()
    private val thumbnailRequested = mutableSetOf<Int>()
    private val thumbnailPermits = Semaphore(4)

    private class Cursor(val video: Boolean) {
        var nextFrom = 0L
        var started = false
        var done = false
        var oldestLoaded = Long.MAX_VALUE
        var failures = 0
    }

    private val cursors = listOf(Cursor(video = true), Cursor(video = false))
    private val loaded = linkedMapOf<Long, TelegramGroupVideo>()
    private var loading = false

    init {
        viewModelScope.launch {
            val ready = withTimeoutOrNull(15_000L) {
                repository.authState.first { it is TelegramAuthState.Ready }
            }
            if (ready == null) {
                _uiState.value = TelegramGroupUiState(isLoading = false, hasMore = false, notConnected = true)
                return@launch
            }
            loadMore()
        }
    }

    fun retry() {
        cursors.forEach { it.nextFrom = 0L; it.started = false; it.done = false; it.oldestLoaded = Long.MAX_VALUE; it.failures = 0 }
        loaded.clear()
        _uiState.value = TelegramGroupUiState()
        loadMore()
    }

    fun loadMore() {
        if (loading || cursors.all { it.done }) return
        loading = true
        _uiState.value = _uiState.value.copy(isLoadingMore = _uiState.value.videos.isNotEmpty())
        viewModelScope.launch(Dispatchers.IO) {
            var anyAnswered = false
            // The filter whose oldest loaded message is newest holds back what can be shown.
            val frontierCursor = cursors.filter { !it.done }.maxByOrNull { if (it.started) it.oldestLoaded else Long.MAX_VALUE }
            val toLoad = cursors.filter { !it.done && (!it.started || it === frontierCursor) }
            for (cursor in toLoad) {
                val page = repository.getChatVideoPage(chatId, cursor.video, cursor.nextFrom)
                if (!page.answered) {
                    // Give a filter that keeps not answering up, or the rest never shows.
                    if (++cursor.failures >= 2) cursor.done = true
                    continue
                }
                anyAnswered = true
                cursor.started = true
                page.videos.forEach { loaded[it.messageId] = it }
                page.videos.minOfOrNull { it.messageId }?.let { cursor.oldestLoaded = minOf(cursor.oldestLoaded, it) }
                cursor.nextFrom = page.nextFromMessageId
                if (page.nextFromMessageId == 0L || page.videos.isEmpty()) cursor.done = true
            }
            loading = false
            val shown = visibleVideos()
            val hasMore = cursors.any { !it.done }
            _uiState.value = _uiState.value.copy(
                videos = shown,
                isLoading = false,
                isLoadingMore = false,
                hasMore = hasMore,
                loadFailed = !anyAnswered && shown.isEmpty()
            )
            // Keep going while little is on screen (e.g. a chat with mostly non-video files).
            if (anyAnswered && hasMore && shown.size < 24) loadMore()
        }
    }

    private fun visibleVideos(): List<TelegramGroupVideo> {
        val frontier = cursors.filter { !it.done }.maxOfOrNull { it.oldestLoaded } ?: Long.MIN_VALUE
        return loaded.values.filter { it.messageId >= frontier }.sortedByDescending { it.messageId }
    }

    fun requestThumbnail(video: TelegramGroupVideo) {
        val fileId = video.thumbnailFileId ?: return
        if (!thumbnailRequested.add(fileId)) return
        viewModelScope.launch(Dispatchers.IO) {
            val path = thumbnailPermits.withPermit { repository.downloadSmallFile(fileId) }
            if (path != null) thumbnails[fileId] = path
        }
    }

    fun streamUrl(video: TelegramGroupVideo): String = repository.getStreamUrl(video.fileId)
}
