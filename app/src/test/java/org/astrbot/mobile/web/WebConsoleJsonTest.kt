package org.astrbot.mobile.web

import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.RuntimeSnapshot
import org.astrbot.mobile.runtime.ServerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebConsoleJsonTest {
    private val remote = RuntimeSnapshot(
        serviceRunning = true,
        astrBot = ComponentState.READY,
        qqProtocol = ComponentState.DEGRADED,
        protocolVersion = ProtocolVersion.ONEBOT_12,
        runMode = RunMode.REMOTE,
        server = ServerSettings(host = "1.2.3.4", port = 6200, dashboardPort = 6201, token = "secret-token"),
        detail = "已连接",
    )

    @Test
    fun stateNeverLeaksTheAccessToken() {
        val json = WebConsoleJson.state(remote)
        assertTrue(json.contains("\"hasToken\":true"))
        assertTrue(json.contains("\"runMode\":\"remote\""))
        assertTrue(json.contains("\"astrBot\":\"ready\""))
        assertTrue(json.contains("\"oneBotUrl\":\"ws://1.2.3.4:6200/ws\""))
        assertTrue(json.contains("\"dashboardUrl\":\"http://1.2.3.4:6201\""))
        assertFalse(json.contains("secret-token"))
    }

    @Test
    fun stateKeepsLocalDefaults() {
        val json = WebConsoleJson.state(RuntimeSnapshot())
        assertTrue(json.contains("\"runMode\":\"local\""))
        assertTrue(json.contains("\"protocolVersion\":\"onebot11\""))
        assertTrue(json.contains("\"configured\":false"))
    }

    @Test
    fun parseReadsStringsAndNumbers() {
        val body = WebConsoleJson.parse("{\"host\":\"bot.example.com\",\"port\":6198,\"token\":\"\"}")
        assertEquals("bot.example.com", body["host"])
        assertEquals("6198", body["port"])
        assertEquals("", body["token"])
    }

    @Test
    fun parseToleratesInvalidBody() {
        assertTrue(WebConsoleJson.parse("not json").isEmpty())
        assertTrue(WebConsoleJson.parse("").isEmpty())
    }
}
