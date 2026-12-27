package com.arflix.tv.ui.screens.news

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.news.ExtractedArticle
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsProvider
import com.arflix.tv.data.news.NewsProviders
import com.arflix.tv.data.news.NewsReadStories
import com.arflix.tv.data.news.NewsRepository
import com.arflix.tv.data.news.NewsSourceSelection
import com.arflix.tv.data.news.NewsStories
import com.arflix.tv.data.news.NewsStory
import com.arflix.tv.data.news.NewsTitle
import com.arflix.tv.data.news.NewsTitleFinder
import com.arflix.tv.data.news.NewsTitleMatcher
import com.arflix.tv.data.news.NewsTopic
import com.arflix.tv.data.news.NewsTopicClassifier
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.ProfileRepository
import com.arflix.tv.util.settingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The reader's copy of the open story: loading, the whole text, or only the feed's summary. */
data class NewsReaderState(
    val article: NewsArticle,
    /** The row the story was opened from, for the way back and for the stories next to it. */
    val sectionId: String? = null,
    /** The stories Left and Right go to; empty when it was opened by itself. */
    val queue: List<NewsStory> = emptyList(),
    val index: Int = -1,
    val isLoading: Boolean = true,
    /** The whole story, or null while loading / when the page gave no more than a teaser. */
    val full: ExtractedArticle? = null,
) {
    val next: NewsStory? get() = queue.getOrNull(index + 1).takeIf { index >= 0 }
    val previous: NewsStory? get() = queue.getOrNull(index - 1).takeIf { index > 0 }
}

/** One row of the page: the top stories (`topic` null) or a topic. */
data class NewsSection(
    val topic: NewsTopic?,
    val stories: List<NewsStory> = emptyList(),
    /** Still waiting for headlines; [stories] may already hold those of last time. */
    val isLoading: Boolean = false,
    val loadedAt: Long = 0L,
) {
    val id: String get() = topic?.id ?: TOP

    companion object { const val TOP = "top" }
}

data class NewsUiState(
    /** False until the profile's sources are known. */
    val isReady: Boolean = false,
    val selection: NewsSourceSelection = NewsSourceSelection(emptyList()),
    /** Only this source, chosen on the page for the moment; null is all of them. */
    val sourceId: String? = null,
    val sections: List<NewsSection> = emptyList(),
    /** Sources that failed on the last load of the top stories, by display name. */
    val failedProviders: List<String> = emptyList(),
    /** The film or series a story is about, by the story's link. */
    val titles: Map<String, NewsTitle> = emptyMap(),
    /** Pictures found on the story's own page, for feeds without any; by the story's link. */
    val pictures: Map<String, String> = emptyMap(),
    val read: Set<String> = emptySet(),
    val reader: NewsReaderState? = null,
) {
    /** The rows to show: those with stories, and those that may still get them. */
    val visibleSections: List<NewsSection> get() = sections.filter { it.stories.isNotEmpty() || it.loadedAt == 0L }

    fun section(id: String?): NewsSection? = sections.firstOrNull { it.id == id }

    fun provider(id: String): NewsProvider? = selection.providers.firstOrNull { it.id == id }
        ?: NewsProviders.presets.firstOrNull { it.id == id }

    fun pictureOf(article: NewsArticle): String? = article.imageUrl ?: pictures[article.link]

    fun isRead(story: NewsStory): Boolean = NewsReadStories.markOf(story.link) in read
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NewsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NewsRepository,
    private val titleFinder: NewsTitleFinder,
    private val profileManager: ProfileManager,
    private val profileRepository: ProfileRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(NewsUiState())
    val uiState: StateFlow<NewsUiState> = _uiState.asStateFlow()

    private val loads = HashMap<String, Job>()
    private var readerJob: Job? = null
    private var knownTitles: List<NewsTitle> = emptyList()
    private val askedPictures = HashSet<String>()

    init {
        viewModelScope.launch {
            newsSelectionFlow(context, profileManager).collect { selection ->
                val previous = _uiState.value
                if (previous.isReady && previous.selection == selection) return@collect
                loads.values.forEach { it.cancel() }
                loads.clear()
                _uiState.update { state ->
                    state.copy(
                        isReady = true,
                        selection = selection,
                        sourceId = state.sourceId?.takeIf { it in selection.selectedIds },
                        sections = emptySections(selection),
                        failedProviders = emptyList(),
                    )
                }
                loadFrom(0)
            }
        }
        viewModelScope.launch {
            combine(profileManager.activeProfileId, context.settingsDataStore.data) { profileId, prefs -> prefs[NewsReadStories.key(profileId)] }
                .distinctUntilChanged().collect { raw -> _uiState.update { it.copy(read = NewsReadStories.decode(raw)) } }
        }
    }

    private fun emptySections(selection: NewsSourceSelection): List<NewsSection> =
        if (selection.providers.isEmpty()) emptyList()
        else (listOf(null) + selection.topics.ifEmpty { NewsTopic.entries }).map { NewsSection(it) }

    /** The page came on screen (again): what is old by now is read anew, and so is what the profile saved. */
    fun onShown() {
        viewModelScope.launch {
            // A child's profile gets no way around its own catalog.
            val isKids = runCatching { profileRepository.activeProfile.first()?.isKidsProfile }.getOrNull() == true
            knownTitles = if (isKids) emptyList() else withContext(Dispatchers.Default) { titleFinder.knownTitles() }
            linksAllowed = !isKids
            _uiState.value.sections.forEach { linkTitles(it) }
        }
        val old = System.currentTimeMillis() - STALE_MS
        _uiState.value.sections.filter { it.loadedAt in 1 until old }.forEach { load(it.topic, force = false) }
    }

    private var linksAllowed = false

    /** Loads the row at [index] and the few after it, so that the next one is there when the viewer gets to it. */
    fun loadFrom(index: Int) {
        val sections = _uiState.value.sections
        for (i in index..(index + ROWS_AHEAD)) {
            val section = sections.getOrNull(i) ?: return
            if (section.loadedAt == 0L && !section.isLoading) load(section.topic, force = false)
        }
    }

    fun loadFrom(sectionId: String) = loadFrom(_uiState.value.sections.indexOfFirst { it.id == sectionId }.coerceAtLeast(0))

    fun refresh() = _uiState.value.sections.filter { it.loadedAt > 0L || it.isLoading }.forEach { load(it.topic, force = true) }

    /** `null` = all sources. */
    fun showSource(providerId: String?) {
        if (_uiState.value.sourceId == providerId) return
        loads.values.forEach { it.cancel() }
        loads.clear()
        _uiState.update { it.copy(sourceId = providerId, sections = emptySections(it.selection), failedProviders = emptyList()) }
        loadFrom(0)
    }

    private fun load(topic: NewsTopic?, force: Boolean) {
        val id = NewsSection(topic).id
        loads.remove(id)?.cancel()
        change(id) { it.copy(isLoading = true) }
        loads[id] = viewModelScope.launch {
            val state = _uiState.value
            val topics = topic?.let { listOf(it) } ?: state.selection.topics
            val targets = state.selection.providers.filter { provider ->
                (state.sourceId == null || provider.id == state.sourceId) && (provider.isCustom && topic == null || topics.any { provider.sourceFor(it) != null } || topics.isEmpty())
            }
            // A feed the viewer added has no topics: it belongs to the top stories only.
            val saved = targets.map { p -> async { quietly { repository.savedHeadlines(p, topics) }.orEmpty() } }.awaitAll()
            if (saved.any { it.isNotEmpty() } && state.section(id)?.stories.isNullOrEmpty()) publish(id, saved, done = false)
            val calls = targets.map { p -> async { attempt { repository.headlines(p, topics, force) } } }
            // One slow source does not keep the others waiting.
            val early = launch {
                delay(FIRST_RESULTS_MS)
                if (_uiState.value.section(id)?.stories.isNullOrEmpty()) {
                    val arrived = calls.map { if (it.isCompleted) it.getCompleted().getOrNull().orEmpty() else emptyList() }
                    if (arrived.any { it.isNotEmpty() }) publish(id, arrived, done = false)
                }
            }
            val results = calls.awaitAll()
            early.cancel()
            // What a source that is down had last time is better than nothing of it.
            publish(id, results.mapIndexed { i, result -> result.getOrElse { saved[i] } }, done = true)
            if (topic == null) _uiState.update { s ->
                s.copy(failedProviders = targets.filterIndexed { i, _ -> results[i].isFailure }.map { it.name })
            }
        }
    }

    private suspend fun publish(id: String, feeds: List<List<NewsArticle>>, done: Boolean) {
        val state = _uiState.value
        val language = state.selection.providers.associate { it.id to it.language }
        val stories = withContext(Dispatchers.Default) { NewsStories.build(feeds, { language[it.providerId] ?: "" }) }
        change(id) { it.copy(stories = stories, isLoading = !done, loadedAt = if (done) System.currentTimeMillis() else it.loadedAt) }
        _uiState.value.section(id)?.let { linkTitles(it) }
    }

    private fun change(id: String, transform: (NewsSection) -> NewsSection) = _uiState.update { state ->
        val sections = state.sections.map { if (it.id == id) transform(it) else it }
        // Films are a part of the entertainment news; a story shows in one of the two rows.
        val films = sections.firstOrNull { it.topic == NewsTopic.FILM }?.stories.orEmpty().mapTo(HashSet()) { it.link }
        state.copy(sections = if (films.isEmpty()) sections else sections.map { section ->
            if (section.topic != NewsTopic.ENTERTAINMENT) section else section.copy(stories = section.stories.filter { it.link !in films })
        })
    }

    private suspend fun linkTitles(section: NewsSection) {
        val known = knownTitles
        if (known.isEmpty()) return
        val before = _uiState.value.titles
        val found = withContext(Dispatchers.Default) {
            section.stories.map { it.article }.filter { it.link !in before && isAboutFilm(it, section.topic) }
                .mapNotNull { a -> NewsTitleMatcher.find(a.title, a.summary, known)?.let { a.link to it } }.toMap()
        }
        if (found.isNotEmpty()) _uiState.update { it.copy(titles = it.titles + found) }
    }

    private fun isAboutFilm(article: NewsArticle, topic: NewsTopic?): Boolean =
        topic == NewsTopic.FILM || topic == NewsTopic.ENTERTAINMENT || NewsTopicClassifier.matches(article, NewsTopic.FILM)

    /** The viewer is at [story]: worth a question to TMDB when its headline names a title nobody saved. */
    fun onStoryFocused(story: NewsStory, sectionId: String?) {
        val article = story.article
        if (!linksAllowed || article.link in _uiState.value.titles || !isAboutFilm(article, _uiState.value.section(sectionId)?.topic)) return
        viewModelScope.launch {
            val title = NewsTitleMatcher.find(article.title, article.summary, knownTitles)
                ?: quietly { titleFinder.lookUp(article) } ?: return@launch
            _uiState.update { it.copy(titles = it.titles + (article.link to title)) }
        }
    }

    /** A story without a picture came on screen; its own page usually has one. */
    fun needPicture(article: NewsArticle) {
        if (article.imageUrl != null || !askedPictures.add(article.link)) return
        viewModelScope.launch {
            val url = quietly { repository.pagePicture(article) } ?: return@launch
            _uiState.update { it.copy(pictures = it.pictures + (article.link to url)) }
        }
    }

    /** Opens [story] in the reader, with the rest of its row beside it. */
    fun openStory(story: NewsStory, sectionId: String?) {
        val queue = _uiState.value.section(sectionId)?.stories.orEmpty()
        val index = queue.indexOfFirst { it.link == story.link }
        read(NewsReaderState(story.article, sectionId, if (index >= 0) queue else emptyList(), index))
        onStoryFocused(story, sectionId)
    }

    /** What another source wrote about the same event. */
    fun openArticle(article: NewsArticle) {
        read(NewsReaderState(article))
        onStoryFocused(NewsStory(article), null)
    }

    fun openNext() = openBeside(1)

    fun openPrevious() = openBeside(-1)

    private fun openBeside(step: Int) {
        val reader = _uiState.value.reader ?: return
        val story = (if (step > 0) reader.next else reader.previous) ?: return
        read(NewsReaderState(story.article, reader.sectionId, reader.queue, reader.index + step))
        onStoryFocused(story, reader.sectionId)
    }

    /** Shows the feed's text at once, then fills in the whole story when it arrives. */
    private fun read(reader: NewsReaderState) {
        readerJob?.cancel()
        _uiState.update { it.copy(reader = reader) }
        needPicture(reader.article)
        markRead(reader.article.link)
        readerJob = viewModelScope.launch {
            val full = quietly { repository.fullArticle(reader.article) }
            if (!isActive) return@launch
            _uiState.update { state ->
                if (state.reader?.article?.link != reader.article.link) state
                else state.copy(reader = reader.copy(isLoading = false, full = full))
            }
            // The next story is ready by the time this one is read.
            reader.next?.let { next -> needPicture(next.article); quietly { repository.fullArticle(next.article) } }
        }
    }

    fun closeArticle() {
        readerJob?.cancel()
        _uiState.update { it.copy(reader = null) }
    }

    private fun markRead(link: String) {
        viewModelScope.launch {
            val key = NewsReadStories.key(profileManager.getProfileId())
            context.settingsDataStore.edit { prefs -> prefs[key] = NewsReadStories.add(prefs[key], listOf(link)) }
        }
    }

    private inline fun <T> attempt(block: () -> T): Result<T> =
        runCatching(block).onFailure { if (it is CancellationException) throw it }

    private inline fun <T> quietly(block: () -> T): T? = attempt(block).getOrNull()

    private companion object {
        const val ROWS_AHEAD = 3
        const val FIRST_RESULTS_MS = 1_500L
        const val STALE_MS = 10 * 60_000L
    }
}
