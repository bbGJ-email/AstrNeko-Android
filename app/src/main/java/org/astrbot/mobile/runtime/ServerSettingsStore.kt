package org.astrbot.mobile.runtime

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists the remote AstrBot connection and the selected [RunMode].
 *
 * The access token is encrypted with an Android Keystore AES key (same scheme as
 * [SessionVault]) because the dashboard token grants full control over the bot.
 */
class ServerSettingsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun load(): ServerSettings {
        val host = preferences.getString(KEY_HOST, "").orEmpty()
        if (host.isBlank()) return ServerSettings()
        return ServerSettings(
            host = host,
            port = preferences.getInt(KEY_PORT, ServerSettings.DEFAULT_ONEBOT_PORT),
            dashboardPort = preferences.getInt(KEY_DASHBOARD_PORT, ServerSettings.DEFAULT_DASHBOARD_PORT),
            token = readToken(),
        )
    }

    @Synchronized
    fun save(settings: ServerSettings) {
        preferences.edit()
            .putString(KEY_HOST, settings.host)
            .putInt(KEY_PORT, settings.port)
            .putInt(KEY_DASHBOARD_PORT, settings.dashboardPort)
            .putString(KEY_TOKEN, writeToken(settings.token))
            .apply()
    }

    fun loadRunMode(): RunMode =
        if (preferences.getString(KEY_RUN_MODE, null) == RunMode.REMOTE.name) RunMode.REMOTE else RunMode.LOCAL

    fun saveRunMode(mode: RunMode) {
        preferences.edit().putString(KEY_RUN_MODE, mode.name).apply()
    }

    private fun readToken(): String {
        val packed = preferences.getString(KEY_TOKEN, null)
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
            ?: return ""
        if (packed.size <= GCM_IV_BYTES) return ""
        val key = runCatching { getOrCreateKey() }.getOrNull() ?: return ""
        return runCatching {
            val iv = packed.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = packed.copyOfRange(GCM_IV_BYTES, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    private fun writeToken(token: String): String {
        if (token.isBlank()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val packed = cipher.iv + cipher.doFinal(token.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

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
        const val PREFERENCES = "astrbot_server_settings"
        const val KEY_HOST = "server_host"
        const val KEY_PORT = "server_port"
        const val KEY_DASHBOARD_PORT = "server_dashboard_port"
        const val KEY_TOKEN = "server_token_ciphertext"
        const val KEY_RUN_MODE = "run_mode"
        const val KEY_ALIAS = "org.astrbot.mobile.server.v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
