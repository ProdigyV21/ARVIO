package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.PlaylistGroupKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveChannelPicturesTest {
    private fun channel(group: String) = IptvChannel(id = "list_1:7", name = "Seven", streamUrl = "http://host/7", group = group)

    @Test fun lockedAndAdultChannelsKeepNoPicture() {
        assertTrue(keepsChannelPicture(channel("News"), emptySet()))
        assertFalse(keepsChannelPicture(channel("News"), setOf(PlaylistGroupKey.build("list_1", "News"))))
        assertFalse(keepsChannelPicture(channel("XXX"), emptySet()))
    }
}
