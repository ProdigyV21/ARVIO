@file:Suppress("unused", "UNUSED_PARAMETER")
package io.github.jan.supabase.postgrest

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.json
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer

class Postgrest internal constructor(private val c: SupabaseClient) { companion object Plugin; fun from(table: String) = Table(c, table); operator fun get(table: String) = from(table) }
val SupabaseClient.postgrest: Postgrest get() = postgrestOf
class Filter internal constructor() { internal val q = ArrayList<String>(); private fun add(k: String, op: String, v: Any?) { q.add(java.net.URLEncoder.encode(k, "UTF-8") + "=" + op + "." + java.net.URLEncoder.encode(v.toString(), "UTF-8")) }; fun eq(k: String, v: Any) = add(k, "eq", v); fun neq(k: String, v: Any) = add(k, "neq", v); fun gt(k: String, v: Any) = add(k, "gt", v); fun gte(k: String, v: Any) = add(k, "gte", v); fun lt(k: String, v: Any) = add(k, "lt", v); fun lte(k: String, v: Any) = add(k, "lte", v) }
class Ask internal constructor() { internal val f = Filter(); fun filter(b: Filter.() -> Unit) { f.b() }; private var n = ""; fun limit(count: Long) { f.q.add("limit=$count") }; fun single() {} }
class Answer(val data: String) { inline fun <reified T : Any> decodeList(): List<T> = json.decodeFromString(json.serializersModule.serializer<List<T>>(), data); inline fun <reified T : Any> decodeSingleOrNull(): T? = decodeList<T>().firstOrNull(); inline fun <reified T : Any> decodeSingle(): T = decodeList<T>().first() }
class Table internal constructor(private val c: SupabaseClient, private val t: String) {
    private fun path(f: Filter, first: String? = null) = "/rest/v1/$t" + (listOfNotNull(first) + f.q).let { if (it.isEmpty()) "" else "?" + it.joinToString("&") }
    suspend fun select(columns: Columns = Columns.ALL, request: Ask.() -> Unit = {}): Answer { val a = Ask().apply(request); return Answer(c.call("GET", path(a.f, "select=" + java.net.URLEncoder.encode(columns.value, "UTF-8")), null, token())) }
    private fun token() = c.authOf.currentAccessTokenOrNull()
    @PublishedApi internal suspend fun write(method: String, v: JsonElement, request: Ask.() -> Unit, prefer: String): Answer { val a = Ask().apply(request); return Answer(c.call(method, path(a.f), v.toString(), token(), mapOf("Prefer" to prefer))) }
    suspend inline fun <reified T : Any> insert(value: T, noinline request: Ask.() -> Unit = {}) = write("POST", json.encodeToJsonElement(json.serializersModule.serializer<T>(), value).let { it as? JsonArray ?: JsonArray(listOf(it)) }, request, "return=minimal")
    suspend inline fun <reified T : Any> upsert(value: T, noinline request: Ask.() -> Unit = {}) = write("POST", json.encodeToJsonElement(json.serializersModule.serializer<T>(), value).let { it as? JsonArray ?: JsonArray(listOf(it)) }, request, "resolution=merge-duplicates,return=minimal")
    suspend inline fun <reified T : Any> update(value: T, noinline request: Ask.() -> Unit = {}) = write("PATCH", json.encodeToJsonElement(json.serializersModule.serializer<T>(), value), request, "return=minimal")
    suspend fun delete(request: Ask.() -> Unit = {}): Answer { val a = Ask().apply(request); return Answer(c.call("DELETE", path(a.f), null, token())) }
}
