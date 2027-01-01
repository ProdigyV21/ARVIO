@file:Suppress("unused", "UNUSED_PARAMETER")
package io.github.jan.supabase

import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The few calls of the Supabase library that the app makes, over its own network code. */
class SupabaseClient internal constructor(val supabaseUrl: String, val supabaseKey: String, b: SupabaseClientBuilder) {
    internal val authOf = Auth(this, b.auth); internal val postgrestOf = Postgrest(this)
    internal suspend fun call(method: String, path: String, body: String?, token: String?, extra: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val r = Request.Builder().url(supabaseUrl.trimEnd('/') + path).header("apikey", supabaseKey).header("Authorization", "Bearer ${token ?: supabaseKey}"); for ((k, v) in extra) r.header(k, v)
        r.method(method, if (body != null) body.toRequestBody(JSON_TYPE) else if (method == "GET") null else "".toRequestBody(JSON_TYPE)); http.newCall(r.build()).execute().use { a -> val s = a.body?.string().orEmpty(); if (!a.isSuccessful) throw fault(a.code, s); s } }
    private fun fault(code: Int, s: String): RestException { val o = try { json.parseToJsonElement(s) as? JsonObject } catch (_: Exception) { null }
        fun t(k: String) = try { o?.get(k)?.jsonPrimitive?.contentOrNull } catch (_: IllegalArgumentException) { null }
        return RestException(t("error") ?: t("error_code") ?: t("code") ?: t("msg") ?: t("message") ?: "HTTP $code", t("error_description") ?: t("msg") ?: t("message"), code) }
    companion object { internal val JSON_TYPE = "application/json; charset=utf-8".toMediaType(); internal val http by lazy { OkHttpClient() } }
}
@PublishedApi internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
open class RestException(val error: String, val description: String?, val statusCode: Int) : Exception(if (description != null && description != error) "$error ($description)" else error)
class SupabaseClientBuilder { internal val auth = Auth.Config(); fun install(p: Auth.Plugin, f: Auth.Config.() -> Unit = {}) { auth.f() }; fun install(p: Postgrest.Plugin) {} }
fun createSupabaseClient(supabaseUrl: String, supabaseKey: String, builder: SupabaseClientBuilder.() -> Unit) = SupabaseClient(supabaseUrl, supabaseKey, SupabaseClientBuilder().apply(builder))
