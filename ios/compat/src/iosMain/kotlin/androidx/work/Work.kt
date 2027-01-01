@file:Suppress("unused", "UNUSED_PARAMETER", "UNCHECKED_CAST")
package androidx.work

import android.content.Context
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass
import kotlinx.coroutines.*
import org.json.JSONObject

class Data internal constructor(internal val m: Map<String, Any?>) { override fun equals(other: Any?) = other is Data && other.m == m; override fun hashCode() = m.hashCode(); fun getString(k: String): String? = m[k] as? String; fun getInt(k: String, d: Int) = (m[k] as? Number)?.toInt() ?: d; fun getLong(k: String, d: Long) = (m[k] as? Number)?.toLong() ?: d; fun getBoolean(k: String, d: Boolean) = m[k] as? Boolean ?: d; fun getFloat(k: String, d: Float) = (m[k] as? Number)?.toFloat() ?: d; val keyValueMap get() = m
    class Builder { private val m = LinkedHashMap<String, Any?>(); fun putString(k: String, v: String?) = apply { m[k] = v }; fun putInt(k: String, v: Int) = apply { m[k] = v }; fun putLong(k: String, v: Long) = apply { m[k] = v }; fun putBoolean(k: String, v: Boolean) = apply { m[k] = v }; fun build() = Data(m) }
    companion object { val EMPTY = Data(emptyMap()) } }
fun workDataOf(vararg p: Pair<String, Any?>) = Data(p.toMap())
enum class BackoffPolicy { EXPONENTIAL, LINEAR }
enum class ExistingWorkPolicy { REPLACE, KEEP, APPEND, APPEND_OR_REPLACE }
enum class ExistingPeriodicWorkPolicy { REPLACE, KEEP, UPDATE, CANCEL_AND_REENQUEUE }
enum class NetworkType { NOT_REQUIRED, CONNECTED, UNMETERED, NOT_ROAMING, METERED }
enum class OutOfQuotaPolicy { RUN_AS_NON_EXPEDITED_WORK_REQUEST, DROP_WORK_REQUEST }
class Constraints internal constructor(internal val net: NetworkType) { class Builder { private var n = NetworkType.NOT_REQUIRED; fun setRequiredNetworkType(t: NetworkType) = apply { n = t }; fun setRequiresBatteryNotLow(b: Boolean) = this; fun setRequiresCharging(b: Boolean) = this; fun setRequiresStorageNotLow(b: Boolean) = this; fun build() = Constraints(n) }; companion object { val NONE = Constraints(NetworkType.NOT_REQUIRED) } }
class ForegroundInfo(val notificationId: Int, val notification: android.app.Notification, val foregroundServiceType: Int = 0)
class WorkerParameters internal constructor(val id: UUID, val inputData: Data, val tags: Set<String>, val runAttemptCount: Int)
abstract class ListenableWorker(private val c: Context, private val p: WorkerParameters) {
    val applicationContext: Context get() = c.applicationContext; val inputData get() = p.inputData; val runAttemptCount get() = p.runAttemptCount; val id get() = p.id; val tags get() = p.tags
    private var stop = false; val isStopped get() = stop; internal fun markStopped() { stop = true; onStopped() }; open fun onStopped() {}
    internal abstract suspend fun run(): Result
    sealed class Result { data class Success internal constructor(val d: Data) : Result(); data class Failure internal constructor(val d: Data) : Result(); object Retry : Result()
        companion object { fun success(d: Data = Data.EMPTY): Result = Success(d); fun failure(d: Data = Data.EMPTY): Result = Failure(d); fun retry(): Result = Retry } }
}
abstract class CoroutineWorker(c: Context, p: WorkerParameters) : ListenableWorker(c, p) { abstract suspend fun doWork(): Result; override suspend fun run() = doWork(); open suspend fun getForegroundInfo(): ForegroundInfo = throw IllegalStateException("Not implemented"); suspend fun setForeground(i: ForegroundInfo) {}; suspend fun setProgress(d: Data) {} }
abstract class Worker(c: Context, p: WorkerParameters) : ListenableWorker(c, p) { abstract fun doWork(): Result; override suspend fun run() = withContext(Dispatchers.IO) { doWork() } }
open class WorkerFactory
class Configuration internal constructor() { class Builder { fun setWorkerFactory(f: WorkerFactory) = this; fun setMinimumLoggingLevel(i: Int) = this; fun build() = Configuration() }; interface Provider { val workManagerConfiguration: Configuration } }

abstract class WorkRequest internal constructor(internal val type: KClass<*>, internal val s: Spec) { val id = UUID.randomUUID(); companion object { const val MIN_BACKOFF_MILLIS = 10000L; const val MAX_BACKOFF_MILLIS = 18000000L; const val DEFAULT_BACKOFF_DELAY_MILLIS = 30000L } }
internal class Spec { var delay = 0L; var data = Data.EMPTY; val tags = LinkedHashSet<String>(); var net = NetworkType.NOT_REQUIRED; var backoff = 30000L; var linear = false; var every = 0L }
abstract class WorkBuilder<B, R> internal constructor() { internal val s = Spec(); private fun me(f: () -> Unit): B { f(); return this as B }
    fun setInitialDelay(d: Long, u: TimeUnit) = me { s.delay = u.toMillis(d) }; fun setInputData(d: Data) = me { s.data = d }; fun addTag(t: String) = me { s.tags.add(t) }; fun setConstraints(c: Constraints) = me { s.net = c.net }; fun setBackoffCriteria(p: BackoffPolicy, d: Long, u: TimeUnit) = me { s.backoff = u.toMillis(d).coerceAtLeast(10000); s.linear = p == BackoffPolicy.LINEAR }; fun setExpedited(p: OutOfQuotaPolicy) = me {}; abstract fun build(): R }
class OneTimeWorkRequest internal constructor(t: KClass<*>, s: Spec) : WorkRequest(t, s) { class Builder(private val t: KClass<*>) : WorkBuilder<Builder, OneTimeWorkRequest>() { override fun build() = OneTimeWorkRequest(t, s) } }
class PeriodicWorkRequest internal constructor(t: KClass<*>, s: Spec) : WorkRequest(t, s) { class Builder(private val t: KClass<*>, e: Long) : WorkBuilder<Builder, PeriodicWorkRequest>() { init { s.every = e }; override fun build() = PeriodicWorkRequest(t, s) } }
inline fun <reified W : ListenableWorker> OneTimeWorkRequestBuilder() = OneTimeWorkRequest.Builder(W::class)
inline fun <reified W : ListenableWorker> PeriodicWorkRequestBuilder(n: Long, u: TimeUnit) = PeriodicWorkRequest.Builder(W::class, u.toMillis(n))

/**
 * Work in the background, while the app runs. What was not done when the app closed is kept and goes on at the next start, as it does on
 * Android after a restart. iOS itself decides whether an app that is not in front may run.
 */
class WorkManager private constructor() {
    private class Job2(val name: String, val type: KClass<*>, val s: Spec, val id: UUID, val job: Job)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private val jobs = HashMap<String, Job2>(); private val lock = Any()
    private val prefs by lazy { android.app.ActivityThread.app!!.getSharedPreferences("arvio_work", 0) }
    fun enqueue(r: WorkRequest) = start("", r)
    fun enqueueUniqueWork(n: String, p: ExistingWorkPolicy, r: OneTimeWorkRequest) { val old = synchronized(lock) { jobs[n]?.takeIf { it.job.isActive } }; if (old != null && p == ExistingWorkPolicy.KEEP) return; if (old != null && (p == ExistingWorkPolicy.APPEND || p == ExistingWorkPolicy.APPEND_OR_REPLACE)) return start(n, r, after = old.job); cancelUniqueWork(n); start(n, r) }
    fun enqueueUniquePeriodicWork(n: String, p: ExistingPeriodicWorkPolicy, r: PeriodicWorkRequest) { if (p == ExistingPeriodicWorkPolicy.KEEP && synchronized(lock) { jobs[n]?.job?.isActive == true }) return; cancelUniqueWork(n); start(n, r) }
    fun cancelUniqueWork(n: String) { synchronized(lock) { jobs.remove(n) }?.job?.cancel(); save(n, null) }
    fun cancelAllWorkByTag(t: String) { synchronized(lock) { jobs.values.filter { t in it.s.tags } }.forEach { cancelUniqueWork(it.name) } }
    fun cancelWorkById(i: UUID) { synchronized(lock) { jobs.values.filter { it.id == i } }.forEach { cancelUniqueWork(it.name) } }
    private fun start(n: String, r: WorkRequest, due: Long = System.currentTimeMillis() + r.s.delay, after: Job? = null) {
        val name = n.ifEmpty { r.id.toString() }; val s = r.s; save(name, r, due)
        val j = scope.launch(start = CoroutineStart.LAZY) {
            after?.join(); var at = due
            while (true) { waitFor(at); var tries = 0
                while (true) { online(s.net); val w = arvio.compat.di.Di.graph.worker(r.type, WorkerParameters(r.id, s.data, s.tags, tries)) ?: plain[r.type]?.invoke(android.app.ActivityThread.app!!, WorkerParameters(r.id, s.data, s.tags, tries)) ?: error("No worker ${r.type.simpleName}")
                    val o = arvio.compat.BackgroundTime.during("work ${r.type.simpleName}") { try { w.run() } catch (e: CancellationException) { w.markStopped(); throw e } catch (e: Throwable) { android.util.Log.e("WorkManager", "Work failed: ${r.type.simpleName}", e); ListenableWorker.Result.failure() } }
                    if (o !is ListenableWorker.Result.Retry) break; tries++; delay(minOf(if (s.linear) s.backoff * tries else s.backoff shl minOf(tries - 1, 12), WorkRequest.MAX_BACKOFF_MILLIS)) }
                if (s.every <= 0) break; at = System.currentTimeMillis() + s.every; save(name, r, at) }
            synchronized(lock) { if (jobs[name]?.id == r.id) { jobs.remove(name); save(name, null) } }
        }
        synchronized(lock) { jobs[name] = Job2(name, r.type, s, r.id, j) }; j.start()
    }
    /** By the clock on the wall: a sleeping iPad does not count down. */
    private suspend fun waitFor(t: Long) { while (true) { val d = t - System.currentTimeMillis(); if (d <= 0) return; delay(minOf(d, 30000)) } }
    private suspend fun online(n: NetworkType) { if (n == NetworkType.NOT_REQUIRED) return; val m = android.net.ConnectivityManager(); while (m.activeNetwork == null || n == NetworkType.UNMETERED && m.isActiveNetworkMetered) delay(5000) }
    private fun save(n: String, r: WorkRequest?, due: Long = 0) { val t = r?.let { q -> names.entries.firstOrNull { it.value == q.type }?.key }; if (r == null || t == null) { if (prefs.contains(n)) prefs.edit().remove(n).apply(); return }
        val o = JSONObject(); o.put("t", t); o.put("due", due); o.put("every", r.s.every); o.put("net", r.s.net.name); o.put("backoff", r.s.backoff); o.put("linear", r.s.linear); o.put("tags", r.s.tags.joinToString("\n")); val d = JSONObject(); for ((k, v) in r.s.data.m) d.put(k, v); o.put("data", d); prefs.edit().putString(n, o.toString()).apply() }
    /** Goes on with what was left from the last time. The app calls it once it has started. */
    fun resume() { for ((n, v) in prefs.all) { if (synchronized(lock) { n in jobs }) continue; try { val o = JSONObject(v as String); val k = names[o.getString("t")] ?: continue; val s = Spec(); s.every = o.getLong("every"); s.net = NetworkType.valueOf(o.getString("net")); s.backoff = o.getLong("backoff"); s.linear = o.getBoolean("linear"); o.getString("tags").split('\n').filterTo(s.tags) { it.isNotEmpty() }; val d = o.getJSONObject("data"); s.data = Data(d.keys().asSequence().associateWith { d.get(it) }); start(n, if (s.every > 0) PeriodicWorkRequest(k, s) else OneTimeWorkRequest(k, s), o.getLong("due")) } catch (e: Exception) { prefs.edit().remove(n).apply() } } }
    companion object { private val one = WorkManager(); fun getInstance(c: Context) = one; fun getInstance() = one
        /** Worker classes by name, so that saved work can be made again, and how to make those Hilt does not make. Set by the app. */
        val names = HashMap<String, KClass<*>>(); val plain = HashMap<KClass<*>, (Context, WorkerParameters) -> ListenableWorker>() }
}
