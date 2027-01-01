@file:Suppress("unused", "UNUSED_PARAMETER", "ktlint")
package androidx.tv.material3

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

/** The few parts of Android TV's material library that the phone and tablet screens use too, with its measures and colours. */
@RequiresOptIn(level = RequiresOptIn.Level.WARNING) annotation class ExperimentalTvMaterial3Api
@Immutable class ColorScheme(val primary: Color, val onPrimary: Color, val primaryContainer: Color, val onPrimaryContainer: Color, val secondary: Color, val onSecondary: Color, val secondaryContainer: Color, val onSecondaryContainer: Color, val tertiary: Color, val onTertiary: Color, val tertiaryContainer: Color, val onTertiaryContainer: Color, val background: Color, val onBackground: Color, val surface: Color, val onSurface: Color, val surfaceVariant: Color, val onSurfaceVariant: Color, val error: Color, val onError: Color, val border: Color, val inverseSurface: Color, val inverseOnSurface: Color)
fun darkColorScheme(primary: Color = Color(0xFFA8C8FF), onPrimary: Color = Color(0xFF003062), primaryContainer: Color = Color(0xFF00468A), onPrimaryContainer: Color = Color(0xFFD6E3FF), secondary: Color = Color(0xFFBDC7DC), onSecondary: Color = Color(0xFF273141), secondaryContainer: Color = Color(0xFF3E4758), onSecondaryContainer: Color = Color(0xFFD9E3F8), tertiary: Color = Color(0xFFDCBCE1), onTertiary: Color = Color(0xFF3E2845), tertiaryContainer: Color = Color(0xFF563E5C), onTertiaryContainer: Color = Color(0xFFF9D8FE), background: Color = Color(0xFF1A1C1E), onBackground: Color = Color(0xFFE3E2E6), surface: Color = Color(0xFF1A1C1E), onSurface: Color = Color(0xFFE3E2E6), surfaceVariant: Color = Color(0xFF43474E), onSurfaceVariant: Color = Color(0xFFC4C6CF), error: Color = Color(0xFFF2B8B5), onError: Color = Color(0xFF601410), border: Color = Color(0xFF8E9099), inverseSurface: Color = Color(0xFFE3E2E6), inverseOnSurface: Color = Color(0xFF313033)) =
    ColorScheme(primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, onSecondary, secondaryContainer, onSecondaryContainer, tertiary, onTertiary, tertiaryContainer, onTertiaryContainer, background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, error, onError, border, inverseSurface, inverseOnSurface)
internal val LocalColorScheme = staticCompositionLocalOf { darkColorScheme() }
private val Base = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
private val BodyLarge = Base.copy(fontWeight = FontWeight.W400, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = .5.sp)
private val LabelLarge = Base.copy(fontWeight = FontWeight.W500, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .1.sp)
val LocalTextStyle = compositionLocalOf(structuralEqualityPolicy()) { Base }
val LocalContentColor = compositionLocalOf { Color.White }
object MaterialTheme { val colorScheme: ColorScheme @Composable @ReadOnlyComposable get() = LocalColorScheme.current }
@Composable fun MaterialTheme(colorScheme: ColorScheme = LocalColorScheme.current, content: @Composable () -> Unit) { CompositionLocalProvider(LocalColorScheme provides colorScheme, LocalTextStyle provides BodyLarge, content = content) }
@Composable fun ProvideTextStyle(value: TextStyle, content: @Composable () -> Unit) { val m = LocalTextStyle.current.merge(value); CompositionLocalProvider(LocalTextStyle provides m, content = content) }

@Composable fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontStyle: FontStyle? = null, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified, textDecoration: TextDecoration? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1, onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current) {
    val c = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    BasicText(text, modifier, style.merge(color = c, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign ?: TextAlign.Unspecified, lineHeight = lineHeight, fontFamily = fontFamily, textDecoration = textDecoration, fontStyle = fontStyle, letterSpacing = letterSpacing), onTextLayout, overflow, softWrap, maxLines, minLines)
}
@Composable fun Text(text: AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontStyle: FontStyle? = null, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified, textDecoration: TextDecoration? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1, inlineContent: Map<String, InlineTextContent> = mapOf(), onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current) {
    val c = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    BasicText(text, modifier, style.merge(color = c, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign ?: TextAlign.Unspecified, lineHeight = lineHeight, fontFamily = fontFamily, textDecoration = textDecoration, fontStyle = fontStyle, letterSpacing = letterSpacing), onTextLayout, overflow, softWrap, maxLines, minLines, inlineContent)
}
@Composable fun Icon(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) = Icon(rememberVectorPainter(imageVector), contentDescription, modifier, tint)
@Composable fun Icon(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val s = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription; role = Role.Image } else Modifier; val i = painter.intrinsicSize
    Box(modifier.then(if (i.isUnspecified || i.width.isInfinite() && i.height.isInfinite()) Modifier.size(24.dp) else Modifier).paint(painter, colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint), contentScale = ContentScale.Fit).then(s))
}

@Immutable class Border(val border: BorderStroke, val inset: Dp = 0.dp, val shape: Shape? = null) { companion object { val None = Border(BorderStroke(0.dp, Color.Transparent)) } }
@Immutable class SurfaceColors internal constructor(val box: Color, val ink: Color, val fBox: Color, val fInk: Color, val pBox: Color, val pInk: Color, val dBox: Color, val dInk: Color)
@Immutable class SurfaceShape internal constructor(val shape: Shape, val focused: Shape, val pressed: Shape)
@Immutable class SurfaceBorder internal constructor(val border: Border, val focused: Border, val pressed: Border)
@Immutable class SurfaceScale internal constructor(val scale: Float, val focused: Float, val pressed: Float)
@Immutable class SurfaceGlow internal constructor()
typealias ButtonColors = SurfaceColors
object ClickableSurfaceDefaults {
    @Composable @ReadOnlyComposable fun shape(shape: Shape = RoundedCornerShape(8.dp), focusedShape: Shape = shape, pressedShape: Shape = shape, disabledShape: Shape = shape, focusedDisabledShape: Shape = disabledShape) = SurfaceShape(shape, focusedShape, pressedShape)
    @Composable @ReadOnlyComposable fun colors(containerColor: Color = MaterialTheme.colorScheme.surface, contentColor: Color = MaterialTheme.colorScheme.onSurface, focusedContainerColor: Color = MaterialTheme.colorScheme.inverseSurface, focusedContentColor: Color = MaterialTheme.colorScheme.inverseOnSurface, pressedContainerColor: Color = focusedContainerColor, pressedContentColor: Color = focusedContentColor, disabledContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f), disabledContentColor: Color = MaterialTheme.colorScheme.onSurface) = SurfaceColors(containerColor, contentColor, focusedContainerColor, focusedContentColor, pressedContainerColor, pressedContentColor, disabledContainerColor, disabledContentColor)
    fun scale(scale: Float = 1f, focusedScale: Float = 1.1f, pressedScale: Float = scale, disabledScale: Float = scale, focusedDisabledScale: Float = disabledScale) = SurfaceScale(scale, focusedScale, pressedScale)
    fun border(border: Border = Border.None, focusedBorder: Border = border, pressedBorder: Border = focusedBorder, disabledBorder: Border = border, focusedDisabledBorder: Border = border) = SurfaceBorder(border, focusedBorder, pressedBorder)
    fun glow() = SurfaceGlow()
}
@Composable fun Surface(onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, enabled: Boolean = true, tonalElevation: Dp = 0.dp, shape: SurfaceShape = ClickableSurfaceDefaults.shape(), colors: SurfaceColors = ClickableSurfaceDefaults.colors(), scale: SurfaceScale = ClickableSurfaceDefaults.scale(), border: SurfaceBorder = ClickableSurfaceDefaults.border(), glow: SurfaceGlow = ClickableSurfaceDefaults.glow(), interactionSource: MutableInteractionSource? = null, content: @Composable BoxScope.() -> Unit) {
    val i = interactionSource ?: remember { MutableInteractionSource() }; val f by i.collectIsFocusedAsState(); val p by i.collectIsPressedAsState(); val z by animateFloatAsState(if (p) scale.pressed else if (f) scale.focused else scale.scale)
    val s = if (p) shape.pressed else if (f) shape.focused else shape.shape; val b = if (p) border.pressed else if (f) border.focused else border.border
    CompositionLocalProvider(LocalContentColor provides (if (!enabled) colors.dInk else if (p) colors.pInk else if (f) colors.fInk else colors.ink)) {
        Box(modifier.graphicsLayer { scaleX = z; scaleY = z }.then(if (b.border.width > 0.dp) Modifier.border(b.border, b.shape ?: s) else Modifier).background(if (!enabled) colors.dBox else if (p) colors.pBox else if (f) colors.fBox else colors.box, s).clip(s).clickable(i, null, enabled, role = null, onClick = onClick), propagateMinConstraints = true, content = content)
    }
}
object ButtonDefaults {
    val ContentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp); val IconSize = 18.dp; val IconSpacing = 8.dp
    fun shape(shape: Shape = CircleShape, focusedShape: Shape = shape, pressedShape: Shape = shape, disabledShape: Shape = shape, focusedDisabledShape: Shape = disabledShape) = SurfaceShape(shape, focusedShape, pressedShape)
    @Composable @ReadOnlyComposable fun colors(containerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .8f), contentColor: Color = MaterialTheme.colorScheme.onSurface, focusedContainerColor: Color = MaterialTheme.colorScheme.onSurface, focusedContentColor: Color = MaterialTheme.colorScheme.inverseOnSurface, pressedContainerColor: Color = focusedContainerColor, pressedContentColor: Color = focusedContentColor, disabledContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f), disabledContentColor: Color = MaterialTheme.colorScheme.onSurface) = SurfaceColors(containerColor, contentColor, focusedContainerColor, focusedContentColor, pressedContainerColor, pressedContentColor, disabledContainerColor, disabledContentColor)
    fun scale(scale: Float = 1f, focusedScale: Float = 1.1f, pressedScale: Float = scale, disabledScale: Float = scale, focusedDisabledScale: Float = disabledScale) = SurfaceScale(scale, focusedScale, pressedScale)
    fun border(border: Border = Border.None, focusedBorder: Border = border, pressedBorder: Border = focusedBorder, disabledBorder: Border = border, focusedDisabledBorder: Border = border) = SurfaceBorder(border, focusedBorder, pressedBorder)
    fun glow() = SurfaceGlow()
}
@Composable fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, enabled: Boolean = true, scale: SurfaceScale = ButtonDefaults.scale(), glow: SurfaceGlow = ButtonDefaults.glow(), shape: SurfaceShape = ButtonDefaults.shape(), colors: SurfaceColors = ButtonDefaults.colors(), tonalElevation: Dp = 0.dp, border: SurfaceBorder = ButtonDefaults.border(), contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit) {
    Surface(onClick, modifier.semantics { role = Role.Button }, onLongClick, enabled, tonalElevation, shape, colors, scale, border, glow, interactionSource) { ProvideTextStyle(LabelLarge) { Row(Modifier.defaultMinSize(58.dp, 40.dp).padding(contentPadding), Arrangement.Center, Alignment.CenterVertically, content) } }
}
