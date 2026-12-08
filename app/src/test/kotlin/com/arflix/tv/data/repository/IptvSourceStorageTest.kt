package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class IptvSourceStorageTest {
    private val day = 24L * 60L * 60_000L
    private val now = 100L * day

    @Test fun adoptsNewestPerProfileCopyBeforeCreatingSharedKey() {
        val guide = mapOf("p1|sig" to now - day, "p2|sig" to now - 2 * day, "p1|other" to now)
        assertEquals("p1|sig", IptvSourceStorage.chooseKey("sig", emptyMap(), guide))
        assertEquals("shared|new", IptvSourceStorage.chooseKey("new", emptyMap(), guide))
    }

    @Test fun sharedKeyWinsOnceItExists() {
        val channels = mapOf("shared|sig" to now - 3 * day, "p1|sig" to now)
        assertEquals("shared|sig", IptvSourceStorage.chooseKey("sig", channels, emptyMap()))
    }

    @Test fun deletesDuplicatesAndStaleSourcesButNeverKeysInUse() {
        val stored = mapOf(
            "p1|sig" to now,              // in use
            "p2|sig" to now,              // duplicate of an in-use source
            "p2|other" to now - day,      // other source, recent
            "p3|old" to now - 20 * day,   // stale
        )
        val delete = IptvSourceStorage.keysToDelete(stored, inUse = setOf("p1|sig"), nowMs = now)
        assertEquals(setOf("p2|sig", "p3|old"), delete)
        assertEquals(emptySet<String>(), IptvSourceStorage.keysToDelete(mapOf("p3|old" to 0L), setOf("p3|old"), now))
    }
}
