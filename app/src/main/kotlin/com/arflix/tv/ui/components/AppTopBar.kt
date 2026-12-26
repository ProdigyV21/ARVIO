package com.arflix.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.arflix.tv.data.model.Profile
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.ui.theme.ArflixTypography
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

val AppTopBarHeight = 82.dp
val AppTopBarTopPadding = 0.dp
val AppTopBarContentTopInset = 98.dp
/** On mobile/tablet where the topbar is hidden, use a small status-bar-like inset instead. */
val MobileContentTopInset = 16.dp
val AppTopBarHorizontalPadding = 28.dp

/**
 * The part of the bar that takes focus on pages where the system finds the next stop by position.
 * A strip at the very top, so the page still counts as below it after moving up under the bar.
 */
val TopBarFocusStripHeight = 12.dp

/** How far those pages move up while the bar is away: their first control then sits 18 dp from the top. */
val TopBarPageLift = 56.dp

// Navigation items that appear CENTERED in the top bar (Search, Home, Watchlist, TV).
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
    val currentTime = rememberTopBarTime(clockFormat)
    val navItems = NAV_ITEMS
    val selectedIndex = topBarSelectedIndex(selectedItem, hasProfile)
    val safeFocusedIndex = focusedIndex.coerceAtMost(topBarMaxIndex(hasProfile))
    // Settings gear is always the last focusable index
    val settingsIndex = topBarMaxIndex(hasProfile)
    val settingsFocused = isFocused && safeFocusedIndex == settingsIndex
    val settingsSelected = selectedItem == SidebarItem.SETTINGS

    Box(
        modifier = modifier
            .testTag("app-topbar")
            .fillMaxWidth()
            .height(AppTopBarContentTopInset)
            .then(if (reveal != null) Modifier.graphicsLayer { with(reveal) { placeBar() } } else Modifier)
            // The glass itself is nearly clear, so this soft shade keeps white labels readable
            // over a bright sky. It fades out below the bar and has no visible edge.
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.40f),
                        Color.Black.copy(alpha = 0.26f),
                        Color.Transparent
                    )
                )
            )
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
                Spacer(modifier = Modifier.width(16.dp))
            }

            // ── CENTER: Navigation chips (Search, Home, Watchlist, TV) ──
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.glassTopBarGroup().padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    navItems.forEachIndexed { index, item ->
                        val itemFocusIndex = if (hasProfile) index + 1 else index
                        TopBarNavChip(
                            item = item,
                            isFocused = isFocused && safeFocusedIndex == itemFocusIndex,
                            isSelected = selectedIndex == itemFocusIndex,
                            // A hidden bar must not keep drawing the bouncing song bars.
                            onScreen = reveal?.shown != false,
                        )
                    }
                }
            }

            // ── RIGHT: Settings gear + clock ──
            Row(
                modifier = Modifier.glassTopBarGroup().padding(start = 6.dp, top = 6.dp, end = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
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
                    fontWeight = FontWeight.Normal,
                    color = TopBarContent,
                    style = LocalTextStyle.current.merge(TopBarLabelShadow)
                )
            }
        }
    }
}

private val TopBarFocusedContent = Color(0xFF0B0B0D)

/** Labels at rest. Practically white, because artwork shines through the glass behind them. */
private val TopBarContent = Color.White.copy(alpha = 0.96f)
private val TopBarSelectedFill = Color.White.copy(alpha = 0.18f)

/** Lifts a label off a busy picture where the clear glass itself does not. */
private val TopBarLabelShadow = TextStyle(
    shadow = Shadow(color = Color.Black.copy(alpha = 0.50f), offset = Offset(0f, 2f), blurRadius = 6f)
)

private val TopBarGlassTint = Color(0xFF101116).copy(alpha = 0.32f)

/** The tint and the light falling on it from above, mixed beforehand so the glass is one fill. */
private val TopBarGlassFill = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.16f).compositeOver(TopBarGlassTint),
        Color.White.copy(alpha = 0.05f).compositeOver(TopBarGlassTint),
    )
)

/** A bright upper rim that fades down the sides and catches a little light again below. */
private val TopBarGlassEdge = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.55f),
    0.55f to Color.White.copy(alpha = 0.14f),
    1f to Color.White.copy(alpha = 0.26f),
)

/**
 * The glass capsule a part of the bar floats on. The page behind it stays visible; there is no
 * live blur, since that would draw the page a second time for every frame it moves.
 */
private fun Modifier.glassTopBarGroup(): Modifier = this
    .background(TopBarGlassFill, CircleShape)
    .border(1.dp, TopBarGlassEdge, CircleShape)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarNavChip(
    item: SidebarItem,
    isFocused: Boolean,
    isSelected: Boolean,
    onScreen: Boolean = true,
) {
    val accent = resolveAccentColor(fallback = Color.White)

    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White  // solid white pill: readable from the sofa on any artwork
            isSelected -> TopBarSelectedFill
            else -> Color.Transparent
        },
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
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (song != null) {
            NowPlayingBars(iconColor, song.isPlaying && onScreen, Modifier.size(15.dp))
        } else Icon(
            imageVector = item.icon,
            contentDescription = label,
            tint = iconColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            modifier = if (song != null) Modifier.widthIn(max = 180.dp) else Modifier,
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
            else -> TopBarContent
        },
        animationSpec = tween(if (isFocused) AnimationConstants.DURATION_FAST else 0),
        label = "topbar_settings_color"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White  // solid white pill: readable from the sofa on any artwork
            isSelected -> TopBarSelectedFill
            else -> Color.Transparent
        },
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
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.settings),
            tint = iconColor,
            modifier = Modifier.size(20.dp)
        )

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
private fun rememberTopBarTime(clockFormat: String): String {
    val context = LocalContext.current
    var resolvedFormat by remember(clockFormat) { mutableStateOf(clockFormat) }
    var currentTime by remember(resolvedFormat) { mutableStateOf(topBarCurrentTime(resolvedFormat)) }

    // AppTopBar is used on multiple screens that don't all have SettingsUiState.
    // Read the persisted clock format directly so the clock updates app-wide.
    LaunchedEffect(context, clockFormat) {
        runCatching {
            val prefs = context.settingsDataStore.data.first()
            val saved = prefs.asMap().entries
                .firstOrNull { (key, _) -> key.name.endsWith("_clock_format") }
                ?.value as? String
            resolvedFormat = saved ?: clockFormat
        }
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
