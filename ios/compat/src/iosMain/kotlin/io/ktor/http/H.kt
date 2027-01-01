@file:Suppress("unused")
package io.ktor.http
object HttpHeaders { const val Range = "Range"; const val ContentLength = "Content-Length"; const val AcceptRanges = "Accept-Ranges"; const val ContentRange = "Content-Range" }
class HttpStatusCode(val value: Int, val description: String) { companion object { val OK = HttpStatusCode(200, "OK"); val PartialContent = HttpStatusCode(206, "Partial Content"); val BadRequest = HttpStatusCode(400, "Bad Request"); val NotFound = HttpStatusCode(404, "Not Found") } }
class ContentType(val text: String) { override fun toString() = text; object Video { val Any = ContentType("video/*"); val MP4 = ContentType("video/mp4") } }
class ContentRange
