package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.HomeServerSignInProblem
import com.arflix.tv.data.repository.PlexPinAuthSession
import com.arflix.tv.data.repository.homeServerSignInProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class ServerBrand(val label: String) { PLEX("Plex"), JELLYFIN("Jellyfin"), EMBY("Emby"), SILO("Silo") }

internal enum class ServerPart { ADDRESS, USER, PASSWORD, PROFILE, PIN }

/** Everything the home server form holds. */
internal data class ServerDraft(
    val brand: ServerBrand = ServerBrand.PLEX,
    /** Plex finds it by itself; there it is only for a server that has to be pointed at. */
    val address: String = "",
    val user: String = "",
    /** For Plex a token, for who cannot sign in with a code. */
    val password: String = "",
    val profile: String = "",
    val pin: String = "",
) {
    val missing: List<ServerPart>
        get() = listOfNotNull(
            ServerPart.ADDRESS.takeIf { address.isBlank() && brand != ServerBrand.PLEX },
            // An account without a password is common on a server at home.
            ServerPart.USER.takeIf { user.isBlank() && brand != ServerBrand.PLEX },
        )

    fun part(part: ServerPart): String = when (part) {
        ServerPart.ADDRESS -> address
        ServerPart.USER -> user
        ServerPart.PASSWORD -> password
        ServerPart.PROFILE -> profile
        ServerPart.PIN -> pin
    }

    fun typed(part: ServerPart, text: String): ServerDraft = when (part) {
        ServerPart.ADDRESS -> copy(address = text)
        ServerPart.USER -> copy(user = text)
        ServerPart.PASSWORD -> copy(password = text)
        ServerPart.PROFILE -> copy(profile = text)
        ServerPart.PIN -> copy(pin = text)
    }

    /** Silo reads the profile and its PIN from the login itself. */
    val loginName: String get() = if (brand == ServerBrand.SILO && profile.isNotBlank()) "${user.trim()}#${profile.trim()}" else user.trim()
    val loginPassword: String get() = if (brand == ServerBrand.SILO && pin.isNotBlank()) "$password#${pin.trim()}" else password
}

internal fun serverParts(brand: ServerBrand): List<ServerPart> = when (brand) {
    ServerBrand.PLEX -> listOf(ServerPart.ADDRESS, ServerPart.PASSWORD)
    ServerBrand.JELLYFIN, ServerBrand.EMBY -> listOf(ServerPart.ADDRESS, ServerPart.USER, ServerPart.PASSWORD)
    ServerBrand.SILO -> ServerPart.entries
}

internal fun serverDraftOf(connection: HomeServerConnection) = ServerDraft(
    brand = when (connection.serverKind) {
        HomeServerKind.PLEX -> ServerBrand.PLEX
        HomeServerKind.JELLYFIN -> if (connection.serverName.contains("silo", ignoreCase = true)) ServerBrand.SILO else ServerBrand.JELLYFIN
        HomeServerKind.EMBY, HomeServerKind.UNKNOWN -> ServerBrand.EMBY
    },
    address = connection.serverUrl,
    user = if (connection.serverKind == HomeServerKind.PLEX) "" else connection.userName,
)

/** Why the last try failed. */
internal sealed interface ServerProblem {
    data class SignIn(val problem: HomeServerSignInProblem) : ServerProblem
    /** The server does not sign in with a code. */
    data object NoCodes : ServerProblem
    data object CodeExpired : ServerProblem
    data class Other(val message: String) : ServerProblem
}

/** What the form asks of the app. */
internal interface ServerSignIn {
    suspend fun connect(draft: ServerDraft): Result<HomeServerConnection>
    suspend fun startCode(address: String): Result<PlexPinAuthSession>
    /** Null while the code is not used yet. */
    suspend fun useCode(session: PlexPinAuthSession, address: String): Result<HomeServerConnection?>
    fun rename(connection: HomeServerConnection, name: String)
}

internal enum class ServerView { BRAND, FIELDS, CODE, CHECKING, FOUND, NAME }

/** Where connecting a home server stands. */
@Stable
internal class ServerSetup(
    start: ServerDraft?,
    private val scope: CoroutineScope,
    private val signIn: ServerSignIn,
    private val close: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val isChange = start != null
    var view by mutableStateOf(if (isChange) ServerView.FIELDS else ServerView.BRAND)
        private set
    var draft by mutableStateOf(start ?: ServerDraft())
        private set
    var problem by mutableStateOf<ServerProblem?>(null)
        private set
    /** What was still empty at the last try. */
    var missing by mutableStateOf(emptyList<ServerPart>())
        private set
    /** The code to sign in with, null while it is asked for. */
    var code by mutableStateOf<PlexPinAuthSession?>(null)
        private set
    var connected by mutableStateOf<HomeServerConnection?>(null)
        private set
    var name by mutableStateOf("")
    private var job: Job? = null

    init {
        if (start?.brand == ServerBrand.PLEX) signInWithCode()
    }

    fun choose(brand: ServerBrand) {
        if (brand != draft.brand) draft = ServerDraft(brand)
        problem = null
        missing = emptyList()
        if (brand == ServerBrand.PLEX) signInWithCode() else view = ServerView.FIELDS
    }

    fun type(part: ServerPart, text: String) {
        draft = draft.typed(part, text)
        missing = emptyList()
    }

    /** The fields, from the code page. */
    fun openFields() {
        job?.cancel()
        problem = null
        view = ServerView.FIELDS
    }

    fun signInWithCode() {
        if (draft.brand != ServerBrand.PLEX && draft.address.isBlank()) {
            missing = listOf(ServerPart.ADDRESS)
            problem = null
            view = ServerView.FIELDS
            return
        }
        job?.cancel()
        problem = null
        code = null
        view = ServerView.CODE
        val address = draft.address.trim()
        job = scope.launch {
            val session = signIn.startCode(address).getOrElse { error ->
                val known = homeServerSignInProblem(error)
                // A server that has this switched off refuses the question.
                val refused = known != null && known != HomeServerSignInProblem.NO_ANSWER
                return@launch fail(if (refused && draft.brand != ServerBrand.PLEX) ServerProblem.NoCodes else problemOf(error))
            }
            code = session
            waitForCode(session, address)
        }
    }

    private suspend fun waitForCode(session: PlexPinAuthSession, address: String) {
        val deadline = now() + session.expiresIn.coerceIn(60, 900) * 1000L
        var failures = 0
        while (now() < deadline) {
            delay(session.interval.coerceIn(2, 15) * 1000L)
            val result = signIn.useCode(session, address)
            result.exceptionOrNull()?.let { error ->
                failures++
                // One missed answer says nothing yet, an account without a server does.
                val final = homeServerSignInProblem(error) == HomeServerSignInProblem.NOTHING_SHARED
                if (final || failures >= CODE_FAILURES) return fail(problemOf(error))
            }
            result.getOrNull()?.let { return found(it) }
        }
        fail(ServerProblem.CodeExpired)
    }

    fun check() {
        if (draft.missing.isNotEmpty()) {
            missing = draft.missing
            problem = null
            return
        }
        // Without a token Plex has only the code.
        if (draft.brand == ServerBrand.PLEX && draft.password.isBlank()) return signInWithCode()
        view = ServerView.CHECKING
        val checked = draft
        job = scope.launch {
            signIn.connect(checked).fold(::found) { fail(problemOf(it)) }
        }
    }

    private fun problemOf(error: Throwable): ServerProblem =
        homeServerSignInProblem(error)?.let(ServerProblem::SignIn) ?: ServerProblem.Other(error.message.orEmpty())

    private fun found(connection: HomeServerConnection) {
        connected = connection
        name = connection.displayName.ifBlank { connection.serverName }
        problem = null
        view = ServerView.FOUND
    }

    private fun fail(why: ServerProblem) {
        val signInProblem = (why as? ServerProblem.SignIn)?.problem
        when (signInProblem) {
            // Only Silo asks for these, so its fields have to be there.
            HomeServerSignInProblem.PROFILE, HomeServerSignInProblem.PIN -> draft = draft.copy(brand = ServerBrand.SILO)
            HomeServerSignInProblem.IS_PLEX -> draft = ServerDraft(ServerBrand.PLEX, address = draft.address)
            else -> Unit
        }
        problem = why
        code = null
        view = ServerView.FIELDS
    }

    fun openName() {
        view = ServerView.NAME
    }

    fun finish() {
        val connection = connected
        if (connection != null && name.isNotBlank() && name.trim() != connection.displayName.ifBlank { connection.serverName }) {
            signIn.rename(connection, name.trim())
        }
        close()
    }

    fun back() {
        when (view) {
            ServerView.BRAND -> close()
            ServerView.FIELDS -> if (isChange) close() else view = ServerView.BRAND
            ServerView.CODE -> {
                job?.cancel()
                view = if (draft.brand != ServerBrand.PLEX) ServerView.FIELDS else if (isChange) return close() else ServerView.BRAND
            }
            ServerView.CHECKING -> {
                job?.cancel()
                view = ServerView.FIELDS
            }
            ServerView.FOUND -> finish()
            ServerView.NAME -> view = ServerView.FOUND
        }
    }

    private companion object {
        const val CODE_FAILURES = 3
    }
}
