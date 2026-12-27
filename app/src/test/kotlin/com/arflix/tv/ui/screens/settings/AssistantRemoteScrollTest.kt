package com.arflix.tv.ui.screens.settings

import android.app.Application
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The Assistant with the remote: texts that take no focus still have to be reachable. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-television-xhdpi")
class AssistantRemoteScrollTest {
    @get:Rule val compose = createComposeRule()
    private val scroll = ScrollState(0)

    @Before fun openAtTheEnd() {
        compose.setContent {
            Column {
                Column(Modifier.height(300.dp).fillMaxWidth().remoteReachesText(scroll).verticalScroll(scroll)) {
                    Box(Modifier.height(500.dp)) // the question and a short answer
                    Box(Modifier.testTag("first").height(100.dp).fillMaxWidth().focusable())
                    Box(Modifier.testTag("second").height(100.dp).fillMaxWidth().focusable())
                    Box(Modifier.height(60.dp))
                }
                Box(Modifier.testTag("input").height(50.dp).fillMaxWidth().focusable())
            }
        }
        compose.onNodeWithTag("second").requestFocus()
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun upSelectsWhatIsAboveFirstAndThenScrollsToTheStart() {
        press(Key.DirectionUp)
        compose.onNodeWithTag("first").assertIsFocused()
        assertTrue(scroll.value > 0)
        repeat(4) { press(Key.DirectionUp) }
        assertEquals(0, scroll.value)
        compose.onNodeWithTag("first").assertIsFocused()
    }

    @Test fun downGoesBackToWhereTheFocusIsAndThenOn() {
        press(Key.DirectionUp)
        val place = scroll.value
        repeat(4) { press(Key.DirectionUp) }
        press(Key.DirectionDown)
        assertEquals(place, scroll.value)
        compose.onNodeWithTag("first").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("second").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("input").assertIsFocused()
    }
}
