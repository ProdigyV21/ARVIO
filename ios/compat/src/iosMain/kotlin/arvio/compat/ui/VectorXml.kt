package arvio.compat.ui
import arvio.compat.text.Regex
import arvio.compat.text.replace

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Android's vector drawables, as far as this app uses them. */
internal object VectorXml {
    private val tag = Regex("<(/?)([a-z-]+)([^>]*?)(/?)>", RegexOption.DOT_MATCHES_ALL); private val attr = Regex("android:([A-Za-z]+)\\s*=\\s*\"([^\"]*)\"")
    private fun color(s: String?): Color? = when { s == null -> null; s.startsWith("@android:color/white") -> Color.White; s.startsWith("@android:color/black") -> Color.Black; s.startsWith("#") -> Color(android.graphics.Color.parseColor(s)); s.startsWith("@android:color/transparent") -> null; else -> Color.White }
    private fun num(s: String?) = s?.removeSuffix("dp")?.removeSuffix("dip")?.toFloatOrNull()
    fun parse(xml: String): ImageVector {
        var b: ImageVector.Builder? = null
        for (m in tag.findAll(xml.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), ""))) {
            val (end, name, at, self) = m.destructured; val a = attr.findAll(at).associate { it.groupValues[1] to it.groupValues[2] }
            if (end == "/") { if (name == "group") b?.clearGroup(); continue }
            when (name) {
                "vector" -> b = ImageVector.Builder(defaultWidth = (num(a["width"]) ?: 24f).dp, defaultHeight = (num(a["height"]) ?: 24f).dp, viewportWidth = num(a["viewportWidth"]) ?: 24f, viewportHeight = num(a["viewportHeight"]) ?: 24f, autoMirror = a["autoMirrored"] == "true")
                "group" -> { b?.addGroup(rotate = num(a["rotation"]) ?: 0f, pivotX = num(a["pivotX"]) ?: 0f, pivotY = num(a["pivotY"]) ?: 0f, scaleX = num(a["scaleX"]) ?: 1f, scaleY = num(a["scaleY"]) ?: 1f, translationX = num(a["translateX"]) ?: 0f, translationY = num(a["translateY"]) ?: 0f); if (self == "/") b?.clearGroup() }
                "path" -> b?.addPath(addPathNodes(a["pathData"]), pathFillType = if (a["fillType"] == "evenOdd") PathFillType.EvenOdd else PathFillType.NonZero, fill = color(a["fillColor"])?.let { SolidColor(it) }, fillAlpha = num(a["fillAlpha"]) ?: 1f, stroke = color(a["strokeColor"])?.let { SolidColor(it) }, strokeAlpha = num(a["strokeAlpha"]) ?: 1f, strokeLineWidth = num(a["strokeWidth"]) ?: 0f,
                    strokeLineCap = when (a["strokeLineCap"]) { "round" -> StrokeCap.Round; "square" -> StrokeCap.Square; else -> StrokeCap.Butt }, strokeLineJoin = when (a["strokeLineJoin"]) { "round" -> StrokeJoin.Round; "bevel" -> StrokeJoin.Bevel; else -> StrokeJoin.Miter }, strokeLineMiter = num(a["strokeMiterLimit"]) ?: 4f)
            }
        }
        return b!!.build()
    }
    fun shape(xml: String): Painter = Regex("android:src=\"@drawable/([a-z0-9_]+)\"").find(xml)?.let { m -> android.content.res.Resources.system.getIdentifier(m.groupValues[1], "drawable", null).takeIf { it != 0 }?.let { BitmapPainter(androidx.compose.ui.res.Images.bitmap(it)) } } ?: ColorPainter(Color.Transparent)
}
