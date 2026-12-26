package com.arflix.tv.ui.screens.home

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFollow
import com.arflix.tv.data.model.SportsReminder
import com.arflix.tv.data.model.sportsFollowKey
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsMerge
import com.arflix.tv.data.news.NewsRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.SportsMetadataRepository
import com.arflix.tv.data.repository.SportsPreferencesRepository
import com.arflix.tv.data.repository.SportsSwitchRequest
import com.arflix.tv.ui.screens.news.newsSelectionFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/*
 * The TV Home billboard as a "For you" mix: a few slides the user browses with Left/Right,
 * each a different reason to press OK (continue an episode, a followed team's game, a news
 * headline, a new episode, a watchlist title, today's popular titles). Which kinds show, and
 * in which order, is a profile setting (Settings > Interface > Home banner).
 */

/** The kinds of billboard slides, in their default order. [id] is what the setting stores. */
enum class HomeBillboardKind(val id: String) {
    CONTINUE("continue"),
    TEAM("team"),
    NEWS("news"),
    NEW_EPISODE("new_episode"),
    WATCHLIST("watchlist"),
    POPULAR("popular");

    companion object {
        fun fromId(id: String): HomeBillboardKind? = entries.firstOrNull { it.id == id }
    }
}

/** Which kinds the billboard shows, in order; kinds missing from [enabled] are switched off. */
@Immutable
data class HomeBillboardConfig(val order: List<HomeBillboardKind>, val enabled: Set<HomeBillboardKind>) {
    val shown: List<HomeBillboardKind> get() = order.filter { it in enabled }

    fun encode(): String = order.joinToString(",") { if (it in enabled) it.id else "-${it.id}" }

    fun toggled(kind: HomeBillboardKind): HomeBillboardConfig =
        copy(enabled = if (kind in enabled) enabled - kind else enabled + kind)

    /** Moves [kind] one place up (delta -1) or down (+1). */
    fun moved(kind: HomeBillboardKind, delta: Int): HomeBillboardConfig {
        val from = order.indexOf(kind)
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (from < 0 || from == to) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    companion object {
        val DEFAULT = HomeBillboardConfig(HomeBillboardKind.entries, HomeBillboardKind.entries.toSet())

        /** Unknown ids are dropped; kinds added in a later version are appended, switched on. */
        fun decode(value: String?): HomeBillboardConfig {
            if (value.isNullOrBlank()) return DEFAULT
            val order = mutableListOf<HomeBillboardKind>()
            val enabled = mutableSetOf<HomeBillboardKind>()
            value.split(',').forEach { raw ->
                val off = raw.startsWith("-")
                val kind = HomeBillboardKind.fromId(raw.removePrefix("-").trim()) ?: return@forEach
                if (kind in order) return@forEach
                order += kind
                if (!off) enabled += kind
            }
            HomeBillboardKind.entries.filter { it !in order }.forEach { order += it; enabled += it }
            return HomeBillboardConfig(order, enabled)
        }
    }
}

/** Per-profile: the billboard's kinds, as [HomeBillboardConfig.encode] writes them. Synced to the cloud. */
internal const val HOME_BILLBOARD_KEY = "home_billboard_kinds"

private fun homeBillboardKey(profileId: String) = stringPreferencesKey("profile_${profileId}_$HOME_BILLBOARD_KEY")

/** The choice versions before the sync made for the whole device: what a profile shows until it has its own. */
internal val DEVICE_HOME_BILLBOARD_KEY = stringPreferencesKey("device_$HOME_BILLBOARD_KEY")

/** What [profileId] chose, or blank when nobody chose anything yet. */
internal fun storedHomeBillboard(prefs: Preferences, profileId: String): String =
    (prefs[homeBillboardKey(profileId)] ?: prefs[DEVICE_HOME_BILLBOARD_KEY]).orEmpty()

/** Takes the cloud's choice; blank or missing (nobody chose yet, or an older app) keeps the local one. */
internal fun restoreHomeBillboard(prefs: MutablePreferences, profileId: String, cloudValue: String?) {
    if (!cloudValue.isNullOrBlank()) prefs[homeBillboardKey(profileId)] = cloudValue
}

/** Moves the old device-wide choice into the settings store, once. */
internal class HomeBillboardMigration(private val oldPrefs: () -> SharedPreferences) : DataMigration<Preferences> {
    constructor(context: Context) : this({
        context.applicationContext.getSharedPreferences("home_billboard", Context.MODE_PRIVATE)
    })

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = oldPrefs().contains(OLD_KEY)

    override suspend fun migrate(currentData: Preferences): Preferences {
        val old = oldPrefs().getString(OLD_KEY, null)
        if (old.isNullOrBlank()) return currentData
        return currentData.toMutablePreferences().apply { this[DEVICE_HOME_BILLBOARD_KEY] = old }
    }

    override suspend fun cleanUp() {
        oldPrefs().edit().remove(OLD_KEY).commit()
    }

    private companion object {
        const val OLD_KEY = "kinds"
    }
}

/** A followed team's (or competition's) game for the billboard. */
@Immutable
data class HomeBillboardGame(
    val event: SportsEventArtwork,
    /** Channels a kick-off reminder already found for the game; empty opens the Sports page. */
    val channelIds: List<String>,
    val eventId: String,
) {
    val title: String get() = listOfNotNull(event.homeTeam, event.awayTeam).takeIf { it.size == 2 }
        ?.joinToString(" – ") ?: event.title

    fun isLive(now: Long): Boolean {
        val fixture = event.fixture
        if (fixture?.status == "live") return true
        val start = event.startsAt ?: return false
        return fixture?.status !in setOf("finished", "postponed", "cancelled") && now >= start && now - start < GAME_LIVE_WINDOW_MS
    }

    fun switchRequest(): SportsSwitchRequest = SportsSwitchRequest(eventId, event.title, channelIds)
}

/** One billboard slide: a title ([item]), a game or a news story. */
@Immutable
data class NetflixBillboardSlide(
    val kind: HomeBillboardKind,
    val key: String,
    val item: MediaItem? = null,
    val game: HomeBillboardGame? = null,
    val article: NewsArticle? = null,
) {
    val imageUrl: String? get() = when {
        item != null -> (item.backdrop ?: item.image).takeIf { it.isNotBlank() }
        game != null -> game.event.background.takeIf { it.isNotBlank() }
        else -> article?.imageUrl?.takeIf { it.isNotBlank() }
    }

    /** Titles that open with Play; an upcoming episode only has details to show. */
    val plays: Boolean get() = item != null && kind != HomeBillboardKind.NEW_EPISODE
}

private const val GAME_LIVE_WINDOW_MS = 3 * 3_600_000L
private const val GAME_AHEAD_MS = 24 * 3_600_000L
internal const val HOME_BILLBOARD_MAX_SLIDES = 6

/** How many slides each kind may fill, once every shown kind has had its first one. */
private fun HomeBillboardKind.quota(): Int = when (this) {
    HomeBillboardKind.CONTINUE, HomeBillboardKind.TEAM, HomeBillboardKind.POPULAR -> 2
    HomeBillboardKind.NEWS -> 2
    HomeBillboardKind.NEW_EPISODE, HomeBillboardKind.WATCHLIST -> 1
}

/** Followed teams' and competitions' games that are live, or start within a day; live first. */
internal fun followedBillboardGames(
    events: List<SportsEventArtwork>,
    follows: List<SportsFollow>,
    reminders: List<SportsReminder>,
    now: Long,
): List<HomeBillboardGame> {
    if (follows.isEmpty()) return emptyList()
    val teams = follows.filter { it.kind == SportsFollow.KIND_TEAM }.mapTo(hashSetOf()) { sportsFollowKey(it.name) }
    val leagues = follows.filter { it.kind == SportsFollow.KIND_LEAGUE }.mapTo(hashSetOf()) { sportsFollowKey(it.name, league = true) }
    return events.asSequence()
        .filter { it.startsAt != null && it.fixture?.status !in setOf("finished", "postponed", "cancelled") }
        .filter { event ->
            val start = event.startsAt!!
            start in (now - GAME_LIVE_WINDOW_MS)..(now + GAME_AHEAD_MS)
        }
        .filter { event ->
            listOfNotNull(event.homeTeam, event.awayTeam).any { sportsFollowKey(it) in teams } ||
                event.fixture?.league?.let { sportsFollowKey(it, league = true) in leagues } == true
        }
        .map { event ->
            val start = event.startsAt!!
            val reminder = reminders.firstOrNull { r ->
                !r.dismissed && kotlin.math.abs(r.startsAt - start) < 15 * 60_000L &&
                    listOfNotNull(event.homeTeam, event.awayTeam).all { r.title.contains(it, ignoreCase = true) }
            }
            HomeBillboardGame(
                event = event,
                channelIds = reminder?.channelIds.orEmpty(),
                eventId = reminder?.eventId ?: event.fixture?.id?.let { "sportsdb:$it" } ?: event.key,
            )
        }
        .distinctBy { it.event.key }
        .sortedWith(compareByDescending<HomeBillboardGame> { it.isLive(now) }.thenBy { it.event.startsAt })
        .toList()
}

/**
 * The billboard's slides: per shown kind in the user's order, first one of each, then more of
 * those that have more (up to their quota), at most [HOME_BILLBOARD_MAX_SLIDES]. A title is
 * shown once, under the first kind that has it.
 */
internal fun buildHomeBillboardSlides(
    config: HomeBillboardConfig,
    categories: List<Category>,
    popular: List<MediaItem>,
    games: List<HomeBillboardGame>,
    /** The library's watchlist, whether or not Home shows it as a row. */
    watchlist: List<MediaItem>,
    headlines: List<NewsArticle>,
    isSpecialItem: (MediaItem) -> Boolean,
): List<NetflixBillboardSlide> {
    fun usable(items: List<MediaItem>): List<MediaItem> = items
        .filter { isActionableHomeItem(it) && !isSpecialItem(it) && !(it.backdrop ?: it.image).isNullOrBlank() }
    fun titles(rowId: String): List<MediaItem> = usable(categories.firstOrNull { it.id == rowId }?.items.orEmpty())

    fun titleSlides(kind: HomeBillboardKind, items: List<MediaItem>) =
        items.map { NetflixBillboardSlide(kind, "${kind.id}:${homeRowItemKey(it)}", item = it) }

    val byKind: Map<HomeBillboardKind, List<NetflixBillboardSlide>> = config.shown.associateWith { kind ->
        when (kind) {
            HomeBillboardKind.CONTINUE -> titleSlides(kind, titles("continue_watching"))
            HomeBillboardKind.WATCHLIST -> titleSlides(kind, usable(watchlist.ifEmpty { categories.firstOrNull { it.id == HOME_WATCHLIST_ROW_ID }?.items.orEmpty() }))
            HomeBillboardKind.NEW_EPISODE -> titleSlides(kind, titles(HOME_COMING_UP_ROW_ID))
            HomeBillboardKind.POPULAR -> titleSlides(kind, popular)
            HomeBillboardKind.TEAM -> games.map { NetflixBillboardSlide(kind, "team:${it.event.key}", game = it) }
            HomeBillboardKind.NEWS -> headlines.filter { !it.imageUrl.isNullOrBlank() }
                .map { NetflixBillboardSlide(kind, "news:${it.link}", article = it) }
        }
    }
    val out = mutableListOf<NetflixBillboardSlide>()
    val usedTitles = hashSetOf<String>()
    val taken = HashMap<HomeBillboardKind, Int>()
    fun takeFrom(kind: HomeBillboardKind, limit: Int) {
        val candidates = byKind[kind].orEmpty()
        for (slide in candidates) {
            if (out.size >= HOME_BILLBOARD_MAX_SLIDES || (taken[kind] ?: 0) >= limit) return
            val titleKey = slide.item?.let(::homeRowItemKey)
            if (titleKey != null && !usedTitles.add(titleKey)) continue
            if (out.any { it.key == slide.key }) continue
            out += slide
            taken[kind] = (taken[kind] ?: 0) + 1
        }
    }
    config.shown.forEach { takeFrom(it, 1) }
    config.shown.forEach { takeFrom(it, it.quota()) }
    // A short mix (a new profile with nothing watched yet) fills up with popular titles.
    if (out.size < 3 && HomeBillboardKind.POPULAR in config.enabled) takeFrom(HomeBillboardKind.POPULAR, HOME_BILLBOARD_MAX_SLIDES)
    // Keep the user's kind order: slides of one kind sit together.
    val rank = config.shown.withIndex().associate { it.value to it.index }
    return out.sortedBy { rank[it.kind] ?: Int.MAX_VALUE }
}

/** Where the slide with [key] is now, or the first one when there is none or it is gone. */
internal fun billboardSlideIndex(slides: List<NetflixBillboardSlide>, key: String?): Int =
    slides.indexOfFirst { it.key == key }.coerceAtLeast(0)

/** Loads what the billboard needs beyond Home's own rows: followed teams' games and news headlines. */
@HiltViewModel
class HomeBillboardFeedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sportsMetadata: SportsMetadataRepository,
    val sportsPreferences: SportsPreferencesRepository,
    private val newsRepository: NewsRepository,
    private val profileManager: ProfileManager,
) : ViewModel() {
    private val _games = MutableStateFlow<List<HomeBillboardGame>>(emptyList())
    val games: StateFlow<List<HomeBillboardGame>> = _games.asStateFlow()
    private val _headlines = MutableStateFlow<List<NewsArticle>>(emptyList())
    val headlines: StateFlow<List<NewsArticle>> = _headlines.asStateFlow()

    private var gamesJob: Job? = null
    private var newsJob: Job? = null
    private var newsLoadedAt = 0L

    /** Starts (or stops) the loaders for the kinds the billboard shows. Cheap to call again. */
    fun setActive(teams: Boolean, news: Boolean) {
        if (teams) {
            if (gamesJob?.isActive != true) gamesJob = viewModelScope.launch { followGames() }
        } else {
            gamesJob?.cancel(); gamesJob = null
            _games.value = emptyList()
        }
        if (news) {
            val stale = System.currentTimeMillis() - newsLoadedAt > NEWS_REFRESH_MS
            if (newsJob?.isActive != true && stale) newsJob = viewModelScope.launch { loadNews() }
        } else {
            newsJob?.cancel(); newsJob = null
            _headlines.value = emptyList()
        }
    }

    private suspend fun followGames() {
        // Home's own rows load first; the schedule is a single cached request after that.
        delay(STARTUP_DELAY_MS)
        combine(sportsPreferences.follows, sportsPreferences.reminders) { follows, reminders -> follows to reminders }
            .collectLatest { (follows, reminders) ->
                if (follows.isEmpty()) {
                    _games.value = emptyList()
                    return@collectLatest
                }
                var events = runCatching { sportsMetadata.peek() }.getOrDefault(emptyList())
                publishGames(events, follows, reminders)
                while (true) {
                    events = runCatching { sportsMetadata.load() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: events
                    publishGames(events, follows, reminders)
                    delay(GAMES_REFRESH_MS)
                }
            }
    }

    private suspend fun publishGames(events: List<SportsEventArtwork>, follows: List<SportsFollow>, reminders: List<SportsReminder>) {
        _games.value = withContext(Dispatchers.Default) {
            followedBillboardGames(events, follows, reminders, System.currentTimeMillis()).take(3)
        }
    }

    private suspend fun loadNews() {
        delay(STARTUP_DELAY_MS)
        val selection = runCatching { newsSelectionFlow(context, profileManager).first() }.getOrNull() ?: return
        val providers = selection.shownProviders.take(3)
        if (providers.isEmpty()) {
            _headlines.value = emptyList()
            return
        }
        val lists = withContext(Dispatchers.Default) {
            providers.map { provider ->
                async { runCatching { newsRepository.headlines(provider, selection.topics, false) }.getOrDefault(emptyList()) }
            }.awaitAll()
        }
        _headlines.value = NewsMerge.interleave(lists).filter { !it.imageUrl.isNullOrBlank() }.take(4)
        newsLoadedAt = System.currentTimeMillis()
    }

    private companion object {
        const val STARTUP_DELAY_MS = 4_000L
        const val GAMES_REFRESH_MS = 5 * 60_000L
        const val NEWS_REFRESH_MS = 20 * 60_000L
    }
}
