package com.arflix.tv.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.util.isInCinema
import com.arflix.tv.util.parseRatingValue

/** Lines the hero's overview may take on the card Home with a hero background. */
private const val CINEMATIC_OVERVIEW_LINES = 2

/** Fade-in of the hero's text when focus lands on another title. */
private const val CINEMATIC_HERO_FADE_MS = 220

private val CinematicLogoWidth = 300.dp
private val CinematicLogoHeight = 60.dp
private val CinematicNetworkLogoHeight = 15.dp
private val CinematicOverviewMaxWidth = 480.dp
/**
 * The hero keeps this height whatever a title has to show, so the logo and the line below it stay
 * in one place while focus moves along a row: logo, info, two lines of overview and the facts.
 */
private val CinematicHeroHeight = 158.dp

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
 * its logo, one line with the rating, type, genres, runtime, years, age and status, the
 * overview, and a quiet line of facts (studio or network, budget, box office, seasons) from its TMDB details. Text only, laid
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
            modifier = modifier.heightIn(min = CinematicHeroHeight).graphicsLayer { this.alpha = alpha.value }
        ) {
            CinematicHeroLogo(item, content.logoUrl)
            Spacer(Modifier.height(9.dp))
            if (item.status?.startsWith("iptv:") == true) {
                if (item.subtitle.isNotBlank()) CinematicMetaText(item.subtitle, Modifier.widthIn(max = textWidth))
            } else if (item.status?.startsWith("collection:") != true) {
                // A service, genre or franchise is no title: its name says it all.
                CinematicMetaLine(item, textWidth)
            }
            val overview = content.overview?.takeIf { it.isNotBlank() } ?: item.overview
            if (overview.isNotBlank()) {
                Text(
                    text = overview,
                    style = ArflixTypography.body.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        shadow = NetflixTextShadow
                    ),
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = CINEMATIC_OVERVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 7.dp).widthIn(max = CinematicOverviewMaxWidth)
                )
            }
            CinematicFactsLine(item, content.showBudget, textWidth)
        }
    }
}

@Composable
private fun CinematicHeroLogo(item: MediaItem, logoUrl: String?) {
    Box(Modifier.height(CinematicLogoHeight), contentAlignment = Alignment.BottomStart) {
        if (logoUrl.isNullOrBlank()) {
            Text(
                text = item.title,
                style = ArflixTypography.heroTitle.copy(
                    fontFamily = InterHeadingFontFamily,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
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
            alignment = Alignment.BottomStart,
            modifier = Modifier.width(CinematicLogoWidth).height(CinematicLogoHeight)
        )
    }
}

/** The IMDb rating, "Series · Horror, Drama · 57m · 2021–2024 · 16", then the status (Ongoing, Ended, In cinema). */
@Composable
private fun CinematicMetaLine(item: MediaItem, width: Dp) {
    val context = LocalContext.current
    val text = remember(item, context) {
        buildList {
            add(context.getString(if (item.mediaType == MediaType.TV) R.string.series else R.string.movie))
            context.genreNames(item.mediaType, item.genreIds).take(2).joinToString(", ")
                .takeIf { it.isNotEmpty() }?.let(::add)
            item.duration.takeIf { it.isNotBlank() && it != "0m" }?.let(::add)
            cinematicYears(item)?.let(::add)
            item.contentRating?.takeIf { it.isNotBlank() }?.let(::add)
        }.joinToString("  ·  ")
    }
    val inCinema = remember(item.mediaType, item.releaseDate) { isInCinema(item) }
    val statusRes = when {
        item.mediaType == MediaType.TV && item.isOngoing -> R.string.ongoing
        item.mediaType == MediaType.TV && item.endYear != null -> R.string.home_hero_ended
        inCinema -> R.string.in_cinema
        else -> null
    }
    // The IMDb rating arrives with the title's details; kept per title so it never flickers away.
    var imdb by remember(item.id, item.mediaType) { mutableStateOf("") }
    LaunchedEffect(item.imdbRating) {
        if (parseRatingValue(item.imdbRating) > 0f) imdb = item.imdbRating
    }
    Row(
        modifier = Modifier.heightIn(min = 20.dp).widthIn(max = width),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        if (imdb.isNotEmpty()) {
            ImdbSvgRatingBadge(
                rating = imdb,
                imageLoader = context.imageLoader,
                ratingFontSize = 13,
                logoWidth = 28.dp,
                logoHeight = 14.dp,
                textShadow = NetflixTextShadow
            )
            Box(Modifier.width(1.dp).height(11.dp).background(Color.White.copy(alpha = 0.35f)))
        }
        // Gives way first, so the status is never cut off.
        CinematicMetaText(text, Modifier.weight(1f, fill = false))
        if (statusRes != null) {
            Text(
                text = stringResource(statusRes),
                style = ArflixTypography.caption.copy(fontFamily = InterHeadingFontFamily, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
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
private fun CinematicMetaText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ArflixTypography.caption.copy(
            fontFamily = InterHeadingFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            shadow = NetflixTextShadow
        ),
        color = Color.White.copy(alpha = 0.92f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Seasons, never [MediaItem.totalEpisodes]: a Continue Watching card counts its episodes there. */
internal fun heroSeasonCount(item: MediaItem): Int? = item.seasonCount?.takeIf { it > 0 }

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
                heroSeasonCount(item)?.let { add(seasonsLabel to it.toString()) }
            }
        }
    }
    if (facts.isEmpty() && networkLogo == null) return
    val text = remember(facts) {
        buildAnnotatedString {
            facts.forEachIndexed { index, (label, value) ->
                if (index > 0) append("     ")
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.5f))) { append(label) }
                append("  ")
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.72f), fontWeight = FontWeight.Medium)) { append(value) }
            }
        }
    }
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.75f), BlendMode.SrcIn),
                modifier = Modifier.height(CinematicNetworkLogoHeight).widthIn(max = 96.dp)
            )
        }
        if (facts.isNotEmpty()) {
            Text(
                text = text,
                style = ArflixTypography.caption.copy(fontSize = 11.5.sp, shadow = NetflixTextShadow),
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

/** Strength of a row's title on the card Home with a hero background while focus is elsewhere. */
private const val CINEMATIC_RESTING_TITLE_ALPHA = 0.5f

/**
 * A row's title on the card Home with a hero background: smaller than the hero's text above it, and
 * dimmed while another row has focus. Only the draw phase reads the fade.
 */
@Composable
internal fun CinematicRowTitle(text: String, isCurrentRow: Boolean, modifier: Modifier = Modifier) {
    val strength = animateFloatAsState(
        if (isCurrentRow) 1f else CINEMATIC_RESTING_TITLE_ALPHA,
        Motion.move(CINEMATIC_HERO_FADE_MS),
        label = "cinematicRowTitle"
    )
    Text(
        text = text,
        style = ArflixTypography.sectionTitle.copy(
            fontFamily = InterHeadingFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp,
            shadow = NetflixTextShadow
        ),
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer { alpha = strength.value }
    )
}
