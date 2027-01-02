package arvio.compat.player

import platform.UIKit.UIView

/** One playing film, channel or song. The app shell (Swift) makes these with mpv. All calls come from the main thread. */
interface MpvHandle { val view: UIView; fun command(args: List<String>): Int; fun set(name: String, value: String): Int; fun get(name: String): String?; fun observe(name: String); fun destroy() }
/** What a player tells, always on the main thread and in order. */
interface MpvEvents { fun property(name: String, value: String?); fun event(name: String, reason: String?, error: Int); fun log(prefix: String, level: String, text: String) }
interface MpvHost { /** [audioOnly] players need no picture. */ fun create(events: MpvEvents, audioOnly: Boolean): MpvHandle }
/** The small window of iOS that a film goes on in. [start]: false when it can't. */
interface PipHost { fun start(player: MpvHandle): Boolean; fun stop(); /** The subtitle of [player] that is due; the small window shows nothing of the page. */ fun line(player: MpvHandle, text: String) }
object Players { /** The film or channel that shows now; one that plays goes before one that is paused. */ fun showing(): MpvHandle? = open.values.filter { it.videoFormat != null }.maxWithOrNull(compareBy({ it.playWhenReady }, { it.audioSessionId }))?.handle
    var host: MpvHost? = null; var pip: PipHost? = null; internal val open = HashMap<Int, androidx.media3.exoplayer.ExoPlayer>()
    init { android.media.audiofx.Effects.listener = { s, f -> android.os.Handler(android.os.Looper.getMainLooper()).post { open[s]?.effects(f) } } } }
