@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.exoplayer
import arvio.compat.text.Regex
import arvio.compat.text.contains
import arvio.compat.text.replace
import arvio.compat.text.split

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.text.SubtitleFile
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TimedCues
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.TrackSelector
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import arvio.compat.player.*
import org.json.JSONArray

fun interface VideoFrameMetadataListener { fun onVideoFrameAboutToBeRendered(presentationTimeUs: Long, releaseTimeNs: Long, format: Format, mediaFormat: Any?) }

/** Media3's player as the app knows it, with mpv doing the playing. Everything happens on the main thread, as on Android. */
class ExoPlayer internal constructor(private val b: Builder) : Player, MpvEvents {
    class PreloadConfiguration(val targetPreloadDurationUs: Long) { companion object { val DEFAULT = PreloadConfiguration(C.TIME_UNSET) } }
    class Builder(internal val c: Context, internal var renderers: RenderersFactory? = null) { internal var sources: MediaSource.Factory? = null; internal var load: LoadControl? = null; internal var selector: TrackSelector? = null; internal var attrs = AudioAttributes.DEFAULT; internal var seek = SeekParameters.DEFAULT
        fun setMediaSourceFactory(f: MediaSource.Factory) = apply { sources = f }; fun setRenderersFactory(f: RenderersFactory) = apply { renderers = f }; fun setLoadControl(l: LoadControl) = apply { load = l }; fun setTrackSelector(t: TrackSelector) = apply { selector = t }; fun setBandwidthMeter(m: Any) = this; fun setAudioAttributes(a: AudioAttributes, focus: Boolean) = apply { attrs = a }; fun setHandleAudioBecomingNoisy(x: Boolean) = this; fun setWakeMode(m: Int) = this; fun setSeekParameters(p: SeekParameters) = apply { seek = p }; fun setLooper(l: Looper) = this; fun setSeekBackIncrementMs(x: Long) = this; fun setSeekForwardIncrementMs(x: Long) = this; fun setVideoScalingMode(m: Int) = this; fun setReleaseTimeoutMs(x: Long) = this; fun setStuckPlayingDetectionTimeoutMs(x: Int) = this; fun setStuckBufferingDetectionTimeoutMs(x: Int) = this; fun setVideoChangeFrameRateStrategy(x: Int) = this; fun setUseLazyPreparation(x: Boolean) = this; fun setName(s: String) = this; fun build() = ExoPlayer(this) }

    /** A subtitle file that belongs to the film. It is read when it is chosen, and shown from here. */
    private class Side(val config: MediaItem.SubtitleConfiguration, val n: Int) { var lines: List<TimedCues>? = null; var asked = false; val group = TrackGroup("side$n", Format.Builder().setId("${n + 1}:${config.id ?: ""}").setLabel(config.label).setLanguage(config.language?.let { iso(it) }).setSampleMimeType(config.mimeType).setSelectionFlags(config.selectionFlags).setRoleFlags(config.roleFlags).build()) }
    private val texts: TextOutput = object : TextOutput { override fun onCues(cueGroup: CueGroup) = cues(cueGroup) }.let { b.renderers?.textOutput(it) ?: it }
    private class Item(val source: MediaSource) { val item get() = source.mediaItem }
    private val ui = Handler(Looper.getMainLooper()); private val work = java.util.concurrent.Executors.newSingleThreadExecutor(); private val m: MpvHandle; val audioSessionId: Int; val trackSelector: TrackSelector? get() = b.selector; private val sources: MediaSource.Factory = b.sources ?: DefaultMediaSourceFactory(b.c)
    private val ears = ArrayList<Player.Listener>(); private val watchers = ArrayList<AnalyticsListener>(); private val items = ArrayList<Item>(); private var order = IntArray(0)
    private var released = false; private var ready = false; private var round = 0; private var bridged: List<Bridged> = emptyList()
    private var loaded = false; private var shown = false; private var first = false; private var starving = false; private var ended = false; private var pos = 0.0; private var dur = 0.0; private var cacheEnd = 0.0; private var idleCache = false; private var target = C.TIME_UNSET; private var trackJson = ""; private var sides = emptyList<Side>(); private var side: Side? = null; private var ids = HashMap<TrackGroup, Pair<String, Int>>(); private var drops = 0; private var tries = 0; private var lastLog = ""; private var httpCode = 0; private var dropTime = 0L
    private var state = Player.STATE_IDLE; private var wasPlaying = false; private var wasLoading = false; private val news = HashSet<Int>(); private var telling = false
    val analyticsCollector get() = this; val playbackLooper: Looper get() = Looper.getMainLooper(); val videoDecoderCounters: DecoderCounters? = DecoderCounters(); val audioDecoderCounters: DecoderCounters? = DecoderCounters()
    var videoFormat: Format? = null; private set
    var audioFormat: Format? = null; private set
    internal val picture get() = m.view
    internal val handle get() = m
    /** mpv itself draws subtitles that are pictures; texts go to the app. */
    internal var hideText = false; set(v) { if (field != v) { field = v; whoDraws() } }
    /** Sound and subtitle timing, in microseconds. */
    var audioDelayUs = 0L; set(v) { field = v; m.set("audio-delay", (v / 1e6).toString()) }
    var subtitleDelayUs = 0L; set(v) { field = v; m.set("sub-delay", (v / 1e6).toString()) }

    init {
        m = (Players.host ?: throw IllegalStateException("No player")).create(this, b.attrs.contentType == C.AUDIO_CONTENT_TYPE_MUSIC); audioSessionId = ++sessions; Players.open[audioSessionId] = this
        val l = b.load; if (l != null) { m.set("demuxer-readahead-secs", (l.aheadMs / 1000).toString()); if (l.bytes > 0) m.set("demuxer-max-bytes", l.bytes.toString()); m.set("demuxer-max-back-bytes", if (l.backMs > 0) (50L shl 20).toString() else (8 shl 20).toString()); m.set("cache-pause-wait", (l.againMs / 1000.0).toString()) }
        for (p in listOf("time-pos", "duration", "paused-for-cache", "demuxer-cache-time", "demuxer-cache-idle", "eof-reached", "track-list", "video-params", "audio-params", "sub-text", "frame-drop-count", "container-fps", "video-bitrate")) m.observe(p)
        android.media.audiofx.Effects.of(audioSessionId).let { if (it.isNotEmpty()) effects(it) }
        (b.selector as? DefaultTrackSelector)?.apply = { trackSelectionParameters = it }
    }
    /** Fit, fill or crop, with Media3's numbers. */
    internal fun look(mode: Int) { m.set("keepaspect", if (mode == 3) "no" else "yes"); m.set("panscan", if (mode == 4) "1.0" else "0.0") }
    private var fx = ""; private var dubFx = ""
    internal fun effects(f: String) { if (released || f == fx) return; fx = f; filters() }
    private fun filters() = m.set("af", listOfNotNull(dubFx.ifEmpty { null }?.let { "@dub:lavfi=[$it]" }, fx.ifEmpty { null }?.let { "@fx:lavfi=[$it]" }).joinToString(","))

    // ---- who listens along, and the dub
    private var hearing: Hearing? = null; private var taps = emptyList<androidx.media3.extractor.SoundTap>(); private var heard: Format? = null; private var current: Plan? = null
    /** A channel is read twice from one download; on once anybody wanted to listen to one. */
    private var sharing = false
    private val voice = VoicePlayer { d -> if (dubFx.isNotEmpty()) { m.command(listOf("af-command", "dub", "volume", (1f - d).toString(), "volume@o")); m.command(listOf("af-command", "dub", "volume", (d * 0.6f).toString(), "volume@s")) } }
    private var held = false; private var going = false; private var ticking = false
    private fun hear() { val f = audioFormat ?: return; val s = items.getOrNull(currentMediaItemIndex)?.source ?: return; val p = current ?: return; if (f == heard || s.extraAudio != null || (taps.isEmpty() && b.renderers?.hears == null && b.renderers?.voiceOver == null)) return
        hearing?.close(); heard = f; val live = dur <= 0.0; val stream = f.id?.substringAfter(':')?.toIntOrNull()?.minus(1) ?: -1; val n = round
        hearing = Hearing(p, s.mediaItem.localConfiguration?.uri?.toString() ?: "", live, ((m.get("demuxer-start-time")?.toDoubleOrNull() ?: -1e-6) * 1e6).toLong(), f, stream, taps, s.reads.lines, { b.renderers?.hears }) { ui.post { if (n == round && !released && !sharing) again() } }.also { it.positionUs = (pos * 1e6).toLong(); it.loadedUs = (cacheEnd * 1e6).toLong(); if (!live || p.bridge?.share != null) it.start() } }
    /** Loads the same thing once more, now kept for two readers. */
    private fun again() { sharing = true; val at = if (isCurrentMediaItemLive) C.TIME_UNSET else currentPosition; val t = tries; unload(); tries = t; target = at; load(); update() }
    private fun tick() { if (released || !loaded) { ticking = false; return }; val us = (pos * 1e6).toLong()
        hearing?.let { h -> h.positionUs = us; h.loadedUs = maxOf(us, (cacheEnd * 1e6).toLong()); if (isCurrentMediaItemLive && current?.bridge?.share == null && !sharing && h.wanted()) { again(); ui.postDelayed(::tick, 50); return } }
        val v = b.renderers?.voiceOver
        if (v != null) { val want = if (!v.enabled) "" else when (val c = audioFormat?.channelCount ?: 2) { 1 -> "volume@o=1"; 3, 5, 6, 7, 8 -> "aformat=channel_layouts=5.1,asplit[a][b];[a]pan=5.1|FL=FL|FR=FR|LFE=LFE|BL=BL|BR=BR[r];[b]pan=5.1|FC=FC,volume@o=1[c];[r][c]amix=inputs=2:normalize=0"; else -> (if (c == 2) "" else "aformat=channel_layouts=stereo,") + "asplit[a][b];[a]volume@o=1[r];[b]pan=stereo|FL=0.5*FL-0.5*FR|FR=0.5*FR-0.5*FL,volume@s=0[c];[r][c]amix=inputs=2:normalize=0" }; if (want != dubFx) { dubFx = want; filters() } }
        if (v != null && v.enabled && v.stops) going = false
        if (!going && shown && playWhenReady) hold((v != null && v.enabled && v.stops) || b.load?.holds(us, totalBufferedDuration * 1000) == true)
        if (v != null) voice.step(v, us, isPlaying, playbackParameters.speed, volume)
        ui.postDelayed(::tick, if (v?.enabled == true || held) 50 else 200) }
    private fun hold(x: Boolean) { going = !x; if (x == held) return; held = x; m.set("pause", if (playWhenReady && !held) "no" else "yes"); update() }
    private fun jump(ms: Long) { going = false; hearing?.jumped(ms * 1000); b.renderers?.voiceOver?.let { if (it.enabled) it.onJump() } }

    // ---- listeners
    override fun addListener(listener: Player.Listener) { if (listener !in ears) ears.add(listener) }; override fun removeListener(listener: Player.Listener) { ears.remove(listener) }
    fun addAnalyticsListener(l: AnalyticsListener) { watchers.add(l) }; fun removeAnalyticsListener(l: AnalyticsListener) { watchers.remove(l) }
    private fun tell(e: Int, f: (Player.Listener) -> Unit) { news.add(e); ears.toList().forEach { if (it in ears) f(it) }; if (!telling) { telling = true; ui.post { telling = false; val x = Player.Events(news.toSet()); news.clear(); if (!released) ears.toList().forEach { it.onEvents(this, x) } } } }
    private fun watch(f: (AnalyticsListener, AnalyticsListener.EventTime) -> Unit) { if (watchers.isNotEmpty()) { val t = AnalyticsListener.EventTime(android.os.SystemClock.elapsedRealtime(), currentPosition, totalBufferedDuration); watchers.toList().forEach { f(it, t) } } }
    private fun update() { if (released) return
        val s = if (!ready || playerError != null) Player.STATE_IDLE else if (items.isEmpty() || ended) Player.STATE_ENDED else if (!loaded || !shown || starving || held) Player.STATE_BUFFERING else Player.STATE_READY
        if (s != state) { state = s; tell(Player.EVENT_PLAYBACK_STATE_CHANGED) { it.onPlaybackStateChanged(s) } }; val k = isLoading; if (k != wasLoading) { wasLoading = k; tell(Player.EVENT_IS_LOADING_CHANGED) { it.onIsLoadingChanged(k) } }
        val p = isPlaying; if (p != wasPlaying) { wasPlaying = p; tell(Player.EVENT_IS_PLAYING_CHANGED) { it.onIsPlayingChanged(p) }; if (p) watch { l, t -> l.onAudioPositionAdvancing(t, System.currentTimeMillis()) } } }

    // ---- the queue
    private fun made(i: MediaItem) = Item(sources.createMediaSource(i))
    private fun reorder() { order = items.indices.toList().let { if (shuffleModeEnabled) it.shuffled() else it }.toIntArray() }
    private fun put(l: List<Item>, at: Int, ms: Long) { items.clear(); items.addAll(l); reorder(); currentMediaItemIndex = if (at == C.INDEX_UNSET) (if (shuffleModeEnabled && order.isNotEmpty()) order[0] else 0) else at; timeline(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED); moved(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED); begin(ms) }
    private fun timeline(r: Int) { val t = currentTimeline; tell(Player.EVENT_TIMELINE_CHANGED) { it.onTimelineChanged(t, r) } }
    private fun moved(r: Int) { val i = currentMediaItem; tell(Player.EVENT_MEDIA_ITEM_TRANSITION) { it.onMediaItemTransition(i, r) }; val d = mediaMetadata; tell(Player.EVENT_MEDIA_METADATA_CHANGED) { it.onMediaMetadataChanged(d) } }
    /** Starts the current item over from a position; only really loads once the app called prepare. */
    private fun begin(ms: Long) { unload(); target = if (ms == C.TIME_UNSET || ms <= 0) C.TIME_UNSET else ms; tries = 0; if (ready && items.isNotEmpty()) load(); update() }
    override fun setMediaItems(items: List<MediaItem>) = put(items.map(::made), C.INDEX_UNSET, C.TIME_UNSET); override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) = if (resetPosition) setMediaItems(items) else put(items.map(::made), currentMediaItemIndex, currentPosition); override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) = put(items.map(::made), startIndex, startPositionMs)
    override fun setMediaItem(item: MediaItem) = setMediaItems(listOf(item)); override fun setMediaItem(item: MediaItem, startPositionMs: Long) = setMediaItems(listOf(item), 0, startPositionMs); override fun setMediaItem(item: MediaItem, resetPosition: Boolean) = setMediaItems(listOf(item), resetPosition)
    fun setMediaSource(s: MediaSource) = put(listOf(Item(s)), C.INDEX_UNSET, C.TIME_UNSET); fun setMediaSource(s: MediaSource, startPositionMs: Long) = put(listOf(Item(s)), 0, startPositionMs); fun setMediaSource(s: MediaSource, resetPosition: Boolean) = if (resetPosition) setMediaSource(s) else setMediaSource(s, currentPosition); fun setMediaSources(l: List<MediaSource>) = put(l.map { Item(it) }, C.INDEX_UNSET, C.TIME_UNSET)
    override fun addMediaItem(item: MediaItem) = addMediaItems(items.size, listOf(item)); override fun addMediaItem(index: Int, item: MediaItem) = addMediaItems(index, listOf(item)); override fun addMediaItems(items: List<MediaItem>) = addMediaItems(this.items.size, items)
    override fun addMediaItems(index: Int, items: List<MediaItem>) { if (items.isEmpty()) return; val was = this.items.isEmpty(); val at = index.coerceIn(0, this.items.size); this.items.addAll(at, items.map(::made)); if (!was && at <= currentMediaItemIndex) currentMediaItemIndex += items.size; val old = order.map { if (it >= at) it + items.size else it }; order = if (shuffleModeEnabled) { val x = old.toMutableList(); for (k in items.indices) x.add((0..x.size).random(), at + k); x.toIntArray() } else this.items.indices.toList().toIntArray(); timeline(0); if (was) { currentMediaItemIndex = 0; moved(3); begin(C.TIME_UNSET) } }
    override fun moveMediaItem(from: Int, to: Int) { if (from !in items.indices || from == to) return; val cur = items.getOrNull(currentMediaItemIndex); val t = to.coerceIn(0, items.size - 1); val x = items.removeAt(from); items.add(t, x); currentMediaItemIndex = items.indexOf(cur).coerceAtLeast(0); if (!shuffleModeEnabled) reorder(); timeline(0) }
    override fun replaceMediaItem(index: Int, item: MediaItem) { if (index !in items.indices) return; val old = items[index].item; items[index] = made(item); timeline(0); if (index == currentMediaItemIndex) { moved(3); if (old.localConfiguration?.uri != item.localConfiguration?.uri) begin(C.TIME_UNSET) } }
    override fun removeMediaItem(index: Int) = removeMediaItems(index, index + 1)
    override fun removeMediaItems(from: Int, to: Int) { val e = minOf(to, items.size); if (from >= e) return; val cur = currentMediaItemIndex; val gone = cur in from until e; repeat(e - from) { items.removeAt(from) }; order = order.filter { it !in from until e }.map { if (it >= e) it - (e - from) else it }.toIntArray(); currentMediaItemIndex = if (gone) minOf(from, maxOf(0, items.size - 1)) else if (cur >= e) cur - (e - from) else cur; timeline(0); if (gone) { moved(3); begin(C.TIME_UNSET) } }
    override fun clearMediaItems() { if (items.isNotEmpty()) removeMediaItems(0, items.size) }
    override val mediaItemCount get() = items.size; override fun getMediaItemAt(i: Int) = items[i].item; override val currentMediaItem get() = items.getOrNull(currentMediaItemIndex)?.item; override var currentMediaItemIndex = 0; private set; val currentWindowIndex get() = currentMediaItemIndex
    override val currentTimeline: Timeline get() = if (items.isEmpty()) Timeline.EMPTY else Timeline(items.map { it.item }, order, isCurrentMediaItemLive, duration, currentMediaItemIndex, isCurrentMediaItemSeekable)
    override val nextMediaItemIndex get() = currentTimeline.getNextWindowIndex(currentMediaItemIndex, if (repeatMode == 1) 0 else repeatMode, shuffleModeEnabled); override val previousMediaItemIndex get() = currentTimeline.getPreviousWindowIndex(currentMediaItemIndex, if (repeatMode == 1) 0 else repeatMode, shuffleModeEnabled); override fun hasNextMediaItem() = nextMediaItemIndex != -1; override fun hasPreviousMediaItem() = previousMediaItemIndex != -1
    override var repeatMode = 0; set(v) { if (field != v) { field = v; tell(Player.EVENT_REPEAT_MODE_CHANGED) { it.onRepeatModeChanged(v) } } }
    override var shuffleModeEnabled = false; set(v) { if (field != v) { field = v; reorder(); tell(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) { it.onShuffleModeEnabledChanged(v) } } }

    // ---- loading
    override fun prepare() { if (released) return; if (ready && playerError == null) return; ready = true; if (playerError != null) { playerError = null; tell(Player.EVENT_PLAYER_ERROR) { it.onPlayerErrorChanged(null) } }; if (items.isNotEmpty()) { val at = currentPosition; unload(); target = if (at > 0) at else target; tries = 0; load() }; update() }
    fun setPreferredVideoSize(w: Int, h: Int) {}
    private fun unload() { round++; if (loaded || bridged.isNotEmpty()) m.command(listOf("stop")); bridged.forEach { it.close() }; bridged = emptyList(); hearing?.close(); hearing = null; heard = null; current = null; held = false; going = false; loaded = false; shown = false; first = false; starving = false; ended = false; pos = 0.0; dur = 0.0; cacheEnd = 0.0; idleCache = false; httpCode = 0; lastLog = ""; trackJson = ""; sides = emptyList(); side = null; shownLine = null; ids.clear(); videoFormat = null; audioFormat = null; if (!currentTracks.isEmpty) { currentTracks = Tracks.EMPTY; tell(Player.EVENT_TRACKS_CHANGED) { it.onTracksChanged(Tracks.EMPTY) } }; if (currentCues.cues.isNotEmpty()) cues(CueGroup.EMPTY_TIME_ZERO) }
    private fun load() {
        val n = ++round; val s = items[currentMediaItemIndex].source; val l = s.mediaItem.localConfiguration ?: return fail(PlaybackException("No address", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)); val start = target; sides = l.subtitleConfigurations.mapIndexed { i, c -> Side(c, i) }; taps = s.reads.sound(); val share = sharing && s.extraAudio == null
        work.execute { val r = try { Pair(plan(s.factory, l.uri, s.type == C.CONTENT_TYPE_HLS, share), s.extraAudio?.let { x -> x.mediaItem.localConfiguration?.let { plan(x.factory, it.uri, false) } }) } catch (e: Throwable) { ui.post { if (n == round && !released) fail(PlaybackException(e.message, e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) }; return@execute }
            ui.post { if (n != round || released) { r.first.bridge?.close(); r.second?.bridge?.close() } else open(r.first, r.second, start, s.type) } }
    }
    private fun open(p: Plan, audio: Plan?, start: Long, type: Int) {
        bridged = listOfNotNull(p.bridge, audio?.bridge); current = p; held = b.renderers?.voiceOver?.let { it.enabled && it.stops } == true || (b.load != null && b.load !is DefaultLoadControl && b.load!!.holds(if (start == C.TIME_UNSET) 0 else start * 1000, 0))
        m.command(listOf("change-list", "http-header-fields", "clr", "")); var agent = p.agent; var ref = ""; for ((k, v) in p.headers) if (k.equals("User-Agent", true)) agent = v else if (k.equals("Referer", true)) ref = v else if (!k.equals("Range", true) && !k.equals("Accept-Encoding", true)) m.command(listOf("change-list", "http-header-fields", "append", "$k: $v")); m.set("user-agent", agent ?: "Mozilla/5.0"); m.set("referrer", ref)
        m.command(listOf("change-list", "audio-files", "clr", "")); if (audio != null) m.command(listOf("change-list", "audio-files", "append", audio.url)); m.set("start", if (start != C.TIME_UNSET && start > 0) (start / 1000.0).toString() else "none"); m.set("sid", "no"); m.set("aid", "auto"); m.set("vid", if (C.TRACK_TYPE_VIDEO in params.disabledTrackTypes) "no" else "auto"); m.set("alang", params.preferredAudioLanguages.joinToString(",")); m.set("pause", if (playWhenReady && !held) "no" else "yes"); m.set("hls-bitrate", if (params.forceLowestBitrate) "min" else if (params.maxVideoHeight <= 480) "1500000" else if (params.maxVideoHeight <= 720) "4000000" else "max"); m.set("speed", playbackParameters.speed.toString())
        m.set("demuxer-lavf-format", if (type == C.CONTENT_TYPE_HLS) "hls" else if (type == C.CONTENT_TYPE_DASH) "dash" else "")
        m.command(listOf("loadfile", p.url, "replace"))
    }
    override fun event(name: String, reason: String?, error: Int) { if (released) return; when (name) {
        "file-loaded" -> { loaded = true; if (trackJson.isEmpty()) tracks() else { choose(); hear() }; if (!ticking && (taps.isNotEmpty() || b.renderers?.voiceOver != null || (b.load != null && b.load !is DefaultLoadControl))) { ticking = true; tick() }; timeline(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) }
        "playback-restart" -> { shown = true; ended = false; target = C.TIME_UNSET; if (!first) { first = true; watch { l, t -> l.onAudioTrackInitialized(t, androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig(2, 48000, 12, false, false, 0)) }; if (videoSize.width > 0 || videoFormat != null) tell(Player.EVENT_RENDERED_FIRST_FRAME) { it.onRenderedFirstFrame() } } }
        "end-file" -> if (reason == "error") broke(error) else if (reason == "eof" && loaded) finished()
        "shutdown" -> return }; update() }
    override fun log(prefix: String, level: String, text: String) { val t = text.trim(); if (t.isEmpty()) return; Regex("HTTP error (\\d{3})").find(t)?.let { httpCode = it.groupValues[1].toInt() }; if (level == "error" || level == "fatal") lastLog = t; android.util.Log.d("mpv", "[$prefix] $t") }
    private fun broke(e: Int) {
        val spec = DataSpec(currentMediaItem?.localConfiguration?.uri ?: android.net.Uri.EMPTY); val cause = bridged.firstNotNullOfOrNull { it.failure }
        val c: Throwable? = cause ?: if (httpCode > 0) HttpDataSource.InvalidResponseCodeException(httpCode, null, null, emptyMap(), spec, ByteArray(0)) else null
        val code = when { c is HttpDataSource.InvalidResponseCodeException -> PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS; c is java.io.FileNotFoundException -> PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND; c is androidx.media3.datasource.DataSourceException && c.reason > 1000 -> c.reason; e == -13 -> if (lastLog.contains("timed out", true)) PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT else PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED; e == -14 -> PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED; e == -15 -> PlaybackException.ERROR_CODE_DECODER_INIT_FAILED; e == -16 || e == -17 -> PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED; else -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED }
        val io = (c as? java.io.IOException) ?: java.io.IOException(lastLog.ifEmpty { "mpv error $e" }, c); val s = items.getOrNull(currentMediaItemIndex)?.source; tries++
        if (code < 3000 && s?.policy != null) { val i = LoadErrorHandlingPolicy.LoadErrorInfo(androidx.media3.exoplayer.source.LoadEventInfo(spec), androidx.media3.exoplayer.source.MediaLoadData(), io, tries); val w = s.policy.getRetryDelayMsFor(i); if (w != C.TIME_UNSET && tries <= s.policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA)) { val at = if (target != C.TIME_UNSET) target else if (isCurrentMediaItemLive) C.TIME_UNSET else currentPosition; val t = tries; unload(); tries = t; target = at; val n = round; ui.postDelayed({ if (n == round && !released && ready) load() }, w); return } }
        fail(ExoPlaybackException(if (code < 3000) "Source error" else "Renderer error", io, code, if (code in 4000..5999) ExoPlaybackException.TYPE_RENDERER else ExoPlaybackException.TYPE_SOURCE)) }
    private fun fail(e: PlaybackException) { val at = currentPosition; unload(); target = if (at > 0) at else C.TIME_UNSET; playerError = e; ready = false; update(); tell(Player.EVENT_PLAYER_ERROR) { it.onPlayerErrorChanged(e); it.onPlayerError(e) } }
    private fun finished() { if (ended) return; if (repeatMode == Player.REPEAT_MODE_ONE) { moved(Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT); seekTo(0); return }; val n = nextMediaItemIndex; if (n != -1) { val old = where(); currentMediaItemIndex = n; begin(C.TIME_UNSET); moved(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO); jumped(old, Player.DISCONTINUITY_REASON_AUTO_TRANSITION) } else { ended = true; update() } }
    private fun where() = Player.PositionInfo(currentMediaItemIndex, currentMediaItem, currentPosition); private fun jumped(o: Player.PositionInfo, r: Int) { val n = where(); tell(Player.EVENT_POSITION_DISCONTINUITY) { it.onPositionDiscontinuity(o, n, r) } }

    // ---- what mpv tells
    override fun property(name: String, value: String?) { if (released) return; when (name) {
        "time-pos" -> value?.toDoubleOrNull()?.let { pos = it; step() }
        "duration" -> { val d = value?.toDoubleOrNull() ?: 0.0; val big = (dur <= 0) != (d <= 0) || kotlin.math.abs(d - dur) > 1; dur = d; if (big && loaded) timeline(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) }
        "paused-for-cache" -> { starving = value == "yes"; if (starving) going = false; update() }; "demuxer-cache-time" -> cacheEnd = value?.toDoubleOrNull() ?: 0.0; "demuxer-cache-idle" -> { idleCache = value == "yes"; update() }
        "eof-reached" -> if (value == "yes" && loaded) finished(); "track-list" -> if (value != null && value != trackJson) { trackJson = value; tracks() }
        "video-params" -> value?.let { try { val o = org.json.JSONObject(it); val w = o.optInt("dw"); val h = o.optInt("dh"); val rot = o.optInt("rotate"); if (w > 0 && h > 0) { val v = if (rot % 180 != 0) VideoSize(h, w) else VideoSize(w, h); if (v != videoSize) { videoSize = v; tell(Player.EVENT_VIDEO_SIZE_CHANGED) { it.onVideoSizeChanged(v) } } } } catch (_: org.json.JSONException) {} }
        "sub-text" -> if (side == null) texts.onCues(CueGroup(if (value.isNullOrBlank() || mpvDraws()) emptyList() else listOf(Cue.Builder().setText(value.trim()).build()), (pos * 1e6).toLong()))
        "frame-drop-count" -> { val n = value?.toIntOrNull() ?: 0; val t = android.os.SystemClock.elapsedRealtime(); if (n > drops) { val d = n - drops; videoDecoderCounters?.droppedBufferCount = n; watch { l, e -> l.onDroppedVideoFrames(e, d, t - dropTime) } }; drops = n; dropTime = t } } }
    private var shownLine: List<Cue>? = null
    /** Every picture: the timing the app wants now, and the line of a subtitle file that is due. */
    private fun step() { val f = b.renderers; if (f != null) { if (f.audioOffsetUs != audioDelayUs) audioDelayUs = f.audioOffsetUs; if (f.textOffsetUs != subtitleDelayUs) subtitleDelayUs = f.textOffsetUs; f.onPosition((pos * 1e6).toLong(), ::coming) }
        val l = side?.lines ?: return; val t = (pos * 1e6).toLong() - subtitleDelayUs; val now = ArrayList<Cue>(); var i = after(l, t) - 1; var back = 0; while (i >= 0 && back < 50) { if (l[i].endUs > t) now.addAll(0, l[i].cues); i--; back++ }; if (now != shownLine) { shownLine = now; texts.onCues(CueGroup(now, (pos * 1e6).toLong())) } }
    private fun after(l: List<TimedCues>, t: Long): Int { var a = 0; var z = l.size; while (a < z) { val k = (a + z) / 2; if (l[k].startUs <= t) a = k + 1 else z = k }; return a }
    /** The lines of the chosen subtitle from here on. */
    private fun coming(): List<TimedCues> { val l = side?.lines ?: return emptyList(); val t = (pos * 1e6).toLong() - subtitleDelayUs; var i = after(l, t); if (i > 0 && l[i - 1].endUs > t) i--; return l.subList(i, l.size) }
    private fun read(x: Side) { if (x.asked) return; x.asked = true; val n = round; val s = items.getOrNull(currentMediaItemIndex)?.source ?: return; val f = s.subtitleFactory ?: s.factory; work.execute { val d = f.createDataSource(); val b = try { d.open(DataSpec(x.config.uri)); val o = java.io.ByteArrayOutputStream(); val k = ByteArray(32768); while (o.size() < 32 shl 20) { val c = d.read(k, 0, k.size); if (c < 0) break; o.write(k, 0, c) }; o.toByteArray() } catch (e: Exception) { android.util.Log.w("ExoPlayer", "subtitle: ${e.message}"); null } finally { try { d.close() } catch (_: java.io.IOException) {} }; val l = b?.let { try { SubtitleFile.read(it, x.config.mimeType) } catch (e: Exception) { android.util.Log.w("ExoPlayer", "subtitle: $e"); null } }; ui.post { if (n == round && !released) { if (b == null) x.asked = false; x.lines = l ?: emptyList(); if (side === x) { shownLine = null; step() } } } } }
    private fun cues(g: CueGroup) { val l = g.cues; if (l == currentCues.cues) return; currentCues = g; Players.pip?.line(m, l.mapNotNull { it.text?.toString() }.joinToString("\n")); tell(Player.EVENT_CUES) { it.onCues(l); it.onCues(g) } }
    private fun mpvDraws(): Boolean { val g = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected } ?: return false; val t = g.getTrackFormat(0).sampleMimeType; return t == MimeTypes.APPLICATION_PGS || t == MimeTypes.APPLICATION_VOBSUB || t == MimeTypes.APPLICATION_DVBSUBS }
    private fun whoDraws() { if (!released) m.set("sub-visibility", if (mpvDraws() && !hideText) "yes" else "no") }
    private fun tracks() {
        val a = try { JSONArray(trackJson.ifEmpty { "[]" }) } catch (_: org.json.JSONException) { return }; ids.clear(); val out = ArrayList<Tracks.Group>(); var vf: Format? = null; var af: Format? = null
        for (i in 0 until a.length()) { val o = a.getJSONObject(i); val k = o.optString("type"); val id = o.optInt("id"); if (o.optBoolean("albumart")) continue; val codec = o.optString("codec"); val x = Format.Builder().setId(o.optInt("ff-index", id).plus(1).toString().let { n -> if (sides.isEmpty()) n else "0:$n" }).setLabel(o.optString("title").ifEmpty { null }).setLanguage(o.optString("lang").let { l -> if (l.isEmpty() || l == "und") null else iso(l) })
            x.setSelectionFlags((if (o.optBoolean("default")) C.SELECTION_FLAG_DEFAULT else 0) or (if (o.optBoolean("forced")) C.SELECTION_FLAG_FORCED else 0)).setRoleFlags((if (o.optBoolean("hearing-impaired")) C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND else 0) or (if (o.optBoolean("visual-impaired")) C.ROLE_FLAG_DESCRIBES_VIDEO else 0)); if (o.has("demux-bitrate")) x.setAverageBitrate(o.optInt("demux-bitrate"))
            when (k) { "video" -> { val dv = o.optInt("dolby-vision-profile"); x.setSampleMimeType(if (dv > 0) MimeTypes.VIDEO_DOLBY_VISION else mime(k, codec, "")).setCodecs(if (dv > 0) "dvhe.0$dv.0${o.optInt("dolby-vision-level")}" else null).setWidth(o.optInt("demux-w", -1)).setHeight(o.optInt("demux-h", -1)); if (o.has("demux-fps")) x.setFrameRate(o.optDouble("demux-fps").toFloat()) }
                "audio" -> x.setSampleMimeType(mime(k, codec, o.optString("codec-profile"))).setChannelCount(o.optInt("demux-channel-count", -1)).setSampleRate(o.optInt("demux-samplerate", -1)); "sub" -> x.setSampleMimeType(mime(k, codec, "")); else -> continue }
            val f = x.build(); val g = TrackGroup("$k$id", f); val on = o.optBoolean("selected"); ids[g] = k to id; if (on && k == "video") vf = f; if (on && k == "audio") af = f; out.add(Tracks.Group(g, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(on))) }
        for (x in sides) out.add(Tracks.Group(x.group, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(x === side)))
        if (vf == null && af == null && out.size == sides.size) return
        val newV = vf != videoFormat; val newA = af != audioFormat; videoFormat = vf; audioFormat = af; currentTracks = Tracks(out); tell(Player.EVENT_TRACKS_CHANGED) { it.onTracksChanged(currentTracks) }; whoDraws(); if (newV && vf != null) watch { l, t -> l.onVideoInputFormatChanged(t, vf, null) }; if (newA && af != null) watch { l, t -> l.onAudioInputFormatChanged(t, af, null) }; if (loaded) { choose(); hear() } }
    private fun mime(k: String, c: String, p: String) = when (k) { "video" -> when (c) { "h264" -> MimeTypes.VIDEO_H264; "hevc" -> MimeTypes.VIDEO_H265; "av1" -> MimeTypes.VIDEO_AV1; "vp9" -> MimeTypes.VIDEO_VP9; "vp8" -> MimeTypes.VIDEO_VP8; "mpeg2video" -> MimeTypes.VIDEO_MPEG2; "mpeg4" -> MimeTypes.VIDEO_MP4V; "vc1" -> MimeTypes.VIDEO_VC1; else -> "video/$c" }
        "audio" -> when { c == "aac" -> MimeTypes.AUDIO_AAC; c == "ac3" -> MimeTypes.AUDIO_AC3; c == "eac3" -> if (p.contains("Atmos", true)) MimeTypes.AUDIO_E_AC3_JOC else MimeTypes.AUDIO_E_AC3; c == "truehd" -> MimeTypes.AUDIO_TRUEHD; c == "dts" -> if (p.contains("HD", true)) MimeTypes.AUDIO_DTS_HD else MimeTypes.AUDIO_DTS; c == "mp3" -> MimeTypes.AUDIO_MPEG; c == "mp2" -> MimeTypes.AUDIO_MPEG_L2; c == "opus" -> MimeTypes.AUDIO_OPUS; c == "vorbis" -> MimeTypes.AUDIO_VORBIS; c == "flac" -> MimeTypes.AUDIO_FLAC; c == "alac" -> MimeTypes.AUDIO_ALAC; c.startsWith("pcm") -> MimeTypes.AUDIO_RAW; else -> "audio/$c" }
        else -> when (c) { "subrip", "srt", "text" -> MimeTypes.APPLICATION_SUBRIP; "ass", "ssa" -> MimeTypes.TEXT_SSA; "webvtt" -> MimeTypes.TEXT_VTT; "mov_text" -> MimeTypes.APPLICATION_TX3G; "ttml" -> MimeTypes.APPLICATION_TTML; "hdmv_pgs_subtitle" -> MimeTypes.APPLICATION_PGS; "dvd_subtitle" -> MimeTypes.APPLICATION_VOBSUB; "dvb_subtitle" -> MimeTypes.APPLICATION_DVBSUBS; "eia_608" -> MimeTypes.APPLICATION_CEA608; else -> "text/$c" } }

    // ---- choosing tracks
    private var params = b.selector?.start ?: TrackSelectionParameters.DEFAULT
    override var trackSelectionParameters: TrackSelectionParameters
        get() = params
        set(v) { if (v == params) return; params = v; (b.selector as? DefaultTrackSelector)?.let { val f = it.apply; it.apply = null; it.parameters = v; it.apply = f }; tell(Player.EVENT_TRACK_SELECTION_PARAMETERS_CHANGED) { it.onTrackSelectionParametersChanged(v) }; if (loaded) choose() }
    private fun fits(want: String, f: Format): Boolean { val l = f.language ?: return false; val a = iso(want); return l == a || l.substringBefore('-') == a.substringBefore('-') }
    private fun choose() {
        for ((type, prop) in listOf(C.TRACK_TYPE_AUDIO to "aid", C.TRACK_TYPE_TEXT to "sid", C.TRACK_TYPE_VIDEO to "vid")) { val all = currentTracks.groups.filter { it.type == type }; if (all.isEmpty()) continue; val o = params.overrides.entries.firstOrNull { (g, x) -> g.type == type && all.any { it.mediaTrackGroup == g } }
            val g: Tracks.Group? = if (type in params.disabledTrackTypes) null else if (o != null) (if (o.value.trackIndices.isEmpty()) null else all.first { it.mediaTrackGroup == o.key }) else when (type) {
                C.TRACK_TYPE_AUDIO -> params.preferredAudioLanguages.firstNotNullOfOrNull { l -> all.firstOrNull { fits(l, it.getTrackFormat(0)) } } ?: all.firstOrNull { it.getTrackFormat(0).selectionFlags and 1 != 0 } ?: all.first()
                C.TRACK_TYPE_TEXT -> params.preferredTextLanguages.firstNotNullOfOrNull { l -> all.firstOrNull { fits(l, it.getTrackFormat(0)) } } ?: all.firstOrNull { val s = it.getTrackFormat(0).selectionFlags and params.ignoredTextSelectionFlags.inv(); s and 3 != 0 } ?: if (params.selectUndeterminedTextLanguage) all.firstOrNull { it.getTrackFormat(0).language == null } else null
                else -> all.firstOrNull { it.isSelected } ?: all.first() }
            if (type == C.TRACK_TYPE_TEXT) { val x = sides.firstOrNull { it.group == g?.mediaTrackGroup }; x?.let { read(it) }; if (x !== side) { side = x; shownLine = null; if (x != null) { if (all.any { it.isSelected && ids[it.mediaTrackGroup] != null }) m.set("sid", "no"); step() } else texts.onCues(CueGroup(emptyList(), (pos * 1e6).toLong())); ui.post { if (!released && loaded) tracks() } }; if (x != null) continue }
            if (g == null) { if (all.any { it.isSelected }) m.set(prop, "no") } else if (!g.isSelected) ids[g.mediaTrackGroup]?.let { m.set(prop, it.second.toString()) } } }

    // ---- control
    override val playbackState get() = state; override val isPlaying get() = state == Player.STATE_READY && playWhenReady; override var playerError: PlaybackException? = null; private set
    override val isLoading get() = ready && playerError == null && items.isNotEmpty() && !ended && (!loaded || !idleCache)
    override var playWhenReady = false; set(v) { if (field == v || released) return; field = v; m.set("pause", if (v && !held) "no" else "yes"); tell(Player.EVENT_PLAY_WHEN_READY_CHANGED) { it.onPlayWhenReadyChanged(v, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }; update() }
    override fun seekToDefaultPosition() = seekToDefaultPosition(currentMediaItemIndex); override fun seekToDefaultPosition(index: Int) { if (index == currentMediaItemIndex && isCurrentMediaItemLive) begin(C.TIME_UNSET) else seekTo(index, 0) }; override fun seekTo(positionMs: Long) = seekTo(currentMediaItemIndex, positionMs)
    override fun seekTo(index: Int, positionMs: Long) { if (released || items.isEmpty() || index !in items.indices) { if (items.isEmpty()) target = positionMs; return }; val old = where(); val ms = if (positionMs == C.TIME_UNSET) 0 else maxOf(0, positionMs)
        if (index != currentMediaItemIndex) { currentMediaItemIndex = index; begin(ms); moved(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) } else if (!loaded) { target = ms; if (ready) { m.set("start", (ms / 1000.0).toString()) } } else { target = ms; ended = false; shown = false; m.command(listOf("seek", (ms / 1000.0).toString(), if (b.seek.toleranceBeforeUs > 0 || seekParameters.toleranceBeforeUs > 0) "absolute+keyframes" else "absolute+exact")) }; jump(ms); update(); jumped(old, Player.DISCONTINUITY_REASON_SEEK) }
    var seekParameters = SeekParameters.DEFAULT
    override fun seekToNextMediaItem() { val n = nextMediaItemIndex; if (n != -1) seekTo(n, 0) }; override fun seekToPreviousMediaItem() { val n = previousMediaItemIndex; if (n != -1) seekTo(n, 0) }; override fun seekToNext() = seekToNextMediaItem(); override fun seekToPrevious() { if (currentPosition > 3000 || !hasPreviousMediaItem()) seekTo(0) else seekToPreviousMediaItem() }
    override var playbackParameters = PlaybackParameters.DEFAULT; set(v) { if (field == v) return; field = v; m.set("audio-pitch-correction", if (v.pitch == 1f) "yes" else "no"); m.set("speed", v.speed.toString()); tell(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED) { it.onPlaybackParametersChanged(v) } }
    override fun stop() { if (released) return; val at = currentPosition; unload(); target = if (at > 0) at else C.TIME_UNSET; ready = false; playerError = null; update() }
    override fun release() { if (released) return; released = true; round++; hearing?.close(); voice.stop(); bridged.forEach { it.close() }; bridged = emptyList(); Players.open.remove(audioSessionId); ears.clear(); watchers.clear(); work.shutdown(); m.destroy() }; val isReleased get() = released
    override val duration: Long get() = if (dur <= 0.0) C.TIME_UNSET else (dur * 1000).toLong(); override val currentPosition: Long get() = if (target != C.TIME_UNSET) target else maxOf(0L, (pos * 1000).toLong()); override val bufferedPosition get() = maxOf(currentPosition, (cacheEnd * 1000).toLong()); override val bufferedPercentage get() = if (duration > 0) (bufferedPosition * 100 / duration).toInt().coerceIn(0, 100) else 0; override val totalBufferedDuration get() = maxOf(0L, bufferedPosition - currentPosition)
    override val isCurrentMediaItemLive get() = loaded && dur <= 0.0; override val isCurrentMediaItemDynamic get() = isCurrentMediaItemLive; override val currentLiveOffset get() = if (isCurrentMediaItemLive) totalBufferedDuration else C.TIME_UNSET; override val isCurrentMediaItemSeekable get() = loaded && dur > 0.0
    override var volume = 1f; set(v) { field = v.coerceIn(0f, 1f); m.set("volume", (100 * kotlin.math.cbrt(field.toDouble())).toString()); tell(Player.EVENT_VOLUME_CHANGED) { it.onVolumeChanged(field) } }
    override val audioAttributes get() = b.attrs; override var videoSize = VideoSize.UNKNOWN; private set; override var currentCues = CueGroup.EMPTY_TIME_ZERO; private set; override var currentTracks = Tracks.EMPTY; private set; override val mediaMetadata get() = currentMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY
    var preloadConfiguration = PreloadConfiguration.DEFAULT; var videoScalingMode = 1; var skipSilenceEnabled = false; var pauseAtEndOfMediaItems = false; var videoChangeFrameRateStrategy = 0; fun setVideoChangeFrameRateStrategy(x: Int) { videoChangeFrameRateStrategy = x }; /** mpv keeps the rate of the film itself. */ fun setVideoFrameMetadataListener(l: VideoFrameMetadataListener) {}; fun clearVideoFrameMetadataListener(l: VideoFrameMetadataListener) {}; fun setAudioAttributes(a: AudioAttributes, f: Boolean) {}; fun setVideoEffects(l: List<Any>) {}; fun setHandleAudioBecomingNoisy(x: Boolean) {}; fun setWakeMode(x: Int) {}; fun setForegroundMode(x: Boolean) {}; fun setPriority(x: Int) {}
    val rendererCount get() = 3; fun getRendererType(i: Int) = i + 1
    private companion object { var sessions = 1000
    /** Languages as Media3 gives them: two letters where they exist. */
    private fun iso(l: String): String { val x = l.lowercase().replace('_', '-'); val p = x.substringBefore('-'); val s = three[p] ?: p; return if ('-' in x) s + "-" + x.substringAfter('-') else s }
        val three = "aar aa abk ab afr af aka ak alb sq amh am ara ar arm hy asm as aze az baq eu bel be ben bn bos bs bre br bul bg bur my cat ca chi zh zho zh cze cs ces cs dan da dut nl nld nl eng en epo eo est et fao fo fin fi fra fr fre fr geo ka deu de ger de gle ga glg gl gre el ell el guj gu heb he hin hi hrv hr hun hu ibo ig ice is isl is ind id ita it jav jv jpn ja kan kn kas ks kaz kk khm km kin rw kir ky kor ko kur ku lao lo lat la lav lv lit lt ltz lb mac mk mkd mk mal ml mao mi mar mr may ms msa ms mlg mg mlt mt mon mn nep ne nor no nob nb nno nn ori or pan pa per fa fas fa pol pl por pt pus ps que qu rum ro ron ro rus ru san sa sin si slk sk slo sk slv sl sna sn snd sd som so spa es srp sr sun su swa sw swe sv tam ta tel te tgk tg tha th tib bo tur tr uig ug ukr uk urd ur uzb uz vie vi wel cy cym cy xho xh yid yi yor yo zul zu fil fil".split(' ').chunked(2).associate { it[0] to it[1] } }
}
