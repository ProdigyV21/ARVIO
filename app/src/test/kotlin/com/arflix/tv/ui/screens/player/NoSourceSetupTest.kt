package com.arflix.tv.ui.screens.player

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.StreamSearchMode
import com.arflix.tv.data.repository.ProgressiveStreamResult
import com.arflix.tv.data.repository.StreamIntegrationRepository
import com.arflix.tv.data.repository.StreamRepository
import com.arflix.tv.data.repository.effectiveSettingsDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

private const val EFFECTIVE_SETTINGS_FILE = "com.arflix.tv.data.repository.PartnerPreferencesKt"

/** Play without any source set up: the guide shows at once, without searching first. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class NoSourceSetupTest {
    private val sources = mockk<StreamRepository>(relaxed = true)
    private val integrations = mockk<StreamIntegrationRepository>(relaxed = true)
    private val store = ViewModelStore()
    private lateinit var model: PlayerViewModel

    @Before fun setup() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // The real store reaches Hilt, which this bare application does not have.
        mockkStatic(EFFECTIVE_SETTINGS_FILE)
        every { any<Context>().effectiveSettingsDataStore } returns mockk {
            every { data } returns MutableStateFlow(emptyPreferences())
        }
        every { sources.installedAddons } returns MutableStateFlow(emptyList())
        every { integrations.getUnifiedSourceOrderedIds() } returns MutableStateFlow(emptyList())
        coEvery { integrations.getSearchMode() } returns StreamSearchMode.PARALLEL
        model = PlayerViewModel(
            context = RuntimeEnvironment.getApplication(), profileManager = mockk(relaxed = true),
            mediaRepository = mockk(relaxed = true), streamRepository = sources,
            traktRepository = mockk(relaxed = true), remoteSyncManager = mockk(relaxed = true),
            watchHistoryRepository = mockk(relaxed = true), cloudSyncRepository = mockk(relaxed = true),
            launcherContinueWatchingRepository = mockk(relaxed = true), animeMapper = mockk(relaxed = true),
            tmdbApi = mockk(relaxed = true), skipIntroRepository = mockk(relaxed = true),
            playbackTelemetryRepository = mockk(relaxed = true), pluginManager = mockk(relaxed = true),
            streamIntegrationRepository = integrations, recentPlayedSourceRepository = mockk(relaxed = true),
            kidsContentFilter = mockk(relaxed = true),
            idleReturnCoordinator = com.arflix.tv.data.repository.IdleReturnCoordinator(mockk(relaxed = true), mockk(relaxed = true))
        )
        store.put("player", model)
    }

    @After fun cleanup() {
        val job = model.viewModelScope.coroutineContext[Job]
        try {
            store.clear()
            runBlocking { withTimeout(15_000) { job?.join() } }
        } finally {
            unmockkStatic(EFFECTIVE_SETTINGS_FILE)
            Dispatchers.resetMain()
        }
    }

    private fun play() = model.loadMedia(
        mediaType = MediaType.MOVIE, mediaId = 7, seasonNumber = null, episodeNumber = null,
        providedImdbId = "tt0000007", providedStreamUrl = null, preferredAddonId = null,
        preferredSourceName = null, preferredBingeGroup = null, startPositionMs = null,
        providedIptvSourceId = null
    )

    @Test fun playWithoutAnySourceShowsTheGuideWithoutSearching() = runBlocking {
        coEvery { sources.hasNoPlayableSource() } returns true

        play()
        val state = withTimeout(15_000) { model.uiState.first { it.error != null } }

        assertEquals(NO_SOURCE_SETUP_MESSAGE, state.error)
        assertTrue(state.isSetupError)
        assertFalse(state.isLoading || state.isLoadingStreams || state.sourceSearchActive)
        verify(exactly = 0) { sources.resolveMovieStreamsProgressive(any(), any(), any(), any(), any(), any()) }
    }

    @Test fun withASourceTheSearchRunsAndAnEmptyResultIsNotTheGuide() = runBlocking {
        coEvery { sources.hasNoPlayableSource() } returns false
        every { sources.resolveMovieStreamsProgressive(any(), any(), any(), any(), any(), any()) } returns
            flowOf(ProgressiveStreamResult(emptyList(), completedAddons = 1, totalAddons = 1, isFinal = true))
        coEvery { sources.hasHomeServerConnections() } returns true

        play()
        val state = withTimeout(15_000) { model.uiState.first { it.error != null } }

        assertEquals(PlayerMessage.Res(R.string.player_error_no_streams_media_servers), state.error)
        assertFalse(state.isSetupError)
    }
}
