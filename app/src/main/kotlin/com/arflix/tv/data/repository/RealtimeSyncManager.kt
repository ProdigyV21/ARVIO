package com.arflix.tv.data.repository

import android.os.SystemClock
import android.util.Log
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.AppForeground
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.Constants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/** CONNECTED only while this device is listening for other devices' changes. */
enum class CloudSyncStatus { CONNECTED, RECONNECTING, NOT_SIGNED_IN }

/**
 * Brings changes from the account's other devices here within seconds, whatever screen is open.
 *
 * While the app is on screen it listens on the live channel ([LiveSyncChannel]) and reads the
 * account when another device saved. Without that channel it asks once a minute whether the account
 * changed, which downloads nothing. A film that is playing is never disturbed: the change waits
 * until the player closes.
 */
@Singleton
class RealtimeSyncManager @Inject constructor(
    private val cloudSyncRepository: CloudSyncRepository,
    private val authRepository: AuthRepository,
    private val idleReturnCoordinator: IdleReturnCoordinator
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val schedule = LiveSyncSchedule(SystemClock::elapsedRealtime)
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private var checkedBefore = false

    private val _syncStatusFlow = MutableStateFlow(CloudSyncStatus.NOT_SIGNED_IN)
    val syncStatusFlow: StateFlow<CloudSyncStatus> = _syncStatusFlow.asStateFlow()

    private val channel by lazy {
        LiveSyncChannel(
            client = OkHttpClient.Builder().dns(OkHttpProvider.dns).build(),
            access = authRepository::getLiveChannel,
            onConnected = { connected ->
                if (!connected) authRepository.livePeers = null
                _syncStatusFlow.value = if (connected) CloudSyncStatus.CONNECTED else CloudSyncStatus.RECONNECTING
            },
            onMessage = ::onMessage,
            clock = SystemClock::elapsedRealtime,
        )
    }

    /** This device saved. [behind]: the account also held another device's changes it has not read yet. */
    fun onPushed(behind: Boolean) {
        if (behind) requestRead(isProgress = false)
    }

    @Synchronized
    fun start() {
        if (job?.isActive == true || !Constants.USE_NETLIFY_CLOUD_SYNC) return
        job = scope.launch {
            AppForeground.visible
                // Stepping out for a moment keeps the connection.
                .transformLatest { visible ->
                    if (!visible) delay(BACKGROUND_GRACE_MS)
                    emit(visible)
                }
                .distinctUntilChanged()
                .collectLatest { visible -> if (visible) listen() }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        schedule.clear()
        authRepository.livePeers = null
        _syncStatusFlow.value = CloudSyncStatus.NOT_SIGNED_IN
    }

    private suspend fun listen() = coroutineScope {
        _syncStatusFlow.value = CloudSyncStatus.RECONNECTING
        launch { channel.run() }
        launch { checkNowAndThen() }
        readWhenChanged()
    }

    private fun onMessage(message: LiveSyncMessage) {
        when (message) {
            is LiveSyncMessage.Peers -> authRepository.livePeers = message.count
            is LiveSyncMessage.Changed ->
                if (message.origin != authRepository.syncClientId && cloudSyncRepository.isNewRemoteRevision(message.revision)) {
                    requestRead(message.isProgress)
                }
        }
    }

    private fun requestRead(isProgress: Boolean) {
        schedule.request(isProgress)
        changed.trySend(Unit)
    }

    /** What was saved while this device was not listening, and everything when it cannot listen at all. */
    private suspend fun checkNowAndThen() {
        // Starting the app reads the account by itself.
        if (!checkedBefore) delay(FIRST_CHECK_MS)
        checkedBefore = true
        syncStatusFlow.collectLatest { status ->
            // Each new connection checks at once; before that there is nothing to have missed.
            if (status != CloudSyncStatus.CONNECTED) delay(CHECK_UNCONNECTED_MS)
            while (true) {
                attempt("check") { if (cloudSyncRepository.remoteHasNews()) requestRead(isProgress = false) }
                delay(if (status == CloudSyncStatus.CONNECTED) CHECK_CONNECTED_MS else CHECK_UNCONNECTED_MS)
            }
        }
    }

    private suspend fun readWhenChanged() {
        while (true) {
            val wait = schedule.delayMs()
            if (wait == null) {
                changed.receive()
                continue
            }
            // A more urgent change can shorten the wait.
            if (wait > 0L && withTimeoutOrNull(wait) { changed.receive() } != null) continue
            idleReturnCoordinator.playerOpen.first { open -> !open }
            schedule.readStarted()
            attempt("read") { cloudSyncRepository.pullFromCloud() }
            schedule.readEnded()
        }
    }

    private suspend fun attempt(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Account $what failed: ${e.message}")
            if (e !is java.io.IOException) AppLogger.recordException(e, mapOf("error_area" to "CloudSync", "cloud_flow" to "live_$what"))
        }
    }

    private companion object {
        const val TAG = "RealtimeSync"
        const val BACKGROUND_GRACE_MS = 30_000L
        const val FIRST_CHECK_MS = 8_000L
        const val CHECK_UNCONNECTED_MS = 60_000L
        const val CHECK_CONNECTED_MS = 10 * 60 * 1000L
    }
}
