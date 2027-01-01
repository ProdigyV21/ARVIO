package com.arflix.tv.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.util.Locale

/**
 * The six digits that pair a phone without a camera. They count only while they are on the TV's
 * screen, and a wrong try costs a second, so nobody on the network gets through a million of them.
 */
internal class RemotePairing(private val now: () -> Long = ::remoteNow, private val token: () -> String) {
    private val random = SecureRandom()
    private val _code = MutableStateFlow<String?>(null)
    /** Null while the pairing page is closed. */
    val code: StateFlow<String?> = _code.asStateFlow()
    private var refusedUntil = Long.MIN_VALUE

    fun open() {
        _code.value = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000))
    }

    fun close() {
        _code.value = null
    }

    @Synchronized
    fun tokenFor(entered: String): String? {
        val current = _code.value ?: return null
        if (now() < refusedUntil) return null
        if (entered == current) return token()
        refusedUntil = now() + 1_000
        return null
    }
}
