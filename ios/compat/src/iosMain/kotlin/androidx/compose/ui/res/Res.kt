package androidx.compose.ui.res

import android.content.res.AppFiles
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

@Composable private fun res(): Resources { LocalConfiguration.current; return LocalContext.current.resources }
@Composable fun stringResource(id: Int): String = res().getString(id)
@Composable fun stringResource(id: Int, vararg a: Any): String = res().getString(id, *a)
@Composable fun pluralStringResource(id: Int, count: Int): String = res().getQuantityString(id, count)
@Composable fun pluralStringResource(id: Int, count: Int, vararg a: Any): String = res().getQuantityString(id, count, *a)
@Composable fun colorResource(id: Int): Color = Color(res().getColor(id))
internal object Images {
    private val made = object : android.util.LruCache<Int, ImageBitmap>(48 * 1024 * 1024) { override fun sizeOf(key: Int, value: ImageBitmap) = value.width * value.height * 4 }
    fun bitmap(id: Int): ImageBitmap = made[id] ?: org.jetbrains.skia.Image.makeFromEncoded(Resources.system.file(id).readBytes()).toComposeImageBitmap().also { made.put(id, it) }
    private val vectors = HashMap<Int, ImageVector>()
    fun vector(id: Int): ImageVector = vectors.getOrPut(id) { arvio.compat.ui.VectorXml.parse(Resources.system.file(id).readText()) }
}
@Composable fun painterResource(id: Int): Painter { val xml = AppFiles.ids[id]?.file?.endsWith(".xml") == true; return if (xml) { if (remember(id) { Resources.system.file(id).readText().contains("<vector") }) rememberVectorPainter(remember(id) { Images.vector(id) }) else remember(id) { arvio.compat.ui.VectorXml.shape(Resources.system.file(id).readText()) } } else remember(id) { BitmapPainter(Images.bitmap(id)) } }
fun ImageVector.Companion.vectorResource(theme: Any?, res: Resources, id: Int) = Images.vector(id)
@Composable fun ImageVector.Companion.vectorResource(id: Int): ImageVector = remember(id) { Images.vector(id) }
fun ImageBitmap.Companion.imageResource(res: Resources, id: Int): ImageBitmap = Images.bitmap(id)
@Composable fun ImageBitmap.Companion.imageResource(id: Int): ImageBitmap = remember(id) { Images.bitmap(id) }
