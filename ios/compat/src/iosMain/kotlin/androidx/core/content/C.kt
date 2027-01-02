@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.core.content
import android.content.*
object ContextCompat { const val RECEIVER_EXPORTED = 2; const val RECEIVER_NOT_EXPORTED = 4; fun checkSelfPermission(c: Context, p: String) = c.checkSelfPermission(p); fun getMainExecutor(c: Context) = c.mainExecutor; fun registerReceiver(c: Context, r: BroadcastReceiver?, f: IntentFilter, x: Int) = c.registerReceiver(r, f); fun startForegroundService(c: Context, i: Intent) { c.startForegroundService(i) }; fun startActivity(c: Context, i: Intent, o: android.os.Bundle?) = c.startActivity(i, o); fun getColor(c: Context, i: Int) = c.getColor(i); fun getDrawable(c: Context, i: Int) = c.getDrawable(i); fun <T : Any> getSystemService(c: Context, k: java.lang.Class<T>): T? = c.getSystemService(k) }
inline fun SharedPreferences.edit(commit: Boolean = false, action: SharedPreferences.Editor.() -> Unit) { val e = edit(); action(e); if (commit) e.commit() else e.apply() }
inline fun <reified T : Any> Context.getSystemService(): T? = getSystemService(java.lang.Class.of(T::class))
/** Other apps get a file through the share sheet, straight from its path. */
object FileProvider { fun getUriForFile(c: Context, a: String, f: java.io.File): android.net.Uri = android.net.Uri.fromFile(f) }
fun contentValuesOf(vararg p: Pair<String, Any?>) = ContentValues().apply { for ((k, v) in p) put(k, v) }
