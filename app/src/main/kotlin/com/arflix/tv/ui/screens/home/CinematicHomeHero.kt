package com.arflix.tv.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.components.ImdbSvgRatingBadge
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.util.isInCinema
import com.arflix.tv.util.parseRatingValue

/** Lines the hero's overview may take on the card Home with a hero background. */
private const val CINEMATIC_OVERVIEW_LINES = 3

/** Fade-in of the hero's text when focus lands on another title. */
private const val CINEMATIC_HERO_FADE_MS = 220

private val CinematicLogoWidth = 240.dp
private val CinematicLogoHeight = 42.dp
/** The type/genres/runtime line stays short instead of running across the screen. */
private val CinematicMetaMaxWidth = 440.dp
private val CinematicNetworkLogoHeight = 20.dp
private val CinematicOverviewMaxWidth = 520.dp

/** What the hero of the card Home with a hero background shows. */
@Immutable
internal data class CinematicHeroContent(
    val item: MediaItem?,
    val logoUrl: String?,
    val overview: String?,
    val showBudget: Boolean
)

/**
 * The details of the focused title above the rows of the card Home with a hero background:
 * its logo, type, genres, runtime and years, status and ratings, the overview, and a line of
 * facts (studio or network, budget, box office, seasons) from its TMDB details. Text only, laid
 * out once per title; it fades in through its graphics layer.
 */
@Composable
internal fun CinematicHomeHero(
    content: CinematicHeroContent,
    textWidth: Dp,
    modifier: Modifier = Modifier
) {
    val item = content.item?.takeUnless { it.isPlaceholder } ?: return
    key(item.mediaType, item.id) {
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) { alpha.animateTo(1f, Motion.enter(CINEMATIC_HERO_FADE_MS)) }
        Column(
            modifier = modifier.graphicsLayer { this.alpha = alpha.value },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CinematicHeroLogo(item, content.logoUrl)
            if (item.status?.startsWith("iptv:") == true) {
                if (item.subtitle.isNotBlank()) CinematicMetaText(item.subtitle)
            } else {
                CinematicMetaLine(item)
                CinematicStatusLine(item)
            }
            val overview = content.overview?.takeIf { it.isNotBlank() } ?: item.overview
            if (overview.isNotBlank()) {
                Text(
                    text = overview,
                    style = ArflixTypography.body.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        shadow = NetflixTextShadow
                    ),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = CINEMATIC_OVERVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = CinematicOverviewMaxWidth)
                )
            }
            CinematicFactsLine(item, content.showBudget, textWidth)
        }
    }
}

@Composable
private fun CinematicHeroLogo(item: MediaItem, logoUrl: String?) {
    Box(Modifier.height(CinematicLogoHeight), contentAlignment = Alignment.CenterStart) {
        if (logoUrl.isNullOrBlank()) {
            Text(
                text = item.title,
                style = ArflixTypography.heroTitle.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    shadow = NetflixTextShadow
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 640.dp)
            )
            return@Box
        }
        val context = LocalContext.current
        val density = LocalDensity.current
        val request = remember(logoUrl, density) {
            val w = with(density) { CinematicLogoWidth.roundToPx() }
            val h = with(density) { CinematicLogoHeight.roundToPx() }
            // Same key as the classic hero's logo, so a logo decoded there is reused here.
            val cacheKey = "$logoUrl|${w}x$h"
            ImageRequest.Builder(context)
                .data(logoUrl)
                .bitmapConfig(Bitmap.Config.ARGB_8888)
                .allowRgb565(false)
                .size(w, h)
                .precision(Precision.INEXACT)
                .memoryCacheKey(cacheKey)
                .placeholderMemoryCacheKey(cacheKey)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = item.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.width(CinematicLogoWidth).height(CinematicLogoHeight)
        )
    }
}

/** "Series • Horror, Drama • 57m • 2021–2024 • 16" */
@Composable
private fun CinematicMetaLine(item: MediaItem) {
    val context = LocalContext.current
    val text = remember(item, context) {
        buildList {
            add(context.getString(if (item.mediaType == MediaType.TV) R.string.series else R.string.movie))
            context.genreNames(item.mediaType, item.genreIds).take(2).joinToString(", ")
                .takeIf { it.isNotEmpty() }?.let(::add)
            item.duration.takeIf { it.isNotBlank() && it != "0m" }?.let(::add)
            cinematicYears(item)?.let(::add)
            item.contentRating?.takeIf { it.isNotBlank() }?.let(::add)
        }.joinToString("  •  ")
    }
    CinematicMetaText(text)
}

/** The years a title ran: "2021", "2021–" while a series runs, "2008–2013" once it ended. */
internal fun cinematicYears(item: MediaItem): String? {
    val start = item.year.takeIf { it.length == 4 } ?: item.releaseDate?.takeLast(4)?.takeIf { it.all(Char::isDigit) }
        ?: return null
    if (item.mediaType != MediaType.TV) return start
    val end = item.endYear?.takeIf { it.length == 4 }
    return when {
        item.isOngoing -> "$start–"
        end != null && end != start -> "$start–$end"
        else -> start
    }
}

@Composable
private fun CinematicMetaText(text: String) {
    Text(
        text = text,
        style = ArflixTypography.caption.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            shadow = NetflixTextShadow
        ),
        color = Color.White.copy(alpha = 0.88f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = CinematicMetaMaxWidth)
    )
}

/** Status pill (Ongoing, Ended, In cinema), then the IMDb rating. */
@Composable
private fun CinematicStatusLine(item: MediaItem) {
    val context = LocalContext.current
    val inCinema = remember(item.mediaType, item.releaseDate) { isInCinema(item) }
    val statusRes = when {
        item.mediaType == MediaType.TV && item.isOngoing -> R.string.ongoing
        item.mediaType == MediaType.TV && item.endYear != null -> R.string.home_hero_ended
        inCinema -> R.string.in_cinema
        else -> null
    }
    val status = statusRes?.let { stringResource(it) }
    // The IMDb rating arrives with the title's details; kept per title so it never flickers away.
    var imdb by remember(item.id, item.mediaType) { mutableStateOf("") }
    LaunchedEffect(item.imdbRating) {
        if (parseRatingValue(item.imdbRating) > 0f) imdb = item.imdbRating
    }
    if (status == null && imdb.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (status != null) {
            Box(
                Modifier
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = status.uppercase(),
                    style = ArflixTypography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                    color = Color.White
                )
            }
        }
        if (imdb.isNotEmpty()) {
            ImdbSvgRatingBadge(
                rating = imdb,
                imageLoader = context.imageLoader,
                ratingFontSize = 13,
                logoWidth = 30.dp,
                logoHeight = 15.dp,
                textShadow = NetflixTextShadow
            )
        }
    }
}

/** "Studio A24   Budget $30M   Box office $95M" or "Network HBO   Seasons 4". */
@Composable
private fun CinematicFactsLine(item: MediaItem, showBudget: Boolean, width: Dp) {
    val studioLabel = stringResource(if (item.mediaType == MediaType.TV) R.string.network else R.string.home_hero_studio)
    val budgetLabel = stringResource(R.string.budget)
    val boxOfficeLabel = stringResource(R.string.home_hero_box_office)
    val seasonsLabel = stringResource(R.string.seasons)
    // A series shows its TV network as a logo (white, like the clear logos), then needs no
    // network text. Movies keep the studio as text.
    val networkLogo = item.networkLogo?.takeIf { it.isNotBlank() && item.mediaType == MediaType.TV }
    val facts = remember(item, showBudget, studioLabel, budgetLabel, boxOfficeLabel, seasonsLabel) {
        buildList {
            item.studio?.takeIf { it.isNotBlank() && !(networkLogo != null && item.mediaType == MediaType.TV) }
                ?.let { add(studioLabel to it) }
            if (item.mediaType == MediaType.MOVIE) {
                if (showBudget) item.budget?.takeIf { it > 0L }?.let { add(budgetLabel to formatMoneyCompact(it)) }
                item.revenue?.takeIf { it > 0L }?.let { add(boxOfficeLabel to formatMoneyCompact(it)) }
            } else {
                item.totalEpisodes?.takeIf { it > 0 }?.let { add(seasonsLabel to it.toString()) }
            }
        }
    }
    if (facts.isEmpty() && networkLogo == null) return
    val text = remember(facts) {
        buildAnnotatedString {
            facts.forEachIndexed { index, (label, value) ->
                if (index > 0) append("     ")
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.6f))) { append(label) }
                append("  ")
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(value) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (networkLogo != null) {
            val context = LocalContext.current
            val request = remember(networkLogo, context) {
                ImageRequest.Builder(context)
                    .data(networkLogo)
                    .bitmapConfig(Bitmap.Config.ARGB_8888)
                    .allowRgb565(false)
                    .build()
            }
            AsyncImage(
                model = request,
                imageLoader = context.imageLoader,
                contentDescription = item.studio,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                // Network logos come in any colour, many dark: draw them white on the dark hero.
                colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcIn),
                modifier = Modifier.height(CinematicNetworkLogoHeight).widthIn(max = 96.dp)
            )
        }
        if (facts.isNotEmpty()) {
            Text(
                text = text,
                style = ArflixTypography.caption.copy(fontSize = 13.sp, shadow = NetflixTextShadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = width)
            )
        }
    }
}

/** "$200M", "$1.2B", "$850K". */
internal fun formatMoneyCompact(amount: Long): String = when {
    amount >= 1_000_000_000L -> "$" + trimDecimal(amount / 1_000_000_000.0) + "B"
    amount >= 1_000_000L -> "$" + trimDecimal(amount / 1_000_000.0) + "M"
    amount >= 1_000L -> "$" + (amount / 1_000L) + "K"
    else -> "$$amount"
}

private fun trimDecimal(value: Double): String {
    val rounded = Math.round(value * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
