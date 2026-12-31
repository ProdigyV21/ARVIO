package com.arflix.tv.updater

import android.content.Context
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ApkDownloaderTest {
    private val apk = ByteArray(40 * DEFAULT_BUFFER_SIZE) { it.toByte() }
    private val destination = File.createTempFile("apk-downloader-test", ".apk").apply { deleteOnExit() }

    // Answers every request with [apk], without a network.
    private val downloader = ApkDownloader(
        mockk<Context>(),
        OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(apk.toResponseBody("application/vnd.android.package-archive".toMediaType())).build()
        }.build()
    )

    @Test fun downloadsTheWholeFile() = runBlocking {
        val result = downloader.download("https://example.invalid/app.apk", destination) { _, _ -> }
        assertArrayEquals(apk, result.getOrThrow().readBytes())
    }

    @Test fun aCancelStopsTheDownloadAndLeavesNoFile() = runBlocking {
        var lastProgress = 0L
        try {
            withContext(Dispatchers.IO) {
                downloader.download("https://example.invalid/app.apk", destination) { downloaded, _ ->
                    lastProgress = downloaded
                    cancel()
                }
            }
            fail("the cancelled download returned")
        } catch (_: CancellationException) {
        }
        // Before, the loop read on to the end and the caller was left showing "Downloading".
        assertTrue("stopped after $lastProgress of ${apk.size} bytes", lastProgress < apk.size)
        assertFalse(destination.exists())
    }
}
