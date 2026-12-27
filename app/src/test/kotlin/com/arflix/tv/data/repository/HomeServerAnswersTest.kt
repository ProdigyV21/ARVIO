package com.arflix.tv.data.repository

import android.app.Application
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbMovieDetails
import com.arflix.tv.data.api.TmdbTranslatedNames
import com.arflix.tv.data.api.TmdbTranslation
import com.arflix.tv.data.api.TmdbTranslations
import com.arflix.tv.testing.IsolatedSettingsStoreRule
import com.google.gson.Gson
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Answers have the shape Jellyfin 12, Emby 4.10 and Plex 1.43 give. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeServerAnswersTest {
    @get:Rule val settingsStore = IsolatedSettingsStoreRule()

    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var answer: (HttpUrl) -> String? = { null }
    private var status = 200
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += "${request.method} ${request.requestUrl!!.encodedPath}"
                if (status != 200) return MockResponse().setResponseCode(status)
                val body = answer(request.requestUrl!!) ?: return MockResponse().setResponseCode(404)
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        start()
    }

    @After fun stopServer() { server.shutdown() }

    private suspend fun repository(kind: HomeServerKind): HomeServerRepository {
        val profile = "answers-${UUID.randomUUID()}"
        val profiles = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(profile)
            coEvery { getProfileId() } returns profile
            every { getProfileIdSync() } returns profile
            every { profileStringKeyFor(any(), any()) } answers { stringPreferencesKey("${firstArg<String>()}_${secondArg<String>()}") }
        }
        val api = mockk<TmdbApi> {
            coEvery { getMovieDetails(150540, any(), any(), any()) } returns TmdbMovieDetails(
                id = 150540, title = "Inside Out", originalTitle = "Inside Out", releaseDate = "2015-06-17",
                translations = TmdbTranslations(listOf(
                    TmdbTranslation("de", TmdbTranslatedNames(title = "Alles steht Kopf")),
                    TmdbTranslation("nl", TmdbTranslatedNames(title = "Binnenstebuiten"))
                ))
            )
        }
        val repository = HomeServerRepository(RuntimeEnvironment.getApplication(), OkHttpClient(), profiles, null, dagger.Lazy { api })
        val connection = HomeServerConnection(
            connectionId = "server", serverKind = kind, serverUrl = server.url("/").toString().trimEnd('/'),
            serverName = "Home", userId = "me", accessToken = "token",
            collections = listOf(HomeServerCollection("1", "Films", if (kind == HomeServerKind.PLEX) "movie" else "movies"))
        )
        repository.importCloudConnectionsJsonForProfile(profile, Gson().toJson(mapOf("connections" to listOf(connection))))
        return repository
    }

    private fun jellyfinWith(film: String, language: String, subtitles: String = ""): (HttpUrl) -> String? = { url ->
        when {
            url.encodedPath == "/System/Configuration" -> """{"PreferredMetadataLanguage":"$language"}"""
            url.encodedPath == "/Users/me/Items" -> if (url.queryParameter("SearchTerm") == film)
                """{"Items":[{"Id":"film","Name":"$film","Type":"Movie","ProductionYear":2015,"ProviderIds":{"Tmdb":"150540"}}]}"""
            else """{"Items":[]}"""
            url.encodedPath == "/Items/film/PlaybackInfo" -> """{"MediaSources":[{"Id":"version","Name":"$film","Container":"mkv",
                "SupportsDirectPlay":true,"MediaStreams":[{"Type":"Video","Width":1920,"Height":1080}$subtitles]}]}"""
            else -> null
        }
    }

    private suspend fun HomeServerRepository.film(title: String) = resolveMovieSources(null, title, 2015, 150540)

    @Test fun `the kind of a server follows from its product before its name`() {
        // Emby is the one that does not say what it is.
        assertEquals(HomeServerKind.EMBY, homeServerKindOf("", "Living room"))
        assertEquals(HomeServerKind.EMBY, homeServerKindOf("", "Plex and more"))
        assertEquals(HomeServerKind.JELLYFIN, homeServerKindOf("Jellyfin Server", "My plex replacement"))
        assertEquals(HomeServerKind.JELLYFIN, homeServerKindOf("Silo", "Home"))
        assertEquals(HomeServerKind.UNKNOWN, homeServerKindOf("Something else", "Home"))
    }

    @Test fun `a film with a translated title here is found under its original one`() = runBlocking {
        answer = jellyfinWith("Inside Out", language = "en")
        assertEquals(1, repository(HomeServerKind.JELLYFIN).film("Binnenstebuiten").size)
    }

    @Test fun `a film is found under the title in the language of the server`() = runBlocking {
        answer = jellyfinWith("Alles steht Kopf", language = "de")
        assertEquals(1, repository(HomeServerKind.JELLYFIN).film("Binnenstebuiten").size)
    }

    @Test fun `subtitle files on the server come with the source`() = runBlocking {
        answer = jellyfinWith("Inside Out", "en", subtitles = """,
            {"Type":"Subtitle","Index":2,"Codec":"subrip","Language":"nld","IsExternal":true,"IsTextSubtitleStream":true,"SupportsExternalStream":true},
            {"Type":"Subtitle","Index":3,"Codec":"subrip","Language":"eng","IsExternal":false,"IsTextSubtitleStream":true}""")
        val subtitle = repository(HomeServerKind.JELLYFIN).film("Inside Out").single().subtitles.single()
        assertTrue(subtitle.isHomeServerFile)
        assertEquals("nl", subtitle.lang)
        assertTrue(subtitle.url, subtitle.url.contains("/Videos/film/version/Subtitles/2/0/Stream.srt"))
    }

    @Test fun `why a server gives no sources is told`() = runBlocking {
        answer = { """{"Items":[]}""" }
        assertEquals(emptyList<HomeServerConnectionProblem>(), repository(HomeServerKind.EMBY).findConnectionProblems())
        status = 401
        assertEquals(HomeServerProblemReason.SIGN_IN_EXPIRED, repository(HomeServerKind.EMBY).findConnectionProblems().single().reason)
        status = 403
        assertEquals(HomeServerProblemReason.REFUSED, repository(HomeServerKind.PLEX).findConnectionProblems().single().reason)
        val offline = repository(HomeServerKind.JELLYFIN)
        server.shutdown()
        assertEquals(HomeServerConnectionProblem("Jellyfin Home", HomeServerProblemReason.UNREACHABLE), offline.findConnectionProblems().single())
    }

    @Test fun `a server saved as unknown is recognised as Emby`() = runBlocking {
        answer = { if (it.encodedPath.endsWith("/System/Info/Public")) """{"Id":"id","ServerName":"Home","Version":"4.10.3.0"}""" else null }
        val repository = repository(HomeServerKind.UNKNOWN)
        repository.recogniseUnknownServers()
        assertEquals(HomeServerKind.EMBY, repository.currentConnections().single().serverKind)
    }

    @Test fun `what was watched and left halfway on Jellyfin is read`() = runBlocking {
        fun film(id: Int, data: String) = """{"Id":"$id","Name":"Film $id","Type":"Movie","ProductionYear":2015,"RunTimeTicks":36000000000,
            "ProviderIds":{"Tmdb":"$id"},"UserData":{$data,"LastPlayedDate":"2026-12-20T20:00:00.0000000Z"}}"""
        answer = { url ->
            when (url.queryParameter("Filters")) {
                "IsPlayed" -> """{"Items":[${film(1, "\"Played\":true")}]}"""
                "IsResumable" -> """{"Items":[${film(2, "\"Played\":false,\"PlaybackPositionTicks\":18000000000")}]}"""
                else -> """{"Items":[]}"""
            }
        }
        val repository = repository(HomeServerKind.JELLYFIN)
        val connection = repository.currentConnections().single()
        val state = repository.readWatchState(connection, sinceMs = 0L)
        assertEquals(listOf(1), state.watched.map { it.tmdbId })
        val halfway = state.inProgress.single()
        assertEquals(2, halfway.tmdbId)
        assertEquals(1_800_000L, halfway.positionMs)
        assertEquals(3_600_000L, halfway.durationMs)
        // Only what is new since the last time.
        assertTrue(repository.readWatchState(connection, halfway.lastPlayedAtMs + 1).watched.isEmpty())
    }

    @Test fun `a watched mark reaches the server once`() = runBlocking {
        var played = false
        answer = { url ->
            when {
                url.encodedPath == "/Users/me/Items" -> """{"Items":[{"Id":"film","Name":"Inside Out","Type":"Movie","ProductionYear":2015,
                    "ProviderIds":{"Tmdb":"150540"},"UserData":{"Played":$played}}]}"""
                url.encodedPath == "/Users/me/PlayedItems/film" -> "{}".also { played = true }
                else -> null
            }
        }
        val repository = repository(HomeServerKind.EMBY)
        repository.sendWatchedMark(150540, season = null, episodes = emptyList(), watched = true)
        withTimeout(10_000) { while (!played) delay(20) }
        repository.sendWatchedMark(150540, season = null, episodes = emptyList(), watched = true)
        delay(500)
        assertEquals(listOf("POST /Users/me/PlayedItems/film"), requests.filter { "PlayedItems" in it })
    }
}
