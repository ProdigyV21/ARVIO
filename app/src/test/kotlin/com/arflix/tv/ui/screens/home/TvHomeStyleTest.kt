package com.arflix.tv.ui.screens.home

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class TvHomeStyleTest {
    private val migration = TvHomeStyleMigration()
    private fun style(profile: String) = booleanPreferencesKey("profile_${profile}_$NETFLIX_HOME_STYLE_KEY")
    private fun backdrop(profile: String) = booleanPreferencesKey("profile_${profile}_$NETFLIX_HOME_BACKDROP_KEY")
    private val lastSynced = stringPreferencesKey("cloud_sync_field_base")

    @Test fun `a profile without a choice starts on the new Home`() {
        assertThat(storedTvHomeStyle(mutablePreferencesOf(), "a")).isEqualTo(TvHomeStyle.CARDS_HERO)
        val home = readHomeProfilePreferences(mutablePreferencesOf(), "a")
        assertThat(TvHomeStyle.of(home.netflixHomeStyle, home.netflixHomeBackdrop)).isEqualTo(TvHomeStyle.CARDS_HERO)
    }

    @Test fun `the update moves every existing profile to the new Home`() = runTest {
        val before = mutablePreferencesOf(
            style("classic") to false,
            style("cards") to true, backdrop("cards") to false,
            style("cards_only_style") to true,
            booleanPreferencesKey("profile_cards_show_budget_on_home") to false,
        )
        assertThat(migration.shouldMigrate(before)).isTrue()
        val after = migration.migrate(before)
        for (profile in listOf("classic", "cards", "cards_only_style", "untouched")) {
            assertThat(storedTvHomeStyle(after, profile)).isEqualTo(TvHomeStyle.CARDS_HERO)
        }
        assertThat(after[booleanPreferencesKey("profile_cards_show_budget_on_home")]).isFalse()
    }

    @Test fun `a style picked after the update stays`() = runTest {
        val prefs = migration.migrate(mutablePreferencesOf(style("a") to true)).toMutablePreferences()
        prefs[style("a")] = false
        prefs[backdrop("b")] = false
        assertThat(migration.shouldMigrate(prefs)).isFalse()
        assertThat(storedTvHomeStyle(prefs, "a")).isEqualTo(TvHomeStyle.CLASSIC)
        assertThat(storedTvHomeStyle(prefs, "b")).isEqualTo(TvHomeStyle.CARDS)
    }

    @Test fun `an older app on the account cannot undo the switch`() = runTest {
        val prefs = migration.migrate(mutablePreferencesOf(style("a") to false)).toMutablePreferences()
        val older = Gson().fromJson(
            """{"homePresentationVersion":1,"netflixHomeStyle":false,"netflixHomeBackdrop":false}""",
            CloudProfileSettings::class.java
        )
        restoreTvHomeStyle(prefs, "a", older.tvHomeStyle)
        restoreTvHomeStyle(prefs, "a", "from-a-later-version")
        assertThat(storedTvHomeStyle(prefs, "a")).isEqualTo(TvHomeStyle.CARDS_HERO)
    }

    @Test fun `every style reaches the same profile on another TV`() {
        for (choice in TvHomeStyle.entries) {
            val first = mutablePreferencesOf()
            restoreTvHomeStyle(first, "a", choice.id)
            val sent = Gson().toJson(CloudProfileSettings(tvHomeStyle = storedTvHomeStyle(first, "a").id))
            val second: Preferences = mutablePreferencesOf(style("a") to true, backdrop("a") to true).also {
                restoreTvHomeStyle(it, "a", Gson().fromJson(sent, CloudProfileSettings::class.java).tvHomeStyle)
            }
            assertThat(storedTvHomeStyle(second, "a")).isEqualTo(choice)
            assertThat(storedTvHomeStyle(second, "b")).isEqualTo(TvHomeStyle.CARDS_HERO)
        }
    }

    @Test fun `a TV that updates later follows the choice already made on another one`() = runTest {
        val after = migration.migrate(
            mutablePreferencesOf(
                style("a") to true, backdrop("a") to false, style("b") to false,
                lastSynced to """{"p:a:tvHomeStyle":"classic","p:b:showBudget":"true","g:accentColor":"Teal"}""",
            )
        )
        assertThat(storedTvHomeStyle(after, "a")).isEqualTo(TvHomeStyle.CLASSIC)
        assertThat(storedTvHomeStyle(after, "b")).isEqualTo(TvHomeStyle.CARDS_HERO)
    }

    @Test fun `a damaged sync record does not stop the update`() = runTest {
        val after = migration.migrate(mutablePreferencesOf(style("a") to false, lastSynced to "{broken"))
        assertThat(storedTvHomeStyle(after, "a")).isEqualTo(TvHomeStyle.CARDS_HERO)
    }
}
