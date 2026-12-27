package com.arflix.tv.util

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Slows down guessing a PIN: after [FREE_TRIES] wrong ones every PIN pad waits, longer each time.
 * Wrong tries are counted per PIN, so opening an own profile in between does not start over. The
 * count is kept on the device, so restarting the app does not either.
 */
internal class PinAttempts(
    private val now: () -> Long,
    private val load: () -> Map<String, Int> = { emptyMap() },
    private val save: (Map<String, Int>) -> Unit = {}
) {
    private val wrong: MutableMap<String, Int> by lazy { load().toMutableMap() }
    private val _blockedUntil = MutableStateFlow(0L)

    /** Until when (same clock as [now]) no PIN is accepted. */
    val blockedUntil: StateFlow<Long> = _blockedUntil.asStateFlow()

    fun secondsLeft(): Int = ((_blockedUntil.value - now() + 999) / 1000).toInt().coerceAtLeast(0)

    /** True when [pin] is right. Never true while the pad waits. */
    @Synchronized
    fun check(pin: String, stored: String?): Boolean {
        if (stored.isNullOrEmpty() || secondsLeft() > 0) return false
        if (PinUtil.verifyPin(pin, stored)) {
            if (wrong.remove(stored) != null) save(wrong)
            return true
        }
        val count = (wrong[stored] ?: 0) + 1
        wrong[stored] = count
        save(wrong)
        if (count % FREE_TRIES == 0) {
            val wait = FIRST_WAIT_MS shl (count / FREE_TRIES - 1).coerceAtMost(4)
            _blockedUntil.value = now() + wait
        }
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
        if (wrong.remove(stored.orEmpty()) != null) save(wrong)
        _blockedUntil.value = 0L
    }

    companion object {
        const val FREE_TRIES = 5
        const val FIRST_WAIT_MS = 30_000L
        private const val FILE = "arvio_pin_attempts"

        @Volatile private var shared: PinAttempts? = null

        fun of(context: Context): PinAttempts = shared ?: synchronized(this) {
            shared ?: context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).let { prefs ->
                PinAttempts(
                    now = SystemClock::elapsedRealtime,
                    load = { prefs.all.mapNotNull { (key, value) -> (value as? Int)?.let { key to it } }.toMap() },
                    save = { counts -> prefs.edit().clear().apply { counts.forEach { (key, value) -> putInt(key, value) } }.apply() }
                )
            }.also { shared = it }
        }
    }
}
