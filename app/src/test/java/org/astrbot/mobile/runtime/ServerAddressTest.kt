package org.astrbot.mobile.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    @Test
    fun parseHostAcceptsBareAddresses() {
        assertEquals("1.2.3.4", ServerAddress.parseHost("1.2.3.4"))
        assertEquals("bot.example.com", ServerAddress.parseHost("  bot.example.com  "))
        assertEquals("my-server", ServerAddress.parseHost("my-server"))
        assertEquals("[::1]", ServerAddress.parseHost("[::1]"))
    }

    @Test
    fun parseHostStripsSchemePortAndPath() {
        assertEquals("1.2.3.4", ServerAddress.parseHost("1.2.3.4:6198"))
        assertEquals("bot.example.com", ServerAddress.parseHost("wss://bot.example.com:6198/ws?access_token=x"))
        assertEquals("bot.example.com", ServerAddress.parseHost("https://user@bot.example.com/"))
    }

    @Test
    fun parseHostRejectsUnusableInput() {
        assertNull(ServerAddress.parseHost(""))
        assertNull(ServerAddress.parseHost("   "))
        assertNull(ServerAddress.parseHost("http://"))
        assertNull(ServerAddress.parseHost("bad host"))
        assertNull(ServerAddress.parseHost("1.2.3.4:6198:1"))
    }

    @Test
    fun parseFallsBackToDefaultPorts() {
        val settings = ServerAddress.parse("1.2.3.4", "", "", " secret ")
        assertEquals(ServerSettings(host = "1.2.3.4", token = "secret"), settings)
    }

    @Test
    fun parseRejectsInvalidAddressAndKeepsExplicitPorts() {
        assertNull(ServerAddress.parse("", "6198", "6185", "token"))
        val settings = ServerAddress.parse("bot.example.com", "6200", "6201", "")
        assertEquals(6200, settings?.port ?: 0)
        assertEquals(6201, settings?.dashboardPort ?: 0)
    }

    @Test
    fun webSocketUrlCarriesAccessToken() {
        val settings = ServerSettings(host = "1.2.3.4", port = 6200, token = "a b/c")
        assertEquals(
            "ws://1.2.3.4:6200/ws?access_token=a%20b%2Fc",
            ServerAddress.oneBotWebSocketUrl(settings),
        )
    }

    @Test
    fun webSocketUrlOmitsEmptyToken() {
        val settings = ServerSettings(host = "1.2.3.4")
        assertEquals("ws://1.2.3.4:6198/ws", ServerAddress.oneBotWebSocketUrl(settings))
    }

    @Test
    fun dashboardUrlUsesDashboardPort() {
        val settings = ServerSettings(host = "bot.example.com", dashboardPort = 6185)
        assertEquals("http://bot.example.com:6185", ServerAddress.dashboardUrl(settings))
    }
}
