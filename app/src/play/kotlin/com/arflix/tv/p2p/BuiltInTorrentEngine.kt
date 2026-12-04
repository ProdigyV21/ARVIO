package com.arflix.tv.p2p

import android.content.Context

/**
 * Play build: no built-in torrent engine. Torrent sources (when "P2P torrents" is on)
 * play only through an external TorrServer.
 */
object BuiltInTorrentEngine {
    const val AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun init(context: Context) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun sync(enabled: Boolean) = Unit

    /** Base URL of a running engine, or null. */
    fun runningBaseUrl(): String? = null

    @Suppress("UNUSED_PARAMETER")
    fun awaitReady(timeoutMs: Long): String? = null
}
