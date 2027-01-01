package org.astrbot.mobile.web

import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebConsoleJsonTest {
    private val running = RuntimeSnapshot(
        serviceRunning = true,
        astrBot = ComponentState.READY,
        qqProtocol = ComponentState.DEGRADED,
        protocolVersion = ProtocolVersion.ONEBOT_12,
        detail = "AstrBot 与 OneBot 端点已启动",
    )

    @Test
    fun stateDescribesBothHalvesOnThePhone() {
        val json = WebConsoleJson.state(running)
        assertTrue(json.contains("\"serviceRunning\":true"))
        assertTrue(json.contains("\"astrBot\":\"ready\""))
        assertTrue(json.contains("\"qqProtocol\":\"degraded\""))
        assertTrue(json.contains("\"protocolVersion\":\"onebot12\""))
        assertTrue(json.contains("\"astrBotUrl\":\"http://127.0.0.1:6185\""))
        assertTrue(json.contains("\"oneBotEndpoint\":\"ws://127.0.0.1:6199/onebot/v12\""))
    }

    @Test
    fun stateNeverCarriesRemoteServerSettings() {
        val json = WebConsoleJson.state(running)
        assertFalse(json.contains("runMode"))
        assertFalse(json.contains("server"))
        assertFalse(json.contains("token"))
    }

    @Test
    fun stateKeepsLocalDefaults() {
        val json = WebConsoleJson.state(RuntimeSnapshot())
        assertTrue(json.contains("\"serviceRunning\":false"))
        assertTrue(json.contains("\"protocolVersion\":\"onebot11\""))
        assertTrue(json.contains("\"oneBotEndpoint\":\"ws://127.0.0.1:6199/ws\""))
    }

    @Test
    fun parseReadsStringsAndNumbers() {
        val body = WebConsoleJson.parse("{\"uin\":6198,\"password\":\"secret\",\"version\":\"onebot12\"}")
        assertEquals("6198", body["uin"])
        assertEquals("secret", body["password"])
        assertEquals("onebot12", body["version"])
    }

    @Test
    fun parseToleratesInvalidBody() {
        assertTrue(WebConsoleJson.parse("not json").isEmpty())
        assertTrue(WebConsoleJson.parse("").isEmpty())
    }
}
