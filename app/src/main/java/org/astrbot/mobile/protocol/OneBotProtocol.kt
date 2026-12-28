package org.astrbot.mobile.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

@Serializable
data class OneBot12Event(
    val id: String,
    val time: Double,
    val type: String,
    @SerialName("detail_type") val detailType: String,
    @SerialName("sub_type") val subType: String,
    val self: OneBotSelf,
    @SerialName("message_id") val messageId: String? = null,
    val message: JsonElement? = null,
    @SerialName("alt_message") val altMessage: String? = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("group_id") val groupId: String? = null,
)

@Serializable
data class OneBotSelf(
    val platform: String,
    @SerialName("user_id") val userId: String,
)

@Serializable
data class OneBot12ActionRequest(
    val action: String,
    val params: JsonObject = JsonObject(emptyMap()),
    val echo: JsonElement? = null,
)

@Serializable
data class OneBot12ActionResponse(
    val status: String,
    val retcode: Int,
    val data: JsonElement = JsonNull,
    val message: String = "",
    val echo: JsonElement? = null,
)

@Serializable
data class OneBot11Envelope(
    @SerialName("post_type") val postType: String,
    val time: Long,
    @SerialName("self_id") val selfId: Long,
    @SerialName("detail_type") val detailType: String? = null,
    @SerialName("sub_type") val subType: String? = null,
    @SerialName("message_type") val messageType: String? = null,
    @SerialName("user_id") val userId: Long? = null,
    @SerialName("group_id") val groupId: Long? = null,
    @SerialName("message_id") val messageId: Long? = null,
    val message: JsonElement? = null,
    @SerialName("raw_message") val rawMessage: String? = null,
    val sender: JsonObject? = null,
    val echo: JsonElement? = null,
)

@Serializable
data class OneBot11ActionResponse(
    val status: String,
    val retcode: Int,
    val data: JsonElement = JsonNull,
    val message: String = "",
    val echo: JsonElement? = null,
)

/** Stable internal actions shared by both OneBot serializers. */
sealed interface BotAction {
    data class SendPrivate(val userId: String, val message: List<MessageSegment>) : BotAction
    data class SendGroup(val groupId: String, val message: List<MessageSegment>) : BotAction
    data object GetLoginInfo : BotAction
    data object GetFriendList : BotAction
    data object GetGroupList : BotAction
}

sealed interface MessageSegment {
    data class Text(val text: String) : MessageSegment
    data class Mention(val userId: String) : MessageSegment
    data class Image(val uri: String) : MessageSegment
    data class Reply(val messageId: String) : MessageSegment
    data class Unknown(val type: String, val data: JsonObject) : MessageSegment
}
