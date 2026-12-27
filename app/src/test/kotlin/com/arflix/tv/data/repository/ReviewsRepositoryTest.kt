package com.arflix.tv.data.repository

import android.app.Application
import com.arflix.tv.data.api.TraktComment
import com.arflix.tv.data.api.TraktCommentUserStats
import com.arflix.tv.data.api.TraktUser
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Review
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ReviewsRepositoryTest {
    private val trakt = mockk<TraktRepository>(relaxed = true)
    private val media = mockk<MediaRepository>(relaxed = true) { every { contentLanguage } returns "nl-NL" }
    private val asked = mutableListOf<String>()

    private fun repository(code: Int = 200, body: String? = PAGE) = ReviewsRepository(trakt, media, "https://server.test/") {
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            asked += chain.request().url.toString()
            if (body == null) throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }).build()
    }

    private val series = ReviewTarget(MediaType.TV, 1396, "tt0903747")

    @Test fun readsTheServersPage() = runBlocking {
        val page = repository().load(series)

        assertEquals(listOf("https://server.test/reviews/show/tt0903747?lang=nl-NL"), asked)
        assertEquals(96, page.summary?.positivePercent)
        assertEquals(10, page.summary?.distribution?.size)
        assertEquals(listOf("Acteerwerk"), page.liked)
        assertTrue(page.canTranslate)
        val (first, second) = page.reviews
        assertEquals(9f, first.rating)
        assertEquals("Prachtig", first.translation)
        assertEquals(141, first.likes)
        assertNull(second.rating)
        assertNull(second.translation)
        assertTrue(second.isSpoiler)
    }

    @Test fun asksForOneEpisodeAndForItsTranslation() = runBlocking {
        repository().translate(series.copy(season = 1, episode = 9))
        assertEquals(listOf("https://server.test/reviews/show/tt0903747/1/9?lang=nl-NL&translate=1"), asked)
    }

    @Test fun showsTheMostLikedTraktReviewsWhenTheServerIsAway() = runBlocking {
        coEvery { trakt.getShowComments("tt0903747", any(), any(), "likes") } returns listOf(
            comment(1, likes = 3, review = true, text = "A long and formal review of everything that happens in this series."),
            comment(2, likes = 86, text = "Best thing I have watched in years, the writing is superb."),
            comment(3, likes = 200, text = "He is dead at the end of this and here is how it happens.", spoiler = true),
            comment(4, likes = 50, text = "Too short")
        )
        for (repository in listOf(repository(body = null), repository(code = 404), repository(body = "<html>"))) {
            val page = repository.load(series)
            assertEquals(listOf("trakt-2", "trakt-1"), page.reviews.map { it.id })
            assertFalse(page.canTranslate)
        }
        assertNull(repository(body = null).translate(series))
    }

    @Test fun titleWithoutImdbIdNeverAsksTheServer() = runBlocking {
        repository().load(ReviewTarget(MediaType.MOVIE, -5, null))
        assertTrue(asked.isEmpty())
    }

    @Test fun keepsHiddenPartsMarked() {
        val text = cleanReviewText("**Great** [link](https://a.b)\n\n\n[spoiler]He *dies*[/spoiler]")
        assertEquals("Great link\n\n[spoiler]He dies[/spoiler]", text)
        assertEquals(listOf("Great link\n\n" to false, "He dies" to true), reviewParts(text).map { it.text to it.isSpoiler })
        assertEquals("Great, really good. A s*** of a f*ck", cleanReviewText("> **Great**, *really* **_good_**. A s*** of a f*ck"))
        // Never closed: the rest stays hidden.
        assertEquals(listOf("Fine " to false, "he dies" to true), reviewParts("Fine [SPOILER]he dies").map { it.text to it.isSpoiler })
    }

    @Test fun reviewThatIsNearlyAllSpoilerIsLeftOut() {
        val hidden = Review("1", "a", content = "Wow. [spoiler]He dies and then everybody else dies as well, in order.[/spoiler]")
        assertTrue(pickReviews(listOf(hidden)).isEmpty())
    }

    private fun comment(id: Long, likes: Int, text: String, review: Boolean = false, spoiler: Boolean = false) = TraktComment(
        id = id, parentId = null, comment = text, spoiler = spoiler, review = review, replies = 0, likes = likes,
        userStats = TraktCommentUserStats(8, null, null), createdAt = "2026-07-0${id}T00:00:00.000Z", updatedAt = null,
        user = TraktUser("user$id", false, "User $id", null, null, null)
    )

    private companion object {
        const val PAGE = """{"summary":{"average":9.2,"votes":43527,"positive":96,"distribution":[1,2,3,4,5,6,7,8,9,10]},
            "points":{"good":["Acteerwerk"],"bad":[]},"pending":true,"reviews":[
            {"id":"trakt-1","author":"Mara","rating":9,"likes":141,"date":"2026-07-14","language":"en","spoiler":false,"text":"Stunning","translation":"Prachtig"},
            {"id":"trakt-2","author":"Jo","rating":null,"likes":2,"date":"2026-07-15","language":"nl","spoiler":true,"text":"Mooi"}]}"""
    }
}
