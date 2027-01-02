package org.astrbot.mobile.runtime

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keystore-sealed copy of the one-time AstrBot dashboard credential.
 *
 * The bundled runtime publishes the generated password as a plaintext file, which
 * would stay readable on disk until the operator rotates it (root, forensic
 * images, or a crash between rotation and cleanup). The app therefore imports the
 * file once, stores it under an AES/GCM key held by Android Keystore, and deletes
 * the plaintext immediately. The envelope only lives as long as the forced
 * rotation is pending.
 */
class StoredDashboardCredential(
    val username: String,
    val password: String,
) {
    /** Deliberately not a data class: a generated `toString()` would leak the password. */
    override fun toString(): String =
        "StoredDashboardCredential(username=$username, password=***)"
}

/** AES/GCM envelope for [StoredDashboardCredential], backed by Android Keystore. */
class DashboardBootstrapStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /** Returns the sealed credential, or null when absent/unreadable. */
    @Synchronized
    fun load(): StoredDashboardCredential? {
        val blob = preferences.getString(BLOB, null) ?: return null
        val json = open(blob)
        if (json == null) {
            // Keystore key was reset (restore on another device, cleared credentials):
            // drop the unusable ciphertext instead of failing forever.
            clear()
            return null
        }
        val username = json.optString("username").trim()
        val password = json.optString("password").trim()
        if (username.isEmpty() || password.isEmpty()) {
            clear()
            return null
        }
        return StoredDashboardCredential(username, password)
    }

    @Synchronized
    fun save(credential: StoredDashboardCredential) {
        val json = JSONObject()
            .put("username", credential.username)
            .put("password", credential.password)
        preferences.edit().putString(BLOB, seal(json.toString())).apply()
    }

    /** True when nothing is left in the sealed store. */
    @Synchronized
    fun clear(): Boolean {
        if (!preferences.contains(BLOB)) return true
        preferences.edit().remove(BLOB).apply()
        return !preferences.contains(BLOB)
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
        JSONObject(String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8))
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
        const val PREFERENCES = "dashboard_bootstrap_v1"
        const val BLOB = "credential_ciphertext"
        const val KEY_ALIAS = "org.astrbot.mobile.dashboard.v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
