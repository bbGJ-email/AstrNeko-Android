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
 * data directory. Keeping that file around would leave a plaintext password on
 * disk until the operator rotates it, so the first read imports it into
 * [DashboardBootstrapStore] (AES/GCM, Android Keystore) and deletes the
 * plaintext immediately; every later read comes from the sealed copy.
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
    class Available(
        val username: String,
        val password: String,
        /** True when the runtime config could not tell us whether rotation happened. */
        val rotationUnverified: Boolean = false,
    ) : DashboardCredential {
        override fun toString(): String =
            "DashboardCredential.Available(username=$username, password=***, " +
                "rotationUnverified=$rotationUnverified)"
    }

    /** The credential exists but could not be read, parsed or removed. */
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
     * Pending rotation: the plaintext file is imported into the Keystore-sealed
     * store on first read and deleted right away. Rotated: both the file and the
     * sealed copy are removed so no credential outlives its rotation.
     */
    fun read(context: Context): DashboardCredential {
        val app = context.applicationContext
        val dataDir = File(app.filesDir, DATA_DIR)
        val store = DashboardBootstrapStore(app)
        val rotation = rotationState(dataDir)
        if (rotation == RotationState.COMPLETED) {
            val cleared = delete(dataDir) and store.clear()
            return if (cleared) {
                DashboardCredential.Missing
            } else {
                Log.w(TAG, "Rotation finished but a local credential copy survived")
                DashboardCredential.Unreadable("已改密，但本机口令副本清理失败，请手动清理")
            }
        }
        importPlaintext(dataDir, store)?.let { return it }
        val stored = store.load() ?: return DashboardCredential.Missing
        return DashboardCredential.Available(
            username = stored.username,
            password = stored.password,
            rotationUnverified = rotation == RotationState.UNKNOWN,
        )
    }

    /** Explicit cleanup; true when nothing is left on disk or in the sealed store. */
    fun clear(context: Context): Boolean {
        val app = context.applicationContext
        return delete(File(app.filesDir, DATA_DIR)) and DashboardBootstrapStore(app).clear()
    }

    /**
     * Startup sweep for upgrades and crashes: a rotated dashboard must not keep a
     * plaintext or sealed credential around. Returns true when nothing is left.
     */
    fun clearIfRotated(context: Context): Boolean {
        val app = context.applicationContext
        val dataDir = File(app.filesDir, DATA_DIR)
        if (rotationState(dataDir) != RotationState.COMPLETED) return false
        return delete(dataDir) and DashboardBootstrapStore(app).clear()
    }

    /**
     * Imports the runtime's plaintext file exactly once: the sealed copy is written
     * before the file is deleted, so a failed write never loses the credential.
     * Returns a problem to surface, or null when there was nothing to import.
     */
    private fun importPlaintext(
        dataDir: File,
        store: DashboardBootstrapStore,
    ): DashboardCredential.Unreadable? {
        val file = File(dataDir, FILE_NAME)
        val lines = try {
            if (!file.isFile) return null
            file.readLines()
        } catch (e: FileNotFoundException) {
            return null
        } catch (e: IOException) {
            return DashboardCredential.Unreadable(e.message ?: "无法读取口令文件")
        }
        val username = lines.getOrNull(0).orEmpty().trim()
        val password = lines.getOrNull(1).orEmpty().trim()
        if (username.isEmpty() || password.isEmpty()) {
            return DashboardCredential.Unreadable("口令文件内容不完整")
        }
        store.save(StoredDashboardCredential(username, password))
        if (!file.delete()) {
            Log.w(TAG, "Imported the bootstrap credential but the plaintext file survived")
        }
        return null
    }

    private fun delete(dataDir: File): Boolean {
        val file = File(dataDir, FILE_NAME)
        return !file.exists() || file.delete()
    }

    /**
     * The runtime flips `password_change_required` to false once the operator
     * rotated the password, and a config that no longer carries the key is the
     * same state, so both count as finished. An unreadable config yields
     * [RotationState.UNKNOWN] instead of a silent "not rotated": the caller still
     * shows the credential but warns that it may already be stale.
     */
    private fun rotationState(dataDir: File): RotationState {
        val config = File(dataDir, CONFIG_NAME)
        if (!config.isFile) return RotationState.PENDING
        val dashboard = try {
            JSONObject(config.readText()).optJSONObject("dashboard")
        } catch (e: JSONException) {
            Log.w(TAG, "Cannot parse $CONFIG_NAME, rotation state unknown: ${e.message}")
            return RotationState.UNKNOWN
        } catch (e: IOException) {
            Log.w(TAG, "Cannot read $CONFIG_NAME, rotation state unknown: ${e.message}")
            return RotationState.UNKNOWN
        } ?: return RotationState.PENDING
        return if (dashboard.optBoolean("password_change_required", false)) {
            RotationState.PENDING
        } else {
            RotationState.COMPLETED
        }
    }

    private enum class RotationState { PENDING, COMPLETED, UNKNOWN }
}
