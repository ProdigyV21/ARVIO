package com.arflix.tv.data.repository

import android.app.Application
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbEpisode
import com.arflix.tv.data.api.TmdbSeasonDetails
import com.arflix.tv.data.api.TmdbTvDetails
import com.arflix.tv.data.api.TmdbTvSeason
import com.arflix.tv.testing.IsolatedSettingsStoreRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.time.LocalDate
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import retrofit2.HttpException

/** Daily soaps on Plex (issue #1170). The answers have the shape a Plex server 1.43 gives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeServerPlexEpisodesTest {
    @get:Rule val settingsStore = IsolatedSettingsStoreRule()

    private data class File(val id: String, val season: Int?, val episode: Int?, val date: String?, val title: String)

    @Volatile private var tmdbSeasonRequests = 0
    private val requests: MutableList<HttpUrl> = Collections.synchronizedList(mutableListOf())
    private val days = generateSequence(LocalDate.parse("2024-01-01")) { it.plusDays(1) }
        .filter { it.dayOfWeek.value <= 5 }.take(80).map { it.toString() }.toList()

    private fun File.json(): String {
        val numbers = listOfNotNull(season?.let { "\"parentIndex\":$it" }, episode?.let { "\"index\":$it" },
            date?.let { "\"originallyAvailableAt\":\"$it\"" }).joinToString("") { "$it," }
        return """{"ratingKey":"$id","type":"episode","title":"$title",$numbers"duration":1500000,"thumb":"/library/metadata/$id/thumb/1",
            "Media":[{"id":1,"container":"mkv","videoResolution":"1080","Part":[{"id":1,"key":"/library/parts/$id/file.mkv","file":"/tv/$id.mkv","container":"mkv"}]}]}"""
    }

    private fun container(items: List<String>, total: Int = items.size) =
        """{"MediaContainer":{"size":${items.size},"totalSize":$total,"Metadata":[${items.joinToString(",")}]}}"""

    private fun plex(url: HttpUrl, showTitle: String, files: List<File>): String {
        fun query(name: String) = url.queryParameter(name)
        val show = """{"ratingKey":"show","type":"show","title":"$showTitle","librarySectionID":1}"""
        val path = url.encodedPath
        return when {
            path == "/search" -> container(if (query("type") == "2" && query("query") == showTitle) listOf(show) else emptyList())
            path == "/library/sections/1/all" && query("type") == "2" ->
                container(if (query("title")?.let { showTitle.contains(it, ignoreCase = true) } == true) listOf(show) else emptyList())
            path == "/library/sections/1/all" && query("type") == "4" && query("show.id") == "show" -> container(files.filter { file ->
                (query("originallyAvailableAt")?.let { it == file.date } ?: true) &&
                    (query("title")?.let { file.title.contains(it, ignoreCase = true) } ?: true)
            }.map { it.json() })
            path == "/library/metadata/show/children" -> container(files.map { it.season }.distinct().map {
                """{"ratingKey":"season$it","type":"season","title":"Season"${it?.let { n -> ",\"index\":$n" }.orEmpty()}}"""
            })
            path.startsWith("/library/metadata/season") -> path.substringAfter("season").substringBefore('/').let { season ->
                container(files.filter { it.season.toString() == season }.map { it.json() })
            }
            path == "/library/metadata/show/allLeaves" -> {
                val start = query("X-Plex-Container-Start")!!.toInt()
                container(files.drop(start).take(query("X-Plex-Container-Size")!!.toInt()).map { it.json() }, files.size)
            }
            path.startsWith("/library/metadata/") -> container(files.filter { it.id == path.substringAfterLast('/') }.map { it.json() })
            else -> container(emptyList())
        }
    }

    private suspend fun repository(
        files: List<File>,
        seasons: Map<Int, List<TmdbEpisode>>,
        showTitle: String = "Test Soap",
        originalTitle: String = "Test Soap",
        tmdbDelayMs: Long = 0L
    ): HomeServerRepository {
        val profile = "plex-${UUID.randomUUID()}"
        val profiles = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(profile)
            coEvery { getProfileId() } returns profile
            every { getProfileIdSync() } returns profile
            every { profileStringKeyFor(any(), any()) } answers { stringPreferencesKey("${firstArg<String>()}_${secondArg<String>()}") }
        }
        val client = mockk<OkHttpClient>()
        every { client.newCall(any()) } answers {
            val request = firstArg<Request>()
            requests += request.url
            mockk<okhttp3.Call> {
                every { timeout() } returns okio.Timeout()
                every { execute() } returns Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("ok")
                    .body(plex(request.url, showTitle, files).toResponseBody("application/json".toMediaType())).build()
            }
        }
        val api = mockk<TmdbApi>()
        coEvery { api.getTvDetails(TMDB_ID, any(), any(), any()) } returns TmdbTvDetails(
            id = TMDB_ID, name = "Test Soap", originalName = originalTitle,
            seasons = seasons.map { TmdbTvSeason(seasonNumber = it.key, episodeCount = it.value.size) }
        )
        coEvery { api.getTvSeason(TMDB_ID, any(), any(), any()) } coAnswers {
            tmdbSeasonRequests += 1
            delay(tmdbDelayMs)
            val episodes = seasons[secondArg()] ?: throw HttpException(retrofit2.Response.error<Any>(404, "".toResponseBody(null)))
            TmdbSeasonDetails(episodes = episodes)
        }
        val repository = spyk(HomeServerRepository(RuntimeEnvironment.getApplication(), client, profiles, null, dagger.Lazy { api }))
        coEvery { repository.currentConnections() } returns listOf(
            HomeServerConnection(connectionId = "plex", serverKind = HomeServerKind.PLEX, serverUrl = "https://plex.invalid",
                userId = "test", accessToken = "token", collections = listOf(HomeServerCollection("1", "TV", "show")))
        )
        return repository
    }

    private suspend fun HomeServerRepository.files(season: Int, episode: Int, title: String = "Test Soap") =
        resolveEpisodeSources("tt1", title, season, episode, TMDB_ID, null)
            .mapNotNull { Regex("parts/([^/]+)/").find(java.net.URLDecoder.decode(it.url!!, "UTF-8"))?.groupValues?.get(1) }.distinct()

    private fun season(number: Int, dates: List<String>, first: Int = 1) =
        dates.mapIndexed { i, date -> TmdbEpisode(episodeNumber = first + i, seasonNumber = number, name = "Episode ${first + i}", airDate = date) }

    @Test fun `an episode the server numbers by year plays`() = runBlocking {
        val repository = repository(days.mapIndexed { i, day -> File("f$i", 2024, i + 1, day, "Episode ${i + 1}") }, mapOf(33 to season(33, days)))
        assertEquals(listOf("f4"), repository.files(33, 5))
        assertFalse("the whole show must not be read for one episode", requests.any { it.encodedPath.endsWith("allLeaves") })
    }

    @Test fun `an episode named by air date only plays`() = runBlocking {
        val repository = repository(days.map { File("d$it", null, null, it, "Episode ${it.drop(5)}") }, mapOf(1 to season(1, days)))
        assertEquals(listOf("d${days[6]}"), repository.files(1, 7))
    }

    @Test fun `the wrong episode with the right number does not play`() = runBlocking {
        val repository = repository(days.drop(20).mapIndexed { i, day -> File("f${i + 20}", 1, i + 1, day, "Episode ${i + 1}") }, mapOf(1 to season(1, days)))
        assertEquals(listOf("f24"), repository.files(1, 25))
        assertEquals(emptyList<String>(), repository.files(1, 5))
    }

    @Test fun `a weekly show with matching numbers asks nothing more`() = runBlocking {
        val weeks = List(12) { LocalDate.parse("2024-01-01").plusWeeks(it.toLong()).toString() }
        val repository = repository(weeks.mapIndexed { i, _ -> File("w${i + 1}", 1, i + 1, null, "Part $i") }, mapOf(1 to season(1, weeks)))
        assertEquals(listOf("w3"), repository.files(1, 3))
        assertFalse(requests.any { it.queryParameter("type") == "4" || it.encodedPath.endsWith("allLeaves") })
        assertTrue(repository.loadExtraEpisodes("tt1", "Test Soap", TMDB_ID).isEmpty())
    }

    @Test fun `episodes TMDB lacks are listed and play`() = runBlocking {
        val listed = days.take(70)
        val repository = repository(days.mapIndexed { i, day -> File("f$i", 2024, i + 1, day, "Folge ${i + 1}") }, mapOf(1 to season(1, listed)))
        val extra = repository.loadExtraEpisodes("tt1", "Test Soap", TMDB_ID)
        assertEquals((71..80).toList(), extra.map { it.episodeNumber })
        assertEquals(setOf(1), extra.map { it.seasonNumber }.toSet())
        assertEquals("Folge 71", extra.first().name)
        assertEquals(days[70], extra.first().airDate)
        assertEquals(25, extra.first().runtime)
        assertEquals("https://plex.invalid/library/metadata/f70/thumb/1?X-Plex-Token=token", extra.first().stillPath)
        assertEquals(listOf("f70"), repository.files(1, 71))
    }

    @Test fun `a season TMDB does not have yet is listed and plays`() = runBlocking {
        val files = List(3) { File("a$it", 1, it + 1, null, "Episode ${it + 1}") } + File("b", 2, 1, null, "Episode 1")
        val repository = repository(files, mapOf(1 to season(1, days.take(3))))
        assertEquals(listOf(2 to 1), repository.loadExtraEpisodes("tt1", "Test Soap", TMDB_ID).map { it.seasonNumber to it.episodeNumber })
        assertEquals(listOf("b"), repository.files(2, 1))
    }

    @Test fun `a long show is read in pages`() = runBlocking {
        val files = List(1200) { File("f$it", 1, it + 1, null, "Episode ${it + 1}") }
        val repository = repository(files, mapOf(1 to season(1, days)))
        assertEquals(1120, repository.loadExtraEpisodes("tt1", "Test Soap", TMDB_ID).size)
        assertEquals(listOf("0", "500", "1000"), requests.filter { it.encodedPath.endsWith("allLeaves") }.map { it.queryParameter("X-Plex-Container-Start") })
    }

    @Test fun `a show with a translated title is found by its original one`() = runBlocking {
        val repository = repository(listOf(File("x", 1, 1, days[0], "Folge 1")), mapOf(1 to season(1, days)),
            showTitle = "Gute Zeiten schlechte Zeiten", originalTitle = "Gute Zeiten, schlechte Zeiten")
        assertEquals(listOf("x"), repository.files(1, 1, title = "Good Times, Bad Times"))
    }

    @Test fun `an episode named by air date plays when TMDB is slow`() = runBlocking {
        val repository = repository(days.map { File("d$it", null, null, it, "Episode ${it.drop(5)}") }, mapOf(1 to season(1, days)),
            tmdbDelayMs = 3_500L)
        assertEquals(listOf("d${days[6]}"), repository.files(1, 7))
        assertEquals("the slow answer is waited for, not asked again", 1, tmdbSeasonRequests)
        assertEquals(listOf("d${days[7]}"), repository.files(1, 8))
        assertEquals(1, tmdbSeasonRequests)
    }

    private companion object { const val TMDB_ID = 13 }
}
