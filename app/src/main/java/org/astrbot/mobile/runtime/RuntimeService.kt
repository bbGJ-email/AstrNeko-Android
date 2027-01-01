package org.astrbot.mobile.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.launch
import org.astrbot.mobile.MainActivity
import org.astrbot.mobile.R
import org.astrbot.mobile.protocol.AstrBotEndpoint
import org.astrbot.mobile.protocol.BotRuntime
import org.astrbot.mobile.protocol.AstrBotReverseWebSocketClient
import org.astrbot.mobile.protocol.ProtocolBridgeServer

class RuntimeService : Service() {
    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private var protocolBridge: ProtocolBridgeServer? = null
    private var astrBotLink: AstrBotReverseWebSocketClient? = null
    private var linkedEndpoint: AstrBotEndpoint? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var qqSessionController: LocalQQSessionController
    private lateinit var serverSettings: ServerSettingsStore
    /** Lazy so remote mode never starts unpacking the bundled rootfs. */
    private var astrBotRuntime: AstrBotRuntime? = null
    private var loginJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, makeNotification("本地服务管理器已启动"))
        qqSessionController = LocalQQSessionController(this, serviceScope)
        serverSettings = ServerSettingsStore(this)
        RuntimeState.update {
            it.copy(runMode = serverSettings.loadRunMode(), server = serverSettings.load())
        }
    }

    private fun localRuntime(): AstrBotRuntime =
        astrBotRuntime ?: AstrBotRuntime(this, serviceScope).also { astrBotRuntime = it }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                RuntimeState.update {
                    it.copy(
                        serviceRunning = false,
                        astrBot = ComponentState.STOPPED,
                        qqProtocol = ComponentState.STOPPED,
                        detail = "已停止",
                    )
                }
                protocolBridge?.stop()
                protocolBridge = null
                astrBotLink?.stop()
                astrBotLink = null
                linkedEndpoint = null
                loginJob?.cancel()
                BotRuntime.current = null
                astrBotRuntime?.stop()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_RECONFIGURE -> startProtocolBridge()
            ACTION_SET_MODE -> {
                val mode = if (intent.getStringExtra(EXTRA_MODE) == MODE_REMOTE) {
                    RunMode.REMOTE
                } else {
                    RunMode.LOCAL
                }
                serverSettings.saveRunMode(mode)
                RuntimeState.update { it.copy(runMode = mode) }
                if (RuntimeState.snapshot.value.serviceRunning) startProtocolBridge()
            }
            ACTION_SAVE_SERVER -> {
                val settings = ServerAddress.parse(
                    intent.getStringExtra(EXTRA_HOST).orEmpty(),
                    intent.getStringExtra(EXTRA_PORT).orEmpty(),
                    intent.getStringExtra(EXTRA_DASHBOARD_PORT).orEmpty(),
                    intent.getStringExtra(EXTRA_TOKEN).orEmpty(),
                )
                if (settings == null) {
                    RuntimeState.update {
                        it.copy(detail = "服务器地址无效，请填写主机名或 IP（可带端口）")
                    }
                } else {
                    serverSettings.save(settings)
                    serverSettings.saveRunMode(RunMode.REMOTE)
                    RuntimeState.update { it.copy(server = settings, runMode = RunMode.REMOTE) }
                    if (RuntimeState.snapshot.value.serviceRunning) {
                        startProtocolBridge()
                    } else {
                        updateNotification("已保存 AstrBot 服务器配置")
                    }
                }
            }
            ACTION_LOGIN -> {
                startProtocolBridge()
                val uin = intent.getLongExtra(EXTRA_UIN, 0L)
                val password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
                loginJob?.cancel()
                loginJob = serviceScope.launch {
                    RuntimeState.update {
                        it.copy(qqProtocol = ComponentState.STARTING, detail = "正在登录本地 QQ 会话")
                    }
                    try {
                        qqSessionController.login(uin, password)
                        RuntimeState.update {
                            it.copy(qqProtocol = ComponentState.READY, detail = "QQ 已登录；OneBot ${endpointFor(it.protocolVersion)} 正在监听")
                        }
                        updateNotification("QQ 已登录，OneBot 协议服务已连接")
                    } catch (error: Throwable) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        RuntimeState.update {
                            it.copy(qqProtocol = ComponentState.FAILED, detail = "QQ 登录失败：${error.message ?: error::class.simpleName}")
                        }
                        updateNotification("QQ 登录失败")
                    }
                }
            }
            else -> {
                startProtocolBridge()
                if (BotRuntime.current == null) {
                    loginJob = serviceScope.launch {
                        runCatching { qqSessionController.restoreSavedSession() }
                            .onSuccess { bot ->
                                if (bot == null) return@onSuccess
                                RuntimeState.update {
                                    it.copy(qqProtocol = ComponentState.READY, detail = "已恢复 QQ 会话")
                                }
                                updateNotification("QQ 会话已恢复，OneBot 服务已连接")
                            }
                            .onFailure { error ->
                                if (error is kotlinx.coroutines.CancellationException) throw error
                                RuntimeState.update {
                                    it.copy(qqProtocol = ComponentState.FAILED, detail = "恢复 QQ 会话失败：${error.message ?: error::class.simpleName}")
                                }
                            }
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        loginJob?.cancel()
        protocolBridge?.stop()
        protocolBridge = null
        astrBotLink?.stop()
        astrBotLink = null
        linkedEndpoint = null
        BotRuntime.current = null
        astrBotRuntime?.stop()
        releaseWakeLock()
        serviceScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        RuntimeState.update { it.copy(serviceRunning = false) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startProtocolBridge() {
        // AstrBotRuntime.start() awaits the background payload installation, so the whole
        // bring-up runs in the service scope instead of the main thread.
        serviceScope.launch {
            val snapshot = RuntimeState.snapshot.value
            val version = snapshot.protocolVersion
            val mode = snapshot.runMode
            try {
                val bridge = protocolBridge ?: ProtocolBridgeServer().also { protocolBridge = it }
                bridge.start(serviceScope, version)
                acquireWakeLock()

                val endpoint = AstrBotEndpoint.of(mode, snapshot.server)
                if (mode == RunMode.REMOTE && endpoint == null) {
                    // Remote mode without an address must not fall back to the local payload.
                    astrBotRuntime?.stop()
                    astrBotRuntime = null
                    astrBotLink?.stop()
                    astrBotLink = null
                    linkedEndpoint = null
                    RuntimeState.update {
                        it.copy(
                            serviceRunning = true,
                            astrBot = ComponentState.FAILED,
                            qqProtocol = if (BotRuntime.current?.isLoggedIn == true) ComponentState.READY else ComponentState.DEGRADED,
                            detail = "服务器模式需要先填写 AstrBot 服务器地址并保存",
                        )
                    }
                    updateNotification("请先配置 AstrBot 服务器")
                    return@launch
                }

                val astrBotReady = if (mode == RunMode.REMOTE) {
                    // Only one AstrBot may drive the QQ session: stop the bundled payload.
                    astrBotRuntime?.stop()
                    astrBotRuntime = null
                    true
                } else {
                    localRuntime().start()
                }

                if (astrBotReady && endpoint != null) {
                    if (astrBotLink == null || linkedEndpoint != endpoint) {
                        astrBotLink?.stop()
                        astrBotLink = null
                        linkedEndpoint = endpoint
                        val link = AstrBotReverseWebSocketClient(bridge) {
                            AstrBotEndpoint.of(
                                RuntimeState.snapshot.value.runMode,
                                RuntimeState.snapshot.value.server,
                            ) ?: AstrBotEndpoint.local
                        }
                        astrBotLink = link
                        link.start(serviceScope)
                    }
                } else {
                    astrBotLink?.stop()
                    astrBotLink = null
                    linkedEndpoint = null
                }

                val endpointPath = endpointFor(version)
                RuntimeState.update {
                    it.copy(
                        serviceRunning = true,
                        astrBot = when {
                            !astrBotReady -> ComponentState.DEGRADED
                            // 远程链路可能已先连上，别用 STARTING 覆盖它的 READY。
                            mode == RunMode.REMOTE ->
                                if (it.astrBot == ComponentState.READY) ComponentState.READY else ComponentState.STARTING
                            else -> ComponentState.READY
                        },
                        qqProtocol = if (BotRuntime.current?.isLoggedIn == true) ComponentState.READY else ComponentState.DEGRADED,
                        detail = when {
                            !astrBotReady ->
                                "OneBot 端点已监听 $endpointPath；AstrBot userspace 尚未安装，等待本地 QQ 会话登录"
                            mode == RunMode.REMOTE ->
                                "OneBot 端点已监听 $endpointPath；正在连接 AstrBot 服务器 ${endpoint?.url?.substringBefore('?')}"
                            else ->
                                "AstrBot 与 OneBot 端点已启动 $endpointPath；等待本地 QQ 会话登录"
                        },
                    )
                }
                updateNotification(
                    if (mode == RunMode.REMOTE) "正在连接 AstrBot 服务器" else "OneBot 端点已启动，等待 QQ 登录",
                )
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                RuntimeState.update {
                    it.copy(
                        serviceRunning = true,
                        qqProtocol = ComponentState.FAILED,
                        detail = "OneBot 服务启动失败：${error.message ?: error::class.simpleName}",
                    )
                }
                updateNotification("协议服务启动失败")
            }
        }
    }

    private fun acquireWakeLock() {
        val existing = wakeLock
        if (existing?.isHeld == true) return
        val manager = getSystemService(PowerManager::class.java)
        wakeLock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AstrBotMobile:Runtime").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, makeNotification(text))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AstrBot 后台值守",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "显示本地 AstrBot 与 QQ 协议服务状态"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun makeNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopService = PendingIntent.getService(
            this,
            1,
            Intent(this, RuntimeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("AstrBot Mobile")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(0, "停止", stopService)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "astrbot_runtime"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_START = "org.astrbot.mobile.action.START"
        const val ACTION_STOP = "org.astrbot.mobile.action.STOP"
        const val ACTION_RECONFIGURE = "org.astrbot.mobile.action.RECONFIGURE"
        const val ACTION_LOGIN = "org.astrbot.mobile.action.LOGIN"
        const val ACTION_SET_MODE = "org.astrbot.mobile.action.SET_MODE"
        const val ACTION_SAVE_SERVER = "org.astrbot.mobile.action.SAVE_SERVER"
        private const val EXTRA_UIN = "qq_uin"
        private const val EXTRA_PASSWORD = "qq_password"
        private const val EXTRA_MODE = "run_mode"
        private const val EXTRA_HOST = "server_host"
        private const val EXTRA_PORT = "server_port"
        private const val EXTRA_DASHBOARD_PORT = "server_dashboard_port"
        private const val EXTRA_TOKEN = "server_token"
        private const val MODE_REMOTE = "remote"

        private fun endpointFor(version: ProtocolVersion): String =
            if (version == ProtocolVersion.ONEBOT_11) "ws://127.0.0.1:6199/ws"
            else "ws://127.0.0.1:6199/onebot/v12"

        fun start(context: Context) {
            val intent = Intent(context, RuntimeService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RuntimeService::class.java).setAction(ACTION_STOP))
        }

        fun login(context: Context, uin: Long, password: String) {
            val intent = Intent(context, RuntimeService::class.java)
                .setAction(ACTION_LOGIN)
                .putExtra(EXTRA_UIN, uin)
                .putExtra(EXTRA_PASSWORD, password)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun selectProtocol(context: Context, version: ProtocolVersion) {
            RuntimeState.update { it.copy(protocolVersion = version) }
            if (RuntimeState.snapshot.value.serviceRunning) {
                val intent = Intent(context, RuntimeService::class.java).setAction(ACTION_RECONFIGURE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun selectRunMode(context: Context, mode: RunMode) {
            RuntimeState.update { it.copy(runMode = mode) }
            val intent = Intent(context, RuntimeService::class.java)
                .setAction(ACTION_SET_MODE)
                .putExtra(EXTRA_MODE, if (mode == RunMode.REMOTE) MODE_REMOTE else "local")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun saveServer(context: Context, settings: ServerSettings) {
            val intent = Intent(context, RuntimeService::class.java)
                .setAction(ACTION_SAVE_SERVER)
                .putExtra(EXTRA_HOST, settings.host)
                .putExtra(EXTRA_PORT, settings.port.toString())
                .putExtra(EXTRA_DASHBOARD_PORT, settings.dashboardPort.toString())
                .putExtra(EXTRA_TOKEN, settings.token)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
