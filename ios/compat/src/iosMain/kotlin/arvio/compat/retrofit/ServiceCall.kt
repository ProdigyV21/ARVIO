@file:Suppress("UNCHECKED_CAST")
package arvio.compat.retrofit

import com.google.gson.reflect.typeTokenOf
import java.lang.reflect.Type
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit

/** One call of a Retrofit service, filled in by the code tools/prepare.py writes. */
class ServiceCall(private val r: Retrofit, private val verb: String, private var path: String) {
    private val h = okhttp3.Headers.Builder(); private val q = ArrayList<Triple<String, String?, Boolean>>(); private var full: String? = null; private var form: okhttp3.FormBody.Builder? = null; private var body: okhttp3.RequestBody? = null; private val tags = ArrayList<Any>()
    fun header(n: String, v: Any?) { if (v != null) h.add(n, v.toString()) }
    fun headerMap(m: Map<String, Any?>) { for ((k, v) in m) header(k, v) }
    fun path(n: String, v: Any?, encoded: Boolean) { requireNotNull(v) { "Path parameter \"$n\" value must not be null." }; val s = v.toString(); path = path.replace("{$n}", if (encoded) s else okhttp3.HttpUrl.Builder().scheme("http").host("a").addPathSegment(s).build().encodedPath.substring(1).let { if (it.isEmpty() && s.isNotEmpty()) s.replace(".", "%2E") else it }) }
    fun query(n: String, v: Any?, encoded: Boolean) { when (v) { null -> {}; is Iterable<*> -> v.forEach { query(n, it, encoded) }; is Array<*> -> v.forEach { query(n, it, encoded) }; else -> q.add(Triple(n, v.toString(), encoded)) } }
    fun queryMap(m: Map<String, Any?>) { for ((k, v) in m) query(k, v, false) }
    fun field(n: String, v: Any?) { val f = form ?: okhttp3.FormBody.Builder().also { form = it }; when (v) { null -> {}; is Iterable<*> -> v.forEach { field(n, it) }; else -> f.add(n, v.toString()) } }
    fun url(s: Any) { full = s.toString() }
    fun body(o: Any?) { body = when (o) { null -> throw IllegalArgumentException("Body parameter value must not be null."); is okhttp3.RequestBody -> o; else -> r.gson.toJson(o).encodeToByteArray().toRequestBody(JSON) } }
    fun tag(o: Any?) { if (o != null) tags.add(o) }
    private fun request(): okhttp3.Request {
        val u = (r.base.newBuilder(full ?: path) ?: throw IllegalArgumentException("Malformed URL. Base: ${r.base}, Relative: ${full ?: path}"))
        for ((n, v, e) in q) if (e) u.addEncodedQueryParameter(n, v) else u.addQueryParameter(n, v)
        var b = form?.build() ?: body
        if (b == null && verb in setOf("POST", "PUT", "PATCH")) b = okhttp3.RequestBody.EMPTY
        val x = okhttp3.Request.Builder().url(u.build()); var hs = h.build()
        hs["Content-Type"]?.let { t -> b?.let { y -> val m = t.toMediaType(); b = object : okhttp3.RequestBody() { override fun contentType() = m; override fun contentLength() = y.contentLength(); override fun writeTo(sink: okio.BufferedSink) = y.writeTo(sink) } }; hs = hs.newBuilder().removeAll("Content-Type").build().let { if (b == null) it.newBuilder().add("Content-Type", t).build() else it } }
        x.headers(hs).method(verb, b)
        for (t in tags) x.tag(t::class as kotlin.reflect.KClass<Any>, t)
        return x.build()
    }
    @PublishedApi internal fun parse(x: okhttp3.Response, t: Type): retrofit2.Response<Any?> {
        val raw = x.newBuilder().body(okhttp3.ResponseBody.run { ByteArray(0).toResponseBody(x.body.contentType()) }).build()
        if (x.code !in 200..299) { val b = x.body.let { y -> y.use { okhttp3.ResponseBody.run { it.bytes().toResponseBody(it.contentType()) } } }; return retrofit2.Response.error(b, raw) }
        if (x.code == 204 || x.code == 205) { x.body.close(); return retrofit2.Response.success(null, raw) }
        if (t == Unit::class.java) { x.body.close(); return retrofit2.Response.success(Unit, raw) }
        if (t == okhttp3.ResponseBody::class.java) return retrofit2.Response.success(x.body.use { okhttp3.ResponseBody.run { it.bytes().toResponseBody(it.contentType()) } }, raw)
        val v = x.body.use { r.gson.fromJson<Any?>(it.charStream(), t) }
        return retrofit2.Response.success(v, raw)
    }
    @PublishedApi internal suspend fun send(t: Type): retrofit2.Response<Any?> {
        val c = r.calls.newCall(request())
        return suspendCancellableCoroutine { k ->
            k.invokeOnCancellation { c.cancel() }
            c.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = k.resumeWithException(e)
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { val v = try { parse(response, t) } catch (e: Throwable) { k.resumeWithException(e); return }; k.resume(v) }
            })
        }
    }
    suspend inline fun <reified T> await(): T = await(typeTokenOf<T>(), null is T) as T
    suspend fun await(t: Type, canBeNull: Boolean): Any? {
        val p = t as? java.lang.reflect.ParameterizedType
        if (p != null && p.rawType == retrofit2.Response::class.java) return send(p.actualTypeArguments[0].let { (it as? arvio.compat.gson.Nullable)?.t ?: it })
        val x = send(t)
        if (!x.isSuccessful) throw HttpException(x)
        val b = x.body()
        if (b == null && t == Unit::class.java) return Unit
        if (b == null && !canBeNull) throw NullPointerException("Response from $verb $path was null but response body type was declared as non-null")
        return b
    }
    companion object { private val JSON = "application/json; charset=UTF-8".toMediaType() }
}
