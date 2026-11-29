package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvRepository

/**
 * Moves a failing channel's source onto its backup URLs, each server at most once per
 * failure streak. A streak ends when something plays, so a backup that later drops can
 * move on (or back to the main URL) again, but a channel that plays nowhere stops after
 * one round instead of cycling forever.
 */
internal class LiveSourceFailover {
    private var channelId: String? = null
    private var switches = 0

    fun onPlaying() {
        switches = 0
    }

    suspend fun switchAfterFailure(repository: IptvRepository, channel: IptvChannel): Boolean {
        if (channel.id != channelId) {
            channelId = channel.id
            switches = 0
        }
        val servers = repository.sourceServerCount(channel)
        if (switches >= servers - 1) return false
        if (!repository.switchToNextSourceServer(channel)) return false
        switches++
        return true
    }
}
