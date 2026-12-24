package com.arflix.tv.ui.screens.player.subtitles.ai

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.arflix.tv.BuildConfig
import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.util.Constants
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.floor
import kotlin.math.roundToInt

/** Device-wide (and cloud-synced): translate with the allowance included in ARVIO Premium. */
val SUBTITLE_AI_PREMIUM_KEY = booleanPreferencesKey("subtitle_ai_premium")

/** Why ARVIO Premium could not write subtitles. [code] is the error message the player maps to text. */
enum class PremiumAiError(val code: String) {
    SIGNED_OUT("PREMIUM_SIGNED_OUT"),
    NO_PREMIUM("PREMIUM_REQUIRED"),
    MONTHLY_LIMIT("PREMIUM_MONTHLY_LIMIT"),
    /** Switched off, or out of its own quota, on the server. */
    UNAVAILABLE("PREMIUM_UNAVAILABLE"),
    /** Over the size the server takes in one request: the caller splits the batch. */
    TOO_LARGE("PREMIUM_TOO_LARGE"),
    /** Worth one more try in a moment. */
    TRANSIENT("PREMIUM_TRANSIENT"),
    OFFLINE("PREMIUM_OFFLINE");

    companion object {
        fun of(code: String?): PremiumAiError? = entries.firstOrNull { it.code == code }
    }
}

sealed interface PremiumAiReply {
    /** The model's own text, in the same format as a direct Gemini call returns. */
    data class Text(val text: String, val finishReason: String, val blockReason: String) : PremiumAiReply
    data class Failed(val error: PremiumAiError) : PremiumAiReply
}

sealed interface PremiumAiStatus {
    data class Ready(val used: Int, val limit: Int) : PremiumAiStatus
    data class NotReady(val error: PremiumAiError) : PremiumAiStatus
}

/**
 * Subtitle lines in an average hour of film or series, to show the allowance in hours. Measured
 * 24 Dec 2026 on the English subtitles of 58 popular films (710 different lines an hour) and 55
 * series (908).
 */
private const val LINES_PER_HOUR = 833.0

/**
 * How many times as fast an hour of Live TV uses the allowance as an hour of film. Measured
 * 24 Dec 2026 on a news channel: 504 lines in about 8 minutes, so some 3,900 an hour.
 */
const val PREMIUM_AI_LIVE_TV_FACTOR = 5

/** The monthly allowance as the viewer sees it. */
data class PremiumAiHours(val used: Double, val included: Int)

/** Tenths of an hour below ten hours, whole hours above, rounded down: never "all used" too early. */
fun premiumAiHours(status: PremiumAiStatus.Ready): PremiumAiHours {
    val included = (status.limit / LINES_PER_HOUR).roundToInt()
    val hours = status.used / LINES_PER_HOUR
    val used = when {
        // Too little left for a full request, so the server already refuses.
        status.limit - status.used < PremiumAiSubtitles.MAX_LINES -> included.toDouble()
        status.used <= 0 -> 0.0
        hours < 10 -> (floor(hours * 10) / 10).coerceAtLeast(0.1)
        else -> floor(hours)
    }
    return PremiumAiHours(used.coerceAtMost(included.toDouble()), included)
}

/** AI subtitles through ARVIO's own server; an interface so the translation code can be tested. */
interface PremiumAi {
    suspend fun translate(lines: List<String>, targetLanguage: String): PremiumAiReply

    /** A few seconds of Live TV speech: a base64 16 kHz mono WAV, and the lines shown before it. */
    suspend fun subtitleSpeech(wavBase64: String, context: List<String>, targetLanguage: String): PremiumAiReply
}

/**
 * AI subtitles included with ARVIO Premium: subtitle lines go to ARVIO's server, which checks the
 * account's Premium and has Gemini translate them, so no API key is needed on the device.
 *
 * The server recognises Premium by the same signed ticket ARVIO Web uses. It is fetched from the
 * account backend with the viewer's session, stays valid for days, and is kept until it runs out.
 * A "no" (no Premium, allowance used up) is remembered for a while: playback asks for translations
 * every few seconds and must not repeat a question whose answer cannot have changed.
 */
@Singleton
class PremiumAiSubtitles internal constructor(
    context: Context,
    baseClient: OkHttpClient,
    private val account: suspend () -> String?,
    private val accessToken: suspend () -> String?,
    private val ticketUrl: String,
    private val serverUrl: String,
    private val now: () -> Long = System::currentTimeMillis,
) : PremiumAi {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        authRepository: AuthRepository,
    ) : this(
        context = context,
        baseClient = okHttpClient,
        account = authRepository::getCurrentUserIdForSync,
        accessToken = authRepository::getAccessToken,
        ticketUrl = "${Constants.NETLIFY_BACKEND_URL}/stream-ticket",
        serverUrl = BuildConfig.PREMIUM_AI_URL.trimEnd('/'),
    )

    private val prefs = context.applicationContext.getSharedPreferences("premium_ai", Context.MODE_PRIVATE)
    private val client = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    /** A Live TV line is useless once its moment has passed. */
    private val liveClient = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()

    private val slowClient = client.newBuilder().readTimeout(100, TimeUnit.SECONDS).build()

    private data class Refusal(val account: String, val error: PremiumAiError, val untilMs: Long)

    @Volatile private var refusal: Refusal? = null
    private val ticketMutex = Mutex()

    private val _lastStatus = MutableStateFlow<PremiumAiStatus?>(null)
    /** The last answer of [status], so Settings has something to show while it asks again. */
    val lastStatus: StateFlow<PremiumAiStatus?> = _lastStatus.asStateFlow()

    override suspend fun translate(lines: List<String>, targetLanguage: String): PremiumAiReply {
        if (lines.size > MAX_LINES || lines.any { it.length > MAX_LINE_CHARS } || lines.sumOf { it.length } > MAX_TOTAL_CHARS) {
            return PremiumAiReply.Failed(PremiumAiError.TOO_LARGE)
        }
        val body = JSONObject().put("language", targetLanguage).put("lines", JSONArray(lines))
        return ask(client, "/ai/subtitles", body)
    }

    override suspend fun subtitleSpeech(wavBase64: String, context: List<String>, targetLanguage: String): PremiumAiReply {
        val body = JSONObject()
            .put("language", targetLanguage)
            .put("context", JSONArray(context.map { it.take(MAX_CONTEXT_CHARS) }))
            .put("audio", wavBase64)
        return ask(liveClient, "/ai/live", body)
    }

    /** What Settings shows. Always asks the server, so it is right after buying Premium. */
    suspend fun status(): PremiumAiStatus {
        refusal = null
        val status = when (val answer = send(client, "/ai/subtitles", null)) {
            is Answer.Failed -> PremiumAiStatus.NotReady(answer.error)
            is Answer.Ok -> if (answer.json.optBoolean("available", false)) {
                PremiumAiStatus.Ready(answer.json.optInt("used"), answer.json.optInt("limit"))
            } else {
                PremiumAiStatus.NotReady(PremiumAiError.UNAVAILABLE)
            }
        }
        _lastStatus.value = status
        return status
    }

    private suspend fun ask(client: OkHttpClient, path: String, body: JSONObject): PremiumAiReply {
        val user = account() ?: return PremiumAiReply.Failed(PremiumAiError.SIGNED_OUT)
        refusal?.let { known ->
            if (known.account == user && now() < known.untilMs) return PremiumAiReply.Failed(known.error)
        }
        return when (val answer = send(client, path, body)) {
            is Answer.Ok -> PremiumAiReply.Text(
                text = answer.json.optString("text"),
                finishReason = answer.json.optString("finishReason"),
                blockReason = answer.json.optString("blockReason"),
            )
            is Answer.Failed -> {
                REFUSAL_MS[answer.error]?.let { refusal = Refusal(user, answer.error, now() + it) }
                PremiumAiReply.Failed(answer.error)
            }
        }
    }

    /**
     * One request to another Premium feature on the same server ([body] null is a GET), with this
     * account's ticket. Writing a proposal can take the assistant a minute.
     */
    internal suspend fun request(path: String, body: JSONObject?): Answer = send(slowClient, path, body)

    /** The same for what the server offers without Premium. */
    internal suspend fun requestWithoutTicket(path: String, body: JSONObject): Answer = send(slowClient, path, body, withTicket = false)

    internal sealed interface Answer {
        data class Ok(val json: JSONObject) : Answer
        data class Failed(val error: PremiumAiError) : Answer
    }

    /** POSTs [body], or GETs when null. A ticket the server refuses is replaced once. */
    private suspend fun send(
        client: OkHttpClient,
        path: String,
        body: JSONObject?,
        withTicket: Boolean = true,
    ): Answer = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank()) return@withContext Answer.Failed(PremiumAiError.UNAVAILABLE)
        try {
            var refused: String? = null
            repeat(2) {
                val ticket = if (!withTicket) null else when (val result = ticket(refused)) {
                    is Ticket.Valid -> result.value
                    is Ticket.None -> return@withContext Answer.Failed(result.error)
                }
                val request = Request.Builder()
                    .url("$serverUrl$path")
                    .apply { if (ticket != null) header("Authorization", "Bearer $ticket") }
                    .apply { if (body != null) post(body.toString().toRequestBody(JSON_MEDIA_TYPE)) }
                    .build()
                client.newCall(request).execute().use { response ->
                    val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                    when {
                        response.isSuccessful && json != null -> return@withContext Answer.Ok(json)
                        response.code == 401 -> refused = ticket
                        else -> {
                            Log.w(TAG, "HTTP ${response.code} ${json?.optString("error").orEmpty()}")
                            return@withContext Answer.Failed(
                                when (response.code) {
                                    429 -> PremiumAiError.MONTHLY_LIMIT
                                    400, 413 -> PremiumAiError.TOO_LARGE
                                    404, 503 -> PremiumAiError.UNAVAILABLE
                                    else -> PremiumAiError.TRANSIENT
                                }
                            )
                        }
                    }
                }
            }
            Answer.Failed(PremiumAiError.NO_PREMIUM)
        } catch (error: CancellationException) {
            throw error
        } catch (error: java.net.UnknownHostException) {
            Answer.Failed(PremiumAiError.OFFLINE)
        } catch (error: java.net.ConnectException) {
            Answer.Failed(PremiumAiError.OFFLINE)
        } catch (error: IOException) {
            Log.w(TAG, "network: ${error.javaClass.simpleName}")
            Answer.Failed(PremiumAiError.TRANSIENT)
        }
    }

    private sealed interface Ticket {
        data class Valid(val value: String) : Ticket
        data class None(val error: PremiumAiError) : Ticket
    }

    /** The stored ticket of the signed-in account, or a new one; never [refused] again. */
    private suspend fun ticket(refused: String?): Ticket = ticketMutex.withLock {
        val user = account() ?: return@withLock Ticket.None(PremiumAiError.SIGNED_OUT)
        val stored = prefs.getString(KEY_TICKET, null)
        if (stored != null && stored != refused && prefs.getString(KEY_ACCOUNT, null) == user &&
            prefs.getLong(KEY_EXPIRES, 0L) - now() > EXPIRY_MARGIN_MS
        ) {
            return@withLock Ticket.Valid(stored)
        }
        val token = accessToken()?.takeIf { it.isNotBlank() } ?: return@withLock Ticket.None(PremiumAiError.SIGNED_OUT)
        val request = Request.Builder().url(ticketUrl).header("Authorization", "Bearer $token").build()
        client.newCall(request).execute().use { response ->
            val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
            when {
                response.isSuccessful && json != null && json.optString("ticket").isNotBlank() -> {
                    val value = json.getString("ticket")
                    val expires = runCatching { Instant.parse(json.optString("expiresAt")).toEpochMilli() }.getOrDefault(0L)
                    prefs.edit().putString(KEY_TICKET, value).putString(KEY_ACCOUNT, user).putLong(KEY_EXPIRES, expires).apply()
                    Ticket.Valid(value)
                }
                response.code == 401 -> Ticket.None(PremiumAiError.SIGNED_OUT)
                response.code == 403 || response.code == 400 -> Ticket.None(PremiumAiError.NO_PREMIUM)
                else -> Ticket.None(PremiumAiError.UNAVAILABLE)
            }
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun premiumAiSubtitles(): PremiumAiSubtitles
    }

    companion object {
        private const val TAG = "PremiumAiSubtitles"
        private const val KEY_TICKET = "ticket"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_EXPIRES = "expires_at"
        private const val EXPIRY_MARGIN_MS = 60_000L
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        // The server's limits (resolver-worker/src/aiSubtitles.ts).
        const val MAX_LINES = 40
        const val MAX_LINE_CHARS = 600
        const val MAX_TOTAL_CHARS = 8_000
        private const val MAX_CONTEXT_CHARS = 200

        /** How long a refusal stands before playback asks again. */
        private val REFUSAL_MS = mapOf(
            PremiumAiError.SIGNED_OUT to 60_000L,
            PremiumAiError.NO_PREMIUM to 10 * 60_000L,
            PremiumAiError.MONTHLY_LIMIT to 30 * 60_000L,
            PremiumAiError.UNAVAILABLE to 60_000L,
        )

        /** True when the next request gets the same answer without asking the server. */
        fun isRemembered(error: PremiumAiError?): Boolean = error in REFUSAL_MS

        /** For code outside Hilt (composables). */
        fun from(context: Context): PremiumAiSubtitles =
            EntryPointAccessors.fromApplication(context.applicationContext, Access::class.java).premiumAiSubtitles()
    }
}
