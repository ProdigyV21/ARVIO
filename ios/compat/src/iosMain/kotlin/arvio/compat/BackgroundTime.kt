package arvio.compat
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid
/** Asks iOS for the few more minutes it gives an app that has just been left. */
object BackgroundTime {
    suspend fun <T> during(n: String, b: suspend () -> T): T { val a = UIApplication.sharedApplication; var id = UIBackgroundTaskInvalid; id = a.beginBackgroundTaskWithName(n) { a.endBackgroundTask(id); id = UIBackgroundTaskInvalid }; try { return b() } finally { if (id != UIBackgroundTaskInvalid) a.endBackgroundTask(id) } }
}
