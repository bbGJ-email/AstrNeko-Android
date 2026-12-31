package org.astrbot.mobile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.ContextCompat
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.AuthPrompt
import org.astrbot.mobile.runtime.AuthPromptBroker
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimePanel
import org.astrbot.mobile.runtime.RuntimeService
import org.astrbot.mobile.runtime.RuntimeState

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RuntimeHome(
                        onStart = { RuntimeService.start(this) },
                        onStop = { RuntimeService.stop(this) },
                        onProtocolSelect = { version -> RuntimeService.selectProtocol(this, version) },
                        onLogin = { uin, password -> RuntimeService.login(this, uin, password) },
                    )
                }
            }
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

@Composable
private fun RuntimeHome(
    onStart: () -> Unit,
    onStop: () -> Unit,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onLogin: (Long, String) -> Unit,
) {
    val snapshot by RuntimeState.snapshot.collectAsState()
    val authPrompt by AuthPromptBroker.prompt.collectAsState()
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("AstrBot Mobile", style = MaterialTheme.typography.headlineMedium)
            Text("本机 QQ 协议 · AstrBot · OneBot 11/12")

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val panels = listOf(RuntimePanel.ASTRBOT, RuntimePanel.PROTOCOL)
                panels.forEachIndexed { index, panel ->
                    SegmentedButton(
                        selected = snapshot.selectedPanel == panel,
                        onClick = {
                            RuntimeState.update { it.copy(selectedPanel = panel) }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, panels.size),
                    ) {
                        Text(if (panel == RuntimePanel.ASTRBOT) "AstrBot" else "协议端")
                    }
                }
            }

            StatusCard("后台服务", if (snapshot.serviceRunning) "运行中" else "已停止")
            StatusCard("AstrBot", snapshot.astrBot.label())
            StatusCard("QQ 协议端", snapshot.qqProtocol.label())
            Text(snapshot.detail, style = MaterialTheme.typography.bodyMedium)

            if (snapshot.selectedPanel == RuntimePanel.ASTRBOT) {
                AstrBotPanel(snapshot.astrBot)
            } else {
                ProtocolPanel(
                    selected = snapshot.protocolVersion,
                    onSelect = onProtocolSelect,
                    onLogin = onLogin,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onStart, enabled = !snapshot.serviceRunning) {
                    Text("启动值守")
                }
                OutlinedButton(onClick = onStop, enabled = snapshot.serviceRunning) {
                    Text("停止服务")
                }
            }

            Text(
                "OneBot 服务仅监听本机回环地址；会话与登录凭据由 Android Keystore 加密保存。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    authPrompt?.let { prompt ->
        AuthPromptDialog(
            prompt = prompt,
            onSubmit = AuthPromptBroker::submit,
            onCancel = AuthPromptBroker::cancel,
        )
    }
}

@Composable
private fun AstrBotPanel(state: ComponentState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AstrBot 控制", style = MaterialTheme.typography.titleMedium)
            Text(
                if (state == ComponentState.READY) {
                    "AstrBot userspace 已启动，服务会在进程退出后自动拉起。"
                } else {
                    "AstrBot userspace 未随当前开发包安装；OneBot 协议端仍可独立运行。"
                },
            )
        }
    }
}

@Composable
private fun ProtocolPanel(
    selected: ProtocolVersion,
    onSelect: (ProtocolVersion) -> Unit,
    onLogin: (Long, String) -> Unit,
) {
    var uin by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("协议端设置", style = MaterialTheme.typography.titleMedium)
            Text("通过下方开关选择唯一活动协议，避免两个适配器同时处理同一条 QQ 消息。")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProtocolVersion.entries.forEach { version ->
                    if (selected == version) {
                        Button(onClick = { onSelect(version) }) { Text(version.label()) }
                    } else {
                        OutlinedButton(onClick = { onSelect(version) }) { Text(version.label()) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = uin,
                onValueChange = { value -> uin = value.filter(Char::isDigit) },
                label = { Text("QQ 号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("QQ 密码") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onLogin(uin.toLong(), password) },
                enabled = uin.toLongOrNull()?.let { it > 0 } == true && password.isNotBlank(),
            ) {
                Text("登录 QQ")
            }
        }
    }
}

@Composable
private fun AuthPromptDialog(
    prompt: AuthPrompt,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var response by remember(prompt) { mutableStateOf("") }
    val title = when (prompt) {
        is AuthPrompt.Captcha -> "QQ 验证码"
        is AuthPrompt.SmsCode -> "短信验证码"
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (prompt) {
                    is AuthPrompt.Captcha -> Text("打开以下地址完成验证，然后粘贴返回的 Ticket：\n${prompt.url}")
                    is AuthPrompt.SmsCode -> Text(
                        "短信已发送至 ${prompt.countryCode} ${prompt.phone}。验证地址：\n${prompt.url}",
                    )
                }
                OutlinedTextField(
                    value = response,
                    onValueChange = { response = it },
                    label = { Text(if (prompt is AuthPrompt.Captcha) "Ticket" else "短信验证码") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(response) }, enabled = response.isNotBlank()) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}

@Composable
private fun StatusCard(title: String, value: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(1.dp))
            Text(value)
        }
    }
}

private fun ComponentState.label(): String = when (this) {
    ComponentState.STOPPED -> "已停止"
    ComponentState.STARTING -> "启动中"
    ComponentState.READY -> "已连接"
    ComponentState.DEGRADED -> "部分可用"
    ComponentState.FAILED -> "启动失败"
}

private fun ProtocolVersion.label(): String = when (this) {
    ProtocolVersion.ONEBOT_11 -> "OneBot 11"
    ProtocolVersion.ONEBOT_12 -> "OneBot 12"
}
