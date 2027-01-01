package org.astrbot.mobile.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.RuntimeSnapshot
import org.astrbot.mobile.runtime.ServerAddress

/**
 * JSON contract between the bundled web console and the foreground service.
 *
 * The payload never contains the server access token: the page only learns whether
 * one is stored, and the token stays inside the app process.
 */
object WebConsoleJson {
    fun state(snapshot: RuntimeSnapshot): String = buildJsonObject {
        put("serviceRunning", snapshot.serviceRunning)
        put("astrBot", snapshot.astrBot.wireName())
        put("qqProtocol", snapshot.qqProtocol.wireName())
        put("detail", snapshot.detail)
        put("runMode", if (snapshot.runMode == RunMode.REMOTE) "remote" else "local")
        put(
            "protocolVersion",
            if (snapshot.protocolVersion == ProtocolVersion.ONEBOT_12) "onebot12" else "onebot11",
        )
        putJsonObject("server") {
            put("configured", snapshot.server.isConfigured)
            put("host", snapshot.server.host)
            put("port", snapshot.server.port)
            put("dashboardPort", snapshot.server.dashboardPort)
            put("hasToken", snapshot.server.token.isNotBlank())
            put(
                "dashboardUrl",
                if (snapshot.server.isConfigured) ServerAddress.dashboardUrl(snapshot.server) else "",
            )
            put(
                "oneBotUrl",
                if (snapshot.server.isConfigured) {
                    "ws://${snapshot.server.host}:${snapshot.server.port}/ws"
                } else {
                    ""
                },
            )
        }
    }.toString()

    fun ok(): String = buildJsonObject { put("ok", true) }.toString()

    fun error(message: String): String = buildJsonObject {
        put("ok", false)
        put("error", message)
    }.toString()

    fun parse(body: String): Map<String, String> {
        val obj = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyMap()
        return obj.entries.mapNotNull { (key, value) ->
            runCatching { key to value.jsonPrimitive.content }.getOrNull()
        }.toMap()
    }

    private fun ComponentState.wireName(): String = when (this) {
        ComponentState.STOPPED -> "stopped"
        ComponentState.STARTING -> "starting"
        ComponentState.READY -> "ready"
        ComponentState.DEGRADED -> "degraded"
        ComponentState.FAILED -> "failed"
    }
}
