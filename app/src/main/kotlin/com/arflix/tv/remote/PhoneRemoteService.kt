package com.arflix.tv.remote

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException

/**
 * What plays on the TV, as a media session of this phone: with it come the controls in the
 * notification and on the lock screen, and volume keys that turn the TV up while it plays.
 */
@OptIn(UnstableApi::class)
class PhoneRemoteService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var following: Job? = null

    override fun onCreate() {
        super.onCreate()
        // The default number is the one of the music's controls.
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).setNotificationId(NOTIFICATION_ID).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.tv()?.let(::follow)
        super.onStartCommand(intent, flags, startId)
        return START_NOT_STICKY
    }

    private fun follow(tv: RemoteTv) {
        following?.cancel()
        closeSession()
        val client = RemoteTvClient(tv)
        val player = TvPlayer { command -> scope.launch { client.send(command) } }
        session = MediaSession.Builder(this, player).setId("arvio_remote")
            .setSessionActivity(
                PendingIntent.getActivity(this, 1, PhoneRemoteActivity.intent(this, tv), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            ).build().also(::addSession)
        following = scope.launch {
            var version = ""
            var failures = 0
            while (isActive) {
                try {
                    val state = client.state(version)
                    version = state.optString("v")
                    failures = 0
                    player.show(state.optJSONObject("playback"))
                } catch (_: RemoteTvClient.Unpaired) {
                    break
                } catch (_: IOException) {
                    // The TV is off: the controls go, and come back with it. In the background Android then ends this service.
                    if (++failures == MAX_FAILURES) {
                        player.show(null)
                        version = ""
                    }
                    delay(5_000)
                }
            }
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping ARVIO away on the phone ends the remote, never what plays on the TV. */
    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    private fun closeSession() {
        session?.run { removeSession(this); player.release(); release() }
        session = null
    }

    override fun onDestroy() {
        scope.cancel()
        closeSession()
        super.onDestroy()
    }

    companion object {
        private const val MAX_FAILURES = 6
        private const val NOTIFICATION_ID = 0x5EC2

        fun start(context: Context, tv: RemoteTv) {
            context.startService(Intent(context, PhoneRemoteService::class.java).putTv(tv))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PhoneRemoteService::class.java))
        }
    }
}

/** The TV's player as media3 sees one. It plays nothing here: [send] passes everything on. */
@OptIn(UnstableApi::class)
internal class TvPlayer(private val send: (JSONObject) -> Unit) : SimpleBasePlayer(Looper.getMainLooper()) {
    private var playback: JSONObject? = null
    /** When its position was true: the TV reports only news. */
    private var positionAt = 0L

    fun show(playback: JSONObject?) {
        this.playback = playback
        positionAt = remoteNow()
        invalidateState()
    }

    override fun getState(): State {
        val state = State.Builder().setDeviceInfo(TV)
        val p = playback ?: return state.setAvailableCommands(VOLUME).build()
        val isLive = p.optBoolean("live")
        val speed = p.optDouble("speed", 1.0)
        val played = if (p.optBoolean("playing")) ((remoteNow() - positionAt) * speed).toLong() else 0L
        val commands = VOLUME.buildUpon()
            .addAll(Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA)
            // Only what the player shows has a type. A channel of Live TV plays on.
            .addIf(Player.COMMAND_PLAY_PAUSE, p.has("type")).addIf(Player.COMMAND_STOP, p.has("type"))
            .addIf(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, !isLive)
            // The notification uses the first of each pair, the keys of a headset the second.
            .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, p.optBoolean("next")).addIf(Player.COMMAND_SEEK_TO_NEXT, p.optBoolean("next"))
            .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, p.optBoolean("previous")).addIf(Player.COMMAND_SEEK_TO_PREVIOUS, p.optBoolean("previous"))
            .build()
        val metadata = MediaMetadata.Builder().setTitle(p.optString("title")).setArtist(p.optString("subtitle"))
            .setArtworkUri(p.optString("artwork").takeIf { it.startsWith("https://") }?.let(Uri::parse)).build()
        val item = MediaItemData.Builder(p.optString("title") + p.optString("subtitle"))
            .setMediaItem(MediaItem.Builder().setMediaMetadata(metadata).build()).setMediaMetadata(metadata)
            .setIsSeekable(!isLive)
            .apply { p.optLong("duration").takeIf { it > 0 }?.let { setDurationUs(it * 1_000) } }
            .build()
        return state.setAvailableCommands(commands)
            .setPlaylist(listOf(item))
            .setPlaybackState(Player.STATE_READY)
            .setPlayWhenReady(p.optBoolean("playing"), Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .setPlaybackParameters(PlaybackParameters(speed.toFloat()))
            .setContentPositionMs(p.optLong("position") + played)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playback?.optBoolean("playing") != playWhenReady) press("playpause")
        // Shown at once; the TV's own answer follows.
        moveTo(contentPosition)
        playback?.put("playing", playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT -> press("next")
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS ->
                if (playback?.optBoolean("live") == true) send(JSONObject().put("t", "lastchannel")) else press("previous")
            else -> {
                send(JSONObject().put("t", "seek").put("ms", positionMs))
                moveTo(positionMs)
            }
        }
        return Futures.immediateVoidFuture()
    }

    private fun moveTo(positionMs: Long) {
        playback?.put("position", positionMs)
        positionAt = remoteNow()
    }

    override fun handleStop(): ListenableFuture<*> = handleSetPlayWhenReady(false)
    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> = press("volumeup")
    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> = press("volumedown")
    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> = press("mute")
    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private fun press(key: String): ListenableFuture<*> {
        send(RemoteTvClient.key(key))
        return Futures.immediateVoidFuture()
    }

    private companion object {
        val TV: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).build()
        val VOLUME: Player.Commands = Player.Commands.Builder()
            .addAll(Player.COMMAND_GET_DEVICE_VOLUME, Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS, Player.COMMAND_RELEASE).build()
    }
}
