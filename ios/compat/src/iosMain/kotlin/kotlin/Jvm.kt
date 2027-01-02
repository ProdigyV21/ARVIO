@file:Suppress("unused", "NOTHING_TO_INLINE", "UNCHECKED_CAST", "INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
// What is always in scope on the JVM (java.lang.*, kotlin.jvm.*), for iOS.
package kotlin

import java.lang.Class as JClass
import kotlin.reflect.KClass

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
@Retention(AnnotationRetention.SOURCE) annotation class JvmStatic
@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.SOURCE) annotation class JvmField
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CONSTRUCTOR)
@Retention(AnnotationRetention.SOURCE) annotation class JvmOverloads
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FILE)
@Retention(AnnotationRetention.SOURCE) annotation class JvmName(val name: String)
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE) annotation class JvmInline
@Target(AnnotationTarget.TYPE)
@Retention(AnnotationRetention.SOURCE) annotation class JvmSuppressWildcards(val suppress: Boolean = true)
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.SOURCE) annotation class Transient

typealias Volatile = kotlin.concurrent.Volatile
typealias Thread = java.lang.Thread
typealias Runnable = java.lang.Runnable
typealias System = java.lang.System
typealias Math = java.lang.Math
typealias Runtime = java.lang.Runtime
typealias ThreadLocal<T> = java.lang.ThreadLocal<T>
typealias Character = java.lang.Character
typealias Integer = java.lang.Integer
typealias Class<T> = java.lang.Class<T>
typealias InterruptedException = java.lang.InterruptedException
typealias SecurityException = java.lang.SecurityException
typealias ClassNotFoundException = java.lang.ClassNotFoundException
typealias UnsatisfiedLinkError = java.lang.UnsatisfiedLinkError
typealias LinkageError = java.lang.LinkageError
typealias NoClassDefFoundError = java.lang.NoClassDefFoundError
typealias NoSuchMethodException = java.lang.NoSuchMethodException
typealias NoSuchFieldException = java.lang.NoSuchFieldException
typealias ReflectiveOperationException = java.lang.ReflectiveOperationException
typealias CloneNotSupportedException = java.lang.CloneNotSupportedException
typealias StackOverflowError = java.lang.StackOverflowError
typealias StackTraceElement = java.lang.StackTraceElement
typealias StringBuffer = java.lang.StringBuffer
typealias Process = java.lang.Process
typealias Object = java.lang.Object

val <T : Any> KClass<T>.java: Class<T> get() = JClass.of(this)
val <T : Any> KClass<T>.javaObjectType: Class<T> get() = JClass.of(this)
val <T : Any> KClass<T>.javaPrimitiveType: Class<T>? get() = JClass.of(this)
val <T : Any> Class<T>.kotlin: KClass<T> get() = kclass as KClass<T>
val <T : Any> T.javaClass: Class<T> get() = JClass.of(this::class as KClass<T>)

/** One lock per object, as the JVM has. */
inline fun <R> synchronized(lock: Any, block: () -> R): R {
    kotlin.contracts.contract { callsInPlace(block, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    java.lang.Monitors.enter(lock)
    try {
        return block()
    } finally {
        java.lang.Monitors.exit(lock)
    }
}

var Throwable.stackTrace: Array<StackTraceElement>
    get() = getStackTrace().map { java.lang.StackTraceElement(it) }.toTypedArray()
    set(v) {}

fun Throwable.printStackTrace(out: java.io.PrintStream) = out.println(stackTraceToString())
fun Throwable.initCause(cause: Throwable?): Throwable = this
val Throwable.localizedMessage: String? get() = message

/** java.util.LinkedHashMap: can be subclassed, and can keep its entries in order of use. */
typealias JLinkedHashMap<K, V> = java.util.LinkedHashMap<K, V>
