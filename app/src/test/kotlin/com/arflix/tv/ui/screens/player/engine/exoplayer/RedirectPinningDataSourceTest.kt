package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class RedirectPinningDataSourceTest {
    private lateinit var server: MockWebServer
    private val requests = CopyOnWriteArrayList<String>()
    private val pins = RedirectPins()

    /** The file the add-on link currently redirects to, and what each file path answers. */
    @Volatile private var target = "/file1.mkv"
    private val files = HashMap<String, () -> MockResponse>()

    @Before fun start() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requests += path
                return if (path == "/resolve") {
                    MockResponse().setResponseCode(302).setHeader("Location", target)
                } else {
                    files[path]?.invoke() ?: MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        files["/file1.mkv"] = { media("one") }
        files["/file2.mkv"] = { media("two") }
    }

    @After fun stop() = server.shutdown()

    private fun media(body: String, type: String = "video/x-matroska") =
        MockResponse().setHeader("Content-Type", type).setBody(body)

    private fun open(): String {
        val source = RedirectPinningDataSource.Factory(OkHttpDataSource.Factory(OkHttpClient()), pins).createDataSource()
        try {
            source.open(DataSpec(Uri.parse(server.url("/resolve").toString())))
            val buffer = ByteArray(64)
            val read = source.read(buffer, 0, buffer.size)
            return String(buffer, 0, read)
        } finally {
            source.close()
        }
    }

    @Test fun `the add-on link is resolved once for all opens of a file`() {
        repeat(4) { assertEquals("one", open()) }

        assertEquals(1, requests.count { it == "/resolve" })
        assertEquals(4, requests.count { it == "/file1.mkv" })
    }

    @Test fun `an expired file address falls back to the add-on link and is not remembered again`() {
        open()
        files["/file1.mkv"] = { MockResponse().setResponseCode(403) }
        target = "/file2.mkv"

        assertEquals("two", open())
        assertEquals("two", open())
        assertEquals(listOf("/resolve", "/file1.mkv", "/file1.mkv", "/resolve", "/file2.mkv", "/resolve", "/file2.mkv"), requests)
    }

    @Test fun `a web page instead of the file also falls back`() {
        open()
        files["/file1.mkv"] = { media("<html>", "text/html; charset=utf-8") }
        target = "/file2.mkv"

        assertEquals("two", open())
    }

    @Test fun `a position past the end is reported and the address is kept`() {
        open()
        files["/file1.mkv"] = { MockResponse().setResponseCode(416) }
        val error = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) {
            val source = RedirectPinningDataSource(OkHttpDataSource.Factory(OkHttpClient()).createDataSource(), pins)
            source.open(DataSpec.Builder().setUri(server.url("/resolve").toString()).setPosition(99L).build())
        }

        assertEquals(416, error.responseCode)
        assertEquals(1, requests.count { it == "/resolve" })
    }

    @Test fun `playlists and playbacks with credentials are not remembered`() {
        target = "/list.m3u8"
        files["/list.m3u8"] = { media("list", "application/vnd.apple.mpegurl") }
        repeat(2) { open() }
        assertEquals(2, requests.count { it == "/resolve" })

        requests.clear()
        target = "/file1.mkv"
        pins.startPlayback(enabled = false)
        repeat(2) { open() }
        assertEquals(2, requests.count { it == "/resolve" })
    }

    @Test fun `a new playback asks the add-on again`() {
        open()
        target = "/file2.mkv"
        pins.startPlayback(enabled = true)

        assertEquals("two", open())
    }
}
