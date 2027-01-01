package org.astrbot.mobile.runtime

import android.content.Context
import android.util.Log
import org.json.JSONException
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

    /**
     * The generated credential is still pending its forced rotation.
     *
     * Deliberately not a data class: the generated `toString()` would print the
     * password into any log, crash report or debug dump.
     */
    class Available(val username: String, val password: String) : DashboardCredential {
        override fun toString(): String =
            "DashboardCredential.Available(username=$username, password=***)"
    }

    /** The file exists but could not be read, parsed or removed. */
    class Unreadable(val reason: String) : DashboardCredential {
        override fun toString(): String = "DashboardCredential.Unreadable(reason=$reason)"
    }
}

object DashboardBootstrapCredential {
    private const val TAG = "DashboardCredential"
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
            return if (delete(dataDir)) {
                DashboardCredential.Missing
            } else {
                Log.w(TAG, "Rotation finished but the credential file is still on disk")
                DashboardCredential.Unreadable("已改密，但口令文件删除失败，请手动清理")
            }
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

    /**
     * The runtime flips `password_change_required` to false once the operator
     * rotated the password, and a config that no longer carries the key is the
     * same state, so both count as finished.
     */
    private fun rotationCompleted(dataDir: File): Boolean {
        val config = File(dataDir, CONFIG_NAME)
        if (!config.isFile) return false
        val dashboard = try {
            JSONObject(config.readText()).optJSONObject("dashboard")
        } catch (e: JSONException) {
            Log.w(TAG, "Cannot parse $CONFIG_NAME, keeping the pending credential: ${e.message}")
            return false
        } catch (e: IOException) {
            Log.w(TAG, "Cannot read $CONFIG_NAME, keeping the pending credential: ${e.message}")
            return false
        } ?: return false
        return !dashboard.optBoolean("password_change_required", false)
    }
}
