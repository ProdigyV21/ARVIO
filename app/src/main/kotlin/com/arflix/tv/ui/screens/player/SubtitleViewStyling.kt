package com.arflix.tv.ui.screens.player

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView

internal fun SubtitleView.applySubtitleAppearance(
    context: Context,
    sizePreference: String,
    sizePercent: Int,
    verticalPercent: Int,
    colorPreference: String,
    stylePreference: String,
    fontPreference: String,
    preserveEmbeddedStyles: Boolean,
    inPictureInPicture: Boolean,
    outlineColorPreference: String = SubtitleEdgeStyle.DEFAULT_OUTLINE_COLOR,
) {
    val baseSizeSp = 24f
    val foregroundColor = when (colorPreference) {
        "Yellow" -> Color.YELLOW
        "Green" -> Color.GREEN
        "Cyan" -> Color.CYAN
        else -> Color.WHITE
    }
    val edgeType = if (SubtitleEdgeStyle.hasOutline(stylePreference)) {
        CaptionStyleCompat.EDGE_TYPE_OUTLINE
    } else {
        CaptionStyleCompat.EDGE_TYPE_NONE
    }
    val windowColor = if (SubtitleEdgeStyle.hasBackground(stylePreference)) {
        Color.argb(180, 0, 0, 0)
    } else {
        Color.TRANSPARENT
    }
    val typeface = resolveSubtitleTypeface(
        context = context,
        preference = fontPreference,
        bold = SubtitleEdgeStyle.isBold(stylePreference),
    )

    setStyle(
        CaptionStyleCompat(
            foregroundColor,
            Color.TRANSPARENT,
            windowColor,
            edgeType,
            SubtitleEdgeStyle.outlineArgb(outlineColorPreference),
            typeface,
        )
    )
    val pipScale = if (inPictureInPicture) 0.4f else 1f
    setFixedTextSize(
        TypedValue.COMPLEX_UNIT_SP,
        baseSizeSp * (sizePercent.coerceIn(50, 250) / 100f) * pipScale,
    )
    setBottomPaddingFraction((verticalPercent / 100f).coerceIn(0.01f, 0.88f))
    val applyEmbeddedStyles = shouldPreserveEmbeddedSubtitleStyles(
        fontPreference = fontPreference,
        stylizedSubtitlesEnabled = preserveEmbeddedStyles,
    )
    setApplyEmbeddedStyles(applyEmbeddedStyles)
    setApplyEmbeddedFontSizes(applyEmbeddedStyles)
}

/** Share of the picture that the TV controls cover: 24 dp margin, seek bar, buttons and a button's name. */
private const val TV_CONTROLS_VERTICAL_PCT = 23

/** The subtitle height to draw at; a subtitle the user already placed higher stays where it is. */
internal fun subtitleVerticalPctAbove(controlsOnScreen: Boolean, preferredPct: Int): Int =
    if (controlsOnScreen) maxOf(preferredPct, TV_CONTROLS_VERTICAL_PCT) else preferredPct
