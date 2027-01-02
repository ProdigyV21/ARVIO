@file:Suppress("unused", "UNUSED_PARAMETER")
package com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions

/** YouTube's own embedded player in a web page, with the functions and events the app uses. */
class YouTubePlayerView(c: Context) : ViewGroup(c) {
    private val page = WebView(c).also { addView(it) }; var enableAutomaticInitialization = true
    fun setCustomPlayerUi(v: View) {}
    fun initialize(l: AbstractYouTubePlayerListener, o: IFramePlayerOptions) {
        fun js(s: String) { page.evaluateJavascript("try{$s}catch(e){}", null) }; fun q(s: String) = org.json.JSONObject.quote(s)
        val p = object : YouTubePlayer { override fun loadVideo(id: String, at: Float) = js("p.loadVideoById(${q(id)},$at)"); override fun cueVideo(id: String, at: Float) = js("p.cueVideoById(${q(id)},$at)"); override fun play() = js("p.playVideo()"); override fun pause() = js("p.pauseVideo()"); override fun mute() = js("p.mute()"); override fun unMute() = js("p.unMute()"); override fun setVolume(volumePercent: Int) = js("p.setVolume($volumePercent)"); override fun seekTo(time: Float) = js("p.seekTo($time,true)") }
        fun f(a: Any?) = (a as? Number)?.toFloat() ?: 0f
        page.addJavascriptInterface("ArvioYouTube", mapOf(
            "ready" to { _ -> l.onReady(p) },
            "state" to { a -> l.onStateChange(p, when (f(a[0]).toInt()) { -1 -> PlayerConstants.PlayerState.UNSTARTED; 0 -> PlayerConstants.PlayerState.ENDED; 1 -> PlayerConstants.PlayerState.PLAYING; 2 -> PlayerConstants.PlayerState.PAUSED; 3 -> PlayerConstants.PlayerState.BUFFERING; 5 -> PlayerConstants.PlayerState.VIDEO_CUED; else -> PlayerConstants.PlayerState.UNKNOWN }) },
            "quality" to { a -> l.onPlaybackQualityChange(p, PlayerConstants.PlaybackQuality.entries.firstOrNull { it.name.replace("_", "").equals(a[0] as? String, true) } ?: PlayerConstants.PlaybackQuality.UNKNOWN) },
            "error" to { a -> l.onError(p, when (f(a[0]).toInt()) { 2 -> PlayerConstants.PlayerError.INVALID_PARAMETER_IN_REQUEST; 5 -> PlayerConstants.PlayerError.HTML_5_PLAYER; 100 -> PlayerConstants.PlayerError.VIDEO_NOT_FOUND; 101, 150 -> PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER; else -> PlayerConstants.PlayerError.UNKNOWN }) },
            "second" to { a -> l.onCurrentSecond(p, f(a[0])) }, "duration" to { a -> l.onVideoDuration(p, f(a[0])) }))
        val vars = org.json.JSONObject(o.v.toString()).put("playsinline", 1).put("enablejsapi", 1).put("origin", "https://arvio.tv")
        page.loadDataWithBaseURL("https://arvio.tv/", """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin"><style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden;border:0}</style></head><body><div id="p"></div><script>
var p,t,A=ArvioYouTube;function onYouTubeIframeAPIReady(){p=new YT.Player('p',{width:'100%',height:'100%',playerVars:$vars,events:{onReady:function(){A.ready()},onStateChange:function(e){A.state(e.data);clearInterval(t);if(e.data==1||e.data==5){A.duration(p.getDuration()||0)}if(e.data==1)t=setInterval(function(){A.second(p.getCurrentTime()||0)},250)},onPlaybackQualityChange:function(e){A.quality(e.data)},onError:function(e){A.error(e.data)}}})}
var s=document.createElement('script');s.src='https://www.youtube.com/iframe_api';s.onerror=function(){A.error(0)};document.body.appendChild(s)</script></body></html>""", "text/html", "utf-8", null)
    }
    fun release() { page.destroy(); removeAllViews() }
}
