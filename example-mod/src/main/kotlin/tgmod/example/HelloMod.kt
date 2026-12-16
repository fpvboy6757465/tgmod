package tgmod.example

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import tgmod.mod.Mod
import tgmod.mod.ModContext

/**
 * Пример мода: отвечает "pong" на сообщение "/ping".
 *
 * Соберите jar (gradle :example-mod:jar) и положите его в директорию mods/
 * (по умолчанию ~/.tgmod/mods).
 */
class HelloMod : Mod {
    override val id: String = "hello-world"

    private lateinit var ctx: ModContext

    override fun onInit(context: ModContext) {
        ctx = context
        context.log("HelloMod загружен: отвечаю pong на /ping")
        context.onEvent(::onEvent)
    }

    private fun onEvent(event: JsonObject) {
        if (event["@type"]?.jsonPrimitive?.content != "updateNewMessage") return

        val message = event["message"]?.jsonObject ?: return
        val content = message["content"]?.jsonObject ?: return
        if (content["@type"]?.jsonPrimitive?.content != "messageText") return

        val text =
            content["text"]
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.content ?: return
        if (text.trim() != "/ping") return

        val chatId = message["chat_id"]?.jsonPrimitive?.long ?: return
        ctx.log("/ping из чата $chatId — отвечаю pong")
        ctx.send(buildSendMessage(chatId, "pong"))
    }

    /**
     * В TDLib отсутствующие поля JSON трактуются как null/значения по умолчанию,
     * поэтому достаточно заполнить обязательные объекты.
     */
    private fun buildSendMessage(
        chatId: Long,
        text: String,
    ): String =
        buildJsonObject {
            put("@type", "sendMessage")
            put("chat_id", chatId)
            put("topic_id", JsonNull)
            put("reply_to", JsonNull)
            putJsonObject("options") { put("@type", "messageSendOptions") }
            put("reply_markup", JsonNull)
            putJsonObject("input_message_content") {
                put("@type", "inputMessageText")
                putJsonObject("text") {
                    put("@type", "formattedText")
                    put("text", text)
                }
                put("clear_draft", false)
            }
        }.toString()

    override fun onDestroy() {
        ctx.log("HelloMod выгружен")
    }
}
