package org.astrbot.mobile.runtime

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Pure-JVM credential rules and hashing for the local protocol console.
 *
 * Records created before the first account rotation use [DEFAULT_USERNAME] and
 * [DEFAULT_PASSWORD]. Fresh passwords must be strong; the weak bootstrap pair
 * is only accepted once, with [ConsoleCredentialsState.mustChange] set.
 */
object ConsoleAccountRules {
    const val DEFAULT_USERNAME = "123456"
    const val DEFAULT_PASSWORD = "123456"
    const val MIN_USERNAME_LENGTH = 3
    const val MAX_USERNAME_LENGTH = 32
    const val MIN_PASSWORD_LENGTH = 8
    const val HASH_ITERATIONS = 120_000
    const val SALT_BYTES = 16

    /** Returns a user-facing error for an invalid new console username, or null when valid. */
    fun validateNewUsername(input: String, currentUsername: String): String? {
        val value = input.trim()
        if (value.length < MIN_USERNAME_LENGTH) return "用户名长度至少 ${MIN_USERNAME_LENGTH} 位"
        if (value.length > MAX_USERNAME_LENGTH) return "用户名长度不能超过 ${MAX_USERNAME_LENGTH} 位"
        if (value.any { it.isWhitespace() }) return "用户名不能包含空白字符"
        if (value == DEFAULT_USERNAME) return "新用户名不能继续使用初始用户名"
        // Keeping the already-chosen operator name is fine after rotation;
        // only the bootstrap name itself is rejected above.
        if (currentUsername != DEFAULT_USERNAME && value == currentUsername) return null
        if (value == currentUsername) return "新用户名不能与当前用户名相同"
        return null
    }

    /** Returns a user-facing error for an invalid new password, or null when valid. */
    fun validateNewPassword(input: String): String? {
        if (input.length < MIN_PASSWORD_LENGTH) return "新密码长度至少 ${MIN_PASSWORD_LENGTH} 位"
        if (input.any { it.isWhitespace() }) return "新密码不能包含空白字符"
        if (input.none { it in 'A'..'Z' }) return "新密码必须包含至少一个大写字母"
        if (input.none { it in 'a'..'z' }) return "新密码必须包含至少一个小写字母"
        if (input.none { it in '0'..'9' }) return "新密码必须包含至少一个数字"
        if (input == DEFAULT_PASSWORD) return "新密码不能继续使用初始密码"
        return null
    }
}

/** PBKDF2-HMAC-SHA256 hashing shared by the Android store and JVM unit tests. */
object ConsolePasswordHasher {
    fun hash(password: String, salt: ByteArray, iterations: Int): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return Base64.getEncoder().encodeToString(key)
        } finally {
            spec.clearPassword()
        }
    }

    fun verify(password: String, salt: ByteArray, iterations: Int, expectedHash: String): Boolean {
        val actual = Base64.getDecoder().decode(hash(password, salt, iterations))
        val expected = runCatching { Base64.getDecoder().decode(expectedHash) }.getOrNull()
            ?: return false
        return MessageDigest.isEqual(actual, expected)
    }
}

/** Immutable credential record persisted (encrypted) by the Android Keystore store. */
data class ConsoleCredentialsState(
    val username: String,
    val passwordHash: String,
    val salt: String,
    val iterations: Int,
    val mustChange: Boolean,
)
