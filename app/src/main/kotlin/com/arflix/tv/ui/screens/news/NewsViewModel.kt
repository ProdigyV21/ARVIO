package com.arflix.tv.ui.screens.news

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsMerge
import com.arflix.tv.data.news.NewsProvider
import com.arflix.tv.data.news.NewsRepository
import com.arflix.tv.data.news.NewsSourceSelection
import com.arflix.tv.data.news.NewsTopic
import com.arflix.tv.data.news.ExtractedArticle
import com.arflix.tv.data.repository.ProfileManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The reader's copy of the open story: loading, the whole text, or only the feed's summary. */
data class NewsReaderState(
    val article: NewsArticle,
    val isLoading: Boolean = true,
    /** The whole story, or null while loading / when the page gave no more than a teaser. */
    val full: ExtractedArticle? = null,
)

/** `null` tab = every followed provider merged by time; `null` topic = top stories (or the profile's interests). */
data class NewsUiState(
    val selection: NewsSourceSelection = NewsSourceSelection(emptyList()),
    val activeProviderId: String? = null,
    val activeTopic: NewsTopic? = null,
    val articles: List<NewsArticle> = emptyList(),
    val isLoading: Boolean = true,
    /** Providers that failed on the last load, by display name. */
    val failedProviders: List<String> = emptyList(),
    val reader: NewsReaderState? = null,
) {
    val openArticle: NewsArticle? get() = reader?.article

    /** The tabs: followed providers that have something for the chosen topics. */
    val providers: List<NewsProvider> get() {
        val topic = activeTopic ?: return selection.shownProviders
        return selection.providers.filter { it.isCustom || it.sourceFor(topic) != null }
    }

    /** Topic chips on the page: the profile's interests, or every topic when it has none. */
    val topicChips: List<NewsTopic> get() = selection.topics.ifEmpty { NewsTopic.entries }

    fun provider(id: String): NewsProvider? = providers.firstOrNull { it.id == id }
        ?: selection.customProviders.firstOrNull { it.id == id }
        ?: com.arflix.tv.data.news.NewsProviders.presets.firstOrNull { it.id == id }
}

@HiltViewModel
class NewsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NewsRepository,
    private val profileManager: ProfileManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(NewsUiState())
    val uiState: StateFlow<NewsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    private var readerJob: Job? = null

    init {
        viewModelScope.launch {
            newsSelectionFlow(context, profileManager).collect { selection ->
                val previous = _uiState.value
                val topic = previous.activeTopic?.takeIf { selection.topics.isEmpty() || it in selection.topics }
                val next = previous.copy(selection = selection, activeTopic = topic)
                val shownIds = next.providers.map { it.id }
                val active = previous.activeProviderId?.takeIf { it in shownIds }
                    ?: if (shownIds.size == 1) shownIds.first() else null
                _uiState.update { it.copy(selection = selection, activeTopic = topic, activeProviderId = active) }
                if (previous.selection.selectedIds != selection.selectedIds || previous.selection.providers != selection.providers ||
                    previous.selection.topics != selection.topics ||
                    previous.articles.isEmpty()) load(force = false)
            }
        }
    }

    fun selectProvider(providerId: String?) {
        if (_uiState.value.activeProviderId == providerId) return
        _uiState.update { it.copy(activeProviderId = providerId, articles = emptyList()) }
        load(force = false)
    }

    /** `null` = top stories. A provider tab that has nothing on the topic falls back to "All". */
    fun selectTopic(topic: NewsTopic?) {
        if (_uiState.value.activeTopic == topic) return
        _uiState.update { state ->
            val next = state.copy(activeTopic = topic, articles = emptyList())
            val active = state.activeProviderId?.takeIf { id -> next.providers.any { it.id == id } }
            next.copy(activeProviderId = active ?: next.providers.singleOrNull()?.id)
        }
        load(force = false)
    }

    fun refresh() = load(force = true)

    private fun load(force: Boolean) {
        loadJob?.cancel()
        val state = _uiState.value
        val topics = state.activeTopic?.let { listOf(it) } ?: state.selection.topics
        val targets = state.activeProviderId?.let { id -> listOfNotNull(state.provider(id)) } ?: state.providers
        if (targets.isEmpty()) {
            _uiState.update { it.copy(articles = emptyList(), isLoading = false, failedProviders = emptyList()) }
            return
        }
        _uiState.update { it.copy(isLoading = true, failedProviders = emptyList()) }
        loadJob = viewModelScope.launch {
            val results = targets.map { provider ->
                async { provider to runCatching { repository.headlines(provider, topics, force) } }
            }.awaitAll()
            val merged = NewsMerge.interleave(results.map { it.second.getOrNull().orEmpty() })
            _uiState.update {
                it.copy(
                    articles = merged,
                    isLoading = false,
                    failedProviders = results.filter { r -> r.second.isFailure }.map { r -> r.first.name },
                )
            }
        }
    }

    /** Opens the reader at once with the feed's text, then fills in the whole story when it arrives. */
    fun openArticle(article: NewsArticle) {
        readerJob?.cancel()
        _uiState.update { it.copy(reader = NewsReaderState(article)) }
        readerJob = viewModelScope.launch {
            val full = runCatching { repository.fullArticle(article) }.getOrNull()
            if (!isActive) return@launch
            _uiState.update { state ->
                if (state.reader?.article?.link != article.link) state
                else state.copy(reader = NewsReaderState(article, isLoading = false, full = full))
            }
        }
    }

    fun closeArticle() {
        readerJob?.cancel()
        _uiState.update { it.copy(reader = null) }
    }
}
