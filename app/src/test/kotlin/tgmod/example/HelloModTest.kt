package tgmod.example

import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tgmod.mod.ModContext

class HelloModTest {
    private val json = Json
    private val handlerSlot = slot<(JsonObject) -> Unit>()
    private val context = mockk<ModContext>(relaxed = true)

    private fun startMod(): HelloMod {
        val mod = HelloMod()
        mod.onInit(context)
        verify { context.onEvent(capture(handlerSlot)) }
        return mod
    }

    private fun messageEvent(
        text: String,
        chatId: Long = 42,
    ): JsonObject =
        buildJsonObject {
            put("@type", "updateNewMessage")
            putJsonObject("message") {
                put("chat_id", chatId)
                putJsonObject("content") {
                    put("@type", "messageText")
                    putJsonObject("text") {
                        put("@type", "formattedText")
                        put("text", text)
                    }
                }
            }
        }

    @Test
    fun `ping receives pong in the same chat`() {
        startMod().also { mod ->
            handlerSlot.captured.invoke(messageEvent("/ping", chatId = 7))
            mod.onDestroy()
        }

        val sent = slot<String>()
        verify { context.send(capture(sent)) }
        val request = json.parseToJsonElement(sent.captured).jsonObject
        assertEquals("sendMessage", request["@type"]?.jsonPrimitive?.content)
        assertEquals(7L, request["chat_id"]?.jsonPrimitive?.long)
        assertEquals(
            "messageSendOptions",
            request["options"]
                ?.jsonObject
                ?.get("@type")
                ?.jsonPrimitive
                ?.content,
        )
        val text =
            request["input_message_content"]
                ?.jsonObject
                ?.get("text")
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.content
        assertEquals("pong", text)
    }

    @Test
    fun `other messages and updates are ignored`() {
        startMod().also { mod ->
            handlerSlot.captured.invoke(messageEvent("hello"))
            handlerSlot.captured.invoke(buildJsonObject { put("@type", "updateConnectionState") })
            handlerSlot.captured.invoke(
                buildJsonObject {
                    put("@type", "updateNewMessage")
                    putJsonObject("message") {
                        put("chat_id", 1)
                        putJsonObject("content") { put("@type", "messagePhoto") }
                    }
                },
            )
            mod.onDestroy()
        }

        verify(exactly = 0) { context.send(any()) }
    }

    @Test
    fun `mod has stable id and logs lifecycle`() {
        val mod = startMod()
        assertEquals("hello-world", mod.id)
        mod.onDestroy()
        verify { context.log(match { it.contains("HelloMod загружен") }) }
        verify { context.log("HelloMod выгружен") }
    }
}
