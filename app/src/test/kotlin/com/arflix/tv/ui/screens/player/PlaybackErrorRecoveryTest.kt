package com.arflix.tv.ui.screens.player

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.repository.IdleReturnCoordinator
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PlaybackErrorRecoveryTest {
    private lateinit var model: PlayerViewModel
    private val store = ViewModelStore()
    private val message = PlayerMessage.Res(com.arflix.tv.R.string.player_error_generic)

    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        model = PlayerViewModel(
            context = mockk(relaxed = true), profileManager = mockk(relaxed = true),
            mediaRepository = mockk(relaxed = true), streamRepository = mockk(relaxed = true),
            traktRepository = mockk(relaxed = true), remoteSyncManager = mockk(relaxed = true),
            watchHistoryRepository = mockk(relaxed = true), cloudSyncRepository = mockk(relaxed = true),
            launcherContinueWatchingRepository = mockk(relaxed = true), animeMapper = mockk(relaxed = true),
            tmdbApi = mockk(relaxed = true), skipIntroRepository = mockk(relaxed = true),
            playbackTelemetryRepository = mockk(relaxed = true), pluginManager = mockk(relaxed = true),
            streamIntegrationRepository = mockk(relaxed = true), recentPlayedSourceRepository = mockk(relaxed = true),
            kidsContentFilter = mockk(relaxed = true),
            idleReturnCoordinator = IdleReturnCoordinator(mockk(relaxed = true), mockk(relaxed = true)),
        )
        store.put("player", model)
    }

    @After fun tearDown() {
        val job = model.viewModelScope.coroutineContext[Job]
        try { store.clear(); runBlocking { withTimeout(5_000) { job?.join() } } } finally { Dispatchers.resetMain() }
    }

    private suspend fun awaitError() = withTimeout(5_000) { model.uiState.first { it.error == message } }

    @Test fun `the error closes when the stopped player runs again`() = runBlocking {
        model.reportPlaybackError(message, playerStopped = true)
        awaitError()
        assertTrue(model.onPlaybackRecovered())
        assertNull(model.uiState.value.error)
        assertFalse("nothing left to recover from", model.onPlaybackRecovered())
    }

    @Test fun `an error still waiting to show is dropped when the player runs again`() = runBlocking {
        model.reportPlaybackError(message, playerStopped = true)
        model.onPlaybackRecovered()
        delay(1_500)
        assertNull(model.uiState.value.error)
    }

    @Test fun `a watchdog error of a running player stays`() = runBlocking {
        model.reportPlaybackError(message)
        awaitError()
        model.onPlaybackRecovered()
        assertEquals(message, model.uiState.value.error)
    }
}
