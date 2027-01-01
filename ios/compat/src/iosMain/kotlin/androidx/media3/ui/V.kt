@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.ui

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import platform.UIKit.UIColor
import platform.UIKit.UIView

object R { object id { const val exo_content_frame = 0x7f7f0001; const val exo_subtitles = 0x7f7f0002; const val exo_controller = 0x7f7f0003 } }
open class AspectRatioFrameLayout(c: Context) : FrameLayout(c) { open var resizeMode = 0; companion object { const val RESIZE_MODE_FIT = 0; const val RESIZE_MODE_FIXED_WIDTH = 1; const val RESIZE_MODE_FIXED_HEIGHT = 2; const val RESIZE_MODE_FILL = 3; const val RESIZE_MODE_ZOOM = 4 } }
class CaptionStyleCompat(val foregroundColor: Int, val backgroundColor: Int, val windowColor: Int, val edgeType: Int, val edgeColor: Int, val typeface: Typeface?) { companion object { const val EDGE_TYPE_NONE = 0; const val EDGE_TYPE_OUTLINE = 1; const val EDGE_TYPE_DROP_SHADOW = 2; val DEFAULT = CaptionStyleCompat(-1, -0x1000000, 0, 0, -1, null) } }

private fun marked(t: CharSequence, styled: Boolean): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString { append(t.toString()); if (styled && t is android.text.SpannableString) for (m in t.marks) { val w = m.what; val s = when (w) { is android.text.style.StyleSpan -> androidx.compose.ui.text.SpanStyle(fontWeight = if (w.style and 1 != 0) androidx.compose.ui.text.font.FontWeight.Bold else null, fontStyle = if (w.style and 2 != 0) androidx.compose.ui.text.font.FontStyle.Italic else null); is android.text.style.UnderlineSpan -> androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline); is android.text.style.ForegroundColorSpan -> androidx.compose.ui.text.SpanStyle(color = Color(w.foregroundColor)); else -> null }; if (s != null) addStyle(s, m.start, m.end) } }
/** Subtitle texts in the user's own style, with Media3's rules for place and size. */
class SubtitleView(c: Context) : View(c) {
    private var list by mutableStateOf<List<Cue>>(emptyList()); private var style by mutableStateOf(CaptionStyleCompat.DEFAULT); private var px by mutableStateOf(0f); private var fraction by mutableStateOf(DEFAULT_TEXT_SIZE_FRACTION); private var below by mutableStateOf(DEFAULT_BOTTOM_PADDING_FRACTION); internal var styled by mutableStateOf(true); internal var changed: (() -> Unit)? = null
    override var visibility: Int
        get() = super.visibility
        set(v) { super.visibility = v; changed?.invoke() }
    fun setCues(l: List<Cue>?) { list = l ?: emptyList() }; fun setStyle(s: CaptionStyleCompat) { if (s.foregroundColor != style.foregroundColor || s.windowColor != style.windowColor || s.edgeType != style.edgeType || s.edgeColor != style.edgeColor || s.typeface !== style.typeface || s.backgroundColor != style.backgroundColor) style = s }; fun setFixedTextSize(u: Int, s: Float) { px = android.util.TypedValue.applyDimension(u, s, resources.displayMetrics) }; fun setFractionalTextSize(f: Float, i: Boolean = false) { px = 0f; fraction = f }; fun setBottomPaddingFraction(f: Float) { below = f }; fun setApplyEmbeddedStyles(b: Boolean) { if (styled != b) { styled = b; changed?.invoke() } }; fun setApplyEmbeddedFontSizes(b: Boolean) {}; fun setUserDefaultStyle() { style = CaptionStyleCompat.DEFAULT }; fun setUserDefaultTextSize() { setFractionalTextSize(DEFAULT_TEXT_SIZE_FRACTION) }; fun setViewType(t: Int) {}
    @Composable override fun Content(modifier: Modifier) { BoxWithConstraints(modifier) { val d = LocalDensity.current; val w = constraints.maxWidth; val h = constraints.maxHeight; val size = if (px > 0) px else h * fraction
        for (q in list) { if (q.bitmap != null) continue; val t = q.text ?: continue; val s = style; val base = TextStyle(fontSize = with(d) { size.toSp() }, lineHeight = with(d) { (size * 1.17f).toSp() }, textAlign = when (q.textAlignment) { android.text.Layout.Alignment.ALIGN_NORMAL -> TextAlign.Start; android.text.Layout.Alignment.ALIGN_OPPOSITE -> TextAlign.End; else -> TextAlign.Center }, fontFamily = s.typeface?.let { f -> remember(f) { android.graphics.composeFont(f) } }, fontWeight = if (s.typeface?.isBold == true) androidx.compose.ui.text.font.FontWeight.Bold else null)
            val share = if (q.size != Cue.DIMEN_UNSET) q.size else 1f; val at = if (q.position != Cue.DIMEN_UNSET) q.position else .5f; val line = if (q.line == Cue.DIMEN_UNSET || q.lineType != Cue.LINE_TYPE_FRACTION) 1f - below else q.line; val anchor = if (q.line == Cue.DIMEN_UNSET || q.lineType != Cue.LINE_TYPE_FRACTION) Cue.ANCHOR_TYPE_END else q.lineAnchor
            androidx.compose.ui.layout.Layout(content = { Box(Modifier.background(Color(s.windowColor)).padding(horizontal = with(d) { (size * .125f).toDp() })) { val x = remember(t, styled) { marked(t, styled) }
                if (s.edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE) BasicText(x.text, style = base.copy(color = Color(s.edgeColor), drawStyle = Stroke(maxOf(2f, size * .09f), join = StrokeJoin.Round))); BasicText(x, style = base.copy(color = Color(s.foregroundColor))) } }) { m, c -> val p = m[0].measure(Constraints(maxWidth = (w * share).toInt().coerceAtLeast(1), maxHeight = h)); layout(w, h) { val px0 = w * at - when (q.positionAnchor) { Cue.ANCHOR_TYPE_START -> 0f; Cue.ANCHOR_TYPE_END -> p.width.toFloat(); else -> p.width / 2f }; val py = h * line - when (anchor) { Cue.ANCHOR_TYPE_START -> 0f; Cue.ANCHOR_TYPE_MIDDLE -> p.height / 2f; else -> p.height.toFloat() }; p.place(px0.toInt().coerceIn(0, maxOf(0, w - p.width)), py.toInt().coerceIn(0, maxOf(0, h - p.height))) } } } } }
    companion object { const val DEFAULT_TEXT_SIZE_FRACTION = .0533f; const val DEFAULT_BOTTOM_PADDING_FRACTION = .08f; const val VIEW_TYPE_CANVAS = 1; const val VIEW_TYPE_WEB = 2 }
}
/** The picture of a player. A player shows in one view at a time; the last one that asks gets it. */
open class PlayerView(c: Context) : FrameLayout(c) {
    constructor(c: Context, a: Any?) : this(c)
    private val frame = object : View(c) {}.also { it.id = R.id.exo_content_frame }; val subtitleView: SubtitleView? = SubtitleView(c); private val holder = UIView(); private var mine by mutableStateOf<Player?>(null); private var shutter = android.graphics.Color.BLACK; private var size = VideoSize.UNKNOWN; private var drawn by mutableStateOf(false)
    val videoSurfaceView: View? = null
    private val ear = object : Player.Listener { override fun onCues(cueGroup: CueGroup) { subtitleView?.setCues(cueGroup.cues) }; override fun onVideoSizeChanged(videoSize: VideoSize) { size = videoSize; fit() }; override fun onRenderedFirstFrame() { drawn = true } }
    init { holder.backgroundColor = UIColor.blackColor; holder.userInteractionEnabled = false; addView(subtitleView!!); subtitleView.changed = { tellPlayer() } }
    private fun tellPlayer() { (mine as? ExoPlayer)?.let { if (it.picture.superview === holder) { it.hideText = subtitleView!!.visibility != VISIBLE } } }
    var player: Player?
        get() = mine
        set(p) { if (p === mine) return; mine?.let { o -> o.removeListener(ear); (o as? ExoPlayer)?.picture?.let { v -> if (v.superview === holder) v.removeFromSuperview() } }; mine = p; drawn = false; if (p != null) { p.addListener(ear); size = p.videoSize; subtitleView?.setCues(p.currentCues.cues); if (p is ExoPlayer && !p.isReleased) { val v = p.picture; v.removeFromSuperview(); v.setFrame(holder.bounds); v.autoresizingMask = platform.UIKit.UIViewAutoresizingFlexibleWidth or platform.UIKit.UIViewAutoresizingFlexibleHeight; holder.addSubview(v); tellPlayer() } } else subtitleView?.setCues(null); mode() }
    private var mode = 0; var resizeMode: Int
        get() = mode
        set(v) { mode = v; mode() }
    private fun mode() { (mine as? ExoPlayer)?.takeIf { !it.isReleased }?.look(mode); fit() }
    /** Where the picture itself is, for subtitles that belong to a place in it. */
    private fun fit() { val w = width; val h = height; if (w <= 0 || h <= 0) return; val r = if (size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else w.toFloat() / h; val wide = w.toFloat() / h > r; val a: Int; val b: Int; when (mode) { 3 -> { a = w; b = h }; 4 -> if (wide) { a = w; b = (w / r).toInt() } else { a = (h * r).toInt(); b = h }; else -> if (wide) { a = (h * r).toInt(); b = h } else { a = w; b = (w / r).toInt() } }; frame.sized(a, b) }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); fit() }
    var useController by mutableStateOf(true); var controllerAutoShow = true; fun setControllerAutoShow(b: Boolean) { controllerAutoShow = b }; var controllerShowTimeoutMs = 5000; var controllerHideOnTouch = true; fun hideController() {}; fun showController() {}; fun setShowBuffering(i: Int) {}; fun setShutterBackgroundColor(c: Int) { shutter = c; holder.backgroundColor = if (c ushr 24 == 0) UIColor.clearColor else UIColor.blackColor }; fun setKeepContentOnPlayerReset(b: Boolean) {}; fun setUseArtwork(b: Boolean) {}; fun setShowNextButton(b: Boolean) {}; fun setShowPreviousButton(b: Boolean) {}; fun setShowSubtitleButton(b: Boolean) {}; fun setShowFastForwardButton(b: Boolean) {}; fun setShowRewindButton(b: Boolean) {}; fun setArtworkDisplayMode(i: Int) {}; fun onPause() {}; fun onResume() {}; fun setErrorMessageProvider(x: Any?) {}; fun setFullscreenButtonClickListener(f: ((Boolean) -> Unit)?) {}; fun setControllerVisibilityListener(f: ((Int) -> Unit)?) {}; val overlayFrameLayout: FrameLayout? = null
    override fun <T : View> findViewById(i: Int): T? = if (i == R.id.exo_content_frame) frame as T else if (i == R.id.exo_subtitles) subtitleView as T? else super.findViewById(i)
    @OptIn(ExperimentalComposeUiApi::class)
    @Composable override fun Content(modifier: Modifier) { Box(modifier) { UIKitView(factory = { holder }, modifier = Modifier.fillMaxSize(), properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false)); super.Content(Modifier.fillMaxSize()); if (useController) mine?.let { Controls(it) } } }
    companion object { const val SHOW_BUFFERING_NEVER = 0; const val SHOW_BUFFERING_WHEN_PLAYING = 1; const val SHOW_BUFFERING_ALWAYS = 2 }
}
/** The simple controls Media3 shows when the app adds none of its own: play, back and forward, and a bar. */
@Composable private fun BoxScope.Controls(p: Player) {
    var on by remember { mutableStateOf(true) }; var tick by remember { mutableStateOf(0) }; LaunchedEffect(p) { while (true) { tick++; kotlinx.coroutines.delay(500) } }; LaunchedEffect(on) { if (on) { kotlinx.coroutines.delay(5000); on = false } }; val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(Modifier.matchParentSize().then(Modifier.clickableNow(touch) { on = !on })) { if (on) { tick; val d = p.duration.takeIf { it > 0 } ?: 0; val at = p.currentPosition; fun t(ms: Long): String { val s = ms / 1000; val h = s / 3600; val x = (s / 60 % 60).toString().let { if (h > 0) it.padStart(2, '0') else it } + ":" + (s % 60).toString().padStart(2, '0'); return if (h > 0) "$h:$x" else x }
        Box(Modifier.matchParentSize().background(Color(0x60000000))); Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) { Glyph("M11.99,5V1l-5,5 5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6h-2c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z", 40.dp) { p.seekBack() }; Glyph(if (p.playWhenReady) "M6,19h4V5H6v14zM14,5v14h4V5h-4z" else "M8,5v14l11,-7z", 60.dp) { if (p.playbackState == Player.STATE_ENDED) p.seekTo(0); p.playWhenReady = !p.playWhenReady; tick++ }; Glyph("M12,5V1l5,5 -5,5V7c-3.31,0 -6,2.69 -6,6s2.69,6 6,6 6,-2.69 6,-6h2c0,4.42 -3.58,8 -8,8s-8,-3.58 -8,-8 3.58,-8 8,-8z", 40.dp) { p.seekForward() } }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val s = TextStyle(color = Color.White, fontSize = 14.sp); BasicText(t(at), style = s); androidx.compose.material3.Slider(if (d > 0) (at.toFloat() / d).coerceIn(0f, 1f) else 0f, { if (d > 0) { p.seekTo((it * d).toLong()); tick++ } }, Modifier.weight(1f), colors = androidx.compose.material3.SliderDefaults.colors(Color.White, Color.White, inactiveTrackColor = Color(0x66FFFFFF))); BasicText(t(d), style = s) } } }
}
@Composable private fun Glyph(path: String, size: Dp, tap: () -> Unit) { val v = remember(path) { androidx.compose.ui.graphics.vector.ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(path).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.White)).build() }; androidx.compose.foundation.Image(androidx.compose.ui.graphics.vector.rememberVectorPainter(v), null, Modifier.size(size).clickableNow(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, tap)) }
private fun Modifier.clickableNow(i: androidx.compose.foundation.interaction.MutableInteractionSource, f: () -> Unit) = clickable(i, null, onClick = f)
