package org.astrbot.mobile

import android.app.Application
import android.util.Log
import org.astrbot.mobile.web.WebConsoleServer
import org.astrbot.mobile.web.WebConsoleStatus

/**
 * Starts the bundled web console as soon as the app process exists so the
 * dual-end dashboard is reachable from the phone browser.
 *
 * The phone is the only host: the bundled AstrBot userspace and the QQ protocol
 * bridge both run in this process, so the page never configures a remote server.
 * Binding the console is optional, so a failure (for example port 6200 already
 * taken) must never take the whole process down: the console state is marked as
 * failed and the Compose console keeps working.
 */
class AstrNekoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val failure = runCatching { WebConsoleServer(this).start() }.exceptionOrNull()
        if (failure != null) {
            Log.w(TAG, "Unable to start web console: ${failure.message}")
            WebConsoleStatus.markFailed(failure.message)
        }
    }

    private companion object {
        const val TAG = "AstrNekoApp"
    }
}
