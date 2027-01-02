@file:Suppress("unused")
package com.google.gson

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

open class JsonParseException(m: String? = null, c: Throwable? = null) : RuntimeException(m, c) { constructor(c: Throwable) : this(c.toString(), c) }
open class JsonSyntaxException(m: String? = null, c: Throwable? = null) : JsonParseException(m, c) { constructor(c: Throwable) : this(c.toString(), c) }
open class JsonIOException(m: String? = null, c: Throwable? = null) : JsonParseException(m, c) { constructor(c: Throwable) : this(c.toString(), c) }

sealed class JsonElement {
    abstract fun deepCopy(): JsonElement
    val isJsonArray get() = this is JsonArray
    val isJsonObject get() = this is JsonObject
    val isJsonPrimitive get() = this is JsonPrimitive
    val isJsonNull get() = this is JsonNull
    val asJsonObject: JsonObject get() = this as? JsonObject ?: throw IllegalStateException("Not a JSON Object: $this")
    val asJsonArray: JsonArray get() = this as? JsonArray ?: throw IllegalStateException("Not a JSON Array: $this")
    val asJsonPrimitive: JsonPrimitive get() = this as? JsonPrimitive ?: throw IllegalStateException("Not a JSON Primitive: $this")
    private fun no(): Nothing = throw UnsupportedOperationException(this::class.simpleName)
    open val asBoolean: Boolean get() = no()
    open val asNumber: Number get() = no()
    open val asString: String get() = no()
    open val asDouble: Double get() = no()
    open val asFloat: Float get() = no()
    open val asLong: Long get() = no()
    open val asInt: Int get() = no()
    override fun toString(): String = java.io.StringWriter().also { w -> val j = JsonWriter(w); j.isLenient = true; write(j, this) }.toString()
    internal companion object {
        fun write(w: JsonWriter, e: JsonElement?) { when (e) { null, is JsonNull -> w.nullValue(); is JsonPrimitive -> when (val v = e.v) { is Boolean -> w.value(v); is Number -> w.value(v); else -> w.value(v.toString()) }; is JsonArray -> { w.beginArray(); for (x in e) write(w, x); w.endArray() }; is JsonObject -> { w.beginObject(); for ((k, v) in e.entrySet()) { w.name(k); write(w, v) }; w.endObject() } } }
        fun read(r: JsonReader): JsonElement = when (r.peek()) {
            JsonToken.STRING -> JsonPrimitive(r.nextString()); JsonToken.NUMBER -> JsonPrimitive(LazilyParsedNumber(r.nextString())); JsonToken.BOOLEAN -> JsonPrimitive(r.nextBoolean()); JsonToken.NULL -> { r.nextNull(); JsonNull.INSTANCE }
            JsonToken.BEGIN_ARRAY -> JsonArray().also { a -> r.beginArray(); while (r.hasNext()) a.add(read(r)); r.endArray() }
            JsonToken.BEGIN_OBJECT -> JsonObject().also { o -> r.beginObject(); while (r.hasNext()) { val k = r.nextName(); o.add(k, read(r)) }; r.endObject() }
            else -> throw IllegalArgumentException()
        }
    }
}
class JsonNull private constructor() : JsonElement() { override fun deepCopy() = this; override fun equals(other: Any?) = other is JsonNull; override fun hashCode() = 7; companion object { val INSTANCE = JsonNull() } }
internal class LazilyParsedNumber(private val s: String) : Number() {
    override fun toInt() = s.toIntOrNull() ?: s.toLongOrNull()?.toInt() ?: s.toDouble().toLong().toInt()
    override fun toLong() = s.toLongOrNull() ?: s.toDouble().toLong()
    override fun toDouble() = s.toDouble(); override fun toFloat() = s.toFloat(); override fun toShort() = toInt().toShort(); override fun toByte() = toInt().toByte()
    override fun toString() = s
    override fun equals(other: Any?) = other is LazilyParsedNumber && other.s == s
    override fun hashCode() = s.hashCode()
}
class JsonPrimitive private constructor(internal val v: Any, u: Unit) : JsonElement() {
    constructor(s: String) : this(s as Any, Unit); constructor(b: Boolean) : this(b as Any, Unit); constructor(n: Number) : this(n as Any, Unit); constructor(c: Char) : this(c.toString() as Any, Unit)
    override fun deepCopy() = this
    val isBoolean get() = v is Boolean
    val isNumber get() = v is Number
    val isString get() = v is String
    override val asBoolean: Boolean get() = v as? Boolean ?: asString.equals("true", true)
    override val asNumber: Number get() = v as? Number ?: if (v is String) LazilyParsedNumber(v) else throw UnsupportedOperationException("Primitive is neither a number nor a string")
    override val asString: String get() = v.toString()
    override val asDouble: Double get() = (v as? Number)?.toDouble() ?: asString.toDouble()
    override val asFloat: Float get() = (v as? Number)?.toFloat() ?: asString.toFloat()
    override val asLong: Long get() = (v as? Number)?.toLong() ?: asString.toLong()
    override val asInt: Int get() = (v as? Number)?.toInt() ?: asString.toInt()
    private fun whole() = v is Long || v is Int || v is Short || v is Byte
    override fun equals(other: Any?): Boolean { if (other !is JsonPrimitive) return false; if (whole() && other.whole()) return asLong == other.asLong; if (v is Number && other.v is Number) { val a = v.toDouble(); val b = other.v.toDouble(); return a == b || (a.isNaN() && b.isNaN()) }; return v == other.v }
    override fun hashCode() = if (v is Number) v.toDouble().let { if (it == it.toLong().toDouble()) it.toLong().hashCode() else it.hashCode() } else v.hashCode()
}
class JsonArray(n: Int = 10) : JsonElement(), Iterable<JsonElement> {
    private val l = ArrayList<JsonElement>(n)
    override fun deepCopy() = JsonArray(maxOf(l.size, 1)).also { a -> l.forEach { a.l.add(it.deepCopy()) } }
    fun add(e: JsonElement?) { l.add(e ?: JsonNull.INSTANCE) }
    fun add(s: String?) { l.add(s?.let { JsonPrimitive(it) } ?: JsonNull.INSTANCE) }
    fun add(n: Number?) { l.add(n?.let { JsonPrimitive(it) } ?: JsonNull.INSTANCE) }
    fun add(b: Boolean?) { l.add(b?.let { JsonPrimitive(it) } ?: JsonNull.INSTANCE) }
    fun addAll(a: JsonArray) { l.addAll(a.l) }
    operator fun set(i: Int, e: JsonElement): JsonElement = l.set(i, e)
    fun remove(e: JsonElement) = l.remove(e)
    fun remove(i: Int) = l.removeAt(i)
    operator fun contains(e: JsonElement) = l.contains(e)
    fun size() = l.size
    fun isEmpty() = l.isEmpty()
    operator fun get(i: Int): JsonElement = l[i]
    fun asList(): MutableList<JsonElement> = l
    override fun iterator(): MutableIterator<JsonElement> = l.iterator()
    private fun one() = if (l.size == 1) l[0] else throw IllegalStateException("Array must have size 1, but has size ${l.size}")
    override val asString get() = one().asString; override val asInt get() = one().asInt; override val asLong get() = one().asLong; override val asDouble get() = one().asDouble; override val asFloat get() = one().asFloat; override val asBoolean get() = one().asBoolean; override val asNumber get() = one().asNumber
    override fun equals(other: Any?) = other is JsonArray && other.l == l
    override fun hashCode() = l.hashCode()
}
class JsonObject : JsonElement() {
    private val m = LinkedHashMap<String, JsonElement>()
    override fun deepCopy() = JsonObject().also { o -> for ((k, v) in m) o.m[k] = v.deepCopy() }
    fun add(k: String, v: JsonElement?) { m[k] = v ?: JsonNull.INSTANCE }
    fun addProperty(k: String, v: String?) = add(k, v?.let { JsonPrimitive(it) })
    fun addProperty(k: String, v: Number?) = add(k, v?.let { JsonPrimitive(it) })
    fun addProperty(k: String, v: Boolean?) = add(k, v?.let { JsonPrimitive(it) })
    fun remove(k: String): JsonElement? = m.remove(k)
    fun entrySet(): MutableSet<MutableMap.MutableEntry<String, JsonElement>> = m.entries
    fun keySet(): MutableSet<String> = m.keys
    fun asMap(): MutableMap<String, JsonElement> = m
    fun size() = m.size
    fun isEmpty() = m.isEmpty()
    fun has(k: String) = k in m
    operator fun get(k: String): JsonElement = arvio.compat.plat(m[k])
    fun getAsJsonArray(k: String): JsonArray = arvio.compat.plat(m[k]?.let { it as? JsonArray ?: throw ClassCastException("${it::class.simpleName} cannot be cast to JsonArray") })
    fun getAsJsonObject(k: String): JsonObject = arvio.compat.plat(m[k]?.let { it as? JsonObject ?: throw ClassCastException("${it::class.simpleName} cannot be cast to JsonObject") })
    fun getAsJsonPrimitive(k: String): JsonPrimitive = arvio.compat.plat(m[k]?.let { it as? JsonPrimitive ?: throw ClassCastException("${it::class.simpleName} cannot be cast to JsonPrimitive") })
    override fun equals(other: Any?) = other is JsonObject && other.m == m
    override fun hashCode() = m.hashCode()
}
class JsonParser {
    fun parse(s: String) = parseString(s)
    companion object {
        fun parseString(s: String?): JsonElement = whole(JsonReader(s!!))
        fun parseReader(r: java.io.Reader): JsonElement = whole(JsonReader(r))
        fun parseReader(r: JsonReader): JsonElement { val was = r.isLenient; r.isLenient = true; try { return guarded(r) } finally { r.isLenient = was } }
        private fun whole(r: JsonReader): JsonElement { r.isLenient = true; val e = guarded(r); try { if (e !is JsonNull && r.peek() != JsonToken.END_DOCUMENT) throw JsonSyntaxException("Did not consume the entire document.") } catch (x: java.io.IOException) { throw JsonSyntaxException(x) }; return e }
        private fun guarded(r: JsonReader): JsonElement { var empty = true; try { r.peek(); empty = false; return JsonElement.read(r) } catch (e: java.io.EOFException) { if (empty) return JsonNull.INSTANCE; throw JsonSyntaxException(e) } catch (e: java.io.IOException) { throw JsonSyntaxException(e) } catch (e: NumberFormatException) { throw JsonSyntaxException(e) } catch (e: IllegalStateException) { throw JsonSyntaxException(e) } }
    }
}
