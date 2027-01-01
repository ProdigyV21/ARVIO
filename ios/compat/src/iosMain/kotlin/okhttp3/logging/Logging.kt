package okhttp3.logging
import okhttp3.*
class HttpLoggingInterceptor(private val log: Logger = Logger { platform.Foundation.NSLog("%@", it) }) : Interceptor {
    enum class Level { NONE, BASIC, HEADERS, BODY }
    fun interface Logger { fun log(message: String) }
    var level = Level.NONE
    private val hidden = HashSet<String>()
    fun redactHeader(n: String) { hidden.add(n.lowercase()) }
    fun setLevel(l: Level) = apply { level = l }
    override fun intercept(chain: Interceptor.Chain): Response {
        val q = chain.request(); if (level == Level.NONE) return chain.proceed(q)
        log.log("--> ${q.method} ${q.url}"); val t = System.nanoTime()
        val r = try { chain.proceed(q) } catch (e: Exception) { log.log("<-- HTTP FAILED: $e"); throw e }
        log.log("<-- ${r.code} ${r.request.url} (${(System.nanoTime() - t) / 1_000_000}ms)"); return r
    }
}
