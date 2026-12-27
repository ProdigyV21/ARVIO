package com.arflix.tv.music

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The service is started by media3, not by Hilt, so it fetches the repository itself. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MusicServiceEntryPoint {
    fun musicRepository(): MusicRepository
}

/**
 * Plays the Music tab's queue in the background, with the system media notification and
 * lock screen controls that come with a media3 session.
 */
class MusicPlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var downloader: MusicAudioCache.SongDownloader? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Where a song's placeholder address led last time. Seeking past what is buffered opens the
     * song again, and asking a slow addon again would stall every seek; links can expire, so
     * this is forgotten after a while and whenever playback fails.
     */
    private class Resolved(val uri: Uri, val at: Long)
    private val resolved = object : LinkedHashMap<String, Resolved>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Resolved>?) = size > 50
    }

    private fun remembered(key: Uri, resolve: () -> Uri): Uri {
        val now = System.currentTimeMillis()
        synchronized(resolved) { resolved[key.toString()]?.takeIf { now - it.at < RESOLVED_TTL_MS }?.let { return it.uri } }
        val uri = resolve()
        synchronized(resolved) { resolved[key.toString()] = Resolved(uri, now) }
        return uri
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val renderers = DefaultRenderersFactory(this)
            // The bundled FFmpeg decoder covers formats the platform lacks (ALAC, older WMA, ...).
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        // Addon tracks carry a placeholder URI; the addon is asked for the real stream only
        // when the track is about to load, so a whole album queues without a request per track.
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val repository = EntryPointAccessors.fromApplication(applicationContext, MusicServiceEntryPoint::class.java).musicRepository()
        fun addonStream(uri: Uri): Uri {
            val base = uri.getQueryParameter("base") ?: throw IOException("Missing addon")
            val id = uri.getQueryParameter("id") ?: throw IOException("Missing track")
            val stream = runCatching { MusicAddonSource.resolveStream(http, base, id, uri.getQueryParameter("p")) }
                .getOrElse { throw MusicStreamException(MusicPlaybackProblem.classify(it), it) }
            return Uri.parse(stream)
        }
        // The player's screens only see an error's message, so it says what went wrong.
        fun <T> describingFailure(block: () -> T): T = try {
            block()
        } catch (e: MusicStreamException) {
            throw e
        } catch (e: Exception) {
            throw MusicStreamException(MusicPlaybackProblem.classify(e), e)
        }
        val dataSources = ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
            val uri = spec.uri
            when (uri.scheme) {
                MusicAddonSource.STREAM_SCHEME -> spec.withUri(remembered(uri) { addonStream(uri) })
                // A chart song: found in the user's own sources only now that it starts.
                MusicMatch.SCHEME -> spec.withUri(remembered(uri) {
                    val title = uri.getQueryParameter("t").orEmpty()
                    val track = describingFailure {
                        runBlocking {
                            MusicMatch.find(repository.currentSource(), title, uri.getQueryParameter("a").orEmpty(), uri.getQueryParameter("d")?.toIntOrNull() ?: 0)
                        }
                    }
                    val stream = Uri.parse(track.streamUrl)
                    if (stream.scheme == MusicAddonSource.STREAM_SCHEME) addonStream(stream) else stream
                })
                else -> spec
            }
        }
        // The player reads songs kept on the device but never writes them: the downloader alone
        // fetches each song whole, which a player holding the rest of the file open would block.
        val cache = MusicAudioCache.get(this)
        val playerSources = cache?.let {
            downloader = MusicAudioCache.SongDownloader(
                it, CacheDataSource.Factory().setCache(it).setUpstreamDataSourceFactory(dataSources)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR),
            )
            CacheDataSource.Factory().setCache(it).setUpstreamDataSourceFactory(dataSources)
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } ?: dataSources
        val player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(playerSources).setLoadErrorHandlingPolicy(SkipMissingSongs))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // The next song is ready before it is needed, also when the user skips to it.
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(PRELOAD_NEXT_US)
        // A chart song none of the user's sources has is skipped instead of stopping the queue.
        // The songs after it are checked several at once, so a chart the sources know little of
        // starts at its first song that does play rather than failing one song at a time.
        player.addListener(object : Player.Listener {
            private var skip: Job? = null
            private var ahead: Job? = null

            override fun onPlayerError(error: PlaybackException) {
                skip?.cancel()
                if (!isMissingSong(error)) {
                    // The remembered link may have expired; the next try asks the addon again.
                    synchronized(resolved) { resolved.clear() }
                    return
                }
                val stuck = player.currentMediaItem ?: return
                val order = upcoming(player, Int.MAX_VALUE)
                if (order.isEmpty()) return
                MusicMatch.setSkipping(true)
                skip = scope.launch {
                    try {
                        val source = withContext(Dispatchers.IO) { repository.currentSource() }
                        val items = order.map { player.getMediaItemAt(it) }
                        val found = MusicMatch.firstAvailable(source, items.map(::placeholderSong)) ?: return@launch
                        // Only while the player still waits on that song: the user may have moved on.
                        val target = order[found]
                        if (player.currentMediaItem !== stuck || player.playerError == null) return@launch
                        if (target >= player.mediaItemCount || player.getMediaItemAt(target).mediaId != items[found].mediaId) return@launch
                        player.seekToDefaultPosition(target)
                        player.prepare()
                        player.play()
                    } finally {
                        if (skip === coroutineContext[Job]) MusicMatch.setSkipping(false)
                    }
                }
            }

            override fun onEvents(p: Player, events: Player.Events) {
                // Another song or another queue: whatever was being looked for no longer matters.
                if (player.playbackState != Player.STATE_IDLE || player.mediaItemCount == 0) {
                    skip?.cancel()
                    MusicMatch.setSkipping(false)
                }
                if (!events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) return
                val songs = upcoming(player, LOOK_AHEAD).mapNotNull { placeholderSong(player.getMediaItemAt(it)) }
                ahead?.cancel()
                if (songs.isEmpty()) return
                ahead = scope.launch {
                    val source = withContext(Dispatchers.IO) { repository.currentSource() }
                    MusicMatch.lookAhead(source, songs)
                }
            }
        })

        // Once a song plays (its link is known by then), the rest of it downloads in the background.
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val uri = player.currentMediaItem?.localConfiguration?.uri
                when {
                    uri == null -> downloader?.follow(null)
                    player.playbackState == Player.STATE_READY -> downloader?.follow(uri)
                }
            }
        })

        val builder = MediaSession.Builder(this, player)
            .setId("arvio_music")
            .setCallback(object : MediaSession.Callback {
                // Controllers do not pass a media item's URI on; it travels in requestMetadata.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { item ->
                        val uri = item.requestMetadata.mediaUri
                        if (item.localConfiguration == null && uri != null) item.buildUpon().setUri(uri).build() else item
                    }.toMutableList()
                )
            })
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        }
        session = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        MusicMatch.setSkipping(false)
        downloader?.release()
        downloader = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /** Queue positions after the current song in play order, the shuffle and "repeat all" included. */
    private fun upcoming(player: Player, max: Int): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        val current = player.currentMediaItemIndex
        val order = mutableListOf<Int>()
        var i = current
        while (order.size < minOf(max, timeline.windowCount - 1)) {
            i = timeline.getNextWindowIndex(i, repeat, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || i == current) break
            order += i
        }
        return order
    }

    /** The song a chart placeholder stands for, or null for a song with a stream of its own. */
    private fun placeholderSong(item: MediaItem): MusicMatch.Song? {
        val uri = item.localConfiguration?.uri?.takeIf { it.scheme == MusicMatch.SCHEME } ?: return null
        return MusicMatch.Song(
            uri.getQueryParameter("t").orEmpty(), uri.getQueryParameter("a").orEmpty(),
            uri.getQueryParameter("d")?.toIntOrNull() ?: 0,
        )
    }

    /** Asking again does not help when no source has the song, so the player hears it at once. */
    @OptIn(UnstableApi::class)
    private object SkipMissingSongs : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
            if (isMissingSong(loadErrorInfo.exception)) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }

    private companion object {
        const val RESOLVED_TTL_MS = 30 * 60_000L
        /** How many songs ahead are looked up while one plays. */
        const val LOOK_AHEAD = 6
        /** How much of the next song is loaded while the current one plays. */
        const val PRELOAD_NEXT_US = 10_000_000L

        fun isMissingSong(error: Throwable) = generateSequence(error) { it.cause }.any { it is MusicMatchMissingException }
    }
}
