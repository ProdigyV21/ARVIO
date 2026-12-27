package com.arflix.tv.data.repository

import com.arflix.tv.data.repository.ItemChangeMerge.LocalState
import com.arflix.tv.data.repository.ItemChangeMerge.Unstamped
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemChangeMergeTest {
    private val now = 1_800_000_000_000L

    private fun document(
        movies: List<Int>? = null,
        likes: List<String>? = null,
        playlists: Map<String, List<String>>? = null,
        teams: List<String>? = null,
        repos: List<String>? = null,
        stamps: Map<String, Map<String, Long>>? = null,
    ) = JSONObject().apply {
        put("profiles", JSONArray().put(JSONObject().put("id", "p1").put("name", "Ann")))
        if (movies != null) put("localWatchedMoviesByProfile", JSONObject().put("p1", JSONArray(movies)))
        val settings = JSONObject()
        if (likes != null || playlists != null) {
            settings.put("musicCollectionsJson", JSONObject().apply {
                put("favoriteTracks", JSONArray(likes.orEmpty().map { JSONObject().put("id", it).put("title", it) }))
                put("playlists", JSONArray(playlists.orEmpty().map { (id, songs) -> JSONObject().put("id", id).put("tracks", JSONArray(songs)) }))
            }.toString())
        }
        if (teams != null) settings.put("sportsFollowsJson", JSONArray(teams.map { JSONObject().put("kind", "team").put("name", it) }).toString())
        put("profileSettingsById", JSONObject().put("p1", settings))
        if (repos != null) put("pluginRepositories", JSONArray(repos.map { JSONObject().put("id", it).put("url", "https://x/$it") }))
        if (stamps != null) put(ItemChangeMerge.FIELD, JSONObject(stamps))
    }

    private fun movies(root: JSONObject) = root.getJSONObject("localWatchedMoviesByProfile").getJSONArray("p1").let { list ->
        (0 until list.length()).map { list.getInt(it) }
    }
    private fun collections(root: JSONObject) = JSONObject(root.getJSONObject("profileSettingsById").getJSONObject("p1").getString("musicCollectionsJson"))
    private fun ids(array: JSONArray) = (0 until array.length()).map { array.getJSONObject(it).getString("id") }

    private fun upload(local: JSONObject, account: JSONObject): JSONObject = JSONObject(local.toString()).also {
        ItemChangeMerge.mergeInto(it, ItemChangeMerge.read(local), ItemChangeMerge.read(account), Unstamped.KEEP_BOTH, now)
    }
    private fun download(account: JSONObject, local: JSONObject): Pair<JSONObject, Boolean> {
        val output = JSONObject(account.toString())
        val ahead = ItemChangeMerge.mergeInto(output, ItemChangeMerge.read(account), ItemChangeMerge.read(local), Unstamped.ACCOUNT_DECIDES, now)
        return output to ahead
    }

    @Test
    fun `a device that is behind keeps what another device watched`() {
        val account = document(movies = listOf(603), stamps = mapOf("p1" to mapOf("wm:603" to now - 10)))
        val behind = document(movies = listOf(11), stamps = mapOf("p1" to mapOf("wm:11" to now - 5)))
        assertEquals(listOf(11, 603), movies(upload(behind, account)).sorted())
    }

    @Test
    fun `removing the last item reaches the account and is not undone by an older copy`() {
        val account = document(movies = listOf(603), stamps = mapOf("p1" to mapOf("wm:603" to now - 10)))
        val local = document(movies = emptyList(), stamps = mapOf("p1" to mapOf("wm:603" to -(now - 5))))
        assertEquals(emptyList<Int>(), movies(upload(local, account)))
        val (applied, ahead) = download(account, local)
        assertEquals(emptyList<Int>(), movies(applied))
        assertTrue(ahead)
    }

    @Test
    fun `the account decides over items without a stamp when applying`() {
        val (applied, ahead) = download(document(movies = listOf(1)), document(movies = listOf(1, 2)))
        assertEquals(listOf(1), movies(applied))
        assertFalse(ahead)
    }

    @Test
    fun `an account without the list leaves the device's own`() {
        assertEquals(listOf(1, 2), movies(download(document(), document(movies = listOf(1, 2))).first))
        val repos = download(document(repos = emptyList()), document(repos = listOf("r1"))).first.getJSONArray("pluginRepositories")
        assertEquals(listOf("r1"), ids(repos))
    }

    @Test
    fun `a stamp the account already carried out is not news`() {
        val stamps = mapOf("p1" to mapOf("wm:7" to now - 5))
        val (_, ahead) = download(document(movies = listOf(7)), document(movies = listOf(7), stamps = stamps))
        assertFalse(ahead)
    }

    @Test
    fun `likes of two devices are both kept, newest first, and the newest playlist edit wins`() {
        val account = document(
            likes = listOf("b", "old"), playlists = mapOf("l1" to listOf("x")),
            stamps = mapOf("p1" to mapOf("mt:b" to now - 20, "mp:l1" to now - 1)),
        )
        val local = document(
            likes = listOf("a", "old"), playlists = mapOf("l1" to emptyList(), "l2" to emptyList()),
            stamps = mapOf("p1" to mapOf("mt:a" to now - 10, "mp:l1" to now - 9, "mp:l2" to now - 8)),
        )
        val merged = collections(upload(local, account))
        assertEquals(listOf("a", "b", "old"), ids(merged.getJSONArray("favoriteTracks")))
        assertEquals(listOf("l1", "l2"), ids(merged.getJSONArray("playlists")))
        assertEquals(1, merged.getJSONArray("playlists").getJSONObject(0).getJSONArray("tracks").length())
    }

    @Test
    fun `only what changed since the last look gets a stamp`() {
        val state = LocalState()
        val first = document(movies = listOf(1), likes = listOf("a"), repos = listOf("r1"))
        assertTrue(ItemChangeMerge.stampLocalChanges(first, state, now))
        assertEquals(0, first.getJSONObject(ItemChangeMerge.FIELD).getJSONObject("p1").length())

        val second = document(movies = listOf(2), likes = listOf("b", "a"), teams = listOf(" Ajax "), repos = emptyList())
        assertTrue(ItemChangeMerge.stampLocalChanges(second, state, now))
        val changes = second.getJSONObject(ItemChangeMerge.FIELD)
        assertEquals(setOf("wm:1", "wm:2", "mt:b", "sf:team:ajax"), changes.getJSONObject("p1").keys().asSequence().toSet())
        assertEquals(-now, changes.getJSONObject("p1").getLong("wm:1"))
        assertEquals(now, changes.getJSONObject("p1").getLong("wm:2"))
        assertEquals(-now, changes.getJSONObject(ItemChangeMerge.ACCOUNT).getLong("pr:r1"))

        val same = document(movies = listOf(2), likes = listOf("b", "a"), teams = listOf(" Ajax "), repos = emptyList())
        assertFalse(ItemChangeMerge.stampLocalChanges(same, state, now + 5))
    }

    @Test
    fun `a list that is gone from the device is not a removal, and an import is not stamped`() {
        val state = LocalState()
        ItemChangeMerge.stampLocalChanges(document(movies = listOf(1, 2)), state, now)
        val lost = document()
        ItemChangeMerge.stampLocalChanges(lost, state, now)
        assertEquals(0, lost.getJSONObject(ItemChangeMerge.FIELD).getJSONObject("p1").length())
        val imported = document(movies = (1..500).toList())
        ItemChangeMerge.stampLocalChanges(imported, state, now)
        assertEquals(0, imported.getJSONObject(ItemChangeMerge.FIELD).getJSONObject("p1").length())
    }

    @Test
    fun `an applied document is not seen as the user's own change`() {
        val applied = document(movies = listOf(5), likes = listOf("a"), playlists = mapOf("l1" to listOf("x")), stamps = mapOf("p1" to mapOf("wm:5" to now)))
        val state = ItemChangeMerge.stateFromApplied(applied)
        val next = document(movies = listOf(5), likes = listOf("a"), playlists = mapOf("l1" to listOf("x")))
        assertFalse(ItemChangeMerge.stampLocalChanges(next, state, now + 1))
        assertEquals(now, next.getJSONObject(ItemChangeMerge.FIELD).getJSONObject("p1").getLong("wm:5"))
    }

    @Test
    fun `what the user did while a document was applied is kept`() {
        assertEquals(listOf(1, 4, 3), ItemChangeMerge.withLocalEdits(listOf(1, 2), listOf(1, 3), listOf(1, 2, 4)))
        fun music(vararg ids: String) = collections(document(likes = ids.toList())).toString()
        val merged = JSONObject(ItemChangeMerge.settingWithLocalEdits("musicCollectionsJson", music("a", "b"), music("new", "a"), music("other", "a", "b"))!!)
        assertEquals(listOf("new", "other", "a"), ids(merged.getJSONArray("favoriteTracks")))
        assertNull(ItemChangeMerge.settingWithLocalEdits("accentColor", "Red", "Blue", "Green"))
    }

    @Test
    fun `a wrong device clock follows the server's`() {
        try {
            AccountClock.observe(serverMs = 5_000_000, localMs = 1_000_000)
            assertTrue(AccountClock.now() - System.currentTimeMillis() in 3_990_000..4_010_000)
            AccountClock.observe(serverMs = 1_030_000, localMs = 1_000_000)
            assertTrue(AccountClock.now() - System.currentTimeMillis() in -1_000..1_000)
        } finally {
            AccountClock.observe(serverMs = 1_000_000, localMs = 1_000_000)
        }
    }

    @Test
    fun `stamps of two devices combine to the newest, a removal wins a tie`() {
        val day = 86_400_000L
        assertEquals(
            mapOf("a" to -(now - 5), "b" to now - 3),
            ItemChangeMerge.mergeStamps(mapOf("a" to now - 5, "b" to now - 3, "old" to now - 200 * day), mapOf("a" to -(now - 5), "b" to -(now - 9)), now),
        )
    }

    @Test fun `the order of the fields does not make another value`() {
        assertTrue(sameJson(JSONObject("""{"a":1,"b":[{"x":1,"y":2}]}"""), JSONObject("""{"b":[{"y":2,"x":1}],"a":1}""")))
        assertFalse(sameJson(JSONObject("""{"b":[1,2]}"""), JSONObject("""{"b":[2,1]}""")))
        assertFalse(sameJson(null, JSONObject()))
        assertTrue(sameJsonText("""{"a":1,"b":2}""", """{"b":2,"a":1}"""))
        assertFalse(sameJsonText("""{"a":1}""", """{"a":2}"""))
        assertFalse(sameJsonText("[1", "[2"))
    }
}
