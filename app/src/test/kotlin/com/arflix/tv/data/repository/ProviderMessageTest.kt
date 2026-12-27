package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderMessageTest {
    @Test
    fun `a message with labels gives the login`() {
        val found = ProviderMessage.read(
            """
            Hello! Here is your subscription:
            🌐 *Server URL:* http://tv.example.com:8080
            👤 *Username:* demo
            🔑 *Password:* se!cret_1
            EPG: http://tv.example.com:8080/xmltv.php
            """.trimIndent()
        )
        assertEquals(ProviderMessage(TvListKind.LOGIN, "http://tv.example.com:8080", "demo", "se!cret_1", guide = "http://tv.example.com:8080/xmltv.php"), found)
    }

    @Test
    fun `other languages, values on the next line and a separate port`() {
        assertEquals(
            ProviderMessage(TvListKind.LOGIN, "http://tv.example.com:2095", "jan", "geheim"),
            ProviderMessage.read("Server: tv.example.com\nPoort: 2095\nGebruikersnaam:\njan\nWachtwoord:\ngeheim"),
        )
        assertEquals(
            ProviderMessage(TvListKind.LOGIN, "https://tv.example.com", "ivan", "tajna"),
            ProviderMessage.read("Сервер: https://tv.example.com Логин: ivan Пароль: tajna"),
        )
    }

    @Test
    fun `a link with the login in it gives its parts`() {
        assertEquals(
            ProviderMessage(TvListKind.LOGIN, "http://tv.example.com:8080", "a b", "p&w"),
            ProviderMessage.read("M3U: http://tv.example.com:8080/get.php?username=a%20b&password=p%26w&type=m3u_plus&output=ts"),
        )
    }

    @Test
    fun `three words are server, username and password`() {
        assertEquals(ProviderMessage(TvListKind.LOGIN, "http://tv.example.com:80", "demo", "1234"), ProviderMessage.read("tv.example.com:80 demo 1234"))
        assertNull(ProviderMessage.read("just some words").kind)
    }

    @Test
    fun `a playlist link stays a link and its guide is found`() {
        assertEquals(
            ProviderMessage(TvListKind.LINK, "https://example.com/list.m3u", guide = "https://example.com/guide.xml.gz"),
            ProviderMessage.read("Playlist https://example.com/list.m3u\nGuide https://example.com/guide.xml.gz"),
        )
    }

    @Test
    fun `a MAC address makes it a portal`() {
        assertEquals(
            ProviderMessage(TvListKind.PORTAL, "http://portal.example.com/c", mac = "00:1A:79:AB:CD:EF"),
            ProviderMessage.read("Portal: http://portal.example.com/c/\nMAC: 00-1a-79-ab-cd-ef"),
        )
    }

    @Test
    fun `nothing useful gives nothing`() {
        assertNull(ProviderMessage.read("").kind)
        assertNull(ProviderMessage.read("Thanks for your order!").kind)
        assertEquals("http://tv.example.com", ProviderMessage.serverOf("http://tv.example.com/get.php?username=a"))
    }
}
