package com.arflix.tv.data.download

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Offline viewing saves single direct video files only; playlists and P2P links are refused. */
class OfflineDownloadUrlTest {

    @Test fun directVideoFilesAreDownloadable() {
        assertThat(OfflineDownloadManager.isDownloadableUrl("https://cdn.example.test/v/Episode.1.mkv")).isTrue()
        assertThat(OfflineDownloadManager.isDownloadableUrl("http://cdn.example.test/movie.mp4?token=abc")).isTrue()
        // No extension at all is still a plain file link; the worker checks the Content-Type.
        assertThat(OfflineDownloadManager.isDownloadableUrl("https://cdn.example.test/dl/12345")).isTrue()
    }

    @Test fun streamingPlaylistsAreNotDownloadable() {
        assertThat(OfflineDownloadManager.isDownloadableUrl("https://cdn.example.test/live/index.m3u8")).isFalse()
        assertThat(OfflineDownloadManager.isDownloadableUrl("https://cdn.example.test/hls/master.M3U8?sig=1")).isFalse()
        assertThat(OfflineDownloadManager.isDownloadableUrl("https://cdn.example.test/dash/stream.mpd")).isFalse()
    }

    @Test fun nonHttpSourcesAreNotDownloadable() {
        assertThat(OfflineDownloadManager.isDownloadableUrl("magnet:?xt=urn:btih:0000000000000000000000000000000000000000")).isFalse()
        assertThat(OfflineDownloadManager.isDownloadableUrl("")).isFalse()
        assertThat(OfflineDownloadManager.isDownloadableUrl(null)).isFalse()
    }
}
