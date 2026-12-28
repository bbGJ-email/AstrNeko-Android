package org.astrbot.mobile.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneBotProtocolTest {
    private val wireJson = Json { explicitNulls = false; encodeDefaults = true }

    @Test
    fun oneBot12EventHasFlatRootFieldsAndStringIds() {
        val event = OneBot12Event(
            id = "event-1",
            time = 1_700_000_000.25,
            type = "message",
            detailType = "private",
            subType = "",
            self = OneBotSelf(platform = "qq", userId = "10001"),
            messageId = "123456",
            message = JsonArray(emptyList()),
            altMessage = "hello",
            userId = "10002",
        )

        val encoded = wireJson.encodeToJsonElement(OneBot12Event.serializer(), event).jsonObject

        assertEquals("message", encoded.getValue("type").jsonPrimitive.content)
        assertEquals("private", encoded.getValue("detail_type").jsonPrimitive.content)
        assertEquals("10001", encoded.getValue("self").jsonObject.getValue("user_id").jsonPrimitive.content)
        assertEquals("123456", encoded.getValue("message_id").jsonPrimitive.content)
        assertEquals(1_700_000_000.25, encoded.getValue("time").jsonPrimitive.double, 0.000001)
        assertFalse(encoded.containsKey("data"))
    }

    @Test
    fun oneBot12ActionResponseAlwaysContainsDataAndMessage() {
        val encoded = wireJson.encodeToJsonElement(
            OneBot12ActionResponse.serializer(),
            OneBot12ActionResponse(status = "ok", retcode = 0),
        ).jsonObject

        assertEquals(JsonNull, encoded.getValue("data"))
        assertEquals("", encoded.getValue("message").jsonPrimitive.content)
        assertEquals("ok", encoded.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun oneBot11ActionResponseKeepsNumericEcho() {
        val encoded = wireJson.encodeToJsonElement(
            OneBot11ActionResponse.serializer(),
            OneBot11ActionResponse(status = "ok", retcode = 0, echo = JsonPrimitive(42)),
        ).jsonObject

        assertTrue(encoded.getValue("echo").jsonPrimitive.isString.not())
        assertEquals(42, encoded.getValue("echo").jsonPrimitive.content.toInt())
        assertTrue(encoded.containsKey("data"))
    }

}
