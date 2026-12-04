package com.arflix.tv.p2p

import android.content.Context
import java.io.File

/**
 * Sideload build: a small built-in torrent engine (libtorrent4j, MIT / libtorrent BSD) behind a
 * localhost HTTP server. It runs only while "P2P torrents" is on, starts on first use and is
 * stopped (cache deleted) when the switch goes off.
 *
 * The server answers the few endpoints ARVIO's torrent resolver already uses:
 *   GET  /echo
 *   GET  /stream?m3u&link=<magnet | info hash | .torrent URL>  -> m3u of the torrent's files
 *   GET  /play/<hash>?index=<1-based file index>              -> the file, with Range support
 *   POST /torrents {"action":"get","hash":"..."}               -> live peers / seeds / speed
 */
object BuiltInTorrentEngine {
    const val AVAILABLE = true

    @Volatile private var appContext: Context? = null
    @Volatile private var server: TorrentHttpServer? = null
    private val lock = Any()

    fun init(context: Context) {
        appContext = context.applicationContext ?: context
    }

    /** Follows the P2P switch: off stops the engine and frees its cache. Never starts it. */
    fun sync(enabled: Boolean) {
        if (enabled) return
        val running = synchronized(lock) { server.also { server = null } } ?: return
        Thread({ running.stop() }, "arvio-p2p-stop").start()
    }

    fun runningBaseUrl(): String? = server?.baseUrl

    /**
     * Starts the engine if needed (only while P2P is on) and returns its base URL, or null.
     * Blocking: call from a background thread.
     */
    fun awaitReady(timeoutMs: Long): String? {
        if (!P2pSettings.isEnabled) return null
        server?.let { return it.baseUrl }
        val ctx = appContext ?: return null
        return synchronized(lock) {
            server?.baseUrl ?: runCatching {
                val dir = File(ctx.cacheDir, "p2p")
                TorrentHttpServer(dir).also { it.start(timeoutMs) ; server = it }.baseUrl
            }.onFailure { android.util.Log.w("BuiltInTorrentEngine", "start failed", it) }.getOrNull()
        }
    }
}
