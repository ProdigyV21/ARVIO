package com.arflix.tv.cast

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.ServerSocket
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

class DlnaRendererTest {
    private val description = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <device>
    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>Living Room TV</friendlyName>
    <manufacturer>Sony</manufacturer>
    <modelName>KD-55X</modelName>
    <UDN>uuid:1234</UDN>
    <serviceList>
      <service>
        <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
        <controlURL>/upnp/control/RenderingControl</controlURL>
      </service>
      <service>
        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
        <controlURL>upnp/control/AVTransport</controlURL>
      </service>
    </serviceList>
  </device>
</root>"""

    @Test fun parsesRendererDescription() {
        val d = DlnaDiscovery.parseDescription("http://192.168.1.20:52323/dmr.xml", description)
        assertNotNull(d)
        assertEquals("Living Room TV", d!!.friendlyName)
        assertEquals("uuid:1234", d.id)
        assertEquals("http://192.168.1.20:52323/upnp/control/AVTransport", d.avTransportControlUrl)
        assertEquals("http://192.168.1.20:52323/upnp/control/RenderingControl", d.renderingControlUrl)
    }

    @Test fun readsSsdpLocationHeader() {
        val resp = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://10.0.0.5:1400/desc.xml\r\nST: x\r\n\r\n"
        assertEquals("http://10.0.0.5:1400/desc.xml", DlnaDiscovery.headerValue(resp, "LOCATION"))
    }

    @Test fun timeFormatRoundTrips() {
        assertEquals("01:02:03", DlnaController.formatTime(3_723_000L))
        assertEquals(3_723_000L, DlnaController.parseTime("1:02:03"))
        assertEquals(3_723_500L, DlnaController.parseTime("01:02:03.500"))
        assertEquals(0L, DlnaController.parseTime("NOT_IMPLEMENTED"))
    }

    @Test fun parsesSoapTagsAndEscapesMetadata() {
        val xml = "<s:Envelope><s:Body><u:GetPositionInfoResponse><RelTime>00:10:00</RelTime>" +
            "<TrackDuration>01:30:00</TrackDuration></u:GetPositionInfoResponse></s:Body></s:Envelope>"
        assertEquals("00:10:00", DlnaController.tag(xml, "RelTime"))
        val didl = DlnaController.didl("http://a/b?x=1&y=2", "Tom & Jerry", "video/mp4")
        assertTrue(didl.contains("x=1&amp;y=2"))
        assertTrue(didl.contains("Tom &amp; Jerry"))
    }

    @Test fun seekTargetUsesAsciiDigitsInArabicLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar"))
            val target = DlnaController.formatTime(3_723_000L)
            assertEquals("01:02:03", target)
            assertTrue("REL_TIME must be ASCII digits, got $target", target.matches(Regex("\\d{2}:\\d{2}:\\d{2}")))
            assertEquals("10:00:00", DlnaController.formatTime(36_000_000L))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun seekTargetUsesAsciiDigitsInPersianLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("fa"))
            val target = DlnaController.formatTime(3_723_000L)
            assertEquals("01:02:03", target)
            assertTrue("REL_TIME must be ASCII digits, got $target", target.matches(Regex("\\d{2}:\\d{2}:\\d{2}")))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun loadClassificationSeparatesUriRejectionFromPlayRejection() {
        assertEquals(DlnaLoadOutcome.Ok, classifyLoad(uriAccepted = true, playAccepted = true))
        assertEquals(DlnaLoadOutcome.PlayRejected, classifyLoad(uriAccepted = true, playAccepted = false))
        assertEquals(DlnaLoadOutcome.UriRejected(), classifyLoad(uriAccepted = false, playAccepted = true))
        assertEquals(DlnaLoadOutcome.UriRejected("UPnP 714"), classifyLoad(uriAccepted = false, playAccepted = false, errorDetail = "UPnP 714"))
    }

    @Test fun loadFallsBackAcrossDidlAndSurfacesUpnpErrorDetail() = runBlocking {
        val actions = CopyOnWriteArrayList<Pair<String, String>>()
        val server = ServerSocket(0)
        val thread = Thread {
            while (!server.isClosed) {
                val sock = try { server.accept() } catch (_: Exception) { break }
                sock.use { s ->
                    val input = BufferedInputStream(s.getInputStream())
                    var contentLength = 0
                    var soapAction = ""
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        val lower = line.lowercase(Locale.US)
                        if (lower.startsWith("content-length:")) {
                            contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        } else if (lower.startsWith("soapaction:")) {
                            soapAction = line.substringAfter(':').trim().trim('"')
                        }
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(bodyBytes, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    val body = String(bodyBytes, Charsets.UTF_8)
                    val actionName = soapAction.substringAfter('#')
                    actions.add(actionName to body)

                    val (code, respBody) = when {
                        actionName == "SetAVTransportURI" && body.contains("DLNA.ORG_OP=") ->
                            500 to "<s:Envelope><s:Body><s:Fault><detail><UPnPError><errorCode>714</errorCode><errorDescription>Illegal MIME-Type</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"
                        actionName == "SetAVTransportURI" && body.contains("DIDL-Lite") ->
                            500 to "<s:Envelope><s:Body><s:Fault><detail><UPnPError><errorCode>714</errorCode><errorDescription>Illegal MIME-Type</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"
                        actionName == "SetAVTransportURI" ->
                            500 to "<s:Envelope><s:Body><s:Fault><detail><UPnPError><errorCode>716</errorCode><errorDescription>Resource not found</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"
                        else -> 200 to "<s:Envelope><s:Body></s:Body></s:Envelope>"
                    }
                    val out = s.getOutputStream()
                    val respBytes = respBody.toByteArray(Charsets.UTF_8)
                    val header = "HTTP/1.1 $code ${if (code == 200) "OK" else "Internal Server Error"}\r\nContent-Type: text/xml\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.ISO_8859_1))
                    out.write(respBytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true }
        thread.start()

        try {
            val device = DlnaDevice(
                id = "uuid:mock",
                friendlyName = "Mock TV",
                manufacturer = "Test",
                modelName = "M1",
                avTransportControlUrl = "http://127.0.0.1:${server.localPort}/upnp",
                renderingControlUrl = null,
            )
            val outcome = DlnaController(device).load("http://192.168.1.5:8080/stream.mkv", "Test", "video/x-matroska")
            assertTrue(outcome is DlnaLoadOutcome.UriRejected)
            val detail = (outcome as DlnaLoadOutcome.UriRejected).detail.orEmpty()
            assertTrue("Expected UPnP 714 detail, got: $detail", detail.contains("714") && detail.contains("Illegal MIME-Type"))
            assertEquals(3, actions.count { it.first == "SetAVTransportURI" })
        } finally {
            runCatching { server.close() }
        }
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val buf = ByteArray(2048)
        var len = 0
        var prevCr = false
        while (len < buf.size) {
            val b = input.read()
            if (b == -1) return if (len == 0) null else String(buf, 0, len, Charsets.ISO_8859_1)
            if (b == '\n'.code) {
                val end = if (prevCr && len > 0) len - 1 else len
                return String(buf, 0, end, Charsets.ISO_8859_1)
            }
            prevCr = b == '\r'.code
            buf[len++] = b.toByte()
        }
        return String(buf, 0, len, Charsets.ISO_8859_1)
    }
}
