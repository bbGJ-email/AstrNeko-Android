package org.astrbot.mobile.protocol

import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.ServerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AstrBotEndpointTest {
    @Test
    fun localModeAlwaysUsesLoopback() {
        val endpoint = AstrBotEndpoint.of(RunMode.LOCAL, ServerSettings())
        assertEquals(AstrBotEndpoint.LOCAL_URL, endpoint?.url)
        assertEquals("", endpoint?.token)
    }

    @Test
    fun remoteModeNeedsAConfiguredHost() {
        assertNull(AstrBotEndpoint.of(RunMode.REMOTE, ServerSettings()))
        val endpoint = AstrBotEndpoint.of(
            RunMode.REMOTE,
            ServerSettings(host = "1.2.3.4", port = 6200, token = "t"),
        )
        assertEquals("ws://1.2.3.4:6200/ws?access_token=t", endpoint?.url)
        assertEquals("t", endpoint?.token)
    }
}
