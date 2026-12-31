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
import org.astrbot.mobile.protocol.BotRuntime
import org.astrbot.mobile.protocol.AstrBotReverseWebSocketClient
import org.astrbot.mobile.protocol.ProtocolBridgeServer

class RuntimeService : Service() {
    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private var protocolBridge: ProtocolBridgeServer? = null
    private var astrBotLink: AstrBotReverseWebSocketClient? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var qqSessionController: LocalQQSessionController
    private lateinit var astrBotRuntime: AstrBotRuntime
    private var loginJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, makeNotification("本地服务管理器已启动"))
        qqSessionController = LocalQQSessionController(this, serviceScope)
        astrBotRuntime = AstrBotRuntime(this, serviceScope)
    }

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
                loginJob?.cancel()
                BotRuntime.current = null
                astrBotRuntime.stop()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_RECONFIGURE -> startProtocolBridge()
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
        BotRuntime.current = null
        astrBotRuntime.stop()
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
            val version = RuntimeState.snapshot.value.protocolVersion
            try {
                val bridge = protocolBridge ?: ProtocolBridgeServer().also { protocolBridge = it }
                bridge.start(serviceScope, version)
                acquireWakeLock()
                val astrBotReady = astrBotRuntime.start()
                if (astrBotReady) {
                    val link = astrBotLink ?: AstrBotReverseWebSocketClient(bridge).also {
                        astrBotLink = it
                    }
                    link.start(serviceScope)
                } else {
                    astrBotLink?.stop()
                    astrBotLink = null
                }
                val endpoint = if (version == ProtocolVersion.ONEBOT_11) {
                    "ws://127.0.0.1:6199/ws"
                } else {
                    "ws://127.0.0.1:6199/onebot/v12"
                }
                RuntimeState.update {
                    it.copy(
                        serviceRunning = true,
                        astrBot = if (astrBotReady) ComponentState.READY else ComponentState.DEGRADED,
                        qqProtocol = if (BotRuntime.current?.isLoggedIn == true) ComponentState.READY else ComponentState.DEGRADED,
                        detail = if (astrBotReady) {
                            "AstrBot 与 OneBot 端点已启动 $endpoint；等待本地 QQ 会话登录"
                        } else {
                            "OneBot 端点已监听 $endpoint；AstrBot userspace 尚未安装，等待本地 QQ 会话登录"
                        },
                    )
                }
                updateNotification("OneBot 端点已启动，等待 QQ 登录")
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
        private const val EXTRA_UIN = "qq_uin"
        private const val EXTRA_PASSWORD = "qq_password"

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
    }
}
