package com.arflix.tv.ui.screens.details

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.arflix.tv.data.model.Review
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The review window promises "Back to close": one press, on the review that is showing. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-television-xhdpi")
class DetailsReviewReaderBackTest {
    @get:Rule val compose = createComposeRule()
    private var open by mutableStateOf(true)
    private val closedOn = mutableListOf<Int>()

    @Before fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceType provides DeviceType.TV) {
                if (open) {
                    DetailsReviewReader(List(3) { Review("$it", "Author $it", content = "Text $it", language = "en") }, 0) {
                        closedOn += it
                        open = false
                    }
                }
            }
        }
    }

    private fun press(key: Key) {
        compose.onNodeWithTag("review_reader").performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun onePressOfBackCloses() {
        press(Key.Back)
        assertEquals(listOf(0), closedOn)
        compose.onNodeWithTag("review_reader").assertDoesNotExist()
    }

    @Test fun backClosesOnTheReviewThatIsShowing() {
        press(Key.DirectionRight)
        press(Key.Back)
        assertEquals(listOf(1), closedOn)
    }

    /** The title page behind would take the rest of a held Back as its own. */
    @Test fun aHeldBackStaysInTheWindowUntilItIsReleased() {
        compose.onNodeWithTag("review_reader").performKeyInput { keyDown(Key.Back); advanceEventTime(1_500) }
        compose.waitForIdle()
        assertEquals(emptyList<Int>(), closedOn)
        compose.onNodeWithTag("review_reader").performKeyInput { keyUp(Key.Back) }
        compose.waitForIdle()
        assertEquals(listOf(0), closedOn)
    }
}
