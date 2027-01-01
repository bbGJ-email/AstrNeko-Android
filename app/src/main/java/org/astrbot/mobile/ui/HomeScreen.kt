package org.astrbot.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.astrbot.mobile.runtime.AuthPrompt
import org.astrbot.mobile.runtime.AuthPromptBroker
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RunMode
import org.astrbot.mobile.runtime.RuntimePanel
import org.astrbot.mobile.runtime.RuntimeSnapshot
import org.astrbot.mobile.runtime.RuntimeState
import org.astrbot.mobile.runtime.ServerAddress
import org.astrbot.mobile.runtime.ServerSettings
import org.astrbot.mobile.web.WebConsoleState

/**
 * Single screen that mirrors the Nekolux-Reborn web shell: header, dual-end
 * switcher (AstrBot / 协议端) and grouped cards for every control.
 */
@Composable
fun HomeScreen(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPanelSelect: (RuntimePanel) -> Unit,
    onRunModeSelect: (RunMode) -> Unit,
    onSaveServer: (ServerSettings) -> Unit,
    onOpenDashboard: (ServerSettings) -> Unit,
    onOpenConsole: (String) -> Unit,
    console: WebConsoleState,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onLogin: (Long, String) -> Unit,
) {
    val snapshot by RuntimeState.snapshot.collectAsState()
    val authPrompt by AuthPromptBroker.prompt.collectAsState()

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(darkTheme = darkTheme, onToggleTheme = onToggleTheme)
            EndSwitcher(selected = snapshot.selectedPanel, onSelect = onPanelSelect)
            StatusRow(snapshot)
            ConsoleCard(console = console, onOpenConsole = onOpenConsole)

            when (snapshot.selectedPanel) {
                RuntimePanel.ASTRBOT -> AstrBotPanel(
                    snapshot = snapshot,
                    onRunModeSelect = onRunModeSelect,
                    onSaveServer = onSaveServer,
                    onOpenDashboard = onOpenDashboard,
                )
                RuntimePanel.PROTOCOL -> ProtocolPanel(
                    snapshot = snapshot,
                    onProtocolSelect = onProtocolSelect,
                    onLogin = onLogin,
                )
            }

            DetailCard(snapshot.detail)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onStart,
                    enabled = !snapshot.serviceRunning,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Text("启动值守")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = snapshot.serviceRunning,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("停止服务")
                }
            }

            Text(
                "OneBot 服务仅监听手机回环地址；QQ 会话与服务器访问令牌由 Android Keystore 加密保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun Header(darkTheme: Boolean, onToggleTheme: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "N",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "AstrNeko",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "AstrBot 控制台 · QQ 协议端",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(999.dp))
                .clickable(onClick = onToggleTheme)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                if (darkTheme) "浅色" else "深色",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EndSwitcher(selected: RuntimePanel, onSelect: (RuntimePanel) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RuntimePanel.entries.forEach { panel ->
            val active = panel == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    )
                    .clickable { onSelect(panel) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (panel == RuntimePanel.ASTRBOT) "AstrBot" else "协议端",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun ConsoleCard(console: WebConsoleState, onOpenConsole: (String) -> Unit) {
    PanelCard(
        title = "Web 控制台",
        subtitle = "用手机浏览器打开下面的网址，即可在网页里切换 AstrBot / 协议端。",
    ) {
        Text(
            text = when {
                console.running -> console.url
                console.error != null -> "控制台启动失败：${console.error}"
                else -> "控制台未启动"
            },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (console.running) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.error
            },
        )
        OutlinedButton(
            onClick = { onOpenConsole(console.url) },
            enabled = console.running,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("在浏览器打开控制台")
        }
    }
}

@Composable
private fun StatusRow(snapshot: RuntimeSnapshot) {
    val palette = LocalAstrNekoPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusChip(
            title = "值守",
            value = if (snapshot.serviceRunning) "运行中" else "已停止",
            tone = if (snapshot.serviceRunning) palette.success else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        StatusChip(
            title = "AstrBot",
            value = snapshot.astrBot.shortLabel(),
            tone = snapshot.astrBot.tone(palette),
            modifier = Modifier.weight(1f),
        )
        StatusChip(
            title = "协议端",
            value = snapshot.qqProtocol.shortLabel(),
            tone = snapshot.qqProtocol.tone(palette),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatusChip(title: String, value: String, tone: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(tone),
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun AstrBotPanel(
    snapshot: RuntimeSnapshot,
    onRunModeSelect: (RunMode) -> Unit,
    onSaveServer: (ServerSettings) -> Unit,
    onOpenDashboard: (ServerSettings) -> Unit,
) {
    PanelCard(
        title = "运行位置",
        subtitle = "本地运行使用内置 userspace；服务器模式把 AstrBot 放在你自己的服务器上，手机只负责 QQ 协议端。",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeOption(
                title = "本地运行",
                description = "APK 内置 AstrBot",
                selected = snapshot.runMode == RunMode.LOCAL,
                onClick = { onRunModeSelect(RunMode.LOCAL) },
                modifier = Modifier.weight(1f),
            )
            ModeOption(
                title = "服务器",
                description = "连接远程 AstrBot",
                selected = snapshot.runMode == RunMode.REMOTE,
                onClick = { onRunModeSelect(RunMode.REMOTE) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (snapshot.runMode == RunMode.REMOTE) {
        ServerCard(
            server = snapshot.server,
            onSaveServer = onSaveServer,
            onOpenDashboard = onOpenDashboard,
        )
    } else {
        PanelCard(
            title = "本地 AstrBot",
            subtitle = if (snapshot.astrBot == ComponentState.READY) {
                "内置 userspace 已启动，进程退出后会自动拉起。"
            } else {
                "内置 userspace 尚未就绪；协议端仍可独立运行，也可以切换到服务器模式。"
            },
        ) {
            Text(
                "OneBot 反向 WebSocket：ws://127.0.0.1:6198/ws",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ServerCard(
    server: ServerSettings,
    onSaveServer: (ServerSettings) -> Unit,
    onOpenDashboard: (ServerSettings) -> Unit,
) {
    var host by remember(server.host) { mutableStateOf(server.host) }
    var oneBotPort by remember(server.port) { mutableStateOf(server.port.toString()) }
    var dashboardPort by remember(server.dashboardPort) { mutableStateOf(server.dashboardPort.toString()) }
    var token by remember(server.token) { mutableStateOf(server.token) }
    var error by remember { mutableStateOf<String?>(null) }

    PanelCard(
        title = "AstrBot 服务器",
        subtitle = "在服务器上开启 aiocqhttp 适配器并允许手机访问其反向 WebSocket 端口。",
    ) {
        Field(
            value = host,
            onValueChange = { host = it },
            label = "服务器地址",
            placeholder = "1.2.3.4 或 bot.example.com",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(
                value = oneBotPort,
                onValueChange = { oneBotPort = it.filter(Char::isDigit) },
                label = "OneBot 端口",
                placeholder = "6198",
                numeric = true,
                modifier = Modifier.weight(1f),
            )
            Field(
                value = dashboardPort,
                onValueChange = { dashboardPort = it.filter(Char::isDigit) },
                label = "面板端口",
                placeholder = "6185",
                numeric = true,
                modifier = Modifier.weight(1f),
            )
        }
        Field(
            value = token,
            onValueChange = { token = it },
            label = "访问令牌（可选）",
            placeholder = "aiocqhttp access token",
            secret = true,
        )

        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Button(
            onClick = {
                val parsed = ServerAddress.parse(host, oneBotPort, dashboardPort, token)
                if (parsed == null) {
                    error = "服务器地址无效，请填写主机名或 IP，例如 1.2.3.4"
                } else {
                    error = null
                    onSaveServer(parsed)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("保存并连接")
        }
        OutlinedButton(
            onClick = { onOpenDashboard(server) },
            enabled = server.isConfigured,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("在浏览器打开 AstrBot 面板")
        }

        if (server.isConfigured) {
            Text(
                ServerAddress.oneBotWebSocketUrl(server),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProtocolPanel(
    snapshot: RuntimeSnapshot,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onLogin: (Long, String) -> Unit,
) {
    var uin by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    PanelCard(
        title = "协议端",
        subtitle = "同一时间只有一个 OneBot 方言处理 QQ 消息，切换后服务会自动重配。",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProtocolVersion.entries.forEach { version ->
                val active = snapshot.protocolVersion == version
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(10.dp),
                        )
                        .background(
                            if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        )
                        .clickable { onProtocolSelect(version) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        version.label(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
        Text(
            snapshot.protocolVersion.endpoint(),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    PanelCard(
        title = "QQ 登录",
        subtitle = "凭据只保存在本机 Keystore；验证码与短信回调会以弹窗形式出现。",
    ) {
        Field(
            value = uin,
            onValueChange = { uin = it.filter(Char::isDigit) },
            label = "QQ 号",
            placeholder = "10001",
            numeric = true,
        )
        Field(
            value = password,
            onValueChange = { password = it },
            label = "QQ 密码",
            placeholder = "••••••",
            secret = true,
        )
        Button(
            onClick = { onLogin(uin.toLong(), password) },
            enabled = uin.toLongOrNull()?.let { it > 0 } == true && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("登录 QQ")
        }
    }
}

@Composable
private fun PanelCard(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun ModeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(10.dp),
            )
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Text(
            description,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    numeric: Boolean = false,
    secret: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    )
}

@Composable
private fun DetailCard(detail: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "运行详情",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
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

private fun ComponentState.shortLabel(): String = when (this) {
    ComponentState.STOPPED -> "已停止"
    ComponentState.STARTING -> "连接中"
    ComponentState.READY -> "已就绪"
    ComponentState.DEGRADED -> "部分可用"
    ComponentState.FAILED -> "失败"
}

private fun ComponentState.tone(palette: AstrNekoPalette): Color = when (this) {
    ComponentState.READY -> palette.success
    ComponentState.STARTING -> palette.warning
    ComponentState.DEGRADED -> palette.warning
    ComponentState.FAILED -> palette.destructive
    ComponentState.STOPPED -> palette.destructive
}

private fun ProtocolVersion.label(): String = when (this) {
    ProtocolVersion.ONEBOT_11 -> "OneBot 11"
    ProtocolVersion.ONEBOT_12 -> "OneBot 12"
}

private fun ProtocolVersion.endpoint(): String = when (this) {
    ProtocolVersion.ONEBOT_11 -> "ws://127.0.0.1:6199/ws"
    ProtocolVersion.ONEBOT_12 -> "ws://127.0.0.1:6199/onebot/v12"
}
