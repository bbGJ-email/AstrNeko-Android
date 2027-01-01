package org.astrbot.mobile.web

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observable state of the bundled web console so the Compose UI can show its
 * URL and the per-launch access token.
 */
data class WebConsoleState(
    val running: Boolean = false,
    val url: String = "",
    val token: String = "",
    val error: String? = null,
)

object WebConsoleStatus {
    private val mutable = MutableStateFlow(WebConsoleState())
    val state: StateFlow<WebConsoleState> = mutable.asStateFlow()

    fun markRunning(url: String, token: String) {
        mutable.value = WebConsoleState(running = true, url = url, token = token, error = null)
    }

    fun markFailed(message: String?) {
        mutable.value = WebConsoleState(running = false, url = "", token = "", error = message)
    }
}
