package com.arflix.tv.ui.screens.tv.live

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.arflix.tv.data.model.IptvProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Quiet time after the last press before the scrubbed position is played. */
internal const val CatchupScrubCommitDelayMs = 700L

/** Held keys repeat ~20 times a second; one step per this interval keeps the target readable. */
internal const val CatchupScrubRepeatIntervalMs = 120L

/** A press within this time of the previous one keeps the step growing. */
private const val CatchupScrubStreakGapMs = 1_200L

/**
 * Step for the [streak]-th press in a row: short taps stay precise, holding a key
 * (or tapping quickly) speeds up until one step is a fortieth of the programme,
 * so the middle of a two-hour show is a couple of seconds of holding away.
 */
internal fun catchupScrubStepMs(streak: Int, durationMs: Long): Long = when {
    streak <= 2 -> 10_000L
    streak <= 6 -> 30_000L
    streak <= 12 -> 60_000L
    else -> maxOf(120_000L, ((durationMs / 40L) / 60_000L) * 60_000L)
}

internal fun catchupScrubTarget(baseMs: Long, direction: Int, stepMs: Long, durationMs: Long): Long {
    val last = (durationMs - 1_000L).coerceAtLeast(0L)
    return (baseMs + direction.coerceIn(-1, 1) * stepMs).coerceIn(0L, last)
}

/**
 * Catch-up scrubbing for the remote. Every press only moves a preview position on the
 * seek bar; the stream is asked for that position once, after the presses stop. Before,
 * each 10-30 s press reopened the archive stream and waited for it to buffer again.
 */
@Stable
internal class CatchupScrubber(
    private val scope: CoroutineScope,
    private val commit: (Long) -> Unit,
) {
    /** The position being scrubbed to, or null when nothing is pending. */
    var targetMs by mutableStateOf<Long?>(null)
        private set

    private var job: Job? = null
    private var streak = 0
    private var lastStepAt = 0L

    /** Returns false when the press was swallowed by the repeat throttle (still handled). */
    fun nudge(direction: Int, currentMs: Long, durationMs: Long, repeat: Boolean = false): Boolean {
        if (durationMs <= 0L || direction == 0) return false
        val now = SystemClock.uptimeMillis()
        if (repeat && now - lastStepAt < CatchupScrubRepeatIntervalMs) return false
        streak = if (targetMs != null && now - lastStepAt <= CatchupScrubStreakGapMs) streak + 1 else 1
        lastStepAt = now
        val step = catchupScrubStepMs(streak, durationMs)
        targetMs = catchupScrubTarget(targetMs ?: currentMs, direction, step, durationMs)
        job?.cancel()
        job = scope.launch {
            delay(CatchupScrubCommitDelayMs)
            commitNow()
        }
        return true
    }

    /** [nudge] within the aired part of the playing catch-up [program]; false when none plays. */
    fun nudgeProgramme(program: IptvProgram?, direction: Int, currentMs: Long, repeat: Boolean = false): Boolean {
        if (program == null) return false
        return nudge(direction, currentMs, catchupAvailableDuration(program, System.currentTimeMillis()), repeat)
    }

    /** OK while scrubbing: play the previewed position straight away. */
    fun commitNow(): Boolean {
        val target = targetMs ?: return false
        job?.cancel()
        job = null
        targetMs = null
        streak = 0
        commit(target)
        return true
    }

    fun cancel() {
        job?.cancel()
        job = null
        targetMs = null
        streak = 0
    }
}

/** A scrubber that is dropped whenever the playing catch-up programme changes. */
@Composable
internal fun rememberCatchupScrubber(programmeKey: Any?, commit: (Long) -> Unit): CatchupScrubber {
    val scope = rememberCoroutineScope()
    val latestCommit by rememberUpdatedState(commit)
    val scrubber = remember(scope) { CatchupScrubber(scope) { latestCommit(it) } }
    LaunchedEffect(programmeKey) { scrubber.cancel() }
    return scrubber
}

/**
 * Remote keys that scrub a playing catch-up programme: -1 back, 1 forward, 0 for OK (plays a
 * pending preview). Left, Right and OK only while the controls are put away; with the
 * controls up they move between buttons and the seek bar scrubs by itself.
 */
internal fun catchupScrubKey(keyCode: Int, controlsEngaged: Boolean): Int? = when (keyCode) {
    android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> -1
    android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (controlsEngaged) null else -1
    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (controlsEngaged) null else 1
    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> if (controlsEngaged) null else 0
    else -> null
}
