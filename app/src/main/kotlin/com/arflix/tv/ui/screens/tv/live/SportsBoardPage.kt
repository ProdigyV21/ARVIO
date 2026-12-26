package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.repository.SportsTeamBadges
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The cards as text, and the games behind them. */
private class SportsBoardGames(val view: String, val rows: List<SportsBoardRow>, val events: Map<String, SportsGuideEvent>)

/** The Sports page on TV: turns the games into cards and answers for what is pressed. */
@Composable
internal fun SportsBoardPage(
    /** Kept by the screen: a game that plays takes this page away, and it comes back as it was. */
    state: SportsBoardState,
    rows: List<SportsGuideRow>,
    view: String,
    pills: List<SportsBoardPill>,
    now: Long,
    loading: Boolean,
    /** Shown instead of games when there are none. */
    emptyText: String,
    remindedIds: Set<String>,
    formatTime: (Long) -> String,
    focusSignal: Int,
    active: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onPill: (String) -> Unit,
    onGame: (SportsGuideEvent) -> Unit,
    onDetails: (SportsGuideEvent) -> Unit,
    onOpenCategories: () -> Unit,
    onExitUp: () -> Unit,
    onTopFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val games by produceState<SportsBoardGames?>(null, rows, view, now, remindedIds) {
        value = withContext(Dispatchers.Default) { sportsBoardGames(context, rows, view, now, remindedIds, formatTime) }
    }
    val current = games
    val content = remember(current, pills, loading) {
        SportsBoardContent(current?.view ?: view, pills, current?.rows.orEmpty(), loading || current == null || current.rows.isEmpty() && rows.isNotEmpty())
    }
    val pill by rememberUpdatedState(onPill)
    val game by rememberUpdatedState(onGame)
    val details by rememberUpdatedState(onDetails)
    val categories by rememberUpdatedState(onOpenCategories)
    val exitUp by rememberUpdatedState(onExitUp)
    val top by rememberUpdatedState(onTopFocused)
    val hint = remember(context) { SportsHoldHint(context) }
    val actions = remember {
        SportsBoardActions(
            onPill = { pill(it) },
            onGame = { key -> games?.events?.get(key)?.let { game(it) } },
            onDetails = { key -> hint.learned(); games?.events?.get(key)?.let { details(it) } },
            onOpenCategories = { categories() },
            onExitUp = { exitUp() },
            onTop = { top() },
        )
    }
    val onCard by remember(state) { derivedStateOf { state.card() != null } }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val art = remember(context, density) { SportsBoardPictures(context.applicationContext, scope, with(density) { 24.dp.roundToPx() }) }
    Box(modifier.fillMaxSize()) {
        SportsBoard(state, content, art, actions, focusSignal, active, focusRequester, onFocused, Modifier.fillMaxSize())
        if (content.rows.isEmpty() && !content.loading) Text(emptyText, color = GuideColors.Time, fontFamily = LiveFontFamily,
            fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp).widthIn(max = 440.dp).testTag("sports-board-empty"))
        SportsHoldHintPill(hint, onGame = { active && onCard }, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
    }
}

private fun sportsBoardGames(
    context: Context, rows: List<SportsGuideRow>, view: String, now: Long, remindedIds: Set<String>, formatTime: (Long) -> String,
): SportsBoardGames {
    val events = HashMap<String, SportsGuideEvent>()
    val labels = SportsTimeLabels(context, now, formatTime)
    val boardRows = rows.map { row ->
        val keys = disambiguatedLazyKeys(row.events) { it.id }
        SportsBoardRow(
            id = row.id, title = row.title, count = row.total,
            big = row.id == SPORTS_ROW_LIVE || row.id == SPORTS_ROW_DAY_LIVE,
            cards = row.events.mapIndexed { index, event ->
                val key = "${row.id}|${keys[index]}"
                events[key] = event
                event.toBoardCard(key, now, labels.of(event), event.id in remindedIds, row.title)
            },
        )
    }
    return SportsBoardGames(view, boardRows, events)
}

internal fun SportsGuideEvent.toBoardCard(key: String, now: Long, time: String, reminded: Boolean, rowTitle: String): SportsBoardCard {
    val score = scoreLine(now)
    val names = if (channelOnly || isNetwork) null else matchupTeams()
    fun team(name: String, badge: String?, points: Int?) =
        SportsBoardTeam(name, badge, if (badge == null) sportsCountryFlag(name) else null, sport.name, points)
    return SportsBoardCard(
        key = key, time = time, live = isOnAir(now), channel = cardChannel(now),
        // In the row of the competition itself the title says it already.
        competition = competitionName()?.takeIf { !it.equals(rowTitle, ignoreCase = true) },
        teams = names?.let { (home, away) ->
            listOf(team(home, teamArtwork?.homeBadge, score?.home), team(away, teamArtwork?.awayBadge, score?.away))
        }.orEmpty(),
        title = displayTitle(), reminded = reminded,
    )
}

internal fun SportsGuideEvent.competitionName(): String? =
    (competition?.takeIf { it.isNotBlank() } ?: fixture?.league?.takeIf { it.isNotBlank() })?.let(::sportsLeagueName)

/** "English Premier League" is the Premier League to everyone, and only that fits on a card. */
internal fun sportsLeagueName(name: String): String =
    if (leaguesNamedAfterCountry.any { it.equals(name.trim(), ignoreCase = true) }) name.trim().substringAfter(' ') else name

private val leaguesNamedAfterCountry =
    listOf("English Premier League", "Spanish La Liga", "Italian Serie A", "German Bundesliga", "French Ligue 1", "Dutch Eredivisie")

/**
 * When a game is on, as short as it can be: "20:45" today, "Tomorrow 20:45", "Sat 20:45", "3 Jan 20:45".
 * A live game says when it began. Minutes since then would read as the minute of play, and are not.
 */
internal class SportsTimeLabels(private val context: Context, private val now: Long, private val formatTime: (Long) -> String) {
    private val zone = ZoneId.systemDefault()
    private val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
    private val date = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

    fun of(event: SportsGuideEvent): String {
        val start = event.programme.startUtcMillis
        if (event.isFinished()) return context.getString(R.string.sports_finished)
        if (event.isOnAir(now)) {
            val live = context.getString(R.string.live_badge_live)
            // Games known only from an add-on have no real start and end.
            val known = (event.fixture != null || event.programme.endUtcMillis > start) && now >= start && !event.channelOnly && !event.isNetwork
            return if (known) "$live · ${formatTime(start)}" else live
        }
        val time = formatTime(start)
        if (event.isScheduledNow(now)) return context.getString(R.string.sports_started_at, time)
        val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        return when (val ahead = ChronoUnit.DAYS.between(today, day)) {
            0L -> time
            1L -> "${context.getString(R.string.live_label_tomorrow)} $time"
            else -> "${day.format(if (ahead in 2..6) weekday else date)} $time"
        }
    }
}

/** Club badges and the colour that goes with them, as plain bitmaps for the drawn cards. */
private class SportsBoardPictures(private val context: Context, private val scope: CoroutineScope, private val sizePx: Int) : SportsBoardArt {
    private val crests = mutableStateMapOf<String, ImageBitmap>()
    private val colors = mutableStateMapOf<String, Color>()
    private val asked = HashSet<String>()
    private val gate = Semaphore(4)

    private fun key(team: SportsBoardTeam) = "${team.name}|${team.badge}"

    override fun crest(team: SportsBoardTeam): ImageBitmap? {
        crests[key(team)]?.let { return it }
        if (team.flag == null) ask("crest", team) { url -> loadGuideBitmap(context, url, sizePx, sizePx)?.let { crests[key(team)] = it } }
        return null
    }

    override fun color(team: SportsBoardTeam): Color {
        colors[key(team)]?.let { return it }
        ask("colour", team) { url ->
            // Very dark or washed-out badge colours read as grey; keep the steady one then.
            SportsTeamColors.load(context, url)?.takeIf { it.luminance() in 0.025f..0.8f }?.let {
                colors[key(team)] = it
                SportsTeamColors.store(team.name, it)
            }
        }
        return SportsTeamColors.forTeam(team.name) ?: sportsTeamFallbackColor(team.name)
    }

    private fun ask(what: String, team: SportsBoardTeam, load: suspend (String) -> Unit) {
        if (!asked.add("$what|${key(team)}")) return
        scope.launch {
            try {
                val url = team.badge ?: SportsTeamBadges.cached(team.name) ?: SportsTeamBadges.resolve(team.name, team.sport) ?: return@launch
                gate.withPermit { load(url) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The card keeps its initials.
            }
        }
    }
}
