@file:Suppress("unused", "UNCHECKED_CAST")
package android.os

import java.io.File
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.darwin.*

object Build {
    const val UNKNOWN = "unknown"
    private val machine: String by lazy { memScoped { val u = alloc<platform.posix.utsname>(); platform.posix.uname(u.ptr); u.machine.toKString() } }
    val MODEL: String by lazy { if (machine == "arm64" || machine == "x86_64") (NSProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] as? String ?: machine) else machine }
    val MANUFACTURER = "Apple"; val BRAND = "Apple"; val DEVICE: String get() = MODEL; val PRODUCT: String get() = MODEL; val HARDWARE: String get() = MODEL; val BOARD: String get() = MODEL; val SOC_MODEL: String get() = ""; val SOC_MANUFACTURER = "Apple"; val FINGERPRINT: String get() = MODEL; val DISPLAY = ""; val ID = ""; val TYPE = "user"; val TAGS = ""; val TIME = 0L
    val SUPPORTED_ABIS = arrayOf("arm64-v8a"); val SUPPORTED_64_BIT_ABIS = SUPPORTED_ABIS; val CPU_ABI = "arm64-v8a"
    object VERSION { val SDK_INT = 34; val RELEASE: String get() = platform.UIKit.UIDevice.currentDevice.systemVersion; val SECURITY_PATCH = ""; val CODENAME = "REL"; val INCREMENTAL = "" }
    object VERSION_CODES { const val LOLLIPOP = 21; const val M = 23; const val N = 24; const val N_MR1 = 25; const val O = 26; const val O_MR1 = 27; const val P = 28; const val Q = 29; const val R = 30; const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35; const val BAKLAVA = 36 }
}
object SystemClock {
    fun elapsedRealtime(): Long = elapsedRealtimeNanos() / 1_000_000
    /** Counts on while the device sleeps, as Android's does. */
    fun elapsedRealtimeNanos(): Long = platform.posix.clock_gettime_nsec_np(platform.posix._CLOCK_MONOTONIC.convert()).toLong()
    fun uptimeMillis(): Long = System.nanoTime() / 1_000_000
    fun currentThreadTimeMillis(): Long = platform.posix.clock_gettime_nsec_np(platform.posix._CLOCK_THREAD_CPUTIME_ID.convert()).toLong() / 1_000_000
    fun sleep(ms: Long) = Thread.sleep(ms)
}
class Looper internal constructor(internal val q: dispatch_queue_t, private val main: Boolean) {
    val isCurrentThread: Boolean get() = if (main) NSThread.isMainThread else false
    val thread: Thread get() = Thread.currentThread()
    fun quit() {}; fun quitSafely() {}
    companion object { private val m = Looper(dispatch_get_main_queue(), true); fun getMainLooper() = m; fun myLooper(): Looper? = if (NSThread.isMainThread) m else null; fun prepare() {}; fun loop() {} }
}
class HandlerThread(private val n: String, p: Int = 0) { private var l: Looper? = null; fun start() { l = Looper(dispatch_queue_create(n, null), false) }; val looper: Looper get() = l!!; val isAlive get() = l != null; fun quit(): Boolean { l = null; return true }; fun quitSafely() = quit(); fun join() {} }
class Message { var what = 0; var arg1 = 0; var arg2 = 0; var obj: Any? = null; var data: Bundle = Bundle(); internal var h: Handler? = null; fun sendToTarget() { h?.sendMessage(this) }; companion object { fun obtain() = Message() } }
open class Handler(val looper: Looper = Looper.getMainLooper(), private val cb: ((Message) -> Boolean)? = null) {
    private class Item(val r: Runnable?, val token: Any?, val what: Int) { var gone = false }
    private val items = ArrayList<Item>(); private val lock = NSLock()
    open fun handleMessage(msg: Message) {}
    private fun put(r: Runnable?, token: Any?, what: Int, ms: Long, f: () -> Unit): Boolean {
        val i = Item(r, token, what); lock.lock(); items.add(i); lock.unlock()
        val run = { lock.lock(); items.remove(i); val go = !i.gone; lock.unlock(); if (go) f() }
        if (ms <= 0) dispatch_async(looper.q, run) else dispatch_after(dispatch_time(DISPATCH_TIME_NOW, ms * 1_000_000), looper.q, run)
        return true
    }
    private inline fun drop(f: (Item) -> Boolean) { lock.lock(); for (i in items) if (f(i)) i.gone = true; items.removeAll { it.gone }; lock.unlock() }
    fun post(r: Runnable): Boolean = put(r, null, -1, 0) { r.run() }
    fun post(r: () -> Unit): Boolean = put(null, r, -1, 0) { r() }
    fun postAtFrontOfQueue(r: Runnable) = post(r)
    fun postDelayed(r: Runnable, ms: Long): Boolean = put(r, null, -1, ms) { r.run() }
    fun postDelayed(r: () -> Unit, ms: Long): Boolean = put(null, r, -1, ms) { r() }
    fun postDelayed(r: Runnable, token: Any?, ms: Long): Boolean = put(r, token, -1, ms) { r.run() }
    fun postAtTime(r: Runnable, at: Long): Boolean = postDelayed(r, at - SystemClock.uptimeMillis())
    fun removeCallbacks(r: Runnable) = drop { it.r === r }
    fun removeCallbacks(r: () -> Unit) = drop { it.token === r }
    fun removeCallbacksAndMessages(token: Any?) = drop { token == null || it.token === token }
    fun removeMessages(what: Int) = drop { it.r == null && it.what == what }
    fun hasMessages(what: Int): Boolean { lock.lock(); try { return items.any { it.r == null && it.what == what } } finally { lock.unlock() } }
    fun obtainMessage(what: Int = 0, obj: Any? = null) = Message().also { it.what = what; it.obj = obj; it.h = this }
    fun sendMessage(m: Message) = sendMessageDelayed(m, 0)
    fun sendMessageDelayed(m: Message, ms: Long) = put(null, m.obj, m.what, ms) { if (cb?.invoke(m) != true) handleMessage(m) }
    fun sendEmptyMessage(what: Int) = sendMessage(obtainMessage(what)); fun sendEmptyMessageDelayed(what: Int, ms: Long) = sendMessageDelayed(obtainMessage(what), ms)
}
class Bundle() {
    private val m = LinkedHashMap<String, Any?>()
    constructor(b: Bundle) : this() { m.putAll(b.m) }
    constructor(n: Int) : this()
    fun put(k: String, v: Any?) { m[k] = v }; fun putAll(b: Bundle) { m.putAll(b.m) }; fun get(k: String): Any? = m[k]; fun containsKey(k: String) = k in m; fun keySet(): Set<String> = m.keys; fun remove(k: String) { m.remove(k) }; fun clear() = m.clear(); fun isEmpty() = m.isEmpty(); val isEmpty get() = m.isEmpty(); fun size() = m.size
    fun putString(k: String, v: String?) = put(k, v); fun putInt(k: String, v: Int) = put(k, v); fun putLong(k: String, v: Long) = put(k, v); fun putBoolean(k: String, v: Boolean) = put(k, v); fun putFloat(k: String, v: Float) = put(k, v); fun putDouble(k: String, v: Double) = put(k, v); fun putBundle(k: String, v: Bundle?) = put(k, v); fun putStringArrayList(k: String, v: ArrayList<String>?) = put(k, v); fun putStringArray(k: String, v: Array<String>?) = put(k, v); fun putByteArray(k: String, v: ByteArray?) = put(k, v); fun putParcelable(k: String, v: Any?) = put(k, v); fun putParcelableArrayList(k: String, v: ArrayList<*>?) = put(k, v)
    fun getString(k: String): String? = m[k] as? String; fun getString(k: String, d: String): String = m[k] as? String ?: d; fun getInt(k: String, d: Int = 0) = m[k] as? Int ?: d; fun getLong(k: String, d: Long = 0) = m[k] as? Long ?: d; fun getBoolean(k: String, d: Boolean = false) = m[k] as? Boolean ?: d; fun getFloat(k: String, d: Float = 0f) = m[k] as? Float ?: d; fun getDouble(k: String, d: Double = 0.0) = m[k] as? Double ?: d; fun getBundle(k: String) = m[k] as? Bundle; fun getStringArrayList(k: String) = m[k] as? ArrayList<String>; fun getStringArray(k: String) = m[k] as? Array<String>; fun getByteArray(k: String) = m[k] as? ByteArray; fun getCharSequence(k: String) = m[k] as? CharSequence; fun <T> getParcelable(k: String): T? = m[k] as T?; fun <T> getParcelableArrayList(k: String): ArrayList<T>? = m[k] as? ArrayList<T>
    override fun toString() = "Bundle$m"
    companion object { val EMPTY get() = Bundle() }
}
interface Parcelable { fun describeContents() = 0; companion object { const val PARCELABLE_WRITE_RETURN_VALUE = 1 } }
interface IBinder
open class Binder : IBinder
class RemoteException(m: String? = null) : Exception(m)
class DeadObjectException : Exception()
object Process {
    const val THREAD_PRIORITY_DEFAULT = 0; const val THREAD_PRIORITY_LESS_FAVORABLE = 1; const val THREAD_PRIORITY_BACKGROUND = 10; const val THREAD_PRIORITY_LOWEST = 19; const val THREAD_PRIORITY_FOREGROUND = -2; const val THREAD_PRIORITY_DISPLAY = -4; const val THREAD_PRIORITY_AUDIO = -16; const val THREAD_PRIORITY_MORE_FAVORABLE = -1
    /** Android's "nice" values as the quality-of-service classes iOS has. Coroutine threads get their own class back after the work. */
    fun setThreadPriority(p: Int) { if (!NSThread.isMainThread) NSThread.currentThread.threadPriority = if (p >= 15) 0.1 else if (p >= 5) 0.3 else if (p >= 0) 0.5 else 0.8; prio.value = p }
    fun setThreadPriority(t: Int, p: Int) { if (t == myTid()) setThreadPriority(p) }
    fun getThreadPriority(t: Int): Int = prio.value
    private object prio { var value: Int get() = Holder.p; set(v) { Holder.p = v } }
    fun myPid(): Int = platform.posix.getpid(); fun myTid(): Int = platform.darwin.mach_thread_self().toInt(); fun myUid() = 0; fun myUserHandle() = UserHandle
    fun killProcess(p: Int) { platform.posix.abort() }
    val is64Bit get() = true; fun is64Bit() = true; fun getStartElapsedRealtime(): Long = start; val startElapsedRealtime: Long get() = start
    private val start: Long = SystemClock.elapsedRealtime()
}
@kotlin.native.concurrent.ThreadLocal private object Holder { var p = 0 }
object UserHandle
object Environment {
    const val DIRECTORY_MOVIES = "Movies"; const val DIRECTORY_DOWNLOADS = "Download"; const val DIRECTORY_MUSIC = "Music"; const val DIRECTORY_PICTURES = "Pictures"; const val MEDIA_MOUNTED = "mounted"
    fun getDataDirectory() = File(NSHomeDirectory()); val dataDirectory get() = getDataDirectory(); fun getExternalStorageDirectory() = getDataDirectory(); val externalStorageDirectory get() = getDataDirectory(); fun getExternalStorageState() = MEDIA_MOUNTED; fun getExternalStorageState(f: File) = MEDIA_MOUNTED; fun isExternalStorageRemovable(f: File) = false; fun isExternalStorageEmulated(f: File) = true
    fun getExternalStoragePublicDirectory(t: String) = File(getDataDirectory(), "Documents/$t")
}
class StatFs(private val p: String) {
    private fun v(k: NSFileAttributeKey) = ((NSFileManager.defaultManager.attributesOfFileSystemForPath(p, null)?.get(k) as? NSNumber)?.longLongValue ?: 0L)
    val availableBytes: Long get() = v(NSFileSystemFreeSize); val freeBytes get() = availableBytes; val totalBytes: Long get() = v(NSFileSystemSize); val blockSizeLong get() = 4096L; val availableBlocksLong get() = availableBytes / 4096; val blockCountLong get() = totalBytes / 4096
}
class LocaleList(vararg l: java.util.Locale) { private val a = l.toList(); fun get(i: Int): java.util.Locale? = a.getOrNull(i); operator fun get(i: Long) = a[i.toInt()]; fun size() = a.size; val isEmpty get() = a.isEmpty(); fun toLanguageTags() = a.joinToString(",") { it.toLanguageTag() }
    companion object { fun getDefault() = LocaleList(*NSLocale.preferredLanguages.map { java.util.Locale.forLanguageTag(it as String) }.toTypedArray()); fun forLanguageTags(s: String) = LocaleList(*s.split(',').filter { it.isNotEmpty() }.map { java.util.Locale.forLanguageTag(it) }.toTypedArray()) } }
class PowerManager {
    val currentThermalStatus: Int get() = when (NSProcessInfo.processInfo.thermalState) { NSProcessInfoThermalState.NSProcessInfoThermalStateNominal -> 0; NSProcessInfoThermalState.NSProcessInfoThermalStateFair -> 1; NSProcessInfoThermalState.NSProcessInfoThermalStateSerious -> 3; else -> 4 }
    val isInteractive get() = true; val isPowerSaveMode get() = NSProcessInfo.processInfo.lowPowerModeEnabled; fun isIgnoringBatteryOptimizations(p: String) = true
    fun newWakeLock(f: Int, t: String) = WakeLock()
    class WakeLock { private var on = false; val isHeld get() = on; fun acquire(ms: Long = 0) { on = true }; fun release() { on = false }; fun setReferenceCounted(b: Boolean) {} }
    companion object { const val PARTIAL_WAKE_LOCK = 1; const val THERMAL_STATUS_NONE = 0; const val THERMAL_STATUS_LIGHT = 1; const val THERMAL_STATUS_MODERATE = 2; const val THERMAL_STATUS_SEVERE = 3; const val THERMAL_STATUS_CRITICAL = 4; const val THERMAL_STATUS_EMERGENCY = 5; const val THERMAL_STATUS_SHUTDOWN = 6 }
}
object BatteryManager { const val EXTRA_TEMPERATURE = "temperature"; const val EXTRA_STATUS = "status"; const val EXTRA_SCALE = "scale"; const val EXTRA_PRESENT = "present"; const val EXTRA_LEVEL = "level"; const val BATTERY_STATUS_FULL = 5; const val BATTERY_STATUS_CHARGING = 2 }
/** Memory of this app, as iOS counts it against the app's limit. */
internal object Mem {
    fun footprint(): Long = memScoped { val i = alloc<task_vm_info_data_t>(); val n = alloc<mach_msg_type_number_tVar>(); n.value = (sizeOf<task_vm_info_data_t>() / sizeOf<integer_tVar>()).convert(); if (task_info(mach_task_self_, TASK_VM_INFO.convert(), i.ptr.reinterpret(), n.ptr) == 0) i.phys_footprint.toLong() else 0L }
    /** Roughly what iOS lets one app use; it does not say exactly from here. */
    fun left(): Long = maxOf(0L, minOf(NSProcessInfo.processInfo.physicalMemory.toLong() / 2, 3L shl 30) - footprint())
}
object Debug { fun isDebuggerConnected() = false; fun getNativeHeapAllocatedSize(): Long = Mem.footprint(); val nativeHeapAllocatedSize get() = getNativeHeapAllocatedSize(); fun getMemoryInfo(m: MemoryInfo) { m.totalPss = (Mem.footprint() / 1024).toInt() }; class MemoryInfo { var totalPss = 0; var dalvikPss = 0; var nativePss = 0; var otherPss = 0; fun getMemoryStat(k: String): String? = null; val memoryStats: Map<String, String> get() = emptyMap() } }
object Trace { fun beginSection(s: String) {}; fun endSection() {} }
object StrictMode { fun setThreadPolicy(p: Any?) {}; fun setVmPolicy(p: Any?) {} }
class CancellationSignal { private var c = false; val isCanceled get() = c; private var l: (() -> Unit)? = null; fun cancel() { c = true; l?.invoke() }; fun setOnCancelListener(f: (() -> Unit)?) { l = f }; fun throwIfCanceled() { if (c) throw OperationCanceledException() } }
class OperationCanceledException : RuntimeException()
class ParcelFileDescriptor { fun close() {} }
