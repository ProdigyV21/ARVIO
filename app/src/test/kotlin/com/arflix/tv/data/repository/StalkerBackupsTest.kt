package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StalkerApi
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

class StalkerBackupsTest {
    private val portal = StalkerPortalEntry(
        "stalker1", "Portal", "http://main.example/c/", "00:1a:79:00:00:01",
        backupUrls = listOf("backup.example/c", "http://third.example:8080/c/ 00:1A:79:00:00:09"),
    )
    private val main = StalkerServer("http://main.example/c", "00:1A:79:00:00:01")
    private val backup = StalkerServer("http://backup.example/c", "00:1A:79:00:00:01")
    private val third = StalkerServer("http://third.example:8080/c", "00:1A:79:00:00:09")

    @Test
    fun `the main address comes first and a backup can bring its own MAC address`() {
        assertThat(StalkerBackups.servers(portal)).containsExactly(main, backup, third).inOrder()
    }

    @Test
    fun `a portal without backups, also one saved by an older version, has one server`() {
        val saved = Gson().fromJson(
            """{"id":"stalker1","name":"P","portalUrl":"http://main.example/c","macAddress":"00:1A:79:00:00:01"}""",
            StalkerPortalEntry::class.java,
        )
        assertThat(StalkerBackups.servers(saved)).containsExactly(main)
    }

    @Test
    fun `form lines are cleaned, and an empty field means no backups`() {
        assertThat(StalkerBackups.fromFormInput(" http://a.example/c \n\nhttp://a.example/c\nb.example   00:1A:79:00:00:02 "))
            .containsExactly("http://a.example/c", "b.example 00:1A:79:00:00:02").inOrder()
        assertThat(StalkerBackups.fromFormInput(" \n ")).isNull()
        assertThat(StalkerBackups.fromFormInput((1..9).joinToString("\n") { "http://$it.example" })).hasSize(5)
    }

    @Test
    fun `backups survive saving and loading a portal`() {
        val saved = StalkerPortalSupport.normalizeStalkerPortalEntry(portal, 0)!!
        val loaded = Gson().fromJson(Gson().toJson(saved), StalkerPortalEntry::class.java)
        assertThat(StalkerPortalSupport.normalizeStalkerPortalEntry(loaded, 0)!!.backupUrls).isEqualTo(portal.backupUrls)
    }

    @Test
    fun `the first server that lets the box in is used`() = runBlocking<Unit> {
        val asked = mutableListOf<StalkerServer>()
        fun open(server: StalkerServer, works: Boolean) = mockk<StalkerApi> { coEvery { handshake() } returns works }
        val opened = openFirstStalkerServer(StalkerBackups.servers(portal)) { server ->
            asked += server
            open(server, works = server == backup)
        }
        assertThat(opened?.first).isEqualTo(backup)
        assertThat(asked).containsExactly(main, backup).inOrder()
        assertThat(openFirstStalkerServer(listOf(main, third)) { open(it, works = false) }).isNull()
    }

    @Test
    fun `an address of the portal moves, one of another host stays`() {
        val servers = StalkerBackups.servers(portal)
        assertThat(StalkerBackups.moved("ffmpeg http://main.example/live.php?stream=7", servers, third))
            .isEqualTo("ffmpeg http://third.example:8080/live.php?stream=7")
        assertThat(StalkerBackups.moved("http://backup.example/live.php?stream=7", servers, main))
            .isEqualTo("http://main.example/live.php?stream=7")
        assertThat(StalkerBackups.moved("http://cdn.example/7.ts", servers, third)).isEqualTo("http://cdn.example/7.ts")
    }
}
