@file:Suppress("unused", "UNCHECKED_CAST")
package com.google.gson

import arvio.compat.gson.Codecs
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.lang.reflect.Type

abstract class TypeAdapter<T> {
    abstract fun write(writer: JsonWriter, value: T)
    abstract fun read(reader: JsonReader): T
    fun toJson(v: T): String = java.io.StringWriter().also { write(JsonWriter(it), v) }.toString()
    fun fromJson(s: String): T = read(JsonReader(s))
    fun nullSafe(): TypeAdapter<T> = this
    internal fun readSafe(r: JsonReader): Any? = if (r.peek() == JsonToken.NULL) { r.nextNull(); null } else read(r)
    internal fun writeSafe(w: JsonWriter, v: Any?) { if (v == null) w.nullValue() else write(w, v as T) }
}
interface TypeAdapterFactory

class Gson internal constructor(private val nulls: Boolean, private val html: Boolean, private val pretty: Boolean) {
    constructor() : this(false, true, false)
    private fun writer(w: java.io.Writer) = JsonWriter(w).also { it.isHtmlSafe = html; it.serializeNulls = nulls; if (pretty) it.setIndent("  ") }
    fun toJson(o: Any?): String = java.io.StringWriter().also { toJson(o, it) }.toString()
    fun toJson(o: Any?, t: Type): String = toJson(o)
    fun toJson(o: Any?, w: java.io.Writer) { val j = writer(w); j.isLenient = o is JsonElement; Codecs.write(j, o) }
    fun toJson(o: Any?, t: Type, w: java.io.Writer) = toJson(o, w)
    fun toJson(o: Any?, t: Type, w: JsonWriter) { val n = w.serializeNulls; val h = w.isHtmlSafe; w.serializeNulls = nulls; w.isHtmlSafe = html; try { Codecs.write(w, o) } finally { w.serializeNulls = n; w.isHtmlSafe = h } }
    fun toJson(o: JsonElement, w: JsonWriter) = toJson(o as Any, o::class.java, w)
    fun toJsonTree(o: Any?): JsonElement = if (o is JsonElement) o else JsonParser.parseString(toJson(o))
    fun toJsonTree(o: Any?, t: Type): JsonElement = toJsonTree(o)

    private fun read(r: JsonReader, t: Type): Any? {
        val was = r.isLenient; var empty = true; r.isLenient = true
        try { r.peek(); empty = false; return Codecs.of(t).read(r) } catch (e: java.io.EOFException) { if (empty) return null; throw JsonSyntaxException(e) } catch (e: IllegalStateException) { throw JsonSyntaxException(e) } catch (e: NumberFormatException) { throw JsonSyntaxException(e) } catch (e: java.io.IOException) { throw JsonSyntaxException(e) } finally { r.isLenient = was }
    }
    private fun whole(r: JsonReader, t: Type): Any? { val o = read(r, t); try { if (o != null && r.peek() != JsonToken.END_DOCUMENT) throw JsonSyntaxException("JSON document was not fully consumed.") } catch (e: java.io.IOException) { throw JsonSyntaxException(e) }; return o }
    // The results can be null although their type does not say so, as with Java's own Gson.
    fun <T : Any> fromJson(s: String?, c: Class<T>): T = (if (s == null) null else whole(JsonReader(s), c)) as T
    fun <T> fromJson(s: String?, t: Type): T = (if (s == null) null else whole(JsonReader(s), t)) as T
    fun <T : Any> fromJson(r: java.io.Reader, c: Class<T>): T = whole(JsonReader(r), c) as T
    fun <T> fromJson(r: java.io.Reader, t: Type): T = whole(JsonReader(r), t) as T
    fun <T> fromJson(r: JsonReader, t: Type): T = read(r, t) as T
    fun <T : Any> fromJson(e: JsonElement?, c: Class<T>): T = fromTree(e, c) as T
    fun <T> fromJson(e: JsonElement?, t: Type): T = fromTree(e, t) as T
    private fun fromTree(e: JsonElement?, t: Type): Any? = if (e == null || e is JsonNull) null else if (t is Class<*> && t.isInstance(e)) e else read(JsonReader(e.toString()), t)
    fun newBuilder() = GsonBuilder()
    fun <T : Any> getAdapter(c: Class<T>): TypeAdapter<T> = object : TypeAdapter<T>() { override fun read(reader: JsonReader): T = Codecs.of(c).read(reader) as T; override fun write(writer: JsonWriter, value: T) = toJson(value, c, writer) }
}
class GsonBuilder {
    private var n = false; private var h = true; private var p = false
    fun serializeNulls() = apply { n = true }
    fun disableHtmlEscaping() = apply { h = false }
    fun setPrettyPrinting() = apply { p = true }
    fun setLenient() = this
    fun create() = Gson(n, h, p)
}
