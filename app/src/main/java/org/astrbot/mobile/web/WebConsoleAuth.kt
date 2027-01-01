package org.astrbot.mobile.web

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Shared secret that guards the bundled console API.
 *
 * The console only listens on loopback, but loopback is reachable by every app
 * on the device and by any page the browser loads, so each launch mints a fresh
 * random token. The Compose console shows the token and the browser page sends
 * it back through an `Authorization: Bearer` header (or the `X-Console-Token`
 * header). Query parameters and cookies are deliberately not accepted: they leak
 * through the address bar, history, access logs and cross-site requests.
 */
internal object WebConsoleAuth {
    private const val TOKEN_BYTES = 16
    private const val HEX = "0123456789abcdef"

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return buildString(TOKEN_BYTES * 2) {
            bytes.forEach { byte ->
                val value = byte.toInt() and 0xFF
                append(HEX[value ushr 4])
                append(HEX[value and 0x0F])
            }
        }
    }

    /** Constant-time comparison so the token cannot be guessed byte by byte. */
    fun matches(expected: String, provided: String?): Boolean {
        if (expected.isEmpty() || provided.isNullOrEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            provided.toByteArray(Charsets.UTF_8),
        )
    }
}
