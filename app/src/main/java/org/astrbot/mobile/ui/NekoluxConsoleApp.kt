package org.astrbot.mobile.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.astrbot.mobile.runtime.AuthPrompt
import org.astrbot.mobile.runtime.AuthPromptBroker
import org.astrbot.mobile.runtime.ComponentState
import org.astrbot.mobile.runtime.ConsoleAccountRules
import org.astrbot.mobile.runtime.ConsoleCredentialStore
import org.astrbot.mobile.runtime.DashboardBootstrapCredential
import org.astrbot.mobile.runtime.DashboardCredential
import org.astrbot.mobile.runtime.ProtocolVersion
import org.astrbot.mobile.runtime.RuntimeSnapshot
import org.astrbot.mobile.runtime.RuntimeState
import org.astrbot.mobile.web.WebConsoleController
import org.astrbot.mobile.web.WebConsoleStatus

// 回环访问统一使用 localhost 主机名：network_security_config 的 <domain> 只支持主机名，
// 明文放行规则因此只对 localhost 生效。
private const val ASTRBOT_WEB_URL = "http://localhost:6185"
private const val WEB_CONSOLE_URL = "http://localhost:6200"
private const val ONEBOT_PUBLIC_HOST = "127.0.0.1:6199"
private const val ASTRBOT_ONEBOT_URL = "ws://127.0.0.1:6198/ws"

private enum class ConsoleTab(val label: String, val glyph: String) {
    OVERVIEW("概览", "◇"),
    ASTRBOT("AstrBot", "◈"),
    PROTOCOL("协议端", "⇄"),
}

private enum class BadgeTone { SUCCESS, WARNING, ERROR, PRIMARY, MUTED }
private enum class NekoButtonKind { PRIMARY, OUTLINE, GHOST }

/**
 * Root of the local console: protocol-side sign-in gate, Nekolux-styled shell
 * and the forced credential-rotation modal shown right after first entry.
 */
@Composable
fun NekoluxConsoleApp(
    initialDarkTheme: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onLogin: (Long, String) -> Unit,
    onOpenConsole: (String) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { ConsoleCredentialStore(context) }
    var signedIn by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var mustChange by rememberSaveable { mutableStateOf(false) }
    var manualChangeOpen by rememberSaveable { mutableStateOf(false) }
    var webConsoleOpen by rememberSaveable { mutableStateOf(false) }
    var darkTheme by rememberSaveable { mutableStateOf(initialDarkTheme) }
    val snapshot by RuntimeState.snapshot.collectAsState()
    val authPrompt by AuthPromptBroker.prompt.collectAsState()

    NekoluxTheme(darkTheme = darkTheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!signedIn) {
                ConsoleLoginScreen(
                    darkTheme = darkTheme,
                    onToggleTheme = { darkTheme = it },
                    onAuthenticate = { inputUsername, inputPassword ->
                        val verified = runCatching {
                            store.verify(inputUsername.trim(), inputPassword)
                        }.getOrDefault(false)
                        if (verified) {
                            val state = store.loadOrCreate()
                            username = state.username
                            mustChange = state.mustChange
                            signedIn = true
                            null
                        } else {
                            "用户名或密码错误"
                        }
                    },
                )
            } else {
                Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
                    Box(modifier = Modifier.fillMaxSize().padding(insets)) {
                        ConsoleShell(
                            snapshot = snapshot,
                            username = username,
                            darkTheme = darkTheme,
                            onToggleTheme = { darkTheme = it },
                            onSignOut = {
                                signedIn = false
                                username = ""
                                mustChange = false
                                manualChangeOpen = false
                            },
                            onChangeAccount = { manualChangeOpen = true },
                            onStart = onStart,
                            onStop = onStop,
                            onProtocolSelect = onProtocolSelect,
                            onQqLogin = onLogin,
                            onOpenWebConsole = { webConsoleOpen = true },
                            onOpenConsole = { onOpenConsole(WEB_CONSOLE_URL) },
                        )
                    }
                }
                if (webConsoleOpen) {
                    AstrBotWebDialog(
                        url = ASTRBOT_WEB_URL,
                        darkTheme = darkTheme,
                        onClose = { webConsoleOpen = false },
                    )
                }
                if (mustChange || manualChangeOpen) {
                    ChangeCredentialsDialog(
                        forced = mustChange,
                        currentUsername = username,
                        store = store,
                        onDismiss = { if (!mustChange) manualChangeOpen = false },
                        onChanged = { nextUsername ->
                            username = nextUsername
                            mustChange = false
                            manualChangeOpen = false
                            Toast.makeText(context, "账户与密码已更新", Toast.LENGTH_SHORT).show()
                        },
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
    }
}

@Composable
private fun ConsoleShell(
    snapshot: RuntimeSnapshot,
    username: String,
    darkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onChangeAccount: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onQqLogin: (Long, String) -> Unit,
    onOpenWebConsole: () -> Unit,
    onOpenConsole: () -> Unit,
) {
    var tabName by rememberSaveable { mutableStateOf(ConsoleTab.OVERVIEW.name) }
    val currentTab = ConsoleTab.valueOf(tabName)
    val wide = LocalConfiguration.current.screenWidthDp >= 760
    Row(modifier = Modifier.fillMaxSize()) {
        if (wide) {
            ConsoleSidebar(
                currentTab = currentTab,
                username = username,
                darkTheme = darkTheme,
                onSelect = { tabName = it.name },
                onSignOut = onSignOut,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            ConsoleTopbar(
                snapshot = snapshot,
                username = username,
                darkTheme = darkTheme,
                wide = wide,
                onToggleTheme = onToggleTheme,
                onSignOut = onSignOut,
            )
            if (!wide) {
                CompactTabs(current = currentTab, onSelect = { tabName = it.name })
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (wide) 24.dp else 16.dp,
                            vertical = if (wide) 20.dp else 14.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (currentTab) {
                        ConsoleTab.OVERVIEW -> OverviewPage(
                            snapshot = snapshot,
                            wide = wide,
                            onStart = onStart,
                            onStop = onStop,
                        )
                        ConsoleTab.ASTRBOT -> AstrBotPage(
                            snapshot = snapshot,
                            onStart = onStart,
                            onStop = onStop,
                            onOpenWebConsole = onOpenWebConsole,
                            onOpenConsole = onOpenConsole,
                        )
                        ConsoleTab.PROTOCOL -> ProtocolPage(
                            snapshot = snapshot,
                            username = username,
                            onProtocolSelect = onProtocolSelect,
                            onQqLogin = onQqLogin,
                            onChangeAccount = onChangeAccount,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleLoginScreen(
    darkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    onAuthenticate: (String, String) -> String?,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThemeToggle(darkTheme = darkTheme, onToggleTheme = onToggleTheme)
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandMark(size = 40.dp)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "AstrBot 控制台",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "输入本地账户以管理 AstrBot 与协议端。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            NekoCard(padding = 18.dp) {
                NekoField(
                    value = username,
                    onValueChange = { username = it; error = null },
                    label = "用户名",
                )
                Spacer(modifier = Modifier.height(12.dp))
                NekoField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = "密码",
                    password = true,
                )
                error?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = message, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(modifier = Modifier.height(16.dp))
                NekoButton(
                    text = "登录",
                    onClick = { error = onAuthenticate(username, password) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = username.isNotBlank() && password.isNotEmpty(),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "初始用户名与密码均为 123456，首次登录后需修改。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ConsoleSidebar(
    currentTab: ConsoleTab,
    username: String,
    darkTheme: Boolean,
    onSelect: (ConsoleTab) -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .fillMaxHeight()
            .background(if (darkTheme) Color(0xFF121212) else Color(0xFFF6F4F9))
            .padding(vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BrandMark(size = 28.dp)
            Column {
                Text(
                    text = "AstrBot 控制台",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "本地协议与运行时",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ConsoleTab.entries.forEach { item ->
                val active = item == currentTab
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = item.glyph,
                        fontSize = 15.sp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = item.label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                text = "已登录 $username",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "AstrBot Mobile 0.1.0 · 控制台",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            NekoButton(
                text = "退出登录",
                onClick = onSignOut,
                kind = NekoButtonKind.GHOST,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ConsoleTopbar(
    snapshot: RuntimeSnapshot,
    username: String,
    darkTheme: Boolean,
    wide: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    onSignOut: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (wide) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (snapshot.serviceRunning) stateColor(ComponentState.READY) else MaterialTheme.colorScheme.outline),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (snapshot.serviceRunning) "运行中" else "未运行",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = snapshot.detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            BrandMark(size = 24.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "AstrBot",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (snapshot.serviceRunning) stateColor(ComponentState.READY) else MaterialTheme.colorScheme.outline),
            )
            Spacer(modifier = Modifier.weight(1f))
        }
        ThemeToggle(darkTheme = darkTheme, onToggleTheme = onToggleTheme)
        if (wide) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = username,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        NekoButton(
            text = "退出",
            onClick = onSignOut,
            kind = NekoButtonKind.GHOST,
            modifier = Modifier.heightIn(min = 30.dp),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun ThemeToggle(darkTheme: Boolean, onToggleTheme: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThemeOption(label = "浅色", active = !darkTheme, onClick = { onToggleTheme(false) })
        ThemeOption(label = "深色", active = darkTheme, onClick = { onToggleTheme(true) })
    }
}

@Composable
private fun ThemeOption(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CompactTabs(current: ConsoleTab, onSelect: (ConsoleTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ConsoleTab.entries.forEach { item ->
            val active = item == current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BrandMark(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "N",
            fontSize = (size.value * 0.44f).sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun PageHeader(title: String, description: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = description,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NekoCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text = text,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun CardDescription(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NekoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    kind: NekoButtonKind = NekoButtonKind.PRIMARY,
) {
    val shape = RoundedCornerShape(8.dp)
    val padding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    when (kind) {
        NekoButtonKind.PRIMARY -> Button(
            onClick = onClick,
            modifier = modifier.height(38.dp),
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                focusedElevation = 0.dp,
                hoveredElevation = 0.dp,
                disabledElevation = 0.dp,
            ),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) { ButtonLabel(text) }
        NekoButtonKind.OUTLINE -> OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(38.dp),
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) { ButtonLabel(text) }
        NekoButtonKind.GHOST -> TextButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = 34.dp),
            enabled = enabled,
            shape = shape,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) { ButtonLabel(text) }
    }
}

@Composable
private fun ButtonLabel(text: String) {
    Text(text = text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

@Composable
private fun NekoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    password: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(text = label, fontSize = 13.sp) },
        placeholder = placeholder?.let { hint ->
            { Text(text = hint, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

@Composable
private fun StatTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    hint: String? = null,
    accent: Color? = null,
) {
    NekoCard(modifier = modifier.heightIn(min = 108.dp), padding = 15.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (accent != null) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accent))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = value,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hint != null) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = hint,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Badge(text: String, tone: BadgeTone) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val color = when (tone) {
        BadgeTone.SUCCESS -> if (dark) Color(0xFF4FD3A0) else Color(0xFF128A5A)
        BadgeTone.WARNING -> if (dark) Color(0xFFF3B01D) else Color(0xFF9A6B05)
        BadgeTone.ERROR -> MaterialTheme.colorScheme.error
        BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primary
        BadgeTone.MUTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1)
    }
}

@Composable
private fun stateColor(state: ComponentState): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (state) {
        ComponentState.READY -> if (dark) Color(0xFF4FD3A0) else Color(0xFF128A5A)
        ComponentState.STARTING, ComponentState.DEGRADED -> if (dark) Color(0xFFF3B01D) else Color(0xFF9A6B05)
        ComponentState.FAILED -> MaterialTheme.colorScheme.error
        ComponentState.STOPPED -> MaterialTheme.colorScheme.outline
    }
}

@Composable
private fun badgeTone(state: ComponentState): BadgeTone = when (state) {
    ComponentState.READY -> BadgeTone.SUCCESS
    ComponentState.STARTING, ComponentState.DEGRADED -> BadgeTone.WARNING
    ComponentState.FAILED -> BadgeTone.ERROR
    ComponentState.STOPPED -> BadgeTone.MUTED
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = value,
            fontSize = if (mono) 12.sp else 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.45f),
        )
    }
}

@Composable
private fun NoteBox(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun StatusHeader(title: String, state: ComponentState, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(stateColor(state)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Badge(text = state.label(), tone = badgeTone(state))
    }
}

@Composable
private fun OverviewPage(
    snapshot: RuntimeSnapshot,
    wide: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    PageHeader(title = "概览", description = "运行时状态、账号连接与快捷操作。")

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(
            modifier = Modifier.weight(1f),
            label = "后台服务",
            value = if (snapshot.serviceRunning) "运行中" else "已停止",
            hint = "前台值守",
            accent = if (snapshot.serviceRunning) stateColor(ComponentState.READY) else null,
        )
        StatTile(
            modifier = Modifier.weight(1f),
            label = "AstrBot",
            value = snapshot.astrBot.label(),
            hint = "userspace 监督",
            accent = stateColor(snapshot.astrBot),
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(
            modifier = Modifier.weight(1f),
            label = "QQ 协议端",
            value = snapshot.qqProtocol.label(),
            hint = snapshot.protocolVersion.label(),
            accent = stateColor(snapshot.qqProtocol),
        )
        StatTile(
            modifier = Modifier.weight(1f),
            label = "OneBot 端点",
            value = snapshot.protocolVersion.label(),
            hint = "$ONEBOT_PUBLIC_HOST · 仅本机回环",
            accent = MaterialTheme.colorScheme.primary,
        )
    }

    val accountCard: @Composable () -> Unit = {
        NekoCard {
            CardTitle("已连接账号")
            Spacer(modifier = Modifier.height(4.dp))
            CardDescription("来自本地 QQ 会话的实时状态快照。")
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(stateColor(snapshot.qqProtocol)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "本地 QQ 会话",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (snapshot.qqProtocol == ComponentState.READY) "已接入协议桥" else "等待登录或恢复会话",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Badge(text = snapshot.qqProtocol.label(), tone = badgeTone(snapshot.qqProtocol))
            }
            Spacer(modifier = Modifier.height(10.dp))
            InfoRow("协议方言", snapshot.protocolVersion.label())
            InfoRow("公开端点", endpointFor(snapshot.protocolVersion), mono = true)
        }
    }
    val runtimeCard: @Composable () -> Unit = {
        NekoCard {
            CardTitle("运行时")
            Spacer(modifier = Modifier.height(4.dp))
            CardDescription("本地服务与访问入口。")
            Spacer(modifier = Modifier.height(10.dp))
            InfoRow("AstrBot 网页", ASTRBOT_WEB_URL, mono = true)
            InfoRow("反向地址", ASTRBOT_ONEBOT_URL, mono = true)
            InfoRow("协议服务", "127.0.0.1:6199", mono = true)
            InfoRow("应用版本", "AstrBot Mobile 0.1.0")
        }
    }
    if (wide) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(modifier = Modifier.weight(1.1f)) { accountCard() }
            Box(modifier = Modifier.weight(0.9f)) { runtimeCard() }
        }
    } else {
        accountCard()
        runtimeCard()
    }

    NekoCard {
        CardTitle("快捷操作")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription(snapshot.detail)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NekoButton(
                text = "启动值守",
                onClick = onStart,
                enabled = !snapshot.serviceRunning,
                modifier = Modifier.weight(1f),
            )
            NekoButton(
                text = "停止服务",
                onClick = onStop,
                enabled = snapshot.serviceRunning,
                kind = NekoButtonKind.OUTLINE,
                modifier = Modifier.weight(1f),
            )
        }
    }

    NoteBox("协议端控制台初始账户与密码均为 123456，首次进入后会弹窗要求修改；AstrBot 网页使用首启随机生成的独立口令，可在 AstrBot 页查看。")
}

@Composable
private fun AstrBotPage(
    snapshot: RuntimeSnapshot,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenWebConsole: () -> Unit,
    onOpenConsole: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var credentialRefresh by remember { mutableStateOf(0) }
    // Keyed on the runtime state so the card refreshes as soon as the bundled
    // AstrBot writes the credential file, and the disk read stays off the main
    // thread instead of running during composition.
    val bootstrapCredential by produceState<DashboardCredential>(
        DashboardCredential.Missing,
        context,
        snapshot.astrBot,
        credentialRefresh,
    ) {
        value = withContext(Dispatchers.IO) { DashboardBootstrapCredential.read(context) }
    }
    val webConsole by WebConsoleStatus.state.collectAsState()
    PageHeader(title = "AstrBot", description = "手机同时负责 AstrBot 运行时与协议端，可直接用浏览器访问控制台。")

    NekoCard {
        StatusHeader(
            title = "AstrBot 运行时",
            state = snapshot.astrBot,
            detail = astrBotDescription(snapshot.astrBot),
        )
        Spacer(modifier = Modifier.height(12.dp))
        InfoRow("运行详情", snapshot.detail)
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NekoButton(
                text = "启动值守",
                onClick = onStart,
                enabled = !snapshot.serviceRunning,
                modifier = Modifier.weight(1f),
            )
            NekoButton(
                text = "停止服务",
                onClick = onStop,
                enabled = snapshot.serviceRunning,
                kind = NekoButtonKind.OUTLINE,
                modifier = Modifier.weight(1f),
            )
        }
    }

    NekoCard {
        CardTitle("AstrBot 网页面板")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription("在浏览器中打开 AstrBot 的完整控制台，管理模型、插件、知识库与平台配置。")
        Spacer(modifier = Modifier.height(10.dp))
        InfoRow("访问地址", ASTRBOT_WEB_URL, mono = true)
        val credential = bootstrapCredential
        if (credential is DashboardCredential.Available) {
            InfoRow("初始用户名", credential.username, mono = true)
            InfoRow("初始密码", credential.password, mono = true)
        }
        Spacer(modifier = Modifier.height(10.dp))
        NoteBox(
            when (credential) {
                is DashboardCredential.Available ->
                    if (credential.rotationUnverified) {
                        "无法确认该口令是否已经轮换（运行时配置无法解析）。请尽快在 AstrBot 面板里完成改密，然后点击下方「删除本机口令文件」，避免明文长期留在磁盘上。"
                    } else {
                        "初始账号由手机本地随机生成，不写入安装包，只有本应用能读取；首次登录后必须同时更换用户名与密码（至少 8 位，含大小写字母与数字），改密成功后本应用会删除该口令文件。"
                    }
                is DashboardCredential.Unreadable ->
                    "读取初始口令失败：${credential.reason}。可稍后重试，或直接从应用数据目录的 astrbot/data 下查看口令文件。"
                else ->
                    "初始账号在 AstrBot 首次启动时随机生成；启动值守后本页会自动刷新并显示，首次登录仍需更换用户名与密码。"
            },
        )
        if (credential is DashboardCredential.Available && credential.rotationUnverified) {
            Spacer(modifier = Modifier.height(8.dp))
            NekoButton(
                text = "删除本机口令文件",
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { DashboardBootstrapCredential.clear(context) }
                        credentialRefresh += 1
                    }
                },
                kind = NekoButtonKind.OUTLINE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        NekoButton(
            text = "打开 AstrBot 网页",
            onClick = onOpenWebConsole,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    NekoCard {
        CardTitle("手机 Web 控制台")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription("手机本身即是服务器：AstrBot 与协议端都运行在本机，可在手机浏览器打开该地址，用「AstrBot / 协议端」双端切换管理同一套本地服务。")
        Spacer(modifier = Modifier.height(10.dp))
        InfoRow("访问地址", WEB_CONSOLE_URL, mono = true)
        if (webConsole.token.isNotBlank()) {
            InfoRow("访问口令", webConsole.token, mono = true)
        }
        Spacer(modifier = Modifier.height(10.dp))
        NoteBox(
            when {
                webConsole.token.isNotBlank() ->
                    "回环地址对同设备的所有应用可见，因此操作接口需要上面这次启动随机生成的访问口令。口令不会写进 URL，请在页面点击「输入访问口令」后粘贴；页面只把它保存在当前标签页并随请求头发送。"
                webConsole.error != null ->
                    "控制台未能启动：${webConsole.error}；其余功能不受影响，可点击下方「重试启动控制台」。"
                else ->
                    "控制台启动后会在这里显示本次进程的访问口令。"
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
        NekoButton(
            text = "在浏览器打开控制台",
            onClick = onOpenConsole,
            kind = NekoButtonKind.OUTLINE,
            modifier = Modifier.fillMaxWidth(),
        )
        if (webConsole.error != null) {
            Spacer(modifier = Modifier.height(8.dp))
            NekoButton(
                text = "重试启动控制台",
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { WebConsoleController.restart(context) }
                    }
                },
                kind = NekoButtonKind.OUTLINE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    NekoCard {
        CardTitle("内置 OneBot 反向连接")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription("AstrBot 的 aiocqhttp 适配器只监听本机回环，由本地协议桥通过反向 WebSocket 接入，用于向 AstrBot 投递 QQ 事件和回发动作。")
        Spacer(modifier = Modifier.height(10.dp))
        InfoRow("反向地址", ASTRBOT_ONEBOT_URL, mono = true)
        InfoRow("平台 ID", "astrneko-local-qq")
        InfoRow("适配器", "aiocqhttp")
    }

    if (snapshot.astrBot == ComponentState.DEGRADED) {
        NoteBox("当前安装包未包含可用的 ARM64 AstrBot userspace（或本地 PRoot 原生组件），因此 AstrBot 显示为部分可用；OneBot 协议端仍可独立运行。")
    }
}

@Composable
private fun ProtocolPage(
    snapshot: RuntimeSnapshot,
    username: String,
    onProtocolSelect: (ProtocolVersion) -> Unit,
    onQqLogin: (Long, String) -> Unit,
    onChangeAccount: () -> Unit,
) {
    var uin by rememberSaveable { mutableStateOf("") }
    var qqPassword by remember { mutableStateOf("") }
    PageHeader(title = "协议端", description = "本地 QQ 协议桥、OneBot 11/12 出口与登录。")

    NekoCard {
        StatusHeader(
            title = "本地协议桥",
            state = if (snapshot.serviceRunning) snapshot.qqProtocol else ComponentState.STOPPED,
            detail = "仅监听 127.0.0.1:6199，同一时刻只启用一个 OneBot 方言。",
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "协议方言",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            ProtocolVersion.entries.forEach { version ->
                val active = version == snapshot.protocolVersion
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                        .clickable { onProtocolSelect(version) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = version.label(),
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        InfoRow("公开端点", endpointFor(snapshot.protocolVersion), mono = true)
        InfoRow("内部反向", ASTRBOT_ONEBOT_URL, mono = true)
    }

    NekoCard {
        CardTitle("QQ 账号登录")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription("使用本机 Acidify 建立 QQ 会话；需要验证码或短信确认时会弹窗收集。")
        Spacer(modifier = Modifier.height(12.dp))
        NekoField(
            value = uin,
            onValueChange = { value -> uin = value.filter(Char::isDigit) },
            label = "QQ 号",
            keyboardType = KeyboardType.Number,
        )
        Spacer(modifier = Modifier.height(10.dp))
        NekoField(
            value = qqPassword,
            onValueChange = { qqPassword = it },
            label = "QQ 密码",
            password = true,
        )
        Spacer(modifier = Modifier.height(14.dp))
        NekoButton(
            text = "登录 QQ",
            onClick = {
                val parsedUin = uin.toLongOrNull()
                if (parsedUin != null && parsedUin > 0L && qqPassword.isNotBlank()) {
                    onQqLogin(parsedUin, qqPassword)
                    qqPassword = ""
                }
            },
            enabled = (uin.toLongOrNull()?.let { it > 0L } == true) && qqPassword.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        CardDescription("QQ 会话与登录凭据由 Android Keystore 加密保存在本机，不会上传到远端。")
    }

    NekoCard {
        CardTitle("控制台账户")
        Spacer(modifier = Modifier.height(4.dp))
        CardDescription("协议端使用独立的本地访问口令。初始用户名与密码均为 123456，首次进入控制台后会弹窗要求同时更换用户名与密码。")
        Spacer(modifier = Modifier.height(10.dp))
        InfoRow("当前用户名", username)
        InfoRow("凭据保护", "Android Keystore · AES-GCM")
        Spacer(modifier = Modifier.height(12.dp))
        NekoButton(
            text = "修改账户与密码",
            onClick = onChangeAccount,
            kind = NekoButtonKind.OUTLINE,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ChangeCredentialsDialog(
    forced: Boolean,
    currentUsername: String,
    store: ConsoleCredentialStore,
    onDismiss: () -> Unit,
    onChanged: (String) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var newUsername by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(
        onDismissRequest = { if (!forced) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !forced,
            dismissOnClickOutside = !forced,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            NekoCard(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                padding = 22.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BrandMark(size = 30.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (forced) "请修改初始账户" else "修改账户与密码",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (forced) "首次进入需同时更换用户名与密码；修改后立即生效，下次登录请使用新账户。"
                            else "修改后立即生效，下次登录请使用新账户。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                NekoField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it; error = null },
                    label = "当前密码",
                    password = true,
                )
                Spacer(modifier = Modifier.height(10.dp))
                NekoField(
                    value = newUsername,
                    onValueChange = { newUsername = it; error = null },
                    label = "新用户名",
                    placeholder = "至少 3 位，且不同于当前用户名",
                )
                Spacer(modifier = Modifier.height(10.dp))
                NekoField(
                    value = newPassword,
                    onValueChange = { newPassword = it; error = null },
                    label = "新密码",
                    password = true,
                    placeholder = "至少 8 位，含大小写字母和数字",
                )
                Spacer(modifier = Modifier.height(10.dp))
                NekoField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; error = null },
                    label = "确认新密码",
                    password = true,
                )
                error?.let { message ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = message, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!forced) {
                        NekoButton(text = "取消", onClick = onDismiss, kind = NekoButtonKind.OUTLINE)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    NekoButton(
                        text = if (forced) "保存并继续" else "保存修改",
                        onClick = {
                            val validationError = when {
                                currentPassword.isEmpty() -> "请输入当前密码"
                                newUsername.isBlank() -> "请输入新用户名"
                                newPassword != confirmPassword -> "两次输入的新密码不一致"
                                newPassword == currentPassword -> "新密码不能与当前密码相同"
                                else -> ConsoleAccountRules.validateNewUsername(newUsername, currentUsername)
                                    ?: ConsoleAccountRules.validateNewPassword(newPassword)
                            }
                            if (validationError != null) {
                                error = validationError
                            } else {
                                runCatching {
                                    store.changeCredentials(currentPassword, newUsername, newPassword)
                                }.onSuccess { state ->
                                    error = null
                                    onChanged(state.username)
                                }.onFailure { cause ->
                                    error = cause.message ?: "修改失败，请重试"
                                }
                            }
                        },
                    )
                }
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
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        title = {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when (prompt) {
                        is AuthPrompt.Captcha -> "打开以下地址完成验证，然后粘贴返回的 Ticket：\n${prompt.url}"
                        is AuthPrompt.SmsCode -> "短信已发送至 ${prompt.countryCode} ${prompt.phone}。验证地址：\n${prompt.url}"
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NekoField(
                    value = response,
                    onValueChange = { response = it },
                    label = if (prompt is AuthPrompt.Captcha) "Ticket" else "短信验证码",
                )
            }
        },
        confirmButton = {
            NekoButton(
                text = "提交",
                onClick = { onSubmit(response) },
                enabled = response.isNotBlank(),
            )
        },
        dismissButton = {
            NekoButton(text = "取消", onClick = onCancel, kind = NekoButtonKind.GHOST)
        },
    )
}

private fun endpointFor(version: ProtocolVersion): String =
    if (version == ProtocolVersion.ONEBOT_11) "ws://$ONEBOT_PUBLIC_HOST/ws"
    else "ws://$ONEBOT_PUBLIC_HOST/onebot/v12"

private fun ComponentState.label(): String = when (this) {
    ComponentState.STOPPED -> "已停止"
    ComponentState.STARTING -> "启动中"
    ComponentState.READY -> "已就绪"
    ComponentState.DEGRADED -> "部分可用"
    ComponentState.FAILED -> "启动失败"
}

private fun ProtocolVersion.label(): String = when (this) {
    ProtocolVersion.ONEBOT_11 -> "OneBot 11"
    ProtocolVersion.ONEBOT_12 -> "OneBot 12"
}

private fun astrBotDescription(state: ComponentState): String = when (state) {
    ComponentState.READY -> "AstrBot userspace 已启动，服务会在进程退出后自动拉起。"
    ComponentState.STARTING -> "正在拉起 AstrBot userspace …"
    ComponentState.DEGRADED -> "AstrBot userspace 未随当前安装包就绪；协议端仍可独立运行。"
    ComponentState.FAILED -> "AstrBot 启动失败，请查看运行日志或重新启动值守。"
    ComponentState.STOPPED -> "服务尚未启动，点击「启动值守」后在后台拉起 AstrBot。"
}
