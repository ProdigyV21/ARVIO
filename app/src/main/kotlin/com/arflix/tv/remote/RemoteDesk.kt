package com.arflix.tv.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** What a remote asks and what it hears back: the same at home ([RemoteServer]) and from anywhere ([RemoteCloud]). */
class RemoteDesk(
    private val hub: RemoteHub,
    private val browse: suspend (what: String, parameter: (String) -> String?) -> JSONObject?,
    val canType: suspend () -> Boolean,
) {
    /** [status] as in HTTP. */
    class Answer(val status: Int, val body: JSONObject)

    suspend fun command(message: String): Answer {
        val command = RemoteCommand.parse(message)
        return when {
            command == null -> refusal(400, "unknown_command")
            // Nobody would open it, and the phone would stop its own film for nothing.
            (command is RemoteCommand.Open || command is RemoteCommand.Channel) && !hub.isProfileOpen -> refusal(409, "no_profile")
            // So that the phone can keep what somebody typed, instead of it being lost.
            command is RemoteCommand.Text && !canType() -> refusal(409, "no_text_field")
            else -> Answer(200, JSONObject().put("ok", hub.submit(message)))
        }
    }

    suspend fun browse(what: String, parameter: (String) -> String?): Answer {
        if (!hub.isProfileOpen) return refusal(409, "no_profile")
        val found = try {
            withTimeoutOrNull(BROWSE_TIMEOUT_MS) { browse.invoke(what, parameter) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return if (found == null) refusal(404, "unavailable") else Answer(200, found)
    }

    /** Whether a text field is open on the TV has no event of its own, so it is looked at now and then. */
    fun typing(): Flow<Boolean> = flow {
        while (true) {
            emit(canType())
            delay(TYPING_CHECK_MS)
        }
    }.distinctUntilChanged()

    companion object {
        const val TYPING_CHECK_MS = 500L
        private const val BROWSE_TIMEOUT_MS = 12_000L

        fun refusal(status: Int, error: String) = Answer(status, JSONObject().put("error", error))
    }
}
