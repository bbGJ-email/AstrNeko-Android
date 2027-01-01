package org.astrbot.mobile.web

import android.content.Context

/**
 * Owns the single [WebConsoleServer] instance for the process.
 *
 * The console is bound from `Application.onCreate`, but a failed bind (for
 * example port 6200 already taken) must stay retryable and the whole process
 * must be able to drop the listener again, so the instance lives here instead of
 * inside a temporary local.
 */
object WebConsoleController {
    private var server: WebConsoleServer? = null

    /** Starts or restarts the console; false when the port cannot be claimed. */
    @Synchronized
    fun start(context: Context): Boolean {
        val appContext = context.applicationContext
        val existing = server
        if (existing != null && WebConsoleStatus.state.value.running) return true
        val instance = existing ?: WebConsoleServer(appContext).also { server = it }
        return instance.start()
    }

    /** Drops the listener; the next [start] rebinds it. */
    @Synchronized
    fun stop() {
        server?.stop()
        server = null
    }

    /** Retries binding after a failure without restarting the process. */
    @Synchronized
    fun restart(context: Context): Boolean {
        server?.stop()
        server = null
        return start(context)
    }
}
