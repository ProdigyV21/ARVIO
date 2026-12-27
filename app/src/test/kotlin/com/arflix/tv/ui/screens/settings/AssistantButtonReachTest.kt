package com.arflix.tv.ui.screens.settings

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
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

/** "Add as a row on Home" is a small button under a row of posters and above a wide switch. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-television-xhdpi")
class AssistantButtonReachTest {
    @get:Rule val compose = createComposeRule()
    private var pressed = 0

    @Before fun show() = compose.setContent {
        CompositionLocalProvider(LocalDeviceType provides DeviceType.TV) {
            Column(Modifier.width(800.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(6) { Box(Modifier.testTag("poster$it").width(112.dp).height(260.dp).focusable()) }
                }
                Row {
                    AssistantButton("Add", { pressed++ }, Modifier.testTag("add"), reach = Modifier.weight(1f))
                }
                Box(Modifier.testTag("switch").height(60.dp).fillMaxWidth().focusable())
            }
        }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun downReachesTheButtonFromEveryPoster() = repeat(6) {
        compose.onNodeWithTag("poster$it").requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag("add").assertIsFocused()
    }

    @Test fun upFromTheSwitchReachesTheButtonAndOkPressesIt() {
        compose.onNodeWithTag("switch").requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithTag("add").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, pressed)
    }
}
