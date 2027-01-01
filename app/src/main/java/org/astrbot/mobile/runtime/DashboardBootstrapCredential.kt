package org.astrbot.mobile.runtime

import android.content.Context
import java.io.File

/**
 * Reads the one-time AstrBot dashboard credential.
 *
 * The bundled AstrBot generates a random password on its first launch and
 * publishes it to `data/dashboard_initial_password.txt` inside the app-private
 * data directory. Nothing else on the device can read that directory, so the
 * console shows the credential here instead of shipping a shared default
 * password. The file is deleted as soon as the operator rotates the account.
 */
object DashboardBootstrapCredential {
    private const val FILE_NAME = "dashboard_initial_password.txt"
    private const val DATA_DIR = "astrbot/data"

    fun read(context: Context): Pair<String, String>? {
        val file = File(context.applicationContext.filesDir, "$DATA_DIR/$FILE_NAME")
        val lines = runCatching { file.readLines() }.getOrNull() ?: return null
        val username = lines.getOrNull(0)?.trim().orEmpty()
        val password = lines.getOrNull(1)?.trim().orEmpty()
        if (username.isEmpty() || password.isEmpty()) return null
        return username to password
    }
}
