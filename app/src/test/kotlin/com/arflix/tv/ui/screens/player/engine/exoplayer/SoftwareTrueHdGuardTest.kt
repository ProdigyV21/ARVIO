package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SoftwareTrueHdGuardTest {
    private val trueHd = format(MimeTypes.AUDIO_TRUEHD, 8)

    @Test fun `only ffmpeg decoding truehd in a 32-bit arm process is at risk`() {
        assertTrue(SoftwareTrueHdGuard.isAtRisk("ffmpeg6.1-truehd", trueHd, arm32Process = true))
        // 64-bit software decode does not run the crashing ARM32 code.
        assertFalse(SoftwareTrueHdGuard.isAtRisk("ffmpeg6.1-truehd", trueHd, arm32Process = false))
        // Hardware TrueHD decoder (or passthrough via the platform renderer) stays untouched.
        assertFalse(SoftwareTrueHdGuard.isAtRisk("c2.vendor.truehd.decoder", trueHd, arm32Process = true))
        // FFmpeg decoding something else is untouched.
        assertFalse(SoftwareTrueHdGuard.isAtRisk("ffmpeg6.1-dca", format(MimeTypes.AUDIO_DTS, 6), arm32Process = true))
        assertFalse(SoftwareTrueHdGuard.isAtRisk(null, trueHd, arm32Process = true))
        assertFalse(SoftwareTrueHdGuard.isAtRisk("ffmpeg6.1-truehd", null, arm32Process = true))
    }

    @Test fun `picks the richest supported dolby track with the same language and role`() {
        val ac3 = group("ac3", format(MimeTypes.AUDIO_AC3, 6))
        val eac3 = group("eac3", format(MimeTypes.AUDIO_E_AC3, 6))
        val tracks = Tracks(listOf(
            group("truehd", trueHd),
            group("french", format(MimeTypes.AUDIO_E_AC3, 8).buildUpon().setLanguage("fr").build()),
            group("commentary", format(MimeTypes.AUDIO_E_AC3, 8).buildUpon().setRoleFlags(C.ROLE_FLAG_COMMENTARY).build()),
            group("unsupported", format(MimeTypes.AUDIO_E_AC3, 8), supported = false),
            group("aac", format(MimeTypes.AUDIO_AAC, 8)),
            ac3,
            eac3,
            group("stereo", format(MimeTypes.AUDIO_E_AC3, 2)),
        ))
        val picked = SoftwareTrueHdGuard.dolbyAlternative(trueHd, tracks)
        assertEquals(eac3.mediaTrackGroup, picked?.mediaTrackGroup)
        assertEquals(listOf(0), picked?.trackIndices)
    }

    @Test fun `untagged truehd matches only an untagged dolby track`() {
        val untagged = trueHd.buildUpon().setLanguage(C.LANGUAGE_UNDETERMINED).build()
        val unlabeled = group("unlabeled", format(MimeTypes.AUDIO_AC3, 6).buildUpon().setLanguage(null).build())
        val english = group("english", format(MimeTypes.AUDIO_AC3, 6))
        assertEquals(
            unlabeled.mediaTrackGroup,
            SoftwareTrueHdGuard.dolbyAlternative(untagged, Tracks(listOf(english, unlabeled)))?.mediaTrackGroup
        )
        assertNull(SoftwareTrueHdGuard.dolbyAlternative(untagged, Tracks(listOf(english))))
    }

    @Test fun `no dolby track keeps truehd`() {
        val tracks = Tracks(listOf(group("truehd", trueHd), group("dts", format(MimeTypes.AUDIO_DTS, 6))))
        assertNull(SoftwareTrueHdGuard.dolbyAlternative(trueHd, tracks))
        assertNull(SoftwareTrueHdGuard.dolbyAlternative(trueHd, Tracks.EMPTY))
    }

    private fun group(id: String, format: Format, supported: Boolean = true) = Tracks.Group(
        TrackGroup(id, format), false,
        intArrayOf(if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE), booleanArrayOf(false)
    )

    private fun format(mime: String, channels: Int) = Format.Builder()
        .setSampleMimeType(mime).setLanguage("en").setChannelCount(channels).setSampleRate(48_000)
        .build()
}
