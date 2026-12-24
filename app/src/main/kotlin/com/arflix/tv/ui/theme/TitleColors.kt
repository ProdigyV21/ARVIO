package com.arflix.tv.ui.theme

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.collection.LruCache
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.arflix.tv.util.TmdbImageSizing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

/** The two shades one title's colour is used in. */
data class TitleColors(
    /** Bright enough to read as a 2 dp focus ring over any artwork. */
    val ring: Color,
    /** Deeper, for the light behind the rows. */
    val light: Color,
)

/** One colour of a picture and how much of the picture it covers. */
internal data class ColorShare(val rgb: Int, val population: Int)

/** Side of the picture a colour is read from; more pixels do not change the answer. */
private const val SAMPLE_PX = 72

/** A logo gives the title's colour only when this much of its lettering is coloured. */
private const val LOGO_MIN_SHARE = 0.18f
private const val PICTURE_MIN_SHARE = 0.02f

private object NoColors

/** Colours found so far, by picture; [NoColors] for a picture without a usable one. */
private val colorsByUrl = LruCache<String, Any>(200)

/**
 * The colour of a title: its logo's when that is coloured, otherwise the most striking one of its
 * [pictureUrl]. Null when both are (nearly) black and white.
 */
suspend fun loadTitleColors(context: Context, logoUrl: String?, pictureUrl: String?): TitleColors? =
    colorsOf(context, logoUrl, LOGO_MIN_SHARE) ?: colorsOf(context, pictureUrl, PICTURE_MIN_SHARE)

private suspend fun colorsOf(context: Context, url: String?, minShare: Float): TitleColors? {
    if (url.isNullOrBlank()) return null
    colorsByUrl.get(url)?.let { return it as? TitleColors }
    val shares = try {
        val request = ImageRequest.Builder(context)
            .data(TmdbImageSizing.forSlot(url, SAMPLE_PX * 2, 0, TmdbImageSizing.Kind.POSTER))
            .size(SAMPLE_PX)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return null
        withContext(Dispatchers.Default) {
            Palette.from(bitmap).clearFilters().maximumColorCount(16).generate()
                .swatches.map { ColorShare(it.rgb, it.population) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return null
    }
    val colors = pickTitleColors(shares, minShare)
    colorsByUrl.put(url, colors ?: NoColors)
    return colors
}

/**
 * Picks the colour people would name when asked for the title's: saturated, neither black nor
 * white, and covering a fair part of the picture. Skin tones count for less, since they fill many
 * posters without being the poster's colour. Null when no colour covers [minShare] of the picture.
 */
internal fun pickTitleColors(shares: List<ColorShare>, minShare: Float): TitleColors? {
    // Black is a poster's background, or a logo's transparent pixels: neither says how
    // colourful the rest is.
    val visible = shares.map { it to it.rgb.toHsl() }.filter { (_, hsl) -> hsl.lightness > 0.08f }
    val total = visible.sumOf { it.first.population }.toFloat()
    if (total <= 0f) return null
    val best = visible
        .filter { (_, hsl) -> hsl.saturation >= 0.28f && hsl.lightness in 0.14f..0.9f }
        .maxByOrNull { (share, hsl) ->
            val chroma = hsl.saturation * (1f - abs(2f * hsl.lightness - 1f))
            val skin = hsl.hue in 8f..42f && hsl.saturation < 0.62f
            sqrt(share.population / total) * (0.25f + chroma) * (if (skin) 0.4f else 1f)
        } ?: return null
    val hue = best.second.hue
    val related = visible.filter { (_, hsl) ->
        hsl.saturation >= 0.28f && abs((hsl.hue - hue + 540f) % 360f - 180f) < 30f
    }.sumOf { it.first.population }
    if (related / total < minShare) return null
    val saturation = best.second.saturation
    return TitleColors(
        ring = Color.hsl(hue, saturation.coerceIn(0.55f, 0.95f), 0.68f),
        light = Color.hsl(hue, saturation.coerceIn(0.4f, 0.85f), 0.45f),
    )
}

private class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

private fun Int.toHsl(): Hsl {
    val r = ((this shr 16) and 0xFF) / 255f
    val g = ((this shr 8) and 0xFF) / 255f
    val b = (this and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val lightness = (max + min) / 2f
    if (delta < 0.001f) return Hsl(0f, 0f, lightness)
    val hue = 60f * when (max) {
        r -> ((g - b) / delta + 6f) % 6f
        g -> (b - r) / delta + 2f
        else -> (r - g) / delta + 4f
    }
    // Rounding can push the hue to exactly 360 and the saturation just past 1.
    return Hsl(hue.coerceIn(0f, 359.99f), (delta / (1f - abs(2f * lightness - 1f))).coerceIn(0f, 1f), lightness)
}
