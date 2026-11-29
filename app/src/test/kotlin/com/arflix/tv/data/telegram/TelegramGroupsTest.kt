package com.arflix.tv.data.telegram

import android.app.Application
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class TelegramGroupsTest {

    private val groups = listOf(
        TelegramHomeGroup(-1001234567890L, "Example channel"),
        TelegramHomeGroup(42L, "Saved Messages")
    )

    @Test
    fun selectionSurvivesEncodeDecode() {
        assertThat(decodeTelegramHomeGroups(encodeTelegramHomeGroups(groups))).isEqualTo(groups)
    }

    @Test
    fun brokenOrEmptyStoredValueMeansNoGroups() {
        assertThat(decodeTelegramHomeGroups(null)).isEmpty()
        assertThat(decodeTelegramHomeGroups("")).isEmpty()
        assertThat(decodeTelegramHomeGroups("not json")).isEmpty()
    }

    @Test
    fun cardKnowsItsChatAndIsNotATmdbTitle() {
        val card = groups[0].toHomeCard(photoPath = "/data/photo.jpg")

        assertThat(telegramGroupChatId(card)).isEqualTo(-1001234567890L)
        assertThat(isTelegramGroupStatus(card.status)).isTrue()
        assertThat(card.id).isAtLeast(1_900_000_000)
        assertThat(card.hasOpenableId).isTrue()
        assertThat(card.image).isEqualTo("file:///data/photo.jpg")
    }

    @Test
    fun cardWithoutPhotoHasNoArtwork() {
        val card = groups[1].toHomeCard(photoPath = null)

        assertThat(card.image).isEmpty()
        assertThat(card.backdrop).isNull()
    }

    @Test
    fun ordinaryTitleIsNotATelegramCard() {
        val title = MediaItem(id = 550, title = "A movie")

        assertThat(telegramGroupChatId(title)).isNull()
        assertThat(isTelegramGroupStatus(title.status)).isFalse()
    }

    @Test
    fun rowGoesAfterThePersonalRows() {
        val rows = listOf(
            Category("continue_watching", "Continue", emptyList()),
            Category("home_watchlist", "Watchlist", emptyList()),
            Category("trending_movies", "Trending", emptyList())
        )
        val telegramRow = telegramGroupsRow(groups, emptyMap())

        val result = withTelegramGroupsRow(rows, telegramRow).map { it.id }

        assertThat(result).containsExactly(
            "continue_watching", "home_watchlist", TELEGRAM_GROUPS_ROW_ID, "trending_movies"
        ).inOrder()
    }

    @Test
    fun rowGoesFirstWithoutPersonalRowsAndIsNeverDuplicated() {
        val rows = listOf(Category("trending_movies", "Trending", emptyList()))
        val telegramRow = telegramGroupsRow(groups, emptyMap())

        val once = withTelegramGroupsRow(rows, telegramRow)
        val twice = withTelegramGroupsRow(once, telegramRow)

        assertThat(twice.map { it.id }).containsExactly(TELEGRAM_GROUPS_ROW_ID, "trending_movies").inOrder()
    }

    @Test
    fun noGroupsMeansNoRow() {
        val rows = listOf(Category("trending_movies", "Trending", emptyList()))

        assertThat(telegramGroupsRow(emptyList(), emptyMap())).isNull()
        assertThat(withTelegramGroupsRow(rows, null)).isEqualTo(rows)
    }
}
