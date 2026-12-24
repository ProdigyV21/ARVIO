package com.arflix.tv.data.repository

import com.arflix.tv.data.api.AniSkipApi
import com.arflix.tv.data.api.ArmApi
import com.arflix.tv.data.api.IntroDbApi
import com.arflix.tv.data.api.IntroHaterApi
import com.arflix.tv.data.api.IntroHaterSegment
import com.arflix.tv.data.api.SkipDbApi
import com.arflix.tv.data.api.SkipDbSegment
import com.arflix.tv.data.api.SkipDbSegments
import com.arflix.tv.data.api.TmdbApi
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class SkipIntroRepositoryTest {

    private val server = MockWebServer()
    private val paths = mutableListOf<String>()
    private var introDb = "{}"
    private var introHater = MockResponse().setBody("[]")
    private var skipDb = MockResponse().setBody("{}")
    private var keywords = MockResponse().setBody("""{"id":1,"keywords":[]}""")

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                synchronized(paths) { paths += path }
                return when {
                    path.startsWith("/introdb/") -> MockResponse().setBody(introDb)
                    path.startsWith("/arm/") -> MockResponse().setBody("[]")
                    path.startsWith("/introhater/") -> introHater
                    path.startsWith("/skipdb/") -> skipDb
                    path.startsWith("/tmdb/") -> keywords
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private inline fun <reified T> api(name: String): T = Retrofit.Builder()
        .baseUrl(server.url("/$name/"))
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(T::class.java)

    private fun repository() = SkipIntroRepository(
        api<IntroDbApi>("introdb"), api<AniSkipApi>("aniskip"), api<ArmApi>("arm"), api<IntroHaterApi>("introhater"),
        api<SkipDbApi>("skipdb"), api<TmdbApi>("tmdb")
    )

    private fun introHaterRequests() = paths.filter { it.startsWith("/introhater/") }

    @Test
    fun introHaterFillsInWhenTheOthersHaveNothing() = runBlocking {
        introHater = MockResponse().setBody(
            """[{"videoId":"tt4288182:3:2","start":1931,"end":1992,"label":"Outro","votes":1,"verified":true},
                {"videoId":"tt4288182:3:2","start":33.5,"end":77,"label":"Intro","votes":1,"verified":true}]"""
        )
        val repository = repository()

        val intervals = repository.getSkipIntervals("tt4288182", 3, 2)

        assertEquals(
            listOf(
                SkipInterval(33_500, 77_000, "intro", "introhater"),
                SkipInterval(1_931_000, 1_992_000, "outro", "introhater")
            ),
            intervals
        )
        assertEquals(listOf("/introhater/segments/tt4288182:3:2"), introHaterRequests())
        repository.getSkipIntervals("tt4288182", 3, 2)
        assertEquals("remembered", 1, introHaterRequests().size)
    }

    @Test
    fun introHaterIsNotAskedWhenIntroDbKnowsTheEpisode() = runBlocking {
        introDb = """{"intro":{"start_ms":5000,"end_ms":60000}}"""

        assertEquals("introdb", repository().getSkipIntervals("tt0944947", 1, 1).single().provider)
        assertTrue(introHaterRequests().isEmpty())
    }

    @Test
    fun aFailedIntroHaterRequestIsAskedAgain() = runBlocking {
        introHater = MockResponse().setResponseCode(503)
        val repository = repository()
        assertTrue(repository.getSkipIntervals("tt4288182", 3, 2).isEmpty())

        introHater = MockResponse().setBody("""[{"start":0,"end":53,"label":"Intro"}]""")
        assertEquals(1, repository.getSkipIntervals("tt4288182", 3, 2).size)
    }

    @Test
    fun guessedAndImplausibleTimesAreLeftOut() {
        fun kept(label: String?, start: Double?, end: Double?, votes: Int? = 1) =
            introHaterIntervals(listOf(IntroHaterSegment(start, end, label, votes))).size

        assertEquals("exactly 90 s is a default length", 0, kept("Intro", 43.0, 133.0))
        assertEquals(1, kept("Intro", 43.0, 132.0))
        assertEquals("only intros are guessed", 1, kept("Outro", 1300.0, 1390.0))
        assertEquals("too long for an intro", 0, kept("Intro", 237.0, 618.0))
        assertEquals(0, kept("Intro", 50.0, 51.0))
        assertEquals("voted down", 0, kept("Intro", 60.0, 100.0, votes = -2))
        assertEquals(0, kept("Preview", 60.0, 100.0))
        assertEquals(0, kept("Intro", null, 100.0))
        assertEquals(0, kept(null, 0.0, 100.0))
    }

    private val movieCredits = MockResponse().setBody(
        """{"imdb_id":"tt0468569","season":null,"segments":{"intro":null,"recap":null,"preview":null,
            "outro":{"start_ms":8624000,"end_ms":9120000,"adjusted":true,"offset_ms":-12000,"match":"shifted","confidence":0.82}}}"""
    )

    private fun skipDbRequests() = paths.filter { it.startsWith("/skipdb/") }

    @Test
    fun movieCreditsAreLookedUpWithTheLengthOfTheFile() = runBlocking {
        skipDb = movieCredits
        val repository = repository()

        val intervals = repository.getMovieSkipIntervals("tt0468569", 155, 9_120_040)

        assertEquals(listOf(SkipInterval(8_624_000, 9_120_000, "outro", "skipdb")), intervals)
        assertEquals(listOf("/skipdb/segments?imdb_id=tt0468569&duration=9120"), skipDbRequests())
        repository.getMovieSkipIntervals("tt0468569", 155, 9_120_040)
        assertEquals("remembered", 1, skipDbRequests().size)
    }

    @Test
    fun creditsAreNotSkippedAutomaticallyWhenASceneMayFollow() = runBlocking {
        skipDb = movieCredits
        keywords = MockResponse().setBody("""{"id":155,"keywords":[{"id":179430,"name":"aftercreditsstinger"}]}""")
        assertEquals(false, repository().getMovieSkipIntervals("tt0468569", 155, 9_120_000).single().autoSkip)

        keywords = MockResponse().setResponseCode(503)
        assertEquals("unknown", false, repository().getMovieSkipIntervals("tt0468569", 155, 9_120_000).single().autoSkip)
    }

    @Test
    fun aFailedSkipDbRequestIsAskedAgainAndClipsAreNotLookedUp() = runBlocking {
        val repository = repository()
        skipDb = MockResponse().setResponseCode(503)
        assertTrue(repository.getMovieSkipIntervals("tt0468569", 155, 9_120_000).isEmpty())
        skipDb = movieCredits
        assertEquals(1, repository.getMovieSkipIntervals("tt0468569", 155, 9_120_000).size)

        val before = skipDbRequests().size
        repository.getMovieSkipIntervals("tt0468569", 155, 30_000)
        repository.getMovieSkipIntervals(null, 155, 9_120_000)
        assertEquals(before, skipDbRequests().size)
    }

    @Test
    fun onlyTimesForThisCutOfTheMovieAreKept() {
        fun kept(outro: SkipDbSegment? = null, preview: SkipDbSegment? = null, intro: SkipDbSegment? = null) =
            skipDbIntervals(SkipDbSegments(intro = intro, outro = outro, preview = preview), 8_700_000)
                .map { Triple(it.type, it.startMs, it.endMs) }

        val outro = SkipDbSegment(8_129_000, 8_700_000, "exact")
        assertEquals(listOf(Triple("outro", 8_129_000L, 8_700_000L)), kept(outro))
        assertEquals("another cut", 0, kept(outro.copy(match = "out-of-range")).size)
        assertEquals(0, kept(outro.copy(match = "agnostic")).size)
        assertEquals("no end: runs to the end", 8_700_000L, kept(outro.copy(endMs = null)).single().third)
        assertEquals("confirmed: none", 0, kept(SkipDbSegment(0, 0, "exact")).size)
        assertEquals("credits in the first half", 0, kept(SkipDbSegment(60_000, 200_000, "exact")).size)
        assertEquals(
            "stops at the scene inside the credits",
            8_662_000L, kept(outro, preview = SkipDbSegment(8_662_000, 8_701_000, "exact")).single().third
        )
        assertEquals(
            "a scene before the credits changes nothing",
            8_700_000L, kept(outro, preview = SkipDbSegment(8_000_000, 8_100_000, "exact")).single().third
        )
        assertEquals(
            listOf(Triple("intro", 0L, 67_000L)), kept(intro = SkipDbSegment(-11_000, 67_000, "shifted"))
        )
    }
}
