package com.arflix.tv.util

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log

/**
 * Night audio: evens out loud and quiet parts so dialogue stays clear without explosions or
 * adverts jumping out. A compressor lifts everything under about -28 dBFS and squeezes what is
 * above it, then a limiter catches the remaining peaks.
 *
 * Uses the platform DynamicsProcessing effect (Android 9+). Older devices fall back to a plain
 * gain lift with [LoudnessEnhancer], which raises quiet speech but does not tame peaks.
 */
object NightAudio {
    private const val TAG = "NightAudio"

    // Configured for more channels than any stream carries; the effect uses the ones it has.
    private const val CHANNELS = 8

    /**
     * Attaches night audio to [audioSessionId], with [extraGainDb] added after the compressor
     * (the profile's volume boost). Returns the effect to release, or null when the device has
     * none for this session.
     */
    fun attach(audioSessionId: Int, extraGainDb: Int = 0): AudioEffect? {
        if (audioSessionId <= 0) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return dynamics(audioSessionId, extraGainDb.coerceIn(0, 15).toFloat())
            } catch (e: Throwable) {
                Log.w(TAG, "DynamicsProcessing unavailable: ${e.message}")
            }
        }
        return try {
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain((maxOf(extraGainDb, 0) * 100).coerceAtLeast(500))
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "LoudnessEnhancer unavailable: ${e.message}")
            null
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun dynamics(audioSessionId: Int, extraGainDb: Float): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            // The stock implementation only offers the frequency-resolution variant.
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            CHANNELS,
            /* preEqInUse = */ false, 0,
            /* mbcInUse = */ true, 1,
            /* postEqInUse = */ false, 0,
            /* limiterInUse = */ true,
        ).build()
        val band = DynamicsProcessing.MbcBand(
            /* enabled = */ true,
            /* cutoffFrequency = */ 20_000f,
            /* attackTime = */ 8f,
            /* releaseTime = */ 250f,
            /* ratio = */ 4f,
            /* threshold = */ -28f,
            /* kneeWidth = */ 8f,
            /* noiseGateThreshold = */ -90f,
            /* expanderRatio = */ 1f,
            /* preGain = */ 0f,
            /* postGain = */ 10f + extraGainDb,
        )
        val limiter = DynamicsProcessing.Limiter(
            /* inUse = */ true,
            /* enabled = */ true,
            /* linkGroup = */ 0,
            /* attackTime = */ 1f,
            /* releaseTime = */ 80f,
            /* ratio = */ 10f,
            /* threshold = */ -3f,
            /* postGain = */ 0f,
        )
        for (ch in 0 until CHANNELS) {
            config.setMbcBandByChannelIndex(ch, 0, band)
            config.setLimiterByChannelIndex(ch, limiter)
        }
        return DynamicsProcessing(0, audioSessionId, config).apply { enabled = true }
    }
}
