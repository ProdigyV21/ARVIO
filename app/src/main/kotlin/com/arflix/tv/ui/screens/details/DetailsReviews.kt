package com.arflix.tv.ui.screens.details

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.Episode
import com.arflix.tv.data.model.Review
import com.arflix.tv.data.model.ReviewPage
import com.arflix.tv.data.model.ReviewSummary
import com.arflix.tv.data.repository.reviewParts
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.focus.FocusSection
import com.arflix.tv.ui.focus.TvPivotScroll
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.ui.theme.animateFocusScale
import com.arflix.tv.util.LocalAppLanguage
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.appLocale
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** An episode whose reviews can be read: shown in the numbering of the season row, looked up in TMDB's. */
@Immutable
data class ReviewEpisode(val season: Int, val episode: Int, val tmdbSeason: Int, val tmdbEpisode: Int)

internal fun Episode.forReviews() = ReviewEpisode(seasonNumber, episodeNumber, tmdbSeasonNumber, tmdbEpisodeNumber)

@Immutable
data class ReviewsState(
    /** What is shown now: the reviews of the title, or those of [episode]. */
    val page: ReviewPage = ReviewPage(),
    val titlePage: ReviewPage = ReviewPage(),
    val episode: ReviewEpisode? = null,
    val isLoading: Boolean = false,
    val isTranslating: Boolean = false
) {
    /** Without reviews of the title itself the whole section stays away. */
    val isVisible: Boolean get() = titlePage.reviews.isNotEmpty()

    /** The page with its translation; it isn't asked for twice, so null keeps the original. */
    internal fun withTranslation(translated: ReviewPage?): ReviewsState {
        val done = (translated?.takeIf { it.reviews.isNotEmpty() } ?: page).copy(canTranslate = false)
        return copy(page = done, titlePage = if (episode == null) done else titlePage, isTranslating = false)
    }
}

/** Everything the details page needs to draw the reviews. */
@Immutable
internal data class DetailsReviews(
    val state: ReviewsState = ReviewsState(),
    /** Episodes to choose from next to the whole series; none for a film. */
    val episodes: List<ReviewEpisode> = emptyList(),
    val scopeIndex: Int = 0,
    val onScope: (ReviewEpisode?) -> Unit = {},
    val onOpen: (Int) -> Unit = {},
    val onSeen: () -> Unit = {}
) {
    val scopeCount: Int get() = if (state.isVisible && episodes.isNotEmpty()) episodes.size + 1 else 0
}

private val TvCardWidth = 380.dp
private val TvCardHeight = 178.dp
private val Good = Color(0xFF3ECF8E)
private val Mixed = Color(0xFFE8B33A)
private val Bad = Color(0xFFE5675F)

@VisibleForTesting
internal fun reviewScoreColor(rating: Float): Color = when {
    rating >= 7f -> Good
    rating >= 5f -> Mixed
    else -> Bad
}

@Composable
internal fun DetailsReviewRail(
    reviews: DetailsReviews,
    reviewIndex: Int,
    focusSectionForUi: FocusSection?,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp
) {
    val state = reviews.state
    val rowState = rememberLazyListState()
    LaunchedEffect(state.episode) { rowState.scrollToItem(0) }
    HomeStyleRowAutoScroll(
        rowState = rowState,
        isCurrentRow = focusSectionForUi == FocusSection.REVIEWS,
        focusedItemIndex = reviewIndex,
        totalItems = state.page.reviews.size,
        itemWidth = TvCardWidth,
        itemSpacing = 16.dp
    )

    Column {
        Row(
            modifier = Modifier.padding(start = contentStartPadding, bottom = 10.dp).heightIn(min = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitle(14)
            if (reviews.scopeCount > 0) {
                Spacer(Modifier.width(4.dp))
                (listOf(null) + reviews.episodes).forEachIndexed { index, episode ->
                    ScopeChip(
                        episode = episode,
                        isSelected = state.episode == episode,
                        isFocused = focusSectionForUi == FocusSection.REVIEW_SCOPE && reviews.scopeIndex == index,
                        onClick = { reviews.onScope(episode) }
                    )
                }
            }
            if (state.isTranslating) TranslatingLabel()
        }
        ReviewOverview(
            page = state.page,
            stacked = false,
            modifier = Modifier.padding(start = contentStartPadding, end = 36.dp, bottom = 4.dp)
        )
        if (state.page.reviews.isEmpty()) {
            EmptyReviews(state.isLoading, Modifier.padding(start = contentStartPadding, top = 14.dp, bottom = 14.dp).height(TvCardHeight))
            return@Column
        }
        TvPivotScroll { LazyRow(
            state = rowState,
            modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
            contentPadding = PaddingValues(
                start = contentStartPadding,
                end = lockedDetailsRailEndPadding(
                    itemWidth = TvCardWidth,
                    startPadding = contentStartPadding,
                    outerStartPadding = contentOuterStartPadding,
                    minimum = 350.dp
                ),
                top = 14.dp,
                bottom = 14.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(
                state.page.reviews,
                key = { index, review -> "${review.id}_$index" },
                contentType = { _, _ -> "DetailsScreen.reviews" },
            ) { index, review ->
                ReviewCard(
                    review = review,
                    isFocused = focusSectionForUi == FocusSection.REVIEWS && index == reviewIndex,
                    modifier = Modifier.width(TvCardWidth).height(TvCardHeight),
                    onClick = { reviews.onOpen(index) }
                )
            }
        } }
    }
}

@Composable
internal fun MobileReviews(reviews: DetailsReviews, reviewIndex: Int) {
    val state = reviews.state
    if (!state.isVisible) return
    val rowState = rememberLazyListState()
    // The reader can end on another review than it began with.
    LaunchedEffect(reviewIndex, state.episode) { rowState.scrollToItem(reviewIndex) }
    var contentHeight by remember { mutableIntStateOf(0) }
    val loadingHeight = with(LocalDensity.current) { contentHeight.toDp() }
    Column(
        Modifier.fillMaxWidth().testTag("mobile_reviews").onGloballyPositioned { place ->
            if (place.boundsInWindow().height > 0f) reviews.onSeen()
        }
    ) {
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitle(15)
            if (state.isTranslating) TranslatingLabel()
        }
        Spacer(Modifier.height(10.dp))
        if (reviews.scopeCount > 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                itemsIndexed(listOf(null) + reviews.episodes, key = { _, episode -> episode?.let { "${it.season}_${it.episode}" } ?: "series" }) { _, episode ->
                    ScopeChip(episode, isSelected = state.episode == episode, isFocused = false, touch = true) { reviews.onScope(episode) }
                }
            }
        }
        // As high as it was while other reviews load, or the page would jump up.
        Column(
            Modifier
                .onSizeChanged { if (!state.isLoading) contentHeight = it.height }
                .heightIn(min = if (state.isLoading) loadingHeight else 0.dp)
        ) {
            ReviewOverview(state.page, stacked = true, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            if (state.page.reviews.isEmpty()) {
                EmptyReviews(state.isLoading, Modifier.padding(horizontal = 16.dp).height(96.dp))
                return@Column
            }
            LazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    state.page.reviews,
                    key = { index, review -> "mob_review_${review.id}_$index" },
                    contentType = { _, _ -> "review" }
                ) { index, review ->
                    ReviewCard(
                        review = review,
                        isFocused = false,
                        modifier = Modifier.width(300.dp).height(166.dp),
                        onClick = { reviews.onOpen(index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(size: Int) = Text(
    text = stringResource(R.string.reviews),
    style = ArvioSkin.typography.sectionTitle.copy(fontSize = size.sp, fontWeight = FontWeight.Bold),
    color = Color.White.copy(alpha = 0.9f)
)

@Composable
private fun TranslatingLabel() = Text(
    text = stringResource(R.string.reviews_translating),
    style = ArvioSkin.typography.caption.copy(fontSize = 12.sp),
    color = Color.White.copy(alpha = 0.6f)
)

@Composable
private fun ScopeChip(
    episode: ReviewEpisode?,
    isSelected: Boolean,
    isFocused: Boolean,
    touch: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .height(if (touch) 36.dp else 26.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = if (isSelected) 0.2f else 0.06f), shape)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) ArvioSkin.colors.focusOutline else Color.White.copy(alpha = if (isSelected) 0.35f else 0.14f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (touch) 14.dp else 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = episode?.let { stringResource(R.string.player_season_episode_short, it.season, it.episode) }
                ?: stringResource(R.string.reviews_whole_series),
            style = ArvioSkin.typography.button.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = if (isSelected || isFocused) 1f else 0.7f),
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyReviews(isLoading: Boolean, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (isLoading) LoadingIndicator(color = Color.White.copy(alpha = 0.7f), size = 28.dp)
        else Text(
            text = stringResource(R.string.reviews_none_for_episode),
            style = ArvioSkin.typography.body.copy(fontSize = 14.sp),
            color = Color.White.copy(alpha = 0.7f)
        )
    }
}

/** The score and what people like and criticise; draws only what the page has. */
@Composable
private fun ReviewOverview(page: ReviewPage, stacked: Boolean, modifier: Modifier = Modifier) {
    val hasPoints = page.liked.isNotEmpty() || page.criticised.isNotEmpty()
    if (page.summary == null && !hasPoints) return
    if (stacked) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            page.summary?.let { ReviewScore(it) }
            if (page.liked.isNotEmpty()) ReviewPoints(R.string.reviews_liked, page.liked, "+", Good)
            if (page.criticised.isNotEmpty()) ReviewPoints(R.string.reviews_criticised, page.criticised, "−", Mixed)
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            page.summary?.let { ReviewScore(it) }
            if (page.liked.isNotEmpty()) ReviewPoints(R.string.reviews_liked, pointsForTv(page.liked), "+", Good, Modifier.weight(1f, fill = false))
            if (page.criticised.isNotEmpty()) ReviewPoints(R.string.reviews_criticised, pointsForTv(page.criticised), "−", Mixed, Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun ReviewScore(summary: ReviewSummary) {
    val locale = appLocale(LocalAppLanguage.current)
    Column {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = remember(summary, locale) { reviewPercent(summary.positivePercent, locale) },
                style = ArvioSkin.typography.heroTitle.copy(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
            val highest = summary.distribution.maxOrNull()?.coerceAtLeast(1) ?: 1
            Row(
                modifier = Modifier.height(38.dp).padding(bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                summary.distribution.forEachIndexed { index, votes ->
                    Box(
                        Modifier
                            .width(9.dp)
                            .height((33f * votes / highest).coerceAtLeast(2f).dp)
                            .background(if (index >= 6) Good else Color.White.copy(alpha = 0.35f), RoundedCornerShape(2.dp))
                    )
                }
            }
        }
        val muted = ArvioSkin.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)
        Text(stringResource(R.string.reviews_positive_share), style = muted, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        Text(
            stringResource(R.string.reviews_vote_count, remember(summary, locale) { reviewCount(summary.votes, locale) }),
            style = muted, color = Color.White.copy(alpha = 0.7f), maxLines = 1
        )
    }
}

/** On a TV there is room for three short lines or two long points, so nothing is cut off. */
@VisibleForTesting
internal fun pointsForTv(points: List<String>): List<String> = if (points.any { it.length > 44 }) points.take(2) else points

@Composable
private fun ReviewPoints(title: Int, points: List<String>, sign: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(title),
            style = ArvioSkin.typography.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        points.forEach { point ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val style = ArvioSkin.typography.body.copy(fontSize = 13.sp, lineHeight = 18.sp, textDirection = TextDirection.Content)
                Text(sign, style = style.copy(fontWeight = FontWeight.Bold), color = color)
                Text(point, style = style, color = Color.White.copy(alpha = 0.92f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ReviewCard(review: Review, isFocused: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val shape = RoundedCornerShape(16.dp)
    val scale = animateFocusScale(isFocused, Motion.FocusScale.ROW, label = "review_scale")
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .clip(shape)
            .background(Color.White.copy(alpha = if (isFocused) 0.13f else 0.06f), shape)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) ArvioSkin.colors.focusOutline else Color.White.copy(alpha = 0.2f),
                shape = shape
            )
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        ReviewHeader(review, large = false)
        Spacer(Modifier.height(10.dp))
        val spoilerLabel = stringResource(R.string.reviews_spoiler_part)
        val style = ArvioSkin.typography.body.copy(fontSize = if (touch) 14.sp else 15.sp, lineHeight = if (touch) 21.sp else 22.sp, textDirection = TextDirection.Content)
        if (review.isSpoiler) {
            Text(stringResource(R.string.reviews_has_spoilers), style = style, color = Color.White.copy(alpha = 0.65f), maxLines = 3)
        } else {
            val text = remember(review, spoilerLabel) {
                reviewText((review.translation ?: review.content).replace(LineBreaks, " "), revealed = false, spoilerLabel)
            }
            Text(text, style = style, color = Color.White.copy(alpha = 0.9f), maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        }
        if (isFocused && !touch) {
            Spacer(Modifier.weight(1f))
            Row(Modifier.align(Alignment.End)) { KeyLabel(stringResource(R.string.reviews_open_hint)) }
        }
    }
}

@Composable
private fun ReviewHeader(review: Review, large: Boolean) {
    val locale = appLocale(LocalAppLanguage.current)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        review.rating?.takeIf { it > 0f }?.let { rating ->
            val color = reviewScoreColor(rating)
            Box(
                Modifier
                    .widthIn(min = if (large) 42.dp else 36.dp)
                    .height(if (large) 30.dp else 26.dp)
                    .background(color.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    rating.roundToInt().toString(),
                    style = ArvioSkin.typography.button.copy(fontSize = if (large) 17.sp else 15.sp, fontWeight = FontWeight.Bold),
                    color = color
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            review.author,
            style = ArvioSkin.typography.cardTitle.copy(fontSize = if (large) 17.sp else 14.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        val muted = Color.White.copy(alpha = 0.6f)
        val style = ArvioSkin.typography.caption.copy(fontSize = if (large) 13.sp else 12.sp)
        if (review.likes > 0) {
            Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = muted, modifier = Modifier.size(if (large) 14.dp else 12.dp))
            Spacer(Modifier.width(4.dp))
            Text(remember(review.likes, locale) { reviewCount(review.likes, locale) }, style = style, color = muted)
            Spacer(Modifier.width(10.dp))
        }
        Text(remember(review.createdAt, locale) { reviewDate(review.createdAt, locale) }, style = style, color = muted, maxLines = 1)
    }
}

@Composable
private fun KeyLabel(text: String) = Text(
    text,
    style = ArvioSkin.typography.badge.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
    color = Color.Black,
    maxLines = 1,
    modifier = Modifier.background(Color.White, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
)

/** 90% and not ٩٠٪: the other numbers on the page have these digits too, and the Arabic percent sign did not show. */
private fun Locale.withPlainDigits(): Locale = Locale.Builder().setLocale(this).setUnicodeLocaleKeyword("nu", "latn").build()

@VisibleForTesting
internal fun reviewPercent(percent: Int, locale: Locale): String =
    NumberFormat.getPercentInstance(locale.withPlainDigits()).format(percent / 100.0).filterNot { it in DirectionMarks }

@VisibleForTesting
internal fun reviewCount(count: Int, locale: Locale): String =
    NumberFormat.getIntegerInstance(locale.withPlainDigits()).format(count)

private const val DirectionMarks = "\u200E\u200F\u061C"
private val LineBreaks = Regex("\\s*\\n\\s*")

/** "Jul 2026" in the app's language; blank when [value] is not a date. Not LLL: on the TV that has no name for December. */
@VisibleForTesting
internal fun reviewDate(value: String, locale: Locale): String = runCatching {
    LocalDate.parse(value.take(10)).format(DateTimeFormatter.ofPattern("MMM yyyy", locale))
}.getOrDefault("")

/** The review with its hidden parts either readable or replaced by a small label. */
@VisibleForTesting
internal fun reviewText(text: String, revealed: Boolean, spoilerLabel: String): AnnotatedString = buildAnnotatedString {
    reviewParts(text).forEach { part ->
        if (!part.isSpoiler || revealed) append(part.text)
        else withStyle(SpanStyle(color = Color.White.copy(alpha = 0.75f), background = Color.White.copy(alpha = 0.16f))) {
            append("\u00A0$spoilerLabel\u00A0")
        }
    }
}

@VisibleForTesting
internal fun hasHiddenParts(review: Review): Boolean =
    review.isSpoiler || reviewParts(review.translation ?: review.content).any { it.isSpoiler }

/**
 * One review in full, with the others to the left and right. A remote needs no buttons to walk
 * over: OK does the one thing the line at the bottom names.
 */
@Composable
internal fun DetailsReviewReader(reviews: List<Review>, startIndex: Int, onClose: (Int) -> Unit) {
    if (reviews.isEmpty()) return
    val touch = LocalDeviceType.current.isTouchDevice()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(reviews.indices)) { reviews.size }
    val scrolls = remember(reviews.size) { List(reviews.size) { ScrollState(0) } }
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 140.dp.toPx() }
    var revealed by remember { mutableStateOf(emptySet<String>()) }
    var showOriginal by remember { mutableStateOf(false) }

    fun act(review: Review) {
        if (hasHiddenParts(review) && review.id !in revealed) revealed = revealed + review.id
        else if (review.translation != null) showOriginal = !showOriginal
    }

    MotionDialog(
        onDismissRequest = { onClose(pager.currentPage) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !touch)
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.7f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose(pager.currentPage) }
                .then(if (touch) Modifier.systemBarsPadding() else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(horizontal = 12.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .background(Color(0xFF17181C), RoundedCornerShape(20.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                    // A tap inside is not a tap next to it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .testTag("review_reader")
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        // The focusable layers here would each use up one press before the dialog sees it.
                        // Closes on release: the title page behind reacts to a held Back.
                        if (event.key == Key.Back || event.key == Key.Escape) {
                            if (event.type == KeyEventType.KeyUp) onClose(pager.currentPage)
                            return@onPreviewKeyEvent true
                        }
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val page = pager.targetPage
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionRight -> {
                                val next = page + if ((event.key == Key.DirectionRight) != isRtl) 1 else -1
                                if (next in reviews.indices) scope.launch { pager.animateScrollToPage(next) }
                                true
                            }
                            Key.DirectionUp -> { scope.launch { scrolls[page].animateScrollBy(-step) }; true }
                            Key.DirectionDown -> { scope.launch { scrolls[page].animateScrollBy(step) }; true }
                            Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                                if (event.nativeKeyEvent.repeatCount == 0) act(reviews[page])
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable()
                    .padding(vertical = 22.dp)
            ) {
                HorizontalPager(state = pager, userScrollEnabled = touch, modifier = Modifier.weight(1f)) { index ->
                    val review = reviews[index]
                    ReaderPage(review, isRevealed = review.id in revealed, showOriginal = showOriginal, scroll = scrolls[index])
                }
                Spacer(Modifier.height(14.dp))
                ReaderFooter(
                    review = reviews[pager.currentPage],
                    position = "${pager.currentPage + 1} / ${reviews.size}",
                    isRevealed = reviews[pager.currentPage].id in revealed,
                    showOriginal = showOriginal,
                    touch = touch,
                    onAct = { act(reviews[pager.currentPage]) },
                    onClose = { onClose(pager.currentPage) }
                )
            }
        }
    }
}

@Composable
private fun ReaderPage(review: Review, isRevealed: Boolean, showOriginal: Boolean, scroll: ScrollState) {
    val spoilerLabel = stringResource(R.string.reviews_spoiler_part)
    val language = LocalAppLanguage.current
    Column(Modifier.fillMaxSize().padding(horizontal = 26.dp)) {
        ReviewHeader(review, large = true)
        if (review.translation != null && review.language.isNotBlank()) {
            Text(
                stringResource(R.string.reviews_translated_from, remember(review.language, language) {
                    Locale.forLanguageTag(review.language).getDisplayLanguage(appLocale(language))
                }),
                style = ArvioSkin.typography.caption.copy(fontSize = 12.sp),
                // Keeps its place, so the text doesn't jump when the original is shown.
                color = Color.White.copy(alpha = if (showOriginal) 0f else 0.55f),
                modifier = Modifier.padding(top = 8.dp).then(if (showOriginal) Modifier.clearAndSetSemantics {} else Modifier)
            )
        }
        Spacer(Modifier.height(16.dp))
        val style = ArvioSkin.typography.body.copy(fontSize = 17.sp, lineHeight = 26.sp, textDirection = TextDirection.Content)
        if (review.isSpoiler && !isRevealed) {
            Text(stringResource(R.string.reviews_has_spoilers), style = style, color = Color.White.copy(alpha = 0.7f))
        } else {
            val shown = review.translation?.takeUnless { showOriginal } ?: review.content
            Text(
                remember(shown, isRevealed, spoilerLabel) { reviewText(shown, isRevealed, spoilerLabel) },
                style = style,
                color = Color.White.copy(alpha = 0.93f),
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)
            )
        }
    }
}

@Composable
private fun ReaderFooter(
    review: Review,
    position: String,
    isRevealed: Boolean,
    showOriginal: Boolean,
    touch: Boolean,
    onAct: () -> Unit,
    onClose: () -> Unit
) {
    val muted = Color.White.copy(alpha = 0.6f)
    val style = ArvioSkin.typography.caption.copy(fontSize = 12.sp)
    val action = when {
        hasHiddenParts(review) && !isRevealed -> R.string.reviews_show_spoilers
        review.translation == null -> null
        showOriginal -> R.string.reviews_show_translation
        else -> R.string.reviews_show_original
    }?.let { stringResource(it) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 26.dp).heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (action != null && touch) {
            Text(
                action,
                style = ArvioSkin.typography.button.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(onClick = onAct)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            )
        } else if (action != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyLabel("OK")
                Text(action, style = style, color = Color.White)
            }
        }
        if (!touch) {
            Text("‹ ›  ${stringResource(R.string.reviews_hint_other)}", style = style, color = muted, maxLines = 1)
            Text("↕  ${stringResource(R.string.reviews_hint_scroll)}", style = style, color = muted, maxLines = 1)
            Text(stringResource(R.string.reviews_hint_close), style = style, color = muted, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Text(position, style = style, color = muted)
        if (touch) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.close),
                tint = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClose).padding(10.dp).size(22.dp)
            )
        }
    }
}
