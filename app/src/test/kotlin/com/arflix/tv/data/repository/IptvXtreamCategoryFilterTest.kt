package com.arflix.tv.data.repository

import com.arflix.tv.data.model.PlaylistGroupKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Xtream playlist VOD category selection (#1202). */
class IptvXtreamCategoryFilterTest {

    private fun newRepository(): IptvRepository {
        val context = io.mockk.mockk<android.content.Context>(relaxed = true)
        val okHttpClient = io.mockk.mockk<okhttp3.OkHttpClient>(relaxed = true)
        val profileManager = io.mockk.mockk<ProfileManager>(relaxed = true)
        val invalidationBus = io.mockk.mockk<CloudSyncInvalidationBus>(relaxed = true)
        return IptvRepository(context, okHttpClient, profileManager, invalidationBus)
    }

    @Test
    fun `hidden ids are read for one source only`() {
        val repository = newRepository()
        val keys = listOf(
            PlaylistGroupKey.build("list_1", "10"),
            PlaylistGroupKey.build("list_1", " 11 "),
            PlaylistGroupKey.build("list_2", "12"),
            PlaylistGroupKey.build("stalker1", "10")
        )

        assertEquals(setOf("10", "11"), repository.hiddenCategoryIdsFor("list_1", keys))
        assertEquals(setOf("12"), repository.hiddenCategoryIdsFor(" list_2 ", keys))
        assertEquals(emptySet<String>(), repository.hiddenCategoryIdsFor("list_3", keys))
        assertEquals(emptySet<String>(), repository.hiddenCategoryIdsFor("", keys))
    }

    @Test
    fun `an entry without a category stays visible`() {
        val repository = newRepository()
        val hidden = setOf("10")

        assertTrue(repository.isXtreamCategoryVisible(null, hidden))
        assertTrue(repository.isXtreamCategoryVisible("  ", hidden))
        assertTrue(repository.isXtreamCategoryVisible("11", hidden))
        assertFalse(repository.isXtreamCategoryVisible("10", hidden))
        assertFalse(repository.isXtreamCategoryVisible(" 10 ", hidden))
    }

    @Test
    fun `the cache tag changes with the selection of that source only`() {
        val repository = newRepository()
        val none = repository.stalkerCategorySelectionTag("list_1", emptyList())
        val one = repository.stalkerCategorySelectionTag("list_1", listOf(PlaylistGroupKey.build("list_1", "10")))
        val other = repository.stalkerCategorySelectionTag("list_1", listOf(PlaylistGroupKey.build("list_2", "10")))

        assertEquals("", none)
        assertTrue(one.isNotEmpty())
        assertEquals("", other)
    }
}
