package com.arflix.tv.ui.screens.profile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.Profile
import com.arflix.tv.ui.components.ProfileAvatarVisual
import com.arflix.tv.ui.components.ProfilePictures
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.PinAttempts
import com.arflix.tv.util.PinUtil
import kotlinx.coroutines.delay

/** New PINs have four digits. Older ones may have five and keep working. */
private const val PIN_LENGTH = 4
private const val OLD_PIN_LENGTH = 5

/** After four digits that do not fit: long enough to type the fifth of an older PIN unnoticed. */
private const val WRONG_PIN_DELAY_MS = 450L

/**
 * The PIN pad. With [storedPin] it checks the PIN itself: the right one goes to [onPinConfirmed] at
 * the fourth digit, a wrong one shakes the dots, and after several wrong ones the pad waits (see
 * [PinAttempts]). Without it every entry goes to [onPinConfirmed] after Confirm, and
 * [pinError] says what was wrong. [isSetup] asks for a new PIN twice.
 */
@Composable
fun PinEntryDialog(
    title: String = stringResource(R.string.profile_enter_pin),
    onPinConfirmed: (String) -> Unit,
    onDismiss: () -> Unit,
    isSetup: Boolean = false,
    pinError: String = "",
    // Setup only: the line under the title; null keeps the profile-lock wording.
    setupHint: String? = null,
    storedPin: String? = null,
    profile: Profile? = null,
    // Null hides "Forgot PIN?": there is no account that could prove who is asking.
    onForgotPin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val attempts = remember(context) { PinAttempts.of(context) }
    var digits by remember { mutableStateOf("") }
    var firstEntry by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(pinError) }
    // Four wrong digits stay in place: one more can complete an older, longer PIN.
    var rejected by remember { mutableStateOf(false) }
    var shakes by remember { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }

    val wrongMessage = stringResource(R.string.live_group_pin_incorrect)
    val mismatchMessage = stringResource(R.string.profile_pin_mismatch_retry)
    val freeEntry = !isSetup && storedPin == null

    val wait by produceState(attempts.secondsLeft(), attempts, storedPin) {
        if (storedPin == null) {
            value = 0
        } else attempts.blockedUntil.collect {
            do {
                value = attempts.secondsLeft()
                if (value > 0) delay(500)
            } while (value > 0)
        }
    }

    fun fail(message: String) {
        error = message
        shakes++
    }

    LaunchedEffect(pinError) {
        if (pinError.isNotEmpty()) {
            digits = ""
            fail(pinError)
        }
    }
    LaunchedEffect(shakes) {
        if (shakes > 0) shake.animateTo(0f, keyframes {
            durationMillis = 380
            -1f at 60
            1f at 130
            -0.7f at 200
            0.5f at 270
            0f at 380
        })
    }

    fun submit(entry: String) {
        when {
            freeEntry -> if (PinUtil.isValidPin(entry)) {
                digits = ""
                onPinConfirmed(entry)
            }
            isSetup -> {
                val first = firstEntry
                digits = ""
                when (first) {
                    null -> firstEntry = entry
                    entry -> onPinConfirmed(entry)
                    // Start over: which of the two was the typo is anyone's guess.
                    else -> {
                        firstEntry = null
                        fail(mismatchMessage)
                    }
                }
            }
        }
    }

    // A full entry of an existing PIN. Runs beside the typing, so a fifth digit can still come.
    LaunchedEffect(digits, storedPin) {
        if (isSetup || storedPin == null || rejected || digits.length != PIN_LENGTH) return@LaunchedEffect
        if (PinUtil.verifyPin(digits, storedPin)) {
            if (attempts.check(digits, storedPin)) onPinConfirmed(digits)
            return@LaunchedEffect
        }
        delay(WRONG_PIN_DELAY_MS)
        attempts.check(digits, storedPin)
        rejected = true
        fail(wrongMessage)
    }

    // Four wrong digits are counted after a short wait (below). Typing on or erasing ends that wait,
    // so the try is counted here: otherwise typing without a pause tried PIN after PIN for free.
    fun countUnfinishedTry() {
        if (!isSetup && storedPin != null && !rejected && digits.length == PIN_LENGTH) attempts.check(digits, storedPin)
    }

    fun typeDigit(digit: Char) {
        if (wait > 0) return
        error = ""
        val next = digits + digit
        when {
            freeEntry -> digits = next.take(OLD_PIN_LENGTH)
            isSetup -> if (next.length == PIN_LENGTH) submit(next) else digits = next
            next.length > PIN_LENGTH -> {
                if (attempts.checkLonger(next, storedPin)) {
                    digits = next
                    onPinConfirmed(next)
                } else {
                    // Not an older PIN, so this is the first digit of another try.
                    countUnfinishedTry()
                    digits = if (attempts.secondsLeft() > 0) "" else digit.toString()
                    rejected = false
                }
            }
            else -> digits = next
        }
    }

    fun erase() {
        error = ""
        countUnfinishedTry()
        digits = if (rejected) "" else digits.dropLast(1)
        rejected = false
    }

    val touch = LocalDeviceType.current.isTouchDevice()
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!touch) {
            delay(150)
            runCatching { firstKey.requestFocus() }
        }
    }

    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !touch)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ProfileBackground)
                .onPreviewKeyEvent { event ->
                    // Number keys type the PIN directly, wherever the focus is.
                    val code = event.nativeKeyEvent.keyCode
                    val digit = when (code) {
                        in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 ->
                            '0' + (code - android.view.KeyEvent.KEYCODE_0)
                        in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 ->
                            '0' + (code - android.view.KeyEvent.KEYCODE_NUMPAD_0)
                        else -> null
                    }
                    val isDelete = code == android.view.KeyEvent.KEYCODE_DEL
                    if (digit == null && !isDelete) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) {
                        if (digit != null) typeDigit(digit) else erase()
                    }
                    true
                },
            contentAlignment = Alignment.Center
        ) {
            if (profile != null) ProfileGlow(
                ProfilePictures.glowOf(profile),
                x = if (touch) 0.5f else 0.3f,
                y = if (touch) 0.15f else 0.45f,
                strength = 0.45f
            )
            val head: @Composable () -> Unit = {
                PinHead(
                    profile = profile,
                    title = if (firstEntry != null) stringResource(R.string.profile_pin_repeat) else title,
                    hint = when {
                        wait > 0 -> stringResource(R.string.profile_pin_wait, wait)
                        error.isNotEmpty() -> error
                        firstEntry != null -> stringResource(R.string.profile_pin_reenter)
                        isSetup -> setupHint ?: stringResource(R.string.profile_pin_new_hint)
                        else -> ""
                    },
                    isError = wait > 0 || error.isNotEmpty(),
                    filled = digits.length,
                    length = if (freeEntry || digits.length > PIN_LENGTH) OLD_PIN_LENGTH else PIN_LENGTH,
                    shake = { shake.value }
                )
            }
            val pad: @Composable () -> Unit = {
                PinKeys(
                    firstKey = firstKey,
                    onDigit = ::typeDigit,
                    onErase = ::erase,
                    onConfirm = if (freeEntry) ({ submit(digits) }) else null,
                    onForgotPin = onForgotPin.takeIf { !isSetup },
                    onDismiss = onDismiss
                )
            }
            val wide = !touch || LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1.1f), contentAlignment = Alignment.Center) { head() }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { pad() }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().systemBarsPadding()
                        .verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically)
                ) {
                    head()
                    pad()
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PinHead(
    profile: Profile?,
    title: String,
    hint: String,
    isError: Boolean,
    filled: Int,
    length: Int,
    shake: () -> Float
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 380.dp)) {
        if (profile != null) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(Modifier.size(124.dp).clip(CircleShape)) {
                    ProfileAvatarVisual(profile = profile, letterFontSize = 48.sp, iconPadding = 18.dp)
                }
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(17.dp)) }
            }
        } else {
            Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(18.dp))
        ProfileHeading(title, align = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        val entered = stringResource(R.string.profile_pin_entry_cd) + " $filled/$length"
        Row(
            modifier = Modifier
                .graphicsLayer { translationX = shake() * 12.dp.toPx() }
                .semantics { contentDescription = entered },
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            repeat(length) { index ->
                val tint = if (isError) ProfileDanger else Color.White
                Box(
                    Modifier.size(16.dp).clip(CircleShape)
                        .background(if (index < filled) tint else Color.Transparent)
                        .border(2.dp, if (index < filled) tint else tint.copy(alpha = 0.55f), CircleShape)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        // Always the height of two lines, so nothing moves when a message comes or goes.
        Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = hint,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = if (isError) ProfileDanger else Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PinKeys(
    firstKey: FocusRequester,
    onDigit: (Char) -> Unit,
    onErase: () -> Unit,
    onConfirm: (() -> Unit)?,
    onForgotPin: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    // A phone on its side is lower than a TV: every key and Cancel have to fit.
    val low = touch && LocalConfiguration.current.screenHeightDp < 480
    val gap = if (low) 8.dp else if (touch) 14.dp else 10.dp
    Column(
        modifier = Modifier.widthIn(max = if (touch) 300.dp else 250.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        listOf("123", "456", "789").forEach { keys ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                keys.forEach { key ->
                    PinKey(
                        modifier = Modifier.weight(1f).then(if (key == '5') Modifier.focusRequester(firstKey) else Modifier),
                        label = key.toString(),
                        onClick = { onDigit(key) }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Spacer(Modifier.weight(1f))
            PinKey(Modifier.weight(1f), label = "0", onClick = { onDigit('0') })
            PinKey(
                Modifier.weight(1f),
                icon = Icons.AutoMirrored.Filled.Backspace,
                description = stringResource(R.string.profile_clear),
                onClick = onErase
            )
        }
        Spacer(Modifier.height(2.dp))
        if (onConfirm != null) ProfileButton(stringResource(R.string.confirm), onConfirm, Modifier.fillMaxWidth(), primary = true)
        if (onForgotPin != null) ProfileButton(stringResource(R.string.profile_pin_forgot), onForgotPin, Modifier.fillMaxWidth())
        ProfileButton(stringResource(R.string.cancel), onDismiss, Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PinKey(
    modifier: Modifier,
    label: String = "",
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    description: String? = null,
    onClick: () -> Unit
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    ProfilePressable(
        onClick = onClick,
        shape = RoundedCornerShape(if (touch) 22.dp else 14.dp),
        modifier = modifier.height(
            if (!touch) 50.dp else if (LocalConfiguration.current.screenHeightDp < 480) 46.dp else 64.dp
        ),
        zoom = 1.06f
    ) { focused ->
        val tint = if (focused) Color.Black else Color.White
        if (icon != null) {
            Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
        } else {
            Text(label, fontSize = if (touch) 24.sp else 19.sp, color = tint, fontWeight = FontWeight.SemiBold, fontFamily = InterHeadingFontFamily)
        }
    }
}
