@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.session

import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.cinterop.useContents
import platform.Foundation.dataWithContentsOfURL
import platform.MediaPlayer.*

/** What plays, on the lock screen and in Control Center, with the buttons that go with it. */
class MediaSession internal constructor(val player: Player, val id: String, private val calls: Callback, internal val open: PendingIntent?) {
    class ControllerInfo internal constructor(val packageName: String)
    interface Callback { fun onAddMediaItems(mediaSession: MediaSession, controller: ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems) }
    class Builder(c: Context, private val p: Player) { private var id = ""; private var k: Callback = object : Callback {}; private var a: PendingIntent? = null; fun setId(s: String) = apply { id = s }; fun setCallback(x: Callback) = apply { k = x }; fun setSessionActivity(x: PendingIntent) = apply { a = x }; fun build() = MediaSession(p, id, k, a) }
    internal fun filled(l: List<MediaItem>): List<MediaItem> = calls.onAddMediaItems(this, ME, l.toMutableList()).get()
    private val ear = object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) { if (player.isPlaying || NowPlaying.one === this@MediaSession || NowPlaying.one == null) NowPlaying.show(this@MediaSession) } }
    init { player.addListener(ear); if (player.mediaItemCount > 0) NowPlaying.show(this) }
    fun setSessionActivity(x: PendingIntent) {}
    fun release() { player.removeListener(ear); NowPlaying.gone(this) }
    internal companion object { val ME = ControllerInfo("com.arvio.tv") }
}
private object NowPlaying {
    var one: MediaSession? = null; private var wired = false; private var art: String? = null; private var image: MPMediaItemArtwork? = null
    private fun MPRemoteCommand.on(f: (MPRemoteCommandEvent?) -> Unit) { addTargetWithHandler { e -> val s = one
            if (s != null) f(e)
            if (s == null) MPRemoteCommandHandlerStatusNoActionableNowPlayingItem else MPRemoteCommandHandlerStatusSuccess } }
    private fun go() { val p = one?.player ?: return; if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
    private fun toggle() { val p = one?.player ?: return; if (p.playWhenReady) p.pause() else go() }
    private fun wire() { if (wired) return; wired = true; val c = MPRemoteCommandCenter.sharedCommandCenter()
        c.playCommand.on { go() }; c.pauseCommand.on { one?.player?.pause() }; c.togglePlayPauseCommand.on { toggle() }; c.stopCommand.on { one?.player?.stop() }; c.nextTrackCommand.on { one?.player?.seekToNext() }; c.previousTrackCommand.on { one?.player?.seekToPrevious() }
        c.changePlaybackPositionCommand.on { e -> (e as? MPChangePlaybackPositionCommandEvent)?.let { one?.player?.seekTo((it.positionTime * 1000).toLong()) } } }
    fun show(s: MediaSession) { wire(); one = s; val p = s.player; val c = MPRemoteCommandCenter.sharedCommandCenter(); val center = MPNowPlayingInfoCenter.defaultCenter(); if (p.currentMediaItem == null) { center.nowPlayingInfo = null; return }
        fun has(x: Int) = p.isCommandAvailable(x)
        c.playCommand.enabled = has(Player.COMMAND_PLAY_PAUSE); c.pauseCommand.enabled = has(Player.COMMAND_PLAY_PAUSE); c.togglePlayPauseCommand.enabled = has(Player.COMMAND_PLAY_PAUSE); c.nextTrackCommand.enabled = has(Player.COMMAND_SEEK_TO_NEXT) && p.hasNextMediaItem(); c.previousTrackCommand.enabled = has(Player.COMMAND_SEEK_TO_PREVIOUS); c.changePlaybackPositionCommand.enabled = has(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) && p.isCurrentMediaItemSeekable
        val m = p.mediaMetadata; val i = HashMap<Any?, Any?>(); (m.title ?: m.displayTitle)?.let { i[MPMediaItemPropertyTitle] = it.toString() }; (m.artist ?: m.subtitle)?.let { i[MPMediaItemPropertyArtist] = it.toString() }; m.albumTitle?.let { i[MPMediaItemPropertyAlbumTitle] = it.toString() }; if (p.duration > 0) i[MPMediaItemPropertyPlaybackDuration] = p.duration / 1000.0 else i[MPNowPlayingInfoPropertyIsLiveStream] = p.duration == C.TIME_UNSET && p.isCurrentMediaItemLive
        i[MPNowPlayingInfoPropertyElapsedPlaybackTime] = p.currentPosition / 1000.0; i[MPNowPlayingInfoPropertyPlaybackRate] = if (p.isPlaying) p.playbackParameters.speed.toDouble() else 0.0
        val u = m.artworkUri?.toString(); if (u != art) { art = u; image = null; if (u != null) picture(u) }; image?.let { i[MPMediaItemPropertyArtwork] = it }; center.nowPlayingInfo = i }
    private fun picture(u: String) { Thread { val d = (if (u.startsWith("/")) platform.Foundation.NSURL.fileURLWithPath(u) else platform.Foundation.NSURL.URLWithString(u))?.let { platform.Foundation.NSData.dataWithContentsOfURL(it) }; val g = d?.let { platform.UIKit.UIImage.imageWithData(it) } ?: return@Thread; val a = MPMediaItemArtwork(boundsSize = g.size) { _ -> g }; Handler(Looper.getMainLooper()).post { if (art == u) { image = a; one?.let { show(it) } } } }.start() }
    fun gone(s: MediaSession) { if (one !== s) return; one = null; art = null; image = null; MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null }
}
interface MediaNotification { interface Provider }
class DefaultMediaNotificationProvider : MediaNotification.Provider { class Builder(c: Context) { fun setNotificationId(i: Int) = this; fun setChannelId(s: String) = this; fun setChannelName(i: Int) = this; fun build() = DefaultMediaNotificationProvider() } }
abstract class MediaSessionService : Service() {
    private val mine = ArrayList<MediaSession>(); val sessions: List<MediaSession> get() = mine; abstract fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession?
    fun addSession(s: MediaSession) { if (s !in mine) mine.add(s) }; fun removeSession(s: MediaSession) { mine.remove(s) }; fun setMediaNotificationProvider(p: MediaNotification.Provider) {}; override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
}
class SessionToken(c: Context, internal val who: ComponentName)
/** On Android this talks to the service in its own way; here both are in the same place, so it is the player with the session's rules. */
class MediaController internal constructor(private val p: Player, private val s: MediaSession) : Player by p {
    class Builder(c: Context, private val t: SessionToken) { fun buildAsync(): ListenableFuture<MediaController> { val f = SettableFuture.create<MediaController>(); Handler(Looper.getMainLooper()).post { val s = (t.who.kclass?.let { android.content.Services.running(it) } as? MediaSessionService)?.onGetSession(MediaSession.ME); if (s == null) f.setException(IllegalStateException("No session")) else f.set(MediaController(s.player, s)) }; return f } }
    val isConnected get() = true
    override fun setMediaItems(items: List<MediaItem>) = p.setMediaItems(s.filled(items)); override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) = p.setMediaItems(s.filled(items), resetPosition); override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) = p.setMediaItems(s.filled(items), startIndex, startPositionMs)
    override fun setMediaItem(item: MediaItem) = setMediaItems(listOf(item)); override fun setMediaItem(item: MediaItem, startPositionMs: Long) = setMediaItems(listOf(item), 0, startPositionMs); override fun setMediaItem(item: MediaItem, resetPosition: Boolean) = setMediaItems(listOf(item), resetPosition)
    override fun addMediaItem(item: MediaItem) = p.addMediaItems(s.filled(listOf(item))); override fun addMediaItem(index: Int, item: MediaItem) = p.addMediaItems(index, s.filled(listOf(item))); override fun addMediaItems(items: List<MediaItem>) = p.addMediaItems(s.filled(items)); override fun addMediaItems(index: Int, items: List<MediaItem>) = p.addMediaItems(index, s.filled(items)); override fun replaceMediaItem(index: Int, item: MediaItem) = p.replaceMediaItem(index, s.filled(listOf(item))[0])
    /** Letting go of the controller leaves the music playing, as on Android. */
    override fun release() {}
    companion object { fun releaseFuture(f: java.util.concurrent.Future<out MediaController>) { f.cancel(false) } }
}
