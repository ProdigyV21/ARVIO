package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import kotlinx.coroutines.delay

/** The top of a game's window on TV: both teams with their crest, and the score or the time between them. */
@Composable
internal fun SportsGameSheetHeader(event: SportsGuideEvent, now: Long, time: String, modifier: Modifier = Modifier) {
    val teams = remember(event.id, event.title) { if (event.channelOnly || event.isNetwork) null else event.matchupTeams() }
    val round = event.fixture?.round?.takeIf { it.isNotBlank() && it != "0" }?.let { stringResource(R.string.live_sports_round, it) }
    val about = listOfNotNull(event.competitionName() ?: stringResource(event.sport.titleRes), event.fixture?.venue?.takeIf { it.isNotBlank() }, round)
        .joinToString("  ·  ")
    val live = event.isOnAir(now)
    if (teams == null) {
        Column(modifier.fillMaxWidth().padding(24.dp, 20.dp, 24.dp, 4.dp)) {
            SheetText(about, 11.5f, GuideColors.Time)
            SheetText(event.displayTitle(), 20f, GuideColors.Text, FontWeight.Bold, Modifier.padding(vertical = 5.dp), lines = 2)
            SheetTime(time, live)
        }
        return
    }
    val (home, away) = teams
    val homeMark by rememberSportsTeamMark(home, event.teamArtwork?.homeBadge, event.sport)
    val awayMark by rememberSportsTeamMark(away, event.teamArtwork?.awayBadge, event.sport)
    val homeColor = rememberSportsTeamColor(home, (homeMark as? SportsTeamMark.Badge)?.url)
    val awayColor = rememberSportsTeamColor(away, (awayMark as? SportsTeamMark.Badge)?.url, avoid = remember(home) { sportsTeamFallbackColor(home) })
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val score = event.scoreLine(now)
    Column(
        modifier.fillMaxWidth().drawBehind {
            // The same team colours as the large card, one from each side.
            val left = (if (rtl) awayColor else homeColor).value
            val right = (if (rtl) homeColor else awayColor).value
            val clear = SportsBoardColors.Card.copy(alpha = 0f)
            drawRect(Brush.horizontalGradient(0f to left.copy(alpha = .42f), .42f to clear, .58f to clear, 1f to right.copy(alpha = .42f)))
            drawRect(Brush.verticalGradient(.45f to clear, 1f to SportsBoardColors.Card))
        }.padding(24.dp, 18.dp, 24.dp, 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SheetText(about, 11.5f, GuideColors.Time)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SheetText(home, 17f, GuideColors.Text, FontWeight.Bold, Modifier.weight(1f), lines = 2, align = TextAlign.End)
            SheetCrest(home, homeMark, Modifier.padding(horizontal = 14.dp))
            Column(Modifier.width(112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (score != null) SheetText(score.text(), 25f, Color.White, FontWeight.Bold)
                SheetTime(time, live)
            }
            SheetCrest(away, awayMark, Modifier.padding(horizontal = 14.dp))
            SheetText(away, 17f, GuideColors.Text, FontWeight.Bold, Modifier.weight(1f), lines = 2)
        }
    }
}

@Composable
private fun SheetText(text: String, size: Float, color: Color, weight: FontWeight = FontWeight.Medium, modifier: Modifier = Modifier,
    lines: Int = 1, align: TextAlign? = null) {
    Text(text, color = color, fontFamily = LiveFontFamily, fontSize = size.sp, lineHeight = (size * 1.25f).sp, fontWeight = weight,
        maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = modifier)
}

@Composable
private fun SheetTime(time: String, live: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (live) Box(Modifier.padding(end = 6.dp).size(6.dp).background(SportsBoardColors.Live, CircleShape))
        SheetText(time, 12f, GuideColors.Text, FontWeight.SemiBold)
    }
}

@Composable
private fun SheetCrest(name: String, mark: SportsTeamMark, modifier: Modifier) {
    Box(modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (mark is SportsTeamMark.Flag) {
            val size = with(LocalDensity.current) { 34.dp.toSp() }
            Text(mark.emoji, fontSize = size, lineHeight = size, maxLines = 1, softWrap = false)
        } else SportsTeamBadge(name, (mark as? SportsTeamMark.Badge)?.url, 44.dp, 128)
    }
}

/** Everything else the viewer can do with the game, as one quiet list beside its channels. */
@Composable
internal fun SportsGameSheetActions(actions: List<SportsHeroAction>, firstFocus: FocusRequester?, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        actions.forEachIndexed { index, action ->
            key(action.key) {
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (index == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                        .clip(RoundedCornerShape(8.dp))
                        .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                        .background(if (focused) Color.White.copy(alpha = .12f) else Color.Transparent)
                        .onFocusChanged { focused = it.isFocused }
                        .testTag("sports-sheet-${action.key}")
                        .clickable(onClick = action.onClick)
                        .heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon, null, tint = if (action.active) Color.White else GuideColors.Time, modifier = Modifier.size(17.dp))
                    SheetText(action.label, 12.5f, GuideColors.Text, if (action.active) FontWeight.SemiBold else FontWeight.Medium,
                        // Some languages put the verb last: a cut off name would hide what the button does.
                        Modifier.padding(start = 10.dp), lines = 2)
                }
            }
        }
    }
}

/** Says what holding OK does, the first visits, until the viewer has done it once. */
internal class SportsHoldHint(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sports_board_hint", Context.MODE_PRIVATE)
    private var visits by mutableIntStateOf(prefs.getInt(VISITS, 0))

    val wanted: Boolean get() = visits < MAX_VISITS

    fun seen() = save(visits + 1)

    fun learned() { if (wanted) save(MAX_VISITS) }

    private fun save(count: Int) {
        visits = count
        prefs.edit().putInt(VISITS, count).apply()
    }

    private companion object {
        const val VISITS = "visits"
        const val MAX_VISITS = 6
    }
}

@Composable
internal fun SportsHoldHintPill(hint: SportsHoldHint, onGame: () -> Boolean, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (!hint.wanted) return@LaunchedEffect
        delay(1_200L)
        shown = true
        delay(9_000L)
        shown = false
        if (hint.wanted) hint.seen()
    }
    val alpha by animateFloatAsState(if (shown && hint.wanted && onGame()) 1f else 0f, tween(220), label = "sports-hold-hint")
    if (alpha == 0f) return
    Text(
        stringResource(R.string.sports_hold_ok_hint), color = GuideColors.Text, fontFamily = LiveFontFamily, fontSize = 12.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer { this.alpha = alpha }.clip(CircleShape).background(SportsBoardColors.PillOn)
            .padding(horizontal = 16.dp, vertical = 8.dp).testTag("sports-hold-hint"),
    )
}
