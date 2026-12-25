package com.arflix.tv.ui.screens.music

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.arflix.tv.music.MusicArtist
import com.arflix.tv.music.MusicPlaybackState
import com.arflix.tv.music.MusicSearchResult
import com.arflix.tv.music.MusicTrack
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy

/** Issue #1256: from the Music search field a remote has to be able to reach the results. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land-mdpi")
class TvMusicSearchFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(MusicUiState(configLoaded = true))
    private val focus = mutableMapOf<String, FocusRequester>()

    /** Only setQuery matters here; the results are handed out by [answer]. */
    private val actions = Proxy.newProxyInstance(
        MusicActions::class.java.classLoader, arrayOf(MusicActions::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "setQuery" -> { state = state.copy(query = args[0] as String); null }
            // Compose compares parameters between recompositions.
            "equals" -> proxy === args[0]
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "MusicActions"
            else -> null
        }
    } as MusicActions

    private fun answer(vararg titles: String) {
        val tracks = titles.map { MusicTrack(it, it, "Artist", "", null, 0, null, "") }
        state = state.copy(results = MusicSearchResult(tracks = tracks), resultsQuery = state.query)
        compose.waitForIdle()
    }

    private fun showSearch() {
        compose.setContent {
            // Clickable items only take focus in keyboard (D-pad) mode, like on a TV.
            val inputMode = LocalInputModeManager.current
            SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                TvSearch(state, MusicPlaybackState(), Color.White, actions, focus, { _, action -> action() }, { _, _ -> })
            }
        }
    }

    private val field get() = compose.onNodeWithTag("tv-music-search")

    @Test fun searchKeyWaitsForTheResultsAndMovesToThem() {
        showSearch()
        field.performTextInput("song")
        field.performImeAction()
        field.assertIsFocused()

        answer("Song one", "Song two")

        compose.onNodeWithText("Song one").assertIsFocused()
    }

    @Test fun searchKeyMovesToResultsThatAreAlreadyThere() {
        showSearch()
        field.performTextInput("song")
        answer("Song one")
        field.assertIsFocused()

        field.performImeAction()

        compose.onNodeWithText("Song one").assertIsFocused()
    }

    @Test fun searchKeyDoesNotJumpToResultsOfThePreviousQuery() {
        showSearch()
        field.performTextInput("old")
        answer("Old song")
        field.performTextInput("er")

        field.performImeAction()
        field.assertIsFocused()
        answer("Older song")

        compose.onNodeWithText("Older song").assertIsFocused()
    }

    @Test fun typingOnAfterTheSearchKeyKeepsFocusInTheField() {
        showSearch()
        field.performTextInput("so")
        field.performImeAction()
        field.performTextInput("ng")

        answer("Song one")

        field.assertIsFocused()
    }

    @Test fun downReachesTheResults() {
        showSearch()
        field.performTextInput("song")
        answer("Song one")

        field.performKeyInput { pressKey(Key.DirectionDown) }

        compose.onNodeWithText("Song one").assertIsFocused()
    }

    @Test fun aRowOfArtistsStartsAtTheFirstOne() {
        showSearch()
        field.performTextInput("artist")
        val artists = (1..5).map { MusicArtist(id = "$it", name = "Artist $it", coverUrl = null) }
        state = state.copy(results = MusicSearchResult(artists = artists), resultsQuery = state.query)
        compose.waitForIdle()

        field.performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()

        // Only the focused card can capture focus.
        focus.getValue("search-artist/1").let { first ->
            compose.runOnIdle { first.captureFocus() }.let(::assertTrue)
        }
    }
}
