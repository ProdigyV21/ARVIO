package com.arflix.tv.ui.screens.profile

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.PinAttempts
import com.arflix.tv.util.PinUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Wrong PINs are counted however fast they are typed. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-television-xhdpi")
class PinEntryDialogAttemptsTest {
    @get:Rule val compose = createComposeRule()
    private val attempts get() = PinAttempts.of(RuntimeEnvironment.getApplication())
    private var confirmed = 0

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceType provides DeviceType.TV) {
                PinEntryDialog(onPinConfirmed = { confirmed++ }, onDismiss = {}, storedPin = PinUtil.hashPin("1234"))
            }
        }
        compose.waitForIdle()
        // No time passes between key presses: the pad never gets its pause after four digits.
        compose.mainClock.autoAdvance = false
    }

    private fun type(keys: String) = keys.forEach {
        compose.onNodeWithText(it.toString()).performClick()
        compose.mainClock.advanceTimeByFrame()
    }

    @Test fun typingWrongPinsWithoutAPauseStillEndsInTheWait() {
        show()
        assertEquals(0, attempts.secondsLeft())
        // Five wrong PINs, and the first digit of a sixth to end the fifth.
        type("0000".repeat(PinAttempts.FREE_TRIES) + "0")
        assertTrue("the pad waits after ${PinAttempts.FREE_TRIES} wrong PINs", attempts.secondsLeft() > 0)
        assertEquals(0, confirmed)
    }
}
