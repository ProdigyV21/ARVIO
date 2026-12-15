package com.arflix.tv.data.repository

import com.arflix.tv.ui.screens.tv.live.AddonStreamPrefetch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AddonLiveStreamCacheTest {
    private val t0 = 1_800_000_000_000L
    private fun stream(url: String) = AddonLiveStream("s", url, emptyMap())

    @Test
    fun `reads expiry from query and signed payload`() {
        assertEquals(1_800_003_600_000L, AddonLiveStreamCache.expiryOf("https://a.example/x.m3u8?exp=1800003600&sig=ab"))
        assertEquals(1_800_003_600_000L, AddonLiveStreamCache.expiryOf("https://a.example/x?expires=1800003600000"))
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"id\":\"x\",\"exp\":1800003600}".toByteArray())
        assertEquals(1_800_003_600_000L, AddonLiveStreamCache.expiryOf("https://addon.example/play/AbC?psig=1.$payload%3Asig"))
        assertNull(AddonLiveStreamCache.expiryOf("https://addon.example/play/AbC123?psig=1.x%3Ay"))
        assertNull(AddonLiveStreamCache.expiryOf("not a url"))
    }

    @Test
    fun `answer is kept until just before the signed address expires`() {
        val cache = AddonLiveStreamCache()
        val url = "https://a.example/x.m3u8?exp=${(t0 + 3 * 3_600_000L) / 1000}"
        cache.put("c", listOf(stream(url)), t0)
        assertEquals(url, cache.current("c", t0 + 2 * 3_600_000L)?.url)
        assertNull(cache.current("c", t0 + 3 * 3_600_000L - AddonLiveStreamCache.EXPIRY_MARGIN_MS))
    }

    @Test
    fun `unknown expiry uses the default and long expiry is capped`() {
        val cache = AddonLiveStreamCache()
        cache.put("a", listOf(stream("https://a.example/play/1")), t0)
        assertTrue(cache.isFresh("a", t0 + AddonLiveStreamCache.DEFAULT_VALID_MS - 1))
        assertFalse(cache.isFresh("a", t0 + AddonLiveStreamCache.DEFAULT_VALID_MS))
        cache.put("b", listOf(stream("https://a.example/x?exp=${(t0 + 48 * 3_600_000L) / 1000}")), t0)
        assertFalse(cache.isFresh("b", t0 + AddonLiveStreamCache.MAX_VALID_MS))
    }

    @Test
    fun `failed stream rotates only within a recent answer`() {
        val cache = AddonLiveStreamCache()
        cache.put("c", listOf(stream("https://a/1"), stream("https://a/2")), t0)
        assertEquals("https://a/2", cache.next("c", t0 + 60_000)?.url)
        assertNull(cache.next("c", t0 + 60_000)) // no third stream
        cache.put("d", listOf(stream("https://a/1"), stream("https://a/2")), t0)
        assertNull(cache.next("d", t0 + AddonLiveStreamCache.ROTATE_WITHIN_MS + 1))
    }

    @Test
    fun `a new answer puts the failed address last`() {
        val cache = AddonLiveStreamCache()
        cache.put("c", listOf(stream("https://a/1"), stream("https://a/2")), t0, avoidUrl = "https://a/1")
        assertEquals("https://a/2", cache.current("c", t0)?.url)
    }

    @Test
    fun `survives a restart through json`() {
        val cache = AddonLiveStreamCache()
        cache.put("c", listOf(stream("https://a/1"), stream("https://a/2")), t0)
        cache.next("c", t0 + 1_000)
        cache.put("old", listOf(stream("https://a/3")), t0 - 2 * AddonLiveStreamCache.DEFAULT_VALID_MS)
        val json = cache.toJson(t0 + 2_000)
        val restored = AddonLiveStreamCache()
        restored.restore(json, t0 + 5_000)
        assertEquals("https://a/2", restored.current("c", t0 + 5_000)?.url)
        assertNull(restored.current("old", t0 + 5_000))
        AddonLiveStreamCache().restore("{broken", t0) // no throw
    }

    @Test
    fun `prefetch order is focused row, neighbours, then zap neighbours`() {
        assertEquals(listOf(5, 6, 4, 20), AddonStreamPrefetch.order(focusedIndex = 5, playingIndex = 20, size = 30))
        assertEquals(listOf(0, 1), AddonStreamPrefetch.order(focusedIndex = 0, playingIndex = null, size = 2))
        assertEquals(listOf(3, 4, 2), AddonStreamPrefetch.order(focusedIndex = null, playingIndex = 3, size = 5))
        assertTrue(AddonStreamPrefetch.order(1, 1, 0).isEmpty())
    }
}
