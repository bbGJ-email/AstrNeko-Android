package org.astrbot.mobile

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.astrbot.mobile.runtime.DashboardBootstrapCredential
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.ui.NekoluxConsoleApp

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 已轮换的仪表盘口令不该在升级/崩溃后继续以明文（或旧加密副本）留在本机。
        Thread { DashboardBootstrapCredential.clearIfRotated(applicationContext) }.start()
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
            )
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
