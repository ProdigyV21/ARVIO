package com.arflix.tv.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Slows down guessing a PIN: after [FREE_TRIES] wrong ones every PIN pad waits, longer each time.
 * Wrong tries are counted per PIN, so opening an own profile in between does not start over. The
 * count and the wait are kept on the device, so restarting the app does not either.
 */
internal class PinAttempts(
    private val now: () -> Long,
    load: () -> Saved = { Saved() },
    private val save: (Saved) -> Unit = {}
) {
    class Saved(val wrong: Map<String, Int> = emptyMap(), val blockedUntil: Long = 0L)

    private val wrong: MutableMap<String, Int>
    private val _blockedUntil: MutableStateFlow<Long>

    init {
        val saved = load()
        wrong = saved.wrong.toMutableMap()
        // The clock can have been set back: a wait is never longer than the longest one.
        _blockedUntil = MutableStateFlow(saved.blockedUntil.coerceAtMost(now() + LONGEST_WAIT_MS))
    }

    /** Until when (same clock as [now]) no PIN is accepted. */
    val blockedUntil: StateFlow<Long> = _blockedUntil.asStateFlow()

    fun secondsLeft(): Int = ((_blockedUntil.value - now() + 999) / 1000).toInt().coerceAtLeast(0)

    /** True when [pin] is right. Never true while the pad waits. */
    @Synchronized
    fun check(pin: String, stored: String?): Boolean {
        if (stored.isNullOrEmpty() || secondsLeft() > 0) return false
        if (PinUtil.verifyPin(pin, stored)) {
            if (wrong.remove(stored) != null) keep()
            return true
        }
        val count = (wrong[stored] ?: 0) + 1
        wrong[stored] = count
        if (count % FREE_TRIES == 0) {
            val wait = (FIRST_WAIT_MS shl (count / FREE_TRIES - 1).coerceAtMost(4)).coerceAtMost(LONGEST_WAIT_MS)
            _blockedUntil.value = now() + wait
        }
        keep()
        return false
    }

    /** The fifth digit of a PIN whose first four were just counted as a try: not a second one. */
    fun checkLonger(pin: String, stored: String?): Boolean {
        if (stored.isNullOrEmpty() || !PinUtil.verifyPin(pin, stored)) return false
        clear(stored)
        return true
    }

    /** The PIN was replaced after signing in to the account. */
    @Synchronized
    fun clear(stored: String?) {
        wrong.remove(stored.orEmpty())
        _blockedUntil.value = 0L
        keep()
    }

    private fun keep() = save(Saved(wrong.toMap(), _blockedUntil.value))

    companion object {
        const val FREE_TRIES = 5
        const val FIRST_WAIT_MS = 30_000L
        const val LONGEST_WAIT_MS = 480_000L
        private const val FILE = "arvio_pin_attempts"
        private const val KEY_BLOCKED_UNTIL = "blocked_until"

        @Volatile private var shared: PinAttempts? = null

        fun of(context: Context): PinAttempts = shared ?: synchronized(this) {
            shared ?: context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).let { prefs ->
                PinAttempts(
                    now = System::currentTimeMillis,
                    load = {
                        Saved(
                            wrong = prefs.all.mapNotNull { (key, value) -> (value as? Int)?.let { key to it } }.toMap(),
                            blockedUntil = prefs.getLong(KEY_BLOCKED_UNTIL, 0L)
                        )
                    },
                    // At once: closing the app right after the fifth try must not undo the wait.
                    save = { state ->
                        prefs.edit().clear().putLong(KEY_BLOCKED_UNTIL, state.blockedUntil)
                            .apply { state.wrong.forEach { (key, value) -> putInt(key, value) } }.commit()
                    }
                )
            }.also { shared = it }
        }
    }
}
