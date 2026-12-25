package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LivePreviewStatusTest {
    private val failed = PlaybackDiagnostic("Playback failed", "404", PlaybackDiagnosticSeverity.Error)
    private val retrying = PlaybackDiagnostic("Retrying source", "404", PlaybackDiagnosticSeverity.Warning)

    @Test fun aPlayingChannelShowsNothing() = assertEquals(LivePreviewStatus.PLAYING, livePreviewStatus(false, null))

    @Test fun aRetryIsStillLoading() = assertEquals(LivePreviewStatus.LOADING, livePreviewStatus(true, retrying))

    @Test fun aFailedChannelSaysSo() = assertEquals(LivePreviewStatus.FAILED, livePreviewStatus(false, failed))

    @Test fun tryingAFailedChannelAgainIsLoading() = assertEquals(LivePreviewStatus.LOADING, livePreviewStatus(true, failed))
}
