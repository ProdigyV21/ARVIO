package com.arflix.tv.data.repository

import com.google.gson.JsonParser
import java.io.IOException

/** Interpret Silo's Jellyfin-compatible login failures without displaying server-supplied secrets. */
internal enum class HomeServerLoginFailure {
    PROFILE, PIN, ENDPOINT;

    companion object {
        fun detect(status: Int, body: String): HomeServerLoginFailure? {
            if (status == 404 || status == 405 || body.trimStart().startsWith("<")) return ENDPOINT
            if (status != 401) return null
            val message = runCatching {
                JsonParser.parseString(body).asJsonObject.get("Message")?.asString
                    ?: JsonParser.parseString(body).asJsonObject.get("message")?.asString
            }.getOrNull()?.lowercase().orEmpty()
            return when {
                "profile pin" in message || "profile is pin protected" in message || "password#pin" in message -> PIN
                "username#profile" in message || "profile not found" in message || "profile name is ambiguous" in message -> PROFILE
                else -> null
            }
        }
    }
}

/** Why connecting a server did not work, as far as something can be done about it. */
internal enum class HomeServerSignInProblem {
    LOGIN_REFUSED, NO_ANSWER, NOT_A_SERVER, NOT_ALLOWED, PROFILE, PIN,

    /** Another kind of server was chosen, but this is Plex, which has no login of its own. */
    IS_PLEX,

    /** The account works, but there is nothing on it to watch. */
    NOTHING_SHARED,
}

internal class HomeServerSignInException(val problem: HomeServerSignInProblem, message: String) : IllegalStateException(message)

internal class HomeServerRequestException(val statusCode: Int, message: String) : IllegalStateException(message)

/** Null when it is none of the known ones; the message of [error] is all there is to say then. */
internal fun homeServerSignInProblem(error: Throwable): HomeServerSignInProblem? = when {
    error is HomeServerSignInException -> error.problem
    error is HomeServerRequestException && error.statusCode == 401 -> HomeServerSignInProblem.LOGIN_REFUSED
    error is HomeServerRequestException && error.statusCode == 403 -> HomeServerSignInProblem.NOT_ALLOWED
    error is HomeServerRequestException && (error.statusCode == 429 || error.statusCode >= 500) -> HomeServerSignInProblem.NO_ANSWER
    error is HomeServerRequestException && error.statusCode == 404 -> HomeServerSignInProblem.NOT_A_SERVER
    error is IOException -> HomeServerSignInProblem.NO_ANSWER
    else -> null
}
