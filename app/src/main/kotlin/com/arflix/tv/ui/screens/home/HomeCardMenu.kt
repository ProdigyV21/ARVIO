package com.arflix.tv.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.ui.components.CardClearLogo
import com.arflix.tv.ui.components.MediaMenuItem
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.isLightMode
import com.arflix.tv.util.TmdbImageSizing
import kotlin.math.roundToInt

private val CARD_MENU_WIDTH = 324.dp
private val CARD_MENU_ART_HEIGHT = 118.dp
private val CARD_MENU_GAP = 18.dp
private val CARD_MENU_MARGIN = 20.dp

/** Left edge and top of the menu, and the side its card is on. */
internal data class CardMenuPlace(val x: Int, val y: Int, val cardOnLeft: Boolean)

/**
 * Puts a menu of [width] x [height] beside [card]: to its right, or to its left when there is no
 * room, level with the card's middle and always [margin] inside the screen. Without a card (it
 * scrolled away) or without room on either side, the menu sits in the middle of the screen.
 */
internal fun placeCardMenu(
    card: Rect?, width: Int, height: Int, screenWidth: Int, screenHeight: Int, gap: Int, margin: Int
): CardMenuPlace {
    val lowest = (screenHeight - margin - height).coerceAtLeast(margin)
    val centered = CardMenuPlace((screenWidth - width) / 2, ((screenHeight - height) / 2).coerceAtLeast(0), true)
    if (card == null) return centered
    val y = (card.center.y - height / 2f).roundToInt().coerceIn(margin, lowest)
    val right = card.right.roundToInt() + gap
    val left = card.left.roundToInt() - gap - width
    return when {
        right + width <= screenWidth - margin -> CardMenuPlace(right, y, cardOnLeft = true)
        left >= margin -> CardMenuPlace(left, y, cardOnLeft = false)
        else -> centered
    }
}

/**
 * The menu a long press (or Menu) opens on a TV Home card. It grows out of the card it belongs to,
 * which stays lit while the rest of the screen dims, and tells what the title is before the choices.
 */
@Composable
internal fun HomeCardMenu(
    isVisible: Boolean,
    title: String,
    item: MediaItem?,
    logoUrl: String?,
    cardBounds: () -> Rect?,
    menuItems: List<MediaMenuItem>,
    onDismiss: () -> Unit
) {
    var focusedIndex by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isVisible) {
        if (isVisible) {
            focusedIndex = 0
            runCatching { focusRequester.requestFocus() }
        }
    }
    // Where the card was when the menu opened: it must not wander while the menu shows or closes.
    val opened = remember { arrayOfNulls<Rect>(1) }
    remember(isVisible) { if (isVisible) opened[0] = cardBounds() }
    val lightMode = isLightMode()

    // Starts hidden: the first menu is composed only once it opens, and must animate in too.
    val visibility = remember { MutableTransitionState(false) }.apply { targetState = isVisible }
    AnimatedVisibility(
        visibleState = visibility,
        enter = fadeIn(Motion.enter(Motion.STANDARD)),
        exit = fadeOut(Motion.exit(Motion.QUICK))
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .testTag("home_card_menu")
                .drawWithCache {
                    val radius = CornerRadius((CardCornerRadius + 2.dp).toPx())
                    val dim = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(0f, 0f, size.width, size.height))
                        opened[0]?.let { addRoundRect(RoundRect(it.inflate(2.dp.toPx()), radius)) }
                    }
                    onDrawBehind { drawPath(dim, Color.Black.copy(alpha = 0.62f)) }
                }
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    // While it fades out the menu still has focus: a key must not choose again.
                    if (!isVisible) return@onPreviewKeyEvent true
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> {
                            if (focusedIndex > 0) focusedIndex--
                            true
                        }
                        Key.DirectionDown -> {
                            if (focusedIndex < menuItems.lastIndex) focusedIndex++
                            true
                        }
                        // Nothing beside the menu: focus must not slip to the rows underneath.
                        Key.DirectionLeft, Key.DirectionRight -> true
                        Key.Enter, Key.DirectionCenter -> {
                            menuItems.getOrNull(focusedIndex)?.action?.invoke()
                            onDismiss()
                            true
                        }
                        Key.Back, Key.Escape -> {
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                },
            // The card's bounds are measured from the left, also in right-to-left languages.
            contentAlignment = AbsoluteAlignment.TopLeft
        ) {
            val density = LocalDensity.current
            val screenWidth = constraints.maxWidth
            val screenHeight = constraints.maxHeight
            val gap = with(density) { CARD_MENU_GAP.roundToPx() }
            val margin = with(density) { CARD_MENU_MARGIN.roundToPx() }
            val cardOnLeft = remember(opened[0], screenWidth) {
                placeCardMenu(opened[0], with(density) { CARD_MENU_WIDTH.roundToPx() }, 0, screenWidth, screenHeight, gap, margin).cardOnLeft
            }
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .layout { measurable, constraints ->
                        val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val place = placeCardMenu(opened[0], menu.width, menu.height, screenWidth, screenHeight, gap, margin)
                        layout(constraints.maxWidth, constraints.maxHeight) { menu.place(place.x, place.y) }
                    }
                    .animateEnterExit(
                        enter = if (lightMode || opened[0] == null) EnterTransition.None else scaleIn(
                            Motion.enter(Motion.EMPHASIS), initialScale = 0.9f,
                            transformOrigin = TransformOrigin(if (cardOnLeft) 0f else 1f, 0.5f)
                        ),
                        exit = ExitTransition.None
                    )
                    .width(CARD_MENU_WIDTH)
                    .clip(shape)
                    .background(BackgroundElevated)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            ) {
                CardMenuHeader(title, item, logoUrl)
                Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
                    menuItems.forEachIndexed { index, entry ->
                        CardMenuRow(entry, focused = index == focusedIndex) {
                            entry.action()
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

/** The title's wide picture with its logo or name, then one line of facts and the start of the story. */
@Composable
private fun CardMenuHeader(title: String, item: MediaItem?, logoUrl: String?) {
    val density = LocalDensity.current
    val picture = item?.let { it.backdrop?.takeIf(String::isNotBlank) ?: it.image }?.takeIf { it.isNotBlank() }
    if (picture == null) {
        Text(
            text = title,
            style = ArflixTypography.sectionTitle,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)
        )
    } else {
        var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().height(CARD_MENU_ART_HEIGHT)) {
            AsyncImage(
                model = remember(picture, density) {
                    with(density) {
                        TmdbImageSizing.forSlot(
                            picture, CARD_MENU_WIDTH.roundToPx(), CARD_MENU_ART_HEIGHT.roundToPx(), TmdbImageSizing.Kind.BACKDROP
                        )
                    }
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.25f to Color.Transparent, 1f to BackgroundElevated)
                )
            )
            if (!logoUrl.isNullOrBlank()) {
                CardClearLogo(
                    url = logoUrl,
                    width = 190.dp,
                    height = 44.dp,
                    onLoadedChanged = { logoLoaded = it },
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 6.dp)
                )
            }
            if (!logoLoaded) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle.copy(fontSize = 18.sp),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
                )
            }
        }
    }
    // Channels, games and collections have no title facts.
    if (item == null || item.status?.let { it.startsWith("iptv:") || it.startsWith("collection:") } == true || item.status?.startsWith("sports:") == true) return
    Column(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // The narrow card has no room for the age rating next to the IMDb score.
        NetflixMetaLine(item, fontSize = 11, showAge = false)
        if (item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                style = ArflixTypography.body.copy(fontSize = 11.5.sp, lineHeight = 15.5.sp),
                color = TextSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CardMenuRow(entry: MediaMenuItem, focused: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(entry.icon, contentDescription = null, tint = if (focused) Color.Black else TextSecondary, modifier = Modifier.size(20.dp))
        Text(
            text = stringResource(entry.labelRes),
            style = ArflixTypography.body.copy(fontSize = 14.sp),
            color = if (focused) Color.Black else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
