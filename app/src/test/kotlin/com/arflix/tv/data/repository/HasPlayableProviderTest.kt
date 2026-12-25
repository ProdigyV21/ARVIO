package com.arflix.tv.data.repository

import com.arflix.tv.data.model.StreamIntegrationType
import com.arflix.tv.data.model.StreamProviderItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HasPlayableProviderTest {
    private fun item(type: StreamIntegrationType, enabled: Boolean = true) = StreamProviderItem(
        id = type.id, rawProviderKeys = listOf(type.id), displayName = type.id, type = type, isEnabled = enabled
    )

    @Test fun addonsPluginsAndTelegramCanPlayATitle() {
        listOf(
            StreamIntegrationType.STREMIO_ADDONS, StreamIntegrationType.PLUGINS, StreamIntegrationType.TELEGRAM
        ).forEach {
            assertTrue(it.id, hasPlayableProvider(listOf(item(it))))
            assertFalse("${it.id} switched off", hasPlayableProvider(listOf(item(it, enabled = false))))
        }
    }

    @Test fun aNewProfileOnlyListsYouTubeAndThatIsNoSource() {
        assertFalse(hasPlayableProvider(emptyList()))
        assertFalse(hasPlayableProvider(listOf(item(StreamIntegrationType.YOUTUBE))))
    }

    /** A playlist can hold only live channels; the repository asks for its films separately. */
    @Test fun aPlaylistOrServerIsNotTakenOnItsNameAlone() {
        assertFalse(hasPlayableProvider(listOf(item(StreamIntegrationType.IPTV_VOD), item(StreamIntegrationType.HOME_SERVER))))
    }
}
