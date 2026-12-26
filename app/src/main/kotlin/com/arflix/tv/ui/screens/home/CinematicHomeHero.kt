package com.arflix.tv.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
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
private const val CINEMATIC_OVERVIEW_LINES = 3

/** Genres named below the overview. */
private const val CINEMATIC_GENRES = 3

/** Fade-in of the hero's text when focus lands on another title. */
private const val CINEMATIC_HERO_FADE_MS = 220

private val CinematicLogoWidth = 300.dp
private val CinematicLogoHeight = 60.dp
/** Between the logo and the line of facts below it. */
internal val CinematicLogoGap = 9.dp
private val CinematicTitleMaxWidth = 640.dp
private val CinematicNetworkLogoHeight = 13.dp
/** About as wide as the open card below it, so the text stays clear of the picture's subject. */
private val CinematicOverviewMaxWidth = 400.dp
/**
 * The hero keeps this height whatever a title has to show, so the logo and the line below it stay
 * in one place while focus moves along a row: logo, info, three lines of overview
 * and the genres.
 */
private val CinematicHeroHeight = 160.dp

/** What the hero of the card Home with a hero background shows. */
@Immutable
internal data class CinematicHeroContent(
    val item: MediaItem?,
    val logoUrl: String?,
    val overview: String?
)

/**
 * The details of the focused title above the rows of the card Home with a hero background:
 * its logo, one short line of facts, the overview, and a quiet line with the network or studio and
 * the genres. Text only, laid out once per title; it fades in through its graphics layer.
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
            Spacer(Modifier.height(CinematicLogoGap))
            CinematicTitleInfo(item, content.overview, textWidth)
        }
    }
}

/**
 * What stands below a title's logo on the card Home with a hero background and on the TV details
 * page: one short line of facts, the overview, and the network or studio with the genres.
 */
@Composable
internal fun ColumnScope.CinematicTitleInfo(item: MediaItem, overview: String?, textWidth: Dp) {
    if (item.status?.startsWith("iptv:") == true) {
        if (item.subtitle.isNotBlank()) CinematicMetaText(AnnotatedString(item.subtitle), Modifier.widthIn(max = textWidth))
    } else if (item.status?.startsWith("collection:") != true) {
        // A service, genre or franchise is no title: its name says it all.
        CinematicMetaLine(item, textWidth)
    }
    val text = overview?.takeIf { it.isNotBlank() } ?: item.overview
    if (text.isNotBlank()) {
        HomeOverviewText(
            text = text,
            maxLines = CINEMATIC_OVERVIEW_LINES,
            maxWidth = CinematicOverviewMaxWidth,
            modifier = Modifier.padding(top = 5.dp)
        )
    }
    if (item.status?.startsWith("iptv:") != true && item.status?.startsWith("collection:") != true) {
        CinematicGenresLine(item)
    }
}

/** [wrapLongTitle] sets a title without a logo smaller, on two lines, when one line cuts it off. */
@Composable
internal fun CinematicHeroLogo(item: MediaItem, logoUrl: String?, wrapLongTitle: Boolean = false) {
    Box(Modifier.height(CinematicLogoHeight), contentAlignment = Alignment.BottomStart) {
        if (logoUrl.isNullOrBlank()) {
            val style = ArflixTypography.heroTitle.copy(
                fontFamily = InterHeadingFontFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                shadow = NetflixTextShadow
            )
            val measurer = rememberTextMeasurer(cacheSize = 0)
            val density = LocalDensity.current
            val wraps = wrapLongTitle && remember(item.title, style, density, measurer) {
                val width = with(density) { CinematicTitleMaxWidth.roundToPx() }
                measurer.measure(item.title, style, maxLines = 1, constraints = Constraints(maxWidth = width)).hasVisualOverflow
            }
            Text(
                text = item.title,
                style = if (wraps) style.copy(fontSize = 22.sp, lineHeight = 27.sp) else style,
                color = Color.White,
                maxLines = if (wraps) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = CinematicTitleMaxWidth)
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

/**
 * "IMDb 8.6  2021–2024 · 4 seasons [16]", or the runtime for a movie. No word for series or
 * movie, nor for ended or ongoing: the seasons and the years say so already.
 */
@Composable
private fun CinematicMetaLine(item: MediaItem, width: Dp) {
    val context = LocalContext.current
    val text = remember(item, context) {
        val parts = buildList {
            cinematicYears(item)?.let(::add)
            val seasons = heroSeasonCount(item).takeIf { item.mediaType == MediaType.TV }
            if (seasons != null) {
                add(context.resources.getQuantityString(R.plurals.home_hero_seasons, seasons, seasons))
            } else {
                item.duration.takeIf { it.isNotBlank() && it != "0m" }?.let(::add)
            }
        }
        buildAnnotatedString {
            parts.forEachIndexed { index, part ->
                if (index > 0) withStyle(SpanStyle(color = Color.White.copy(alpha = 0.45f))) { append("  ·  ") }
                append(part)
            }
        }
    }
    val inCinema = remember(item.mediaType, item.releaseDate) { isInCinema(item) }
    // The IMDb rating arrives with the title's details; kept per title so it never flickers away.
    var imdb by remember(item.id, item.mediaType) { mutableStateOf("") }
    LaunchedEffect(item.imdbRating) {
        if (parseRatingValue(item.imdbRating) > 0f) imdb = item.imdbRating
    }
    Row(
        modifier = Modifier.heightIn(min = 20.dp).widthIn(max = width),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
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
        }
        // Gives way first, so the age rating is never cut off.
        CinematicMetaText(text, Modifier.weight(1f, fill = false))
        item.contentRating?.takeIf { it.isNotBlank() }?.let { age ->
            CinematicMetaChip(
                age,
                Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
            )
        }
        if (inCinema) {
            CinematicMetaChip(
                stringResource(R.string.in_cinema),
                Modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun CinematicMetaChip(text: String, shape: Modifier) {
    Text(
        text = text,
        style = ArflixTypography.caption.copy(
            fontFamily = InterHeadingFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold
        ),
        color = Color.White.copy(alpha = 0.85f),
        maxLines = 1,
        modifier = shape.padding(horizontal = 5.dp, vertical = 1.dp)
    )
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
private fun CinematicMetaText(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ArflixTypography.caption.copy(
            fontFamily = InterHeadingFontFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.1.sp,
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

/**
 * A title's overview. A text that is too long stops after its last whole sentence when that fills at
 * least two lines, and only otherwise ends in an ellipsis, after a whole word.
 */
@Composable
internal fun HomeOverviewText(text: String, maxLines: Int, maxWidth: Dp, modifier: Modifier = Modifier) {
    val style = ArflixTypography.body.copy(
        fontSize = 11.5.sp,
        lineHeight = 15.5.sp,
        letterSpacing = 0.05.sp,
        shadow = NetflixTextShadow
    )
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val shown = remember(text, maxLines, maxWidth, style, density, measurer) {
        val width = with(density) { maxWidth.roundToPx() }
        val layout = measurer.measure(text, style, maxLines = maxLines, constraints = Constraints(maxWidth = width))
        if (!layout.hasVisualOverflow || layout.lineCount < 2) text
        else shortenOverview(text, atLeast = layout.getLineEnd(0), atMost = layout.getLineEnd(layout.lineCount - 1))
    }
    Text(
        text = shown,
        style = style,
        color = Color.White.copy(alpha = 0.86f),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.widthIn(max = maxWidth)
    )
}

/** Characters given up for the ellipsis, which is wider than one narrow letter. */
private const val ELLIPSIS_ROOM = 3

private val SentenceEnd = Regex("""[.!?]["'”’)\]]*(?=\s)|[。！？][」』”]*""")
private val Abbreviations = setOf("mr", "mrs", "ms", "dr", "st", "jr", "sr", "vs", "lt", "sgt", "capt", "col", "gen", "prof", "no")

/**
 * [text] up to its last sentence that ends between [atLeast] and [atMost], the first character that
 * no longer fits. Without such a sentence it stops after the last whole word that leaves room for an ellipsis.
 */
internal fun shortenOverview(text: String, atLeast: Int, atMost: Int): String {
    val end = SentenceEnd.findAll(text)
        .filter { it.range.last < atMost && it.range.last >= atLeast }
        .lastOrNull { match ->
            if (match.value[0] != '.') return@lastOrNull true
            val word = text.substring(0, match.range.first).takeLastWhile { !it.isWhitespace() }.trimStart('"', '“', '(', '\'')
            val next = text.substring(match.range.last + 1).trimStart().firstOrNull()
            // Not "Mr. Smith", "J. Doe", "U.S. agent" or "in... Hollywood".
            word.length > 1 && '.' !in word && word.lowercase() !in Abbreviations && next?.isLowerCase() != true
        }
    if (end != null) return text.substring(0, end.range.last + 1)
    val room = (atMost - ELLIPSIS_ROOM).coerceAtLeast(0)
    val space = text.lastIndexOf(' ', startIndex = room)
    // Languages written without spaces have no whole word to stop at.
    val cut = text.take(if (space >= atLeast) space else room)
    return cut.trimEnd { it.isWhitespace() || it in ",;:-–—" } + "…"
}

/** "HBO  Drama, Crime": a series' network as a logo, otherwise its name or a movie's studio, then the genres. */
@Composable
private fun CinematicGenresLine(item: MediaItem) {
    val context = LocalContext.current
    val networkLogo = item.networkLogo?.takeIf { it.isNotBlank() && item.mediaType == MediaType.TV }
    val maker = item.studio?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() && networkLogo == null }
    val genres = remember(item, context) {
        context.genreNames(item.mediaType, item.genreIds).take(CINEMATIC_GENRES).joinToString(", ")
    }
    if (networkLogo == null && maker == null && genres.isEmpty()) return
    Row(
        modifier = Modifier.padding(top = 4.dp).heightIn(min = 14.dp).widthIn(max = CinematicOverviewMaxWidth),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (networkLogo != null) {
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
                modifier = Modifier.height(CinematicNetworkLogoHeight).widthIn(max = 84.dp)
            )
        }
        if (maker != null || genres.isNotEmpty()) {
            Text(
                text = remember(maker, genres) {
                    buildAnnotatedString {
                        if (maker != null) {
                            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.5f))) { append(maker) }
                            if (genres.isNotEmpty()) append("   ")
                        }
                        append(genres)
                    }
                },
                style = ArflixTypography.caption.copy(fontSize = 11.sp, shadow = NetflixTextShadow),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Strength of a card Home's rows while another row has focus. */
private const val RESTING_ROW_STRENGTH = 0.6f

/**
 * Dims a row of the card Homes while another row has focus, so the chosen one stands out. The
 * strength is only read by the row's own layer: nothing is drawn again while it fades, and a row
 * kept as a texture stays one. Cards hardly overlap, so no extra buffer is needed either.
 */
@Composable
internal fun Modifier.dimRestingRow(resting: Boolean): Modifier {
    val strength = animateFloatAsState(
        if (resting) RESTING_ROW_STRENGTH else 1f,
        Motion.move(CINEMATIC_HERO_FADE_MS),
        label = "restingRow"
    )
    return graphicsLayer {
        alpha = strength.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/** A row's title on the card Home with a hero background: smaller than the hero's text above it. */
@Composable
internal fun CinematicRowTitle(text: String, modifier: Modifier = Modifier) {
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
        modifier = modifier
    )
}
