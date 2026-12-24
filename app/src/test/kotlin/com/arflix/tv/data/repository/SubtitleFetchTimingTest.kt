package com.arflix.tv.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.arflix.tv.data.api.StreamApi
import com.arflix.tv.data.api.StremioSubtitle
import com.arflix.tv.data.api.StremioSubtitleResponse
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.util.settingsDataStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** One slow subtitle addon may not hold back the ones that answered. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SubtitleFetchTimingTest {
    private val api = mockk<StreamApi>()

    @Before fun inMemoryDataStores() {
        val state = MutableStateFlow(emptyPreferences())
        val store = object : DataStore<Preferences> {
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(state.value).also { state.value = it }
        }
        mockkStatic("com.arflix.tv.data.repository.StreamRepositoryKt")
        mockkStatic("com.arflix.tv.util.DataStoresKt")
        every { any<Context>().streamDataStore } returns store
        every { any<Context>().settingsDataStore } returns store
    }

    @After fun restoreDataStores() {
        unmockkStatic("com.arflix.tv.data.repository.StreamRepositoryKt")
        unmockkStatic("com.arflix.tv.util.DataStoresKt")
    }

    private fun addon(id: String) =
        Addon(id, id, "1", "", true, type = AddonType.SUBTITLE, url = "https://$id.test/manifest.json")

    private fun repository() = StreamRepository(
        RuntimeEnvironment.getApplication(), api,
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true)
    ).also { runBlocking { it.replaceSharedAddonsFromCloud(listOf(addon("fast"), addon("slow"))) } }

    private fun answer(id: String) = StremioSubtitleResponse(
        listOf(StremioSubtitle(id = id, url = "https://$id.test/sub.srt", lang = "eng"))
    )

    private fun answerWith(slowMs: Long) {
        coEvery { api.getSubtitles(any()) } returns answer("other")
        coEvery { api.getSubtitles(match { "fast.test" in it }) } returns answer("fast")
        coEvery { api.getSubtitles(match { "slow.test" in it }) } coAnswers { delay(slowMs); answer("slow") }
    }

    private suspend fun StreamRepository.fetch(isUsable: (Subtitle) -> Boolean) = fetchSubtitlesForSelectedStream(
        MediaType.MOVIE, "tt1", null, null, null,
        softDeadlineMs = 10_000L, graceMs = 100L, isUsable = isUsable, onPendingAddons = {}
    ).filter { it.id == "fast" || it.id == "slow" }.map { it.id }

    @Test fun `a usable subtitle ends the wait and the slow addon's request is reused later`() = runBlocking {
        answerWith(slowMs = 2_000L)
        val repository = repository()

        val startedAt = System.currentTimeMillis()
        val first = repository.fetch { it.id == "fast" }
        val waitedMs = System.currentTimeMillis() - startedAt

        assertEquals(listOf("fast"), first)
        assertTrue("waited $waitedMs ms", waitedMs < 1_900L)

        val all = repository.fetchSubtitlesForSelectedStream(MediaType.MOVIE, "tt1", null, null, null).map { it.id }
        assertTrue(all.containsAll(listOf("fast", "slow")))
        coVerify(exactly = 1) { api.getSubtitles(match { "slow.test" in it }) }
        coVerify(exactly = 1) { api.getSubtitles(match { "fast.test" in it }) }
    }

    @Test fun `without a usable subtitle it keeps waiting for the slow addon`() = runBlocking {
        answerWith(slowMs = 700L)

        assertEquals(listOf("fast", "slow"), repository().fetch { it.id == "slow" }.sorted())
    }
}
