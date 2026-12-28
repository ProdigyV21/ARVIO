package com.arflix.tv.data.repository

import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.arflix.tv.ui.screens.settings.SettingsUiState
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelPreviewsOnHomePreferenceTest {
    private val gson = Gson()

    @Test fun `previews are on by default`() {
        assertTrue(SettingsUiState().channelPreviewsOnHome)
    }

    @Test fun `an account saved by an older app keeps the local choice`() {
        assertNull(gson.fromJson("{}", CloudProfileSettings::class.java).channelPreviewsOnHome)
    }

    @Test fun `both choices reach the other devices`() {
        for (enabled in listOf(true, false)) {
            val sent = gson.toJson(CloudProfileSettings(channelPreviewsOnHome = enabled))
            assertEquals(enabled, gson.fromJson(sent, CloudProfileSettings::class.java).channelPreviewsOnHome)
        }
    }
}
