package com.arflix.tv.p2p

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * Keeps the built-in TorrServer running while the app is in use and P2P torrents is on.
 * Removing the app from recents stops the engine; killing the app kills it with the process group.
 */
class TorrServerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        P2pSettings.init(this)
        TorrServerEngine.init(this)
        if (P2pSettings.isEnabled) {
            TorrServerEngine.start()
        } else {
            TorrServerEngine.stop()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        TorrServerEngine.stop()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    companion object {
        /** Follow the switch: start the engine when on, stop it when off. Safe from any thread. */
        fun sync(context: Context, enabled: Boolean) {
            val app = context.applicationContext ?: context
            TorrServerEngine.init(app)
            val intent = Intent(app, TorrServerService::class.java)
            if (enabled) {
                // startService is refused while the app is in the background (Android 8+);
                // the engine itself still starts, and the next play waits for it either way.
                runCatching { app.startService(intent) }.onFailure { TorrServerEngine.start() }
            } else {
                TorrServerEngine.stop()
                runCatching { app.stopService(intent) }
            }
        }
    }
}
