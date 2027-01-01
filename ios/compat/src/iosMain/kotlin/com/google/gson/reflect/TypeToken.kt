package com.google.gson.reflect

import arvio.compat.gson.Nullable
import arvio.compat.gson.Parameterized
import java.lang.reflect.Type
import kotlin.reflect.KClass
import kotlin.reflect.KType

open class TypeToken<T> protected constructor(val type: Type) {
    val rawType: Class<*> get() = (type as? Parameterized)?.raw as? Class<*> ?: type as Class<*>
    override fun equals(other: Any?) = other is TypeToken<*> && other.type == type
    override fun hashCode() = type.hashCode()
    override fun toString() = type.toString()
    companion object {
        fun get(t: Type): TypeToken<Any> = TypeToken(t)
        fun getParameterized(raw: Type, vararg args: Type): TypeToken<Any> = TypeToken(Parameterized(raw, args.toList()))
        fun getArray(c: Type): TypeToken<Any> = TypeToken(Parameterized(Array<Any>::class.java, listOf(c)))
    }
}
/** `object : TypeToken<X>() {}.type` of the Android sources; tools/prepare.py writes this instead. */
inline fun <reified T> typeTokenOf(): Type = typeOfK(kotlin.reflect.typeOf<T>())
fun typeOfK(t: KType): Type {
    val k = (t.classifier as? KClass<*>) ?: Any::class
    val raw = k.java
    if (t.arguments.isEmpty()) return raw
    return Parameterized(raw, t.arguments.map { a -> a.type?.let { x -> typeOfK(x).let { if (x.isMarkedNullable) Nullable(it) else it } } ?: Any::class.java })
}
