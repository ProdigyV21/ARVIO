package com.arflix.tv.ui.screens.player

import android.content.Context
import com.arflix.tv.BuildConfig
import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.ui.screens.player.audiosync.SpotConnections

internal fun isExternalTextSubtitle(subtitle: Subtitle?): Boolean =
    subtitle != null && !subtitle.isEmbedded && !subtitle.isBitmap

internal fun isExplicitAudioSyncAvailable(context: Context): Boolean =
    BuildConfig.AUDIO_SYNC_AVAILABLE && !SpotConnections.isLowMemoryTv(context)

internal fun canShowExplicitAudioSyncAction(
    isAudioSyncAvailable: Boolean,
    isFindingBestMatch: Boolean,
    isAiTranslating: Boolean,
    isLiveAudioTranslating: Boolean,
    selectedSubtitle: Subtitle?,
): Boolean =
    isAudioSyncAvailable &&
        !isFindingBestMatch &&
        !isAiTranslating &&
        !isLiveAudioTranslating &&
        isExternalTextSubtitle(selectedSubtitle)

/** Ownership of an explicit request, including while its subtitle is still downloading. */
internal data class SubtitleAudioSyncRequest(
    val generation: Long,
    val streamUrl: String?,
    val subtitleKey: String,
) {
    fun isCurrent(
        generation: Long,
        streamUrl: String?,
        selectedSubtitle: Subtitle?,
        lockedSubtitleKey: String?,
        isAiTranslating: Boolean,
        isLiveAudioTranslating: Boolean,
    ): Boolean = this.generation == generation && this.streamUrl == streamUrl &&
        isExternalTextSubtitle(selectedSubtitle) &&
        SubtitleSelectionPolicy.key(selectedSubtitle!!) == subtitleKey &&
        (lockedSubtitleKey == null || lockedSubtitleKey == subtitleKey) &&
        !isAiTranslating && !isLiveAudioTranslating
}
