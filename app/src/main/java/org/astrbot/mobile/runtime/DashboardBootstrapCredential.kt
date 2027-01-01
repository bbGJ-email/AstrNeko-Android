package org.astrbot.mobile.runtime

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * One-time AstrBot dashboard credential, as published by the bundled runtime.
 *
 * The bundled AstrBot generates a random password on its first launch and
 * publishes it to `data/dashboard_initial_password.txt` inside the app-private
 * data directory. Nothing else on the device can read that directory, so the
 * console shows the credential here instead of shipping a shared default
 * password.
 */
sealed interface DashboardCredential {
    /** Nothing to show: never generated yet, or already rotated away. */
    object Missing : DashboardCredential

    /** The generated credential is still pending its forced rotation. */
    data class Available(val username: String, val password: String) : DashboardCredential

    /** The file exists but could not be read or parsed. */
    data class Unreadable(val reason: String) : DashboardCredential
}

object DashboardBootstrapCredential {
    private const val FILE_NAME = "dashboard_initial_password.txt"
    private const val DATA_DIR = "astrbot/data"
    private const val CONFIG_NAME = "cmd_config.json"

    /**
     * Blocking read; call it from `Dispatchers.IO`.
     *
     * Once the runtime records that the password was rotated, the plaintext file
     * is deleted from the app side as well so it cannot linger on disk.
     */
    fun read(context: Context): DashboardCredential {
        val dataDir = File(context.applicationContext.filesDir, DATA_DIR)
        if (rotationCompleted(dataDir)) {
            delete(dataDir)
            return DashboardCredential.Missing
        }
        val file = File(dataDir, FILE_NAME)
        return try {
            val lines = file.readLines()
            val username = lines.getOrNull(0).orEmpty().trimEnd('\r', '\n')
            val password = lines.getOrNull(1).orEmpty().trimEnd('\r', '\n')
            if (username.isBlank() || password.isBlank()) {
                DashboardCredential.Unreadable("口令文件内容不完整")
            } else {
                DashboardCredential.Available(username, password)
            }
        } catch (e: FileNotFoundException) {
            DashboardCredential.Missing
        } catch (e: IOException) {
            DashboardCredential.Unreadable(e.message ?: "无法读取口令文件")
        }
    }

    /** Explicit cleanup; true when nothing is left on disk. */
    fun clear(context: Context): Boolean =
        delete(File(context.applicationContext.filesDir, DATA_DIR))

    private fun delete(dataDir: File): Boolean {
        val file = File(dataDir, FILE_NAME)
        return !file.exists() || file.delete()
    }

    /** The runtime drops this flag as soon as the operator rotates the password. */
    private fun rotationCompleted(dataDir: File): Boolean {
        val config = File(dataDir, CONFIG_NAME)
        if (!config.isFile) return false
        return try {
            val dashboard = JSONObject(config.readText()).optJSONObject("dashboard") ?: return false
            dashboard.has("password_change_required") &&
                !dashboard.optBoolean("password_change_required", true)
        } catch (e: Exception) {
            false
        }
    }
}
