package org.astrbot.mobile.runtime

/** Where the AstrBot instance that drives this QQ session lives. */
enum class RunMode {
    /** AstrBot runs from the app-private Linux userspace bundled in the APK. */
    LOCAL,

    /** AstrBot runs on a user-managed server and the phone only hosts the QQ side. */
    REMOTE,
}

/**
 * Connection settings for a self-hosted AstrBot instance.
 *
 * [host] is always the bare host without a scheme, path or port; the ports are kept
 * separate so the OneBot reverse-WebSocket endpoint and the dashboard can live on
 * different ports, which is the default AstrBot layout (6198 vs 6185).
 */
data class ServerSettings(
    val host: String = "",
    val port: Int = DEFAULT_ONEBOT_PORT,
    val dashboardPort: Int = DEFAULT_DASHBOARD_PORT,
    val token: String = "",
) {
    val isConfigured: Boolean get() = host.isNotBlank()

    companion object {
        const val DEFAULT_ONEBOT_PORT = 6198
        const val DEFAULT_DASHBOARD_PORT = 6185
    }
}

/** Pure helpers shared by the service, the UI and the unit tests. */
object ServerAddress {
    private val HOST_PATTERN = Regex("^[A-Za-z0-9]([A-Za-z0-9._-]*[A-Za-z0-9])?$")
    private val IPV6_PATTERN = Regex("^\\[[0-9A-Fa-f:.]+\\]$")
    private val SCHEMES = listOf("ws://", "wss://", "http://", "https://")
    private const val HEX = "0123456789ABCDEF"

    /**
     * Accepts what users actually paste: `1.2.3.4`, `1.2.3.4:6198`,
     * `ws://1.2.3.4:6198/ws`, `https://bot.example.com/` or `[::1]`.
     */
    fun parseHost(raw: String): String? {
        var value = raw.trim()
        if (value.isEmpty()) return null
        val lower = value.lowercase()
        for (scheme in SCHEMES) {
            if (lower.startsWith(scheme)) {
                value = value.substring(scheme.length)
                break
            }
        }
        value = value.substringBefore('/').substringBefore('?').substringBefore('#')
        if (value.contains('@')) value = value.substringAfterLast('@')
        if (value.isEmpty()) return null
        if (value.startsWith("[")) {
            val end = value.indexOf(']')
            if (end <= 1) return null
            val host = value.substring(0, end + 1)
            val rest = value.substring(end + 1)
            if (rest.isNotEmpty() && !rest.startsWith(":")) return null
            return host.takeIf { IPV6_PATTERN.matches(it) }
        }
        if (value.count { it == ':' } > 1) return null
        val host = value.substringBefore(':')
        return host.takeIf { HOST_PATTERN.matches(it) }
    }

    fun parsePort(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { it in 1..65535 }

    /** Returns `null` when the address cannot be turned into a usable endpoint. */
    fun parse(
        rawHost: String,
        rawPort: String,
        rawDashboardPort: String,
        token: String,
    ): ServerSettings? {
        val host = parseHost(rawHost) ?: return null
        val port = parsePort(rawPort) ?: ServerSettings.DEFAULT_ONEBOT_PORT
        val dashboardPort = parsePort(rawDashboardPort) ?: ServerSettings.DEFAULT_DASHBOARD_PORT
        return ServerSettings(
            host = host,
            port = port,
            dashboardPort = dashboardPort,
            token = token.trim(),
        )
    }

    /** AstrBot's `aiocqhttp` reverse-WebSocket endpoint for the given server. */
    fun oneBotWebSocketUrl(settings: ServerSettings): String {
        val base = "ws://${settings.host}:${settings.port}/ws"
        return if (settings.token.isBlank()) base else "$base?access_token=${percentEncode(settings.token)}"
    }

    /** AstrBot dashboard, opened in the system browser so cookies stay out of the app. */
    fun dashboardUrl(settings: ServerSettings): String =
        "http://${settings.host}:${settings.dashboardPort}"

    fun percentEncode(value: String): String = buildString {
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            val char = code.toChar()
            if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char == '-' || char == '_' || char == '.' || char == '~') {
                append(char)
            } else {
                append('%').append(HEX[code shr 4]).append(HEX[code and 0x0F])
            }
        }
    }
}
