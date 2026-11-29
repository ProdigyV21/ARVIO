package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IptvSourceFailoverTest {
    private val main = "http://main.example:8080/get.php?username=u1&password=p1&type=m3u_plus&output=ts"
    private val backup = "http://backup.example:2095/get.php?username=u1&password=p1&type=m3u_plus&output=ts"
    private val otherLogin = "https://other.example/get.php?username=u2&password=p2&type=m3u_plus&output=ts"
    private val candidates = listOf(main, backup, otherLogin)

    @Test fun candidatesPutMainFirstAndDropBlanksAndRepeats() {
        assertEquals(listOf(main, backup), IptvSourceFailover.candidates(main, listOf(" ", backup, main, backup)))
        assertEquals(listOf(main), IptvSourceFailover.candidates(main, null))
        assertEquals(emptyList<String>(), IptvSourceFailover.candidates("", listOf(backup)))
    }

    @Test fun streamMovesToBackupServerKeepingPath() {
        assertEquals(
            "http://backup.example:2095/live/u1/p1/123.ts",
            IptvSourceFailover.rewrite("http://main.example:8080/live/u1/p1/123.ts", candidates, backup),
        )
    }

    @Test fun streamMovesBackFromBackupToMain() {
        assertEquals(
            "http://main.example:8080/live/u1/p1/123.ts",
            IptvSourceFailover.rewrite("http://backup.example:2095/live/u1/p1/123.ts", candidates, main),
        )
    }

    @Test fun backupWithOtherLoginSwapsPathAndQueryLogin() {
        assertEquals(
            "https://other.example/live/u2/p2/123.ts",
            IptvSourceFailover.rewrite("http://main.example:8080/live/u1/p1/123.ts", candidates, otherLogin),
        )
        assertEquals(
            "https://other.example/timeshift.php?username=u2&password=p2&stream=123",
            IptvSourceFailover.rewrite(
                "http://main.example:8080/timeshift.php?username=u1&password=p1&stream=123",
                candidates,
                otherLogin,
            ),
        )
    }

    @Test fun streamOnUnlistedHostIsNotMoved() {
        assertNull(IptvSourceFailover.rewrite("https://cdn.example/live/123.m3u8", candidates, backup))
    }

    @Test fun streamAlreadyOnTargetIsUnchanged() {
        val url = "http://backup.example:2095/live/u1/p1/123.ts"
        assertEquals(url, IptvSourceFailover.rewrite(url, candidates, backup))
    }

    @Test fun nextWrapsBackToMain() {
        assertEquals(backup, IptvSourceFailover.next(candidates, main))
        assertEquals(otherLogin, IptvSourceFailover.next(candidates, backup))
        assertEquals(main, IptvSourceFailover.next(candidates, otherLogin))
        assertNull(IptvSourceFailover.next(listOf(main), main))
    }

    @Test fun playlistOnBackupKeepsIdAndMovesGuideOnMainServer() {
        val playlist = IptvPlaylistEntry(
            id = "list_1",
            name = "Provider",
            m3uUrl = main,
            epgUrl = "http://main.example:8080/xmltv.php?username=u1&password=p1",
            epgUrls = listOf(
                "http://main.example:8080/xmltv.php?username=u1&password=p1",
                "https://epg.example/guide.xml.gz",
            ),
            backupUrls = listOf(backup),
        )
        val moved = IptvSourceFailover.playlistOn(playlist, backup)
        assertEquals("list_1", moved.id)
        assertEquals(backup, moved.m3uUrl)
        assertEquals("http://backup.example:2095/xmltv.php?username=u1&password=p1", moved.epgUrl)
        assertEquals("https://epg.example/guide.xml.gz", moved.epgUrls[1])
    }

    @Test fun xtreamFormBackupsGetTheFormLogin() {
        assertEquals(
            listOf("http://backup.example:2095 u1 p1", "https://full.example/list.m3u"),
            IptvSourceFailover.fromFormInput(
                "http://backup.example:2095\n\n https://full.example/list.m3u \n",
                "u1",
                "p1",
            ),
        )
        assertEquals(listOf("backup.example:2095"), IptvSourceFailover.fromFormInput("backup.example:2095", "", ""))
    }

    @Test fun savedXtreamBackupsShowAsBareServers() {
        assertEquals(
            "http://backup.example:2095\n$otherLogin",
            IptvSourceFailover.toFormInput(listOf(backup, otherLogin), "u1", "p1"),
        )
    }
}
