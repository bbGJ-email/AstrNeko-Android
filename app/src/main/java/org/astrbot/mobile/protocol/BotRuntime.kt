package org.astrbot.mobile.protocol

import org.ntqqrev.acidify.AbstractBot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide handle populated after a local QQ session has logged in. */
object BotRuntime {
    private val mutableCurrent = MutableStateFlow<AbstractBot?>(null)
    val currentFlow: StateFlow<AbstractBot?> = mutableCurrent.asStateFlow()

    var current: AbstractBot?
        get() = mutableCurrent.value
        set(value) { mutableCurrent.value = value }
}
