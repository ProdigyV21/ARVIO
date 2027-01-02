@file:Suppress("unused", "UNUSED_PARAMETER")
package coil.request

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import coil3.request.crossfade
import coil3.toBitmap

typealias CachePolicy = coil3.request.CachePolicy
typealias Disposable = coil3.request.Disposable
class ImageRequest internal constructor(val r: coil3.request.ImageRequest) {
    val data: Any get() = r.data; val memoryCacheKey: String? get() = r.memoryCacheKey; val diskCacheKey: String? get() = r.diskCacheKey
    override fun equals(other: Any?) = other is ImageRequest && other.r == r; override fun hashCode() = r.hashCode()
    fun newBuilder(c: Context? = null) = Builder(r.newBuilder())
    class Builder internal constructor(private val b: coil3.request.ImageRequest.Builder) { constructor(c: Context) : this(coil3.request.ImageRequest.Builder(coil3.PlatformContext.INSTANCE))
        fun data(d: Any?) = apply { b.data(d) }; fun size(s: Int) = apply { b.size(s) }; fun size(w: Int, h: Int) = apply { b.size(w, h) }; fun size(s: coil3.size.Size) = apply { b.size(s) }; fun scale(s: coil3.size.Scale) = apply { b.scale(s) }; fun precision(p: coil3.size.Precision) = apply { b.precision(p) }; fun crossfade(ms: Int) = apply { b.crossfade(ms) }; fun crossfade(on: Boolean) = apply { b.crossfade(on) }
        fun memoryCacheKey(k: String?) = apply { b.memoryCacheKey(k) }; fun placeholderMemoryCacheKey(k: String?) = apply { b.placeholderMemoryCacheKey(k) }; fun diskCacheKey(k: String?) = apply { b.diskCacheKey(k) }; fun memoryCachePolicy(p: CachePolicy) = apply { b.memoryCachePolicy(p) }; fun diskCachePolicy(p: CachePolicy) = apply { b.diskCachePolicy(p) }; fun networkCachePolicy(p: CachePolicy) = apply { b.networkCachePolicy(p) }
        fun headers(h: okhttp3.Headers) = apply { b.extras[coil.HEADERS] = h }; fun addHeader(n: String, v: String) = apply { b.extras[coil.HEADERS] = (b.extras.build()[coil.HEADERS]?.newBuilder() ?: okhttp3.Headers.Builder()).add(n, v).build() }; fun setHeader(n: String, v: String) = addHeader(n, v)
        fun allowHardware(x: Boolean) = this; fun allowRgb565(x: Boolean) = this; fun bitmapConfig(c: Bitmap.Config) = this; fun dispatcher(d: kotlinx.coroutines.CoroutineDispatcher) = this; fun error(i: Int) = this; fun placeholder(i: Int) = this; fun fallback(i: Int) = this; fun tag(t: Any?) = this
        fun listener(onStart: (ImageRequest) -> Unit = {}, onCancel: (ImageRequest) -> Unit = {}, onError: (ImageRequest, ErrorResult) -> Unit = { _, _ -> }, onSuccess: (ImageRequest, SuccessResult) -> Unit = { _, _ -> }) = apply { b.listener({ onStart(ImageRequest(it)) }, { onCancel(ImageRequest(it)) }, { q, e -> onError(ImageRequest(q), ErrorResult(e)) }, { q, e -> onSuccess(ImageRequest(q), SuccessResult(e)) }) }
        fun target(onStart: (Drawable?) -> Unit = {}, onError: (Drawable?) -> Unit = {}, onSuccess: (Drawable) -> Unit = {}) = apply { b.target({ onStart(null) }, { onError(null) }, { onSuccess(BitmapDrawable(null, Bitmap.of(it.toBitmap()))) }) }
        fun build() = ImageRequest(b.build()) }
}
sealed class ImageResult { abstract val drawable: Drawable?; abstract val request: ImageRequest; internal companion object { fun of(x: coil3.request.ImageResult): ImageResult = when (x) { is coil3.request.SuccessResult -> SuccessResult(x); is coil3.request.ErrorResult -> ErrorResult(x) } } }
class SuccessResult internal constructor(private val x: coil3.request.SuccessResult) : ImageResult() { override val drawable: Drawable by lazy { BitmapDrawable(null, Bitmap.of(x.image.toBitmap())) }; override val request get() = ImageRequest(x.request); val dataSource get() = x.dataSource; val memoryCacheKey get() = x.memoryCacheKey; val diskCacheKey get() = x.diskCacheKey }
class ErrorResult internal constructor(private val x: coil3.request.ErrorResult) : ImageResult() { override val drawable: Drawable? = null; override val request get() = ImageRequest(x.request); val throwable get() = x.throwable }
