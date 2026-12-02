package com.arflix.tv.p2p

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Built-in TorrServer (MatriX engine, shipped as lib/<abi>/libtorrserver.so).
 *
 * Runs as a child process bound to 127.0.0.1:[PORT] (8091, so it never clashes with the
 * TorrServe app on 8090), with its database in filesDir/torrserver and a small RAM cache.
 * It is restarted when it dies while wanted, and stopped when P2P is turned off or the task
 * is removed. Android kills it with the app's process group when the app is killed.
 */
object TorrServerEngine {
    const val PORT = 8091
    const val BASE_URL = "http://127.0.0.1:$PORT"
    private const val TAG = "ArvioTorrServer"
    private const val LIB_NAME = "libtorrserver.so"
    /** RAM read-ahead cache; the Chromecast with Google TV has 2 GB RAM and little storage. */
    private const val CACHE_BYTES = 64L * 1024 * 1024
    private const val MAX_RESTARTS_PER_MINUTE = 5
    private const val MAX_LOG_LINES = 400

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "torrserver-ctl").apply { isDaemon = true } }
    private val lock = Any()

    @Volatile private var appContext: Context? = null
    @Volatile private var process: Process? = null
    @Volatile private var wanted = false
    @Volatile private var configured = false
    private val restartTimes = java.util.ArrayDeque<Long>()

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext ?: context
    }

    /** True when this APK carries the engine for the device's ABI. */
    fun isBundled(): Boolean = appContext?.let { binary(it).isFile } ?: false

    private fun binary(context: Context): File = File(context.applicationInfo.nativeLibraryDir, LIB_NAME)

    /** Start the engine (no-op when it is already up). Returns at once; work runs off the main thread. */
    fun start() {
        wanted = true
        worker.execute { ensureRunning() }
    }

    /** Stop the engine and any orphan of an earlier app process still holding the port. */
    fun stop() {
        wanted = false
        worker.execute {
            val p = synchronized(lock) { process.also { process = null } }
            configured = false
            if (p != null) {
                Log.i(TAG, "stopping engine")
                runCatching { p.destroy() }
            }
            // An engine left over from an earlier process: ask it to exit.
            if (echo(400)) runCatching { httpGet("$BASE_URL/shutdown", 1000) }
        }
    }

    /**
     * Blocking: make sure the engine is wanted and running, then wait until it answers /echo.
     * Call off the main thread. Returns false when it isn't bundled or didn't come up in time.
     */
    fun awaitReady(timeoutMs: Long): Boolean {
        if (appContext == null || !isBundled()) return false
        if (echo(800)) return true
        start()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(300)
            if (echo(800)) return true
        }
        Log.w(TAG, "engine not ready after ${timeoutMs} ms")
        return false
    }

    fun isRunning(): Boolean = echo(800)

    private fun ensureRunning() {
        if (!wanted) return
        val ctx = appContext ?: return
        synchronized(lock) {
            val running = process
            if (running != null && isAlive(running)) return
        }
        // An engine from an earlier app process may still hold the port: adopt it.
        if (echo(600)) {
            configureCache()
            return
        }
        val bin = binary(ctx)
        if (!bin.isFile) {
            Log.w(TAG, "engine not bundled for this ABI: ${bin.absolutePath}")
            return
        }
        val dir = File(ctx.filesDir, "torrserver").apply { mkdirs() }
        val pb = ProcessBuilder(
            bin.absolutePath,
            "-p", PORT.toString(),
            "-i", "127.0.0.1",
            "-d", dir.absolutePath
        ).directory(dir).redirectErrorStream(true)
        pb.environment()["HOME"] = dir.absolutePath
        pb.environment()["TMPDIR"] = ctx.cacheDir.absolutePath
        val p = try {
            pb.start()
        } catch (t: Throwable) {
            Log.e(TAG, "engine failed to start", t)
            return
        }
        synchronized(lock) { process = p }
        Log.i(TAG, "engine started on $BASE_URL")
        Thread({
            var lines = 0
            runCatching {
                p.inputStream.bufferedReader().forEachLine { line ->
                    if (lines++ < MAX_LOG_LINES) Log.i(TAG, line.take(300))
                }
            }
        }, "torrserver-out").apply { isDaemon = true }.start()
        Thread({
            val code = runCatching { p.waitFor() }.getOrDefault(-1)
            onExit(p, code)
        }, "torrserver-watch").apply { isDaemon = true }.start()
        // Settle the cache once it answers.
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && isAlive(p)) {
            if (echo(800)) {
                configureCache()
                break
            }
            Thread.sleep(250)
        }
    }

    private fun onExit(p: Process, code: Int) {
        val restart = synchronized(lock) {
            if (process !== p) return
            process = null
            configured = false
            if (!wanted) return
            val now = System.currentTimeMillis()
            while (restartTimes.isNotEmpty() && now - restartTimes.peekFirst()!! > 60_000) restartTimes.pollFirst()
            if (restartTimes.size >= MAX_RESTARTS_PER_MINUTE) {
                Log.e(TAG, "engine exited ($code); too many restarts, waiting for the next play")
                restartTimes.clear()
                false
            } else {
                restartTimes.addLast(now)
                true
            }
        }
        Log.w(TAG, "engine exited ($code)${if (restart) ", restarting" else ""}")
        if (restart) {
            worker.execute {
                Thread.sleep(1500)
                ensureRunning()
            }
        }
    }

    /** Keep TorrServer's cache in RAM and modest (TorrServer `set` replaces all settings: get, edit, set). */
    private fun configureCache() {
        if (configured) return
        runCatching {
            val current = JSONObject(httpPost("$BASE_URL/settings", """{"action":"get"}""", 3000) ?: return)
            val cache = current.optLong("CacheSize", 0L)
            val useDisk = current.optBoolean("UseDisk", false)
            if (cache != CACHE_BYTES || useDisk) {
                current.put("CacheSize", CACHE_BYTES)
                current.put("UseDisk", false)
                val body = JSONObject().put("action", "set").put("sets", current).toString()
                httpPost("$BASE_URL/settings", body, 3000)
                Log.i(TAG, "cache set to ${CACHE_BYTES / (1024 * 1024)} MB in RAM")
            }
            configured = true
        }.onFailure { Log.w(TAG, "settings: ${it.message}") }
    }

    private fun isAlive(p: Process): Boolean = try {
        p.exitValue()
        false
    } catch (_: IllegalThreadStateException) {
        true
    }

    private fun echo(timeoutMs: Int): Boolean = runCatching {
        httpGet("$BASE_URL/echo", timeoutMs) != null
    }.getOrDefault(false)

    private fun httpGet(url: String, timeoutMs: Int): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPost(url: String, json: String, timeoutMs: Int): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(json.toByteArray()) }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }
}
