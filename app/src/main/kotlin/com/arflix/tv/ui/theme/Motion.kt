package com.arflix.tv.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import coil.decode.DataSource
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One motion language for the whole app.
 *
 * Every animation here only touches alpha, scale or translation inside a graphicsLayer block,
 * so it runs in the draw phase: no recomposition and no new measure pass per frame. That is
 * the only kind of motion the weak TV boxes can afford, and it is what makes the app feel
 * consistent instead of a mix of 25 different speeds.
 */
object Motion {
    /** OK/tap dip. */
    const val PRESS = 80
    /** Focus moving onto an element (kept at the timing the TV rows were tuned with). */
    const val FOCUS = 105
    /** Focus leaving an element, small fades, colour changes. */
    const val QUICK = 120
    /** Dialogs, panel switches, image fade-ins. */
    const val STANDARD = 180
    /** Page transitions. */
    const val EMPHASIS = 260

    /** Coming to rest: fast start, long soft landing. Used for nearly everything. */
    val Decelerate: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Leaving: starts slowly, gets out of the way. */
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)
    /** Moving between two resting places. */
    val Standard: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    /** Focus zoom per kind of element. */
    object FocusScale {
        const val CARD = 1.05f
        const val BUTTON = 1.05f
        const val ICON = 1.08f
        const val ROW = 1.03f
    }

    const val PRESSED_SCALE = 0.96f
    const val DIALOG_START_SCALE = 0.96f
    /** Panels slide up this far (dp) while they fade in. */
    const val PANEL_OFFSET_DP = 10f

    fun <T> enter(durationMillis: Int = STANDARD): TweenSpec<T> = tween(durationMillis, easing = Decelerate)
    fun <T> exit(durationMillis: Int = QUICK): TweenSpec<T> = tween(durationMillis, easing = Accelerate)
    fun <T> move(durationMillis: Int = STANDARD): TweenSpec<T> = tween(durationMillis, easing = Standard)
}

/**
 * Focus zoom with the shared timing: quick in, a little quicker out. Read the result inside a
 * graphicsLayer block (`graphicsLayer { scaleX = scale; scaleY = scale }`) so it never
 * recomposes the caller.
 */
@Composable
fun animateFocusScale(
    focused: Boolean,
    focusedScale: Float = Motion.FocusScale.BUTTON,
    label: String = "focus_scale",
): State<Float> = animateFloatAsState(
    targetValue = if (focused) focusedScale else 1f,
    animationSpec = if (focused) Motion.enter<Float>(Motion.FOCUS) else Motion.exit<Float>(Motion.QUICK),
    label = label,
)

/** Focus zoom as a modifier, draw phase only. */
fun Modifier.focusScale(focused: Boolean, focusedScale: Float = Motion.FocusScale.BUTTON): Modifier = composed {
    val scale = animateFocusScale(focused, focusedScale)
    graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Soft entrance for a dialog or sheet: fades in while it grows from 96% to 100%. Runs once,
 * when the content first appears. Focus is not affected (the content is laid out and
 * focusable from the first frame, only drawn transparent).
 */
fun Modifier.motionEnter(): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, Motion.enter(Motion.STANDARD)) }
    graphicsLayer {
        val p = progress.value
        alpha = p
        val s = Motion.DIALOG_START_SCALE + (1f - Motion.DIALOG_START_SCALE) * p
        scaleX = s
        scaleY = s
    }
}

/**
 * Drop-in for [androidx.compose.ui.window.Dialog] that opens with [motionEnter]. Files import
 * it as `MotionDialog as Dialog`, so call sites stay unchanged.
 *
 * A dialog is a window of its own, whose LocalContext is the Activity again: after a rotation
 * its resources are back in the language the app started in. So the content keeps the screen's
 * context, which holds the app language.
 */
@Composable
fun MotionDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val appContext = LocalContext.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        CompositionLocalProvider(LocalContext provides appContext) {
            Box(Modifier.motionEnter(), propagateMinConstraints = true) { content() }
        }
    }
}

/**
 * Fades artwork in when it arrives from disk or network, so posters stop popping in while a
 * row scrolls. Images already in the memory cache show at once (no fade on every recompose or
 * scroll back). Apply [modifier] to the image and call [onSuccess] from Coil's onSuccess.
 */
class NetworkImageFade internal constructor(private val scope: CoroutineScope) {
    private val alpha: MutableFloatState = mutableFloatStateOf(1f)

    val modifier: Modifier = Modifier.graphicsLayer { this.alpha = this@NetworkImageFade.alpha.floatValue }

    /** Returns true when a fade started; [onDone] runs when it has finished. */
    fun onSuccess(result: SuccessResult, onDone: () -> Unit = {}): Boolean {
        if (result.dataSource == DataSource.MEMORY_CACHE) {
            alpha.floatValue = 1f
            return false
        }
        // Set synchronously: Coil reports success before the new image is drawn.
        alpha.floatValue = 0f
        scope.launch {
            try {
                animate(0f, 1f, animationSpec = Motion.enter(Motion.STANDARD)) { v, _ -> alpha.floatValue = v }
            } finally {
                alpha.floatValue = 1f
                onDone()
            }
        }
        return true
    }
}

@Composable
fun rememberNetworkImageFade(key: Any?): NetworkImageFade {
    val scope = rememberCoroutineScope()
    return remember(key) { NetworkImageFade(scope) }
}

/** [motionEnter] for call sites that only take a modifier argument (material3 AlertDialog). */
fun motionEnterModifier(): Modifier = Modifier.motionEnter()
