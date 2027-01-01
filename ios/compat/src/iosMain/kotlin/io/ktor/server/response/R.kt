package io.ktor.server.response
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationResponse
import io.ktor.utils.io.ByteWriteChannel
fun ApplicationResponse.header(k: String, v: String) { h[k] = v }
suspend fun ApplicationCall.respond(s: HttpStatusCode) = head(s, null)
suspend fun ApplicationCall.respondBytesWriter(contentType: ContentType? = null, status: HttpStatusCode? = null, producer: suspend ByteWriteChannel.() -> Unit) { head(status ?: HttpStatusCode.OK, contentType?.text); if (!only) ByteWriteChannel(out).producer() }
