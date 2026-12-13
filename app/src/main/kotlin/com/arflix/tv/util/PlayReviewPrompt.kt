package com.arflix.tv.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * When the Play build asks for a review: after the third playback that really played
 * ([MIN_PLAY_MS] of playing time), once the user is back on Home or a details page.
 * Play's own quota decides whether the card shows. Asked again only after [ASK_AGAIN_AFTER_MS]
 * and [ASK_AGAIN_AFTER_PLAYS] more good playbacks.
 */
object PlayReviewPrompt {
    const val PLAYS_BEFORE_PROMPT = 3
    const val MIN_PLAY_MS = 120_000L
    private const val ASK_AGAIN_AFTER_MS = 120L * 24 * 60 * 60 * 1000
    private const val ASK_AGAIN_AFTER_PLAYS = 10

    private const val PREFS = "arvio_play_review"
    private const val KEY_PLAYS = "successful_plays"
    private const val KEY_ASKED_AT = "asked_at_ms"
    private const val KEY_PLAYS_AT_ASK = "plays_at_ask"

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One attempt per app process: a failed request (no Play Store, offline) waits for the next launch.
    @Volatile private var attemptedThisProcess = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun recordSuccessfulPlayback(context: Context) {
        if (!InAppReview.AVAILABLE) return
        val app = context.applicationContext
        io.launch {
            val prefs = prefs(app)
            prefs.edit().putInt(KEY_PLAYS, prefs.getInt(KEY_PLAYS, 0) + 1).apply()
        }
    }

    /** True at most once per process, when the next Home/details visit should ask. */
    suspend fun claimDue(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!InAppReview.AVAILABLE || attemptedThisProcess) return false
        val due = withContext(Dispatchers.IO) {
            val prefs = prefs(context)
            isDue(
                plays = prefs.getInt(KEY_PLAYS, 0),
                askedAtMs = prefs.getLong(KEY_ASKED_AT, 0L),
                playsAtAsk = prefs.getInt(KEY_PLAYS_AT_ASK, 0),
                nowMs = nowMs,
            )
        }
        if (due) attemptedThisProcess = true
        return due
    }

    fun markAsked(context: Context) {
        val app = context.applicationContext
        io.launch {
            val prefs = prefs(app)
            prefs.edit()
                .putLong(KEY_ASKED_AT, System.currentTimeMillis())
                .putInt(KEY_PLAYS_AT_ASK, prefs.getInt(KEY_PLAYS, 0))
                .apply()
        }
    }

    internal fun isDue(plays: Int, askedAtMs: Long, playsAtAsk: Int, nowMs: Long): Boolean {
        if (plays < PLAYS_BEFORE_PROMPT) return false
        if (askedAtMs <= 0L) return true
        return nowMs - askedAtMs >= ASK_AGAIN_AFTER_MS && plays - playsAtAsk >= ASK_AGAIN_AFTER_PLAYS
    }
}

/**
 * Credits one good playback to [PlayReviewPrompt] once [player] has been playing for
 * [thresholdMs] in total. Opening a stream that fails or is left after a few seconds never counts.
 */
class PlaybackReviewCredit private constructor(
    private val player: Player,
    private val appContext: Context,
    private val thresholdMs: Long,
) : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private var playingSinceMs = -1L
    private var playedMs = 0L
    private var credited = false
    private val check = Runnable { checkCredit() }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (credited) return
        val now = SystemClock.elapsedRealtime()
        handler.removeCallbacks(check)
        if (isPlaying) {
            if (playingSinceMs < 0L) playingSinceMs = now
            handler.postDelayed(check, (thresholdMs - playedMs).coerceAtLeast(0L))
        } else if (playingSinceMs >= 0L) {
            playedMs += now - playingSinceMs
            playingSinceMs = -1L
        }
    }

    private fun checkCredit() {
        if (credited) return
        // A released or stopped player never reports isPlaying = false, so ask it directly.
        if (!player.isPlaying || player.playbackState == Player.STATE_IDLE) {
            if (playingSinceMs >= 0L) playedMs += SystemClock.elapsedRealtime() - playingSinceMs
            playingSinceMs = -1L
            return
        }
        val total = playedMs + (SystemClock.elapsedRealtime() - playingSinceMs)
        if (total < thresholdMs) {
            handler.postDelayed(check, thresholdMs - total)
            return
        }
        credited = true
        player.removeListener(this)
        PlayReviewPrompt.recordSuccessfulPlayback(appContext)
    }

    companion object {
        fun attach(player: Player, context: Context, thresholdMs: Long = PlayReviewPrompt.MIN_PLAY_MS) {
            if (!InAppReview.AVAILABLE) return
            player.addListener(PlaybackReviewCredit(player, context.applicationContext, thresholdMs))
        }
    }
}
