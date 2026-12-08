package com.arflix.tv.recording

import android.content.Context
import android.os.Environment
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * The recordings on this device: scheduled, running and finished. Recordings are device-wide,
 * like the files they produce, so every profile on the TV sees the same list.
 */
object LiveRecordingStore {
    private const val PREFS = "live_recordings"
    private const val KEY = "recordings_v1"
    private val gson = Gson()
    private val lock = Any()
    private val state = MutableStateFlow<List<LiveRecording>>(emptyList())
    @Volatile private var loaded = false

    fun recordings(context: Context): StateFlow<List<LiveRecording>> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    fun snapshot(context: Context): List<LiveRecording> {
        ensureLoaded(context)
        return state.value
    }

    fun update(context: Context, transform: (List<LiveRecording>) -> List<LiveRecording>): List<LiveRecording> {
        ensureLoaded(context)
        var dropped: List<LiveRecording> = emptyList()
        val next = synchronized(lock) {
            val transformed = transform(state.value)
            transformed.trimmedRecordings().also { list ->
                // Entries past the list limit can no longer be opened or deleted in the app,
                // so their files go with them instead of filling the disk unseen.
                val kept = list.mapTo(HashSet()) { it.id }
                dropped = transformed.filter { it.id !in kept }
                state.value = list
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY, gson.toJson(list)).apply()
            }
        }
        dropped.forEach { deleteFile(it.filePath) }
        return next
    }

    fun upsert(context: Context, recording: LiveRecording) {
        update(context) { list -> listOf(recording) + list.filterNot { it.id == recording.id } }
    }

    fun modify(context: Context, id: String, change: (LiveRecording) -> LiveRecording) {
        update(context) { list -> list.map { if (it.id == id) change(it) else it } }
    }

    /** Removes the entry and its file. */
    fun delete(context: Context, id: String) {
        val removed = snapshot(context).firstOrNull { it.id == id }
        update(context) { list -> list.filterNot { it.id == id } }
        deleteFile(removed?.filePath)
    }

    /** Deletes every finished recording and its file; scheduled and running ones stay. */
    fun deleteFinished(context: Context) {
        val finished = snapshot(context).filter { it.isFinal }
        if (finished.isEmpty()) return
        val ids = finished.mapTo(HashSet()) { it.id }
        update(context) { list -> list.filterNot { it.id in ids } }
        finished.forEach { deleteFile(it.filePath) }
        deleteOrphanFiles(context)
    }

    /** Bytes the recordings folder takes on disk, listed or not. */
    fun diskBytes(context: Context): Long = runCatching {
        directory(context).walkTopDown().onFail { _, _ -> }.filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    /**
     * Removes files in the recordings folder that no entry points to any more (older builds
     * dropped entries past the list limit but kept their files). Files touched in the last hour
     * are left alone, so a recording that is just starting is never hit.
     */
    fun deleteOrphanFiles(context: Context, now: Long = System.currentTimeMillis()): Int {
        val known = snapshot(context).mapNotNullTo(HashSet()) { it.filePath?.let { p -> File(p).absolutePath } }
        val files = runCatching { directory(context).listFiles()?.toList() }.getOrNull().orEmpty()
        var removed = 0
        files.filter { it.isFile && it.absolutePath !in known && now - it.lastModified() > ORPHAN_MIN_AGE_MS }
            .forEach { if (runCatching { it.delete() }.getOrDefault(false)) removed++ }
        return removed
    }

    private fun deleteFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    private const val ORPHAN_MIN_AGE_MS = 60L * 60_000L

    /** Where recordings go: the app's own Movies folder, which needs no storage permission. */
    fun directory(context: Context): File {
        val external = runCatching { context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) }.getOrNull()
        val base = external ?: File(context.filesDir, "recordings")
        return File(base, "Recordings").apply { mkdirs() }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            val parsed = raw?.let {
                runCatching {
                    gson.fromJson<List<LiveRecording>>(it, object : TypeToken<List<LiveRecording>>() {}.type)
                }.getOrNull()
            }.orEmpty()
            // A process that died mid-recording left entries marked as running.
            state.value = parsed.sanitizedRecordings().afterRestart(System.currentTimeMillis())
            loaded = true
        }
    }
}
