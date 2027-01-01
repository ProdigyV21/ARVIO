package com.arflix.tv.ui.screens.player.dubbing

import android.util.Base64
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit

/** What the lines are written for. */
internal class DubFilm(
    val title: String,
    val overview: String,
    /** English name of the language to speak. */
    val language: String,
    /** The live TV channel it is on, or null for a film. */
    val channel: String? = null,
    /** The subtitles there are for a part of the film, with their times counted from its start. */
    val subtitles: (fromMs: Long, toMs: Long) -> List<String>,
)

/**
 * The dub made by Google's models with the user's own key.
 *
 * One model listens to the scene and writes who says what and when. Each line is then read out by a
 * live model, on a connection of its own: it speaks sooner than Google's text-to-speech, which also
 * takes no more than a hundred requests a day, while a film has a thousand lines.
 *
 * [playing] is asked for every scene: a live channel goes from one programme to the next.
 */
internal class GeminiDubStudio(
    private val apiKey: String,
    private val language: String,
    private val playing: () -> DubFilm,
) : DubStudio {
    override fun write(scene: DubScene, writer: DubStudio.Writer): Closeable {
        val film = playing()
        val subtitles = film.subtitles(scene.soundFromUs / 1_000, scene.untilUs / 1_000)
        val lines = DubLineReader(scene)
        return ask(apiKey, WRITER, writerRequest(scene, film, subtitles), object : Answer {
            override fun onText(text: String) = lines.read(text).forEach(writer::onLine)

            override fun onEnd() = writer.onWritten()

            override fun onLost(failure: DubFailure, retryMs: Long) = writer.onLost(failure, retryMs)
        })
    }

    /** What a model writes. It comes from another thread, a piece at a time. */
    internal interface Answer {
        fun onText(text: String)

        fun onEnd()

        /** There is no more, though something may have come. [retryMs]: when to ask again, 0 if not told. */
        fun onLost(failure: DubFailure, retryMs: Long)
    }

    override fun speak(line: DubLine, actor: String, onSpoken: (ShortArray) -> Unit, onLost: (DubFailure) -> Unit): Closeable {
        val request = Request.Builder().url(LIVE).header("x-goog-api-key", apiKey).build()
        val reading = Reading(line, actor, onSpoken, onLost)
        val socket = client.newWebSocket(request, reading)
        return Closeable {
            reading.over = true
            socket.cancel()
        }
    }

    private inner class Reading(
        private val line: DubLine,
        private val actor: String,
        private val onSpoken: (ShortArray) -> Unit,
        private val onLost: (DubFailure) -> Unit,
    ) : WebSocketListener() {
        @Volatile var over = false
        private val sound = ByteArrayOutputStream()

        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(actorSetup(actor, language))
        }

        override fun onMessage(webSocket: WebSocket, text: String) = receive(webSocket, text)

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = receive(webSocket, bytes.utf8())

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL, null)
            lost(failureOf(code, reason), "closed $code $reason")
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
            lost(failureOf(response?.code ?: 0, ""), "failed ${response?.code ?: ""} $t")

        private fun receive(socket: WebSocket, text: String) {
            if (over) return
            val message = runCatching { JSONObject(text) }.getOrNull() ?: return
            if (message.has("setupComplete")) socket.send(actorLine(line))
            val content = message.optJSONObject("serverContent") ?: return
            val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
            for (index in 0 until (parts?.length() ?: 0)) {
                val data = parts?.optJSONObject(index)?.optJSONObject("inlineData")?.optString("data").orEmpty()
                if (data.isNotEmpty()) sound.write(Base64.decode(data, Base64.DEFAULT))
            }
            // The turn itself only ends once the line could have been listened to.
            if (!content.optBoolean("generationComplete") && !content.optBoolean("turnComplete")) return
            over = true
            socket.close(NORMAL, null)
            val samples = ShortArray(sound.size() / 2)
            ByteBuffer.wrap(sound.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            onSpoken(samples)
        }

        private fun lost(failure: DubFailure, detail: String) {
            if (over) return
            over = true
            DubLog.w("a line was not spoken ($failure): $detail")
            onLost(failure)
        }
    }

    companion object {
        /** Google has no children's voices; these are the grown-up ones that pass for a child. */
        internal val ACTORS = mapOf(
            DubVoice.MAN to listOf("Orus", "Charon", "Iapetus", "Fenrir", "Algieba", "Enceladus", "Umbriel", "Schedar"),
            DubVoice.WOMAN to listOf("Kore", "Aoede", "Despina", "Erinome", "Sulafat", "Callirrhoe", "Autonoe", "Vindemiatrix"),
            DubVoice.BOY to listOf("Puck", "Zephyr"),
            DubVoice.GIRL to listOf("Leda", "Achernar"),
        )

        private const val WRITER = "gemini-3.8-flash"
        private const val ACTOR = "gemini-3.8-live"
        private const val HOST = "https://generativelanguage.googleapis.com"
        private const val LIVE = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        private const val NORMAL = 1000
        private const val COMPLETE = "STOP"
        private val JSON = "application/json".toMediaType()
        private const val MAX_OVERVIEW = 500

        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        /** Has [model] answer [body]. Nothing more is heard of it once the result is closed. */
        internal fun ask(apiKey: String, model: String, body: String, answer: Answer): Closeable {
            val request = Request.Builder()
                .url("$HOST/v1beta/models/$model:streamGenerateContent?alt=sse")
                .header("x-goog-api-key", apiKey)
                .post(body.toRequestBody(JSON))
                .build()
            val call = client.newCall(request)
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = lost(DubFailure.CONNECTION, 0L, "$e")

                override fun onResponse(call: Call, response: Response) = response.use {
                    if (!it.isSuccessful) {
                        val text = runCatching { it.body?.string() }.getOrNull().orEmpty()
                        lost(failureOf(it.code, text), retryMs(text), "${it.code} ${text.take(300)}")
                        return
                    }
                    var end = ""
                    try {
                        val source = checkNotNull(it.body).source()
                        while (true) {
                            val event = source.readUtf8Line() ?: break
                            if (!event.startsWith("data:")) continue
                            answer.onText(textOf(event.substring(5)))
                            endOf(event.substring(5))?.let { reason -> end = reason }
                        }
                    } catch (e: Exception) {
                        lost(DubFailure.CONNECTION, 0L, "$e")
                        return
                    }
                    when (end) {
                        COMPLETE -> answer.onEnd()
                        "" -> lost(DubFailure.CONNECTION, 0L, "it broke off")
                        else -> lost(DubFailure.REFUSED, 0L, end)
                    }
                }

                private fun lost(failure: DubFailure, retryMs: Long, detail: String) {
                    if (call.isCanceled()) return
                    DubLog.w("$model did not answer ($failure): $detail")
                    answer.onLost(failure, retryMs)
                }
            })
            return Closeable { call.cancel() }
        }

        internal fun writerRequest(scene: DubScene, film: DubFilm, subtitles: List<String>): String {
            // The words come last: by then the model has made up its mind about everything they depend on.
            val fields = listOfNotNull("start", "end", "who", "voice", "to".takeIf { hidesListener(film.language) }, "how", "text")
            return listRequest(scene, instructions(scene, film, subtitles), fields)
        }

        /** Asks for a list, each entry with these [fields] in this order, about the sound of [scene]. */
        internal fun listRequest(scene: DubScene, instructions: String, fields: List<String>): String {
            val parts = JSONArray()
                .put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", "audio/wav").put("data", Base64.encodeToString(wav(scene.sound), Base64.NO_WRAP)),
                    ),
                )
                .put(JSONObject().put("text", instructions))
            val properties = JSONObject()
            for (field in fields) {
                properties.put(
                    field,
                    when (field) {
                        "start", "end" -> JSONObject().put("type", "NUMBER")
                        "number" -> JSONObject().put("type", "INTEGER")
                        "voice" -> JSONObject().put("type", "STRING").put("enum", JSONArray(DubVoice.entries.map { it.word }))
                        "to" -> JSONObject().put("type", "STRING").put("enum", JSONArray(DubListener.entries.map { it.word } + "other"))
                        else -> JSONObject().put("type", "STRING")
                    },
                )
            }
            val line = JSONObject()
                .put("type", "OBJECT")
                .put("properties", properties)
                .put("required", JSONArray(fields))
                .put("propertyOrdering", JSONArray(fields))
            val safety = JSONArray()
            for (category in listOf("HARASSMENT", "HATE_SPEECH", "SEXUALLY_EXPLICIT", "DANGEROUS_CONTENT")) {
                safety.put(JSONObject().put("category", "HARM_CATEGORY_$category").put("threshold", "BLOCK_NONE"))
            }
            return JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("safetySettings", safety)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
                        .put("responseMimeType", "application/json")
                        .put("responseSchema", JSONObject().put("type", "ARRAY").put("items", line)),
                )
                .toString()
        }

        internal fun instructions(scene: DubScene, film: DubFilm, subtitles: List<String>): String = buildString {
            val language = film.language
            append("You write the $language script for dubbing ")
            appendFilm(scene, film)
            append(
                """
                Give one line for every time somebody speaks, in the order they start:
                start, end: seconds from the beginning of this sound with one decimal, like 7.4, exactly where the first and the last word are heard.
                """.trimIndent(),
            )
            append('\n')
            appendSpeaker(language)
            append(
                """
                text: what a dubbing studio would record: natural spoken $language that says everything the original says, with the right gender for the speaker and for the person addressed. It has to take the same time to say${pace(language)}.
                A new speaker is always a new line, however short. Split what one person says at a pause when it is longer than 6 seconds.
                Leave out singing and sounds without words. Do not invent anything. If nobody speaks, the list is empty.
                """.trimIndent(),
            )
            append('\n')
            appendBefore(scene)
            if (subtitles.isNotEmpty()) {
                append("The subtitles of this part, for names and meaning. Their timing and split can differ, so trust your ears for who speaks and when. Where they are in $language, use their words if they fit:\n")
                subtitles.forEach { append(it).append('\n') }
            }
        }

        /** Ends the sentence with what is dubbed, and says what it is about. */
        internal fun StringBuilder.appendFilm(scene: DubScene, film: DubFilm) {
            val title = if (film.title.isBlank()) null else "\"${film.title}\""
            append(
                when {
                    film.channel == null -> title ?: "a film"
                    title == null -> "the live TV channel \"${film.channel}\""
                    else -> "$title, live on the TV channel \"${film.channel}\""
                },
            )
            append(". The sound is ${seconds(scene.untilUs - scene.soundFromUs)} seconds of it.\n")
            if (film.overview.isNotBlank()) append("What it is about: ${film.overview.trim().take(MAX_OVERVIEW)}\n")
        }

        /** Who says a line, and how. */
        internal fun StringBuilder.appendSpeaker(language: String) {
            append(
                """
                who: a short name that stays the same for the same person.
                voice: man, woman, boy or girl, by the sound of the voice. Boy and girl are for children only.
                """.trimIndent(),
            )
            append('\n')
            if (hidesListener(language)) append("to: who it is said to: man (or boy), woman (or girl), or other for several people, for nobody and when it cannot be told.\n")
            append("how: how it is said, in two or three English words.\n")
        }

        /** Who was heard before [scene], and what they said in the part of its sound that is known already. */
        internal fun StringBuilder.appendBefore(scene: DubScene) {
            if (scene.cast.isNotEmpty()) {
                append("Heard before in this film: ")
                append(scene.cast.joinToString { "${it.name} (${it.voice.word})" })
                append(". Use exactly these names when it is the same person.\n")
            }
            if (scene.fromUs > scene.soundFromUs) {
                append("The first ${seconds(scene.fromUs - scene.soundFromUs)} seconds are already written; they are only there so that you recognise the voices. Start with what is said after them.\n")
                for (line in scene.before) append("${seconds(line.startUs - scene.soundFromUs)} ${line.speaker}: ${line.text}\n")
            }
        }

        /** Whether the writing leaves open if a word is said to a man or to a woman, so that the voice has to be told. */
        internal fun hidesListener(language: String): Boolean = language == "Hebrew"

        /** The voices take their time, and Hebrew and Arabic are written without most of their vowels. */
        internal fun pace(language: String): String = when (language) {
            "Hebrew", "Arabic" -> ": about 13 letters for every second between start and end"
            "Chinese", "Japanese", "Korean" -> ""
            else -> ": about 15 letters for every second between start and end"
        }

        internal fun actorSetup(actor: String, language: String): String {
            val instruction = "You are a voice actor in a dubbing studio. The message is one line of a film script in $language: " +
                "first how it is played, in square brackets, then the words. Say exactly those words, once, in $language, " +
                "played that way, at the pace of a lively conversation. Never answer the line, never add, leave out or " +
                "change a word, never say what is in the brackets." +
                if (!hidesListener(language)) "" else " The brackets may also say who is spoken to: a word that is spelled " +
                    "the same for a man and for a woman is then said the way it is said to that person."
            val voice = JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", actor))
            return JSONObject().put(
                "setup",
                JSONObject()
                    .put("model", "models/$ACTOR")
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("responseModalities", JSONArray().put("AUDIO"))
                            .put("temperature", 0.4)
                            .put("speechConfig", JSONObject().put("voiceConfig", voice)),
                    ),
            ).toString()
        }

        internal fun actorLine(line: DubLine): String {
            val child = when (line.voice) {
                DubVoice.BOY -> "a young boy, "
                DubVoice.GIRL -> "a young girl, "
                else -> ""
            }
            val how = line.delivery.replace(Regex("[\\[\\]\\n]"), " ").trim()
            val listener = line.listener?.let { ", spoken to a ${it.word}" }.orEmpty()
            val text = line.listener?.let { HebrewYou.said(line.text, it) } ?: line.text
            val part = JSONObject().put("text", "[$child$how$listener] $text")
            val turn = JSONObject().put("role", "user").put("parts", JSONArray().put(part))
            return JSONObject().put(
                "clientContent",
                JSONObject().put("turns", JSONArray().put(turn)).put("turnComplete", true),
            ).toString()
        }

        internal fun textOf(event: String): String {
            val parts = runCatching { JSONObject(event) }.getOrNull()
                ?.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            return (0 until parts.length()).mapNotNull(parts::optJSONObject)
                .filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }
        }

        /** Why the answer ends with this part of it, or null when it goes on. */
        internal fun endOf(event: String): String? {
            val answer = runCatching { JSONObject(event) }.getOrNull() ?: return null
            val blocked = answer.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            return blocked.ifEmpty { answer.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason").orEmpty() }.ifEmpty { null }
        }

        internal fun failureOf(code: Int, reason: String): DubFailure = when {
            code == 402 || reason.contains("credits are depleted", true) -> DubFailure.CREDIT
            code == 429 || reason.contains("quota", true) || reason.contains("exhausted", true) ||
                reason.contains("billing", true) -> DubFailure.QUOTA
            code == 400 || code == 401 || code == 403 || code == 404 || reason.contains("api key", true) ||
                reason.contains("not found", true) || reason.contains("permission", true) -> DubFailure.KEY
            else -> DubFailure.CONNECTION
        }

        /** When a refused request may be sent again, as Google says it ("retryDelay": "12.5s"); 0 if it doesn't. */
        internal fun retryMs(body: String): Long =
            Regex("\"retryDelay\"\\s*:\\s*\"([0-9.]+)s\"").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                ?.let { (it * 1_000).toLong() } ?: 0L

        internal fun seconds(us: Long): String = String.format(Locale.US, "%.1f", us / 1_000_000.0)

        private fun wav(pcm: ByteArray): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.size).put(pcm).array()
    }
}

internal val DubVoice.word: String get() = name.lowercase()
internal val DubListener.word: String get() = name.lowercase()

/** Takes the lines of [scene] out of the list that is being written, each as soon as it is complete. */
internal class DubLineReader(private val scene: DubScene) {
    private val line = StringBuilder()
    private var depth = 0
    private var quoted = false
    private var escaped = false

    fun read(text: String): List<DubLine> {
        val found = ArrayList<DubLine>()
        for (c in text) {
            if (depth == 0 && c != '{') continue
            line.append(c)
            when {
                escaped -> escaped = false
                quoted && c == '\\' -> escaped = true
                c == '"' -> quoted = !quoted
                quoted -> Unit
                c == '{' -> depth++
                c == '}' -> if (--depth == 0) {
                    runCatching { JSONObject(line.toString()) }.getOrNull()?.let(::lineOf)?.let(found::add)
                    line.clear()
                }
            }
        }
        return found
    }

    /** Null for a line that is not from this scene. */
    private fun lineOf(json: JSONObject): DubLine? {
        val text = json.optString("text").trim()
        if (text.none { it.isLetterOrDigit() }) return null
        val startUs = scene.soundFromUs + (json.optDouble("start", -1.0) * 1_000_000).toLong()
        val endUs = (scene.soundFromUs + (json.optDouble("end", -1.0) * 1_000_000).toLong()).coerceAtMost(scene.untilUs)
        if (endUs <= scene.fromUs + ALREADY_WRITTEN_US || startUs < scene.soundFromUs || startUs >= scene.untilUs) return null
        return DubLine(
            startUs = maxOf(startUs, scene.fromUs),
            endUs = maxOf(endUs, startUs + SHORTEST_US),
            speaker = json.optString("who").trim().ifEmpty { "?" },
            voice = DubVoice.entries.find { it.word == json.optString("voice") } ?: DubVoice.MAN,
            delivery = json.optString("how").trim(),
            text = text,
            listener = DubListener.entries.find { it.word == json.optString("to") },
        )
    }

    private companion object {
        const val ALREADY_WRITTEN_US = 200_000L
        const val SHORTEST_US = 200_000L
    }
}
