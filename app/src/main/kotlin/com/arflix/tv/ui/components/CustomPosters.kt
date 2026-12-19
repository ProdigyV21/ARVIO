package com.arflix.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.util.CustomPosterTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * The active profile's custom poster template (issue #1209) and what cards need to use it.
 *
 * One app-level collector keeps [template] in step with the active profile's setting, so a card
 * reads a snapshot state instead of each card collecting DataStore.
 */
object CustomPosters {
    /** The active profile's template; "" when off. */
    var template by mutableStateOf("")
        private set

    /** Installed by the repository; resolves (and caches) a title's IMDb id. */
    @Volatile var imdbResolver: (suspend (MediaType, Int) -> String?)? = null

    /** "<type>_<id>" to the IMDb id; "" means TMDB has none. */
    private val imdbIds = mutableStateMapOf<String, String>()
    /** URLs the poster service answered with an error; those cards show the TMDB poster. */
    private val failedUrls = mutableStateMapOf<String, Boolean>()

    private val requested = ConcurrentHashMap.newKeySet<String>()
    private val permits = Semaphore(3)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun key(mediaType: MediaType, id: Int) = "${mediaType}_$id"

    fun applyTemplate(raw: String?) {
        val normalized = CustomPosterTemplate.normalize(raw)
        if (normalized != template) {
            template = normalized
            failedUrls.clear()
        }
    }

    /** Remember an IMDb id learned elsewhere (addon catalogs, details) so no lookup is needed. */
    fun putImdbId(mediaType: MediaType, id: Int, imdbId: String?) {
        val value = imdbId?.trim().orEmpty()
        if (id <= 0 || !value.startsWith("tt", ignoreCase = true)) return
        val k = key(mediaType, id)
        if (imdbIds[k] == value) return
        // Snapshot state may be written from any thread.
        imdbIds[k] = value
    }

    fun markFailed(url: String) {
        failedUrls[url] = true
    }

    private fun requestImdb(mediaType: MediaType, id: Int) {
        val k = key(mediaType, id)
        val resolve = imdbResolver ?: return
        if (imdbIds.containsKey(k) || !requested.add(k)) return
        scope.launch {
            val imdb = try {
                permits.withPermit { resolve(mediaType, id) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
            withContext(Dispatchers.Main.immediate) { imdbIds[k] = imdb?.trim().orEmpty() }
        }
    }

    /**
     * The custom poster URL a card should load for [item], or null to keep its normal artwork:
     * no template, no TMDB id, the IMDb id still unknown, or the poster service failed it.
     */
    @Composable
    fun urlFor(item: MediaItem, landscape: Boolean): String? {
        val current = template
        if (current.isBlank() || item.id <= 0 || item.isPlaceholder) return null
        if (landscape && !CustomPosterTemplate.supportsLandscape(current)) return null
        val imdb = if (CustomPosterTemplate.needsImdb(current)) {
            val known = item.homeServerImdbId?.takeIf { it.startsWith("tt", ignoreCase = true) }
            if (known != null) known else {
                LaunchedEffect(item.mediaType, item.id) { requestImdb(item.mediaType, item.id) }
                imdbIds[key(item.mediaType, item.id)] ?: return null
            }
        } else null
        val url = CustomPosterTemplate.build(current, item.mediaType, item.id, imdb, landscape) ?: return null
        return if (failedUrls[url] == true) null else url
    }
}
