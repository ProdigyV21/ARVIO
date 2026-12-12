package com.arflix.tv.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class SpeedTestPhase { IDLE, PING, DOWNLOAD, UPLOAD, DONE, FAILED }

data class SpeedTestState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    /** The speed of the part running now, updated a few times a second. */
    val liveMbps: Double? = null,
    /** Cloudflare data centre that answered, e.g. "TLV" or "FRA". */
    val server: String? = null,
    val finishedAtMs: Long? = null,
) {
    val running: Boolean get() = phase == SpeedTestPhase.PING || phase == SpeedTestPhase.DOWNLOAD || phase == SpeedTestPhase.UPLOAD
}

/** How well a measured download speed carries video, from the largest files down. */
enum class SpeedVerdict { EXCELLENT, VERY_GOOD, GOOD, OK, SLOW, TOO_SLOW;

    companion object {
        fun of(downloadMbps: Double): SpeedVerdict = when {
            downloadMbps >= 100 -> EXCELLENT // 4K remuxes peak near 80-100 Mb/s
            downloadMbps >= 50 -> VERY_GOOD // 4K web releases, 1080p remuxes
            downloadMbps >= 25 -> GOOD // 4K web releases (15-25 Mb/s)
            downloadMbps >= 10 -> OK // 1080p web releases (5-10 Mb/s)
            downloadMbps >= 4 -> SLOW // 720p
            else -> TOO_SLOW
        }
    }
}

/**
 * A short internet speed test against Cloudflare's public speed test endpoints (the ones
 * speed.cloudflare.com uses): latency, then about 8 s of download over 4 connections and 6 s of
 * upload over 3. It caps the data it moves, so a gigabit line does not download gigabytes.
 *
 * The result survives leaving the screen; one test runs at a time.
 */
object InternetSpeedTest {
    private const val BASE = "https://speed.cloudflare.com"
    private const val DOWNLOAD_STREAMS = 4
    private const val UPLOAD_STREAMS = 3
    private const val DOWNLOAD_MS = 8_000L
    private const val UPLOAD_MS = 6_000L
    /** The first part of each phase is TCP ramp-up; it is left out of the result. */
    private const val RAMP_UP_MS = 1_000L
    private const val DOWNLOAD_CAP_BYTES = 300L * 1024 * 1024
    private const val UPLOAD_CAP_BYTES = 60L * 1024 * 1024
    private const val DOWNLOAD_CHUNK_BYTES = 25_000_000
    private const val UPLOAD_CHUNK_BYTES = 8L * 1024 * 1024
    private const val PING_SAMPLES = 6

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(SpeedTestState())
    val state: StateFlow<SpeedTestState> = _state.asStateFlow()
    @Volatile private var job: Job? = null

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /** Starts a test, or does nothing while one is running. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = SpeedTestState(phase = SpeedTestPhase.PING)
            try {
                measurePing()
                _state.update { it.copy(phase = SpeedTestPhase.DOWNLOAD, liveMbps = null) }
                val down = measureThroughput(download = true)
                _state.update { it.copy(downloadMbps = down, phase = SpeedTestPhase.UPLOAD, liveMbps = null) }
                // Upload is the least important number: a failure there keeps the rest.
                val up = runCatching { measureThroughput(download = false) }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrNull()
                _state.update {
                    it.copy(uploadMbps = up, phase = SpeedTestPhase.DONE, liveMbps = null, finishedAtMs = System.currentTimeMillis())
                }
            } catch (cancelled: CancellationException) {
                _state.value = SpeedTestState()
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(phase = SpeedTestPhase.FAILED, liveMbps = null, finishedAtMs = System.currentTimeMillis()) }
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun measurePing() {
        val samples = mutableListOf<Double>()
        // The first request opens the connection (DNS, TCP, TLS); only the ones after it count.
        repeat(PING_SAMPLES + 1) { attempt ->
            currentCoroutineContext().ensureActive()
            val request = Request.Builder().url("$BASE/__down?bytes=0").header("Cache-Control", "no-store").build()
            val started = System.nanoTime()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body?.bytes()
                if (attempt == 0) {
                    val colo = response.header("cf-ray")?.substringAfterLast('-', "")?.takeIf { it.length in 3..4 }
                    _state.update { it.copy(server = colo) }
                }
            }
            if (attempt > 0) samples += (System.nanoTime() - started) / 1_000_000.0
        }
        val sorted = samples.sorted()
        val median = sorted[sorted.size / 2]
        val jitter = samples.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average()
        _state.update { it.copy(pingMs = median.toInt(), jitterMs = jitter.toInt()) }
    }

    /** Runs parallel transfers for a fixed time and returns the speed in Mb/s after ramp-up. */
    private suspend fun measureThroughput(download: Boolean): Double = coroutineScope {
        val total = AtomicLong(0)
        val durationMs = if (download) DOWNLOAD_MS else UPLOAD_MS
        val cap = if (download) DOWNLOAD_CAP_BYTES else UPLOAD_CAP_BYTES
        val started = System.nanoTime()
        val deadline = started + durationMs * 1_000_000
        fun keepGoing() = System.nanoTime() < deadline && total.get() < cap

        val workers = (0 until if (download) DOWNLOAD_STREAMS else UPLOAD_STREAMS).map {
            async(Dispatchers.IO) {
                // One dropped connection ends only that stream; the run fails if nothing moved at all.
                try {
                    while (isActive && keepGoing()) {
                        if (download) downloadOnce(total, ::keepGoing) else uploadOnce(total, ::keepGoing)
                    }
                } catch (_: IOException) {
                }
            }
        }
        // Sample the byte count to show a live speed and to drop the ramp-up from the result.
        var rampBytes = -1L
        var rampNanos = 0L
        var lastBytes = 0L
        var lastNanos = started
        val sampler = launch {
            while (isActive) {
                delay(250)
                val now = System.nanoTime()
                val bytes = total.get()
                if (rampBytes < 0 && now - started >= RAMP_UP_MS * 1_000_000) {
                    rampBytes = bytes
                    rampNanos = now
                }
                if (now - lastNanos >= 750_000_000) {
                    val live = mbps(bytes - lastBytes, now - lastNanos)
                    _state.update { it.copy(liveMbps = live) }
                    lastBytes = bytes
                    lastNanos = now
                }
            }
        }
        try {
            workers.awaitAll()
        } finally {
            sampler.cancel()
        }
        val end = System.nanoTime()
        val bytes = total.get()
        if (bytes <= 0L) throw IOException("No data moved")
        // A very fast line can hit the cap before ramp-up ends; then the whole run is the sample.
        if (rampBytes in 0 until bytes && end - rampNanos > 300_000_000) mbps(bytes - rampBytes, end - rampNanos)
        else mbps(bytes, end - started)
    }

    private fun downloadOnce(total: AtomicLong, keepGoing: () -> Boolean) {
        val request = Request.Builder().url("$BASE/__down?bytes=$DOWNLOAD_CHUNK_BYTES").header("Cache-Control", "no-store").build()
        val call = client.newCall(request)
        call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val stream = response.body?.byteStream() ?: throw IOException("Empty body")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (!keepGoing()) {
                    call.cancel()
                    return
                }
                val read = stream.read(buffer)
                if (read < 0) return
                total.addAndGet(read.toLong())
            }
        }
    }

    private fun uploadOnce(total: AtomicLong, keepGoing: () -> Boolean) {
        val chunk = ByteArray(64 * 1024)
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = UPLOAD_CHUNK_BYTES
            override fun writeTo(sink: BufferedSink) {
                var written = 0L
                while (written < UPLOAD_CHUNK_BYTES) {
                    if (!keepGoing()) throw IOException("Upload time is up")
                    val size = minOf(chunk.size.toLong(), UPLOAD_CHUNK_BYTES - written).toInt()
                    sink.write(chunk, 0, size)
                    sink.flush()
                    written += size
                    total.addAndGet(size.toLong())
                }
            }
        }
        val request = Request.Builder().url("$BASE/__up").post(body).build()
        try {
            client.newCall(request).execute().close()
        } catch (e: IOException) {
            // Stopping a body halfway is how an upload ends when the time is up.
            if (keepGoing()) throw e
        }
    }

    private fun mbps(bytes: Long, nanos: Long): Double =
        if (nanos <= 0) 0.0 else bytes * 8.0 / (nanos / 1_000_000_000.0) / 1_000_000.0
}
