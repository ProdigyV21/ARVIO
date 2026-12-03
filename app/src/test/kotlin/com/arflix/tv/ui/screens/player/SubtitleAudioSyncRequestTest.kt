package com.arflix.tv.ui.screens.player

import com.arflix.tv.data.model.Subtitle
import com.arflix.tv.ui.screens.player.subtitles.RETIMED_SUBTITLE_ID_SUFFIX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleAudioSyncRequestTest {

    private val external = Subtitle(
        id = "opensub_1",
        url = "https://subs.example/1.srt",
        lang = "en",
        label = "English",
        provider = "opensubtitles",
        isEmbedded = false,
    )

    private val other = external.copy(
        id = "opensub_2",
        url = "https://subs.example/2.srt",
        label = "English 2",
    )

    private val request = SubtitleAudioSyncRequest(
        generation = 4L,
        streamUrl = "https://stream.example/movie.mkv",
        subtitleKey = SubtitleSelectionPolicy.key(external),
    )

    private val embedded = external.copy(id = "emb_1", url = "", isEmbedded = true)
    private val bitmap = external.copy(id = "pgs_1", url = "", isEmbedded = true, isBitmap = true)
    private val blankLang = external.copy(id = "blank_1", lang = "")
    private val secondExternal = external.copy(id = "opensub_3", label = "English 3")

    @Test
    fun syncActionVisibilityRequiresAvailableBuildExternalTextAndIdlePlayer() {
        assertTrue(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = external,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = false,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = external,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = true,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = external,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = true,
                isLiveAudioTranslating = false,
                selectedSubtitle = external,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = true,
                selectedSubtitle = external,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = null,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = embedded,
            )
        )
        assertFalse(
            canShowExplicitAudioSyncAction(
                isAudioSyncAvailable = true,
                isFindingBestMatch = false,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
                selectedSubtitle = bitmap,
            )
        )
    }

    @Test
    fun tvHeadersHandleBlankLanguageMatchGroupHideWhenIdleOrScanningAndOffsetCursor() {
        assertEquals("Unknown", subtitleGroupName(""))
        val unknownHeaders = tvSubtitleGroupHeaders(
            groupName = "Unknown",
            matchLanguageName = "Hebrew",
            aiTargetLanguageName = "Hebrew",
            isAiAvailable = true,
            selectedSubtitle = blankLang,
            selectedSubtitleGroupName = subtitleGroupName(blankLang.lang),
            isAudioSyncAvailable = true,
        )
        assertTrue(unknownHeaders.syncAudioGroup)
        assertEquals(0, unknownHeaders.syncAudioHeaderIdx)
        assertEquals(1, unknownHeaders.headerCount)

        val matchGroupNoSelection = tvSubtitleGroupHeaders(
            groupName = "Hebrew",
            matchLanguageName = "Hebrew",
            aiTargetLanguageName = "Hebrew",
            isAiAvailable = true,
            selectedSubtitle = null,
            selectedSubtitleGroupName = "",
            isAudioSyncAvailable = true,
        )
        assertTrue(matchGroupNoSelection.matchGroup)
        assertFalse(matchGroupNoSelection.syncAudioGroup)
        assertTrue(matchGroupNoSelection.aiGroup)
        assertEquals(2, matchGroupNoSelection.headerCount)

        val whileScanning = tvSubtitleGroupHeaders(
            groupName = "English",
            matchLanguageName = "Hebrew",
            aiTargetLanguageName = "Hebrew",
            isAiAvailable = true,
            selectedSubtitle = external,
            selectedSubtitleGroupName = subtitleGroupName(external.lang),
            isAudioSyncAvailable = true,
            isFindingBestMatch = true,
        )
        assertFalse(whileScanning.syncAudioGroup)
        assertEquals(0, whileScanning.headerCount)

        val englishHeaders = tvSubtitleGroupHeaders(
            groupName = "English",
            matchLanguageName = "Hebrew",
            aiTargetLanguageName = "Hebrew",
            isAiAvailable = true,
            selectedSubtitle = external,
            selectedSubtitleGroupName = subtitleGroupName(external.lang),
            isAudioSyncAvailable = true,
        )
        assertEquals(1, englishHeaders.headerCount)
        assertEquals(
            1,
            initialTvSubtitleTrackIndex(
                groupSubtitles = listOf(0 to external, 1 to other),
                selectedSubtitle = external,
                headers = englishHeaders,
            )
        )

        val targetExternal = external.copy(id = "heb_2", lang = "he")
        val targetFirst = external.copy(id = "heb_1", lang = "he")
        val targetHeaders = tvSubtitleGroupHeaders(
            groupName = "Hebrew",
            matchLanguageName = "Hebrew",
            aiTargetLanguageName = "Hebrew",
            isAiAvailable = true,
            selectedSubtitle = targetExternal,
            selectedSubtitleGroupName = subtitleGroupName(targetExternal.lang),
            isAudioSyncAvailable = true,
        )
        assertEquals(3, targetHeaders.headerCount)
        assertEquals(
            4,
            initialTvSubtitleTrackIndex(
                groupSubtitles = listOf(0 to targetFirst, 1 to targetExternal),
                selectedSubtitle = targetExternal,
                headers = targetHeaders,
            )
        )
        assertEquals(
            0,
            initialTvSubtitleTrackIndex(
                groupSubtitles = listOf(0 to secondExternal),
                selectedSubtitle = external,
                headers = matchGroupNoSelection,
            )
        )
    }

    @Test
    fun currentWhileTheSameSubtitleIsStillSelected() {
        assertTrue(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external.copy(url = "file:///cache/1.srt"),
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
        assertTrue(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external.copy(
                    id = external.id + RETIMED_SUBTITLE_ID_SUFFIX,
                    url = "file:///cache/1_retimed.srt",
                ),
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
    }

    @Test
    fun currentWhenExternalSubtitleWasAutoSelectedWithoutUserLock() {
        assertTrue(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external,
                lockedSubtitleKey = null,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
    }

    @Test
    fun staleAfterANewStreamStarts() {
        assertFalse(
            request.isCurrent(
                generation = 5L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external,
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/other.mkv",
                selectedSubtitle = external,
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
    }

    @Test
    fun staleAfterTheViewerPicksAnotherSubtitle() {
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = other,
                lockedSubtitleKey = SubtitleSelectionPolicy.key(other),
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external.copy(isEmbedded = true),
                lockedSubtitleKey = null,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = null,
                lockedSubtitleKey = null,
                isAiTranslating = false,
                isLiveAudioTranslating = false,
            )
        )
    }

    @Test
    fun staleWhenAiOrLiveTakesTheScreen() {
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external,
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = true,
                isLiveAudioTranslating = false,
            )
        )
        assertFalse(
            request.isCurrent(
                generation = 4L,
                streamUrl = "https://stream.example/movie.mkv",
                selectedSubtitle = external,
                lockedSubtitleKey = SubtitleSelectionPolicy.key(external),
                isAiTranslating = false,
                isLiveAudioTranslating = true,
            )
        )
    }
}
