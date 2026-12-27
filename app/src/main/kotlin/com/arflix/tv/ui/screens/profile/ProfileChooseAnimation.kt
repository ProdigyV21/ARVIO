package com.arflix.tv.ui.screens.profile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.arflix.tv.data.model.Profile
import com.arflix.tv.ui.components.ProfileAvatarVisual
import com.arflix.tv.ui.components.ProfilePictures
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** One profile being opened. Times are in milliseconds, so the parts line up like in a timeline. */
internal class ChooseRun(
    val profile: Profile,
    /** The tile it starts from, in window pixels. Null: it appears in the middle. */
    val from: Rect?,
    val fromCorner: Float,
    /** No movement and no light: Lite mode, or animations are off on this device. */
    val calm: Boolean
) {
    val kids = profile.isKidsProfile && !calm
    val glow: Color = ProfilePictures.glowOf(profile)
    val arriveMs = when {
        calm -> CALM_MS
        kids -> KIDS_ARRIVE_MS
        else -> ARRIVE_MS
    }
    val leaveMs = if (calm) CALM_MS else LEAVE_MS

    val time = Animatable(0f)
    val waiting = Animatable(0f)
    val leaving = Animatable(0f)

    /** Home is opening underneath. */
    var entered by mutableStateOf(false)

    private companion object {
        const val ARRIVE_MS = 640
        const val KIDS_ARRIVE_MS = 900
        const val LEAVE_MS = 540
        const val CALM_MS = 160
    }
}

/**
 * The step from "Who's watching?" to Home. It runs above the navigation, because it starts on one
 * screen and ends on the other: the picture grows into a circle in its own light, a ring closes
 * around it and turns until Home has something to show, then the picture flies to its place in the
 * menu while Home fades in.
 */
internal object ProfileChoose {
    var run by mutableStateOf<ChooseRun?>(null)
        private set

    /** Where Home shows the profile, in window pixels. */
    var target by mutableStateOf<Rect?>(null)

    private var homeReady by mutableStateOf(false)

    fun start(run: ChooseRun) {
        target = null
        homeReady = false
        this.run = run
    }

    /** Home has its first rows. */
    fun onHomeReady() {
        if (run != null) homeReady = true
    }

    fun cancel() {
        run = null
    }

    fun finish(run: ChooseRun) {
        if (this.run === run) this.run = null
    }

    suspend fun awaitHome() = snapshotFlow { homeReady }.first { it }

    /** Home settles into place while it appears. */
    fun homeScale(): Float = run?.takeIf { it.entered && !it.calm }?.let { mix(1.05f, 1f, easeOut(it.leaving.value)) } ?: 1f
}

/** Marks the profile picture in Home's menu, where the chosen picture lands. */
internal fun Modifier.profileChooseTarget(): Modifier = composed {
    val run = ProfileChoose.run ?: return@composed this
    this
        .onGloballyPositioned { if (it.isAttached) ProfileChoose.target = it.boundsInWindow() }
        // The flying one takes its place until it has landed.
        .graphicsLayer { alpha = if (run.calm) 1f else 0f }
}

/** Draws [ProfileChoose.run] over everything else. */
@Composable
internal fun ProfileChooseOverlay(modifier: Modifier = Modifier) {
    val run = ProfileChoose.run ?: return
    LaunchedEffect(run) {
        launch { run.time.animateTo(run.arriveMs.toFloat(), tween(run.arriveMs, easing = LinearEasing)) }
        snapshotFlow { run.entered }.first { it }
        val wait = launch {
            delay(250)
            run.waiting.animateTo(1f, tween(220))
        }
        // A slow start of Home is no reason to keep someone out of it.
        withTimeoutOrNull(HOME_WAIT_MS) { ProfileChoose.awaitHome() }
        wait.cancel()
        repeat(2) { withFrameNanos { } }
        run.leaving.animateTo(1f, tween(run.leaveMs, easing = LinearEasing))
        ProfileChoose.finish(run)
    }

    var origin by remember { mutableStateOf(Offset.Zero) }
    val turn = if (run.calm) null else rememberInfiniteTransition(label = "profile_choose")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "ring")

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() }
            // Nothing underneath can be tapped until Home is there.
            .pointerInput(run) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (run.leaving.value == 0f) event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        val big = (minOf(maxWidth, maxHeight) * 0.52f).coerceAtMost(230.dp)
        val density = LocalDensity.current
        val bigPx = with(density) { big.toPx() }
        val center = with(density) { Offset(maxWidth.toPx() / 2f, maxHeight.toPx() * 0.489f) }

        fun frame() = chooseFrame(run, bigPx, center, origin, density.density)

        Canvas(Modifier.fillMaxSize()) {
            val f = frame()
            // Drawn past the edges: the system bars are outside this box on a phone.
            if (f.dark > 0f) drawRect(Color.Black, Offset(-size.width, -size.height), Size(size.width * 3, size.height * 3), alpha = f.dark)
            if (f.light > 0f) drawGlow(run.glow, f.center, size.maxDimension * 0.55f * f.lightScale, f.light)
            drawRing(run, f, turn?.value ?: 0f)
            if (run.kids) drawConfetti(run.time.value, center)
        }

        Box(
            modifier = Modifier
                .size(big)
                .align(Alignment.TopStart)
                .graphicsLayer {
                    val f = frame()
                    translationX = f.center.x - bigPx / 2f
                    translationY = f.center.y - bigPx / 2f
                    scaleX = f.size / bigPx
                    scaleY = f.size / bigPx
                    rotationZ = f.tilt
                    alpha = f.picture
                    shape = RoundedCornerShape(f.corner * bigPx / f.size)
                    clip = true
                }
        ) {
            ProfileAvatarVisual(
                profile = run.profile,
                letterFontSize = with(density) { (big * 0.4f).toSp() },
                iconPadding = big * 0.12f
            )
        }
    }
}

private const val HOME_WAIT_MS = 2_500L

private class ChooseFrame(
    val center: Offset,
    val size: Float,
    val corner: Float,
    val picture: Float,
    val tilt: Float,
    val dark: Float,
    val light: Float,
    val lightScale: Float,
    val ring: Float
)

private fun chooseFrame(run: ChooseRun, big: Float, middle: Offset, origin: Offset, density: Float): ChooseFrame {
    val k = run.time.value
    if (run.calm) {
        val seen = easeOut(part(k, 0f, run.arriveMs.toFloat())) * (1f - run.leaving.value)
        return ChooseFrame(middle, big, big / 2f, seen, 0f, maxOf(seen, if (run.entered) 1f - run.leaving.value else 0f), 0f, 1f, 0f)
    }
    val leave = run.leaving.value * run.leaveMs
    val target = ProfileChoose.target?.translate(-origin.x, -origin.y)
    val fly = if (target != null) easeInOut(part(leave, 0f, 460f)) else 0f

    val from = run.from?.translate(-origin.x, -origin.y)
    val fromCenter = from?.center ?: middle
    val fromSize = from?.width ?: (big * 0.8f)
    val dip = if (k < 80f) 1f - 0.05f * (k / 80f) else mix(0.95f, 1f, easeOut(part(k, 80f, 140f)))

    val p = if (run.kids) part(k, 60f, 520f) else easeInOut(part(k, 60f, 360f))
    val travel = if (run.kids) easeOut(p) else p
    val grow = if (run.kids) spring(p) else p
    val hop = if (run.kids) sin(PI.toFloat() * p) * 52f * density else 0f

    var center = Offset(mix(fromCenter.x, middle.x, travel), mix(fromCenter.y, middle.y, travel) - hop)
    var size = mix(fromSize * dip, big, grow)
    val atRest = mix(run.fromCorner, size / 2f, travel.coerceIn(0f, 1f))
    if (target != null) {
        center = Offset(mix(center.x, target.center.x, fly), mix(center.y, target.center.y, fly))
        size = mix(size, target.width, fly)
    } else {
        size *= 1f + 0.12f * easeOut(part(leave, 0f, 300f))
    }
    val corner = if (target != null) mix(atRest, size / 2f, fly) else atRest.coerceAtMost(size / 2f)
    return ChooseFrame(
        center = center,
        size = size,
        corner = corner,
        picture = if (target != null) 1f else 1f - easeOut(part(leave, 0f, 300f)),
        tilt = if (run.kids) sin(k / 70f) * 7f * (1f - k / 800f).coerceAtLeast(0f) else 0f,
        dark = easeOut(part(k, 60f, 260f)) * (1f - easeOut(part(leave, 40f, 480f))),
        light = mix(0.62f, 0.95f, travel) * (1f - easeOut(part(leave, 160f, 360f))),
        lightScale = mix(1f, 1.35f, travel) * mix(1f, 0.35f, fly),
        ring = if (run.kids) 0f else easeInOut(part(k, 180f, 460f)) * (1f - part(leave, 80f, 240f))
    )
}

/** A soft light: a radial gradient, cheap enough for a slow TV box (no blur). */
internal fun DrawScope.drawGlow(color: Color, center: Offset, radius: Float, strength: Float) {
    if (radius <= 1f || strength <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            0f to color,
            0.37f to color.copy(alpha = 0.40f),
            0.69f to color.copy(alpha = 0.13f),
            1f to Color.Transparent,
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center,
        alpha = strength.coerceIn(0f, 1f)
    )
}

/** Closes around the picture; while Home is not ready it opens a little and turns. */
private fun DrawScope.drawRing(run: ChooseRun, frame: ChooseFrame, turn: Float) {
    val drawn = if (run.kids) run.waiting.value * (1f - run.leaving.value * 3f) else frame.ring
    if (drawn <= 0.02f) return
    val waiting = run.waiting.value
    val radius = frame.size / 2f + 12.dp.toPx()
    val sweep = 360f * (if (run.kids || run.leaving.value > 0f) 1f else drawn) * (1f - 0.24f * waiting)
    drawArc(
        color = Color.White,
        startAngle = -90f + turn * waiting,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(frame.center.x - radius, frame.center.y - radius),
        size = Size(radius * 2f, radius * 2f),
        alpha = if (run.leaving.value > 0f || run.kids) drawn.coerceIn(0f, 1f) else 1f,
        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
    )
}

private val CONFETTI = listOf(Color(0xFFFFD54A), Color(0xFFFF6F91), Color(0xFF5CC8FF), Color(0xFF8BE36B), Color(0xFFC47BEA))

private fun DrawScope.drawConfetti(k: Float, middle: Offset) {
    val count = 26
    val b = part(k, 330f, 570f)
    if (b <= 0f || b >= 1f) return
    val unit = size.minDimension / 720f
    repeat(count) { i ->
        val angle = i / count.toFloat() * 2f * PI.toFloat() + (i % 3) * 0.3f
        val distance = (190 + (i * 53) % 210) * easeOut(b) * unit
        val at = Offset(
            middle.x + cos(angle) * distance * 1.35f,
            middle.y + sin(angle) * distance + 160f * b * b * unit
        )
        drawCircle(
            color = CONFETTI[i % CONFETTI.size],
            radius = (6 + (i * 7) % 16 / 2) * unit,
            center = at,
            alpha = 1f - part(b, 0.65f, 0.35f)
        )
    }
}

internal fun mix(a: Float, b: Float, p: Float): Float = a + (b - a) * p

/** How far [t] is through the part that starts at [start] and takes [length], 0 to 1. */
internal fun part(t: Float, start: Float, length: Float): Float = ((t - start) / length).coerceIn(0f, 1f)

internal fun easeOut(p: Float): Float = 1f - (1f - p).pow(3)

internal fun easeInOut(p: Float): Float = if (p < 0.5f) 4f * p * p * p else 1f - (-2f * p + 2f).pow(3) / 2f

private fun spring(p: Float): Float = if (p <= 0f) 0f else if (p >= 1f) 1f else 1f - exp(-6f * p) * cos(9f * p)
