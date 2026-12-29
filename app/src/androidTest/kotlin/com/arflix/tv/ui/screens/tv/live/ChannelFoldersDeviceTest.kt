package com.arflix.tv.ui.screens.tv.live

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvChannelFolder
import com.arflix.tv.data.repository.IptvTvArrangement
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.LocalDeviceType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChannelFoldersDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val channel = IptvChannel("list_1:a", "Test Channel", "https://example.test/live", "News")
    private var saved = IptvTvArrangement()

    private fun edit(change: (IptvTvArrangement) -> IptvTvArrangement) {
        saved = change(saved)
        IptvChannelEdits.show(saved.channelNames, saved.channelFolders)
    }

    private fun press(vararg keys: Int) = keys.forEach { key ->
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(key)
        compose.waitForIdle()
    }

    private fun open(dialog: ChannelEditDialog) {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceType provides DeviceType.TV) { ChannelEditDialogs(::edit) }
        }
        compose.runOnIdle { ChannelEditDialog.open = dialog }
        compose.waitForIdle()
    }

    @Before fun twoFolders() = edit {
        IptvTvArrangement(channelFolders = listOf(IptvChannelFolder("f1", "Evening"), IptvChannelFolder("f2", "Kids", listOf(channel.id))))
    }

    @After fun forget() {
        ChannelEditDialog.open = null
        IptvChannelEdits.show(emptyMap(), emptyList())
    }

    @Test fun remotePutsAChannelInOneFolderAndTakesItOutOfAnother() {
        open(ChannelEditDialog.PickFolders(channel))
        compose.onNodeWithText("Test Channel").assertIsDisplayed()
        press(NativeKeyEvent.KEYCODE_DPAD_CENTER, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(listOf(channel.id), emptyList<String>()), saved.channelFolders.map { it.channels })
    }

    @Test fun aFolderCanKeepTheNumbersOfItsLists() {
        open(ChannelEditDialog.ManageFolder("f1"))
        press(NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(true, false), saved.channelFolders.map { it.listNumbers })
        press(NativeKeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(false, false), saved.channelFolders.map { it.listNumbers })
    }

    @Test fun deletingAFolderAsksFirstAndStartsOnCancel() {
        open(ChannelEditDialog.ManageFolder("f1"))
        // Rename, up, down, numbers, delete.
        press(NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText("Delete Evening?").assertIsDisplayed()
        press(NativeKeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(2, saved.channelFolders.size)
        press(NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER)
        press(NativeKeyEvent.KEYCODE_DPAD_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("f2"), saved.channelFolders.map { it.id })
    }
}
