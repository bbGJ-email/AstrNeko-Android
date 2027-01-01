package org.astrbot.mobile.protocol

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimeState
import org.ntqqrev.acidify.AbstractBot
import org.ntqqrev.acidify.event.MessageReceiveEvent

/**
 * Connects the local QQ client to AstrBot's built-in OneBot 11 reverse-WS
 * server. The target is resolved through [endpoint], so the same link serves the
 * bundled userspace (loopback) and a self-hosted AstrBot server.
 */
class AstrBotReverseWebSocketClient(
    private val bridge: ProtocolBridgeServer,
    private val endpoint: () -> AstrBotEndpoint,
) {
    private val httpClient = HttpClient(CIO) {
        install(WebSockets)
    }
    private var linkJob: Job? = null

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (linkJob?.isActive == true) return
        linkJob = scope.launch {
            BotRuntime.currentFlow.collectLatest { bot ->
                if (bot == null || !bot.isLoggedIn) return@collectLatest
                connectUntilDisconnected(bot)
            }
        }
    }

    @Synchronized
    fun stop() {
        linkJob?.cancel()
        linkJob = null
        httpClient.close()
    }

    private suspend fun connectUntilDisconnected(bot: AbstractBot) {
        var retryDelayMs = INITIAL_RETRY_MS
        while (currentCoroutineContext().isActive && BotRuntime.current === bot && bot.isLoggedIn) {
            val target = endpoint()
            try {
                httpClient.webSocket(
                    urlString = target.url,
                    request = {
                        headers.append("X-Self-ID", bot.uin.toString())
                        headers.append("X-Client-Role", "Universal")
                        if (target.token.isNotBlank()) {
                            headers.append("Authorization", "Bearer ${target.token}")
                        }
                    },
                ) {
                    retryDelayMs = INITIAL_RETRY_MS
                    setLinkStatus(connected = true, detail = "AstrBot 已连接本地 QQ 会话（${target.describe()}）")
                    val sendMutex = Mutex()
                    val eventJob = launch {
                        bot.eventFlow.collect { event ->
                            if (event !is MessageReceiveEvent) return@collect
                            val encoded = bridge.serializeAstrBotEvent(bot, event.message)
                            sendMutex.withLock { send(Frame.Text(encoded)) }
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val response = bridge.handleActionText(
                                ProtocolVersion.ONEBOT_11,
                                frame.readText(),
                            )
                            sendMutex.withLock { send(Frame.Text(response)) }
                        }
                    } finally {
                        eventJob.cancelAndJoin()
                        setLinkStatus(
                            connected = false,
                            detail = "AstrBot 的 QQ WebSocket 已断开，正在重连",
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.w(TAG, "AstrBot reverse WebSocket disconnected: ${error.message}")
                setLinkStatus(
                    connected = false,
                    detail = "无法连接 AstrBot（${target.describe()}），正在重试",
                )
            }
            if (currentCoroutineContext().isActive && BotRuntime.current === bot && bot.isLoggedIn) {
                delay(retryDelayMs)
                retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
            }
        }
    }

    private fun setLinkStatus(connected: Boolean, detail: String) {
        RuntimeState.update { snapshot ->
            if (!snapshot.serviceRunning) {
                snapshot
            } else {
                snapshot.copy(
                    astrBot = if (connected) ComponentState.READY else ComponentState.DEGRADED,
                    detail = detail,
                )
            }
        }
    }

    private fun AstrBotEndpoint.describe(): String =
        if (token.isBlank()) url else url.substringBefore('?')

    private companion object {
        const val TAG = "AstrBotOneBotLink"
        const val INITIAL_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 30_000L
    }
}
