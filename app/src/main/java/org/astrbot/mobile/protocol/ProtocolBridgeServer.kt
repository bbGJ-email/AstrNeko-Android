package org.astrbot.mobile.protocol

import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import org.astrbot.mobile.runtime.ProtocolVersion
import org.ntqqrev.acidify.AbstractBot
import org.ntqqrev.acidify.fetchFriends
import org.ntqqrev.acidify.fetchGroups
import org.ntqqrev.acidify.event.MessageReceiveEvent
import org.ntqqrev.acidify.message.BotIncomingMessage
import org.ntqqrev.acidify.message.BotIncomingSegment
import org.ntqqrev.acidify.message.BotOutgoingSegment
import org.ntqqrev.acidify.message.MessageScene
import org.ntqqrev.acidify.sendFriendMessage
import org.ntqqrev.acidify.sendGroupMessage
import org.ntqqrev.acidify.struct.GroupMemberRole
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Local-only OneBot WebSocket bridge. Exactly one protocol dialect is active at
 * a time so a single QQ message cannot be delivered to two AstrBot adapters.
 */
class ProtocolBridgeServer(
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val clients = CopyOnWriteArraySet<BridgeClient>()
    private var engine: EmbeddedServer<*, *>? = null
    private var eventJob: Job? = null
    private var botWatchJob: Job? = null
    @Volatile
    private var activeVersion: ProtocolVersion? = null

    @Synchronized
    fun start(scope: CoroutineScope, version: ProtocolVersion) {
        if (activeVersion == version && engine != null) return
        stop()
        activeVersion = version
        engine = embeddedServer(CIO, host = HOST, port = PORT) {
            install(WebSockets)
            routing {
                when (version) {
                    ProtocolVersion.ONEBOT_11 -> webSocket("/ws") { serve(version) }
                    ProtocolVersion.ONEBOT_12 -> webSocket("/onebot/v12") { serve(version) }
                }
            }
        }.start(wait = false)
        botWatchJob = scope.launch {
            BotRuntime.currentFlow.collect { bot -> attachBot(scope, bot) }
        }
    }

    @Synchronized
    fun attachBot(scope: CoroutineScope, bot: AbstractBot?) {
        eventJob?.cancel()
        eventJob = null
        if (bot == null) return
        eventJob = scope.launch {
            bot.eventFlow.collect { event ->
                if (event !is MessageReceiveEvent) return@collect
                val payload = when (activeVersion) {
                    ProtocolVersion.ONEBOT_11 -> oneBot11Message(bot, event.message)
                    ProtocolVersion.ONEBOT_12 -> oneBot12Message(bot, event.message)
                    null -> return@collect
                }
                val text = json.encodeToString(JsonElement.serializer(), payload)
                clients.forEach { client -> runCatching { client.send(text) } }
            }
        }
    }

    @Synchronized
    fun stop() {
        botWatchJob?.cancel()
        botWatchJob = null
        eventJob?.cancel()
        eventJob = null
        // Stopping the Ktor engine closes active WebSocket sessions.
        clients.clear()
        engine?.stop(gracePeriodMillis = 500, timeoutMillis = 1_000)
        engine = null
        activeVersion = null
    }

    private suspend fun DefaultWebSocketServerSession.serve(version: ProtocolVersion) {
        val client = BridgeClient(this)
        clients += client
        try {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val response = try {
                    val request = json.parseToJsonElement(frame.readText()) as? JsonObject
                        ?: throw badRequest("动作请求必须是 JSON 对象")
                    try {
                        when (version) {
                            ProtocolVersion.ONEBOT_11 -> handleOneBot11(request)
                            ProtocolVersion.ONEBOT_12 -> handleOneBot12(request)
                        }
                    } catch (error: ActionFailure) {
                        actionResponse(
                            version = version,
                            status = "failed",
                            retcode = error.retcode(version),
                            message = error.message,
                            echo = request["echo"],
                        )
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        actionResponse(
                            version = version,
                            status = "failed",
                            retcode = if (version == ProtocolVersion.ONEBOT_12) RETCODE_INTERNAL_ERROR else RETCODE_ONEBOT_11_INTERNAL,
                            message = error.message ?: "动作处理器内部错误",
                            echo = request["echo"],
                        )
                    }
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    actionResponse(
                        version = version,
                        status = "failed",
                        retcode = if (version == ProtocolVersion.ONEBOT_12) RETCODE_BAD_REQUEST else RETCODE_ONEBOT_11_BAD_REQUEST,
                        message = error.message ?: "无效 JSON 请求",
                    )
                }
                client.send(json.encodeToString(JsonElement.serializer(), response))
            }
        } finally {
            clients -= client
        }
    }

    private suspend fun handleOneBot11(request: JsonObject): JsonObject {
        val action = request.string("action") ?: throw badRequest("缺少或无效的 action")
        val params = request["params"]?.let { it as? JsonObject ?: throw badRequest("params 必须是对象") }
            ?: JsonObject(emptyMap())
        val result = executeAction(action, params, ProtocolVersion.ONEBOT_11)
        return actionResponse(
            version = ProtocolVersion.ONEBOT_11,
            status = "ok",
            retcode = 0,
            data = result,
            echo = request["echo"],
        )
    }

    private suspend fun handleOneBot12(request: JsonObject): JsonObject {
        val action = request.string("action") ?: throw badRequest("缺少或无效的 action")
        val params = request["params"]?.let { it as? JsonObject ?: throw badRequest("params 必须是对象") }
            ?: JsonObject(emptyMap())
        val result = executeAction(action, params, ProtocolVersion.ONEBOT_12)
        return actionResponse(
            version = ProtocolVersion.ONEBOT_12,
            status = "ok",
            retcode = 0,
            data = result,
            echo = request["echo"],
        )
    }

    private suspend fun executeAction(
        action: String,
        params: JsonObject,
        version: ProtocolVersion,
    ): JsonElement {
        val supportedActions = when (version) {
            ProtocolVersion.ONEBOT_11 -> ONEBOT_11_ACTIONS
            ProtocolVersion.ONEBOT_12 -> ONEBOT_12_ACTIONS
        }
        if (action !in supportedActions) throw unsupportedAction(action)
        if (action == "get_status") {
            val online = BotRuntime.current?.isLoggedIn == true
            return if (version == ProtocolVersion.ONEBOT_11) {
                buildJsonObject { put("good", true); put("online", online) }
            } else {
                val bot = BotRuntime.current
                buildJsonObject {
                    put("good", true)
                    put("bots", if (bot == null) JsonArray(emptyList()) else JsonArray(listOf(buildJsonObject {
                        put("self", buildJsonObject { put("platform", "qq"); put("user_id", bot.uin.toString()) })
                        put("online", online)
                    })))
                }
            }
        }
        if (version == ProtocolVersion.ONEBOT_12 && action == "get_supported_actions") {
            return JsonArray(ONEBOT_12_ACTIONS.sorted().map(::JsonPrimitive))
        }
        if (version == ProtocolVersion.ONEBOT_12 && action == "get_version") {
            return buildJsonObject {
                put("impl", "astrneko-android")
                put("version", "0.1.0")
                put("onebot_version", "12")
            }
        }
        val bot = BotRuntime.current?.takeIf { it.isLoggedIn } ?: throw botUnavailable()
        return when (action) {
            "get_login_info", "get_self_info" -> buildJsonObject {
                put("user_id", if (version == ProtocolVersion.ONEBOT_11) JsonPrimitive(bot.uin) else JsonPrimitive(bot.uin.toString()))
                if (version == ProtocolVersion.ONEBOT_11) {
                    put("nickname", "")
                } else {
                    put("user_name", "")
                    put("user_displayname", "")
                }
            }
            "get_user_info" -> {
                val userId = params.requiredLong("user_id")
                val friend = bot.fetchFriends().firstOrNull { it.uin == userId }
                    ?: throw badParam("找不到好友：$userId")
                buildJsonObject {
                    put("user_id", friend.uin.toString())
                    put("user_name", friend.nickname)
                    put("user_displayname", "")
                    put("user_remark", friend.remark)
                }
            }
            "get_friend_list" -> JsonArray(bot.fetchFriends().map { friend ->
                buildJsonObject {
                    put("user_id", if (version == ProtocolVersion.ONEBOT_11) JsonPrimitive(friend.uin) else JsonPrimitive(friend.uin.toString()))
                    put(if (version == ProtocolVersion.ONEBOT_11) "nickname" else "user_name", friend.nickname)
                    put(if (version == ProtocolVersion.ONEBOT_11) "remark" else "user_remark", friend.remark)
                    if (version == ProtocolVersion.ONEBOT_12) put("user_displayname", "")
                }
            })
            "get_group_list" -> JsonArray(bot.fetchGroups().map { group ->
                buildJsonObject {
                    put("group_id", if (version == ProtocolVersion.ONEBOT_11) JsonPrimitive(group.uin) else JsonPrimitive(group.uin.toString()))
                    put("group_name", group.name)
                    if (version == ProtocolVersion.ONEBOT_11) {
                        put("member_count", group.memberCount)
                        put("max_member_count", group.capacity)
                    }
                }
            })
            "get_group_info" -> {
                val groupId = params.requiredLong("group_id")
                val group = bot.fetchGroups().firstOrNull { it.uin == groupId }
                    ?: throw badParam("找不到群：$groupId")
                buildJsonObject {
                    put("group_id", if (version == ProtocolVersion.ONEBOT_11) JsonPrimitive(group.uin) else JsonPrimitive(group.uin.toString()))
                    put("group_name", group.name)
                    if (version == ProtocolVersion.ONEBOT_11) {
                        put("member_count", group.memberCount)
                        put("max_member_count", group.capacity)
                    }
                }
            }
            "send_private_msg" -> sendMessage(
                bot,
                group = false,
                target = params.requiredLong("user_id"),
                message = params["message"] ?: throw badParam("缺少 message"),
                version = version,
            )
            "send_group_msg" -> sendMessage(
                bot,
                group = true,
                target = params.requiredLong("group_id"),
                message = params["message"] ?: throw badParam("缺少 message"),
                version = version,
            )
            "send_msg" -> {
                val group = when (params.string("message_type")) {
                    "group" -> true
                    "private" -> false
                    else -> throw badParam("message_type 必须是 private 或 group")
                }
                val key = if (group) "group_id" else "user_id"
                sendMessage(bot, group, params.requiredLong(key), params["message"] ?: throw badParam("缺少 message"), version)
            }
            "send_message" -> {
                val group = when (params.string("detail_type")) {
                    "group" -> true
                    "private" -> false
                    else -> throw badParam("detail_type 必须是 private 或 group")
                }
                val key = if (group) "group_id" else "user_id"
                sendMessage(bot, group, params.requiredLong(key), params["message"] ?: throw badParam("缺少 message"), version)
            }
            else -> throw unsupportedAction(action)
        }
    }

    private suspend fun sendMessage(
        bot: AbstractBot,
        group: Boolean,
        target: Long,
        message: JsonElement,
        version: ProtocolVersion,
    ): JsonObject {
        val segments = parseOutgoingSegments(message, version)
        val sent = try {
            if (group) {
                bot.sendGroupMessage(groupUin = target, segments = segments)
            } else {
                bot.sendFriendMessage(friendUin = target, segments = segments)
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Throwable) {
            throw ActionFailure(120, RETCODE_PLATFORM_ERROR, error.message ?: "QQ 平台发送失败")
        }
        return buildJsonObject {
            if (version == ProtocolVersion.ONEBOT_11) {
                put("message_id", sent.sequence)
            } else {
                put("message_id", sent.sequence.toString())
            }
        }
    }

    private fun parseOutgoingSegments(message: JsonElement, version: ProtocolVersion): List<BotOutgoingSegment> {
        val primitive = message as? JsonPrimitive
        if (primitive != null) {
            if (version == ProtocolVersion.ONEBOT_12) throw badParam("OneBot 12 message 必须是消息段数组")
            if (!primitive.toString().startsWith('"')) throw badParam("message 文本必须是字符串")
            return listOf(BotOutgoingSegment.Text(primitive.content))
        }
        val array = message as? JsonArray ?: throw badParam("message 必须是文本或消息段数组")
        return array.map { element ->
            val segment = element as? JsonObject ?: throw badSegmentData("消息段必须是对象")
            val type = segment.string("type") ?: throw badSegmentData("消息段缺少 type")
            val data = segment["data"] as? JsonObject ?: JsonObject(emptyMap())
            when (type) {
                "text" -> BotOutgoingSegment.Text(data.string("text") ?: throw badSegmentData("text 段缺少 text"))
                "at" -> {
                    if (version != ProtocolVersion.ONEBOT_11) throw unsupportedSegment(type)
                    val id = data.string("qq")
                    if (id == null) throw badSegmentData("at 段缺少目标用户 ID")
                    if (id == "all") {
                        BotOutgoingSegment.Mention(null, "@全体成员")
                    } else {
                        BotOutgoingSegment.Mention(id.toLongOrNull() ?: throw badSegmentData("无效的 at 用户 ID"), "@$id")
                    }
                }
                "mention" -> {
                    if (version != ProtocolVersion.ONEBOT_12) throw unsupportedSegment(type)
                    val id = data.string("user_id") ?: throw badSegmentData("mention 段缺少 user_id")
                    BotOutgoingSegment.Mention(id.toLongOrNull() ?: throw badSegmentData("无效的 mention user_id"), "@$id")
                }
                "mention_all" -> {
                    if (version != ProtocolVersion.ONEBOT_12) throw unsupportedSegment(type)
                    BotOutgoingSegment.Mention(null, "@全体成员")
                }
                "reply" -> {
                    val id = if (version == ProtocolVersion.ONEBOT_12) data.string("message_id") else data.string("id")
                    BotOutgoingSegment.Reply(id?.toLongOrNull() ?: throw badSegmentData("reply 段缺少有效消息 ID"))
                }
                "face" -> {
                    if (version != ProtocolVersion.ONEBOT_11) throw unsupportedSegment(type)
                    BotOutgoingSegment.Face(data.requiredLong("id").toInt(), false)
                }
                else -> throw unsupportedSegment(type)
            }
        }
    }

    private fun oneBot11Message(bot: AbstractBot, message: BotIncomingMessage): JsonObject {
        val isGroup = message.scene == MessageScene.GROUP
        val isTemp = message.scene == MessageScene.TEMP
        val envelope = OneBot11Envelope(
            postType = if (message.senderUin == bot.uin) "message_sent" else "message",
            time = message.timestamp,
            selfId = bot.uin,
            subType = when {
                isGroup -> "normal"
                isTemp -> "group"
                else -> "friend"
            },
            messageType = if (isGroup) "group" else "private",
            userId = message.senderUin,
            groupId = if (isGroup || isTemp) message.peerUin else null,
            messageId = message.sequence,
            message = toOneBotSegments(message.segments, ProtocolVersion.ONEBOT_11),
            rawMessage = plainText(message.segments),
            sender = buildJsonObject {
                put("user_id", message.senderUin)
                put("nickname", message.extraInfo?.nick.orEmpty())
                if (isGroup) {
                    put("card", message.extraInfo?.groupCard.orEmpty())
                    put("role", when (message.extraInfo?.role) {
                        GroupMemberRole.OWNER -> "owner"
                        GroupMemberRole.ADMIN -> "admin"
                        else -> "member"
                    })
                }
            },
        )
        return json.encodeToJsonElement(OneBot11Envelope.serializer(), envelope).jsonObject
    }

    private fun oneBot12Message(bot: AbstractBot, message: BotIncomingMessage): JsonObject {
        val isGroup = message.scene == MessageScene.GROUP
        val event = OneBot12Event(
            id = UUID.randomUUID().toString(),
            time = message.timestamp.toDouble(),
            type = "message",
            detailType = if (isGroup) "group" else "private",
            subType = if (isGroup) "normal" else "",
            self = OneBotSelf(platform = "qq", userId = bot.uin.toString()),
            messageId = message.sequence.toString(),
            message = toOneBotSegments(message.segments, ProtocolVersion.ONEBOT_12),
            altMessage = plainText(message.segments),
            userId = message.senderUin.toString(),
            groupId = if (isGroup) message.peerUin.toString() else null,
        )
        return json.encodeToJsonElement(OneBot12Event.serializer(), event).jsonObject
    }

    private fun toOneBotSegments(
        segments: List<BotIncomingSegment>,
        version: ProtocolVersion,
    ): JsonArray = buildJsonArray {
        segments.forEach { segment ->
            val type: String
            val data: JsonObject = when (segment) {
                is BotIncomingSegment.Text -> { type = "text"; buildJsonObject { put("text", segment.text) } }
                is BotIncomingSegment.Mention -> {
                    if (segment.uin == null && version == ProtocolVersion.ONEBOT_12) {
                        type = "mention_all"
                        JsonObject(emptyMap())
                    } else {
                        type = if (version == ProtocolVersion.ONEBOT_11) "at" else "mention"
                        buildJsonObject {
                            if (version == ProtocolVersion.ONEBOT_11) put("qq", segment.uin?.toString() ?: "all")
                            else put("user_id", segment.uin.toString())
                        }
                    }
                }
                is BotIncomingSegment.Face -> {
                    if (version == ProtocolVersion.ONEBOT_11) {
                        type = "face"
                        buildJsonObject { put("id", segment.faceId); put("text", segment.summary) }
                    } else {
                        type = "text"
                        buildJsonObject { put("text", segment.summary.ifBlank { "[表情]" }) }
                    }
                }
                is BotIncomingSegment.Reply -> {
                    type = "reply"
                    buildJsonObject {
                        put(if (version == ProtocolVersion.ONEBOT_11) "id" else "message_id", segment.sequence.toString())
                    }
                }
                is BotIncomingSegment.Image -> {
                    type = "image"
                    buildJsonObject { put(if (version == ProtocolVersion.ONEBOT_11) "file" else "file_id", segment.fileId) }
                }
                is BotIncomingSegment.Record -> {
                    type = if (version == ProtocolVersion.ONEBOT_11) "record" else "voice"
                    buildJsonObject {
                        put(if (version == ProtocolVersion.ONEBOT_11) "file" else "file_id", segment.fileId)
                        if (version == ProtocolVersion.ONEBOT_11) put("duration", segment.duration)
                    }
                }
                is BotIncomingSegment.Video -> {
                    type = "video"
                    buildJsonObject {
                        put(if (version == ProtocolVersion.ONEBOT_11) "file" else "file_id", segment.fileId)
                        if (version == ProtocolVersion.ONEBOT_11) put("duration", segment.duration)
                    }
                }
                is BotIncomingSegment.File -> {
                    type = "file"
                    buildJsonObject {
                        put(if (version == ProtocolVersion.ONEBOT_11) "file" else "file_id", segment.fileId)
                        if (version == ProtocolVersion.ONEBOT_11) {
                            put("name", segment.fileName)
                            put("size", segment.fileSize)
                        }
                    }
                }
                else -> { type = "text"; buildJsonObject { put("text", segment.toString()) } }
            }
            add(buildJsonObject {
                put("type", type)
                put("data", data)
            })
        }
    }

    private fun actionResponse(
        version: ProtocolVersion,
        status: String,
        retcode: Int,
        data: JsonElement = JsonNull,
        message: String = "",
        echo: JsonElement? = null,
    ): JsonObject = when (version) {
        ProtocolVersion.ONEBOT_11 -> json.encodeToJsonElement(
            OneBot11ActionResponse.serializer(),
            OneBot11ActionResponse(
                status = status,
                retcode = retcode,
                data = data,
                message = message,
                echo = echo,
            ),
        ).jsonObject
        ProtocolVersion.ONEBOT_12 -> json.encodeToJsonElement(
            OneBot12ActionResponse.serializer(),
            OneBot12ActionResponse(
                status = status,
                retcode = retcode,
                data = data,
                message = message,
                echo = echo?.takeIf { it.isNonEmptyString() },
            ),
        ).jsonObject
    }

    private class BridgeClient(private val session: DefaultWebSocketServerSession) {
        private val sendMutex = Mutex()
        suspend fun send(text: String) = sendMutex.withLock { session.send(Frame.Text(text)) }
    }

    private fun plainText(segments: List<BotIncomingSegment>): String = buildString {
        segments.forEach { segment ->
            append(
                when (segment) {
                    is BotIncomingSegment.Text -> segment.text
                    is BotIncomingSegment.Mention -> segment.uin?.let { "@$it" } ?: "@全体成员"
                    is BotIncomingSegment.Face -> segment.summary.ifBlank { "[表情]" }
                    is BotIncomingSegment.Reply -> "[回复]"
                    is BotIncomingSegment.Image -> "[图片]"
                    is BotIncomingSegment.Record -> "[语音]"
                    is BotIncomingSegment.Video -> "[视频]"
                    is BotIncomingSegment.File -> "[文件:${segment.fileName}]"
                    else -> segment.toString()
                },
            )
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.requiredLong(key: String): Long = (this[key] as? JsonPrimitive)?.let { primitive ->
        primitive.longOrNull ?: primitive.content.toLongOrNull()
    } ?: throw badParam("缺少或无效的 $key")

    private fun JsonElement.isNonEmptyString(): Boolean =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.isNotEmpty() == true

    private class ActionFailure(
        private val oneBot11Retcode: Int,
        private val oneBot12Retcode: Int,
        override val message: String,
    ) : RuntimeException(message) {
        fun retcode(version: ProtocolVersion): Int =
            if (version == ProtocolVersion.ONEBOT_11) oneBot11Retcode else oneBot12Retcode
    }

    private fun badRequest(message: String) = ActionFailure(RETCODE_ONEBOT_11_BAD_REQUEST, RETCODE_BAD_REQUEST, message)
    private fun badParam(message: String) = ActionFailure(102, RETCODE_BAD_PARAM, message)
    private fun unsupportedAction(action: String) = ActionFailure(100, RETCODE_UNSUPPORTED_ACTION, "不支持的动作：$action")
    private fun unsupportedSegment(type: String) = ActionFailure(102, RETCODE_UNSUPPORTED_SEGMENT, "不支持的消息段：$type")
    private fun badSegmentData(message: String) = ActionFailure(102, RETCODE_BAD_SEGMENT_DATA, message)
    private fun botUnavailable() = ActionFailure(120, RETCODE_PLATFORM_ERROR, "本地 QQ 会话尚未登录")

    private companion object {
        const val HOST = "127.0.0.1"
        const val PORT = 6199
        const val RETCODE_BAD_REQUEST = 10001
        const val RETCODE_UNSUPPORTED_ACTION = 10002
        const val RETCODE_BAD_PARAM = 10003
        const val RETCODE_UNSUPPORTED_SEGMENT = 10005
        const val RETCODE_BAD_SEGMENT_DATA = 10006
        const val RETCODE_INTERNAL_ERROR = 20002
        const val RETCODE_PLATFORM_ERROR = 34000
        const val RETCODE_ONEBOT_11_BAD_REQUEST = 100
        const val RETCODE_ONEBOT_11_INTERNAL = 130
        val ONEBOT_11_ACTIONS = setOf(
            "get_login_info", "get_status", "get_friend_list", "get_group_info", "get_group_list",
            "send_private_msg", "send_group_msg", "send_msg",
        )
        val ONEBOT_12_ACTIONS = setOf(
            "get_self_info", "get_supported_actions", "get_status", "get_version",
            "get_user_info", "get_friend_list", "get_group_info", "get_group_list", "send_message",
        )
    }
}
