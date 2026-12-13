package com.arflix.tv.data.repository

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Disk housekeeping for the large IPTV SQLite files (guide and channel lists).
 *
 * SQLite never gives deleted pages back to the file system on its own: a guide that once held
 * 5 GB keeps a 5 GB file even after old programmes and sources are deleted. New databases are
 * created with incremental auto-vacuum so free pages can be released cheaply; older files are
 * converted once by a full VACUUM, but only when the device has room for the rewrite.
 */
internal object SqliteStorage {
    /** Free pages below this are not worth a rewrite. */
    const val COMPACT_TRIGGER_BYTES = 16L shl 20
    private const val VACUUM_HEADROOM_BYTES = 64L shl 20

    /** Called from onConfigure: only takes effect on a database that has no tables yet. */
    fun preferIncrementalVacuum(db: SQLiteDatabase) {
        runCatching { db.drain("PRAGMA auto_vacuum=INCREMENTAL") }
    }

    fun freeBytes(db: SQLiteDatabase): Long =
        pragmaLong(db, "freelist_count") * pragmaLong(db, "page_size")

    /**
     * Gives free pages back to the file system. Returns true when the file was shrunk.
     * [force] compacts even small amounts (after the user cleared everything).
     */
    fun compact(db: SQLiteDatabase, file: File?, force: Boolean = false): Boolean {
        val free = runCatching { freeBytes(db) }.getOrDefault(0L)
        if (free <= 0L || (!force && free < COMPACT_TRIGGER_BYTES)) return false
        if (runCatching { pragmaLong(db, "auto_vacuum") }.getOrDefault(0L) == 2L) {
            runCatching { db.drain("PRAGMA incremental_vacuum") }
            checkpoint(db)
            if (runCatching { freeBytes(db) }.getOrDefault(free) < COMPACT_TRIGGER_BYTES) return true
        }
        // VACUUM copies the live pages to a temp file and back through the WAL.
        val live = ((file?.length() ?: 0L) - free).coerceAtLeast(0L)
        val usable = runCatching { file?.parentFile?.usableSpace ?: Long.MAX_VALUE }.getOrDefault(0L)
        if (usable < live * 2 + VACUUM_HEADROOM_BYTES) return false
        return runCatching {
            db.drain("PRAGMA auto_vacuum=INCREMENTAL")
            db.execSQL("VACUUM")
            checkpoint(db)
            true
        }.getOrDefault(false)
    }

    /** Main file plus its WAL/journal side files. */
    fun fileBytes(file: File): Long =
        listOf("", "-wal", "-shm", "-journal").sumOf { suffix ->
            runCatching { File(file.path + suffix).takeIf { it.isFile }?.length() ?: 0L }.getOrDefault(0L)
        }

    private fun checkpoint(db: SQLiteDatabase) {
        runCatching { db.drain("PRAGMA wal_checkpoint(TRUNCATE)") }
    }

    private fun pragmaLong(db: SQLiteDatabase, name: String): Long =
        db.rawQuery("PRAGMA $name", null).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    private fun SQLiteDatabase.drain(sql: String) {
        rawQuery(sql, null).use { cursor -> while (cursor.moveToNext()) Unit }
    }
}
