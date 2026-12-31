package org.astrbot.mobile.config

import kotlinx.serialization.Serializable

@Serializable
data class ChatStyleConfig(
    val personaName: String = "小猫",
    val personaPrompt: String = "自然、亲切地聊天；按上下文简洁回复。",
    val privateChatPrompt: String = "",
    val groupChatPrompt: String = "",
    val groupReplyProbability: Float = 0.65f,
    val debounceMillis: Long = 1_200,
    val minimumReplyDelayMillis: Long = 450,
    val maximumReplyDelayMillis: Long = 2_400,
    val memoryEnabled: Boolean = true,
)

