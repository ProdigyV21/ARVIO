package com.arflix.tv.core.plugin.cloudstream

import com.arflix.tv.core.plugin.TestDiagnostics
import com.arflix.tv.domain.model.ExternalPluginEntry
import com.arflix.tv.domain.model.LocalScraperResult
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** CloudStream add-ons are Android programs. iOS runs no such code, so they are not recognised here. */
data class ExternalRepoParseResult(val name: String, val description: String?, val plugins: List<ExternalPluginEntry>)

@Singleton
class ExternalRepoParser @Inject constructor() {
    suspend fun tryParse(url: String, fallbackName: String? = null): ExternalRepoParseResult? = null
}

@Singleton
class ExternalExtensionLoader @Inject constructor() {
    suspend fun downloadExtension(scraperId: String, downloadUrl: String): File? = null
    fun ensureExtractorsLoaded(scraperIds: List<String>, diagnostics: TestDiagnostics? = null) = Unit
    fun deleteExtension(scraperId: String) = Unit
    fun clearAllExtensions() = Unit
    fun evictCache(scraperId: String) = Unit
}

@Singleton
class ExternalExtensionRunner @Inject constructor() {
    suspend fun execute(scraperId: String, tmdbId: String, mediaType: String, season: Int?, episode: Int?): List<LocalScraperResult> = emptyList()
    suspend fun executeWithDiagnostics(scraperId: String, tmdbId: String, mediaType: String, season: Int?, episode: Int?, diagnostics: TestDiagnostics): List<LocalScraperResult> = emptyList()
}

fun tvTypeFromString(value: String): String? = value.takeIf { it.isNotBlank() }
fun String.toContentType(): String = if (lowercase() in setOf("movie", "animemovie", "documentary", "torrent")) "movie" else "tv"
