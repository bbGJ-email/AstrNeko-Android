package org.astrbot.mobile.runtime

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.astrbot.mobile.protocol.BotRuntime
import org.ntqqrev.acidify.AndroidBot
import org.ntqqrev.acidify.login
import org.ntqqrev.acidify.common.android.AndroidAppInfo
import org.ntqqrev.acidify.common.android.AndroidSessionStore
import org.ntqqrev.acidify.common.android.AndroidSignProvider
import org.ntqqrev.acidify.event.AndroidSessionStoreUpdatedEvent
import org.ntqqrev.acidify.logging.LogHandler
import org.ntqqrev.acidify.logging.LogLevel
import java.util.ServiceLoader

/** Creates the Acidify bot inside the foreground-service process. */
class LocalQQSessionController(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val vault = SessionVault(appContext)
    private val loginMutex = Mutex()
    private val signProvider: AndroidSignProvider by lazy {
        ServiceLoader.load(AndroidSignProvider::class.java, appContext.classLoader)
            .iterator()
            .asSequence()
            .firstOrNull()
            ?: error("应用包中没有注册本地 AndroidSignProvider")
    }

    suspend fun restoreSavedSession(): AndroidBot? = loginMutex.withLock {
        val store = vault.load() ?: return@withLock null
        login(store)
    }

    suspend fun login(uin: Long, password: String): AndroidBot = loginMutex.withLock {
        require(uin > 0) { "QQ 号必须是正整数" }
        require(password.isNotBlank()) { "请输入 QQ 密码" }
        val store = vault.load()?.takeIf { it.uin == uin } ?: AndroidSessionStore.empty(uin, password)
        store.password = password
        login(store)
    }

    private suspend fun login(store: AndroidSessionStore): AndroidBot {
        val bot = AndroidBot(
            appInfo = AndroidAppInfo.Bundled.AndroidPhone_9_1_60,
            sessionStore = store,
            signProvider = signProvider,
            scope = scope,
            minLogLevel = LogLevel.INFO,
            logHandler = LogHandler { _, tag, message, throwable ->
                Log.i("Acidify/$tag", message, throwable)
            },
        )
        val persistenceJob = scope.launch {
            bot.eventFlow.collect { event ->
                if (event is AndroidSessionStoreUpdatedEvent) vault.save(event.sessionStore)
            }
        }
        try {
            bot.login(
                onRequireCaptchaTicket = AuthPromptBroker::captcha,
                onRequireSmsCode = AuthPromptBroker::smsCode,
                preloadContacts = true,
            )
            vault.save(store)
            BotRuntime.current = bot
            return bot
        } catch (error: Throwable) {
            persistenceJob.cancel()
            throw error
        }
    }
}
