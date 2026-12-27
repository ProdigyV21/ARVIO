package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.ui.components.LocalSettingsRowPlacement
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.settingsRowSurface
import com.arflix.tv.ui.screens.home.TvHomeStyle
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary

internal fun TvHomeStyle.label(): Int = when (this) {
    TvHomeStyle.CLASSIC -> R.string.home_style_classic
    TvHomeStyle.CARDS -> R.string.home_style_cards
    TvHomeStyle.CARDS_HERO -> R.string.home_style_cards_hero
}

internal fun TvHomeStyle.description(): Int = when (this) {
    TvHomeStyle.CLASSIC -> R.string.home_style_classic_desc
    TvHomeStyle.CARDS -> R.string.netflix_home_style_desc
    TvHomeStyle.CARDS_HERO -> R.string.home_style_cards_hero_desc
}

/** Settings > Interface: the TV Home style. While focused it opens and draws the three styles side by side. */
@Composable
internal fun HomeStyleTvRow(style: TvHomeStyle, isFocused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!isFocused) {
        SettingsRow(
            title = stringResource(R.string.home_style),
            subtitle = stringResource(style.description()),
            value = stringResource(style.label()),
            isFocused = false,
            onClick = onClick,
            modifier = modifier
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer()
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .settingsRowSurface(true, LocalSettingsRowPlacement.current)
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = stringResource(R.string.home_style),
            style = ArflixTypography.cardTitle.copy(fontSize = 14.5.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = stringResource(style.description()),
            style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = Color.White.copy(alpha = 0.7f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(Modifier.fillMaxWidth().padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvHomeStyle.entries.forEach { option ->
                val selected = option == style
                val shape = RoundedCornerShape(7.dp)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(shape)
                            .background(Color(0xFF0A0B0D))
                            .drawBehind {
                                scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) { drawHomeStyle(option) }
                            }
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) SuccessGreen else Color.White.copy(alpha = 0.12f),
                                shape
                            )
                    )
                    Text(
                        text = stringResource(option.label()),
                        style = ArflixTypography.caption.copy(
                            fontFamily = InterHeadingFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

private val SketchLine = Color.White.copy(alpha = 0.22f)
private val SketchFocus = Color(0xFFA3ABBB)
private val SketchPicture = listOf(Color(0xFF1A1C20), Color(0xFF4F576A))

/** A sketch of a Home style in fractions of the picture: the artwork, the title's lines and one row of cards. */
private fun DrawScope.drawHomeStyle(style: TvHomeStyle) {
    fun block(x: Float, y: Float, w: Float, h: Float, color: Color = SketchLine) = drawRoundRect(
        color, Offset(x * size.width, y * size.height), Size(w * size.width, h * size.height), CornerRadius(3.dp.toPx())
    )
    val picture = Brush.horizontalGradient(SketchPicture)
    when (style) {
        TvHomeStyle.CLASSIC -> {
            drawRect(picture, size = Size(size.width, size.height * 0.62f))
            block(0.05f, 0.24f, 0.30f, 0.08f, Color.White.copy(alpha = 0.6f))
            block(0.05f, 0.37f, 0.40f, 0.04f)
            repeat(4) { block(0.05f + it * 0.28f, 0.68f, 0.26f, 0.25f, if (it == 0) SketchFocus else SketchLine) }
        }
        TvHomeStyle.CARDS -> {
            drawRoundRect(
                picture, Offset(0.05f * size.width, 0.10f * size.height),
                Size(0.90f * size.width, 0.42f * size.height), CornerRadius(4.dp.toPx())
            )
            block(0.05f, 0.60f, 0.30f, 0.33f, SketchFocus)
            repeat(5) { block(0.37f + it * 0.14f, 0.60f, 0.12f, 0.33f) }
        }
        TvHomeStyle.CARDS_HERO -> {
            drawRect(picture)
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.85f to Color(0xFF0A0B0D)))
            block(0.05f, 0.14f, 0.30f, 0.09f, Color.White.copy(alpha = 0.6f))
            block(0.05f, 0.29f, 0.43f, 0.04f)
            block(0.05f, 0.37f, 0.35f, 0.04f)
            block(0.05f, 0.53f, 0.36f, 0.40f, SketchFocus)
            repeat(4) { block(0.43f + it * 0.16f, 0.53f, 0.14f, 0.40f) }
        }
    }
}
