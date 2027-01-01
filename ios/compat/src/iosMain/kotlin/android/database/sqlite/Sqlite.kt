@file:Suppress("unused", "UNCHECKED_CAST")
package android.database.sqlite
import arvio.compat.text.Regex
import arvio.compat.text.replace

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.SQLException
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement as Stmt
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import java.util.concurrent.locks.ReentrantLock

open class SQLiteException(m: String? = null) : SQLException(m)
open class SQLiteConstraintException(m: String? = null) : SQLiteException(m)
open class SQLiteDatabaseCorruptException(m: String? = null) : SQLiteException(m)
open class SQLiteFullException(m: String? = null) : SQLiteException(m)
open class SQLiteDatabaseLockedException(m: String? = null) : SQLiteException(m)
open class SQLiteDiskIOException(m: String? = null) : SQLiteException(m)
open class SQLiteCantOpenDatabaseException(m: String? = null) : SQLiteException(m)
private fun map(e: Exception): SQLException { val m = e.message.orEmpty(); val c = Regex("Error code: (\\d+)").find(m)?.groupValues?.get(1)?.toInt()?.and(255); return when (c) { 19 -> SQLiteConstraintException(m); 11, 26 -> SQLiteDatabaseCorruptException(m); 13 -> SQLiteFullException(m); 5, 6 -> SQLiteDatabaseLockedException(m); 10 -> SQLiteDiskIOException(m); 14 -> SQLiteCantOpenDatabaseException(m); else -> SQLiteException(m) } }
private inline fun <T> sql(f: () -> T): T = try { f() } catch (e: SQLException) { throw e } catch (e: androidx.sqlite.SQLiteException) { throw map(e) }

class SQLiteStatement internal constructor(private val db: SQLiteDatabase, private val q: String) : java.io.Closeable {
    private val b = ArrayList<Any?>(); private var s: Stmt? = null; private var of: SQLiteConnection? = null
    private fun put(i: Int, v: Any?) { while (b.size < i) b.add(null); b[i - 1] = v }
    fun bindString(i: Int, v: String) = put(i, v); fun bindLong(i: Int, v: Long) = put(i, v); fun bindDouble(i: Int, v: Double) = put(i, v); fun bindBlob(i: Int, v: ByteArray) = put(i, v); fun bindNull(i: Int) = put(i, null); fun clearBindings() = b.clear(); fun bindAllArgsAsStrings(a: Array<String>?) { a?.forEachIndexed { i, x -> put(i + 1, x) } }
    private fun <T> run(f: (SQLiteConnection) -> T): T = db.writing { c -> sql { val x = s ?: c.prepare(q).also { s = it; of = c }; x.reset(); x.clearBindings(); bind(x, b); x.step(); val r = f(c); x.reset(); r } }
    fun execute() { run { } }; fun executeInsert(): Long = run { c -> if (one(c, "SELECT changes()") == 0L) -1L else one(c, "SELECT last_insert_rowid()") }; fun executeUpdateDelete(): Int = run { c -> one(c, "SELECT changes()").toInt() }
    fun simpleQueryForLong(): Long = db.writing { c -> sql { c.prepare(q).use { bind(it, b); if (!it.step()) throw SQLiteDoneException(); it.getLong(0) } } }; fun simpleQueryForString(): String = db.writing { c -> sql { c.prepare(q).use { bind(it, b); if (!it.step()) throw SQLiteDoneException(); it.getText(0) } } }
    override fun close() { db.writing { s?.close(); s = null } }
}
class SQLiteDoneException : SQLiteException()
internal fun bind(s: Stmt, a: List<Any?>) { a.forEachIndexed { i, v -> when (v) { null -> s.bindNull(i + 1); is Long -> s.bindLong(i + 1, v); is Int -> s.bindLong(i + 1, v.toLong()); is Short -> s.bindLong(i + 1, v.toLong()); is Boolean -> s.bindLong(i + 1, if (v) 1 else 0); is Double -> s.bindDouble(i + 1, v); is Float -> s.bindDouble(i + 1, v.toDouble()); is ByteArray -> s.bindBlob(i + 1, v); else -> s.bindText(i + 1, v.toString()) } } }
internal fun one(c: SQLiteConnection, q: String): Long = c.prepare(q).use { it.step(); it.getLong(0) }

/** One connection that writes and a few that only read, as Android has with a write-ahead log. */
class SQLiteDatabase internal constructor(val path: String, private val readOnly: Boolean = false) : java.io.Closeable {
    interface CursorFactory
    private val d = BundledSQLiteDriver(); private val lock = ReentrantLock(); private val main = d.open(path); private val spare = ArrayList<SQLiteConnection>(); private val sl = platform.Foundation.NSLock(); private var depth = 0; private var ok = true; private var nestedFail = false; private var closed = false; private var wal = false
    init { sql { main.prepare("PRAGMA busy_timeout=5000").use { it.step() } } }
    val isOpen get() = !closed; val inTransaction get() = lock.isHeldByCurrentThread && depth > 0; fun inTransaction() = inTransaction; val isReadOnly get() = readOnly; fun isDbLockedByCurrentThread() = lock.isHeldByCurrentThread; val isWriteAheadLoggingEnabled get() = wal
    var version: Int
        get() = writing { one(it, "PRAGMA user_version").toInt() }
        set(v) = execSQL("PRAGMA user_version = $v")
    val pageSize: Long get() = writing { one(it, "PRAGMA page_size") }; var maximumSize: Long = Long.MAX_VALUE
    internal fun <T> writing(f: (SQLiteConnection) -> T): T { lock.lock(); try { if (closed) throw IllegalStateException("attempt to re-open an already-closed object: SQLiteDatabase: $path"); return f(main) } finally { lock.unlock() } }
    private fun <T> reading(f: (SQLiteConnection) -> T): T {
        if (!wal || lock.isHeldByCurrentThread) return writing(f)
        sl.lock(); val c = spare.removeLastOrNull(); sl.unlock()
        if (closed) throw IllegalStateException("attempt to re-open an already-closed object: SQLiteDatabase: $path")
        val x = c ?: d.open(path).also { n -> n.prepare("PRAGMA busy_timeout=5000").use { it.step() }; n.prepare("PRAGMA query_only=1").use { it.step() } }
        try { return f(x) } finally { sl.lock(); val keep = spare.size < 4 && !closed; if (keep) spare.add(x); sl.unlock(); if (!keep) x.close() }
    }
    fun enableWriteAheadLogging(): Boolean { writing { c -> sql { c.prepare("PRAGMA journal_mode=WAL").use { it.step() }; c.prepare("PRAGMA synchronous=NORMAL").use { it.step() } } }; wal = true; return true }
    fun disableWriteAheadLogging() { wal = false; writing { c -> sql { c.prepare("PRAGMA journal_mode=TRUNCATE").use { it.step() } } } }
    fun setForeignKeyConstraintsEnabled(b: Boolean) = execSQL("PRAGMA foreign_keys=${if (b) 1 else 0}"); fun setMaxSqlCacheSize(n: Int) {}; fun setLocale(l: java.util.Locale) {}
    fun execSQL(q: String) { writing { c -> sql { c.prepare(q).use { while (it.step()) {} } } } }
    fun execSQL(q: String, a: Array<out Any?>) { writing { c -> sql { c.prepare(q).use { bind(it, a.toList()); while (it.step()) {} } } } }
    fun compileStatement(q: String) = SQLiteStatement(this, q)
    fun rawQuery(q: String, a: Array<out String>?): Cursor { val r = q.trimStart().let { it.startsWith("SELECT", true) || it.startsWith("WITH", true) }; val f = { c: SQLiteConnection -> sql { c.prepare(q).use { s -> bind(s, a?.toList().orEmpty()); Rows(s) } } }; return if (r) reading(f) else writing(f) }
    fun rawQuery(q: String, a: Array<out String>?, s: android.os.CancellationSignal?): Cursor { s?.throwIfCanceled(); return rawQuery(q, a) }
    fun query(t: String, c: Array<String>?, w: String?, a: Array<String>?, g: String?, h: String?, o: String?, l: String? = null): Cursor = query(false, t, c, w, a, g, h, o, l)
    fun query(u: Boolean, t: String, c: Array<String>?, w: String?, a: Array<String>?, g: String?, h: String?, o: String?, l: String?): Cursor = rawQuery("SELECT ${if (u) "DISTINCT " else ""}${c?.joinToString(", ") ?: "*"} FROM $t" + (w?.let { " WHERE $it" } ?: "") + (g?.let { " GROUP BY $it" } ?: "") + (h?.let { " HAVING $it" } ?: "") + (o?.let { " ORDER BY $it" } ?: "") + (l?.let { " LIMIT $it" } ?: ""), a)
    fun insertWithOnConflict(t: String, n: String?, v: ContentValues, x: Int): Long { val k = v.m.keys.toList(); return writing { c -> sql { c.prepare("INSERT ${arrayOf("", "OR ROLLBACK ", "OR ABORT ", "OR FAIL ", "OR IGNORE ", "OR REPLACE ")[x]}INTO $t(${k.joinToString(",")}) VALUES (${k.joinToString(",") { "?" }})").use { bind(it, v.m.values.toList()); it.step() }; if (one(c, "SELECT changes()") == 0L) -1 else one(c, "SELECT last_insert_rowid()") } } }
    fun insert(t: String, n: String?, v: ContentValues): Long = try { insertWithOnConflict(t, n, v, 0) } catch (e: SQLException) { -1 }; fun insertOrThrow(t: String, n: String?, v: ContentValues) = insertWithOnConflict(t, n, v, 0); fun replace(t: String, n: String?, v: ContentValues): Long = try { insertWithOnConflict(t, n, v, 5) } catch (e: SQLException) { -1 }
    fun update(t: String, v: ContentValues, w: String?, a: Array<String>?): Int = writing { c -> sql { c.prepare("UPDATE $t SET ${v.m.keys.joinToString(",") { "$it=?" }}" + (w?.let { " WHERE $it" } ?: "")).use { bind(it, v.m.values.toList() + a.orEmpty()); it.step() }; one(c, "SELECT changes()").toInt() } }
    fun delete(t: String, w: String?, a: Array<String>?): Int = writing { c -> sql { c.prepare("DELETE FROM $t" + (w?.let { " WHERE $it" } ?: "")).use { bind(it, a?.toList().orEmpty()); it.step() }; one(c, "SELECT changes()").toInt() } }
    private fun begin(k: String) { lock.lock(); try { if (closed) throw IllegalStateException("database closed: $path"); if (depth == 0) { sql { main.prepare("BEGIN $k").use { it.step() } }; nestedFail = false }; depth++; ok = false } catch (e: Throwable) { lock.unlock(); throw e } }
    fun beginTransaction() = begin("EXCLUSIVE"); fun beginTransactionNonExclusive() = begin("IMMEDIATE"); fun setTransactionSuccessful() { check(depth > 0); ok = true }
    fun endTransaction() { check(depth > 0 && lock.isHeldByCurrentThread) { "no current transaction" }; if (!ok) nestedFail = true; depth--; try { if (depth == 0) sql { main.prepare(if (nestedFail) "ROLLBACK" else "COMMIT").use { it.step() } } else ok = false } finally { lock.unlock() } }
    fun yieldIfContendedSafely() = false
    override fun close() { lock.lock(); try { if (closed) return; closed = true; sl.lock(); spare.forEach { it.close() }; spare.clear(); sl.unlock(); main.close() } finally { lock.unlock() } }
    companion object { const val CONFLICT_NONE = 0; const val CONFLICT_ABORT = 2; const val CONFLICT_IGNORE = 4; const val CONFLICT_REPLACE = 5; const val OPEN_READONLY = 1; const val OPEN_READWRITE = 0; const val CREATE_IF_NECESSARY = 0x10000000; const val ENABLE_WRITE_AHEAD_LOGGING = 0x20000000; const val NO_LOCALIZED_COLLATORS = 16
        fun openDatabase(p: String, f: CursorFactory?, fl: Int) = sql { SQLiteDatabase(p, fl and 1 != 0) }; fun openOrCreateDatabase(f: File, c: CursorFactory?) = sql { SQLiteDatabase(f.path) }; fun openOrCreateDatabase(f: String, c: CursorFactory?) = sql { SQLiteDatabase(f) }; fun create(c: CursorFactory?) = SQLiteDatabase(":memory:"); fun deleteDatabase(f: File): Boolean = listOf("", "-wal", "-shm", "-journal").map { File(f.path + it).delete() }.any { it }; fun releaseMemory() = 0 }
}
/** The rows of an answer, read at once. */
private class Rows(s: Stmt) : Cursor {
    override val columnCount = s.getColumnCount(); override val columnNames = Array(columnCount) { s.getColumnName(it) }; private val v = ArrayList<Any?>()
    init { while (s.step()) for (i in 0 until columnCount) v.add(if (s.isNull(i)) null else when (s.getColumnType(i)) { 1 -> s.getLong(i); 2 -> s.getDouble(i); 4 -> s.getBlob(i); else -> s.getText(i) }) }
    private var p = -1; private var shut = false
    override val count = if (columnCount == 0) 0 else v.size / columnCount; override val position get() = p; override val isClosed get() = shut; override val isAfterLast get() = p >= count
    override fun moveToNext() = moveToPosition(p + 1); override fun moveToFirst() = moveToPosition(0); override fun moveToLast() = moveToPosition(count - 1); override fun moveToPosition(i: Int): Boolean { p = i.coerceIn(-1, count); return i in 0 until count }
    override fun getColumnIndex(n: String) = columnNames.indexOfFirst { it.equals(n.substringAfterLast('.'), true) }; override fun getColumnIndexOrThrow(n: String) = getColumnIndex(n).also { require(it >= 0) { "column '$n' does not exist. Available columns: ${columnNames.toList()}" } }; override fun getColumnName(i: Int) = columnNames[i]
    private fun at(i: Int): Any? { if (p !in 0 until count) throw IndexOutOfBoundsException("Index $p requested, with a size of $count"); if (i !in 0 until columnCount) throw IllegalStateException("Couldn't read row $p, col $i"); return v[p * columnCount + i] }
    override fun isNull(i: Int) = at(i) == null; override fun getString(i: Int): String = (at(i) as? ByteArray)?.decodeToString() ?: at(i)?.toString() ?: (null as String); override fun getLong(i: Int): Long = when (val x = at(i)) { is Long -> x; is Double -> x.toLong(); is String -> x.toLongOrNull() ?: 0; else -> 0 }; override fun getInt(i: Int) = getLong(i).toInt(); override fun getDouble(i: Int): Double = when (val x = at(i)) { is Number -> x.toDouble(); is String -> x.toDoubleOrNull() ?: 0.0; else -> 0.0 }; override fun getFloat(i: Int) = getDouble(i).toFloat(); override fun getBlob(i: Int): ByteArray = when (val x = at(i)) { is ByteArray -> x; null -> null as ByteArray; else -> x.toString().encodeToByteArray() }; override fun getType(i: Int) = when (at(i)) { null -> 0; is Long -> 1; is Double -> 2; is ByteArray -> 4; else -> 3 }
    override fun close() { shut = true; v.clear() }
}
abstract class SQLiteOpenHelper(private val c: Context?, private val n: String?, f: SQLiteDatabase.CursorFactory?, private val v: Int) : java.io.Closeable {
    private var db: SQLiteDatabase? = null; private val lock = ReentrantLock(); private var wal = false; private var making = false
    val databaseName get() = n; fun setWriteAheadLoggingEnabled(b: Boolean) { wal = b; db?.let { if (b) it.enableWriteAheadLogging() else it.disableWriteAheadLogging() } }; fun setIdleConnectionTimeout(ms: Long) {}
    open fun onConfigure(db: SQLiteDatabase) {}; abstract fun onCreate(db: SQLiteDatabase); abstract fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int); open fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int): Unit = throw SQLiteException("Can't downgrade database from version $oldVersion to $newVersion"); open fun onOpen(db: SQLiteDatabase) {}
    fun getWritableDatabase(): SQLiteDatabase { lock.lock(); try {
        db?.let { if (it.isOpen) return it }; check(!making) { "getDatabase called recursively" }; making = true
        var d: SQLiteDatabase? = null
        try {
            val p = if (n == null) ":memory:" else c!!.getDatabasePath(n).also { it.parentFile?.mkdirs() }.path
            d = open(p); onConfigure(d); if (wal) d.enableWriteAheadLogging()
            val o = d.version
            if (o != v) { d.beginTransaction(); try { if (o == 0) onCreate(d) else if (o > v) onDowngrade(d, o, v) else onUpgrade(d, o, v); d.version = v; d.setTransactionSuccessful() } finally { d.endTransaction() } }
            onOpen(d); db = d; return d
        } catch (e: Throwable) { d?.close(); throw e } finally { making = false }
    } finally { lock.unlock() } }
    /** Android starts again with an empty file when this one is damaged. */
    private fun open(p: String): SQLiteDatabase = try { sql { SQLiteDatabase(p) }.also { it.version } } catch (e: SQLiteDatabaseCorruptException) { SQLiteDatabase.deleteDatabase(File(p)); sql { SQLiteDatabase(p) } }
    val writableDatabase: SQLiteDatabase get() = getWritableDatabase(); val readableDatabase: SQLiteDatabase get() = getWritableDatabase(); fun getReadableDatabase() = getWritableDatabase()
    override fun close() { lock.lock(); try { db?.close(); db = null } finally { lock.unlock() } }
}
