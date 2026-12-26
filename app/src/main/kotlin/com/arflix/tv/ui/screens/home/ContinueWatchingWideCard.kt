package com.arflix.tv.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.components.CardClearLogo
import com.arflix.tv.ui.components.WatchedBadge
import com.arflix.tv.ui.components.timeRemainingBadgeLabel
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.util.Constants

/** Continue Watching cards are this many times the row's card height wide: three on a screen and a peek of the next. */
internal const val CONTINUE_CARD_WIDTH_FACTOR = 1.27f

/**
 * A Continue Watching card of the card Homes: the episode's own picture, the title's logo, which
 * episode it is and how long it still takes, above the progress bar. Its size never changes; the
 * row draws the focus ring.
 */
@Composable
internal fun ContinueWatchingWideCard(
    item: MediaItem,
    logoUrl: String?,
    artwork: Painter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ArvioFocusableSurface(
        modifier = modifier.fillMaxSize().testTag("netflix_card_${item.mediaType}_${item.id}"),
        shape = rememberArvioCardShape(ArvioSkin.radius.md),
        showRestBorder = true,
        focusedScale = 1f,
        animateFocus = false,
        enableSystemFocus = false,
        onClick = onClick
    ) { _ ->
        Image(artwork, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ContinueCardShade)
                .padding(start = 14.dp, end = 14.dp, bottom = 11.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            ContinueCardTitle(item, logoUrl)
            ContinueCardStatus(item, Modifier.padding(top = 7.dp))
            if (showsContinueProgress(item)) {
                Box(
                    Modifier
                        .padding(top = 7.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
                        .testTag("netflix_continue_progress_${item.mediaType}_${item.id}")
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(item.progress.coerceIn(0, 100) / 100f)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }
            }
        }
        if (item.isWatched) {
            WatchedBadge(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .testTag("netflix_watched_${item.mediaType}_${item.id}"),
                size = 18.dp
            )
        }
    }
}

private val ContinueCardShade = Brush.verticalGradient(
    0.35f to Color.Transparent,
    0.7f to Color.Black.copy(alpha = 0.5f),
    1f to Color.Black.copy(alpha = 0.86f)
)

/** Progress of the movie or episode itself, not of a series whose next episode has not been started. */
internal fun showsContinueProgress(item: MediaItem): Boolean =
    item.showPlaybackProgress && !item.isWatched && item.progress in 1 until Constants.WATCHED_THRESHOLD

@Composable
private fun ContinueCardTitle(item: MediaItem, logoUrl: String?) {
    var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
    Box(contentAlignment = Alignment.BottomStart) {
        if (!logoUrl.isNullOrBlank()) {
            CardClearLogo(url = logoUrl, width = 132.dp, height = 40.dp, onLoadedChanged = { logoLoaded = it })
        }
        if (!logoLoaded) {
            Text(
                text = item.title,
                style = ArflixTypography.sectionTitle.copy(
                    fontFamily = InterHeadingFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = NetflixTextShadow
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** "S2 • E4   The Title of It            23min left"; a movie only has the time. */
@Composable
private fun ContinueCardStatus(item: MediaItem, modifier: Modifier = Modifier) {
    val episode = item.nextEpisode.takeIf { item.mediaType == MediaType.TV && !item.isWatched }
    val marker = episode?.let {
        stringResource(
            R.string.component_season_episode_marker,
            it.displaySeason ?: it.seasonNumber,
            it.displayEpisode ?: it.episodeNumber
        )
    }
    val timeLeft = item.timeRemainingMinutes?.takeIf { it > 0 && !item.isWatched }
        ?.let { timeRemainingBadgeLabel(it, compact = false) }
    if (marker == null && timeLeft == null) return
    val style = ArflixTypography.caption.copy(
        fontFamily = InterHeadingFontFamily,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        shadow = NetflixTextShadow
    )
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (marker != null) {
            Text(marker, style = style, color = Color.White, maxLines = 1,
                modifier = Modifier.testTag("netflix_continue_episode_${item.mediaType}_${item.id}"))
            // The episode's name gives way first.
            Text(
                text = episode.name,
                style = style.copy(fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
        }
        if (timeLeft != null) {
            Text(timeLeft, style = style, color = Color.White.copy(alpha = 0.92f), maxLines = 1,
                modifier = Modifier.testTag("netflix_continue_status_${item.mediaType}_${item.id}"))
        }
        if (marker == null) Spacer(Modifier.weight(1f))
    }
}
