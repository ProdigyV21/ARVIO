package coil.decode
typealias DataSource = coil3.decode.DataSource
/** iOS knows these formats by itself. */
object SvgDecoder { class Factory(val useViewBoundsAsIntrinsicSize: Boolean = true, val renderToBitmap: Boolean = true) }
object ImageDecoderDecoder { class Factory }
object GifDecoder { class Factory }
