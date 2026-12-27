package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arflix.tv.ui.screens.player.SubtitleEdgeStyle
import com.arflix.tv.ui.screens.player.SubtitlePlacementPrefs

/** The subtitle settings as they are stored. */
internal data class SubtitleLook(
    val size: String,
    val color: String,
    val position: String,
    val style: String,
    val outline: String,
    val font: String,
)

internal fun subtitleTextColor(name: String): Color = when (name.lowercase()) {
    "yellow" -> Color(0xFFFFFF00)
    "green" -> Color(0xFF00FF00)
    "cyan" -> Color(0xFF00FFFF)
    else -> Color.White
}

/** A drawn film scene with a line of subtitles in [look], sized as on a full screen of this shape. */
@Composable
internal fun SubtitleLookExample(look: SubtitleLook, text: String, fontFamily: FontFamily, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(16.dp)).drawBehind { drawEveningScene() }) {
        val screen = maxHeight
        val size = screen * (0.066f * SubtitlePlacementPrefs.defaultSizePct(look.size) / 100f)
        val fontSize = with(LocalDensity.current) { size.toSp() }
        val style = TextStyle(
            fontFamily = fontFamily,
            fontWeight = if (SubtitleEdgeStyle.isBold(look.style)) FontWeight.Bold else FontWeight.Normal,
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
            textAlign = TextAlign.Center,
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .padding(horizontal = 20.dp)
                    .padding(bottom = screen * (SubtitlePlacementPrefs.defaultVerticalPct(look.position) / 100f) + 4.dp)
                    .then(
                        if (SubtitleEdgeStyle.hasBackground(look.style)) {
                            Modifier.background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 8.dp, vertical = 2.dp)
                        } else Modifier
                    ),
            ) {
                if (SubtitleEdgeStyle.hasOutline(look.style)) {
                    val width = with(LocalDensity.current) { (size * 0.18f).toPx() }
                    Text(
                        text,
                        style = style.copy(drawStyle = Stroke(width, join = StrokeJoin.Round)),
                        color = Color(SubtitleEdgeStyle.outlineArgb(look.outline)),
                    )
                }
                Text(text, style = style, color = subtitleTextColor(look.color))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEveningScene() {
    drawRect(
        Brush.verticalGradient(
            0f to Color(0xFF1D2B4C), 0.45f to Color(0xFF6A5C80), 0.72f to Color(0xFFD08A68), 1f to Color(0xFF8A5648),
        )
    )
    val sun = Offset(size.width * 0.72f, size.height * 0.55f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD08A), Color(0x00FFD08A)), sun, size.width * 0.17f), size.width * 0.17f, sun)
    fun ridge(color: Color, vararg points: Pair<Float, Float>) {
        val path = Path().apply {
            moveTo(0f, size.height)
            points.forEach { (x, y) -> lineTo(size.width * x, size.height * y) }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color)
    }
    ridge(Color(0xFF2B2A3E), 0f to 0.82f, 0.14f to 0.68f, 0.30f to 0.80f, 0.46f to 0.60f, 0.62f to 0.77f, 0.79f to 0.65f, 1f to 0.82f)
    ridge(Color(0xFF10151F), 0f to 0.93f, 0.22f to 0.82f, 0.43f to 0.92f, 0.66f to 0.80f, 1f to 0.94f)
}
