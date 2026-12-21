package com.arflix.tv.ui.screens.settings.usenet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.usenet.NewznabIndexer
import com.arflix.tv.data.usenet.UsenetQualityFilter
import com.arflix.tv.data.usenet.UsenetRepository
import com.arflix.tv.data.usenet.UsenetServerConfig
import com.arflix.tv.data.usenet.UsenetSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface UsenetCheck {
    data object Idle : UsenetCheck
    data object Running : UsenetCheck
    data object Ok : UsenetCheck
    data class Failed(val message: String) : UsenetCheck
}

@HiltViewModel
class UsenetSettingsViewModel @Inject constructor(
    private val repository: UsenetRepository
) : ViewModel() {

    val settings: StateFlow<UsenetSettings> = repository.settings

    /** Connection test per provider, by its position in the list. */
    private val _serverChecks = MutableStateFlow<Map<Int, UsenetCheck>>(emptyMap())
    val serverChecks: StateFlow<Map<Int, UsenetCheck>> = _serverChecks.asStateFlow()

    private val _indexerChecks = MutableStateFlow<Map<String, UsenetCheck>>(emptyMap())
    val indexerChecks: StateFlow<Map<String, UsenetCheck>> = _indexerChecks.asStateFlow()

    /** Adds a provider ([index] null) or replaces the one at [index]; null [config] removes it. */
    fun saveServer(index: Int?, config: UsenetServerConfig?, moveToTop: Boolean = false) {
        viewModelScope.launch {
            val current = repository.currentSettings()
            val list = current.providers.toMutableList()
            val at = index?.takeIf { it in list.indices }
            when {
                config == null -> if (at != null) list.removeAt(at)
                at != null -> list[at] = config
                else -> list += config
            }
            var savedAt = at ?: list.lastIndex
            if (config != null && moveToTop && savedAt > 0) {
                list.add(0, list.removeAt(savedAt))
                savedAt = 0
            }
            repository.saveSettings(current.withProviders(list))
            // Positions may have shifted: old results no longer belong to the rows they were for.
            _serverChecks.value = emptyMap()
            if (config != null) testServer(savedAt)
        }
    }

    fun testServer(index: Int) {
        viewModelScope.launch {
            val config = repository.currentSettings().providers.getOrNull(index) ?: return@launch
            _serverChecks.update { it + (index to UsenetCheck.Running) }
            val error = repository.testServer(config)
            _serverChecks.update { it + (index to if (error == null) UsenetCheck.Ok else UsenetCheck.Failed(error)) }
        }
    }

    fun testAllServers() {
        viewModelScope.launch {
            repository.currentSettings().providers.indices.forEach { testServer(it) }
        }
    }

    fun updateQuality(change: (UsenetQualityFilter) -> UsenetQualityFilter) {
        viewModelScope.launch {
            val current = repository.currentSettings()
            repository.saveSettings(current.copy(quality = change(current.quality)))
        }
    }

    /** Adds or updates an indexer; an empty URL removes it. */
    fun saveIndexer(existingId: String?, name: String, url: String, apiKey: String) {
        viewModelScope.launch {
            val current = repository.currentSettings()
            val id = existingId ?: UUID.randomUUID().toString().take(8)
            val others = current.indexers.filterNot { it.id == id }
            if (url.isBlank()) {
                repository.saveSettings(current.copy(indexers = others))
                _indexerChecks.update { it - id }
                return@launch
            }
            val indexer = NewznabIndexer(
                id = id,
                name = name.ifBlank { hostLabel(url) },
                url = url.trim(),
                apiKey = apiKey.trim(),
                enabled = true
            )
            val list = current.indexers.toMutableList()
            val at = list.indexOfFirst { it.id == id }
            if (at >= 0) list[at] = indexer else list += indexer
            repository.saveSettings(current.copy(indexers = list))
            testIndexer(indexer)
        }
    }

    fun removeIndexer(id: String) = saveIndexer(id, "", "", "")

    fun testIndexer(indexer: NewznabIndexer) {
        viewModelScope.launch {
            _indexerChecks.update { it + (indexer.id to UsenetCheck.Running) }
            val error = repository.testIndexer(indexer)
            _indexerChecks.update { it + (indexer.id to if (error == null) UsenetCheck.Ok else UsenetCheck.Failed(error)) }
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveSettings(repository.currentSettings().copy(enabled = enabled))
        }
    }

    private fun hostLabel(url: String): String =
        url.substringAfter("://").substringBefore('/').removePrefix("api.").removePrefix("www.").ifBlank { "Indexer" }
}
