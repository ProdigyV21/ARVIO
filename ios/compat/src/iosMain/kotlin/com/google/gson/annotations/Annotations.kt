package com.google.gson.annotations
@Retention(AnnotationRetention.SOURCE) annotation class SerializedName(val value: String, val alternate: Array<String> = [])
@Retention(AnnotationRetention.SOURCE) annotation class JsonAdapter(val value: kotlin.reflect.KClass<*>, val nullSafe: Boolean = true)
@Retention(AnnotationRetention.SOURCE) annotation class Expose(val serialize: Boolean = true, val deserialize: Boolean = true)
@Retention(AnnotationRetention.SOURCE) annotation class Since(val value: Double)
