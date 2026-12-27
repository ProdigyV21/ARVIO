package com.arflix.tv.ui.screens.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.isLightMode
import com.arflix.tv.util.LocalDeviceType

internal val ProfileBackground = Color(0xFF07080B)
internal val ProfileDanger = Color(0xFFFF7A6B)
private val Idle = Color.White.copy(alpha = 0.09f)

/** No movement: Lite mode is on, or animations are switched off on this device. */
@Composable
internal fun profileMotionOff(): Boolean {
    val context = LocalContext.current
    val systemOff = remember(context) {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
    }
    return systemOff || isLightMode()
}

/**
 * The coloured light of a profile behind its picture. [x] and [y] are fractions of the screen; both
 * light and place follow the focus. Not drawn in Lite mode.
 */
@Composable
internal fun ProfileGlow(color: Color, x: Float, y: Float, modifier: Modifier = Modifier, strength: Float = 0.55f) {
    if (isLightMode()) return
    val tint by animateColorAsState(color, Motion.move(Motion.EMPHASIS), label = "profile_glow")
    val at = animateFloatAsState(x, Motion.move(Motion.EMPHASIS), label = "profile_glow_x")
    Canvas(modifier.fillMaxSize()) {
        drawGlow(tint, Offset(size.width * at.value, size.height * y), size.maxDimension * 0.55f, strength)
    }
}

/**
 * Something to press, on a remote and on a touch screen alike. The remote's focus makes it white;
 * [content] gets whether it is.
 */
@Composable
internal fun ProfilePressable(
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Idle,
    focusedColor: Color = Color.White,
    zoom: Float = 1f,
    onFocus: () -> Unit = {},
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    var hasFocus by remember { mutableStateOf(false) }
    val focused = hasFocus && !touch
    val scale = animateFloatAsState(if (focused) zoom else 1f, Motion.enter(Motion.FOCUS), label = "profile_press")
    Box(
        modifier = modifier
            .onFocusChanged {
                if (it.isFocused && !hasFocus) onFocus()
                hasFocus = it.isFocused
            }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(if (focused) focusedColor else color)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = if (touch) androidx.compose.foundation.LocalIndication.current else null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            // A disabled button keeps its place in the focus order, so a remote never gets lost.
            .then(if (!enabled && !touch) Modifier.focusable() else Modifier),
        contentAlignment = contentAlignment
    ) { content(focused) }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ProfileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val filled = primary && touch
    ProfilePressable(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        modifier = modifier.heightIn(min = if (touch) 48.dp else 40.dp).alpha(if (enabled) 1f else 0.45f),
        enabled = enabled,
        color = when {
            filled -> Color.White
            primary -> Color.White.copy(alpha = 0.20f)
            else -> Idle
        }
    ) { focused ->
        val tint = when {
            danger && focused -> Color(0xFFB3261E)
            danger -> ProfileDanger
            focused || filled -> Color.Black
            else -> Color.White
        }
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                color = tint,
                fontSize = if (touch) 15.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = InterHeadingFontFamily,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ProfileHeading(text: String, modifier: Modifier = Modifier, large: Boolean = false, align: TextAlign = TextAlign.Start) {
    val touch = LocalDeviceType.current.isTouchDevice()
    Text(
        text = text,
        color = Color.White,
        fontSize = when {
            large && !touch -> 34.sp
            large -> 28.sp
            else -> 24.sp
        },
        fontWeight = FontWeight.Bold,
        fontFamily = InterHeadingFontFamily,
        textAlign = align,
        modifier = modifier
    )
}

internal class ProfileRow(
    val key: String,
    val title: String,
    val value: String = "",
    val hint: String? = null,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

/** Rows that belong together, in one rounded block. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ProfileRowGroup(rows: List<ProfileRow>, rowModifier: (String) -> Modifier, modifier: Modifier = Modifier) {
    val touch = LocalDeviceType.current.isTouchDevice()
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f))
    ) {
        rows.forEach { row ->
            ProfilePressable(
                onClick = row.onClick,
                shape = RoundedCornerShape(if (touch) 0.dp else 14.dp),
                modifier = rowModifier(row.key).fillMaxWidth(),
                color = Color.Transparent,
                contentAlignment = Alignment.CenterStart
            ) { focused ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = if (touch) 56.dp else 44.dp)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = row.title,
                            fontSize = if (touch) 16.sp else 14.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = InterHeadingFontFamily,
                            color = when {
                                row.danger && focused -> Color(0xFFB3261E)
                                row.danger -> ProfileDanger
                                focused -> Color.Black
                                else -> Color.White
                            }
                        )
                        if (row.hint != null && (touch || focused)) Text(
                            text = row.hint,
                            fontSize = if (touch) 13.sp else 11.sp,
                            lineHeight = if (touch) 17.sp else 14.sp,
                            color = if (focused) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.6f)
                        )
                    }
                    if (row.value.isNotEmpty()) {
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = row.value,
                            fontSize = if (touch) 15.sp else 13.sp,
                            color = if (focused) Color.Black.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 170.dp)
                        )
                    }
                }
            }
        }
    }
}
