@file:Suppress("unused", "UNCHECKED_CAST")
package android.content

import kotlinx.cinterop.useContents
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import platform.Foundation.*
import platform.UIKit.popoverPresentationController

/** Where this app keeps its files: the same split as on Android (files, cache, not in the backup). */
internal object AppDirs {
    private fun dir(k: NSSearchPathDirectory) = NSSearchPathForDirectoriesInDomains(k, NSUserDomainMask, true).first() as String
    val data = File(dir(NSApplicationSupportDirectory), "arvio").also { it.mkdirs() }
    val files = File(data, "files").also { it.mkdirs() }
    val cache = File(dir(NSCachesDirectory), "arvio").also { it.mkdirs() }
    val documents = File(dir(NSDocumentDirectory))
    val databases = File(data, "databases").also { it.mkdirs() }
    val prefs = File(data, "shared_prefs").also { it.mkdirs() }
    val noBackup = File(data, "no_backup").also { it.mkdirs(); skipBackup(it) }
    fun skipBackup(f: File) { NSURL.fileURLWithPath(f.absolutePath).setResourceValue(true, NSURLIsExcludedFromBackupKey, null) }
}

abstract class Context {
    open fun getResources(): Resources = Resources.system
    val resources: Resources get() = getResources()
    open fun getApplicationContext(): Context = android.app.ActivityThread.app ?: this
    val applicationContext: Context get() = getApplicationContext()
    open fun getFilesDir(): File = AppDirs.files
    val filesDir: File get() = getFilesDir()
    open fun getCacheDir(): File = AppDirs.cache
    val cacheDir: File get() = getCacheDir()
    val codeCacheDir: File get() = File(AppDirs.cache, "code").also { it.mkdirs() }
    val externalCacheDir: File? get() = AppDirs.cache
    val noBackupFilesDir: File get() = AppDirs.noBackup
    val dataDir: File get() = AppDirs.data
    fun getDir(n: String, mode: Int): File = File(AppDirs.data, "app_$n").also { it.mkdirs() }
    /** The app's own folder in the Files app. */
    open fun getExternalFilesDir(type: String?): File? = (if (type == null) AppDirs.documents else File(AppDirs.documents, type)).also { it.mkdirs() }
    fun getExternalFilesDirs(type: String?): Array<File?> = arrayOf(getExternalFilesDir(type))
    open fun getDatabasePath(n: String): File = if (n.startsWith("/")) File(n) else File(AppDirs.databases, n)
    fun deleteDatabase(n: String): Boolean { val f = getDatabasePath(n); var ok = false; for (s in listOf("", "-wal", "-shm", "-journal")) ok = File(f.path + s).delete() or ok; return ok }
    fun openOrCreateDatabase(n: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?) = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(getDatabasePath(n).also { it.parentFile?.mkdirs() }, f)
    fun openFileInput(n: String) = java.io.FileInputStream(File(filesDir, n))
    fun openFileOutput(n: String, mode: Int) = java.io.FileOutputStream(File(filesDir, n))
    fun deleteFile(n: String) = File(filesDir, n).delete()
    open fun getSharedPreferences(n: String, mode: Int): SharedPreferences = Prefs.of(n)
    open fun getSystemService(n: String): Any? = Services.named(n)
    fun <T : Any> getSystemService(c: Class<T>): T = arvio.compat.plat(Services.typed(c.kclass))
    open fun getPackageName(): String = "com.arvio.tv"
    val packageName: String get() = getPackageName()
    val opPackageName: String get() = packageName
    val packageManager: PackageManager get() = PackageManager
    val contentResolver: ContentResolver get() = ContentResolver
    val assets: AssetManager get() = AssetManager
    val applicationInfo: ApplicationInfo get() = ApplicationInfo
    val mainLooper: android.os.Looper get() = android.os.Looper.getMainLooper()
    val mainExecutor: java.util.concurrent.Executor get() = java.util.concurrent.Executor { r -> android.os.Handler(android.os.Looper.getMainLooper()).post(r) }
    val theme: Resources.Theme get() = Resources.Theme
    fun getString(id: Int): String = resources.getString(id)
    fun getString(id: Int, vararg a: Any?): String = resources.getString(id, *a)
    fun getText(id: Int): CharSequence = resources.getString(id)
    fun getColor(id: Int): Int = resources.getColor(id, null)
    fun getDrawable(id: Int): android.graphics.drawable.Drawable? = null
    open fun createConfigurationContext(c: Configuration): Context = ConfiguredContext(this, c)
    open fun startActivity(i: Intent) = startActivity(i, null)
    open fun startActivity(i: Intent, o: Bundle?) = Links.open(i)
    open fun startService(i: Intent): ComponentName? = Services.start(i)
    open fun startForegroundService(i: Intent): ComponentName? = Services.start(i)
    open fun stopService(i: Intent): Boolean = Services.stop(i)
    open fun bindService(i: Intent, c: ServiceConnection, f: Int): Boolean = false
    open fun unbindService(c: ServiceConnection) {}
    open fun sendBroadcast(i: Intent) = Broadcasts.send(this, i)
    open fun registerReceiver(r: BroadcastReceiver?, f: IntentFilter): Intent? = Broadcasts.add(r, f)
    open fun registerReceiver(r: BroadcastReceiver?, f: IntentFilter, flags: Int): Intent? = Broadcasts.add(r, f)
    open fun unregisterReceiver(r: BroadcastReceiver) = Broadcasts.remove(r)
    fun checkSelfPermission(p: String): Int = if (arvio.compat.Permissions.has(p)) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
    fun grantUriPermission(p: String, u: Uri, f: Int) {}
    companion object {
        const val MODE_PRIVATE = 0; const val ACTIVITY_SERVICE = "activity"; const val INPUT_METHOD_SERVICE = "input_method"; const val CONNECTIVITY_SERVICE = "connectivity"; const val AUDIO_SERVICE = "audio"; const val NSD_SERVICE = "servicediscovery"; const val NOTIFICATION_SERVICE = "notification"; const val WIFI_SERVICE = "wifi"
        const val UI_MODE_SERVICE = "uimode"; const val ACCESSIBILITY_SERVICE = "accessibility"; const val WINDOW_SERVICE = "window"; const val POWER_SERVICE = "power"; const val CLIPBOARD_SERVICE = "clipboard"; const val DISPLAY_SERVICE = "display"; const val VIBRATOR_SERVICE = "vibrator"; const val TELEPHONY_SERVICE = "phone"
        const val BIND_AUTO_CREATE = 1; const val BIND_NOT_FOREGROUND = 4; const val BIND_WAIVE_PRIORITY = 32; const val RECEIVER_NOT_EXPORTED = 4; const val RECEIVER_EXPORTED = 2
    }
}
private class ConfiguredContext(private val b: Context, c: Configuration) : ContextWrapper(b) { private val r = Resources(Configuration(c)); override fun getResources() = r }
open class ContextWrapper(base: Context?) : Context() {
    private var b: Context? = base
    val baseContext: Context get() = b!!
    protected open fun attachBaseContext(base: Context) { b = base }
    internal fun attach(c: Context) = attachBaseContext(c)
    override fun getResources(): Resources = b?.resources ?: Resources.system
}
internal object RootContext : Context()

object ContentResolver {
    fun openInputStream(u: Uri): InputStream? = when (u.scheme) { null, "file" -> java.io.FileInputStream(File(u.path!!)); "android.resource" -> Resources.system.openRawResource(u.lastPathSegment!!.toInt()); "content" -> java.io.FileInputStream(File(u.path!!)); else -> throw java.io.FileNotFoundException("No content provider: $u") }
    fun openOutputStream(u: Uri, mode: String = "w"): OutputStream? = java.io.FileOutputStream(File(u.path ?: throw java.io.FileNotFoundException(u.toString())))
    fun takePersistableUriPermission(u: Uri, f: Int) {}
    fun getType(u: Uri): String? = when (u.lastPathSegment?.substringAfterLast('.', "")?.lowercase()) { "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; "heic" -> "image/heic"; "json" -> "application/json"; "m3u", "m3u8" -> "audio/x-mpegurl"; "xml" -> "text/xml"; "zip" -> "application/zip"; else -> null }
    fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): android.database.Cursor? = null
    fun registerContentObserver(u: Uri, d: Boolean, o: android.database.ContentObserver) {}
    fun unregisterContentObserver(o: android.database.ContentObserver) {}
    fun notifyChange(u: Uri, o: android.database.ContentObserver?) {}
    fun delete(u: Uri, w: String?, a: Array<String>?): Int = 0
    fun insert(u: Uri, v: ContentValues?): Uri? = null
    fun update(u: Uri, v: ContentValues?, w: String?, a: Array<String>?): Int = 0
}

class ComponentName(val packageName: String, val className: String) { internal var kclass: kotlin.reflect.KClass<*>? = null; constructor(c: Context, k: Class<*>) : this(c.packageName, k.name) { kclass = k.kclass }; override fun toString() = "$packageName/$className"; fun flattenToString() = toString() }
open class ActivityNotFoundException(m: String? = null) : RuntimeException(m)
interface ServiceConnection { fun onServiceConnected(name: ComponentName?, service: android.os.IBinder?); fun onServiceDisconnected(name: ComponentName?) ; fun onBindingDied(name: ComponentName?) {}; fun onNullBinding(name: ComponentName?) {} }
abstract class BroadcastReceiver { abstract fun onReceive(context: Context, intent: Intent); fun goAsync() = PendingResult(); class PendingResult { fun finish() {} } }
class IntentFilter() { internal val actions = ArrayList<String>(); constructor(a: String) : this() { addAction(a) }; fun addAction(a: String) { actions.add(a) }; fun addDataScheme(s: String) {}; var priority = 0 }
internal object Broadcasts {
    private val l = java.util.concurrent.CopyOnWriteArrayList<Pair<BroadcastReceiver, IntentFilter>>()
    fun add(r: BroadcastReceiver?, f: IntentFilter): Intent? { if (r != null) l.add(r to f); return if (Intent.ACTION_BATTERY_CHANGED in f.actions) battery() else null }
    fun remove(r: BroadcastReceiver) { l.removeAll { it.first === r } }
    fun send(c: Context, i: Intent) { for ((r, f) in l) if (i.action in f.actions) android.os.Handler(android.os.Looper.getMainLooper()).post { r.onReceive(c, i) } }
    private fun battery(): Intent { val d = platform.UIKit.UIDevice.currentDevice; d.batteryMonitoringEnabled = true; val s = d.batteryState; return Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", (d.batteryLevel * 100).toInt()).putExtra("scale", 100).putExtra("present", true).putExtra("status", when (s) { platform.UIKit.UIDeviceBatteryState.UIDeviceBatteryStateFull -> 5; platform.UIKit.UIDeviceBatteryState.UIDeviceBatteryStateCharging -> 2; else -> 3 }) }
}

/** What the app starts on Android as a service simply runs inside the app here. */
object Services {
    private val made = HashMap<String, Any?>(); private val makers = HashMap<String, () -> Any?>(); private val types = HashMap<kotlin.reflect.KClass<*>, String>()
    /** The app tells which classes it has; iOS cannot make a class from its name. */
    val services = HashMap<kotlin.reflect.KClass<*>, () -> android.app.Service>()
    private val running = HashMap<kotlin.reflect.KClass<*>, android.app.Service>()
    fun <T : Any> add(n: String, k: kotlin.reflect.KClass<T>, f: () -> T?) { makers[n] = f; types[k] = n }
    init {
        add("activity", android.app.ActivityManager::class) { android.app.ActivityManager() }
        add("input_method", android.view.inputmethod.InputMethodManager::class) { android.view.inputmethod.InputMethodManager() }
        add("connectivity", android.net.ConnectivityManager::class) { android.net.ConnectivityManager() }
        add("audio", android.media.AudioManager::class) { android.media.AudioManager() }
        add("notification", android.app.NotificationManager::class) { android.app.NotificationManager() }
        add("uimode", android.app.UiModeManager::class) { android.app.UiModeManager() }
        add("accessibility", android.view.accessibility.AccessibilityManager::class) { android.view.accessibility.AccessibilityManager() }
        add("power", android.os.PowerManager::class) { android.os.PowerManager() }
        add("display", android.hardware.display.DisplayManager::class) { android.hardware.display.DisplayManager() }
        add("clipboard", ClipboardManager::class) { ClipboardManager() }
        add("window", android.view.WindowManager::class) { object : android.view.WindowManager {} }
        add("wifi", android.net.wifi.WifiManager::class) { android.net.wifi.WifiManager() }
        add("phone", android.telephony.TelephonyManager::class) { android.telephony.TelephonyManager() }
        add("servicediscovery", android.net.nsd.NsdManager::class) { android.net.nsd.NsdManager() }
    }
    internal fun named(n: String): Any? = synchronized(made) { made.getOrPut(n) { makers[n]?.invoke() } }
    internal fun typed(k: kotlin.reflect.KClass<*>): Any? = types[k]?.let { named(it) }
    internal fun start(i: Intent): ComponentName? {
        val k = i.target?.kclass ?: return null
        android.os.Handler(android.os.Looper.getMainLooper()).post { val s = running.getOrPut(k) { (services[k] ?: return@post)().also { it.attach(android.app.ActivityThread.app ?: RootContext); it.onCreate() } }; s.onStartCommand(i, 0, ++startId) }
        return ComponentName("com.arvio.tv", i.target!!.name)
    }
    private var startId = 0
    /** The running service of a class, started if it was not. Main thread. */
    internal fun running(k: kotlin.reflect.KClass<*>): android.app.Service? = running[k] ?: services[k]?.invoke()?.also { running[k] = it; it.attach(android.app.ActivityThread.app ?: RootContext); it.onCreate() }
    internal fun stop(i: Intent): Boolean { val s = running.remove(i.target?.kclass) ?: return false; s.onDestroy(); return true }
    internal fun stopped(s: android.app.Service) { if (running.remove(s::class) != null) android.os.Handler(android.os.Looper.getMainLooper()).post { s.onDestroy() } }
}

class ClipData(val label: CharSequence?, internal val text: CharSequence) { class Item(val text: CharSequence); val itemCount = 1; fun getItemAt(i: Int) = Item(text); companion object { fun newPlainText(l: CharSequence?, t: CharSequence) = ClipData(l, t) } }
class ClipboardManager { fun setPrimaryClip(c: ClipData) { platform.UIKit.UIPasteboard.generalPasteboard.string = c.text.toString() }; val primaryClip: ClipData? get() = platform.UIKit.UIPasteboard.generalPasteboard.string?.let { ClipData(null, it) }; fun hasPrimaryClip() = platform.UIKit.UIPasteboard.generalPasteboard.hasStrings }

interface ComponentCallbacks { fun onConfigurationChanged(newConfig: Configuration) {}; fun onLowMemory() {} }
interface ComponentCallbacks2 : ComponentCallbacks { fun onTrimMemory(level: Int) {}; companion object { const val TRIM_MEMORY_RUNNING_MODERATE = 5; const val TRIM_MEMORY_RUNNING_LOW = 10; const val TRIM_MEMORY_RUNNING_CRITICAL = 15; const val TRIM_MEMORY_UI_HIDDEN = 20; const val TRIM_MEMORY_BACKGROUND = 40; const val TRIM_MEMORY_MODERATE = 60; const val TRIM_MEMORY_COMPLETE = 80 } }
class ContentValues(n: Int = 8) { internal val m = LinkedHashMap<String, Any?>(); fun put(k: String, v: Any?) { m[k] = v }; fun putNull(k: String) { m[k] = null }; fun clear() = m.clear(); fun size() = m.size; fun getAsString(k: String) = m[k]?.toString(); fun getAsLong(k: String) = (m[k] as? Number)?.toLong(); fun keySet() = m.keys; fun remove(k: String) { m.remove(k) } }
object ContentUris { fun withAppendedId(u: Uri, id: Long): Uri = u.buildUpon().appendPath(id.toString()).build(); fun parseId(u: Uri): Long = u.lastPathSegment!!.toLong() }

interface SharedPreferences {
    fun getString(key: String, def: String?): String?; fun getStringSet(key: String, def: Set<String>?): Set<String>?; fun getInt(key: String, def: Int): Int; fun getLong(key: String, def: Long): Long; fun getFloat(key: String, def: Float): Float; fun getBoolean(key: String, def: Boolean): Boolean
    fun contains(key: String): Boolean; val all: Map<String, *>; fun edit(): Editor
    fun registerOnSharedPreferenceChangeListener(l: OnSharedPreferenceChangeListener); fun unregisterOnSharedPreferenceChangeListener(l: OnSharedPreferenceChangeListener)
    fun interface OnSharedPreferenceChangeListener { fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) }
    interface Editor { fun putString(k: String, v: String?): Editor; fun putStringSet(k: String, v: Set<String>?): Editor; fun putInt(k: String, v: Int): Editor; fun putLong(k: String, v: Long): Editor; fun putFloat(k: String, v: Float): Editor; fun putBoolean(k: String, v: Boolean): Editor; fun remove(k: String): Editor; fun clear(): Editor; fun commit(): Boolean; fun apply() }
}
internal class Prefs private constructor(private val f: File) : SharedPreferences {
    private val lock = java.util.concurrent.locks.ReentrantLock(); private val m = HashMap<String, Any>(); private val ls = java.util.concurrent.CopyOnWriteArrayList<SharedPreferences.OnSharedPreferenceChangeListener>(); private var writes = 0
    private inline fun <T> locked(b: () -> T): T { lock.lock(); try { return b() } finally { lock.unlock() } }
    init { if (f.exists()) try { for (l in f.readText().split('\n')) { if (l.length < 2) continue; val t = l.indexOf('\t'); val k = un(l.substring(1, t)); val v = l.substring(t + 1); m[k] = when (l[0]) { 's' -> un(v); 'i' -> v.toInt(); 'l' -> v.toLong(); 'f' -> v.toFloat(); 'b' -> v == "1"; else -> if (v.isEmpty()) emptySet<String>() else v.split('\t').map { un(it.substring(1)) }.toSet() } } } catch (e: Exception) { arvio.compat.note("prefs ${f.name}: $e") } }
    private fun save() { val s = locked { buildString { for ((k, v) in m) { append(when (v) { is String -> 's'; is Int -> 'i'; is Long -> 'l'; is Float -> 'f'; is Boolean -> 'b'; else -> 't' }); append(es(k)).append('\t'); when (v) { is String -> append(es(v)); is Boolean -> append(if (v) "1" else "0"); is Set<*> -> append(v.joinToString("\t") { "=" + es(it as String) }); else -> append(v) }; append('\n') } } }; val t = File(f.path + ".new"); t.writeText(s); platform.posix.rename(t.path, f.path) }
    override fun getString(key: String, def: String?) = locked { m[key] } as String? ?: def
    override fun getStringSet(key: String, def: Set<String>?) = locked { m[key] } as Set<String>? ?: def
    override fun getInt(key: String, def: Int) = locked { m[key] } as Int? ?: def
    override fun getLong(key: String, def: Long) = locked { m[key] } as Long? ?: def
    override fun getFloat(key: String, def: Float) = locked { m[key] } as Float? ?: def
    override fun getBoolean(key: String, def: Boolean) = locked { m[key] } as Boolean? ?: def
    override fun contains(key: String) = locked { key in m }
    override val all: Map<String, *> get() = locked { HashMap(m) }
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { ls.addIfAbsent(l) }
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) { ls.remove(l) }
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val c = LinkedHashMap<String, Any?>(); private var wipe = false
        private fun p(k: String, v: Any?) = apply { c[k] = v }
        override fun putString(k: String, v: String?) = p(k, v); override fun putStringSet(k: String, v: Set<String>?) = p(k, v?.toSet()); override fun putInt(k: String, v: Int) = p(k, v); override fun putLong(k: String, v: Long) = p(k, v); override fun putFloat(k: String, v: Float) = p(k, v); override fun putBoolean(k: String, v: Boolean) = p(k, v); override fun remove(k: String) = p(k, null); override fun clear() = apply { wipe = true }
        private fun put() { val ch = ArrayList<String>(); locked { if (wipe) { ch.addAll(m.keys); m.clear() }; for ((k, v) in c) { if (v == null) { if (m.remove(k) != null) ch.add(k) } else if (m[k] != v) { m[k] = v; ch.add(k) } } }; if (ch.isNotEmpty() && ls.isNotEmpty()) for (k in ch) for (l in ls) l.onSharedPreferenceChanged(this@Prefs, k) }
        override fun commit(): Boolean { put(); io.submit(Runnable { save() }).get(); return true }
        override fun apply() { put(); val n = locked { ++writes }; io.execute(Runnable { if (locked { writes } == n) save() }) }
    }
    companion object {
        private val open = HashMap<String, Prefs>(); private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
        fun of(n: String): Prefs = synchronized(open) { open.getOrPut(n) { Prefs(File(AppDirs.prefs, n.replace('/', '_') + ".tsv")) } }
        private fun es(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
        private fun un(s: String): String { if ('\\' !in s) return s; val o = StringBuilder(); var i = 0; while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { i++; o.append(when (s[i]) { 'n' -> '\n'; 't' -> '\t'; else -> s[i] }) } else o.append(s[i]); i++ }; return o.toString() }
    }
}

open class Intent() {
    var action: String? = null; var data: Uri? = null; var type: String? = null; var flags = 0; var component: ComponentName? = null; var target: Class<*>? = null
    private var x: Bundle? = null; private val cats = LinkedHashSet<String>(); private var pkg: String? = null
    constructor(a: String?) : this() { action = a }
    constructor(a: String?, u: Uri?) : this() { action = a; data = u }
    constructor(c: Context, k: Class<*>) : this() { target = k; component = ComponentName(c, k) }
    constructor(a: String?, u: Uri?, c: Context, k: Class<*>) : this(c, k) { action = a; data = u }
    constructor(i: Intent) : this() { action = i.action; data = i.data; type = i.type; flags = i.flags; component = i.component; target = i.target; x = i.x?.let { Bundle(it) } }
    val extras: Bundle? get() = x
    private fun e() = x ?: Bundle().also { x = it }
    val dataString get() = data?.toString(); val categories: Set<String>? get() = cats.ifEmpty { null }; val scheme get() = data?.scheme
    var `package`: String?
        get() = pkg
        set(v) { pkg = v }
    fun setAction(a: String?) = apply { action = a }; fun setData(u: Uri?) = apply { data = u; type = null }; fun setType(t: String?) = apply { type = t; data = null }; fun setDataAndType(u: Uri?, t: String?) = apply { data = u; type = t }; fun setFlags(f: Int) = apply { flags = f }; fun addFlags(f: Int) = apply { flags = flags or f }; fun addCategory(c: String) = apply { cats.add(c) }; fun setPackage(p: String?) = apply { pkg = p }; fun setComponent(c: ComponentName?) = apply { component = c }; fun setClass(c: Context, k: Class<*>) = apply { target = k; component = ComponentName(c, k) }; fun setClassName(p: String, c: String) = apply { component = ComponentName(p, c) }
    fun putExtra(k: String, v: Any?) = apply { e().put(k, v) }
    fun putExtras(b: Bundle) = apply { e().putAll(b) }
    fun hasExtra(k: String) = x?.containsKey(k) == true; fun removeExtra(k: String) { x?.remove(k) }
    fun getStringExtra(k: String): String? = x?.getString(k); fun getIntExtra(k: String, d: Int) = x?.getInt(k, d) ?: d; fun getLongExtra(k: String, d: Long) = x?.getLong(k, d) ?: d; fun getBooleanExtra(k: String, d: Boolean) = x?.getBoolean(k, d) ?: d; fun getFloatExtra(k: String, d: Float) = x?.getFloat(k, d) ?: d; fun getStringArrayListExtra(k: String): ArrayList<String>? = x?.getStringArrayList(k); fun getStringArrayExtra(k: String): Array<String>? = x?.get(k) as? Array<String>; fun <T> getParcelableExtra(k: String): T? = x?.get(k) as T?
    fun resolveActivity(p: PackageManager): ComponentName? = if (Links.can(this)) ComponentName("ios", "open") else null
    fun toUri(f: Int): String = data?.toString() ?: ""
    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"; const val ACTION_MAIN = "android.intent.action.MAIN"; const val ACTION_SEND = "android.intent.action.SEND"; const val ACTION_CHOOSER = "android.intent.action.CHOOSER"; const val ACTION_BATTERY_CHANGED = "android.intent.action.BATTERY_CHANGED"; const val ACTION_SENDTO = "android.intent.action.SENDTO"; const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"; const val ACTION_SCREEN_OFF = "android.intent.action.SCREEN_OFF"; const val ACTION_MEDIA_BUTTON = "android.intent.action.MEDIA_BUTTON"
        const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"; const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"; const val CATEGORY_DEFAULT = "android.intent.category.DEFAULT"; const val CATEGORY_HOME = "android.intent.category.HOME"; const val CATEGORY_LEANBACK_LAUNCHER = "android.intent.category.LEANBACK_LAUNCHER"; const val EXTRA_TEXT = "android.intent.extra.TEXT"; const val EXTRA_TITLE = "android.intent.extra.TITLE"; const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"; const val EXTRA_STREAM = "android.intent.extra.STREAM"; const val EXTRA_INTENT = "android.intent.extra.INTENT"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000; const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000; const val FLAG_ACTIVITY_CLEAR_TOP = 0x04000000; const val FLAG_ACTIVITY_CLEAR_TASK = 0x8000; const val FLAG_ACTIVITY_REQUIRE_NON_BROWSER = 0x400; const val FLAG_GRANT_READ_URI_PERMISSION = 1; const val FLAG_GRANT_WRITE_URI_PERMISSION = 2; const val FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 64; const val URI_INTENT_SCHEME = 1; const val URI_ANDROID_APP_SCHEME = 2
        fun createChooser(i: Intent, t: CharSequence?) = Intent(ACTION_CHOOSER).putExtra(EXTRA_INTENT, i)
        fun parseUri(s: String, f: Int): Intent = Intent(ACTION_VIEW, Uri.parse(if (s.startsWith("intent:")) "https:" + s.substring(7).substringBefore("#Intent") else s))
    }
}
/** Opens links, other apps and the share sheet. */
object Links {
    /** Set by the app: opens its own screens that are activities on Android. */
    var screens: (Intent) -> Boolean = { false }
    private fun url(i: Intent): NSURL? = i.data?.toString()?.let { NSURL.URLWithString(it) }
    internal fun can(i: Intent): Boolean { if (i.target != null || i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_CHOOSER) return true; val u = url(i) ?: return false; return u.scheme == "http" || u.scheme == "https" || platform.UIKit.UIApplication.sharedApplication.canOpenURL(u) }
    internal fun open(i: Intent) {
        if (i.target != null) { if (!screens(i)) throw ActivityNotFoundException("No screen ${i.target?.name}"); return }
        if (i.action == Intent.ACTION_CHOOSER) return open(i.extras!!.get(Intent.EXTRA_INTENT) as Intent)
        if (i.action == Intent.ACTION_SEND) return share(listOfNotNull(i.getStringExtra(Intent.EXTRA_TEXT), (i.extras?.get(Intent.EXTRA_STREAM) as? Uri)?.path?.let { NSURL.fileURLWithPath(it) }))
        if (i.`package` != null && i.`package` != "com.arvio.tv") throw ActivityNotFoundException("No Activity found to handle ${i.`package`}")
        val u = url(i) ?: throw ActivityNotFoundException("No Activity found to handle Intent { act=${i.action} }")
        if (i.type?.startsWith("video/") == true) return play(i)
        if (!can(i)) throw ActivityNotFoundException("No Activity found to handle $u")
        platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { platform.UIKit.UIApplication.sharedApplication.openURL(u, emptyMap<Any?, Any?>(), null) }
    }
    /** The video apps that take a link, with the address of that link; Info.plist names them too. */
    private val players = listOf("Infuse" to "infuse://x-callback-url/play?url=", "VLC" to "vlc-x-callback://x-callback-url/stream?url=", "VidHub" to "open-vidhub://x-callback-url/play?url=")
    private fun play(i: Intent) {
        val app = platform.UIKit.UIApplication.sharedApplication
        val more = (i.extras?.get("position") as? Int)?.let { "&position=${it / 1000}" }.orEmpty()
        val there = players.mapNotNull { (name, start) -> NSURL.URLWithString(start + Uri.encode(i.data.toString()) + if (name == "VLC") "" else more)?.takeIf { app.canOpenURL(it) }?.let { name to it } }
        if (there.isEmpty()) throw ActivityNotFoundException("No Activity found to handle ${i.type}")
        platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
            val t = top()
            if (there.size == 1 || t == null) { app.openURL(there[0].second, emptyMap<Any?, Any?>(), null); return@dispatch_async }
            val ask = platform.UIKit.UIAlertController.alertControllerWithTitle(null, null, platform.UIKit.UIAlertControllerStyleActionSheet)
            there.forEach { (name, u) -> ask.addAction(platform.UIKit.UIAlertAction.actionWithTitle(name, platform.UIKit.UIAlertActionStyleDefault) { app.openURL(u, emptyMap<Any?, Any?>(), null) }) }
            middle(ask, t)
            t.presentViewController(ask, true, null)
        }
    }
    /** On an iPad such a page needs a place to point at. */
    private fun middle(v: platform.UIKit.UIViewController, t: platform.UIKit.UIViewController) { v.popoverPresentationController?.let { p -> p.sourceView = t.view; p.permittedArrowDirections = 0uL; p.sourceRect = t.view.bounds.useContents { platform.CoreGraphics.CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) } } }
    fun top(): platform.UIKit.UIViewController? { val w = platform.UIKit.UIApplication.sharedApplication.windows.firstOrNull { (it as platform.UIKit.UIWindow).isKeyWindow() } as? platform.UIKit.UIWindow; var c = w?.rootViewController; while (c?.presentedViewController != null) c = c.presentedViewController; return c }
    private fun share(x: List<Any>) = platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { val t = top() ?: return@dispatch_async; val v = platform.UIKit.UIActivityViewController(x, null); middle(v, t); t.presentViewController(v, true, null) }
}
