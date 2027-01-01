package org.astrbot.mobile.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * In-app WebView host for the locally served AstrBot dashboard.
 *
 * The page owns its own login and forced-account-change dialog. Restricting
 * navigation to localhost keeps third-party links out of the privileged web
 * view that holds the dashboard session token.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AstrBotWebDialog(url: String, darkTheme: Boolean, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (darkTheme) Color(0xFF121212) else Color(0xFFFEFEFE))
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (darkTheme) Color(0xFF1D1B22) else Color(0xFFF1EEF7))
                    .padding(horizontal = 12.dp)
                    .height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(14.dp)
                        .width(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (darkTheme) Color(0xFFC3A6F6) else Color(0xFF8561BD)),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "AstrBot 控制台",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (darkTheme) Color(0xFFF2F2F2) else Color(0xFF161616),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose) {
                    Text(
                        text = "关闭",
                        fontSize = 13.sp,
                        color = if (darkTheme) Color(0xFFC3A6F6) else Color(0xFF8561BD),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, if (darkTheme) Color(0xFF2C2833) else Color(0xFFE4E0EA), RoundedCornerShape(10.dp)),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    val target = request?.url?.host ?: return true
                                    return target != "127.0.0.1" && target != "localhost"
                                }
                            }
                            loadUrl(url)
                        }
                    },
                )
            }
        }
    }
}
