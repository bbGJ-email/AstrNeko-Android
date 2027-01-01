package org.astrbot.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.runtime.RuntimeState
import org.astrbot.mobile.runtime.ServerAddress
import org.astrbot.mobile.runtime.ServerSettings
import org.astrbot.mobile.ui.AstrNekoTheme
import org.astrbot.mobile.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        setContent {
            val systemDark = isSystemInDarkTheme()
            var darkTheme by rememberSaveable { mutableStateOf(systemDark) }
            AstrNekoTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen(
                        darkTheme = darkTheme,
                        onToggleTheme = { darkTheme = !darkTheme },
                        onStart = { RuntimeService.start(this) },
                        onStop = { RuntimeService.stop(this) },
                        onPanelSelect = { panel -> RuntimeState.update { it.copy(selectedPanel = panel) } },
                        onRunModeSelect = { mode -> RuntimeService.selectRunMode(this, mode) },
                        onSaveServer = { settings -> RuntimeService.saveServer(this, settings) },
                        onOpenDashboard = { settings -> openDashboard(settings) },
                        onProtocolSelect = { version -> RuntimeService.selectProtocol(this, version) },
                        onLogin = { uin, password -> RuntimeService.login(this, uin, password) },
                    )
                }
            }
        }
    }

    private fun openDashboard(settings: ServerSettings) {
        val url = ServerAddress.dashboardUrl(settings)
        val opened = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.isSuccess
        if (!opened) {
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
}
