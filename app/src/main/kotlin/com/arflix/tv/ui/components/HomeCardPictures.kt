package com.arflix.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.mutableStateMapOf
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.util.Constants
import com.arflix.tv.util.TmdbImageSizing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.sqrt

/**
 * A second picture of a title for its open card on the TV Home with a hero background. The title's
 * own backdrop already fills the screen behind the rows, so the card shows another scene.
 *
 * TMDB often lists the same artwork several times, cropped or coloured differently, so a
 * candidate is compared with the backdrop first ([pictureSimilarity]). Only a title without
 * another scene keeps its backdrop in the card. What was found is kept on disk: a title is looked
 * up and compared once.
 */
object HomeCardPictures {
    /** Installed by the repository: a title's backdrops without text, as TMDB paths, best first. */
    @Volatile var candidates: (suspend (MediaType, Int) -> List<String>?)? = null

    /** "<type>_<id>" to the TMDB path of the picture; "" while a title has none this session. */
    private val paths = mutableStateMapOf<String, String>()
    private val lookups = HashMap<String, Deferred<Unit>>()
    private val permits = Semaphore(3)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val MAX_STORED = 1_500
    /** Candidates compared per title; the rest of TMDB's list has few or no votes. */
    private const val MAX_COMPARED = 5

    private fun key(item: MediaItem) = "${item.mediaType}_${item.id}"

    private fun stored(context: Context) =
        context.applicationContext.getSharedPreferences("home_card_pictures", Context.MODE_PRIVATE)

    /** The second picture of [item] once it is known, else null. A snapshot read. */
    fun urlFor(item: MediaItem): String? = paths[key(item)]
        ?.takeIf { it.isNotEmpty() && it != fileOf(item.backdrop) }
        ?.let { Constants.BACKDROP_BASE + it }

    /**
     * Looks up the second picture of [item] unless it is known. The lookup goes on when the caller
     * is cancelled by the next key press, so moving on never throws away what was loaded.
     */
    suspend fun load(context: Context, item: MediaItem) {
        val backdrop = item.backdrop?.takeIf { it.isNotBlank() } ?: return
        if (item.id <= 0 || item.isPlaceholder || item.status?.startsWith("iptv:") == true ||
            item.status?.startsWith("collection:") == true) return
        val key = key(item)
        if (paths.containsKey(key)) return
        val appContext = context.applicationContext
        synchronized(lookups) {
            lookups.getOrPut(key) {
                scope.async {
                    try {
                        find(appContext, key, item, backdrop)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        // Offline or a failed request: tried again the next time the title comes by.
                    } finally {
                        synchronized(lookups) { lookups.remove(key) }
                    }
                }
            }
        }.await()
    }

    /** TMDB no longer has this picture: the card goes back to the backdrop and looks again next time. */
    fun markFailed(context: Context, item: MediaItem) {
        paths[key(item)] = ""
        stored(context).edit().remove(key(item)).apply()
    }

    private suspend fun find(context: Context, key: String, item: MediaItem, backdrop: String) {
        val prefs = stored(context)
        prefs.getString(key, null)?.let { known ->
            paths[key] = known
            return
        }
        val list = permits.withPermit { candidates?.invoke(item.mediaType, item.id) } ?: return
        val others = list.filter { it != fileOf(backdrop) }.take(MAX_COMPARED)
        val found = if (others.isEmpty()) null else permits.withPermit {
            val main = thumbnail(context, backdrop) ?: return
            others.firstOrNull { path ->
                val other = thumbnail(context, Constants.BACKDROP_BASE + path) ?: return@firstOrNull false
                isAnotherScene(main, other)
            }
        }
        paths[key] = found.orEmpty()
        if (found != null) {
            val edit = prefs.edit()
            if (prefs.all.size >= MAX_STORED) edit.clear()
            edit.putString(key, found).apply()
        }
    }

    /** The picture as [PICTURE_GRID_WIDTH] x [PICTURE_GRID_HEIGHT] grey values, from its smallest TMDB size. */
    private suspend fun thumbnail(context: Context, url: String): FloatArray? {
        val request = ImageRequest.Builder(context)
            .data(TmdbImageSizing.forSlot(url, 300, 169, TmdbImageSizing.Kind.BACKDROP))
            .size(PICTURE_GRID_WIDTH * 4, PICTURE_GRID_HEIGHT * 4)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            ?: return null
        return greyPicture(bitmap)
    }

    private fun fileOf(url: String?): String? = url?.substringAfterLast('/')?.let { "/$it" }
}

internal const val PICTURE_GRID_WIDTH = 32
internal const val PICTURE_GRID_HEIGHT = 18

/** [bitmap] as [PICTURE_GRID_WIDTH] x [PICTURE_GRID_HEIGHT] grey values. */
internal fun greyPicture(bitmap: Bitmap): FloatArray {
    val small = Bitmap.createScaledBitmap(bitmap, PICTURE_GRID_WIDTH, PICTURE_GRID_HEIGHT, true)
    val pixels = IntArray(PICTURE_GRID_WIDTH * PICTURE_GRID_HEIGHT)
    small.getPixels(pixels, 0, PICTURE_GRID_WIDTH, 0, 0, PICTURE_GRID_WIDTH, PICTURE_GRID_HEIGHT)
    return FloatArray(pixels.size) { index ->
        val color = pixels[index]
        0.299f * (color shr 16 and 0xFF) + 0.587f * (color shr 8 and 0xFF) + 0.114f * (color and 0xFF)
    }
}

/**
 * From this [pictureSimilarity] on two pictures count as the same artwork in another crop or colour.
 * Measured on 30 popular titles: 29 had another scene, and one of those was a zoomed-in copy.
 */
internal const val SAME_ARTWORK_SIMILARITY = 0.55f

/** Below this spread of grey values a picture is nearly empty: a plain colour, or almost black. */
private const val MIN_PICTURE_CONTRAST = 14f

internal fun isEmptyPicture(picture: FloatArray): Boolean = contrast(picture) < MIN_PICTURE_CONTRAST

/** True when [other] is worth showing next to [main]: not the same artwork, and not an empty picture. */
internal fun isAnotherScene(main: FloatArray, other: FloatArray): Boolean =
    !isEmptyPicture(other) && pictureSimilarity(main, other) < SAME_ARTWORK_SIMILARITY

private fun contrast(picture: FloatArray): Float {
    val mean = picture.average().toFloat()
    return sqrt(picture.fold(0f) { sum, value -> sum + (value - mean) * (value - mean) } / picture.size)
}

/**
 * How much two grey pictures of [PICTURE_GRID_WIDTH] x [PICTURE_GRID_HEIGHT] look alike, up to 1:
 * their best correlation over small shifts, so another crop of one artwork still scores high.
 * Brightness and contrast do not count.
 */
internal fun pictureSimilarity(first: FloatArray, second: FloatArray): Float {
    var best = -1f
    for (shiftY in -3..3) for (shiftX in -6..6) {
        best = maxOf(best, correlation(first, second, shiftX, shiftY))
    }
    return best
}

private fun correlation(first: FloatArray, second: FloatArray, shiftX: Int, shiftY: Int): Float {
    var count = 0
    var sumA = 0.0; var sumB = 0.0; var sumAA = 0.0; var sumBB = 0.0; var sumAB = 0.0
    for (y in maxOf(0, -shiftY) until minOf(PICTURE_GRID_HEIGHT, PICTURE_GRID_HEIGHT - shiftY)) {
        for (x in maxOf(0, -shiftX) until minOf(PICTURE_GRID_WIDTH, PICTURE_GRID_WIDTH - shiftX)) {
            val a = first[y * PICTURE_GRID_WIDTH + x].toDouble()
            val b = second[(y + shiftY) * PICTURE_GRID_WIDTH + x + shiftX].toDouble()
            count++
            sumA += a; sumB += b; sumAA += a * a; sumBB += b * b; sumAB += a * b
        }
    }
    val spread = sqrt((count * sumAA - sumA * sumA) * (count * sumBB - sumB * sumB))
    return if (spread < 1e-6) 0f else ((count * sumAB - sumA * sumB) / spread).toFloat()
}
