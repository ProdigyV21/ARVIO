@file:Suppress("unused", "UNUSED_PARAMETER")
package io.github.jan.supabase.gotrue

import io.github.jan.supabase.RestException
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.gotrue.providers.builtin.SignIn
import io.github.jan.supabase.gotrue.user.UserInfo
import io.github.jan.supabase.gotrue.user.UserSession
import io.github.jan.supabase.json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

interface SessionManager { suspend fun saveSession(session: UserSession); suspend fun loadSession(): UserSession?; suspend fun deleteSession() }
class MemoryCodeVerifierCache
class Auth internal constructor(private val c: SupabaseClient, private val g: Config) {
    class Config { var sessionManager: SessionManager? = null; var codeVerifierCache: MemoryCodeVerifierCache? = null; var autoLoadFromStorage = true; var autoSaveToStorage = true; var alwaysAutoRefresh = true }
    companion object Plugin
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private var job: Job? = null; @Volatile private var now: UserSession? = null
    init { if (g.autoLoadFromStorage) scope.launch { try { loadFromStorage(g.alwaysAutoRefresh) } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Auth", "load: ${e.message}") } } }
    fun currentSessionOrNull(): UserSession? = now; fun currentUserOrNull(): UserInfo? = now?.user; fun currentAccessTokenOrNull(): String? = now?.accessToken
    suspend fun loadFromStorage(autoRefresh: Boolean = true): Boolean { val s = g.sessionManager?.loadSession() ?: return false; importSession(s, autoRefresh); return true }
    suspend fun importAuthToken(accessToken: String, refreshToken: String = "", retrieveUser: Boolean = false, autoRefresh: Boolean = refreshToken.isNotBlank()) = importSession(UserSession(accessToken, refreshToken, 0L, "", if (retrieveUser) retrieveUser(accessToken) else null), autoRefresh)
    suspend fun retrieveUser(jwt: String): UserInfo = json.decodeFromString(UserInfo.serializer(), c.call("GET", "/auth/v1/user", null, jwt))
    /** A session that is over, or comes without its details, is renewed first; that gives the account with it. */
    suspend fun importSession(session: UserSession, autoRefresh: Boolean = true) { if (!autoRefresh) { if (session.refreshToken.isNotBlank() && session.expiresIn != 0L) save(session); now = session; return }; if (session.expiresAt <= Clock.System.now()) keep(refreshSession(session.refreshToken)) else keep(session) }
    private suspend fun save(s: UserSession) { if (g.autoSaveToStorage) g.sessionManager?.saveSession(s) }
    private suspend fun keep(s: UserSession) { save(s); now = s; job?.cancel(); job = scope.launch { var wait = maxOf(5.seconds, s.expiresAt - Clock.System.now() - 30.seconds); while (true) { delay(wait); if (now !== s) return@launch; try { val n = refreshSession(s.refreshToken); if (now === s) keep(n); return@launch } catch (e: CancellationException) { throw e } catch (e: RestException) { android.util.Log.w("Auth", "refresh: ${e.message}"); return@launch } catch (_: Exception) { wait = 10.seconds } } } }
    suspend fun refreshSession(refreshToken: String): UserSession = json.decodeFromString(UserSession.serializer(), c.call("POST", "/auth/v1/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", refreshToken) }.toString(), null))
    suspend fun <C> signInWith(provider: SignIn<C>, redirectUrl: String? = null, config: C.() -> Unit) { val x = provider.make(); x.config(); keep(json.decodeFromString(UserSession.serializer(), c.call("POST", "/auth/v1/token?grant_type=${provider.grant}", provider.body(x).toString(), null))) }
    suspend fun signOut() { val s = now; if (s != null) try { c.call("POST", "/auth/v1/logout?scope=local", null, s.accessToken) } catch (e: RestException) { if (e.statusCode !in listOf(401, 403, 404)) throw e }; clearSession() }
    suspend fun clearSession() { job?.cancel(); now = null; g.sessionManager?.deleteSession() }
}
val SupabaseClient.auth: Auth get() = authOf
