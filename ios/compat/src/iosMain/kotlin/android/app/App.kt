@file:Suppress("unused")
package android.app

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle

internal object ActivityThread { var app: Application? = null }
open class Application : ContextWrapper(null), android.content.ComponentCallbacks2 {
    init { if (ActivityThread.app == null) ActivityThread.app = this }
    private val l = java.util.concurrent.CopyOnWriteArrayList<ActivityLifecycleCallbacks>()
    override fun getApplicationContext(): Context = this
    open fun onCreate() {}; open fun onTerminate() {}; override fun onTrimMemory(level: Int) {}; override fun onLowMemory() {}; override fun onConfigurationChanged(newConfig: Configuration) {}
    fun registerActivityLifecycleCallbacks(c: ActivityLifecycleCallbacks) { l.add(c) }; fun unregisterActivityLifecycleCallbacks(c: ActivityLifecycleCallbacks) { l.remove(c) }
    internal fun tell(f: (ActivityLifecycleCallbacks) -> Unit) = l.forEach(f)
    /** Called once by the app shell. */
    fun start() { attach(android.content.RootContext); onCreate() }
    interface ActivityLifecycleCallbacks { fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}; fun onActivityStarted(activity: Activity) {}; fun onActivityResumed(activity: Activity) {}; fun onActivityPaused(activity: Activity) {}; fun onActivityStopped(activity: Activity) {}; fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}; fun onActivityDestroyed(activity: Activity) {} }
    companion object { fun getProcessName() = "com.arvio.tv" }
}
open class Activity : ContextWrapper(null) {
    private var i: Intent? = Intent(Intent.ACTION_MAIN)
    /** Java calls it possibly empty; the app doesn't. */
    var intent: Intent
        get() = arvio.compat.plat(i)
        set(v) { i = v }
    open fun setIntent(x: Intent?) { i = x }
    val onBackInvokedDispatcher get() = android.window.OnBackInvokedDispatcher
    val application: Application get() = ActivityThread.app!!
    val window: android.view.Window by lazy { android.view.Window(this, true) }
    val windowManager: android.view.WindowManager get() = window.windowManager
    var isFinishing = false; private set
    var isDestroyed = false; private set
    var isChangingConfigurations = false; val isTaskRoot = true; var isInPictureInPictureMode = false; val isInMultiWindowMode = false; val callingPackage: String? = null; val componentName get() = android.content.ComponentName(this, this::class.java); var title: CharSequence = ""; val currentFocus: android.view.View? get() = null
    /** Turns the screen the way the page wants it; the app shell does the turning. */
    var requestedOrientation: Int = -1
        set(v) { field = v; Orientation.ask(v) }
    protected open fun onCreate(savedInstanceState: Bundle?) { application.tell { it.onActivityCreated(this, savedInstanceState) } }
    protected open fun onStart() { application.tell { it.onActivityStarted(this) } }
    protected open fun onRestart() {}
    protected open fun onResume() { application.tell { it.onActivityResumed(this) } }
    protected open fun onPause() { application.tell { it.onActivityPaused(this) } }
    protected open fun onStop() { application.tell { it.onActivityStopped(this) } }
    protected open fun onDestroy() { isDestroyed = true; application.tell { it.onActivityDestroyed(this) } }
    protected open fun onSaveInstanceState(outState: Bundle) {}
    protected open fun onRestoreInstanceState(savedInstanceState: Bundle) {}
    protected open fun onNewIntent(intent: Intent) {}
    open fun onWindowFocusChanged(hasFocus: Boolean) {}; open fun onUserInteraction() {}; protected open fun onUserLeaveHint() {}; open fun onConfigurationChanged(newConfig: Configuration) {}; open fun onLowMemory() {}; open fun onTrimMemory(level: Int) {}
    open fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {}
    open fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = false; open fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean = false; open fun onKeyDown(k: Int, e: android.view.KeyEvent) = false
    open fun finish() { if (isFinishing) return; isFinishing = true; closed?.invoke() }; fun finishAffinity() = finish(); fun finishAndRemoveTask() = finish(); fun moveTaskToBack(b: Boolean) = true; open fun recreate() { remake?.invoke() }; fun overridePendingTransition(a: Int, b: Int) {}; fun setResult(r: Int, d: Intent? = null) {}; fun reportFullyDrawn() {}; fun setTheme(t: Int) {}; fun requestWindowFeature(f: Int) = true; fun setShowWhenLocked(b: Boolean) {}; fun setTurnScreenOn(b: Boolean) {}
    fun runOnUiThread(r: () -> Unit) { if (platform.Foundation.NSThread.isMainThread) r() else android.os.Handler().post(r) }; fun runOnUiThread(r: Runnable) = runOnUiThread { r.run() }
    fun enterPictureInPictureMode(p: PictureInPictureParams) = Pip.enter?.invoke() == true; fun setPictureInPictureParams(p: PictureInPictureParams) { Pip.params = p }; fun shouldShowRequestPermissionRationale(p: String) = false; fun <T : android.view.View> findViewById(id: Int): T? = window.findViewById(id)
    /** Set by the app shell. */
    var closed: (() -> Unit)? = null; var remake: (() -> Unit)? = null
    // The app shell moves the activity through its life.
    fun shellCreate(b: Context) { attach(b); onCreate(null) }; fun shellStart() = onStart(); fun shellResume() { onResume(); onWindowFocusChanged(true) }; fun shellPause() { onWindowFocusChanged(false); onPause() }; fun shellStop() = onStop(); fun shellDestroy() = onDestroy(); fun shellIntent(x: Intent) = onNewIntent(x)
    companion object { const val RESULT_OK = -1; const val RESULT_CANCELED = 0 }
}
object Orientation { var listener: ((Int) -> Unit)? = null; var wanted = -1; internal fun ask(v: Int) { wanted = v; listener?.invoke(v) } }
object Pip { var enter: (() -> Boolean)? = null; var params: PictureInPictureParams? = null }
class RemoteAction(val icon: android.graphics.drawable.Icon, val title: CharSequence, val contentDescription: CharSequence, val actionIntent: PendingIntent) { var isEnabled = true }
class PictureInPictureParams internal constructor(val auto: Boolean, val ratio: android.util.Rational?, val actions: List<RemoteAction>) { class Builder { private var a = false; private var r: android.util.Rational? = null; private var l: List<RemoteAction> = emptyList(); fun setAutoEnterEnabled(b: Boolean) = apply { a = b }; fun setAspectRatio(x: android.util.Rational?) = apply { r = x }; fun setActions(x: List<RemoteAction>) = apply { l = x }; fun setSourceRectHint(x: android.graphics.Rect?) = this; fun setSeamlessResizeEnabled(b: Boolean) = this; fun build() = PictureInPictureParams(a, r, l) } }

open class Service : ContextWrapper(null) { open fun onCreate() {}; open fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = 0; open fun onBind(intent: Intent?): android.os.IBinder? = null; open fun onUnbind(intent: Intent?) = false; open fun onDestroy() {}; open fun onTaskRemoved(rootIntent: Intent?) {}; open fun onTimeout(startId: Int) {}; open fun onTimeout(startId: Int, fgsType: Int) {}; open fun onTrimMemory(level: Int) {}; open fun onLowMemory() {}
    val application: Application get() = ActivityThread.app!!; fun stopSelf() = android.content.Services.stopped(this); fun stopSelf(i: Int) = stopSelf(); fun stopSelfResult(i: Int): Boolean { stopSelf(); return true }; fun startForeground(i: Int, n: Notification) = NotificationManager.show(i, n, true); fun startForeground(i: Int, n: Notification, t: Int) = startForeground(i, n); fun stopForeground(f: Int) {}; fun stopForeground(b: Boolean) {}
    companion object { const val START_STICKY = 1; const val START_NOT_STICKY = 2; const val START_REDELIVER_INTENT = 3; const val STOP_FOREGROUND_REMOVE = 1; const val STOP_FOREGROUND_DETACH = 2 } }
class PendingIntent internal constructor(internal val i: Intent, internal val kind: Int) { fun send() { val c = ActivityThread.app ?: return; when (kind) { 0 -> c.startActivity(i); 1 -> c.startService(i); else -> c.sendBroadcast(i) } }; fun cancel() {}; class CanceledException : Exception()
    companion object { const val FLAG_UPDATE_CURRENT = 1 shl 27; const val FLAG_IMMUTABLE = 1 shl 26; const val FLAG_MUTABLE = 1 shl 25; const val FLAG_CANCEL_CURRENT = 1 shl 28; const val FLAG_ONE_SHOT = 1 shl 30; const val FLAG_NO_CREATE = 1 shl 29; fun getActivity(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(i, 0); fun getService(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(i, 1); fun getForegroundService(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(i, 1); fun getBroadcast(c: Context, r: Int, i: Intent, f: Int) = PendingIntent(i, 2) } }
class Notification { var title = ""; var text = ""; var channel = ""; var progress = -1; var ongoing = false; var intent: PendingIntent? = null; var flags = 0; class Builder(c: Context, private val ch: String) { private val n = Notification(); fun setContentTitle(s: CharSequence?) = apply { n.title = s.toString() }; fun setContentText(s: CharSequence?) = apply { n.text = s.toString() }; fun setSmallIcon(i: Int) = this; fun setOngoing(b: Boolean) = apply { n.ongoing = b }; fun setContentIntent(p: PendingIntent?) = apply { n.intent = p }; fun build() = n.also { it.channel = ch } } }
class NotificationChannel(val id: String, val name: CharSequence, val importance: Int) { var description: String? = null; fun setShowBadge(b: Boolean) {}; fun setSound(u: Any?, a: Any?) {}; fun enableVibration(b: Boolean) {} }
class NotificationManager { fun createNotificationChannel(c: NotificationChannel) {}; fun notify(i: Int, n: Notification) = show(i, n, false); fun notify(t: String?, i: Int, n: Notification) = show(i, n, false); fun cancel(i: Int) = hide(i); fun getNotificationChannel(i: String): NotificationChannel? = null; fun areNotificationsEnabled() = allowed
    companion object { const val IMPORTANCE_LOW = 2; const val IMPORTANCE_DEFAULT = 3; const val IMPORTANCE_HIGH = 4; const val IMPORTANCE_MIN = 1; const val IMPORTANCE_NONE = 0
        private val c get() = platform.UserNotifications.UNUserNotificationCenter.currentNotificationCenter(); internal var allowed = false; internal fun check() = c.getNotificationSettingsWithCompletionHandler { s -> allowed = s?.authorizationStatus == platform.UserNotifications.UNAuthorizationStatusAuthorized }; init { check() }; private val done = HashMap<Int, String>()
        fun ask(f: (Boolean) -> Unit) = c.requestAuthorizationWithOptions(platform.UserNotifications.UNAuthorizationOptionAlert or platform.UserNotifications.UNAuthorizationOptionSound) { ok, _ -> allowed = ok; f(ok) }
        /** Work that goes on shows in the app itself: iOS has no standing notifications. */
        internal fun show(i: Int, n: Notification, service: Boolean) { if (service || n.ongoing) return; val t = n.title + n.text; if (done[i] == t) return; done[i] = t; val x = platform.UserNotifications.UNMutableNotificationContent(); x.setTitle(n.title); x.setBody(n.text); ask { ok -> if (ok) c.addNotificationRequest(platform.UserNotifications.UNNotificationRequest.requestWithIdentifier("arvio$i", x, null), null) } }
        internal fun hide(i: Int) { done.remove(i); c.removeDeliveredNotificationsWithIdentifiers(listOf("arvio$i")) } } }
class ActivityManager { class MemoryInfo { var availMem = 0L; var totalMem = 0L; var threshold = 0L; var lowMemory = false; var advertisedMem = 0L }
    class RunningAppProcessInfo { var importance = IMPORTANCE_FOREGROUND; var processName = "com.arvio.tv"; var pid = 0; companion object { const val IMPORTANCE_FOREGROUND = 100; const val IMPORTANCE_VISIBLE = 200; const val IMPORTANCE_CACHED = 400 } }
    val isLowRamDevice get() = platform.Foundation.NSProcessInfo.processInfo.physicalMemory < 2_500_000_000uL
    /** What iOS lets one app use, in MB: about half of what the device has. */
    val memoryClass get() = ((platform.Foundation.NSProcessInfo.processInfo.physicalMemory / 1048576uL).toLong() / 8).toInt().coerceIn(192, 512); val largeMemoryClass get() = memoryClass * 2
    fun getMemoryInfo(m: MemoryInfo) { m.totalMem = platform.Foundation.NSProcessInfo.processInfo.physicalMemory.toLong(); val l = android.os.Mem.left(); m.availMem = if (l > 0) l else m.totalMem / 2; m.threshold = 100L shl 20; m.lowMemory = l in 1 until m.threshold; m.advertisedMem = m.totalMem }
    val runningAppProcesses: List<RunningAppProcessInfo>? get() = listOf(RunningAppProcessInfo()); fun getProcessMemoryInfo(p: IntArray) = arrayOf(android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }); fun getHistoricalProcessExitReasons(p: String?, i: Int, n: Int): List<ApplicationExitInfo> = emptyList(); val appTasks: List<Any> get() = emptyList(); fun killBackgroundProcesses(p: String) {}; fun clearApplicationUserData() = false
    companion object { fun getMyMemoryState(i: RunningAppProcessInfo) {}; fun isUserAMonkey() = false } }
class ApplicationExitInfo { val reason = 0; val timestamp = 0L; val description: String? = null; val importance = 0; val pss = 0L; val rss = 0L; val status = 0; val traceInputStream: java.io.InputStream? = null; val processName = ""; companion object { const val REASON_ANR = 6; const val REASON_CRASH = 4; const val REASON_CRASH_NATIVE = 5; const val REASON_LOW_MEMORY = 3 } }
class UiModeManager { val currentModeType = Configuration.UI_MODE_TYPE_NORMAL; val nightMode = 2 }
class SearchManager { companion object { const val QUERY = "query" } }
