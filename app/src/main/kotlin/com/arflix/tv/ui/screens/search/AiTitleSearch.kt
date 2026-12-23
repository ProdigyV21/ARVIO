package com.arflix.tv.ui.screens.search

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel
import com.arflix.tv.ui.screens.player.subtitles.SubtitleTranslationService
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.subtitleAiModelForKey
import com.arflix.tv.util.settingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** One title the model suggested, before it is looked up on TMDB. */
data class AiTitleSuggestion(val title: String, val year: Int?, val type: MediaType?)

/** The model's reading of the request ([summary], in the request's language) and its titles. */
data class AiTitleSuggestions(val summary: String, val titles: List<AiTitleSuggestion>)

/**
 * Free-text search ("Disney movies from 1960", "werewolf movies") with the AI key the user saved
 * for subtitles, or their custom AI endpoint. The model only names titles; every one is then
 * looked up on TMDB, so a title it invents finds no card and is dropped.
 *
 * Nothing is sent until the viewer presses "Search with AI": typing never reaches the model.
 */
@Singleton
class AiTitleSearch @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val customStore by lazy { CustomAiConfigStore.from(context) }

    /** True while a built-in key or an enabled custom endpoint is saved. */
    val isAvailable: Flow<Boolean> by lazy {
        combine(context.settingsDataStore.data, customStore.config) { prefs, custom ->
            !prefs[API_KEY].isNullOrBlank() || custom.isActive
        }.distinctUntilChanged()
    }

    /**
     * The model's titles for [request]. Null only when the model could not be reached (no key, a
     * wrong key, no network); a reply with no titles in it is an answer of "nothing found".
     */
    suspend fun suggest(request: String): AiTitleSuggestions? {
        val prefs = context.settingsDataStore.data.first()
        val key = prefs[API_KEY].orEmpty().trim()
        // The key's own prefix wins: a Gemini key saved while the model setting still says Groq
        // (its default) would otherwise go to Groq and fail with HTTP 401.
        val model = subtitleAiModelForKey(key)
            ?: runCatching { SubtitleAiModel.valueOf(prefs[MODEL] ?: "") }
                .getOrDefault(SubtitleAiModel.GROQ_LLAMA_70B)
        val service = SubtitleTranslationService(
            apiKeyProvider = { key },
            modelProvider = { model },
            customConfigProvider = { customStore.current },
        )
        val reply = service.complete(SYSTEM_PROMPT, request.trim()) ?: return null
        return parseAiTitleSuggestions(reply)
    }

    private companion object {
        // Global (device-wide) keys, the ones Settings → AI subtitles writes.
        val API_KEY = stringPreferencesKey("subtitle_ai_api_key")
        val MODEL = stringPreferencesKey("subtitle_ai_model")
    }
}

internal const val AI_SEARCH_MAX_TITLES = 20

internal val SYSTEM_PROMPT = """
You are the search box of a movie and TV streaming app. The user describes what they want to
watch, in any language: a genre, a theme, a studio, a decade, an actor, a mood, or a title.
Answer with ONLY one JSON object, no other text:
{"summary": "...", "results": [{"title": "...", "year": 1961, "type": "movie"}]}
Rules:
1. "summary": what you searched for, at most 8 words, in the same language as the request.
2. "results": up to $AI_SEARCH_MAX_TITLES real, released movies or TV series that best match, best match first.
3. "title": the original English release title (or the original title when there is no English one).
4. "year": the first release year. "type": "movie" or "tv".
5. Never invent titles. If unsure a title exists, leave it out.
6. If the request names a specific title, put it first.
""".trimIndent()

/**
 * Reads the model's JSON: bare, fenced in ```json, or with text around it. A reply without
 * titles (an empty list, or prose such as "I don't know that") gives no titles: the model
 * answered, it just found nothing.
 */
internal fun parseAiTitleSuggestions(raw: String): AiTitleSuggestions {
    val none = AiTitleSuggestions("", emptyList())
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return none
    val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return none
    val array = json.optJSONArray("results") ?: json.optJSONArray("titles") ?: return none
    val titles = ArrayList<AiTitleSuggestion>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val title = obj.optString("title").trim()
        if (title.isEmpty()) continue
        val year = obj.opt("year")?.toString()?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1880..2100 }
        val type = when (obj.optString("type").trim().lowercase()) {
            "movie", "film" -> MediaType.MOVIE
            "tv", "series", "show", "tv series", "tv show" -> MediaType.TV
            else -> null
        }
        titles.add(AiTitleSuggestion(title, year, type))
    }
    val distinct = titles.distinctBy { Triple(it.title.lowercase(), it.year, it.type) }.take(AI_SEARCH_MAX_TITLES)
    return AiTitleSuggestions(json.optString("summary").trim(), distinct)
}

/**
 * The TMDB result that is [suggestion]: same type, and the same year give or take one (release
 * years differ by country). Without a year, the first result of the type. Null when nothing fits,
 * so a wrong guess never shows a different film under the AI's heading.
 */
internal fun pickAiMatch(suggestion: AiTitleSuggestion, candidates: List<MediaItem>): MediaItem? {
    val typed = if (suggestion.type == null) candidates else candidates.filter { it.mediaType == suggestion.type }
    if (typed.isEmpty()) return null
    val year = suggestion.year ?: return typed.first()
    return typed.firstOrNull { item ->
        val itemYear = item.year.take(4).toIntOrNull() ?: return@firstOrNull false
        kotlin.math.abs(itemYear - year) <= 1
    }
}
