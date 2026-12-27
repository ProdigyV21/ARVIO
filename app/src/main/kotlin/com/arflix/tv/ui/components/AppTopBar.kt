package com.arflix.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.arflix.tv.data.model.Profile
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.ui.theme.ArflixTypography
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.R
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.ui.screens.profile.profileChooseTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

val AppTopBarHeight = 82.dp
val AppTopBarTopPadding = 0.dp
val AppTopBarContentTopInset = 98.dp
/** On mobile/tablet where the topbar is hidden, use a small status-bar-like inset instead. */
val MobileContentTopInset = 16.dp
/** Lines the avatar and the clock up with the text and rows of the page below. */
val AppTopBarHorizontalPadding = 33.dp

/**
 * The part of the bar that takes focus on pages where the system finds the next stop by position.
 * A strip at the very top, so the page still counts as below it after moving up under the bar.
 */
val TopBarFocusStripHeight = 12.dp

/** How far those pages move up while the bar is away: their first control then sits 18 dp from the top. */
val TopBarPageLift = 56.dp

// Navigation items at the start of the top bar (Search, Home, Watchlist, TV).
// Settings is NOT in this list — it's rendered as a standalone gear icon on the right.
private val NAV_ITEMS: List<SidebarItem>
    get() = visibleNavigationItems().filter { it != SidebarItem.SETTINGS }

fun topBarMaxIndex(hasProfile: Boolean): Int {
    // Profile (0 if shown) + nav items + settings gear (last index)
    val navCount = NAV_ITEMS.size
    return if (hasProfile) navCount + 1 else navCount // +1 for settings gear at the end
}

fun topBarSelectedIndex(selectedItem: SidebarItem, hasProfile: Boolean): Int {
    if (selectedItem == SidebarItem.SETTINGS) {
        // Settings is the last focusable item
        return topBarMaxIndex(hasProfile)
    }
    val base = NAV_ITEMS.indexOf(selectedItem)
    if (base < 0) return -1
    return if (hasProfile) base + 1 else base
}

fun topBarFocusedItem(focusedIndex: Int, hasProfile: Boolean): SidebarItem? {
    if (focusedIndex < 0) return null
    if (hasProfile && focusedIndex == 0) return null // profile avatar focused
    val safeIndex = focusedIndex.coerceAtMost(topBarMaxIndex(hasProfile))
    val itemIndex = if (hasProfile) safeIndex - 1 else safeIndex
    // If it's the settings gear (last index after nav items)
    if (itemIndex == NAV_ITEMS.size) return SidebarItem.SETTINGS
    return NAV_ITEMS.getOrNull(itemIndex)
}

/**
 * The menu lies straight on the picture: no bar or capsule behind it, only a soft shade that fades
 * out below. At rest it is a row of icons; their names unfold while the cursor is in the menu.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTopBar(
    selectedItem: SidebarItem,
    isFocused: Boolean,
    focusedIndex: Int,
    profile: Profile? = null,
    profileCount: Int = 1,
    clockFormat: String = "24h",
    syncStatus: com.arflix.tv.data.repository.CloudSyncStatus = com.arflix.tv.data.repository.CloudSyncStatus.NOT_SIGNED_IN,
    hasUpdateBadge: Boolean = false,
    /** Lets the bar leave while the page scrolls; without it the bar always stays. */
    reveal: TopBarReveal? = null,
    modifier: Modifier = Modifier
) {
    val showProfile = profile != null
    val hasProfile = showProfile
    val currentTime = rememberTopBarTime(clockFormat, profile?.id)
    val navItems = NAV_ITEMS
    val selectedIndex = topBarSelectedIndex(selectedItem, hasProfile)
    val safeFocusedIndex = focusedIndex.coerceAtMost(topBarMaxIndex(hasProfile))
    // Settings gear is always the last focusable index
    val settingsIndex = topBarMaxIndex(hasProfile)
    val settingsFocused = isFocused && safeFocusedIndex == settingsIndex
    val settingsSelected = selectedItem == SidebarItem.SETTINGS
    // Read only while laying out and drawing, so unfolding does not recompose the bar.
    val unfolded = animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = 0.002f),
        label = "topbar_names"
    )

    Box(
        modifier = modifier
            .testTag("app-topbar")
            .fillMaxWidth()
            .height(AppTopBarContentTopInset)
            .then(if (reveal != null) Modifier.graphicsLayer { with(reveal) { placeBar() } } else Modifier)
            .drawWithCache {
                // The end corner is often the brightest part of a picture, and there is no text
                // scrim there as on the start side: a soft glow of shade sits behind the clock.
                val fromEnd = AppTopBarHorizontalPadding + 40.dp
                val clock = Offset(
                    x = if (layoutDirection == LayoutDirection.Rtl) fromEnd.toPx() else size.width - fromEnd.toPx(),
                    y = 47.dp.toPx()
                )
                val radius = size.height - clock.y
                val cornerShade = Brush.radialGradient(
                    0f to Color.Black.copy(alpha = 0.36f),
                    0.5f to Color.Black.copy(alpha = 0.26f),
                    1f to Color.Transparent,
                    center = clock,
                    radius = radius
                )
                onDrawBehind {
                    drawRect(TopBarShade, alpha = 0.86f + 0.14f * unfolded.value)
                    scale(scaleX = 3f, scaleY = 1f, pivot = clock) { drawCircle(cornerShade, radius, clock) }
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppTopBarHeight)
                .padding(start = AppTopBarHorizontalPadding, end = AppTopBarHorizontalPadding, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // ── LEFT: Profile avatar (only if multiple profiles) ──
            if (showProfile && profile != null) {
                TopBarProfileAvatar(
                    profile = profile,
                    isFocused = isFocused && safeFocusedIndex == 0
                )
                Spacer(modifier = Modifier.width(10.dp))
            }

            // ── Navigation (Search, Home, Watchlist, TV) ──
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                navItems.forEachIndexed { index, item ->
                    val itemFocusIndex = if (hasProfile) index + 1 else index
                    TopBarNavChip(
                        item = item,
                        isFocused = isFocused && safeFocusedIndex == itemFocusIndex,
                        isSelected = selectedIndex == itemFocusIndex,
                        unfolded = { unfolded.value },
                        // A hidden bar must not keep drawing the bouncing song bars.
                        onScreen = reveal?.shown != false,
                    )
                }
            }

            // ── RIGHT: Settings gear + clock ──
            Row(
                modifier = Modifier.padding(end = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                // Settings gear icon (no text label)
                TopBarSettingsGear(
                    isFocused = settingsFocused,
                    isSelected = settingsSelected,
                    hasBadge = hasUpdateBadge
                )

                Text(
                    text = currentTime,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    style = LocalTextStyle.current.merge(TopBarLabelShadow)
                )
            }
        }
    }
}

private val TopBarFocusedContent = Color(0xFF0B0B0D)

/** Icons and names at rest. */
private val TopBarContent = Color.White.copy(alpha = 0.86f)

/** The only thing between the menu and the picture. Fades out without a visible edge. */
private val TopBarShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.56f),
    0.3f to Color.Black.copy(alpha = 0.47f),
    0.5f to Color.Black.copy(alpha = 0.36f),
    0.75f to Color.Black.copy(alpha = 0.14f),
    1f to Color.Transparent,
)

/** Lifts white text off a bright picture. */
private val TopBarLabelShadow = TextStyle(
    shadow = Shadow(color = Color.Black.copy(alpha = 0.60f), offset = Offset(0f, 1f), blurRadius = 8f)
)

private val TopBarChipPadding = 10.dp
private val TopBarLabelGap = 8.dp

/** An icon with the same lift as the labels: a second, dark copy just below it. */
@Composable
private fun TopBarIcon(imageVector: ImageVector, contentDescription: String?, tint: Color, size: Dp, shadow: Boolean) {
    Box {
        if (shadow) Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.40f),
            modifier = Modifier.offset(y = 1.dp).size(size)
        )
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

/** Marks the current page: a dot under its icon, which becomes a line under its name. */
private fun DrawScope.drawTopBarMarker(color: Color, unfolded: Float) {
    val height = 2.5.dp.toPx()
    val width = lerp(4.dp.toPx(), size.width - TopBarChipPadding.toPx() * 2f, unfolded)
    val start = Offset((size.width - width) / 2f, size.height - height - 1.dp.toPx())
    val radius = CornerRadius(height / 2f)
    drawRoundRect(Color.Black.copy(alpha = 0.35f), start + Offset(0f, 1.dp.toPx()), Size(width, height), radius)
    drawRoundRect(color, start, Size(width, height), radius)
}

/** Takes no width while folded and grows to the name's own width, next to the icon. */
private fun Modifier.unfoldTopBarLabel(unfolded: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val label = measurable.measure(constraints)
        val gap = TopBarLabelGap.roundToPx()
        layout(((label.width + gap) * unfolded()).roundToInt(), label.height) { label.placeRelative(gap, 0) }
    }
    .graphicsLayer {
        // The name appears once there is some room for it.
        alpha = (unfolded() * 1.6f - 0.6f).coerceIn(0f, 1f)
    }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarNavChip(
    item: SidebarItem,
    isFocused: Boolean,
    isSelected: Boolean,
    unfolded: () -> Float,
    onScreen: Boolean = true,
) {
    val accent = resolveAccentColor(fallback = Color.White)

    val containerColor by animateColorAsState(
        // Solid white pill: readable from the sofa on any artwork.
        targetValue = if (isFocused) Color.White else Color.Transparent,
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_chip_bg"
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            isFocused -> TopBarFocusedContent  // dark on the white focus pill (wins over selected)
            isSelected -> accent  // selected icon gets accent
            else -> TopBarContent
        },
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_icon_color"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isFocused -> TopBarFocusedContent  // dark on the white focus pill (wins over selected)
            isSelected -> accent  // selected text gets accent
            else -> TopBarContent
        },
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_text_color"
    )
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.BUTTON, label = "topbar_scale")
    // While Music holds a song, its chip shows the song and bounces while it plays.
    val song = if (item == SidebarItem.MUSIC) com.arflix.tv.music.MusicNowPlaying.song.collectAsState().value else null
    val label = when {
        song != null -> song.title
        item == SidebarItem.TV -> stringResource(R.string.topbar_tv)
        else -> stringResource(item.labelRes)
    }

    Row(
        modifier = Modifier
            .testTag("topbar-item-${item.name}")
            .clip(CircleShape)
            .background(containerColor)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind { if (isSelected && !isFocused) drawTopBarMarker(accent, unfolded()) }
            .padding(horizontal = TopBarChipPadding, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (song != null) {
            NowPlayingBars(iconColor, song.isPlaying && onScreen, Modifier.size(15.dp))
        } else TopBarIcon(item.icon, label, iconColor, 18.dp, shadow = !isFocused)
        Text(
            text = label,
            modifier = Modifier
                .unfoldTopBarLabel(unfolded)
                .then(if (song != null) Modifier.widthIn(max = 180.dp) else Modifier),
            fontSize = 14.sp,
            // Keep label metrics stable when selection/focus moves between pages.
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            // The focus pill is solid white: dark text on it needs no shadow.
            style = if (isFocused) LocalTextStyle.current else LocalTextStyle.current.merge(TopBarLabelShadow),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Settings gear icon — no text label, just the icon. Placed on the far right
 * of the top bar per the mockup. Receives focus/selection state for D-pad nav.
 */
@Composable
private fun TopBarSettingsGear(
    isFocused: Boolean,
    isSelected: Boolean,
    hasBadge: Boolean = false
) {
    val accent = resolveAccentColor(fallback = Color.White)

    val iconColor by animateColorAsState(
        targetValue = when {
            isFocused -> TopBarFocusedContent  // dark on the white focus circle (wins over selected)
            isSelected -> accent  // selected settings gear gets accent
            else -> Color.White  // on the bright side of the picture, like the clock
        },
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_settings_color"
    )
    val containerColor by animateColorAsState(
        // Solid white pill: readable from the sofa on any artwork.
        targetValue = if (isFocused) Color.White else Color.Transparent,
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_settings_bg"
    )
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ICON, label = "topbar_settings_scale")

    Box(
        modifier = Modifier
            .testTag("topbar-item-SETTINGS")
            .size(36.dp)
            .clip(CircleShape)
            .background(containerColor)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind { if (isSelected && !isFocused) drawTopBarMarker(accent, 0f) },
        contentAlignment = Alignment.Center
    ) {
        TopBarIcon(Icons.Outlined.Settings, stringResource(R.string.settings), iconColor, 20.dp, shadow = !isFocused)

        // Update Badge
        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(com.arflix.tv.ui.theme.AccentRed)
            )
        }
    }
}

/**
 * Profile avatar only — no name text. Just the circular avatar with gradient/icon.
 * Shown only when multiple profiles exist.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarProfileAvatar(
    profile: Profile,
    isFocused: Boolean
) {
    val containerColor by animateColorAsState(
        // A white ring around the avatar: the picture itself stays visible.
        targetValue = if (isFocused) Color.White else Color.Transparent,
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_profile_bg"
    )
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ICON, label = "topbar_profile_scale")

    Box(
        modifier = Modifier
            .testTag("topbar-profile")
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .profileChooseTarget()
                .clip(CircleShape)
                .background(Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            ProfileAvatarVisual(
                profile = profile,
                letterFontSize = 13.sp,
                iconPadding = 4.dp
            )
        }
    }
}

@Composable
private fun rememberTopBarTime(clockFormat: String, profileId: String?): String {
    val context = LocalContext.current
    var resolvedFormat by remember(clockFormat) { mutableStateOf(clockFormat) }
    var currentTime by remember(resolvedFormat) { mutableStateOf(topBarCurrentTime(resolvedFormat)) }

    // AppTopBar is used on multiple screens that don't all have SettingsUiState.
    // Read the persisted clock format directly so the clock updates app-wide.
    // Followed, not read once: Settings has this bar on screen while the format is changed.
    LaunchedEffect(context, clockFormat, profileId) {
        context.settingsDataStore.data
            .map { prefs ->
                if (profileId != null) prefs[stringPreferencesKey("profile_${profileId}_clock_format")]
                else prefs.asMap().entries.firstOrNull { (key, _) -> key.name.endsWith("_clock_format") }?.value as? String
            }
            .distinctUntilChanged()
            .catch { }
            .collect { saved -> resolvedFormat = saved ?: clockFormat }
    }

    LaunchedEffect(resolvedFormat) {
        while (true) {
            currentTime = topBarCurrentTime(resolvedFormat)
            val now = System.currentTimeMillis()
            val delayToNextMinute = 60_000L - (now % 60_000L)
            delay(delayToNextMinute.coerceIn(1_000L, 60_000L))
        }
    }
    return currentTime
}

private fun topBarCurrentTime(clockFormat: String): String {
    val pattern = when (clockFormat) {
        "12h" -> "h:mm a"
        else -> "HH:mm"
    }
    val sdf = SimpleDateFormat(pattern, Locale.getDefault())
    return sdf.format(Date())
}
