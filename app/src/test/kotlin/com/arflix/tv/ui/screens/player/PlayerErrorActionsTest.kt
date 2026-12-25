package com.arflix.tv.ui.screens.player

import com.arflix.tv.R
import com.arflix.tv.ui.screens.player.PlayerErrorAction.BACK
import com.arflix.tv.ui.screens.player.PlayerErrorAction.OPEN_ADDONS
import com.arflix.tv.ui.screens.player.PlayerErrorAction.PLAY_ANYWAY
import com.arflix.tv.ui.screens.player.PlayerErrorAction.RETRY
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerErrorActionsTest {
    private fun actions(error: PlayerMessage, setup: Boolean = false, canOpenAddons: Boolean = true) =
        playerErrorActions(error, setup, canOpenAddons)

    @Test fun withoutAnySourceTheAddonsComeFirstAndRetryIsGone() {
        assertEquals(listOf(OPEN_ADDONS, BACK), actions(NO_SOURCE_SETUP_MESSAGE, setup = true))
        assertEquals(listOf(BACK), actions(NO_SOURCE_SETUP_MESSAGE, setup = true, canOpenAddons = false))
    }

    @Test fun anEmptySearchOffersRetryAndTheAddons() {
        listOf(
            R.string.player_error_no_streams_from_addons,
            R.string.player_error_no_streams_media_servers,
            R.string.player_error_no_streams_other_source
        ).forEach {
            assertEquals(listOf(RETRY, OPEN_ADDONS, BACK), actions(PlayerMessage.Res(it)))
        }
    }

    @Test fun aPlaybackFailureDoesNotSendTheViewerToTheAddons() {
        assertEquals(listOf(RETRY, BACK), actions(PlayerMessage.Res(R.string.player_error_open_source_failed)))
        assertEquals(listOf(RETRY, BACK), actions(PlayerMessage.Raw("decoder failed")))
        assertEquals(listOf(RETRY, PLAY_ANYWAY, BACK), actions(IPTV_ACCOUNT_BUSY_MESSAGE))
    }
}
