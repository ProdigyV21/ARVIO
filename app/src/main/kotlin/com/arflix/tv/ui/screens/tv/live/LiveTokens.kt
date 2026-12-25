package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import com.arflix.tv.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.skin.LocalAccentColorOverride
import com.arflix.tv.ui.theme.InterFontFamily

// ARVIO Live TV — design tokens. OKLCH reference kept in spec.md §2.
// Mapped from handoff/tokens.kt. `InterFontFamily` ships; JetBrains Mono
// falls back to system Monospace (Inter's tabular figures are acceptable
// for the numeric/badge slots; can swap for bundled JBMono later).

object LiveColors {
    // Unified near-black palette so the AppTopBar gradient blends cleanly
    // into the TV page. Each step lifts just a few lumens above the last —
    // enough for panels/cells to pop without creating a visible seam under
    // the top bar.
    val Bg           = Color(0xFF070809)
    val Panel        = Color(0xFF13171A)
    val PanelDeep    = Bg
    val PanelRaised  = Color(0xFF202022)
    val RowStripe    = Color(0xFF0E0E0E)

    val Divider       = Color(0x662C2C2C)
    val DividerStrong = Color(0xFF383838)

    val Fg     = Color(0xFFF5F5F8)
    val FgDim  = Color(0xFFB5B6BE)
    val FgMute = Color(0xFF7D7E86)

    // Time and playback follow the accent colour (see liveAccent()); selection
    // stays neutral and focus white.
    val AccentDim = Color(0xFF266B62)
    val FocusBg   = Color(0xFF272727)

    // Focus ring color — always pure white on TV for maximum clarity.
    val FocusRing = Color(0xFFFFFFFF)

    val LiveRed = Color(0xFFFF3B30)
    val Online  = Color(0xFF4ADE80)

    data class Brand(val bg: Color, val fg: Color)
    val BrandNews    = Brand(Color(0xFF8A2F2F), Color(0xFFFDE7D4))
    val BrandSport   = Brand(Color(0xFF0B6131), Color(0xFFEAFFF1))
    val BrandMovies  = Brand(Color(0xFF1A1A2E), Color(0xFFF5C26B))
    val BrandSeries  = Brand(Color(0xFF3A1552), Color(0xFFE9D2FF))
    val BrandKids    = Brand(Color(0xFFF3B13A), Color(0xFF1A1308))
    val BrandMusic   = Brand(Color(0xFF2A2A6E), Color(0xFFC8D4FF))
    val BrandDocs    = Brand(Color(0xFF1D3F3A), Color(0xFFCFE9E3))
    val BrandGeneral = Brand(Color(0xFF1B2B5A), Color(0xFFE8EFFB))
}

val LiveMono: FontFamily = InterFontFamily

// Set the variable font's axis, not just the weight used to select a font entry.
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal val LiveFontFamily: FontFamily = if (android.os.Build.VERSION.SDK_INT >= 26) FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.inter_variablefont_opsz_wght, weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
) else InterFontFamily

object LiveType {
    // Fixed readable sizes; row geometry does not change with focus.
    val ChannelName  = TextStyle(fontFamily = InterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.W600, letterSpacing = 0.sp, lineHeight = 15.sp)
    val ProgramTitle = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, fontWeight = FontWeight.W500, letterSpacing = 0.sp, lineHeight = 13.sp)
    val CellTitle    = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.W500, letterSpacing = 0.sp, lineHeight = 14.sp)
    val BodySynopsis = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, fontWeight = FontWeight.W400, letterSpacing = 0.sp, lineHeight = 13.sp)
    val CatLabel     = TextStyle(fontFamily = LiveFontFamily, fontSize = 12.sp, fontWeight = FontWeight.W500, letterSpacing = 0.sp, lineHeight = 15.sp)
    val SectionTag   = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, fontWeight = FontWeight.W600, letterSpacing = 0.sp, lineHeight = 13.sp)
    val Badge        = TextStyle(fontFamily = InterFontFamily, fontSize = 9.sp, fontWeight = FontWeight.W600, letterSpacing = 0.sp, lineHeight = 12.sp)
    val TimeMono     = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, fontWeight = FontWeight.W500, letterSpacing = 0.sp, lineHeight = 13.sp)
    val NumberMono   = TextStyle(fontFamily = InterFontFamily, fontSize = 9.sp, fontWeight = FontWeight.W500, letterSpacing = 0.sp, lineHeight = 12.sp)
}

/**
 * Text of a guide cell. The guide can show more or fewer rows, so the text follows the row height
 * and always fits the title and the time line under each other. [timeLiftDp] keeps the time of a
 * dense row above the progress bar.
 */
internal enum class GuideCellText(
    val title: Int, val titleLine: Int, val time: Int, val timeLine: Int, val insetDp: Float, val timeLiftDp: Float = 0f,
) {
    DENSE(10, 12, 8, 10, 1f, timeLiftDp = 1.6f),
    NORMAL(12, 14, 10, 12, 2.5f),
    ROOMY(13, 16, 11, 13, 5f),
}

internal fun guideCellText(rowHeightDp: Float): GuideCellText = when {
    // Six rows come out just under the automatic height and keep its text size.
    rowHeightDp < 30.5f -> GuideCellText.DENSE
    rowHeightDp < 44f -> GuideCellText.NORMAL
    else -> GuideCellText.ROOMY
}

/** A narrow cell has no time line, so its title may take a second line where the row is high enough. */
internal fun guideCellTitleLines(widthDp: Float, rowHeightDp: Float): Int =
    if (widthDp < 120f && rowHeightDp >= 2 * guideCellText(rowHeightDp).titleLine + 2) 2 else 1

object LiveDims {
    // Clear the visible topbar controls without reserving its decorative fade area.
    val ContentTopInset = 74.dp
    // The guide moves up this far while the top bar is away.
    val TopBarLift = 54.dp
    // Fixed tracks keep focus and drawer transitions from changing row geometry.
    val SidebarExpanded  = 232.dp
    val SidebarCollapsed = 52.dp
    // Two-line labels keep long provider categories readable without changing
    // the focus geometry while moving through the drawer.
    val SidebarRowHeight = 36.dp

    // 16:9, so the preview shows the whole picture instead of a cropped strip.
    val MiniPlayerWidth  = 352.dp
    val MiniPlayerHeight = 198.dp

    val EpgChannelColWidth = 196.dp
    val EpgChannelWideColWidth = 212.dp
    val EpgRowHeight       = 32.dp
    val EpgHeaderHeight    = 32.dp
    val EpgPxPerMinute     = 4
    val EpgHalfHourWidth   = 120.dp

    val PanelRadius     = 8.dp
    val CardRadius      = 8.dp
    val CellRadius      = 3.dp
    val VideoRadius     = 4.dp
    val FocusBorder     = 2.dp
    val ActiveIndicator = 3.dp
}

/**
 * The accent colour chosen under Settings → Appearance, falling back to white
 * like the rest of the app. Read it in composable scope; a draw lambda cannot
 * read a CompositionLocal.
 */
@Composable
fun liveAccent(): Color = LocalAccentColorOverride.current ?: Color.White

val LocalLiveColors = staticCompositionLocalOf { LiveColors }
val LocalLiveType   = staticCompositionLocalOf { LiveType }
val LocalLiveDims   = staticCompositionLocalOf { LiveDims }
