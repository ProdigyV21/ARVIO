package com.arflix.tv.ui.screens.player.subtitles.ai

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel
import com.arflix.tv.ui.screens.player.subtitles.SubtitleTranslationService
import com.arflix.tv.ui.screens.player.subtitles.subtitleAiModelForKey
import com.arflix.tv.util.settingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The AI the user set up under Settings, AI subtitles (their own key, or a custom endpoint), for
 * requests outside subtitles. The key goes to that provider only.
 */
@Singleton
class OwnAiModel @Inject constructor(@ApplicationContext private val context: Context) {
    private val customStore by lazy { CustomAiConfigStore.from(context) }

    /** True while a built-in key or an enabled custom endpoint is saved. */
    val isAvailable: Flow<Boolean> by lazy {
        combine(context.settingsDataStore.data, customStore.config) { prefs, custom ->
            !prefs[API_KEY].isNullOrBlank() || custom.isActive
        }.distinctUntilChanged()
    }

    /** The model's reply, or null when it could not be reached (no key, a wrong key, no network). */
    suspend fun complete(system: String, user: String): String? {
        val prefs = context.settingsDataStore.data.first()
        val key = prefs[API_KEY].orEmpty().trim()
        // The key's own prefix wins: a Gemini key saved while the model setting still says Groq
        // (its default) would otherwise go to Groq and fail with HTTP 401.
        val model = subtitleAiModelForKey(key)
            ?: runCatching { SubtitleAiModel.valueOf(prefs[MODEL] ?: "") }
                .getOrDefault(SubtitleAiModel.GROQ_LLAMA_70B)
        return SubtitleTranslationService(
            apiKeyProvider = { key },
            modelProvider = { model },
            customConfigProvider = { customStore.current },
        ).complete(system, user)
    }

    private companion object {
        // Global (device-wide) keys, the ones Settings → AI subtitles writes.
        val API_KEY = stringPreferencesKey("subtitle_ai_api_key")
        val MODEL = stringPreferencesKey("subtitle_ai_model")
    }
}
