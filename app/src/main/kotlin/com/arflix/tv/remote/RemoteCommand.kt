package com.arflix.tv.remote

import android.view.KeyEvent
import com.arflix.tv.data.model.MediaType
import org.json.JSONException
import org.json.JSONObject

/**
 * What a remote may ask of this device. The home network and the cloud relay both deliver these as
 * JSON text, so everything here comes from outside: [parse] returns null for anything unknown or
 * out of range, and nothing carries an address to open or a source to play.
 */
sealed interface RemoteCommand {
    data class Key(val keyCode: Int) : RemoteCommand
    data class Text(val text: String) : RemoteCommand
    data class Seek(val positionMs: Long) : RemoteCommand
    /** [label] as the remote showed it, see [chosen]. */
    data class Audio(val index: Int, val label: String) : RemoteCommand
    /** [index] -1 turns subtitles off. */
    data class Subtitle(val index: Int, val label: String) : RemoteCommand
    data class SubtitleDelay(val delayMs: Long) : RemoteCommand
    data class Speed(val speed: Float) : RemoteCommand
    /** [minutes] 0 switches the timer off. */
    data class Sleep(val minutes: Int) : RemoteCommand
    data class Source(val index: Int, val label: String) : RemoteCommand
    data class Channel(val id: String) : RemoteCommand
    /** The next channel ([by] 1) or the one before it (-1), also while the guide is open: there the TV's channel keys page. */
    data class ChannelStep(val by: Int) : RemoteCommand
    /** The channel that played before this one. */
    data object LastChannel : RemoteCommand
    data object Home : RemoteCommand
    data class Open(
        val mediaType: MediaType,
        val tmdbId: Int,
        val season: Int?,
        val episode: Int?,
        val play: Boolean,
        val positionMs: Long?,
    ) : RemoteCommand

    companion object {
        const val MAX_MESSAGE_CHARS = 4_096
        const val MAX_TEXT_CHARS = 500
        private const val MAX_POSITION_MS = 48 * 60 * 60 * 1000L

        private val KEYS = mapOf(
            "up" to KeyEvent.KEYCODE_DPAD_UP,
            "down" to KeyEvent.KEYCODE_DPAD_DOWN,
            "left" to KeyEvent.KEYCODE_DPAD_LEFT,
            "right" to KeyEvent.KEYCODE_DPAD_RIGHT,
            "ok" to KeyEvent.KEYCODE_DPAD_CENTER,
            "back" to KeyEvent.KEYCODE_BACK,
            "menu" to KeyEvent.KEYCODE_MENU,
            "delete" to KeyEvent.KEYCODE_DEL,
            "enter" to KeyEvent.KEYCODE_ENTER,
            "playpause" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            "stop" to KeyEvent.KEYCODE_MEDIA_STOP,
            "rewind" to KeyEvent.KEYCODE_MEDIA_REWIND,
            "forward" to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            "next" to KeyEvent.KEYCODE_MEDIA_NEXT,
            "previous" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "channelup" to KeyEvent.KEYCODE_CHANNEL_UP,
            "channeldown" to KeyEvent.KEYCODE_CHANNEL_DOWN,
            "volumeup" to KeyEvent.KEYCODE_VOLUME_UP,
            "volumedown" to KeyEvent.KEYCODE_VOLUME_DOWN,
            "mute" to KeyEvent.KEYCODE_VOLUME_MUTE,
        ) + (0..9).associate { "$it" to KeyEvent.KEYCODE_0 + it }

        fun parse(message: String): RemoteCommand? {
            if (message.length > MAX_MESSAGE_CHARS) return null
            val json = try { JSONObject(message) } catch (_: JSONException) { return null }
            return when (json.opt("t")) {
                "key" -> (json.opt("k") as? String)?.let(KEYS::get)?.let(::Key)
                "text" -> (json.opt("v") as? String)
                    ?.takeIf { text -> text.isNotEmpty() && text.length <= MAX_TEXT_CHARS && text.none(Char::isISOControl) }
                    ?.let(::Text)
                "seek" -> json.whole("ms", 0, MAX_POSITION_MS)?.let(::Seek)
                "audio" -> json.whole("i", 0, 999)?.let { Audio(it.toInt(), label(json)) }
                "subtitle" -> json.whole("i", -1, 9_999)?.let { Subtitle(it.toInt(), label(json)) }
                "subtitledelay" -> json.whole("ms", -120_000, 120_000)?.let(::SubtitleDelay)
                "speed" -> (json.opt("v") as? Number)?.toFloat()?.takeIf { it in 0.25f..3f }?.let(::Speed)
                "sleep" -> json.whole("min", 0, 480)?.let { Sleep(it.toInt()) }
                "source" -> json.whole("i", 0, 999)?.let { Source(it.toInt(), label(json)) }
                "channelstep" -> json.whole("by", -1, 1)?.takeIf { it != 0L }?.let { ChannelStep(it.toInt()) }
                "lastchannel" -> LastChannel
                "home" -> Home
                "channel" -> (json.opt("id") as? String)?.takeIf { it.length in 1..512 }?.let(::Channel)
                "open" -> open(json)
                else -> null
            }
        }

        private fun label(json: JSONObject) = (json.opt("label") as? String).orEmpty()

        private fun open(json: JSONObject): Open? {
            val type = when (json.opt("type")) {
                "movie" -> MediaType.MOVIE
                "tv" -> MediaType.TV
                else -> return null
            }
            val id = json.whole("id", 1, Int.MAX_VALUE.toLong()) ?: return null
            // A field that is there but wrong refuses the command: never open a different episode.
            val season = json.whole("season", 0, 10_000)
            val episode = json.whole("episode", 1, 10_000)
            val position = json.whole("at", 0, MAX_POSITION_MS)
            if (json.has("season") && season == null || json.has("episode") && episode == null || json.has("at") && position == null) return null
            if (type == MediaType.MOVIE && (season != null || episode != null)) return null
            if ((season == null) != (episode == null)) return null
            return Open(type, id.toInt(), season?.toInt(), episode?.toInt(), json.opt("play") == true, position)
        }

        private fun JSONObject.whole(name: String, min: Long, max: Long): Long? = when (val value = opt(name)) {
            is Int -> value.toLong()
            is Long -> value
            else -> null
        }?.takeIf { it in min..max }
    }
}
