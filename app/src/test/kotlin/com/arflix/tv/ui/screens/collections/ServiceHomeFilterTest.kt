package com.arflix.tv.ui.screens.collections

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.ArvioCollections
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.effectiveSettingsDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

/** The "Top 10" lists of the built-in services do not say whether they hold films or series. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [33], application = Application::class)
class ServiceHomeFilterTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private val media = mockk<MediaRepository>(relaxed = true)
    private lateinit var model: ServiceHomeViewModel

    private fun item(id: Int, type: MediaType) = MediaItem(id = id, title = "$type $id", mediaType = type, backdrop = "/$id.jpg")

    /** What each list really holds, paged the way the repository does it. */
    private fun titles(catalog: CatalogConfig): List<MediaItem> {
        val source = catalog.collectionSources.single()
        val type = when {
            source.title == "Top 10 Movies" || source.mediaType == "movie" -> MediaType.MOVIE
            else -> MediaType.TV
        }
        return (1..4).map { item(it, type) }
    }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { media.loadCollectionCatalogPage(any(), any(), any(), any(), any()) } answers {
            val type = arg<MediaType?>(3)
            val items = titles(firstArg()).filter { type == null || it.mediaType == type }
            MediaRepository.CategoryPageResult(items, hasMore = false, nextOffset = items.size)
        }
        // A partner build asks Hilt for the settings, which a plain test application does not have.
        mockkStatic(SETTINGS)
        every { any<Context>().effectiveSettingsDataStore } returns mockk<DataStore<Preferences>> { every { data } returns flowOf(emptyPreferences()) }
        val profiles = mockk<ProfileManager> { every { activeProfileId } returns flowOf("test") }
        model = ServiceHomeViewModel(RuntimeEnvironment.getApplication(), media, mockk(relaxed = true), mockk(relaxed = true), profiles)
        store.put("service", model)
    }

    @After fun tearDown() {
        store.clear()
        dispatcher.scheduler.runCurrent()
        Dispatchers.resetMain()
        unmockkStatic(SETTINGS)
    }

    private fun page() = model.uiState.value.page

    @Test fun eachButtonShowsOnlyItsOwnKindOfTitle() = runTest(dispatcher) {
        model.load(ArvioCollections.tileCatalogs.first { it.title == "Netflix" })
        advanceUntilIdle()
        assertTrue(page().rows.map { it.title }.containsAll(listOf("Top 10 Movies", "Top 10 Series")))

        listOf(ServiceHome.Filter.SERIES to MediaType.TV, ServiceHome.Filter.MOVIES to MediaType.MOVIE).forEach { (filter, type) ->
            model.selectFilter(filter)
            advanceUntilIdle()
            assertFalse(page().isLoading)
            assertTrue(page().rows.size > 5)
            assertEquals(setOf(type), page().rows.flatMap { it.items }.map { it.mediaType }.toSet())
            assertEquals("the big card", type, page().billboard?.mediaType)
        }
    }

    private companion object {
        const val SETTINGS = "com.arflix.tv.data.repository.PartnerPreferencesKt"
    }
}
