@file:Suppress("unused")
package android.database
interface Cursor : java.io.Closeable { val count: Int; val columnCount: Int; val columnNames: Array<String>; val position: Int; val isClosed: Boolean; val isAfterLast: Boolean; fun moveToNext(): Boolean; fun moveToFirst(): Boolean; fun moveToPosition(i: Int): Boolean; fun moveToLast(): Boolean; fun getColumnIndex(n: String): Int; fun getColumnIndexOrThrow(n: String): Int; fun getColumnName(i: Int): String; fun isNull(i: Int): Boolean; fun getString(i: Int): String?; fun getInt(i: Int): Int; fun getLong(i: Int): Long; fun getDouble(i: Int): Double; fun getFloat(i: Int): Float; fun getBlob(i: Int): ByteArray?; fun getType(i: Int): Int }
open class SQLException(m: String? = null) : RuntimeException(m)
abstract class ContentObserver(h: android.os.Handler?) { open fun onChange(selfChange: Boolean) {}; open fun onChange(selfChange: Boolean, uri: android.net.Uri?) = onChange(selfChange) }
object DatabaseUtils { fun sqlEscapeString(s: String) = "'" + s.replace("'", "''") + "'"; fun longForQuery(d: android.database.sqlite.SQLiteDatabase, q: String, a: Array<String>?): Long = d.rawQuery(q, a).use { it.moveToFirst(); it.getLong(0) } }
