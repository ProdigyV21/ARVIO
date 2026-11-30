package com.arflix.tv.ui.screens.telegram

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.telegram.TelegramAuthState
import com.arflix.tv.data.telegram.TelegramRepository
import com.arflix.tv.data.telegram.telegramGroupsRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import javax.inject.Inject

/** Home's Telegram row: one card per chat picked in Settings → Telegram → Groups on Home. */
@HiltViewModel
class TelegramHomeRowViewModel @Inject constructor(
    private val repository: TelegramRepository
) : ViewModel() {

    private val photos = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val photoAttempted = mutableSetOf<Long>()

    val row: StateFlow<Category?> = combine(repository.homeGroups, photos) { groups, paths ->
        telegramGroupsRow(groups, paths)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Chat pictures need a ready session; the cards show their names until then.
        viewModelScope.launch(Dispatchers.IO) {
            combine(repository.homeGroups, repository.authState) { groups, auth -> groups to auth }
                .collectLatest { (groups, auth) ->
                    if (auth !is TelegramAuthState.Ready) return@collectLatest
                    groups.filter { it.id !in photoAttempted }.forEach { group ->
                        val path = try {
                            repository.getChatPhotoPath(group.id)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "chat photo ${group.id} failed: ${e.message}")
                            null
                        }
                        photoAttempted += group.id
                        if (path != null) photos.value = photos.value + (group.id to path)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "TelegramHomeRow"
    }
}
