package com.arflix.tv.remote

import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest

/**
 * The remote on the home network: a page any phone's browser can open, and the calls it makes.
 *
 * The page itself is public and holds nothing. Everything else needs the pairing token, which the
 * QR code carries behind the `#` of the address, so it is never part of a request line, or which
 * [pair] hands out for the code on the TV. The page sends it as a header, so another website open
 * on that phone cannot send commands either.
 */
class RemoteServer(
    port: Int,
    private val hub: RemoteHub,
    private val token: () -> String,
    /** The token, for the code that is on the TV's screen right now; null for any other. */
    private val pair: (code: String) -> String?,
    private val browse: suspend (what: String, parameter: (String) -> String?) -> JSONObject?,
    private val canType: suspend () -> Boolean,
    private val deviceId: String,
    private val deviceName: String,
    private val page: () -> String,
    private val font: () -> InputStream,
    private val pollMs: Long = 20_000L,
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val get = session.method == Method.GET
        val post = session.method == Method.POST
        if (get && session.uri == "/") return page()
        if (get && session.uri == "/inter.ttf") return newChunkedResponse(Response.Status.OK, "font/ttf", font()).apply { addHeader("Cache-Control", "max-age=31536000") }
        if (post && session.uri == "/pair") return pair(session)
        if (!isPaired(session)) return refuse(Response.Status.UNAUTHORIZED, "unpaired")
        return when {
            get && session.uri == "/state" -> state(session)
            get && session.uri.startsWith("/browse/") -> browse(session)
            post && session.uri == "/command" -> {
                val message = body(session)
                val command = message?.let(RemoteCommand::parse)
                when {
                    command == null -> refuse(Response.Status.BAD_REQUEST, "unknown_command")
                    // Nobody would open it, and the phone would stop its own film for nothing.
                    (command is RemoteCommand.Open || command is RemoteCommand.Channel) && !hub.isProfileOpen -> refuse(Response.Status.CONFLICT, "no_profile")
                    // So that the phone can keep what somebody typed, instead of it being lost.
                    command is RemoteCommand.Text && !runBlocking { canType() } -> refuse(Response.Status.CONFLICT, "no_text_field")
                    else -> json(Response.Status.OK, JSONObject().put("ok", hub.submit(message)))
                }
            }
            else -> refuse(Response.Status.NOT_FOUND, "not_found")
        }
    }

    private fun page(): Response =
        newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page.invoke()).apply {
            addHeader("Cache-Control", "no-cache")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("X-Frame-Options", "DENY")
        }

    private fun pair(session: IHTTPSession): Response {
        val token = body(session)?.let { pair.invoke(it.trim()) } ?: return refuse(Response.Status.FORBIDDEN, "wrong_code")
        return json(Response.Status.OK, JSONObject().put("token", token).put("id", deviceId).put("device", deviceName))
    }

    private fun isPaired(session: IHTTPSession): Boolean {
        val expected = token()
        val supplied = session.headers["authorization"]?.removePrefix("Bearer ").orEmpty()
        return expected.isNotEmpty() && MessageDigest.isEqual(supplied.toByteArray(), expected.toByteArray())
    }

    /** Answers as soon as something differs from what the phone knows, or after [pollMs] without news. */
    private fun state(session: IHTTPSession): Response {
        val known = session.parameters["v"]?.firstOrNull()
        return runBlocking {
            var typing = canType()
            fun version() = "${hub.state.value.hashCode()}${if (typing) "t" else ""}"
            // Whether a text field is open on the TV has no event of its own, so it is looked at now and then.
            withTimeoutOrNull(pollMs) {
                while (version() == known) {
                    val before = hub.state.value
                    withTimeoutOrNull(TYPING_CHECK_MS) { hub.state.first { it != before } }
                    typing = canType()
                }
            }
            json(
                Response.Status.OK,
                JSONObject().put("v", version()).put("device", deviceName).put("typing", typing)
                    .put("playback", hub.state.value.playbackJson(remoteNow(), atHome = true)),
            )
        }
    }

    private fun browse(session: IHTTPSession): Response {
        if (!hub.isProfileOpen) return refuse(Response.Status.CONFLICT, "no_profile")
        val found = runCatching {
            runBlocking {
                withTimeoutOrNull(BROWSE_TIMEOUT_MS) { browse.invoke(session.uri.removePrefix("/browse/")) { session.parameters[it]?.firstOrNull() } }
            }
        }.getOrNull()
        return if (found == null) refuse(Response.Status.NOT_FOUND, "unavailable") else json(Response.Status.OK, found)
    }

    private fun body(session: IHTTPSession): String? {
        // Checked before reading: the server would otherwise store a body of any size.
        val length = session.headers["content-length"]?.toLongOrNull() ?: -1
        if (length !in 1..RemoteCommand.MAX_MESSAGE_CHARS) return null
        val bytes = ByteArray(length.toInt())
        var read = 0
        while (read < bytes.size) {
            val count = session.inputStream.read(bytes, read, bytes.size - read)
            if (count < 0) return null
            read += count
        }
        return bytes.toString(Charsets.UTF_8)
    }

    /** Hangs up too: a body that was not read would be taken for the next request. */
    private fun refuse(status: Response.Status, error: String) =
        json(status, JSONObject().put("error", error)).apply { closeConnection(true) }

    private fun json(status: Response.Status, body: JSONObject) =
        newFixedLengthResponse(status, "application/json", body.toString()).apply { addHeader("Cache-Control", "no-store") }

    companion object {
        const val FIRST_PORT = 8120
        private const val BROWSE_TIMEOUT_MS = 12_000L
        private const val TYPING_CHECK_MS = 500L

        /** Starts [create]'s server on the first free port from [FIRST_PORT]; null when none could be opened. */
        fun start(create: (port: Int) -> RemoteServer): RemoteServer? =
            (FIRST_PORT until FIRST_PORT + 10).firstNotNullOfOrNull { port ->
                create(port).takeIf { runCatching { it.start(SOCKET_READ_TIMEOUT, true) }.isSuccess }
            }
    }
}
