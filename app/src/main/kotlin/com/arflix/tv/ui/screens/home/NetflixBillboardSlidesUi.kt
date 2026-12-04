package com.arflix.tv.ui.screens.home

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.news.NewsArticle
import com.arflix.tv.data.news.NewsProviders
import com.arflix.tv.ui.theme.ArflixTypography
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val NetflixLiveRed = Color(0xFFE50914)

@Composable
internal fun netflixBillboardKindLabel(kind: HomeBillboardKind): String = stringResource(
    when (kind) {
        HomeBillboardKind.CONTINUE -> R.string.continue_watching
        HomeBillboardKind.TEAM -> R.string.home_billboard_kind_team
        HomeBillboardKind.NEWS -> R.string.home_billboard_kind_news
        HomeBillboardKind.NEW_EPISODE -> R.string.home_billboard_kind_new_episode
        HomeBillboardKind.WATCHLIST -> R.string.home_billboard_kind_watchlist
        HomeBillboardKind.POPULAR -> R.string.home_billboard_kind_popular
    }
)

/** The small caps line above the title that says why this slide is here. */
@Composable
internal fun NetflixBillboardKindLabel(kind: HomeBillboardKind) {
    Text(
        text = netflixBillboardKindLabel(kind).uppercase(),
        style = ArflixTypography.label.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
            shadow = NetflixTextShadow
        ),
        color = Color.White.copy(alpha = 0.86f),
        maxLines = 1
    )
}

@Composable
internal fun NetflixBillboardProgress(fraction: Float) {
    Box(
        Modifier
            .width(240.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.3f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(NetflixLiveRed)
        )
    }
}

@Composable
internal fun netflixBillboardPrimaryLabel(slide: NetflixBillboardSlide, item: MediaItem): String {
    val episode = item.nextEpisode
    return when {
        slide.kind == HomeBillboardKind.NEW_EPISODE -> stringResource(R.string.home_more_info)
        slide.kind == HomeBillboardKind.CONTINUE && episode != null -> stringResource(
            R.string.continue_season_episode,
            episode.displaySeason ?: episode.seasonNumber,
            episode.displayEpisode ?: episode.episodeNumber
        )
        slide.kind == HomeBillboardKind.CONTINUE -> stringResource(R.string.home_billboard_continue)
        else -> stringResource(R.string.play)
    }
}

/** The slide's one button, and (while the billboard has focus) the keys that do the rest. */
@Composable
internal fun NetflixBillboardSlideActions(
    primaryLabel: String,
    isFocused: Boolean,
    browsable: Boolean,
    hasTrailer: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.PlayArrow
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NetflixBillboardButton(
            label = primaryLabel,
            icon = { tint -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp)) },
            highlighted = true
        )
        val hints = buildList {
            if (browsable) add(stringResource(R.string.home_billboard_hint_browse))
            if (hasTrailer) {
                add(stringResource(R.string.home_billboard_hint_info))
                add(stringResource(R.string.home_billboard_hint_trailer))
            }
        }
        if (hints.isNotEmpty()) {
            Text(
                text = hints.joinToString("   ·   "),
                style = ArflixTypography.label.copy(fontSize = 13.sp, shadow = NetflixTextShadow),
                color = Color.White.copy(alpha = if (isFocused) 0.78f else 0f),
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun NetflixBillboardDots(count: Int, selected: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            Box(
                Modifier
                    .height(6.dp)
                    .width(if (index == selected) 18.dp else 6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (index == selected) 0.95f else 0.38f))
            )
        }
    }
}

/** "Today 21:00", "Tomorrow 14:30", or the date for later games. */
@Composable
private fun kickOffLabel(startsAt: Long, clockFormat: String): String {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(startsAt).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    // The profile's clock setting, as on the Sports page.
    val time = remember(startsAt, clockFormat) {
        java.text.SimpleDateFormat(if (clockFormat == "12h") "h:mm a" else "HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(startsAt))
    }
    return when (day) {
        today -> stringResource(R.string.home_billboard_today_at, time)
        today.plusDays(1) -> stringResource(R.string.home_billboard_tomorrow_at, time)
        else -> DateUtils.formatDateTime(context, startsAt, DateUtils.FORMAT_SHOW_DATE) + " " + time
    }
}

@Composable
internal fun NetflixBillboardGameInfo(game: HomeBillboardGame, isFocused: Boolean, browsable: Boolean, clockFormat: String, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val live = game.isLive(now)
    val event = game.event
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NetflixBillboardKindLabel(HomeBillboardKind.TEAM)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf(event.homeBadge, event.awayBadge).forEachIndexed { index, badge ->
                if (index == 1) {
                    val fixture = event.fixture
                    val score = if (live && fixture?.homeScore != null && fixture.awayScore != null) {
                        "${fixture.homeScore} – ${fixture.awayScore}"
                    } else "vs"
                    Text(
                        text = score,
                        style = ArflixTypography.heroTitle.copy(fontSize = if (score == "vs") 22.sp else 34.sp, fontWeight = FontWeight.Black, shadow = NetflixTextShadow),
                        color = Color.White
                    )
                }
                if (!badge.isNullOrBlank()) {
                    AsyncImage(model = badge, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(64.dp))
                }
            }
        }
        Text(
            text = game.title,
            style = ArflixTypography.heroTitle.copy(fontSize = 32.sp, fontWeight = FontWeight.Black, shadow = NetflixTextShadow),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (live) {
                Text(
                    text = stringResource(R.string.home_billboard_live),
                    style = ArflixTypography.label.copy(fontSize = 13.sp, fontWeight = FontWeight.Black),
                    color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(NetflixLiveRed).padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            val meta = listOfNotNull(
                event.fixture?.league?.takeIf { it.isNotBlank() },
                event.startsAt?.takeIf { !live }?.let { kickOffLabel(it, clockFormat) }
            ).joinToString("  •  ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = ArflixTypography.body.copy(fontSize = 15.sp, shadow = NetflixTextShadow),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        NetflixBillboardSlideActions(
            // A reminder's channel plays the game itself; without one the Sports page opens.
            primaryLabel = stringResource(when {
                game.channelIds.isEmpty() -> R.string.home_billboard_open_sports
                live -> R.string.home_billboard_watch_live
                else -> R.string.home_billboard_watch
            }),
            isFocused = isFocused,
            browsable = browsable,
            hasTrailer = false,
            icon = if (live) Icons.Filled.LiveTv else Icons.Filled.SportsSoccer
        )
    }
}

@Composable
internal fun NetflixBillboardNewsInfo(article: NewsArticle, isFocused: Boolean, browsable: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NetflixBillboardKindLabel(HomeBillboardKind.NEWS)
        Text(
            text = article.title,
            style = ArflixTypography.heroTitle.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, shadow = NetflixTextShadow),
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        val meta = remember(article.providerId, article.publishedAt) {
            listOfNotNull(
                NewsProviders.presets.firstOrNull { it.id == article.providerId }?.name,
                article.publishedAt?.let {
                    DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                }
            ).joinToString("  •  ")
        }
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = ArflixTypography.body.copy(fontSize = 15.sp, shadow = NetflixTextShadow),
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 1
            )
        }
        val summary = remember(article.summary, context) { netflixShortOverview(context.cleanOverviewText(article.summary)) }
        if (summary.isNotBlank()) {
            Text(
                text = summary,
                style = ArflixTypography.body.copy(fontSize = 15.sp, lineHeight = 21.sp, shadow = NetflixTextShadow),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        NetflixBillboardSlideActions(
            primaryLabel = stringResource(R.string.home_billboard_read),
            isFocused = isFocused,
            browsable = browsable,
            hasTrailer = false,
            icon = Icons.AutoMirrored.Filled.Article
        )
    }
}
