@file:Suppress("unused", "UNUSED_PARAMETER")
package com.squareup.moshi
import com.google.gson.Gson
import java.lang.reflect.Type
@Target(AnnotationTarget.CLASS) annotation class JsonClass(val generateAdapter: Boolean, val generator: String = "")
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FIELD) annotation class Json(val name: String = "", val ignore: Boolean = false)
class JsonDataException(m: String? = null) : RuntimeException(m)
object Types { fun newParameterizedType(raw: Type, vararg a: Type): Type = com.google.gson.reflect.TypeToken.getParameterized(raw, *a).type }
/** Reads and writes with the same generated models as Gson. */
class JsonAdapter<T> internal constructor(private val t: Type) { fun fromJson(s: String): T? = try { gson.fromJson<T>(s, t) } catch (e: com.google.gson.JsonSyntaxException) { throw JsonDataException(e.message) }; fun toJson(v: T?): String = gson.toJson(v, t); fun lenient() = this; fun nullSafe() = this; fun indent(s: String) = this; private companion object { val gson = Gson() } }
class Moshi { fun <T> adapter(t: Type): JsonAdapter<T> = JsonAdapter(t); fun <T : Any> adapter(c: Class<T>): JsonAdapter<T> = JsonAdapter(c); class Builder { fun add(x: Any) = this; fun addLast(x: Any) = this; fun build() = Moshi() } }
