package org.astrbot.mobile.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimeSnapshot

/**
 * JSON contract between the bundled web console and the foreground service.
 *
 * Both halves live on the phone, so the payload only describes local runtime
 * state: no remote address, and never a credential.
 */
object WebConsoleJson {
    const val ASTRBOT_URL = "http://127.0.0.1:6185"

    fun state(snapshot: RuntimeSnapshot): String = buildJsonObject {
        put("serviceRunning", snapshot.serviceRunning)
        put("astrBot", snapshot.astrBot.wireName())
        put("qqProtocol", snapshot.qqProtocol.wireName())
        put("detail", snapshot.detail)
        put(
            "protocolVersion",
            if (snapshot.protocolVersion == ProtocolVersion.ONEBOT_12) "onebot12" else "onebot11",
        )
        put("astrBotUrl", ASTRBOT_URL)
        put(
            "oneBotEndpoint",
            if (snapshot.protocolVersion == ProtocolVersion.ONEBOT_12) {
                "ws://127.0.0.1:6199/onebot/v12"
            } else {
                "ws://127.0.0.1:6199/ws"
            },
        )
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
