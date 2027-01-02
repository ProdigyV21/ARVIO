package io.github.jan.supabase.gotrue.providers.builtin
import io.github.jan.supabase.gotrue.providers.OAuthProvider
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
interface SignIn<C> { val grant: String; fun make(): C; fun body(c: C): JsonObject }
object Email : SignIn<Email.Config> { class Config { var email = ""; var password = "" }; override val grant = "password"; override fun make() = Config(); override fun body(c: Config) = buildJsonObject { put("email", c.email); put("password", c.password) } }
object IDToken : SignIn<IDToken.Config> { class Config { var idToken = ""; var provider: OAuthProvider? = null; var nonce: String? = null; var accessToken: String? = null }; override val grant = "id_token"; override fun make() = Config(); override fun body(c: Config) = buildJsonObject { put("id_token", c.idToken); c.provider?.let { put("provider", it.name) }; c.nonce?.let { put("nonce", it) }; c.accessToken?.let { put("access_token", it) } } }
