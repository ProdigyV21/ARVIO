package androidx.datastore.preferences
import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.*
/** Moves old settings over once. */
fun SharedPreferencesMigration(context: Context, sharedPreferencesName: String, keysToMigrate: Set<String>? = null): DataMigration<Preferences> = object : DataMigration<Preferences> {
    private val p: SharedPreferences get() = context.getSharedPreferences(sharedPreferencesName, 0)
    private fun keys() = p.all.keys.filter { keysToMigrate == null || it in keysToMigrate }
    override suspend fun shouldMigrate(currentData: Preferences) = keys().isNotEmpty()
    override suspend fun migrate(currentData: Preferences): Preferences { val o = currentData.toMutablePreferences(); val have = currentData.asMap().keys.map { it.name }.toSet(); val a = p.all; for (k in keys()) if (k !in have) when (val v = a[k]) { is String -> o[stringPreferencesKey(k)] = v; is Int -> o[intPreferencesKey(k)] = v; is Long -> o[longPreferencesKey(k)] = v; is Float -> o[floatPreferencesKey(k)] = v; is Boolean -> o[booleanPreferencesKey(k)] = v; is Set<*> -> @Suppress("UNCHECKED_CAST") (o.set(stringSetPreferencesKey(k), v as Set<String>)) }; return o }
    override suspend fun cleanUp() { val e = p.edit(); keys().forEach { e.remove(it) }; e.commit() }
}
