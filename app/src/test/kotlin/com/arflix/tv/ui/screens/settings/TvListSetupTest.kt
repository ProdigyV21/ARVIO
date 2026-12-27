package com.arflix.tv.ui.screens.settings

import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.IptvSourceContents
import com.arflix.tv.data.repository.IptvSourceDraft
import com.arflix.tv.data.repository.IptvSourceTestResult
import com.arflix.tv.data.repository.TvListKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvListSetupTest {
    private val saved = mutableListOf<TvListDraft>()
    private val tested = mutableListOf<IptvSourceDraft>()
    private var closed = 0
    private var answer: IptvSourceTestResult? = IptvSourceTestResult.Works(IptvSourceContents(10))

    private fun setup(start: TvListDraft? = null, used: List<String> = emptyList()) = TvListSetup(
        start, CoroutineScope(Dispatchers.Unconfined), used,
        test = { tested += it; answer ?: awaitCancellation() },
        save = { saved += it },
        close = { closed++ },
    )

    private fun TvListSetup.fill() {
        choose(TvListKind.LOGIN)
        type(TvListPart.ADDRESS, "http://tv.example.com:8080")
        type(TvListPart.USER, "demo")
        type(TvListPart.PASSWORD, "secret")
    }

    @Test
    fun `a working list is saved at once with a name of its own`() {
        val setup = setup(used = listOf("tv.example.com"))
        setup.fill()
        setup.check()
        assertEquals(TvListView.FOUND, setup.view)
        assertEquals("tv.example.com 2", saved.single().name)
        setup.finish()
        assertEquals("nothing changed, so not saved again", 1, saved.size)
        assertEquals(1, closed)
    }

    @Test
    fun `changes on the last page are saved when it closes`() {
        val setup = setup()
        setup.fill()
        setup.check()
        setup.openName()
        setup.change(setup.draft.copy(name = "Family"))
        setup.back()
        setup.back()
        assertEquals(listOf("tv.example.com", "Family"), saved.map { it.name })
        assertEquals(1, closed)
    }

    @Test
    fun `a failed check keeps the fields and saves nothing until asked`() {
        answer = IptvSourceTestResult.LoginRefused
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(TvListView.FIELDS, setup.view)
        assertEquals(IptvSourceTestResult.LoginRefused, setup.problem)
        assertEquals("secret", setup.draft.password)
        assertTrue(saved.isEmpty())
        setup.addAnyway()
        assertEquals(1, saved.size)
        assertEquals(1, closed)
    }

    @Test
    fun `empty fields are named instead of checked`() {
        val setup = setup()
        setup.choose(TvListKind.PORTAL)
        setup.type(TvListPart.ADDRESS, "http://portal.example.com/c/")
        setup.check()
        assertTrue(setup.showsMissing)
        assertEquals(listOf(TvListPart.MAC), setup.draft.missing)
        assertTrue(tested.isEmpty())
    }

    @Test
    fun `back stops a check`() {
        answer = null
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(TvListView.CHECKING, setup.view)
        setup.back()
        assertEquals(TvListView.FIELDS, setup.view)
        assertTrue(saved.isEmpty())
        setup.back()
        setup.back()
        assertEquals(1, closed)
    }

    @Test
    fun `a pasted message fills everything, typing does not`() {
        val message = "http://tv.example.com/get.php?username=demo&password=secret&type=m3u_plus"
        val setup = setup()
        setup.choose(TvListKind.LOGIN)
        setup.type(TvListPart.ADDRESS, message)
        assertEquals(TvListDraft(TvListKind.LOGIN, "http://tv.example.com", "demo", "secret"), setup.draft)
        val typed = message.indices.fold(TvListDraft()) { draft, end -> draft.typed(TvListPart.ADDRESS, message.take(end + 1)) }
        assertEquals(message, typed.address)
        assertEquals("", typed.user)

        val other = setup()
        other.pasteMessage("nothing here")
        assertEquals(TvListView.PASTE, other.view)
        other.message = "Portal: http://portal.example.com/c MAC: 00:1A:79:00:00:01"
        other.readMessage()
        assertEquals(TvListKind.PORTAL, other.draft.kind)
        assertEquals(TvListView.FIELDS, other.view)
        assertFalse(other.messageUnreadable)
    }

    @Test
    fun `a saved list comes back in the form and is saved the same`() {
        val entry = IptvPlaylistEntry(
            id = "list_a", name = "Mine",
            m3uUrl = "http://tv.example.com:8080/get.php?username=demo&password=secret&type=m3u_plus&output=ts",
            epgUrl = "http://tv.example.com:8080/xmltv.php?username=demo&password=secret",
            enabled = false, catchupEnabled = false, importVod = false,
        )
        val draft = tvListDraftOf(entry, IptvConnectionLimit.TWO)
        assertEquals(
            TvListDraft(TvListKind.LOGIN, "http://tv.example.com:8080", "demo", "secret", name = "Mine", films = false, streams = IptvConnectionLimit.TWO),
            draft,
        )
        val back = draft.copy(password = "new").toPlaylist("list_a", entry)
        assertEquals("http://tv.example.com:8080 demo new", back.m3uUrl)
        assertEquals("the guide follows the new password", back.m3uUrl, back.epgUrl)
        assertFalse(back.enabled)
        assertEquals(false, back.catchupEnabled)
        assertNull(back.backupUrls)
    }

    @Test
    fun `a link with another guide stays a link`() {
        val entry = IptvPlaylistEntry(id = "list_a", name = "Mine", m3uUrl = "https://example.com/list.m3u", epgUrl = "https://example.com/guide.xml")
        val draft = tvListDraftOf(entry, IptvConnectionLimit.AUTO)
        assertEquals(TvListKind.LINK, draft.kind)
        assertEquals("https://example.com/guide.xml", draft.guide)
        assertEquals(listOf("https://example.com/guide.xml"), draft.toPlaylist("list_a", entry).epgUrls)
    }

    @Test
    fun `names come from the site`() {
        assertEquals("example.com", tvListName("www.example.com", emptyList()))
        assertEquals("example.com 3", tvListName("example.com", listOf("Example.com", "example.com 2")))
        assertEquals("", tvListName("", emptyList()))
        assertEquals("tv.example.com", TvListDraft(address = "http://user@tv.example.com:80/x?y").host)
    }
}
