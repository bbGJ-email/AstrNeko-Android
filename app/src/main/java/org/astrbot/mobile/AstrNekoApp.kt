package org.astrbot.mobile

import android.app.Application
import org.astrbot.mobile.web.WebConsoleServer

/**
 * Starts the bundled web console as soon as the app process exists so the
 * dual-end dashboard is reachable from the phone browser.
 *
 * The phone is the only host: the bundled AstrBot userspace and the QQ protocol
 * bridge both run in this process, so the page never configures a remote server.
 */
class AstrNekoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WebConsoleServer(this).start()
    }
}
