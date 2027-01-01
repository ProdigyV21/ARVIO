@file:Suppress("unused")
package coil.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.imageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult

private fun m(x: Any?) = if (x is ImageRequest) x.r else x
/** Draws what coil has loaded. */
class AsyncImagePainter internal constructor(private val p: coil3.compose.AsyncImagePainter) : Painter() {
    override val intrinsicSize get() = p.intrinsicSize
    val state: State get() = s(p.state.value)
    private var a = 1f; private var f: ColorFilter? = null
    override fun applyAlpha(alpha: Float): Boolean { a = alpha; return true }
    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean { f = colorFilter; return true }
    override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() { with(p) { draw(size, a, f) } }
    sealed class State { abstract val painter: Painter?
    object Empty : State() { override val painter: Painter? = null }; class Loading(override val painter: Painter?) : State(); class Success(override val painter: Painter, val result: SuccessResult) : State(); class Error(override val painter: Painter?, val result: ErrorResult) : State() } }
private fun s(x: coil3.compose.AsyncImagePainter.State): AsyncImagePainter.State = when (x) { is coil3.compose.AsyncImagePainter.State.Empty -> AsyncImagePainter.State.Empty; is coil3.compose.AsyncImagePainter.State.Loading -> AsyncImagePainter.State.Loading(x.painter); is coil3.compose.AsyncImagePainter.State.Success -> AsyncImagePainter.State.Success(x.painter, SuccessResult(x.result)); is coil3.compose.AsyncImagePainter.State.Error -> AsyncImagePainter.State.Error(x.painter, ErrorResult(x.result)) }
@Composable fun AsyncImage(model: Any?, contentDescription: String?, imageLoader: ImageLoader, modifier: Modifier = Modifier, placeholder: Painter? = null, error: Painter? = null, fallback: Painter? = error, onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null, onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null, onError: ((AsyncImagePainter.State.Error) -> Unit)? = null, alignment: Alignment = Alignment.Center, contentScale: ContentScale = ContentScale.Fit, alpha: Float = 1f, colorFilter: ColorFilter? = null, filterQuality: FilterQuality = FilterQuality.Low, clipToBounds: Boolean = true) =
    coil3.compose.AsyncImage(m(model), contentDescription, imageLoader.r, modifier, placeholder, error, fallback, onLoading?.let { f -> { x -> f(s(x) as AsyncImagePainter.State.Loading) } }, onSuccess?.let { f -> { x -> f(s(x) as AsyncImagePainter.State.Success) } }, onError?.let { f -> { x -> f(s(x) as AsyncImagePainter.State.Error) } }, alignment, contentScale, alpha, colorFilter, filterQuality, clipToBounds)
@Composable fun AsyncImage(model: Any?, contentDescription: String?, modifier: Modifier = Modifier, placeholder: Painter? = null, error: Painter? = null, fallback: Painter? = error, onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null, onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null, onError: ((AsyncImagePainter.State.Error) -> Unit)? = null, alignment: Alignment = Alignment.Center, contentScale: ContentScale = ContentScale.Fit, alpha: Float = 1f, colorFilter: ColorFilter? = null, filterQuality: FilterQuality = FilterQuality.Low, clipToBounds: Boolean = true) =
    AsyncImage(model, contentDescription, LocalContext.current.imageLoader, modifier, placeholder, error, fallback, onLoading, onSuccess, onError, alignment, contentScale, alpha, colorFilter, filterQuality, clipToBounds)
@Composable fun rememberAsyncImagePainter(model: Any?, imageLoader: ImageLoader = LocalContext.current.imageLoader, onState: ((AsyncImagePainter.State) -> Unit)? = null, contentScale: ContentScale = ContentScale.Fit, filterQuality: FilterQuality = FilterQuality.Low): AsyncImagePainter { val p = coil3.compose.rememberAsyncImagePainter(m(model), imageLoader.r, onState = onState?.let { f -> { x -> f(s(x)) } }, contentScale = contentScale, filterQuality = filterQuality); return androidx.compose.runtime.remember(p) { AsyncImagePainter(p) } }

@Composable fun SubcomposeAsyncImage(model: Any?, contentDescription: String?, modifier: Modifier = Modifier, loading: (@Composable () -> Unit)? = null, error: (@Composable () -> Unit)? = null, alignment: Alignment = Alignment.Center, contentScale: ContentScale = ContentScale.Fit) =
    coil3.compose.SubcomposeAsyncImage(m(model), contentDescription, LocalContext.current.imageLoader.r, modifier, loading = loading?.let { f -> { f() } }, error = error?.let { f -> { f() } }, alignment = alignment, contentScale = contentScale)
