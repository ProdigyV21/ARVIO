@file:Suppress("unused")
package androidx.datastore.preferences
import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import okio.Path.Companion.toPath
private val open = HashMap<String, DataStore<Preferences>>()
fun Context.preferencesDataStoreFile(n: String) = File(filesDir, "datastore/$n.preferences_pb")
fun preferencesDataStore(name: String, corruptionHandler: ReplaceFileCorruptionHandler<Preferences>? = null, produceMigrations: (Context) -> List<DataMigration<Preferences>> = { listOf() }, scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())): ReadOnlyProperty<Context, DataStore<Preferences>> = object : ReadOnlyProperty<Context, DataStore<Preferences>> {
    private var one: DataStore<Preferences>? = null
    override fun getValue(thisRef: Context, property: KProperty<*>) = one ?: synchronized(open) { open.getOrPut(name) { val c = thisRef.applicationContext; PreferenceDataStoreFactory.createWithPath(corruptionHandler, produceMigrations(c), scope) { c.preferencesDataStoreFile(name).also { it.parentFile!!.mkdirs() }.absolutePath.toPath() } } }.also { one = it }
}
