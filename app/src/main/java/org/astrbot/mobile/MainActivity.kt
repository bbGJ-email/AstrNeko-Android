package org.astrbot.mobile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.ui.NekoluxConsoleApp

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        val initialDarkTheme = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        setContent {
            NekoluxConsoleApp(
                initialDarkTheme = initialDarkTheme,
                onStart = { RuntimeService.start(this) },
                onStop = { RuntimeService.stop(this) },
                onProtocolSelect = { version -> RuntimeService.selectProtocol(this, version) },
                onLogin = { uin, password -> RuntimeService.login(this, uin, password) },
                onOpenConsole = { url -> openUrl(url) },
            )
        }
    }

    /**
     * Opens one of the app's own loopback pages in the system browser.
     *
     * Only `http`/`https` on a loopback host is accepted, so a bad value can never
     * launch an arbitrary intent or leak a local file, and only the missing
     * browser case is swallowed; anything else keeps its stack trace.
     */
    private fun openUrl(url: String) {
        if (url.isBlank()) return
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        if (uri == null) {
            Log.w(TAG, "Refusing to parse console URL")
            return
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        val isWeb = scheme == "http" || scheme == "https"
        if (!isWeb || host == null || host !in LOOPBACK_HOSTS) {
            Log.w(TAG, "Refusing to open non-loopback URL: scheme=$scheme host=$host")
            Toast.makeText(this, "只允许打开本机 http/https 地址", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No browser to open $url", e)
            Toast.makeText(this, "没有可用的浏览器打开 $url", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private companion object {
        const val TAG = "MainActivity"
        val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1")
    }
}
