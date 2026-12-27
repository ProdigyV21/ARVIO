package com.arflix.tv.ui.screens.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class InputModalTest {
    @get:Rule val compose = createComposeRule()

    private var name by mutableStateOf("Mine")
    private var saved = 0
    private var closed = false

    private fun open() = compose.setContent {
        CompositionLocalProvider(LocalDeviceType provides DeviceType.PHONE) {
            InputModal(
                title = "Rename",
                fields = listOf(InputField("Name", name) { name = it }),
                onConfirm = { saved++ },
                onDismiss = { closed = true },
            )
        }
    }

    @Test fun savesAndLeavesAtOnceWhenNothingChanged() {
        open()
        compose.onNodeWithText("Save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle {
            assertEquals(1, saved)
            assertTrue(closed)
        }
    }

    @Test fun asksBeforeTypedTextIsLost() {
        open()
        compose.runOnIdle { name = "Other" }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard your changes?").assertIsDisplayed()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onAllNodesWithText("Name").assertCountEquals(1)
        compose.runOnIdle { assertTrue(!closed) }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }
}
