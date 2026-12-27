package com.arflix.tv.ui.screens.settings

import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.HomeServerRequestException
import com.arflix.tv.data.repository.HomeServerSignInException
import com.arflix.tv.data.repository.HomeServerSignInProblem
import com.arflix.tv.data.repository.PlexPinAuthSession
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerSetupTest {
    private val asked = mutableListOf<ServerDraft>()
    private val codesAsked = mutableListOf<String>()
    private val renamed = mutableListOf<String>()
    private var closed = 0
    private val server = HomeServerConnection(connectionId = "a", serverUrl = "http://nas:8096", serverName = "Nas", serverKind = HomeServerKind.JELLYFIN, userName = "demo")
    private var answer: Result<HomeServerConnection>? = Result.success(server)
    private var code: Result<PlexPinAuthSession>? = null

    private fun setup(start: ServerDraft? = null) = ServerSetup(start, CoroutineScope(Dispatchers.Unconfined), object : ServerSignIn {
        override suspend fun connect(draft: ServerDraft) = answer.also { asked += draft } ?: awaitCancellation()
        override suspend fun startCode(address: String) = code.also { codesAsked += address } ?: awaitCancellation()
        override suspend fun useCode(session: PlexPinAuthSession, address: String): Result<HomeServerConnection?> = awaitCancellation()
        override fun rename(connection: HomeServerConnection, name: String) { renamed += name }
    }, close = { closed++ })

    private fun ServerSetup.fill(brand: ServerBrand = ServerBrand.JELLYFIN) {
        choose(brand)
        type(ServerPart.ADDRESS, "nas:8096")
        type(ServerPart.USER, "demo")
        type(ServerPart.PASSWORD, "secret")
    }

    private fun refused(problem: HomeServerSignInProblem) = Result.failure<HomeServerConnection>(HomeServerSignInException(problem, "x"))

    @Test fun `a login that works shows the server under its own name`() {
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(ServerView.FOUND, setup.view)
        assertEquals("Nas", setup.name)
        setup.finish()
        assertEquals(emptyList<String>(), renamed)
        assertEquals(1, closed)
    }

    @Test fun `another name is saved once when the form closes`() {
        val setup = setup()
        setup.fill()
        setup.check()
        setup.openName()
        setup.name = " Upstairs "
        setup.back()
        setup.back()
        assertEquals(listOf("Upstairs"), renamed)
        assertEquals(1, closed)
    }

    @Test fun `what was typed stays after a refused login`() {
        answer = Result.failure(HomeServerRequestException(401, "x"))
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(ServerView.FIELDS, setup.view)
        assertEquals(ServerProblem.SignIn(HomeServerSignInProblem.LOGIN_REFUSED), setup.problem)
        assertEquals("secret", setup.draft.password)
    }

    @Test fun `nothing is asked while the address or name is missing, a password may be empty`() {
        val setup = setup()
        setup.choose(ServerBrand.EMBY)
        setup.check()
        assertEquals(listOf(ServerPart.ADDRESS, ServerPart.USER), setup.missing)
        assertEquals(0, asked.size)
        setup.type(ServerPart.ADDRESS, "nas")
        setup.type(ServerPart.USER, "demo")
        setup.check()
        assertEquals(ServerView.FOUND, setup.view)
    }

    @Test fun `a server that asks for a profile gets the fields for it, and both end up in the login`() {
        answer = refused(HomeServerSignInProblem.PROFILE)
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(ServerBrand.SILO, setup.draft.brand)
        setup.type(ServerPart.PROFILE, "Kids")
        setup.type(ServerPart.PIN, "1234")
        assertEquals("demo#Kids", setup.draft.loginName)
        assertEquals("secret#1234", setup.draft.loginPassword)
    }

    @Test fun `a Plex server behind a Jellyfin login leads to its code`() {
        answer = refused(HomeServerSignInProblem.IS_PLEX)
        val setup = setup()
        setup.fill()
        setup.check()
        assertEquals(ServerDraft(ServerBrand.PLEX, address = "nas:8096"), setup.draft)
        setup.check()
        assertEquals(ServerView.CODE, setup.view)
        assertEquals(listOf("nas:8096"), codesAsked)
    }

    @Test fun `Plex starts with a code and Back leaves it`() {
        code = Result.success(PlexPinAuthSession(code = "abc"))
        val setup = setup()
        setup.choose(ServerBrand.PLEX)
        assertEquals("abc", setup.code?.code)
        setup.back()
        assertEquals(ServerView.BRAND, setup.view)
    }

    @Test fun `a server without codes says so and a dead one does not`() {
        val setup = setup()
        setup.fill()
        code = Result.failure(HomeServerRequestException(401, "x"))
        setup.signInWithCode()
        assertEquals(ServerProblem.NoCodes, setup.problem)
        code = Result.failure(IOException())
        setup.signInWithCode()
        assertEquals(ServerProblem.SignIn(HomeServerSignInProblem.NO_ANSWER), setup.problem)
    }

    @Test fun `a code for a server at home needs only its address`() {
        val setup = setup()
        setup.choose(ServerBrand.JELLYFIN)
        setup.signInWithCode()
        assertEquals(listOf(ServerPart.ADDRESS), setup.missing)
        assertNull(setup.code)
        assertEquals(0, codesAsked.size)
    }

    @Test fun `a saved server opens on its own fields without the password`() {
        val setup = setup(serverDraftOf(server))
        assertEquals(ServerView.FIELDS, setup.view)
        assertEquals("demo", setup.draft.user)
        assertEquals("", setup.draft.password)
        setup.back()
        assertEquals(1, closed)
    }
}
