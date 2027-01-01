package com.arflix.tv.ui.screens.tv.live.dubbing

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveDubPrefsTest {
    private fun deviceWith(key: String?): MutablePreferences = mutablePreferencesOf().also { if (key != null) LiveDubPrefs.saveFreeKey(it, key) }

    private fun MutablePreferences.receives(synced: String) = LiveDubPrefs.takeSyncedKey(this, synced)

    @Test
    fun `a key reaches the other devices`() {
        val other = deviceWith(null)
        other.receives(LiveDubPrefs.syncedKey(deviceWith(" new-key ")))
        assertEquals("new-key", LiveDubPrefs.freeKey(other))
    }

    @Test
    fun `a removed key is removed from the other devices`() {
        val remover = deviceWith("key").also { LiveDubPrefs.saveFreeKey(it, "") }
        val other = deviceWith("key")
        other.receives(LiveDubPrefs.syncedKey(remover))
        assertEquals("", LiveDubPrefs.freeKey(remover))
        assertEquals("", LiveDubPrefs.freeKey(other))
    }

    @Test
    fun `a device that never had a key takes it from nobody`() {
        val other = deviceWith("key")
        other.receives(LiveDubPrefs.syncedKey(deviceWith(null)))
        assertEquals("key", LiveDubPrefs.freeKey(other))
    }

    @Test
    fun `a version without this setting takes the key from nobody`() {
        val other = deviceWith("key")
        other.receives("") // the field is missing
        assertEquals("key", LiveDubPrefs.freeKey(other))
    }

    @Test
    fun `a key can be added again after it was removed`() {
        val device = deviceWith("old").also { LiveDubPrefs.saveFreeKey(it, "") }
        device.receives("new")
        assertEquals("new", LiveDubPrefs.freeKey(device))
    }
}
