package com.arflix.tv.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChannelPicturesTest {
    private val now = 1_800_000_000_000L

    @Test
    fun onlyTheNewestPictureOfAChannelIsKept() {
        val old = channelPictureName("a", now - 60_000)
        val new = channelPictureName("a", now - 1_000)
        val other = channelPictureName("b", now - 30_000)
        assertThat(channelPicturesToKeep(listOf(old, other, new), now)).containsExactly("a", new, "b", other)
    }

    @Test
    fun oldPicturesAndForeignFilesAreNotKept() {
        val expired = channelPictureName("a", now - MAX_CHANNEL_PICTURE_AGE_MS - 1)
        assertThat(channelPicturesToKeep(listOf(expired, "notes.txt", "a-.jpg", "-5.jpg"), now)).isEmpty()
    }

    @Test
    fun theOldestChannelsGoWhenThereAreTooMany() {
        val names = (0..MAX_CHANNEL_PICTURES).map { channelPictureName("channel$it", now - it) }
        val kept = channelPicturesToKeep(names, now)
        assertThat(kept).hasSize(MAX_CHANNEL_PICTURES)
        assertThat(kept).doesNotContainKey("channel$MAX_CHANNEL_PICTURES")
    }

    @Test
    fun aFileNameNeverShowsTheChannelId() {
        val key = channelPictureKey("list_1:http://host/user/secret/1")
        assertThat(key).matches("[0-9a-f]{32}")
        assertThat(channelPictureKey("list_1:other")).isNotEqualTo(key)
    }

    @Test
    fun aPictureKeepsTheShapeOfTheVideo() {
        assertThat(channelPictureSize(1920, 1080, 1f)).isEqualTo(640 to 360)
        // PAL widescreen is sent as 720x576 with wide pixels.
        assertThat(channelPictureSize(720, 576, 64f / 45f)).isEqualTo(640 to 360)
        assertThat(channelPictureSize(0, 0, 1f)).isNull()
    }

    @Test
    fun aBlackFrameIsEmpty() {
        assertThat(isEmptyPicture(FloatArray(PICTURE_GRID_WIDTH * PICTURE_GRID_HEIGHT) { 3f })).isTrue()
    }
}
