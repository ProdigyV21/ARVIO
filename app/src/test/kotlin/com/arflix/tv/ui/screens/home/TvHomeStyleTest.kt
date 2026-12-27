package com.arflix.tv.ui.screens.home

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import java.io.IOException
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
    private fun migration(vararg profiles: String) = TvHomeStyleMigration { profiles.toList() }
    private fun style(profile: String) = booleanPreferencesKey("profile_${profile}_$NETFLIX_HOME_STYLE_KEY")
    private fun backdrop(profile: String) = booleanPreferencesKey("profile_${profile}_$NETFLIX_HOME_BACKDROP_KEY")
    private fun cloud(json: String) = Gson().fromJson(json, CloudProfileSettings::class.java)

    /** What this app sends for [profile], as CloudSyncRepository fills it. */
    private fun sent(prefs: MutablePreferences, profile: String): CloudProfileSettings = cloud(
        Gson().toJson(
            CloudProfileSettings(
                homePresentationVersion = 1,
                tvHomeStyle = storedTvHomeStyle(prefs, profile).id,
                netflixHomeStyle = prefs[style(profile)] ?: true,
                netflixHomeBackdrop = prefs[backdrop(profile)] ?: true,
            )
        )
    )

    @Test fun `a new profile starts on Cards and hero`() = runTest {
        val fresh = migration().migrate(mutablePreferencesOf())
        assertThat(storedTvHomeStyle(fresh, "new")).isEqualTo(TvHomeStyle.CARDS_HERO)
        val home = readHomeProfilePreferences(fresh, "new")
        assertThat(TvHomeStyle.of(home.netflixHomeStyle, home.netflixHomeBackdrop)).isEqualTo(TvHomeStyle.CARDS_HERO)
    }

    @Test fun `the update keeps the Home of every existing profile`() = runTest {
        val before = mutablePreferencesOf(
            style("classic") to false,
            style("classic_2") to false, backdrop("classic_2") to true,
            style("cards") to true, backdrop("cards") to false,
            style("cards_only_style") to true,
            style("hero") to true, backdrop("hero") to true,
        )
        val migration = migration("classic", "classic_2", "cards", "cards_only_style", "hero", "never_opened")
        assertThat(migration.shouldMigrate(before)).isTrue()
        val after = migration.migrate(before)
        assertThat(migration.shouldMigrate(after)).isFalse()
        val expected = mapOf(
            "classic" to TvHomeStyle.CLASSIC, "classic_2" to TvHomeStyle.CLASSIC,
            "cards" to TvHomeStyle.CARDS, "cards_only_style" to TvHomeStyle.CARDS, "never_opened" to TvHomeStyle.CARDS,
            "hero" to TvHomeStyle.CARDS_HERO, "created_later" to TvHomeStyle.CARDS_HERO,
        )
        for ((profile, home) in expected) assertThat(storedTvHomeStyle(after, profile)).isEqualTo(home)
    }

    @Test fun `profiles that cannot be read do not stop the update`() = runTest {
        val after = TvHomeStyleMigration { throw IOException("unreadable") }.migrate(mutablePreferencesOf(style("a") to true))
        assertThat(storedTvHomeStyle(after, "a")).isEqualTo(TvHomeStyle.CARDS)
    }

    @Test fun `existing profiles are found in the stored profile list`() {
        val key = stringPreferencesKey("profiles")
        val stored = Gson().toJson(listOf(Profile(id = "a", name = "A"), Profile(id = "b", name = "B")))
        assertThat(TvHomeStyleMigration.storedProfileIds(mutablePreferencesOf(key to stored))).containsExactly("a", "b")
        assertThat(TvHomeStyleMigration.storedProfileIds(mutablePreferencesOf())).isEmpty()
        assertThat(TvHomeStyleMigration.storedProfileIds(mutablePreferencesOf(key to "{broken"))).isEmpty()
    }

    @Test fun `every style reaches the same profile on another TV`() {
        for (choice in TvHomeStyle.entries) {
            for (previous in TvHomeStyle.entries) {
                val first = mutablePreferencesOf().apply { storeTvHomeStyle("a", choice) }
                val second = mutablePreferencesOf().apply { storeTvHomeStyle("a", previous) }
                restoreTvHomeStyle(second, "a", sent(first, "a"))
                assertThat(storedTvHomeStyle(second, "a")).isEqualTo(choice)
                assertThat(storedTvHomeStyle(second, "b")).isEqualTo(TvHomeStyle.CARDS_HERO)
            }
        }
    }

    @Test fun `a style from an app that does not know the new field counts`() {
        val prefs = mutablePreferencesOf()
        restoreTvHomeStyle(prefs, "a", cloud("""{"homePresentationVersion":1,"netflixHomeStyle":true,"netflixHomeBackdrop":false}"""))
        assertThat(storedTvHomeStyle(prefs, "a")).isEqualTo(TvHomeStyle.CARDS)
        // The new field can lag behind: such an app changes only the two toggles.
        restoreTvHomeStyle(
            prefs, "a",
            cloud("""{"homePresentationVersion":1,"tvHomeStyle":"cards","netflixHomeStyle":false,"netflixHomeBackdrop":false}""")
        )
        assertThat(storedTvHomeStyle(prefs, "a")).isEqualTo(TvHomeStyle.CLASSIC)
    }

    @Test fun `an app from before Cards and hero restores as Cards but does not undo a choice`() {
        val older = cloud("""{"homePresentationVersion":1,"netflixHomeStyle":true}""")
        val newTv = mutablePreferencesOf().also { restoreTvHomeStyle(it, "a", older) }
        assertThat(storedTvHomeStyle(newTv, "a")).isEqualTo(TvHomeStyle.CARDS)
        val hero = mutablePreferencesOf().apply { storeTvHomeStyle("a", TvHomeStyle.CARDS_HERO) }
        restoreTvHomeStyle(hero, "a", older)
        assertThat(storedTvHomeStyle(hero, "a")).isEqualTo(TvHomeStyle.CARDS_HERO)
    }

    @Test fun `a payload without a style leaves the profile alone`() {
        val prefs = mutablePreferencesOf().apply { storeTvHomeStyle("a", TvHomeStyle.CLASSIC) }
        restoreTvHomeStyle(prefs, "a", cloud("""{"homePresentationVersion":1}"""))
        restoreTvHomeStyle(prefs, "a", cloud("""{"homePresentationVersion":0,"netflixHomeStyle":true}"""))
        restoreTvHomeStyle(prefs, "new", cloud("""{"homePresentationVersion":1}"""))
        assertThat(storedTvHomeStyle(prefs, "a")).isEqualTo(TvHomeStyle.CLASSIC)
        assertThat(storedTvHomeStyle(prefs, "new")).isEqualTo(TvHomeStyle.CARDS_HERO)
    }
}
