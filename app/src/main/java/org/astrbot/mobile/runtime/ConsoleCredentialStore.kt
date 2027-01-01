package org.astrbot.mobile.runtime

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Local access credentials for the protocol console.
 *
 * The record is sealed with an AES/GCM key held by Android Keystore. Only the
 * derived password hash is stored inside the encrypted envelope, never the
 * plaintext bootstrap or replacement password. A fresh install starts with the
 * documented bootstrap pair (123456 / 123456) and a pending forced rotation.
 */
class ConsoleCredentialStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun loadOrCreate(): ConsoleCredentialsState {
        val stored = preferences.getString(BLOB, null)
        if (stored != null) {
            open(stored)?.let { json ->
                runCatching {
                    ConsoleCredentialsState(
                        username = json.getString("username"),
                        passwordHash = json.getString("passwordHash"),
                        salt = json.getString("salt"),
                        iterations = json.optInt("iterations", ConsoleAccountRules.HASH_ITERATIONS),
                        mustChange = json.getBoolean("mustChange"),
                    )
                }.getOrNull()?.let { return it }
            }
        }
        return createInitial()
    }

    @Synchronized
    fun verify(username: String, password: String): Boolean {
        val state = loadOrCreate()
        if (state.username != username.trim()) return false
        return runCatching {
            ConsolePasswordHasher.verify(
                password = password,
                salt = Base64.getDecoder().decode(state.salt),
                iterations = state.iterations,
                expectedHash = state.passwordHash,
            )
        }.getOrDefault(false)
    }

    @Synchronized
    fun changeCredentials(currentPassword: String, newUsername: String, newPassword: String): ConsoleCredentialsState {
        val state = loadOrCreate()
        check(verify(state.username, currentPassword)) { "当前密码不正确" }
        val usernameError = ConsoleAccountRules.validateNewUsername(newUsername, state.username)
        require(usernameError == null) { usernameError ?: "" }
        val passwordError = ConsoleAccountRules.validateNewPassword(newPassword)
        require(passwordError == null) { passwordError ?: "" }

        val salt = ByteArray(ConsoleAccountRules.SALT_BYTES).also { random -> SecureRandom().nextBytes(random) }
        val next = ConsoleCredentialsState(
            username = newUsername.trim(),
            passwordHash = ConsolePasswordHasher.hash(newPassword, salt, ConsoleAccountRules.HASH_ITERATIONS),
            salt = Base64.getEncoder().encodeToString(salt),
            iterations = ConsoleAccountRules.HASH_ITERATIONS,
            mustChange = false,
        )
        persist(next)
        return next
    }

    private fun createInitial(): ConsoleCredentialsState {
        val salt = ByteArray(ConsoleAccountRules.SALT_BYTES).also { random -> SecureRandom().nextBytes(random) }
        val initial = ConsoleCredentialsState(
            username = ConsoleAccountRules.DEFAULT_USERNAME,
            passwordHash = ConsolePasswordHasher.hash(
                ConsoleAccountRules.DEFAULT_PASSWORD,
                salt,
                ConsoleAccountRules.HASH_ITERATIONS,
            ),
            salt = Base64.getEncoder().encodeToString(salt),
            iterations = ConsoleAccountRules.HASH_ITERATIONS,
            mustChange = true,
        )
        persist(initial)
        return initial
    }

    private fun persist(state: ConsoleCredentialsState) {
        val json = JSONObject()
            .put("username", state.username)
            .put("passwordHash", state.passwordHash)
            .put("salt", state.salt)
            .put("iterations", state.iterations)
            .put("mustChange", state.mustChange)
        preferences.edit().putString(BLOB, seal(json.toString())).apply()
    }

    private fun seal(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv + ciphertext)
    }

    private fun open(blob: String): JSONObject? = runCatching {
        val packed = Base64.getDecoder().decode(blob)
        if (packed.size <= GCM_IV_BYTES) return null
        val iv = packed.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = packed.copyOfRange(GCM_IV_BYTES, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        JSONObject(plaintext)
    }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFERENCES = "console_credentials_v1"
        const val BLOB = "credentials_ciphertext"
        const val KEY_ALIAS = "org.astrbot.mobile.console.v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
