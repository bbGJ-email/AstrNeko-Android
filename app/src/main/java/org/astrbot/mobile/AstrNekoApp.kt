package org.astrbot.mobile

import android.app.Application
import android.os.Build
import android.util.Log
import java.io.File
import org.astrbot.mobile.web.WebConsoleController

/**
 * Starts the bundled web console as soon as the app process exists so the
 * dual-end dashboard is reachable from the phone browser.
 *
 * The phone is the only host: the bundled AstrBot userspace and the QQ protocol
 * bridge both run in this process, so the page never configures a remote server.
 * Binding the console is optional, so [WebConsoleController] keeps the instance
 * retryable and only expected failures are swallowed; fatal errors still crash.
 */
class AstrNekoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Only the main process owns the listener, so a secondary process never
        // fights over port 6200 and never reports a bogus failed state.
        if (!isMainProcess()) return
        if (!WebConsoleController.start(this)) {
            Log.w(TAG, "Web console unavailable; the Compose console can retry")
        }
    }

    private fun isMainProcess(): Boolean {
        val current = currentProcessName() ?: return true
        return current == packageName
    }

    private fun currentProcessName(): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching { Application.getProcessName() }.getOrNull()
        }
        return runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ')
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val TAG = "AstrNekoApp"
    }
}
