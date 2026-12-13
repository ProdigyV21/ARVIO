package com.arflix.tv.device

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class DeviceSnapshot(
    val identity: DeviceIdentity,
    val display: DisplayStats?,
    /** Null until the decoder list has been read (it takes a moment on slow boxes). */
    val media: MediaSupport?,
    val memory: MemoryStats,
    val storage: StorageStats,
    val network: NetworkStats,
    val power: PowerStats,
    val app: AppStats?,
    val uptimeMs: Long,
)

/**
 * One live reading of the device, shared by every row that shows it. It refreshes every two
 * seconds while something on screen collects it and stops a few seconds after the last one
 * leaves. The slower readings (ARVIO's own memory and storage, the decoder list, whether the
 * app is compiled) refresh less often.
 */
object DeviceMonitor {
    private const val TICK_MS = 2_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var shared: StateFlow<DeviceSnapshot?>? = null

    fun snapshots(context: Context): StateFlow<DeviceSnapshot?> =
        shared ?: synchronized(this) { shared ?: create(context.applicationContext).also { shared = it } }

    private fun create(app: Context): StateFlow<DeviceSnapshot?> = flow {
        val identity = DeviceStats.identity(app)
        val display = DeviceStats.display(app)
        var media: MediaSupport? = null
        var appStats: AppStats? = null
        var memory = DeviceStats.memory(app, measureApp = true)
        var storage = DeviceStats.storage(app, measureApp = true)
        fun snapshot() = DeviceSnapshot(
            identity = identity,
            display = display,
            media = media,
            memory = memory,
            storage = storage,
            network = DeviceStats.network(app),
            power = DeviceStats.power(app),
            app = appStats,
            uptimeMs = DeviceStats.uptimeMs(),
        )
        var tick = 0
        while (true) {
            if (tick > 0) {
                val previousMemory = memory
                memory = DeviceStats.memory(app, measureApp = tick % 3 == 0)
                    .let { if (it.appBytes == null) it.copy(appBytes = previousMemory.appBytes) else it }
                val previousStorage = storage
                storage = DeviceStats.storage(app, measureApp = tick % 8 == 0).let {
                    if (it.appCodeBytes != null) it
                    else it.copy(
                        appCodeBytes = previousStorage.appCodeBytes,
                        appDataBytes = previousStorage.appDataBytes,
                        appCacheBytes = previousStorage.appCacheBytes,
                    )
                }
            }
            emit(snapshot())
            if (media == null) {
                // After the first reading, so the rows show at once and these fill in.
                media = MediaCapabilities.read(app)
                appStats = DeviceStats.app(app)
                emit(snapshot())
            } else if (tick % 30 == 0) {
                appStats = DeviceStats.app(app)
                // Passthrough follows what is plugged in now (a receiver switched on, a soundbar).
                media = MediaCapabilities.read(app)
            }
            tick++
            delay(TICK_MS)
        }
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
}
