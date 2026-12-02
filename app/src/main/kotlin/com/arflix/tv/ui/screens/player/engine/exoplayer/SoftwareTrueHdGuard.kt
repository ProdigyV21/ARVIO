package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks

/**
 * The bundled FFmpeg's 32-bit ARM TrueHD (MLP) code kills the whole app mid-movie: a native
 * SIGSEGV in `ff_mlp_filter_channel_arm` some minutes in, once the stream reaches filter settings
 * that send its computed branch into garbage. Seen on a Google TV Streamer (32-bit userspace, no
 * TrueHD decoder) wired straight to a TV that takes no TrueHD bitstream — so FFmpeg had to decode.
 *
 * Only that exact situation is touched: FFmpeg is the decoder actually running, the input is
 * TrueHD, and the process is 32-bit ARM. Hardware decode, HDMI passthrough and 64-bit software
 * decode keep TrueHD as before.
 */
internal object SoftwareTrueHdGuard {

    /** The bundled extension names its decoders "ffmpeg<version>-<codec>". */
    private const val FFMPEG_DECODER_PREFIX = "ffmpeg"

    val isArm32Process: Boolean by lazy {
        !android.os.Process.is64Bit() &&
            System.getProperty("os.arch").orEmpty().startsWith("arm", ignoreCase = true)
    }

    fun isAtRisk(decoderName: String?, inputFormat: Format?, arm32Process: Boolean = isArm32Process): Boolean =
        arm32Process &&
            decoderName?.startsWith(FFMPEG_DECODER_PREFIX, ignoreCase = true) == true &&
            inputFormat?.sampleMimeType == MimeTypes.AUDIO_TRUEHD

    /**
     * A playable Dolby Digital (Plus) track carrying the same language and role as [trueHd], or
     * null when the file has none — then TrueHD stays, exactly as before. Most channels wins, then
     * E-AC3 over AC3.
     */
    fun dolbyAlternative(trueHd: Format, tracks: Tracks): TrackSelectionOverride? {
        var best: TrackSelectionOverride? = null
        var bestRank = Int.MIN_VALUE
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (index in 0 until group.length) {
                val format = group.getTrackFormat(index)
                val codecRank = DOLBY_RANK[format.sampleMimeType] ?: continue
                if (!group.isTrackSupported(index) || format.cryptoType != C.CRYPTO_TYPE_NONE ||
                    format.roleFlags != trueHd.roleFlags || !sameLanguage(format.language, trueHd.language)
                ) continue
                val rank = format.channelCount.coerceAtLeast(0) * 10 + codecRank
                if (rank > bestRank) {
                    bestRank = rank
                    best = TrackSelectionOverride(group.mediaTrackGroup, index)
                }
            }
        }
        return best
    }

    private val DOLBY_RANK = mapOf(
        MimeTypes.AUDIO_AC3 to 0,
        MimeTypes.AUDIO_E_AC3 to 1,
        MimeTypes.AUDIO_E_AC3_JOC to 2,
    )

    /** Untagged ("und"/blank) only matches untagged, so an unlabeled file still gets its alternative. */
    private fun sameLanguage(first: String?, second: String?): Boolean =
        normalized(first) == normalized(second)

    private fun normalized(language: String?): String? =
        language?.trim()?.lowercase()?.takeUnless { it.isEmpty() || it == C.LANGUAGE_UNDETERMINED }
}
