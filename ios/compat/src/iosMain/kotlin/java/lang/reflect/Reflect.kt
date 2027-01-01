package java.lang.reflect

interface Type { val typeName: String get() = toString() }
interface ParameterizedType : Type {
    val rawType: Type
    val actualTypeArguments: Array<Type>
    val ownerType: Type? get() = null
}
open class AccessibleObject { open var isAccessible: Boolean = false }
class Method : AccessibleObject() {
    val name: String get() = ""
    val parameterTypes: Array<Class<*>> get() = emptyArray()
    val parameterCount: Int get() = 0
    fun invoke(target: Any?, vararg args: Any?): Any? = throw UnsupportedOperationException("no reflection on iOS")
}
class Field(val name: String = "") : AccessibleObject() {
    val modifiers: Int get() = 0
    val type: Class<*> get() = Any::class.java
    fun get(target: Any?): Any? = throw UnsupportedOperationException("no reflection on iOS")
    fun set(target: Any?, value: Any?) { throw UnsupportedOperationException("no reflection on iOS") }
    fun getInt(target: Any?): Int = throw UnsupportedOperationException("no reflection on iOS")
}
class Constructor<T : Any> : AccessibleObject() {
    fun newInstance(vararg args: Any?): T = throw UnsupportedOperationException("no reflection on iOS")
}
open class InvocationTargetException(val targetException: Throwable? = null) : java.lang.ReflectiveOperationException(null, targetException)
fun interface InvocationHandler { fun invoke(proxy: Any, method: Method, args: Array<Any?>?): Any? }
object Proxy { fun newProxyInstance(loader: Any?, types: Array<Class<*>>, handler: InvocationHandler): Any = throw UnsupportedOperationException("no reflection on iOS") }
object Modifier { fun isStatic(m: Int) = false }
