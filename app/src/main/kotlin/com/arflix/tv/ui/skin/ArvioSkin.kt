package com.arflix.tv.ui.skin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import com.arflix.tv.ui.theme.AccentGreen
import com.arflix.tv.ui.theme.AccentYellow
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.WarningOrange

val LocalArvioSkinTokens = staticCompositionLocalOf { ArvioSkinTokens.defaults() }

/**
 * Optional override for the accent colour, driven by the user's
 * "Accent Color" setting. When non-null every [arvioFocusable]
 * composable uses this colour instead of [ArvioColorTokens.focusOutline].
 */
val LocalAccentColorOverride = staticCompositionLocalOf<Color?> { null }

/**
 * Colour of the title in focus, for the focus ring of the cards around it. Read in the draw phase,
 * so a new title redraws the ring without recomposing the card. Null outside the TV Home.
 */
val LocalTitleRingColor = staticCompositionLocalOf<(() -> Color)?> { null }

/**
 * Colour of a card's focus ring: the user's own "Accent Color", else the focused title's, else
 * [fallback]. White is the setting's default, so it counts as "no own choice".
 */
@Composable
fun focusRingColor(fallback: Color = Color.White): () -> Color {
    val accent = LocalAccentColorOverride.current
    val title = LocalTitleRingColor.current
    return when {
        accent != null && accent != Color.White -> remember(accent) { { accent } }
        title != null -> title
        else -> remember(accent, fallback) { { accent ?: fallback } }
    }
}

/** Where the focused card is on screen, so its menu can open beside it. Plain, not state. */
class FocusedCardPosition {
    private var card: LayoutCoordinates? = null

    /** The card's bounds in the window's root, or null when it has left the screen. */
    val bounds: Rect? get() = card?.takeIf { it.isAttached }?.boundsInRoot()?.takeUnless { it.isEmpty }

    fun track(coordinates: LayoutCoordinates) {
        card = coordinates
    }
}

/** Set by a screen whose cards have a menu; null elsewhere. */
val LocalFocusedCardPosition = staticCompositionLocalOf<FocusedCardPosition?> { null }

/** Reports this card as the focused one to [LocalFocusedCardPosition]. */
@Composable
fun Modifier.trackFocusedCard(focused: Boolean): Modifier {
    val position = LocalFocusedCardPosition.current
    return if (focused && position != null) onPlaced(position::track) else this
}

/**
 * Resolves the effective accent colour for a component that draws its
 * own focus border (for example, settings rows and glow chips) instead of
 * using the [arvioFocusable] modifier. Returns the user's chosen override
 * when set, otherwise the provided fallback color.
 *
 * Call this inside a `@Composable` lambda to read the CompositionLocal.
 */
@Composable
fun resolveAccentColor(fallback: Color): Color {
    return LocalAccentColorOverride.current ?: fallback
}

/**
 * Maps a user-facing colour name to its [Color] value.
 * Used by the accent colour setting and the colour picker.
 */
fun accentColorFromName(name: String): Color = when (name) {
    "Red" -> ErrorRed // Unified app red (#E74C3C)
    "Orange" -> WarningOrange // Palette anchor (#F39C12)
    "Yellow" -> AccentYellow // Palette anchor — IMDb yellow (#FFCD3C)
    "Green" -> AccentGreen // Palette anchor (#00D588)
    // Blue/Indigo/Violet have no Arctic Fuse 2 anchor; kept as explicit
    // user-chosen hues (a deliberate pick is not palette drift).
    "Blue" -> Color(0xFF4488FF)
    "Indigo" -> Color(0xFF6644CC)
    "Violet" -> Color(0xFFBB44CC)
    // Extra TV-friendly hues: saturated enough to read at 10 feet on a dark
    // background, none so bright that a 2dp focus ring glares on an OLED panel.
    "Coral" -> Color(0xFFFF6F61)
    "Amber" -> Color(0xFFE8B84A)
    "Teal" -> Color(0xFF14B8A6)
    "Cyan" -> Color(0xFF22D3EE)
    "Pink" -> Color(0xFFFF4FA3)
    else -> Color(0xFFFFFFFF) // White (default)
}

@Composable
fun ProvideArvioSkin(
    tokens: ArvioSkinTokens = ArvioSkinTokens.defaults(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalArvioSkinTokens provides tokens,
        content = content,
    )
}

object ArvioSkin {
    val tokens: ArvioSkinTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalArvioSkinTokens.current

    val colors: ArvioColorTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.colors

    val spacing: ArvioSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.spacing

    val radius: ArvioRadiusTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.radius

    val typography: ArvioTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.typography

    val motion: ArvioMotionTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.motion

    val focus: ArvioFocusTokens
        @Composable
        @ReadOnlyComposable
        get() = tokens.focus
}
