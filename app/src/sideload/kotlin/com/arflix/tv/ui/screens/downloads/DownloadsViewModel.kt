package com.arflix.tv.ui.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.download.DownloadStatus
import com.arflix.tv.data.download.OfflineDownload
import com.arflix.tv.data.download.OfflineDownloadManager
import com.arflix.tv.network.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DownloadsUiState(
    /** Queued, running, paused and failed entries — the manager half of the screen. */
    val inProgress: List<OfflineDownload> = emptyList(),
    /** Finished downloads whose file is still on disk — the only ones that can be played. */
    val available: List<OfflineDownload> = emptyList(),
    val isOnline: Boolean = true,
    val usedBytes: Long = 0L,
    /** Space still free on the volume downloads go to; 0 when unknown. */
    val freeBytes: Long = 0L
) {
    val isEmpty: Boolean get() = inProgress.isEmpty() && available.isEmpty()
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val manager: OfflineDownloadManager,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    val uiState: StateFlow<DownloadsUiState> =
        combine(manager.downloads, networkMonitor.isConnectedFlow) { downloads, online ->
            DownloadsUiState(
                inProgress = downloads
                    .filterNot { it.isPlayable }
                    .sortedBy { it.createdAtMs },
                available = downloads
                    .filter { it.isPlayable }
                    .sortedByDescending { it.completedAtMs },
                isOnline = online,
                // Summed from the records rather than walking the directory: this recomputes on
                // every progress tick, and a disk walk there would be wasteful.
                usedBytes = downloads.sumOf { download ->
                    if (download.status == DownloadStatus.COMPLETED) {
                        download.totalBytes.coerceAtLeast(download.bytesDownloaded)
                    } else {
                        download.bytesDownloaded
                    }
                },
                freeBytes = manager.freeBytes()
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    fun pause(id: String) = viewModelScope.launch { manager.pause(id) }

    fun resume(id: String) = viewModelScope.launch { manager.resume(id) }

    fun delete(id: String) = viewModelScope.launch { manager.delete(id) }

    /** Removes every download, finished or not, and the files on disk. */
    fun deleteAll() = viewModelScope.launch {
        manager.snapshot().forEach { manager.delete(it.id) }
    }
}
