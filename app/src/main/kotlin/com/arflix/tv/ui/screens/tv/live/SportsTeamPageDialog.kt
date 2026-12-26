package com.arflix.tv.ui.screens.tv.live

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.arflix.tv.R
import com.arflix.tv.data.model.SportsFollow
import com.arflix.tv.data.model.SportsTeamGame
import com.arflix.tv.data.model.SportsTeamPage
import com.arflix.tv.data.model.SportsTeamStanding
import com.arflix.tv.data.model.aroundTeam
import com.arflix.tv.data.repository.SportsTeamPages
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Team pages: for each followed team its league table, next games and last
 * results, behind the "Team pages" entry of the Sports rail (or the phone pills).
 */

private val WinGreen = Color(0xFF34C759)
private val DrawGrey = Color(0xFF8E8E93)
private val LossRed = Color(0xFFFF453A)

private fun resultColor(result: String?) = when (result) { "W" -> WinGreen; "L" -> LossRed; else -> DrawGrey }

private fun SportsFollow.guideSport(): GuideSport? = sport?.let { runCatching { GuideSport.valueOf(it) }.getOrNull() }

private sealed interface TeamPageState {
    data object Loading : TeamPageState
    data class Ready(val page: SportsTeamPage) : TeamPageState
    data object Missing : TeamPageState
}

@Composable
internal fun SportsTeamPagesDialog(follows: List<SportsFollow>, onDismiss: () -> Unit) {
    val touch = com.arflix.tv.util.LocalDeviceType.current.isTouchDevice()
    val teams = remember(follows) { follows.filter { it.kind == SportsFollow.KIND_TEAM } }
    var selected by remember(teams) { mutableStateOf(teams.firstOrNull()) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(.72f)
        }
        val shown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { shown.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
        val initial = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            if (touch) return@LaunchedEffect
            withFrameNanos { }
            withFrameNanos { }
            runCatching { initial.requestFocus() }
        }
        Box(Modifier
            .graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 20.dp.toPx() }
            .fillMaxWidth(if (touch) .96f else .92f).fillMaxHeight(if (touch) .92f else .9f)
            .widthIn(max = 1100.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF181C20), Color(0xFF0C0E10))))
            .border(1.dp, Color.White.copy(alpha = .10f), RoundedCornerShape(20.dp))
            .testTag("sports-team-pages")) {
            if (teams.isEmpty()) {
                Text(stringResource(R.string.sports_team_none), color = LiveColors.FgDim, fontSize = 15.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 420.dp)
                        .focusRequester(initial).clickable(onClick = onDismiss))
                return@Box
            }
            if (touch) Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    teams.forEach { team ->
                        SportsTeamChip(team, team.key == selected?.key) { selected = team }
                    }
                }
                selected?.let { team ->
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                        SportsTeamPageBody(team, phone = true)
                    }
                }
            } else Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.width(250.dp).fillMaxHeight().background(Color.Black.copy(alpha = .22f)),
                    contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item {
                        Text(stringResource(R.string.sports_team_pages).uppercase(Locale.getDefault()), color = LiveColors.FgMute,
                            fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp))
                    }
                    itemsIndexed(teams, key = { _, team -> team.key }) { index, team ->
                        SportsTeamListItem(team, team.key == selected?.key,
                            Modifier.then(if (index == 0) Modifier.focusRequester(initial) else Modifier),
                            onFocus = { selected = team })
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 26.dp, vertical = 22.dp)) {
                    selected?.let { team -> SportsTeamPageBody(team, phone = false) }
                }
            }
        }
    }
}

@Composable
private fun SportsTeamListItem(team: SportsFollow, selected: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Color.White else if (selected) Color.White.copy(alpha = .10f) else Color.Transparent,
        tween(120), label = "sports-team-item")
    val mark by rememberSportsTeamMark(team.name, null, team.guideSport())
    Row(modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(bg)
        .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
        .clickable(onClick = onFocus).padding(horizontal = 10.dp).testTag("sports-team-item"),
        verticalAlignment = Alignment.CenterVertically) {
        SportsTeamMarkView(team.name, mark, 34.dp)
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(team.name, color = if (focused) Color(0xFF0B0B0D) else LiveColors.Fg, fontSize = 14.sp, lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            team.guideSport()?.let {
                Text(it.title, color = if (focused) Color(0xFF3A3A40) else LiveColors.FgMute, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SportsTeamChip(team: SportsFollow, selected: Boolean, onClick: () -> Unit) {
    val mark by rememberSportsTeamMark(team.name, null, team.guideSport())
    Row(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
        .background(if (selected) Color.White else Color.White.copy(alpha = .08f)).clickable(onClick = onClick)
        .padding(start = 6.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SportsTeamMarkView(team.name, mark, 28.dp)
        Text(team.name, color = if (selected) Color(0xFF0B0B0D) else LiveColors.Fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, modifier = Modifier.padding(start = 8.dp))
    }
}

/** A badge, a flag, or the team's initials in a ring. */
@Composable
private fun SportsTeamMarkView(name: String, mark: SportsTeamMark, size: Dp) {
    when (mark) {
        is SportsTeamMark.Badge -> SportsTeamBadge(name, mark.url, size, (size.value * 2.5f).toInt())
        is SportsTeamMark.Flag -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val flag = with(density) { (size * .8f).toSp() }
            Text(mark.emoji, fontSize = flag, lineHeight = flag, maxLines = 1, softWrap = false)
        }
        SportsTeamMark.None -> SportsTeamBadge(name, null, size, 64)
    }
}

@Composable
private fun SportsTeamPageBody(team: SportsFollow, phone: Boolean) {
    var state by remember(team.key) { mutableStateOf<TeamPageState>(TeamPageState.Loading) }
    LaunchedEffect(team.key) {
        // A short pause, so running down the team list does not fetch every team on the way.
        kotlinx.coroutines.delay(180)
        val page = try { SportsTeamPages.load(team.name, team.sport) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        state = if (page != null && page.found) TeamPageState.Ready(page) else TeamPageState.Missing
    }
    Crossfade(state, animationSpec = tween(200), label = "sports-team-page") { shown ->
        when (shown) {
            TeamPageState.Loading -> Column {
                SportsTeamHeader(team, null)
                Text(stringResource(R.string.sports_team_loading), color = LiveColors.FgMute, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
            }
            TeamPageState.Missing -> Column {
                SportsTeamHeader(team, null)
                Text(stringResource(R.string.sports_team_notfound), color = LiveColors.FgDim, fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp))
            }
            is TeamPageState.Ready -> Column(Modifier.testTag("sports-team-page")) {
                SportsTeamHeader(team, shown.page)
                Spacer(Modifier.height(18.dp))
                if (phone) {
                    SportsTeamUpcoming(shown.page)
                    Spacer(Modifier.height(18.dp))
                    SportsTeamResults(shown.page)
                    Spacer(Modifier.height(18.dp))
                    SportsTeamTable(shown.page, rows = 10)
                    Spacer(Modifier.height(24.dp))
                } else Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1.08f)) {
                        SportsTeamUpcoming(shown.page)
                        Spacer(Modifier.height(16.dp))
                        SportsTeamResults(shown.page)
                    }
                    Column(Modifier.weight(1f)) { SportsTeamTable(shown.page, rows = 8) }
                }
            }
        }
    }
}

@Composable
private fun SportsTeamHeader(team: SportsFollow, page: SportsTeamPage?) {
    val mark by rememberSportsTeamMark(team.name, page?.badge, team.guideSport())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(92.dp).drawWithCache {
            val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), radius = size.minDimension * .62f)
            onDrawBehind { drawRect(glow) }
        }, contentAlignment = Alignment.Center) {
            SportsTeamMarkView(team.name, mark, 76.dp)
        }
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(page?.name ?: team.name, color = LiveColors.Fg, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subtitle = listOfNotNull(page?.league, page?.country).joinToString(" · ").ifBlank { team.guideSport()?.let { stringResource(it.titleRes) }.orEmpty() }
            if (subtitle.isNotBlank()) Text(subtitle, color = LiveColors.FgDim, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            if (page != null) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                page.position?.let { row ->
                    SportsTeamStat(stringResource(R.string.sports_team_position), "#${row.rank}")
                    row.points?.let { SportsTeamStat(stringResource(R.string.sports_team_points), it.toString()) }
                }
                val form = page.form
                if (form.isNotEmpty()) Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    form.forEach { SportsResultTile(it, 24.dp) }
                }
            }
        }
    }
}

@Composable
private fun SportsTeamStat(label: String, value: String) {
    Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .08f))
        .border(1.dp, Color.White.copy(alpha = .08f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(Locale.getDefault()), color = LiveColors.FgMute, fontSize = 10.sp, letterSpacing = .8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = LiveColors.Fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun SportsResultTile(result: String, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(resultColor(result)), contentAlignment = Alignment.Center) {
        Text(result, color = Color.White, fontSize = (size.value * .46f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SportsTeamSectionTitle(text: String) {
    Text(text.uppercase(Locale.getDefault()), color = LiveColors.FgMute, fontSize = 11.sp, letterSpacing = 1.2.sp,
        fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

@Composable
private fun rememberTimeFormat(): DateTimeFormatter {
    val context = LocalContext.current
    return remember { DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", Locale.getDefault()) }
}

@Composable
private fun SportsTeamUpcoming(page: SportsTeamPage) {
    SportsTeamSectionTitle(stringResource(R.string.sports_team_upcoming))
    if (page.next.isEmpty()) {
        Text(stringResource(R.string.sports_team_nogames), color = LiveColors.FgDim, fontSize = 13.sp)
        return
    }
    val zone = remember { ZoneId.systemDefault() }
    val time = rememberTimeFormat()
    val sport = remember(page.sport) { page.sport?.let { GuideSport.fromText(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        page.next.take(5).forEachIndexed { index, game ->
            val at = Instant.ofEpochMilli(game.startsAt).atZone(zone)
            Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp))
                .background(if (index == 0) Color.White.copy(alpha = .09f) else Color.White.copy(alpha = .045f))
                .then(if (index == 0) Modifier.border(1.dp, Color.White.copy(alpha = .12f), RoundedCornerShape(12.dp)) else Modifier)
                .padding(horizontal = 12.dp).testTag("sports-team-next"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(78.dp)) {
                    Text(dayFormat.format(at), color = LiveColors.Fg, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(time.format(at), color = LiveColors.FgMute, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                }
                val opponentMark by rememberSportsTeamMark(game.opponent, game.opponentBadge, sport)
                SportsTeamMarkView(game.opponent, opponentMark, 30.dp)
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(game.opponent, color = LiveColors.Fg, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    game.league?.let { Text(it, color = LiveColors.FgMute, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Text(stringResource(if (game.home) R.string.sports_team_home else R.string.sports_team_away).uppercase(Locale.getDefault()),
                    color = LiveColors.FgDim, fontSize = 10.sp, letterSpacing = .8.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = .08f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun SportsTeamResults(page: SportsTeamPage) {
    if (page.last.isEmpty()) return
    SportsTeamSectionTitle(stringResource(R.string.sports_team_results))
    val sport = remember(page.sport) { page.sport?.let { GuideSport.fromText(it) } }
    // Oldest to newest, left to right, like a form guide.
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        page.last.take(5).reversed().forEach { game -> SportsResultCard(game, sport, Modifier.weight(1f)) }
    }
}

@Composable
private fun SportsResultCard(game: SportsTeamGame, sport: GuideSport?, modifier: Modifier) {
    val mark by rememberSportsTeamMark(game.opponent, game.opponentBadge, sport)
    val own = if (game.home) game.homeScore else game.awayScore
    val other = if (game.home) game.awayScore else game.homeScore
    Column(modifier.height(84.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .05f)).drawWithCache {
        val bar = 3.dp.toPx()
        val color = resultColor(game.result)
        onDrawBehind { drawRect(color, topLeft = Offset(0f, size.height - bar), size = androidx.compose.ui.geometry.Size(size.width, bar)) }
    }.padding(vertical = 8.dp).testTag("sports-team-result"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween) {
        SportsTeamMarkView(game.opponent, mark, 30.dp)
        Text(if (own != null && other != null) "$own–$other" else "–", color = LiveColors.Fg, fontSize = 15.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Bold, maxLines = 1)
        Text(game.result.orEmpty(), color = resultColor(game.result), fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SportsTeamTable(page: SportsTeamPage, rows: Int) {
    if (page.standings.isEmpty()) return
    SportsTeamSectionTitle(page.standingsTitle?.let(::sportsLeagueName) ?: stringResource(R.string.sports_team_standings))
    val shown = remember(page.standings, rows) { page.standings.aroundTeam(rows) }
    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .04f)).padding(vertical = 4.dp)) {
        SportsTableRow("#", null, null, stringResource(R.string.sports_team_played), stringResource(R.string.sports_team_diff),
            stringResource(R.string.sports_team_points), header = true, highlight = false)
        shown.forEach { row -> SportsStandingLine(row) }
    }
}

@Composable
private fun SportsStandingLine(row: SportsTeamStanding) {
    val diff = row.difference?.let { if (it > 0) "+$it" else it.toString() } ?: "–"
    SportsTableRow(row.rank.toString(), row.team, row.badge, row.played?.toString() ?: "–", diff, row.points?.toString() ?: "–",
        header = false, highlight = row.highlight)
}

@Composable
private fun SportsTableRow(rank: String, team: String?, badge: String?, played: String, diff: String, points: String, header: Boolean, highlight: Boolean) {
    val dim = if (header) LiveColors.FgMute else LiveColors.FgDim
    val strong = if (header) LiveColors.FgMute else LiveColors.Fg
    Row(Modifier.fillMaxWidth().height(if (header) 26.dp else 32.dp)
        .then(if (highlight) Modifier.background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = .16f), Color.White.copy(alpha = .06f)))) else Modifier)
        .drawWithCache {
            val bar = 3.dp.toPx()
            onDrawBehind { if (highlight) drawRect(Color.White, size = androidx.compose.ui.geometry.Size(bar, size.height)) }
        }
        .padding(horizontal = 12.dp).then(if (highlight) Modifier.testTag("sports-team-table-own") else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        val size = if (header) 10.sp else 13.sp
        val weight = if (header) FontWeight.Bold else if (highlight) FontWeight.Bold else FontWeight.Medium
        Text(rank, color = dim, fontSize = size, fontWeight = weight, modifier = Modifier.width(26.dp), maxLines = 1)
        if (team != null) {
            SportsTeamBadge(team, badge, 20.dp, 56)
            Text(team, color = strong, fontSize = size, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).weight(1f))
        } else Spacer(Modifier.weight(1f))
        Text(played, color = dim, fontSize = size, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.width(34.dp), maxLines = 1)
        Text(diff, color = dim, fontSize = size, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.width(42.dp), maxLines = 1)
        Text(points, color = strong, fontSize = size, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(40.dp), maxLines = 1)
    }
}
