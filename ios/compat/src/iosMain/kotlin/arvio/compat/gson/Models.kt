@file:Suppress("UNCHECKED_CAST")
package arvio.compat.gson

import com.google.gson.*
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/* On Android Gson looks inside classes while the app runs. iOS can't, so tools/prepare.py lists every class here. */

class Parameterized(val raw: Type, val args: List<Type>) : ParameterizedType {
    override val rawType get() = raw
    override val actualTypeArguments get() = args.toTypedArray()
    override fun equals(other: Any?) = other is Parameterized && other.raw == raw && other.args == args
    private val h = raw.hashCode() * 31 + args.hashCode()
    override fun hashCode() = h
    override fun toString() = "$raw<${args.joinToString(", ")}>"
}
/** A type argument that may be null: only then do lists keep the nulls of the JSON. */
class Nullable(val t: Type) : Type { override fun equals(other: Any?) = other is Nullable && other.t == t; override fun hashCode() = t.hashCode() + 1; override fun toString() = "$t?" }
class Variable(val i: Int) : Type { override fun equals(other: Any?) = other is Variable && other.i == i; override fun hashCode() = i }

class Args(private val a: Array<Any?>) { operator fun <T> invoke(i: Int): T = a[i] as T }
class JsonField(val names: List<String>, val type: Type, val nullable: Boolean, val skip: Boolean, val adapter: (() -> TypeAdapter<*>)?)

internal class Model(val fields: List<JsonField>, val empty: (() -> Any)?, val make: (Args) -> Any, val get: (Any) -> Array<Any?>)
internal class EnumModel(val entries: List<Enum<*>>, renames: Map<String, String>) { val byName = HashMap<String, Enum<*>>(); val out = HashMap<Enum<*>, String>(); init { for (e in entries) { val n = renames[e.name] ?: e.name; byName[n] = e; out[e] = n } } }

object ModelRegistry {
    fun jt(k: KClass<*>): Type = k.java
    fun jp(k: KClass<*>, vararg a: Type): Type = Parameterized(k.java, a.toList())
    fun jv(i: Int): Type = Variable(i)
    fun jn(t: Type): Type = Nullable(t)
    fun jf(vararg names: String, type: Type, nullable: Boolean = false, skip: Boolean = false, adapter: (() -> TypeAdapter<*>)? = null) = JsonField(names.toList(), type, nullable, skip, adapter)
    internal val models = HashMap<KClass<*>, Model>(2048)
    internal val enums = HashMap<KClass<*>, EnumModel>()
    /** Set by the app, run the first time something is read or written. */
    var fill: (ModelRegistry) -> Unit = {}
    internal val ready by lazy {
        add(Pair::class, listOf(jf("first", type = jv(0)), jf("second", type = jv(1))), null, { a -> Pair<Any?, Any?>(a(0), a(1)) }) { o -> o as Pair<*, *>; arrayOf(o.first, o.second) }
        add(Triple::class, listOf(jf("first", type = jv(0)), jf("second", type = jv(1)), jf("third", type = jv(2))), null, { a -> Triple<Any?, Any?, Any?>(a(0), a(1), a(2)) }) { o -> o as Triple<*, *, *>; arrayOf(o.first, o.second, o.third) }
        add(java.time.LocalDate::class, listOf(jf("year", type = jt(Int::class)), jf("month", type = jt(Int::class)), jf("day", type = jt(Int::class))), null, { a -> java.time.LocalDate.of(a<Int>(0), a<Int>(1), a<Int>(2)) }) { o -> o as java.time.LocalDate; arrayOf(o.year, o.monthValue, o.dayOfMonth) }
        fill(this); true
    }
    fun add(k: KClass<*>, fields: List<JsonField>, empty: (() -> Any)?, make: (Args) -> Any, get: (Any) -> Array<Any?>) { models[k] = Model(fields, empty, make, get) }
    fun enum(k: KClass<*>, entries: List<Enum<*>>, vararg renames: Pair<String, String>) { enums[k] = EnumModel(entries, renames.toMap()) }
    fun fieldNames(k: KClass<*>): List<String> { ready; return models[k]?.fields?.map { it.names[0] }.orEmpty() }
}

internal abstract class Codec { abstract fun read(r: JsonReader): Any?; open val zero: Any? get() = null }
private inline fun codec(z: Any? = null, crossinline f: (JsonReader) -> Any?) = object : Codec() { override val zero get() = z; override fun read(r: JsonReader): Any? { if (r.peek() == JsonToken.NULL) { r.nextNull(); return null }; return f(r) } }

internal object Codecs {
    private val made = ConcurrentHashMap<Type, Codec>()
    val any: Codec = codec { readAny(it) }
    private val string = codec("") { r -> if (r.peek() == JsonToken.BOOLEAN) r.nextBoolean().toString() else r.nextString() }
    private val int = codec(0) { it.nextInt() }
    private val long = codec(0L) { it.nextLong() }
    private val bool = codec(false) { r -> if (r.peek() == JsonToken.STRING) r.nextString().equals("true", true) else r.nextBoolean() }
    private val element = object : Codec() { override fun read(r: JsonReader): Any = JsonElement.read(r) }
    private val simple: Map<KClass<*>, Codec> = mapOf(
        String::class to string, CharSequence::class to string, Int::class to int, Long::class to long, Boolean::class to bool, Double::class to codec(0.0) { it.nextDouble() }, Float::class to codec(0f) { it.nextDouble().toFloat() },
        Short::class to codec(0.toShort()) { it.nextInt().toShort() }, Byte::class to codec(0.toByte()) { it.nextInt().toByte() }, Char::class to codec('\u0000') { it.nextString().firstOrNull() },
        Number::class to codec { LazilyParsedNumber(it.nextString()) }, Any::class to any, JsonElement::class to element, JsonObject::class to element, JsonArray::class to element, JsonPrimitive::class to element,
        java.util.Locale::class to codec { java.util.Locale.forLanguageTag(it.nextString().replace('_', '-')) },
        IntArray::class to codec { r -> val l = ArrayList<Int>(); r.beginArray(); while (r.hasNext()) l.add(r.nextInt()); r.endArray(); l.toIntArray() }, LongArray::class to codec { r -> val l = ArrayList<Long>(); r.beginArray(); while (r.hasNext()) l.add(r.nextLong()); r.endArray(); l.toLongArray() },
        FloatArray::class to codec { r -> val l = ArrayList<Float>(); r.beginArray(); while (r.hasNext()) l.add(r.nextDouble().toFloat()); r.endArray(); l.toFloatArray() },
    )
    private fun readAny(r: JsonReader): Any? = when (r.peek()) {
        JsonToken.BEGIN_ARRAY -> { val l = ArrayList<Any?>(); r.beginArray(); while (r.hasNext()) l.add(readAny(r)); r.endArray(); l }
        JsonToken.BEGIN_OBJECT -> { val m = LinkedHashMap<String, Any?>(); r.beginObject(); while (r.hasNext()) { val k = r.nextName(); m[k] = readAny(r) }; r.endObject(); m }
        JsonToken.STRING -> r.nextString(); JsonToken.NUMBER -> r.nextDouble(); JsonToken.BOOLEAN -> r.nextBoolean(); JsonToken.NULL -> { r.nextNull(); null }
        else -> throw IllegalStateException()
    }
    fun of(t: Type): Codec = made[t] ?: build(t, emptyList()).also { made[t] = it }
    private fun sub(t: Type, vars: List<Type>): Codec = Later { resolve(t, vars).let { x -> of(if (x is Nullable) x.t else x) } }
    private fun resolve(t: Type, v: List<Type>): Type = when (t) { is Variable -> v.getOrNull(t.i) ?: Any::class.java; is Nullable -> resolve(t.t, v).let { if (it is Nullable) it else Nullable(it) }; is Parameterized -> Parameterized(t.raw, t.args.map { resolve(it, v) }); else -> t }
    private class Later(make: () -> Codec) : Codec() { private val c by lazy(LazyThreadSafetyMode.PUBLICATION, make); override val zero get() = c.zero; override fun read(r: JsonReader) = c.read(r) }
    private fun keepsNull(t: Type?) = t == null || t is Nullable || (t as? Class<*>)?.kclass.let { it == Any::class || it == JsonElement::class }
    private fun build(t: Type, v: List<Type>): Codec {
        ModelRegistry.ready
        if (t is Nullable) return of(t.t)
        val raw = ((t as? Parameterized)?.raw ?: t) as? Class<*> ?: return any
        val args = (t as? Parameterized)?.args.orEmpty()
        val k = raw.kclass
        raw.component?.let { c -> val x = sub(c, v); return object : Codec() { override fun read(r: JsonReader): Any? = list(r, x, false)?.toTypedArray() } }
        simple[k]?.let { return it }
        when (k) {
            List::class, MutableList::class, Collection::class, Iterable::class, ArrayList::class -> { val x = sub(args.getOrNull(0) ?: Any::class.java, v); val n = keepsNull(args.getOrNull(0)); return object : Codec() { override val zero get() = ArrayList<Any?>(); override fun read(r: JsonReader) = list(r, x, n) } }
            Set::class, MutableSet::class, LinkedHashSet::class, HashSet::class -> { val x = sub(args.getOrNull(0) ?: Any::class.java, v); val n = keepsNull(args.getOrNull(0)); return object : Codec() { override val zero get() = LinkedHashSet<Any?>(); override fun read(r: JsonReader) = list(r, x, n)?.let { LinkedHashSet(it) } } }
            Array::class -> { val x = sub(args.getOrNull(0) ?: Any::class.java, v); return object : Codec() { override fun read(r: JsonReader) = list(r, x, true)?.toTypedArray() } }
            Map::class, MutableMap::class, HashMap::class, LinkedHashMap::class, ConcurrentHashMap::class -> {
                val kt = args.getOrNull(0) ?: String::class.java; val x = sub(args.getOrNull(1) ?: Any::class.java, v); val n = keepsNull(args.getOrNull(1)); val kc = (kt as? Class<*>)?.kclass
                val key: (String) -> Any? = when (kc) { Int::class -> { s -> s.toIntOrNull() ?: throw JsonSyntaxException("Expected an int but was $s") }; Long::class -> { s -> s.toLong() }; String::class, Any::class, null -> { s -> s }; else -> { s -> ModelRegistry.enums[kc]?.let { it.byName[s] } ?: s } }
                return object : Codec() {
                    private fun fresh(): MutableMap<Any?, Any?> = if (k == ConcurrentHashMap::class) ConcurrentHashMap<Any, Any>() as MutableMap<Any?, Any?> else LinkedHashMap()
                    override val zero get() = fresh()
                    override fun read(r: JsonReader): Any? {
                        if (r.peek() == JsonToken.NULL) { r.nextNull(); return null }
                        val m = fresh()
                        if (r.peek() == JsonToken.BEGIN_ARRAY) { val kx = sub(kt, v); r.beginArray(); while (r.hasNext()) { r.beginArray(); val a = kx.read(r); m[a] = x.read(r); r.endArray() }; r.endArray(); return m }
                        r.beginObject()
                        while (r.hasNext()) { val a = key(r.nextName()); val b = x.read(r); if (b != null || n) { if (m.containsKey(a)) throw JsonSyntaxException("duplicate key: $a"); m[a] = b } }
                        r.endObject(); return m
                    }
                }
            }
        }
        ModelRegistry.enums[k]?.let { e -> return object : Codec() { override val zero get() = e.entries.firstOrNull(); override fun read(r: JsonReader): Any? { if (r.peek() == JsonToken.NULL) { r.nextNull(); return null }; return e.byName[r.nextString()] } } }
        val m = ModelRegistry.models[k] ?: run { platform.Foundation.NSLog("%@", "Gson: no model for ${raw.name}"); throw IllegalArgumentException("Gson on iOS does not know ${raw.name}; see ios/tools/prepare.py") }
        return ModelCodec(raw, m, m.fields.map { f -> f.adapter?.let { a -> a().let { x -> object : Codec() { override fun read(r: JsonReader) = (x as TypeAdapter<Any?>).readSafe(r) } } } ?: sub(f.type, args) })
    }
    private fun list(r: JsonReader, x: Codec, nulls: Boolean): ArrayList<Any?>? {
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return null }
        val l = ArrayList<Any?>(); r.beginArray()
        while (r.hasNext()) { val e = x.read(r); if (e != null || nulls) l.add(e) }
        r.endArray(); return l
    }
    private class ModelCodec(private val c: Class<*>, private val m: Model, private val kids: List<Codec>) : Codec() {
        private val at = HashMap<String, Int>().also { h -> m.fields.forEachIndexed { i, f -> if (!f.skip) f.names.forEach { h[it] = i } } }
        private fun start(): Array<Any?> = m.empty?.let { m.get(it()) } ?: arrayOfNulls(kids.size)
        private fun finish(v: Array<Any?>): Any { for (i in kids.indices) if (v[i] == null && !m.fields[i].nullable) v[i] = kids[i].zero; return m.make(Args(v)) }
        override val zero: Any? get() = m.empty?.invoke() ?: try { finish(start()) } catch (e: Exception) { null }
        override fun read(r: JsonReader): Any? {
            if (r.peek() == JsonToken.NULL) { r.nextNull(); return null }
            val v = start()
            r.beginObject()
            while (r.hasNext()) {
                val i = at[r.nextName()]
                if (i == null) { r.skipValue(); continue }
                val x = kids[i].read(r)
                // null for a value that can't be null: Android would keep the null, here the default stays.
                if (x != null || m.fields[i].nullable) v[i] = x
            }
            r.endObject()
            return finish(v)
        }
    }

    fun write(w: JsonWriter, o: Any?) {
        when (o) {
            null -> w.nullValue(); is String -> w.value(o); is Boolean -> w.value(o); is Int -> w.value(o.toLong()); is Long -> w.value(o); is Double -> w.value(o); is Float -> w.value(o as Number); is Number -> w.value(o)
            is JsonElement -> JsonElement.write(w, o); is Char -> w.value(o.toString()); is CharSequence -> w.value(o.toString())
            is Enum<*> -> w.value(ModelRegistry.run { ready; enums[o::class]?.out?.get(o) } ?: o.name)
            is Map<*, *> -> { w.beginObject(); for ((k, x) in o) { w.name(if (k is Enum<*>) ModelRegistry.run { ready; enums[k::class]?.out?.get(k) } ?: k.name else k.toString()); write(w, x) }; w.endObject() }
            is Iterable<*> -> { w.beginArray(); for (x in o) write(w, x); w.endArray() }
            is Array<*> -> { w.beginArray(); for (x in o) write(w, x); w.endArray() }
            is IntArray -> { w.beginArray(); for (x in o) w.value(x.toLong()); w.endArray() }; is LongArray -> { w.beginArray(); for (x in o) w.value(x); w.endArray() }; is FloatArray -> { w.beginArray(); for (x in o) w.value(x as Number); w.endArray() }; is DoubleArray -> { w.beginArray(); for (x in o) w.value(x); w.endArray() }
            is java.util.Locale, is java.util.UUID, is java.net.URI, is java.net.URL -> w.value(o.toString())
            else -> {
                ModelRegistry.ready
                val m = ModelRegistry.models[o::class] ?: run { platform.Foundation.NSLog("%@", "Gson: no model for ${o::class.qualifiedName}"); throw IllegalArgumentException("Gson on iOS does not know ${o::class.qualifiedName}; see ios/tools/prepare.py") }
                val v = m.get(o)
                w.beginObject()
                for (i in v.indices) { val f = m.fields[i]; if (f.skip) continue; w.name(f.names[0]); val a = f.adapter; if (a != null) (a() as TypeAdapter<Any?>).writeSafe(w, v[i]) else write(w, v[i]) }
                w.endObject()
            }
        }
    }
}
