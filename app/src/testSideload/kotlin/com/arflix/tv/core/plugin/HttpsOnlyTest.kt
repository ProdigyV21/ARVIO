package com.arflix.tv.core.plugin

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class HttpsOnlyTest {
    private var answered = 0
    // Answers every request that gets this far, so nothing touches the network.
    private val client = OkHttpClient.Builder().httpsOnly().addInterceptor { chain ->
        answered++
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body("code".toResponseBody()).build()
    }.build()

    private fun fetch(url: String) = client.newCall(Request.Builder().url(url).build()).execute().use { it.body?.string() }

    @Test fun pluginCodeIsFetchedOverHttpsOnly() {
        assertEquals("code", fetch("https://example.org/plugin.cs3"))
        assertThrows(IOException::class.java) { fetch("http://example.org/plugin.cs3") }
        assertEquals("the http request was stopped before it was sent", 1, answered)
        assertFalse("https may not redirect down to http", client.followSslRedirects)
    }
}
