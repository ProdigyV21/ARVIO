package com.arflix.tv.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayReviewPromptTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun `asks only after the third good playback`() {
        assertThat(PlayReviewPrompt.isDue(plays = 2, askedAtMs = 0, playsAtAsk = 0, nowMs = 1_000)).isFalse()
        assertThat(PlayReviewPrompt.isDue(plays = 3, askedAtMs = 0, playsAtAsk = 0, nowMs = 1_000)).isTrue()
    }

    @Test fun `asks again only after a long gap and more playbacks`() {
        val askedAt = 10 * day
        assertThat(PlayReviewPrompt.isDue(plays = 30, askedAtMs = askedAt, playsAtAsk = 3, nowMs = askedAt + 30 * day)).isFalse()
        assertThat(PlayReviewPrompt.isDue(plays = 5, askedAtMs = askedAt, playsAtAsk = 3, nowMs = askedAt + 200 * day)).isFalse()
        assertThat(PlayReviewPrompt.isDue(plays = 13, askedAtMs = askedAt, playsAtAsk = 3, nowMs = askedAt + 200 * day)).isTrue()
    }
}
