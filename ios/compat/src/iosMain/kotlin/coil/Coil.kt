@file:Suppress("unused", "UNUSED_PARAMETER")
package coil

import android.content.Context
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil3.PlatformContext
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.svg.SvgDecoder
import java.io.File
import okhttp3.OkHttpClient
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import okio.SYSTEM

interface ImageLoaderFactory { fun newImageLoader(): ImageLoader }
val Context.imageLoader: ImageLoader get() = Coil.imageLoader(this)
object Coil { private var one: ImageLoader? = null; fun setImageLoader(l: ImageLoader) { one = l }; fun imageLoader(c: Context): ImageLoader = one ?: synchronized(this) { one ?: ((c.applicationContext as? ImageLoaderFactory)?.newImageLoader() ?: ImageLoader.Builder(c).build()).also { one = it } } }

/** The image loader of the Android app on top of its iOS version; network traffic goes through the app's own client. */
class ImageLoader internal constructor(val r: coil3.ImageLoader) {
    val memoryCache: coil3.memory.MemoryCache? get() = r.memoryCache; val diskCache: coil3.disk.DiskCache? get() = r.diskCache
    fun enqueue(q: ImageRequest): coil3.request.Disposable = r.enqueue(q.r); suspend fun execute(q: ImageRequest): ImageResult = ImageResult.of(r.execute(q.r)); fun shutdown() = r.shutdown()
    class Components { fun add(x: Any) {} }
    class Builder(c: Context) { private var http: () -> OkHttpClient = { OkHttpClient() }; private var mem: (() -> coil3.memory.MemoryCache?)? = null; private var disk: (() -> coil3.disk.DiskCache?)? = null
        fun okHttpClient(h: OkHttpClient) = apply { http = { h } }; fun okHttpClient(h: () -> OkHttpClient) = apply { http = h }; fun memoryCache(f: () -> coil3.memory.MemoryCache?) = apply { mem = f }; fun diskCache(f: () -> coil3.disk.DiskCache?) = apply { disk = f }; fun crossfade(b: Boolean) = this; fun crossfade(i: Int) = this; fun respectCacheHeaders(b: Boolean) = this; fun allowRgb565(b: Boolean) = this; fun allowHardware(b: Boolean) = this; fun bitmapConfig(x: android.graphics.Bitmap.Config) = this; fun error(i: Int) = this; fun placeholder(i: Int) = this; fun components(f: Components.() -> Unit) = this; fun dispatcher(d: Any) = this
        fun build(): ImageLoader { val h by lazy { http() }; val b = coil3.ImageLoader.Builder(PlatformContext.INSTANCE); mem?.let { b.memoryCache(it) }; disk?.let { b.diskCache(it) }
            b.components {
                add(coil3.map.Mapper<File, coil3.Uri> { d, _ -> coil3.Uri(scheme = "file", path = d.absolutePath) }, File::class); add(coil3.map.Mapper<android.net.Uri, coil3.Uri> { d, _ -> coil3.Uri(scheme = d.scheme, authority = d.authority, path = if (d.scheme == null || d.scheme == "file") d.path else d.encodedPath, query = d.encodedQuery) }, android.net.Uri::class)
                add(coil3.map.Mapper<Int, coil3.Uri> { d, _ -> coil3.Uri(scheme = "file", path = android.content.res.Resources.system.file(d).absolutePath) }, Int::class)
                add(Fetcher.Factory<coil3.Uri> { d, o, l -> if (d.scheme == "http" || d.scheme == "https") Http(d.toString(), o, l, h) else null }, coil3.Uri::class)
                add(SvgDecoder.Factory()); add(Pictures)
            }; return ImageLoader(b.build()) } }
}
internal val HEADERS = coil3.Extras.Key<okhttp3.Headers?>(default = null)

private class Http(private val url: String, private val o: Options, private val l: coil3.ImageLoader, private val http: OkHttpClient) : Fetcher {
    override suspend fun fetch(): SourceFetchResult {
        val k = o.diskCacheKey ?: url; val dc = l.diskCache
        if (dc != null && o.diskCachePolicy.readEnabled) dc.openSnapshot(k)?.let { s -> return SourceFetchResult(ImageSource(s.data, dc.fileSystem, k, s), type(dc.fileSystem.read(s.metadata) { readUtf8() }), DataSource.DISK) }
        if (!o.networkCachePolicy.readEnabled) throw java.io.IOException("No network for $url")
        val q = okhttp3.Request.Builder().url(url); o.extras[HEADERS]?.let { q.headers(it) }
        val a = http.newCall(q.build()).executeAsync(); try {
            if (!a.isSuccessful) throw java.io.IOException("HTTP ${a.code}: $url"); val body = kotlinx.coroutines.withContext(io) { a.body.bytes() }; val t = a.header("Content-Type")
            if (dc != null && o.diskCachePolicy.writeEnabled) dc.openEditor(k)?.let { e -> try { dc.fileSystem.write(e.metadata) { writeUtf8(t ?: "") }; dc.fileSystem.write(e.data) { write(body) }; e.commit() } catch (x: Exception) { try { e.abort() } catch (_: Exception) {} } }
            return SourceFetchResult(ImageSource(okio.Buffer().write(body), FileSystem.SYSTEM), type(t), DataSource.NETWORK)
        } finally { a.close() }
    }
    private fun type(t: String?) = (if (t.isNullOrEmpty() || t.startsWith("text/plain")) (if (url.substringBefore('?').endsWith(".svg", true)) "image/svg+xml" else null) ?: t else t)?.substringBefore(';')?.ifEmpty { null }
}
private val io = with(kotlinx.coroutines.Dispatchers) { IO }
private suspend fun okhttp3.Call.executeAsync(): okhttp3.Response = kotlinx.coroutines.suspendCancellableCoroutine { c -> c.invokeOnCancellation { cancel() }; enqueue(object : okhttp3.Callback { override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { if (c.isActive) c.resumeWith(Result.failure(e)) }; override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { if (c.isActive) c.resumeWith(Result.success(response)) else response.close() } }) }

/** Decodes to about the size it is shown at, turns photos the right way up and remembers whether a picture has see-through parts. */
internal object Pictures : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: coil3.ImageLoader): Decoder = Decoder {
        val b = result.source.source().readByteArray(); Moving.of(b)?.let { return@Decoder DecodeResult(it, false) }; val i = org.jetbrains.skia.Image.makeFromEncoded(b)
        val w = i.width; val h = i.height; val tw = (options.size.width as? coil3.size.Dimension.Pixels)?.px; val th = (options.size.height as? coil3.size.Dimension.Pixels)?.px
        val sx = tw?.let { it / w.toDouble() }; val sy = th?.let { it / h.toDouble() }; var s = if (sx == null && sy == null) 1.0 else if (sx == null) sy!! else if (sy == null) sx else if (options.scale == coil3.size.Scale.FILL) maxOf(sx, sy) else minOf(sx, sy)
        if (s > 1 && options.precision == coil3.size.Precision.INEXACT || s <= 0) s = 1.0
        val dw = maxOf(1, (w * s + .5).toInt()); val dh = maxOf(1, (h * s + .5).toInt())
        val opaque = b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() || i.imageInfo.colorAlphaType == org.jetbrains.skia.ColorAlphaType.OPAQUE
        val o = org.jetbrains.skia.Bitmap(); o.allocPixels(org.jetbrains.skia.ImageInfo(dw, dh, org.jetbrains.skia.ColorType.N32, if (opaque) org.jetbrains.skia.ColorAlphaType.OPAQUE else org.jetbrains.skia.ColorAlphaType.PREMUL, org.jetbrains.skia.ColorSpace.sRGB)); if (!opaque) o.erase(0)
        org.jetbrains.skia.Canvas(o).drawImageRect(i, org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat()), org.jetbrains.skia.Rect.makeWH(dw.toFloat(), dh.toFloat()), if (s < 1) org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR) else org.jetbrains.skia.SamplingMode.LINEAR, null, true)
        i.close(); o.setImmutable(); DecodeResult(o.asImage(), s < 1)
    }
}

/** A moving picture. Each time it is drawn it plans its next frame, so one that is out of sight stands still. */
private class Moving(private val codec: org.jetbrains.skia.Codec) : coil3.Image {
    override val width = codec.imageInfo.width; override val height = codec.imageInfo.height; override val shareable = true
    override val size get() = width * height * 8L
    private val frames = codec.framesInfo; private val turns = codec.repetitionCount
    private val page = org.jetbrains.skia.Bitmap().apply { allocPixels(org.jetbrains.skia.ImageInfo(codec.imageInfo.width, codec.imageInfo.height, org.jetbrains.skia.ColorType.N32, org.jetbrains.skia.ColorAlphaType.PREMUL, org.jetbrains.skia.ColorSpace.sRGB)) }
    private var at = 0; private var turn = 0; private var planned = false; private var old: org.jetbrains.skia.Image? = null
    private val shown = androidx.compose.runtime.mutableStateOf(read(0))
    private fun read(n: Int): org.jetbrains.skia.Image {
        // The page still holds the frame before this one, which most frames only change a part of.
        val need = frames[n].requiredFrame
        if (n > 0 && need >= 0 && frames[n - 1].disposalMethod != org.jetbrains.skia.AnimationDisposalMode.RESTORE_PREVIOUS) codec.readPixels(page, n, n - 1) else { page.erase(0); codec.readPixels(page, n) }
        return org.jetbrains.skia.Image.makeFromBitmap(page)
    }
    override fun draw(canvas: coil3.Canvas) {
        val i = shown.value
        canvas.drawImageRect(i, org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()), org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()), org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR), null, true)
        if (planned || at == frames.size - 1 && turns >= 0 && turn >= turns) return
        planned = true
        ahead.launch {
            val next = (at + 1) % frames.size; val wait = frames[at].duration.let { if (it <= 10) 100 else it }
            val begin = kotlin.time.TimeSource.Monotonic.markNow()
            val image = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { read(next) } } catch (e: Exception) { return@launch }
            kotlinx.coroutines.delay(wait - begin.elapsedNow().inWholeMilliseconds)
            if (next == 0) turn++
            old?.close(); old = shown.value; at = next; planned = false; shown.value = image
        }
    }
    companion object {
        private val ahead = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
        private fun ByteArray.says(n: Int, t: String) = size >= n + t.length && t.indices.all { this[n + it] == t[it].code.toByte() }
        /** GIF and moving WebP, the two that move on Android; null for a picture that stands still. */
        fun of(b: ByteArray): Moving? {
            if (!b.says(0, "GIF8") && !(b.says(0, "RIFF") && b.says(8, "WEBPVP8X") && b.size > 20 && b[20].toInt() and 2 != 0)) return null
            return try { org.jetbrains.skia.Codec.makeFromData(org.jetbrains.skia.Data.makeFromBytes(b)).takeIf { it.frameCount > 1 }?.let { Moving(it) } } catch (e: Exception) { null }
        }
    }
}
