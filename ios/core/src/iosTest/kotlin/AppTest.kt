package arvio.test

import androidx.lifecycle.SavedStateHandle
import com.arflix.tv.ArflixApplication
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.generated.HiltGraph
import kotlin.reflect.KClass
import kotlin.test.*
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import platform.CoreFoundation.CFRunLoopRunInMode
import platform.CoreFoundation.kCFRunLoopDefaultMode

/** The app without its screens: started as Shell.start does, with a profile. */
object TestApp {
    private val app by lazy {
        arvio.compat.di.Di.graph = HiltGraph
        ArflixApplication().also { HiltGraph.app = it; HiltGraph.inject(it); it.start() }
    }

    /** Lets the main thread do its work, until [done] or the time is up. */
    fun wait(seconds: Int, done: () -> Boolean = { false }): Boolean {
        val end = System.currentTimeMillis() + seconds * 1000
        while (System.currentTimeMillis() < end) { if (done()) return true; CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.05, false) }
        return done()
    }

    /** What the main thread has to do now. */
    fun turn() { repeat(3) { CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.005, false) } }

    fun start() {
        app
        var done = false
        MainScope().launch {
            val r = HiltGraph.g_data_repository_ProfileRepository()
            r.setActiveProfile((r.getProfiles().firstOrNull() ?: r.createProfile("Tester", 0xFFE50914)).id)
            done = true
        }
        assertTrue(wait(20) { done }, "no profile after 20 seconds")
    }

    inline fun <reified T : androidx.lifecycle.ViewModel> page(): T = HiltGraph.viewModel(T::class, SavedStateHandle()) as T

    fun open(type: KClass<*>) {
        start()
        assertNotNull(HiltGraph.viewModel(type, SavedStateHandle()))
        wait(8)
    }
}

/** The app's own data, from the same servers as on Android. */
class HomeLoads { @Test fun loads() { TestApp.start(); val m = TestApp.page<com.arflix.tv.ui.screens.home.HomeViewModel>(); assertTrue(TestApp.wait(60) { m.uiState.value.categories.any { it.items.size > 3 } }, "no rows: ${m.uiState.value.toString().take(600)}"); TestApp.wait(10) } }

class DetailsLoads { @Test fun loads() { TestApp.start(); val m = TestApp.page<com.arflix.tv.ui.screens.details.DetailsViewModel>(); m.loadDetails(MediaType.MOVIE, 10378); assertTrue(TestApp.wait(40) { m.uiState.value.item != null && m.uiState.value.imdbId != null }, "no title: ${m.uiState.value.toString().take(600)}"); TestApp.wait(10) } }

class SeriesLoads { @Test fun loads() { TestApp.start(); val m = TestApp.page<com.arflix.tv.ui.screens.details.DetailsViewModel>(); m.loadDetails(MediaType.TV, 1396); assertTrue(TestApp.wait(40) { m.uiState.value.episodes.isNotEmpty() }, "no episodes: ${m.uiState.value.toString().take(600)}"); TestApp.wait(10) } }

class SearchFinds { @Test fun finds() { TestApp.start(); val m = TestApp.page<com.arflix.tv.ui.screens.search.SearchViewModel>(); m.updateQuery("big buck bunny"); assertTrue(TestApp.wait(40) { m.uiState.value.let { it.results.isNotEmpty() || it.movieResults.isNotEmpty() } }, "nothing found: ${m.uiState.value.toString().take(600)}"); TestApp.wait(5) } }
