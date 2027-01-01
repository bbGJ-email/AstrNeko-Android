package org.astrbot.mobile

import android.app.Application
import org.astrbot.mobile.runtime.RuntimeState
import org.astrbot.mobile.runtime.ServerSettingsStore
import org.astrbot.mobile.web.WebConsoleServer

/**
 * Starts the bundled web console as soon as the app process exists so the
 * dashboard URL is reachable from the phone browser, and seeds the saved
 * run mode / server settings before the foreground service is started.
 */
class AstrNekoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val store = ServerSettingsStore(this)
        RuntimeState.update { it.copy(runMode = store.loadRunMode(), server = store.load()) }
        WebConsoleServer(this).start()
    }
}
