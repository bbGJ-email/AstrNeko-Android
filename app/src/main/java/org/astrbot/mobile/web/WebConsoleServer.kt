package org.astrbot.mobile.web

import android.content.Context
import android.util.Log
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.ApplicationRequest
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.runtime.RuntimeState

/**
 * Bundled HTTP console for the app.
 *
 * The page is the phone-side equivalent of the Nekolux-Reborn web client: one
 * URL serves a dashboard with an AstrBot end and a protocol end. The phone owns
 * both ends, so the page only drives the local foreground service. It binds to
 * loopback only, exactly like the OneBot bridge, so nothing is exposed to the
 * network.
 *
 * Loopback is still shared with every other app on the device, so every API
 * route requires the per-launch token that [WebConsoleStatus] hands to the
 * Compose console. Loopback is not treated as a security boundary: the token is
 * only accepted from a request header, the `Host` header must stay loopback, and
 * cross-origin requests plus non-JSON POST bodies are rejected so a hostile page
 * cannot drive the runtime with a simple cross-site request.
 */
class WebConsoleServer(private val context: Context) {
    private var engine: EmbeddedServer<*, *>? = null
    private var indexHtml: String = FALLBACK_HTML
    private val token: String = WebConsoleAuth.generate()

    /** Binds the console; returns false when the port cannot be claimed. */
    @Synchronized
    fun start(): Boolean {
        if (engine != null) return true
        indexHtml = try {
            context.assets.open(INDEX_ASSET).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            Log.w(TAG, "Web console asset missing: ${e.message}")
            FALLBACK_HTML
        }
        val url = "http://$HOST:$PORT"
        return try {
            engine = embeddedServer(CIO, host = HOST, port = PORT) { module() }.start(wait = false)
            WebConsoleStatus.markRunning(url, token)
            Log.i(TAG, "Web console listening on $url")
            true
        } catch (e: Exception) {
            // Only recoverable failures (port in use, no loopback, missing IO)
            // are handled here so fatal errors still crash loudly.
            Log.w(TAG, "Unable to start web console: ${e.message}")
            WebConsoleStatus.markFailed(e.message ?: e.javaClass.simpleName)
            false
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
                if (call.rejectWithoutToken()) return@get
                call.respondJson(WebConsoleJson.state(RuntimeState.snapshot.value))
            }
            post("/api/service") {
                if (call.rejectWithoutToken()) return@post
                if (call.rejectUnlessJson()) return@post
                val body = call.body()
                when (body["action"]) {
                    "start" -> handle(call) { RuntimeService.start(context) }
                    "stop" -> handle(call) { RuntimeService.stop(context) }
                    else -> call.respondJson(WebConsoleJson.error("未知操作"), HttpStatusCode.BadRequest)
                }
            }
            post("/api/protocol") {
                if (call.rejectWithoutToken()) return@post
                if (call.rejectUnlessJson()) return@post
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
                if (call.rejectWithoutToken()) return@post
                if (call.rejectUnlessJson()) return@post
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

    /**
     * Rejects the call with 401 unless it carries the console token, and returns
     * true so the route can stop before touching the runtime. Loopback hosts and
     * no cross-origin requests are required first, so a page on another origin
     * cannot use this port even when it somehow learns the token.
     */
    private suspend fun ApplicationCall.rejectWithoutToken(): Boolean {
        if (!request.isLoopbackHost()) {
            respondJson(WebConsoleJson.error("仅允许回环主机访问"), HttpStatusCode.Forbidden)
            return true
        }
        if (!request.isTrustedOrigin()) {
            respondJson(WebConsoleJson.error("拒绝跨源请求"), HttpStatusCode.Forbidden)
            return true
        }
        if (WebConsoleAuth.matches(token, providedToken())) return false
        respondJson(WebConsoleJson.error("控制台口令无效"), HttpStatusCode.Unauthorized)
        return true
    }

    /** POST bodies must be JSON so cross-site simple requests fail the preflight. */
    private suspend fun ApplicationCall.rejectUnlessJson(): Boolean {
        val contentType = request.headers[HttpHeaders.ContentType].orEmpty()
        if (contentType.startsWith(JSON_CONTENT_TYPE, ignoreCase = true)) return false
        respondJson(
            WebConsoleJson.error("请求需使用 application/json"),
            HttpStatusCode.UnsupportedMediaType,
        )
        return true
    }

    private fun ApplicationRequest.isLoopbackHost(): Boolean {
        val header = headers[HttpHeaders.Host] ?: return false
        val name = when {
            header.startsWith("[") -> header.substringAfter('[').substringBefore(']')
            else -> header.substringBefore(':')
        }
        return name.lowercase() in LOOPBACK_HOSTS
    }

    private fun ApplicationRequest.isTrustedOrigin(): Boolean {
        val origin = headers[HttpHeaders.Origin] ?: return true
        val host = runCatching { Url(origin).host }.getOrNull() ?: return false
        return host.trim('[', ']').lowercase() in LOOPBACK_HOSTS
    }
    private fun ApplicationCall.providedToken(): String? {
        val bearer = request.headers[HttpHeaders.Authorization]
            ?.trim()
            ?.removePrefix("Bearer ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (bearer != null) return bearer
        return request.headers[TOKEN_HEADER]?.trim()?.takeIf { it.isNotEmpty() }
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
        // Responses carry runtime state and credentials hints; never let a
        // browser or proxy keep a copy.
        response.headers.append(HttpHeaders.CacheControl, "no-store")
        respondText(json, ContentType.Application.Json, status)
    }

    private companion object {
        const val TAG = "AstrNekoWebConsole"
        const val HOST = "127.0.0.1"
        const val PORT = 6200
        const val TOKEN_HEADER = "X-Console-Token"
        const val JSON_CONTENT_TYPE = "application/json"
        val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1")
        const val INDEX_ASSET = "web/index.html"
        const val FALLBACK_HTML =
            "<!doctype html><meta charset=\"utf-8\"><title>AstrNeko</title>" +
                "<h1>AstrNeko Web 控制台</h1><p>页面资源缺失，请重新构建 APK。</p>"
    }
}
