package com.arflix.tv.ui.components.setup

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class SetupScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun fields(title: String, mood: SetupMood = SetupMood.NONE) = SetupPage(
        id = "fields", label = "Add a list", step = 1, title = title, mood = mood,
        fields = listOf(SetupField("link", "Link", "http://tv.example.com/a.m3u") {}),
        buttons = listOf(SetupButton("check", "Check", main = true) {}),
    )

    private val checking = SetupPage(id = "checking", label = "Add a list", step = 1, title = "One moment", mood = SetupMood.BUSY)

    /** Comes and goes with its server, like the code for the phone. */
    @Composable
    private fun PhoneCard(page: SetupPage, modifier: Modifier) {
        key(page.fields.map { it.id }) {
            var address by remember { mutableStateOf<String?>(null) }
            DisposableEffect(page.title) {
                address = "phone code"
                onDispose { }
            }
            address?.let { Column(modifier) { Text(it) } }
        }
    }

    @Test fun theFieldsAreBackAfterACheckThatFailed() {
        var page by mutableStateOf(fields("Your link"))
        compose.setContent {
            SetupScreen(page, touch = false, inputs = remember { SetupInputs() }, onBack = {}, backLabel = "Back", side = { PhoneCard(page, it) })
        }
        repeat(2) {
            listOf(fields("Your link"), checking, fields("No list here", SetupMood.PROBLEM)).forEach { next ->
                page = next
                compose.waitForIdle()
                val shown = if (next == checking) 0 else 1
                compose.onAllNodesWithText("Link").assertCountEquals(shown)
                compose.onAllNodesWithText("phone code").assertCountEquals(shown)
                compose.onAllNodesWithText(next.title).assertCountEquals(1)
            }
        }
    }
}
