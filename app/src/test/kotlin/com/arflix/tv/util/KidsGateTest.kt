package com.arflix.tv.util

import com.arflix.tv.data.model.KidsAgeLevel
import com.arflix.tv.data.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KidsGateTest {
    private fun kids(id: String, level: KidsAgeLevel, parentPin: String? = "stored") =
        Profile(id = id, name = id, isKidsProfile = true, kidsAgeLevel = level.name, parentPin = parentPin)

    private val adult = Profile(id = "adult", name = "Adult")
    private val little = kids("little", KidsAgeLevel.LITTLE_KIDS)
    private val teens = kids("teens", KidsAgeLevel.TEENS)

    @Test fun `only a kids profile with a parent PIN guards`() {
        val open = kids("open", KidsAgeLevel.TEENS, parentPin = null)
        val all = listOf(adult, little, open)
        assertEquals(little, KidsGate.guarding(all, "little"))
        assertNull(KidsGate.guarding(all, "adult"))
        assertNull(KidsGate.guarding(all, "open"))
        assertNull(KidsGate.guarding(all, "deleted"))
        assertNull(KidsGate.guarding(all, null))
    }

    @Test fun `leaving for fewer limits asks the parent`() {
        assertTrue(KidsGate.needsParent(little, adult))
        assertTrue(KidsGate.needsParent(little, teens))
    }

    @Test fun `the same or a stricter profile is no way out`() {
        assertFalse(KidsGate.needsParent(little, little))
        assertFalse(KidsGate.needsParent(teens, little))
        assertFalse(KidsGate.needsParent(null, adult))
    }

    @Test fun `a profile with its own PIN asks only for that one`() {
        assertFalse(KidsGate.needsParent(little, adult.copy(pin = "hash", isLocked = true)))
        assertTrue(KidsGate.needsParent(little, adult.copy(pin = "hash", isLocked = false)))
    }
}
