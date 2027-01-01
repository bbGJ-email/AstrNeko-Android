package org.astrbot.mobile.protocol

import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.ServerAddress
import org.astrbot.mobile.runtime.ServerSettings

/**
 * Resolved AstrBot `aiocqhttp` reverse-WebSocket target.
 *
 * Local mode points at the bundled userspace on loopback; remote mode points at the
 * user's own AstrBot server so the bot keeps running there while the phone only
 * owns the QQ session.
 */
data class AstrBotEndpoint(val url: String, val token: String) {
    companion object {
        const val LOCAL_URL = "ws://127.0.0.1:6198/ws"

        val local: AstrBotEndpoint = AstrBotEndpoint(LOCAL_URL, "")

        fun of(mode: RunMode, server: ServerSettings): AstrBotEndpoint? = when {
            mode == RunMode.LOCAL -> local
            !server.isConfigured -> null
            else -> AstrBotEndpoint(ServerAddress.oneBotWebSocketUrl(server), server.token)
        }
    }
}
