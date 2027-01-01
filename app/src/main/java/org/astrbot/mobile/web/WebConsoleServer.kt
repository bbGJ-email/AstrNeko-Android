package org.astrbot.mobile.web

import android.content.Context
import android.util.Log
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.runtime.RuntimeState
import org.astrbot.mobile.runtime.ServerAddress

/**
 * Bundled HTTP console for the app.
 *
 * The page is the phone-side equivalent of the Nekolux-Reborn web client: one
 * URL serves a dashboard with an AstrBot end and a protocol end. It binds to
 * loopback only, exactly like the OneBot bridge, so nothing is exposed to the
 * network.
 */
class WebConsoleServer(private val context: Context) {
    private var engine: EmbeddedServer<*, *>? = null
    private var indexHtml: String = FALLBACK_HTML

    @Synchronized
    fun start() {
        if (engine != null) return
        indexHtml = runCatching {
            context.assets.open(INDEX_ASSET).bufferedReader().use { it.readText() }
        }.getOrElse {
            Log.w(TAG, "Web console asset missing: ${it.message}")
            FALLBACK_HTML
        }
        val url = "http://$HOST:$PORT"
        runCatching {
            engine = embeddedServer(CIO, host = HOST, port = PORT) { module() }.start(wait = false)
            WebConsoleStatus.markRunning(url)
            Log.i(TAG, "Web console listening on $url")
        }.onFailure {
            Log.w(TAG, "Unable to start web console: ${it.message}")
            WebConsoleStatus.markFailed(it.message)
        }
    }

    @Synchronized
    fun stop() {
        engine?.stop(gracePeriodMillis = 200, timeoutMillis = 500)
        engine = null
        WebConsoleStatus.markFailed(null)
    }

    private fun Application.module() {
        routing {
            get("/") {
                call.respondText(indexHtml, ContentType.Text.Html)
            }
            get("/api/state") {
                call.respondJson(WebConsoleJson.state(RuntimeState.snapshot.value))
            }
            post("/api/service") {
                val body = call.body()
                when (body["action"]) {
                    "start" -> handle(call) { RuntimeService.start(context) }
                    "stop" -> handle(call) { RuntimeService.stop(context) }
                    else -> call.respondJson(WebConsoleJson.error("未知操作"), HttpStatusCode.BadRequest)
                }
            }
            post("/api/mode") {
                val body = call.body()
                val mode = when (body["mode"]) {
                    "remote" -> RunMode.REMOTE
                    "local" -> RunMode.LOCAL
                    else -> null
                }
                if (mode == null) {
                    call.respondJson(WebConsoleJson.error("运行模式无效"), HttpStatusCode.BadRequest)
                } else {
                    handle(call) { RuntimeService.selectRunMode(context, mode) }
                }
            }
            post("/api/server") {
                val body = call.body()
                // 页面拿不到已保存的令牌，留空表示沿用当前令牌而不是清空。
                val rawToken = body["token"].orEmpty()
                val token = if (rawToken.isBlank()) {
                    RuntimeState.snapshot.value.server.token
                } else {
                    rawToken
                }
                val settings = ServerAddress.parse(
                    body["host"].orEmpty(),
                    body["port"].orEmpty(),
                    body["dashboardPort"].orEmpty(),
                    token,
                )
                if (settings == null) {
                    call.respondJson(
                        WebConsoleJson.error("服务器地址无效，请填写主机名或 IP"),
                        HttpStatusCode.BadRequest,
                    )
                } else {
                    handle(call) { RuntimeService.saveServer(context, settings) }
                }
            }
            post("/api/protocol") {
                val body = call.body()
                val version = when (body["version"]) {
                    "onebot12" -> ProtocolVersion.ONEBOT_12
                    "onebot11" -> ProtocolVersion.ONEBOT_11
                    else -> null
                }
                if (version == null) {
                    call.respondJson(WebConsoleJson.error("协议版本无效"), HttpStatusCode.BadRequest)
                } else {
                    handle(call) { RuntimeService.selectProtocol(context, version) }
                }
            }
            post("/api/login") {
                val body = call.body()
                val uin = body["uin"].orEmpty().trim().toLongOrNull()
                val password = body["password"].orEmpty()
                if (uin == null || uin <= 0 || password.isBlank()) {
                    call.respondJson(
                        WebConsoleJson.error("请输入有效的 QQ 号与密码"),
                        HttpStatusCode.BadRequest,
                    )
                } else {
                    handle(call) { RuntimeService.login(context, uin, password) }
                }
            }
        }
    }

    private suspend fun handle(call: ApplicationCall, action: () -> Unit) {
        val failure = runCatching { action() }.exceptionOrNull()
        if (failure == null) {
            call.respondJson(WebConsoleJson.ok())
        } else {
            call.respondJson(WebConsoleJson.error(failure.message ?: "操作失败"), HttpStatusCode.BadRequest)
        }
    }

    private suspend fun ApplicationCall.body(): Map<String, String> =
        runCatching { receiveText() }.getOrNull()?.let(WebConsoleJson::parse) ?: emptyMap()

    private suspend fun ApplicationCall.respondJson(json: String, status: HttpStatusCode = HttpStatusCode.OK) {
        respondText(json, ContentType.Application.Json, status)
    }

    private companion object {
        const val TAG = "AstrNekoWebConsole"
        const val HOST = "127.0.0.1"
        const val PORT = 6200
        const val INDEX_ASSET = "web/index.html"
        const val FALLBACK_HTML =
            "<!doctype html><meta charset=\"utf-8\"><title>AstrNeko</title>" +
                "<h1>AstrNeko Web 控制台</h1><p>页面资源缺失，请重新构建 APK。</p>"
    }
}
