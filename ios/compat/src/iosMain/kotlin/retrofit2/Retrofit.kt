@file:Suppress("UNCHECKED_CAST", "unused")
package retrofit2

import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

private val services = ConcurrentHashMap<KClass<*>, (Retrofit) -> Any>()
/** tools/prepare.py writes what Retrofit makes with reflection on Android. */
fun registerService(k: KClass<*>, make: (Retrofit) -> Any) { services[k] = make }

class Retrofit internal constructor(val base: HttpUrl, val calls: okhttp3.Call.Factory, internal val gson: com.google.gson.Gson) {
    fun baseUrl() = base
    fun <T : Any> create(c: Class<T>): T = (services[c.kclass] ?: throw IllegalStateException("No Retrofit service for ${c.name}"))(this) as T
    class Builder { private var b: HttpUrl? = null; private var f: okhttp3.Call.Factory? = null; private var g = com.google.gson.Gson(); fun baseUrl(s: String) = apply { b = s.toHttpUrl().also { require(it.pathSegments.last().isEmpty()) { "baseUrl must end in /: $s" } } }; fun baseUrl(u: HttpUrl) = apply { b = u }; fun client(c: okhttp3.OkHttpClient) = apply { f = c }; fun callFactory(c: okhttp3.Call.Factory) = apply { f = c }; fun addConverterFactory(x: Any) = apply { (x as? retrofit2.converter.gson.GsonConverterFactory)?.let { g = it.gson } }; fun build() = Retrofit(b!!, f ?: okhttp3.OkHttpClient(), g) }
}
inline fun <reified T : Any> Retrofit.create(): T = create(T::class.java)
class Response<T> private constructor(private val r: okhttp3.Response, private val b: T?, private val e: okhttp3.ResponseBody?) {
    fun raw() = r; fun code() = r.code; fun message() = r.message; fun headers() = r.headers; val isSuccessful get() = r.isSuccessful; fun body(): T? = b; fun errorBody() = e
    override fun toString() = r.toString()
    companion object {
        private fun fake(c: Int) = okhttp3.Response.Builder().request(okhttp3.Request.Builder().url("http://localhost/").build()).protocol(okhttp3.Protocol.HTTP_1_1).code(c).message(if (c in 200..299) "OK" else "Response.error()")
        fun <T> success(b: T?): Response<T> = Response(fake(200).build(), b, null); fun <T> success(b: T?, r: okhttp3.Response): Response<T> = Response(r, b, null)
        fun <T> error(c: Int, e: okhttp3.ResponseBody): Response<T> = Response(fake(c).body(e).build(), null, e); fun <T> error(e: okhttp3.ResponseBody, r: okhttp3.Response): Response<T> = Response(r, null, e)
    }
}
open class HttpException(private val r: Response<*>) : RuntimeException("HTTP ${r.code()} ${r.message()}") { fun code() = r.code(); fun message() = r.message(); fun response(): Response<*>? = r }
interface Callback<T> { fun onResponse(call: Call<T>, response: Response<T>); fun onFailure(call: Call<T>, t: Throwable) }
interface Call<T> { fun execute(): Response<T>; fun enqueue(c: Callback<T>); fun cancel(); val isCanceled: Boolean; fun request(): okhttp3.Request; fun clone(): Call<T> }
