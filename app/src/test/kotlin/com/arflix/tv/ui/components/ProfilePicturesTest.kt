package com.arflix.tv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProfilePicturesTest {
    @Test fun `every offered picture exists once and belongs to its group`() {
        val ids = ProfilePictureGroup.entries.flatMap { it.ids }
        assertEquals((85..132).toList(), ids)
        assertEquals(48, ids.mapNotNull { ProfilePictures[it]?.drawable }.toSet().size)
        ProfilePictureGroup.entries.forEach { group -> group.ids.forEach { assertEquals(group, ProfilePictures.groupOf(it)) } }
    }

    @Test fun `older icons are not one of them`() {
        assertNull(ProfilePictures[84])
        assertNull(ProfilePictures.groupOf(1))
        assertNotNull(ProfilePictures[85])
    }
}
