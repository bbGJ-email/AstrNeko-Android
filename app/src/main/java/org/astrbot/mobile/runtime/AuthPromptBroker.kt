package org.astrbot.mobile.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthPrompt {
    data class Captcha(val url: String) : AuthPrompt
    data class SmsCode(val countryCode: String, val phone: String, val url: String) : AuthPrompt
}

/** Bridges Acidify's suspend login callbacks to the Compose sign-in dialog. */
object AuthPromptBroker {
    private val mutablePrompt = MutableStateFlow<AuthPrompt?>(null)
    val prompt: StateFlow<AuthPrompt?> = mutablePrompt.asStateFlow()
    private var waiting: CompletableDeferred<String>? = null

    suspend fun captcha(url: String): String = request(AuthPrompt.Captcha(url))

    suspend fun smsCode(countryCode: String, phone: String, url: String): String =
        request(AuthPrompt.SmsCode(countryCode, phone, url))

    fun submit(value: String) {
        waiting?.complete(value.trim())
    }

    fun cancel() {
        waiting?.cancel()
    }

    private suspend fun request(next: AuthPrompt): String {
        val deferred = CompletableDeferred<String>()
        synchronized(this) {
            check(waiting == null) { "已有一个 QQ 登录验证正在等待输入" }
            waiting = deferred
            mutablePrompt.value = next
        }
        return try {
            deferred.await()
        } finally {
            synchronized(this) {
                if (waiting === deferred) {
                    waiting = null
                    mutablePrompt.value = null
                }
            }
        }
    }
}
