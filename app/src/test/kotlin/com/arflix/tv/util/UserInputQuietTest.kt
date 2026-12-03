package com.arflix.tv.util

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.atomic.AtomicLong
import org.junit.Test

class UserInputQuietTest {
    @Test fun `quiet window counts down from the last input`() {
        UserInputQuiet.markInput()
        val now = System.nanoTime()
        assertThat(UserInputQuiet.quietRemainingMs(now)).isAtMost(UserInputQuiet.QUIET_MS)
        assertThat(UserInputQuiet.quietRemainingMs(now + (UserInputQuiet.QUIET_MS + 1) * 1_000_000L)).isEqualTo(0L)
    }

    @Test fun `threads that did not opt in never pause`() {
        UserInputQuiet.markInput()
        val started = System.nanoTime()
        UserInputQuiet.pauseWhileUserActive()
        assertThat((System.nanoTime() - started) / 1_000_000L).isLessThan(100L)
    }

    @Test fun `opted-in threads wait until input settles`() {
        val waitedMs = AtomicLong(-1)
        UserInputQuiet.markInput()
        val worker = Thread {
            UserInputQuiet.runYieldingToInput {
                val started = System.nanoTime()
                UserInputQuiet.pauseWhileUserActive()
                waitedMs.set((System.nanoTime() - started) / 1_000_000L)
            }
        }
        worker.start()
        worker.join(5_000)
        assertThat(waitedMs.get()).isAtLeast(UserInputQuiet.QUIET_MS / 2)
        assertThat(UserInputQuiet.quietRemainingMs()).isEqualTo(0L)
    }
}
