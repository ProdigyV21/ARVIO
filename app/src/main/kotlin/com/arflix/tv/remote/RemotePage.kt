package com.arflix.tv.remote

import android.content.Context
import android.view.View
import com.arflix.tv.R
import org.json.JSONObject

private val TEXTS = mapOf(
    "up" to R.string.home_billboard_move_up,
    "down" to R.string.home_billboard_move_down,
    "left" to R.string.remote_left,
    "right" to R.string.remote_right,
    "ok" to android.R.string.ok,
    "back" to R.string.back,
    "home" to R.string.home,
    "volumeup" to R.string.remote_volume_up,
    "volumedown" to R.string.remote_volume_down,
    "mute" to R.string.remote_mute,
    "play" to R.string.play,
    "pause" to R.string.music_pause,
    "rewind" to R.string.remote_rewind,
    "forward" to R.string.remote_forward,
    "next" to R.string.remote_next,
    "previous" to R.string.remote_previous,
    "position" to R.string.remote_position,
    "pad" to R.string.remote_pad,
    "ends" to R.string.ends_at,
    "type" to R.string.remote_type,
    "nofield" to R.string.remote_no_field,
    "send" to R.string.remote_send,
    "subtitles" to R.string.addon_form_gives_subtitles,
    "subtitletiming" to R.string.remote_subtitle_timing,
    "earlier" to R.string.live_guide_fix_earlier,
    "later" to R.string.live_guide_fix_later,
    "audio" to R.string.audio,
    "speed" to R.string.remote_speed,
    "sources" to R.string.mplayer_source,
    "sleep" to R.string.live_sleep_off,
    "off" to R.string.off,
    "options" to R.string.remote_options,
    "episodes" to R.string.episodes,
    "season" to R.string.season_label,
    "watched" to R.string.watched,
    "close" to R.string.close,
    "tabremote" to R.string.remote_tab_remote,
    "tabbrowse" to R.string.remote_tab_browse,
    "tablive" to R.string.settings_iptv_tab_live,
    "search" to R.string.remote_search,
    "watching" to R.string.continue_watching,
    "saved" to R.string.watchlist,
    "playontv" to R.string.remote_play_on_tv,
    "showontv" to R.string.remote_show_on_tv,
    "playhere" to R.string.remote_play_here,
    "playing" to R.string.remote_playing,
    "opened" to R.string.remote_opened,
    "searchchannels" to R.string.live_label_search_channels,
    "lastchannel" to R.string.remote_last_channel,
    "numbers" to R.string.remote_numbers,
    "nochannels" to R.string.remote_no_channels,
    "nothing" to R.string.remote_nothing,
    "browsehint" to R.string.remote_browse_hint,
    "noprofile" to R.string.remote_no_profile,
    "failed" to R.string.remote_failed,
    "connected" to R.string.connected,
    "connecting" to R.string.remote_connecting,
    "pairtitle" to R.string.remote_pair_title,
    "paircode" to R.string.remote_code,
    "unpaired" to R.string.remote_unpaired,
    "wrongcode" to R.string.remote_wrong_code,
)

/** The phone's page, in the language this app is in. */
internal fun remotePage(context: Context): String {
    val configuration = context.resources.configuration
    val config = JSONObject()
        .put("lang", configuration.locales[0].toLanguageTag())
        .put("rtl", configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL)
        .put("texts", JSONObject(TEXTS.mapValues { context.getString(it.value) }))
    return context.assets.open("remote/index.html").bufferedReader().use { it.readText() }
        // The config is embedded in a <script>: "</" must not close it early.
        .replace("/*CONFIG*/null", config.toString().replace("</", "<\\/"))
}
