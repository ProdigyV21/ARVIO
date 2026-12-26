package com.arflix.tv.ui.screens.home

import android.content.SharedPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.google.gson.Gson
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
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
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeBillboardSyncTest {
    private val gson = Gson()
    private fun key(profile: String) = stringPreferencesKey("profile_${profile}_$HOME_BILLBOARD_KEY")
    private val withoutNews = HomeBillboardConfig.DEFAULT
        .toggled(HomeBillboardKind.NEWS).moved(HomeBillboardKind.POPULAR, -1)

    @Test fun `a choice made on one TV reaches the same profile on another`() {
        val first = mutablePreferencesOf(key("a") to withoutNews.encode())
        val sent = gson.toJson(CloudProfileSettings(homeBillboard = storedHomeBillboard(first, "a")))
        val second = mutablePreferencesOf(key("a") to HomeBillboardConfig.DEFAULT.encode())
        restoreHomeBillboard(second, "a", gson.fromJson(sent, CloudProfileSettings::class.java).homeBillboard)
        assertEquals(withoutNews, readHomeProfilePreferences(second, "a").homeBillboard)
        assertEquals(HomeBillboardConfig.DEFAULT, readHomeProfilePreferences(second, "b").homeBillboard)
    }

    @Test fun `an older app or a TV where nobody chose does not clear the choice`() {
        val old = gson.fromJson("""{"showBudget":true}""", CloudProfileSettings::class.java)
        assertNull(old.homeBillboard)
        val untouched = storedHomeBillboard(mutablePreferencesOf(), "a")
        assertEquals("", untouched)
        val prefs = mutablePreferencesOf(key("a") to withoutNews.encode())
        restoreHomeBillboard(prefs, "a", old.homeBillboard)
        restoreHomeBillboard(prefs, "a", untouched)
        assertEquals(withoutNews.encode(), prefs[key("a")])
    }

    @Test fun `everything switched off is a choice and syncs too`() {
        val off = HomeBillboardKind.entries.fold(HomeBillboardConfig.DEFAULT) { config, kind -> config.toggled(kind) }
        val prefs = mutablePreferencesOf()
        restoreHomeBillboard(prefs, "a", off.encode())
        assertTrue(readHomeProfilePreferences(prefs, "a").homeBillboard.shown.isEmpty())
    }

    @Test fun `the old choice of the device is kept until the profile has its own`() = runTest {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.remove(any()) } returns editor
        val old = mockk<SharedPreferences>()
        every { old.contains("kinds") } returns true
        every { old.getString("kinds", null) } returns withoutNews.encode()
        every { old.edit() } returns editor
        val migration = HomeBillboardMigration { old }
        assertTrue(migration.shouldMigrate(mutablePreferencesOf()))
        val prefs = migration.migrate(mutablePreferencesOf()).toMutablePreferences()
        migration.cleanUp()
        verify { editor.remove("kinds") }

        assertEquals(withoutNews, readHomeProfilePreferences(prefs, "a").homeBillboard)
        assertEquals(withoutNews.encode(), storedHomeBillboard(prefs, "a"))
        restoreHomeBillboard(prefs, "a", HomeBillboardConfig.DEFAULT.encode())
        assertEquals(HomeBillboardConfig.DEFAULT, readHomeProfilePreferences(prefs, "a").homeBillboard)
        assertEquals(withoutNews, readHomeProfilePreferences(prefs, "b").homeBillboard)

        every { old.contains("kinds") } returns false
        assertFalse(migration.shouldMigrate(prefs))
    }
}
